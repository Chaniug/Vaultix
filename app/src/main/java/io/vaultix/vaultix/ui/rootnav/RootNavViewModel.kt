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
import io.vaultix.domain.VaultSessionRepository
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
    sessionRepository: VaultSessionRepository,
    private val preferences: VaultixPreferences,
    private val onboardingPreferences: OnboardingPreferences,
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
        sessionRepository.observeViewLockedVaultIds(),
        preferences.defaultVaultId,
    ) { vaults, unlockedIds, viewLockedIds, defaultVaultId ->
        // 已被删除的库可能残留标记：先按当前库列表过滤，避免把用户钉在空库上。
        val validViewLocked = viewLockedIds.filterTo(mutableSetOf()) { id ->
            vaults.any { it.id == id }
        }
        // 手动查看锁 = 用户按了主页锁按钮点名的那一库，必须继续钉住（ISSUES #60）。
        // 自动查看锁 = 熄屏 / 冷启动恢复时给「从不」库批量打的标记，不代表用户选了谁。
        val manualViewLocked = validViewLocked.firstOrNull { id ->
            !sessionRepository.isAutoViewLocked(id)
        }
        // 默认库是「冷启动先开谁」的唯一权威。它必须真的是一个待解锁目标
        // （锁着，或带了查看锁）才交给解锁页；已解锁且无标记的默认库不该被拿去弹密码框。
        val defaultUnlockTarget = defaultVaultId?.takeIf { id ->
            vaults.any { vault -> vault.id == id && (!vault.unlocked || id in validViewLocked) }
        }
        when {
            manualViewLocked != null -> RootNavState.VaultLocked(manualViewLocked)
            // 自动门禁：只是收回界面，不指定库；解锁页按默认库解析目标。
            validViewLocked.isNotEmpty() -> RootNavState.VaultLocked(defaultUnlockTarget)
            // 双源交叉校验：`VaultSummary.unlocked` 与 `unlockedIds` 任一为真即视为已解锁。
            // 二者同源（都来自会话表），差异只可能是极短的时间窗；取"或"可避免
            // 把内存中确有密钥的会话误判成锁定（从而误弹解锁页）。
            unlockedIds.isNotEmpty() || vaults.any { it.unlocked } -> RootNavState.VaultUnlockedGraph
            // 一个库都没有：首次使用，不是"锁定"（锁定态必须有可解锁的库）
            vaults.isEmpty() -> RootNavState.Onboarding
            // 全锁：优先把**用户设的默认库**交给解锁页；为空 / 已被删则退回
            // 「列表第一个」（DAO 的 ORDER BY createdAt ⇒ 与既有行为一致）。
            else -> RootNavState.VaultLocked(
                vaultId = defaultVaultId?.takeIf { id -> vaults.any { it.id == id } }
                    ?: vaults.firstOrNull()?.id,
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RootNavState.Splash,
    )

    /**
     * 是否要**先看引导**再进库列表（2026-10-24，#184）。
     *
     * ## 为什么放在这里而不是塞进 [RootNavState]
     *
     * [RootNavState] 的每个分支表达的都是一条**数据事实**（有没有库、锁没锁），
     * 而"看过引导"是一条 **UI 记录**。混进去会让 `when` 的每个分支都要回答两个问题，
     * 而这个 sealed 类的判定顺序已经被启动死锁那次的修复绑死了
     * （见 [RootNavState.Splash] 的 KDoc）。
     *
     * ## 判定 = 「无库」且「没看过」
     *
     * 反过来单独用任何一半都不成立：
     * - 只看"没看过" ⇒ 已有库的老用户（从旧版本升级上来、那个键根本不存在）
     *   会被引导页拦一次，而他根本不需要；
     * - 只看"无库" ⇒ 删光库的老用户每次都要重看一遍。
     *
     * ⚠️ **初值取 `false`**（= 不拦）：引导页晚出现一帧只是慢，而"闪一下引导页再被
     * 收到主界面"会让用户以为点错了。宁可少拦，不可错拦 —— 想看的用户下次冷启动
     * 仍会看到（键没被写，条件依然成立）。
     */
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
