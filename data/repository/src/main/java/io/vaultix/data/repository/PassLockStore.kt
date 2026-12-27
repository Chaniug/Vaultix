/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 * ---------------------------------------------------------------------------
 * 密码门锁信封存储（`house_lock_pass`）—— 第三把平行门锁（2026-12-27 定稿）。
 *
 * 与 PIN 门锁（`house_lock_pin`）平行：
 * - 包的都是同一把 32B 房钥匙，KDF 复用 `PinKeyWrapper` 的 Argon2id 生产参数（对任意 UTF-8 字符串通用）；
 * - **失败计数独立**（`house_pass_attempts`），与 PIN 的计数互不连坐；
 * - 本类只管信封落盘与解包，**不持有房钥匙内存状态**（收编/清零由 `HouseKeyStore` 统一负责）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.repository

import io.vaultix.crypto.PinKeyWrapper
import io.vaultix.crypto.PinUnwrapResult
import io.vaultix.datastore.SecureCredentialStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface PassEnvelopeOpen {
    class Opened(val keyBytes: ByteArray) : PassEnvelopeOpen
    data class Wrong(val remainingAttempts: Int) : PassEnvelopeOpen
    data object LockedOut : PassEnvelopeOpen
    data class Unavailable(val detail: String) : PassEnvelopeOpen
}

@Singleton
class PassLockStore @Inject constructor(
    private val credentials: SecureCredentialStore,
    private val pinKeyWrapper: PinKeyWrapper,
) {
    private val mutex = Mutex()

    suspend fun hasEnvelope(): Boolean = withContext(Dispatchers.IO) {
        credentials.keysWithPrefix(ENVELOPE_KEY).isNotEmpty()
    }

    /** 包裹并落盘（覆盖旧信封 = 改密码），顺带清空历史失败计数。同步：须在 IO 调度器上调用（在 `useBytes` 内使用）。 */
    fun saveWrapped(houseKeyPlain: ByteArray, passphrase: String) {
        val envelope = pinKeyWrapper.wrap(passphrase, houseKeyPlain)
        credentials.putString(ENVELOPE_KEY, envelope)
        credentials.remove(ATTEMPTS_KEY)
    }

    suspend fun open(passphrase: String): PassEnvelopeOpen = withContext(Dispatchers.IO) {
        mutex.withLock { openLocked(passphrase) }
    }

    suspend fun removeEnvelope() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                credentials.remove(ENVELOPE_KEY)
                credentials.remove(ATTEMPTS_KEY)
            }
        }
    }

    private fun openLocked(passphrase: String): PassEnvelopeOpen {
        val envelope = credentials.getString(ENVELOPE_KEY)
            ?: return PassEnvelopeOpen.Unavailable("未启用密码解锁")
        if (attempts() >= MAX_ATTEMPTS) return PassEnvelopeOpen.LockedOut
        return when (val result = pinKeyWrapper.unwrap(passphrase, envelope)) {
            is PinUnwrapResult.Opened -> {
                val bytes = result.payload
                if (bytes.size != HOUSE_KEY_BYTES) {
                    bytes.fill(0)
                    PassEnvelopeOpen.Unavailable("密码门锁信封损坏")
                } else {
                    credentials.remove(ATTEMPTS_KEY)
                    PassEnvelopeOpen.Opened(bytes)
                }
            }
            PinUnwrapResult.WrongPin -> {
                val next = attempts() + 1
                if (!credentials.putStringDurable(ATTEMPTS_KEY, next.toString())) {
                    PassEnvelopeOpen.Unavailable("密码失败状态暂时无法保存")
                } else if (next >= MAX_ATTEMPTS) {
                    PassEnvelopeOpen.LockedOut
                } else {
                    PassEnvelopeOpen.Wrong(MAX_ATTEMPTS - next)
                }
            }
            is PinUnwrapResult.Malformed -> PassEnvelopeOpen.Unavailable(result.detail)
        }
    }

    private fun attempts(): Int = credentials.getString(ATTEMPTS_KEY)?.toIntOrNull() ?: 0

    companion object {
        /** 密码门锁信封键名（与 PIN 键并列、互不覆盖）。 */
        const val ENVELOPE_KEY = "house_lock_pass"

        /** 密码门锁独立失败计数键名。 */
        const val ATTEMPTS_KEY = "house_pass_attempts"

        private const val MAX_ATTEMPTS = 5
        private const val HOUSE_KEY_BYTES = 32
    }
}
