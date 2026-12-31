/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import kotlin.math.pow

/**
 * 壁纸直读色板的纯函数单测（2026-12-31）。
 *
 * 钉住「动态取色确实跟随壁纸主色、且不会把 M3 色阶与品牌错误色搞坏」：
 * 这是用户每天换壁纸场景的核心契约，一旦有人把 [VaultixTheme] 改回只读系统
 * ThemeOverlay，[primaryFollowsWallpaperSeed] 会当场红。
 */
class WallpaperColorSchemeTest {

    private val blueSeed = 0xFF1B6EF3.toInt()
    private val redSeed = 0xFFD32F2F.toInt()

    @Test
    fun `primary跟随壁纸主色而不是主题色`() {
        val blue = wallpaperColorScheme(blueSeed, dark = false)
        val red = wallpaperColorScheme(redSeed, dark = false)

        assertThat(blue.primary.blue).isGreaterThan(blue.primary.red)
        assertThat(red.primary.red).isGreaterThan(red.primary.blue)
        assertThat(blue.primary).isNotEqualTo(red.primary)
    }

    @Test
    fun `深浅档surface容器单调且不随壁纸丢失层级`() {
        listOf(false, true).forEach { dark ->
            val cs = wallpaperColorScheme(blueSeed, dark = dark)
            val containers = listOf(
                cs.surfaceContainerLowest,
                cs.surfaceContainerLow,
                cs.surfaceContainer,
                cs.surfaceContainerHigh,
                cs.surfaceContainerHighest,
            )
            val tones = containers.map(::luminance)
            val monotonic = if (dark) {
                tones.zipWithNext().all { (a, b) -> a < b }
            } else {
                tones.zipWithNext().all { (a, b) -> a > b }
            }
            assertWithMessage("dark=$dark, tones=$tones").that(monotonic).isTrue()
        }
    }

    @Test
    fun `surface家族保持中性基底不随壁纸染色`() {
        // 2026-12-31：只染强调色，避免整屏条目卡连成带色大块与系统边框打架。
        listOf(false, true).forEach { dark ->
            val base = colorSchemeOf(VaultixAccentPalette.BLUE, dark = dark)
            val blue = wallpaperColorScheme(blueSeed, dark = dark)
            val red = wallpaperColorScheme(redSeed, dark = dark)
            val neutralRoles = listOf(
                blue.background to base.background,
                blue.surface to base.surface,
                blue.surfaceVariant to base.surfaceVariant,
                blue.surfaceContainerLowest to base.surfaceContainerLowest,
                blue.surfaceContainerLow to base.surfaceContainerLow,
                blue.surfaceContainer to base.surfaceContainer,
                blue.surfaceContainerHigh to base.surfaceContainerHigh,
                blue.surfaceContainerHighest to base.surfaceContainerHighest,
                blue.surfaceTint to base.surfaceTint,
                blue.outline to base.outline,
                blue.outlineVariant to base.outlineVariant,
            )
            neutralRoles.forEach { (actual, expected) ->
                assertWithMessage("dark=$dark, expected=$expected").that(actual).isEqualTo(expected)
            }
            assertWithMessage("dark=$dark 两种壁纸应得到同一中性 surface")
                .that(blue.surfaceContainer).isEqualTo(red.surfaceContainer)
        }
    }

    @Test
    fun `错误色保持品牌红不随壁纸漂移`() {
        val blue = wallpaperColorScheme(blueSeed, dark = false)
        val red = wallpaperColorScheme(redSeed, dark = false)
        val brand = colorSchemeOf(VaultixAccentPalette.BLUE, dark = false)

        assertThat(blue.error).isEqualTo(brand.error)
        assertThat(red.error).isEqualTo(brand.error)
        assertThat(blue.onError).isEqualTo(brand.onError)
    }

    @Test
    fun `前景与背景对比度满足AA`() {
        listOf(false, true).forEach { dark ->
            val cs = wallpaperColorScheme(redSeed, dark = dark)
            assertThat(contrast(cs.onPrimary, cs.primary)).isAtLeast(4.5f)
            assertThat(contrast(cs.onSurface, cs.surface)).isAtLeast(4.5f)
        }
    }

    private fun luminance(color: Color): Float =
        0.2126f * srgbToLinear(color.red) +
            0.7152f * srgbToLinear(color.green) +
            0.0722f * srgbToLinear(color.blue)

    private fun srgbToLinear(channel: Float): Float =
        if (channel <= 0.04045f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)

    private fun contrast(a: Color, b: Color): Float {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }
}
