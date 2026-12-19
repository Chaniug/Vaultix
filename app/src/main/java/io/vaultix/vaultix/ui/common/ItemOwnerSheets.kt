/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import io.vaultix.model.VaultFolder
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.folders.FolderNameDialog
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize

/**
 * 「保存到库」弹层（2026-12-19 方案 B）。
 *
 * 表单里原来平铺的库筹码搬进这里：首屏只留一枚写着当前选择的筹码，
 * 想改的人点开就拿到**原来那一整套**控件 —— 多选、未解锁置灰、逐库说明与
 * 不可勾原因全部由 [SaveTargetSection] 原样承担，本文件不重写任何一条规则。
 *
 * ⚠️ 不在这里另写一套勾选逻辑：多库语义（至少留一个、未解锁不可选、blockedIds）
 *    的真源只有 `SaveTargets.kt` + [SaveTargetSection]，抄第二份必然漂移。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VaultTargetSheet(saveTargets: SaveTargetSelectionState, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.lg),
        ) {
            SaveTargetSection(
                targets = saveTargets.targets,
                selectedIds = saveTargets.selectedIds,
                onSelectionChange = saveTargets.onSelectionChange,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
            }
        }
    }
}

/**
 * 文件夹选择弹层（2026-12-19 方案 B，取代原 `ExposedDropdownMenuBox` 下拉）。
 *
 * 原来它是一个**只读** `OutlinedTextField`：带浮动 label + 徽章，视觉重量与
 * 真要填字的输入框完全相同，还在上方多挂一个分区标题（同一个词出现两次）。
 * 现在首屏是一枚筹码，选项在弹层里按行排列，选中项带勾。
 *
 * @param onCreateFolder 非空才有「新建文件夹」这一项（调用方没有写能力时为 null）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderChoiceSheet(
    folders: List<VaultFolder>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onCreateFolder: ((name: String, onCreated: (String) -> Unit) -> Unit)?,
    onDismiss: () -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.lg),
        ) {
            SectionLabel(text = stringResource(R.string.item_folder), icon = Icons.Filled.Folder)
            Spacer(Modifier.height(Spacing.sm))
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                SheetChoiceRow(
                    label = stringResource(R.string.item_folder_none),
                    selected = selectedId == null,
                    onClick = {
                        onSelect(null)
                        onDismiss()
                    },
                )
                folders.forEach { folder ->
                    SheetChoiceRow(
                        label = folder.name,
                        selected = folder.id == selectedId,
                        onClick = {
                            onSelect(folder.id)
                            onDismiss()
                        },
                    )
                }
                if (onCreateFolder != null) {
                    // 与上面几项用一条分隔线隔开：它是**动作**，不是**选项**。
                    HorizontalDivider()
                    SheetChoiceRow(
                        label = stringResource(R.string.folder_create_new),
                        selected = false,
                        onClick = { creating = true },
                        icon = Icons.Filled.CreateNewFolder,
                        accent = true,
                    )
                }
            }
        }
    }
    if (creating && onCreateFolder != null) {
        FolderNameDialog(
            title = stringResource(R.string.folder_create_new),
            initialName = "",
            busy = false,
            onDismiss = { creating = false },
            onConfirm = { name ->
                creating = false
                // 建完自动选中并关弹层：用户点「新建文件夹」的意图就是"把这条放进那个分类"。
                onCreateFolder(name) { newId ->
                    onSelect(newId)
                    onDismiss()
                }
            },
        )
    }
}

/**
 * 弹层里的一行选项：整行都是热区。
 *
 * ⚠️ **不给选中项画勾**（2026-12-19 用户反馈「选取文件夹的按钮比较靠右，视觉效果不太好吧」）。
 *
 * 这里的勾在行**最右侧**，而文件夹名是**左对齐**的短词（「工作」「私人」）——
 * 文字和最右那枚勾之间隔着一整片空白，屏幕上读出来的不是"这行被选中了"，而是
 * 「字的右边凭空多了一个小图标 / 按钮」，也就是用户说的"按钮太靠右"。
 * 反观 [SaveTargetSection] 的选中态是**整枚筹码的底色**（FilterChip），不是远端符号。
 * ⇒ 选中态改为「整行铺主色淡底（`secondaryContainer`）」：`SheetChoiceRow` 原先的
 *   `accent` 字段就是这套词汇（动作项 = 主色底 + 主色字），这里把同一个 `background`
 *   参数同时借给「选项已选中」，两种行长得同一套语法 —— 一行一个底色，不再有远端符号。
 *
 * @param accent 动作项（新建文件夹）用主色；与选中行的容器底色区分开。
 * @param selected 选中项整行铺 `secondaryContainer` 底。
 */
@Composable
private fun SheetChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    accent: Boolean = false,
) {
    val tint = when {
        accent -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = UiSize.TouchTarget)
            .clip(shape)
            .background(
                when {
                    selected -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surface
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(UiSize.InlineIcon),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
