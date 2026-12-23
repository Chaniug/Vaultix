package io.vaultix.vaultix.ui.vaultlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.data.repository.BitwardenSyncOrchestrator
import io.vaultix.data.repository.LegacyQuickUnlockCleanup
import io.vaultix.data.repository.LocalUnlockEnrollment
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.KdbxSyncReport
import io.vaultix.domain.KdbxSyncRepository
import io.vaultix.domain.UnlockRecoveryRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.domain.VaultSyncStatus
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.KdbxConflictChoice
import io.vaultix.vaultix.ui.settings.QuickUnlockController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * 库列表。
 *
 * - vaults：库列表（含锁定状态）
 * - syncStatuses：各库同步运行时状态（同步中 / 最近错误），供卡片行内轻提示
 * - quickUnlockSuggest：登录后引导横幅对象——「已解锁但未启用本地快速解锁」
 *   且用户未点过「以后再说」时出现（设备能力由 UI 层判定）
 * - [Event.PromptForEnroll]：UI 收到即弹 BiometricPrompt，认证成功回调
 *   [enrollWithCipher] 完成密钥包裹
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VaultListViewModel @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val preferences: VaultixPreferences,
    private val syncOrchestrator: BitwardenSyncOrchestrator,
    /**
     * 快速解锁（能力级）备料器。
     *
     * ⚠️ 库列表横幅与设置页**共用同一个控制器**（[QuickUnlockController]）。
     * 2026-09-16 之前这里是**第三份**单库实现（与设置页那份互为复制品），
     * 注释还自称"与设置页同一条路径" —— 实际是两套代码，只可能修好一边。
     */
    private val localUnlockEnrollment: LocalUnlockEnrollment,
    /**
     * KDBX 网盘同步（OneDrive / WebDAV）。
     *
     * ⚠️ 与 [syncOrchestrator] 是**两套**：那个是 Bitwarden 的账号全量同步。
     * 两者的冲突语义不同（服务端 revision 仲裁 vs 条件写 + 用户拍板），
     * 不合并（见 `KdbxSyncRepository` 的说明）。
     */
    private val kdbxSyncRepository: KdbxSyncRepository,
    /**
     * 旧「每库信封」模型残留的检测与清理（房子化批次 2）。
     *
     * ⚠️ 这里也要注入：横幅「启用」与设置页**共用同一个控制器**，从这个入口
     * 登记成功时同样要清掉旧残留（否则老用户从横幅配完，垃圾仍留在设备上）。
     */
    private val legacyQuickUnlockCleanup: LegacyQuickUnlockCleanup,
    /**
     * 快速解锁失效善后（批次 4，定稿 §6）。
     *
     * ⚠️ 注入到 [QuickUnlockController] 而不是在这里直接用：本轮的唯一用途是读
     * 「指纹门锁待重装」标记来渲染副标题，那是控制器状态组装的一部分。
     */
    private val unlockRecovery: UnlockRecoveryRepository,
) : ViewModel() {

    sealed interface Event {
        data object Removed : Event
        data class RemoveFailed(val notice: SyncNotice) : Event

        /**
         * KDBX 网盘同步结束（成功路径）。
         *
         * ⚠️ 携带 [SyncNotice] 而不是 `String`：这里的文案**一半是我们自己写的**
         * （"已上传到云端"）、一半是编排器翻译好的 —— 混成 `String` 就再也分不清
         * 哪句漏进了 Kotlin（审计 §3.4 的原始病灶）。
         */
        data class KdbxSynced(val notice: SyncNotice) : Event

        /**
         * ★ 需要用户拍板的同步冲突 —— UI **必须**弹三个选项的对话框
         * （见 `KdbxConflictDialog`）。
         *
         * ⚠️ 它不是"错误"，不能混进 [KdbxSyncFailed] 用一句 toast 带过：
         * 冲突要用户做一次**有代价的**选择，一句提示会把它变成"哦，失败了啊"。
         */
        data class KdbxConflict(val vaultId: String, val vaultName: String) : Event

        /** KDBX 网盘同步失败（网络 / 凭据 / IO）；可重试。同 [KdbxSynced] 的分型理由。 */
        data class KdbxSyncFailed(val notice: SyncNotice) : Event
    }

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 4)
    val events: SharedFlow<Event> = _events

    /**
     * 「快速解锁」登记控制器（**与设置页共用同一实现**）。
     *
     * 库列表页只用到它的一件事：横幅的「启用」——把该库纳入生效范围并立刻配指纹。
     * 其余（范围管理 / PIN / 关闭）都在「设置 → 密码库管理 → 快速解锁」里。
     */
    val quickUnlock: QuickUnlockController by lazy {
        QuickUnlockController(
            vaultRepository = vaultRepository,
            enrollment = localUnlockEnrollment,
            preferences = preferences,
            cleanup = legacyQuickUnlockCleanup,
            // 失效善后（批次 4）：本轮只用来读「指纹门锁待重装」标记。
            recovery = unlockRecovery,
            scope = viewModelScope,
        )
    }

    /**
     * 库列表；WhileSubscribed(5s)：切后台停止收集后保留最近值。
     *
     * ## ⚠️ 类型是可空的，`null` = **还不知道**（2026-11-09，用户真机反馈闪帧）
     *
     * 原类型 `List<VaultSummary>`、初值 `emptyList()` ⇒ 页面把"查询还没回来"读成
     * "一个库都没有"，于是每次**清栈重建**进入本页（「切换密码库」走
     * `navigateToRoot(VaultListRoute)`）都会先画 1–3 帧**品牌首启页**
     * （「连接 Bitwarden / 本地 KDBX 文件」），再跳成列表。
     *
     * 这正是 `.ai/issues/06` #84 的判据第二次被违反：
     * **「空」有三种状态（加载中 / 真的空 / 查无结果），塌进一个 `isEmpty()` 就出假空态。**
     * ⇒ 用可空类型把"未知"建出来，让它在类型上无法被当成"空"。
     *   `null` 只表示"查询尚未返回"，一旦返回就永不再造 `null`（`observeVaults` 不发射 null）。
     *
     * ⚠️ 不接受"初值给 emptyList + 界面加一个 loading 布尔"的写法：两个字段能组合出
     *   `loading = false && empty`（= 已知且为空）与 `loading = true && empty` 等四种组合，
     *   其中两种无意义。可空类型只有两种状态，**不可能配错**（同 8.11 §多态压成二值开关）。
     */
    val vaults: StateFlow<List<VaultSummary>?> = vaultRepository.observeVaults()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null,
        )

    /** 各库同步状态（编排器 per-vault；空 map = 从未同步过，不显示）。 */
    val syncStatuses: StateFlow<Map<String, VaultSyncStatus>> = syncOrchestrator.statusByVault
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyMap(),
        )

    /**
     * 首个「已解锁但**尚未**能快速解锁」的库（banner 对象；null = 不显示）。
     *
     * ⚠️ 2026-11-01 修 #222：此前先 `firstOrNull { it.id in unlocked }` 挑出**第一个已解锁
     * 的库**、再只问它一个能不能快解。若那个库早已启用（`available == true`），结果就是
     * `null` —— 排在它后面的新库**永远查不到**。用户看到的现象正是
     * 「新加的库不会自动关联快速解锁，也没有任何提示」。
     * ⇒ 现在对**每个**已解锁的库各问一次，取第一个真正还不能快解的；
     * 且仍用 Flow 组合（而不是一次性读取）保持响应性：任一库启用后横幅会自动消失。
     */
    val quickUnlockSuggest: StateFlow<VaultSummary?> =
        combine(
            vaultRepository.observeVaults(),
            vaultRepository.observeUnlockedVaultIds(),
            preferences.isQuickUnlockPromptDismissed(),
        ) { vaults, unlocked, dismissed ->
            // 「以后再说」⇒ 整批不提示（对**未来新库**的永久静音已由 #222 P2 修掉）。
            if (dismissed) emptyList() else vaults.filter { it.id in unlocked }
        }.flatMapLatest { candidates ->
            if (candidates.isEmpty()) {
                flowOf(null)
            } else {
                // 房子化：banner 语义 = 「该库未纳入快速解锁范围」
                //（指纹门锁全局开关 && 该库房间信封是否存在）。
                val availability = candidates.map { vault ->
                    vaultRepository.fingerprintQuickUnlockAvailable(vault.id)
                        .map { available -> vault to available }
                }
                combine(availability) { pairs ->
                    pairs.firstOrNull { (_, available) -> !available }?.first
                }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null,
        )

    /** 用户点「以后再说」：不再打扰（设置页仍可启用）。 */
    fun dismissQuickUnlockPrompt() {
        viewModelScope.launch { preferences.setQuickUnlockPromptDismissed(true) }
    }

    /**
     * 移除库：本地数据删除（repository 清会话/队列/行）→ 编排器清该库同步状态
     * （退避任务/状态流）。云端数据不受影响；失败发 [Event.RemoveFailed]。
     */
    fun removeVault(vaultId: String) {
        viewModelScope.launch {
            runCatching {
                // 清 Room 行 / 凭据 / 落盘缓存 / 派生密钥缓存，全部放 IO：
                // 留在 Main 上点「移除」会卡住列表页。
                withContext(Dispatchers.IO) { vaultRepository.removeVault(vaultId) }
            }
                .onSuccess {
                    syncOrchestrator.clearVault(vaultId)
                    _events.emit(Event.Removed)
                }
                .onFailure { error ->
                    _events.emit(
                        Event.RemoveFailed(
                            error.message?.let(SyncNotice::Detail)
                                ?: SyncNotice.Res(R.string.error_unknown_no_detail),
                        ),
                    )
                }
        }
    }

    /**
     * 手动触发一次 KDBX 网盘同步。
     *
     * ## `localChangedSinceLastSync` 传什么
     *
     * ⚠️ 2026-10-01（施工单 S3）：**现查** `KdbxSyncRepository.localChangedSinceLastSync`
     * （读持久化的 `vaults.syncStatus`）。
     *
     * 此前这里恒传 `true`（"本地可能改过"），理由是当时**没有**可靠判据：
     * 条目级编辑发生在别处，没往这里上报。两种误判的代价不对等 ——
     * - 传 `false` 而本地其实改过 ⇒ 编排器判"两边都没变" ⇒ **改动永远推不上去**（数据丢失）；
     * - 传 `true` 而本地其实没改 ⇒ 最多多报一次冲突（用户点一下"用远端覆盖"即可）。
     *
     * ⇒ 保守传 `true` 在当时是对的。现在条目写回已经会 `markLocalEdited`
     * （`KdbxItemRepository.persist`），持久化的 `syncStatus` 就是**那笔 dirty 标记**
     * ⇒ 可以精确判定，不必再用"猜有"换"不丢"。
     */
    fun syncKdbxVault(vaultId: String) {
        viewModelScope.launch {
            val localChanged = kdbxSyncRepository.localChangedSinceLastSync(vaultId)
            when (val report = kdbxSyncRepository.sync(vaultId, localChangedSinceLastSync = localChanged)) {
                is KdbxSyncReport.InSync ->
                    _events.emit(Event.KdbxSynced(SyncNotice.Res(R.string.kdbx_sync_in_sync)))

                is KdbxSyncReport.Uploaded ->
                    _events.emit(Event.KdbxSynced(SyncNotice.Res(R.string.kdbx_sync_uploaded)))

                is KdbxSyncReport.Downloaded ->
                    _events.emit(Event.KdbxSynced(SyncNotice.Res(R.string.kdbx_sync_downloaded)))

                // ★ 冲突：交给 UI 弹三选项对话框，这里不发 toast。
                is KdbxSyncReport.Conflict -> emitConflict(vaultId)

                // ★ S2：远端有更新、本地没改 ⇒ **真的去拉**。
                //   此前只 toast 一句"重新解锁后会拉取" —— 那句话承诺了一件
                //   **没人去做的事**（解锁流程读的是缓存/远端，与这次同步无关），
                //   用户拿不到新数据，只能一直看着"云端有更新"的角标。
                is KdbxSyncReport.NeedsReload -> pullRemote(vaultId)

                is KdbxSyncReport.NoCloudSource ->
                    // ★ 2026-11-10 晚：本地 KDBX 点同步会走到这里（编排器直接挡下）。
                    //   原文案「还没有配置云端来源」读起来像用户漏配了一项 ——
                    //   对本地文件应该说的是"它本来就不需要云端"，所以这里不是失败。
                    _events.emit(Event.KdbxSynced(SyncNotice.Res(R.string.kdbx_sync_local_only)))

                is KdbxSyncReport.Failed ->
                    _events.emit(Event.KdbxSyncFailed(SyncNotice.Detail(report.reason)))

                // ★ #185 写回基线：本机这份不是云端那一版 ⇒ 服务器拒绝了写入。
                //   ⚠️ 这里**不能**报成功，也不能顺手去 pull —— 用户的改动还在内存/缓存里，
                //   自动拉取会把它盖掉。只如实告诉他"先同步，再重做"。
                is KdbxSyncReport.StaleBaseline ->
                    _events.emit(
                        Event.KdbxSyncFailed(SyncNotice.Res(R.string.kdbx_sync_stale_baseline)),
                    )
            }
        }
    }

    /**
     * 用户在冲突对话框里做了选择。
     *
     * ⚠️ [KdbxConflictChoice.DecideLater] **也必须**走到仓储（`defer`）而不是
     * 单纯关掉对话框：状态还停在 `SYNCING` 的话，界面上是一个**永远转不完的圈**。
     */
    fun resolveKdbxConflict(vaultId: String, choice: KdbxConflictChoice) {
        viewModelScope.launch {
            // ★ #242：整个解决过程必须兜住异常。            //
            //   此前这里没有任何 try/catch：`resolveUsingLocal` 内部虽然把 IO 失败
            //   收成了 `Result`，但**会话/编码/DAO 任一环节抛出**（例如 KDF 级别的
            //   编码失败、`markResolved` 的数据库写失败）就会让这个协程直接死掉 ——
            //   `launch` 的异常默认抛给 `CoroutineExceptionHandler`，在 ViewModel
            //   scope 里表现为**静默终止**：没有任何提示，`pendingConflict` 已被 UI 清空，
            //   用户看到的就是「点了覆盖 → 对话框没了 → 页面卡在那个库上，什么也没发生」。
            //
            //   ⚠️ 兜住之后**必须**把状态从 SYNCING 拉回一个有意义的终态，
            //   否则界面是一个永远转不完的圈（与 `markDeferred` 的 KDoc 同一个理由）。
            runCatching {
                when (choice) {
                    KdbxConflictChoice.KeepLocalUpload ->
                        emitResolve(
                            kdbxSyncRepository.resolveUsingLocal(vaultId),
                            SyncNotice.Res(R.string.kdbx_sync_kept_local),
                        )

                    KdbxConflictChoice.KeepRemoteDownload ->
                        emitResolve(
                            kdbxSyncRepository.resolveUsingRemote(vaultId),
                            SyncNotice.Res(R.string.kdbx_sync_kept_remote),
                        )

                    KdbxConflictChoice.DecideLater -> {
                        kdbxSyncRepository.defer(vaultId)
                        // 不提示：用户明确选了"稍后"，弹一句"已稍后处理"是噪音。
                    }
                }
            }.onFailure { error ->
                // 异常兜底：先尽力把状态拉回 CONFLICT（可再次触发），再如实报错。
                // ⚠️ defer 本身也可能失败（数据库写不进去），它失败就真的只能报错了 ——
                //   两层 runCatching 是刻意的：**不许**因为兜底动作失败而再吞掉一次错误。
                runCatching { kdbxSyncRepository.defer(vaultId) }
                // ⚠️ 兜底那句是我们自己写的 ⇒ 走 `Res`，**不进 Kotlin**（审计 §3.4）。
                //   有 `error.message` 时仍原样展示（那是能定位问题的信息），
                //   它是来源层翻译好的一句话，`Detail` 的语义正好是"原样展示"。
                val detail = error.message?.takeIf { it.isNotBlank() }
                _events.emit(
                    Event.KdbxSyncFailed(
                        detail?.let(SyncNotice::Detail)
                            ?: SyncNotice.Res(R.string.kdbx_sync_resolve_failed),
                    ),
                )
            }
        }
    }

    /**
     * 拉取云端更新（施工单 S2）。
     *
     * ⚠️ 仓储侧已保证"本地有未上传改动时不拉"（那会丢数据）⇒ 这里只会看到
     * 「拉到了」/「两边都改了，要拍板」/「失败（多半是会话换不了）」三种结果。
     */
    private suspend fun pullRemote(vaultId: String) {
        when (val report = kdbxSyncRepository.pull(vaultId)) {
            is KdbxSyncReport.Downloaded ->
                _events.emit(Event.KdbxSynced(SyncNotice.Res(R.string.kdbx_sync_downloaded)))

            is KdbxSyncReport.Conflict -> emitConflict(vaultId)

            is KdbxSyncReport.Failed ->
                _events.emit(Event.KdbxSyncFailed(SyncNotice.Detail(report.reason)))

            else ->
                _events.emit(Event.KdbxSyncFailed(SyncNotice.Res(R.string.kdbx_sync_pull_failed)))
        }
    }

    /** 冲突：交给 UI 弹三选项对话框，这里不发 toast（与 `syncKdbxVault` 的处理一致）。 */
    private suspend fun emitConflict(vaultId: String) {
        val name = vaultRepository.observeVaults().first()
            .firstOrNull { it.id == vaultId }?.name ?: "该密码库"
        _events.emit(Event.KdbxConflict(vaultId = vaultId, vaultName = name))
    }

    private suspend fun emitResolve(report: KdbxSyncReport, successMessage: SyncNotice) {
        when (report) {
            is KdbxSyncReport.Uploaded,
            is KdbxSyncReport.Downloaded,
            is KdbxSyncReport.InSync,
            -> _events.emit(Event.KdbxSynced(successMessage))

            is KdbxSyncReport.Failed ->
                _events.emit(Event.KdbxSyncFailed(SyncNotice.Detail(report.reason)))

            // 用户在对话框里选了覆盖，但远端在这期间又变了（极端竞态）。
            // ⚠️ 不能报"成功了" —— 那会让用户以为已经覆盖，实际根本没写进去。
            is KdbxSyncReport.Conflict ->
                _events.emit(
                    Event.KdbxSyncFailed(SyncNotice.Res(R.string.kdbx_sync_remote_changed_again)),
                )

            // 理论上到不了：这两个分支只在"还没开始同步"时出现。
            is KdbxSyncReport.NeedsReload ->
                _events.emit(Event.KdbxSyncFailed(SyncNotice.Res(R.string.kdbx_sync_needs_reload)))

            is KdbxSyncReport.NoCloudSource ->
                _events.emit(
                    Event.KdbxSyncFailed(SyncNotice.Res(R.string.kdbx_sync_no_cloud_source)),
                )

            // #185：用户在对话框里选了"用本机覆盖"，但本机这份根本不是云端那一版
            // （云端有更新还没拉过）⇒ 写回基线把它拦下了。同样不能报成功。
            is KdbxSyncReport.StaleBaseline ->
                _events.emit(
                    Event.KdbxSyncFailed(SyncNotice.Res(R.string.kdbx_sync_stale_baseline)),
                )
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
