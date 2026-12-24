/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.ui.common.FormTypeChoice
import io.vaultix.vaultix.ui.glass.LiquidGlassSheet
import io.vaultix.vaultix.ui.glass.LiquidGlassSource
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixCorner
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 「+」动作面板的**同窗玻璃版**（2026-12-21，液态玻璃延伸 · 方案 A）。
 *
 * ## 为什么不是 ModalBottomSheet
 *
 * `ModalBottomSheet` 跑在独立窗口（`ModalBottomSheetDialog`），拿不到主窗口录制的玻璃源
 * （`LiquidGlassSource`）⇒ 没法做真模糊。这里改成**主窗口内的叠加层**：
 * 宿主（`MainShellScreen`）把它放在根 Box 里（在 `AdaptiveMainScaffold` 之后、录源子树之外），
 * 面板表面走 [LiquidGlassSheet]（专属中转层 + 24dp 真模糊 + `drawGlass` 装饰）。
 *
 * ## 交互与原面板一致
 *
 * - 点遮罩 / 返回键 → 关闭；点卡片 → 先关面板再执行动作（与 `AddActionSheet.pick` 同序）；
 * - 按住面板**下拉**：跟手滑动，松手时 —— 超过 [GLASS_SHEET_DISMISS_DRAG] 或甩动速度
 *   超过 [GLASS_SHEET_DISMISS_VELOCITY] 就关闭；否则用**弹簧**回到原位（`Animatable` +
 *   `draggable`，不是瞬间跳回）；
 *   关闭时**不重置**拖动位移：退出动画从手指松开的位置继续向下滑走（旧版先归零再滑走，
 *   看起来像"卡一下再弹回"）；
 * - 进 / 出场：遮罩淡入淡出 + 面板自底部滑入滑出（[AnimatedVisibility]，由宿主持久组合）。
 *
 * ⚠️ 只有设置里打开「液态玻璃底栏」时才走本组件；关闭时仍用原 [AddActionSheet]（原样）。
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
    // 拖动位移：Animatable 而不是普通 state —— 松手时才能用弹簧**平滑**回弹（2026-12-21 用户反馈
    // 「往下滑它不是一下就弹回，有点卡顿」：旧版松手直接 dragY=0f 瞬跳，且关闭时先归零再滑走）。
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
                        // ⚠️ 不重置 dragY：退出动画从当前位置继续下滑（重置会「先跳回顶再滑走」）。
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
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            // 拖拽把手：一条半透明白的短横条（与 ModalBottomSheet 的 handle 同位）。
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
