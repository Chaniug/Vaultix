/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vaultix.model.VaultFolder
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize

/**
 * 新建条目的**归属条**（2026-12-19 方案 B，用户拍板）。
 *
 * ## 为什么要有它（问题能算出来，不是凭感觉）
 *
 * 改造前，名称下方是三段带分区标题的表单区：保存到库 108dp + 文件夹 96dp +
 * 类型 116dp + 分界 33dp = **353dp**。叠加顶部让位 ~100dp 与名称区 72dp 后，
 * 用户名框顶边落在屏幕 541dp 处、密码底边 ~687dp，而底部操作条让位后可视区约 684dp
 * ⇒ **密码框正好被裁掉**（用户真机截图即此状）。
 *
 * 「这条目属于哪」本来就不是要**填**的东西，是"当前选择的摘要 + 一键更改"。
 * 用一行筹码表达比用三个输入框表达更诚实：353dp → ~48dp，账号密码回到首屏。
 *
 * ## 边界
 *
 * - 类型筹码只在 [type] 非空（= 新建且类型可选）时出现；编辑态类型固定，不给假入口；
 * - 库筹码只在**多于一个库**时出现（单库 / 编辑态没有可选意义）；
 * - 文件夹筹码只在库里**有文件夹**时出现，不给一个永远无选项的下拉；
 * - 三者都不出现时本组件不占任何高度（编辑一个没有文件夹的库 = 与改造前一致）。
 *
 * ⚠️ 独立文件：`ItemFormDialog` 已贴 detekt `LongMethod` 上限，同文件私有函数的圈复杂度
 *    还会累加进调用方 —— 归属条与两个标签助手留在那个文件里会把 `ItemFormBody` 顶红。
 */
@Composable
internal fun ItemOwnerBar(
    type: FormTypeChoice?,
    typeChoices: List<FormTypeChoice>,
    onTypeSelect: (FormTypeChoice) -> Unit,
    saveTargets: SaveTargetSelectionState,
    folders: List<VaultFolder>,
    folderId: String?,
    onFolderSelect: (String?) -> Unit,
    onCreateFolder: ((name: String, onCreated: (String) -> Unit) -> Unit)?,
) {
    var open by remember { mutableStateOf(OwnerSheet.None) }
    val vaultLabel = ownerVaultLabel(saveTargets)
    // 三者都不可选（编辑一个没有文件夹的单库）⇒ 整块不渲染，连留白都不出。
    if (type == null && vaultLabel == null && folders.isEmpty()) return
    Spacer(Modifier.height(Spacing.md))
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (type != null) {
            OwnerChip(choiceIcon(type), stringResource(type.labelRes())) { open = OwnerSheet.Type }
        }
        if (vaultLabel != null) {
            OwnerChip(Icons.Filled.Save, vaultLabel) { open = OwnerSheet.Vault }
        }
        if (folders.isNotEmpty()) {
            OwnerChip(Icons.Filled.Folder, ownerFolderLabel(folders, folderId)) { open = OwnerSheet.Folder }
        }
    }
    when (open) {
        OwnerSheet.None -> Unit
        OwnerSheet.Type -> type?.let { current ->
            TypeChoiceSheet(
                choices = typeChoices,
                selected = current,
                onSelect = {
                    open = OwnerSheet.None
                    onTypeSelect(it)
                },
                onDismiss = { open = OwnerSheet.None },
            )
        }
        OwnerSheet.Vault -> VaultTargetSheet(saveTargets) { open = OwnerSheet.None }
        OwnerSheet.Folder -> FolderChoiceSheet(
            folders = folders,
            selectedId = folderId,
            onSelect = onFolderSelect,
            onCreateFolder = onCreateFolder,
            onDismiss = { open = OwnerSheet.None },
        )
    }
}

/** 当前打开的是哪个弹层（同一时刻只可能有一个）。 */
private enum class OwnerSheet { None, Type, Vault, Folder }

/**
 * 归属条上的一枚筹码：图标 + 当前值 + `▾`。
 *
 * 整枚都是热区（C3：不再有"卡片 + 另一个按钮"两个控件干同一件事）。
 * 宽度封顶 + 省略号：长库名 / 长文件夹名不能把后面的筹码顶出屏幕，
 * 横向仍可滚动，完整名字在弹层里看。
 */
@Composable
private fun OwnerChip(icon: ImageVector, label: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(UiSize.InlineIcon),
            )
        },
        trailingIcon = {
            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(UiSize.InlineIcon),
            )
        },
        modifier = Modifier.widthIn(max = OWNER_CHIP_MAX_WIDTH),
    )
}

/** 单枚筹码的宽度上限：三枚并排在窄屏也至少露出后两枚的图标，其余靠横向滚动。 */
private val OWNER_CHIP_MAX_WIDTH = 168.dp

/**
 * 库筹码上的文案；返回 null = **不显示这枚筹码**（单库 / 编辑态没有可选意义）。
 *
 * 勾了多个时写「首个库名 +N」而不是把名字全串起来：筹码是**摘要**，
 * 完整名单在弹层里逐个带勾选态列着，串一长串反而两边都读不清。
 */
@Composable
internal fun ownerVaultLabel(saveTargets: SaveTargetSelectionState): String? {
    if (saveTargets.targets.size <= 1) return null
    val chosen = saveTargets.targets.filter { it.id in saveTargets.selectedIds }
    val first = chosen.firstOrNull() ?: saveTargets.targets.firstOrNull()
    val name = first?.name.orEmpty()
    return if (chosen.size > 1) {
        stringResource(R.string.item_owner_vault_multi, name, chosen.size - 1)
    } else {
        name
    }
}

/** 文件夹筹码上的文案：没选 / 选中的文件夹已不在列表里 ⇒ 「无文件夹」。 */
@Composable
internal fun ownerFolderLabel(folders: List<VaultFolder>, folderId: String?): String =
    folders.firstOrNull { it.id == folderId }?.name ?: stringResource(R.string.item_folder_none)
