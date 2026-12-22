/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 顶栏 / 页面内小图标按钮的**液态玻璃档**（2026-12-22，用户："搜索按钮和旁白的小按钮
 * 都要做出液态玻璃效果"）。
 *
 * ## 为什么 `source = null`
 *
 * 顶栏按钮位于宿主录制的源子树**之内**（见 `MainShellScreen` 的 `liquidGlassSource`）。
 * 若按钮自己采样 `glassSource`，等于让源采样它自己 —— 要么递归、要么读到上一帧而错位。
 * 底栏的 `AddButton` 玻璃珠也走 `source = null`（见 `VaultixBottomDock`）：
 * 这类小按钮面积小、背后就是纯色顶栏，装饰性玻璃（半透明填充 + 上沿高光 + 镜面 rim +
 * 阴影，`drawGlass` 七层）足以读出"玻璃"，不需要真模糊下方内容。
 *
 * ## 档位自决
 *
 * 直接读 [LocalLiquidGlassEnabled]，调用方无需传 `glass` 参数 —— 四个目标界面
 * （密码 / 验证码 / 卡包 / 通行密钥）都在 `MainShellScreen` 的 Provider 作用域内。
 * 关闭时回退普通 [IconButton]，观感与历史一致。
 *
 * ## 尺寸不变量
 *
 * 外部固定 [BUTTON_SIZE] = 48dp（顶栏动作区按 3×48dp 预留宽度，见 `ExpressiveTopBar`），
 * 玻璃只画在内部、**不参与测量** —— 开关切换不会让顶栏按钮组宽度跳变。
 *
 * ## 2026-12-22 第六轮：玻璃盘 = 36dp，触控盒仍 48dp
 *
 * 用户：「顶部 3 个按钮的液态玻璃感觉显得有点大了，一般的按钮边框没有这么大」。
 * 对照 Apple HIG（26+ Liquid Glass）与 Bitwarden 真机：按钮本体 36~40pt、最小触控 44pt、
 * 圆角 = 直径/2、一圈极细的内受光（rim）—— 玻璃面**永远小于**触控盒，四周留透明空气。
 * 之前玻璃铺满 48dp，看起来三颗大石墩挤在顶栏里。现在 [GLASS_BUTTON_DISC] 做视觉盘面、
 * [GLASS_BUTTON_HIT] 做点按区（`buttonSize` 默认 48dp 只是**透明外框**）。
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** 触控盒尺寸：顶栏 48dp；FAB 传 56dp（见各页 floatingActionButton）。 */
    buttonSize: Dp = BUTTON_SIZE,
    iconSize: Dp = ICON_SIZE,
) {
    val glass = LocalLiquidGlassEnabled.current
    val content: @Composable () -> Unit = {
        Icon(
            imageVector = icon,
            contentDescription = null,
            // 玻璃档用专属墨色，非玻璃档继承 IconButton 的 LocalContentColor。
            tint = if (glass && enabled) glassButtonInk() else Color.Unspecified,
            modifier = Modifier.size(iconSize),
        )
    }
    GlassButtonShell(
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        glass = glass,
        buttonSize = buttonSize,
        content = content,
    )
}

/**
 * 带自定义内容的版本（如 ⋮ 按钮的同步角标 [BadgedBox]）。玻璃档时内容画在玻璃珠上，
 * 非玻璃档仍是普通 [IconButton]。调用方在 [content] 里自己处理 `tint`（玻璃档可用
 * [glassButtonInk] 取图标色；非玻璃档留 `Color.Unspecified` 继承主题前景）。
 */
@Composable
fun GlassIconButton(
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    buttonSize: Dp = BUTTON_SIZE,
    content: @Composable () -> Unit,
) {
    GlassButtonShell(
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        glass = LocalLiquidGlassEnabled.current,
        buttonSize = buttonSize,
        content = content,
    )
}

/** 两档共用的触控盒 + 玻璃装饰；尺寸固定、不随档位变化。 */
@Composable
private fun GlassButtonShell(
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    glass: Boolean,
    buttonSize: Dp,
    content: @Composable () -> Unit,
) {
    if (!glass) {
        IconButton(onClick = onClick, enabled = enabled, modifier = modifier, content = content)
        return
    }
    // 触控盒 = buttonSize（48dp / 56dp 透明外框）：点按区与无障碍尺寸不变，只画一块玻璃盘。
    // ⚠️ 不要 Modifier.clickable 放在盘面内部：那样 48dp 外框的四周会点不到。
    Box(
        modifier = modifier
            .size(buttonSize)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                enabled = enabled,
                onClick = onClick,
            )
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        GlassButtonDisc(
            discSize = if (buttonSize >= FAB_SIZE) buttonSize else GLASS_BUTTON_DISC,
            content = content,
        )
    }
}

/**
 * 玻璃盘本体（视觉层）：淡玻璃填充 + 0.8dp 细轮廓线，四周是透明空气。
 *
 * ⚠️ ⚠️ **不要** `Modifier.border(CircleShape)`：Compose 的 border 走了 `Modifier.drawBehind`
 *    的普通描边（无抗锯齿的圆角路径在真机上呈**八边形**——用户 14:21 / 17:07 两次截图
 *    「顶部的 3 个按钮不对」「一看就是八边形」）。轮廓改用 `drawBehind` 里 `drawCircle`
 *    （Skia 抗锯齿圆，保证平滑）。
 * ⚠️ 也不要 `Modifier.shadow`：Android elevation 阴影对圆形 Outline 同样多边形近似（八边形）。
 * ⇒ 2026-12-22 第六轮统一收进这里：玻璃盘**直接 drawBehind**（淡填充 + 描边 + rim），
 *    不再经过 `LiquidGlassLayer`（它即使 `source = null` 也会按 DockMaterial.Liquid 画库的
 *    sheen/内阴影/rim 四层，小圆盘里全叠满反而显脏、也让「透」被吃掉）。
 */
@Composable
private fun GlassButtonDisc(
    discSize: Dp,
    content: @Composable () -> Unit,
) {
    val fill = glassButtonFill()
    val edge = glassButtonEdge()
    val rim = glassButtonRim()
    Box(
        modifier = Modifier
            .size(discSize)
            .drawBehind {
                // 1) 淡填充（浅 0.24 / 深 0.26）：几乎透出底色，只留一层薄雾。
                drawCircle(color = fill)
                // 2) 0.8dp 细轮廓线：抗锯齿圆，比 border 的平滑度可靠。
                val strokePx = GLASS_BUTTON_EDGE_WIDTH.toPx()
                drawCircle(
                    color = edge,
                    radius = (size.minDimension - strokePx) / 2f,
                    style = Stroke(width = strokePx),
                )
                // 3) 上沿高光（rim）：极细一道白弧压在内圈顶部，让圆读作"玻璃"而非"半透明圆"。
                val rimInset = strokePx * GLASS_BUTTON_RIM_INSET_MULT
                val rimSize = Size(
                    width = size.width - strokePx * GLASS_BUTTON_RIM_SIZE_MULT,
                    height = size.height - strokePx * GLASS_BUTTON_RIM_SIZE_MULT,
                )
                drawArc(
                    color = rim,
                    startAngle = GLASS_BUTTON_RIM_START,
                    sweepAngle = GLASS_BUTTON_RIM_SWEEP,
                    useCenter = false,
                    topLeft = Offset(rimInset, rimInset),
                    size = rimSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * 页面悬浮操作按钮（FAB）的玻璃档（2026-12-22）。玻璃开启时是 56dp 玻璃珠 +
 * 墨色图标；关闭时回退标准 [FloatingActionButton]（主色面，层级不丢）。
 */
@Composable
fun GlassFab(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!LocalLiquidGlassEnabled.current) {
        FloatingActionButton(onClick = onClick, modifier = modifier) {
            Icon(imageVector = icon, contentDescription = contentDescription)
        }
        return
    }
    GlassIconButton(
        icon = icon,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        buttonSize = FAB_SIZE,
        iconSize = FAB_ICON_SIZE,
    )
}

/**
 * 玻璃珠上的图标前景色（中性深灰 / 浅灰，参考手机相册的液态玻璃圆钮；不吃动态取色）。
 *
 * ⚠️ 第六轮：图标减一档 —— 顶栏 22dp / FAB 24dp（盘面 36 / 48dp，图标/盘 ≈ 0.61，
 * 与 Apple HIG 的一枚 SF Symbol 配 36pt 胶囊同比例）；之前 24dp 在 36dp 盘上偏挤。
 */
@Composable
fun glassButtonInk(): Color =
    if (isDarkSurface(MaterialTheme.colorScheme.surface)) GlassButtonInkDark else GlassButtonInkLight

/**
 * 玻璃珠的填充 / 高光 / 描边颜色（2026-12-22 第五轮：更细更透；第六轮只保留**颜色**
 * —— 几何全部由 [GlassButtonDisc] 的 `drawBehind` 画，避免 border / shadow 的多边形失真）。
 *
 * 对照 Apple HIG（26+ Liquid Glass）、liquidglassdesign 拆解与 Bitwarden：
 * 「填充 ① 半透明透底 → ② 边缘光（rim）→ ③ 镜面高光 → ④ 阴影」四层；按钮小面积，
 * 填充 0.24/0.26 已经够透，省略阴影（小圆 edge elevation 必然八边形）。
 */
@Composable
private fun glassButtonFill(): Color {
    val dark = isDarkSurface(MaterialTheme.colorScheme.surface)
    val scheme = MaterialTheme.colorScheme
    val base = liquidGlassStyle(
        darkTheme = dark,
        surface = scheme.surfaceContainerHigh,
        onSurface = scheme.onSurface,
        blurAvailable = true,
        material = DockMaterial.Liquid,
    )
    return base.fill.copy(alpha = if (dark) GLASS_BUTTON_FILL_DARK else GLASS_BUTTON_FILL_LIGHT)
}

/** 玻璃珠的细轮廓线：浅色 `onSurface` 10% / 深色白 16%（0.8dp，[GlassButtonDisc] 用 drawCircle 抗锯齿画圆）。 */
@Composable
private fun glassButtonEdge(): Color {
    val dark = isDarkSurface(MaterialTheme.colorScheme.surface)
    return if (dark) {
        Color.White.copy(alpha = GLASS_BUTTON_EDGE_DARK)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = GLASS_BUTTON_EDGE_LIGHT)
    }
}

/** 玻璃珠上沿 rim 高光（白 / 深色也白）：60% 浅色 / 48% 深色，压在盘面内圈顶部的细白弧。 */
@Composable
private fun glassButtonRim(): Color {
    val dark = isDarkSurface(MaterialTheme.colorScheme.surface)
    return Color.White.copy(alpha = if (dark) GLASS_BUTTON_RIM_DARK else GLASS_BUTTON_RIM_LIGHT)
}

/** 顶栏动作按钮的触控目标（与 ExpressiveTopBar 的 3×48dp 预留一致）。 */
private val BUTTON_SIZE = 48.dp
private val ICON_SIZE = 22.dp

/**
 * 顶栏按钮**视觉玻璃盘的直径**（2026-12-22 第六轮）。
 *
 * 触控盒仍 [BUTTON_SIZE]=48dp（无障碍最小 44dp 达标 + 顶栏 3×48dp 预留宽度不变），
 * 玻璃只画 36dp 一盘、四周透明留白：用户「顶部 3 个按钮的液态玻璃显得有点大，
 * 一般的按钮边框没有这么大」——Bitwarden / iOS 26 顶栏的可视玻璃钮就是 36~40pt，
 * 留出外圈空气才显得"轻"。FAB 例外（见 [GlassButtonShell]：`buttonSize >= FAB_SIZE` 时盘 = 56dp）。
 */
private val GLASS_BUTTON_DISC = 36.dp
private val FAB_SIZE = 56.dp
private val FAB_ICON_SIZE = 24.dp
private const val GLASS_BUTTON_FILL_LIGHT = 0.24f
private const val GLASS_BUTTON_FILL_DARK = 0.26f
private const val GLASS_BUTTON_RIM_LIGHT = 0.60f
private const val GLASS_BUTTON_RIM_DARK = 0.48f
private val GLASS_BUTTON_EDGE_WIDTH = 0.8.dp
private const val GLASS_BUTTON_EDGE_LIGHT = 0.10f
private const val GLASS_BUTTON_EDGE_DARK = 0.16f

/** rim 高光弧的角度：210° 起扫 120°（覆盖左上 → 正上 → 右上，下半圈不画）。 */
private const val GLASS_BUTTON_RIM_START = 210f
private const val GLASS_BUTTON_RIM_SWEEP = 120f

/** rim 弧的几何：内缩 1.5×线宽、直径收 3×线宽（都是 strokePx 的倍数，不是魔法数字）。 */
private const val GLASS_BUTTON_RIM_INSET_MULT = 1.5f
private const val GLASS_BUTTON_RIM_SIZE_MULT = 3f
