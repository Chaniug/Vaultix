/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue

/**
 * 全站统一的「果冻按压」弹簧（2026-12-24）：与底栏 DockJellySpring 同一配方
 * （dampingRatio 0.45 / stiffness 620）—— 按下略放大、松手过冲回弹，给顶栏玻璃钮、
 * 主操作按钮与底栏 Tab 一致的手感。
 */
internal val JellyPressSpring = spring<Float>(
    dampingRatio = 0.45f,
    stiffness = 620f,
)

/** 按压进度（0 → 1，低阻尼 spring）：在 `graphicsLayer` 绘制阶段读，动画期间零重组。 */
@Composable
internal fun rememberJellyPressProgress(source: InteractionSource): State<Float> {
    val pressed by source.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = JellyPressSpring,
        label = "jelly-press-progress",
    )
}
