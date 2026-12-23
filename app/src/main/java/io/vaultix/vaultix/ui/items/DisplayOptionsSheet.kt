/*
 * Vaultix — app:ui:items
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 「显示选项底部弹层」的结构移植自 Bastion（GPL-3.0，Copyright 2025 JoyinJoester）的
 * `ui/password/PasswordDisplayOptionsSheet.kt`：
 *   - `ModalBottomSheet`（`skipPartiallyExpanded = true`、容器色 surface）+ 大标题；
 *   - 每个维度一个小标题（`labelLarge` + primary）+ 若干**选中态选项行**
 *     （图标 + 标题 + 说明 + 选中标记），维度之间用 `HorizontalDivider`（outlineVariant 40%）分隔；
 *   - 选项点击后先收起弹层再落盘（避免「选了没反应」的错觉）。
 * 维度按 Vaultix 的数据模型裁剪：**分组方式 / 卡片显示 / 显示图标**。
 * 未搬 Bastion 的 StackCardMode（依赖它的「堆叠卡片组」实现，Vaultix 无对应物）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.items

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.settings.SettingsSwitch
import io.vaultix.vaultix.ui.theme.UiSize
import kotlinx.coroutines.launch
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * 显示选项弹层（密码列表顶栏「显示选项」按钮打开）。
 *
 * @param groupMode 当前分组方式。
 * @param cardDisplayMode 当前卡片信息密度。
 * @param showIcon 是否显示左侧图标。**可空**：`null` = 偏好还没从磁盘读出来，
 *   此时由 [SettingsSwitch] 渲染同尺寸占位（不猜状态，见 `.ai/ISSUES.md` #84）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DisplayOptionsSheet(
    groupMode: ItemsGroupMode,
    cardDisplayMode: ItemsCardDisplayMode,
    showIcon: Boolean?,
    /**
     * 展开快捷筛选面板时是否把列表拉回顶端（`#182` 的行为，2026-10-24 起**默认关闭**）。
     *
     * 同样**可空**：`null` = 偏好还没读出来 ⇒ 交给 [SettingsSwitch] 画占位，不猜状态。
     */
    filterJumpToTop: Boolean? = null,
    siteMatchMode: ItemsSiteMatchMode = ItemsSiteMatchMode.Relaxed,
    onDismiss: () -> Unit,
    onGroupMode: (ItemsGroupMode) -> Unit,
    onCardDisplayMode: (ItemsCardDisplayMode) -> Unit,
    onShowIcon: (Boolean) -> Unit,
    onFilterJumpToTop: (Boolean) -> Unit = {},
    onSiteMatchMode: (ItemsSiteMatchMode) -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // 先收起弹层再落盘：否则选中态会在关闭动画里跳一下（上游同款处理）。
    fun pick(apply: () -> Unit) {
        scope.launch {
            if (sheetState.isVisible) sheetState.hide()
            onDismiss()
            apply()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.xl)
                .navigationBarsPadding(),
        ) {
            Text(
                text = stringResource(R.string.items_display_options),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.lg),
            )

            OptionGroupTitle(stringResource(R.string.items_group_mode))
            ItemsGroupMode.entries.forEach { mode ->
                OptionRow(
                    icon = iconOf(mode),
                    title = stringResource(groupModeLabelRes(mode)),
                    selected = mode == groupMode,
                    onClick = { pick { onGroupMode(mode) } },
                )
            }
            if (groupMode == ItemsGroupMode.Site || groupMode == ItemsGroupMode.Smart) {
                OptionDivider()
                OptionGroupTitle(stringResource(R.string.items_site_match_mode))
                ItemsSiteMatchMode.entries.forEach { mode ->
                    OptionRow(
                        icon = iconOf(mode),
                        title = stringResource(siteMatchModeLabelRes(mode)),
                        selected = mode == siteMatchMode,
                        onClick = { pick { onSiteMatchMode(mode) } },
                    )
                }
            }

            OptionDivider()
            OptionGroupTitle(stringResource(R.string.items_card_display))
            ItemsCardDisplayMode.entries.forEach { mode ->
                OptionRow(
                    icon = iconOf(mode),
                    title = stringResource(cardDisplayLabelRes(mode)),
                    selected = mode == cardDisplayMode,
                    onClick = { pick { onCardDisplayMode(mode) } },
                )
            }

            OptionDivider()
            OptionGroupTitle(stringResource(R.string.items_show_icon))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // ★ 2026-10-30：垂直内边距由 `Spacing.sm` 提到 `Spacing.md`。
                    //   `SettingsSwitch` 的触摸热区是 48dp（Material 下限），原先行内只有
                    //   32dp 高，装不下 ⇒ 热区被行高压回 32dp，"按在开关边上"照样点不中
                    //   （就是用户报的「按钮无法点击」）。`Spacing.md` 下这段内容高
                    //   22dp（图标）→ 恰好 48dp，`Switch` 照旧是 32dp，观感只多 8dp 留白。
                    .padding(horizontal = Spacing.xl, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.items_show_icon_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = Spacing.lg),
                )
                // ⚠️ 与设置页其它开关同款：数据未到达时不猜状态（见 SettingsSwitch KDoc）。
                // showIcon 直接来自 StateFlow<Boolean?>，null = 偏好还没读出来。
                SettingsSwitch(value = showIcon, onCheckedChange = onShowIcon)
            }

            OptionDivider()
            // ⚠️ 2026-10-24：这一组是**列表滚动态**的偏好，不是"看的方式"（分组/密度/图标），
            // 但它是同一个问题的另一半 —— 「点筛选之后列表该怎么办」。放在这里而不是设置页：
            // 它只在**这个列表**上有意义（设置页是全局的，放那儿会让人以为影响所有页面）。
            OptionGroupTitle(stringResource(R.string.items_filter_jump_to_top))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 同上：装得下 48dp 开关热区（见上一处注释）。
                    .padding(horizontal = Spacing.xl, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.VerticalAlignTop,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.items_filter_jump_to_top_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = Spacing.lg),
                )
                SettingsSwitch(value = filterJumpToTop, onCheckedChange = onFilterJumpToTop)
            }
        }
    }
}

/** 维度小标题（上游：labelLarge + primary + 24/8 内边距）。 */
@Composable
private fun OptionGroupTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.sm),
    )
}

/** 维度分隔线（上游：outlineVariant 40% + 24dp 水平内边距）。 */
@Composable
private fun OptionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = Spacing.md, horizontal = Spacing.xl),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
}

/** 单个选项行：图标 + 标题（+ 选中标记）。 */
@Composable
private fun OptionRow(
    icon: ImageVector,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val checkScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(CHECK_ANIM_MS),
        label = "optionCheckScale",
    )
    val shape = RoundedCornerShape(Spacing.md)
    val container = when {
        pressed -> MaterialTheme.colorScheme.surfaceContainerHigh
        selected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        else -> Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.md)
            .clip(shape)
            .background(container, shape)
            .clickable(
                // ★ 2026-10-19：这行是**单选**（选中靠 Semibold + 末尾对勾，两者都不播报）。
                //   缺 role 时读屏只会说「Double-tap to activate」，用户不知道这是一组互斥选项，
                //   也不知道当前选的是哪一个。补 `Role.RadioButton` + `selected`。
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
            .padding(horizontal = Spacing.md, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f).padding(start = Spacing.lg),
        )
        Box(modifier = Modifier.size(UiSize.SecondaryIcon), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(UiSize.SecondaryIcon)
                    .graphicsLayer {
                        scaleX = checkScale
                        scaleY = checkScale
                        alpha = checkScale
                    },
            )
        }
    }
}

private const val CHECK_ANIM_MS = 140


private fun iconOf(mode: ItemsGroupMode): ImageVector = when (mode) {
    ItemsGroupMode.None -> Icons.Filled.Dashboard
    ItemsGroupMode.Type -> Icons.Filled.Dashboard
    ItemsGroupMode.Folder -> Icons.Filled.Folder
    ItemsGroupMode.Initial -> Icons.Filled.Title
    ItemsGroupMode.Site -> Icons.Filled.Language
    ItemsGroupMode.Smart -> Icons.Filled.AutoAwesome
}

private fun iconOf(mode: ItemsSiteMatchMode): ImageVector = when (mode) {
    ItemsSiteMatchMode.Relaxed -> Icons.Filled.Public
    ItemsSiteMatchMode.Strict -> Icons.Filled.Language
}

private fun iconOf(mode: ItemsCardDisplayMode): ImageVector = when (mode) {
    ItemsCardDisplayMode.All -> Icons.Filled.Dashboard
    ItemsCardDisplayMode.TitleUsername -> Icons.Filled.Person
    ItemsCardDisplayMode.TitleOnly -> Icons.Filled.Title
}

private fun cardDisplayLabelRes(mode: ItemsCardDisplayMode): Int = when (mode) {
    ItemsCardDisplayMode.All -> R.string.items_display_all
    ItemsCardDisplayMode.TitleUsername -> R.string.items_display_title_username
    ItemsCardDisplayMode.TitleOnly -> R.string.items_display_title_only
}
