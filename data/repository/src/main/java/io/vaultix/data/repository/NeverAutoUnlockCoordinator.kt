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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Never 档专用自动恢复信封在 [SecureCredentialStore]（Keystore AES-GCM）中的键名。 */
const val NEVER_AUTO_UNLOCK_STORAGE_KEY = "never_auto_unlock_house_key_v2"

/**
 * 冷启动恢复的库顺序（纯函数）：首选与旧实现完全一致（默认库有房信封取默认库，否则第一个房间），
 * 随后带上其余所有房间 id 去重（保证后续库也被恢复，但首选库总是最先开出来）。
 */
internal fun orderRestoreTargets(defaultId: String?, roomIds: List<String>): List<String> {
    val first = defaultId?.takeIf { it in roomIds } ?: roomIds.firstOrNull()
    return listOfNotNull(first) + roomIds.filter { it != first }
}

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

    /**
     * 进程启动首轮 Never 信封恢复是否尚未落定（供根导航决定要不要先停在 Splash，不误弹解锁页）。
     *
     * 初值取 `!houseKeyStore.isUnlocked`（纯内存读，绝不碰 Keystore）：
     * 冷启动时 KDBX 默认库的恢复要走「解房钥匙 → Argon2 KDF → 解密开库」，
     * 这段窗口里 `observeUnlockedVaultIds()` 会先发出空集、`KdbxRoomPreWarmer` 又要延迟 1.5s 才预开；
     * 若根导航只看解锁集合，就会误判成「已锁定」先把 UnlockScreen 推出来、恢复完再跳回去
     * （用户看到的「一闪而过、带切换密码库按钮的解锁页」）。首轮 `ensureRestoreJob()` 落定后清零。
     */
    private val _startupRestorePending = MutableStateFlow(!houseKeyStore.isUnlocked)
    val startupRestorePending: StateFlow<Boolean> = _startupRestorePending.asStateFlow()

    /** 房钥匙内存解锁态的可观察真源（供解锁页在迟到恢复完成时自动放行并撤掉指纹框）。 */
    val houseKeyUnlockedFlow: StateFlow<Boolean> get() = houseKeyStore.isUnlockedFlow

    private val restoreJobLock = Any()

    @Volatile
    private var sharedRestoreJob: Job? = null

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
        // 首轮恢复落定前保持 startupRestorePending=true，让根导航停在 Splash 等结论，
        // 不要先把 UnlockScreen 推出来再跳回；join 只等本协调器自有作用域里的共享任务，异常/取消也必清零。
        scope.launch {
            try {
                ensureRestoreJob().join()
            } finally {
                _startupRestorePending.value = false
            }
        }
    }

    /** 当前档位为 Never 且信封在盘（且房钥匙尚未在内存）时，是否值得等一次自动恢复。 */
    suspend fun canRestoreFromEnvelope(): Boolean =
        !houseKeyStore.isUnlocked &&
            timeoutPrefs.globalVaultTimeout().first() == VaultTimeout.Never &&
            hasEnvelope()

    /**
     * 在协调器自有应用 scope 里启动（或复用正在跑的）单次恢复任务。
     *
     * 与直接调用方传入 `withTimeoutOrNull { restoreIfNeeded() }` 的本质区别：
     * 调用方取消或超时**只会停止它自己的 `join()` 等待**，绝不会把共享恢复协程半路掐掉。
     */
    fun ensureRestoreJob(): Job = synchronized(restoreJobLock) {
        val running = sharedRestoreJob
        if (running != null && running.isActive) {
            return running
        }
        scope.launch {
            runCatching { restoreIfNeeded() }
                .onFailure { if (it is CancellationException) throw it }
                .let { }
        }.also { sharedRestoreJob = it }
    }

    /** 等待共享恢复任务落定（最长 [timeoutMs] 毫秒）后返回当前房钥匙是否在内存；超时绝不取消后台恢复。 */
    suspend fun awaitRestoreSettled(timeoutMs: Long): Boolean {
        if (houseKeyStore.isUnlocked) return true
        val job = ensureRestoreJob()
        withTimeoutOrNull(timeoutMs) { job.join() }
        return houseKeyStore.isUnlocked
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
            // 记录本次恢复起点的锁世代：之后任何时刻用户手动真锁都会 +1，使后续收编/结果判定一并失效。
            val epochAtStart = houseKeyStore.currentLockEpoch
            val text = credentials.getString(NEVER_AUTO_UNLOCK_STORAGE_KEY)
            val raw = text?.takeIf { it.isNotBlank() }
                ?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            if (raw == null || raw.size != NEVER_HOUSE_KEY_BYTES) {
                raw?.fill(0)
                burnEnvelope()
                return@withLock false
            }
            val adopted = try {
                houseKeyStore.adoptRecoveredHouseKey(raw, epochAtStart)
            } finally {
                raw.fill(0)
            }
            if (!adopted || houseKeyStore.currentLockEpoch != epochAtStart) return@withLock false

            restoreAllRoomTargets(epochAtStart)
            val ok = houseKeyStore.isUnlocked && houseKeyStore.currentLockEpoch == epochAtStart
            VaultixLog.d(TAG) { "Never 档自动恢复完成 unlocked=$ok" }
            ok
        } finally {
            _isRestoring.value = false
        }
    }

    /**
     * 默认库优先开，其余有房信封的库也一并恢复（Never「从不锁定」要求非真锁死亡后所有可恢复库可用）：
     * 否则后台进程被系统清理后由自动填充冷启动拉起时只有默认库解锁（unlocked=1），
     * 不在 KdbxRoomPreWarmer 预开范围内的 Bitwarden 库会一直锁着、候选搜不到它们。
     * 房间走本地信封开库（KV2 加速器命中时毫秒级）；每个库前核对锁世代与真锁标记，中途手动真锁立即停。
     */
    private suspend fun restoreAllRoomTargets(epochAtStart: Long) {
        val defaultId = runCatching { vaultPreferences.defaultVaultId.first() }.getOrNull()
        val roomIds = runCatching { houseKeyStore.roomVaultIds() }.getOrDefault(emptyList())
        for (target in orderRestoreTargets(defaultId, roomIds)) {
            if (houseKeyStore.currentLockEpoch != epochAtStart || !houseKeyStore.isUnlocked) break
            runCatching { doorLocks.get().ensureVaultUnlocked(target) }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    private companion object {
        const val TAG = "VaultixNeverAutoUnlock"
        const val NEVER_HOUSE_KEY_BYTES = 32
    }
}
