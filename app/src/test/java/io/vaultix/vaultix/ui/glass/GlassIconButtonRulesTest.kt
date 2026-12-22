/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 顶栏 / 页面按钮液态玻璃化（2026-12-22）的源码规范防退化测试。
 *
 * 这些是「编译能过、detekt 查不到、真机上才发现」的不变量：
 * 1. 玻璃按钮必须 `source = null`（顶栏在录源子树内，采样自己会递归 / 错位）；
 * 2. 关闭时必须回退裸按钮（非玻璃档观感不变），且档位自决读 LocalLiquidGlassEnabled；
 * 3. 四个目标界面（密码 / 验证码 / 卡包 / 通行密钥）的顶栏与 FAB 都已接线。
 */
class GlassIconButtonRulesTest {

    private val mainRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val uiDir = File(mainRoot, "java/io/vaultix/vaultix/ui")
    private fun src(rel: String): String = File(uiDir, rel).readText()

    private fun stripComments(text: String): String = text
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .replace(Regex("//[^\\n]*"), "")

    @Test
    fun `玻璃珠用null源避免录源子树内递归采样`() {
        val s = stripComments(src("glass/GlassIconButton.kt"))
        assertTrue(
            "LiquidGlassLayer 必须 source = null（顶栏按钮在录源子树内，采样自己会递归）",
            s.contains("source = null"),
        )
        assertTrue("必须挂 LiquidGlassLayer 装饰性玻璃", s.contains("LiquidGlassLayer("))
    }

    @Test
    fun `档位自决读CompositionLocal且关闭回退裸按钮`() {
        val s = stripComments(src("glass/GlassIconButton.kt"))
        assertTrue("必须读 LocalLiquidGlassEnabled 自决档位", s.contains("LocalLiquidGlassEnabled.current"))
        assertTrue("关闭时必须回退 IconButton", s.contains("IconButton(onClick = onClick"))
        assertTrue("FAB 关闭时必须回退 FloatingActionButton", s.contains("FloatingActionButton(onClick = onClick"))
    }

    @Test
    fun `尺寸不变量48dp顶栏与56dpFab`() {
        val s = stripComments(src("glass/GlassIconButton.kt"))
        assertTrue("顶栏触控盒 48dp", s.contains("val BUTTON_SIZE = 48.dp"))
        assertTrue("FAB 触控盒 56dp", s.contains("val FAB_SIZE = 56.dp"))
    }

    @Test
    fun `四个目标界面顶栏按钮已接线`() {
        val items = src("items/ItemsScreen.kt")
        val totp = src("totp/TotpCodesScreen.kt")
        val card = src("cardwallet/CardWalletScreen.kt")
        val passkey = src("passkeys/PasskeysScreen.kt")
        assertTrue("密码页搜索/显示选项需走玻璃按钮", items.contains("GlassIconButton("))
        assertTrue("验证码页需走玻璃按钮", totp.contains("GlassIconButton("))
        assertTrue("卡包页需走玻璃按钮", card.contains("GlassIconButton("))
        assertTrue("通行密钥页需走玻璃按钮", passkey.contains("GlassIconButton("))
    }

    @Test
    fun `玻璃按钮更透更细`() {
        // 2026-12-22 第四轮：用户「和界面格格不入、应该更细更透」→ 填充压到 ≤ 0.30，
        // 轮廓线 ≤ 1dp，并补淡投影；回退到 0.58 那种实心灰珠会让顶栏再次突兀。
        val s = stripComments(src("glass/GlassIconButton.kt"))
        val light = Regex("""GLASS_BUTTON_FILL_LIGHT\s*=\s*([0-9.]+)f""")
            .find(s)?.groupValues?.get(1)?.toFloat()
        val dark = Regex("""GLASS_BUTTON_FILL_DARK\s*=\s*([0-9.]+)f""")
            .find(s)?.groupValues?.get(1)?.toFloat()
        assertTrue("浅色填充应 ≤ 0.30（更透）", light != null && light <= 0.30f)
        assertTrue("深色填充应 ≤ 0.30（更透）", dark != null && dark <= 0.30f)
        val edge = Regex("""GLASS_BUTTON_EDGE_WIDTH\s*=\s*([0-9.]+)\.dp""")
            .find(s)?.groupValues?.get(1)?.toFloat()
        assertTrue("轮廓线应 ≤ 1dp（更细）", edge != null && edge <= 1.0f)
        assertTrue("按钮需画细轮廓线", s.contains("border("))
        assertTrue(
            "不要用 Modifier.shadow：Android 对圆形 Outline 的 elevation 阴影是八边形近似，顶栏按钮会变八边形",
            !s.contains(".shadow("),
        )
    }

    @Test
    fun `三页FAB已玻璃化`() {
        listOf(
            "totp/TotpCodesScreen.kt",
            "cardwallet/CardWalletScreen.kt",
            "passkeys/PasskeysScreen.kt",
        ).forEach { rel ->
            assertTrue(
                "$rel 的 FAB 必须走 GlassFab",
                src(rel).contains("GlassFab("),
            )
        }
    }
}
