/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.passkey

import com.google.common.truth.Truth.assertThat
import io.vaultix.common.WebAuthn.EcAlgorithm
import org.junit.Test

/**
 * 创建通行密钥的**曲线协商**（2026-12-25 对齐 KeePassDX 4.6.3 #2850 ES384/ES512）。
 *
 * 规则：按 RP `pubKeyCredParams` 顺序取第一个本实现支持的（-7/-35/-36）；
 * 缺失 / 空 / 都不支持 / 解析失败 → 默认 ES256（绝不能把「请求不标准」变成注册失败）。
 */
class PasskeyCreateAlgorithmTest {

    private fun req(params: String): String = """{"pubKeyCredParams":[$params]}"""

    @Test
    fun `按RP给定顺序取第一个支持的算法`() {
        assertThat(
            PasskeyCreateAlgorithm.negotiate(
                req("""{"type":"public-key","alg":-7},{"type":"public-key","alg":-35}"""),
            ),
        ).isEqualTo(EcAlgorithm.ES256)
        assertThat(
            PasskeyCreateAlgorithm.negotiate(
                req("""{"type":"public-key","alg":-35},{"type":"public-key","alg":-7}"""),
            ),
        ).isEqualTo(EcAlgorithm.ES384)
        assertThat(
            PasskeyCreateAlgorithm.negotiate(req("""{"alg":-36}""")),
        ).isEqualTo(EcAlgorithm.ES512)
    }

    @Test
    fun `不认识或不支持的算法跳过并继续`() {
        // -257 是 RS256（RSA），本项目不支持 → 跳过看下一个 -35
        assertThat(
            PasskeyCreateAlgorithm.negotiate(
                req("""{"alg":-257},{"alg":-8},{"alg":-35}"""),
            ),
        ).isEqualTo(EcAlgorithm.ES384)
    }

    @Test
    fun `缺失空或都不支持都退回ES256`() {
        assertThat(PasskeyCreateAlgorithm.negotiate(null)).isEqualTo(EcAlgorithm.ES256)
        assertThat(PasskeyCreateAlgorithm.negotiate("")).isEqualTo(EcAlgorithm.ES256)
        assertThat(PasskeyCreateAlgorithm.negotiate("not json")).isEqualTo(EcAlgorithm.ES256)
        assertThat(PasskeyCreateAlgorithm.negotiate("{}")).isEqualTo(EcAlgorithm.ES256)
        assertThat(PasskeyCreateAlgorithm.negotiate(req(""))).isEqualTo(EcAlgorithm.ES256)
        assertThat(
            PasskeyCreateAlgorithm.negotiate(req("""{"alg":-257},{"alg":-8}""")),
        ).isEqualTo(EcAlgorithm.ES256)
    }

    @Test
    fun `curveLabel与COSE alg映射一致`() {
        assertThat(PasskeyCreateAlgorithm.curveLabel(EcAlgorithm.ES256)).isEqualTo("P-256")
        assertThat(PasskeyCreateAlgorithm.curveLabel(EcAlgorithm.ES384)).isEqualTo("P-384")
        assertThat(PasskeyCreateAlgorithm.curveLabel(EcAlgorithm.ES512)).isEqualTo("P-521")
        assertThat(PasskeyCreateAlgorithm.fromCoseAlg(-7)).isEqualTo(EcAlgorithm.ES256)
        assertThat(PasskeyCreateAlgorithm.fromCoseAlg(-35)).isEqualTo(EcAlgorithm.ES384)
        assertThat(PasskeyCreateAlgorithm.fromCoseAlg(-36)).isEqualTo(EcAlgorithm.ES512)
        assertThat(PasskeyCreateAlgorithm.fromCoseAlg(-8)).isNull()
    }
}
