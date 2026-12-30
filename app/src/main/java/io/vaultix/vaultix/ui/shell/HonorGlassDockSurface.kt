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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.hihonor.uikit.transparency.api.HnSceneType
import com.hihonor.uikit.transparency.api.HnVisualEffectLayout
import com.hihonor.uikit.transparency.api.HnWidgetSize
import io.vaultix.vaultix.ui.glass.GlassBubbleInkDark
import io.vaultix.vaultix.ui.glass.GlassBubbleInkLight
import io.vaultix.vaultix.ui.glass.LiquidGlassSource
import io.vaultix.vaultix.ui.glass.applyHonorStaticGlass
import io.vaultix.vaultix.ui.glass.isDarkSurface
import io.vaultix.vaultix.ui.glass.isHonorGlassRuntimeSupported
import io.vaultix.vaultix.ui.glass.releaseHonorGlass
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
 * 3. **L3 荣耀小透镜胶囊**（`HnVisualEffectLayout` 静态材质外壳 + 内部矢量放大行）：
 *    - 尺寸恒为 [Spec.lensWidth] × [Spec.lensHeight]，位置只在 `Modifier.offset` 放置阶段读 `lens.x`；
 *    - 放大行用 `drawWithContent` + `scale(pivot = 画布中心)` 矢量绘制（不缩放玻璃容器、不拉伸位图，清晰不发虚）；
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
    val rowWidthState = remember { mutableStateOf(rowWidthDp) }
    val colors = MaterialTheme.colorScheme
    val colorsState = remember { mutableStateOf(colors) }
    SideEffect {
        rowWidthState.value = rowWidthDp
        colorsState.value = colors
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val vmStoreOwner = LocalViewModelStoreOwner.current
    val savedStateOwner = LocalSavedStateRegistryOwner.current
    val contentScale = Spec.lensContentScale

    Box(
        modifier = Modifier
            .matchParentSize()
            .padding(horizontal = Spec.rowPaddingX)
            .clearAndSetSemantics {},
    ) {
        AndroidView(
            modifier = Modifier
                .offset {
                    val rect = geometry.lensRect(lens.x.floatValue, density)
                    IntOffset(rect.left.roundToInt(), rect.top.roundToInt())
                }
                .graphicsLayer { this.alpha = alpha }
                .size(Spec.lensWidth, Spec.lensHeight)
                .clearAndSetSemantics {},
            factory = { ctx ->
                val wrapper = createTouchThroughGlass(
                    context = ctx,
                    radiusPx = lensRadiusPx,
                    widgetSize = HnWidgetSize.SMALL,
                    scene = HnSceneType.IMMERSIVE,
                )
                val glass = wrapper.getChildAt(0) as HnVisualEffectLayout
                val compose = ComposeView(ctx).apply {
                    setBackgroundColor(AndroidColor.TRANSPARENT)
                    setViewTreeLifecycleOwner(lifecycleOwner)
                    setViewTreeViewModelStoreOwner(vmStoreOwner)
                    setViewTreeSavedStateRegistryOwner(savedStateOwner)
                    setContent {
                        val cs = colorsState.value
                        val dark = isDarkSurface(cs.surface)
                        val rw = rowWidthState.value
                        val rwPx = with(density) { rw.toPx() }.roundToInt()
                        val barPx = with(density) { DockBarHeight.toPx() }.roundToInt()
                        val lensWpx = with(density) { Spec.lensWidth.toPx() }
                        val lensHpx = with(density) { Spec.lensHeight.toPx() }
                        val veilColor = cs.surfaceContainerHigh.copy(alpha = if (dark) 0.94f else 0.95f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(percent = 50))
                                .background(veilColor),
                        ) {
                            // place 把透镜左上对齐画布 (0,0)，再 scale(pivot = 画布中心) ⇒ rect.center 严格落在透镜中心。
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .layout { measurable, constraints ->
                                        val w = constraints.maxWidth
                                        val h = constraints.maxHeight
                                        val placeable = measurable.measure(Constraints.fixed(rwPx, barPx))
                                        layout(w, h) {
                                            val rect = geometry.lensRect(lens.x.floatValue, density)
                                            placeable.place((-rect.left).roundToInt(), (-rect.top).roundToInt())
                                        }
                                    }
                                    .drawWithContent {
                                        withTransform({
                                            scale(
                                                scaleX = contentScale,
                                                scaleY = contentScale,
                                                pivot = Offset(lensWpx / 2f, lensHpx / 2f),
                                            )
                                        }) {
                                            this@drawWithContent.drawContent()
                                        }
                                    },
                            ) {
                                DockLensTabsRow(
                                    tabs = tabs,
                                    tint = cs.primary,
                                    addTint = if (dark) GlassBubbleInkDark else GlassBubbleInkLight,
                                    rowWidth = rw,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .drawBehind {
                                        val r = size.height / 2f
                                        drawRoundRect(
                                            color = Color.White.copy(alpha = if (dark) 0.38f else 0.65f),
                                            cornerRadius = CornerRadius(r, r),
                                            style = Stroke(width = 1.dp.toPx()),
                                        )
                                    },
                            )
                        }
                    }
                }
                glass.addView(
                    compose,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
                wrapper
            },
            onRelease = { wrapper -> releaseTouchThroughGlass(wrapper) },
        )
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
