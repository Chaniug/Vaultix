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
        // 2026-12-25：装饰玻璃材质抽成公共 `glassDecoDisc`（与底栏 Haze 同参数口径）——
        // 断言分两处读：按钮文件必须委托公共材质；公共材质文件必须 drawBehind + drawCircle + 无 border/shadow。
        val button = stripComments(src("glass/GlassIconButton.kt"))
        assertTrue("玻璃盘必须委托公共装饰材质 glassDecoDisc", button.contains("glassDecoDisc("))
        assertTrue("不得再画第二条描边弧（drawArc 会与描边错位成双线）", !button.contains("drawArc("))
        assertTrue(
            "⚠️ 不要再 Modifier.border：它在真机上呈八边形（用户两次截图）",
            !button.contains(".border("),
        )

        val deco = stripComments(src("glass/GlassDecoMaterial.kt"))
        assertTrue("公共材质必须 drawBehind 直绘", deco.contains(".drawBehind"))
        assertTrue("轮廓线必须 drawCircle（抗锯齿圆，border 会变八边形）", deco.contains("drawCircle("))
        assertTrue("必须画顶部柔光渐变", deco.contains("Brush.verticalGradient("))
        assertTrue("不得画 drawArc 双线", !deco.contains("drawArc("))
        assertTrue("不要 Modifier.border", !deco.contains(".border("))
        assertTrue("不要 Modifier.shadow", !deco.contains(".shadow("))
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
        // 2026-12-22 第六轮（用户：顶部 3 个按钮的液态玻璃显得有点大）：顶栏玻璃盘 = 36dp，
        // 比 48dp 触控盒小一圈（四周透明空气），触控 / 无障碍尺寸不变。
        assertTrue("顶栏玻璃盘 36dp", s.contains("val GLASS_BUTTON_DISC = 36.dp"))
        assertTrue("顶栏图标 22dp", s.contains("val ICON_SIZE = 22.dp"))
        assertTrue("FAB 图标 24dp", s.contains("val FAB_ICON_SIZE = 24.dp"))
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
        // 2026-12-25：填充/描边/柔光几何搬到公共材质 glassDecoMaterial —— 数值断言在那里。
        val s = stripComments(src("glass/GlassDecoMaterial.kt"))
        val light = Regex("""DECO_FILL_LIGHT\s*=\s*([0-9.]+)f""")
            .find(s)?.groupValues?.get(1)?.toFloat()
        val dark = Regex("""DECO_FILL_DARK\s*=\s*([0-9.]+)f""")
            .find(s)?.groupValues?.get(1)?.toFloat()
        assertTrue("浅色填充应 ≤ 0.30（更透）", light != null && light <= 0.30f)
        assertTrue("深色填充应 ≤ 0.30（更透）", dark != null && dark <= 0.30f)
        val edge = Regex("""DECO_EDGE_WIDTH\s*=\s*([0-9.]+)\.dp""")
            .find(s)?.groupValues?.get(1)?.toFloat()
        assertTrue("轮廓线应 ≤ 1dp（更细）", edge != null && edge <= 1.0f)
        assertTrue("公共材质需画细轮廓线（drawCircle）", s.contains("drawCircle("))
        assertTrue(
            "不要用 Modifier.shadow：Android 对圆形 Outline 的 elevation 阴影是八边形近似，顶栏按钮会变八边形",
            !s.contains(".shadow("),
        )
        assertTrue(
            "不要用 Modifier.border：真机上它的圆形描边同样是八边形（第六轮改 drawCircle）",
            !s.contains(".border("),
        )
        val button = stripComments(src("glass/GlassIconButton.kt"))
        assertTrue("按钮必须委托公共装饰材质", button.contains("glassDecoDisc("))
        // 顶部柔光必须淡出到透明（不能整块白雾铺满圆盘，会变成廉价塑料扣子）；
        // rim alpha 也不应超过 0.35（浅色 / 深色都要克制）。
        val extent = Regex("""DECO_SHEEN_EXTENT\s*=\s*([0-9.]+)f""")
            .find(s)?.groupValues?.get(1)?.toFloat()
        assertTrue("顶部柔光应在盘面内淡出（extent ∈ (0,1]）", extent != null && extent > 0f && extent <= 1f)
        val rimLight = Regex("""DECO_RIM_LIGHT\s*=\s*([0-9.]+)f""")
            .find(s)?.groupValues?.get(1)?.toFloat()
        val rimDark = Regex("""DECO_RIM_DARK\s*=\s*([0-9.]+)f""")
            .find(s)?.groupValues?.get(1)?.toFloat()
        assertTrue("顶部柔光浅色应 ≤ 0.35", rimLight != null && rimLight <= 0.35f)
        assertTrue("顶部柔光深色应 ≤ 0.35", rimDark != null && rimDark <= 0.35f)
    }

    @Test
    fun `装饰玻璃与按钮材质同值且菜单复用公共材质`() {
        // 2026-12-25 用户「玻璃的材质和效果需要和底栏的液态玻璃类似，避免发生突兀感」：
        // 公共装饰材质 GlassDecoMaterial 的数值必须与 GlassIconButton 的 GLASS_BUTTON_* 逐项相等。
        fun num(text: String, name: String): Float? =
            Regex(name + """\s*=\s*([0-9.]+)f""").find(text)?.groupValues?.get(1)?.toFloat()
        val deco = stripComments(src("glass/GlassDecoMaterial.kt"))
        val btn = stripComments(src("glass/GlassIconButton.kt"))
        for ((decoName, btnName) in listOf(
            "DECO_FILL_LIGHT" to "GLASS_BUTTON_FILL_LIGHT",
            "DECO_FILL_DARK" to "GLASS_BUTTON_FILL_DARK",
            "DECO_RIM_LIGHT" to "GLASS_BUTTON_RIM_LIGHT",
            "DECO_RIM_DARK" to "GLASS_BUTTON_RIM_DARK",
            "DECO_EDGE_LIGHT" to "GLASS_BUTTON_EDGE_LIGHT",
            "DECO_EDGE_DARK" to "GLASS_BUTTON_EDGE_DARK",
            "DECO_SHEEN_EXTENT" to "GLASS_BUTTON_SHEEN_EXTENT",
        )) {
            assertTrue("$decoName 必须与 $btnName 同值", num(deco, decoName) == num(btn, btnName))
        }
        // 菜单里的分组与按钮必须走公共装饰材质（不再自绘一套）
        val items = src("items/ItemsScreen.kt")
        assertTrue("玻璃菜单分组必须用 glassDecoPill", items.contains("glassDecoPill(shape = VaultixCorner.Panel"))
        assertTrue("菜单玻璃按钮必须用 glassDecoPill", items.contains("glassDecoPill(shape = VaultixCorner.Pill"))
        assertTrue("顶栏圆钮必须用 glassDecoDisc", btn.contains("glassDecoDisc("))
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
