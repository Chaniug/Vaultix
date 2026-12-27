/*
 * Vaultix — app:ui:unlock
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.vaultix.ui.unlock

import io.vaultix.common.logging.VaultixLog
import io.vaultix.data.repository.NeverAutoUnlockCoordinator
import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.ui.error.UnlockUiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext

private const val NEVER_UI_RESTORE_TIMEOUT_MS = 1_200L

/**
 * 解锁页的「房钥匙秒开 + Never 恢复协同 + 界面门禁」协调器（从 `UnlockViewModel` 抽出，保持其类规模与圈复杂度在门禁内）。
 *
 * 职责边界：
 * - **Never 界面门禁（`viewGateLocked`）激活时**：绝不自动用房钥匙开库、绝不迟到自动放行；只在门禁立起那一刻复位到 N1 门锁页。
 * - **非门禁的 Never 后台恢复**：共享单个 `Deferred`；信封存在或恢复在途时先等落定，探测期间 `houseKeyInMemory` 保持 `null`
 *   （不触发自动弹指纹），绝不提前写成 `false` 抢弹，也不会因 `autoOpenAttempted` 占位而在恢复后卡住不进。
 * - **迟到恢复完成**：房钥匙在门禁未激活且用户未在输入 PIN/密码时进内存，自动接手开目标房间并放行。
 */
internal class UnlockHouseKeyGate(
    private val scopeProvider: () -> CoroutineScope,
    private val ioContextProvider: () -> CoroutineContext,
    private val doorLocksProvider: () -> HouseDoorLockRepository?,
    private val neverAutoUnlockProvider: () -> NeverAutoUnlockCoordinator?,
    private val viewGateFlowProvider: () -> StateFlow<Boolean>?,
    private val stateProvider: () -> MutableStateFlow<UnlockViewModel.UiState>,
) {
    private val houseKeyGateLock = Any()
    private var houseKeyGateDeferred: Deferred<Boolean>? = null
    private val houseKeyOpenRunning = AtomicBoolean(false)

    fun sharedDeferred(): Deferred<Boolean> = synchronized(houseKeyGateLock) {
        val running = houseKeyGateDeferred
        if (running != null && running.isActive) return running
        scopeProvider().async { awaitHouseKeyForScreen() }.also { houseKeyGateDeferred = it }
    }

    /** 注册房钥匙/门禁相关观察协程（由 `UnlockViewModel.startObservers` 调用一次）。 */
    fun startObservers(
        failureText: () -> String,
        onUnlocked: suspend () -> Unit,
        onViewGateActivated: () -> Unit,
    ) {
        scopeProvider().launch {
            val keyInMem = sharedDeferred().await()
            val current = stateProvider().value.houseKeyInMemory
            if (current != true || !keyInMem) {
                stateProvider().update { it.copy(houseKeyInMemory = keyInMem) }
            }
        }
        observeViewGateTransitions(onViewGateActivated)
        observeLateHouseKeyArrival(failureText, onUnlocked)
    }

    /** `observeVaults` 内是否应触发自动秒开：非门禁 + 目标未解锁 + 本次会话未试过。 */
    fun shouldAutoOpen(target: VaultSummary?, attempted: MutableSet<String>): Boolean {
        val id = target?.id ?: return false
        if (target.unlocked || stateProvider().value.viewGateLocked) return false
        return attempted.add(id)
    }

    /** 用内存房钥匙开目标库（仅非门禁路径调用；门禁激活时忽略）。 */
    fun launchOpen(
        id: String,
        failureText: () -> String,
        onUnlocked: suspend () -> Unit,
    ) {
        if (stateProvider().value.viewGateLocked) return
        if (!houseKeyOpenRunning.compareAndSet(false, true)) return
        scopeProvider().launch {
            try {
                val keyReady = sharedDeferred().await()
                if (!keyReady || stateProvider().value.viewGateLocked) {
                    if (!keyReady && !stateProvider().value.viewGateLocked) {
                        stateProvider().update { it.copy(houseKeyInMemory = false, submitting = false) }
                    }
                    return@launch
                }
                openRoomBody(id, failureText, onUnlocked)
            } finally {
                houseKeyOpenRunning.set(false)
            }
        }
    }

    private suspend fun openRoomBody(
        id: String,
        failureText: () -> String,
        onUnlocked: suspend () -> Unit,
    ) {
        val repo = doorLocksProvider() ?: return
        val startNs = System.nanoTime()
        stateProvider().update { it.copy(houseKeyInMemory = true) }
        val outcome = withContext(ioContextProvider()) {
            runCatching { repo.ensureVaultUnlocked(id) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrNull()
        }
        val costMs = (System.nanoTime() - startNs) / 1_000_000L
        VaultixLog.d("VaultixSwitch") { "解锁页自动秒开结束 outcome=$outcome costMs=$costMs" }
        if (stateProvider().value.viewGateLocked) return
        applyRoomOutcome(outcome, failureText, onUnlocked)
    }

    private suspend fun applyRoomOutcome(
        outcome: EnsureVaultUnlockOutcome?,
        failureText: () -> String,
        onUnlocked: suspend () -> Unit,
    ) {
        val opened = outcome is EnsureVaultUnlockOutcome.Opened || outcome is EnsureVaultUnlockOutcome.AlreadyUnlocked
        if (opened) {
            stateProvider().update { it.copy(submitting = false, error = null) }
            onUnlocked()
            return
        }
        applyNonOpenOutcome(outcome, failureText)
    }

    private fun applyNonOpenOutcome(outcome: EnsureVaultUnlockOutcome?, failureText: () -> String) {
        val flow = stateProvider()
        when (outcome) {
            EnsureVaultUnlockOutcome.NeedsDoorLock ->
                flow.update { it.copy(houseKeyInMemory = false, submitting = false) }
            EnsureVaultUnlockOutcome.NeedsMasterPassword ->
                flow.update { it.copy(doorPane = DoorPane.MasterPassword, submitting = false) }
            is EnsureVaultUnlockOutcome.Failed -> flow.update {
                it.copy(submitting = false, error = UnlockUiError.Unknown(failureText()))
            }
            else -> Unit
        }
    }

    private fun observeViewGateTransitions(onViewGateActivated: () -> Unit) {
        val flow = viewGateFlowProvider() ?: return
        scopeProvider().launch {
            flow.collectLatest { locked ->
                val prev = stateProvider().value.viewGateLocked
                when {
                    locked && !prev -> {
                        onViewGateActivated()
                        stateProvider().update { st ->
                            st.copy(
                                viewGateLocked = true,
                                submitting = false,
                                pinSubmitting = false,
                                passSubmitting = false,
                                pinLength = 0,
                                passLength = 0,
                                error = null,
                                doorPane = defaultDoorPane(
                                    st.fingerprintLockEnabled,
                                    st.pinUnlockAvailable,
                                    st.passLockEnabled,
                                ),
                            )
                        }
                    }
                    !locked && prev -> stateProvider().update { it.copy(viewGateLocked = false) }
                    else -> Unit
                }
            }
        }
    }

    private suspend fun awaitHouseKeyForScreen(): Boolean {
        val repo = doorLocksProvider() ?: return false
        val alreadyReady = withContext(ioContextProvider()) {
            runCatching { repo.isHouseKeyInMemory() }.getOrDefault(false)
        }
        if (alreadyReady || stateProvider().value.viewGateLocked) return alreadyReady
        val coord = neverAutoUnlockProvider() ?: return false
        val shouldWait = withContext(ioContextProvider()) {
            runCatching { coord.isRestoring.value || coord.canRestoreFromEnvelope() }.getOrDefault(false)
        }
        if (!shouldWait || stateProvider().value.viewGateLocked) return false
        stateProvider().update { if (it.houseKeyInMemory != true) it.copy(houseKeyInMemory = null) else it }
        coord.awaitRestoreSettled(NEVER_UI_RESTORE_TIMEOUT_MS)
        return withContext(ioContextProvider()) { runCatching { repo.isHouseKeyInMemory() }.getOrDefault(false) }
    }

    private fun observeLateHouseKeyArrival(failureText: () -> String, onUnlocked: suspend () -> Unit) {
        val coord = neverAutoUnlockProvider() ?: return
        scopeProvider().launch {
            coord.houseKeyUnlockedFlow.collectLatest { unlocked ->
                handleLateHouseKey(unlocked, failureText, onUnlocked)
            }
        }
    }

    private suspend fun handleLateHouseKey(
        unlocked: Boolean,
        failureText: () -> String,
        onUnlocked: suspend () -> Unit,
    ) {
        val st = stateProvider().value
        if (!unlocked || st.viewGateLocked) return
        if (st.houseKeyInMemory == true || st.pinSubmitting || st.passSubmitting) return
        stateProvider().update { it.copy(houseKeyInMemory = true) }
        val target = st.vault?.id?.takeIf { it.isNotBlank() } ?: return
        if (st.vault?.unlocked != true) launchOpen(target, failureText, onUnlocked)
    }
}
