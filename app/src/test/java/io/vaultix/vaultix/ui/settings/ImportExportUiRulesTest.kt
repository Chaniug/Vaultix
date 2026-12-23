/*
 * Vaultix — app:test · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导入导出页 UI 打磨（2026-12-23）的可机检约束。
 *
 * 用户真机截图：三等分导出格式选择器里「Bitwarden 兼容模式」被压成两行，
 * 选中块溢出胶囊轨道。修复换成自绘等宽胶囊 + 短标签，并用这组断言钉住，
 * 防止下次有人"顺手换回 M3 `SegmentedButton`"或把长标签加回来。
 */
class ImportExportUiRulesTest {

    private val repoRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val settingsDir = File(repoRoot, "java/io/vaultix/vaultix/ui/settings")
    private val stringsFile = File(repoRoot, "res/values/strings.xml")

    private fun readStrings(): Map<String, String> =
        Regex("""<string name="([^"]+)">([^<]*)</string>""")
            .findAll(stringsFile.readText())
            .associate { it.groupValues[1] to it.groupValues[2] }

    private fun codeOf(fileName: String): String =
        stripComments(File(settingsDir, fileName).readText())

    @Test
    fun `导出格式选择器必须自绘等宽胶囊且单行`() {
        val source = File(settingsDir, "ImportExportScreen.kt").readText()
        assertFalse(
            "不要换回 M3 SegmentedButton：三项长标签在窄屏会撑破胶囊（2026-12-23 真机 bug）",
            source.contains("import androidx.compose.material3.SegmentedButton") ||
                source.contains("import androidx.compose.material3.SingleChoiceSegmentedButtonRow"),
        )

        val code = codeOf("ImportExportScreen.kt")
        val picker = code.substringAfter("private fun ExportFormatPicker(")
            .substringBefore("private fun ExportFormat.labelRes")
        assertTrue("选择器应为等宽三等分（weight(1f)）", picker.contains("weight(1f)"))
        assertTrue("标签必须单行不折行（softWrap = false）", picker.contains("softWrap = false"))
        assertTrue("标签必须限制 maxLines = 1", picker.contains("maxLines = 1"))
        assertTrue("分段组要补语义（selectableGroup）", picker.contains("selectableGroup()"))
        assertTrue("每段要有单选语义（Role.RadioButton）", picker.contains("Role.RadioButton"))
        assertTrue("选中块与轨道应是胶囊圆角", picker.contains("VaultixCorner.Pill"))
    }

    @Test
    fun `导出格式标签必须短到能进三等分`() {
        val strings = readStrings()
        val labels = listOf(
            "export_format_encrypted",
            "export_format_compat",
            "export_format_plain",
        ).associateWith { strings[it].orEmpty() }

        labels.forEach { (name, label) ->
            assertTrue("$name 缺失", label.isNotEmpty())
            assertTrue(
                "$name=「$label」超过 7 个字符：三等分里会被折行撑破胶囊",
                label.length <= 7,
            )
        }
        assertFalse(
            "完整名称「Bitwarden 兼容模式」应改放说明文案，不放在分段标签里",
            labels.getValue("export_format_compat").contains("Bitwarden"),
        )
        assertTrue(
            "兼容模式说明里要保留完整名称，用户才知道「兼容模式」是 Bitwarden 兼容模式",
            strings["export_compat_hint"].orEmpty().contains("Bitwarden 兼容模式"),
        )
        assertTrue(
            "默认「加密」应有对应说明（不再只靠页面总述）",
            strings["export_encrypted_hint"].orEmpty().contains("Bitwarden 加密 JSON"),
        )
    }

    @Test
    fun `表单控件统一走主 CTA 与圆角填充输入框`() {
        val code = codeOf("FormComponents.kt")
        assertTrue(
            "ActionButton 应委托给 PrimaryActionButton（统一 48dp / 主色实心）",
            code.contains("PrimaryActionButton("),
        )
        assertFalse("不要再自己拼 FilledTonalButton", code.contains("FilledTonalButton("))
        assertTrue("输入框应走共享 FormTextField", code.contains("internal fun FormTextField("))
        assertTrue("输入框应使用 12dp 圆角", code.contains("VaultixCorner.Small"))
        assertTrue(
            "输入框应使用 surfaceContainerLow 填充 + 细边配色",
            code.contains("OutlinedTextFieldDefaults.colors(") &&
                code.contains("surfaceContainerLow"),
        )
    }

    @Test
    fun `明文导出警告升级为 errorContainer 提示卡且说明段统一`() {
        val importExport = codeOf("ImportExportScreen.kt")
        assertTrue("明文警告应走 errorContainer 卡片", importExport.contains("errorContainer"))
        assertTrue("明文警告卡需要警示图标", importExport.contains("Icons.Filled.Warning"))
        assertTrue("导出/导入说明段应走 SettingsSectionDesc", importExport.contains("SettingsSectionDesc("))

        val conversion = codeOf("ConversionScreen.kt")
        assertTrue("格式转换页说明段也应走 SettingsSectionDesc", conversion.contains("SettingsSectionDesc("))
    }

    /** 简化版注释剥离（块注释 + 行注释）。本测试只读源代码文本，不依赖精确词法。 */
    private fun stripComments(text: String): String =
        text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("//[^\n]*"), "")
}
