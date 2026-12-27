/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 * ---------------------------------------------------------------------------
 * 密码门锁编排对象（挂在 `HouseKeyStore.passLock` 属性上）。
 *
 * 为什么做成属性而非给 `HouseKeyStore` 直接加 5 个方法：`HouseKeyStore` 按 detekt 口径
 * 已有 39 个函数，直接加会突破 `TooManyFunctions` 40 硬上限（项目零豁免纪律）。
 * 通过构造回调复用 `HouseKeyStore` 的私有钥匙获取 / 收编 / 孤儿清理逻辑，**房钥匙所有权
 * 仍只在 `HouseKeyStore` 一处**，本类不缓存房钥匙。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.repository

import io.vaultix.crypto.SecureBytes
import io.vaultix.domain.WeakPinChecker
import io.vaultix.domain.PinChangeOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 密码门锁开启结果（含弱密码与房钥匙不可得两种明确原因）。 */
sealed interface PassEnrollResult {
    data object Enrolled : PassEnrollResult
    data object WeakPassphrase : PassEnrollResult
    data object HouseKeyUnavailable : PassEnrollResult
}

class PassLockDoor internal constructor(
    private val store: PassLockStore,
    private val obtainKey: suspend () -> SecureBytes?,
    private val adoptKeyAtEpoch: (ByteArray, Long) -> Boolean,
    private val trimIfNoLocks: suspend () -> Unit,
    private val currentEpoch: () -> Long,
) {

    suspend fun hasEnvelope(): Boolean = store.hasEnvelope()

    /** 开启（或重设）密码门锁：包同一把房钥匙；房钥匙不在内存且已有别锁时如实报不可得。 */
    suspend fun enroll(passphrase: String): PassEnrollResult = withContext(Dispatchers.IO) {
        if (!WeakPinChecker.isStrongPassphrase(passphrase)) {
            return@withContext PassEnrollResult.WeakPassphrase
        }
        val key = obtainKey() ?: return@withContext PassEnrollResult.HouseKeyUnavailable
        key.useBytes { bytes -> store.saveWrapped(bytes, passphrase) }
        PassEnrollResult.Enrolled
    }

    /** 解密码门锁：成功且期间未发生真锁才收编房钥匙（防「解锁在途遇锁库→锁后复活」）。 */
    suspend fun open(passphrase: String): PinOpen = withContext(Dispatchers.IO) {
        val epoch = currentEpoch()
        when (val opened = store.open(passphrase)) {
            is PassEnvelopeOpen.Opened -> {
                val ok = adoptKeyAtEpoch(opened.keyBytes, epoch)
                if (ok) PinOpen.Opened else PinOpen.Unavailable("已锁定或密码门锁信封损坏")
            }
            is PassEnvelopeOpen.Wrong -> PinOpen.WrongPin(opened.remainingAttempts)
            PassEnvelopeOpen.LockedOut -> PinOpen.LockedOut
            is PassEnvelopeOpen.Unavailable -> PinOpen.Unavailable(opened.detail)
        }
    }

    /** 修改密码：先解旧验真并收编钥匙，再用新密码重包（顺序与 `changePinLock` 完全一致）。 */
    suspend fun change(currentPass: String, newPass: String): PinChangeOutcome = withContext(Dispatchers.IO) {
        if (!WeakPinChecker.isStrongPassphrase(newPass)) {
            return@withContext PinChangeOutcome.PinTooShort(WeakPinChecker.MIN_PASS_LENGTH)
        }
        when (val opened = open(currentPass)) {
            PinOpen.Opened -> {
                val key = obtainKey() ?: return@withContext PinChangeOutcome.Unavailable("房钥匙不可得")
                key.useBytes { bytes -> store.saveWrapped(bytes, newPass) }
                PinChangeOutcome.Changed
            }
            is PinOpen.WrongPin -> PinChangeOutcome.WrongPin(opened.remainingAttempts)
            PinOpen.LockedOut -> PinChangeOutcome.LockedOut
            is PinOpen.Unavailable -> PinChangeOutcome.Unavailable(opened.detail)
        }
    }

    suspend fun disable() {
        store.removeEnvelope()
        trimIfNoLocks()
    }
}
