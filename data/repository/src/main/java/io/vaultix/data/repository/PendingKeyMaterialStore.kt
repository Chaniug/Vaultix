/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 * ---------------------------------------------------------------------------
 * 「待封信封钥匙坯」进程内暂存槽（定稿 §5.3）。
 *
 * 场景：冷启动后用户还没开过任何门锁（房钥匙不在内存）就新建/解锁了一个 KDBX 库。
 * 那一刻封不出房间信封，但会话已经在内存 —— 把它的 `compositeKey`（32B，非主密码明文）
 * 暂存在本表；等用户随后按指纹 / 输 PIN / 输密码开门锁时，由 `RoomReconciler` 取走封信封。
 * **真锁（`HouseKeyStore.lock()`）必清本表并逐字节清零**，进程死亡也自然消失（盘上不落明文）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.repository

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

class PendingMaterial internal constructor(
    private val compositeKey: ByteArray,
    private val transformedKey: ByteArray?,
    private val kdfDigest: ByteArray?,
) {
    internal fun wipe() = synchronized(this) {
        compositeKey.fill(0)
        transformedKey?.fill(0)
        kdfDigest?.fill(0)
    }

    /** 持锁内同步编码出独立副本，杜绝「一边 encode 一边被替换方 wipe 清零」的并发撕裂读。 */
    internal fun <T> encodeRoom(encode: (ByteArray, ByteArray?, ByteArray?) -> T): T =
        synchronized(this) { encode(compositeKey, transformedKey, kdfDigest) }
}

@Singleton
class PendingKeyMaterialStore @Inject constructor() {

    private val items = ConcurrentHashMap<String, PendingMaterial>()

    /** 存入钥匙坯副本（入参仍归调用方所有，本表自行复制保管）；替换旧值时先清零旧字节。 */
    fun put(
        vaultId: String,
        compositeKey: ByteArray,
        transformedKey: ByteArray?,
        kdfDigest: ByteArray?,
    ) {
        val tk = transformedKey?.copyOf()
        val dg = kdfDigest?.copyOf()
        val material = if (tk != null && dg != null) {
            PendingMaterial(compositeKey.copyOf(), tk, dg)
        } else {
            PendingMaterial(compositeKey.copyOf(), null, null)
        }
        items.put(vaultId, material)?.wipe()
    }

    /** 取走并移除（所有权转交调用方，调用方用完负责 `wipe` 或自行清零）。 */
    fun take(vaultId: String): PendingMaterial? = items.remove(vaultId)

    /** 只读查看不移除：供补封器在确认落盘成功后再决定移除，避免「取走后失败丢钥匙坯」。 */
    fun peek(vaultId: String): PendingMaterial? = items[vaultId]

    /** 仅当表中仍是同一个实例时原子移除并清零（避免误删后来重 put 的新条目）。 */
    fun removeIfSameAndWipe(vaultId: String, expected: PendingMaterial) {
        if (items.remove(vaultId, expected)) expected.wipe()
    }

    /** 按库移除并清零（供删库 / 退出库路径清掉该库残留暂存钥匙坯）。 */
    fun removeAndWipe(vaultId: String) {
        items.remove(vaultId)?.wipe()
    }

    /** 清空：逐键原子 remove 后立即 wipe，杜绝「遍历后 clear 前新 put 的条目没 wipe 就丢引用」。 */
    fun clearAll() {
        items.keys.toList().forEach { key -> items.remove(key)?.wipe() }
    }

    val size: Int get() = items.size
}
