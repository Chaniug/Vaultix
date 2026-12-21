/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 「长按条目 → 进入选择模式 → 底部批量操作条」的交互规格移植自 Bastion
 * （GPL-3.0，Copyright 2025 JoyinJoester）：
 *   - 选择模式由「长按任意条目」激活，激活后条目右侧出现 `Checkbox` 取代菜单按钮；
 *   - 底部浮出一条操作条，承载「已选 N 项 / 全选 / 批量删除 / 退出」；
 *   - **选择模式下条目点击 = 勾选**，不再执行「打开 / 复制」（上游
 *     `TotpCodeCard.cardInteractionModifier` 的同款分支）。
 * 上游把选择态经 `onSelectionModeChange(...)` 上抛给宿主 Activity 统一渲染底栏；
 * 本文件为独立实现：直接在页面 `Scaffold.bottomBar` 内渲染，省掉跨层回调。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.glass.LocalLiquidGlassEnabled
import io.vaultix.vaultix.ui.glass.isDarkSurface
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner

/** 操作条的水平内边距（与列表卡片的 16dp 对齐）。 */
private val BAR_PADDING = Spacing.lg

/**
 * 选中集合的翻转开关：已选就摘掉、没选就加进来。
 *
 * 分组折叠与条目多选都是同一套「点一下翻转」的语义。抽成一行是为了不让页面级
 * composable 里堆两组各占 6 行的三元表达式（detekt `LongMethod ≤150` 门禁）。
 */
fun toggleSelection(set: Set<String>, key: String): Set<String> =
    if (key in set) set - key else set + key

/**
 * 选择模式下的底部批量操作条（密码条目页 / 验证码页 / 通行密钥页共用）。
 *
 * ## ⚠️ 为什么需要 [dockInset]（2026-09-16 修的一个真 bug）
 *
 * 悬浮胶囊底栏（`VaultixBottomDock`）是**叠层**画的 —— `AdaptiveMainScaffold` 刻意
 * 不走 Scaffold 的 `bottomBar`，内容一直铺到屏幕底。所以**页面自己的 `bottomBar`
 * 会落在 Dock 底下**：主 Tab 页（密码条目 / 验证码）里这条操作栏**看不见也点不到**，
 * 而二级页（通行密钥，没有 Dock）却正常 —— 用户反馈的正是这个差异。
 *
 * 本组件原先的注释写着「直接在页面 `Scaffold.bottomBar` 内渲染，省掉跨层回调」——
 * **省掉的那层跨层正是这个 bug 的来源**（上游 Bastion 是上抛给宿主统一渲染的）。
 * 这里用更小的改动达成同样的可用性：由调用方告知"我下面有多少是被 Dock 占掉的"，
 * 操作栏据此抬到 Dock 之上。⚠️ 主 Tab 页传 `BottomDockOccupiedHeight`，二级页传 0。
 *
 * ## 「全选」为什么去掉了（2026-09-16）
 *
 * 用户反馈「按住条目的时候，出现全选的设置，我感觉全选的没必要吧」。
 * 密码管理器里批量全选后能做的事只有「删除」，而全选再删是**最危险**的操作组合
 * （误触一次就是整库清空）；真要全选，逐条点的成本远低于误删的代价。
 * ⇒ 摘掉按钮，`selectedCount` 的展示保留（用户仍需知道选了几条）。
 */
@Composable
fun SelectionActionBar(
    selectedCount: Int,
    /** 底部需要让出的高度（见上）。主 Tab 页传 `BottomDockOccupiedHeight`，二级页传 0。 */
    dockInset: Dp = 0.dp,
    onClear: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // ★ 2026-11-05：此前批量删除是四个列表里**唯一绕过三重闸门**的路径 ——
    //   单条删除要「长按选中 → 左滑 → 确认框」，多选底栏却一点就删掉 N 条并立刻清选中。
    //   确认层放在**共用组件内**而不是四个调用点：一处改动覆盖密码 / 验证码 / 通行密钥 / 卡包，
    //   也不会出现「某个列表忘了接确认」的漂移。
    var showConfirm by rememberSaveable { mutableStateOf(false) }
    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text(stringResource(R.string.batch_delete_title, selectedCount)) },
            text = { Text(stringResource(R.string.batch_delete_message)) },
            confirmButton = {
                DialogTextButton(
                    text = stringResource(R.string.action_delete),
                    contentColor = MaterialTheme.colorScheme.error,
                    onClick = {
                        showConfirm = false
                        onDelete()
                    },
                )
            },
            dismissButton = {
                DialogTextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showConfirm = false },
                )
            },
        )
    }
    // 2026-12-21（液态玻璃延伸 · P0）：开关打开时改成**悬浮玻璃胶囊条**（叠在 Dock 上方）；
    // 关闭时保持原来的通栏实色条，一行不改。
    if (LocalLiquidGlassEnabled.current) {
        SelectionGlassBar(
            selectedCount = selectedCount,
            dockInset = dockInset,
            onClear = onClear,
            onRequestDelete = { showConfirm = true },
            modifier = modifier,
        )
        return
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 让位写在内容 padding 里（而不是外挂 Spacer）：操作栏的底色/浮起要
                // 一路铺到屏幕底，只是**内容**抬上去 —— 否则下方会露出画面，
                // 那正是本项目 #76「让位必须写在 contentPadding 里」记过的坑。
                .padding(
                    start = BAR_PADDING,
                    end = BAR_PADDING,
                    top = Spacing.xs,
                    bottom = Spacing.xs + dockInset,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClear) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.action_clear_selection),
                )
            }
            Text(
                text = stringResource(R.string.selection_count, selectedCount),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = { showConfirm = true },
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = null,
                    modifier = Modifier.padding(end = UiSize.TightGap),
                )
                Text(stringResource(R.string.action_delete_selected))
            }
        }
    }
}

/**
 * 悬浮玻璃版多选操作条（2026-12-21，液态玻璃延伸 · P0）。
 *
 * 与底部 Dock 同款「悬浮胶囊」形态：左右留白 12dp、叠在 Dock 之上（`dockInset` 让位），
 * 底色为半透 surfaceContainerHigh + 顶光 + 1dp 渐隐高光描边（见 [drawGlassBar]）。
 *
 * ⚠️ 这是**静态玻璃外观**、没有真模糊：本组件位于页面 `Scaffold.bottomBar` 里，
 *   在玻璃录源子树**之内**，不能采样同一份录源（一边录一边读同一 layer 行为未定义）。
 *   要真模糊需要把多选状态上抛到壳层，列为下一批。
 */
@Composable
private fun SelectionGlassBar(
    selectedCount: Int,
    dockInset: Dp,
    onClear: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkSurface(scheme.surface)
    val fill = scheme.surfaceContainerHigh.copy(
        alpha = if (dark) GLASS_BAR_FILL_DARK else GLASS_BAR_FILL_LIGHT,
    )
    // 主 Tab 页 dockInset = Dock 的整块占位（含上下留白）；二级页 0 ⇒ 只留底部呼吸。
    val bottomGap = if (dockInset > 0.dp) dockInset + Spacing.xs else Spacing.md
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = Spacing.md, end = Spacing.md, bottom = bottomGap),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(VaultixCorner.Pill)
                .drawBehind { drawGlassBar(fill = fill) }
                .padding(
                    start = Spacing.md,
                    end = Spacing.md,
                    top = Spacing.xs,
                    bottom = Spacing.xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClear) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.action_clear_selection),
                )
            }
            Text(
                text = stringResource(R.string.selection_count, selectedCount),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = onRequestDelete,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = scheme.error,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = null,
                    modifier = Modifier.padding(end = UiSize.TightGap),
                )
                Text(stringResource(R.string.action_delete_selected))
            }
        }
    }
}

/** 悬浮玻璃条的三层光效：半透底 + 顶光竖向渐变 + 1dp 渐隐高光描边（只画颜色，不碰尺寸）。 */
private fun DrawScope.drawGlassBar(fill: Color) {
    drawRect(color = fill)
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = GLASS_BAR_TOP_SHEEN), Color.Transparent),
        ),
    )
    val strokeWidth = GLASS_BAR_STROKE.toPx()
    val inset = strokeWidth / 2f
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = GLASS_BAR_RIM_TOP),
                Color.White.copy(alpha = GLASS_BAR_RIM_BOTTOM),
            ),
        ),
        topLeft = Offset(inset, inset),
        size = Size(size.width - strokeWidth, size.height - strokeWidth),
        cornerRadius = CornerRadius((size.height - strokeWidth) / 2f),
        style = Stroke(width = strokeWidth),
    )
}

private const val GLASS_BAR_FILL_DARK = 0.72f
private const val GLASS_BAR_FILL_LIGHT = 0.82f
private const val GLASS_BAR_TOP_SHEEN = 0.14f
private const val GLASS_BAR_RIM_TOP = 0.45f
private const val GLASS_BAR_RIM_BOTTOM = 0.08f
private val GLASS_BAR_STROKE = 1.dp
