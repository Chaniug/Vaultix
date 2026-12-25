/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.shell

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.FormTypeChoice
import io.vaultix.vaultix.ui.common.labelRes
import io.vaultix.vaultix.ui.glass.GlassButtonInkDark
import io.vaultix.vaultix.ui.glass.GlassButtonInkLight
import io.vaultix.vaultix.ui.glass.liquidThinTint
import io.vaultix.vaultix.ui.glass.nightGlassTint
import java.io.File
import kotlin.math.max
import kotlin.math.min
import org.junit.Test

/**
 * 「+」面板玻璃卡片粉彩 + 玻璃按钮中性墨色的单测（2026-12-22 第三轮）。
 *
 * 用户反馈「彩色玻璃配色 / 材质没有高级感，按钮颜色也不好看」→ 换低饱和粉彩 + 中性深灰图标。
 * 用 HSV 阈值钉住：粉彩 = 高明度（V ≥ 0.88）+ 低饱和（S ≤ 0.22）；按钮墨色 = 近中性（通道差 ≤ 0.06）。
 */
class AddActionSheetGlassToneTest {

    private fun saturation(c: Color): Float {
        val hi = max(c.red, max(c.green, c.blue))
        val lo = min(c.red, min(c.green, c.blue))
        return if (hi <= 0f) 0f else (hi - lo) / hi
    }

    private fun value(c: Color): Float = max(c.red, max(c.green, c.blue))

    @Test
    fun `玻璃类型卡全部是高明度低饱和粉彩`() {
        val choices = listOf(
            FormTypeChoice.Real(VaultItemType.Login),
            FormTypeChoice.Real(VaultItemType.SecureNote),
            FormTypeChoice.Real(VaultItemType.Card),
            FormTypeChoice.Real(VaultItemType.Identity),
            FormTypeChoice.Real(VaultItemType.SshKey),
            FormTypeChoice.Wifi,
            FormTypeChoice.Barcode,
        )
        for (choice in choices) {
            val tint = glassTintFor(choice)
            assertWithMessage("$choice 的明度应 ≥ 0.88").that(value(tint)).isAtLeast(0.88f)
            assertWithMessage("$choice 的饱和度应 ≤ 0.22").that(saturation(tint)).isAtMost(0.22f)
        }
    }

    @Test
    fun `夜间玻璃色不再同色系且亮度提亮`() {
        // 2026-12-25 A 套餐：夜间变换保留各类别之间的饱和度差异（不再全部塌成同一块），
        // 亮度上限 0.60（M3 fixed dim 分层，详见下方阈值说明）。
        val choices = listOf(
            FormTypeChoice.Real(VaultItemType.Login),
            FormTypeChoice.Real(VaultItemType.SecureNote),
            FormTypeChoice.Real(VaultItemType.Card),
            FormTypeChoice.Real(VaultItemType.Identity),
            FormTypeChoice.Real(VaultItemType.SshKey),
            FormTypeChoice.Wifi,
            FormTypeChoice.Barcode,
        )
        val nightSats = choices.map { nightGlassTint(glassTintFor(it)) }.map { saturation(it) }
        assertWithMessage("夜间各类别饱和度不应全部相同（否则塌成同色系）")
            .that(nightSats.distinct().size).isAtLeast(3)
        val nightVals = choices.map { nightGlassTint(glassTintFor(it)) }.map { value(it) }
        // 2026-12-25 A 套餐「M3 fixed 分层」实机复核：统一 HSV clamp 无论调哪个刻度
        // 都会把 9 个粉彩压进同一窄区间（实机几乎看不出色差）。改为按色相锚点直定
        // 目标 S/V：源色 V 0.68~0.78，叠 baseAlpha=0.74 后屏幕实际 ≈0.50~0.58；
        // 文字墨同步提到 0.98 近实白。此处断言的是**源色** V（未叠 alpha）。
        assertWithMessage("夜间玻璃源色亮度应在 0.64~0.82（叠 alpha 后屏幕 ≈0.50~0.58）")
            .that(nightVals.max()).isAtMost(0.82f)
        assertWithMessage("夜间玻璃源色亮度不应低于 0.64（会读成脏黑块）")
            .that(nightVals.min()).isAtLeast(0.64f)
        assertWithMessage("夜间各类别饱和度应拉开（≥0.45，否则又是同色系）")
            .that(nightSats.max()).isAtLeast(0.45f)
        // 色相：Identity 不再与 Login 同色相（原都 ~226°）
        val hueLogin = hueOf(glassTintFor(FormTypeChoice.Real(VaultItemType.Login)))
        val hueId = hueOf(glassTintFor(FormTypeChoice.Real(VaultItemType.Identity)))
        assertWithMessage("身份信息与登录的色相必须拉差 ≥ 90°（原两者撞色）")
            .that(Math.abs(hueLogin - hueId)).isAtLeast(90f)
    }

    private fun hueOf(c: Color): Float {
        val max = maxOf(c.red, c.green, c.blue)
        val min = minOf(c.red, c.green, c.blue)
        val d = max - min
        if (d == 0f) return 0f
        val h = when (max) {
            c.red -> 60f * (((c.green - c.blue) / d) % 6f)
            c.green -> 60f * (((c.blue - c.red) / d) + 2f)
            else -> 60f * (((c.red - c.green) / d) + 4f)
        }
        return if (h < 0f) h + 360f else h
    }

    @Test
    fun `玻璃按钮墨色为中性灰`() {
        for (ink in listOf(GlassButtonInkLight, GlassButtonInkDark)) {
            val spread =
                max(ink.red, max(ink.green, ink.blue)) - min(ink.red, min(ink.green, ink.blue))
            assertThat(spread).isAtMost(0.06f)
        }
    }

    @Test
    fun `面板条码短标签为二维码其余沿用原标签`() {
        // 3 列卡宽约 100dp，「条码/二维码」6 字在 13sp 下会折出孤字行（用户截图反馈）。
        assertThat(tileLabelRes(FormTypeChoice.Barcode)).isEqualTo(R.string.dock_add_barcode)
        val others = listOf(
            FormTypeChoice.Real(VaultItemType.Login),
            FormTypeChoice.Real(VaultItemType.SecureNote),
            FormTypeChoice.Real(VaultItemType.Card),
            FormTypeChoice.Real(VaultItemType.Identity),
            FormTypeChoice.Real(VaultItemType.SshKey),
            FormTypeChoice.Wifi,
        )
        for (choice in others) {
            assertThat(tileLabelRes(choice)).isEqualTo(choice.labelRes())
        }
    }

    @Test
    fun `面板类型图标为Canvas自绘实心剪影`() {
        // Material 的 Filled 图标里 Notes / CreditCard / Language 仍是线条风格（用户「没做出来效果」），
        // 所以玻璃卡图标改为 Canvas 自绘实心剪影；回归到 Icon 线条图标会再次「没有剪影效果」。
        val mainRoot = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
        val src = File(mainRoot, "java/io/vaultix/vaultix/ui/shell/AddActionSheet.kt").readText()
        assertWithMessage("类型图标应走 GlassTileGlyph（Canvas 自绘实心剪影）")
            .that(src.contains("GlassTileGlyph("))
            .isTrue()
        assertWithMessage("不得残留 Outlined 线条图标")
            .that(src.contains("Icons.Outlined") || src.contains("automirrored.outlined"))
            .isFalse()
        assertWithMessage("不得再用 Material Filled 图标顶替剪影")
            .that(src.contains("Icons.Filled.CreditCard") || src.contains("Icons.Filled.Language"))
            .isFalse()
    }

    @Test
    fun `玻璃类型卡不再用两行副标题避免窄卡截断`() {
        // 2026-12-22 第七轮（用户 17:37 截图「彩色玻璃的文案不对，显示有问题」）：
        // 第六轮左对齐横排 + 副标题在 3 列窄卡（≈100dp）里只给文字留 ~36dp，
        // 全被截成「安全…」「隐私文…」。回到居中堆叠 + 单行短标签，不得回退到副标题。
        val mainRoot = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
        val src = File(mainRoot, "java/io/vaultix/vaultix/ui/shell/AddActionSheet.kt").readText()
        assertWithMessage("不得残留副标题映射 tileSubLabelRes")
            .that(src.contains("tileSubLabelRes"))
            .isFalse()
        assertWithMessage("玻璃类型卡应居中堆叠（Alignment.CenterHorizontally）")
            .that(src.contains("Alignment.CenterHorizontally"))
            .isTrue()
        val strings = File(mainRoot, "res/values/strings.xml").readText()
        assertWithMessage("副标题字符串应按需清理（dock_add_sub_ 已废弃）")
            .that(strings.contains("dock_add_sub_"))
            .isFalse()
    }

    @Test
    fun `主卡品牌蓝强调与常规粉彩分层`() {
        val mainRoot = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
        val src = File(mainRoot, "java/io/vaultix/vaultix/ui/shell/AddActionSheet.kt").readText()
        val hero = Regex("""GLASS_TINT_HERO\s*=\s*Color\(0xFF([0-9A-Fa-f]{6})\)""")
            .find(src)?.groupValues?.get(1)
        val login = Regex("""GLASS_TINT_LOGIN\s*=\s*Color\(0xFF([0-9A-Fa-f]{6})\)""")
            .find(src)?.groupValues?.get(1)
        assertWithMessage("主卡必须有独立色值做品牌蓝强调（不与常规登录卡同色）")
            .that(hero != null && hero != login)
            .isTrue()
    }

    @Test
    fun `B版薄色相保留色相且拉开饱和度`() {
        val choices = listOf(
            FormTypeChoice.Real(VaultItemType.Login),
            FormTypeChoice.Real(VaultItemType.SecureNote),
            FormTypeChoice.Real(VaultItemType.Card),
            FormTypeChoice.Real(VaultItemType.Identity),
            FormTypeChoice.Real(VaultItemType.SshKey),
            FormTypeChoice.Wifi,
            FormTypeChoice.Barcode,
        )
        for (choice in choices) {
            val base = glassTintFor(choice)
            val thin = liquidThinTint(base)
            assertWithMessage("$choice 薄色相应保留原色相")
                .that(Math.abs(hueOf(base) - hueOf(thin))).isAtMost(2f)
            assertWithMessage("$choice 薄色相饱和度应 ≥0.58（薄叠后仍可辨色）")
                .that(saturation(thin)).isAtLeast(0.58f)
        }
        val mainRoot = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
        val src = File(mainRoot, "java/io/vaultix/vaultix/ui/shell/AddActionSheet.kt").readText()
        assertWithMessage("B 版薄色绘制函数应在位")
            .that(src.contains("drawLiquidThinCard(")).isTrue()
    }
}
