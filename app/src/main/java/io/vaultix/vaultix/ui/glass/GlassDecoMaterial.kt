/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.ui.theme.LocalWallpaperSeed

/**
 * **装饰性液态玻璃**材质（2026-12-25 抽公共，用户：「玻璃的材质和效果需要和底栏的液态玻璃类似，
 * 避免产生突兀感」）。
 *
 * ## 为什么要抽这一层
 *
 * 项目里现在有三种「玻璃」：
 * 1. **底栏 / 顶栏 /「+」面板**：Haze Glass 真模糊 + 边缘折射（`LiquidGlassLayer` / `LiquidGlassSheet`）；
 * 2. **顶栏 3 个圆钮**：`GlassButtonDisc` 自绘（淡填充 + 顶部柔光 + 0.8dp 描边）；
 * 3. **⋮ 菜单里的分组与 3 颗按钮**：`GlassMenuGroup` / `MenuActionCell` 自绘（半透明白 + 1dp 白边）。
 *
 * ② 与 ③ 是两套**不同**的自绘配方 ⇒ 同一屏里顶栏圆钮和菜单按钮的玻璃「不是一种材质」，看着突兀。
 *
 * ## 一条边界：这里**不做模糊**
 *
 * - 小圆钮 / 菜单内块都是**小面积装饰**：背后是顶栏纯色或已经是模糊过的面板，
 *   **再叠一次模糊没有视觉收益**，只会每个节点多一次离屏模糊（开销反而涨）。
 * - 真模糊只留给「大面积、需要透出滚动内容」的面：底栏胶囊、顶栏背景、`LiquidGlassSheet`。
 *
 * 因此这里复用底栏 Haze 玻璃的**同一套光学参数口径**（[LiquidGlass] 常量）做**静态装饰**：
 * 中性白薄 tint（浅 0.24 / 深 0.11，不再用主题冷灰 `surfaceContainerHigh` —— 那会把小圆盘
 * 染灰）→ 顶部柔光（浅 0.30 / 深 0.10）→ 边缘细线（浅 0.10 / 深 0.09）。
 * 参数口径与底栏同源，深色经「温和降亮」后与纯黑背景不抢眼；浅色维持用户认可的观感。
 *
 * ⚠️ 2026-12-22 的教训仍成立：**不要用 `Modifier.border(CircleShape)` 或 `Modifier.shadow`**
 * （真机上圆角路径会呈八边形）——这里全部 `drawBehind` + `drawCircle` / `drawRoundRect` 抗锯齿绘制。
 */
@Composable
fun Modifier.glassDecoDisc(
    discSize: Dp,
    /** 顶部柔光/亮边的强度缩放（默认 1；小圆盘用 1，扁条可略低）。 */
    sheenScale: Float = 1f,
): Modifier {
    val dark = isDarkSurface(MaterialTheme.colorScheme.surface)
    val highlight = glassHighlightColor(LocalWallpaperSeed.current)
    val tint = Color.White.copy(alpha = if (dark) DECO_FILL_DARK else DECO_FILL_LIGHT)
    val rim = highlight.copy(alpha = (if (dark) DECO_RIM_DARK else DECO_RIM_LIGHT) * sheenScale)
    val edge = highlight.copy(alpha = if (dark) DECO_EDGE_DARK else DECO_EDGE_LIGHT)
    return drawBehind {
        // 1) 中性白薄 tint（同底栏 Haze Glass：不用主题冷灰，否则小盘发灰）
        drawCircle(color = tint)
        // 2) 顶部柔光：white 自上向下淡出（顶光亮、下缘暗 = 底栏的顶光方向 BiasAlignment(0,-0.6)）
        drawCircle(
            brush = Brush.verticalGradient(
                0f to rim,
                1f to Color.Transparent,
                startY = 0f,
                endY = size.height * DECO_SHEEN_EXTENT,
            ),
        )
        // 3) 抗锯齿细 rim（顶亮底淡）
        val strokePx = DECO_EDGE_WIDTH.toPx()
        drawCircle(
            color = edge,
            radius = (size.minDimension - strokePx) / 2f,
            style = Stroke(width = strokePx),
        )
    }
}

/**
 * 任意 [shape] 版（菜单里的分组块 / 药丸按钮）：同一套 tint + 顶部柔光 + 细 rim。
 *
 * 用 `createOutline` 而不是写死圆角：`VaultixCorner.Pill` 是 50% 药丸（Dp 表达不了），
 * `VaultixCorner.Panel` 是 16dp —— 两种都要能画。⚠️ 不要用 `Modifier.border`（见 KDoc）。
 *
 * @param alphaScale 整体透明度缩放（分组块更淡：0.55；按钮 0.85）。
 */
@Composable
fun Modifier.glassDecoPill(
    shape: androidx.compose.ui.graphics.Shape,
    alphaScale: Float = 1f,
): Modifier {
    val dark = isDarkSurface(MaterialTheme.colorScheme.surface)
    val highlight = glassHighlightColor(LocalWallpaperSeed.current)
    val tint = Color.White.copy(alpha = (if (dark) DECO_FILL_DARK else DECO_FILL_LIGHT) * alphaScale)
    val rim = highlight.copy(alpha = (if (dark) DECO_RIM_DARK else DECO_RIM_LIGHT) * alphaScale)
    val edge = highlight.copy(alpha = if (dark) DECO_EDGE_DARK else DECO_EDGE_LIGHT)
    return drawBehind {
        val outline = shape.createOutline(size, layoutDirection, this)
        // 1) 中性白薄 tint
        drawOutline(outline = outline, color = tint)
        // 2) 顶部柔光：white 自上向下淡出
        drawOutline(
            outline = outline,
            brush = Brush.verticalGradient(
                0f to rim,
                1f to Color.Transparent,
                startY = 0f,
                endY = size.height * DECO_SHEEN_EXTENT,
            ),
        )
        // 3) 细 rim（抗锯齿由形状本身给；描边不描大字）
        val strokePx = DECO_EDGE_WIDTH.toPx()
        drawOutline(outline = outline, color = edge, style = Stroke(width = strokePx))
    }
}

/**
 * 装饰玻璃几何 —— **与 `GlassIconButton` 的 `GLASS_BUTTON_*` 逐项同值**（一条测试钉住）：
 * 描边 0.8dp、柔光覆盖 72% 高度、填充浅 0.24 / 深 0.11、rim 浅 0.30 / 深 0.10。
 *
 * 为什么同值：用户 2026-12-25「材质需要和底栏的液态玻璃类似，避免突兀」——
 * 底栏是 Haze Glass 真模糊，这几块是小面积装饰（不模糊），但**光学配方必须同源**。
 */
private val DECO_EDGE_WIDTH = 0.8.dp
private const val DECO_SHEEN_EXTENT = 0.72f
private const val DECO_FILL_LIGHT = 0.24f
// 2026-12-25「温和降亮」：深色纯黑底上 0.26 白填充对比过强（顶栏 3 圆钮偏亮眼），
// 降到 0.11 并同步收 rim / edge；浅色 0.24 用户认可，一字节不动。
private const val DECO_FILL_DARK = 0.11f
private const val DECO_RIM_LIGHT = 0.30f
private const val DECO_RIM_DARK = 0.10f
private const val DECO_EDGE_LIGHT = 0.10f
private const val DECO_EDGE_DARK = 0.09f
