package io.vaultix.vaultix.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.datastore.VaultixPreferencesDefaults

/**
 * 独立子页面 Activity（非 MainActivity NavHost 承载的页面）共用的主题与防截屏外壳。
 *
 * 与 `MainActivity` 顶层的主题 / 防截屏读取完全对齐（含首帧占位值，防冷启动第一帧闪色）：
 * - 主题模式、色板、动态取色、OLED 纯黑实时跟随偏好；
 * - [ScreenSecurityEffect] 保证用户在运行中切换「防截屏」开关时本窗口也立即响应。
 */
@Composable
fun VaultixStandaloneActivityTheme(
    preferences: VaultixPreferences,
    content: @Composable () -> Unit,
) {
    val themeMode by preferences.themeMode
        .collectAsStateWithLifecycle(initialValue = "system")
    val accentPalette by preferences.accentPalette
        .collectAsStateWithLifecycle(initialValue = VaultixPreferencesDefaults.ACCENT_PALETTE)
    val dynamicColor by preferences.dynamicColor
        .collectAsStateWithLifecycle(initialValue = false)
    val wallpaperSeed by rememberWallpaperSeed(enabled = dynamicColor)
    val oledPureBlack by preferences.oledPureBlack
        .collectAsStateWithLifecycle(initialValue = false)
    val screenSecure by preferences.screenSecurity
        .collectAsStateWithLifecycle(initialValue = true)

    VaultixTheme(
        themeMode = ThemeMode.from(themeMode),
        accentPalette = VaultixAccentPalette.from(accentPalette),
        dynamicColor = dynamicColor,
        oledPureBlack = oledPureBlack,
        wallpaperSeed = wallpaperSeed,
    ) {
        ScreenSecurityEffect(enabled = screenSecure)
        content()
    }
}
