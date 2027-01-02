/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.shell

import android.content.Context
import android.graphics.Color as AndroidColor
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.hihonor.uikit.transparency.api.HnSceneType
import com.hihonor.uikit.transparency.api.HnVisualEffectLayout
import com.hihonor.uikit.transparency.api.HnWidgetSize
import io.vaultix.vaultix.ui.glass.GlassBubbleInkDark
import io.vaultix.vaultix.ui.glass.GlassBubbleInkLight
import io.vaultix.vaultix.ui.glass.glassHighlightColor
import io.vaultix.vaultix.ui.glass.LiquidGlassSource
import io.vaultix.vaultix.ui.glass.applyHonorStaticGlass
import io.vaultix.vaultix.ui.glass.isDarkSurface
import io.vaultix.vaultix.ui.glass.isHonorGlassRuntimeSupported
import io.vaultix.vaultix.ui.glass.releaseHonorGlass
import io.vaultix.vaultix.ui.theme.LocalWallpaperSeed
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import kotlin.math.roundToInt

/**
 * 荣耀双层液态琉璃底栏（2026-12-30 修复版：Compose 原位 Box 叠层 + 顶层纯 Compose 触摸层）。
 *
 * ## 四层结构（自下而上）与为什么这样排
 *
 * 1. **L1 常驻荣耀底槽**（`HnVisualEffectLayout`，`isInteractive = false`）：纹丝不动、无离屏缩放缓冲。
 * 2. **常态图标视觉层**：复用原 `DockRow` 画常态图标/选中 pill/`+` 珠，`clearAndSetSemantics` 清掉语义，
 *    回调留空 —— 它只负责画，不承接点击；透镜盖上来时由透镜自身高不透明琉璃底直接盖住底层图标。
 * 3. **L3 荣耀小透镜胶囊**（`HnVisualEffectLayout` 静态材质外壳 + 宿主树矢量放大行）：
 *    - 玻璃壳尺寸恒为 [Spec.lensWidth] × [Spec.lensHeight]，位置只在 `Modifier.offset` 放置阶段读 `lens.x`；
 *    - 放大行、veil 与高光同在宿主 Compose 树，`drawWithContent` 绘制期读 `lens.x`，
 *      与玻璃壳同帧（绝不再放进 `AndroidView.factory` 的独立 `ComposeView`，否则独立 Composition
 *      重组晚一拍 ⇒ 拖到卡包还显示「+」/到设置还显示「卡包」）；
 *    - `clipPath` 到透镜胶囊 + `scale(pivot = rect.center)` 矢量放大（不缩放玻璃容器、不拉伸位图）；
 *    - **放在顶层透明触摸层之下 ⇒ 它无论移动到哪里、是否淡出隐形，都绝不可能挡住任何按钮点击**
 *      （Compose 的 `AndroidView` 参与自身命中测试，若放在可点击 Compose 之上，即使 alpha=0 也会留下点击死区）。
 * 4. **顶层透明触摸与语义层**（纯 Compose `DockRow`，`alpha(0)`）：所有 `clickable`、行级 `pointerInput`、
 *    `Role.Tab`/`selected` 语义照常工作；`lensShowOnHold = false` 保证只有「按住并拖动」才浮出透镜。
 *    纯 Compose 指针命中测试优先于下方的 `AndroidView`，因此 100% 触摸直达本层，零遮挡零串点。
 */

private class TouchThroughFrameLayout(context: Context) : FrameLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean = false
}

private fun createTouchThroughGlass(
    context: Context,
    radiusPx: Int,
    widgetSize: HnWidgetSize,
    scene: HnSceneType,
): FrameLayout {
    val wrapper = TouchThroughFrameLayout(context).apply {
        setBackgroundColor(AndroidColor.TRANSPARENT)
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    val glass = HnVisualEffectLayout(context).apply {
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    applyHonorStaticGlass(glass, radiusPx, widgetSize, scene)
    wrapper.addView(
        glass,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ),
    )
    return wrapper
}

private fun releaseTouchThroughGlass(wrapper: FrameLayout) {
    for (i in 0 until wrapper.childCount) {
        (wrapper.getChildAt(i) as? HnVisualEffectLayout)?.let { releaseHonorGlass(it) }
    }
}

/**
 * 荣耀原生「+」玻璃珠（2027-01-02 用户拍板）：只在荣耀原生液态玻璃档使用。
 *
 * 与底栏 L1 同一套 [createTouchThroughGlass]（`HnVisualEffectLayout` 静态材质、`setInteractive(false)`、
 * 触摸穿透），尺寸 = [Spec.bubbleSize] 正方形、半径 = 半边长 ⇒ 正圆。
 * 由 [AddButton] 作为底层背景叠在 `+` 图标之下；点击、按压缩放仍走外层 Compose `clickable`，
 * 所以这里必须触摸穿透（`TouchThroughFrameLayout`）——否则 AndroidView 会抢走命中测试。
 */
@Composable
internal fun HonorNativeGlassBubble(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val radiusPx = with(density) { (Spec.bubbleSize / 2f).roundToPx() }
    AndroidView(
        modifier = modifier.clearAndSetSemantics {},
        factory = { ctx ->
            createTouchThroughGlass(ctx, radiusPx, HnWidgetSize.SMALL, HnSceneType.IMMERSIVE)
        },
        onRelease = { wrapper -> releaseTouchThroughGlass(wrapper) },
    )
}

@Composable
fun HonorGlassDockSurface(
    tabs: List<VaultixNavItem>,
    selected: VaultixNavItem,
    onSelect: (VaultixNavItem) -> Unit,
    onAdd: (VaultixNavItem) -> Unit,
    onTabReselect: (VaultixNavItem) -> Unit,
    liquidGlassFallback: Boolean = true,
    glassSource: LiquidGlassSource? = null,
) {
    val context = LocalContext.current
    if (!isHonorGlassRuntimeSupported(context)) {
        VaultixBottomDock(
            tabs = tabs,
            selected = selected,
            onSelect = onSelect,
            onAdd = onAdd,
            onTabReselect = onTabReselect,
            liquidGlass = liquidGlassFallback,
            glassSource = glassSource,
        )
        return
    }

    val haptic = LocalHapticFeedback.current
    val handleSelect: (VaultixNavItem) -> Unit = { item ->
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        onSelect(item)
    }
    val handleAdd: (VaultixNavItem) -> Unit = { tab ->
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        onAdd(tab)
    }
    val lens = rememberDockLensHandlers(tabs, selected, handleSelect, handleAdd)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = Spacing.md,
                end = Spacing.md,
                top = UiSize.TightGap,
                bottom = UiSize.SecondaryIcon,
            ),
    ) {
        val fullWidth = maxWidth
        val density = LocalDensity.current
        val barRadiusPx = with(density) { (Spec.barHeight / 2f).roundToPx() }
        val lensRadiusPx = with(density) { (Spec.lensHeight / 2f).roundToPx() }

        // L1：常驻荣耀底槽（触摸由最顶层纯 Compose DockRow 承接，不会传到这里）。
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(DockBarHeight)
                .clearAndSetSemantics {},
            factory = { ctx ->
                createTouchThroughGlass(ctx, barRadiusPx, HnWidgetSize.SMALL, HnSceneType.IMMERSIVE)
            },
            onRelease = { wrapper -> releaseTouchThroughGlass(wrapper) },
        )

        // L2：常态图标视觉层（只画不点，清掉子语义避免读屏/自动化读到两份）。
        Box(modifier = Modifier.clearAndSetSemantics {}) {
            DockRow(
                tabs = tabs,
                selected = selected,
                onSelect = {},
                onAdd = {},
                onTabReselect = {},
                glass = true,
                // 2027-01-02：荣耀原生档的「+」珠也走原生玻璃（与底栏 L1 同材质）。
                nativeBubble = true,
                lens = DockLensHandlers(),
                lensController = null,
                lensShowOnHold = false,
            )
        }

        // L3：荣耀小透镜胶囊（位于顶层透明触摸层之下 ⇒ 永不抢点击）。
        HonorLensLayer(
            lens = lens,
            tabs = tabs,
            fullWidth = fullWidth,
            lensRadiusPx = lensRadiusPx,
        )

        // L4：最顶层透明触摸与语义层（alpha=0 的纯 Compose 层照常收 pointerInput/clickable/semantics）。
        Box(modifier = Modifier.fillMaxWidth().alpha(0f)) {
            DockRow(
                tabs = tabs,
                selected = selected,
                onSelect = handleSelect,
                onAdd = handleAdd,
                onTabReselect = onTabReselect,
                glass = false,
                lens = lens.handlers,
                lensController = null,
                // 用户拍板：只有「按住并拖动」才出透镜；单纯按住不动不弹透镜。
                lensShowOnHold = false,
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.HonorLensLayer(
    lens: DockLensController,
    tabs: List<VaultixNavItem>,
    fullWidth: androidx.compose.ui.unit.Dp,
    lensRadiusPx: Int,
) {
    val visible by lens.visible
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = if (visible) LENS_FADE_IN_MS else LENS_FADE_OUT_MS),
        label = "honor-dock-lens-alpha",
    )
    SideEffect { lens.alpha.floatValue = alpha }

    val density = LocalDensity.current
    val geometry = remember(fullWidth) {
        DockGeometry(containerWidth = fullWidth, spec = Spec)
    }
    val rowWidthDp = (fullWidth - Spec.rowPaddingX * 2).coerceAtLeast(1.dp)
    val cs = MaterialTheme.colorScheme
    val dark = isDarkSurface(cs.surface)
    val veilColor = cs.surfaceContainerHigh.copy(alpha = if (dark) 0.94f else 0.95f)
    val highlight = glassHighlightColor(LocalWallpaperSeed.current)
    val contentScale = Spec.lensContentScale

    Box(
        modifier = Modifier
            .matchParentSize()
            .padding(horizontal = Spec.rowPaddingX)
            .graphicsLayer { this.alpha = alpha }
            .clearAndSetSemantics {},
    ) {
        // ① 荣耀玻璃壳：只在 offset 放置阶段读 lens.x，随宿主同帧平移。
        AndroidView(
            modifier = Modifier
                .offset {
                    val rect = geometry.lensRect(lens.x.floatValue, density)
                    IntOffset(rect.left.roundToInt(), rect.top.roundToInt())
                }
                .size(Spec.lensWidth, Spec.lensHeight)
                .clearAndSetSemantics {},
            factory = { ctx ->
                createTouchThroughGlass(ctx, lensRadiusPx, HnWidgetSize.SMALL, HnSceneType.IMMERSIVE)
            },
            onRelease = { wrapper -> releaseTouchThroughGlass(wrapper) },
        )

        // ② 放大行与琉璃 veil：必须与 ① 同在宿主 Compose 树、绘制期读 lens.x。
        //    2026-12-31 真机「慢一槽」根因：旧版把放大行塞进 AndroidView.factory 里的
        //    独立 ComposeView，其独立 Composition 的重组晚于宿主 offset ⇒ 玻璃壳已在
        //    卡包/设置，内容却停在「+」/「卡包」；App 自研档同树绘制无此问题。
        //    这里与 DockLens 同构：clipPath 到透镜胶囊 + 以 rect.center 为锚点矢量放大。
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithContent {
                    val rect = geometry.lensRect(lens.x.floatValue, density)
                    clipPath(lensCapsulePath(rect, Spec.lensCornerPercent)) {
                        drawRect(color = veilColor, topLeft = rect.topLeft, size = rect.size)
                        withTransform({
                            scale(
                                scaleX = contentScale,
                                scaleY = contentScale,
                                pivot = rect.center,
                            )
                        }) {
                            this@drawWithContent.drawContent()
                        }
                        drawRoundRect(
                            color = highlight.copy(alpha = if (dark) 0.38f else 0.65f),
                            topLeft = rect.topLeft,
                            size = rect.size,
                            cornerRadius = CornerRadius(rect.height * Spec.lensCornerPercent),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                },
        ) {
            DockLensTabsRow(
                tabs = tabs,
                tint = cs.primary,
                addTint = if (dark) GlassBubbleInkDark else GlassBubbleInkLight,
                rowWidth = rowWidthDp,
            )
        }
    }
}

/**
 * 主壳底栏材质分流（互斥、磨砂全关才显现）：
 * - [useHonorGlass] 为真且设备支持 → 荣耀双层琉璃（静态底槽 + 小透镜平移放大）；
 * - 否则 → 原 [VaultixBottomDock]（[liquidGlass] true = App 液态含 L3 放大镜，false = 磨砂玻璃）。
 */
@Composable
fun MainDockSurfaceSwitch(
    selected: VaultixNavItem,
    onSelect: (VaultixNavItem) -> Unit,
    onAdd: (VaultixNavItem) -> Unit,
    onTabReselect: (VaultixNavItem) -> Unit,
    liquidGlass: Boolean,
    useHonorGlass: Boolean,
    glassSource: LiquidGlassSource?,
) {
    val tabs = remember { VaultixNavItem.entries.toList() }
    val context = LocalContext.current
    val canHonor = useHonorGlass && isHonorGlassRuntimeSupported(context)
    if (canHonor) {
        HonorGlassDockSurface(
            tabs = tabs,
            selected = selected,
            onSelect = onSelect,
            onAdd = onAdd,
            onTabReselect = onTabReselect,
            liquidGlassFallback = liquidGlass,
            glassSource = glassSource,
        )
    } else {
        VaultixBottomDock(
            tabs = tabs,
            selected = selected,
            onSelect = onSelect,
            onAdd = onAdd,
            onTabReselect = onTabReselect,
            liquidGlass = liquidGlass,
            glassSource = glassSource,
        )
    }
}

private const val LENS_FADE_IN_MS = 120
private const val LENS_FADE_OUT_MS = 180
