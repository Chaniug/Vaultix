/*
 * Vaultix — app:ui · theme
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeTonalSpot

/**
 * M3 TonalSpot 色调档位（与 Material Design 3 动态配色规范一致）。
 *
 * 全部抽成具名常量：detekt `MagicNumber` 对 `tone(40)` 这类位置参数会报，
 * 且色阶语义（第 40 档是浅色 primary、第 80 档是深色 primary）需要一眼可读。
 */
private const val TONE_0 = 0
private const val TONE_4 = 4
private const val TONE_6 = 6
private const val TONE_10 = 10
private const val TONE_12 = 12
private const val TONE_17 = 17
private const val TONE_20 = 20
private const val TONE_22 = 22
private const val TONE_24 = 24
private const val TONE_30 = 30
private const val TONE_40 = 40
private const val TONE_50 = 50
private const val TONE_60 = 60
private const val TONE_80 = 80
private const val TONE_87 = 87
private const val TONE_90 = 90
private const val TONE_92 = 92
private const val TONE_94 = 94
private const val TONE_95 = 95
private const val TONE_96 = 96
private const val TONE_98 = 98
private const val TONE_100 = 100

/**
 * 由**壁纸主色**直接生成 M3 [ColorScheme]（2026-12-31）。
 *
 * ## 为什么不用系统 `dynamicDarkColorScheme(context)`
 *
 * 系统动态取色读的是 `ThemeOverlay` 注入的 `system_accent1_*` token，其 seed 写在
 * `Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES`。荣耀主题会把 seed 钉成主题色，
 * 于是用户每天换壁纸、Vaultix 却一直停在主题黄。本函数从 `WallpaperManager.getWallpaperColors`
 * 拿到的壁纸主色出发，用 HCT + TonalSpot 自己展开 65 色调色板，与主题色彻底解耦。
 *
 * ## 设计约束
 *
 * - 纯函数、不依赖 Android 运行时 ⇒ 可在 JVM 单测里直接验证色阶与对比度；
 * - 以 [colorSchemeOf] 的基底做 `copy`，**error 家族保持品牌红**：错误色不该随壁纸漂移；
 * - `surfaceContainerLowest < Low < Container < High < Highest` 的单调性由 M3 tone 表保证
 *   （浅色 100→90 递减、深色 4→22 递增，分别对应"越靠外越深/越靠外越亮"）；
 * - OLED 纯黑仍由 [applyPureBlack] 在本函数之后覆盖，二者不冲突。
 */
internal fun wallpaperColorScheme(seedArgb: Int, dark: Boolean): ColorScheme {
    val scheme = SchemeTonalSpot(Hct.fromInt(seedArgb), dark, 0.0)
    val a1 = scheme.primaryPalette
    val a2 = scheme.secondaryPalette
    val a3 = scheme.tertiaryPalette
    val n1 = scheme.neutralPalette
    val n2 = scheme.neutralVariantPalette

    fun tonal(palette: com.materialkolor.palettes.TonalPalette, tone: Int): Color =
        Color(palette.tone(tone))

    val base = colorSchemeOf(VaultixAccentPalette.BLUE, dark = dark)
    return if (dark) {
        base.copy(
            primary = tonal(a1, TONE_80),
            onPrimary = tonal(a1, TONE_20),
            primaryContainer = tonal(a1, TONE_30),
            onPrimaryContainer = tonal(a1, TONE_90),
            inversePrimary = tonal(a1, TONE_40),
            secondary = tonal(a2, TONE_80),
            onSecondary = tonal(a2, TONE_20),
            secondaryContainer = tonal(a2, TONE_30),
            onSecondaryContainer = tonal(a2, TONE_90),
            tertiary = tonal(a3, TONE_80),
            onTertiary = tonal(a3, TONE_20),
            tertiaryContainer = tonal(a3, TONE_30),
            onTertiaryContainer = tonal(a3, TONE_90),
            background = tonal(n1, TONE_6),
            onBackground = tonal(n1, TONE_90),
            surface = tonal(n1, TONE_6),
            onSurface = tonal(n1, TONE_90),
            surfaceVariant = tonal(n2, TONE_30),
            onSurfaceVariant = tonal(n2, TONE_80),
            surfaceTint = tonal(a1, TONE_80),
            inverseSurface = tonal(n1, TONE_90),
            inverseOnSurface = tonal(n1, TONE_20),
            outline = tonal(n2, TONE_60),
            outlineVariant = tonal(n2, TONE_30),
            scrim = tonal(n1, TONE_0),
            surfaceDim = tonal(n1, TONE_6),
            surfaceBright = tonal(n1, TONE_24),
            surfaceContainerLowest = tonal(n1, TONE_4),
            surfaceContainerLow = tonal(n1, TONE_10),
            surfaceContainer = tonal(n1, TONE_12),
            surfaceContainerHigh = tonal(n1, TONE_17),
            surfaceContainerHighest = tonal(n1, TONE_22),
            primaryFixed = tonal(a1, TONE_90),
            primaryFixedDim = tonal(a1, TONE_80),
            onPrimaryFixed = tonal(a1, TONE_10),
            onPrimaryFixedVariant = tonal(a1, TONE_30),
            secondaryFixed = tonal(a2, TONE_90),
            secondaryFixedDim = tonal(a2, TONE_80),
            onSecondaryFixed = tonal(a2, TONE_10),
            onSecondaryFixedVariant = tonal(a2, TONE_30),
            tertiaryFixed = tonal(a3, TONE_90),
            tertiaryFixedDim = tonal(a3, TONE_80),
            onTertiaryFixed = tonal(a3, TONE_10),
            onTertiaryFixedVariant = tonal(a3, TONE_30),
        )
    } else {
        base.copy(
            primary = tonal(a1, TONE_40),
            onPrimary = tonal(a1, TONE_100),
            primaryContainer = tonal(a1, TONE_90),
            onPrimaryContainer = tonal(a1, TONE_10),
            inversePrimary = tonal(a1, TONE_80),
            secondary = tonal(a2, TONE_40),
            onSecondary = tonal(a2, TONE_100),
            secondaryContainer = tonal(a2, TONE_90),
            onSecondaryContainer = tonal(a2, TONE_10),
            tertiary = tonal(a3, TONE_40),
            onTertiary = tonal(a3, TONE_100),
            tertiaryContainer = tonal(a3, TONE_90),
            onTertiaryContainer = tonal(a3, TONE_10),
            background = tonal(n1, TONE_98),
            onBackground = tonal(n1, TONE_10),
            surface = tonal(n1, TONE_98),
            onSurface = tonal(n1, TONE_10),
            surfaceVariant = tonal(n2, TONE_90),
            onSurfaceVariant = tonal(n2, TONE_30),
            surfaceTint = tonal(a1, TONE_40),
            inverseSurface = tonal(n1, TONE_20),
            inverseOnSurface = tonal(n1, TONE_95),
            outline = tonal(n2, TONE_50),
            outlineVariant = tonal(n2, TONE_80),
            scrim = tonal(n1, TONE_0),
            surfaceDim = tonal(n1, TONE_87),
            surfaceBright = tonal(n1, TONE_98),
            surfaceContainerLowest = tonal(n1, TONE_100),
            surfaceContainerLow = tonal(n1, TONE_96),
            surfaceContainer = tonal(n1, TONE_94),
            surfaceContainerHigh = tonal(n1, TONE_92),
            surfaceContainerHighest = tonal(n1, TONE_90),
            primaryFixed = tonal(a1, TONE_90),
            primaryFixedDim = tonal(a1, TONE_80),
            onPrimaryFixed = tonal(a1, TONE_10),
            onPrimaryFixedVariant = tonal(a1, TONE_30),
            secondaryFixed = tonal(a2, TONE_90),
            secondaryFixedDim = tonal(a2, TONE_80),
            onSecondaryFixed = tonal(a2, TONE_10),
            onSecondaryFixedVariant = tonal(a2, TONE_30),
            tertiaryFixed = tonal(a3, TONE_90),
            tertiaryFixedDim = tonal(a3, TONE_80),
            onTertiaryFixed = tonal(a3, TONE_10),
            onTertiaryFixedVariant = tonal(a3, TONE_30),
        )
    }
}
