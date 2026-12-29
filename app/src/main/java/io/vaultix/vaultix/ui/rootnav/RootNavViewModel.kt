/*
 * Vaultix — app:ui:rootnav
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * 根导航状态（决定"应用启动后第一屏是什么"）。
 * 集中到一个状态源：避免 CP Service / Passkey / AutoLock / 自动填充各自猜锁态导致互相打架。
 */

package io.vaultix.vaultix.ui.rootnav

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.data.repository.NeverAutoUnlockCoordinator
import io.vaultix.datastore.OnboardingPreferences
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.security.AppViewGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 根导航状态（对齐 Bitwarden `RootNavState`）。 */
sealed class RootNavState {

    /**
     * 首帧占位 / 等待结论落定：库列表首帧未到，或 Never 首轮自动恢复仍在进行。
     *
     * ⚠️ 必须存在：首帧猜错「锁定」会把 UnlockScreen 推出来，随后 KDBX 会话恢复完成又拉回主界面，
     * 用户就会看到带「切换密码库」按钮的解锁页一闪而过。
     */
    data object Splash : RootNavState()

    /** 一个库都没有 → 首次使用，去库列表引导添加（与 [VaultLocked] 必须分开，否则永久转圈）。 */
    data object Onboarding : RootNavState()

    /**
     * 库处于锁定态（恢复已落定、确实无可直通会话）→ 显示解锁界面。
     *
     * 全锁分支必须**带上默认库的 id**（`targetId` 优先默认库、否则首库）：
     * 否则用户设的默认 KDBX 库会被 `ORDER BY createdAt` 最早的 Bitwarden 顶掉。
     */
    data class VaultLocked(val vaultId: String? = null) : RootNavState()

    /** 库已解锁 → 进入主功能图（库列表 / 条目 / 设置…）。 */
    data object VaultUnlockedGraph : RootNavState()
}

/**
 * 根路由相位判定的**纯函数唯一真源**（JVM 可直接单测，不依赖协程与 Android）。
 *
 * 优先级铁律：
 * 1. **界面查看锁最高优先**（手动锁 / 熄屏门禁）：用户明确锁了界面时，后台预开绝不能替他开门；
 * 2. **任一库会话已可用立即放行**：绝不为等其它库的闲时预热（`KdbxRoomPreWarmer` 延迟 1.5s）而卡在启动屏；
 * 3. **Never 首轮恢复未落定 → Splash**：把「还没开好」当成「已锁定」是启动闪解锁页的根因；
 * 4. 恢复已落定后，无库 → Onboarding；有库但全锁 → 带默认库 id 的 `VaultLocked`。
 */
internal fun resolveRootNavState(
    vaults: List<VaultSummary>,
    unlockedIds: Set<String>,
    defaultVaultId: String?,
    viewGateLocked: Boolean,
    startupRestorePending: Boolean,
): RootNavState {
    val targetId = defaultVaultId?.takeIf { id -> vaults.any { it.id == id } } ?: vaults.firstOrNull()?.id
    return when {
        viewGateLocked && vaults.isNotEmpty() -> RootNavState.VaultLocked(vaultId = targetId)
        unlockedIds.isNotEmpty() || vaults.any { it.unlocked } -> RootNavState.VaultUnlockedGraph
        startupRestorePending -> RootNavState.Splash
        vaults.isEmpty() -> RootNavState.Onboarding
        else -> RootNavState.VaultLocked(vaultId = targetId)
    }
}

@HiltViewModel
class RootNavViewModel @Inject constructor(
    vaultRepository: VaultRepository,
    private val preferences: VaultixPreferences,
    private val onboardingPreferences: OnboardingPreferences,
    private val appViewGate: AppViewGate? = null,
    private val neverAutoUnlock: NeverAutoUnlockCoordinator? = null,
) : ViewModel() {

    private val startupRestorePendingFlow: StateFlow<Boolean> =
        neverAutoUnlock?.startupRestorePending ?: MutableStateFlow(false)

    /**
     * 根导航状态：由 [resolveRootNavState] 统一裁决；`startupRestorePending` 在首轮 Never 恢复
     * （含默认库会话打开）结束前保持 true，防止冷启动先闪一帧解锁页再自动跳回。
     */
    val rootNavState: StateFlow<RootNavState> = combine(
        vaultRepository.observeVaults(),
        vaultRepository.observeUnlockedVaultIds(),
        preferences.defaultVaultId,
        appViewGate?.isViewLocked ?: MutableStateFlow(false),
        startupRestorePendingFlow,
    ) { vaults, unlockedIds, defaultVaultId, viewGateLocked, startupRestorePending ->
        resolveRootNavState(vaults, unlockedIds, defaultVaultId, viewGateLocked, startupRestorePending)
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

    /** 用户是否点过引导第 3 页的「去开启自动填充」（初值 false：宁可晚一帧显示，不闪假答案）。 */
    val fillSetupPrompted: StateFlow<Boolean> = onboardingPreferences.fillSetupPrompted.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = false,
    )

    /** 引导结束（看完最后一页 / 点跳过 / 第 3 页点了「去开启自动填充」）。 */
    fun finishOnboarding(fillSetupAsked: Boolean = false) {
        viewModelScope.launch {
            onboardingPreferences.markOnboardingSeen()
            if (fillSetupAsked) onboardingPreferences.markFillSetupPrompted()
        }
    }
}
