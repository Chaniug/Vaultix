/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** U3 明暗基调反转与 U5 壁纸色高光的纯函数规则。 */
class HonorGlassUiRulesTest {

    @Test
    fun `glass tone stays theme unless signal opposes`() {
        assertFalse(shouldInvertHonorGlassTone(themeDark = false, glassDarkSignal = null))
        assertFalse(shouldInvertHonorGlassTone(themeDark = false, glassDarkSignal = false))
        assertFalse(shouldInvertHonorGlassTone(themeDark = true, glassDarkSignal = true))
        assertTrue(shouldInvertHonorGlassTone(themeDark = false, glassDarkSignal = true))
        assertTrue(shouldInvertHonorGlassTone(themeDark = true, glassDarkSignal = false))
    }

    @Test
    fun `highlight stays pure white without wallpaper seed`() {
        assertEquals(Color.White, glassHighlightColor(null))
    }

    @Test
    fun `highlight tints toward wallpaper but keeps luminance floor`() {
        val tinted = glassHighlightColor(0xFF0000FF.toInt())
        assertTrue("blue channel should gain tint", tinted.blue > tinted.red)
        assertTrue("white base keeps highlight bright", tinted.red >= 0.7f)
    }
}
