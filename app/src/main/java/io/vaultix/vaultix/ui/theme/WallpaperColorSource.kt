/*
 * Vaultix — app:ui · theme
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.theme

import android.app.WallpaperColors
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
import java.util.Locale

private const val TAG = "WallpaperColorSource"
private const val RGB_MASK = 0x00FFFFFF
private const val NO_WALLPAPER_ID = -1

/**
 * 壁纸主色读取与实时监听（2026-12-31 初版；2027-01-02 按 Android 12 / 17 真机差异加固）。
 *
 * ## 与系统动态取色的区别
 *
 * `dynamicDarkColorScheme(context)` 读的是 `ThemeOverlay` 注入的 `system_accent1_*`，
 * 其 seed 由 `Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES` 决定。荣耀主题会覆盖这份
 * seed，导致换壁纸无效。本对象走 `WallpaperManager` 的壁纸颜色通道，与主题 overlay 是两条
 * 独立路径。
 *
 * ## 为什么不能直读壁纸像素（`getDrawable`）
 *
 * Android 官方文档：`getDrawable()` 到 Android 12 需要 `READ_EXTERNAL_STORAGE`，Android 13 起
 * 第三方应用只能拿到**默认系统壁纸**，Android 14 起直接抛 `SecurityException`，除非持有
 * `MANAGE_EXTERNAL_STORAGE` / `READ_WALLPAPER_INTERNAL`。本 App 不申请存储/壁纸特权，
 * 因此 `getWallpaperColors()` 是 Android 13+ 唯一公开可用的壁纸色来源。
 * 这也解释了「Android 12 能取色、Android 17 不行」：高版本 ROM 若把 `WallpaperColors`
 * 钉成主题色或换壁纸时不刷新缓存，App 侧拿不到新颜色。
 *
 * 为排除「回调丢失」「只读主屏没读锁屏」两类 App 侧问题，本对象：
 * 1. 监听回调**优先使用回调携带的 [WallpaperColors]**，不重新 IPC 查可能过期的缓存；
 * 2. 主屏 `FLAG_SYSTEM` 与锁屏 `FLAG_LOCK` 都读，主屏为空时用锁屏；
 * 3. 每次取色打印 `getWallpaperId` 与两路颜色到 debug 日志，真机一眼可判定是
 *    「系统没发回调」还是「系统颜色本身被钉死」。
 *
 * 取不到时发射 `null`，由 [VaultixTheme] 回退系统动态色，绝不静默失败。
 */
object WallpaperColorSource {

    /** 当前壁纸主色 ARGB；不可用时返回 `null`。 */
    fun currentSeed(context: Context): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
        return readSnapshot(context).seed
    }

    /** 壁纸主色变化流；订阅时立刻发一次当前值，之后每次换壁纸发新值。 */
    fun observeSeed(context: Context): Flow<Int?> = callbackFlow {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val manager = WallpaperManager.getInstance(context)
        val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
            trySend(readSnapshot(context, callbackColors = colors, callbackWhich = which).seed)
        }
        val handler = Handler(Looper.getMainLooper())
        runCatching { manager.addOnColorsChangedListener(listener, handler) }
            .onFailure {
                VaultixLog.w(TAG) { "addOnColorsChangedListener failed: ${it.javaClass.simpleName}" }
            }
        trySend(readSnapshot(context).seed)
        awaitClose {
            runCatching { manager.removeOnColorsChangedListener(listener) }
                .onFailure {
                    VaultixLog.w(TAG) { "removeOnColorsChangedListener failed: ${it.javaClass.simpleName}" }
                }
        }
    }.distinctUntilChanged()

    @RequiresApi(Build.VERSION_CODES.O_MR1)
    private fun readSnapshot(
        context: Context,
        callbackColors: WallpaperColors? = null,
        callbackWhich: Int = 0,
    ): WallpaperSnapshot {
        val manager = WallpaperManager.getInstance(context)
        val systemId = safeWallpaperId(manager, WallpaperManager.FLAG_SYSTEM)
        val lockId = safeWallpaperId(manager, WallpaperManager.FLAG_LOCK)
        val systemColor = safeColors(manager, WallpaperManager.FLAG_SYSTEM).let(::primaryOf)
        val lockColor = safeColors(manager, WallpaperManager.FLAG_LOCK).let(::primaryOf)
        val callbackSeed = callbackColors?.let(::primaryOf)
        val fromCallback = callbackSeed != null
        val seed = callbackSeed ?: pickPrimary(systemColor, lockColor)
        if (seed != null) {
            val source = if (fromCallback) "listener($callbackWhich)" else "query"
            VaultixLog.d(TAG) {
                "wallpaper seed=#${"%06X".format(Locale.US, seed and RGB_MASK)} " +
                    "source=$source sysId=$systemId lockId=$lockId " +
                    "sys=#${hexOrNone(systemColor)} lock=#${hexOrNone(lockColor)}"
            }
        } else {
            VaultixLog.d(TAG) {
                "wallpaper seed=null sysId=$systemId lockId=$lockId " +
                    "sys=#${hexOrNone(systemColor)} lock=#${hexOrNone(lockColor)}"
            }
        }
        return WallpaperSnapshot(seed = seed, systemId = systemId, lockId = lockId)
    }

    private fun safeColors(manager: WallpaperManager, which: Int): WallpaperColors? =
        runCatching { manager.getWallpaperColors(which) }
            .onFailure { VaultixLog.w(TAG) { "getWallpaperColors($which) failed: ${it.javaClass.simpleName}" } }
            .getOrNull()

    private fun safeWallpaperId(manager: WallpaperManager, which: Int): Int =
        runCatching { manager.getWallpaperId(which) }
            .onFailure { VaultixLog.w(TAG) { "getWallpaperId($which) failed: ${it.javaClass.simpleName}" } }
            .getOrDefault(NO_WALLPAPER_ID)
}

private data class WallpaperSnapshot(val seed: Int?, val systemId: Int, val lockId: Int)

@RequiresApi(Build.VERSION_CODES.O_MR1)
private fun primaryOf(colors: WallpaperColors?): Int? =
    (colors?.primaryColor ?: colors?.secondaryColor ?: colors?.tertiaryColor)?.toArgb()

/** 主屏优先、锁屏兜底（纯函数，可在 JVM 单测钉住取色优先级）。 */
internal fun pickPrimary(systemColor: Int?, lockColor: Int?): Int? = systemColor ?: lockColor

private fun hexOrNone(argb: Int?): String =
    if (argb == null) "none" else "%06X".format(Locale.US, argb and RGB_MASK)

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
