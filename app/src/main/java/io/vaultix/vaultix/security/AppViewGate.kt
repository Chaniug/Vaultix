/*
 * Vaultix — app:security
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.security

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import io.vaultix.data.repository.HouseKeyStore
import io.vaultix.datastore.VaultTimeout
import io.vaultix.datastore.VaultTimeoutPreferences
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 「从不（Never）」档专用的**全局单态界面门禁**（恢复并替代下午退役的旧 `AutoViewGate` / 每库 `viewLock` 标记）。
 *
 * ## 与旧 `viewLock` 的三点区别（旧坑不重踩）
 * 1. **全局只有一个门禁布尔态**，不按库维护 `viewLockedIds` 集合 —— 不再发生「自动查看锁顶掉默认库」
 *    「切库跟随锁定」「手动锁与查看锁叠加要验两次」那类多库状态纠缠。
 * 2. **手动真锁永远是真锁**：手动锁 / 超时锁会焚 `Never` 信封、清零房钥匙，同时通过 `houseKeyUnlockedFlow`
 *    的「已解锁 → 已锁定」跳变自动清掉本门禁。门禁只挡屏幕浏览，绝不替手动锁放水给填充。
 * 3. **填充与 Passkey 完全不读本类状态**：门禁激活期间房钥匙和库会话在内存中照常工作，
 *    自动填充与凭据提供商照常秒填（这正是当初用户要「进 App 要验证、填充不受影响」的本意）。
 *
 * ## 触发时机（与旧规则一致，用户 2026-12-27 拍板照旧）
 * - **熄屏**（`ACTION_SCREEN_OFF`）且当前超时时长为 `Never`、开关打开、房钥匙在内存且至少有一把门锁；
 * - **冷启动进程重建**且上述开关与档位满足：进程一起来就先把门禁立起来，随后 `Never` 信封在后台无感恢复
 *   房钥匙与房间——打开 App 看到的是门锁验证页，而自动填充直接免指纹可用。
 * - **普通切后台不触发**（切出去粘贴再回来无需重验）。
 *
 * 门禁过验方式 = 解锁页正常过一道门锁（指纹 / PIN / 密码门锁），通过后调 [unlockView] 清标记，**不清密钥**。
 */
@Singleton
class AppViewGate @Inject constructor(
    @ApplicationContext private val context: Context,
    private val houseKeyStore: HouseKeyStore,
    private val timeoutPrefs: VaultTimeoutPreferences,
) {
    private val defaultScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 单测可注入 TestScope（默认 null 用 [defaultScope]）；声明在类体不影响 Hilt 构造注入。 */
    internal var scopeOverride: CoroutineScope? = null
    private val scope: CoroutineScope get() = scopeOverride ?: defaultScope

    private val started = AtomicBoolean(false)

    private val _isViewLocked = MutableStateFlow(false)

    /** 当前界面门禁是否挡住主界面（唯一真源，供根导航与解锁页订阅）。 */
    val isViewLocked: StateFlow<Boolean> = _isViewLocked.asStateFlow()

    /** 开关偏好流（`auto_view_gate_on_never`，默认 true），设置页直接订阅。 */
    val enabledFlow: Flow<Boolean> get() = timeoutPrefs.autoViewGateOnNever

    /** 由 [io.vaultix.vaultix.VaultixApplication.onCreate] 显式调用一次（幂等）。 */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        registerScreenOffReceiver()
        // 冷启动门禁：Never + 开关开 + 有门锁 ⇒ 立即立起，后台 Never 恢复期间也不会先闪进主列表。
        scope.launch {
            val lockedConfigured = runCatching { houseKeyStore.hasAnyLock() }.getOrDefault(false)
            if (lockedConfigured && shouldGateOnNever()) {
                _isViewLocked.value = true
            }
        }
        // 真锁跳变（未锁 → 已锁）：清掉界面门禁标记。drop(1) 跳过冷启动初值 false，避免把上面的冷启动立门冲掉。
        scope.launch {
            houseKeyStore.isUnlockedFlow.drop(1).collect { unlocked ->
                if (!unlocked) _isViewLocked.value = false
            }
        }
        // 用户拨关开关或切离 Never 档位 ⇒ 门禁立即释放，绝不留「开关关了还锁着屏」的僵尸态。
        scope.launch {
            combine(timeoutPrefs.autoViewGateOnNever, timeoutPrefs.globalVaultTimeout()) { on, timeout ->
                on to timeout
            }.collect { (on, timeout) ->
                if (!on || timeout != VaultTimeout.Never) _isViewLocked.value = false
            }
        }
    }

    /** 验证通过（任意门锁或主密码成功）后调用：只撤界面门禁标记，不动内存房钥匙与库会话。 */
    fun unlockView() {
        _isViewLocked.value = false
    }

    /** 熄屏触发点（由本类广播接收器调用；单测可直接调用验证）。 */
    internal fun onScreenOff() {
        scope.launch {
            if (houseKeyStore.isUnlocked && shouldGateOnNever()) {
                _isViewLocked.value = true
            }
        }
    }

    private suspend fun shouldGateOnNever(): Boolean =
        runCatching {
            timeoutPrefs.autoViewGateOnNever.first() &&
                timeoutPrefs.globalVaultTimeout().first() == VaultTimeout.Never
        }.getOrDefault(false)

    private fun registerScreenOffReceiver() {
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(receiverContext: Context?, intent: Intent?) {
                    if (intent?.action == Intent.ACTION_SCREEN_OFF) onScreenOff()
                }
            },
            IntentFilter(Intent.ACTION_SCREEN_OFF),
        )
    }
}
