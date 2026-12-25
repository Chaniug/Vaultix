/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License version 3 of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.autofill

import io.vaultix.vaultix.autofill.match.AutofillRequestContextPolicy
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0 内联呈现与浏览器名单的**源码接线**回归（2026-12-25）。
 *
 * 防两类曾真实发生过的静默退化：
 * 1. `autofill_service.xml` 声明了 `supportsInlineSuggestions="true"`，但实现侧只设
 *    `MenuPresentation` —— 声明与实现脱节，Chrome / Via 上键盘候选区始终不出条目。
 * 2. `BrowserUrlBars.URL_BARS` 与 `AutofillRequestContextPolicy.KNOWN_BROWSER_PACKAGES`
 *    两份名单脱节 —— Firefox 衍生浏览器缺域名时拿不到无域名降级，表现为「不弹条目」。
 */
class AutofillInlineP0RulesTest {

    private val repoRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")

    private fun source(relative: String): String = File(repoRoot, relative).readText()

    @Test
    fun `声明支持内联时实现侧必须挂 InlinePresentation`() {
        val config = source("res/xml/autofill_service.xml")
        assertTrue(config.contains("supportsInlineSuggestions=\"true\""))

        val datasets = source("java/io/vaultix/vaultix/autofill/engine/AutofillDatasets.kt")
        assertTrue(datasets.contains("inlinePresentationOf("))
        assertTrue(datasets.contains("setInlinePresentation("))

        val service = source("java/io/vaultix/vaultix/autofill/VaultixAutofillService.kt")
        assertTrue(service.contains("inlineSuggestionsRequest"))
        assertTrue(service.contains("INLINE_MIN_RESPONSE_MS"))
    }

    @Test
    fun `验证码复制不得依赖认证回灌`() {
        // 2026-12-25 真机取证：Firefox/GeckoView 的 AutofillSession 会在
        // MODE_COPY_TOTP 认证结果回来前失效（sessionId=2147483647 not active），
        // 导致「验证码复制了但没填进去」。主链路必须随 FillResponse 直接复制。
        val factory = source("java/io/vaultix/vaultix/autofill/engine/AutofillDatasetFactory.kt")
        assertTrue(factory.contains("copyTotpIfEnabled("))
        // 只查代码行，KDoc 里保留对该历史常量的根因说明。
        val codeLines = factory.lines().filterNot {
            val t = it.trim()
            t.startsWith("*") || t.startsWith("//")
        }
        assertTrue(codeLines.none { "MODE_COPY_TOTP" in it })
        val service = source("java/io/vaultix/vaultix/autofill/VaultixAutofillService.kt")
        assertTrue(service.contains("copyTotpIfEnabled("))
    }

    @Test
    fun `冷路径预热与取消旧请求接线在位`() {
        val service = source("java/io/vaultix/vaultix/autofill/VaultixAutofillService.kt")
        assertTrue(service.contains("AutofillConfigCache.preload(prefs)"))
        assertTrue(service.contains("AutofillConfigCache.observe(scope, prefs)"))
        assertTrue(service.contains("activeJob?.cancel()"))
        assertTrue(service.contains("GET_CIPHERS_TIMEOUT_MS"))
        val cache = source("java/io/vaultix/vaultix/autofill/AutofillConfigCache.kt")
        assertTrue(cache.contains("@Volatile"))
        assertTrue(cache.contains("PRELOAD_TIMEOUT_MS"))
    }

    @Test
    fun `地址栏表的 Firefox 与 Chromium 包名必须全部进已知浏览器名单`() {
        val urlBars = source("java/io/vaultix/vaultix/autofill/parser/BrowserUrlBars.kt")
        val browserPackages = Regex("\"((?:org\\.mozilla|org\\.chromium)\\.[a-z0-9_.]+)\"")
            .findAll(urlBars)
            .map { it.groupValues[1] }
            .toSet()
        assertTrue("URL_BARS 未解析出 Firefox / Chromium 包名", browserPackages.isNotEmpty())
        browserPackages.forEach { pkg ->
            assertTrue("$pkg 缺在 KNOWN_BROWSER_PACKAGES 中", AutofillRequestContextPolicy.isKnownBrowser(pkg))
        }
    }
}
