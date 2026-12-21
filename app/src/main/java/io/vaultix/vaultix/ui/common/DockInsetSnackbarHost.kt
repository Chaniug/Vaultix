/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.vaultix.vaultix.ui.theme.Spacing

/** 纯文字提示距底栏上沿的呼吸间隙（方案 A 示意：距底栏 10dp 左右）。 */
private val NoticeDockGap = 8.dp

/** 提示字号（对齐 `notification-text-options-2026-12-21.html` 方案 A 的 13sp）。 */
private val NoticeTextSize = 13.sp
private val NoticeLineHeight = 18.sp

/**
 * 主 Tab 页专用的 SnackbarHost：**纯文字**提示，悬浮在悬浮胶囊底栏上方。
 *
 * ## 2026-12-21 晚改版（用户拍板方案 A「白字 + 暗晕」，见
 * `Docs/progress/notification-text-options-2026-12-21.html`）
 *
 * 用户原话：「不需要通知框的效果，就相当于文字悬浮在底栏上方，不要边框更沉浸」，
 * 并在 A / B / C 三版里选了 **A（白字 + 暗晕）**。与 Material 默认 Snackbar 的区别：
 * - 不再用 `Snackbar` 容器：无底、无圆角、无阴影方块；
 * - 不再用 `inverseSurface` ⇒ 修掉「深色主题下通知变白色」的冲突；
 * - 只在 [Text] 上叠两层暗色 `Shadow` 托底（底层大晕 + 上层贴身细影）：白字压在
 *   浅色白卡上也能读清 —— 这是没有底托时唯一的可读性手段，不是框。
 *
 * ## 位置（为什么必须有 [dockInset]）
 *
 * 悬浮胶囊底栏（`VaultixBottomDock`）在 `AdaptiveMainScaffold` 里是**叠层**画的
 * （`Box { content(); bottomBar() }`），**不在**页面 Scaffold 的 `bottomBar` 里 ⇒
 * Scaffold 不知道它的存在，提示默认落在屏幕最底部、被 ~86dp 的胶囊盖住
 * （2026-12-21 用户反馈：「新建完成的小弹窗被底栏遮住」「删除后通知也被遮住」）。
 * ⇒ 按 [SelectionActionBar] 的同一做法（`dockInset`）把提示抬到 Dock 之上，再留 8dp 间隙。
 *
 * 动效沿用 [SnackbarHost] 自带的 `FadeInFadeOutWithScale`，不另加缩放 / 位移。
 *
 * @param dockInset 主 Tab 页传宿主给页面的 `bottomInset`（来自 `rememberBottomDockInset()`，
 *   含胶囊高度 + 导航条 + 字号增量）；二级页没有底栏，传 0 即直接浮在屏幕底部上方。
 */
@Composable
fun DockInsetSnackbarHost(
    hostState: SnackbarHostState,
    dockInset: Dp,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.padding(bottom = dockInset + NoticeDockGap),
    ) { data ->
        FloatingTextNotice(data.visuals.message)
    }
}

/**
 * 一行无框的悬浮文字：白字 + 两层暗晕（底层 8dp 大晕铺开、上层 2dp 细影贴身）。
 *
 * 两层 [Text] 同文案叠加 = HTML 示意里三层 `text-shadow` 的等价画法（Compose 的
 * `TextStyle.shadow` 只支持单层）。底层副本用 `clearAndSetSemantics {}` 摘掉，
 * 读屏只读一次。
 */
@Composable
private fun FloatingTextNotice(message: String) {
    val density = LocalDensity.current
    val (haloStyle, inkStyle) = remember(density) {
        val base = TextStyle(
            color = Color.White,
            fontSize = NoticeTextSize,
            lineHeight = NoticeLineHeight,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        val halo = base.copy(
            shadow = Shadow(
                color = Color.Black.copy(alpha = 0.50f),
                offset = Offset(0f, with(density) { 2.dp.toPx() }),
                blurRadius = with(density) { 8.dp.toPx() },
            ),
        )
        val ink = base.copy(
            shadow = Shadow(
                color = Color.Black.copy(alpha = 0.85f),
                offset = Offset(0f, with(density) { 1.dp.toPx() }),
                blurRadius = with(density) { 2.dp.toPx() },
            ),
        )
        halo to ink
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xxl),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = message, style = haloStyle, modifier = Modifier.clearAndSetSemantics {})
        Text(text = message, style = inkStyle)
    }
}
