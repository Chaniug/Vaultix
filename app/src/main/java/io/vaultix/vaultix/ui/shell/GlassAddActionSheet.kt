/*
 * Vaultix — app:ui:glass（位于 ui:shell）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.ui.common.FormTypeChoice
import io.vaultix.vaultix.ui.glass.HonorGlassBottomSheetPopup
import io.vaultix.vaultix.ui.glass.LiquidGlassSheet
import io.vaultix.vaultix.ui.glass.LiquidGlassSource
import io.vaultix.vaultix.ui.glass.LocalHonorGlassEnabled
import io.vaultix.vaultix.ui.glass.isHonorGlassRuntimeSupported
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixCorner
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 「+」彩色琉璃动作面板（2026-12-30 拍板：液态 / 磨砂 / 荣耀三档底栏共用同一组彩色琉璃卡片亮点）。
 *
 * - 非荣耀档（App 液态 / 磨砂）：走同窗 [LiquidGlassSheet]（真模糊 + 玻璃卡片）+ 下拉跟手关闭；
 * - 荣耀原生琉璃档：走独立透明弹窗 [HonorGlassBottomSheetPopup]（跨窗模糊 + 系统窗口摆位 + 文字前景色完整），
 *   卡片本体（[AddActionSheetBody] `glassCards = true`）两路完全同源。
 */
@Composable
fun GlassAddActionSheet(
    visible: Boolean,
    currentTab: VaultixNavItem,
    source: LiquidGlassSource?,
    onDefaultAction: () -> Unit,
    onPickType: (FormTypeChoice) -> Unit,
    onGeneratePassword: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val honorGlass = LocalHonorGlassEnabled.current && isHonorGlassRuntimeSupported(context)
    if (honorGlass) {
        // 显式兜底 BackHandler：与 Popup dismissOnBackPress 幂等，避免弹窗关闭后同一次/下一次返回穿透退掉主界面。
        BackHandler(enabled = visible, onBack = onDismiss)
        if (visible) {
            // 主窗口轻遮罩压暗背景；点遮罩、点面板外、返回键三条路径都幂等地关闭同一状态。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = GLASS_SHEET_SCRIM_ALPHA))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            HonorGlassBottomSheetPopup(onDismissRequest = onDismiss) {
                AddSheetPanelBody(
                    currentTab = currentTab,
                    onDefaultAction = onDefaultAction,
                    onPickType = onPickType,
                    onGeneratePassword = onGeneratePassword,
                    onDismiss = onDismiss,
                    modifier = Modifier.navigationBarsPadding(),
                )
            }
        }
        return
    }

    BackHandler(enabled = visible, onBack = onDismiss)
    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = GLASS_SHEET_SCRIM_ALPHA))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        ) {
            GlassAddActionSheetPanel(
                currentTab = currentTab,
                source = source,
                onDefaultAction = onDefaultAction,
                onPickType = onPickType,
                onGeneratePassword = onGeneratePassword,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun AddSheetPanelBody(
    currentTab: VaultixNavItem,
    onDefaultAction: () -> Unit,
    onPickType: (FormTypeChoice) -> Unit,
    onGeneratePassword: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        // 拖拽把手 / 视觉锚点：一条半透短横条（与 BottomSheet 的 handle 同位）。
        Box(
            modifier = Modifier
                .padding(top = GLASS_SHEET_HANDLE_TOP, bottom = GLASS_SHEET_HANDLE_BOTTOM)
                .size(width = GLASS_SHEET_HANDLE_WIDTH, height = GLASS_SHEET_HANDLE_HEIGHT)
                .clip(VaultixCorner.Pill)
                .background(
                    MaterialTheme.colorScheme.onSurface.copy(alpha = GLASS_SHEET_HANDLE_ALPHA),
                )
                .align(Alignment.CenterHorizontally),
        )
        AddActionSheetBody(
            currentTab = currentTab,
            glassCards = true,
            onDefaultAction = {
                onDismiss()
                onDefaultAction()
            },
            onPickType = { type ->
                onDismiss()
                onPickType(type)
            },
            onGeneratePassword = {
                onDismiss()
                onGeneratePassword()
            },
            modifier = Modifier.padding(bottom = Spacing.xl),
        )
    }
}

@Composable
private fun GlassAddActionSheetPanel(
    currentTab: VaultixNavItem,
    source: LiquidGlassSource?,
    onDefaultAction: () -> Unit,
    onPickType: (FormTypeChoice) -> Unit,
    onGeneratePassword: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(topStart = GLASS_SHEET_CORNER, topEnd = GLASS_SHEET_CORNER)
    val density = LocalDensity.current
    val dismissPx = with(density) { GLASS_SHEET_DISMISS_DRAG.toPx() }
    val scope = rememberCoroutineScope()
    // 拖动位移：Animatable —— 松手弹簧回弹；关闭时不重置 dragY（见原文件头退出动画纪律）。
    val dragY = remember { Animatable(0f) }
    val dragState = rememberDraggableState { delta ->
        scope.launch {
            dragY.snapTo((dragY.value + delta).coerceAtLeast(0f))
        }
    }

    LiquidGlassSheet(
        source = source,
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .offset { IntOffset(0, dragY.value.roundToInt()) }
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStopped = { velocity ->
                    val shouldDismiss = dragY.value > dismissPx ||
                        velocity > with(density) { GLASS_SHEET_DISMISS_VELOCITY.toPx() }
                    if (shouldDismiss) {
                        onDismiss()
                    } else {
                        dragY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        )
                    }
                },
            ),
    ) {
        AddSheetPanelBody(
            currentTab = currentTab,
            onDefaultAction = onDefaultAction,
            onPickType = onPickType,
            onGeneratePassword = onGeneratePassword,
            onDismiss = onDismiss,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

/** 面板遮罩透明度（与 BottomSheet 遮罩同级）。 */
private const val GLASS_SHEET_SCRIM_ALPHA = 0.46f
private const val GLASS_SHEET_HANDLE_ALPHA = 0.38f
private val GLASS_SHEET_CORNER = 28.dp
private val GLASS_SHEET_HANDLE_WIDTH = 32.dp
private val GLASS_SHEET_HANDLE_HEIGHT = 4.dp
private val GLASS_SHEET_HANDLE_TOP = Spacing.sm
private val GLASS_SHEET_HANDLE_BOTTOM = Spacing.xs

/** 下拉关闭阈值：拖过这个距离松手就关闭。 */
private val GLASS_SHEET_DISMISS_DRAG = 96.dp

/** 下拉甩动关闭速度：拖得不够但甩得快也关闭（与手势直觉一致）。 */
private val GLASS_SHEET_DISMISS_VELOCITY = 900.dp
