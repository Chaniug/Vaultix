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
private const val TONE_10 = 10
private const val TONE_20 = 20
private const val TONE_30 = 30
private const val TONE_40 = 40
private const val TONE_80 = 80
private const val TONE_90 = 90
private const val TONE_100 = 100

/**
 * 由**壁纸主色**直接生成强调色家族的 M3 [ColorScheme]（2026-12-31）。
 *
 * ## 为什么不用系统 `dynamicDarkColorScheme(context)`
 *
 * 系统动态取色读的是 `ThemeOverlay` 注入的 `system_accent1_*` token，其 seed 写在
 * `Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES`。荣耀主题会把 seed 钉成主题色，
 * 于是用户每天换壁纸、Vaultix 却一直停在主题黄。本函数从 `WallpaperManager.getWallpaperColors`
 * 拿到的壁纸主色出发，用 HCT + TonalSpot 自己展开强调色，与主题色彻底解耦。
 *
 * ## 设计约束（2026-12-31 收紧：只染强调色，surface 中性）
 *
 * - 以 [colorSchemeOf] 的基底做 `copy`，**只覆盖 `primary / secondary / tertiary` 及其
 *   `*Container`、`*Fixed` 家族**；`background / surface / surfaceContainer* / outline /
 *   surfaceTint` 全部沿用固定色板的中性基底。
 * - 为什么收回 surface：TonalSpot 的 `neutralPalette` 带壁纸色相（非纯灰），用它生成
 *   13 个 surface 角色会让每张条目卡都带色，排满一屏连成大片与系统边框（状态栏 /
 *   导航条 / 屏幕物理边缘）形成色差，用户反馈「人眼看着有点疲劳」。项目既有约定
 *   `VaultixAccentPaletteTest`「只换强调色、surface 中性底不动」本就要求如此。
 * - 动态感仍由强调色、选中态与 U5 玻璃高光（`LocalWallpaperSeed`）承担，不会消失。
 * - 纯函数、不依赖 Android 运行时 ⇒ 可在 JVM 单测里直接验证色阶与对比度；
 * - OLED 纯黑仍由 [applyPureBlack] 在本函数之后覆盖，二者不冲突。
 */
internal fun wallpaperColorScheme(seedArgb: Int, dark: Boolean): ColorScheme {
    val scheme = SchemeTonalSpot(Hct.fromInt(seedArgb), dark, 0.0)
    val a1 = scheme.primaryPalette
    val a2 = scheme.secondaryPalette
    val a3 = scheme.tertiaryPalette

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
