/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * **KDBX 库的条目写回**（M2 阶段 B · 批次 W2）。
 *
 * ## 为什么单独立一个类，而不是塞进 `ItemRepositoryImpl`
 *
 * `ItemRepositoryImpl` 是 Bitwarden 的读写实现（Room 密文行 + `pending_ops` 队列），
 * 而 KDBX 的存储模型**完全不同**：条目活在 `data:kdbx` 的**内存会话**里，落盘是一个
 * kdbx 文件。两者的写路径除了方法名以外没有一处相同 ⇒ 塞在一起只会让那个类
 * 同时懂两套存储（它已经贴着 detekt 的函数数上限）。
 * 这与本项目既有先例一致（`KdbxSyncRepositoryImpl` / `AutoUnlockRepositoryImpl` 都独立成类）。
 *
 * ## 落盘规则（本地 vs 网盘，**语义不同**）
 *
 * | 来源 | 写去哪 | 为什么 |
 * |---|---|---|
 * | 本地 SAF（`content://`） | **直接写文件** | 文件就是存储本身，没有"云端"这回事 |
 * | 网盘（OneDrive / WebDAV） | **先写本地缓存** + 标记待上传 | 「本地立即生效、上传异步」—— 网盘一次写入 5–60 s，不能让用户等 |
 *
 * ⚠️ 缓存里的 `versionToken` **必须沿用旧的**：它记的是"这份本地字节基于远端的哪一版"，
 * 正是下一次条件写（`If-Match`）的基线。写成本次的新令牌会把基线挪走，
 * 于是"远端在这期间变过"这件事就再也检测不出来（静默覆盖别人的改动）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.repository

import io.vaultix.database.dao.VaultDao
import io.vaultix.common.logging.VaultixLog
import io.vaultix.data.kdbx.Kdbx
import io.vaultix.data.kdbx.KdbxAttachmentOp
import io.vaultix.data.kdbx.KdbxFailure
import io.vaultix.data.kdbx.KdbxSessionFlusher
import io.vaultix.data.kdbx.KdbxWriteFailure
import io.vaultix.data.kdbx.folderIdOf
import io.vaultix.data.repository.kdbx.CachedKdbxFile
import io.vaultix.data.repository.kdbx.InMemoryKdbxWalStore
import io.vaultix.data.repository.kdbx.KdbxAutoUploader
import io.vaultix.data.repository.kdbx.KdbxCloudSyncCoordinator
import io.vaultix.data.repository.kdbx.KdbxFileCache
import io.vaultix.data.repository.kdbx.KdbxWalKinds
import io.vaultix.data.repository.kdbx.KdbxWalRecord
import io.vaultix.data.repository.kdbx.KdbxWalStore
import io.vaultix.domain.VaultSaveOutcome
import io.vaultix.model.KdbxCloudSyncStatus
import io.vaultix.model.VaultFolder
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** KDBX 条目的增删改（写回）。五个动作与 [io.vaultix.domain.ItemRepository] 的写方法一一对应。 */
@Singleton
class KdbxItemRepository @Inject constructor(
    private val vaultDao: VaultDao,
    /**
     * 网盘来源的判定与"待上传"标记都在它身上（它自己就实现 [io.vaultix.data.kdbx.KdbxFileSourceResolver]）。
     * 单独再注入一个 resolver 会拿到**同一个对象**，但"这个 origin 有没有云端"这条判据
     * 只有协调器那一张表知道 ⇒ 注入协调器，不注入接口。
     */
    private val cloudSync: KdbxCloudSyncCoordinator,
    private val fileCache: KdbxFileCache,
    private val kdbxSessions: KdbxSessionFlow,
    /**
     * 网盘库的「保存后自动上传」（施工单 S1 + S6）。
     *
     * ⚠️ 只 `enqueue`、**不等它**：网盘一次写入 5–60 s，在保存路径里等它
     * 会把"保存"卡成转圈（用户体感就是"点了保存没反应"）。
     * 它自己保证串行与失败留痕，见 `KdbxAutoUploader` 的类注释。
     */
    private val autoUploader: KdbxAutoUploader,
    /**
     * 预写变更日志（WAL）存储：生产由 Hilt 注入 Keystore 加密的文件实现；
     * 纯 JVM 旧单测未传参时退到内存实现，方便聚焦会话与缓存语义。
     */
    private val walStore: KdbxWalStore = InMemoryKdbxWalStore(),
    /** 编码换盐后同步回填 `KV2` 房间信封加速器（直接 new 的旧测试默认 null 跳过）。 */
    private val localUnlockEnrollment: LocalUnlockEnrollment? = null,
) {
    /** 首执/重放后是否自动调度后台合并落盘（生产恒 true，非构造参数不干扰 Hilt；单测可置 false 手动驱动）。 */
    internal var autoScheduleWalFlushForTesting: Boolean = true

    /**
     * 一次完整写回（**mutate → persist**）的串行闸门。
     *
     * ⚠️ 2026-11-08：UI 改成「点完即走」之后，用户能在上一笔还在落盘时就发起下一笔。
     *    `Kdbx.mutate` 内部虽有一把按库的 `Mutex`，它只保护**内存会话**；
     *    [persist] 的往返自检 / 落缓存 / 条件写都在那把锁**外面**。两笔并发时
     *    旧字节可能后落盘，把刚写进去的新内容盖回去（静默回退，且日志全绿）。
     *    ⇒ 这里把整笔写回串起来；单锁足够（KDBX 一次只编辑一个库，不同库最多排队）。
     *
     * 它同时承担切到 IO 的职责 —— 见下面那条注释，避免每个写动作各写一遍。
     *
     * ## ★★ #287（2026-11-12）：整笔写回必须**不可取消**
     *
     * 真机可复现：改完条目立刻返回 ⇒ `ItemDetailViewModel` 的 `viewModelScope`
     * 被 `onCleared()` 取消 ⇒ 写回断在 [persist] 的 `Kdbx.verifyWrite()`
     * （一次 KDF 往返自检，真机 1~5 s）。而 `Kdbx.mutateLocked` **在那之前就已经把
     * 新会话换进内存**（所以本地立刻看得到改动），可 `fileCache.save` /
     * `markLocalEdited` / `autoUploader.enqueue` 一行都没跑到 ⇒ DB 状态仍是
     * `IN_SYNC`、缓存没有脏标记。用户接着点同步 ⇒ #286 的双真源判据两个都干净
     * ⇒ 闸门放行、拉远端旧字节 `replaceSession` ⇒ 改动彻底消失。停留 5 秒则协程跑完、
     * 「已保存到本地 · 正在同步到云端」出现、上传也排上队 ⇒ 「等一下就正常」。
     *
     * ⇒ 会话一旦换好，落盘就是**必须做完的原子动作**，不是能随页面生命周期撤销的
     *   UI 工作。八个写动作全过这里 ⇒ 一处收口，不靠每个 ViewModel 各自记得。
     *   （`ItemDetailViewModel.deleteItem` 早在 11-08 就用 `launch(NonCancellable)`
     *    修过同一个坑，编辑 / 新建没跟上 ⇒ 这次把防线放到共享咽喉。）
     *
     * ⚠️ `withContext` 包在 `withLock` **外面**：等锁期间也不许被取消 —— 第二笔写回
     *    若在锁前消失，而第一笔已经换了会话，同样是「UI 说改了、磁盘没改」。
     * ⚠️ 代价是「点完保存立刻锁库 / 切后台」时写回仍会跑完（几秒）。这是对的：
     *    取消一次半途的落盘只会制造三份互相矛盾的真相（见 [persist] 的 catch）。
     */
    private val writeGate = Mutex()
    private val drainMutex = Mutex()
    private val walScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private suspend fun <T> serialWrite(block: suspend () -> T): T =
        withContext(Dispatchers.IO + NonCancellable) {
            writeGate.withLock { block() }
        }

    // ⚠️⚠️ 八个写动作一律走 [serialWrite]（内含 `withContext(Dispatchers.IO)`）：它们都要经过
    //     `Kdbx.mutate`，而 `mutate` 的 KDoc 明确写着「编码代价与一次 KDF 相当，
    //     调用方应当切到 IO/Default」。ViewModel 却在 `viewModelScope`（主线程）里调用它们，
    //     结果是**每次保存都同步跑一遍 Argon2/AES-KDF** —— 表现为"保存时界面卡几百毫秒"
    //     （「打开库的流畅性」这条诉求里最容易被感知的一处）。
    //     ⇒ 调度责任收在本类的 public 层（一次做完），而不是指望每个调用点各自记得切。
    suspend fun create(vaultId: String, item: VaultItem): Result<VaultSaveOutcome> {
        requireSupportedType(item)
        // 预分配固定 UUID 写进 WAL：重放时同 UUID 幂等，绝不因重试生成两条不同 UUID 的重复条目。
        val uuid = UUID.randomUUID()
        val fixedItem = item.copy(id = "kdbx-entry:$uuid")
        return submitEntryWal(
            vaultId = vaultId,
            record = KdbxWalRecord(kind = KdbxWalKinds.CREATE, item = fixedItem),
        )
    }

    /**
     * 修改条目。
     *
     * ⚠️ **必须先取出改动前的那一份**（`before`）：`data:kdbx` 靠它判断"哪些字段真的变了"，
     * 从而做到"没变的不重写"（详见 `KdbxItemWriter.updateEntry` 的 KDoc）。
     * 拿不到（会话里没有这条）⇒ 报"条目不存在"，而不是拿一个空壳当 before 去覆盖。
     */
    suspend fun update(vaultId: String, item: VaultItem): Result<VaultSaveOutcome> {
        requireSupportedType(item)
        return submitEntryWal(vaultId, KdbxWalRecord(kind = KdbxWalKinds.UPDATE, item = item))
    }

    suspend fun softDelete(vaultId: String, itemId: String): Result<VaultSaveOutcome> =
        submitEntryWal(vaultId, KdbxWalRecord(kind = KdbxWalKinds.SOFT_DELETE, itemId = itemId))

    suspend fun restore(vaultId: String, itemId: String): Result<VaultSaveOutcome> =
        submitEntryWal(vaultId, KdbxWalRecord(kind = KdbxWalKinds.RESTORE, itemId = itemId))

    suspend fun permanentDelete(vaultId: String, itemId: String): Result<VaultSaveOutcome> =
        submitEntryWal(vaultId, KdbxWalRecord(kind = KdbxWalKinds.PURGE, itemId = itemId))

    // ---------------------------------------------------------------- 附件（P2 · 2026-11-28）

    /** 新增附件：与五个条目写动作走同一条 [serialWrite] → mutate → [persist] 链路。 */
    suspend fun addAttachment(
        vaultId: String,
        itemId: String,
        fileName: String,
        plain: ByteArray,
    ): Result<VaultSaveOutcome> = serialWrite {
        runCatching {
            assertWritable(vaultId)
            val write = Kdbx.applyAttachment(
                vaultId,
                itemId,
                KdbxAttachmentOp.Add(fileName, plain),
            ).getOrElse { throw it.toUserFacing() }
            persist(vaultId, write)
        }
    }

    /** 删除附件：[attachmentId] 是 hash hex。 */
    suspend fun removeAttachment(
        vaultId: String,
        itemId: String,
        attachmentId: String,
    ): Result<VaultSaveOutcome> = serialWrite {
        runCatching {
            assertWritable(vaultId)
            val write = Kdbx.applyAttachment(
                vaultId,
                itemId,
                KdbxAttachmentOp.Remove(attachmentId),
            ).getOrElse { throw it.toUserFacing() }
            persist(vaultId, write)
        }
    }

    // ---------------------------------------------------------------- 文件夹（分组）

    /**
     * **新建文件夹**（= KDBX 分组）。
     *
     * ⚠️ 和五个条目写动作走**同一个** [persist]：往返自检、写回基线闸门、
     * 缓存/文件分流、`kdbxSessions.bump()` 全都在那里。分组写若自己再写一份落盘逻辑，
     * 那些保护在文件夹路径上就等于不存在（本项目已因"同一规则写两处"栽过三次）。
     */
    suspend fun createFolder(
        vaultId: String,
        parentFolderId: String?,
        name: String,
    ): Result<VaultFolder> = serialWrite {
        runCatching {
            assertWritable(vaultId)
            val write = Kdbx.createFolder(vaultId, parentFolderId = parentFolderId, name = name)
                .getOrElse { throw it.toUserFacing() }
            // entryUuid 位放的是新组 uuid（见 KdbxItemWriter.createGroup 的 KDoc）。
            val uuid = write.entryUuid ?: error("新建分组没有返回 id，未做任何改动")
            val folder = VaultFolder(id = folderIdOf(uuid), name = name)
            persist(vaultId, write)
            folder
        }
    }

    /** **重命名文件夹**（只改组名，组内条目与子组原样保留）。 */
    suspend fun renameFolder(
        vaultId: String,
        folderId: String,
        name: String,
    ): Result<VaultSaveOutcome> = serialWrite {
        runCatching {
            assertWritable(vaultId)
            val write = Kdbx.renameFolder(vaultId, folderId = folderId, name = name)
                .getOrElse { throw it.toUserFacing() }
            persist(vaultId, write)
        }
    }

    /**
     * **删除文件夹** —— ⚠️ KDBX 语义是**递归删整棵子树**（子组 + 组内条目一起没）。
     *
     * 代价预览在写之前由 [Kdbx.folderDeletionCostOf] 取得（UI 的确认框用），
     * 这里不重复计算（数法只有 `KdbxItemWriter` 一处）。
     */
    suspend fun deleteFolder(vaultId: String, folderId: String): Result<VaultSaveOutcome> =
        serialWrite {
            runCatching {
                assertWritable(vaultId)
                val write = Kdbx.deleteFolder(vaultId, folderId).getOrElse { throw it.toUserFacing() }
                persist(vaultId, write)
            }
        }

    /**
     * 写动作入口的**类型校验**（11-07 解除 A3 硬闸后只剩兜底）。
     *
     * A3 当初拦 Card / Identity / SSH，理由是 writer 会把这三类静默丢成空壳。
     * 但 11-01 起 `KdbxItemWriter.applyPayloads` 已把它们写成自定义字段载荷，
     * `KdbxItemMapper.toVaultCard/Identity/SshKey` 双向读回（卡号 / CVV 还用
     * `EntryValue.Encrypted` 保护）；`card_*` 更是 KeePassXC 的 Bitwarden 导入器
     * 用的生态标准键名 ⇒ 再拦就等于"数据层能存、仓储偏不让存"。
     *
     * ⇒ 现在只挡**领域模型里根本不存在的类型**（枚举外的非法值走不到这里，
     *   保留是为了导入路径拿到损坏数据时不会静默写进库）。
     */
    private fun requireSupportedType(item: VaultItem) {
        require(item.type in KDBX_SUPPORTED_TYPES) {
            "KDBX 密码库不支持${item.type.displayName()}条目（未做任何改动）"
        }
    }

    /**
     * 写动作**之前**的闸门（#185，2026-11-08 真机死锁修复）。
     *
     * ## 为什么必须放在 mutate 之前
     *
     * 旧闸门长在 [persist] 里，而 `Kdbx.mutateLocked` 在那之前就已经把新会话
     * `KdbxSessionStore.put` 进内存了 ⇒ 拒写时"内存已删、磁盘没动"，列表还持有删除前
     * 的旧快照，详情/回收站却读到新会话 —— 用户看到三份互相矛盾的真相。判据本身是
     * 只读的（[Kdbx.baselineStateOf]），完全可以在动手**之前**判。
     *
     * ## `!aligned` 的两种成因必须分开
     *
     * - 远端真变过（同步状态 `REMOTE_CHANGED` / `CONFLICT`）⇒ 拒写，#185 防线原样保留；
     * - 本机自己连续编辑、基线没跟着推进 ⇒ 就地重对齐后放行。
     *
     * 旧实现把两者一律当成"远端变过"：于是「保存被拦 → 同步判两边都没变 → 仍被拦」
     * 成环；同步状态被洗成绿色 `IN_SYNC` 后编排器的补对账又不跑（基线已登记），
     * 死锁只能靠锁库 / 冷启动清掉内存基线才解开 —— 真机现象完全一致。
     *
     * ⚠️ 远端是否变过最终仍由条件写（`If-Match` → 412 → `CONFLICT`）兜底；
     *    内容指纹只是"本机这份内容来自哪一版"的辅助判据，不是唯一防线。
     */
    private suspend fun assertWritable(vaultId: String) {
        val origin = vaultDao.get(vaultId)?.origin ?: return
        if (!cloudSync.hasCloudSource(origin)) return
        // 会话不在 ⇒ 把 NotUnlocked 交给 mutate 自己报，别在这里另造一份错误。
        val state = Kdbx.baselineStateOf(vaultId) ?: return
        if (!state.known || state.aligned) return
        val status = cloudSync.currentSyncStatus(vaultId)
        if (status == KdbxCloudSyncStatus.REMOTE_CHANGED || status == KdbxCloudSyncStatus.CONFLICT) {
            // 2026-12-27 假冲突根治（用户拍板）：eTag 元数据误报/待处理标记绝不再拦掉用户已敲好的输入。
            // 本地写入照常进入 WAL 与内存会话；基线不重对齐（保留远端原基线供比对），
            // 远端是否真分叉统一交由上传时的 If-Match 条件写（HTTP 412）权威裁决。
            VaultixLog.d(TAG) { "本地保存放行（当前同步标签=$status，远端新鲜度由条件写 412 兜底）" }
            return
        }
        VaultixLog.d(TAG) {
            "写前闸门：基线落后于会话（状态=$status，本机自己的编辑）⇒ 就地重对齐后放行"
        }
        Kdbx.rebaseBaselineOnSession(vaultId)
    }

    /**
     * 把**已经写好**的字节送到它该去的地方，并让界面能看见这次改动。
     *
     * @param write `mutate` 的产物。`bytes` 落盘、`baseFingerprint`/`newFingerprint` 用于
     *   判断**写回基线**该不该跟着推进（#185，见下面的说明）。
     * @return 恒为 [VaultSaveOutcome.Queued] —— 它的新语义是"**已安全落到本机**"
     *   （见该枚举的 KDoc：本地库写进文件、网盘库写进缓存待上传），
     *   两种情形对用户都是"保存好了"，区别在于云端状态由 `VaultSummary.syncStatus` 表达。
     */
    @Suppress("TooGenericExceptionCaught") // 落盘链路异常族无法穷举，且此处必须一律回滚
    private suspend fun persist(vaultId: String, write: Kdbx.KdbxPendingWrite): VaultSaveOutcome {
        // ★ 2026-11-08 真机「点删除要等 1~2 秒 / 进回收站要等 2~5 秒」：
        //   `Kdbx.mutateLocked` 返回时会话**已经换好**（新条目/回收站都在里面），
        //   可 bump 原先压在 finally —— 也就是整笔往返自检 / 落缓存 / 状态写入
        //   / 排队上传之后，UI 必须等完才刷新。⇒ 一进来就 bump，界面立刻读新会话。
        //   失败时 catch 里回滚后再 bump 一次，三视图仍同源（见下方）。
        kdbxSessions.bump()
        // ★ #287：失败回滚用的缓存快照。声明在 try 外，catch 才拿得到；
        //   只有「已经写过脏缓存」之后才赋值，避免把一次没动过缓存的失败也回滚一遍。
        var cacheRestore: (suspend () -> Unit)? = null
        // ⚠️ try 必须**覆盖整个函数体**（bump 之外）：`vaultDao.get` /
        //    `hasCloudSource` 任一抛异常都要走回滚 + 再 bump，否则
        //    列表停在旧快照、详情/回收站却读到新会话（真机「三份真相」）。
        try {
            val bytes = write.bytes
            val origin = vaultDao.get(vaultId)?.origin
                ?: error("这个库里没有对应记录，无法保存：$vaultId")
            val hasCloud = cloudSync.hasCloudSource(origin)

            // ★★ #287（2026-11-12）：会话此刻已经换好（UI 立刻看得到改动），
            //   先把「本地有未上传改动」落成**持久事实**，再做几秒的往返自检。
            //   旧顺序是 `verifyWrite`(KDF 1~5s) → 写脏缓存：用户在这几秒返回会
            //   取消 `viewModelScope`，落盘链断在自检里 ⇒ DB 还是 IN_SYNC、缓存没脏
            //   标记，#286 的双真源判据两个都干净 ⇒ 点同步拉云端旧版覆盖，改动消失。
            //   ⇒ 脏缓存先落（本地文件 IO，毫秒级）把盲窗压到最小；失败由 catch 恢复。
            if (hasCloud) {
                // ⚠️ 沿用旧令牌 —— 它是下一次条件写（If-Match）的基线，换成新值就再也
                //    检测不到"远端变过"。
                val previous = runCatching { fileCache.load(origin) }.getOrNull()
                // ⚠️ 状态必须在写缓存之前读：下面 markLocalEdited 会把它改成 PENDING_UPLOAD。
                val statusBeforeWrite = cloudSync.currentSyncStatus(vaultId)
                fileCache.save(
                    origin,
                    CachedKdbxFile(bytes, previous?.versionToken, pendingLocalEdits = true),
                )
                cacheRestore = {
                    if (previous == null) fileCache.remove(origin) else fileCache.save(origin, previous)
                }
                VaultixLog.d(TAG) {
                    "保存先落脏缓存：${bytes.size}B，待上传脏标记已置，状态=$statusBeforeWrite，" +
                        "基线 known=${write.baselineKnown}/aligned=${write.baselineAligned}"
                }
            }

            // ★★ 写回前的往返自检（2026-10-02 审计修复）：只解码不重编码，一次 KDF 量级。
            //    放在**脏缓存之后**：它才是 #287 里被页面返回取消的那几秒。
            //    八个写动作共用这一个咽点；失败必须抛出 —— 落盘一份坏库不可逆，
            //    catch 会恢复刚写的脏缓存 + 回滚会话（见下方）。
            Kdbx.verifyWrite(vaultId, bytes).getOrElse { throw it.toUserFacing() }

            // 拒写闸门已前移到 [assertWritable]（mutate 之前）。走到这里的 `!aligned`
            // 一定是"本机自己的编辑"造成的，且已在写前就地重对齐。
            if (hasCloud && write.baselineKnown && !write.baselineAligned) {
                VaultixLog.d(TAG) { "写回放行：基线落后由本机编辑造成，已在写前重对齐" }
            }

            if (hasCloud) {
                cloudSync.markLocalEdited(vaultId)
                // ★★ 只要"出发时基线对齐"就推进，不再要求改动前是 IN_SYNC。
                //    连续编辑时每一笔都基于上一笔的产物：基线不跟着走，第三笔就会被
                //    自己造成的 `!aligned` 拦住（真机：删除/移动反复失败、必须先等同步）。
                //    版本令牌仍沿用缓存里的 previousToken，条件写 412 兜底不受影响。
                if (write.baselineAligned) {
                    Kdbx.advanceBaseline(vaultId, write)
                }
                VaultixLog.d(TAG) { "已排入自动上传队列" }
                autoUploader.enqueue(vaultId)
            } else {
                // 本地文件库：文件即存储 ⇒ 直接写文件（本地 IO，毫秒级）。
                val source = cloudSync.fileSourceFor(origin)
                    ?: error("这个库还没有可用的文件来源，请重新选择该 .kdbx 文件")
                source.write(bytes)
            }
            // ★ 落盘全链路成功 ⇒ 旧会话快照不再需要，明文不额外常驻。
            Kdbx.commitMutation(write)
            clearSyncedWal(vaultId)
            refreshRoomAcceleratorAfterWrite(vaultId)
            return VaultSaveOutcome.Queued
        } catch (error: Exception) {
            // ★ #287：取消**不是**「保存失败」，必须原样重抛且**只**重抛。
            //   `serialWrite` 已保证写回不可取消，正常情况下到不了这一支；万一到了，
            //   下面的回滚链也不能跑 —— 协程已取消时每个挂起点都会立刻再抛，
            //   回滚会半途而废，还可能把会话换了一半（与 CachedKdbxFileSource 同款分界）。
            //   ⇒ 不记 ERROR、不动缓存、不动会话。合并进一个 catch 也是为了
            //     detekt ThrowsCount（上限 2：自检的 `throw it.toUserFacing()` + 这里）。
            if (error !is CancellationException) {
                // ★ 2026-11-08 真机：这一支以前完全静默（异常被写动作的 runCatching 吞掉），
                //    logcat 里分不清是「目标不存在」「往返自检失败」还是「落盘 IO 失败」。
                VaultixLog.e(TAG, error) {
                    "保存失败，已回滚会话：${error.javaClass.simpleName}: ${error.message}"
                }
                // ★ #287：自检 / 落盘失败时，刚写的脏缓存必须收回 —— 否则一份**没通过
                //   往返自检**的字节会留在缓存里，下次解锁直接拿它解密（坏库）或把它
                //   当成「本地有改动」推上远端。恢复失败只留痕，不掩盖原始错误。
                runCatching { cacheRestore?.invoke() }
                    .onFailure { restoreError ->
                        VaultixLog.w(TAG) { "恢复缓存快照失败：${restoreError.message}" }
                    }
                Kdbx.rollbackMutation(vaultId, write)
                // ★ 回滚后必须再 bump：开头那次让 UI 看到了新会话，失败要收回来，
                //    否则界面停在"已删除"而磁盘根本没动（三份真相）。
                kdbxSessions.bump()
            }
            throw error
        }
    }

    /**
     * WAL 批次的本地持久化（字节已由 `KdbxSessionFlusher` 以同快照基准自洽自检通过，此处不重复自检）：
     * 网盘写脏缓存 + 标待上传 + 排上传；本地 SAF 直接写文件。失败抛异常由外层保留 WAL 下轮重试。
     */
    private suspend fun persistWalBatch(
        vaultId: String,
        bytes: ByteArray,
        baselineAligned: Boolean,
        baselineKnown: Boolean,
    ) {
        val origin = vaultDao.get(vaultId)?.origin ?: error("这个库里没有对应记录，无法保存")
        val hasCloud = cloudSync.hasCloudSource(origin)
        if (hasCloud) {
            val previous = runCatching { fileCache.load(origin) }.getOrNull()
            fileCache.save(origin, CachedKdbxFile(bytes, previous?.versionToken, pendingLocalEdits = true))
            cloudSync.markLocalEdited(vaultId)
            if (baselineAligned) KdbxSessionFlusher.recordBaselineOfCurrent(vaultId)
            VaultixLog.d(TAG) { "WAL 批落脏缓存 ${bytes.size}B (baselineKnown=$baselineKnown)" }
            autoUploader.enqueue(vaultId)
        } else {
            val source = cloudSync.fileSourceFor(origin) ?: error("本地库文件来源不可用")
            source.write(bytes)
        }
        refreshRoomAcceleratorAfterWrite(vaultId)
        kdbxSessions.bump()
    }

    /** 每次保存编码都会换 KDF 盐 ⇒ 顺手把会话 bridge 里现成的新盐加速器封进房间信封（约 2ms，零 Argon2）。 */
    private suspend fun refreshRoomAcceleratorAfterWrite(vaultId: String) {
        val enrollment = localUnlockEnrollment ?: return
        withContext(NonCancellable) {
            runCatching { enrollment.refreshKeyMaterialRoom(vaultId) }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    private suspend fun clearSyncedWal(vaultId: String) {
        val maxSeq = walStore.pending(vaultId).maxOfOrNull { it.seq } ?: 0L
        if (maxSeq > 0L) runCatching { walStore.clearUpTo(vaultId, maxSeq) }
    }

    // ---------------------------------------------------------------- WAL 本地优先写回

    /**
     * 条目写的统一快路径：先把加密 WAL 落盘（毫秒级），再在内存会话里提交变更（不跑全库编码），
     * 立即返回 [VaultSaveOutcome.Queued] 让 UI 关页回列表并乐观显示上传进度；
     * 全库编码 + 自洽自检 + 落脏缓存/写本地文件由后台合并协程完成。
     *
     * 防杀后台兜底：点保存后哪怕立即划掉后台，WAL 密文文件已在盘上，下次解锁由
     * [recoverWalForVault] 自动按序幂等重放恢复。
     */
    private suspend fun submitEntryWal(vaultId: String, record: KdbxWalRecord): Result<VaultSaveOutcome> {
        val startNs = System.nanoTime()
        val outcome = serialWrite {
            runCatching {
                assertWritable(vaultId)
                walStore.append(vaultId, record)
                applyWalInMemory(vaultId, record).getOrThrow()
            }
        }
        outcome.onSuccess {
            val costMs = (System.nanoTime() - startNs) / 1_000_000L
            VaultixLog.d(TAG) { "WAL 已落盘并更新内存 kind=${record.kind} costMs=$costMs" }
            kdbxSessions.bump()
            scheduleWalFlush(vaultId)
        }
        return outcome.map { VaultSaveOutcome.Queued }
    }

    /** 只把 WAL 变更应用到内存会话（`encodeImmediately = false` 不触发全库编码），以 Result 返回不抛异常。 */
    private suspend fun applyWalInMemory(vaultId: String, record: KdbxWalRecord): Result<Unit> {
        val item = record.item
        val itemId = record.itemId
        val result: Result<*> = when (record.kind) {
            KdbxWalKinds.CREATE -> {
                if (item == null) return Result.failure(IllegalArgumentException("WAL create 缺少条目内容"))
                val uuidText = item.id.removePrefix("kdbx-entry:")
                val fixedUuid = runCatching { UUID.fromString(uuidText) }.getOrNull()
                    ?: return Result.failure(IllegalArgumentException("WAL create id 非法"))
                Kdbx.createItem(vaultId, item.folderId, item, encodeImmediately = false, forcedUuid = fixedUuid)
            }
            KdbxWalKinds.UPDATE -> {
                if (item == null) return Result.failure(IllegalArgumentException("WAL update 缺少条目内容"))
                val before = Kdbx.contentOf(vaultId)?.items?.firstOrNull { it.id == item.id }
                    ?: return Result.failure(IllegalStateException("条目不存在：${item.id}"))
                Kdbx.updateItem(vaultId, before, item, encodeImmediately = false)
            }
            KdbxWalKinds.SOFT_DELETE -> {
                if (itemId == null) return Result.failure(IllegalArgumentException("WAL delete 缺少 id"))
                Kdbx.moveItemToRecycleBin(vaultId, itemId, encodeImmediately = false)
            }
            KdbxWalKinds.RESTORE -> {
                if (itemId == null) return Result.failure(IllegalArgumentException("WAL restore 缺少 id"))
                Kdbx.restoreItemFromRecycleBin(vaultId, itemId, encodeImmediately = false)
            }
            KdbxWalKinds.PURGE -> {
                if (itemId == null) return Result.failure(IllegalArgumentException("WAL purge 缺少 id"))
                Kdbx.purgeItem(vaultId, itemId, encodeImmediately = false)
            }
            else -> return Result.failure(IllegalArgumentException("未知 WAL 类型：${record.kind}"))
        }
        return result.map { Unit }
    }

    /** 后台异步触发落盘（单飞去重：已有在跑任务时只保留脏事实，由在跑循环下一轮覆盖）。 */
    private fun scheduleWalFlush(vaultId: String) {
        if (!autoScheduleWalFlushForTesting) return
        walScope.launch {
            // 临时 IO 失败有限退避自愈（最多 3 次），避免用户只改一笔退出后要等下次解锁才落正式缓存。
            for (attempt in 0..MAX_AUTO_RETRY_COUNT) {
                if (!walStore.hasPending(vaultId) || !Kdbx.isUnlocked(vaultId)) return@launch
                flushPendingWal(vaultId)
                if (!walStore.hasPending(vaultId) || !Kdbx.isUnlocked(vaultId)) return@launch
                if (attempt < MAX_AUTO_RETRY_COUNT) kotlinx.coroutines.delay(WAL_RETRY_DELAY_MS * (attempt + 1))
            }
        }
    }

    /**
     * 同步挂起直至当前库已落盘的 WAL 全部合并编码写入本地缓存/文件（或库已上锁）。
     * 供后台 worker、手动同步前冲刷以及测试确定性等待共用（无需任何 test-only 后门）。
     */
    suspend fun flushPendingWal(vaultId: String): Result<Unit> {
        var rounds = 0
        while (rounds < MAX_WAL_FLUSH_ROUNDS && Kdbx.isUnlocked(vaultId) && walStore.hasPending(vaultId)) {
            rounds++
            if (!drainOneWalBatch(vaultId)) break
        }
        return Result.success(Unit)
    }

    /** 单批合并落盘：锁外编码+自检 → writeGate 锁内 CAS 核对指纹未变才写盘并清理对应 WAL。 */
    private suspend fun drainOneWalBatch(vaultId: String): Boolean = drainMutex.withLock {
        if (!Kdbx.isUnlocked(vaultId)) return@withLock false
        val entries = walStore.pending(vaultId)
        if (entries.isEmpty()) return@withLock false
        val coveredSeq = entries.last().seq
        val baseline = Kdbx.baselineStateOf(vaultId)
        val baselineKnown = baseline?.known == true
        val baselineAligned = baseline?.let { it.known && it.aligned } == true
        val batch = KdbxSessionFlusher.encodeAndVerifyLatest(vaultId).getOrElse { error ->
            if (error !is CancellationException) {
                VaultixLog.w(TAG) { "后台合并编码未通过，保留 WAL 待重试：${error.javaClass.simpleName}" }
            }
            return@withLock false
        }
        serialWrite {
            runCatching {
                // CAS 核对：编码期间若有新改动，当前会话指纹已变 ⇒ 丢弃本轮字节重编，绝不旧字节盖新字节。
                if (KdbxSessionFlusher.currentFingerprint(vaultId) != batch.fingerprint) {
                    return@runCatching true
                }
                persistWalBatch(
                    vaultId = vaultId,
                    bytes = batch.bytes,
                    baselineAligned = baselineAligned,
                    baselineKnown = baselineKnown,
                )
                walStore.clearUpTo(vaultId, coveredSeq)
                true
            }.getOrDefault(false)
        }
    }

    /**
     * 解锁后/进程恢复时把盘上残留的 WAL 按序号幂等重放进内存会话，并安排后台合并落盘。
     *
     * 返回本次重放的应用条数（0 = 无待恢复 WAL 或库未解锁）。
     */
    suspend fun recoverWalForVault(vaultId: String): Int {
        if (!Kdbx.isUnlocked(vaultId)) return 0
        val recovered = serialWrite {
            var count = 0
            for (entry in walStore.pending(vaultId)) {
                applyWalInMemory(vaultId, entry.record)
                    .onSuccess { count++ }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        // 目标条目已不在（例如远端删除或已被后续操作覆盖）：跳过该条继续恢复其余 WAL。
                        VaultixLog.d(TAG) { "WAL 重放跳过 seq=${entry.seq}：${err.javaClass.simpleName}" }
                    }
            }
            count
        }
        if (walStore.hasPending(vaultId)) scheduleWalFlush(vaultId)
        return recovered
    }

    /**
     * 订阅 KDBX 会话解锁差集：任何路径（指纹/PIN/密码/主密码/房间信封）解锁某个库时，
     * 自动扫描并恢复该库残留的 WAL。生产在 `VaultixApplication.onCreate` 显式启动一次。
     */
    fun startWalRecoveryObserver(): Job = walScope.launch {
        var known: Set<String> = emptySet()
        Kdbx.sessionRevision().collect {
            val now = Kdbx.unlockedIds()
            val newly = now - known
            known = now
            newly.forEach { id ->
                launch {
                    runCatching { recoverWalForVault(id) }
                        .onFailure { err ->
                            if (err !is CancellationException) {
                                VaultixLog.w(TAG, err) { "WAL 解锁恢复异常（不中断其它库）" }
                            }
                        }
                }
            }
        }
    }

    /**
     * `KdbxFailure` → 给用户看的异常。
     *
     * ⚠️ 用它自己的 `message`：那些话是各层**专门写给人看的**
     * （"请先解锁该密码库" / "目标条目或分组不存在，未做任何改动"），
     * 换成通用文案会把"该做什么"这条信息抹掉。
     */
    private fun Throwable.toUserFacing(): Throwable =
        if (this is KdbxFailure) IllegalStateException(message, this) else this
}

/**
 * KDBX 库**支持**的条目类型（11-07：五类全开）。
 *
 * 与 `KdbxItemMapper.toVaultItem` 的产出集、`ui/common/ItemTypePolicy.kt` 的
 * 表单可选集三处同源。用 `entries.toSet()` 而不是手写名单：新增类型时不会
 * 出现"mapper 能读、仓储拒收"的漂移（A3 时代正是手写名单漏了三类）。
 */
internal val KDBX_SUPPORTED_TYPES: Set<VaultItemType> = VaultItemType.entries.toSet()

/**
 * 类型的中文名（只给 [requireSupportedType] 的拒绝文案用）。
 *
 * ⚠️ data 层够不到 `R.string`，且这里的文案**不面向最终用户**——
 * 它沿 `Result.failure` 一路上浮，最终由 UI 层决定怎么呈现
 * （与 [KdbxFailure] 的 message 同款处理，见 [toUserFacing] 的 KDoc）。
 */
private fun VaultItemType.displayName(): String = when (this) {
    VaultItemType.Login -> "登录"
    VaultItemType.SecureNote -> "安全笔记"
    VaultItemType.Card -> "银行卡"
    VaultItemType.Identity -> "身份信息"
    VaultItemType.SshKey -> "SSH 密钥"
}

/** 写回链路日志（11-07）：只记字节数与阶段名，绝不记条目内容。 */
private const val TAG = "VaultixKdbxWrite"
private const val MAX_WAL_FLUSH_ROUNDS = 12
private const val MAX_AUTO_RETRY_COUNT = 3
private const val WAL_RETRY_DELAY_MS = 1_500L

/** 诊断日志里的指纹前缀长度：取前 8 位足以区分版本，又不把整枚哈希写进日志。 */
private const val FINGERPRINT_PREVIEW_LENGTH = 8
