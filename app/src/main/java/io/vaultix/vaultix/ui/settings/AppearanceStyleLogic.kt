package io.vaultix.vaultix.ui.settings

import androidx.annotation.StringRes
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.ThemeMode
import io.vaultix.vaultix.ui.theme.VaultixAccentPalette

/** 外观摘要卡的纯逻辑（颜色与预览深浅判定、文案资源映射），供 JVM 单测直接验证。 */
internal object AppearanceStyleLogic {

    @StringRes
    fun paletteNameRes(palette: VaultixAccentPalette): Int = when (palette) {
        VaultixAccentPalette.BLUE -> R.string.accent_blue
        VaultixAccentPalette.TEAL -> R.string.accent_teal
        VaultixAccentPalette.SLATE -> R.string.accent_slate
        VaultixAccentPalette.INDIGO -> R.string.accent_indigo
        VaultixAccentPalette.VIOLET -> R.string.accent_violet
    }

    /** 预览小样机深浅：跟随系统时看系统当前深浅，不猜成固定深色。 */
    fun isPreviewDark(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    /**
     * 点选色板的落库动作序列（1 步完成）：先关动态取色再写色板，
     * 避免只写色板导致「动态取色还开着、选了不生效」（accent_palette_dynamic_note）。
     * 返回 true 表示这次操作顺带把动态取色关掉了。
     */
    fun selectPaletteEffects(
        dynamicColorOn: Boolean,
        onDisableDynamic: () -> Unit,
        onWritePalette: () -> Unit,
    ): Boolean {
        if (dynamicColorOn) onDisableDynamic()
        onWritePalette()
        return dynamicColorOn
    }
}
