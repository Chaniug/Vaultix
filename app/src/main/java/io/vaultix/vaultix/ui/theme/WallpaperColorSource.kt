/*
 * Vaultix — app:ui · theme
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.theme

import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.common.logging.VaultixLog
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf

/**
 * 壁纸主色读取与实时监听（2026-12-31）。
 *
 * ## 与系统动态取色的区别
 *
 * `dynamicDarkColorScheme(context)` 读的是 `ThemeOverlay` 注入的 `system_accent1_*`，
 * 其 seed 由 `Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES` 决定。荣耀主题会覆盖这份
 * seed，导致换壁纸无效。本对象走 `WallpaperManager.getWallpaperColors()` —— 系统从壁纸
 * drawable 提取的颜色，与主题 overlay 是两条独立路径，因此能绕开主题色。
 *
 * 换壁纸时 `OnColorsChangedListener` 会回调，[observeSeed] 立即发射新主色，Compose 重组主题，
 * 无需重启 App；取不到（个别定制 ROM 返回 null / 抛异常）时发射 `null`，
 * 由 [VaultixTheme] 回退系统动态色，绝不静默失败。
 */
object WallpaperColorSource {

    private const val TAG = "WallpaperColorSource"

    /** 当前壁纸主色 ARGB；不可用时返回 `null`。 */
    fun currentSeed(context: Context): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
        return readSeed(context)
    }

    /** 壁纸主色变化流；订阅时立刻发一次当前值，之后每次换壁纸发新值。 */
    fun observeSeed(context: Context): Flow<Int?> = callbackFlow {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val manager = WallpaperManager.getInstance(context)
        val listener = WallpaperManager.OnColorsChangedListener { _, _ ->
            trySend(readSeed(context))
        }
        val handler = Handler(Looper.getMainLooper())
        runCatching { manager.addOnColorsChangedListener(listener, handler) }
            .onFailure {
                VaultixLog.w(TAG) { "addOnColorsChangedListener failed: ${it.javaClass.simpleName}" }
            }
        trySend(readSeed(context))
        awaitClose {
            runCatching { manager.removeOnColorsChangedListener(listener) }
                .onFailure {
                    VaultixLog.w(TAG) { "removeOnColorsChangedListener failed: ${it.javaClass.simpleName}" }
                }
        }
    }.distinctUntilChanged()

    @RequiresApi(Build.VERSION_CODES.O_MR1)
    private fun readSeed(context: Context): Int? = runCatching {
        val manager = WallpaperManager.getInstance(context)
        val colors = manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            ?: manager.getWallpaperColors(WallpaperManager.FLAG_LOCK)
        val primary = colors?.primaryColor ?: colors?.secondaryColor ?: colors?.tertiaryColor
        primary?.toArgb()
    }.onFailure {
        VaultixLog.w(TAG) { "read wallpaper colors failed: ${it.javaClass.simpleName}" }
    }.getOrNull()
}

/**
 * 当前壁纸主色 ARGB 的 CompositionLocal（U5，2026-12-31）。
 *
 * 由 [VaultixTheme] 在**动态取色开启**时下发，关闭时恒 `null`（玻璃高光退回纯白）。
 * 这样装饰玻璃无需自己读 `WallpaperManager`，也不会在固定色板档里被壁纸色污染。
 */
val LocalWallpaperSeed = compositionLocalOf<Int?> { null }

/**
 * 动态取色开启且系统支持时订阅壁纸主色，否则返回 `null` 且不注册监听。
 *
 * 统一给 [MainActivity]、[VaultixStandaloneActivityTheme]、[MotionPreviewTheme] 使用，
 * 保证主界面与独立 Activity（全屏亮码 / 预览页）的取色口径只有一个真源。
 */
@Composable
fun rememberWallpaperSeed(enabled: Boolean): State<Int?> {
    val context = LocalContext.current
    val flow = remember(context, enabled) {
        if (enabled && supportsDynamicColor()) {
            WallpaperColorSource.observeSeed(context)
        } else {
            flowOf(null)
        }
    }
    return flow.collectAsStateWithLifecycle(initialValue = null)
}
