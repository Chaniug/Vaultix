/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.data.repository

import io.vaultix.datastore.LocalUnlockKekStatus
import io.vaultix.datastore.LocalUnlockKeyStore
import io.vaultix.datastore.SecureCredentialStore
import io.vaultix.domain.FingerprintUnlockFailureReason
import javax.crypto.Cipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 指纹门锁「准备失败」的**具体原因**（2026-12-23 A3，借鉴 Keepass2Android v1.17-pre0 #3387
 * 「Clear message when biometric key invalidated」）。
 *
 * 与 [HouseKeyStore.prepareFingerprintUnlock] 返回 null 的区别：null 是「拿不到 cipher」这一笼统事实，
 * 上层只能报「本地解锁不可用（密钥可能已失效）」——用户不知道**是哪种失效**、也不知道
 * 做什么能修好。这里在返回 null 的同一现场再判一次：
 * - [FingerprintUnlockFailureReason.Invalidated]：KEK 被永久失效（用户增删了指纹、清了锁屏凭据）
 *   → 旧门锁信封永远解不开；正确出路是「重新启用指纹解锁」（会用新 KEK 重装信封）；
 * - [FingerprintUnlockFailureReason.Missing]：门锁信封不存在（没开过 / 已被降级清掉）；
 * - [FingerprintUnlockFailureReason.Unavailable]：其它原因（Keystore 瞬时异常 / 未就绪），重试即可。
 *
 * ⚠️ 只认 [LocalUnlockKekStatus.INVALIDATED] 为「永久失效」—— `UNKNOWN` 是「稍后可用」
 * （见 `LocalUnlockKekStatus`），不能报成失效，否则会把重启后的正常状态吓成「钥匙废了」。
 *
 * 单独成文件（而不是 HouseKeyStore 的方法）：该类函数数已顶到 detekt `TooManyFunctions` 上限 40。
 */
internal suspend fun fingerprintUnlockFailureReason(
    credentials: SecureCredentialStore,
    localUnlockKeyStore: LocalUnlockKeyStore,
): FingerprintUnlockFailureReason = withContext(Dispatchers.IO) {
    val payload = credentials.getString(FINGERPRINT_ENVELOPE_KEY)
        ?: return@withContext FingerprintUnlockFailureReason.Missing
    if (localUnlockKeyStore.newDecryptCipher(payload) != null) {
        return@withContext FingerprintUnlockFailureReason.None
    }
    if (localUnlockKeyStore.kekStatus == LocalUnlockKekStatus.INVALIDATED) {
        FingerprintUnlockFailureReason.Invalidated
    } else {
        FingerprintUnlockFailureReason.Unavailable
    }
}
