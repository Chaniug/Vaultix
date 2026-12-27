/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * `KdbxSyncRepository` 的实现 —— 把 [KdbxCloudSyncCoordinator] 的
 * `KdbxSyncResult` 翻译成领域层的 `KdbxSyncReport`。
 *
 * ## 为什么不直接让协调器实现领域接口
 *
 * 协调器在 `data:repository`、领域接口在 `domain`：**domain 不能依赖 data**
 * （依赖方向是 data → domain）。而且协调器的方法名是 data 风格（`sync` /
 * `resolveUsingRemote`），领域接口的名字要更明确地表达"这是用户的拍板"
 * （同样 `resolveUsingRemote`，但语义上必须能被单独读懂）。
 *
 * ⚠️ 这一层**只有翻译**，没有任何决策 —— 决策在协调器与编排器里（都可单测）。
 * 放在这里是为了让 `VaultRepositoryImpl` 不用再加第 41 个函数（见领域接口的说明）。
 *
 * ## ★ 为什么每个方法都自己 `withContext(Dispatchers.IO)`（#244，2026-11-04）
 *
 * 同步/覆盖**都是秒级 IO**（`stat` + 上传/下载整库 + AES 编解码），而本接口的调用点
 * 全部是 `viewModelScope.launch { … }` —— 那默认跑在 **Main** 上。于是"点同步"和
 * "点覆盖"会把主线程钉住几秒（真机表现：对话框消失、页面不动，用户以为卡死）。
 *
 * ⇒ 调度器归**知道自己在做 IO 的那一层**：本类。调用点不需要（也不该）各自记得
 *   套 `Dispatchers.IO` —— 那正是"一处漏了就是一次卡死"的形状。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.repository.kdbx

import io.vaultix.domain.KdbxSyncReport
import io.vaultix.domain.KdbxSyncRepository
import io.vaultix.database.dao.VaultDao
import io.vaultix.data.repository.KdbxSessionFlow
import io.vaultix.data.repository.VaultSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KdbxSyncRepositoryImpl @Inject constructor(
    private val coordinator: KdbxCloudSyncCoordinator,
    private val vaultDao: VaultDao,
    /**
     * 会话替换后要让界面重读（施工单 S2）。
     *
     * ⚠️ 少了这一次 bump：「拉取成功」而列表**还是旧内容** —— 用户以为拉坏了，
     * 更糟的是他可能就此再保存一次，把旧内容推回远端。
     */
    private val kdbxSessions: KdbxSessionFlow,
    /**
     * Bitwarden 会话管理（A4，2026-12-23）：KDBX 拉取成功后要和 [kdbxSessions] 一起
     * `bump()` —— `observeUnlockedVaultIds` / `observeVaults` 是
     * `combine(sessions.unlockedIds, kdbxSessions.revisionFlow)`，只 bump 一边时
     * combine 的缓存里那份旧 `unlockedIds` 仍可能被配对发出，用户看到「同步成功却闪回已锁」。
     */
    private val sessions: VaultSessionManager,
) : KdbxSyncRepository {

    override suspend fun sync(vaultId: String, localChangedSinceLastSync: Boolean): KdbxSyncReport =
        withContext(Dispatchers.IO) {
            coordinator.sync(vaultId, localChangedSinceLastSync).toReport()
        }

    /**
     * 冲突对话框的拍板：用户**明确选择**「用云端覆盖本地」。
     *
     * ⚠️ `discardLocalChanges = true`：本地那份改动正是用户要丢的东西。
     *   不带这个标记的话，协调器内部那道"本地有未上传改动就不许拉"的闸门会拦下它
     *   （判据 `impliesLocalChanges` 把 `CONFLICT` 也算成"有本地改动"）——
     *   结果是 UI 弹一句「云端又有了新改动，请重新同步」，而实际上**一个字节都没动**，
     *   再点一次还是同一句。2026-11-03 修。
     */
    override suspend fun resolveUsingRemote(vaultId: String): KdbxSyncReport =
        pullFromRemote(vaultId, discardLocalChanges = true)

    /**
     * 拉取远端更新（施工单 S2）：复用 [KdbxCloudSyncCoordinator.resolveUsingRemote]
     * 那条**已有**的路径（拉字节 → 替换会话 → 记状态），**不另写一条拉取** ——
     * 两条路必然漂移，而漂移在这里的代价是"一边拉了、一边没拉"的静默不一致。
     *
     * 多出来的只有两件事：① 前置的"本地没改"检查；② 成功后 bump 让界面重读。
     *
     * ⚠️ 这里的"本地没改"检查与协调器内部那道是**两道**（同一判据、两个时机）：
     * 这里拦"一开始就不该拉"，协调器拦"下载那几秒里用户又改了"。
     */
    override suspend fun pull(vaultId: String): KdbxSyncReport {
        // 2026-12-27 语义根治：本地有未上传改动 ≠ 冲突！不再在入口短路伪报 Conflict，
        // 而是交给 sync() 决策（远端未变/仅 eTag 变 → 先推本地；远端明文真分叉才报冲突）。
        if (localChangedSinceLastSync(vaultId)) {
            val report = sync(vaultId, localChangedSinceLastSync = true)
            if (report !is KdbxSyncReport.NeedsReload) return report
        }
        return pullFromRemote(vaultId, discardLocalChanges = false)
    }

    /**
     * 拉取并登记结果（两个入口共用的收口点）。
     *
     * ⚠️ bump 不能少：「拉取成功」而列表**还是旧内容** ⇒ 用户以为拉坏了，
     * 更糟的是他可能就此再保存一次，把旧内容推回远端。
     */
    private suspend fun pullFromRemote(vaultId: String, discardLocalChanges: Boolean): KdbxSyncReport =
        withContext(Dispatchers.IO) {
            val result = coordinator.resolveUsingRemote(vaultId, discardLocalChanges)
            if (result is KdbxSyncResult.Downloaded) {
                kdbxSessions.bump()
                // A4（2026-12-23）：同步/reload 后不能让 combine 的旧 unlockedIds 配对发出
                // —— 那样界面会短暂/持续显示「已锁」（用户以为同步把库锁了）。
                sessions.bump()
            }
            result.toReport()
        }

    /**
     * 现查本地有没有未上传改动（施工单 S3）。
     *
     * ★ #286（2026-11-12）：判据下放到 [KdbxCloudSyncCoordinator.hasUnsyncedLocalEdits]
     *   —— **DB 状态 或 缓存脏标记**。此前这里直接读 `syncStatus` 的
     *   `impliesLocalChanges`，而 `SYNCING` / `FAILED` 不算「本地改过」；于是
     *   「上传中途返回 / 断网」之后，UI 拿到的答案是"没改过"，把一笔还躺在
     *   脏缓存里的改动交给一次会覆盖它的同步 ⇒ 改动永久丢失。
     *
     * ⚠️ 判据只留一份，别在这里再读一次 DB —— 本项目为「同一事实存两份」
     *    已经付过多次代价（#233 缓存令牌、#264 来源判据）。
     */
    override suspend fun localChangedSinceLastSync(vaultId: String): Boolean =
        withContext(Dispatchers.IO) { coordinator.hasUnsyncedLocalEdits(vaultId) }

    override suspend fun resolveUsingLocal(vaultId: String): KdbxSyncReport =
        withContext(Dispatchers.IO) { coordinator.resolveUsingLocal(vaultId).toReport() }

    override suspend fun defer(vaultId: String) = withContext(Dispatchers.IO) { coordinator.defer(vaultId) }

    /**
     * ⚠️ 用 `flow { … }` 而不是 `flowOf(…)`：判断要读一次 DB（挂起），
     * 而 `cloudSyncAvailable` 是**纯本地查表**（不做网络自检 —— 每次进设置页
     * 都去 ping 一次网盘会让页面卡顿，且离线时整页都用不了）。
     *
     * 代价：用户在别处改了来源（如重新配置了 OneDrive 文件夹）后，本 Flow
     * 不会自动重发。当前唯一的调用点是"进入设置页时决定要不要显示同步入口"，
     * 每次进入都会重新 collect ⇒ 实际影响为零。
     */
    override fun cloudSyncAvailable(vaultId: String): Flow<Boolean> = flow {
        val row = vaultDao.get(vaultId)
        emit(row != null && coordinator.fileSourceFor(row.origin) != null)
    }

    override suspend fun markLocalEdited(vaultId: String) {
        // 一次 DB 写；调用点常在"保存条目"的路径上（Main）⇒ 同样由本层切 IO。
        withContext(Dispatchers.IO) { coordinator.markLocalEdited(vaultId) }
    }

    override suspend fun notifyLocalChangedDuringUpload(vaultId: String) {
        coordinator.notifyLocalChangedDuringUpload(vaultId)
    }

    private fun KdbxSyncResult.toReport(): KdbxSyncReport = when (this) {
        is KdbxSyncResult.InSync -> KdbxSyncReport.InSync
        is KdbxSyncResult.Uploaded -> KdbxSyncReport.Uploaded(newVersionToken)
        is KdbxSyncResult.Downloaded -> KdbxSyncReport.Downloaded
        is KdbxSyncResult.Conflict -> KdbxSyncReport.Conflict(currentRemoteVersion)
        is KdbxSyncResult.NeedsReload -> KdbxSyncReport.NeedsReload
        is KdbxSyncResult.NoCloudSource -> KdbxSyncReport.NoCloudSource
        is KdbxSyncResult.StaleBaseline -> KdbxSyncReport.StaleBaseline
        is KdbxSyncResult.Failed -> KdbxSyncReport.Failed(reason)
    }
}
