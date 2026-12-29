package io.vaultix.data.repository

import io.vaultix.common.TrashCleanupPolicy
import io.vaultix.common.logging.VaultixLog
import io.vaultix.crypto.SymmetricCryptoKey
import io.vaultix.data.bitwarden.attachment.BitwardenAttachmentUploader
import io.vaultix.data.bitwarden.di.BitwardenApiFactory
import io.vaultix.data.bitwarden.mapper.CipherMapper
import io.vaultix.data.bitwarden.model.AttachmentDto
import io.vaultix.data.bitwarden.model.CipherDto
import io.vaultix.data.bitwarden.model.toStoredCipherDto
import io.vaultix.data.bitwarden.sync.BitwardenSyncService
import io.vaultix.data.kdbx.Kdbx
import io.vaultix.database.dao.AtomicWriteDao
import io.vaultix.database.dao.CipherDao
import io.vaultix.database.dao.PendingOpDao
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.CipherEntity
import io.vaultix.database.entity.PendingOpEntity
import io.vaultix.database.entity.VaultEntity
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.ReadOnlyVaultException
import io.vaultix.domain.TrashEntry
import io.vaultix.domain.VaultSaveOutcome
import io.vaultix.model.VaultFido2Credential
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 条目读写实现。
 *
 * 读取链路：Room 密文快照（CipherDto JSON，EncString 字段）→ 会话密钥 → 明文
 * [VaultItem]。读侧解码跑在**不限并发的 `Dispatchers.Default`**（与 [kdbxItems] /
 * [kdbxTrash] 同款）：@CryptoDispatcher 只有 2 槽且被 KDF / 批量导出转换占用，
 * 读解密挂上去会被排队数秒（见 `.ai/SESSION-2026-12-20-part2.md` §6）。只在解锁会话内进行；
 * 损坏条目跳过，不拖垮整个列表。
 *
 * 写入链路：
 * - 新建：本地 uuid + 密文行（立即可见）→ pending_ops 入队 → 轻量推送；
 *   服务端分配新 id 时由 BitwardenSyncService.flushPending 重映射本地行；
 * - 更新：沿用原 id 覆盖密文行 → UPDATE 入队 → 轻量推送（PUT /ciphers/{id}）；
 * - 软删除：本地行标记 deletedDate（列表立即隐藏）→ SOFT_DELETE 入队 → 轻量推送。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ItemRepositoryImpl @Inject constructor(
    private val vaultDao: VaultDao,
    private val cipherDao: CipherDao,
    private val pendingOpDao: PendingOpDao,
    /**
     * 「本地行 + 入队」的**原子写**（2026-09-16 新增，2026-10-10 补齐删除型原语）。
     *
     * ⚠️ 凡是要同时改这两处的写路径，**必须**走它 —— 分开写一旦第二次失败，
     * 会留下「行在、队列不在」的中间态：该行不在 `pendingIds` 里，
     * 随后会被 `pruneRemovedRows` 当成"服务端已删"删掉（或按旧版覆盖）。
     *
     * ⚠️ 反向的「队列在、行不在」同样是缺口（永久删除会被服务端**拉回来**），
     * 所以删除路径走 `deleteCipherAndEnqueue` / `deleteCiphersAndEnqueue`。
     *
     * 📌 **2026-10-10 起，本类的全部 6 处写路径已收口到本 DAO**；
     *    `cipherDao` / `pendingOpDao` 在此**只用于读**（observe / get / getTrashByVault）。
     *    新增写路径时若绕开本 DAO，`AtomicWriteBoundaryTest` 会红。
     */
    private val atomicWriteDao: AtomicWriteDao,
    private val sessions: VaultSessionManager,
    private val mapper: CipherMapper,
    private val json: Json,
    private val syncService: BitwardenSyncService,
    /** KDBX 会话变化的可观察桥（读路径分流后靠它重新取内容；见 [KdbxSessionFlow]）。 */
    private val kdbxSessions: KdbxSessionFlow,
    /**
     * KDBX 的条目写回（2026-10-01，批次 W2）。
     *
     * ⚠️ 五个写方法**照例先分流**：读路径早就按 `kind` 分流了，而写路径当年没分流 ——
     * 那就是 `.ai/ISSUES.md` **#106**（在 KDBX 库新建条目写出一条 Room 孤儿行，
     * 用户看到"保存成功、条目却没出现"）。**判据：读分流了，写就必须同时分流。**
     */
    private val kdbxItemWrites: KdbxItemRepository,
    /** Bitwarden 附件下载编排（签名 URL 拉取 + 验 MAC + 解密，2026-10-21）。 */
    private val attachmentDownloader: io.vaultix.data.bitwarden.attachment.BitwardenAttachmentDownloader,
    /** Bitwarden 附件上传编排（P0 · 2026-11-28）。 */
    private val attachmentUploader: BitwardenAttachmentUploader,
    /** 删除走专用端点；与上传共用的按库 API 工厂。 */
    private val apiFactory: BitwardenApiFactory,
) : ItemRepository {

    // ---- 解密结果缓存（2026-09-29，对齐 Bitwarden decryptCipherListResultStateFlow）----

    /** 缓存流的驱动 scope（进程级；收集的执行线程由各段的 flowOn 决定）。 */
    private val shareScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * 全仓**唯一一份** `vaults` 表共享流（by lazy：绝不在构造函数订阅 `vaultDao`，保留单测后置打桩时序）。
     * 所有库的读流共用这一份上游，不再每个库各挂一遍 `vaultDao.observeAll()` Room 观察器。
     */
    private val vaultRowsShared: SharedFlow<List<VaultEntity>> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        vaultDao.observeAll().shareIn(shareScope, started = SharingStarted.Eagerly, replay = 1)
    }

    /**
     * 按库共享的明文列表热流注册表（R2-1，2026-12-29）：存活库保持 `Eagerly` 热流供自动填充秒读；
     * 库被移除时取消该库独立子 Job 并摘除缓存（旧 map 永不清理导致移除后订阅链永久驻留）。
     *
     * 同样 `by lazy` 到首次调用 [observeItems] 才实例化：对账协程开始收集时调用方已打好 DAO 桩。
     */
    private val itemFlowCache: SharedItemFlowCache<List<VaultItem>> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SharedItemFlowCache(
            parentScope = shareScope,
            liveIds = vaultRowsShared.map { rows -> rows.mapTo(mutableSetOf()) { it.id } },
            flowFactory = { id, entryScope -> observedItemsFlow(id, entryScope) },
        )
    }

    override fun observeItems(vaultId: String): Flow<List<VaultItem>> =
        itemFlowCache.observe(vaultId)

    /**
     * 锁态可用的「有没有条目」判定（自动填充空库抑制弹层用）。
     *
     * ⚠️ **绝不能复用 [observeItems]**：它故意在锁态发空列表（不泄密），拿它判空会把
     * 「有条目但锁着」误判成空库，直接吞掉合法的解锁入口。Bitwarden 库改数 Room 密文行；
     * KDBX 锁态内容只在内存会话里、无法从磁盘得知 ⇒ 返回 `true`（保守保留解锁入口）。
     */
    override suspend fun hasAnyItems(vaultId: String): Boolean {
        val kind = vaultDao.observeAll().first()
            .firstOrNull { it.id == vaultId }
            ?.kind
            ?.let(VaultKind::fromName)
            ?: VaultKind.BITWARDEN
        return if (kind == VaultKind.KDBX) {
            if (!Kdbx.isUnlocked(vaultId)) true
            else Kdbx.contentOf(vaultId)?.items?.isNotEmpty() == true
        } else {
            cipherDao.countActiveByVault(vaultId) > 0
        }
    }

    /**
     * [observeItems] 的原流（按 vaultId 缓存共享，2026-09-29）。
     *
     * ## 为什么要共享（对齐 Bitwarden `decryptCipherListResultStateFlow`）
     *
     * 原实现是冷流：**每个新订阅者**都从头跑一遍「Room 密文行 → 全量解密」。
     * 自动填充的取数是 `observeItems(vaultId).first()` —— 每次聚焦输入框都是
     * 一个全新订阅 ⇒ 几百条目的 JSON 解析 + AES-GCM 解密每次重跑一遍
     * （真机 219 条实测可观），这正是「填充框弹条目不够及时」的组成部分。
     * Bitwarden 的 autofill（`AutofillCipherProviderImpl`）取的是 repository 的
     * 解密 StateFlow 现成值，纯内存过滤。
     *
     * ## 失效语义（不需要手动失效）
     *
     * - 密文行变化 ⇒ Room invalidation 重发 ⇒ 重新解密；
     * - 解锁状态变化 ⇒ `sessions.unlockedIds` 重发 ⇒ 锁库瞬间列表归
     *   `emptyList()`（内存里的明文随之失引用，可被 GC —— 不存在「锁了还
     *   持有明文」的窗口）；
     * - [decodeAll] 的「全失败 ⇒ 作废会话」副作用保持原位。
     *
     * ## 为什么 Eagerly 而不是 WhileSubscribed
     *
     * autofill 场景恰恰发生在**没有任何 UI 订阅**的时候（主界面在后台 /
     * 进程只被 autofill 拉起）—— WhileSubscribed 断流后超时即丢缓存，
     * 填充每次都撞冷启动解密。Eagerly 的代价（解锁期间明文列表常驻内存）
     * 与 Bitwarden 解锁后全量持有 CipherView 同一取舍，且锁库即清（见上）。
     */
    private fun observedItemsFlow(vaultId: String, entryScope: CoroutineScope): SharedFlow<List<VaultItem>> =
        vaultRowsShared
            .map { vaults -> VaultKind.fromName(vaults.firstOrNull { it.id == vaultId }?.kind) }
            .distinctUntilChanged()
            .flatMapLatest { kind ->
                if (kind == VaultKind.KDBX) {
                    kdbxItems(vaultId)
                } else {
                    observeState(vaultId, cipherDao.observeByVault(vaultId))
                }
            }
            .shareIn(entryScope, started = SharingStarted.Eagerly, replay = 1)

    /**
     * KDBX 库的回收站流（施工单 S5）。
     *
     * 与 [kdbxItems] 同一套触发机制（会话 bump ⇒ 重读），因为 KDBX 的会话是纯内存结构。
     *
     * ⚠️ [TrashEntry.deletedDate] 取的是**最后修改时间**：KDBX 没有独立的删除时间
     * （详见 `KdbxTrashItem` 的 KDoc）。这里如实转换，不补默认值 ——
     * 条目没有 `<Times>` 时就是 `null`，UI 不显示倒计时而不是显示一个编出来的日期。
     */
    private fun kdbxTrash(vaultId: String): Flow<List<TrashEntry>> =
        kdbxSessions.asSignalFor(vaultId)
            .map {
                Kdbx.contentOf(vaultId)?.trashItems.orEmpty().map { trash ->
                    TrashEntry(
                        item = trash.item,
                        deletedDate = trash.lastModifiedAtMillis?.let { Instant.ofEpochMilli(it).toString() },
                    )
                }
            }
            .distinctUntilChanged()
            // ⚠️ 2026-11-08 真机：这里只读**已映射好的内存会话**，不做任何加解密，
            //    却原先挂在 @CryptoDispatcher（Dispatchers.Default.limitedParallelism(2)，
            //    专供 Argon2id）上。写回编码 / 往返自检 / 后台上传解码一占满那 2 个槽，
            //    列表与回收站的读就排队 2~5 秒 ⇒ 「点删除后要等」「回收站要等」。
            //    ⇒ 改用不限并发的 Default，KDF 槽留给真正需要它的人。
            .flowOn(Dispatchers.Default)

    /**
     * KDBX 库的条目流。
     *
     * KDBX 会话是纯内存结构（没有可订阅的 Flow），所以用 [KdbxSessionFlow] 当触发器：
     * 解锁 / 锁定 / 移除库都会 bump 一次，届时重读会话即可。代价是**库内容在两次触发
     * 之间不变**（KDBX 阶段 A 是只读的，本来就不会变）。
     */
    private fun kdbxItems(vaultId: String): Flow<List<VaultItem>> =
        kdbxSessions.asSignalFor(vaultId)
            .map { Kdbx.contentOf(vaultId)?.items.orEmpty() }
            .distinctUntilChanged()
            // 同 [kdbxTrash]：纯内存映射不该与 KDF 抢 limitedParallelism(2) 的槽位。
            .flowOn(Dispatchers.Default)

    override fun observeTrash(vaultId: String): Flow<List<TrashEntry>> =
        vaultDao.observeAll()
            .map { vaults -> VaultKind.fromName(vaults.firstOrNull { it.id == vaultId }?.kind) }
            .distinctUntilChanged()
            .flatMapLatest { kind ->
                // KDBX：回收站 = `meta.recycleBinUuid` 那棵子树（施工单 S5）。
                // 阶段 A 这里恒定返回空列表（占位），**删掉的条目在回收站页看不见**；
                // 现在映射真数据 —— 读方向的识别早在 `toMappedContent` 里就有了。
                if (kind == VaultKind.KDBX) {
                    kdbxTrash(vaultId)
                } else {
                    combine(
                        cipherDao.observeTrashByVault(vaultId),
                        sessions.unlockedIds,
                    ) { rows, unlocked -> rows to (vaultId in unlocked) }
                        .map { (rows, isUnlocked) ->
                            if (!isUnlocked) emptyList() else decodeTrashRows(vaultId, rows)
                        }
                        // 读侧解码不与该 2 槽的 KDF / 批量加解密互相排队（见 [observeState]）。
                        .flowOn(Dispatchers.Default)
                }
            }

    /**
     * 单条目流（详情页）。
     *
     * ## 首帧不能是 null 这条约束的历史（2026-10-22 → 2026-11-09 修订）
     *
     * `vaultDao.observeAll()` 是**上游的前置条件**（`flatMapLatest` 要先知道库类型）：
     * Room 流要跑一次首次查询才发值，在这之前下游连条目行流都不会订阅。
     *
     * 2026-10-22 为此加过 `.onStart { emit(null) }`，让下游立刻订阅 —— 对
     * **Bitwarden 库**确实有效（`kind == null` 与 Bitwarden 走同一条分支，
     * 行流提前订阅，真实数据先到）。
     *
     * ⚠️ 但它对 **KDBX 库是有害的**：`null != KDBX` ⇒ 首帧掉进 Bitwarden 分支
     * （`cipherDao.observe` + `observeState` 各跑一遍），几十毫秒后才知道真实
     * 类型、切回来重跑。真机表现就是「点进 KDBX 条目先闪一帧转圈」
     * （用户 2026-11-09 录屏慢放抓到的那一帧）。
     * 它还让 `.first()` 的调用方（`PasskeyGetActivity` / `PasswordGetActivity`）
     * 拿到**人造的 null**，被读成「条目不存在」。
     *
     * ⇒ 2026-11-09 删掉 `onStart`：让流在拿到真实 kind 前**不发射**。
     *   代价是 Bitwarden 详情页多等一次 Room 首帧（约 15ms）；
     *   收益是 KDBX 不再走错分支，且不再有假 null。
     *   配合消费方的 `itemLoaded`（区分"还不知道"与"确认不存在"），
     *   以及 UI 侧 120ms 的转圈延迟（`DETAIL_PROGRESS_DELAY_MS`），
     *   这段窗口在视觉上不再可见。
     */
    override fun observeItem(vaultId: String, itemId: String): Flow<VaultItem?> =
        vaultDao.observeAll()
            .map { vaults -> VaultKind.fromName(vaults.firstOrNull { it.id == vaultId }?.kind) }
            // ★ 2026-11-09：原来这里有一行 `.onStart { emit(null) }`，**已删**，理由见上方 KDoc。
            .distinctUntilChanged()
            .flatMapLatest { kind ->
                if (kind == VaultKind.KDBX) {
                    return@flatMapLatest kdbxItems(vaultId).map { items ->
                        items.firstOrNull { it.id == itemId }
                    }
                }
                val single = cipherDao.observe(itemId).map { row ->
                    // 已删除（含回收站状态）在详情语义里视同不存在 → 返回 null 触发「条目不存在」
                    if (row == null || row.deletedDate != null) emptyList() else listOf(row)
                }
                observeState(vaultId, single).map { list -> list.firstOrNull() }
            }

    override fun observeSyncStates(vaultId: String): Flow<Map<String, Boolean>> =
        vaultDao.observeAll()
            .map { vaults -> VaultKind.fromName(vaults.firstOrNull { it.id == vaultId }?.kind) }
            .distinctUntilChanged()
            .flatMapLatest { kind ->
                if (kind == VaultKind.KDBX) {
                    // KDBX 没有「云端」这一层（文件即存储）⇒ 恒空 map，UI 因而不画云图标。
                    flowOf(emptyMap())
                } else {
                    pendingOpDao.observeItemLevelIds(vaultId).map { pending ->
                        // 键存在 = 已同步；待推送的 id **不入 map**，读侧 default 到 true，
                        // 于是这里只需列出「未同步」的那批。
                        pending.associateWith { false }
                    }
                }
            }

    override suspend fun createItem(vaultId: String, item: VaultItem): Result<VaultSaveOutcome> =
        runCatching {
            // KDBX 走**完全另一套存储**（内存会话 + kdbx 文件），见 [KdbxItemRepository]。
            if (isKdbx(vaultId)) return@runCatching kdbxItemWrites.create(vaultId, item).getOrThrow()
            val key = sessions.keyOf(vaultId) ?: error("库未解锁，无法保存：$vaultId")

            val localId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val request = mapper.toRequest(item.copy(id = localId), key)
            val dto = request.toStoredCipherDto(
                id = localId,
                revisionDate = "",
                // M3：导入的条目带着源文件的创建/修改时间；新建 API 不收时间，
                // 先落在本地 DTO（修改时间走 vaultixLocalRevisionDate，不参与冲突检测）。
                localCreationAtMs = item.createdAt,
                localUpdatedAtMs = item.updatedAt,
            )

            // ★ 落库 + 入队必须**原子**（见 AtomicWriteDao 的 KDoc）：
            //   分开写时若第二次失败，会留下「行在、队列不在」的中间态，
            //   该行随后会被 pruneRemovedRows 当成"服务端已删"而删掉。
            //   行落库让列表立即可见（离线也安全）；队列是推送凭据。
            atomicWriteDao.upsertCipherAndEnqueue(
                row = CipherEntity(
                    id = localId,
                    vaultId = vaultId,
                    type = request.type,
                    encryptedPayload = json.encodeToString(dto),
                    revisionDate = "",
                    deletedDate = null,
                    folderId = null,
                    favorite = request.favorite,
                ),
                op = PendingOpEntity(
                    vaultId = vaultId,
                    cipherId = localId,
                    op = OP_CREATE,
                    payload = json.encodeToString(request),
                    createdAt = now,
                ),
            )

            flushAfterLocalWrite(vaultId, createdCipherId = localId)
        }

    override suspend fun updateItem(vaultId: String, item: VaultItem): Result<VaultSaveOutcome> =
        runCatching {
            // KDBX 走**完全另一套存储**（内存会话 + kdbx 文件），见 [KdbxItemRepository]。
            if (isKdbx(vaultId)) return@runCatching kdbxItemWrites.update(vaultId, item).getOrThrow()
            val key = sessions.keyOf(vaultId) ?: error("库未解锁，无法保存：$vaultId")
            val existing = cipherDao.get(item.id) ?: error("条目不存在：${item.id}")
            require(existing.vaultId == vaultId) { "条目不属于该库：${item.id}" }
            require(existing.deletedDate == null) { "条目已在回收站，无法编辑：${item.id}" }
            // 类型守恒：领域类型必须与服务端类型一致（未知类型不映射到 Login，
            // 宁可不编辑也不发生 type 漂移 / 载荷重写）
            require(existing.type == mapper.serverTypeOf(item.type)) {
                "该类型条目的编辑暂不支持（服务端 type=${existing.type}），已停止保存以防数据丢失"
            }

            // 合并更新：只覆盖可编辑明文段，uri/totp/card/identity 等未编辑段沿用原密文。
            // ⚠️ 这里**不要**用 `existing.folderId/favorite` 覆盖 —— mapper.toUpdateRequest
            // 已按「表单意图」写入这两个字段（2026-09-08 专门修过），在调用方再 copy 一次
            // 等于把该修复抵消掉：用户在编辑页改了文件夹/收藏，保存后被静默回退（表现为
            // 「勾了收藏、选了文件夹，退出再进又变回去了」）。
            val stored = runCatching { json.decodeFromString<CipherDto>(existing.encryptedPayload) }
                .getOrElse { error("本地密文损坏，无法编辑：${item.id}") }
            val request = mapper.toUpdateRequest(item, stored, key)
            // ⚠️ `previous = stored` **不能省**：请求体里没有 organizationId /
            //    passwordHistory / creationDate / attachments / key 这些字段，
            //    不把改动前的那一行递进去，一次普通的编辑就会把它们静默抹掉
            //    （详见 `toStoredCipherDto` 的 KDoc —— 组织条目会本地降级为个人条目）。
            val dto = request.toStoredCipherDto(
                id = existing.id,
                revisionDate = existing.revisionDate,
                previous = stored,
            )

            // ★ 原子写（同 CREATE）。UPDATE 尤其要紧：若只写了行却漏了队列，
            //   该行不在 `pendingIds` 里，下次同步会拿服务端旧版本**覆盖**这次编辑
            //   —— 用户会看到"改完又变回去了"。
            //   本地行同样按表单意图落库（此前 favorite 写的是 existing.favorite，同样是回退）。
            atomicWriteDao.upsertCipherAndEnqueue(
                row = existing.copy(
                    type = request.type,
                    encryptedPayload = json.encodeToString(dto),
                    favorite = item.favorite,
                    folderId = item.folderId,
                ),
                op = PendingOpEntity(
                    vaultId = vaultId,
                    cipherId = existing.id,
                    op = OP_UPDATE,
                    payload = json.encodeToString(request),
                    createdAt = System.currentTimeMillis(),
                ),
            )

            flushAfterLocalWrite(vaultId)
        }

    override suspend fun softDeleteItem(vaultId: String, itemId: String): Result<VaultSaveOutcome> =
        runCatching {
            // KDBX 走**完全另一套存储**（内存会话 + kdbx 文件），见 [KdbxItemRepository]。
            if (isKdbx(vaultId)) return@runCatching kdbxItemWrites.softDelete(vaultId, itemId).getOrThrow()
            val existing = cipherDao.get(itemId) ?: error("条目不存在：$itemId")
            require(existing.vaultId == vaultId) { "条目不属于该库：$itemId" }

            // ★ 原子写（同 CREATE/UPDATE）。软删除若只标了本地行却没入队，
            //   该行会被服务端版本**复活**（删除静默失效）。
            //   本地立即标记删除：列表查询（deletedDate IS NULL）随之隐藏。
            atomicWriteDao.upsertCipherAndEnqueue(
                row = existing.copy(deletedDate = Instant.now().toString()),
                op = PendingOpEntity(
                    vaultId = vaultId,
                    cipherId = itemId,
                    op = OP_SOFT_DELETE,
                    payload = null,
                    createdAt = System.currentTimeMillis(),
                ),
            )

            flushAfterLocalWrite(vaultId)
        }

    override suspend fun restoreItem(vaultId: String, itemId: String): Result<VaultSaveOutcome> =
        runCatching {
            // KDBX 走**完全另一套存储**（内存会话 + kdbx 文件），见 [KdbxItemRepository]。
            if (isKdbx(vaultId)) return@runCatching kdbxItemWrites.restore(vaultId, itemId).getOrThrow()
            val existing = cipherDao.get(itemId) ?: error("条目不存在：$itemId")
            require(existing.vaultId == vaultId) { "条目不属于该库：$itemId" }
            requireNotNull(existing.deletedDate) { "条目不在回收站中：$itemId" }

            // ★ 清 deletedDate + 入队 OP_RESTORE 必须**原子**（走 AtomicWriteDao）：
            //   若「行已清标记、队列没记」，下次同步 `persistCiphers` 会用服务端旧版
            //   （仍带 deletedDate）覆盖它 ⇒ 条目**再次被打回回收站**，
            //   而用户看到的是"恢复成功"。这正是 AtomicWriteDao KDoc 里
            //   "软删除的条目则会被服务端版本复活" 的镜像场景。
            atomicWriteDao.upsertCipherAndEnqueue(
                row = existing.copy(deletedDate = null),
                op = PendingOpEntity(
                    vaultId = vaultId,
                    cipherId = itemId,
                    op = OP_RESTORE,
                    payload = null,
                    createdAt = System.currentTimeMillis(),
                ),
            )

            flushAfterLocalWrite(vaultId)
        }

    override suspend fun permanentDeleteItem(vaultId: String, itemId: String): Result<VaultSaveOutcome> =
        runCatching {
            // KDBX 走**完全另一套存储**（内存会话 + kdbx 文件），见 [KdbxItemRepository]。
            if (isKdbx(vaultId)) return@runCatching kdbxItemWrites.permanentDelete(vaultId, itemId).getOrThrow()
            val existing = cipherDao.get(itemId) ?: error("条目不存在：$itemId")
            require(existing.vaultId == vaultId) { "条目不属于该库：$itemId" }
            requireNotNull(existing.deletedDate) { "条目不在回收站中，无法永久删除：$itemId" }

            // ★ 删行 + 入队必须**原子**（走 AtomicWriteDao）：若「行删了、队列没记」，
            //   服务端会保留该条目，下次同步又把它**拉回来**（用户以为永久删了却复活）。
            //   服务端已不存在（404）时由 flush 弃单（防毒丸）。
            atomicWriteDao.deleteCipherAndEnqueue(
                cipherId = itemId,
                op = PendingOpEntity(
                    vaultId = vaultId,
                    cipherId = itemId,
                    op = OP_DELETE,
                    payload = null,
                    createdAt = System.currentTimeMillis(),
                ),
            )

            flushAfterLocalWrite(vaultId)
        }

    override suspend fun cleanupExpiredTrash(vaultId: String, autoDeleteDays: Int): Int {
        if (!TrashCleanupPolicy.shouldAutoCleanup(autoDeleteDays)) return 0
        return runCatching {
            // ⚠️ KDBX 库必须在这里就拦住，不能"反正也查不到东西"就算了：
            //   若历史上已经留下过孤儿行（#106 修之前产生的），本方法会**查到它们**
            //   并给一个 KDBX 库入队 DELETE ⇒ 队列里躺下永不推送的毒丸
            //   （`flushAfterLocalWrite` 对非 Bitwarden 库恒返回 Queued，没人会消费它）。
            //   拒绝后由 `getOrDefault(0)` 兜成 0 —— 与「清理失败静默」的既有约定一致。
            requireNotKdbx(vaultId, KDBX_TRASH_CLEANUP_REASON)
            val now = System.currentTimeMillis()
            val expired = cipherDao.getTrashByVault(vaultId)
                .filter { row ->
                    val deleted = row.deletedDate
                    deleted != null && TrashCleanupPolicy.isExpired(deleted, now, autoDeleteDays)
                }
            if (expired.isEmpty()) return@runCatching 0

            // 与 permanentDeleteItem 同口径，且同样必须**原子**：
            // DELETE 入队与删本地行要么都成，要么都不成（走 AtomicWriteDao）；
            // 整批包在同一个事务里，避免"清到一半崩了"留下半清理状态。
            val createdAt = System.currentTimeMillis()
            atomicWriteDao.deleteCiphersAndEnqueue(
                ids = expired.map { it.id },
                ops = expired.map { row ->
                    PendingOpEntity(
                        vaultId = vaultId,
                        cipherId = row.id,
                        op = OP_DELETE,
                        payload = null,
                        createdAt = createdAt,
                    )
                },
            )

            flushAfterLocalWrite(vaultId)
            expired.size
        }.getOrDefault(0)
    }

    override suspend fun updateFido2Credentials(
        vaultId: String,
        itemId: String,
        credentials: List<VaultFido2Credential>,
    ): Result<VaultSaveOutcome> = runCatching {
        // 「库已解锁」前置校验：两种会话模型各问各的（Bitwarden = 内存密钥；
        // KDBX = 内存整库会话）。未解锁直接失败，避免走到 loadItem 才报一个
        // 与真实原因无关的「条目不存在」——KDBX 条目不在 Room，未解锁时
        // loadItem 必然返回 null（2026-10-13 起 KDBX 也支持写通行密钥）。
        require(sessions.isUnlocked(vaultId) || Kdbx.isUnlocked(vaultId)) {
            "库未解锁，无法保存：$vaultId"
        }
        val item = loadItem(vaultId, itemId) ?: error("条目不存在：$itemId")
        // 通行密钥只挂登录条目（两个库同一口径）。KDBX 条目只可能是
        // Login / SecureNote，安全笔记天然被这条拦下。
        require(item.type == VaultItemType.Login) {
            "通行密钥只能绑定到登录（密码）条目，无法保存到类型 ${item.type} 的条目"
        }
        // 整体替换该登录条目的通行密钥集合。写回时 CipherMapper 按 credentialId
        // **保留未改动条目的服务端原密文**（绝不重加密），只有新增条目才加密 ——
        // 否则会把服务端已存的私钥材料（keyValue）覆写成 null（P0，不可逆）。
        // KDBX 侧同一语义由 `KdbxItemWriter.applyPasskeys` 承担（W2，私钥强制
        // `EntryValue.Encrypted`），updateItem 的分流会把本调用送到那一侧。
        updateItem(vaultId, item.copy(fido2Credentials = credentials)).getOrThrow()
    }

    override suspend fun removeFido2Credential(
        vaultId: String,
        itemId: String,
        credentialId: String,
    ): Result<VaultSaveOutcome> = runCatching {
        // ⚠️ 解锁校验必须在自己这一层：否则会先走到 `loadItem` —— 它查的是 Room，
        //   KDBX 条目不在 Room ⇒ 返回 null ⇒ 报出**「条目不存在」这个与真实原因无关**的错误。
        require(sessions.isUnlocked(vaultId) || Kdbx.isUnlocked(vaultId)) {
            "库未解锁，无法保存：$vaultId"
        }
        val item = loadItem(vaultId, itemId) ?: error("条目不存在：$itemId")
        val remaining = item.fido2Credentials.filter { it.credentialId != credentialId }
        updateFido2Credentials(vaultId, itemId, remaining).getOrThrow()
    }

    override suspend fun downloadAttachment(
        vaultId: String,
        itemId: String,
        attachmentId: String,
        sink: java.io.OutputStream,
    ): Result<Long> = runCatching {
        // KDBX 分流（P1 · 2026-11-28）：走 kotpass 0.13.0 公开 binary API 现取明文。
        if (isKdbx(vaultId)) {
            require(Kdbx.isUnlocked(vaultId)) { "KDBX 库未解锁，无法导出附件：$vaultId" }
            val bytes = Kdbx.attachmentBytes(vaultId, attachmentId)
                ?: error("附件不存在或已被清理：$attachmentId")
            sink.write(bytes)
            bytes.fill(0)
            return@runCatching bytes.size.toLong()
        }
        require(sessions.isUnlocked(vaultId)) { "库未解锁，无法下载附件：$vaultId" }
        val row = vaultDao.get(vaultId)
        val server = row?.origin
            ?.takeIf { VaultKind.fromName(row.kind) == VaultKind.BITWARDEN }
            ?: error("只有 Bitwarden 库支持联网下载附件")
        val dto = cipherDao.get(itemId)?.encryptedPayload
            ?.let { payload -> runCatching { json.decodeFromString<CipherDto>(payload) }.getOrNull() }
            ?: error("条目不存在或密文无法解析：$itemId")
        val accountKey = sessions.keyOf(vaultId) ?: error("库未解锁：$vaultId")
        // 与字段解密同构的回退顺序：条目密钥优先 → 账号密钥。
        val candidates = listOfNotNull(mapper.resolveItemKey(dto, accountKey), accountKey)
        val wrappedKey = dto.attachments.firstOrNull { it.id == attachmentId }?.key
        attachmentDownloader
            .downloadTo(server, itemId, attachmentId, wrappedKey, candidates, sink)
            .getOrThrow()
    }

    override suspend fun addAttachment(
        vaultId: String,
        itemId: String,
        fileName: String,
        plain: ByteArray,
    ): Result<Unit> = runCatching {
        // KDBX 走内存会话 + kdbx 文件，与 Bitwarden 的 Room 密文行完全是两套存储。
        if (isKdbx(vaultId)) {
            require(Kdbx.isUnlocked(vaultId)) { "KDBX 库未解锁，无法新增附件：$vaultId" }
            kdbxItemWrites.addAttachment(vaultId, itemId, fileName, plain).getOrThrow()
            return@runCatching
        }
        require(sessions.isUnlocked(vaultId)) { "库未解锁，无法上传附件：$vaultId" }
        val row = vaultDao.get(vaultId) ?: error("库不存在：$vaultId")
        val server = row.origin
            .takeIf { VaultKind.fromName(row.kind) == VaultKind.BITWARDEN }
            ?: error("只有 Bitwarden 库支持上传附件")
        val existing = cipherDao.get(itemId) ?: error("条目不存在：$itemId")
        val dto = runCatching { json.decodeFromString<CipherDto>(existing.encryptedPayload) }
            .getOrElse { error("条目密文损坏，无法上传附件：$itemId") }
        val accountKey = sessions.keyOf(vaultId) ?: error("库未解锁：$vaultId")
        // 与字段解密同构：条目独立密钥优先，没有就用账号密钥包裹新附件密钥。
        val wrappingKey = mapper.resolveItemKey(dto, accountKey) ?: accountKey
        val uploaded = attachmentUploader
            .upload(server, itemId, fileName, plain, wrappingKey)
            .getOrThrow()
        // ★ 用响应的 cipherResponse 更新本地列表；响应没给就按官方格式兜底构造一条。
        //   **绝不**把附件塞进 toUpdateRequest() 走普通写回（整体替换语义会覆盖）。
        val attachments = uploaded.attachments.ifEmpty {
            dto.attachments + AttachmentDto(
                id = uploaded.attachmentId,
                fileName = uploaded.encryptedFileName,
                size = uploaded.encryptedSize,
                key = uploaded.wrappedKey,
            )
        }
        atomicWriteDao.upsertCipherLocalOnly(
            existing.copy(encryptedPayload = json.encodeToString(dto.copy(attachments = attachments))),
        )
    }

    override suspend fun removeAttachment(
        vaultId: String,
        itemId: String,
        attachmentId: String,
    ): Result<Unit> = runCatching {
        if (isKdbx(vaultId)) {
            require(Kdbx.isUnlocked(vaultId)) { "KDBX 库未解锁，无法删除附件：$vaultId" }
            kdbxItemWrites.removeAttachment(vaultId, itemId, attachmentId).getOrThrow()
            return@runCatching
        }
        require(sessions.isUnlocked(vaultId)) { "库未解锁，无法删除附件：$vaultId" }
        val row = vaultDao.get(vaultId) ?: error("库不存在：$vaultId")
        val server = row.origin
            .takeIf { VaultKind.fromName(row.kind) == VaultKind.BITWARDEN }
            ?: error("只有 Bitwarden 库支持删除附件")
        val response = apiFactory.vault(server).deleteAttachment(itemId, attachmentId)
        // 404 = 服务端已不存在，视同成功（与 bastion 参考一致）。
        require(response.code() in ATTACHMENT_DELETE_OK_CODES) { "附件删除失败：HTTP ${response.code()}" }
        val existing = cipherDao.get(itemId) ?: return@runCatching
        val dto = runCatching { json.decodeFromString<CipherDto>(existing.encryptedPayload) }
            .getOrElse { return@runCatching }
        atomicWriteDao.upsertCipherLocalOnly(
            existing.copy(
                encryptedPayload = json.encodeToString(
                    dto.copy(attachments = dto.attachments.filterNot { it.id == attachmentId }),
                ),
            ),
        )
    }

    /**
     * 解码单条密文行为明文领域模型（删除态/未解锁返回 null）。
     *
     * KDBX 分支（2026-10-13）：条目活在内存会话里，回收站条目在 `trashItems` 中
     * ⇒ `items` 里取不到即为「不存在/已删除」，与 Bitwarden 侧
     * 「deletedDate 视同不存在」同口径。
     */
    private suspend fun loadItem(vaultId: String, itemId: String): VaultItem? {
        if (isKdbx(vaultId)) {
            return Kdbx.contentOf(vaultId)?.items?.firstOrNull { it.id == itemId }
        }
        val row = cipherDao.get(itemId) ?: return null
        if (row.deletedDate != null) return null
        val key = sessions.keyOf(vaultId) ?: return null
        return runCatching { json.decodeFromString<CipherDto>(row.encryptedPayload) }
            .getOrNull()
            ?.let { mapper.toDomain(it, key) }
    }

    // ---- 内部 ----

    /** Room 密文行流 + 解锁状态 → 已解密明文列表流（在 `Dispatchers.Default` 上增量解码）。 */
    private fun observeState(vaultId: String, source: Flow<List<CipherEntity>>): Flow<List<VaultItem>> {
        // ⚠️ 与这条流同生共死（单收集器串行访问，用普通 Map 即可）：行密文没变就复用
        //    已解密的 VaultItem 实例，避免每次 Room 失效都把整库重跑一遍 JSON 解析 +
        //    逐字段 AES 解密。写入 / 同步 / 软删只重解真正变化的行；复用的同一个实例
        //    也让 Compose 跳过未变行（不需要额外的稳定性标注）。
        //    锁库（!isUnlocked）、空库、换密钥时都必须清空缓存，明文不留存。
        val cache = DecodedRowsCache()
        return combine(source, sessions.unlockedIds) { rows, unlocked ->
            rows to (vaultId in unlocked)
        }
            .map { (rows, isUnlocked) ->
                if (!isUnlocked) {
                    cache.clear()
                    emptyList()
                } else {
                    decodeAll(vaultId, rows, cache)
                }
            }
            // 纯 AES 解密不该挂 @CryptoDispatcher（limitedParallelism(2)）：那只为限 Argon2id
            // 内存峰值；导出 / 转换的秒级任务占槽时，列表刷新与自动填充解密会被排在其后。
            .flowOn(Dispatchers.Default)
    }

    /**
     * [observeState] 的增量解码缓存：行 id → (密文快照, 解密结果 / null = 坏行)。
     *
     * - 只由单条流的单个收集器串行访问，不需要并发容器；
     * - [key] 用引用比较：换密钥（重新解锁注册了新密钥实例）时整表作废；
     * - 每次解码按当前行 id 裁剪，已删 / 入回收站 / 清库的行不再占着明文。
     */
    private class DecodedRowsCache {
        private val entries = HashMap<String, CachedRow>()
        private var key: SymmetricCryptoKey? = null

        fun clear() {
            entries.clear()
            key = null
        }

        fun decode(
            rows: List<CipherEntity>,
            key: SymmetricCryptoKey,
            decode: (CipherEntity) -> VaultItem?,
        ): List<VaultItem> {
            if (this.key !== key) {
                entries.clear()
                this.key = key
            }
            val out = ArrayList<VaultItem>(rows.size)
            val liveIds = HashSet<String>(rows.size)
            for (row in rows) {
                liveIds += row.id
                val cached = entries[row.id]
                val item = if (cached != null && cached.payload == row.encryptedPayload) {
                    cached.item
                } else {
                    decode(row).also { entries[row.id] = CachedRow(row.encryptedPayload, it) }
                }
                if (item != null) out += item
            }
            entries.keys.retainAll(liveIds)
            return out
        }

        private class CachedRow(val payload: String, val item: VaultItem?)
    }

    /**
     * 解密当前快照。
     *
     * ## ⚠️ ★ 「跳过个别坏行」与「整把密钥不对」必须分开（2026-09-17 真机实证）
     *
     * 原实现把两种失败**合并**成同一个结果（空列表）：
     * ```
     * rows.mapNotNull { runCatching { 解密 }.getOrNull() }   // 失败即跳过
     * ```
     * 密钥不对时**每一行都被跳过** ⇒ 返回空列表 ⇒ 用户看到「还没有保存的密码」，
     * 与"这个库真的是空的"**在界面上无法区分** —— 于是用户以为**数据丢了**。
     * （实测：库里有 218 条密文、归属与活跃库逐字一致；用指纹快速解锁进去是空的，
     *  改用主密码走联网登录后 218 条全部出现 ⇒ 差别只在**密钥对不对**。）
     *
     * ⇒ 判据：**有行、却一条都解不出来** = 密钥不可用，不是库空。
     *   处理：留一条日志，并**作废该库会话**（`lock`）—— 于是 `isUnlocked` 变 false，
     *   UI 落到解锁页，用户能用**主密码**重开（那才是能解出正确密钥的那条路）。
     *
     * ⚠️ 真·空库必须**提前返回**：不能因为"0 行"就判成密钥错，
     *    否则一个正常空库会变成"反复要求解锁"。
     * ⚠️ 只有**全部**失败才作废：个别行损坏（编码不兼容等）不该把整个会话打掉。
     */
    private suspend fun decodeAll(
        vaultId: String,
        rows: List<CipherEntity>,
        cache: DecodedRowsCache,
    ): List<VaultItem> {
        val key = sessions.keyOf(vaultId)
        if (key == null) {
            cache.clear()
            return emptyList()
        }
        // 真·空库：直接返回（见上，不能落到下面的"全部失败"判据里）；同时清空缓存。
        if (rows.isEmpty()) {
            cache.clear()
            return emptyList()
        }
        val decoded = cache.decode(rows, key) { row ->
            runCatching { json.decodeFromString<CipherDto>(row.encryptedPayload) }
                .getOrNull()
                ?.let { dto -> mapper.toDomain(dto, key) }
        }
        if (decoded.isEmpty()) {
            VaultixLog.d("VaultixItem") {
                "decodeAll: rows=${rows.size} 全部解密失败 ⇒ 会话密钥不可用，作废会话要求重新解锁"
            }
            sessions.lock(vaultId)
        }
        return decoded
    }

    /**
     * 解密回收站行（与 [decodeAll] 同口径），但保留行级 [CipherEntity.deletedDate]
     * 元数据（本地软删除只改列不重写密文，DTO 内的 deletedDate 不可靠）。
     */
    private suspend fun decodeTrashRows(vaultId: String, rows: List<CipherEntity>): List<TrashEntry> {
        val key = sessions.keyOf(vaultId) ?: return emptyList()
        return rows.mapNotNull { row ->
            val deleted = row.deletedDate ?: return@mapNotNull null
            runCatching { json.decodeFromString<CipherDto>(row.encryptedPayload) }
                .getOrNull()
                ?.let { dto -> mapper.toDomain(dto, key) }
                ?.let { item -> TrashEntry(item = item, deletedDate = deleted) }
        }
    }

    /** 这个库是不是 KDBX（读/写两侧分流的**唯一**判据，别在别处再抄一遍）。 */
    private suspend fun isKdbx(vaultId: String): Boolean =
        VaultKind.fromName(vaultDao.get(vaultId)?.kind) == VaultKind.KDBX

    /**
     * 「这个操作在 KDBX 库上**不支持**」的守卫。
     *
     * ## ⚠️ 2026-10-13 起它只剩一件事：旧孤儿行的回收站清理
     *
     * KDBX 的**条目**早已可以增删改（走 [KdbxItemRepository]），**通行密钥的写**
     * 也于 2026-10-13 放开（`updateFido2Credentials` / `removeFido2Credential`
     * 改走 KDBX 感知的 [loadItem] + `updateItem` 分流，写回由
     * `KdbxItemWriter.applyPasskeys` 承担，私钥强制受保护）。
     *
     * 剩下仍然拒绝的只有：
     * **旧孤儿行的回收站清理** —— #106 修之前留下的脏数据，不许再碰
     * （`cleanupExpiredTrash` 会**查到**它们并给一个 KDBX 库入队 DELETE
     * ⇒ 队列里躺下永不推送的毒丸：`flushAfterLocalWrite` 对非 Bitwarden 库恒 Queued、没人消费）。
     *
     * ⇒ **再往里加"因为 KDBX 所以拒绝"之前，先确认那件事真的不该支持。**
     *   这条守卫的历史名字是 requireWritable —— 那时的确是整个库都不可写（#106）。
     *
     * ⚠️ 每次**现查** `vaultDao.get` 而不是缓存 kind：与读路径「每次订阅重新解析种类」
     * 同一取向 —— 不引入第二份真相源（缓存一旦过期，闸就会漏）。
     */
    private suspend fun requireNotKdbx(vaultId: String, reason: String) {
        val kind = VaultKind.fromName(vaultDao.get(vaultId)?.kind)
        if (kind == VaultKind.KDBX) throw ReadOnlyVaultException(vaultId, reason)
    }

    /**
     * 写库完成后的轻量推送；非 Bitwarden 库（未来 KDBX）不入队推送逻辑。
     *
     * @param createdCipherId 仅新建路径传入：**用来识破"保存被服务端拒绝"**。
     *   `flushPending` 对 `OP_CREATE` 的确定性 4xx 会删掉本地临时行并弃单；
     *   此时若仍返回 [VaultSaveOutcome.Queued]，UI 会显示「已保存到本地」——
     *   而条目已经不存在（2026-10-28 修：静默丢数据）。
     *   判据取「行还在不在」：还在 = 只是没推上去（Queued）；没了 = 被拒绝（抛错）。
     */
    private suspend fun flushAfterLocalWrite(
        vaultId: String,
        createdCipherId: String? = null,
    ): VaultSaveOutcome {
        val row = vaultDao.get(vaultId)
        val server = row?.origin?.takeIf { VaultKind.fromName(row.kind) == VaultKind.BITWARDEN }
            ?: return VaultSaveOutcome.Queued
        val flush = syncService.flushPending(vaultId, server)
        if (flush.isSuccess) {
            // ★ #297（2026-11-16 真机）：写路径必须能自证"改动已上云"。
            //
            //   此前 `flushPending` 成功时**一条日志都没有**，于是用户日志里只剩
            //   `sync skipped: revision 未变` —— 分不清"改动压根没进队列"（写路径没跑）
            //   与"进了队列但被清掉"（推送路径丢了）。两种情况修法完全不同。
            //   这条与 `flushPending` 内的「待推送 N 条」「完成：N 条全部推送成功」
            //   串起来，日志就能证明一次编辑的完整去向了。
            VaultixLog.w(SYNC_TAG) { "本地写回完成并已推送：$vaultId 无待推送残留" }
            return VaultSaveOutcome.Synced
        }
        val error = flush.exceptionOrNull()
        // ★ #297：推送失败也必须留痕，且要说清"本地改动还在队列里"（不是丢了）。
        VaultixLog.w(SYNC_TAG) {
            "本地写回已落库，但推送失败（${error?.let { it::class.simpleName }}），" +
                "改动仍在队列等待重试"
        }
        if (createdCipherId != null && cipherDao.get(createdCipherId) == null) {
            throw IllegalStateException(
                "服务器拒绝了这次保存，条目未保存：${error?.message.orEmpty()}",
                error,
            )
        }
        return VaultSaveOutcome.Queued
    }

    private companion object {
        const val OP_CREATE = "CREATE"
        const val OP_UPDATE = "UPDATE"
        const val OP_SOFT_DELETE = "SOFT_DELETE"
        const val OP_RESTORE = "RESTORE"
        const val OP_DELETE = "DELETE"

        /** 附件删除的成功状态码：200 OK / 204 No Content / 404 已不存在（幂等）。 */
        val ATTACHMENT_DELETE_OK_CODES = setOf(200, 204, 404)
    }
}

/**
 * KDBX 库的回收站清理拒绝理由（2026-10-13：通行密钥写回已放开，
 * 这里只剩清理一件）。
 *
 * ⚠️ **会直接显示给用户**（`ReadOnlyVaultException.message` 走 `onFailure { error.message }`
 * 链路进 UI）⇒ 写成一句人话，而不是"不支持的操作"这种说了等于没说的台词。
 */
private const val KDBX_TRASH_CLEANUP_REASON =
    "KDBX 库的回收站由文件自身管理，不能按保留期自动清理"

/**
 * 写回与推送链路的日志 tag（#297）。
 *
 * 刻意与 `data:bitwarden` 的 `VaultixSync` **保持一致**，理由：排查"改动为什么没上云"
 * 时，用户只要 `adb logcat -s VaultixSync` 就能同时看到「保存入了什么队」与
 * 「推送推了什么」，两段日志在同一条时间线上 —— 分成两个 tag 反而要来回对时间。
 *
 * ⚠️ 只记 op 类型与条数，不记条目 id / 明文（`VaultixLog` 铁律）。
 */
private const val SYNC_TAG = "VaultixSync"
