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
import androidx.compose.ui.graphics.toArgb

/**
 * 夜间玻璃 tint（人因驱动，2026-12-21 晚第六轮）。
 *
 * 色相 H 不变 ⇒「每类一色」的记忆点还在；只动 S / V：
 * - 饱和度补到 ≥ [NIGHT_GLASS_SATURATION_MIN]：降亮度后不发灰；
 * - 亮度压到 ≤ [NIGHT_GLASS_VALUE_MAX]：大面积色块在暗环境里不眩光（面积-亮度效应）。
 *
 * 例：深色 primary `#9DAFD8`（V 0.85 / S 0.27，直接叠上去是一块浅灰蓝板）→ 深蓝
 * （V ≈ 0.53 / S ≈ 0.48），读作「玻璃里的深蓝」而不是「灰色发光条」。
 *
 * 消费：`AddActionSheet` 的玻璃卡片（`drawGlassCard`）的 5 个固定色相 + 主卡。
 */
internal fun nightGlassTint(base: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(base.toArgb(), hsv)
    hsv[1] = (hsv[1] * NIGHT_GLASS_SATURATION_GAIN).coerceIn(NIGHT_GLASS_SATURATION_MIN, 1f)
    hsv[2] = (hsv[2] * NIGHT_GLASS_VALUE_GAIN).coerceAtMost(NIGHT_GLASS_VALUE_MAX)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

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

/** 夜间 tint 变换的三个刻度（见 [nightGlassTint]）。 */
private const val NIGHT_GLASS_SATURATION_GAIN = 1.35f
private const val NIGHT_GLASS_SATURATION_MIN = 0.48f
private const val NIGHT_GLASS_VALUE_GAIN = 0.62f
private const val NIGHT_GLASS_VALUE_MAX = 0.56f
