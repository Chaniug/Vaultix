/*
 * Vaultix — core:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * 2026-12-25 扩曲线（ES384/ES512）：COSE 编码的曲线参数化与签名哈希选择。
 * 从 [WebAuthn] 对象抽出到这里，理由：detekt `TooManyFunctions` 上限 40（原 40 已顶格）。
 */
package io.vaultix.common

import io.vaultix.common.WebAuthn.EcAlgorithm
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.PrivateKey
import java.security.Signature

/** [WebAuthn] 的曲线参数化辅助（跨模块的 KDBX 读回也要用 ⇒ 公开）。 */
object WebAuthnEc {

    /**
     * COSE_Key（EC2 / [algorithm]）编码：`{1:2, 3:<alg>, -1:<crv>, -2:x, -3:y}`。
     *
     * 2026-12-25 按 [EcAlgorithm] 参数化：alg 与 crv 都是负整数键值，CBOR 负整数编码
     * `-1 - n`（major type 1）：ES256 alg -7 → `0x26`、ES384 -35 → `0x38 0x22`、
     * ES512 -36 → `0x38 0x23`；crv 1/2/3 是正小整数（`0x01/0x02/0x03`）。
     */
    fun encodeCose(publicX: ByteArray, publicY: ByteArray, algorithm: EcAlgorithm): ByteArray {
        val buf = ByteArrayOutputStream()
        buf.write(CBOR_MAP_5)
        buf.write(COSE_KEY_KTY); buf.write(COSE_KTY_EC2)
        buf.write(COSE_KEY_ALG); writeCborNegativeInt(buf, algorithm.coseAlg)
        buf.write(COSE_KEY_CRV); buf.write(algorithm.coseCrv)
        buf.write(COSE_KEY_X); writeByteString(buf, publicX)
        buf.write(COSE_KEY_Y); writeByteString(buf, publicY)
        return buf.toByteArray()
    }

    /**
     * CBOR 负整数（major type 1）编码。
     *
     * CBOR 规范：负整数 `-n` 的 argument = `n - 1 = -1 - value`（value 是负数）。
     * - ES256 alg -7 → argument 6 → `0x26`
     * - ES384 alg -35 → argument 34 → `0x38 0x22`
     * - ES512 alg -36 → argument 35 → `0x38 0x23`
     */
    fun writeCborNegativeInt(buf: OutputStream, value: Int) {
        require(value < 0) { "COSE 负整数应为负数，收到 $value" }
        val arg = -1 - value
        when {
            arg < CBOR_SHORT_MAX -> buf.write(CBOR_NEG_INT_HEAD or arg)
            arg <= BYTE_MASK -> {
                buf.write(CBOR_NEG_INT_LEN1); buf.write(arg)
            }
            else -> error("unsupported CBOR negative int: $value")
        }
    }

    /**
     * 从存储的私钥 [keyValue] 推断曲线（2026-12-25）：
     * KDBX 的 `KPEX_PASSKEY_*` 字段里**没有曲线/算法字段**（只有 PEM 私钥，曲线在 DER 里），
     * 读回时若不推断，ES384/ES512 的通行密钥会被标成 ES256、签名用错哈希 ⇒ 验签必败。
     *
     * 做法：按三种形态解码成 DER/标量后看编码长度/曲线参数：
     * - PKCS#8 DER 能直接解析出 `ECPublicKey.params` 的 field size（256/384/521）；
     * - SEC1 / 裸标量按内容长度兜底（48 → P-384、66 → P-521，其余 P-256）。
     *
     * 推断不出来一律回 ES256（旧数据/异常输入不能导致读不出凭证）。
     */
    fun inferAlgorithm(keyValue: String?): EcAlgorithm {
        val der = decodeKeyBytes(keyValue) ?: return EcAlgorithm.ES256
        return inferByDerFieldSize(der) ?: inferByCurveOid(der) ?: inferByScalarLength(der)
    }

    /** 解码私钥文本为 DER/标量字节；不是 PEM 就按 base64 试。 */
    private fun decodeKeyBytes(keyValue: String?): ByteArray? {
        val text = keyValue?.trim().orEmpty()
        if (text.isEmpty()) return null
        return if (text.startsWith("-----BEGIN", ignoreCase = true)) {
            pemToDer(text)
        } else {
            runCatching { WebAuthn.decodeBase64UrlOrStandard(text) }.getOrNull()
        }
    }

    /** ① PKCS#8 DER 直接解析出曲线 field size（256 / 384 / 521）。 */
    private fun inferByDerFieldSize(der: ByteArray): EcAlgorithm? = runCatching {
        val key = java.security.KeyFactory.getInstance("EC")
            .generatePrivate(java.security.spec.PKCS8EncodedKeySpec(der)) as java.security.interfaces.ECPrivateKey
        when (key.params.curve.field.fieldSize) {
            FIELD_BITS_256 -> EcAlgorithm.ES256
            FIELD_BITS_384 -> EcAlgorithm.ES384
            FIELD_BITS_521 -> EcAlgorithm.ES512
            else -> null
        }
    }.getOrNull()

    /** ② DER 片段里找曲线 OID（secp384r1 1.3.132.0.34 / secp521r1 1.3.132.0.35）。 */
    private fun inferByCurveOid(der: ByteArray): EcAlgorithm? =
        when {
            containsOid(der, OID_SECP384R1) -> EcAlgorithm.ES384
            containsOid(der, OID_SECP521R1) -> EcAlgorithm.ES512
            else -> null
        }

    /** ③ 裸标量长度兜底（SEC1 标量 48/66 字节；更短按 P-256）。 */
    private fun inferByScalarLength(der: ByteArray): EcAlgorithm =
        when {
            der.size >= FIELD_BYTES_521 -> EcAlgorithm.ES512
            der.size >= FIELD_BYTES_384 -> EcAlgorithm.ES384
            else -> EcAlgorithm.ES256
        }

    private const val FIELD_BITS_256 = 256
    private const val FIELD_BITS_384 = 384
    private const val FIELD_BITS_521 = 521
    private const val FIELD_BYTES_384 = 48
    private const val FIELD_BYTES_521 = 66

    private fun pemToDer(pem: String): ByteArray? {
        val clean = pem.replace(Regex("-----[^-]+-----"), "").filterNot { it.isWhitespace() }
        return runCatching { java.util.Base64.getDecoder().decode(clean) }.getOrNull()
            ?: runCatching { java.util.Base64.getUrlDecoder().decode(clean) }.getOrNull()
    }

    // secp384r1: 1.3.132.0.34 → 2B 81 04 00 22；secp521r1: 1.3.132.0.35 → 2B 81 04 00 23
    private val OID_SECP384R1 = byteArrayOf(0x2B, 0x81.toByte(), 0x04, 0x00, 0x22)
    private val OID_SECP521R1 = byteArrayOf(0x2B, 0x81.toByte(), 0x04, 0x00, 0x23)

    private fun containsOid(bytes: ByteArray, oid: ByteArray): Boolean {
        outer@ for (i in 0..bytes.size - oid.size) {
            for (j in oid.indices) {
                if (bytes[i + j] != oid[j]) continue@outer
            }
            return true
        }
        return false
    }

    /** ECDSA 签名用的哈希名（与 [EcAlgorithm.signAlgorithm] 一致）。 */
    fun hashAlgorithmOf(algorithm: EcAlgorithm): String = when (algorithm) {
        EcAlgorithm.ES256 -> "SHA-256"
        EcAlgorithm.ES384 -> "SHA-384"
        EcAlgorithm.ES512 -> "SHA-512"
    }

    /** 用 [algorithm] 指定的签名算法签 [message]。 */
    fun sign(message: ByteArray, privateKey: PrivateKey, algorithm: EcAlgorithm): ByteArray {
        val sig = Signature.getInstance(algorithm.signAlgorithm)
        sig.initSign(privateKey)
        sig.update(message)
        return sig.sign()
    }

    // ---- 与 WebAuthn 内 CBOR 常量同值（协议常量，两处重复仅因 detekt 函数数上限 40）----
    private const val CBOR_MAP_5 = 0xa5
    private const val CBOR_SHORT_MAX = 23
    private const val CBOR_BYTES_HEAD = 0x40
    private const val CBOR_BYTES_LEN1 = 0x58
    private const val CBOR_BYTES_LEN2 = 0x59
    private const val CBOR_MED_MAX = 255
    private const val CBOR_LONG_MAX = 65535
    private const val CBOR_NEG_INT_HEAD = 0x20
    private const val CBOR_NEG_INT_LEN1 = 0x38
    private const val COSE_KEY_KTY = 0x01
    private const val COSE_KTY_EC2 = 0x02
    private const val COSE_KEY_ALG = 0x03
    private const val COSE_KEY_CRV = 0x20
    private const val COSE_KEY_X = 0x21
    private const val COSE_KEY_Y = 0x22
    private const val BYTE_MASK = 0xff
    private const val BYTE_BITS = 8

    private fun writeByteString(buf: OutputStream, bytes: ByteArray) {
        when {
            bytes.size < CBOR_SHORT_MAX -> buf.write(CBOR_BYTES_HEAD or bytes.size)
            bytes.size < CBOR_MED_MAX -> {
                buf.write(CBOR_BYTES_LEN1); buf.write(bytes.size)
            }
            bytes.size < CBOR_LONG_MAX -> {
                buf.write(CBOR_BYTES_LEN2)
                buf.write((bytes.size ushr BYTE_BITS) and BYTE_MASK)
                buf.write(bytes.size and BYTE_MASK)
            }
            else -> error("byte string too long for CBOR writer")
        }
        buf.write(bytes)
    }
}
