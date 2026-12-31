/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.ui.graphics.Color

/** 壁纸主色在高光里的最大占比；其余由白色托底，保证暗壁纸下高光仍清晰。 */
internal const val GLASS_HIGHLIGHT_WALLPAPER_BLEND = 0.28f

/**
 * 玻璃描边 / 透镜高光的微染色（U5，2026-12-31）。
 *
 * - `wallpaperSeed == null`（动态取色关闭或壁纸色不可用）→ 纯白，与既有观感逐像素一致；
 * - 有主色时以白色托底再混入 ≤28% 壁纸色：换蓝壁纸泛蓝、暖壁纸泛暖，
 *   但即使壁纸近黑，高光亮度也至少保留 72%，不会因染色把玻璃边压暗。
 *
 * 纯函数、无 Android 运行时依赖，便于 JVM 单测。
 */
internal fun glassHighlightColor(wallpaperSeed: Int?): Color {
    val seed = wallpaperSeed ?: return Color.White
    val c = Color(seed)
    // 手写通道插值而非 Color.lerp：保证「白底 72% + 壁纸色 28%」的亮度下限语义跨 JVM/Android 一致。
    return Color(
        red = 1f - (1f - c.red) * GLASS_HIGHLIGHT_WALLPAPER_BLEND,
        green = 1f - (1f - c.green) * GLASS_HIGHLIGHT_WALLPAPER_BLEND,
        blue = 1f - (1f - c.blue) * GLASS_HIGHLIGHT_WALLPAPER_BLEND,
        alpha = 1f,
    )
}
