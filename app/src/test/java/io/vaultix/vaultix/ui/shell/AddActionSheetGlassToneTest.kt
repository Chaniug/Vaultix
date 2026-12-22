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
}
