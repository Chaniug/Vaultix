/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * KDBX 会话（M2 阶段 A：只读）的**对外门面**。
 *
 * 为什么单独一层门面（而不是把 `KdbxOpener` / `KdbxSessionStore` 直接 public）：
 *  1. 内部类型里握着 kotpass 的 `KeePassDatabase`（**整库明文**）——它不该出现在
 *     任何跨模块签名里，否则一次 `println(session)` 就可能把明文写进日志；
 *  2. 上层（data:repository）只需要三件事：**能开吗 / 打开后有什么 / 锁掉**；
 *  3. 阶段 B 的写回会在门面里补 `save(...)`，上层调用点不必再改。
 *
 * 安全约定（与 Bitwarden 侧一致）：解出来的明文只活在内存，锁库即丢弃，绝不落盘。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.kdbx

import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.modifiers.binaries
import io.vaultix.common.logging.VaultixLog
import okio.ByteString
import io.vaultix.model.VaultFolder
import io.vaultix.model.VaultItem
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 打开 KDBX 的失败原因（UI 据此给可执行文案）。 */
sealed interface KdbxOpenError {
    /** 文件不是 KDBX（选错文件 / 文件损坏）。 */
    data object NotKdbxFile : KdbxOpenError

    /**
     * 文件是**空的**（0 字节）—— 里面连文件头都没有。
     *
     * ## 为什么单独一支（2026-11-10）
     *
     * 用户真机：新建本地库 → 创建失败（见 `SafKdbxFileSource.write` 的冲突误报）→
     * 回头打开那个文件 → 界面报「该文件不是 KDBX 数据库」。**两句话都不算错，
     * 但没有一句说中"这个文件是上次失败的残骸"**，用户只能反复重试。
     *
     * 它的用户动作与 [NotKdbxFile] 不同：不是"重新选一个文件"，而是
     * "删掉它、重新新建"（甚至可能什么都不用做，重建会原地覆盖这个空壳）。
     *
     * ## 文案挂在类型上
     *
     * 沿用 [UnsupportedVersion.guidance] 的取向：本条错误有多个消费点
     * （`KdbxFailure` 的 message、`classifyKdbxError`、转换路径），
     * 各写一句必然漂移。**只留这一份**，谁要谁取。
     */
    data object EmptyFile : KdbxOpenError {
        /** 给用户的**下一步**：说明它是什么、该怎么办。 */
        val guidance: String
            get() = "这个文件是空的（0 字节），里面没有任何内容。" +
                "通常是上次新建没有完成留下的，直接删掉它、重新新建一个即可。"
    }

    /**
     * 文件声明的加密内存参数或块长度超出本机安全上限（派生 / 解码前主动拒绝）。
     *
     * 单独一支而不归 [InvalidCredentials]：它**不是密码错**——若报成密码错误，用户只会反复输对密码
     * 然后反复被告知密码不对。文案挂在类型上（同 [EmptyFile.guidance]），各消费点共用同一份。
     */
    data object ResourceLimitExceeded : KdbxOpenError {
        val guidance: String
            get() = "这个文件的加密参数超出本机安全内存上限，已为保护手机停止打开。" +
                "请用电脑上的 KeePassXC 打开该库，把加密内存参数（Argon2 内存）调低到 64 MB 左右后另存，再导入本机。"
    }

    /**
     * KDBX 版本不受支持。
     *
     * ⚠️ **2026-09-30 起这不再是"罕见的老文件"**：用户拍板本应用**只支持 KDBX 4.x**，
     * 于是**所有 3.1 库都会走到这里**（此前是能正常打开的）。见 `KdbxFormat.SUPPORTED_MAJOR`。
     */
    data class UnsupportedVersion(val version: String) : KdbxOpenError {
        /**
         * 给用户的**下一步** —— 只说"不支持的版本"等于把人堵死。
         *
         * ## 为什么文案放在错误类型上，而不是各个消费点各写一句
         *
         * 这个原因有**两个**消费点（`data:kdbx` 的 `KdbxFailure` 与
         * `data:repository` 的 `classifyKdbxError`）。此前两处各写一句，措辞已经漂了
         * （一处说"另存为 3.1 / 4.x"，另一处不说）—— 而 3.1 恰恰是本轮开始被拒绝的那个版本，
         * 那句提示会把用户**引向一个已经被拒的格式**。
         * ⇒ 文案只有一份，挂在类型上，谁要谁取。
         */
        val guidance: String
            get() = "这是 KDBX $version 格式，本应用只支持 4.x。" +
                "请先用 KeePassXC / KeePassDX 打开它并「另存为 KDBX 4」后，再重新导入。"
    }

    /** 密码 / keyfile 不正确（已尝试 [attempted] 种组合）。 */
    data class InvalidCredentials(val attempted: List<String>) : KdbxOpenError

    /** 文件读不到（URI 授权失效 / 文件被删除 / 存储不可用）。 */
    data class SourceUnavailable(val detail: String) : KdbxOpenError

    /** 其他异常（IO、损坏等），[detail] 为原始信息。 */
    data class Unknown(val detail: String) : KdbxOpenError

    /**
     * 库未解锁 —— 写回的**前提**不成立。
     *
     * 单独成一个原因而不是复用 [Unknown]：它的用户动作很明确
     * （「先解锁这个库」）而 [Unknown] 只能是「未知错误，重试看看」。
     */
    data object NotUnlocked : KdbxOpenError

    /**
     * ★ **远端的那份库用了另一组凭据**（2026-10-01，拉取路径）。
     *
     * 场景：另一台设备不仅改了内容，还改了这个库的**主密码或 keyfile**。
     * 此时本机手上这组凭据解不开远端字节 —— 这不是"用户输错了密码"。
     *
     * ## 为什么不能并入 [InvalidCredentials]
     *
     * 并入的话用户会看到「数据库密码或密钥文件不正确」，于是去怀疑一个
     * **他根本没输过、而且本来是对的**密码。真实情况是：远端的库变了密码，
     * 正确动作是「锁定这个库，用新密码重新解锁」，而不是重试。
     *
     * ⇒ 两种失败的**用户动作完全不同**，必须分开（与 [NotUnlocked] 同理）。
     */
    data object RemoteCredentialsMismatch : KdbxOpenError
}

/**
 * 一次成功打开的内容快照（**不含数据库本体**）。
 *
 * 刻意只暴露映射后的领域模型 + 诊断计数：调用方拿不到 `KeePassDatabase`，
 * 也就没有把明文整库传出去的可能。
 */
data class KdbxUnlockedContent(
    val items: List<VaultItem>,
    val folders: List<VaultFolder>,
    /** 回收站里的条目数（只想要个数时用；条目本身在 [trashItems]）。 */
    val recycleBinCount: Int,
    /**
     * 回收站子树里的条目（施工单 S5）：回收站页与"恢复"都靠它，此前恒为空列表
     * （阶段 A 的占位），导致**删掉的条目在回收站页看不见**。
     *
     * ⚠️ 每条带的 `lastModifiedAtMillis` 是**最后修改时间、不是删除时间**，
     * 详见 `KdbxTrashItem` 的 KDoc。
     */
    val trashItems: List<KdbxTrashItem> = emptyList(),
    /** 成功打开所用的凭据形态（诊断用；不含任何密钥material）。 */
    val credentialLabel: String,
)

/**
 * KDBX 引擎门面（阶段 A：只读）。
 *
 * 会话按 vaultId 存在内存里；[lock] 即丢弃（明文的可达路径随之中断）。
 *
 * ## ★ 库源只有一个入口：[KdbxFileSource]（2026-09-17 收口）
 *
 * 本文件曾经另有一个 `fun interface KdbxSource { fun read(sourceUri: String): ByteArray? }`，
 * 只服务读路径。它被**删除**了，原因不是"多余"，而是**它把来源压成了一个 SAF URI**：
 * 唯一实现是 `ContentResolver.openInputStream(Uri.parse(uri))` ⇒ 把 `"webdav:…"` /
 * `"onedrive:…"` 交给它必然读不到 ⇒ 网盘库**加不进来也解锁不了**（方案 §16.1）。
 *
 * ⚠️ **判据**：读路径按 `kind` 分流了，**写路径就必须同时分流** —— 反过来一样。
 * 只要还留着一个"只认 SAF"的读入口，那条路就一定会在某个新来源上失效，
 * 且失效方式是**静默读到 null**（不报错）。⇒ 所以宁可删掉，不留第二份真相。
 */
object Kdbx {
    /** 引擎标识（诊断日志用）。 */
    const val ENGINE_NAME: String = "kotpass"

    /** 诊断日志 tag（B1 验收埋点等，见 [unlock] 的耗时分解日志）。 */
    private const val TAG = "VaultixKdbx"

    /**
     * 每库一把写锁 —— **读-改-写必须原子**（2026-10-20 修掉的一处静默丢改动）。
     *
     * ## 不加锁时会发生什么（已用单测复现）
     *
     * [mutate] 的形状是 `get → 改 → put`。`KdbxSessionStore` 是 `ConcurrentHashMap`，
     * 它只保证 map 操作本身安全，**不保证这三步合起来原子**。两条写并发时：
     *
     * ```
     * A.get → B.get → A.put(含甲) → B.put(含乙、不含甲)   ⇒ 甲被静默丢掉
     * ```
     *
     * 而且**两次都返回成功**，用户与界面都看不见任何异常。
     *
     * ## 为什么这里真的会并发（不是我臆想的场景）
     *
     * - 五个写入口在 `withContext(Dispatchers.IO)` 里跑（`KdbxItemRepository`）；
     * - 自动上传器 `KdbxAutoUploader` 自带 `Dispatchers.IO` 的 scope，上传里的
     *   `saveVia` 读的是**同一个** `session.database` 去序列化；
     * - 用户"保存后立刻再改一笔"是最常见的操作序列，而第一次保存会 `enqueue` 上传。
     *
     * ⇒ 上传与编辑天然不同线程。**只有"上传的字节包含编辑"是不够的** ——
     *   如果编辑之间互相覆盖，被吞掉的那一笔根本进不了会话，也就进不了上传。
     *
     * ## 为什么是 `ConcurrentHashMap<String, Mutex>` 而不是 `synchronized`
     *
     * 临界区里要 `await`（`mutate` 是 `suspend`），而 `synchronized` 会阻塞线程
     * 且不能在挂起点之间持有；`Mutex` 是挂起友好的，且按库分锁 ⇒ 不同库互不阻塞。
     *
     * ## ⚠️ 只锁"会话读写"，不锁网络 / 文件 IO
     *
     * [saveVia] 里的 `stat` / `write` 是秒级网络操作。把它们纳入本锁会让
     * "上传时用户点保存"卡住十几秒（体感就是"点了没反应"）。
     * 那边的正确性由 `expectedVersion` 条件写 + 状态机保证，不靠这把锁。
     * ⇒ 本锁的职责只有一个：**保证"读出会话 → 改 → 放回"中间不被别的写插进来**。
     *
     * ## 为什么锁要随 [lock] 一起清掉（2026-10-20 补）
     *
     * 这张 map 是"每库一个 `Mutex`"的缓存，而 `getOrPut` **只增不减**：删库 / 退出登录
     * （`VaultRepositoryImpl.removeVault` / `signOut`）都会 `Kdbx.lock(vaultId)`，
     * 但那个 `vaultId` 会一直留在本 map 里。单条泄漏可以忽略，问题在**语义**：
     * 一个已经"锁掉、甚至删掉"的库还握着一把活锁，与 `KdbxSessionStore.close`
     * 那句"锁库即丢弃"的约定不一致 —— 下次同名库再来时也分不清是"老库残留"
     * 还是"新库的锁"。⇒ [lock] 里一并 `remove`。
     *
     * ⚠️ 正在被等待的 `Mutex` 被 `remove` 掉是**安全**的：等待者手里握着的是对象引用，
     * 而不是 map 的键；它们照样能拿到锁并正常排队。只是"下一个来的写"会拿到
     * **另一把新锁** —— 而那种情况下会话已被丢弃（`KdbxSessionStore.get` 返回 null），
     * `mutate` 会直接拒绝写，不存在"两把锁同时放行两笔写"的窗口。
     */
    private val writeLocks = ConcurrentHashMap<String, Mutex>()

    /** 该库的写锁（按需创建；与 [KdbxSessionStore] 同生命周期，见 [writeLocks] 的说明）。 */
    private fun lockOf(vaultId: String): Mutex = writeLocks.getOrPut(vaultId) { Mutex() }

    /**
     * 当前登记着写锁的库 id 数量 —— **仅为单测**观测"锁有没有随 [lock] 被清掉"。
     *
     * 为什么要留这个口子：这个泄漏的**唯一**可观测后果就是"map 只增不减"，
     * 不暴露一个计数就只能靠"读代码相信它"，而那正是本项目反复吃过的亏
     * （`.ai/MEMORY.md` 的"核数而非信 ✓"）。`internal` ⇒ 只对同模块可见，
     * 不进任何跨模块签名；`data:repository` 用不到它。
     */
    internal fun writeLockCountForTest(): Int = writeLocks.size

    /**
     * 用主密码（可选 keyfile）打开 [source] 指向的库，并登记为 [vaultId] 的会话。
     *
     * 成功即覆盖同 id 的旧会话（换文件 / 换密码重开时不会残留旧明文）。
     *
     * ## 为什么参数是"一个来源对象"而不是"URI + 读取器"（2026-09-17 迁移）
     *
     * 旧签名是 `unlock(vaultId, sourceUri, password, keyFileUri, source: KdbxSource)`。
     * 问题不在"参数多"，而在 `KdbxSource` 的实现**只认 SAF `content://`** ——
     * 于是 `"webdav:…"` 传进来必然读不到，网盘库点了「解锁」什么都不会发生
     * （方案 §16.1 记录的就是这个）。⇒ 收口成"传一个来源对象"，
     * 由来源自己知道该去哪儿读、该怎么把失败翻译成人话。
     *
     * ## keyfile 为什么只能走字节（`keyFileUri` 参数已消失）
     *
     * ① 快速解锁 / PIN 场景下 keyfile 是**从包裹物里解出来的字节**，根本没有 URI 可读；
     * ② 就算有 URI，为了走 URI 而把它落成临时文件等于把明文写盘，
     *   与「明文绝不落盘」的约定直接冲突；
     * ③ 既然 ① 已经要求"字节优先"，再留一条 URI 分支只会让两条路继续漂。
     * ⇒ 由调用方用**另一个** [KdbxFileSource] 实例把 keyfile 读成字节再传进来
     *   （SAF 场景下 keyfile 也是 `content://`，解析方式与库文件完全相同）。
     *
     * @param source 库文件的来源（本地 SAF / WebDAV / OneDrive）。它失败时**抛异常**
     *   （见 [KdbxFileSource.read] 的约定），这里统一翻译成
     *   [KdbxOpenError.SourceUnavailable] —— 用户的动作是"重选文件 / 查网络与账号"，
     *   而不是"重输密码"。
     */
    @Suppress("TooGenericExceptionCaught") // 来源可能是 IO / 网络 / HTTP，异常族无法穷举
    suspend fun unlock(
        vaultId: String,
        source: KdbxFileSource,
        password: String,
        keyFileBytes: ByteArray? = null,
    ): Result<KdbxUnlockedContent> {
        // ★ B1 验收埋点（2026-09-30，多库锁模型定稿 §5 批次 B1）：把解锁耗时拆成
        //   「读文件」（缓存命中后应只剩一次 stat 往返，<300ms）与「KDF+解析」
        //   （Argon2id + 解析，B1 后的预期大头 ≈1.2s）两段 —— 真机验收用数字说话。
        //   只记耗时与字节数，无任何敏感数据（VaultixLog 铁律）；release 构建零开销
        //   （enabled=false 时连字符串拼接都不发生）。
        val readStartMs = System.currentTimeMillis()
        val bytes = try {
            source.read()
        } catch (cancelled: CancellationException) {
            // ⚠️ 取消**不是**"读不到"：把它伪装成 SourceUnavailable 会让用户看到
            //    "文件读不到，请重新选择"，而真因只是页面被关掉了。
            throw cancelled
        } catch (error: Exception) {
            return Result.failure(readFailure(error))
        }
        val readMs = System.currentTimeMillis() - readStartMs

        val openStartMs = System.currentTimeMillis()
        val hitsBefore = KdbxTransformKeyCache.hits()
        val opened = KdbxOpener.open(bytes = bytes, password = password, keyFileBytes = keyFileBytes)
        val openMs = System.currentTimeMillis() - openStartMs
        VaultixLog.d(TAG) {
            "unlock 耗时分解：read=${readMs}ms（${bytes.size}B）+ " +
                "open(KDF+解析)=${openMs}ms；" +
                "本次 KDF 缓存命中 ${KdbxTransformKeyCache.hits() - hitsBefore} 次" +
                "（累计命中 ${KdbxTransformKeyCache.hits()} / 未命中 ${KdbxTransformKeyCache.misses()}）"
        }
        val session = opened.getOrElse { error ->
            return Result.failure(
                error as? KdbxFailure ?: KdbxFailure(KdbxOpenError.Unknown(error.message.orEmpty())),
            )
        }
        KdbxSessionStore.put(vaultId, session)
        return Result.success(
            KdbxUnlockedContent(
                items = session.content.items,
                folders = session.content.folders,
                recycleBinCount = session.content.recycleBinCount,
                trashItems = session.content.trashItems,
                credentialLabel = session.credentialLabel,
            ),
        )
    }

    /**
     * ★ **把 [remoteBytes] 变成 [vaultId] 的新会话**（2026-10-01：同步拉取的落点）。
     *
     * ## 它在整条同步链上的位置
     *
     * 「远端更新了，拉下来」的完整动作是三步：**拉字节 → 替换会话 → 才记状态**。
     * 中间那一步此前一直是空的（app 侧注入的 `KdbxSessionReplacer` 恒定返回失败），
     * 于是「用远端覆盖本地」与「拉取远端更新」两条路都走不通 —— 状态记不成，
     * 用户只能反复看到同一句「请先重新解锁」，而重新解锁之后**还是失败**。
     * 本方法就是补上那一步。
     *
     * ## 免密的依据：会话里已经有凭据
     *
     * 打开一个库要用 kotpass 的 `Credentials`，而**已解锁的会话本来就存着它**
     * （`KdbxSession.credentials`，写回时也正在用它重编码）。
     * ⇒ 替换会话**不需要**向用户再要一次主密码，也不需要 app 侧的快速解锁信封 ——
     *   此前正是「以为必须把主密码拿回来」让这一步一直做不出来。
     *
     * ## 三条"不许"
     *
     * 1. **不许在未解锁时凭空开一个**：没有会话就没有凭据，而拿一个空库去顶替
     *    是最伤人的那类 bug（用户看到库空了）。未解锁 ⇒ 返回
     *    [KdbxOpenError.NotUnlocked]，一个字节都不动。
     * 2. **不许在解码失败时动会话**：远端那份解不开（换了密码 / 不是 KDBX /
     *    版本不对）时，本地这份仍是用户此刻**唯一可信**的内容。
     * 3. **不许只换 `database` 不换 `content`**：两者必须来自同一份字节，
     *    否则界面读到旧内容、下一次保存却按新库编码（与 [mutate] 同款警告）。
     *
     * ⚠️ 解码要跑一遍 KDF（真机数百毫秒），调用方**别在主线程点它**（与 [mutate]
     *    [save] 同款约定：本函数刻意不做内部 `withContext`）。
     *
     * @return 成功 = 会话已换成 [remoteBytes] 解出来的那份（此后保存写的是远端版本）。
     */
    suspend fun replaceSession(vaultId: String, remoteBytes: ByteArray): Result<Unit> =
        lockOf(vaultId).withLock {
            replaceSessionLocked(vaultId, remoteBytes)
        }

    /**
     * [replaceSession] 的临界区本体（调用方必须已持有该库的写锁）。
     *
     * ## 为什么这里也必须拿**同一把** [writeLocks]
     *
     * 「拉取远端」是 `check(本地没改) → 下载(数秒) → 替换会话` 的形状。
     * 中间的下载窗口里用户完全可以再编辑一笔，而 [mutate] 拿的是**同一把锁** ⇒
     * 两种情况被区分开了：
     *
     * | 编辑发生在 | 结果 |
     * |---|---|
     * | 替换**之前**（拿到锁先跑完） | 编辑已进会话，随后被本函数整体替换 ⇒ **编辑丢失** |
     * | 替换**之后** | 编辑基于新会话 ⇒ 安全 |
     *
     * ⚠️ 本锁**只能**保证"替换"这一步原子，**不能**消掉"下载期间编辑被覆盖"这件事 ——
     *    那要靠调用方在下载**之后**用最新的 `localChangedSinceLastSync` 再判一次
     *    （`KdbxCloudSyncCoordinator.resolveUsingRemote` 负责，见那里的说明）。
     *    这两件事是配套的：锁管"同一时刻只有一个人在改会话"，重判管"替不替换得上"。
     */
    private fun replaceSessionLocked(vaultId: String, remoteBytes: ByteArray): Result<Unit> {
        val current = KdbxSessionStore.get(vaultId)
            ?: return Result.failure(KdbxFailure(KdbxOpenError.NotUnlocked))

        val reopened = KdbxOpener.reopen(
            bytes = remoteBytes,
            credentials = current.credentials,
            label = current.credentialLabel,
            bridge = current.bridge,
        ).getOrElse { error ->
            val failure = error as? KdbxFailure
                ?: KdbxFailure(KdbxOpenError.Unknown(error.message.orEmpty()), error)
            return Result.failure(failure)
        }

        KdbxSessionStore.put(vaultId, reopened)
        // 会话刚被**远端那一版**整体替换 ⇒ 写回基线就是它（#185）。
        // 从此以后，"本机内容是不是远端那一版"有了确定的答案。
        KdbxBaseStore.record(vaultId, reopened.content)
        // 只记条数，不记任何内容（VaultixLog 铁律）。
        VaultixLog.d(TAG) { "replaceSession：$vaultId 条目=${reopened.content.items.size}" }
        return Result.success(Unit)
    }

    /**
     * **只校验凭据、不开库**：这组主密码 / keyfile 能不能打开 [source]？
     *
     * ## 为什么需要一个"只验不开"的入口（2026-09-16）
     *
     * 「一个 PIN 打开多个库」要求在设置 PIN 时就为 KDBX 组好信封，而信封里躺的是
     * 「主密码 + keyfile」。**必须先确认这组凭据真的能开库，再包进去** ——
     * 否则会得到「设置成功、但躺的是错密码」，用户要到下次解锁才发现
     * 「PIN 明明对了却打不开库」，那时已经分不清是 PIN 错还是密码错。
     *
     * 但校验又**不能**真的去开库：设置 PIN 时用户只是在配解锁方式，
     * 并未要求「把这个库也打开并读进内存」——真开了会：
     * 1. 把明文内容拉进内存（用户没要求，且页面根本没准备展示它）；
     * 2. 覆盖该库可能已存在的会话（用户可能正开着，却在为**另一个**库设 PIN）；
     * 3. 在「多库配齐」里对每个 KDBX 库各开一次，成本与副作用都白付。
     *
     * ⇒ 本方法只做「读文件 → 尝试凭据」两步，**不碰 [KdbxSessionStore]**。
     *   副作用仅限读完即弃的字节，与调用方在读文件这件事上完全一致。
     *
     * ⚠️ **不要把它实现成 `unlock()` 包一层 try**：那正是上面第 2 条要避免的
     * 「副作用泄漏到校验路径」。校验必须是**无副作用**的。
     *
     * ## 为什么读失败也返回 `false`（而不是抛）
     *
     * 调用方关心的是**能不能用这组凭据开库**，具体原因不影响它要不要包裹。
     * 需要区分「密码错」与「文件读不到」的调用方（如设置页要给出不同提示）
     * 自己再探一次即可 —— 见 `LocalUnlockEnrollment.prepareKdbx`。
     *
     * ⚠️ 这里用 `runCatching` 而不是显式 rethrow `CancellationException`（[unlock] 是显式的）：
     * 取消落到 `false` 的后果只是"这次校验没通过"，调用方会退回让用户重输一次密码，
     * **不会**产生任何假状态或数据风险；而 [unlock] 里把取消说成"文件读不到"会误导用户。
     * 两者的代价不同，故处理方式刻意不同。
     *
     * @return 凭据对不对。文件读不到 / 不是 KDBX 文件等也一律算"不通过"。
     */
    suspend fun verify(
        source: KdbxFileSource,
        password: String,
        keyFileBytes: ByteArray? = null,
    ): Boolean {
        val bytes = runCatching { source.read() }.getOrNull() ?: return false
        return KdbxOpener.open(
            bytes = bytes,
            password = password,
            keyFileBytes = keyFileBytes,
        ).isSuccess
    }

    /**
     * **新建一个空白 KDBX 4.1 库**并落盘，随后直接登记会话（批次 W0）。
     *
     * ## 为什么建完库要**顺手登记会话**，而不是让调用方再 `unlock` 一次
     *
     * ① **省一次 KDF**：Argon2 推导一次要 0.3–3 s（真机实测 unlock 的 `open` 段
     *    就有 350 ms，弱机更久）。刚建好的库**明文就在手上**，再读回来解密纯属白付；
     * ② **更重要的是一致性**：登记会话用的凭据、写进文件的密钥、用户以为的主密码，
     *    三者必须是**同一组**。分两步做（先写、再 unlock）就多出一个"写的凭据 ≠ 读的凭据"
     *    的失败面 —— 而那正是"自己建的库自己打不开"这种最伤人的 bug。
     *    ⇒ 由本方法把「编码用的凭据」原样交给会话（见 [CreatedKdbx.credentials]）。
     *
     * ## 写入约定
     *
     * - **`failIfExists = true`**：这是**新建**，语义就是"只创建"。
     *   目标**已有内容**时一律失败，**绝不覆盖** —— 那是别人的库（也可能是用户上一个自己的库）。
     *   ⚠️ 2026-10-17 之前这里只传了默认参数，靠调用方先 `stat` 兜着（ISSUES #172）；
     *   把意图写进参数后，来源层自己就能守住，不再依赖调用方的自觉。
     *   ⚠️ **"已有内容"不是"文件存在"**（2026-11-10 修）：本地走 `CreateDocument`，
     *   系统在返回 URI 前就建好了一个 0 字节占位文件。若来源层把"存在"当冲突，
     *   每次新建都会失败。判据落点是"有没有字节"，详见 `SafKdbxFileSource.write`。
     * - `expectedVersion = null`：新建**没有**基线可比，这是正确的传法
     *   （但它的含义是"我没有基线"，不等于"可以随便覆盖"，见 [KdbxFileSource.write]）。
     * - `force` 保持 `false`：新建不需要绕过任何检查。
     *
     * @return 成功 = 文件已落盘 **且** 会话已登记（两者缺一都不能算成功 ——
     *   只落盘不登记，用户看到的是一个"刚建的库居然是锁着的"）。
     */
    @Suppress("TooGenericExceptionCaught") // 来源可能是 IO / 网络 / HTTP，异常族无法穷举
    suspend fun createVault(
        vaultId: String,
        source: KdbxFileSource,
        name: String,
        password: String,
        keyFileBytes: ByteArray? = null,
    ): Result<KdbxUnlockedContent> {
        val created = try {
            KdbxCreator.createEmpty(name = name, password = password, keyFileBytes = keyFileBytes)
        } catch (error: Exception) {
            // 编码失败（KDF 参数被拒 / 内存不足等）。到这一步**还没有碰过任何文件**，
            // 因此不会在磁盘上留下半成品 —— 这一点对"新建"尤其重要。
            return Result.failure(KdbxFailure(KdbxOpenError.Unknown(error.message.orEmpty()), error))
        }

        try {
            source.write(bytes = created.bytes, failIfExists = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return Result.failure(readFailure(error))
        }

        val session = KdbxSession(
            database = created.database,
            content = created.database.toMappedContent(),
            credentialLabel = created.credentialLabel,
            credentials = created.credentials,
        )
        KdbxSessionStore.put(vaultId, session)
        VaultixLog.d(TAG) {
            "createVault 完成：${created.bytes.size}B（${KdbxCreator.TARGET_FORMAT}），库名=$name"
        }
        return Result.success(
            KdbxUnlockedContent(
                items = session.content.items,
                folders = session.content.folders,
                recycleBinCount = session.content.recycleBinCount,
                trashItems = session.content.trashItems,
                credentialLabel = session.credentialLabel,
            ),
        )
    }

    /**
     * ★ 把领域模型写成一个新的 KDBX 4.1 库并编码为字节（W5 · JSON → KDBX）。
     *
     * ## 与会话制入口（[createItem] / [createVault]）的区别
     *
     * 转换是**一次性、无会话**的批处理：产物是一个独立的 `.kdbx` 文件字节，
     * 不登记任何会话、不碰任何已解锁的库。调用方（转换器）拿到字节后经 app 层
     * SAF 落盘，与「导出」完全对称。详见 [KdbxConversionEngine.build] 的 KDoc
     * （分组映射 / 旁路字段 / 自检 / 载荷区的字段表）。
     *
     * ⚠️ 编码要跑 KDF（真机数百毫秒），调用方应在 IO/Default 调度器上调用
     *    （与 [mutate] 同款约定：本方法刻意不做内部 `withContext`）。
     *
     * @param name 库名（同时用作根组名与 `Meta.name`；留空有兜底，见 [KdbxCreator]）。
     * @param password **输出库的主密码**（用户在转换时指定，与源 JSON 的文件密码无关）。
     * @param items 待写入的条目（已解密明文，仅在内存）。
     * @param folders 源库的文件夹（2026-11-01）：按 `name` 里的 `/` 建分组，
     *   条目按 `folderId` 归组。**传空 = 全部落根组**（旧行为）。
     */
    fun buildFromItems(
        name: String,
        password: String,
        items: List<VaultItem>,
        folders: List<VaultFolder> = emptyList(),
    ): Result<ByteArray> =
        KdbxConversionEngine.build(name = name, password = password, items = items, folders = folders)

    /**
     * ★ 一次性打开 KDBX 字节供**转换**使用（W5 · KDBX → JSON 方向）；**不登记会话**。
     *
     * 用户选的文件可能根本不想加进库（"只转成 JSON 扔给官方客户端"）⇒ 刻意不走
     * [unlock]：不写 [KdbxSessionStore]、不覆盖任何既有会话、明文只活到本次返回。
     * 读出的条目已应用旁路还原（id / type），见 [KdbxConversionContent]。
     *
     * ⚠️ 解码要跑 KDF，调用方应在 IO/Default 调度器上调用（同 [buildFromItems]）。
     *
     * @return 失败时返回 [KdbxFailure]，其 [KdbxOpenError] 可区分
     *   「不是 KDBX / 版本不支持 / 密码不对 / 来源读不到」。
     */
    fun readForConversion(bytes: ByteArray, password: String): Result<KdbxConversionContent> =
        KdbxConversionEngine.read(bytes = bytes, password = password)

    /**
     * 一次写回的产物：新的映射内容 + **待落盘的字节** + 受影响的条目 uuid。
     *
     * ## 为什么这里只有"字节"，没有"库"
     *
     * `data:repository` 需要的是「改完之后该写什么到哪去」，而**不需要**能碰 `KeePassDatabase`。
     * 那正是本文件的一条老纪律（`.ai/ISSUES.md` #64「引擎门面：内部类型绝不外泄」）——
     * 一旦把引擎类型放进公开签名，上层就有能力绕过保真纪律去自由拼库。
     * ⇒ 公开 API 一律按**意图**命名、只回传字节；引擎类型留在模块内。
     */
    class KdbxPendingWrite(
        val content: KdbxMappedContent,
        val bytes: ByteArray,
        /** 受影响的条目 uuid；null = 目标找不到（此时**不会**返回成功，见下）。 */
        val entryUuid: UUID?,
        /**
         * **这次编辑出发时**的内容指纹（`KdbxEncoder.contentFingerprint`，改动**之前**取）。
         * 用途只有一个：上层的写回基线（`KdbxBaseStore`）据此判断"我这次改动是在
         * **远端那一版**的基础上做的吗"（#185）。
         *
         * ⚠️ 是**内容指纹**不是字节：KDBX 每次编码都换 IV / 随机流，字节天生不稳定，
         *    拿字节比对等于永远不相等（详见 `contentFingerprint` 的两个坑）。
         */
        val baseFingerprint: String,
        /** 这次编辑**做完之后**的内容指纹：上层"基线该不该跟着推进"要把它登记进去（#185）。 */
        val newFingerprint: String,
        /**
         * 本次写回是否**可以**推进写回基线（#185）。
         *
         * 判据是**改动之前**那条事实，只有一条：`baseFingerprint` == 当前登记的基线。
         * 为 `true` 表示"这次改动是在远端那一版上做的" ⇒ 上层可以在同步干净时把基线
         * 推成 [newFingerprint]；为 `false`（含"根本没有基线"）则**原地不动**。
         *
         * ⚠️ 这里是 `false` 不等于错误：正常解锁后的第一次编辑就没有基线，那件事
         * 交给同步的对账去补（见 `adoptBaselineIfMatches`）。
         */
        val baselineAligned: Boolean,
        /**
         * 改动那一刻**是否登记过**写回基线（11-07）。
         *
         * ⚠️ 为什么必须有第三态：`baselineAligned = false` 同时表达了两件不同的事 ——
         *    「基线对不上（远端变过，必须拒写）」和「压根没基线（冷启动 / 锁库后，
         *    信息不足，按 KdbxBaseStore 文件头契约应当放行，交给版本令牌兜底）」。
         *    上层只有前一件该拦；把两件混成一个 false，就是本次真机事故：
         *    显示「已同步」却永远保存不了，同步也解不开（同步捷径不重建基线）。
         *
         * 与 [baselineAligned] 在**同一写锁、同一时刻**算出，是快照而非事后查询，
         * 避免「mutate 时没基线、persist 时刚好被登记」这类竞态误判。
         */
        val baselineKnown: Boolean,
        /**
         * 落盘失败时用来把会话**恢复成 mutate 之前**的令牌（2026-11-08）。
         *
         * `mutateLocked` 会先把新会话放进内存，再由上层的 `persist` 写文件；
         * 两步之间任何异常都会留下「界面以为删了、文件其实没动」的中间态。
         * 引擎类型不外泄（#64），所以这里只递一个不透明令牌，由
         * [rollbackMutation] / [commitMutation] 消费。
         */
        val rollbackToken: Long,
    )

    /**
     * **新建条目**（内存事务 + 编码；落盘由调用方决定去哪）。
     */
    suspend fun createItem(
        vaultId: String,
        folderId: String?,
        item: VaultItem,
        encodeImmediately: Boolean = true,
        forcedUuid: UUID? = null,
    ): Result<KdbxPendingWrite> = mutate(vaultId, encodeImmediately = encodeImmediately) { database ->
        KdbxItemWriter.createEntry(
            database = database,
            folderId = folderId,
            item = item,
            forcedUuid = forcedUuid,
        )
    }

    /**
     * **修改条目** —— 必须同时给 `before`（见 [KdbxItemWriter.updateEntry] 的说明：
     * 没有它就做不到"没变的字段不重写"，会把 TOTP 等字段的原始表示改掉）。
     */
    suspend fun updateItem(
        vaultId: String,
        before: VaultItem,
        after: VaultItem,
        encodeImmediately: Boolean = true,
    ): Result<KdbxPendingWrite> = mutate(vaultId, encodeImmediately = encodeImmediately) { database ->
        KdbxItemWriter.updateEntry(database = database, before = before, after = after)
    }

    /** **删除 = 移进回收站**（KDBX 语义）。 */
    suspend fun moveItemToRecycleBin(
        vaultId: String,
        itemId: String,
        encodeImmediately: Boolean = true,
    ): Result<KdbxPendingWrite> =
        mutate(vaultId, encodeImmediately = encodeImmediately) { database ->
            KdbxItemWriter.moveToRecycleBin(database, itemId)
        }

    /** **从回收站恢复**（回原分组，原分组没了回根组）。 */
    suspend fun restoreItemFromRecycleBin(
        vaultId: String,
        itemId: String,
        encodeImmediately: Boolean = true,
    ): Result<KdbxPendingWrite> =
        mutate(vaultId, encodeImmediately = encodeImmediately) { database ->
            KdbxItemWriter.restoreFromRecycleBin(database, itemId)
        }

    /** **永久删除**（写墓碑，不进回收站）。 */
    suspend fun purgeItem(
        vaultId: String,
        itemId: String,
        encodeImmediately: Boolean = true,
    ): Result<KdbxPendingWrite> =
        mutate(vaultId, encodeImmediately = encodeImmediately) { database ->
            KdbxItemWriter.permanentDelete(database, itemId)
        }

    // ------------------------------------------------------------ 分组（= 文件夹）

    /**
     * **新建分组**（文件夹 CRUD · 2026-10-27）。
     *
     * @param parentFolderId 父分组（`kdbx-group:<uuid>`）；null = 根下。
     *   父分组不存在时落到**根**（与 [createItem] 同口径，见 `KdbxItemWriter.createGroup`）。
     * @return 与条目写回同形：`entryUuid` 位放**新组的 uuid**（KDBX 没有额外的新建回执通道）。
     */
    suspend fun createFolder(
        vaultId: String,
        parentFolderId: String?,
        name: String,
    ): Result<KdbxPendingWrite> = mutate(vaultId) { database ->
        KdbxItemWriter.createGroup(database = database, parentFolderId = parentFolderId, name = name)
    }

    /** **重命名分组**（只改组名，子组与条目原样保留）。 */
    suspend fun renameFolder(
        vaultId: String,
        folderId: String,
        name: String,
    ): Result<KdbxPendingWrite> = mutate(vaultId) { database ->
        KdbxItemWriter.renameGroup(database = database, folderId = folderId, name = name)
    }

    /**
     * **删除分组**。
     *
     * ⚠️ 是**递归删整棵子树**（子组 + 组内条目一起没）。代价由 writer 算进
     * `KdbxWriteResult.affected`，但它**不随 [KdbxPendingWrite] 上浮** —— 确认框必须在
     * **调用之前**就知道代价，见 `KdbxFolderInspection`。
     */
    suspend fun deleteFolder(vaultId: String, folderId: String): Result<KdbxPendingWrite> =
        mutate(vaultId) { database -> KdbxItemWriter.removeGroup(database, folderId) }

    /**
     * **预览删除一个分组的代价**（只读，不做任何改动）。
     *
     * 存在的理由：删除确认框要在用户点"删除"**之前**显示"这里还有 N 条、M 个子组"。
     * 让 UI 自己走一遍树会造出第二套数法（两处必然漂移，而漂移的后果是确认框**少报**）。
     * ⇒ 数法只有 `KdbxItemWriter` 一处，这里只是把它的结果取出来。
     */
    fun folderDeletionCostOf(vaultId: String, folderId: String): Result<KdbxFolderDeletionCost> {
        val session = KdbxSessionStore.get(vaultId)
            ?: return Result.failure(KdbxFailure(KdbxOpenError.NotUnlocked))
        val database = session.database
        return runCatching { KdbxItemWriter.deletionCostOf(database, folderId) }.map { cost ->
            KdbxFolderDeletionCost(
                subGroups = cost?.subGroups ?: 0,
                entries = cost?.entries ?: 0,
                // 解析不出 / 不是真分区 ⇒ 没有代价可算；上层据此**不显示具体数字**（不要瞎猜 0）。
                measurable = cost != null,
            )
        }
    }

    /**
     * 删除一个文件夹的**代价预览**（给确认框用）。
     *
     * @param measurable false = 算不出来（id 非法 / 分组不存在 / 指向回收站组）。
     *   ⚠️ 这时**不要**把 0 当成答案展示 —— "0 条"会让用户以为删的是个空组。
     */
    data class KdbxFolderDeletionCost(
        val subGroups: Int,
        val entries: Int,
        val measurable: Boolean,
    )

    /**
     * 内存事务的公共骨架：取会话 → 改 → **校验** → 编码 → **把新会话换回去**。
     *
     * ## 两条"不许"（顺序很重要）
     *
     * 1. **改之前必须已有会话**：没有会话（库里没解锁）时 `NotUnlocked` 是唯一诚实的答案 ——
     *    绝不能"顺手解锁"或"先建个空库"，那两条都会让用户拿一份**不是他的库**去覆盖真文件。
     * 2. **改完必须先确认真的改了**：`KdbxWriteResult.applied == false` 表示"目标条目/分组
     *    找不到"。此时**返回失败**而不是成功 —— 否则上层会去落盘一份**内容与原来一模一样**的
     *    文件，用户看到"保存成功"，而他的改动一个都没进去（这类静默失败最难查）。
     *
     * ## ⚠️ 编码是**贵操作**（每次都要跑一遍 KDF）
     *
     * `KdbxEncoder.encode` 内部要重新派生内容密钥并重新生成 IV/随机流 ⇒ 一次编辑的代价
     * 与一次解锁的 KDF 相当（真机数百毫秒）。所以**调用方应当在 IO/Default 调度器上调用本方法**，
     * 别把它塞进主线程的点击回调里（本函数刻意不做内部 `withContext`：与 [unlock] 保持一致，
     * 调度交给调用方，避免"两层各自切一半"）。
     */
    private suspend fun mutate(
        vaultId: String,
        encodeImmediately: Boolean = true,
        mutator: (KeePassDatabase) -> KdbxWriteResult,
    ): Result<KdbxPendingWrite> = lockOf(vaultId).withLock {
        mutateLocked(vaultId, encodeImmediately = encodeImmediately, mutator = mutator)
    }

    /**
     * [mutate] 的**临界区本体**（调用方必须已持有 [writeLocks] 里这个库的锁）。
     *
     * ⚠️ 拆出来是为了让"加锁"这件事只有一个入口 —— 直接在本函数里 `withLock` 会让
     *    [saveVia] / 未来的写路径各写一遍，迟早漏一个，而漏的那次就是丢改动。
     */
    @Suppress("TooGenericExceptionCaught") // 编码异常族无法穷举，且失败时必须就地恢复会话
    private suspend fun mutateLocked(
        vaultId: String,
        encodeImmediately: Boolean = true,
        mutator: (KeePassDatabase) -> KdbxWriteResult,
    ): Result<KdbxPendingWrite> {
        val session = KdbxSessionStore.get(vaultId)
            ?: return Result.failure(KdbxFailure(KdbxOpenError.NotUnlocked))

        // ⚠️ 必须在 `mutator` **之前**取指纹：`mutator` 是**就地改动**这个 `database`，
        //    改完之后再取就永远是"新内容"，写回基线要问的恰恰是"**改之前**是不是远端那一版"（#185）。
        //    ⚠️ 这里绝不能改成 `KdbxEncoder.encode(...)`：编码每次换 IV/随机流，字节必然不同
        //       ⇒ 指纹永远对不上 ⇒ 所有正常保存都被判成"内容过期"。详见 `contentFingerprint`。
        val baseFingerprint = KdbxEncoder.contentFingerprint(session.content)
        val baseline = KdbxBaseStore.current(vaultId)
        val baselineKnown = baseline != null
        val baselineAligned = baseline == baseFingerprint

        val result = mutator(session.database)
        if (!result.applied) {
            // ★ 2026-11-08 真机：这一支以前**完全静默**（异常被上层 runCatching 吞掉），
            //    用户只看到"删不掉"，日志里却一条线索都没有。带上 uuid 便于对照条目 id。
            VaultixLog.w(TAG) {
                "写动作未生效：目标条目或分组不存在（会话未改动），uuid=${result.entryUuid}"
            }
            return Result.failure(
                KdbxFailure(KdbxOpenError.Unknown("目标条目或分组不存在，未做任何改动")),
            )
        }

        // ★ B7（2026-12-04）：写回前扫重复 UUID（KeePassDX #2716）。
        //
        //   ## 为什么放在这里
        //   必须在 `KdbxSessionStore.put` **之前**拦下 —— 那时会话还没换成改后那份，
        //   失败即"一个字都没动"，不需要 rollbackToken 那套事后回滚（那套是给编码失败用的）。
        //   放得更晚（如 save/verifyWrite）就只剩"已改内存、拒落盘"的三份真相。
        //
        //   ## 判据边界
        //   只扫当前条目、不扫 history：历史快照与当前条目同 UUID 是 KeePass 正常语义，
        //   扫了会让每条有历史的条目都写不回去（见 duplicateEntryUuids 的 KDoc）。
        val duplicateUuids = KdbxItemWriter.duplicateEntryUuids(result.database)
        if (duplicateUuids.isNotEmpty()) {
            VaultixLog.w(TAG) {
                "写回前发现重复条目标识：${duplicateUuids.size} 个 uuid 各出现多次，拒绝写回（会话未改动）"
            }
            return Result.failure(
                KdbxFailure(
                    KdbxOpenError.Unknown(
                        "密码库里有 ${duplicateUuids.size} 个重复的条目标识，已取消本次保存以保护数据。" +
                            "请先用 KeePassXC / KeePassDX 打开该库修复重复项后重试。",
                    ),
                ),
            )
        }

        val nextDatabase = KdbxHistoryTrimmer.trimToMetaLimit(result.database)
        val content = nextDatabase.toMappedContent(reuseFrom = session.content)
        // ⚠️ 会话必须换成**新的**那一份：后续读（`contentOf`）与下一次写都基于它，
        //    漏掉这一步的表现是"改完界面没变、再改一次又回到老值"（读到的还是旧库）。
        // ★ 2026-11-08：**先提交会话，再编码**。整库编码是一次 KDF 量级的耗时操作，
        //    而会话在 mutator 跑完时其实已经定稿。提前提交让 `sessionRevision`
        //    立刻推给 UI（列表/回收站瞬时刷新），不必等编码 / 自检 / 落盘 / 上传。
        // ★ 先留旧会话快照：落盘在更外层的 persist，那里失败时要把内存恢复原状。
        // WAL 延迟编码模式（encodeImmediately = false）：变更已先由调用方落加密 WAL，
        // 这里只提交内存会话立即返回（bytes 留空占位，绝不在此触发 Argon2 全库编码），
        // 由后台 KdbxSessionFlusher 对最新会话合并编码落盘后清 WAL。
        val previousSessionToken = if (encodeImmediately) {
            KdbxSessionStore.rememberForRollback(vaultId, session)
        } else {
            0L
        }
        KdbxSessionStore.put(
            vaultId,
            KdbxSession(
                database = nextDatabase,
                content = content,
                credentialLabel = session.credentialLabel,
                credentials = session.credentials,
                bridge = session.bridge,
            ),
        )
        if (!encodeImmediately) {
            return Result.success(
                KdbxPendingWrite(
                    content = content,
                    bytes = ByteArray(0),
                    entryUuid = result.entryUuid,
                    baseFingerprint = baseFingerprint,
                    baselineAligned = baselineAligned,
                    baselineKnown = baselineKnown,
                    newFingerprint = KdbxEncoder.contentFingerprint(content),
                    rollbackToken = 0L,
                ),
            )
        }
        // ⚠️ 会话已先行提交 ⇒ 编码失败时 **persist 还没被调用**，没人会替我们回滚。
        //    必须就地退回旧会话并丢掉快照，否则又变成「内存删了、文件没动」。
        val bytes = try {
            KdbxEncoder.encode(nextDatabase, session.bridge)
        } catch (error: Exception) {
            KdbxSessionStore.put(vaultId, session)
            KdbxSessionStore.discardRollback(previousSessionToken)
            return Result.failure(
                KdbxFailure(KdbxOpenError.Unknown("编码失败（${error.javaClass.simpleName}），已恢复原会话")),
            )
        }
        return Result.success(
            KdbxPendingWrite(
                content = content,
                bytes = bytes,
                entryUuid = result.entryUuid,
                baseFingerprint = baseFingerprint,
                baselineAligned = baselineAligned,
                baselineKnown = baselineKnown,
                // 改完之后的指纹：上层"写回基线该不该跟着推进"要用它（#185）。
                newFingerprint = KdbxEncoder.contentFingerprint(content),
                rollbackToken = previousSessionToken,
            ),
        )
    }

    /**
     * 落盘失败 ⇒ 把内存会话恢复成这次 mutate 之前（2026-11-08 真机「三份真相」修复）。
     *
     * ⚠️ 只回滚**会话**，不动写回基线：`assertWritable` 的 rebase 记的就是
     *    「mutate 前的内容」，回滚后两者重新对齐，不会把基线带偏。
     */
    fun rollbackMutation(vaultId: String, write: KdbxPendingWrite): Boolean =
        KdbxSessionStore.rollback(write.rollbackToken, vaultId)

    /** 落盘成功 ⇒ 丢掉旧会话快照，明文不额外常驻。 */
    fun commitMutation(write: KdbxPendingWrite) =
        KdbxSessionStore.discardRollback(write.rollbackToken)

    /**
     * 把「来源读不到」翻译成一句**用户能照着做**的话。
     *
     * 单独抽出来的理由：三个来源（SAF / WebDAV / OneDrive）的失败类型完全不同
     * （`FileNotFoundException` / `IOException` / HTTP 4xx…），而它们的**用户动作
     * 是同一件事** —— 「检查这个文件还能不能读到」。翻译规则只写一处，
     * 将来加第四个来源时不会漏掉某条分支。
     *
     * ⚠️ 优先用来源自带的消息（`SafKdbxFileSource` 给的是"授权可能已失效，请重新选择"，
     * WebDAV 给的是"账号或密码不对"），只有它空着时才用兜底句 ——
     * 那才是真正对用户有用的信息，别用兜底句盖掉它。
     */
    /** 已登记的会话内容（未解锁 / 已锁返回 null）。 */
    fun contentOf(vaultId: String): KdbxUnlockedContent? = KdbxSessionStore.get(vaultId)?.let { session ->
        KdbxUnlockedContent(
            items = session.content.items,
            folders = session.content.folders,
            recycleBinCount = session.content.recycleBinCount,
            trashItems = session.content.trashItems,
            credentialLabel = session.credentialLabel,
        )
    }

    /**
     * 按 hash 取库内附件的**明文**字节（P1 · 2026-11-28）。
     *
     * ## 为什么这里可以直接用公开 API
     *
     * 旧注释说 `Meta.binaries` 是 `@PublishedApi internal`、需反射访问—— 已过时。
     * kotpass 0.13.0（当前版本，也是上游最新版）提供了公开的
     * `KeePassDatabase.binaries` 扩展与 `BinaryData.getContent()`（自动处理 GZIP 压缩态），
     * 无需升版、无需反射。仓库里的 `.ai/tools/check_kdbx_attachment_api.py` 钉住这条。
     *
     * @param hashHex 条目 `BinaryReference.hash.hex()`（即 `VaultAttachment.id`）。
     * @return 明文副本；库未解锁 / hash 不存在 / hex 非法时返回 null（不抛，导出场景按
     *   「附件不存在」处理即可）。
     */
    fun attachmentBytes(vaultId: String, hashHex: String): ByteArray? {
        val db = KdbxSessionStore.get(vaultId)?.database ?: return null
        // hex → ByteString 就地解析（不抽成函数：Kdbx 对象函数数已顶到 detekt 40 上限）。
        // 手写而不依赖 `ByteString.fromHex`：后者在 okio 3.18.2 上不可用，
        // 而 `ByteString.of(vararg)` 是全版本稳定 API。
        if (hashHex.isEmpty() || hashHex.length % 2 != 0) return null
        val hash = ByteString.of(
            *ByteArray(hashHex.length / 2) { i ->
                val hi = Character.digit(hashHex[i * 2], HEX_RADIX)
                val lo = Character.digit(hashHex[i * 2 + 1], HEX_RADIX)
                if (hi < 0 || lo < 0) return null
                ((hi shl 4) or lo).toByte()
            },
        )
        // ⚠️ 必须 copy：`BinaryData.Uncompressed.getContent()` 返回的是**内部 rawContent 本身**，
        //    调用方清空副本（导出后的标准动作）会把会话里的那份也抹掉。
        return db.binaries[hash]?.getContent()?.copyOf()
    }

    /**
     * 给条目新增附件（P2 · 2026-11-28）。与 [createItem] 等写方法同形：内存事务 + 编码，
     * 落盘由调用方（[KdbxItemRepository]）决定。
     */
    /**
     * 附件写操作（P2 · 2026-11-28）。与 [createItem] 等写方法同形：内存事务 + 编码，
     * 落盘由调用方（[KdbxItemRepository]）决定。
     *
     * 用 sealed [KdbxAttachmentOp] 把增/删收在一个入口，是为了不挤爆本 object 的
     * detekt 40 函数预算 —— 两种操作都走同一条 [mutate] 链路，只是 mutator 不同。
     */
    suspend fun applyAttachment(
        vaultId: String,
        itemId: String,
        op: KdbxAttachmentOp,
    ): Result<KdbxPendingWrite> = mutate(vaultId) { database ->
        when (op) {
            is KdbxAttachmentOp.Add ->
                KdbxItemWriter.addAttachment(database, itemId, op.fileName, op.plain)
            is KdbxAttachmentOp.Remove ->
                KdbxItemWriter.removeAttachment(database, itemId, op.attachmentId)
        }
    }

    /** hex 解析基数（detekt MagicNumber）。 */
    private const val HEX_RADIX = 16

    /** 该库是否已解锁（内存里有会话）。 */
    fun isUnlocked(vaultId: String): Boolean = KdbxSessionStore.get(vaultId) != null

    /**
     * 是否登记过写回基线（11-07，供同步编排器用）。
     *
     * 基线是进程级内存态，锁库 / 冷启动即丢；同步在「两边都没改」这条捷径上
     * 若发现它丢了，应补一次内容对账，否则用户会陷进「保存被拦 → 同步 → 仍被拦」。
     */
    fun hasBaseline(vaultId: String): Boolean = KdbxBaseStore.current(vaultId) != null

    /**
     * 写回基线相对**当前会话内容**的只读快照（2026-11-08 真机死锁修复）。
     *
     * ## 为什么必须能在「不改会话」的前提下读
     *
     * 旧闸门长在 `KdbxItemRepository.persist` 里，而 `mutateLocked` **在那之前**
     * 就已经把新会话换进内存了 ⇒ 拒写时"内存已删、磁盘没动"，列表/详情/回收站
     * 读到三份不同的真相。要拒绝就得在 `mutate` **之前**判，判据因此要能只读地取。
     *
     * 指纹是内容摘要（非条目内容），允许进诊断日志；`data:kdbx` 之外只用到两个布尔。
     */
    data class BaselineState(
        val known: Boolean,
        val aligned: Boolean,
        val sessionFingerprint: String,
        val baselineFingerprint: String?,
    )

    /** 会话不在时返回 null —— 调用方据此把 `NotUnlocked` 交给 `mutate` 自己报。 */
    fun baselineStateOf(vaultId: String): BaselineState? {
        val session = KdbxSessionStore.get(vaultId) ?: return null
        val fingerprint = KdbxEncoder.contentFingerprint(session.content)
        val baseline = KdbxBaseStore.current(vaultId)
        return BaselineState(
            known = baseline != null,
            aligned = baseline == fingerprint,
            sessionFingerprint = fingerprint,
            baselineFingerprint = baseline,
        )
    }

    /**
     * ★ 把写回基线**重新对齐到当前会话内容**。
     *
     * ⚠️ 只允许在已判定"漂移来自本机自己的编辑"时调用：远端真变过时调用，
     *    等于抹掉"本机这份不是远端那一版"这条证据（#185）。远端是否变过由
     *    版本令牌的条件写（412 → CONFLICT）与同步的内容对账判定，不靠内容指纹。
     */
    fun rebaseBaselineOnSession(vaultId: String) {
        val session = KdbxSessionStore.get(vaultId) ?: return
        KdbxBaseStore.record(vaultId, session.content)
    }

    /** 全部已解锁的 KDBX 库 id（供仓储合并进「已解锁库」集合）。 */
    fun unlockedIds(): Set<String> = KdbxSessionStore.unlockedIds()

    /**
     * 会话集合的代次流（**只有一个整数，不含任何明文**）。
     *
     * ★ 2026-11-08：`KdbxSessionFlow` 用它把「会话已换」直接推给 UI。
     *    此前 UI 只认仓储在 `persist` 末尾手动 `bump()`，于是要等整库编码 /
     *    往返自检 / 落缓存跑完才刷新 —— 真机上就是「点删除等 1~2 秒」。
     *    有了这条流，`mutateLocked` 提交会话的那一瞬间列表/回收站就能重读。
     */
    fun sessionRevision(): Flow<Int> = KdbxSessionStore.revisions

    /** 指定库自己的会话代次流（其它库改动不发射），用于按库隔离的读流连接块。 */
    fun vaultSessionRevision(vaultId: String): Flow<Long> =
        KdbxSessionStore.revisionsByVault
            .map { it[vaultId] ?: 0L }
            .distinctUntilChanged()

    /**
     * 把 [vaultId] 的会话**编码并安全落盘**到 [target]（阶段 B：写回）。
     *
     * ## 调用前提
     *
     * - 该库必须**已解锁**（[isUnlocked]）—— 没有会话就没有可写的内容，
     *   更没有打开它时用的凭据（写回必须用同一组，见 [KdbxSession.credentials]）。
     * - [target] 所属目录必须可写；实现方负责把网盘/SAF 的差异挡在外面。
     *
     * ## 这个入口做了三件"不做就会出事"的事
     *
     * 1. **往返自检**（[KdbxRoundTrip]）—— 编码后立刻解码回来逐字段比对，
     *    不一致就**不落盘**。编码器对未知 XML 标签是静默丢弃的，
     *    没有这一步的话，"写坏"要到用户下次打开才发现（甚至发现不了）。
     * 2. **原子替换**（[KdbxAtomicWriter]）—— 临时文件 → fsync → rename。
     *    半写状态对 KDBX 而言就是**整库损坏**。
     * 3. **`.kdbx.bak` 备份** —— 防"写完了但内容是坏的"（自检挡不住的编码 bug）。
     *
     * ## 为什么在门面而不是调用方
     *
     * 这三件事是**写回的正确性下限**，不是可选优化。放在门面里意味着
     * 「凡是走 `Kdbx.save` 的路径都安全」，调用方不可能忘掉其中任何一步。
     *
     * @return 成功时给出落盘信息（含备份路径与保真度提示）。
     */
    fun save(vaultId: String, target: File): Result<KdbxSaveReport> {
        val session = KdbxSessionStore.get(vaultId)
            ?: return Result.failure(KdbxFailure(KdbxOpenError.NotUnlocked))

        val encoded = KdbxEncoder.encode(session.database, session.bridge)
        val checked = KdbxRoundTrip.verifyEncoded(
            encoded, session.database, session.credentials, session.bridge,
        )
        if (!checked.isSafeToWrite) {
            return Result.failure(KdbxWriteFailure.RoundTripFailed(checked))
        }

        val backup = runCatching { KdbxAtomicWriter.write(target, checked.bytes) }
            .getOrElse { error ->
                // 落盘失败时**务必清掉临时文件** —— 它里面是完整的密钥库。
                runCatching { KdbxAtomicWriter.discardTemp(target) }
                return Result.failure(
                    KdbxWriteFailure.IoError(error.message.orEmpty(), error),
                )
            }

        return Result.success(
            KdbxSaveReport(
                targetPath = target.path,
                backupPath = backup?.path,
                bytesWritten = checked.bytes.size,
                entryCount = checked.entryCountAfter,
                notes = KdbxFidelity.inspect(session.database) + checked.fidelityLosses,
            ),
        )
    }

    /**
     * ★ 校验**已经编码好**的字节是否安全落盘（[KdbxRoundTrip] 的反向那一半）。
     *
     * ## 为什么必须有它（2026-10-02 审计修复）
     *
     * `data:repository` 的 `KdbxItemRepository.persist` 拿到的字节是 [mutate] 编码出来的，
     * 而它此前**直接就把字节写进文件/缓存**，一次往返自检都没做。
     * 后果：`Docs/09` 与 `SafKdbxFileSource` KDoc 里承诺的"编码不损坏"保障
     * **在这条主路径上完全不成立** —— 而 `Kdbx.save(File)`（真正带自检的那个入口）
     * 全项目零调用点，是一条**看起来在保护、实际没人走**的死路径。
     *
     * 这条主路径必须是带自检的，理由比"本地写"更硬：**网盘分支会把同一份字节上传**，
     * 写坏一次就是「本地坏 + 云端被覆盖」双份灾难。
     *
     * ## 为什么不再_encode_一遍
     *
     * 见 [KdbxRoundTrip.verifyEncoded]：单次编码的代价与一次解锁（KDF）相当，
     * 让它重跑一遍只会让人想把它关掉。这里做最省的自检。
     *
     * @return 自检通过时给出结论（含编码后的字节与保真度提示）；
     *   不通过时返回 [KdbxWriteFailure.RoundTripFailed]，一个字节都别落盘。
     */
    fun verifyWrite(vaultId: String, bytes: ByteArray): Result<KdbxRoundTripResult> {
        val session = KdbxSessionStore.get(vaultId)
            ?: return Result.failure(KdbxFailure(KdbxOpenError.NotUnlocked))

        // ⚠️ 比对基准必须是**当前会话里的那个库**：它正是 `mutate` 编码时的输入
        //    （`mutate` 结尾已经把新会话换回去了），不是"随便一份旧内容"。
        val checked = KdbxRoundTrip.verifyEncoded(
            bytes, session.database, session.credentials, session.bridge,
        )
        return if (checked.isSafeToWrite) {
            Result.success(checked)
        } else {
            Result.failure(KdbxWriteFailure.RoundTripFailed(checked))
        }
    }

    /**
     * 把写回基线推进到**刚写出去的内容**（#185）。
     *
     * 只在上层确认了两件事之后才该被调用：① 本次改动出发时基线是对齐的
     * （[KdbxPendingWrite.baselineAligned]）；② 该库在改动之前是**同步干净的**
     * （`IN_SYNC`，否则"内容 = 远端"这句话不成立）。两个判据留给上层是因为
     * 只有它看得见持久化的同步状态。
     *
     * ⚠️ 不做任何校验就写：这是**内部可信调用**，传错等于把最后一道防线关掉
     * （所以它不放在 `data:repository` 能随意调到的地方 —— 参数是引擎侧的指纹产物）。
     */
    fun advanceBaseline(vaultId: String, write: KdbxPendingWrite) {
        KdbxBaseStore.recordFingerprint(vaultId, write.newFingerprint)
    }

    /**
     * **内容对账**：远端那份 [remoteBytes] 解出来的内容，是不是与本机会话**一模一样**？
     * 是则把远端这一版登记为写回基线（#185）。
     *
     * ## 为什么需要它
     *
     * "令牌变了"不等于"内容变了"（远端可能只是重新编码 / 换了个 eTag），也**不等于**
     * "本机那份是旧的"。而写回基线（[KdbxBaseStore]）只能回答后者，它需要
     * 一个**内容比对**的入口 —— 这就是本函数。
     *
     * ## 语义选择（保守优先）
     *
     * - 未解锁 ⇒ 返回 `false`：没有会话就没有"本机内容"可比，此时**不许**凭空登记，
     *   否则会给出一个"已对齐"的假信号；
     * - 解码失败 ⇒ 返回 `false` 并**不动**已有基线（远端解不开多半是换了密码，
     *   那是"远端变了"的强证据，绝不能因为解不开就清掉防线）；
     * - 内容不同 ⇒ 返回 `false` 且**不动**基线（保持"本机不是远端那一版"的判定）；
     * - 内容相同 ⇒ 登记基线并返回 `true`（此后写回可以照常进行）。
     *
     * @return `true` = 内容一致且基线已对齐。
     */
    suspend fun adoptBaselineIfMatches(vaultId: String, remoteBytes: ByteArray): Boolean =
        lockOf(vaultId).withLock {
            val session = KdbxSessionStore.get(vaultId) ?: return@withLock false
            val opened = KdbxOpener.reopen(
                bytes = remoteBytes,
                credentials = session.credentials,
                label = session.credentialLabel,
                bridge = session.bridge,
            ).getOrNull() ?: return@withLock false
            val same = KdbxEncoder.contentFingerprint(opened.content) ==
                KdbxEncoder.contentFingerprint(session.content)
            if (same) KdbxBaseStore.record(vaultId, opened.content)
            same
        }

    /**
     * 锁定单个库（丢弃明文与它的写锁）。幂等。
     *
     * ⚠️ 单库 `lock` 不动进程内派生密钥缓存（[KdbxTransformKeyCache]）；
     *    全屋真锁 [lockAll] 会把派生缓存连同会话一起清零。
     *    快解时的加速由房钥匙信封内的加速器承担，不靠锁外滞留派生密钥。
     *
     * ⚠️ 两步的顺序**不能反**：先 `close` 会话，再丢锁。反过来的话，在两个动作之间
     * 挤进来的写会先 `getOrPut` 造一把**新锁**，而它刚拿到的会话马上就没了 ——
     * 结果是一把没人认领的锁留在 map 里（就是要修的那个泄漏）。按现在的顺序，
     * 挤进来的写会在 `mutateLocked` 里看到"未解锁"而直接失败，且在失败前
     * 已经重新登记了自己那把锁 —— 下次 `lock` 会一并清掉。
     */
    fun lock(vaultId: String) {
        KdbxSessionStore.close(vaultId)
        // 基线随会话一起丢：它回答的是"会话里那份内容来自哪一版"，
        // 会话没了这个问题就不成立（下次解锁 / 对账会重新建立，见 `KdbxBaseStore` 文件头）。
        KdbxBaseStore.clear(vaultId)
        writeLocks.remove(vaultId)
        // 释放只属于已锁库的自定义图标字节（其它仍解锁库共享的图标保留）。
        KdbxCustomIconStore.pruneUnused()
    }

    /** 锁定全部（退出数据库 / 全量锁定）。连内存派生密钥缓存一并清零。幂等。 */
    fun lockAll() {
        KdbxSessionStore.closeAll()
        KdbxBaseStore.clearAll()
        // 单一真锁层：锁外不滞留任何派生密钥，重开加速由房钥匙信封内的加速器承担。
        KdbxTransformKeyCache.clear()
        // 自定义图标的字节也随库一起丢：它们是**库内容**，全量锁定之后本机不该再留着。
        // （单个库 lock 走 `KdbxCustomIconStore.pruneUnused` 按仍解锁库引用收敛。）
        KdbxCustomIconStore.clear()
        writeLocks.clear()
    }

    /**
     * 取某条目的**自定义图标 PNG**（`VaultItem.customIconId` → 字节）。
     *
     * @return null = 这条没有自定义图标、或该图标尚未被解析进内存（库没解锁）。
     *
     * ## 为什么是同步取值
     *
     * 密码列表一屏几十行，每行都异步查一次图标会引入"先空白再长出来"的闪动，
     * 而这正是本项目在 favicon 上已经吃过一次的亏（见 `SiteIcon` 的 KDoc）。
     * 图标在**解锁解析时**就已经放进内存（几百字节到几 KB），这里的开销是一次 HashMap 查找。
     */
    fun customIconPng(id: String?): ByteArray? = KdbxCustomIconStore.get(id)

    /**
     * 把 [vaultId] 的会话编码并**经 [source] 写入**（阶段 B × 网盘）。
     *
     * 与本地 [save] 的关系：**编码与自检完全共用**（同一套 [KdbxRoundTrip] 逻辑，
     * 不存在"网盘走的另一条编码路径"——那样的分叉迟早漂移）。区别只在
     * **字节的最终去处**：本地是原子替换文件，这里是交给一个 [KdbxFileSource]。
     *
     * ## ★ 冲突判定（这是网盘与本地最关键的不同）
     *
     * 写之前先 [KdbxFileSource.stat]，把**拿到的那一刻的版本**作为条件写的
     * `expectedVersion` 传给 [KdbxFileSource.write]。含义：
     * - 服务端说"还是这版" ⇒ 写成功；
     * - 服务端说"已经变了" ⇒ 抛 [KdbxFileConflictException] ⇒ 这里包成
     *   [KdbxWriteFailure.Conflict] 返回，**远端一个字节都没被覆盖**。
     *
     * ⚠️ 为什么 stat 与 write 之间仍有窗口、却不担心：**判定权在服务端**。
     * 我们传的是"我以为的最新版"，服务端拿它原子地比对；窗口里发生的改动
     * 会让请求收到 412 而不是覆盖 —— 这正是方案 §6.2 坑 1 的要点
     * （TOCTOU 只能靠服务端条件写消除，客户端"先查再写"消除不了）。
     *
     * @param source 该库的文件来源（本地 SAF / OneDrive / WebDAV）。
     * @param expectedVersion **调用方手上那一版**的令牌（通常是最后一次同步时记下的）。
     *   传 null 表示"不做并发保证" —— 但**只要来源支持条件写，本方法仍会自己
     *   stat 一次并采用拿到的版本**，不会轻易退化成无条件覆盖。
     * @param force ★ **无条件强写**（忽略 [expectedVersion]，不问远端现状）。
     *
     *   ## 这个开关是干什么的、以及为什么必须显式
     *
     *   只有一种合法用途：**用户在冲突对话框里明确选了「用本地覆盖远端」**。
     *   那一刻用户已经看到"远端有别人的改动、选了会丢"的警告并确认了 ——
     *   此时再去做条件检查反而**永远失败**（远端确实变了，条件必然不满足），
     *   于是用户点了确认却什么也没发生，只能反复点。
     *
     *   ⚠️ 所以它与 `expectedVersion = null` 是**两件不同的事**：
     *   `null` 只表示"我没带基线"，本方法仍会 stat 一次并采用拿到的版本
     *   （即仍是乐观并发）；[force] 才是真正的"不看、直接盖"。
     *   把这两件事混成一个 null 会让"忘了传基线"悄悄变成"强行覆盖远端"。
     *
     * @return 本机内容**不是**远端那一版（远端变过而没拉）时返回
     *   [KdbxWriteFailure.StaleBaseline]，**写出之前**就拦下 —— 见
     *   `KdbxBaseStore` 文件头与 `.ai/ISSUES.md` #185。
     */
    suspend fun saveVia(
        vaultId: String,
        source: KdbxFileSource,
        expectedVersion: String? = null,
        force: Boolean = false,
        /** 本次要写的**原始密文字节**；`null` = 现编码一份（旧调用方 / 强制覆盖路径）。 */
        encodedBytes: ByteArray? = null,
        /**
         * 这次写回的**内容来源是否对得上远端那一版**（#185）。
         *
         * - `true`：本机内容就是从远端那一版来的 ⇒ 放行；
         * - `false`：**拒写**（远端变过而我们没拉，写下去就是静默覆盖）；
         * - `null`（默认）：**不表态**，交给版本令牌那层兜底。
         *   主写路径应传 `KdbxPendingWrite.baselineAligned`；本地 SAF 保存 / 强制覆盖
         *   没有"远端那一版"这个概念，保持 `null` 即可。
         *
         * ⚠️ 为什么是参数而不是在这里现查：见下方闸门处的说明（会话内容此时已是改后的）。
         */
        baselineAligned: Boolean? = null,
    ): Result<KdbxSaveReport> {
        val session = KdbxSessionStore.get(vaultId)
            ?: return Result.failure(KdbxFailure(KdbxOpenError.NotUnlocked))

        // ⚠️ 字节只算一次：主写路径由调用方把 `mutate` 现成的字节递进来（避免多跑一遍
        //    KDF 级别的编码）；没有递进来时（强制覆盖 / 旧路径）才在这里补一次。
        // ★ 2026-12-23：上传路径现在也递脏缓存字节（`KdbxFileSource.pendingLocalBytes()`）。
        val bytes = encodedBytes ?: KdbxEncoder.encode(session.database, session.bridge)

        // ★★ 基线与内容对账（`.ai/ISSUES.md` #185）：令牌对得上 ≠ 内容来源对得上。
        //
        //    ## ⚠️ 判据为什么是"调用方声明"而不是"现查会话内容"（2026-10-25 实测踩到）
        //
        //    天然想法是"拿 `session.content` 的指纹和基线比一下"。**那是错的** ——
        //    走到这里时 `session.content` 已经是**改完之后**的内容（`mutateLocked` 在写锁里
        //    就把会话换成了新那一份），而基线记的是"改之前"的那一版 ⇒ 两者必然不等，
        //    于是**每一次正常保存都被判成"内容过期"**（实测：本机 A 改成 B，基线是 A，
        //    这里比的是 B ⇒ 全线误拦）。
        //
        //    "基线对不对"这个判断只能在**改动之前**做，而 `mutateLocked` 已经在做，
        //    结论随 [KdbxPendingWrite.baselineAligned] 一起递上来。
        //    ⇒ 本方法只负责**执行**这个结论：`false` 就拒写；`null`（旧调用方 / 强制覆盖）
        //    不表态，交由版本令牌那层兜底。
        //
        //    ⚠️ `force` 恒放行：那是用户在冲突对话框里**明确选择**"用本地覆盖远端"，
        //       此时拦下等于让确认按钮失效。
        if (!force && baselineAligned == false) {
            return Result.failure(KdbxWriteFailure.StaleBaseline())
        }

        var checked = KdbxRoundTrip.verifyEncoded(
            bytes, session.database, session.credentials, session.bridge,
        )
        if (!checked.isSafeToWrite && encodedBytes != null) {
            // 复用的脏缓存字节与当前会话不一致（读完缓存后又改了一笔）⇒ 退回现编码当前会话。
            val fresh = KdbxEncoder.encode(session.database, session.bridge)
            checked = KdbxRoundTrip.verifyEncoded(
                fresh, session.database, session.credentials, session.bridge,
            )
        }
        if (!checked.isSafeToWrite) {
            return Result.failure(KdbxWriteFailure.RoundTripFailed(checked))
        }

        // 拿"我以为的最新版"：调用方给了就用它，没给则现取一次。
        //
        // ⚠️ 顺序很重要：**先 stat 再 write**，且 stat 之后绝不重新读内容
        // （重读就变成"读-改-写"三步，窗口反而更大）。这里 stat 只为拿令牌。
        //
        // ⚠️ force = true 时**跳过 stat** —— 用户已经确认要覆盖，再 stat 一次
        //    只会把"远端变成什么样"读进来当条件，必然不满足（就是这个条件挡住的）。
        val currentVersion = when {
            force -> null
            expectedVersion != null -> expectedVersion
            else -> runCatching { source.stat() }.getOrNull()?.versionToken
        }

        val written = runCatching {
            source.write(bytes = checked.bytes, expectedVersion = currentVersion, force = force)
        }.getOrElse { error ->
            // ★ 冲突要单独归类：它不是"网络不好，重试就行"，而是**必须用户拍板**的状态。
            //   混在 IoError 里的话 UI 只会说"保存失败请重试"，而重试永远失败。
            if (error is KdbxFileConflictException) {
                return Result.failure(KdbxWriteFailure.Conflict(error.currentVersion, error))
            }
            return Result.failure(KdbxWriteFailure.IoError(error.message.orEmpty(), error))
        }

        return Result.success(
            KdbxSaveReport(
                targetPath = source.javaClass.simpleName,
                backupPath = null,
                bytesWritten = checked.bytes.size,
                entryCount = checked.entryCountAfter,
                notes = KdbxFidelity.inspect(session.database) + checked.fidelityLosses,
                // 记住写入后服务端给的新版本 —— 下一次条件写要用它，否则会自己跟自己冲突。
                writtenVersion = written.versionToken,
            ),
        )
    }
}

/**
 * 携带结构化原因的异常（`Result` 只能带 Throwable，而 UI 需要区分
 * 「密码错」与「文件读不到」—— 二者的用户动作完全不同）。
 */
class KdbxFailure(val error: KdbxOpenError, cause: Throwable? = null) : Exception(
    when (error) {
        is KdbxOpenError.NotKdbxFile -> "不是 KDBX 文件"
        is KdbxOpenError.EmptyFile -> error.guidance
        is KdbxOpenError.ResourceLimitExceeded -> error.guidance
        is KdbxOpenError.UnsupportedVersion -> error.guidance
        is KdbxOpenError.InvalidCredentials -> invalidCredentialMessage(error.attempted)
        is KdbxOpenError.SourceUnavailable -> error.detail
        is KdbxOpenError.Unknown -> error.detail
        is KdbxOpenError.NotUnlocked -> "请先解锁该密码库"
        KdbxOpenError.RemoteCredentialsMismatch ->
            "远端的库已经换了密码或密钥文件，本机无法自动载入。" +
                "请锁定该密码库，再用新密码解锁。"
    },
    cause,
)

/**
 * 写回的结果报告。
 *
 * 刻意**不返回字节**（字节已经在落盘过程中用掉了）：调用方需要的是
 * 「写成功了吗 / 写去哪了 / 有没有需要告诉用户的保真度提示」。
 */
data class KdbxSaveReport(
    val targetPath: String,
    /** 备份路径；null = 本次没有产生备份（原文件不存在，或备份失败，或来源是网盘）。 */
    val backupPath: String?,
    val bytesWritten: Int,
    val entryCount: Int,
    /** 保真度提示（`KPEX_*` 存在、往返丢失等）。**空不代表绝对无损，只代表没察觉到**。 */
    val notes: List<KdbxFidelityNote>,
    /**
     * ★ 写入后服务端的**新**版本令牌（仅 [Kdbx.saveVia] 会填）。
     *
     * 为什么要带出来：下一次条件写必须用**这个**，而不是写之前那个。
     * 用旧的去写会被服务端判成冲突 —— 也就是**自己跟自己冲突**，
     * 用户会看到一个莫名其妙的"远端已变化"。本地 [Kdbx.save] 恒为 null。
     */
    val writtenVersion: String? = null,
)

/**
 * 写回失败。
 *
 * 用**密封类**而不是一个字符串 message：三种失败的**用户动作完全不同** ——
 * 未解锁要去解锁、往返失败要报告 bug、IO 失败可以重试。
 * 混成一句话的话，UI 只能给出"保存失败"这种没有信息量的提示。
 */
sealed class KdbxWriteFailure(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** 库没解锁（没有会话可写）。 */
    class NotUnlocked : KdbxWriteFailure("请先解锁该密码库再保存")

    /**
     * 往返自检不通过 —— **这是 bug，不是用户的错**。
     *
     * 携带 [result] 以便上报（哪几个条目、哪个字段丢了是定位的关键信息）。
     */
    class RoundTripFailed(val result: KdbxRoundTripResult) : KdbxWriteFailure(
        "保存前的自检未通过，为保护数据已取消写入（${result.mismatches.joinToString("；")}）",
    )

    /**
     * ★ **本机内容已不是远端那一版** —— 写出之前就被写回基线拦下（#185）。
     *
     * 与 [Conflict] 的区别：冲突是**服务端**说"你已经不是最新版"，本类是**我们自己**
     * 在发请求之前就发现"我手里这份内容根本不是远端那一版"（典型：远端变过而没拉，
     * 用户接着编辑，而主写路径拿的仍是本地缓存里的旧令牌 ⇒ 服务端会放行）。
     *
     * 对用户的意义相同：**远端一个字节都没被覆盖，改动也没丢（还在本机）**，
     * 拉下来重做 / 明确选择覆盖都可以。区别是它**没有**远端版本号可带 ——
     * 这次压根没去问远端。
     */
    class StaleBaseline : KdbxWriteFailure(
        "云端有更新还没拉下来，为避免覆盖云端改动已暂停保存（你的修改仍在本地，请先同步）",
    )

    /** 落盘失败（磁盘满 / 权限 / 目标被占用 / 网络断）。 */
    class IoError(detail: String, cause: Throwable? = null) : KdbxWriteFailure(
        detail.ifBlank { "写入文件失败" },
        cause,
    )

    /**
     * ★ **远端已被改动**，本次写入被服务端条件写拒绝 —— 用户数据一个字都没被覆盖。
     *
     * 这是**唯一一种"失败了好事"**的结果：说明条件写生效了。
     * 上层见到它要做的不是重试（**重试会一直失败**），而是转 `CONFLICT` 状态
     * 让用户拍板（用远端覆盖本地 / 用本地覆盖远端 / 两边都留）。
     *
     * @param currentVersion 远端**现在**的版本令牌（null = 来源拿不到）。
     *   用户选"用远端覆盖本地"时，要拉的就是这一版。
     */
    class Conflict(val currentVersion: String?, cause: Throwable? = null) : KdbxWriteFailure(
        "远端已被其他设备修改，为保护数据已取消写入。请选择：用远端覆盖本地 / 用本地覆盖远端 / 保留两份",
        cause,
    )
}

/**
 * 把「来源读不到」翻译成一句**用户能照着做**的话。
 *
 * 从 [Kdbx] object 外提为文件级函数：附件读写接入后 object 已达 detekt 的 40 函数上限，
 * 而这个翻译函数是纯函数（只依赖参数），外提不改变任何行为，只为腾出函数预算。
 */
private fun readFailure(error: Exception): KdbxFailure = KdbxFailure(
    KdbxOpenError.SourceUnavailable(
        error.message?.takeIf { it.isNotBlank() } ?: "无法读取该库文件，请重新选择",
    ),
    error,
)

/** 一次附件写操作的意图（P2）。sealed 让 [Kdbx.applyAttachment] 只有一个入口。 */
sealed interface KdbxAttachmentOp {
    /** 新增附件：[plain] 是明文原始字节，[fileName] 是显示名。 */
    data class Add(val fileName: String, val plain: ByteArray) : KdbxAttachmentOp

    /** 删除附件：[attachmentId] 是 hash hex（即 `VaultAttachment.id`）。 */
    data class Remove(val attachmentId: String) : KdbxAttachmentOp
}
