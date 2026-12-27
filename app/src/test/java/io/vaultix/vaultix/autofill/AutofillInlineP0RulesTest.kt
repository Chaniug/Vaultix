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
    fun `验证码复制必须在点选该条后由专用回调执行_严禁构建时盲复制或走旧回灌`() {
        // 12-25 构建时盲复制导致「点第 2 条却复制第 1 条的码 / 未点也覆盖剪贴板」；
        // 12-27 改为 Bitwarden AutofillCallbackActivity 同款专用轻回调（独立 Activity、noHistory、
        // 立即 setResult 回传该条 Dataset），普通无 TOTP 条目依旧框架直填不挂认证。
        val factory = source("java/io/vaultix/vaultix/autofill/engine/AutofillDatasetFactory.kt")
        assertTrue(factory.contains("AutofillTotpCallbackIntents"))
        val codeLines = factory.lines().filterNot {
            val t = it.trim()
            t.startsWith("*") || t.startsWith("//")
        }
        assertTrue(codeLines.none { "MODE_COPY_TOTP" in it })
        assertTrue(!factory.contains("fun copyTotpIfEnabled("))

        val service = source("java/io/vaultix/vaultix/autofill/VaultixAutofillService.kt")
        assertTrue("服务构建列表时绝不可提前盲复制 TOTP", !service.contains("copyTotpIfEnabled("))
        val callback = source("java/io/vaultix/vaultix/autofill/AutofillTotpCallbackActivity.kt")
        assertTrue(callback.contains("AutofillDatasetFactory.totpCode(secret)"))
        assertTrue(callback.contains("AutofillManager.EXTRA_AUTHENTICATION_RESULT"))
    }

    @Test
    fun `冷路径预热与取消旧请求接线在位`() {
        val service = source("java/io/vaultix/vaultix/autofill/VaultixAutofillService.kt")
        assertTrue(service.contains("scope.launch { AutofillConfigCache.preload(prefs) }"))
        assertTrue(service.contains("AutofillConfigCache.observe(scope, prefs)"))
        assertTrue("并发同构请求必须走共享计算合并而非互杀", service.contains("responseMerger.result("))
        assertTrue(service.contains("GET_CIPHERS_TIMEOUT_MS"))
        assertTrue("偏好预加载严禁回到 onCreate 主线程直调", !service.contains("\n        AutofillConfigCache.preload(prefs)"))
        val cache = source("java/io/vaultix/vaultix/autofill/AutofillConfigCache.kt")
        assertTrue(cache.contains("@Volatile"))
        assertTrue(cache.contains("PRELOAD_TIMEOUT_MS"))
    }

    @Test
    fun `填充热路径绝不串行联网刷新辅助规则且图标走内存缓存`() {
        val service = source("java/io/vaultix/vaultix/autofill/VaultixAutofillService.kt")
        assertTrue("规则刷新必须后台异步触发", service.contains("refreshIfStaleAsync(scope)"))
        assertTrue("严禁在 buildResponse 前串行 await refreshIfStale()", !service.contains("refreshIfStale()"))
        assertTrue("AssistStructure 解析应走后台协程", service.contains("private suspend fun parseRequestStructure("))

        val repo = source("java/io/vaultix/vaultix/autofill/fillassist/FillAssistRepository.kt")
        assertTrue(repo.contains("RETRY_BACKOFF_MS"))
        assertTrue(repo.contains("connectTimeout(HTTP_CONNECT_TIMEOUT_SEC"))
        assertTrue(repo.contains("callTimeout(HTTP_CALL_TIMEOUT_SEC"))

        val icon = source("java/io/vaultix/vaultix/autofill/engine/AutofillItemIcon.kt")
        assertTrue("填充图标成品位图应走内存 LRU 复用", icon.contains("iconMemoryCache.get("))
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
