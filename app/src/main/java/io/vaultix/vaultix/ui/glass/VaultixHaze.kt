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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/**
 * 壳层下发的 Haze 状态（2026-12-24）。
 *
 * 为什么改用 Haze：自研 GraphicsLayer 管线在 Android 17 HWUI 下，顶栏与底栏同时采样
 * 同一 contentLayer 会让 RenderNode 父链成环，RenderThread 在 computeTransformImpl 栈溢出
 * （冷启动 2s 必崩）。Haze 用「一个 State + 一处 hazeSource + 多个 node-owned 临时效果层」
 * 解决多消费者共存，业务代码零 GraphicsLayer。
 */
val LocalVaultixHazeState = staticCompositionLocalOf<HazeState?> { null }

/** 主壳内容层登记为 Haze 模糊源；一处录源，供顶栏 / 底栏等多个效果共享。 */
fun Modifier.vaultixHazeSource(state: HazeState): Modifier = this.hazeSource(state)

/**
 * 挂在**内容容器**（顶栏的兄弟节点，而非包住顶栏的外层 Box）上登记 Haze 源。
 *
 * Haze 2.1.0 明令禁止 `hazeEffect` 在祖先 `hazeSource` 的录制期间绘制
 * （`IllegalArgumentException: Modifier.hazeEffect nodes cannot draw an ancestor Modifier.hazeSource`）。
 * 顶栏在各页 Box 内叠加绘制，因此源必须下沉到内容容器，使顶栏 Effect 与源成为兄弟而非后代。
 */
@Composable
fun Modifier.vaultixHazeSourceFromLocal(): Modifier {
    val state = LocalVaultixHazeState.current ?: return this
    return if (isLiquidGlassBlurSupported()) this.vaultixHazeSource(state) else this
}

/**
 * 顶栏的 Haze 磨砂背景：渐进模糊（上浓下淡）+ **渐变色着色**（不是整条实色底），
 * 标题按钮画在它之后永远清晰。
 *
 * ## 2026-12-25 凌晨重做（用户「深色模式下顶栏颜色和内容差别太大，看着不和谐」）
 *
 * 旧实现用 `backgroundColor(fallbackColor)` —— 它会在**整个顶栏高度**均匀铺一层实色
 * （progressive 只管模糊强度、不管这层底色）。深色 / 纯黑下就变成一条与下面纯黑内容
 * 硬切开的灰板（`#101012` 顶栏 vs `#000000` 内容）。iOS / Material 3 的做法不是给顶栏
 * 铺实色，而是**透明底 + 随内容滚入渐显的着色**：所以这里底色一律 `Color.Transparent`，
 * 改用 `tint(Brush.verticalGradient(...))` 做「上浓下淡」的着色 —— 效果层的着色只覆盖
 * 渐变范围内的内容，顶栏下缘与内容自然衔接，没有色带。
 *
 * 前提：`state` 为 null（没挂模糊）时仍退回实色 `fallbackColor`，保证低版本兼容。
 */
@Composable
fun Modifier.topBarHazeBackdrop(
    state: HazeState?,
    fallbackColor: Color,
    fallbackAlpha: Float,
): Modifier {
    if (state == null) {
        return this.drawBehind { drawRect(color = fallbackColor, alpha = fallbackAlpha) }
    }
    val tintBrush = remember(fallbackColor) {
        // 顶栏着色渐变：顶部接近实色（0.92）→ 下半透明（0.0），与内容的色差在此渐消。
        Brush.verticalGradient(
            0f to fallbackColor.copy(alpha = 0.92f),
            0.55f to fallbackColor.copy(alpha = 0.55f),
            1f to Color.Transparent,
        )
    }
    val style = remember(fallbackColor) {
        HazeBlurStyle {
            blurRadius(20.dp)
            // ⚠️ 不要用 backgroundColor(fallbackColor)：它在整个高度铺实色，深色下就是那条灰板。
            backgroundColor(Color.Transparent)
            colorEffects(listOf(HazeColorEffect.tint(tintBrush)))
            progressive(
                HazeProgressive.verticalGradient(
                    startIntensity = 1f,
                    endIntensity = 0f,
                ),
            )
        }
    }
    return this.hazeBlur(
        input = HazeInput.Sources(state),
        style = style,
        performanceMode = HazePerformanceMode.Balanced,
    )
}
