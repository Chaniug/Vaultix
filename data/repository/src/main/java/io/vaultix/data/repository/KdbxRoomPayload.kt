/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 * ---------------------------------------------------------------------------
 * KDBX 房间信封的「钥匙坯」明文编解码（`KXV2`，2026-12-27 统一门锁定稿 §3.4）。
 *
 * 外层仍由 `HouseKeyStore.sealRoom/openRoom` 用房钥匙做 AES-GCM 封装；本对象只负责字节 ↔ 结构。
 * 信封里**只有** 32B `compositeKey` 与可选加速器，**不再放主密码字符串与 keyfile 字节**。
 *
 * ### 线格式
 *
 * ```
 * [int magic]            固定 0x4B565832（"KXV2"）；旧密码格式 KDXP = 0x4B445850
 * [32B compositeKey]     定长 32 字节
 * [int digestLen]        0 = 无加速器；>0 时必须为 32
 * [byte ... digest]      KDF 参数 TLV 摘要（与 transformedKey 同存同空）
 * [int keyLen]           0 或 32（必须与 digestLen 一致：不能一个空一个非空）
 * [byte ... transformedKey]  32B 派生加速器
 * ```
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.repository

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer

internal object KdbxRoomPayload {

    /** 新钥匙坯格式魔数 `KXV2`。 */
    const val MAGIC: Int = 0x4B565832

    /** 旧主密码格式魔数 `KDXP`（判 `Byte` 前缀时用，不解析正文）。 */
    const val LEGACY_MAGIC: Int = 0x4B445850

    private const val KEY_BYTES = 32
    private const val INT_BYTES = 4
    private const val MIN_BYTES = INT_BYTES * 3 + KEY_BYTES

    sealed interface Decode {
        class Ok(
            val compositeKey: ByteArray,
            val transformedKey: ByteArray?,
            val kdfDigest: ByteArray?,
        ) : Decode

        data class Malformed(val detail: String) : Decode
    }

    /** 首 4 字节是否为 `KXV2` 魔数（只看 magic，不做正文解析）。 */
    fun isKeyMaterialPayload(bytes: ByteArray): Boolean {
        if (bytes.size < INT_BYTES) return false
        return ByteBuffer.wrap(bytes, 0, INT_BYTES).int == MAGIC
    }

    fun encode(
        compositeKey: ByteArray,
        transformedKey: ByteArray? = null,
        kdfDigest: ByteArray? = null,
    ): ByteArray {
        require(compositeKey.size == KEY_BYTES) { "compositeKey 必须为 32 字节" }
        require((transformedKey == null) == (kdfDigest == null)) { "加速器密钥与摘要必须同存同空" }
        if (transformedKey != null && kdfDigest != null) {
            require(transformedKey.size == KEY_BYTES && kdfDigest.size == KEY_BYTES) { "加速器长度必须为 32" }
        }
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { stream ->
            stream.writeInt(MAGIC)
            stream.write(compositeKey)
            if (kdfDigest == null || transformedKey == null) {
                stream.writeInt(0)
                stream.writeInt(0)
            } else {
                stream.writeInt(kdfDigest.size)
                stream.write(kdfDigest)
                stream.writeInt(transformedKey.size)
                stream.write(transformedKey)
            }
        }
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): Decode {
        if (bytes.size < MIN_BYTES) return Decode.Malformed("钥匙坯载荷过短（${bytes.size}B）")
        val buffer = ByteBuffer.wrap(bytes)
        if (buffer.int != MAGIC) return Decode.Malformed("钥匙坯魔数不匹配")
        val composite = ByteArray(KEY_BYTES)
        buffer.get(composite)
        return decodeBody(buffer, composite)
    }

    private fun decodeBody(buffer: ByteBuffer, composite: ByteArray): Decode {
        if (buffer.remaining() < INT_BYTES) return malformed("缺摘要长度字段", composite)
        val digestLen = buffer.int
        if (digestLen != 0 && digestLen != KEY_BYTES) return malformed("摘要长度非法：$digestLen", composite)
        if (digestLen == 0) return readEmptyAccTail(buffer, composite)
        if (buffer.remaining() < KEY_BYTES + INT_BYTES) return malformed("摘要字节截断", composite)
        val digest = ByteArray(KEY_BYTES)
        buffer.get(digest)
        return readAccTail(buffer, composite, digest)
    }

    private fun readEmptyAccTail(buffer: ByteBuffer, composite: ByteArray): Decode {
        if (buffer.remaining() != INT_BYTES || buffer.getInt() != 0) {
            return malformed("无加速器却有尾随字节或长度非零", composite)
        }
        return Decode.Ok(composite, null, null)
    }

    private fun readAccTail(buffer: ByteBuffer, composite: ByteArray, digest: ByteArray): Decode {
        val keyLen = buffer.int
        if (keyLen != KEY_BYTES) {
            digest.fill(0)
            return malformed("摘要非空时密钥长度必须为 32，实际 $keyLen", composite)
        }
        if (buffer.remaining() != KEY_BYTES) {
            digest.fill(0)
            return malformed("加速器密钥字节数不符", composite)
        }
        val key = ByteArray(KEY_BYTES)
        buffer.get(key)
        return Decode.Ok(composite, key, digest)
    }

    private fun malformed(detail: String, composite: ByteArray): Decode {
        composite.fill(0)
        return Decode.Malformed(detail)
    }
}
