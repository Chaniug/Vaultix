/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * 主界面壳层 ViewModel：**只做依赖桥接**——把进程级单例 [ActiveVaultStore]
 * 暴露给 Compose 层（Compose 无法直接注入非 ViewModel 的 Hilt 绑定），
 * 业务状态一律由各 Tab 自己的 ViewModel 持有。
 */
package io.vaultix.vaultix.ui.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.common.logging.VaultixLog
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.vaultix.session.ActiveVaultStore
import io.vaultix.vaultix.util.VaultixClipboard
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainShellViewModel @Inject constructor(
    val activeVaultStore: ActiveVaultStore,
    vaultRepository: VaultRepository,
    private val clipboard: VaultixClipboard,
    private val preferences: VaultixPreferences,
    private val doorLocks: HouseDoorLockRepository,
) : ViewModel() {

    init {
        viewModelScope.launch {
            activeVaultStore.activeVaultId
                .collectLatest { vaultId ->
                    if (vaultId.isNullOrBlank()) return@collectLatest
                    val keyReady = runCatching { doorLocks.isHouseKeyInMemory() }.getOrDefault(false)
                    if (!keyReady) return@collectLatest
                    val startNs = System.nanoTime()
                    // collectLatest：快切 A→B 时取消 A 的在途开库；取消异常显式重抛，不被 runCatching 吞掉。
                    runCatching { doorLocks.ensureVaultUnlocked(vaultId) }
                        .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                        .onSuccess { outcome ->
                            val totalMs = (System.nanoTime() - startNs) / NS_PER_MS
                            VaultixLog.d(TAG_SWITCH) { "原地按需开库完成 outcome=$outcome totalMs=$totalMs" }
                        }
                }
        }
    }

    /** 房钥匙是否已在内存（决定切库能否跳过门锁页与前摇）。 */
    suspend fun isHouseKeyReady(): Boolean =
        runCatching { doorLocks.isHouseKeyInMemory() }.getOrDefault(false)

    /**
     * 智能切库（**先开后切**，2026-12-29 修正）：
     * - 已解锁 ⇒ 立即原地设为活跃库，零导航零等待；
     * - 未解锁但房钥匙在手 ⇒ **先挂起 `ensureVaultUnlocked` 确认真的开好会话，再 `select`**，
     *   全程不把活跃库指向未解锁的库（否则下游看到锁态会先推 `UnlockRoute` 或显示空列表，造成闪跳）；
     * - 开库结论为需密码 / 需门锁 / 失败（或房钥匙不在）⇒ **保持当前活跃库不变**，回调 [onNeedDoorLock] 去解锁页。
     */
    fun switchVaultSmart(
        vaultId: String,
        alreadyUnlocked: Boolean,
        onEnterMainShell: () -> Unit,
        onNeedDoorLock: (String) -> Unit,
    ) {
        if (alreadyUnlocked) {
            activeVaultStore.select(vaultId)
            onEnterMainShell()
            return
        }
        viewModelScope.launch {
            if (!isHouseKeyReady()) {
                onNeedDoorLock(vaultId)
                return@launch
            }
            val outcome = runCatching { doorLocks.ensureVaultUnlocked(vaultId) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrNull()
            val opened = outcome == EnsureVaultUnlockOutcome.Opened ||
                outcome == EnsureVaultUnlockOutcome.AlreadyUnlocked
            if (opened) {
                activeVaultStore.select(vaultId)
                onEnterMainShell()
            } else {
                onNeedDoorLock(vaultId)
            }
        }
    }

    /**
     * 库总数 —— 决定「切换密码库」入口是否出现（>1 才显示）。
     *
     * issue #96 的教训：入口挂在不可达路由后面等于没做；反过来，给单库用户
     * 显示一个「切换密码库」也是噪音。数量是这里唯一需要的信号，不暴露库内容。
     */
    val vaultCount: StateFlow<Int> = vaultRepository.observeVaults()
        .map { it.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0,
        )

    /**
     * 独立密码生成器的「使用」动作：复制走安全剪贴板，保留用户设定的自动清除。
     *
     * ⚠️ 不在 Composable 里裸用 `ClipboardManager`：那条路径拿不到 `clipboardClearMs`，
     * 也无法给敏感条目打 `IS_SENSITIVE` 标记。`8.13` 白名单的 Copy Button 语义落点。
     */
    fun copyGeneratedPassword(text: String) {
        viewModelScope.launch {
            clipboard.copy(
                text = text,
                sensitive = true,
                autoClearMs = preferences.clipboardClearMs.first(),
            )
        }
    }

    private companion object {
        const val TAG_SWITCH = "VaultixSwitch"
        const val NS_PER_MS = 1_000_000L
    }
}
