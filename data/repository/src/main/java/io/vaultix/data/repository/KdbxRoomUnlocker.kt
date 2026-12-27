/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 * ---------------------------------------------------------------------------
 * 房间信封 → KDBX 会话的开库分支（`KV2` 钥匙坯 / 旧 `KDXP` 兼容迁移）。
 *
 * 单独成文件的原因：`VaultRepositoryImpl` 的函数数正好卡在 detekt `TooManyFunctions`
 * 的 40 上限，不能再加私有辅助方法；而这段逻辑只依赖外部传入的解析器与 `LocalUnlockEnrollment`，
 * 放这里内聚且方便单测。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.repository

import io.vaultix.data.kdbx.Kdbx
import io.vaultix.data.kdbx.KdbxFailure
import io.vaultix.data.kdbx.KdbxKeyMaterial
import io.vaultix.common.logging.VaultixLog
import io.vaultix.data.kdbx.KdbxOpenError
import io.vaultix.data.repository.kdbx.KdbxFileSourceResolver
import io.vaultix.domain.RoomUnlockOutcome

internal object KdbxRoomUnlocker {

    private const val TAG = "VaultixRoomUnlock"

    suspend fun openKeyMaterialRoom(
        vaultId: String,
        originUri: String,
        payload: ByteArray,
        fileSources: KdbxFileSourceResolver,
        enrollment: LocalUnlockEnrollment,
        onOpened: suspend (String) -> Unit,
    ): RoomUnlockOutcome {
        val decoded = KdbxRoomPayload.decode(payload)
        if (decoded !is KdbxRoomPayload.Decode.Ok) {
            VaultixLog.d(TAG) { "KV2 载荷解码失败" }
            return RoomUnlockOutcome.Unavailable(
                (decoded as? KdbxRoomPayload.Decode.Malformed)?.detail ?: "钥匙坯格式损坏",
            )
        }
        val source = fileSources.fileSourceFor(originUri) ?: run {
            decoded.compositeKey.fill(0)
            VaultixLog.d(TAG) { "KV2 开房未执行：库文件来源不可用" }
            return RoomUnlockOutcome.Unavailable("这个库还没有可用的文件来源")
        }
        try {
            val result = KdbxKeyMaterial.unlock(
                vaultId = vaultId,
                source = source,
                compositeKey = decoded.compositeKey,
                cachedTransformedKey = decoded.transformedKey,
                expectedKdfDigest = decoded.kdfDigest,
            )
            return result.fold(
                onSuccess = { opened ->
                    onOpened(vaultId)
                    val needRefresh = !opened.usedAccelerator || decoded.transformedKey == null
                    if (needRefresh) {
                        // 回填放进 NonCancellable：用户切走导致外层协程取消时，刚辛苦派生好的加速器也必须落进信封。
                        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                            enrollment.refreshKeyMaterialRoom(vaultId)
                        }
                    }
                    VaultixLog.d(TAG) {
                        "KV2 开房成功 accelSkipped=${opened.usedAccelerator} refreshedEnvelope=$needRefresh"
                    }
                    RoomUnlockOutcome.Opened
                },
                onFailure = { error ->
                    val outcome = error.toRoomFailure()
                    VaultixLog.d(TAG) { "KV2 开房失败 outcome=${outcome::class.simpleName}" }
                    outcome
                },
            )
        } finally {
            decoded.compositeKey.fill(0)
            decoded.transformedKey?.fill(0)
        }
    }

    suspend fun openLegacyRoom(
        vaultId: String,
        originUri: String,
        payload: ByteArray,
        fileSources: KdbxFileSourceResolver,
        enrollment: LocalUnlockEnrollment,
        onOpened: suspend (String) -> Unit,
    ): RoomUnlockOutcome {
        val credential = when (val decoded = KdbxUnlockPayload.decode(payload)) {
            is KdbxUnlockPayload.DecodeResult.Ok -> decoded
            is KdbxUnlockPayload.DecodeResult.Malformed -> return RoomUnlockOutcome.Unavailable(decoded.detail)
        }
        val source = fileSources.fileSourceFor(originUri)
            ?: return RoomUnlockOutcome.Unavailable("这个库还没有可用的文件来源")
        val result = try {
            Kdbx.unlock(
                vaultId = vaultId,
                source = source,
                password = credential.masterPassword,
                keyFileBytes = credential.keyFileBytes,
            )
        } finally {
            credential.keyFileBytes?.fill(0)
        }
        return result.fold(
            onSuccess = {
                onOpened(vaultId)
                // 旧密码信封原地升级为不含主密码的 KV2（纯哈希 + 软封，不额外跑 Argon2）。
                val upgraded = enrollment.upgradeLegacyRoomEnvelope(vaultId)
                VaultixLog.d(TAG) { "旧 KDXP 信封开库成功 upgradeToKv2=$upgraded" }
                RoomUnlockOutcome.Opened
            },
            onFailure = { error ->
                val outcome = error.toRoomFailure()
                VaultixLog.d(TAG) { "旧 KDXP 信封开库失败 outcome=${outcome::class.simpleName}" }
                outcome
            },
        )
    }

    private fun Throwable.toRoomFailure(): RoomUnlockOutcome =
        when ((this as? KdbxFailure)?.error) {
            is KdbxOpenError.InvalidCredentials -> RoomUnlockOutcome.StaleCredentials
            else -> RoomUnlockOutcome.Unavailable(message ?: "无法打开该库")
        }
}
