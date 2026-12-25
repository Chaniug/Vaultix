/*
 * Vaultix — core:common 单测
 * Copyright (C) 2026 Vaultix contributors
 *
 * 2026-12-25 扩曲线（对齐 KeePassDX 4.6.3 #2850）：ES384 / ES512 的密钥生成、COSE 编码、
 * 签名验签与私钥解析。纯 JVM（SunEC 支持 secp384r1/secp521r1），无需 Android。
 */
package io.vaultix.common

import com.google.common.truth.Truth.assertThat
import io.vaultix.common.WebAuthn.EcAlgorithm
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import org.junit.Test

class WebAuthnEcCurveTest {

    private fun paramsOf(curve: String): ECParameterSpec {
        val kpg = java.security.KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec(curve))
        return (kpg.genKeyPair().private as java.security.interfaces.ECPrivateKey).params
    }

    private fun toBigInt(bytes: ByteArray): BigInteger = BigInteger(1, bytes)

    private fun hashOf(alg: EcAlgorithm): String = when (alg) {
        EcAlgorithm.ES256 -> "SHA-256"
        EcAlgorithm.ES384 -> "SHA-384"
        EcAlgorithm.ES512 -> "SHA-512"
    }

    @Test
    fun `ES384与ES512生成密钥可按对应曲线验签`() {
        for (alg in listOf(EcAlgorithm.ES384, EcAlgorithm.ES512)) {
            val key = WebAuthn.generateKeyPair(algorithm = alg)
            assertThat(key.publicX.size).isEqualTo(alg.fieldBytes)
            assertThat(key.publicY.size).isEqualTo(alg.fieldBytes)
            val challenge = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val clientData = WebAuthn.buildClientDataJson("webauthn.get", challenge, "https://example.com")
            val authData = WebAuthn.buildAuthenticatorData(
                rpId = "example.com", userPresent = true, userVerified = true,
                counter = 0, withAttested = false,
            )
            val priv = WebAuthn.parseEcPrivateKey(WebAuthn.base64Url(key.privateKeyPkcs8), alg)
            assertThat(priv).isNotNull()
            val sig = WebAuthn.signAssertion(authData, clientData, priv!!, alg)

            val pub = KeyFactory.getInstance("EC").generatePublic(
                ECPublicKeySpec(ECPoint(toBigInt(key.publicX), toBigInt(key.publicY)), paramsOf(alg.curveName)),
            )
            val message = authData + MessageDigest.getInstance(hashOf(alg)).digest(clientData)
            val ok = Signature.getInstance(alg.signAlgorithm).also {
                it.initVerify(pub); it.update(message)
            }.verify(sig)
            assertThat(ok).isTrue()
        }
    }

    @Test
    fun `EcAlgorithm常量与COSE负整数编码正确`() {
        assertThat(EcAlgorithm.ES256.coseAlg).isEqualTo(-7)
        assertThat(EcAlgorithm.ES384.coseAlg).isEqualTo(-35)
        assertThat(EcAlgorithm.ES512.coseAlg).isEqualTo(-36)
        assertThat(EcAlgorithm.ES384.coseCrv).isEqualTo(2)
        assertThat(EcAlgorithm.ES512.coseCrv).isEqualTo(3)
        assertThat(EcAlgorithm.ES256.fieldBytes).isEqualTo(32)
        assertThat(EcAlgorithm.ES384.fieldBytes).isEqualTo(48)
        assertThat(EcAlgorithm.ES512.fieldBytes).isEqualTo(66)
        assertThat(WebAuthn.COSE_ALG_ES256).isEqualTo(-7)
        assertThat(WebAuthn.COSE_ALG_ES384).isEqualTo(-35)
        assertThat(WebAuthn.COSE_ALG_ES512).isEqualTo(-36)

        // ES256 的 COSE 必须与旧硬编码逐字节一致（alg 0x26、crv 0x01）
        val k = WebAuthn.generateKeyPair(algorithm = EcAlgorithm.ES256)
        val old = WebAuthn.encodeCose(k.publicX, k.publicY)
        val now = WebAuthn.encodeCose(k.publicX, k.publicY, EcAlgorithm.ES256)
        assertThat(now).isEqualTo(old)

        // ES384：alg -35 → 0x38 0x22；crv 2
        val k384 = WebAuthn.generateKeyPair(algorithm = EcAlgorithm.ES384)
        val cose384 = WebAuthn.encodeCose(k384.publicX, k384.publicY, EcAlgorithm.ES384)
        val head = cose384.take(16).map { it.toInt() and 0xFF }
        assertThat(head).contains(0x38)
        assertThat(head).contains(0x22)
        // ES512：alg -36 → 0x38 0x23；crv 3
        val k512 = WebAuthn.generateKeyPair(algorithm = EcAlgorithm.ES512)
        val cose512 = WebAuthn.encodeCose(k512.publicX, k512.publicY, EcAlgorithm.ES512)
        val head512 = cose512.take(16).map { it.toInt() and 0xFF }
        assertThat(head512).contains(0x38)
        assertThat(head512).contains(0x23)
    }

    @Test
    fun `存储形态私钥与浏览器哈希签名对ES384也能验签`() {
        val alg = EcAlgorithm.ES384
        val key = WebAuthn.generateKeyPair(algorithm = alg)
        val stored = WebAuthn.base64Url(key.privateKeyPkcs8)
        val parsed = WebAuthn.parseEcPrivateKey(stored, alg)
        assertThat(parsed).isNotNull()
        val authData = WebAuthn.buildAuthenticatorData(
            rpId = "example.com", userPresent = true, userVerified = true,
            counter = 0, withAttested = false,
        )
        val hash = ByteArray(32) { it.toByte() }
        val sig = WebAuthn.signAssertionHash(authData, hash, parsed!!, alg)
        val pub = KeyFactory.getInstance("EC").generatePublic(
            ECPublicKeySpec(
                ECPoint(toBigInt(key.publicX), toBigInt(key.publicY)),
                paramsOf(alg.curveName),
            ),
        )
        val ok = Signature.getInstance(alg.signAlgorithm).also {
            it.initVerify(pub); it.update(authData + hash)
        }.verify(sig)
        assertThat(ok).isTrue()
    }

    @Test
    fun `私钥曲线推断：ES256默认，ES384和ES512可识别`() {
        val es256 = WebAuthnEc.inferAlgorithm(WebAuthn.base64Url(WebAuthn.generateKeyPair().privateKeyPkcs8))
        val es384 = WebAuthnEc.inferAlgorithm(
            WebAuthn.base64Url(WebAuthn.generateKeyPair(algorithm = EcAlgorithm.ES384).privateKeyPkcs8),
        )
        val es512 = WebAuthnEc.inferAlgorithm(
            WebAuthn.base64Url(WebAuthn.generateKeyPair(algorithm = EcAlgorithm.ES512).privateKeyPkcs8),
        )
        assertThat(es256).isEqualTo(EcAlgorithm.ES256)
        assertThat(es384).isEqualTo(EcAlgorithm.ES384)
        assertThat(es512).isEqualTo(EcAlgorithm.ES512)
        assertThat(WebAuthnEc.inferAlgorithm(null)).isEqualTo(EcAlgorithm.ES256)
        assertThat(WebAuthnEc.inferAlgorithm("not a key")).isEqualTo(EcAlgorithm.ES256)
    }

    @Test
    fun `keyCurve 名称可直接解析`() {
        // Bitwarden 旧数据可能 keyAlgorithm 是族名 ECDSA、曲线才是 P-384 ⇒ fromName(keyCurve) 兜底。
        assertThat(EcAlgorithm.fromName("P-384")).isEqualTo(EcAlgorithm.ES384)
        assertThat(EcAlgorithm.fromName("P-521")).isEqualTo(EcAlgorithm.ES512)
    }

    @Test
    fun `算法名解析容忍多种写法`() {
        assertThat(EcAlgorithm.fromName("ES384")).isEqualTo(EcAlgorithm.ES384)
        assertThat(EcAlgorithm.fromName("p-384")).isEqualTo(EcAlgorithm.ES384)
        assertThat(EcAlgorithm.fromName("ES512")).isEqualTo(EcAlgorithm.ES512)
        assertThat(EcAlgorithm.fromName("secp521r1")).isEqualTo(EcAlgorithm.ES512)
        assertThat(EcAlgorithm.fromName("ES256")).isEqualTo(EcAlgorithm.ES256)
        assertThat(EcAlgorithm.fromName("ECDSA")).isNull()
        assertThat(EcAlgorithm.fromName(null)).isNull()
    }
}
