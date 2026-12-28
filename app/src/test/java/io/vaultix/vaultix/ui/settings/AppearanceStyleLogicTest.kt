package io.vaultix.vaultix.ui.settings

import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.ThemeMode
import io.vaultix.vaultix.ui.theme.VaultixAccentPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceStyleLogicTest {

    @Test
    fun `五档色板名称映射齐全且紫罗兰有独立文案`() {
        assertEquals(VaultixAccentPalette.entries.size, 5)
        assertEquals(R.string.accent_violet, AppearanceStyleLogic.paletteNameRes(VaultixAccentPalette.VIOLET))
        assertEquals(R.string.accent_blue, AppearanceStyleLogic.paletteNameRes(VaultixAccentPalette.BLUE))
        assertEquals("violet", VaultixAccentPalette.VIOLET.raw)
        assertEquals(VaultixAccentPalette.VIOLET, VaultixAccentPalette.from("VIOLET"))
    }

    @Test
    fun `预览深浅跟随主题模式与系统深色`() {
        assertTrue(AppearanceStyleLogic.isPreviewDark(ThemeMode.DARK, systemDark = false))
        assertFalse(AppearanceStyleLogic.isPreviewDark(ThemeMode.LIGHT, systemDark = true))
        assertTrue(AppearanceStyleLogic.isPreviewDark(ThemeMode.SYSTEM, systemDark = true))
        assertFalse(AppearanceStyleLogic.isPreviewDark(ThemeMode.SYSTEM, systemDark = false))
    }

    @Test
    fun `动态取色开着时点色板先关动态取色再写色板`() {
        val events = mutableListOf<String>()
        val turnedOff = AppearanceStyleLogic.selectPaletteEffects(
            dynamicColorOn = true,
            onDisableDynamic = { events += "off" },
            onWritePalette = { events += "palette" },
        )
        assertTrue(turnedOff)
        assertEquals(listOf("off", "palette"), events)
    }

    @Test
    fun `动态取色已关时点色板只写色板`() {
        val events = mutableListOf<String>()
        val turnedOff = AppearanceStyleLogic.selectPaletteEffects(
            dynamicColorOn = false,
            onDisableDynamic = { events += "off" },
            onWritePalette = { events += "palette" },
        )
        assertFalse(turnedOff)
        assertEquals(listOf("palette"), events)
    }
}
