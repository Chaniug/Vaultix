/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import io.vaultix.vaultix.ui.shell.dockIdleFocus
import io.vaultix.vaultix.ui.shell.dockLensOffsetX
import io.vaultix.vaultix.ui.shell.dockSlotFocus
import io.vaultix.vaultix.ui.shell.dockSlotTabIndex
import org.junit.Test

/**
 * 液态玻璃的门槛与配色单测。
 *
 * 这里**不**验证"画出来好不好看" —— 那只能在真机上看。可验证的是两类**会静默出错**的点：
 *
 * 1. **API 门槛**：`RenderEffect` 只有 API 31+ 有。低于 31 若仍声称"支持"，用户会看到
 *    开关打开、底栏却不糊 —— 表现为"开关坏了"，而且不报任何错。
 * 2. **填充必须带半透明（真模糊档）**：填充 alpha 一旦是 1.0，模糊结果会被整块盖掉，
 *    同样是"开了跟没开一样"。这条最容易在重构配色时被改坏。
 *
 * ## 2026-10-27 第二轮：真机截图证伪了第一版的两条"纪律"，这里补上反向锁定
 *
 * 第一版断言「深色更透」并以此为据取了 0.62 / 0.48。真机上一是**图标被一起糊掉**
 * （架构问题，单测测不到，见 `LiquidGlassSource` 的 KDoc），二是**深色下填充太薄**，
 * 玻璃与背景分不开。现在数值直接对齐 chrisbanes/Haze 的 `HazeMaterials` 五档
 * （**全部深色更实**），下面的用例把这个方向钉住。
 */
class LiquidGlassTest {

    /** API 门槛边界：正好 31 是真支持的起点，30 及以下是降级区。 */
    @Test
    fun `模糊能力以 API 31 为界`() {
        val cases = listOf(
            26 to false, // minSdk
            29 to false,
            30 to false, // Android 11，刚好不支持
            31 to true, // Android 12，支持起点
            33 to true,
            35 to true,
        )
        cases.forEach { (sdk, expected) ->
            assertThat(isLiquidGlassBlurSupported(sdk))
                .isEqualTo(expected)
            assertThat(shouldApplyBlur(requested = true, sdkInt = sdk))
                .isEqualTo(expected)
        }
    }

    /** 开关关闭时，任何系统版本都不挂模糊（不能因为系统支持就擅自开）。 */
    @Test
    fun `开关关闭时不挂模糊`() {
        listOf(26, 30, 31, 35).forEach { sdk ->
            assertThat(shouldApplyBlur(requested = false, sdkInt = sdk)).isFalse()
        }
    }

    /** 默认参数走真实 `Build.VERSION.SDK_INT`，别把写死的值传进业务调用点。 */
    @Test
    fun `默认参数取真实系统版本`() {
        assertThat(isLiquidGlassBlurSupported())
            .isEqualTo(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
    }

    /**
     * 真模糊档的填充必须半透明（否则模糊被盖掉），且**深色更实**。
     *
     * 「深色更实」是 Haze 五档的共同规律（0.55/0.65、0.65/0.80、0.80/0.90…）：
     * 深色主题下背景更暗、模糊结果更接近黑，填充再薄就分不清"玻璃"与"背景"。
     * 第一版取反了（深色 0.48 < 浅色 0.62），真机上玻璃透得连边界都看不出来。
     */
    @Test
    fun `真模糊档填充保持半透明且深色更实`() {
        assertThat(LiquidGlass.FILL_ALPHA_LIGHT).isLessThan(1f)
        assertThat(LiquidGlass.FILL_ALPHA_DARK).isLessThan(1f)
        assertThat(LiquidGlass.FILL_ALPHA_DARK).isGreaterThan(LiquidGlass.FILL_ALPHA_LIGHT)

        val surface = Color(0xFF1A1C1E)
        val light = liquidGlassStyle(darkTheme = false, surface = surface, onSurface = Color.Black)
        val dark = liquidGlassStyle(darkTheme = true, surface = surface, onSurface = Color.White)
        assertThat(light.fill.alpha).isLessThan(1f)
        assertThat(dark.fill.alpha).isLessThan(1f)
        assertThat(dark.fill.alpha).isGreaterThan(light.fill.alpha)
    }

    /** 填充色只改 alpha，不许改 RGB（底栏底色要跟着主题走）。 */
    @Test
    fun `填充只改透明度不改色相`() {
        val surface = Color(0xFF3366CC)
        val style = liquidGlassStyle(darkTheme = false, surface = surface, onSurface = Color.Black)
        assertThat(style.fill.red).isEqualTo(surface.red)
        assertThat(style.fill.green).isEqualTo(surface.green)
        assertThat(style.fill.blue).isEqualTo(surface.blue)
    }

    /** 描边深色下更淡；高光恒为白（受光边不随主题变色）。 */
    @Test
    fun `描边深色更淡且高光为白`() {
        val surface = Color(0xFF202020)
        val light = liquidGlassStyle(darkTheme = false, surface = surface, onSurface = Color.Black)
        val dark = liquidGlassStyle(darkTheme = true, surface = surface, onSurface = Color.White)
        assertThat(dark.stroke.alpha).isLessThan(light.stroke.alpha)
        assertThat(light.sheen).isEqualTo(Color.White)
        assertThat(dark.sheen).isEqualTo(Color.White)
    }

    /**
     * 降级档（无真模糊）必须**全不透明**。
     *
     * 第一版是"半透明 + 0.18 补偿"（约 0.80），理由是"补到接近不透"。
     * 那在真机上等于**文字能穿过底栏**：底栏浮在滚动列表上，半透明就意味着
     * 底下的条目从图标之间透出来，读不清 —— 这是"不可用"，不是"不够好看"。
     * Haze 对无模糊平台的做法同样是画 flat scrim（`fallbackColorEffect`）。
     * ⇒ 现在降级 = 实色底栏，与第一版的实心观感一致。
     */
    @Test
    fun `降级档直接不透明`() {
        assertThat(LiquidGlass.FALLBACK_ALPHA).isEqualTo(1f)
        val surface = Color(0xFF1A1C1E)
        listOf(true, false).forEach { dark ->
            val style = liquidGlassStyle(
                darkTheme = dark,
                surface = surface,
                onSurface = Color.White,
                blurAvailable = false,
            )
            assertThat(style.fill.alpha).isEqualTo(1f)
            assertThat(style.fill.red).isEqualTo(surface.red)
        }
    }

    /** 默认参数 `blurAvailable = true` —— 老调用点不掉进降级档。 */
    @Test
    fun `blurAvailable 默认按真模糊算`() {
        val surface = Color(0xFF1A1C1E)
        val default = liquidGlassStyle(darkTheme = true, surface = surface, onSurface = Color.White)
        val explicit = liquidGlassStyle(
            darkTheme = true,
            surface = surface,
            onSurface = Color.White,
            blurAvailable = true,
        )
        assertThat(default).isEqualTo(explicit)
        assertThat(default.fill.alpha).isLessThan(1f)
    }

    /** 上沿高光带只占顶部一小段，且不能是 0（否则玻璃退化成一块纯色）。 */
    @Test
    fun `上沿高光带比例合理`() {
        assertThat(LiquidGlass.EDGE_HIGHLIGHT_FRACTION).isGreaterThan(0f)
        assertThat(LiquidGlass.EDGE_HIGHLIGHT_FRACTION).isLessThan(0.5f)
        assertThat(LiquidGlass.TOP_SHEEN_ALPHA).isGreaterThan(0f)
        assertThat(LiquidGlass.TOP_SHEEN_ALPHA).isAtMost(1f)
    }

    /**
     * 深色判定看**实际底色亮度**，不看系统主题。
     *
     * 本 App 有独立的「主题模式」（浅/深/跟随系统）与 OLED 纯黑：App 设深色、系统浅色时，
     * 按系统判会把填充取成浅色档，玻璃立刻不透。这条第一版就有，保留防回归。
     */
    @Test
    fun `深浅判定取底色亮度而非系统主题`() {
        assertThat(isDarkSurface(Color(0xFF0D0E11))).isTrue()
        assertThat(isDarkSurface(Color(0xFF000000))).isTrue()
        assertThat(isDarkSurface(Color(0xFFFDFCFF))).isFalse()
        assertThat(isDarkSurface(Color.White)).isFalse()
    }

    // ── 2026-11-10 第四轮：沿轮廓光学 + 按压联动的数值判据 ──────────────

    /**
     * 饱和度是「玻璃能不能透出内容」的关键：只模糊会把彩色条目洗成中性灰。
     * 上界 1.6 是防「为了显色把颜色推到过曝」（Haze vibrancy / Prismal 常用 1.3~1.5）。
     */
    @Test
    fun `饱和度增益大于原图且不过曝`() {
        assertThat(LiquidGlass.SATURATION).isGreaterThan(1f)
        assertThat(LiquidGlass.SATURATION).isAtMost(1.6f)
    }

    /** 上沿受光 > 侧沿；镜面 rim > 内描边；折射深度 > 色散幅度。层次反了会像塑料板。 */
    @Test
    fun `镜面高光与折射规格层次正确`() {
        assertThat(LiquidGlass.SPECULAR_ALPHA).isGreaterThan(LiquidGlass.SPECULAR_TAIL_ALPHA)
        assertThat(LiquidGlass.SpecularWidth.value)
            .isGreaterThan(LiquidGlass.InnerStrokeWidth.value)
        assertThat(LiquidGlass.RefractionDepth.value)
            .isGreaterThan(LiquidGlass.ChromaticAberration.value)
        assertThat(LiquidGlass.FOCUS_SHEEN_ALPHA).isGreaterThan(0f)
    }

    /** 按压增益必须为正（只增强不反向），且默认态等于「完全没按」。 */
    @Test
    fun `按压增益只增强不反向且默认态是无按压`() {
        assertThat(LiquidGlass.PRESS_REFRACTION_GAIN).isGreaterThan(0f)
        assertThat(LiquidGlass.PRESS_SHEEN_GAIN).isGreaterThan(0f)
        val idle = GlassPress()
        assertThat(idle.intensity).isEqualTo(0f)
        assertThat(idle.focusX).isEqualTo(0.5f)
        assertThat(NoGlassPress.value).isEqualTo(idle)
    }

    /**
     * 5 个等分槽的焦点必须落在 (0,1) 内且严格递增，松手回到正中。
     * 这条钉住的是「焦点高光落在被按 tab 上沿」——写反或写成槽左边缘都会偏一整格。
     */
    @Test
    fun `槽位焦点覆盖整条底栏且松手回正中`() {
        val first = dockSlotFocus(0)
        val last = dockSlotFocus(4)
        assertThat(first).isGreaterThan(0f)
        assertThat(last).isLessThan(1f)
        assertThat(last).isGreaterThan(first)
        assertThat(dockIdleFocus()).isEqualTo(0.5f)
        (0..4).forEach { slot ->
            assertThat(dockSlotFocus(slot)).isEqualTo((slot + 0.5f) / 5f)
        }
    }

    /**
     * 局部放大镜槽位映射：5 个等分槽为「左 2 Tab + 中央 + + 右 2 Tab」。
     * 旧实现把 slot 2 误算成 tabs[1]，导致透镜在「+」上显示验证码、松手误切验证码。
     */
    @Test
    fun `放大镜槽位映射中央加号不指向任何Tab`() {
        assertThat(dockSlotTabIndex(0)).isEqualTo(0)
        assertThat(dockSlotTabIndex(1)).isEqualTo(1)
        assertThat(dockSlotTabIndex(2)).isNull()
        assertThat(dockSlotTabIndex(3)).isEqualTo(2)
        assertThat(dockSlotTabIndex(4)).isEqualTo(3)
        assertThat(dockSlotTabIndex(-1)).isNull()
        assertThat(dockSlotTabIndex(5)).isNull()
    }

    /**
     * 放大镜横向偏移必须与 DockRow 的 pointerInput 尺寸同口径：
     * 外层已扣 Spacing.md，DockRow 再扣 Spacing.sm ⇒ 只补一次 Spacing.sm。
     * x=0/1 恰好落在内容区左右缘，x=0.5 居中（offset 为 0）。
     */
    @Test
    fun `放大镜横向坐标只补一层内边距且与槽中心对齐`() {
        val boxWidth = 300.dp
        val pad = 8.dp
        assertThat(dockLensOffsetX(boxWidth, 0f)).isEqualTo(pad - boxWidth / 2f)
        assertThat(dockLensOffsetX(boxWidth, 1f)).isEqualTo(boxWidth / 2f - pad)
        assertThat(dockLensOffsetX(boxWidth, 0.5f)).isEqualTo(0.dp)
        // 槽 0/4 中心偏移应严格对称，且不额外内缩 Spacing.md
        assertThat(dockLensOffsetX(boxWidth, dockSlotFocus(0)).value)
            .isWithin(0.01f).of(-dockLensOffsetX(boxWidth, dockSlotFocus(4)).value)
        val expected = pad.value + (boxWidth.value - pad.value * 2) * dockSlotFocus(0) - boxWidth.value / 2f
        assertThat(dockLensOffsetX(boxWidth, dockSlotFocus(0)).value).isWithin(0.01f).of(expected)
    }

    /** #278 触摸光晕：强度落在 (0,1)、半径为正，且默认按压位置的 focusY 也是正中。 */
    @Test
    fun `触摸光晕规格合法且默认位置居中`() {
        assertThat(LiquidGlass.TOUCH_GLOW_PEAK).isGreaterThan(0f)
        assertThat(LiquidGlass.TOUCH_GLOW_PEAK).isLessThan(1f)
        assertThat(LiquidGlass.TOUCH_GLOW_REACH_FACTOR).isGreaterThan(0f)
        assertThat(GlassPress().focusY).isEqualTo(0.5f)
    }

    // ── 2026-11-11 第六轮（#280）：通透厚度 / 表面流光 / 透镜的数值判据 ──

    /**
     * 触摸光晕半径必须按「**半径**」口径定标。
     *
     * #278 传的是 `height × 0.9`，shader 却按 `exp(-d² / w)` 衰减（w 被当方差），
     * 有效半径缩成 `√w` ≈12px，真机上几乎看不见。本轮 shader 改成 `/ w²`，
     * 系数同步降到 0.42 ⇒ 60dp 胶囊 ≈156px × 0.42 ≈65px。
     * 上界 0.6 防有人改回「方差口径的大值」，下界 0.2 防光晕又缩成一个白点。
     */
    @Test
    fun `触摸光晕半径按半径口径定标`() {
        assertThat(LiquidGlass.TOUCH_GLOW_REACH_FACTOR).isGreaterThan(0.2f)
        assertThat(LiquidGlass.TOUCH_GLOW_REACH_FACTOR).isAtMost(0.6f)
    }

    /**
     * 厚度与表面流光都是「极淡的增益」，不是往玻璃上糊一层白。
     *
     * 表面光斑要比扫光带更亮（一个是点光源、一个是掠过的反射），
     * 绘制层的中心提亮要比 shader 内的更明显（前者在填充之上、后者在模糊内容里）。
     */
    @Test
    fun `通透厚度与表面流光强度克制`() {
        listOf(
            LiquidGlass.INNER_CLARITY_ALPHA,
            LiquidGlass.INNER_VIGNETTE_ALPHA,
            LiquidGlass.SURFACE_GLOW_ALPHA,
            LiquidGlass.SWEEP_ALPHA,
            LiquidGlass.SHADER_CLARITY,
        ).forEach { alpha ->
            assertThat(alpha).isGreaterThan(0f)
            assertThat(alpha).isLessThan(0.4f)
        }
        assertThat(LiquidGlass.SURFACE_GLOW_ALPHA).isGreaterThan(LiquidGlass.SWEEP_ALPHA)
        assertThat(LiquidGlass.INNER_CLARITY_ALPHA).isGreaterThan(LiquidGlass.SHADER_CLARITY)
    }

    /** 表面层几何规格：光斑 / 扫光带占比都在 (0,1)，倾斜量与透镜强度为正。 */
    @Test
    fun `表面层几何与透镜规格合法`() {
        assertThat(LiquidGlass.SURFACE_GLOW_RADIUS_FRACTION).isGreaterThan(0f)
        assertThat(LiquidGlass.SURFACE_GLOW_RADIUS_FRACTION).isLessThan(1f)
        assertThat(LiquidGlass.SWEEP_WIDTH_FRACTION).isGreaterThan(0f)
        assertThat(LiquidGlass.SWEEP_WIDTH_FRACTION).isLessThan(1f)
        assertThat(LiquidGlass.SWEEP_TILT_FRACTION).isGreaterThan(0f)
        assertThat(LiquidGlass.LENS_STRENGTH).isGreaterThan(0f)
    }

    // ── 2026-11-11 第七轮（#281）：常态磨砂 + 液态玻璃质感回提 ──────────

    /**
     * 开关关闭 ≠ 实色。用户要的是「不开液态玻璃时也能隐约看到下方内容」，
     * 所以 false 必须映射到 [DockMaterial.Frosted]，而不是回到旧的 `Surface` 分支。
     * 只有 **API < 31 没有 RenderEffect** 才允许降级实色（见 `无模糊能力时磨砂也降级为实色`）。
     */
    @Test
    fun `开关关闭映射为常态磨砂而非实色`() {
        assertThat(dockMaterialOf(false)).isEqualTo(DockMaterial.Frosted)
        assertThat(dockMaterialOf(true)).isEqualTo(DockMaterial.Liquid)
        assertThat(DockMaterial.entries).containsExactly(
            DockMaterial.Frosted,
            DockMaterial.Liquid,
        ).inOrder()
    }

    /**
     * 两档必须一眼分得出：磨砂更实（Haze regular）、液态玻璃更透。
     * 若两者 alpha 相等，设置开关就成了一个"什么都不改的开关"。
     */
    @Test
    fun `磨砂比液态玻璃更实且两档都保持半透明`() {
        listOf(
            LiquidGlass.FILL_ALPHA_LIGHT,
            LiquidGlass.FILL_ALPHA_DARK,
            LiquidGlass.FROSTED_FILL_ALPHA_LIGHT,
            LiquidGlass.FROSTED_FILL_ALPHA_DARK,
        ).forEach { alpha ->
            assertThat(alpha).isGreaterThan(0f)
            assertThat(alpha).isLessThan(1f)
        }
        assertThat(LiquidGlass.FROSTED_FILL_ALPHA_LIGHT)
            .isGreaterThan(LiquidGlass.FILL_ALPHA_LIGHT)
        assertThat(LiquidGlass.FROSTED_FILL_ALPHA_DARK)
            .isGreaterThan(LiquidGlass.FILL_ALPHA_DARK)

        val surface = Color(0xFF1A1C1E)
        val frosted = liquidGlassStyle(
            darkTheme = false,
            surface = surface,
            onSurface = Color.Black,
            material = DockMaterial.Frosted,
        )
        val liquid = liquidGlassStyle(
            darkTheme = false,
            surface = surface,
            onSurface = Color.Black,
            material = DockMaterial.Liquid,
        )
        assertThat(frosted.fill.alpha).isGreaterThan(liquid.fill.alpha)
        // 磨砂填充更实 ⇒ 描边反而要更淡，否则整圈发白。
        assertThat(frosted.stroke.alpha).isLessThan(liquid.stroke.alpha)
    }

    /**
     * #281 的核心反向修正：11-09 那轮把模糊降到 18dp、填充降到 0.38，
     * 用户反馈「质感和通透感很薄、整体效果不强」。这里把那两档钉成**不可回退的区间**。
     *
     * ⚠️ **#282 修订下界 0.45 → 0.42**：用户这轮反馈「开液态玻璃后透明效果还是不够」，
     *    填充降到 0.44。#281 的 0.45 下界是当时「防继续变薄」的一次调参，不是架构底线；
     *    真正的底线由**边缘厚度**（SPECULAR_ALPHA / 内阴影 / 模糊半径下界）钉住，本轮一个没动。
     *    ⚠️ 0.42 仍留着：防止有人借「更透」一路退回 0.38 那档「一大片雾」。
     *
     * ⚠️ **2026-12-21 标准配方（方案 A）改判**：对照开源配方后，「模糊大 + 填充实」
     *    这条被整体替换为「模糊小（3–8dp）+ 折射 ≥ 2× 模糊半径」——24dp 模糊被证伪
     *    （它把内容糊成灰雾、折射没有可弯折的高频细节）。所以：模糊半径 24 → 5dp、
     *    折射 5 → 14dp（2.8×）、色散 1.2 → 2.8dp、饱和 1.38 → 1.50、
     *    填充浅 0.44 → 0.34 / 深 0.46。断言改为钉新比例：模糊进 3–8dp、
     *    折射 ≥ 2× 模糊半径、填充仍 ≥ 0.30（防退回「一大片雾」）。
     */
    @Test
    fun `模糊保持小而折射至少两倍于模糊半径且填充不过实`() {
        assertThat(LiquidGlass.FrostedBlurRadius.value)
            .isGreaterThan(LiquidGlass.LiquidBlurRadius.value)
        assertThat(LiquidGlass.LiquidBlurRadius.value).isAtLeast(3f)
        assertThat(LiquidGlass.LiquidBlurRadius.value).isAtMost(8f)
        assertThat(LiquidGlass.FrostedBlurRadius.value).isAtMost(40f)
        assertThat(LiquidGlass.RefractionDepth.value)
            .isAtLeast(LiquidGlass.LiquidBlurRadius.value * 2f)
        assertThat(LiquidGlass.FILL_ALPHA_LIGHT).isAtLeast(0.30f)
        assertThat(LiquidGlass.FILL_ALPHA_LIGHT).isAtMost(0.65f)
        assertThat(LiquidGlass.SPECULAR_ALPHA).isAtLeast(0.55f)
    }

    /** 内阴影是 #281 新补的"厚度"：液态玻璃更厚，上沿只留一小部分暗度。 */
    @Test
    fun `内阴影规格合法且液态玻璃比磨砂更厚`() {
        assertThat(LiquidGlass.INNER_SHADOW_ALPHA)
            .isGreaterThan(LiquidGlass.FROSTED_INNER_SHADOW_ALPHA)
        assertThat(LiquidGlass.INNER_SHADOW_ALPHA).isGreaterThan(0f)
        assertThat(LiquidGlass.INNER_SHADOW_ALPHA).isLessThan(0.4f)
        assertThat(LiquidGlass.INNER_SHADOW_TOP_FACTOR).isGreaterThan(0f)
        assertThat(LiquidGlass.INNER_SHADOW_TOP_FACTOR).isLessThan(1f)
        assertThat(LiquidGlass.InnerShadowWidth.value)
            .isGreaterThan(LiquidGlass.SpecularWidth.value)
    }

    /** 默认材质仍是液态玻璃：老调用点（含既有 14 条配色用例）行为不变。 */
    @Test
    fun `默认材质保持液态玻璃`() {
        val surface = Color(0xFF202020)
        val default = liquidGlassStyle(
            darkTheme = true,
            surface = surface,
            onSurface = Color.White,
        )
        val explicit = liquidGlassStyle(
            darkTheme = true,
            surface = surface,
            onSurface = Color.White,
            material = DockMaterial.Liquid,
        )
        assertThat(default).isEqualTo(explicit)
    }

    /** 半透明 + 无模糊 = 列表文字穿过底栏，两档材质都必须降级成实色。 */
    @Test
    fun `无模糊能力时磨砂也降级为实色`() {
        listOf(DockMaterial.Frosted, DockMaterial.Liquid).forEach { material ->
            listOf(true, false).forEach { dark ->
                val style = liquidGlassStyle(
                    darkTheme = dark,
                    surface = Color(0xFF101010),
                    onSurface = Color.White,
                    blurAvailable = false,
                    material = material,
                )
                assertThat(style.fill.alpha).isEqualTo(1f)
            }
        }
    }

    // ── 2026-11-12 第九轮（#283）：深色光照档 ──────────────────────────

    /**
     * 深色档只收敛**光照强度**，不改色相、不动边缘厚度。
     *
     * 用户反馈深色底栏「外围有点脏脏的」，根因是白高光 0.48/0.62 + 黑内阴影 +
     * 8dp 黑外影三者全开满。修法不是把白边改成灰、或把黑影换成浅色 glow
     * （Material 明确 "Don't use light glows in place of dark shadows"，且会丢掉
     * 受光/背光的方向感），而是由 style 统一按强度缩放。
     *
     * ⚠️ 这条钉住「浅色档一个数值没动」：深色收敛不能顺手把浅色也调淡。
     */
    @Test
    fun `深色光照档收敛强度但保持受光色相`() {
        val surface = Color(0xFF1A1C1E)
        val light = liquidGlassStyle(darkTheme = false, surface = surface, onSurface = Color.Black)
        val dark = liquidGlassStyle(darkTheme = true, surface = surface, onSurface = Color.White)

        // 色相：受光边恒为白、暗部恒为黑（既有 `描边深色更淡且高光为白` 继续钉 sheen）
        assertThat(light.sheen).isEqualTo(Color.White)
        assertThat(dark.sheen).isEqualTo(Color.White)
        assertThat(light.sheenAt(0.5f).red).isEqualTo(1f)
        assertThat(dark.sheenAt(0.5f).red).isEqualTo(1f)
        assertThat(light.shadeAt(0.5f).red).isEqualTo(0f)
        assertThat(dark.shadeAt(0.5f).red).isEqualTo(0f)

        // 强度：浅色档 scale 恒 1，深色一律更弱
        assertThat(light.sheenScale).isEqualTo(1f)
        assertThat(light.shadeScale).isEqualTo(1f)
        assertThat(dark.sheenScale).isLessThan(light.sheenScale)
        assertThat(dark.shadeScale).isLessThan(light.shadeScale)
        assertThat(dark.sheenAt(LiquidGlass.TOP_SHEEN_ALPHA).alpha)
            .isLessThan(light.sheenAt(LiquidGlass.TOP_SHEEN_ALPHA).alpha)
        assertThat(dark.shadeAt(LiquidGlass.INNER_SHADOW_ALPHA).alpha)
            .isLessThan(light.shadeAt(LiquidGlass.INNER_SHADOW_ALPHA).alpha)
    }

    /**
     * 深色档的绝对数值落进调研到的规范区间，且外圈阴影明显小于浅色。
     *
     * Apple 深色玻璃 specular 建议从 0.1–0.2 起步、阴影 keep mild（≈0.12）；
     * 0.62 × 0.35 = 0.217 落在区间内，0.18 × 0.45 = 0.081 的黑线不再压出脏边。
     * 8dp → 2dp 对应 Material「深色 elevation 靠表面色阶，不靠自定义 drop shadow」。
     */
    @Test
    fun `深色档高光与阴影落在规范区间`() {
        assertThat(LiquidGlass.DARK_SHEEN_SCALE).isGreaterThan(0f)
        assertThat(LiquidGlass.DARK_SHEEN_SCALE).isLessThan(1f)
        assertThat(LiquidGlass.DARK_SHADE_SCALE).isGreaterThan(0f)
        assertThat(LiquidGlass.DARK_SHADE_SCALE).isLessThan(1f)
        val darkSpecularPeak = LiquidGlass.SPECULAR_ALPHA * LiquidGlass.DARK_SHEEN_SCALE
        assertThat(darkSpecularPeak).isAtLeast(0.10f)
        assertThat(darkSpecularPeak).isAtMost(0.30f)
        assertThat(LiquidGlass.RIM_LINE_ALPHA * LiquidGlass.DARK_SHADE_SCALE)
            .isLessThan(0.10f)

        val surface = Color(0xFF1A1C1E)
        val light = liquidGlassStyle(darkTheme = false, surface = surface, onSurface = Color.Black)
        val dark = liquidGlassStyle(darkTheme = true, surface = surface, onSurface = Color.White)
        assertThat(light.shadowElevation).isEqualTo(LiquidGlass.ShadowElevation)
        assertThat(dark.shadowElevation).isEqualTo(LiquidGlass.DarkShadowElevation)
        assertThat(dark.shadowElevation.value).isLessThan(light.shadowElevation.value)
        assertThat(dark.shadowElevation.value).isAtLeast(0f)
    }
}
