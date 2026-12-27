/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.data.repository

import io.vaultix.common.logging.VaultixLog
import io.vaultix.datastore.SecureCredentialStore
import io.vaultix.datastore.VaultTimeout
import io.vaultix.datastore.VaultTimeoutPreferences
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.HouseDoorLockRepository
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Never 档专用自动恢复信封在 [SecureCredentialStore]（Keystore AES-GCM）中的键名。 */
const val NEVER_AUTO_UNLOCK_STORAGE_KEY = "never_auto_unlock_house_key_v2"

/**
 * 「从不（Never）档」专用的房钥匙自动恢复信封协调器 —— 严格对齐 Bitwarden 官方 `userAutoUnlockKey` 语义。
 *
 * ## 与旧 `house_lock_auto` 旁路的根本区别（安全铁律）
 * 旧旁路最大的问题是没有和「真锁」严格挂钩。这里复刻 Bitwarden 官方三条硬约束，并按 Vaultix 更严：
 * 1. **只在 Never 档写**：`globalVaultTimeout == Never` 且房钥匙在内存时才写入/刷新信封；档位切离 Never 立即焚毁；
 * 2. **手动/超时真锁一律焚毁**：`HouseKeyStore.lock()` 同步把信封覆写为空（`putStringDurable` 提交落盘），
 *    因此手动锁库之后**物理上绝不可能**被自动恢复，必须过指纹/PIN/密码门锁（「锁 = 全屋真锁」不破）；
 * 3. **只有「非真锁的进程死亡」（系统回收 / force-stop）才用它恢复**：系统杀进程绕过了 `lock()`，
 *    信封还在，下次进程启动或自动填充请求到来时无感解开房钥匙并秒开房间，兑现 Never 档「从不要求重新验证」。
 *
 * 密文本身落 `SecureCredentialStore`（Android Keystore 内不可导出 AES-256-GCM 密钥加密），磁盘无明文钥匙。
 */
@Singleton
class NeverAutoUnlockCoordinator @Inject constructor(
    private val houseKeyStore: HouseKeyStore,
    private val timeoutPrefs: VaultTimeoutPreferences,
    private val vaultPreferences: VaultixPreferences,
    private val credentials: SecureCredentialStore,
    private val doorLocks: dagger.Lazy<HouseDoorLockRepository>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val restoreMutex = Mutex()
    private val started = AtomicBoolean(false)

    private val _isRestoring = MutableStateFlow(false)

    /** 当前是否正在执行自动恢复（供自动填充只在真实恢复进行中等待，杜绝空等超时）。 */
    val isRestoring: StateFlow<Boolean> = _isRestoring.asStateFlow()

    /** 由 `VaultixApplication.onCreate` 调用一次：启动档位/钥匙联动维护，并在后台尝试一次冷启动恢复。 */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            combine(houseKeyStore.isUnlockedFlow, timeoutPrefs.globalVaultTimeout()) { unlocked, timeout ->
                unlocked to timeout
            }.collect { (unlocked, timeout) ->
                if (unlocked && timeout == VaultTimeout.Never) {
                    saveEnvelope()
                } else if (timeout != VaultTimeout.Never) {
                    burnEnvelope()
                }
            }
        }
        scope.launch {
            runCatching { restoreIfNeeded() }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    fun hasEnvelope(): Boolean = runCatching {
        credentials.getString(NEVER_AUTO_UNLOCK_STORAGE_KEY)?.isNotBlank() == true
    }.getOrDefault(false)

    /** 把当前内存房钥匙封进 Keystore 加密存储并同步提交落盘（仅 Never 档且未锁时调用）。 */
    suspend fun saveEnvelope(): Boolean = withContext(Dispatchers.IO) {
        if (!houseKeyStore.isUnlocked) return@withContext false
        val bytes = houseKeyStore.copyHouseKeyBytes() ?: return@withContext false
        try {
            credentials.putStringDurable(NEVER_AUTO_UNLOCK_STORAGE_KEY, Base64.getEncoder().encodeToString(bytes))
        } finally {
            bytes.fill(0)
        }
    }

    /** 同步焚毁信封（覆写空串并 commit，立即生效不可恢复）。 */
    fun burnEnvelope() {
        runCatching { credentials.putStringDurable(NEVER_AUTO_UNLOCK_STORAGE_KEY, "") }
    }

    /**
     * 无感恢复：Never 档 + 信封在 ⇒ 解开房钥匙进内存并秒开默认/首个房间库；否则如实返回 false 绝不动作。
     */
    suspend fun restoreIfNeeded(): Boolean = restoreMutex.withLock {
        if (houseKeyStore.isUnlocked) return@withLock true
        if (!hasEnvelope()) return@withLock false
        if (timeoutPrefs.globalVaultTimeout().first() != VaultTimeout.Never) {
            burnEnvelope()
            return@withLock false
        }
        _isRestoring.value = true
        try {
            val text = credentials.getString(NEVER_AUTO_UNLOCK_STORAGE_KEY)
            val raw = text?.takeIf { it.isNotBlank() }
                ?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            if (raw == null || raw.size != NEVER_HOUSE_KEY_BYTES) {
                raw?.fill(0)
                burnEnvelope()
                return@withLock false
            }
            val adopted = try {
                houseKeyStore.adoptRecoveredHouseKey(raw)
            } finally {
                raw.fill(0)
            }
            if (!adopted) return@withLock false

            val defaultId = runCatching { vaultPreferences.defaultVaultId.first() }.getOrNull()
            val target = defaultId?.takeIf { houseKeyStore.hasRoom(it) }
                ?: houseKeyStore.roomVaultIds().firstOrNull()
            if (target != null) {
                runCatching { doorLocks.get().ensureVaultUnlocked(target) }
                    .onFailure { if (it is CancellationException) throw it }
            }
            val ok = houseKeyStore.isUnlocked
            VaultixLog.d(TAG) { "Never 档自动恢复完成 unlocked=$ok" }
            ok
        } finally {
            _isRestoring.value = false
        }
    }

    private companion object {
        const val TAG = "VaultixNeverAutoUnlock"
        const val NEVER_HOUSE_KEY_BYTES = 32
    }
}
