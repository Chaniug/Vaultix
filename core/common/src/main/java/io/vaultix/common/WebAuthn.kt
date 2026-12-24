/*
 * Vaultix — core:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * WebAuthn 断言 / 证明（attestation）构造：Credential Provider 在系统层把 Vaultix 的通行密钥
 * 暴露给 Chrome / Edge 时，被选中后必须返回一份可被依赖方校验的签名结果。本模块为纯 Kotlin
 * （只依赖 java.security，可在 JVM 单测），刻意不引入 androidx.credentials，便于离线单测
 * 验证 crypto 正确性（CBOR 结构、authenticatorData、ECDSA 签名）。
 *
 * 覆盖：
 *  - get：clientDataJSON + authenticatorData + 对 SHA256(authData‖clientData) 的 P-256 ECDSA 签名
 *  - create：生成 P-256 密钥对 + `none` 证明（attestationObject，含 COSE 公钥）
 *
 * 注：**2026-12-25 扩曲线**：ECDSA 支持 ES256 / ES384 / ES512（P-256 / P-384 / P-521），
 * 对齐 KeePassDX 4.6.3 #2850「Add ES384 and ES512」。其它算法（EdDSA / RSA）仍不在范围内；默认仍是 ES256。
 */
package io.vaultix.common

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECParameterSpec
import java.util.Base64
import java.util.UUID

/** WebAuthn / FIDO 常量与纯函数。全部抛 [IllegalArgumentException] / [WebAuthnException] 指明失败原因。 */
object WebAuthn {

    /**
     * 标识使用的曲线（目前固定 P-256 / secp256r1）。
     *
     * ⚠️ 2026-09-21：它同时是 create 响应里 **`publicKeyAlgorithm` 字段的取值**（整数 -7）。
     * 缺该字段会被 Chromium 直接拒收整份响应，见 [buildCreateResponseJson] 的 KDoc。
     */
    const val COSE_ALG_ES256: Int = -7

    /** COSE 算法标识：ES384（ECDSA + P-384 + SHA-384，RFC 8152）。 */
    const val COSE_ALG_ES384: Int = -35
    /** COSE 算法标识：ES512（ECDSA + P-521 + SHA-512，RFC 8152）。 */
    const val COSE_ALG_ES512: Int = -36

    /**
     * 本实现支持的 **ECDSA 曲线族**（2026-12-25 参数化，对齐 KeePassDX #2850 / Bitwarden P-384）。
     *
     * 为什么做成枚举而不是散落的 `if`：算法名（ES256/ES384/ES512）、COSE alg 值（-7/-35/-36）、
     * COSE crv 标签（1/2/3）、JCA 曲线名（secp256r1/secp384r1/secp521r1）、签名 hash
     * （SHA256withECDSA / SHA384withECDSA / SHA512withECDSA）、坐标长度（32/48/66 字节）
     * **六项必须一起走**——任何一处对不上，RP 验签直接失败且报错难懂（KeePassDX 的 #2850 也是
     * 把曲线抽成枚举才做对）。
     *
     * - [coseAlg] 同时是 create 响应里 `publicKeyAlgorithm` 字段的取值（整数）；
     * - [curveName] 是 `ECGenParameterSpec` 用的 JCA 名称；
     * - [fieldBytes] 是公钥坐标（x/y）与裸私钥标量的固定字节长度（P-256 32 / P-384 48 / P-521 66）；
     * - [coseCrv] 是 COSE_Key 的 `-1` 值（P-256=1, P-384=2, P-521=3）。
     */
    enum class EcAlgorithm(
        /** 存储/展示用的算法名（= [PasskeyKeyAlgorithm] 里的字符串）。 */
        val label: String,
        /** COSE alg（也是 create 响应的 publicKeyAlgorithm）。 */
        val coseAlg: Int,
        /** JCA 曲线名（ECGenParameterSpec）。 */
        val curveName: String,
        /** 坐标 / 裸标量固定字节数。 */
        val fieldBytes: Int,
        /** COSE_Key `-1` (crv)。 */
        val coseCrv: Int,
        /** 签名算法（JCA）。 */
        val signAlgorithm: String,
    ) {
        /** ECDSA P-256 + SHA-256（WebAuthn 覆盖率最高）。 */
        ES256("ES256", COSE_ALG_ES256, "secp256r1", P256_FIELD_BYTES, CRV_P256, "SHA256withECDSA"),

        /** ECDSA P-384 + SHA-384。 */
        ES384("ES384", COSE_ALG_ES384, "secp384r1", P384_FIELD_BYTES, CRV_P384, "SHA384withECDSA"),

        /** ECDSA P-521 + SHA-512。 */
        ES512("ES512", COSE_ALG_ES512, "secp521r1", P521_FIELD_BYTES, CRV_P521, "SHA512withECDSA"),
        ;

        /** 是否可识别（默认 ES256）。 */
        companion object {
            /**
             * 从存储的算法名 / 曲线名解析曲线（容错：大小写、`P-256`/`P-384`/`P-521` 与
             * `ES256`/`ES384`/`ES512` 互相认，Bitwarden 库里有 `ECDSA` 这个族名）。
             *
             * 认不出返回 null（调用方退回 ES256 —— 旧数据里算法名不可信的很多，不能因它判死）。
             */
            fun fromName(name: String?): EcAlgorithm? {
                val n = name?.trim()?.uppercase()?.replace("_", "-")?.replace(" ", "") ?: return null
                return when (n) {
                    "ES256", "P-256", "P256", "SECP256R1" -> ES256
                    "ES384", "P-384", "P384", "SECP384R1" -> ES384
                    "ES512", "P-521", "P521", "SECP521R1" -> ES512
                    else -> null
                }
            }
        }
    }

    // ---- WebAuthn / FIDO2 / CBOR / COSE 协议常量（集中定义，避免散落魔法数）----
    // detekt MagicNumber 默认仅排除 -1/0/1/2；其余协议字节集中在此命名，便于审计。
    /** P-256 坐标 / 裸私钥标量固定 32 字节。 */
    private const val P256_FIELD_BYTES = 32
    /** P-384 坐标 / 裸标量固定 48 字节。 */
    private const val P384_FIELD_BYTES = 48
    /** P-521 坐标 / 裸标量固定 66 字节。 */
    private const val P521_FIELD_BYTES = 66
    /** COSE_Key crv 标签：P-256 / P-384 / P-521。 */
    private const val CRV_P256 = 1
    private const val CRV_P384 = 2
    private const val CRV_P521 = 3
    /** 自建提供方无 AAGUID，固定 16 字节全 0。 */
    private const val AAGUID_BYTES = 16
    /** UUID 文本承载的 credentialId 固定 16 字节（Bitwarden / Keyguard 的存储形态）。 */
    private const val UUID_BYTE_SIZE = 16
    /**
     * Bitwarden SDK 的 credentialId 显式前缀：`b64.<base64url>`（2026.10 版 SDK 起）。
     * 见其 `Fido2CredentialStoreImpl.toGuidBytesOrNull`（2026-10-02, PM-44191）。
     */
    private const val CREDENTIAL_ID_B64_PREFIX = "b64."
    /** 兜底生成的 `user.id`（userHandle）字节数；WebAuthn 规范上限 64 字节。 */
    private const val USER_HANDLE_BYTES = 32

    // authenticatorData 标志位（WebAuthn §6.1）
    private const val FLAG_USER_PRESENT = 0x01
    private const val FLAG_USER_VERIFIED = 0x04
    private const val FLAG_BACKUP_ELIGIBLE = 0x08  // BE
    private const val FLAG_BACKUP_STATE = 0x10     // BS
    private const val FLAG_ATTESTED = 0x40

    // COSE_Key 顶层结构（CBOR 头字节）
    private const val CBOR_MAP_5 = 0xa5
    private const val CBOR_MAP_3 = 0xa3
    private const val CBOR_EMPTY_MAP = 0xa0
    private const val CBOR_TEXT_HEAD = 0x60      // major type 3（文本）短字符串头
    private const val CBOR_BYTES_HEAD = 0x40     // major type 2（字节串）短格式头
    private const val CBOR_NEG_INT_HEAD = 0x20   // major type 1（负整数）短格式头
    private const val CBOR_NEG_INT_LEN1 = 0x38   // major type 1 的 1 字节 argument 头（arg 24..255）

    // COSE 键标签与值
    private const val COSE_KEY_KTY = 0x01        // kty
    private const val COSE_KTY_EC2 = 0x02        // EC2
    private const val COSE_KEY_ALG = 0x03        // alg
    private const val COSE_KEY_CRV = 0x20        // -1（crv）
    private const val COSE_KEY_X = 0x21         // -2（x）
    private const val COSE_KEY_Y = 0x22         // -3（y）

    // CBOR 字节串长度头与阈值
    private const val CBOR_BYTES_LEN1 = 0x58     // 1 字节长度
    private const val CBOR_BYTES_LEN2 = 0x59     // 2 字节长度
    private const val CBOR_SHORT_MAX = 23        // 短格式最大长度（< 24）
    private const val CBOR_MED_MAX = 255         // 1 字节长度格式最大（< 256）
    private const val CBOR_LONG_MAX = 65535      // 2 字节长度格式最大（< 65536）
    private const val BYTE_BITS = 8
    private const val BYTE_MASK = 0xff

    private val secureRandom = SecureRandom()

    /** 把 [bytes] 编码为 URL-safe Base64（无 padding），WebAuthn 字段统一形态。 */
    fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    /**
     * 生成兜底的 `user.id`（userHandle）：32 字节随机值 → base64url 无填充。
     *
     * WebAuthn 里 `user.id` 由 RP 生成、是**最多 64 字节的不透明标识**，authenticator
     * 原样存、断言时原样回传。本项目两条「创建凭证」的路径都必须带上非空 userHandle：
     * `KdbxPasskeyCodec.toCredential` 把它列为 5 个必填字段之一，空值会让整条凭证
     * 读不回来 —— **写入成功、重开库后静默消失**（#284 排查结论）。
     *
     * 用途仅限「RP 没给 / 手工录入留空」时补一个合法值：
     * 1. 系统注册流程 `PasskeyCreateActivity`：`user.id` 理论上必填，缺失时兜底；
     * 2. 管理页手工录入 `SavePasskeyDialog`：表单选填，留空时兜底。
     *
     * ⚠️ **不许拿它覆盖已有值**：随机 userHandle 与 RP 记录不一致会让断言回传的
     *    `userHandle` 校验失败。有真实值一律用真实值。
     */
    fun randomUserHandle(): String {
        val bytes = ByteArray(USER_HANDLE_BYTES)
        secureRandom.nextBytes(bytes)
        return base64Url(bytes)
    }

    /** 容错解码：先试 URL-safe，再试标准 Base64（Bitwarden 库里两种都存在）。 */
    fun decodeBase64UrlOrStandard(text: String): ByteArray = runCatching {
        Base64.getUrlDecoder().decode(text)
    }.getOrElse { Base64.getDecoder().decode(text) }

    /**
     * 把库中存储的 [storedId]（Base64 文本形态）归一为 WebAuthn 响应用的 `rawId` / `id` 字符串。
     *
     * ⚠️ **这是「登录验签失败」的根因修复（2026-09-12）**，务必理解为什么不能写成
     * `base64Url(decode(storedId))`：
     *
     * 库里的 `credentialId` 是注册时由 [base64Url] 写下的 **b64url 文本**。而 WebAuthn 规范要求
     * 断言响应里的 `rawId` **逐字节等于** RP 在 `allowCredentials` 中持有的凭据 ID。
     * RP 的第一道校验就是对 `rawId` 做**字节比对**——它不认识被重新编码过的形态。
     *
     * 反例（旧实现，已证伪）：`base64Url(decode(storedId))`。
     * 它在「合法 b64url」上看似是恒等变换，但有两个致命分支：
     *  - 标准 Base64（含 `+` `/`）存储的 ID 会被改写成 b64url 形态（`-` `_`），字节虽同、
     *    文本不同，部分 RP 的字符串级比对直接失配；
     *  - 更糟的是**解码失败分支**：`decode` 抛异常后被 `?:` 兜底成 `text.toByteArray(UTF_8)`，
     *    把整串 Base64 文本当成 ID 字节发出去，RP 必然拒绝。
     *
     * 正确做法：**按存储形态归一**（对齐 Keyguard `PasskeyCredentialId.encode` /
     * Bastion `PasskeyCredentialIdCodec.toWebAuthnId`）：
     *  - **UUID 文本**（Bitwarden 同步来的 16 字节 credentialId，如 `xxxx-xxxx-…`）
     *    → 先转 16 字节再 [base64Url]（22 字符）。**UUID 文本恰好能通过 base64url 解码，
     *    是「误判为可解码」的经典陷阱**，必须优先识别；
     *  - 合法 Base64 文本 → 原样返回（注册侧写库用的就是 [base64Url]，两侧同源）；
     *  - 非法 Base64 的历史脏数据 → 退化为按 UTF-8 字节重新编码，保证「不崩、可诊断」。
     */
    fun rawIdFromStored(storedId: String): String {
        val trimmed = storedId.trim()
        if (trimmed.isEmpty()) return trimmed
        // ★ `b64.` 前缀（Bitwarden SDK 2026.10+ 形态）：前缀不是 ID 的一部分，必须剥掉。
        //   正文本身就是 base64url，按 #293「存储态原样发出」的原则**不再重编码**。
        if (trimmed.startsWith(CREDENTIAL_ID_B64_PREFIX, ignoreCase = true)) {
            return trimmed.substring(CREDENTIAL_ID_B64_PREFIX.length).trim()
                .ifEmpty { trimmed }
        }
        // ★ UUID 文本分支（2026-09-12 定位的「登录末步校验失败」根因）：
        //   Bitwarden / Keyguard 库里 16 字节 credentialId 存成 **UUID 文本**形态
        //   （如 `5698f18a-41e0-e865-0104-c989aee7dc18`）。UUID 文本的字符集 `0-9a-f-`
        //   **恰好全落在 base64url 字母表内**、长度 36 又是 4 的倍数 ⇒ 会被下面的
        //   「可 base64 解码」判别**误判**为 b64url 并原样发出（现场日志的
        //   `storedIsBase64=true` 即是此误判）。而 RP 期望的是 `base64url(UUID 的 16 字节)`
        //   （22 字符）—— 两者解码后分别是 27 字节与 16 字节，必然逐字节失配。
        //   对齐 Keyguard `PasskeyCredentialId.encode` / Bastion
        //   `PasskeyCredentialIdCodec.toWebAuthnId`：**先试 UUID，再 fallback base64**。
        return uuidTextToBase64Url(trimmed)
            ?: trimmed.takeIf { runCatching { decodeBase64UrlOrStandard(it) }.isSuccess }
            ?: base64Url(trimmed.toByteArray(Charsets.UTF_8))
    }

    /**
     * 存储态 credentialId → **原始字节**（唯一真源：断言 rawId、allow / exclude 三处共用）。
     *
     * 三种存储形态（对齐 Bitwarden `Fido2CredentialStoreImpl.toGuidBytesOrNull`，2026-11-18）：
     * 1. `b64.<base64url>` —— Bitwarden SDK 显式前缀；
     * 2. **UUID 文本** —— 旧 SDK / Keyguard 的 16 字节形态；
     * 3. 裸 Base64 文本 —— 本应用注册时写入的形态（URL-safe 或标准）。
     *
     * 都解不出返回 `null`，**不**退化成 UTF-8 字节：比较场景里「解不出」必须等于「不匹配」，
     * 否则脏数据会碰巧命中（那正是 [rawIdFromStored] 需要兜底、而匹配不能兜底的分界）。
     */
    fun credentialIdBytes(storedId: String): ByteArray? {
        val trimmed = storedId.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith(CREDENTIAL_ID_B64_PREFIX, ignoreCase = true)) {
            val body = trimmed.substring(CREDENTIAL_ID_B64_PREFIX.length).trim()
            if (body.isEmpty()) return null
            return runCatching { Base64.getUrlDecoder().decode(body) }.getOrNull()
        }
        uuidTextToBytes(trimmed)?.let { return it }
        return runCatching { decodeBase64UrlOrStandard(trimmed) }.getOrNull()
    }

    /**
     * 诊断用：判定库里 [storedId] 的存储形态（`blank` / `uuid` / `base64` / `text`）。
     *
     * 与 [rawIdFromStored] 的分支一一对应，供现场日志区分「形态不对」与「解码失败」——
     * 二者在真机上都表现为「登录最后一步报错」，但排查方向完全不同。
     */
    fun describeStoredIdForm(storedId: String): String {
        val trimmed = storedId.trim()
        return when {
            trimmed.isEmpty() -> "blank"
            trimmed.startsWith(CREDENTIAL_ID_B64_PREFIX, ignoreCase = true) -> "b64"
            isUuidText(trimmed) -> "uuid"
            runCatching { decodeBase64UrlOrStandard(trimmed) }.isSuccess -> "base64"
            else -> "text"
        }
    }

    /** UUID 文本 → 16 字节；非 UUID 文本返回 null。 */
    private fun uuidTextToBytes(text: String): ByteArray? = runCatching {
        val uuid = UUID.fromString(text)
        ByteBuffer.allocate(UUID_BYTE_SIZE)
            .putLong(uuid.mostSignificantBits)
            .putLong(uuid.leastSignificantBits)
            .array()
    }.getOrNull()

    /** UUID 文本 → `base64Url(16 字节)`（22 字符）；非 UUID 文本返回 null。 */
    private fun uuidTextToBase64Url(text: String): String? =
        uuidTextToBytes(text)?.let { base64Url(it) }

    private fun isUuidText(text: String): Boolean =
        runCatching { UUID.fromString(text) }.isSuccess

    /**
     * 解析 Bitwarden 存储的 [keyValue] 为 P-256 私钥。
     *
     * Bitwarden 在不同来源下 keyValue 形态不一：PEM(PKCS8) / 标准 Base64 的 PKCS8 DER /
     * 32 字节裸私钥标量。逐项尝试，全部失败返回 null（调用方据此给出「无法签名」提示，而非崩溃）。
     */
    fun parseEcPrivateKey(keyValue: String?, algorithm: EcAlgorithm = EcAlgorithm.ES256): PrivateKey? {
        if (keyValue.isNullOrBlank()) return null
        val trimmed = keyValue.trim()
        // 1) PEM（-----BEGIN PRIVATE KEY----- 或 EC PRIVATE KEY）
        if (trimmed.startsWith("-----BEGIN", ignoreCase = true)) {
            return when (val result = pemToDer(trimmed)) {
                is PemDerResult.Ok -> ecPrivateFromDer(result.der, algorithm)
                is PemDerResult.Fail -> null
            }
        }
        val raw = runCatching { decodeBase64UrlOrStandard(trimmed) }
            .getOrNull()?.nonEmptyOrNull() ?: return null
        // 2) 裸私钥标量：**必须先归一化长度**。BigInteger.toByteArray() 在高位为 1 时多一个
        //    前导 0x00（33 字节）、值较小时又会丢掉前导 0x00（<32 字节），两种形态在真实
        //    数据里都存在。若只认「恰好 32 字节」，同一份密钥会随机解析失败（此前
        //    WebAuthnTest 的随机键用例约半数概率失败，即此因）。
        normalizeScalar(raw, algorithm)?.let { return ecPrivateFromScalar(it, algorithm) }
        // 3) 疑似 PKCS8 DER（SEQUENCE 开头）
        if (raw.size > 2 && raw[0] == 0x30.toByte()) return ecPrivateFromDer(raw, algorithm)
        // 4) 既非标量也非 DER：放弃
        return null
    }

    /**
     * 把裸私钥标量归一到 P-256 的 32 字节。
     *
     * - 33 字节且首字节为 `0x00` → 去掉该前导零（BigInteger 正数补位形态）
     * - 不足 32 字节 → 左侧补 `0x00`
     * - 仍超过 32 字节（首字节非零）→ 不是合法 P-256 标量，返回 null 交给 DER 分支
     */
    private fun normalizeScalar(raw: ByteArray, algorithm: EcAlgorithm): ByteArray? {
        val size = algorithm.fieldBytes
        val stripped = if (raw.size > size && raw[0] == 0x00.toByte()) {
            raw.copyOfRange(1, raw.size)
        } else {
            raw
        }
        return when {
            stripped.isEmpty() -> null
            stripped.size > size -> null
            stripped.size == size -> stripped
            else -> ByteArray(size - stripped.size) + stripped
        }
    }

    /**
     * 现场诊断：某个 clientDataJSON 是否与系统给的哈希一致。
     *
     * `null` 表示非浏览器流程（没有外部哈希可比）。
     *
     * ⚠️ **浏览器流程下这个值通常为 false，且不影响功能**：系统给的哈希来自**浏览器**那份
     * JSON，而 provider 只能自建一份语义等价的 JSON（字段齐全，但字节不一定逐字节相同）。
     * 规范不要求两者逐字节相等 —— RP 校验的是 `C.challenge` / `C.type` / `C.origin`
     * 三项语义，签名则覆盖系统给的哈希。故本函数**只用于日志诊断**，
     * 不得据此"反选"JSON 变体（那是 2026-09-11 修掉的那条错路）。
     */
    fun clientDataJsonMatchesHash(json: ByteArray, expectedHash: ByteArray?): Boolean? =
        expectedHash?.let { sha256(json).contentEquals(it) }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    /**
     * PEM 头尾标记（BEGIN / END，大小写不敏感）。
     *
     * ⚠️ 2026-11-15 真机：KeePass 生态里存在**整份 PEM 压成一行**的写法
     * （`-----BEGIN PRIVATE KEY-----<base64>-----END PRIVATE KEY-----`）。
     * 按行 `filter { !it.startsWith("-----") }` 会把这唯一一行整行丢掉，而
     * `Base64.decode("")` 返回 0 字节且**不抛异常** ⇒ 静默 `Cannot parse passkey key`。
     * 故一律按标记剥离，不依赖换行；同一份私钥在电脑 KeePassXC 上可正常签名。
     */
    private val PEM_MARKER = Regex(
        """-----BEGIN[^-\r\n]*-----|-----END[^-\r\n]*-----""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * PEM → DER 的结果：**成功必带非空 DER，失败必带可区分原因**。
     *
     * 2026-11-15 的教训不是"没想到单行 PEM"，而是"想到了也看不见"：
     * `Base64.decode("")` 返回 0 字节且不抛异常，旧实现把它当成成功的空 DER
     * 一路传下去，直到签名时才报 `Cannot parse passkey key`，现场日志只剩
     * `pem-der(len=0, first=0xempty)`。⇒ 空结果必须在这里被判死并留下原因，
     * 不允许静默降级（与 2026-09-11 审计 §9 同源）。
     */
    private sealed interface PemDerResult {
        data class Ok(val der: ByteArray) : PemDerResult
        data class Fail(val reason: String) : PemDerResult
    }

    private fun pemToDer(pem: String): PemDerResult {
        val cleaned = PEM_MARKER.replace(pem, "").filter { !it.isWhitespace() }
        if (cleaned.isEmpty()) return PemDerResult.Fail("pem-empty-body")
        val der = runCatching { Base64.getDecoder().decode(cleaned) }.getOrNull()
            ?: return PemDerResult.Fail("pem-bad-base64")
        if (der.isEmpty()) return PemDerResult.Fail("pem-empty-der")
        return PemDerResult.Ok(der)
    }

    /** 空结果守卫：非空输入却解出 0 字节，一律按失败处理，绝不往下游传。 */
    private fun ByteArray.nonEmptyOrNull(): ByteArray? = takeIf { it.isNotEmpty() }

    /**
     * 输入形态指纹：**只含结构信息，绝不含密钥内容**。
     *
     * 回答"这份输入是怎么包装的"——行数、是否单行内联、换行类型。
     * 现场日志里 `shape=pem-inline,lines=1` 一眼就能指出"头体尾挤在一行"，
     * 不必等用户把两份 PEM 贴出来对比。串是 key=value 结构，
     * 可被脚本解析成事故输入语料（回归 fixture 的一等公民）。
     */
    fun describeKeyShape(keyValue: String): String {
        val lines = keyValue.lines()
        val shape = when {
            !keyValue.contains("-----BEGIN", ignoreCase = true) -> "bare"
            lines.size == 1 -> "pem-inline"
            else -> "pem-block"
        }
        val crlf = keyValue.contains("\r\n")
        return "shape=$shape,lines=${lines.size},crlf=$crlf"
    }

    private fun ecPrivateFromDer(der: ByteArray, algorithm: EcAlgorithm = EcAlgorithm.ES256): PrivateKey? {
        // 1) 标准 PKCS#8（带 namedCurve 参数）→ 交给 provider 直接解析
        runCatching { KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(der)) }
            .getOrNull()?.let { return it }
        // 2) 宽松回退：从 PKCS#8 或 SEC1(RFC 5915) 里抠出裸标量 s，用**显式 P-256 参数**重建。
        //    必要场景（真机实测「Cannot parse passkey key」的根因）：
        //      a) WebCrypto `exportKey("pkcs8")` 产出的 PKCS#8 可能**不带 namedCurve 参数**，
        //         SunEC 会抛 InvalidKeySpecException；
        //      b) Bitwarden/KeePass 侧也可能存 SEC1（`-----BEGIN EC PRIVATE KEY-----`），
        //         它不是 PKCS#8 结构，PKCS8EncodedKeySpec 必然失败。
        //    抠出标量后走 ECPrivateKeySpec + secp256r1，绕开一切 provider 宽容度差异。
        val scalar = extractEcScalar(der) ?: return null
        return ecPrivateFromScalar(scalar, algorithm)
    }

    /** DER 标签（只需这三种）。 */
    private const val DER_TAG_INTEGER = 0x02
    private const val DER_TAG_OCTET_STRING = 0x04
    private const val DER_TAG_SEQUENCE = 0x30

    /** DER 长格式长度的最大字节数（0x84 = 4 字节；再长不可能是 256 位密钥）。 */
    private const val LONG_FORM_MAX_BYTES = 4

    /** DER 长格式长度标志位（length 字节最高位为 1 表示后续 N 字节才是长度）。 */
    private const val DER_LONG_FORM_FLAG = 0x80

    /** 长格式长度里「字节数」部分的掩码（去掉标志位）。 */
    private const val DER_LONG_FORM_LENGTH_MASK = 0x7F

    /** 一个合法 TLV 至少 2 字节（tag + 短格式长度）。 */
    private const val DER_MIN_TLV_BYTES = 2

    /** 十六进制格式化参数。 */
    private const val HEX_RADIX = 16
    private const val HEX_PAD_WIDTH = 2
    private const val HEX_PAD_CHAR = '0'

    /** 一个 TLV 的视图：[start, end) 为内容区间，[next] 为下一个 TLV 的偏移。 */
    private data class DerElement(val tag: Int, val start: Int, val end: Int, val next: Int)

    /**
     * 从 PKCS#8 / SEC1 结构中提取 EC 私钥标量（OCTET STRING 内容）。
     *
     * 最小 DER 解析，不依赖任何 provider：
     * - SEC1 `ECPrivateKey ::= SEQUENCE { version INTEGER, privateKey OCTET STRING, ... }`
     * - PKCS#8 `PrivateKeyInfo ::= SEQUENCE { version INTEGER, AlgorithmIdentifier SEQUENCE,
     *   privateKey OCTET STRING(内含 SEC1) , ... }`（递归一层）
     */
    private fun extractEcScalar(der: ByteArray, offset: Int = 0): ByteArray? {
        val root = derRead(der, offset) ?: return null
        if (root.tag != DER_TAG_SEQUENCE) return null
        val version = derRead(der, root.start) ?: return null
        if (version.tag != DER_TAG_INTEGER) return null
        val second = derRead(der, version.next) ?: return null
        return when (second.tag) {
            // SEC1：版本之后紧跟私钥 OCTET STRING
            DER_TAG_OCTET_STRING -> der.copyOfRange(second.start, second.end)
            // PKCS#8：AlgorithmIdentifier 之后是包着 SEC1 的 OCTET STRING → 递归
            DER_TAG_SEQUENCE -> {
                val inner = derRead(der, second.next) ?: return null
                if (inner.tag != DER_TAG_OCTET_STRING) return null
                extractEcScalar(der, inner.start)
            }
            else -> null
        }
    }

    /** 读取 [offset] 处的 TLV；越界或非法长度返回 null。 */
    private fun derRead(der: ByteArray, offset: Int): DerElement? {
        if (offset < 0 || offset + DER_MIN_TLV_BYTES > der.size) return null
        val tag = der[offset].toInt() and BYTE_MASK
        var pos = offset + 1
        var length = der[pos].toInt() and BYTE_MASK
        pos++
        if (length and DER_LONG_FORM_FLAG != 0) {
            val lengthBytes = length and DER_LONG_FORM_LENGTH_MASK
            if (lengthBytes == 0 || lengthBytes > LONG_FORM_MAX_BYTES || pos + lengthBytes > der.size) {
                return null
            }
            length = 0
            repeat(lengthBytes) {
                length = (length shl BYTE_BITS) or (der[pos].toInt() and BYTE_MASK)
                pos++
            }
        }
        if (length < 0 || pos + length > der.size) return null
        return DerElement(tag, pos, pos + length, pos + length)
    }

    /**
     * 现场诊断串（长度 / 首字节 / **输入形态**），供 logcat 定位。
     * ⚠️ 绝不返回密钥内容本身；失败码与 [pemToDer] 共用同一真值源，
     * 不会再出现"解析说成功、诊断说 0 字节"的错位。
     */
    fun describeEcPrivateKeyFailure(keyValue: String?): String {
        if (keyValue.isNullOrBlank()) return "blank"
        val trimmed = keyValue.trim()
        val shape = describeKeyShape(trimmed)
        if (trimmed.startsWith("-----BEGIN", ignoreCase = true)) {
            return when (val result = pemToDer(trimmed)) {
                is PemDerResult.Ok ->
                    "pem-der(len=${result.der.size}, first=0x${firstHex(result.der)}, $shape)"
                is PemDerResult.Fail -> "${result.reason}($shape)"
            }
        }
        val raw = runCatching { decodeBase64UrlOrStandard(trimmed) }
            .getOrNull()?.nonEmptyOrNull() ?: return "base64-failed"
        return "der(len=${raw.size}, first=0x${firstHex(raw)}, $shape)"
    }

    private fun firstHex(bytes: ByteArray): String =
        bytes.firstOrNull()
            ?.let { (it.toInt() and BYTE_MASK).toString(HEX_RADIX).padStart(HEX_PAD_WIDTH, HEX_PAD_CHAR) }
            ?: "empty"

    private fun ecPrivateFromScalar(scalar: ByteArray, algorithm: EcAlgorithm = EcAlgorithm.ES256): PrivateKey? =
        runCatching {
            val params = ecParameterSpec(algorithm)
            val keySpec = ECPrivateKeySpec(BigInteger(1, scalar), params)
            KeyFactory.getInstance("EC").generatePrivate(keySpec)
        }.getOrNull()

    private fun ecParameterSpec(algorithm: EcAlgorithm = EcAlgorithm.ES256): ECParameterSpec =
        KeyPairGenerator.getInstance("EC").also { it.initialize(ECGenParameterSpec(algorithm.curveName)) }
            .genKeyPair().private.let { (it as ECPrivateKey).params }

    /**
     * 生成一对 P-256 密钥（软件密钥，与 Bitwarden「密钥材料存于库而非 Android Keystore」一致）。
     * 返回：凭证 ID（随机）、私钥 PKCS8 字节、公钥原始 (x,y) 各 32 字节。
     */
    fun generateKeyPair(
        credentialIdLength: Int = 32,
        algorithm: EcAlgorithm = EcAlgorithm.ES256,
    ): GeneratedKey {
        val kpg = KeyPairGenerator.getInstance("EC")
            .apply { initialize(ECGenParameterSpec(algorithm.curveName)) }
        val kp: KeyPair = kpg.genKeyPair()
        val priv = kp.private as ECPrivateKey
        val pub = kp.public as ECPublicKey
        val id = ByteArray(credentialIdLength).also { secureRandom.nextBytes(it) }
        val pkcs8 = priv.encoded // PKCS8 DER
        val w = pub.w
        return GeneratedKey(
            credentialId = id,
            privateKeyPkcs8 = pkcs8,
            publicX = fieldToBytes(w.affineX, algorithm.fieldBytes),
            publicY = fieldToBytes(w.affineY, algorithm.fieldBytes),
            // DER SubjectPublicKeyInfo —— create 响应的 `publicKey` 字段要的就是它。
            publicKeySpki = pub.encoded,
        )
    }

    /** 把有限域元素补成 [fieldBytes] 字节大端（P-256 32 / P-384 48 / P-521 66）。 */
    private fun fieldToBytes(value: BigInteger, fieldBytes: Int = P256_FIELD_BYTES): ByteArray {
        val out = ByteArray(fieldBytes)
        val be = value.toByteArray()
        // BigInteger.toByteArray 可能带符号位前导 0 或长度不足 fieldBytes，归一为 field chassisBytes 大端
        val srcStart = if (be.size > 1 && be[0] == 0.toByte()) 1 else 0
        val srcLen = be.size - srcStart
        System.arraycopy(be, srcStart, out, fieldBytes - srcLen, srcLen)
        return out
    }

    /**
     * 构造 `clientDataJSON`（**注册与断言两条流程都必须调用**）。
     *
     * ## 为什么必须始终自建真实 JSON，而不能回传占位符（2026-09-12 二次修正）
     *
     * 依 **W3C WebAuthn Level 2** 规范，RP 在两条流程里都会解析 `clientDataJSON` **明文**
     * 并逐项校验（§7.1 Registering a New Credential / §7.2 Verifying an Authentication Assertion）：
     *
     * > Let JSONtext be the result of running UTF-8 decode on the value of response.clientDataJSON.
     * > Let C ... be the result of running an implementation-specific JSON parser on JSONtext.
     * > - Verify that the value of `C.type` is the string `webauthn.create`（断言为 `webauthn.get`）.
     * > - Verify that the value of `C.challenge` equals **the base64url encoding of options.challenge**.
     * > - Verify that the value of `C.origin` matches the Relying Party's origin.
     *
     * 而 §5.8.1.1 `CollectedClientData` 对字段的定义同样是明文：
     * `type` = `"webauthn.create"`、`challenge` = **the base64url encoding of options.challenge**、
     * `origin` = the serialization of callerOrigin、`crossOrigin` = the inverse of sameOriginWithAncestors。
     *
     * ⇒ **回传空字节 / 占位符必然让 `C.challenge` 校验失败**（JSON 解析都过不了），
     *   站点会报 "Security key authentication failed" 之类错误。
     *
     * ## 与 Android 官方文档的关系（旧注释的误读已订正）
     *
     * 官方文档（`developer.android.com/identity/sign-in/credential-provider`）确有一句：
     * > **If you retrieve an origin**, use the `clientDataHash` ... instead of assembling and hashing
     * > clientDataJSON during the signature request. To avoid JSON parsing issues, set a placeholder
     * > value for clientDataJSON in the attestation and assertion response.
     *
     * 但该句有**前置条件**：`If you retrieve an origin` —— 特指通过
     * `CallingAppInfo.getOrigin(privilegedAllowlist)` + 特权应用名单拿到 origin 的场景
     * （Google Password Manager 走那条路，并由系统侧完成 challenge 校验）。
     * Vaultix 的 [io.vaultix.vaultix.passkey.CallingAppOrigin] 明确采用「自证式读取」、
     * **不走特权名单**，故不适用占位符。**且规范层面 RP 仍要读明文做 `C.challenge` 校验** ——
     * 两者冲突时以规范为准。参照 Bastion `PasskeyCreateActivity`：
     * > 无论调用方是否提供 clientDataHash，始终回传真实 clientDataJSON，
     * > 避免部分调用方因 placeholder 拒绝注册响应。
     *
     * ## 签名用哪个哈希（浏览器流程的关键约束）
     *
     * - **浏览器流程**（系统给了 `clientDataHash`）：签名**必须**覆盖
     *   `authData ‖ clientDataHash`（浏览器那份真实 JSON 的 SHA-256），见 [signAssertionHash]；
     *   但**回传**的 `clientDataJSON` 仍要是自建的真实 JSON —— 回传字段供 RP 读明文校验，
     *   签名哈希保证与浏览器一致，二者互不冲突。
     * - **原生流程**：签名覆盖 `authData ‖ sha256(自建 JSON)`，见 [signAssertion]。
     *
     * @param includeCrossOrigin 是否写入 `crossOrigin`（规范字段，RP 会读）。
     * @param androidPackageName 原生 App 流程可带（Google GMS 既定做法）；
     *   **浏览器流程必须传 null** —— 浏览器那份 JSON 里没有该字段，塞进去会让
     *   RP 对回传 JSON 重算哈希时与浏览器签名值不符（Bastion 实测：Microsoft 登录失败）。
     */
    fun buildClientDataJson(
        type: String,
        challenge: ByteArray,
        origin: String,
        includeCrossOrigin: Boolean = true,
        androidPackageName: String? = null,
    ): ByteArray {
        val challengeB64 = base64Url(challenge)
        val json = buildString {
            append("{\"type\":")
            append(quote(type))
            append(",\"challenge\":")
            append(quote(challengeB64))
            append(",\"origin\":")
            append(quote(origin))
            if (!androidPackageName.isNullOrBlank()) {
                append(",\"androidPackageName\":")
                append(quote(androidPackageName))
            }
            if (includeCrossOrigin) append(",\"crossOrigin\":false")
            append("}")
        }
        return json.toByteArray(Charsets.UTF_8)
    }

    /**
     * 构造**注册**（`webauthn.create`）用的 clientDataJSON。
     * 语义与字段顺序对齐 Bastion `PasskeyCreateActivity.buildCreateClientDataJsonBytes`。
     */
    fun buildCreateClientDataJson(
        challenge: ByteArray,
        origin: String,
        androidPackageName: String? = null,
    ): ByteArray = buildClientDataJson(
        type = "webauthn.create",
        challenge = challenge,
        origin = origin,
        includeCrossOrigin = true,
        androidPackageName = androidPackageName,
    )

    /**
     * 构造**断言**（`webauthn.get`）用的 clientDataJSON。
     * 语义与字段顺序对齐 Bastion `PasskeyAuthActivity`。
     */
    fun buildGetClientDataJson(
        challenge: ByteArray,
        origin: String,
        includeCrossOrigin: Boolean = true,
        androidPackageName: String? = null,
    ): ByteArray = buildClientDataJson(
        type = "webauthn.get",
        challenge = challenge,
        origin = origin,
        includeCrossOrigin = includeCrossOrigin,
        androidPackageName = androidPackageName,
    )

    /**
     * 构造 authenticatorData。
     *
     * **BE / BS 置位**（对齐 Bastion / Bitwarden / 1Password / iCloud Keychain）：
     *
     * `BE`（Backup Eligibility, 0x08）声明「本凭证是否**可**被备份」；
     * `BS`（Backup State, 0x10）声明「本凭证**当前**是否处于备份状态」。
     * Vaultix 的通行密钥私钥存于库中并随 Bitwarden 服务端同步，语义上属于
     * 「可同步通行密钥」，两者都应置位。二者在凭证生命周期内**保持一致**：
     * BE 终身不变，BS 可变（本实现恒真）。
     *
     * ⚠️ **注意因果边界（2026-09-11 修正）**：BE/BS 是**注册期存档字段**，
     * 服务端在断言（登录）阶段**不做** BE/BS 校验——RPs 的 login 校验清单里
     * 只有 `rpIdHash` / `UP` / （按策略的）`UV` / 签名 / `signCount > stored`。
     * 因此**不能**把「登录时验签失败」归因于 BE/BS 缺失。本处置位的原因是
     * **语义正确**（Vaultix 的凭证确实可备份），不是为了修某个登录 bug。
     *
     * 与登录成败真正相关的是 [counter]：RP 对计数器做 `new > stored` 的**严格大于**
     * 校验，详见 [io.vaultix.vaultix.passkey.PasskeyGetActivity] 的调用点注释。
     *
     * @param withAttested 创建流程（AT 标志）为 true，需追加 aagid + credentialId + COSE 公钥。
     */
    fun buildAuthenticatorData(
        rpId: String,
        userPresent: Boolean,
        userVerified: Boolean,
        counter: Int,
        withAttested: Boolean,
        credentialId: ByteArray? = null,
        cosePublicKey: ByteArray? = null,
    ): ByteArray {
        val rpIdHash = MessageDigest.getInstance("SHA-256").digest(rpId.toByteArray(Charsets.UTF_8))
        var flags = 0
        if (userPresent) flags = flags or FLAG_USER_PRESENT
        if (userVerified) flags = flags or FLAG_USER_VERIFIED
        // BE/BS 置位：私钥随库同步，属「可备份凭证」（语义正确性，非登录 bug 的修复）。
        // BE 终身不变、BS 可变；本实现两者恒置位。
        flags = flags or FLAG_BACKUP_ELIGIBLE
        flags = flags or FLAG_BACKUP_STATE
        if (withAttested) flags = flags or FLAG_ATTESTED
        val counterBytes = ByteArray(4) { i -> ((counter ushr (24 - 8 * i)) and BYTE_MASK).toByte() }
        val out = ByteArrayOutputStream()
        out.write(rpIdHash)
        out.write(flags)
        out.write(counterBytes)
        if (withAttested) {
            requireNotNull(credentialId) { "credentialId required when withAttested" }
            requireNotNull(cosePublicKey) { "cosePublicKey required when withAttested" }
            out.write(ByteArray(AAGUID_BYTES)) // aagid：自建提供方无 AAGUID，全 0
            out.write(
                byteArrayOf(
                    (credentialId.size ushr BYTE_BITS).toByte(),
                    (credentialId.size and BYTE_MASK).toByte(),
                ),
            )
            out.write(credentialId)
            out.write(cosePublicKey)
        }
        return out.toByteArray()
    }

    /** COSE_Key（EC2 / [algorithm]）编码；实现收在同包 [WebAuthnEc]（避免对象函数数超 detekt 40）。 */
    fun encodeCose(
        publicX: ByteArray,
        publicY: ByteArray,
        algorithm: EcAlgorithm = EcAlgorithm.ES256,
    ): ByteArray = WebAuthnEc.encodeCose(publicX, publicY, algorithm)

    /**
     * CBOR 负整数（major type 1）编码。
     *
     * CBOR 规范：负整数 `-n` 的 argument = `n - 1 = -1 - value`（value 是负数）。
     * - ES256 alg -7 → argument 6 → `0x26`（与旧硬编码字节一致）
     * - ES384 alg -35 → argument 34 → 1 字节 argument 头 `0x38 0x22`
     * - ES512 alg -36 → argument 35 → `0x38 0x23`
     */
    private fun writeCborNegativeInt(buf: ByteArrayOutputStream, value: Int) {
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
     * CBOR：`attestationObject = {"fmt":"none","attStmt":{},"authData":<bytes>}`。
     *
     * ## ⚠️ 键名是 `attStmt`，**不是** `attestationStatement`（2026-09-20 P0 修正）
     *
     * W3C WebAuthn L2 §6.5.4 / CTAP2 canonical CBOR 把 attestationObject 固定为
     * `fmt` / **`attStmt`** / `authData` 三个键；MDN `AuthenticatorAttestationResponse.attestationObject`
     * 与 FIDO Alliance CTAP 规范同为 `attStmt`。且 **`fmt = "none"` 时 `attStmt` 键仍必须存在
     * 为一个空 map**（mozilla/authenticator-rs #183 明确强调；CTAP2 里 `attStmt` 才是"Optional"，
     * 但为了与 WebAuthn 侧的解析口径一致，`none` 也照常给空 map）。
     *
     * 写错键名（曾用 `attestationStatement`）的后果：**RP 用 CBOR 解出 attestationObject 后
     * 取不到 `attStmt`**，严格实现（GitHub 等）直接判注册无效 —— 症状正是"App 里能保存、
     * 网页端却校验不出这条通行密钥"。对照 Bastion `PasskeyCreateActivity.createAttestationObject`
     * （同样用 `attStmt`，其注释甚至贴出了该键的 CBOR hex `61747453746D74`）。
     *
     * ⚠️ 键顺序保持 `fmt` → `attStmt` → `authData`（与上游一致，便于逐字节比对；
     *    CBOR map 顺序本无规范意义）。三个键/值的字节数 3/4/7/8 均 < 24，故 [writeText]
     *    的短文本头足够。
     */
    fun buildNoneAttestationObject(authData: ByteArray): ByteArray {
        val buf = ByteArrayOutputStream()
        buf.write(CBOR_MAP_3) // map(3)
        writeText(buf, "fmt"); writeText(buf, "none")
        writeText(buf, "attStmt"); buf.write(CBOR_EMPTY_MAP) // map(0)
        writeText(buf, "authData"); writeByteString(buf, authData)
        return buf.toByteArray()
    }

    /**
     * 对 `authData ‖ SHA256(clientDataJSON)` 做 P-256 ECDSA 签名（DER 编码，WebAuthn 期望形态）。
     * 用于原生 App 流程（系统未提供 clientDataHash，由本模块自行对 clientDataJSON 取哈希）。
     */
    fun signAssertion(
        authData: ByteArray,
        clientDataJson: ByteArray,
        privateKey: PrivateKey,
        algorithm: EcAlgorithm = EcAlgorithm.ES256,
    ): ByteArray {
        val message = authData + MessageDigest.getInstance(WebAuthnEc.hashAlgorithmOf(algorithm)).digest(clientDataJson)
        return WebAuthnEc.sign(message, privateKey, algorithm)
    }

    /**
     * 对 `authData ‖ clientDataHash` 直接做 P-256 ECDSA 签名。
     *
     * 用于浏览器（Chromium）流程：系统已把浏览器算好的 `clientDataHash` 交给我们，
     * 此时**不能再**自己对 clientDataJSON 取哈希（会与浏览器的对不上 → RP 报密钥登录失败）。
     * 直接拿系统给的 hash 拼接签名即可。
     */
    fun signAssertionHash(
        authData: ByteArray,
        clientDataHash: ByteArray,
        privateKey: PrivateKey,
        algorithm: EcAlgorithm = EcAlgorithm.ES256,
    ): ByteArray {
        val message = authData + clientDataHash
        return WebAuthnEc.sign(message, privateKey, algorithm)
    }

    /**
     * 组装 get 响应 JSON（PublicKeyCredential 的 `response` 形态）。
     *
     * 字段集对齐 Bitwarden / Keyguard / Bastion 三家：
     * - `authenticatorAttachment`：本 provider 是平台内置（软件密钥 + 系统生物识别），取 `platform`；
     * - `clientExtensionResults`：**必须存在**（哪怕空对象），部分 RP 的解析器直接读该键。
     *
     * ⚠️ **调用方须知：优先用 [buildGetResponseJsonFromStoredId]。** 本函数接收**原始字节**，
     * 仅在调用方确实持有 ID 的原始字节（而非库里的 Base64 文本）时才适用；把「存储态 Base64
     * 文本先解码再传进来」会在标准 Base64 场景下改变文本形态，导致与 RP 的 `rawId` 比对失配
     * （2026-09-12 真机证伪的那条路，详见 [rawIdFromStored]）。
     *
     * @param credentialId 凭据 ID 的**原始字节**（不是 Base64 文本）。
     */
    fun buildGetResponseJson(
        credentialId: ByteArray,
        clientDataJson: ByteArray,
        authData: ByteArray,
        signature: ByteArray,
        userHandle: ByteArray?,
    ): String {
        val id = base64Url(credentialId)
        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"id\":").append(quote(id))
        sb.append(",\"rawId\":").append(quote(id))
        sb.append(",\"type\":\"public-key\"")
        sb.append(",\"authenticatorAttachment\":\"platform\"")
        sb.append(",\"response\":{")
        sb.append("\"clientDataJSON\":").append(quote(base64Url(clientDataJson)))
        sb.append(",\"authenticatorData\":").append(quote(base64Url(authData)))
        sb.append(",\"signature\":").append(quote(base64Url(signature)))
        if (userHandle != null) {
            sb.append(",\"userHandle\":").append(quote(base64Url(userHandle)))
        }
        sb.append("}")
        sb.append(",\"clientExtensionResults\":{}")
        sb.append("}")
        return sb.toString()
    }

    /**
     * 组装 get 响应 JSON（**以存储态 credentialId / userHandle 文本为准**，见 [rawIdFromStored]）。
     *
     * 为什么单独存在：`rawId` 必须是 RP 持有的那个 ID 的**原样文本**，而非「解密后再编码」。
     * 旧的字节重编码路径已在真机上被证伪（原始 ID 逐字节不符 → 登录时报校验错误）。
     *
     * @param userHandleText 库里存的原样 Base64 文本（**不要**先解码再传），null 表示省略该字段。
     */
    fun buildGetResponseJsonFromStoredId(
        storedCredentialId: String,
        clientDataJson: ByteArray,
        authData: ByteArray,
        signature: ByteArray,
        userHandleText: String?,
    ): String {
        val id = rawIdFromStored(storedCredentialId)
        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"id\":").append(quote(id))
        sb.append(",\"rawId\":").append(quote(id))
        sb.append(",\"type\":\"public-key\"")
        sb.append(",\"authenticatorAttachment\":\"platform\"")
        sb.append(",\"response\":{")
        sb.append("\"clientDataJSON\":").append(quote(base64Url(clientDataJson)))
        sb.append(",\"authenticatorData\":").append(quote(base64Url(authData)))
        sb.append(",\"signature\":").append(quote(base64Url(signature)))
        if (userHandleText != null) {
            sb.append(",\"userHandle\":").append(quote(userHandleText))
        }
        sb.append("}")
        sb.append(",\"clientExtensionResults\":{}")
        sb.append("}")
        return sb.toString()
    }

    /**
     * 组装 create 响应 JSON（PublicKeyCredential 的 `response` 形态）。
     *
     * ## ⚠️ 2026-09-21 真机根因修复：`response` 里少字段会让**浏览器直接拒收**
     *
     * 现场（Edge / Chromium + console.cloud.tencent.com 注册通行密钥）：
     * ```
     * CredentialManager: Final credential received from: …VaultixCredentialProviderService   ← 我们这边全对
     * E chromium: [ERROR:…/fido2credentialrequest_native_android.cc:59]
     *     MojoClassFromJSON failed to convert JSON: field missing or invalid: publicKeyAlgorithm
     * E cr_ChromiumWebauthn: [CredManHelper] Failed to convert response from CredMan to Mojo object
     * ```
     * ⇒ **不是"我们失败了"，是"我们回的 JSON 不完整"**。此前 `response` 只有
     * `clientDataJSON` + `attestationObject` 两项，而 Chromium 解析
     * `AuthenticatorAttestationResponse` 时**必读 `publicKeyAlgorithm`**。
     *
     * 字段集现对齐 Bastion（`reference/bastion/.../passkey/PasskeyCreateActivity.kt`
     * 的响应构造，一份跑通过的生产实现）：
     * - `publicKeyAlgorithm`：COSE 算法标识（**int**，ES256 = -7）—— Chromium **必需**；
     * - `publicKey`：公钥的 **DER SubjectPublicKeyInfo** 再 base64url（[GeneratedKey.publicKeySpki]）；
     * - `authenticatorData`：base64url（与 attestationObject 内那份同源）；
     * - `transports`：`["internal","hybrid"]` —— 平台内置 + 手机作为混合认证器，
     *   与 Bitwarden / Bastion 同口径（RP 会把这份清单存为该凭据的可用传输方式）。
     *
     * ⚠️ 新增的四个参数**刻意不给默认值**：少了任何一个，浏览器都会拒收，
     * 而那种失败发生在**调用方看不见的另一侧**（Chromium），极难回溯。
     * 让编译器强迫每个调用点显式提供，是防这一类"静默不完整"的唯一可靠手段。
     */
    fun buildCreateResponseJson(
        credentialId: ByteArray,
        clientDataJson: ByteArray,
        attestationObject: ByteArray,
        authenticatorData: ByteArray,
        publicKeySpki: ByteArray,
        algorithm: Int,
    ): String {
        val id = base64Url(credentialId)
        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"id\":").append(quote(id))
        sb.append(",\"rawId\":").append(quote(id))
        sb.append(",\"type\":\"public-key\"")
        sb.append(",\"authenticatorAttachment\":\"platform\"")
        sb.append(",\"response\":{")
        sb.append("\"clientDataJSON\":").append(quote(base64Url(clientDataJson)))
        sb.append(",\"attestationObject\":").append(quote(base64Url(attestationObject)))
        // ⚠️ 以下四项缺一不可，见上方 KDoc 的真机现场。
        sb.append(",\"authenticatorData\":").append(quote(base64Url(authenticatorData)))
        sb.append(",\"publicKeyAlgorithm\":").append(algorithm)
        sb.append(",\"publicKey\":").append(quote(base64Url(publicKeySpki)))
        sb.append(",\"transports\":[\"internal\",\"hybrid\"]")
        sb.append("}")
        sb.append(",\"clientExtensionResults\":{}")
        sb.append("}")
        return sb.toString()
    }

    // ---- CBOR 基础写入 ----

    private fun writeText(buf: ByteArrayOutputStream, s: String) {
        val bytes = s.toByteArray(Charsets.UTF_8)
        // ⚠️ 本实现只写"短文本头"（major type 3 + 长度 nibble），仅对 < 24 字节的文本正确。
        // 长度 ≥ 24 需要额外的一/二字节长度头，此处**没有**实现 —— 若静默放行会写出
        // **坏 CBOR**（如 24 字节会写成 `0x78` 后直接跟内容，缺长度字节），且这种坏字节
        // 到 RP 侧才暴露、极难定位。故用 require 让它在写入点**当场崩**。
        // 当前所有调用点（buildNoneAttestationObject 的键与值、encodeCoseP256 的键）均 < 24。
        require(bytes.size < CBOR_SHORT_MAX) {
            "writeText 只支持 < $CBOR_SHORT_MAX 字节的文本，收到 ${bytes.size}: $s"
        }
        buf.write(CBOR_TEXT_HEAD or bytes.size)
        buf.write(bytes)
    }

    private fun writeByteString(buf: ByteArrayOutputStream, bytes: ByteArray) {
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

    private fun quote(s: String): String = "\"${s.replace("\\", "\\\\").replace("\"", "\\\"")}\""

    /** 生成密钥的产物（均为原始字节，调用方负责落库编码）。 */
    data class GeneratedKey(
        val credentialId: ByteArray,
        val privateKeyPkcs8: ByteArray,
        val publicX: ByteArray,
        val publicY: ByteArray,
        /**
         * 公钥的 **DER SubjectPublicKeyInfo**（= `PublicKey.encoded`）。
         *
         * 用途单一但不可省：Credential Manager 的 create 响应里 `response.publicKey` 必须是
         * 这一形态（WebAuthn 的 `AuthenticatorAttestationResponse.getPublicKey()` 就定义为
         * DER SPKI）。2026-09-21 之前该响应根本没有 `publicKey` 字段，浏览器解析即失败。
         */
        val publicKeySpki: ByteArray,
    ) {
        override fun equals(other: Any?): Boolean =
            other is GeneratedKey && credentialId.contentEquals(other.credentialId) &&
                privateKeyPkcs8.contentEquals(other.privateKeyPkcs8) &&
                publicX.contentEquals(other.publicX) && publicY.contentEquals(other.publicY) &&
                publicKeySpki.contentEquals(other.publicKeySpki)

        override fun hashCode(): Int =
            credentialId.contentHashCode() xor privateKeyPkcs8.contentHashCode() xor
                publicX.contentHashCode() xor publicY.contentHashCode() xor
                publicKeySpki.contentHashCode()
    }
}
