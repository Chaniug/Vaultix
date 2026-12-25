/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.autofill

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自动填充无匹配回退提示的**文案长度**回归（2026-12-25）。
 *
 * 用户截图反馈：「没有密码的时候，提醒也太长了」。`autofill_no_match_subtitle` 同时用于：
 * - 系统内联填充面板的建议行（单行、宽度有限，超了直接 `…` 截断）；
 * - 点开后的 `AutofillPromptScreen` 说明行。
 *
 * 旧文案「可先去 Vaultix 新建登录条目并补全信息，注册完成后再回来填充」在内联面板里被截成
 * 「可先去 Vaultix 新建登录条目并补全信息，…」，用户看到半句话。⇒ 钉住副标题的显示宽度
 * （中文 1 字宽、ASCII 0.5 字宽）≤ 16 字宽，并保留「新建 / 补全 / 回来填充」语义。
 */
class AutofillNoMatchCopyRulesTest {

    private val repoRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")

    private val strings: String by lazy { File(repoRoot, "res/values/strings.xml").readText() }

    private fun stringRes(name: String): String =
        Regex("""<string name="$name">([^<]*)</string>""").find(strings)?.groupValues?.get(1).orEmpty()

    /** 粗略显示宽度：CJK 全角 1 字宽、ASCII 半字宽（空格 0.25）。 */
    private fun displayWidth(text: String): Double =
        text.trim().sumOf { c ->
            when {
                c == ' ' -> 0.25
                c.code > 0x7F -> 1.0
                else -> 0.5
            }
        }

    @Test
    fun `无匹配副标题不超过内联面板单行宽度`() {
        val subtitle = stringRes("autofill_no_match_subtitle")
        assertTrue("缺 autofill_no_match_subtitle", subtitle.isNotBlank())
        val width = displayWidth(subtitle)
        assertTrue(
            "无匹配副标题过长（显示宽度 $width 字宽 ≈ $subtitle），" +
                "内联填充面板会截断成半句话；上限 16",
            width <= MAX_SUBTITLE_WIDTH,
        )
        listOf("新建", "补全", "填充").forEach { keyword ->
            assertTrue("副标题丢了关键语义「$keyword」：$subtitle", subtitle.contains(keyword))
        }
        assertTrue("副标题不应再是逗号分段的长说明：$subtitle", !subtitle.contains('，') && !subtitle.contains(','))
    }

    @Test
    fun `无匹配标题保持简短且两种展现共用同一文案源`() {
        val title = stringRes("autofill_no_match_title")
        assertTrue("缺 autofill_no_match_title", title.isNotBlank())
        assertTrue("无匹配标题过长：$title", displayWidth(title) <= 12.0)
        val service = File(repoRoot, "java/io/vaultix/vaultix/autofill/VaultixAutofillService.kt").readText()
        assertTrue(
            "回退数据集必须通过 R.string.autofill_no_match_subtitle 取文案（不得硬编码长句）",
            service.contains("R.string.autofill_no_match_subtitle"),
        )
        assertTrue(
            "回退数据集必须通过 R.string.autofill_no_match_title 取标题",
            service.contains("R.string.autofill_no_match_title"),
        )
    }

    private companion object {
        /** 内联建议行的单行副标题预算（按 CJK 字宽计）。 */
        const val MAX_SUBTITLE_WIDTH = 16.0
    }
}
