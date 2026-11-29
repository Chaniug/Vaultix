/*
 * Vaultix — app:test · ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [`8.13-UI-Moments-借鉴清单`](../../../../../../../.ai/conventions/8.13-UI-Moments-借鉴清单.md)
 * 白名单四项的防退化测试。
 *
 * 为什么是静态扫描：这些规则全是“编译通过、运行也不崩，但观感 / 安全语义悄悄漂移”的形状 ——
 * 裸剪贴板会绕过自动清除，48dp 波浪会顶坏附件行，PIN 抖动会破坏“可预测”，
 * 强度条换成动画组件会偏离密码管理器纪律。detekt 查不到，只能钉成断言。
 */
class UiMomentsBorrowRulesTest {

    private val repoRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val uiDir = File(repoRoot, "java/io/vaultix/vaultix/ui")
    private val stringsFile = File(repoRoot, "res/values/strings.xml")

    @Test
    fun `独立生成器复制必须走安全剪贴板`() {
        val addSheet = stripComments(File(uiDir, "shell/AddActionSheet.kt").readText())
        assertFalse(
            "AddActionSheet 又裸用了 ClipboardManager / ClipData（8.13 Copy Button）",
            addSheet.contains("ClipboardManager") || addSheet.contains("ClipData"),
        )
        assertTrue(
            "生成器的「使用」必须把复制交给宿主注入的安全出口",
            addSheet.contains("onCopyGeneratedPassword(generated)"),
        )
        assertFalse(
            "生成器复制不得弹 Toast / Snackbar：会被底部导航栏遮住（2026-11-29 实机反馈）",
            addSheet.contains("Toast.makeText") || addSheet.contains("Snackbar"),
        )

        val shellVm = stripComments(File(uiDir, "shell/MainShellViewModel.kt").readText())
        assertTrue("安全出口必须调用 VaultixClipboard.copy", shellVm.contains("clipboard.copy("))
        assertTrue(
            "自动清除必须跟随用户偏好 clipboardClearMs",
            shellVm.contains("preferences.clipboardClearMs.first()"),
        )
    }

    @Test
    fun `附件下载忙碌态只用行内小转圈`() {
        val body = functionBody("detail/ItemDetailScreen.kt", "private fun AttachmentRow(")
        assertTrue(
            "下载中没有可见忙碌态（8.13 Download Ring）",
            body.contains("CircularProgressIndicator("),
        )
        assertTrue("行内忙碌态必须用 UiSize.InlineProgress", body.contains("UiSize.InlineProgress"))
        assertFalse(
            "附件行不能塞 48dp 波浪 / 变形进度（8.13 黑名单）",
            body.contains("VaultixMorphingProgress") ||
                body.contains("CircularWavyProgressIndicator") ||
                body.contains("ContainedLoadingIndicator"),
        )
    }

    @Test
    fun `PIN 反馈不得使用情绪化动画`() {
        val pinPad = functionBody("unlock/UnlockScreen.kt", "private fun PinPad(")
        val pinDots = functionBody("unlock/UnlockScreen.kt", "private fun PinDots(")
        val body = pinPad + pinDots
        val banned = listOf(
            "Animatable", "animateFloat", "animateDp", "spring(", "tween(",
            "infiniteRepeatable", "shake",
        )
        banned.forEach { api ->
            assertFalse(
                "PIN 面板出现情绪化动画 $api：密码管理器要可预测（8.13 黑名单）",
                body.contains(api),
            )
        }
        assertTrue("PIN 错误反馈必须来自 state.pinError", pinPad.contains("state.pinError"))
    }

    @Test
    fun `密码强度条保持确定态且五档文案存在`() {
        val body = functionBody("common/ItemFormDialog.kt", "private fun PasswordStrengthHint(")
        assertTrue("强度条必须是可读的确定态 LinearProgressIndicator", body.contains("LinearProgressIndicator("))
        assertFalse("强度条不得换成波浪 / 变形进度（8.13 黑名单）", body.contains("Wavy"))

        assertTrue("找不到 strings.xml：$stringsFile", stringsFile.isFile)
        val declared = Regex("""<string name="([^"]+)"""")
            .findAll(stringsFile.readText())
            .map { it.groupValues[1] }
            .toSet()
        listOf(
            "password_strength_weak",
            "password_strength_fair",
            "password_strength_good",
            "password_strength_strong",
            "password_strength_very_strong",
        ).forEach { id ->
            assertTrue("缺少五档强度文案：$id", id in declared)
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun source(relative: String): File = File(uiDir, relative)

    private fun functionBody(relative: String, marker: String): String {
        val file = source(relative)
        assertTrue("找不到源文件：$file", file.isFile)
        val text = stripComments(file.readText())
        val start = text.indexOf(marker)
        assertTrue("找不到函数声明：$marker（$relative）", start >= 0)
        val brace = text.indexOf('{', start + marker.length - 1)
        assertTrue("找不到函数体起始花括号：$marker（$relative）", brace >= 0)
        return balancedBlock(text, brace)
    }

    private fun balancedBlock(text: String, open: Int): String {
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(open, i + 1)
                }
            }
        }
        error("花括号不配平：从 $open 开始")
    }

    private fun stripComments(text: String): String {
        val noBlocks = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        return noBlocks.lines().joinToString("\n") { line ->
            val cut = line.indexOf("//")
            if (cut >= 0) line.substring(0, cut) else line
        }
    }
}
