/*
 * Vaultix — app:ui:settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 开发者日志的**脱敏**与**保留判定**（`.ai/ISSUES.md` #206，2026-10-29；
 * 2026-12-30 按真机刷屏实证重构保留判据）。
 *
 * ## 为什么 2026-12-30 废弃「整行关键词正则白名单」
 *
 * 旧实现 `KEEP_PATTERN` 对**整行 text**（含 TAG 与消息正文）匹配
 * `Vaultix|Credential|Autofill|Biometric|KeyStore…`，真机实测后果（107 条去重日志取证）：
 * 1. **64/107（60%）是 Android 系统框架在 App 进程内打的调试日志**：
 *    `AutofillManager: requestHideFillUi(null)` 单 TAG 就占 50 条（每 0.3~0.5 秒一条），
 *    `AutofillClientController` 占 14 条 —— 它们不走 `VaultixLog` 的限频，却因为 TAG 里含
 *    `Autofill` 被 `KEEP_PATTERN` 全数放行，把真正 33 条自家 `Vaultix*` 日志彻底淹没。
 * 2. **ROM SDK 借路径混入错误兜底**：荣耀 `AwareLog` 打一条 E 级日志，正文里带
 *    `/data/user/0/io.vaultix.vaultix/files/...` 路径，命中兜底 `SELF_HINT`（匹配
 *    整行含 `vaultix`）被误判为「自家错误」放行；`GamesAware` 同理。
 *
 * ⇒ 新判据**只看独立的 TAG 字段**，绝不因消息正文里的单词或路径放行。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.settings

internal object LogScrubber {

    /**
     * 是否保留这一行。
     *
     * @param tag 日志 TAG（**不带末尾冒号**，由 `parseEntry` 单独解析传入）
     * @param text 可读行文本（含消息正文，仅用于识别崩溃头）
     * @param level 级别字符（`V/D/I/W/E/F`）
     */
    fun shouldKeep(tag: String, text: String, level: Char): Boolean {
        val cleanTag = tag.trim().removeSuffix(":")
        // ① 自家日志：TAG 本身以 vaultix 开头（VaultixAutofill / VaultixDoorLock /
        //    vaultix.vaultix 进程兜底等）。自家生产代码已全部收敛到 VaultixLog 门面，
        //    门面输出的 TAG 全部以 "Vaultix" 开头，且自带每 tag 50 条/60s 限频。
        if (cleanTag.startsWith(OWN_TAG_PREFIX, ignoreCase = true)) return true
        // ② 崩溃栈必须完整保留（AndroidRuntime 及其后续无 tag 堆栈行靠 FATAL 上下文由整组保留，
        //    这里先放行 AndroidRuntime 本身与 FATAL EXCEPTION 起始行）。
        if (cleanTag == CRASH_TAG || text.contains("FATAL EXCEPTION")) return true
        // ③ 极低频精确 TAG 白名单（凭据管理器框架交互结果，仅在真正调起凭据服务时出现），
        //    只放 I/W/E/F（V/D 级连它自己的细枝末节也不看）。
        //    刻意不含 AutofillManager / AutofillClientController 等系统调试刷屏 TAG。
        return cleanTag in EXACT_TAG_WHITELIST && level in INFO_PLUS_LEVELS
    }

    /**
     * 脱敏：**只做保守替换**。
     *
     * 覆盖四类：`键=值` 形态的敏感键、邮箱、手机号、超长 base64/hex 串。
     * 最后一条兜住"某个地方不小心把密钥 / token 打进了日志"。
     */
    fun scrub(text: String): String {
        var out = text
        out = out.replace(SENSITIVE_KV) { m -> "${m.groupValues[1]}=<redacted>" }
        out = out.replace(EMAIL, "<email>")
        out = out.replace(PHONE, "<phone>")
        out = out.replace(LONG_BLOB, "<redacted>")
        return out
    }

    private const val OWN_TAG_PREFIX = "vaultix"
    private const val CRASH_TAG = "AndroidRuntime"
    private const val INFO_PLUS_LEVELS = "IWEF"

    private val EXACT_TAG_WHITELIST: Set<String> = setOf("CredMan")

    private val SENSITIVE_KV = Regex(
        "(?i)(password|passwd|pwd|secret|token|api_?key|private_?key|recovery)\\s*[=:]\\s*\\S+",
    )
    private val EMAIL = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+")
    private val PHONE = Regex("1[3-9]\\d{9}")
    private val LONG_BLOB = Regex("[A-Za-z0-9+/=]{40,}")
}
