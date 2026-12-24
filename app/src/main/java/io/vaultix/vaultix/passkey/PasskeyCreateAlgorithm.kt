/*
 * Vaultix — app:passkey
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.passkey

import io.vaultix.common.WebAuthn
import io.vaultix.common.WebAuthn.EcAlgorithm
import org.json.JSONArray
import org.json.JSONObject

/**
 * 创建通行密钥时的**曲线协商**（2026-12-25，对齐 KeePassDX 4.6.3 #2850 的 ES384/ES512 支持）。
 *
 * WebAuthn 的 `navigator.credentials.create()` 请求里 `pubKeyCredParams` 是 RP 声称支持的
 * 算法列表 + 偏好顺序（`[{type:"public-key", alg:-7}, {alg:-35}, …]`）。规范要求认证器
 * 选一个**自己支持且在列表里**的算法；本项目支持 ES256(-7) / ES384(-35) / ES512(-36)。
 *
 * ## 选择规则
 *
 * 1. **按 RP 给的顺序**取第一个落在 [SUPPORTED] 里的算法（RP 把哪个排前面就用哪个）；
 * 2. 若 `pubKeyCredParams` 缺失 / 空 / 解析失败 / 一个都不支持 → 退回 [EcAlgorithm.ES256]
 *    （ES256 是 WebAuthn 事实标准，绝不能把「请求字段不标准」变成「注册失败」）。
 *
 * ⚠️ 独立成纯函数（`object` + 只吃 String）是为了能 JVM 单测，不依赖 Activity。
 */
internal object PasskeyCreateAlgorithm {

    /** 本实现支持的曲线（顺序无关：以 RP 的列表为准）。 */
    private val SUPPORTED: List<EcAlgorithm> = listOf(
        EcAlgorithm.ES256,
        EcAlgorithm.ES384,
        EcAlgorithm.ES512,
    )

    /**
     * 按请求 JSON 的 `pubKeyCredParams` 取本实现要发的曲线；默认 [EcAlgorithm.ES256]。
     *
     * 解析宽容：`type` 缺失或不是 `public-key` 也接受（有些 RP 写得不规范），只看 `alg`。
     */
    fun negotiate(requestJson: String?): EcAlgorithm {
        val params = parseParams(requestJson) ?: return EcAlgorithm.ES256
        val algs = (0 until params.length())
            .mapNotNull { params.optJSONObject(it) }
            .filter { it.has("alg") }
            .map { it.optInt("alg", Int.MIN_VALUE) }
        return algs
            .asSequence()
            .mapNotNull { alg -> SUPPORTED.firstOrNull { it.coseAlg == alg } }
            .firstOrNull()
            ?: EcAlgorithm.ES256
    }

    /** 存储用曲线名（`P-256` / `P-384` / `P-521`，对齐 Bitwarden 的 `keyCurve` 字段口径）。 */
    fun curveLabel(algorithm: EcAlgorithm): String =
        when (algorithm) {
            EcAlgorithm.ES256 -> "P-256"
            EcAlgorithm.ES384 -> "P-384"
            EcAlgorithm.ES512 -> "P-521"
        }

    private fun parseParams(requestJson: String?): JSONArray? {
        if (requestJson.isNullOrBlank()) return null
        return runCatching { JSONObject(requestJson).optJSONArray("pubKeyCredParams") }.getOrNull()
    }

    /** WebAuthn 算法整数 → 曲线（未知返回 null）。 */
    @Suppress("unused")
    fun fromCoseAlg(alg: Int): EcAlgorithm? =
        when (alg) {
            WebAuthn.COSE_ALG_ES256 -> EcAlgorithm.ES256
            WebAuthn.COSE_ALG_ES384 -> EcAlgorithm.ES384
            WebAuthn.COSE_ALG_ES512 -> EcAlgorithm.ES512
            else -> null
        }
}
