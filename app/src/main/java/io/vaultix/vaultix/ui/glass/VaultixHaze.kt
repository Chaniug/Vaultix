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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.blur.HazeBlurStyle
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
 * 顶栏的 Haze 磨砂背景：渐进模糊（上浓下淡）+ 主题色底，标题按钮画在它之后永远清晰。
 *
 * 性能：效果层只有顶栏自身大小 + 模糊边缘，不模糊整屏；`Balanced` 档兼顾观感与帧率。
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
    val style = remember(fallbackColor) {
        HazeBlurStyle {
            blurRadius(20.dp)
            backgroundColor(fallbackColor)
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
