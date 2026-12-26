/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.shell

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * 透镜视觉策略（可插拔）：把「透镜长什么样」与「几何/手势/挖洞」彻底解耦。
 *
 * 新增效果（如槽间内容淡出、纯折射、磨砂透镜）只需实现一个 [DockLensStyle] 并在
 * [dockLensStyleOf] 中按档位注入，L0/L1/L2 与手势控制器一行不动。
 */
interface DockLensStyle {
    /** 透镜内主色行的放大倍率；1f 表示不放大。 */
    val contentScale: Float

    /** 是否绘制透镜内的主色放大行（与 L2 常态行互补裁切）。 */
    val showMagnifiedRow: Boolean

    /** 沿透镜轮廓绘制光学层；禁止不透明实底，否则背景透不出、双弧线复发。 */
    fun DrawScope.drawOptics(
        rect: Rect,
        spec: DockLayoutSpec,
        dark: Boolean,
        primary: Color,
        alpha: Float,
    )
}

/** A′ 透明玻璃：低 alpha 主色 tint + 细高光 rim + 橙/青棱镜微光（当前默认）。 */
object ClearDockLensStyle : DockLensStyle {
    override val contentScale: Float get() = DefaultDockLayoutSpec.lensContentScale
    override val showMagnifiedRow: Boolean = true

    override fun DrawScope.drawOptics(
        rect: Rect,
        spec: DockLayoutSpec,
        dark: Boolean,
        primary: Color,
        alpha: Float,
    ) {
        val path = lensCapsulePath(rect, spec.lensCornerPercent)
        drawPath(path, color = primary.copy(alpha = spec.lensTintAlpha * alpha))
        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = (if (dark) RIM_TOP_DARK else RIM_TOP_LIGHT) * alpha),
                    Color.White.copy(alpha = RIM_MID * alpha),
                    Color.White.copy(alpha = (if (dark) RIM_BOTTOM_DARK else RIM_BOTTOM_LIGHT) * alpha),
                ),
            ),
            style = Stroke(width = spec.lensRimWidth.toPx()),
        )
        drawPath(
            path = path,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(PRISM_CYAN_ARGB).copy(alpha = spec.lensPrismAlpha * alpha),
                    Color.Transparent,
                    Color(PRISM_AMBER_ARGB).copy(alpha = spec.lensPrismAlpha * alpha),
                ),
            ),
            style = Stroke(width = spec.lensPrismWidth.toPx()),
        )
    }

    private const val RIM_TOP_LIGHT = 0.85f
    private const val RIM_TOP_DARK = 0.55f
    private const val RIM_MID = 0.12f
    private const val RIM_BOTTOM_LIGHT = 0.45f
    private const val RIM_BOTTOM_DARK = 0.28f
    private const val PRISM_CYAN_ARGB = 0xFF59D9FF
    private const val PRISM_AMBER_ARGB = 0xFFFF9E40
}

/** 磨砂档可选：更淡的轮廓、不放大内容，保留通透感而不抢常态磨砂的安静。 */
object FrostedDockLensStyle : DockLensStyle {
    override val contentScale: Float = 1f
    override val showMagnifiedRow: Boolean = false

    override fun DrawScope.drawOptics(
        rect: Rect,
        spec: DockLayoutSpec,
        dark: Boolean,
        primary: Color,
        alpha: Float,
    ) {
        drawPath(
            path = lensCapsulePath(rect, spec.lensCornerPercent),
            color = (if (dark) Color.White else primary).copy(alpha = FROST_TINT * alpha),
        )
    }

    private const val FROST_TINT = 0.06f
}

/** 无透镜（降级档 / 用户关闭透镜）。 */
object NoneDockLensStyle : DockLensStyle {
    override val contentScale: Float = 1f
    override val showMagnifiedRow: Boolean = false
    override fun DrawScope.drawOptics(
        rect: Rect, spec: DockLayoutSpec, dark: Boolean, primary: Color, alpha: Float,
    ) = Unit
}

/** 由材质档位决定注入哪一个透镜策略；新增档位只改此函数。 */
fun dockLensStyleOf(liquidGlass: Boolean, blurAvailable: Boolean): DockLensStyle =
    when {
        liquidGlass && blurAvailable -> ClearDockLensStyle
        else -> NoneDockLensStyle
    }
