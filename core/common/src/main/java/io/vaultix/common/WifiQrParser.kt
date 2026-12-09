/*
 * Vaultix — core:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * WiFi 分享二维码解析（`WIFI:` 格式，ZXing WifiParsedResult 的读侧约定）。
 *
 * 格式：`WIFI:T:WPA;S:ssid;P:password;H:false;;`
 *   - T = 认证类型（WPA / WEP / nopass / WPA2-EAP …），缺省按开放网络；
 *   - S = SSID（网络名）；P = 密码；H = 是否隐藏网络（true/false）；
 *   - 值中的 `\` 是转义符，`\;` `\,` `\:` `\\` 分别代表字面量的 ; , : \。
 *
 * 纯算法、无 Android 依赖，与 [OtpImportParser] 同落点，便于 JVM 单测钉死。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.common

/**
 * WiFi 认证类型（二维码 `T` 字段）。
 *
 * [UNKNOWN] 用于「有 T 但认不出」的值：保留原文于 [WifiQrCredentials.authTypeRaw]，
 * 不丢弃信息，UI 可提示用户手动核对。
 */
enum class WifiAuthType {
    /** 开放网络（T 缺省 / nopass）。 */
    NONE,
    WEP,
    /** WPA / WPA2 / WPA3 Personal 统一归此（二维码里 T 常只写 WPA）。 */
    WPA,
    /** 企业级（EAP），需要用户名 + 密码。 */
    ENTERPRISE,
    /** 认不出的值（如厂商私有类型）。 */
    UNKNOWN,
    ;

    companion object {
        fun of(raw: String?): WifiAuthType = when (raw?.trim()?.lowercase()) {
            null, "", "nopass", "open" -> NONE
            "wep" -> WEP
            "wpa", "wpa2", "wpa3", "wpa2-psk", "wpa3-psk" -> WPA
            "wpa2-eap", "wpa3-eap", "eap" -> ENTERPRISE
            else -> UNKNOWN
        }
    }
}

/**
 * 一条 WiFi 分享二维码的解析结果。
 *
 * [ssid] 为空视为无效（没有任何可保存的信息）；其余字段可空。
 * [hidden] 仅当 `H=true` 为真。
 */
data class WifiQrCredentials(
    val ssid: String,
    val password: String = "",
    val authType: WifiAuthType = WifiAuthType.NONE,
    /** 原始 `T` 值；[authType] 为 UNKNOWN 时据此提示用户。 */
    val authTypeRaw: String = "",
    val hidden: Boolean = false,
)

/**
 * `WIFI:` 分享二维码解析（纯函数，不抛异常）。
 *
 * 解析失败（无前缀 / SSID 为空 / 整体结构损坏）一律返回 null，
 * 由调用方决定提示——与 [OtpImportParser] 的「不假装知道」同向。
 */
object WifiQrParser {

    private const val PREFIX = "WIFI:"
    /** 二维码值中允许被 `\` 转义的字符（ZXing 约定）。 */
    private val ESCAPABLE = setOf('\\', ';', ',', ':')

    fun parse(raw: String?): WifiQrCredentials? {
        if (raw == null) return null
        val text = raw.trim()
        if (!text.startsWith(PREFIX, ignoreCase = true)) return null

        // 去掉前缀后按「未转义的分号」切字段；末尾的 `;;` 会产生空段，忽略即可。
        val segments = splitUnescaped(text.substring(PREFIX.length), ';')
        val fields = HashMap<String, String>(segments.size)
        segments.forEach { segment ->
            if (segment.isEmpty()) return@forEach
            val colon = indexOfUnescaped(segment, ':')
            if (colon <= 0) return@forEach
            val key = unescape(segment.substring(0, colon)).uppercase()
            val value = unescape(segment.substring(colon + 1))
            fields[key] = value
        }

        val ssid = fields["S"].orEmpty()
        if (ssid.isBlank()) return null

        val authRaw = fields["T"].orEmpty()
        return WifiQrCredentials(
            ssid = ssid,
            password = fields["P"].orEmpty(),
            authType = WifiAuthType.of(authRaw),
            authTypeRaw = authRaw,
            hidden = fields["H"]?.equals("true", ignoreCase = true) == true,
        )
    }

    /**
     * 按未转义的分隔符切分。`\` 与其后一个字符成对保留，交给 [unescape] 还原。
     * 末尾孤立的 `\` 原样保留（损坏输入不吞字符）。
     */
    private fun splitUnescaped(input: String, delimiter: Char): List<String> {
        val out = ArrayList<String>()
        val current = StringBuilder()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                ch == '\\' && i + 1 < input.length -> {
                    current.append(ch).append(input[i + 1])
                    i += 2
                }
                ch == delimiter -> {
                    out.add(current.toString())
                    current.setLength(0)
                    i++
                }
                else -> {
                    current.append(ch)
                    i++
                }
            }
        }
        out.add(current.toString())
        return out
    }

    /** 找到第一个未转义的 `:` 下标；没有返回 -1。 */
    private fun indexOfUnescaped(input: String, target: Char): Int {
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < input.length) {
                i += 2
                continue
            }
            if (ch == target) return i
            i++
        }
        return -1
    }

    /**
     * `WIFI:` 分享串生成（[parse] 的逆运算，供「把已有条目亮成二维码给别人扫」）。
     *
     * 转义规则与 [parse] 严格对称：值里的 `\ ; , :` 都要加反斜杠，否则解析会错位。
     * 输出顺序固定 `T;S;P;H;;`，与 ZXing 生态常见格式一致。
     *
     * @return SSID 为空返回 null（没有可分享的信息，不假装生成一个能连的码）。
     */
    fun encode(credentials: WifiQrCredentials): String? {
        val ssid = credentials.ssid
        if (ssid.isBlank()) return null
        val auth = when (credentials.authType) {
            WifiAuthType.NONE -> "nopass"
            WifiAuthType.WEP -> "WEP"
            WifiAuthType.WPA -> "WPA"
            WifiAuthType.ENTERPRISE -> "WPA2-EAP"
            WifiAuthType.UNKNOWN -> credentials.authTypeRaw.ifBlank { "nopass" }
        }
        return buildString {
            append(PREFIX)
            append("T:").append(escape(auth)).append(';')
            append("S:").append(escape(ssid)).append(';')
            append("P:").append(escape(credentials.password)).append(';')
            append("H:").append(if (credentials.hidden) "true" else "false").append(";;")
        }
    }

    /** 把值里可被解释为结构符的字符转义；未知字符原样保留。 */
    private fun escape(input: String): String = buildString(input.length) {
        input.forEach { ch ->
            if (ch in ESCAPABLE) append('\\')
            append(ch)
        }
    }

    /** 还原 `\;` `\,` `\:` `\\` 为字面量；未知转义（如 `\x`）保留反斜杠。 */
    private fun unescape(input: String): String {
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < input.length) {
                val next = input[i + 1]
                if (next in ESCAPABLE) {
                    out.append(next)
                    i += 2
                    continue
                }
            }
            out.append(ch)
            i++
        }
        return out.toString()
    }
}
