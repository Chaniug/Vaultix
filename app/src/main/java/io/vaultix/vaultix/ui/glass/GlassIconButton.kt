/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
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
 * 玻璃只画在内部，**不参与测量** —— 开关切换不会让顶栏按钮组宽度跳变。
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** 触控盒尺寸：顶栏 48dp；FAB 传 56dp（见各页 floatingActionButton）。 */
    buttonSize: androidx.compose.ui.unit.Dp = BUTTON_SIZE,
    iconSize: androidx.compose.ui.unit.Dp = ICON_SIZE,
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
    buttonSize: androidx.compose.ui.unit.Dp = BUTTON_SIZE,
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
    buttonSize: androidx.compose.ui.unit.Dp,
    content: @Composable () -> Unit,
) {
    if (!glass) {
        IconButton(onClick = onClick, enabled = enabled, modifier = modifier, content = content)
        return
    }
    Box(
        modifier = modifier
            .size(buttonSize)
            // 2026-12-22 第四轮（用户：「和界面格格不入、应该更细更透」）：参考 Bitwarden 顶栏按钮 ——
            // 极淡的投影 + 一圈 0.8dp 的细轮廓线（填充已压到 0.24/0.26，见 glassButtonStyle）。
            .shadow(elevation = glassButtonShadow(), shape = CircleShape)
            .border(width = GLASS_BUTTON_EDGE_WIDTH, color = glassButtonEdge(), shape = CircleShape)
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
        LiquidGlassLayer(
            shape = CircleShape,
            enabled = true,
            source = null,
            style = glassButtonStyle(),
            material = DockMaterial.Liquid,
            modifier = Modifier.fillMaxSize(),
        ) {
            // 内容必须撑满整个触控盒：LiquidGlassLayer 层 B 按内容量高，
            // 只放一个小图标会让 shape 变成扁椭圆（与 AddButton 同一约束）。
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
        }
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

/** 玻璃珠上的图标前景色（中性深灰 / 浅灰，参考手机相册的液态玻璃圆钮；不吃动态取色）。 */
@Composable
fun glassButtonInk(): Color =
    if (isDarkSurface(MaterialTheme.colorScheme.surface)) GlassButtonInkDark else GlassButtonInkLight

/**
 * 玻璃珠的填充 / 高光 / 阴影配方（2026-12-22 第四轮：用户「更细、更透」）。
 *
 * 参考 Bitwarden 顶栏按钮：几乎透出底色的淡玻璃 + 极细轮廓线（见 [GlassButtonShell] 的
 * border）+ 很淡的投影。第三轮的 0.58 填充 + 满档 sheen / 内阴影叠在白底上是一颗**实心
 * 灰珠**，比顶栏重得多、显得突兀 —— 这里把填充降到 0.24/0.26，高光 / 暗部各收一半，
 * 阴影收到 2dp / 1dp；玻璃的"存在"改由那圈细线立住。
 */
@Composable
private fun glassButtonStyle(): LiquidGlassStyle {
    val dark = isDarkSurface(MaterialTheme.colorScheme.surface)
    val scheme = MaterialTheme.colorScheme
    val base = liquidGlassStyle(
        darkTheme = dark,
        surface = scheme.surfaceContainerHigh,
        onSurface = scheme.onSurface,
        blurAvailable = true,
        material = DockMaterial.Liquid,
    )
    return base.copy(
        fill = base.fill.copy(alpha = if (dark) GLASS_BUTTON_FILL_DARK else GLASS_BUTTON_FILL_LIGHT),
        sheenScale = base.sheenScale * if (dark) GLASS_BUTTON_SHEEN_DARK else GLASS_BUTTON_SHEEN_LIGHT,
        shadeScale = base.shadeScale * if (dark) GLASS_BUTTON_SHADE_DARK else GLASS_BUTTON_SHADE_LIGHT,
        shadowElevation = glassButtonShadow(),
    )
}

/** 玻璃珠的细轮廓线：浅色 `onSurface` 10% / 深色白 16%，0.8dp（参考图那条很细的边）。 */
@Composable
private fun glassButtonEdge(): Color {
    val dark = isDarkSurface(MaterialTheme.colorScheme.surface)
    return if (dark) {
        Color.White.copy(alpha = GLASS_BUTTON_EDGE_DARK)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = GLASS_BUTTON_EDGE_LIGHT)
    }
}

/** 玻璃珠的投影：浅色 2dp / 深色 1dp（参考图的极淡投影，只托起一点，不压顶栏）。 */
@Composable
private fun glassButtonShadow(): Dp =
    if (isDarkSurface(MaterialTheme.colorScheme.surface)) {
        GLASS_BUTTON_SHADOW_DARK
    } else {
        GLASS_BUTTON_SHADOW_LIGHT
    }

/** 顶栏动作按钮的触控目标（与 ExpressiveTopBar 的 3×48dp 预留一致）。 */
private val BUTTON_SIZE = 48.dp
private val ICON_SIZE = 24.dp
private val FAB_SIZE = 56.dp
private val FAB_ICON_SIZE = 26.dp
private const val GLASS_BUTTON_FILL_LIGHT = 0.24f
private const val GLASS_BUTTON_FILL_DARK = 0.26f
private const val GLASS_BUTTON_SHEEN_LIGHT = 0.45f
private const val GLASS_BUTTON_SHEEN_DARK = 0.70f
private const val GLASS_BUTTON_SHADE_LIGHT = 0.50f
private const val GLASS_BUTTON_SHADE_DARK = 0.60f
private val GLASS_BUTTON_SHADOW_LIGHT = 2.dp
private val GLASS_BUTTON_SHADOW_DARK = 1.dp
private val GLASS_BUTTON_EDGE_WIDTH = 0.8.dp
private const val GLASS_BUTTON_EDGE_LIGHT = 0.10f
private const val GLASS_BUTTON_EDGE_DARK = 0.16f
