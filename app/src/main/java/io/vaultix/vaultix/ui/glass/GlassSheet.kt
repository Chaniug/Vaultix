/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass

/** 大面板（底部面板 / 菜单）的背景模糊半径：比底栏液态档的 5dp 更厚，读作「一整块玻璃」。 */
private val SHEET_BLUR_RADIUS = 24.dp

/**
 * 当前主题是否深色底（玻璃组件的深浅档判定统一出口）。
 *
 * 放在 `ui/glass` 里做别名：`AddActionSheetStyleTest` 的规则 2 禁止 `AddActionSheet.kt`
 * 源码里直接出现旧判别式的名字（那是 #283 旧配色分档的残留），shell 层统一调这里。
 */
@Composable
fun rememberGlassDarkTone(): Boolean = isDarkSurface(MaterialTheme.colorScheme.surface)

/**
 * 大面板用的液态玻璃表面（2026-12-21「液态玻璃延伸」第一批）。
 *
 * ## 与 [LiquidGlassLayer] 的关系
 *
 * 同一套视觉：背景真模糊（录源 → 模糊 → 回画）+ [drawGlass] 的玻璃装饰（填充 / 上沿高光 /
 * 内阴影 / 镜面 rim，液态玻璃七层里不依赖按压的那些）。区别只在两处：
 *
 * 1. **自备模糊中转层**（`rememberGraphicsLayer()`）。不能借 `source.effectLayer`：
 *    那块是底栏专用，两个消费者先后改它的记录 / renderEffect，后写者会把先画的一起覆盖
 *    （见 [LiquidGlassSource] 文件头）。
 * 2. **不走 AGSL 折射**：`glassRenderEffect` 的圆角参数写死 `size.height / 2`（药丸），
 *    而面板只有顶部两个角是圆角 ⇒ 直接用会把整个面板算成椭圆透镜。面板只要
 *    「真模糊 + 玻璃装饰」，边缘折射留给底栏那种药丸小件。
 *
 * ## ⚠️ 位置约束（与底栏相同）
 *
 * [source] 必须来自同一窗口、且本浮层**不在源子树内**（由宿主作为根 Box 的叠加层摆放，
 * 晚于内容绘制）。`source == null` 或系统不支持模糊时退化为「只有玻璃装饰」的实色面板。
 */
@Composable
fun LiquidGlassSheet(
    source: LiquidGlassSource?,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val darkTheme = isDarkSurface(scheme.surface)
    val blurAvailable = shouldApplyBlur(requested = true)
    // 2026-12-25：纯黑（OLED 省电）下 `surface == Color.Black` ⇒ 若照旧拿它做填充底色，
    // 面板 / 菜单就变成「80% 不透明的纯黑玻璃」：整块和页面底一个颜色、边缘也全黑，
    // 看着只剩一圈有反光的黑块（用户开着「纯黑背景」+「液态玻璃」时就是这个画面）。
    // 顶栏早已走 [topBarBackdropColor] 把纯黑换近黑；面板同理换一档**容器色**
    // （surfaceContainerHigh：浅 #EBEAE9 / 深 #282827 / 纯黑 #1C1C1C），
    // 既保住「纯黑页面底 + 略亮的面板」层级，也不改变浅 / 普通深色的既有观感。
    val fillBase = if (scheme.surface == Color.Black) scheme.surfaceContainerHigh else scheme.surface
    val style = liquidGlassStyle(
        darkTheme = darkTheme,
        surface = fillBase,
        onSurface = scheme.onSurface,
        blurAvailable = blurAvailable,
        // 面板承载银行卡 / 凭据等敏感内容，浅色 0.34 的 Liquid 档会让卡号透出（观感与隐私问题）；
        // 改用 Frosted 档（0.74 / 0.80），保留模糊色块但读不出底下的具体数字。
        material = DockMaterial.Frosted,
    )
    val radiusPx = with(density) { SHEET_BLUR_RADIUS.toPx() }
    // 2026-12-24：面版改走 Haze Glass（与顶栏 / 底栏共用主壳唯一源）。
    // 旧自研 `source` 在四 Tab 页移除录源后已没有内容 ⇒ 只剩半透明填充、背景文字全透出来。
    val hazeState = LocalVaultixHazeState.current
    if (blurAvailable && hazeState != null) {
        // 2026-12-24 晚：不再叠 drawGlassOverlay —— Haze Glass 已自带 specular rim /
        // edgeShadow / 环境光，再叠一层自绘 rim 就是双高光边（用户在底栏看到「两层圈」的同源）。
        // 深色只给很淡的 rim，浅色给稍亮一点的 rim，避免白边发灰。
        val hazeStyle = remember(style, shape, darkTheme) {
            GlassStyle.regular.then {
                optics {
                    copy(
                        blurRadius = OpticalSizeValue.Fixed(SHEET_BLUR_RADIUS),
                        refractionStrength = 0.35f,
                        refractionDisplacement = 24.dp,
                        refractionDetailIntensity = 0f,
                    )
                }
                backgroundColor(style.fill)
                shape(shape)
                chromaticAberrationStrength(0f)
                specularIntensity(if (darkTheme) 0.38f else 0.5f)
                edgeShadow(Color.Black.copy(alpha = if (darkTheme) 0.20f else 0.12f))
                ambientResponse(if (darkTheme) 0.10f else 0.18f)
                // 2026-12-25：Haze 内置预设按系统 uiMode 选明暗响应（不认 App 主题）——
                // 手动切深色而系统浅色时 whitePoint 0.55 会把整块面板提成亮灰白（白字看不清）。钉死。
                pinGlassToneToAppTheme(dark = darkTheme, material = DockMaterial.Frosted)
            }
        }
        Box(
            modifier = modifier
                .clip(shape)
                .hazeGlass(
                    input = HazeInput.Sources(hazeState),
                    style = hazeStyle,
                    performanceMode = HazePerformanceMode.Balanced,
                ),
        ) {
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                content()
            }
        }
        return
    }
    // 层 A 的专属中转层（见上面 KDoc 第 1 条）。
    val scratch = rememberGraphicsLayer()
    // 浮层相对源的偏移（根坐标系），必须是 state：坐标每帧都可能变。
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(modifier = modifier) {
        if (blurAvailable && source != null) {
            // ★ 层 A：只画「源被模糊之后的样子」——不画任何填充（同一 renderEffect 会把它糊掉）。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(shape)
                    .onGloballyPositioned { coords ->
                        val next = backdropOffset(
                            sourceBounds = source.bounds,
                            layerBounds = coords.boundsInRoot(),
                        )
                        if (next != offset) offset = next
                    }
                    .drawWithContent {
                        val srcSize = source.size
                        if (srcSize.width > 0 && srcSize.height > 0) {
                            drawIntoCanvas { canvas ->
                                canvas.save()
                                canvas.translate(offset.x, offset.y)
                                scratch.record(size = srcSize) { drawLayer(source.contentLayer) }
                                scratch.renderEffect = frostedRenderEffect(blurRadiusPx = radiusPx)
                                scratch.alpha = 1f
                                drawLayer(scratch)
                                canvas.restore()
                            }
                        }
                        drawContent()
                    },
            )
        }
        // ★ 层 B：玻璃装饰 + 内容。装饰画在 drawBehind，永远是清晰的；
        //   这一层是唯一参与父 Box 测量的子节点（同 [LiquidGlassLayer] 的尺寸契约）。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .drawBehind {
                    drawGlass(
                        style = style,
                        density = density,
                        shape = shape,
                        press = GlassPress(),
                        blurAvailable = blurAvailable,
                        material = DockMaterial.Frosted,
                    )
                },
        ) {
            // ⚠️ 浮层在根 Box（Surface 之外）渲染，LocalContentColor 默认是 Color.Black ——
            //    2026-12-21 真机反馈「深色模式下 Bitwarden 文字看不清」：继承色成了黑字。
            //    ⇒ 明确提供 onSurface，未自带颜色的文字（如库名 titleMedium）也有正确前景。
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                content()
            }
        }
    }
}
