/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 * ---------------------------------------------------------------------------
 * 房间信封「纯对账器」（2026-12-27 定稿 §5：只封信封、绝不开库）。
 *
 * 🔴 **结构铁律**：本类刻意不注入 `VaultRepository`、不持有任何「开库 / 建会话」方法引用 ——
 * 它在类型与依赖层面**没有打开库会话的能力**，因此它无论如何都不可能让用户在解锁瞬间
 * 看到某个库「被对账顺带解开了」。补信封 ≠ 开库，两件事物理分离。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.repository

import io.vaultix.common.logging.VaultixLog
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.VaultEntity
import io.vaultix.model.VaultKind
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class RoomReconciler @Inject constructor(
    private val houseKeyStore: HouseKeyStore,
    private val enrollment: LocalUnlockEnrollment,
    private val vaultDao: VaultDao,
    private val sessions: VaultSessionManager,
) {
    private val mutex = Mutex()

    /** 幂等对账：房钥匙不在内存时不动作；并发触发合并为单飞。 */
    suspend fun reconcileOnce() {
        if (!houseKeyStore.isUnlocked) {
            VaultixLog.d(TAG) { "跳过补封对账：房钥匙不在内存" }
            return
        }
        mutex.withLock {
            if (!houseKeyStore.isUnlocked) return@withLock
            val rows = runCatching { vaultDao.observeAll().first() }.getOrDefault(emptyList())
            var sealedPending = 0
            var sealedBitwarden = 0
            var hadRoom = 0
            for (row in rows) {
                when (reconcileOne(row)) {
                    ReconcileRowResult.SEALED_PENDING -> sealedPending++
                    ReconcileRowResult.SEALED_BITWARDEN -> sealedBitwarden++
                    ReconcileRowResult.ALREADY_HAS_ROOM -> hadRoom++
                    ReconcileRowResult.NEEDS_CREDENTIALS -> Unit
                }
            }
            VaultixLog.d(TAG) {
                "补封对账完成 total=${rows.size} 已有=$hadRoom 暂存补封=$sealedPending " +
                    "Bitwarden补封=$sealedBitwarden 待凭据=${rows.size - hadRoom - sealedPending - sealedBitwarden}"
            }
        }
    }

    private enum class ReconcileRowResult { ALREADY_HAS_ROOM, SEALED_PENDING, SEALED_BITWARDEN, NEEDS_CREDENTIALS }

    private suspend fun reconcileOne(row: VaultEntity): ReconcileRowResult = withContext(Dispatchers.IO) {
        val id = row.id
        if (houseKeyStore.hasRoom(id)) return@withContext ReconcileRowResult.ALREADY_HAS_ROOM

        // 1. 手头有之前暂存的 compositeKey（冷启动先加/先开库、后开门锁的路径）⇒ 封成功才移除。
        val pending = houseKeyStore.pendingMaterials.peek(id)
        if (pending != null) {
            if (vaultDao.get(id) == null || !houseKeyStore.isUnlocked) {
                return@withContext ReconcileRowResult.NEEDS_CREDENTIALS
            }
            val encoded = pending.encodeRoom { c, tk, dg -> KdbxRoomPayload.encode(c, tk, dg) }
            val sealedOk = runCatching {
                houseKeyStore.sealRoom(id, encoded)
                true
            }.getOrElse { cancelled: Throwable ->
                if (cancelled is kotlinx.coroutines.CancellationException) throw cancelled
                false
            }
            if (sealedOk && houseKeyStore.isUnlocked) {
                houseKeyStore.pendingMaterials.removeIfSameAndWipe(id, pending)
                return@withContext ReconcileRowResult.SEALED_PENDING
            }
            // 失败（如恰逢真锁）：不篡改暂存表；若已被 lock() 清空也不会回写复活。
            return@withContext ReconcileRowResult.NEEDS_CREDENTIALS
        }

        // 2. Bitwarden 库会话密钥在内存 ⇒ 直接封 64B 密钥；库行已被删则不补（防幽灵信封）。
        if (VaultKind.fromName(row.kind) == VaultKind.BITWARDEN && sessions.keyOf(id) != null) {
            if (vaultDao.get(id) == null) return@withContext ReconcileRowResult.NEEDS_CREDENTIALS
            runCatching { enrollment.autoEnrollUnlocked(id) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            if (houseKeyStore.hasRoom(id)) return@withContext ReconcileRowResult.SEALED_BITWARDEN
        }
        // 3. 锁着且无凭据的 KDBX：保持无信封（真源如实表达「待首次解锁自动纳入」），不猜、不造假信封。
        ReconcileRowResult.NEEDS_CREDENTIALS
    }

    private companion object {
        const val TAG = "VaultixReconcile"
    }
}
