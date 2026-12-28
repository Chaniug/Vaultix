/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.data.repository

import dagger.Lazy
import io.vaultix.common.logging.VaultixLog
import io.vaultix.data.kdbx.Kdbx
import io.vaultix.data.kdbx.KdbxFileSource
import io.vaultix.data.kdbx.KdbxKeyMaterial
import io.vaultix.data.repository.kdbx.KdbxFileSourceResolver
import io.vaultix.database.dao.VaultDao
import io.vaultix.model.VaultKind
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「进门后闲时温和预开房间」—— 让频繁切库连第一次点进某个库都是 `AlreadyUnlocked`（毫秒级）。
 *
 * ## 与当年「全库扇出」的本质区别
 * - **不切活跃库、不导航、不发 Unlocked 事件**：只是把 KDBX 会话悄悄放进内存 `KdbxSessionStore`；
 * - **低优先级串行逐个来**：线程优先级降为后台级，一次只预开一个，绝不与用户正在用的库抢前台资源；
 * - **信封盐不匹配时先预派生加速器再开**：预派生走全局 `deriveShared`（与前台开库共享同一个在途计算，
 *   绝不重复跑 Argon2），预开后立刻把新盐加速器写进房间信封，下次连门都不用碰；
 * - **只碰 KDBX**：Bitwarden 不做预开（避免触发任何网络与登录逻辑）；
 * - **真锁立刻停 + 真锁全清零**：循环每步核对 `houseKeyStore.isUnlocked`；真锁 `lockAll` 照旧
 *   清掉所有预开会话与房钥匙，与「用时再开」在锁后暴露面上完全等价。
 */
@Singleton
class KdbxRoomPreWarmer @Inject constructor(
    private val houseKeyStore: HouseKeyStore,
    private val kdbxSessions: KdbxSessionFlow,
    private val vaultDao: VaultDao,
    private val kdbxFileSources: Lazy<KdbxFileSourceResolver>,
) {
    private val defaultScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal var scopeOverride: CoroutineScope? = null
    private val scope: CoroutineScope get() = scopeOverride ?: defaultScope
    private val running = AtomicBoolean(false)
    private val observing = AtomicBoolean(false)

    /** 房钥匙恢复后首次预开的温和延迟（避开进门首帧与前台点击高峰；单测可置 0）。 */
    internal var initialDelayMs: Long = DEFAULT_INITIAL_DELAY_MS

    /**
     * 订阅房钥匙解锁流：手动解锁与 Never 后台恢复一视同仁触发闲时预开。
     *
     * 为什么必须订阅状态流而不是只挂在解锁页成功回调：Never 档后台自动恢复（尤其是关掉
     * 「进 App 仍需验证」门禁时）全程不经过 `UnlockViewModel` 的成功回调，只挂那里会让预热
     * 在 Never 冷启动路径下一次都不触发。
     */
    fun startObservingHouseKey() {
        if (!observing.compareAndSet(false, true)) return
        scope.launch {
            houseKeyStore.isUnlockedFlow
                .collect { unlocked ->
                    if (unlocked) {
                        kotlinx.coroutines.delay(initialDelayMs)
                        schedule()
                    }
                }
        }
    }

    /** 非阻塞触发一轮闲时预开（已在跑自动合并忽略，不拖慢进门放行）。 */
    fun schedule() {
        if (!houseKeyStore.isUnlocked) return
        if (!running.compareAndSet(false, true)) return
        scope.launch {
            try {
                preWarmPassNow()
            } finally {
                running.set(false)
            }
        }
    }

    /** 同步执行一轮闲时预开，返回本轮预开好的 KDBX 会话数（单测可直接调用验证）。 */
    suspend fun preWarmPassNow(): Int = withLowPriority {
        if (!houseKeyStore.isUnlocked) return@withLowPriority 0
        val ids = runCatching {
            houseKeyStore.roomVaultIds()
        }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
        var opened = 0
        for (id in ids) {
            if (!houseKeyStore.isUnlocked) break
            opened += preWarmOneVault(id)
        }
        if (opened > 0) VaultixLog.d(TAG) { "闲时预开完成 本轮预开房间会话=$opened" }
        opened
    }

    private suspend fun preWarmOneVault(vaultId: String): Int {
        if (!houseKeyStore.isUnlocked || Kdbx.isUnlocked(vaultId)) return 0
        val row = runCatching { vaultDao.get(vaultId) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull() ?: return 0
        if (VaultKind.fromName(row.kind) != VaultKind.KDBX) return 0
        val origin = row.origin
        val source = kdbxFileSources.get().fileSourceFor(origin) ?: return 0
        val room = runCatching { houseKeyStore.openRoom(vaultId) }.getOrNull() as? RoomOpen.Opened ?: return 0
        try {
            if (!KdbxRoomPayload.isKeyMaterialPayload(room.payload)) return 0
            val decoded = KdbxRoomPayload.decode(room.payload) as? KdbxRoomPayload.Decode.Ok ?: return 0
            try {
                return openWithFreshEnvelope(vaultId, source, decoded)
            } finally {
                decoded.compositeKey.fill(0)
                decoded.transformedKey?.fill(0)
            }
        } finally {
            room.payload.fill(0)
        }
    }

    private suspend fun openWithFreshEnvelope(
        vaultId: String,
        source: KdbxFileSource,
        decoded: KdbxRoomPayload.Decode.Ok,
    ): Int {
        var accelKey = decoded.transformedKey?.copyOf()
        var accelDigest = decoded.kdfDigest?.copyOf()
        var derivedFresh: ByteArray? = null
        try {
            val fileBytes = runCatching { source.read() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull() ?: return 0
            val fileDigest = KdbxKeyMaterial.kdfDigestOf(fileBytes)
            if (accelKey == null || accelDigest == null || !accelDigest.contentEquals(fileDigest)) {
                // 信封盐跟文件不一致（例如外部电脑改库换了盐）：后台闲时先派生新盐加速器回填信封。
                val derived = KdbxKeyMaterial.deriveFileAccelerator(fileBytes, decoded.compositeKey) ?: return 0
                derivedFresh = derived.first
                accelKey = derived.first
                accelDigest = derived.second
                if (houseKeyStore.isUnlocked) {
                    val encoded = KdbxRoomPayload.encode(decoded.compositeKey, derived.first, derived.second)
                    withContext(NonCancellable) {
                        runCatching { houseKeyStore.sealRoom(vaultId, encoded) }
                    }
                }
            }
            if (!houseKeyStore.isUnlocked) return 0
            // 若刚预派生/刚开过会话，直接复用桥缓存开房（0 次额外 KDF）；信封已新鲜同样命中加速器。
            val ok = KdbxKeyMaterial.unlock(
                vaultId = vaultId,
                source = source,
                compositeKey = decoded.compositeKey,
                cachedTransformedKey = accelKey,
                expectedKdfDigest = accelDigest,
                isBackground = true,
            ).isSuccess
            if (!ok) return 0
            if (!houseKeyStore.isUnlocked) {
                // 开库途中发生了真锁：绝不留下复活会话。
                Kdbx.lock(vaultId)
                kdbxSessions.bump()
                return 0
            }
            kdbxSessions.bump()
            return 1
        } finally {
            derivedFresh?.fill(0)
            accelKey?.fill(0)
            accelDigest?.fill(0)
        }
    }

    private suspend fun <T> withLowPriority(block: suspend () -> T): T {
        val prev = runCatching {
            android.os.Process.getThreadPriority(android.os.Process.myTid())
        }.getOrNull()
        if (prev != null) {
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
        }
        try {
            return block()
        } finally {
            if (prev != null) runCatching { android.os.Process.setThreadPriority(prev) }
        }
    }

    private companion object {
        const val TAG = "VaultixKdbxWarm"
        const val DEFAULT_INITIAL_DELAY_MS = 1500L
    }
}
