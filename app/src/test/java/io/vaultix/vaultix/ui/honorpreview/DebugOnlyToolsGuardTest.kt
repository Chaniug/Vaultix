/*
 * Vaultix — app tests
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.vaultix.ui.honorpreview

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 正式 Release 包隔离门禁（2026-12-30 用户拍板）：
 * 「预览无缝过渡效果」与「荣耀原生能力」组（液态玻璃体验场、安全自检）属于 dev 调试内容，
 * 不得进入正式版 —— UI 入口必须由 `isDevBuild` 控制，且 4 个调试 Activity 必须带启动硬守卫。
 */
class DebugOnlyToolsGuardTest {

    private fun src(rel: String): String {
        val base = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
        // 本地 Windows 检出为 CRLF，CI(LF) 为 LF；统一规范化后再做精确片段断言，
        // 否则同一份源码在两边得出相反结论（与业务无关的环境假红）。
        return File(base, "java/io/vaultix/vaultix/$rel").readText().replace("\r\n", "\n")
    }

    @Test
    fun `设置页预览入口与荣耀能力组仅在isDevBuild下显示`() {
        val s = src("ui/settings/AppearanceScreen.kt")
        assertTrue("预览无缝过渡效果入口必须受 isDevBuild 控制",
            s.contains("if (isDevBuild && supported && sharedViewEnabled == true)"))
        assertTrue("荣耀原生能力整组必须只在 isDevBuild 时渲染",
            s.contains("if (isDevBuild) {\n        HonorCapabilitySection()\n    }"))
    }

    @Test
    fun `四个调试演示Activity在Release中启动即关闭`() {
        val files = listOf(
            "ui/motionpreview/SharedViewPreviewActivity.kt",
            "ui/motionpreview/SharedViewDetailPreviewActivity.kt",
            "ui/honorpreview/HonorTranslucentPreviewActivity.kt",
            "ui/honorpreview/HonorSecuritySelfCheckActivity.kt",
        )
        files.forEach { rel ->
            val text = src(rel)
            assertTrue("$rel 必须有 isDevBuild 硬守卫（非 dev 包立即 finish）",
                text.contains("if (!io.vaultix.vaultix.isDevBuild)") || text.contains("if (!isDevBuild)"))
        }
    }

    @Test
    fun `isDevBuild在正式Release下恒为false`() {
        val devFile = File("src/main/java/io/vaultix/vaultix/DevBuild.kt").takeIf { it.isFile }
            ?: File("app/src/main/java/io/vaultix/vaultix/DevBuild.kt")
        val txt = devFile.readText()
        assertTrue("isDevBuild 必须绑定 BuildConfig.DEBUG || BuildConfig.PREVIEW_BUILD（正式版两者均 false）",
            txt.contains("BuildConfig.DEBUG || BuildConfig.PREVIEW_BUILD"))
    }
}
