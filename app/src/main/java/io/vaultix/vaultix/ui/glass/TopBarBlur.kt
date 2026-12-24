/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * 顶栏模糊（2026-12-24，用户选定：第一期只做顶部模糊、独立开关默认开启）。
 *
 * ## 观感与原理（对齐用户给的参考截图：状态栏下缘「滚上来的字被糊开、往下渐显」）
 *
 * 截图效果 = **磨砂模糊层**（`frostedRenderEffect`：模糊 + 饱和度）+ **顶部纵向渐变遮罩**。
 * 前者把滚进顶栏区域的列表内容糊开，后者从状态栏顶部的高浓度主题色过渡到下缘全透明：
 * 文字按钮画在这一切**之后**（顶栏 Row 内），永远清晰。
 *
 * ## 三条铁律（与 [LiquidGlassSource] / [LiquidGlassSheet] 同源，破了就出鬼影）
 *
 * 1. **源里不能有顶栏**：源挂在各 Tab「内容层容器」（不含顶栏兄弟层）上（[liquidGlassContentSourceFromLocal]），
 *    否则顶栏的不透明底色把列表盖住、文字被录进源 → 模糊层把文字糊一遍叠在清晰文字上 = 重影。
 * 2. **顶栏自备中转层**：用 `rememberGraphicsLayer()` 自己的 `scratch` 采样 `source.contentLayer`，
 *    **不借 `source.effectLayer`**（那是底栏专用的，两个消费者轮流改它会互相覆盖）。
 * 3. **模糊像素必须裁剪在本层边界内**（`clipRect`）：`drawLayer(scratch)` 画的是整块源画布，
 *    不裁就会把顶栏下方的列表也糊一遍。
 *
 * ## 回退顺序（全部静默、无崩溃路径）
 *
 * - 开关关 / 未提供源（非主壳页面）/ 系统不支持（API < 31）→ `topBarGlassBackdrop` 不被调用或退回实色；
 * - OLED 纯黑（`surface == Color.Black`）→ 由 `VaultixExpressiveTopBar` 直接走原实色逻辑
 *   （模糊纯黑仍是纯黑，叠加渐变只会顶出一条黑带）；
 * - `frostedRenderEffect` 创建失败（软件渲染路径）→ 回退 `fallbackColor.copy(alpha = fallbackAlpha)` 实色。
 */

/** 顶栏磨砂模糊半径：比面板 24dp 略轻，下缘渐变过渡自然。 */
private val TOP_BAR_BLUR_RADIUS = 20.dp

/** 渐变遮罩的 alpha 常量（命名常量，避免 detekt MagicNumber）。 */
private const val TOP_SCRIM_ALPHA_0 = 0.95f
private const val TOP_SCRIM_ALPHA_1 = 0.88f
private const val TOP_SCRIM_ALPHA_2 = 0.45f
private const val TOP_SCRIM_ALPHA_END = 0f

/** 渐变分段位置（0..1，顶 = 屏幕最上沿，1 = 顶栏下缘）。 */
private const val TOP_SCRIM_STOP_1 = 0.35f
private const val TOP_SCRIM_STOP_2 = 0.75f

/**
 * 顶栏纵向渐变遮罩的 `colorStops`。
 *
 * 抽成顶层纯函数是为了能用 JVM 单测钉住形状：stop 单调递增、首尾 0/1、
 * alpha **单调递减**且末位恒 0（顶栏下缘不能有硬边/色带）。
 */
internal fun topBarScrimColorStops(baseColor: Color): Array<Pair<Float, Color>> = arrayOf(
    0f to baseColor.copy(alpha = TOP_SCRIM_ALPHA_0),
    TOP_SCRIM_STOP_1 to baseColor.copy(alpha = TOP_SCRIM_ALPHA_1),
    TOP_SCRIM_STOP_2 to baseColor.copy(alpha = TOP_SCRIM_ALPHA_2),
    1f to baseColor.copy(alpha = TOP_SCRIM_ALPHA_END),
)

/**
 * 壳层的玻璃源（顶栏模糊与底栏磨砂共用同一个 `contentLayer`，不重复录源）。
 * 默认 `null`：不在主壳里的页面（详情 / 二级设置页）拿不到源 ⇒ 顶栏自动保持原样。
 */
val LocalLiquidGlassSource = staticCompositionLocalOf<LiquidGlassSource?> { null }

/** 顶部模糊开关（壳层下发，已乘过系统模糊能力）。默认 false = 未接入页面维持原样。 */
val LocalTopBarBlurEnabled = staticCompositionLocalOf<Boolean> { false }

/** 顶部模糊是否真正生效（开关 × 系统能力）。抽纯函数避免壳层 `&&` 顶破 detekt 圈复杂度 14。 */
internal fun topBarBlurActive(requested: Boolean, blurSupported: Boolean): Boolean =
    requested && blurSupported

/**
 * 把当前 Tab 的**内容层容器**（不含顶栏兄弟节点）登记为壳层玻璃源。
 *
 * 与直接调 [liquidGlassSource] 的区别：自动读壳层 CompositionLocal，并把 `enabled`
 * 收敛到 `isLiquidGlassBlurSupported()`（系统不支持模糊时完全不登记、不做离屏拷贝）。
 */
@Composable
fun Modifier.liquidGlassContentSourceFromLocal(): Modifier {
    val source = LocalLiquidGlassSource.current ?: return this
    return this.liquidGlassSource(source = source, enabled = isLiquidGlassBlurSupported())
}

/**
 * 顶栏的模糊背景修饰符：只画在 `drawBehind`（子项标题与按钮画在它之后，永远清晰）。
 *
 * @param source 顶栏外的壳层玻璃源；null 时退回实色背景。
 * @param fallbackColor 主题色 `surface`（磨砂底色与渐变遮罩基色）。
 * @param fallbackAlpha 无源/无模糊能力时的实色不透明度（沿用顶栏原 `barBackgroundAlpha`）。
 */
@Composable
fun Modifier.topBarGlassBackdrop(
    source: LiquidGlassSource?,
    fallbackColor: Color,
    fallbackAlpha: Float,
): Modifier {
    val blurRadiusPx = with(LocalDensity.current) { TOP_BAR_BLUR_RADIUS.toPx() }
    val effect = remember(blurRadiusPx) { frostedRenderEffect(blurRadiusPx) }
    val scrim = remember(fallbackColor) {
        Brush.verticalGradient(colorStops = topBarScrimColorStops(fallbackColor))
    }
    val scratch = rememberGraphicsLayer()
    var offset by remember { mutableStateOf(Offset.Zero) }

    if (source == null || effect == null) {
        return this.drawBehind {
            drawRect(color = fallbackColor, alpha = fallbackAlpha)
        }
    }
    return this
        .onGloballyPositioned { coords ->
            val next = backdropOffset(source.bounds, coords.boundsInRoot())
            if (next != offset) offset = next
        }
        .drawBehind {
            val srcSize = source.size
            val hasSource = srcSize.width > 0 && srcSize.height > 0
            if (!hasSource) {
                drawRect(color = fallbackColor, alpha = fallbackAlpha)
                return@drawBehind
            }
            // 先铺一层不透明底色：源里列表之间的透明空隙才不会透出窗口底色发黑。
            drawRect(color = fallbackColor)
            clipRect(0f, 0f, size.width, size.height) {
                drawIntoCanvas { canvas ->
                    canvas.save()
                    canvas.translate(offset.x, offset.y)
                    scratch.record(size = srcSize) { drawLayer(source.contentLayer) }
                    scratch.renderEffect = effect
                    scratch.alpha = 1f
                    drawLayer(scratch)
                    canvas.restore()
                }
            }
            drawRect(brush = scrim)
        }
}
