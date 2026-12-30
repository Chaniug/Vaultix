/*
 * Vaultix — app:ui:settings (test)
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [LogScrubber]（#206 + 2026-12-30 刷屏降噪重构）。
 *
 * 覆盖两件事：
 * - [LogScrubber.scrub]：四类敏感形态必须被遮掉（屏幕显示也走脱敏）；
 * - [LogScrubber.shouldKeep]：**只按独立 TAG 判定归属**，挡住系统框架 `AutofillManager`
 *   调试刷屏与 ROM SDK 借路径混入的伪自家错误。
 */
class LogScrubberTest {

    // ---- scrub ------------------------------------------------------------

    @Test
    fun scrub_masksSensitiveKeyValue() {
        val out = LogScrubber.scrub("12:00:00.001  VaultixAutofill: body password=hunter2")
        assertFalse("明文密码不得出现在输出里：\n$out", out.contains("hunter2"))
        assertTrue(out.contains("<redacted>"))
    }

    @Test
    fun scrub_masksTokenAndKeyRegardlessOfCase() {
        val out = LogScrubber.scrub("Vaultix: Token=abc123 private_key: ZZZ")
        assertFalse(out.contains("abc123"))
        assertFalse(out.contains("ZZZ"))
    }

    @Test
    fun scrub_masksEmailAndPhone() {
        val out = LogScrubber.scrub("Vaultix: user=alice@example.com tel=13800138000")
        assertFalse(out.contains("alice@example.com"))
        assertFalse(out.contains("13800138000"))
    }

    @Test
    fun scrub_masksLongBlob() {
        val blob = "QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVowMTIzNDU2Nzg5"
        val out = LogScrubber.scrub("Vaultix: secret material $blob")
        assertFalse("超长 base64/hex 串必须被遮：\n$out", out.contains(blob))
    }

    @Test
    fun scrub_keepsOrdinaryTextUntouched() {
        val line = "12:00:00.001  VaultixAutofill: fill ok items=3"
        assertEquals(line, LogScrubber.scrub(line))
    }

    // ---- shouldKeep -------------------------------------------------------

    @Test
    fun shouldKeep_keepsOwnVaultixTagsAtDebugLevel() {
        assertTrue(LogScrubber.shouldKeep("VaultixAutofill", "VaultixAutofill: fill ok", 'D'))
        assertTrue(LogScrubber.shouldKeep("VaultixDoorLock", "VaultixDoorLock: 开库完成", 'D'))
        assertTrue(LogScrubber.shouldKeep("VaultixStartup", "VaultixStartup: appPhases", 'I'))
    }

    @Test
    fun shouldKeep_dropsSystemFrameworkAutofillDebugSpam() {
        // ★ 2026-12-30 真机取证：这两类系统框架 TAG 在 App 进程内以 D 级刷屏（占样本 60%）。
        assertFalse(
            LogScrubber.shouldKeep(
                "AutofillManager",
                "AutofillManager: requestHideFillUi(null): anchor = null",
                'D',
            ),
        )
        assertFalse(
            LogScrubber.shouldKeep(
                "AutofillClientController",
                "AutofillClientController: onActivityResumed()",
                'I',
            ),
        )
        // 即使系统框架升到 W 级（非崩溃、非自家），也不应淹没自家诊断列表。
        assertFalse(
            LogScrubber.shouldKeep("AutofillManager", "AutofillManager: slow response", 'W'),
        )
    }

    @Test
    fun shouldKeep_romSdkCannotSmuggleInViaVaultixFilePath() {
        // ★ 旧洞：正文里带 `/data/user/0/io.vaultix.vaultix/...` 路径命中 SELF_HINT 被放行。
        val awareMsg =
            "AwareLog: AtomicFileUtils: readFileLines file not exist: " +
                "AtomicFile[/data/user/0/io.vaultix.vaultix/files/hw_cached_resid.list]"
        assertFalse(LogScrubber.shouldKeep("AwareLog", awareMsg, 'E'))
        assertFalse(
            LogScrubber.shouldKeep(
                "GamesAware",
                "GamesAware: CheckInSupportList: 'io.vaultix.vaultix' is not a game.",
                'W',
            ),
        )
        assertFalse(LogScrubber.shouldKeep("afehal", "afehal: something", 'D'))
        assertFalse(LogScrubber.shouldKeep("SomeSdk", "SomeSdk: fatal error", 'E'))
    }

    @Test
    fun shouldKeep_keepsCrashAndExactLowFrequencyWhitelist() {
        assertTrue(
            LogScrubber.shouldKeep("AndroidRuntime", "AndroidRuntime: FATAL EXCEPTION: main", 'E'),
        )
        assertTrue(
            LogScrubber.shouldKeep("CredMan", "CredMan: getCredential returned", 'I'),
        )
        assertTrue(
            "自家进程名小写 TAG 的错误兜底仍保留",
            LogScrubber.shouldKeep("vaultix.vaultix", "vaultix.vaultix: open file error", 'E'),
        )
    }
}
