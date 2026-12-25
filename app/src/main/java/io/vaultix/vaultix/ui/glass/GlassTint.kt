/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.ui.graphics.Color

/**
 * 夜间玻璃 tint（人因驱动，2026-12-21 晚第六轮）。
 *
 * 色相 H 不变 ⇒「每类一色」的记忆点还在；只动 S / V：
 * - 饱和度补到 ≥ [NIGHT_GLASS_SATURATION_MIN]：降亮度后不发灰；
 * - 亮度压到 ≤ [NIGHT_GLASS_VALUE_MAX]：大面积色块在暗环境里不眩光（面积-亮度效应）。
 *
 * 例：粉彩淡紫蓝 `#D9DBFA`（V 0.98 / S 0.13，直接叠上去是一块亮板）→ 深蓝紫
 * （V ≈ 0.46 / S ≈ 0.34），读作「玻璃里的蓝紫」而不是「亮色塑料片」。
 *
 * 消费：`AddActionSheet` 的玻璃卡片（`drawGlassCard`）的 5 个固定色相 + 主卡。
 */
internal fun nightGlassTint(
    base: Color,
    /** 主卡（新建登录）单独提一档亮度做强调。 */
    strong: Boolean = false,
): Color {
    // 2026-12-25 实机复核：统一 HSV clamp（S.coerceIn + V.coerceAtMost）无论怎么调刻度，
    // 都会把 9 个低饱和粉彩压进同一个窄区间，叠 baseAlpha=0.74 后屏幕色差几乎为零。
    // 改为 M3 Dark Tonal / Fixed Dim **按色相锚点直定目标 S/V**：保留原色相 H，
    // 每类给独立且克制的饱和度与明度（源色 V 0.68~0.78，叠 0.74 后屏幕 ≈0.50~0.58），
    // 色差一眼可辨、夜里不眩光；主卡再提 +0.08 做品牌蓝强调。
    val hsv = rgbToHsv(base.red, base.green, base.blue)
    val anchor = NIGHT_TONE_ANCHORS.minByOrNull { a ->
        val d = kotlin.math.abs(hsv[0] - a[0])
        minOf(d, 360f - d)
    } ?: return base
    val v = if (strong) (anchor[2] + HERO_NIGHT_VALUE_BOOST).coerceAtMost(0.88f) else anchor[2]
    return hsvToColor(hsv[0], anchor[1], v)
}

/**
 * 深色玻璃色相锚点：(色相中心°, 目标 S, 目标 V)，按色相最近匹配。
 * 覆盖「+」面板 9 个色相；纯 Kotlin 计算，JVM 单测可直接验证。
 */
private val NIGHT_TONE_ANCHORS = listOf(
    floatArrayOf(33f, 0.62f, 0.76f),   // 身份信息 · 琥珀
    floatArrayOf(42f, 0.60f, 0.78f),   // 密码生成器 · 暖金
    floatArrayOf(130f, 0.58f, 0.68f),  // 私密笔记 · 薄荷绿
    floatArrayOf(170f, 0.62f, 0.68f),  // Wi-Fi 网络 · 青绿
    floatArrayOf(204f, 0.62f, 0.78f),  // SSH 密钥 · 天蓝
    floatArrayOf(222f, 0.55f, 0.78f),  // 登录 / 新建登录 · 品牌蓝紫
    floatArrayOf(270f, 0.48f, 0.76f),  // 二维码 · 淡紫
    floatArrayOf(347f, 0.54f, 0.76f),  // 银行卡 · 樱粉
)

private const val HERO_NIGHT_VALUE_BOOST = 0.08f

/**
 * B 版「iOS Liquid Glass 薄色相」的色相源：保留粉彩原色相 H，把饱和度提到 0.58~0.78、
 * 明度定 1.0，供低 alpha（≈0.24）薄叠在中性玻璃底上。深浅同构，色差由色相光晕而非整块填色承担。
 */
internal fun liquidThinTint(base: Color): Color {
    val hsv = rgbToHsv(base.red, base.green, base.blue)
    return hsvToColor(
        hsv[0],
        (hsv[1] * LIQUID_THIN_SATURATION_GAIN).coerceIn(
            LIQUID_THIN_SATURATION_MIN,
            LIQUID_THIN_SATURATION_MAX,
        ),
        1f,
    )
}

private const val LIQUID_THIN_SATURATION_GAIN = 3.0f
private const val LIQUID_THIN_SATURATION_MIN = 0.58f
private const val LIQUID_THIN_SATURATION_MAX = 0.78f

/** RGB(0..1) → HSV（H 0..360，S/V 0..1）；纯 Kotlin，供 [nightGlassTint] 与单测共用。 */
private fun rgbToHsv(r: Float, g: Float, b: Float): FloatArray {
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val d = max - min
    val h = when {
        d == 0f -> 0f
        max == r -> HSV_SECTOR * (((g - b) / d) % HSV_SECTORS)
        max == g -> HSV_SECTOR * (((b - r) / d) + HSV_SECTOR_GREEN)
        else -> HSV_SECTOR * (((r - g) / d) + HSV_SECTOR_BLUE)
    }
    val s = if (max == 0f) 0f else d / max
    return floatArrayOf(if (h < 0f) h + HSV_FULL_DEGREES else h, s, max)
}

/** HSV（H 0..360，S/V 0..1）→ Compose Color。 */
private fun hsvToColor(h: Float, s: Float, v: Float): Color {
    val c = v * s
    val x = c * (1f - kotlin.math.abs((h / HSV_SECTOR) % 2f - 1f))
    val m = v - c
    val (r1, g1, b1) = when {
        h < HSV_SECTOR -> Triple(c, x, 0f)
        h < HSV_SECTOR_120 -> Triple(x, c, 0f)
        h < HSV_SECTOR_180 -> Triple(0f, c, x)
        h < HSV_SECTOR_240 -> Triple(0f, x, c)
        h < HSV_SECTOR_300 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r1 + m, g1 + m, b1 + m)
}

/** HSV 换算常量（纯 Kotlin 版，见 [nightGlassTint]）。 */
private const val HSV_SECTOR = 60f
private const val HSV_SECTORS = 6f
private const val HSV_SECTOR_GREEN = 2f
private const val HSV_SECTOR_BLUE = 4f
private const val HSV_FULL_DEGREES = 360f
private const val HSV_SECTOR_120 = 120f
private const val HSV_SECTOR_180 = 180f
private const val HSV_SECTOR_240 = 240f
private const val HSV_SECTOR_300 = 300f

/**
 * 液态玻璃「主键」玻璃珠内加号的**固定墨色**（2026-12-21 晚第九轮：D′ 内嵌玻璃珠）。
 *
 * ⚠️ 不能读 `colorScheme.primary`：用户浅色主题开着 Material You **动态取色**（设备确认
 * `dynamic_color=true`），`primary` 是壁纸派生色（可能是灰紫 / 绿 / 粉，饱和度由系统方案定）——
 * 曾经直接把 `primary` 当「+」的 tint，结果加号成了一块灰紫方块（「色泽不对」）。
 * ⇒ 玻璃珠本身是**无色玻璃**（浅色白玻璃 / 深色烟灰蓝玻璃，见 `drawGlassBubble`），
 * 加号墨色用固定值：浅色品牌蓝 `#3B5BC4`、深色浅蓝 `#A9C0FF`（夜里不刺眼）。
 * 壁纸 / 强调色档位怎么换，玻璃珠都是同一块。
 */
internal val GlassBubbleInkLight = Color(0xFF3B5BC4)
internal val GlassBubbleInkDark = Color(0xFFA9C0FF)

/**
 * 顶栏 / 页面玻璃图标按钮（`GlassIconButton` / `GlassFab`）的墨色（2026-12-22 第三轮）：
 * 参考手机相册的液态玻璃圆钮 —— **中性深灰**图标（浅色 `#222226` / 深色 `#ECECEF`），
 * 不再用品牌蓝：蓝图标压在半透明灰玻璃珠上发跳、显廉价。
 * 固定值，不跟动态取色走（理由同 [GlassBubbleInkLight]）。
 */
internal val GlassButtonInkLight = Color(0xFF222226)
internal val GlassButtonInkDark = Color(0xFFECECEF)

