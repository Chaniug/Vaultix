package io.vaultix.domain

import io.vaultix.model.VaultFido2Credential
import io.vaultix.model.VaultItem
import kotlinx.coroutines.flow.Flow

/**
 * 条目读写入口（Docs/01 ItemRepository）。
 *
 * 实现位于 data:repository。密文 ↔ 明文映射与加解密全部发生在 data 层；
 * UI 只会拿到已解密的 [VaultItem]（仅在解锁会话内存在于内存，见 Docs/09）。
 */
interface ItemRepository {

    /**
     * 观察某个库的条目明文列表（Room 密文快照 + 内存会话密钥解密）。
     *
     * - 库未解锁时发出空列表（UI 不应在未解锁状态进入条目页，此处是兜底）；
     * - 个别条目密文损坏 / 密钥不符时**跳过该条**（服务端脏数据不应拖垮整个列表，
     *   与 CipherMapper 的降级策略一致——列表层面再兜一层，保证可浏览）。
     */
    fun observeItems(vaultId: String): Flow<List<VaultItem>>

    /**
     * 库里是否存在**未删除**条目 —— **锁态可用**，不解密。
     *
     * 用途：自动填充在「一条条目都没有」时不弹解锁 / 搜索面板（但仍挂 SaveInfo，
     * 让新登录照常提示保存）。Bitwarden 库只数 Room 密文行；KDBX 条目只在内存会话中，
     * 锁态无从得知 ⇒ 保守返回 `true`，宁可多弹一次解锁，也不吞掉用户真实存在的条目。
     */
    suspend fun hasAnyItems(vaultId: String): Boolean

    /**
     * 观察回收站明文列表（deletedDate 非空的行；服务端回收站保留 30 天，
     * 被服务端永久清除的行会在下次成功全量同步后被收敛删除）。
     *
     * 每行附带 [TrashEntry.deletedDate]（ISO-8601），供 UI 做自动清理倒计时。
     */
    fun observeTrash(vaultId: String): Flow<List<TrashEntry>>

    /**
     * 观察单个条目明文（详情页用）。
     *
     * - [itemId] 属于其它库 / 库未解锁 / 条目不存在 → null；
     * - 本地编辑/删除后由 Room 流自动重发最新值。
     */
    fun observeItem(vaultId: String, itemId: String): Flow<VaultItem?>

    /**
     * 观察各条目的**云端同步状态**（列表行尾小云图标的数据源，见 `.ai/ISSUES.md` #76）。
     *
     * 返回 `Map<条目 id, 是否已同步上云>`：
     * - `true`  → 该条在服务端已是最新（图标：实心云）；
     * - `false` → 本地有未推送的改动（CREATE / UPDATE 还在 pending_ops 里，图标：云加斜杠）；
     * - 不在 map 里的 id → 按 `true` 处理（新建后立即可见、尚未入队的瞬间）。
     *
     * ⚠️ 判据只取**条目级**操作（CREATE / UPDATE）：删除类操作对应的条目在列表里本就不可见，
     * 让它们参与判定只会把已删条目标成「待推送」。
     *
     * ⚠️ KDBX 库恒返回空 map：KDBX 没有「云端」这一层（文件即存储），
     * 给它画云图标是在编造一个不存在的状态。
     */
    fun observeSyncStates(vaultId: String): Flow<Map<String, Boolean>>

    /**
     * 新建条目：
     * 1. 分配本地 uuid，密文化后落 Room（列表立即可见，离线安全）；
     * 2. 写入 pending_ops 队列；
     * 3. 随即轻量推送（`POST /ciphers`，不等整库下载，见 Bastion 事故教训）。
     *
     * @param item 传明文字段即可；[VaultItem.id] 会被实现覆盖（本地临时 id）。
     * @return [VaultSaveOutcome.Synced] = 已推上云；[VaultSaveOutcome.Queued] =
     *         已落本地待联网推送（下次同步自动重试）。
     */
    suspend fun createItem(vaultId: String, item: VaultItem): Result<VaultSaveOutcome>

    /**
     * 更新条目：明文 → 密文 → 覆盖本地行（id/revisionDate/folderId 不变）→
     * UPDATE 入队 → 轻量推送（`PUT /ciphers/{id}`）。
     *
     * ⚠️ 与新建不同：更新**沿用原 id**，服务端无新 id，无重映射。
     */
    suspend fun updateItem(vaultId: String, item: VaultItem): Result<VaultSaveOutcome>

    /**
     * 软删除（移至回收站，Docs/08 S19 口径）：
     * 本地行标记 deletedDate（列表立即隐藏）→ SOFT_DELETE 入队 → 轻量推送
     * （`DELETE /ciphers/{id}`；服务端 30 天后自动永久清理）。
     */
    suspend fun softDeleteItem(vaultId: String, itemId: String): Result<VaultSaveOutcome>

    /**
     * 从回收站恢复：
     * 本地行清除 deletedDate（列表立即恢复显示）→ RESTORE 入队 → 轻量推送
     * （`PUT /ciphers/{id}/restore`）。离线时本地先行、队列联网补推。
     */
    suspend fun restoreItem(vaultId: String, itemId: String): Result<VaultSaveOutcome>

    /**
     * 永久删除（不可恢复）：
     * DELETE 入队 → 删除本地行 → 轻量推送（`DELETE /ciphers/{id}/delete`）。
     * 离线时本地行已移除，队列保留，联网后推送（服务端 404 = 已删除 → 弃单）。
     */
    suspend fun permanentDeleteItem(vaultId: String, itemId: String): Result<VaultSaveOutcome>

    /**
     * 回收站自动清理（批次③，对齐 Bastion TrashViewModel.cleanupExpiredItemsNow）：
     * 把删除时间早于 `now - [autoDeleteDays]` 天的回收站行按 [permanentDeleteItem]
     * 同口径处理（DELETE 入队 → 删本地行 → 轻量推送），保证离线时服务端也会被删。
     *
     * @param autoDeleteDays 保留天数；`<= 0` 表示不自动清空（直接返回 0，无副作用）。
     * @return 本次实际清理的条数（失败静默为 0——清理是后台辅助动作，不打断 UI）。
     */
    suspend fun cleanupExpiredTrash(vaultId: String, autoDeleteDays: Int): Int

    /**
     * 设置某登录条目的通行密钥集合（整体替换）。
     *
     * 通行密钥**永远绑定在某个登录条目（密码条目）上**（对齐 Bitwarden login.fido2Credentials），
     * 不存在独立的通行密钥条目。本方法用于「保存通行密钥」（追加到该登录条目）与
     * 「删除通行密钥」（过滤掉指定 credentialId 后整体写回）。
     *
     * 实现：取出该条目当前明文 → 替换其 [VaultItem.fido2Credentials] → 走 [updateItem]
     * 的合并写回（toUpdateRequest 按 credentialId **保留未改动条目的服务端原密文**，
     * 仅对新增条目加密 —— 防止私钥材料被覆写成 null，见 P0 审计）。
     */
    suspend fun updateFido2Credentials(
        vaultId: String,
        itemId: String,
        credentials: List<VaultFido2Credential>,
    ): Result<VaultSaveOutcome>

    /**
     * 从登录条目移除单个通行密钥（按 credentialId 过滤后整体写回）。
     *
     * 注意：仅移除本地的该凭证引用；若服务端另存了密钥材料，下次全量同步可能重新下发，
     * 与 Bitwarden/Keyguard 的行为一致（通行密钥由服务器/平台管理，客户端删除为本地视图收敛）。
     */
    suspend fun removeFido2Credential(
        vaultId: String,
        itemId: String,
        credentialId: String,
    ): Result<VaultSaveOutcome>

    /**
     * 下载并解密一个附件，明文写入 [sink]（**不关闭** —— 生命周期归调用方）。
     *
     * - Bitwarden 来源：签名 URL 下载（无鉴权 client）→ 解包附件密钥 →
     *   先验 MAC、再解密（未认证内容一个字节都不会写进 [sink]）。
     * - KDBX 来源（P1 · 2026-11-28）：按 `VaultAttachment.id`（hash hex）从会话库里
     *   现取明文并写入 [sink]，走 kotpass 0.13.0 公开 binary API，不常驻 `VaultItem`。
     *
     * @return 成功时携带写出的明文字节数。
     */
    suspend fun downloadAttachment(
        vaultId: String,
        itemId: String,
        attachmentId: String,
        sink: java.io.OutputStream,
    ): Result<Long>

    /**
     * 上传一个新附件（Bitwarden 专用端点，P0 · 2026-11-28）。
     *
     * 明文字节由 UI 从系统文件选择器读入后传入 —— 仓储层不依赖 Android `Uri`。
     * 成功后用响应的 `cipherResponse.attachments` 更新本地列表，**不入普通同步队列**。
     */
    suspend fun addAttachment(
        vaultId: String,
        itemId: String,
        fileName: String,
        plain: ByteArray,
    ): Result<Unit>

    /** 删除一个附件（Bitwarden 专用端点，404 视同已删除）。 */
    suspend fun removeAttachment(
        vaultId: String,
        itemId: String,
        attachmentId: String,
    ): Result<Unit>
}

/** 新建条目后的落点状态。 */
enum class VaultSaveOutcome {
    /** 已推送到服务器（本地行按服务端 id 重建） */
    Synced,

    /**
     * 已**安全落到本机**，同步是后续的事。
     *
     * ## 两种来源共用这一个值（2026-10-01 KDBX 写回接入时确认）
     *
     * | 来源 | 实际含义 |
     * |---|---|
     * | Bitwarden | 网络不可用 ⇒ 已落本地密文行并进入 `pending_ops` 待推送队列 |
     * | KDBX（网盘库） | 已落本地缓存 ⇒ 由同步编排器稍后上传 |
     * | KDBX（本地 SAF 库） | **已写进文件本身** —— 这个库根本没有"云端"，也就不存在"稍后同步" |
     *
     * ⚠️ 正因为第三行，UI 文案**不许**再写"联网后自动同步"（对本地库是假信息）。
     * 云端的真实状态由 `VaultSummary.syncStatus`（待上传角标）单独表达，不靠这句文案承担。
     */
    Queued,
}

/**
 * **该库当前不可写**（拒绝保存，且**未做任何改动**）。
 *
 * ## 为什么需要它（2026-09-17，`.ai/ISSUES.md` #106）
 *
 * KDBX 库目前是 **M2 阶段 A（只读）**：条目活在 `data:kdbx` 的内存会话里，
 * **没有写回**（阶段 B 未做）。而写路径原先**没有按库类型分流** —— 读走
 * `Kdbx.contentOf`、写无条件进 Room ⇒ 在 KDBX 库里新建条目会写出一条
 * **Room 孤儿行**（读侧永远看不到），用户看到的是"保存成功、条目却没出现"。
 *
 * 本异常把那种**静默丢失**换成**诚实的拒绝**：不改任何状态、明确告诉用户为什么。
 *
 * ⚠️ 它是**业务层拒绝**，不是故障：`Result.failure` 携带它，调用方照常按失败处理
 * （`SaveEvent.Failed` / `UiEvent.SaveFailed`），用户看到 [message]。
 * 之所以用异常而不是给 `VaultSaveOutcome` 加一个 `ReadOnly` 常量：本文件所在的
 * 数据层已有同一惯例（`error("条目不存在：…")` / `require(existing.vaultId == vaultId)`），
 * 且能**零改动**复用现有的 `onFailure { error.message }` 链路。
 *
 * @param vaultId 被拒绝的库 id —— **只作诊断字段**，刻意**不拼进** [message]
 *   （`message` 会直接显示给用户，UUID 对她没有意义）。
 */
class ReadOnlyVaultException(
    val vaultId: String,
    /**
     * 给用户看的原因（会直接显示）。
     *
     * ⚠️ 2026-10-01 起它**不再是"整个库只读"**：KDBX 的**条目**已经能增删改
     * （见 `data:repository` 的 `KdbxItemRepository`）。剩下的不可写只有两块：
     * ① **通行密钥**（`KPEX_*` 由浏览器 / 服务端创建，客户端只读）；
     * ② 旧孤儿行的回收站清理（#106 修之前留下的脏数据，不许再碰）。
     * ⇒ 文案必须由调用方按**具体动作**给，别再用一句"库只读"概括两种不同的事。
     */
    reason: String = "KDBX 密码库不支持这个操作",
) : Exception(reason)

/**
 * 回收站行：明文条目 + 删除时间。
 *
 * [deletedDate] 为 ISO-8601 字符串（与数据库行一致；本地写入 `Instant.now().toString()`，
 * 服务端同步下行同格式），供 `TrashCleanupPolicy` 计算剩余天数倒计时。
 *
 * ⚠️ **可为 null**（2026-10-01，施工单 S5）：KDBX 库**没有"删除时间"这个概念** ——
 * 删除只是把条目挪进回收站分组，`<Times>` 里压根没有对应的字段
 * （现存的最接近者是"最后修改时间"）。此前为了凑这个非空类型，KDBX 侧只能返回空列表
 * （于是**删掉的条目在回收站页根本看不见**）。
 * ⇒ 与其编一个时间填进来，不如让"没有"这件事说得出口：`null` = 库里没记这个时刻，
 *   UI 据此不显示倒计时（`TrashCleanupPolicy` 对 null 的行为与"解析失败"一致：不清理、不倒计时）。
 */
data class TrashEntry(
    val item: VaultItem,
    val deletedDate: String?,
)
