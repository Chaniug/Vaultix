/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.hihonor.uikit.transparency.api.HnGlassEffect
import com.hihonor.uikit.transparency.api.HnMaterialType
import com.hihonor.uikit.transparency.api.HnSceneType
import com.hihonor.uikit.transparency.api.HnVisualEffectLayout
import com.hihonor.uikit.transparency.api.HnWidgetSize
import com.hihonor.uikit.transparency.api.IColorChangedReceiver
import io.vaultix.common.logging.VaultixLog
import io.vaultix.vaultix.ui.honorpreview.TranslucentBridge

/**
 * 荣耀原生琉璃「独立弹窗外壳」（2026-12-30 修复版路线，替代早期挂 decorView 的悬浮层）。
 *
 * 为什么必须走独立 Popup 窗口而不是往 decorView 贴 View：
 * 1. 位置由 Compose PopupPositionProvider 计算：锚点与窗口尺寸由 Compose 给出，
 *    返回相对窗口左上角的偏移，不存在 boundsInWindow 与 decorView margin 两套坐标系换算；
 * 2. 触摸只在同一个弹窗窗口内分发：顶栏按钮留在主窗口 Compose 里，弹窗开着时点外面
 *    由 dismissOnClickOutside 关闭，不可能出现「点搜索弹出 ⋮ 菜单」；
 * 3. 跨窗模糊是荣耀玻璃的主场：弹窗与主窗口是两个 Window，主窗口列表对弹窗而言就是
 *    「窗口外的背景」，避开同窗口模糊不到 Compose 列表的 SDK 边界；
 * 4. 圆角与内容裁切全部按字节码验真顺序：
 *    先 background = null → setVisualEffect(effect) → setRadius(px) →
 *    setCornerRadiusWithClipChildren(radius, true)（在 dispatchDraw 用 clipPath 裁切子 View）；
 *    面板 isInteractive = false（applyInteractive(false) 不置 clickable、不动 scale/translation）。
 * 5. 文字前景色兜底：Surface(contentColor = colorScheme.onSurface) 补齐 LocalContentColor ——
 *    只包 MaterialTheme 不设 LocalContentColor 会让未显式传 color 的 Text 落到默认黑色（库名变黑根因）。
 */

private const val TAG = "HonorGlassPopup"

private typealias HonorViewOwners = Triple<LifecycleOwner, ViewModelStoreOwner?, SavedStateRegistryOwner>

internal fun isHonorGlassRuntimeSupported(context: android.content.Context): Boolean =
    TranslucentBridge.isSupported(context)

/**
 * 配置一块静态（不自作缩放/微动）的荣耀液态琉璃材质。
 * 顺序严格对齐字节码契约：background = null 在 setVisualEffect 之前，
 * setRadius 与 setCornerRadiusWithClipChildren 在 setVisualEffect 之后。
 */
internal fun applyHonorStaticGlass(
    glass: HnVisualEffectLayout,
    radiusPx: Int,
    widgetSize: HnWidgetSize,
    scene: HnSceneType,
    forceLiquid: Boolean = true,
    colorChangedReceiver: IColorChangedReceiver? = null,
): Boolean {
    val r = radiusPx.coerceAtLeast(1)
    return runCatching {
        glass.background = null
        val effect = HnGlassEffect().apply {
            setWidgetSize(widgetSize)
            setSceneType(scene)
            if (forceLiquid) setMaterialType(HnMaterialType.LIQUID_GLASS)
            setInteractive(false)
            if (colorChangedReceiver != null) addColorChangedReceiver(colorChangedReceiver)
        }
        glass.setVisualEffect(effect)
        glass.setRadius(r)
        glass.setCornerRadiusWithClipChildren(r.toFloat(), true)
        true
    }.onFailure {
        VaultixLog.w(TAG) { "applyHonorStaticGlass failed: ${it.javaClass.simpleName}" }
    }.getOrDefault(false)
}

internal fun releaseHonorGlass(glass: HnVisualEffectLayout) {
    runCatching { glass.setVisualEffect(null) }.getOrDefault(Unit)
}

/** 官方玻璃明暗信号（null = 尚未回调，沿用当前主题基调）。 */
@Composable
internal fun rememberHonorGlassDarkSignal(): MutableState<Boolean?> =
    remember { mutableStateOf(null) }

/**
 * 把 `IColorChangedReceiver` 的回调切回主线程并只写状态（同值不重组）。
 * 回调可能来自系统 Binder 线程，直接写 Compose State 会引发跨线程快照竞争。
 */
internal fun honorGlassColorReceiver(
    darkSignal: MutableState<Boolean?>,
): IColorChangedReceiver {
    val mainHandler = Handler(Looper.getMainLooper())
    return object : IColorChangedReceiver {
        override fun colorChanged(type: Int, fraction: Float, isDarkMode: Boolean, bundle: Bundle?) {
            mainHandler.post {
                if (darkSignal.value != isDarkMode) darkSignal.value = isDarkMode
            }
        }
    }
}

/**
 * 仅当系统报告的玻璃明暗与当前主题明暗**相反**时才反转玻璃基调。
 * 同明暗时不反转，避免深色主题 + 暗背景下玻璃突然变浅的突兀感；
 * 信号未到（null）时保持原主题基调。纯函数，便于 JVM 单测。
 */
internal fun shouldInvertHonorGlassTone(themeDark: Boolean, glassDarkSignal: Boolean?): Boolean =
    glassDarkSignal != null && glassDarkSignal != themeDark

@Composable
private fun rememberHonorOwners(): HonorViewOwners {
    val lifecycleOwner = LocalLifecycleOwner.current
    val vmStoreOwner = LocalViewModelStoreOwner.current
    val savedStateOwner = LocalSavedStateRegistryOwner.current
    return Triple(lifecycleOwner, vmStoreOwner, savedStateOwner)
}

private fun createGlassComposeChild(
    glass: HnVisualEffectLayout,
    owners: HonorViewOwners,
    rimMarginPx: Int,
    content: @Composable () -> Unit,
): ComposeView {
    val compose = ComposeView(glass.context).apply {
        setBackgroundColor(AndroidColor.TRANSPARENT)
        setViewTreeLifecycleOwner(owners.first)
        if (owners.second != null) setViewTreeViewModelStoreOwner(owners.second)
        setViewTreeSavedStateRegistryOwner(owners.third)
        setContent(content)
    }
    val lp = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    )
    lp.setMargins(rimMarginPx, rimMarginPx, rimMarginPx, rimMarginPx)
    glass.addView(compose, lp)
    return compose
}

@Composable
internal fun HonorGlassWindowPanel(
    modifier: Modifier,
    cornerRadius: Dp,
    widgetSize: HnWidgetSize,
    scene: HnSceneType,
    darkVeilAlpha: Float,
    lightVeilAlpha: Float,
    rimMargin: Dp = HONOR_GLASS_RIM_MARGIN,
    darkSignal: MutableState<Boolean?>? = null,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val owners = rememberHonorOwners()
    val radiusPx = with(density) { cornerRadius.roundToPx() }
    val rimMarginPx = with(density) { rimMargin.roundToPx() }

    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val shapes = MaterialTheme.shapes
    val colorsState = remember { mutableStateOf(colors) }
    val typographyState = remember { mutableStateOf(typography) }
    val shapesState = remember { mutableStateOf(shapes) }
    val contentState = remember { mutableStateOf(content) }
    SideEffect {
        colorsState.value = colors
        typographyState.value = typography
        shapesState.value = shapes
        contentState.value = content
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val glass = HnVisualEffectLayout(ctx)
            applyHonorStaticGlass(
                glass = glass,
                radiusPx = radiusPx,
                widgetSize = widgetSize,
                scene = scene,
                colorChangedReceiver = darkSignal?.let(::honorGlassColorReceiver),
            )
            createGlassComposeChild(glass, owners, rimMarginPx) {
                val cs = colorsState.value
                val themeDark = isDarkSurface(cs.surface)
                val invert = shouldInvertHonorGlassTone(themeDark, darkSignal?.value)
                val veilColor = if (invert) cs.inverseSurface else cs.surfaceContainerHigh
                val veilAlpha = if (invert) {
                    if (themeDark) lightVeilAlpha else darkVeilAlpha
                } else {
                    if (themeDark) darkVeilAlpha else lightVeilAlpha
                }
                val foreground = if (invert) cs.inverseOnSurface else cs.onSurface
                MaterialTheme(
                    colorScheme = cs,
                    typography = typographyState.value,
                    shapes = shapesState.value,
                ) {
                    CompositionLocalProvider(
                        LocalLiquidGlassEnabled provides false,
                        LocalHonorGlassEnabled provides false,
                        LocalGlassOverlayHost provides null,
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(cornerRadius),
                            color = veilColor.copy(alpha = veilAlpha),
                            contentColor = foreground,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                        ) {
                            Box { contentState.value() }
                        }
                    }
                }
            }
            glass
        },
        onRelease = { glass -> releaseHonorGlass(glass) },
    )
}

/** 右缘对齐锚点右缘、顶边在锚点下沿 + gap，夹在窗口安全边距内的菜单定位器。 */
private class HonorMenuPositionProvider(
    private val gapPx: Int,
    private val marginPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val minX = marginPx
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(minX)
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(minX, maxX)
        val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(0)
        val y = (anchorBounds.bottom + gapPx).coerceIn(0, maxY)
        return IntOffset(x, y)
    }
}

/** 底部对齐弹窗定位器（导航栏避让由外层 navigationBarsPadding 处理）。 */
private object HonorBottomPositionProvider : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
}

internal val HONOR_POPUP_PROPERTIES = PopupProperties(
    focusable = true,
    dismissOnBackPress = true,
    dismissOnClickOutside = true,
    clippingEnabled = false,
    usePlatformDefaultWidth = false,
)

/**
 * ⋮ 菜单专用荣耀原生琉璃外壳：直接放在锚点 Box 组合内调用（Popup 自动取锚点边界）。
 * 设备不支持荣耀通透材质时调用方不应走本分支。
 */
@Composable
fun HonorGlassDropdownPopup(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    if (!isHonorGlassRuntimeSupported(context)) {
        onDismissRequest()
        return
    }
    val gapPx = with(density) { HONOR_MENU_GAP.roundToPx() }
    val marginPx = with(density) { HONOR_POPUP_MARGIN.roundToPx() }
    val positionProvider = remember(gapPx, marginPx) { HonorMenuPositionProvider(gapPx, marginPx) }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = HONOR_POPUP_PROPERTIES,
    ) {
        HonorGlassWindowPanel(
            modifier = Modifier
                .width(HONOR_MENU_WIDTH)
                .wrapContentHeight(),
            cornerRadius = HONOR_MENU_CORNER,
            widgetSize = HnWidgetSize.BIG,
            scene = HnSceneType.IMMERSIVE,
            darkVeilAlpha = 0.76f,
            lightVeilAlpha = 0.86f,
            darkSignal = rememberHonorGlassDarkSignal(),
            content = content,
        )
    }
}

/**
 * 「+」面板专用荣耀原生琉璃底部弹窗外壳：与原 LiquidGlassSheet 同口径「通栏全宽 + 底边贴屏底」
 * （导航栏避让放在内部面板内容里，不让玻璃外壳悬空或缩窄），点外部 / 返回键关闭由 Popup 与 BackHandler 处理。
 */
@Composable
fun HonorGlassBottomSheetPopup(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    if (!isHonorGlassRuntimeSupported(context)) {
        onDismissRequest()
        return
    }
    Popup(
        popupPositionProvider = HonorBottomPositionProvider,
        onDismissRequest = onDismissRequest,
        properties = HONOR_POPUP_PROPERTIES,
    ) {
        HonorGlassWindowPanel(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight(),
            cornerRadius = HONOR_SHEET_CORNER,
            widgetSize = HnWidgetSize.BIG,
            scene = HnSceneType.GENERAL,
            darkVeilAlpha = 0.62f,
            lightVeilAlpha = 0.72f,
            rimMargin = 0.dp,
            darkSignal = rememberHonorGlassDarkSignal(),
            content = content,
        )
    }
}

private val HONOR_MENU_CORNER = 24.dp
private val HONOR_SHEET_CORNER = 28.dp
private val HONOR_MENU_WIDTH = 280.dp
private val HONOR_MENU_GAP = 6.dp
private val HONOR_POPUP_MARGIN = 8.dp
private val HONOR_GLASS_RIM_MARGIN = 6.dp
