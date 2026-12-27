/*
 * Vaultix — app:ui:rootnav
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * 根导航状态（决定"应用启动后第一屏是什么"）。
 *
 * 逐句对齐 Bitwarden Android 官方客户端
 * `ui/platform/feature/rootnav/RootNavViewModel.kt`（GPL-3.0，Copyright Bitwarden Inc.）：
 *
 * ```kotlin
 * val state = combine(...) { ... }
 * when {
 *     userState == null || !isLoggedIn -> RootNavState.VaultLocked
 *     isVaultUnlocked && specialCircumstance is SpecialCircumstance.Fido2Assertion ->
 *         RootNavState.VaultUnlockedForFido2Assertion(...)
 *     isVaultUnlocked -> RootNavState.VaultUnlockedGraph
 *     else -> RootNavState.VaultLocked
 * }
 * ```
 * 且 `RootNavScreen` 把 `RootNavState.VaultLocked` 映射到 **`VaultUnlockRoute.Standard`**
 * （一个解锁界面，**绝不是错误页**）。
 *
 * 为什么必须集中在这里：旧实现把"库是否锁定"的判定散落在三处
 * （CP Service 的 lockedCount、PasskeyGetActivity 的 sessions.isUnlocked、
 * AutoLockController 的前台判定）。任一处不一致就会出现「候选列出了但点进去说找不到」
 * 这类自相矛盾的竞态。集中到一个状态源之后，三者读的是同一个结论。
 */

package io.vaultix.vaultix.ui.rootnav

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.datastore.OnboardingPreferences
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.vaultix.security.AppViewGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 根导航状态（对齐 Bitwarden `RootNavState`）。
 */
sealed class RootNavState {

    /**
     * 首帧占位：库列表的首个结果尚未到达（数据库查询未完成）。
     *
     * ⚠️ 必须存在：没有它，首帧就只能"猜"一个状态，而首帧猜错会被
     * `NavHost.startDestination` 固化（见 [io.vaultix.vaultix.ui.VaultixApp]）——
     * 全新安装（一个库都没有）时会被猜成"锁定"，直接落到解锁页，
     * 而解锁页没有库可解锁 → 永久转圈（2026-09-12 修复的启动死锁）。
     */
    data object Splash : RootNavState()

    /**
     * 一个库都没有 → 首次使用，去库列表引导添加。
     *
     * ⚠️ 与 [VaultLocked] 必须分开：此时没有任何库可解锁，把用户扔在解锁页
     * 会卡死（`UnlockViewModel` 解析不出 vaultId → 无限 loading）。
     * Bitwarden 用 `isLoggedIn` 区分，Vaultix 用「有没有库」区分。
     */
    data object Onboarding : RootNavState()

    /**
     * 库处于锁定态（**有库**且全部锁定） → 显示**解锁界面**。
     *
     * ⚠️ 注意这不是"错误状态"：Bitwarden 的 `RootNavScreen` 把它映射到
     * `VaultUnlockRoute.Standard`，用户看到的是主密码输入页。
     *
     * [vaultId] 非空时表示这是**查看层锁**（ViewLocked，密钥仍在内存）：
     * 解锁页只需一次生物识别即可回来，[io.vaultix.vaultix.ui.unlock.UnlockScreen]
     * 据此走「仅认证」分支。
     */
    data class VaultLocked(val vaultId: String? = null) : RootNavState()

    /** 库已解锁 → 进入主功能图（库列表 / 条目 / 设置…）。 */
    data object VaultUnlockedGraph : RootNavState()
}

@HiltViewModel
class RootNavViewModel @Inject constructor(
    vaultRepository: VaultRepository,
    private val preferences: VaultixPreferences,
    private val onboardingPreferences: OnboardingPreferences,
    private val appViewGate: AppViewGate? = null,
) : ViewModel() {

    /**
     * 根导航状态。
     *
     * 判定顺序（照抄 Bitwarden，并按 Vaultix 的「有没有库」语义补两层）：
     * **首帧未到 → Splash；有库但查看层被锁 → 锁定态（携带库 id）；任一已解锁 → 解锁图；
     * 无库 → 首次使用；其余（有库但全锁）→ 锁定态。**
     *
     * ⚠️ 查看层锁必须排在「已解锁」**之前**：查看锁的库在会话层面仍是解锁的
     * （密钥在内存、autofill 与凭据提供商照常可用），若按解锁图处理，
     * 用户按了主页锁按钮却什么都没发生 —— 那正是这一步要修的行为。
     *
     * ⚠️ 全锁分支必须**带上默认库的 id**（2026-09-14，`.ai/decisions/库选择与快速解锁-逻辑定稿.md`
     * §1⑤ / §7 任务 5）：此前 `else -> VaultLocked()` **不带 vaultId**，解锁页只能自己
     * 挑「第一个锁定的库」= `ORDER BY createdAt` 最早的那个（老用户就是 Bitwarden）
     * ⇒ 用户设的默认库指向 KDBX 时**设置不生效**，冷启动仍落 Bitwarden。
     *
     * ⚠️ 2026-12-21（用户真机）：**自动**查看锁（`AutoViewGate` 给每个「从不」库打的标记）
     * 不能沿用上面「viewLocked 库自带 id」的规则 —— 那是一组库而非用户点名的那一个，
     * 取 `firstOrNull()` 会随 Set 迭代顺序挑到 `valk.kdbx`，把默认库（Bitwarden）顶掉，
     * 用户看到的就是「设了默认库，清后台后却总是解锁 KDBX」。
     * ⇒ **手动**查看锁仍钉住用户点的那一库；**自动**查看锁只负责把界面收回解锁页，
     * 目标库交给默认库决定（传 null 时解锁页自己解析）。
     *
     * 默认库为空时**行为与以前完全一致**（退回「createdAt 最早」）—— 老用户零变化。
     *
     * 与 Bitwarden 的差异：Bitwarden 多一层 `isLoggedIn`（账号是否已登录）与
     * `SpecialCircumstance.Fido2Assertion` 专项路由；Vaultix 目前是单账号模型，
     * 「有没有库」即等价于「是否已登录」，故收敛为一条判定。
     */
    val rootNavState: StateFlow<RootNavState> = combine(
        vaultRepository.observeVaults(),
        vaultRepository.observeUnlockedVaultIds(),
        preferences.defaultVaultId,
        appViewGate?.isViewLocked ?: MutableStateFlow(false),
    ) { vaults, unlockedIds, defaultVaultId, viewGateLocked ->
        val targetId = defaultVaultId?.takeIf { id -> vaults.any { it.id == id } } ?: vaults.firstOrNull()?.id
        when {
            // Never 界面门禁排在「已解锁」之前：房钥匙与库会话仍在内存（填充直通），但界面先收回验证页。
            // 手动锁 / 非 Never 超时锁是真锁（密钥清零、unlockedIds 为空），不走本分支而是走下方库锁分支。
            viewGateLocked && vaults.isNotEmpty() -> RootNavState.VaultLocked(vaultId = targetId)
            unlockedIds.isNotEmpty() || vaults.any { it.unlocked } -> RootNavState.VaultUnlockedGraph
            vaults.isEmpty() -> RootNavState.Onboarding
            else -> RootNavState.VaultLocked(vaultId = targetId)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RootNavState.Splash,
    )

    val showOnboarding: StateFlow<Boolean> = combine(
        vaultRepository.observeVaults(),
        onboardingPreferences.onboardingSeen,
    ) { vaults, seen ->
        vaults.isEmpty() && !seen
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = false,
    )

    /**
     * 用户是否点过第 3 页的「去开启自动填充」——用于在返回引导页时给出确认文案。
     *
     * ⚠️ 此前 [markFillSetupPrompted] 是**只写不读**的孤岛状态
     *   （`onboarding_fill_setup_done` 那条文案也因此零引用、卡住了文案门禁）：
     *   点了按钮 → 跳系统设置 → 用户回来，页面上**没有任何变化**，
     *   于他会反复点那颗按钮（"是不是没生效？"）。这里把写下来的事实读回来。
     *
     * ⚠️ 初值 `false`（= 不显示确认）：晚一帧显示只是慢，而"先闪一句已前往设置"
     *   再消失会让人以为真的去过。与 [showOnboarding] 同一条取舍。
     */
    val fillSetupPrompted: StateFlow<Boolean> = onboardingPreferences.fillSetupPrompted.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = false,
    )

    /**
     * 引导结束（看完最后一页 / 点跳过 / 第 3 页点了「去开启自动填充」）。
     *
     * 两者的区别只在**要不要顺手记下"自动填充已问过"**：
     * 点了"去开启"说明这一步已经问过了，下次首启不必再提；跳过则没问过。
     */
    fun finishOnboarding(fillSetupAsked: Boolean = false) {
        viewModelScope.launch {
            onboardingPreferences.markOnboardingSeen()
            if (fillSetupAsked) onboardingPreferences.markFillSetupPrompted()
        }
    }
}
