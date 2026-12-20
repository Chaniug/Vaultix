/*
 * Vaultix — app:test · ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.vaultix.model.VaultItemType
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Test

/**
 * [ItemTypePalette] 的单测：钉住「类型色能读清」与「七种色调真的不一样」。
 *
 * 配色 bug 编译期无感、截图也未必看得出对比度是否过线 ⇒ 用 WCAG 2.x 算式逐对实测
 * （与 `VaultixBrandColorTest` 同一套算式与口径）。
 */
class ItemTypeColorsTest {

    private fun linearize(channel: Float): Float =
        if (channel <= 0.04045f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)

    private fun relativeLuminance(color: Color): Double {
        val r = linearize(color.red)
        val g = linearize(color.green)
        val b = linearize(color.blue)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun contrast(foreground: Color, background: Color): Double {
        val a = relativeLuminance(foreground)
        val b = relativeLuminance(background)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    @Test
    fun `每种类型在深浅两套主题下都过WCAG AA文本对比`() {
        for (tone in ItemTypeTone.entries) {
            for (dark in listOf(false, true)) {
                val palette = itemTypePalette(tone, dark = dark)
                val label = "$tone/${if (dark) "dark" else "light"}"
                assertWithMessage("$label 的 content/container")
                    .that(contrast(palette.content, palette.container))
                    .isAtLeast(AA_TEXT)
                assertWithMessage("$label 的 onContent/content")
                    .that(contrast(palette.onContent, palette.content))
                    .isAtLeast(AA_TEXT)
            }
        }
    }

    @Test
    fun `七种类型的强调色两两不同`() {
        for (dark in listOf(false, true)) {
            val contents = ItemTypeTone.entries.map { itemTypePalette(it, dark).content }
            assertThat(contents.toSet()).hasSize(ItemTypeTone.entries.size)
            val containers = ItemTypeTone.entries.map { itemTypePalette(it, dark).container }
            assertThat(containers.toSet()).hasSize(ItemTypeTone.entries.size)
        }
    }

    @Test
    fun `虚拟筹码有自己的色调_不共用底层存储类型`() {
        assertThat(toneOf(FormTypeChoice.Wifi)).isEqualTo(ItemTypeTone.Wifi)
        assertThat(toneOf(FormTypeChoice.Barcode)).isEqualTo(ItemTypeTone.Barcode)
        assertThat(toneOf(FormTypeChoice.Wifi)).isNotEqualTo(toneOf(VaultItemType.Login))
        assertThat(toneOf(FormTypeChoice.Barcode)).isNotEqualTo(toneOf(VaultItemType.SecureNote))
        for (type in VaultItemType.entries) {
            assertThat(toneOf(FormTypeChoice.Real(type))).isEqualTo(toneOf(type))
        }
    }

    private companion object {
        /** WCAG 2.x 文本级 AA 下限 4.5:1。 */
        const val AA_TEXT = 4.5
    }
}
