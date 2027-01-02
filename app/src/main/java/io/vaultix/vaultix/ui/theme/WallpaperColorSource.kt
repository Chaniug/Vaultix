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
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.vaultix.common.logging.VaultixLog
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Locale

private const val TAG = "WallpaperColorSource"
private const val RGB_MASK = 0x00FFFFFF
private const val NO_WALLPAPER_ID = -1
private const val PIXEL_SAMPLE_MAX_EDGE = 128
private const val PIXEL_SAMPLE_MIN_EDGE = 1

/**
 * 壁纸主色读取与实时监听（2026-12-31 初版；2027-01-02 按 Android 12 / 17 真机差异加固 + 像素直读）。
 *
 * ## 与系统动态取色的区别
 *
 * `dynamicDarkColorScheme(context)` 读的是 `ThemeOverlay` 注入的 `system_accent1_*`，
 * 其 seed 由 `Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES` 决定。荣耀主题会覆盖这份
 * seed，导致换壁纸无效。本对象走 `WallpaperManager` 的壁纸通道，与主题 overlay 独立。
 *
 * ## 为什么增加「所有文件访问权限」直读像素
 *
 * 按 Android 官方文档，`WallpaperManager.getDrawable()` 到 Android 12 需要
 * `READ_EXTERNAL_STORAGE`，Android 13 起第三方只能拿到**默认系统壁纸**，Android 14 起直接抛
 * `SecurityException`；仅持有 `MANAGE_EXTERNAL_STORAGE` 才能读取真实壁纸。
 * `getWallpaperColors()` 虽无权限要求，但其颜色由系统在设置壁纸时计算并持久化，高版本
 * 荣耀主题下会被钉成固定色（用户实测 Android 12 可跟随、Android 17 一直同色）。
 *
 * 因此三档取色优先级：
 * 1. 用户主动授予 `MANAGE_EXTERNAL_STORAGE` → `getDrawable(FLAG_SYSTEM / FLAG_LOCK)` 采样为
 *    小 Bitmap，再用官方 [WallpaperColors.fromBitmap] 提取主色（真·当前壁纸，换壁纸必变）；
 * 2. 未授权但 `OnColorsChangedListener` 回调 → 优先用回调携带的 [WallpaperColors]，
 *    避免重新 IPC 查可能过期的缓存；
 * 3. 其余情况 → 查询 `getWallpaperColors(FLAG_SYSTEM)`，为空回退 `FLAG_LOCK`；仍为空时
 *    发射 `null`，由 [VaultixTheme] 回退系统动态色。
 *
 * 诊断日志 `VaultixLog.d("WallpaperColorSource")` 打印授权状态、壁纸 ID 与两路颜色，
 * 真机可一眼判定是「系统颜色钉死」还是「回调 / 权限未到位」。
 */
object WallpaperColorSource {

    /** 是否已授予「所有文件访问权限」（Android 11+ 才有该特殊权限）。 */
    fun hasAllFilesAccess(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasAllFilesAccessApi30()

    @RequiresApi(Build.VERSION_CODES.R)
    private fun hasAllFilesAccessApi30(): Boolean = Environment.isExternalStorageManager()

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
        val allFiles = hasAllFilesAccess(context)
        val pixel = if (allFiles) readFromWallpaperPixels(manager) else null
        val callbackSeed = callbackColors?.let(::primaryOf)
        val seed = pixel?.argb ?: callbackSeed ?: pickPrimary(systemColor, lockColor)
        val source = when {
            pixel != null -> "pixel(${pixel.flag})"
            callbackSeed != null -> "listener($callbackWhich)"
            else -> "query"
        }
        VaultixLog.d(TAG) {
            "wallpaper seed=#${hexOrNone(seed)} source=$source allFiles=$allFiles " +
                "sysId=$systemId lockId=$lockId sys=#${hexOrNone(systemColor)} lock=#${hexOrNone(lockColor)}"
        }
        return WallpaperSnapshot(seed = seed, systemId = systemId, lockId = lockId)
    }

    /**
     * 像素直读主路径：只对壁纸做 128px 采样，再交给系统官方 [WallpaperColors.fromBitmap]
     * 计算主色；绝不扫描其它文件。失败返回 `null` 交回退链。
     */
    @RequiresApi(Build.VERSION_CODES.O_MR1)
    private fun readFromWallpaperPixels(manager: WallpaperManager): PixelSeed? = runCatching {
        val (drawable, flag) = wallpaperDrawable(manager) ?: return@runCatching null
        val bitmap = sampleDrawable(drawable)
        val colors = WallpaperColors.fromBitmap(bitmap)
        bitmap.recycle()
        val argb = primaryOf(colors) ?: return@runCatching null
        PixelSeed(argb = argb, flag = flag)
    }.onFailure {
        VaultixLog.w(TAG) { "read wallpaper pixels failed: ${it.javaClass.simpleName}" }
    }.getOrNull()

    @RequiresApi(Build.VERSION_CODES.O_MR1)
    private fun wallpaperDrawable(manager: WallpaperManager): Pair<Drawable, String>? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            manager.getDrawable(WallpaperManager.FLAG_SYSTEM)?.let { return it to "FLAG_SYSTEM" }
            manager.getDrawable(WallpaperManager.FLAG_LOCK)?.let { return it to "FLAG_LOCK" }
            return null
        }
        return manager.getDrawable()?.let { it to "getDrawable()" }
    }

    private fun sampleDrawable(drawable: Drawable): Bitmap {
        val (width, height) = sampleSize(drawable.intrinsicWidth, drawable.intrinsicHeight)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        return bitmap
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
private data class PixelSeed(val argb: Int, val flag: String)

/** 壁纸像素采样尺寸：最长边 [PIXEL_SAMPLE_MAX_EDGE]，至少 1px（纯函数，可 JVM 单测）。 */
internal fun sampleSize(width: Int, height: Int): Pair<Int, Int> {
    val safeWidth = width.coerceAtLeast(PIXEL_SAMPLE_MIN_EDGE)
    val safeHeight = height.coerceAtLeast(PIXEL_SAMPLE_MIN_EDGE)
    val longest = maxOf(safeWidth, safeHeight)
    if (longest <= PIXEL_SAMPLE_MAX_EDGE) return safeWidth to safeHeight
    val scale = PIXEL_SAMPLE_MAX_EDGE.toDouble() / longest
    val sampledWidth = maxOf(PIXEL_SAMPLE_MIN_EDGE, (safeWidth * scale).toInt())
    val sampledHeight = maxOf(PIXEL_SAMPLE_MIN_EDGE, (safeHeight * scale).toInt())
    return sampledWidth to sampledHeight
}

@RequiresApi(Build.VERSION_CODES.O_MR1)
private fun primaryOf(colors: WallpaperColors?): Int? =
    (colors?.primaryColor ?: colors?.secondaryColor ?: colors?.tertiaryColor)?.toArgb()

/** 主屏优先、锁屏兜底（纯函数，可在 JVM 单测钉住取色优先级）。 */
internal fun pickPrimary(systemColor: Int?, lockColor: Int?): Int? = systemColor ?: lockColor

private fun hexOrNone(argb: Int?): String =
    if (argb == null) "none" else "%06X".format(Locale.US, argb and RGB_MASK)

/** 观察「所有文件访问权限」授权状态，从系统设置页返回 `ON_RESUME` 即刷新。 */
@Composable
fun rememberAllFilesAccess(): Boolean {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(WallpaperColorSource.hasAllFilesAccess(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = WallpaperColorSource.hasAllFilesAccess(context)
    }
    return granted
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
 * ## 首值同步现读（2027-01-02 修「固定色 → 壁纸色」闪烁）
 *
 * 用户真机反馈：授予「所有文件访问权限」后点开动态取色，会先闪一下固定色再到壁纸色。
 * 根因是旧实现用 `collectAsStateWithLifecycle(initialValue = null)`：flow 重建后 State
 * 先回到 `null`（⇒ [VaultixTheme] 落到系统动态色那一帧），下一个协程帧才收到壁纸色。
 * 现在 `remember(key)` 的初值**在组合期间同步现读** `currentSeed`（128px 采样 +
 * `WallpaperColors.fromBitmap`，主线程毫秒级），开关切换 / 授权变化的**当帧**就是壁纸色，
 * 无中间帧。后续变化仍由 flow 实时推送。
 *
 * `allFilesAccess` 作为组合 key：用户在系统设置页授予 / 撤销「所有文件访问权限」后，
 * 回到页面即重建取色流并立刻重读像素，无需重启 App。
 * 统一给 [MainActivity]、[VaultixStandaloneActivityTheme]、[MotionPreviewTheme] 使用，
 * 保证主界面与独立 Activity（全屏亮码 / 预览页）的取色口径只有一个真源。
 */
@Composable
fun rememberWallpaperSeed(enabled: Boolean): State<Int?> {
    val context = LocalContext.current
    val allFilesAccess = rememberAllFilesAccess()
    val active = enabled && supportsDynamicColor()
    val seed = remember(context, enabled, allFilesAccess) {
        mutableStateOf(if (active) WallpaperColorSource.currentSeed(context) else null)
    }
    LaunchedEffect(context, enabled, allFilesAccess) {
        if (active) {
            WallpaperColorSource.observeSeed(context).collect { seed.value = it }
        } else {
            seed.value = null
        }
    }
    return seed
}
