/*
 * Vaultix — app:ui · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import io.vaultix.data.repository.BitwardenSyncOrchestrator
import io.vaultix.domain.KdbxSyncReport
import io.vaultix.domain.KdbxSyncRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.domain.VaultSyncReport
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.KdbxSourceTarget
import io.vaultix.vaultix.ui.common.kdbxSourceTargetOf
import io.vaultix.vaultix.ui.vaultlist.SyncNotice
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * **逐库动作**（锁定 / 同步 / 退出 / 移除）的交互与执行。
 *
 * ## 为什么要有这个类（定稿 §11.10）
 *
 * 病根是**「退出数据库」是一个全局动作、范围不可见** ⇒ 用户误点一次就以为数据丢了。
 * 修它需要的不是"加一道确认"，而是**让每个库有自己的动作** —— 范围写在被点的那一行上，
 * 不可能再误伤别的库。本类就是这些"逐库动作"的执行处。
 *
 * ## 为什么不放进 `SettingsViewModel` / `VaultRepositoryImpl`
 *
 * - `VaultRepositoryImpl` 已**顶格 40 个函数**（detekt `TooManyFunctions`），再加就红；
 * - `SettingsViewModel` 也接近上限，且它管的是**偏好**，不是"对一个库做一件事"。
 * ⇒ 与 `QuickUnlockController` 同一套路：**独立控制器 + 独立状态流**。
 *
 * ## ★ 按钮按能力显示（不是全列出来再禁用）
 *
 * | 动作 | 本地 KDBX（`content://`） | 网盘 KDBX（`webdav:` / `onedrive:`） | Bitwarden |
 * |---|---|---|---|
 * | 锁定 | ✅ | ✅ | ✅ |
 * | 同步 | ❌ | ✅ | ✅ |
 * | 退出 | ❌ | ❌ | ✅ |
 * | 移除 | ✅ | ✅ | ✅ |
 *
 * - **本地 KDBX 没有「同步」**：它的真相就是那个文件本身，没有"另一端"可比；
 * - **KDBX 没有「退出」**：KDBX 没有账号、没有 token、条目也不落 Room ——
 *   「退出」与「锁定」是同一件事，给两个名字只会让人以为它们不同。
 *
 * ⚠️ 判据用**现成的 `origin` 前缀**（`KdbxFileSourceResolver` 那张表就是这么判的），
 * **不新加 `sourceType` 列** —— 一加就是两处真相，必然漂移。
 *
 * ## 同步的 `localChangedSinceLastSync` 从哪来
 *
 * `KdbxSyncRepository.sync` 要求调用方告诉它"本地改过没有"，**实现层不去猜**
 * （猜错两个方向都糟）。
 *
 * ⚠️ 2026-10-01（施工单 S3）：这个值**必须现查**
 * （`KdbxSyncRepository.localChangedSinceLastSync`，读持久化的 `vaults.syncStatus`），
 * **不能读 UI 传入的 `VaultSummary.syncStatus` 快照** —— 快照可能在 Room 刷新之前
 * 就被点掉 ⇒ 判"没改" ⇒ 同步报"无变化"，而**改动根本没上传**（静默）。
 */
class VaultActionsController(
    private val vaultRepository: VaultRepository,
    private val kdbxSyncRepository: KdbxSyncRepository,
    private val scope: CoroutineScope,
    /**
     * Bitwarden 同步编排器：移除 / 退出后清掉该库的运行时状态与退避任务。
     *
     * ⚠️ 2027-01-01：此前只有「库列表页移除」调了 `clearVault`；从「密码库管理」页
     * 移除或退出时不调 ⇒ 已删库的退避任务（最长 15 分钟档）还会继续触发同步、
     * 重加同一服务器时看到上一代的错误/重试态。收口到本控制器，两条路径一致。
     */
    private val bitwardenSync: BitwardenSyncOrchestrator,
) {

    /** 需要用户拍板的四种情形（一次只会有一种，故用一个可空字段而不是四个布尔）。 */
    sealed interface Dialog {

        /** 退出某库（清本机缓存，需重新登录）。 */
        data class SignOut(val vault: VaultSummary) : Dialog

        /** 移除某库（只删本机这一行）。 */
        data class Remove(val vault: VaultSummary) : Dialog

        /** 网盘同步撞上"两边都改了"，必须用户拍板（**重试永远好不了**）。 */
        data class Conflict(val vault: VaultSummary) : Dialog

        /** 结果反馈（成功 / 失败都要有，见下方「不做静默失败」）。 */
        data class Result(val outcome: Outcome, val vaultName: String) : Dialog
    }

    /**
     * 一次动作的结论。
     *
     * ⚠️ 为什么**失败也是一态**：静默失败是本项目反复踩的坑（见 `.ai/README.md`
     * 「今天的共同病根」）。同步失败若不报，用户会以为"已经传上去了"。
     */
    sealed interface Outcome {
        data object Locked : Outcome

        data object SignedOut : Outcome

        data object Removed : Outcome

        /** 同步完成（网盘同步没有条目数概念时 [count] 为 null）。 */
        data class Synced(val count: Int?) : Outcome

        /** 两边一致，什么都没做 —— 这不是失败，要如实说"没变化"。 */
        data object SyncUnchanged : Outcome

        /**
         * 同步失败。
         *
         * ⚠️ 理由是 [SyncNotice] 而不是 `String`：本分支三种来源（`Blocked` /
         * `Retryable` / `Fatal`）给的是来源层翻译好的话，而 `pullRemote` 的 `else`
         * 分支是**我们自己**写的一句 —— 混成 `String` 就分不清了（审计 §3.4）。
         */
        data class SyncFailed(val reason: SyncNotice) : Outcome

        data object SyncUnsupported : Outcome

        /**
         * 🔴 远端更新、本地未改，但替换本地会话**需要重新解锁**。
         *
         * ⚠️ 必须与"已同步"分开：当成成功，用户会以为自己已经在看最新内容。
         */
        data object SyncNeedsUnlock : Outcome

        /**
         * ★ 库是**锁着的**，同步做不了（施工单 S4）。
         *
         * 此前落在 [SyncFailed] 上，文案是 `Kdbx.saveVia` 那句「请先解锁该密码库」——
         * 它没错，但是一条**死路**：用户看到一句失败，却不知道下一步该干什么
         * （而且这句话是在**跑完一趟必然失败的同步**之后才出现的）。
         * ⇒ 在入口就挡住并单独成态：文案说"解锁后才能同步"，是**下一步**而不是失败。
         */
        data object SyncLocked : Outcome

        /**
         * ★ **本机内容不是云端那一版**，保存被写回基线拦下（#185）。
         *
         * ⚠️ 必须与 [SyncFailed] 分开：失败意味着"重试可能好"，
         * 而这里**重试一定还是同一个结果** —— 该做的是**先同步**把云端拉下来。
         * 文案要给下一步，而不是一句"保存失败"。
         */
        data object SyncStaleBaseline : Outcome

        data class Failed(val detail: String) : Outcome
    }

    private val _dialog = MutableStateFlow<Dialog?>(null)

    /** 当前要展示的对话框；null = 没有。 */
    val dialog: StateFlow<Dialog?> = _dialog.asStateFlow()

    private val _busyVaultId = MutableStateFlow<String?>(null)

    /** 正在跑动作的库 id（行上显示转圈，并挡住重复点击）。 */
    val busyVaultId: StateFlow<String?> = _busyVaultId.asStateFlow()

    /** 丢弃内存密钥，秒解（不碰任何缓存与远程）。 */
    fun lock(vault: VaultSummary) = run(vault) { vaultRepository.lockAll(); Outcome.Locked }

    /**
     * 触发一次同步。
     *
     * 按库类型分派：网盘 KDBX 走 `KdbxSyncRepository`，Bitwarden 走 `syncVault` ——
     * 两者的仲裁语义根本不同（条件写+用户拍板 vs 服务端 revision），压成一个方法
     * 会让两边都变形（见 `KdbxSyncRepository` 的类注释）。
     */
    fun sync(vault: VaultSummary) = run(vault) {
        if (vault.kind == VaultKind.KDBX) {
            syncKdbx(vault)
        } else {
            when (val report = vaultRepository.syncVault(it)) {
                is VaultSyncReport.Success -> Outcome.Synced(report.cipherCount)
                is VaultSyncReport.Skipped -> Outcome.SyncUnchanged
                is VaultSyncReport.Blocked -> Outcome.SyncFailed(SyncNotice.Detail(report.reason))
                is VaultSyncReport.Retryable -> Outcome.SyncFailed(SyncNotice.Detail(report.reason))
                is VaultSyncReport.Fatal -> Outcome.SyncFailed(SyncNotice.Detail(report.reason))
                is VaultSyncReport.Unsupported -> Outcome.SyncUnsupported
            }
        }
    }

    /**
     * 网盘 KDBX 的同步。
     *
     * @return `null` = 撞上冲突、已交给 [Dialog.Conflict] 接管（此时**不能**再弹结果对话框，
     *   否则会把它盖掉 —— 用户看到"没变化"而实际什么都没定下来）。
     */
    private suspend fun syncKdbx(vault: VaultSummary): Outcome? {
        // ★ S4：锁着的库**同步必然失败**（`Kdbx.saveVia` 第一行就挡）。
        //   在入口挡住，而不是让用户看一句"请先解锁该密码库"的失败。
        if (!vault.unlocked) return Outcome.SyncLocked

        // ★ S3：判据**现查**，不用 UI 传进来的快照 —— 快照可能是 Room 刷新之前的那一版，
        //   判"没改"会让这次同步报"无变化"而改动根本没上传（静默丢改动）。
        val localChanged = kdbxSyncRepository.localChangedSinceLastSync(vault.id)
        val report = kdbxSyncRepository.sync(vault.id, localChanged)
        return when (report) {
            is KdbxSyncReport.InSync -> Outcome.SyncUnchanged
            is KdbxSyncReport.Uploaded -> Outcome.Synced(null)
            is KdbxSyncReport.Downloaded -> Outcome.Synced(null)
            // ★ S2：远端有更新、本地没改 ⇒ **真的去拉**（此前只如实上报，用户拿不到新数据）。
            is KdbxSyncReport.NeedsReload -> pullRemote(vault)
            is KdbxSyncReport.NoCloudSource -> Outcome.SyncUnsupported
            // ★ 基线过期**不是失败**：重试解决不了，必须先同步（#185）。
            is KdbxSyncReport.StaleBaseline -> Outcome.SyncStaleBaseline
            is KdbxSyncReport.Failed -> Outcome.SyncFailed(SyncNotice.Detail(report.reason))
            // ★ 冲突**不在这里收敛**：拒写之后重试永远好不了，必须让用户拍板。
            is KdbxSyncReport.Conflict -> {
                _dialog.value = Dialog.Conflict(vault)
                null
            }
        }
    }

    /**
     * 拉取远端更新（S2）后的结论。
     *
     * ⚠️ [KdbxSyncReport.Failed] 落在这里多半是**会话替换失败**（库在拉取期间被锁了 /
     * 凭据拿不出来）⇒ 给 [Outcome.SyncNeedsUnlock]，它指向"重新解锁"这个**下一步**，
     * 比一句失败有用。
     */
    private suspend fun pullRemote(vault: VaultSummary): Outcome? = when (
        val report = kdbxSyncRepository.pull(vault.id)
    ) {
        is KdbxSyncReport.Downloaded -> Outcome.Synced(null)
        is KdbxSyncReport.Failed -> Outcome.SyncNeedsUnlock
        // 本地也有改动 ⇒ 拉了会丢，交回用户拍板（同 sync 的冲突分支）。
        is KdbxSyncReport.Conflict -> {
            _dialog.value = Dialog.Conflict(vault)
            null
        }
        else -> Outcome.SyncFailed(SyncNotice.Res(R.string.kdbx_sync_pull_failed))
    }

    /** 退出：清本机缓存与凭据（远程不动）。先出确认对话框。 */
    fun requestSignOut(vault: VaultSummary) {
        _dialog.value = Dialog.SignOut(vault)
    }

    /** 移除：只删本机这一行（远程不动）。先出确认对话框。 */
    fun requestRemove(vault: VaultSummary) {
        _dialog.value = Dialog.Remove(vault)
    }

    /** 退出：确认后执行（[vault] 只在执行时用于取名字，动作本身按 id 走）。 */
    fun confirmSignOut(vault: VaultSummary) = run(vault) {
        vaultRepository.signOut(it)
        bitwardenSync.clearVault(it)
        Outcome.SignedOut
    }

    /** 移除：确认后执行。 */
    fun confirmRemove(vault: VaultSummary) = run(vault) {
        vaultRepository.removeVault(it)
        bitwardenSync.clearVault(it)
        Outcome.Removed
    }

    /** 冲突拍板：用本机覆盖远端（**唯一**绕过条件检查的写入路径）。 */
    fun resolveUsingLocal(vault: VaultSummary) = run(vault) { resolve(it, local = true) }

    /** 冲突拍板：用远端覆盖本机（本机未上传的改动会被丢弃）。 */
    fun resolveUsingRemote(vault: VaultSummary) = run(vault) { resolve(it, local = false) }

    private suspend fun resolve(vaultId: String, local: Boolean): Outcome {
        val report = if (local) {
            kdbxSyncRepository.resolveUsingLocal(vaultId)
        } else {
            kdbxSyncRepository.resolveUsingRemote(vaultId)
        }
        return when (report) {
            is KdbxSyncReport.Failed -> Outcome.SyncFailed(SyncNotice.Detail(report.reason))
            else -> Outcome.Synced(null)
        }
    }

    /**
     * 冲突拍板「稍后再决定」：状态落回冲突、不做 IO。
     *
     * ⚠️ 必须是个真方法而不是"UI 自己关对话框"：不清中间态会留下一个永远转不完的
     * 「同步中…」（见 `KdbxSyncRepository.defer` 的注释）。
     */
    fun deferConflict(vaultId: String) {
        scope.launch { kdbxSyncRepository.defer(vaultId) }
        dismiss()
    }

    fun dismiss() {
        _dialog.value = null
    }

    /**
     * 统一的执行壳：置忙 → 跑 → 出结论。
     *
     * ⚠️ 异常**不吞成空**：catch 后变成 [Outcome.Failed] 展示出来，
     * 否则一次崩溃在用户看来就是"点了没反应"。
     */
    private fun run(vault: VaultSummary, block: suspend (String) -> Outcome?) {
        // 一次只跑一个逐库动作：`_busyVaultId` 是单个字段，连点两个动作会互相覆盖忙碌态。
        if (_busyVaultId.value != null) return
        scope.launch {
            _busyVaultId.value = vault.id
            // 退出 / 移除会清 Room 行、keystore 信封、落盘缓存与派生密钥缓存 ——
            // 这些不是主线程该做的事，误放 Main 上就是点「退出库」后界面僵住。
            val outcome = runCatching {
                withContext(Dispatchers.IO) { block(vault.id) }
            }.getOrElse { Outcome.Failed(it.message.orEmpty()) }
            _busyVaultId.value = null
            // null = 已有别的对话框接管（例如冲突拍板），此时不要盖掉它。
            if (outcome != null) _dialog.value = Dialog.Result(outcome, vault.name)
        }
    }

    // ⚠️ 原先这里有一份 `localChanged(vault)`：读 UI 传入的 `VaultSummary.syncStatus`
    // **快照**，会在 Room 刷新之前被点掉 ⇒ 判"没改"⇒ 报"无变化"而改动没上传（S3）。
    // 判据已下沉到 `KdbxSyncRepository.localChangedSinceLastSync`（**现查**），
    // 枚举侧的定义在 `KdbxCloudSyncStatus.impliesLocalChanges` —— **只留一份**，别再抄回来。
}

/**
 * 该库有没有"另一端"可同步。
 *
 * `content://` = 本地 SAF 文件（真相就是那个文件，没有远端）⇒ 没有同步项。
 * 网盘 KDBX（`webdav:` / `onedrive:`）与 Bitwarden（origin 是服务器地址）都有。
 */
internal fun VaultSummary.canSyncToRemote(): Boolean = !origin.startsWith(CONTENT_SCHEME)

/**
 * 该库有没有"退出"这回事。
 *
 * KDBX 没有账号、没有 token、条目不落 Room ⇒ 「退出」与「锁定」同义，
 * 给出两个名字只会让人以为它们是不同的操作。
 */
internal fun VaultSummary.canSignOutOfDevice(): Boolean = kind == VaultKind.BITWARDEN

/**
 * 这个库有没有「放到网盘」这回事（2026-11-10）。
 *
 * | 库 | 有吗 | 为什么 |
 * |---|---|---|
 * | 本地 KDBX（`content://` / 畸形 origin） | ✅ | 它是唯一"只在本地"的形态 |
 * | 网盘 KDBX（`onedrive:` / `webdav:`） | ❌ | 已经在上面了，菜单里再给一项是废话 |
 * | Bitwarden | ❌ | 没有"文件"这个对象 |
 *
 * ⚠️ 判据用 [kdbxSourceTargetOf] 而不是 `origin.startsWith("content://")`：
 *    后者是一个**只认识 content 的闭集** —— 将来加 `s3:` / `gdrive:` 之类来源时，
 *    它会把那些已经在云上的库也判成"本地"（菜单里冒出"放到网盘"）。而
 *    `kdbxSourceTargetOf` 是 origin 的唯一判别表，加新来源时只改那一处。
 * ⚠️ 先判 `kind`：Bitwarden 的 origin 是服务器 URL，同样会落到 `LocalFile`。
 */
internal fun VaultSummary.canMoveToCloud(): Boolean =
    kind == VaultKind.KDBX && kdbxSourceTargetOf(origin) == KdbxSourceTarget.LocalFile

/** 本地 SAF 库 origin 的前缀（与 `KdbxFileSourceResolver` 的判别表一致）。 */
private const val CONTENT_SCHEME = "content://"
