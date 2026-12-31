/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vaultix.model.VaultFolder
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixCorner

/**
 * 新建条目的**归属条**（2026-12-19 方案 B，用户拍板；2026-12-20 改成分格信息块）。
 *
 * ## 为什么要有它（问题能算出来，不是凭感觉）
 *
 * 改造前，名称下方是三段带分区标题的表单区：保存到库 108dp + 文件夹 96dp +
 * 类型 116dp + 分界 33dp = **353dp**。叠加顶部让位 ~100dp 与名称区 72dp 后，
 * 用户名框顶边落在屏幕 541dp 处、密码底边 ~687dp，而底部操作条让位后可视区约 684dp
 * ⇒ **密码框正好被裁掉**（用户真机截图即此状）。
 *
 * 「这条目属于哪」本来就不是要**填**的东西，是"当前选择的摘要 + 一键更改"。
 * 用一行信息块表达比用三个输入框表达更诚实：353dp → ~56dp，账号密码回到首屏。
 *
 * ## 2026-12-20 为什么从 `AssistChip` 改成「说明 + 值」两行分格
 *
 * 用户实机截图里三枚等宽 `AssistChip` 被截成「val…」「无…」「条码/二维码」被遮住：
 * 一枚只有 ~104dp 宽，而 `AssistChip` 自带 16dp 起始内边距 + 18dp 前置图标 +
 * 8dp 间距 + 18dp 尾箭头 + 8dp 尾距 ≈ 76dp 都是 chrome，留给文字只剩 ~30dp（两个字）。
 * ⇒ 换成**自绘的分格底块**（无边框、圆角 tonal 底，整格可点）：
 * - 第一行是「小图标 + 字段名（类型 / 保存到库 / 文件夹）+ ▾」—— 说明这一格是什么；
 * - 第二行是**当前值**，独占整格宽度（~88dp），「valk.kdbx」「无文件夹」「条码/二维码」
 *   都能完整显示，只有超长名字才省略（完整名字在弹层里）。
 * 同时字段名从"无头笑脸"变回明确标签：用户看到「无…」时不用猜"无什么"。
 *
 * ## 边界
 *
 * - 类型格只在 [type] 非空（= 新建且类型可选）时出现；编辑态类型固定，不给假入口；
 * - 库格只在**多于一个库**时出现（单库 / 编辑态没有可选意义）；
 * - 文件夹格只在库里**有文件夹**时出现，不给一个永远无选项的下拉；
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
    OwnerTileRow(
        type = type,
        vaultLabel = vaultLabel,
        folderLabel = if (folders.isNotEmpty()) ownerFolderLabel(folders, folderId) else null,
        onClick = { open = it },
    )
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
 * 归属条的**一行三格**（2026-12-19 等宽铺满；2026-12-20 改为「说明 + 值」分格）。
 *
 * 每格 `weight(1f)` 等宽：一眼看得出"这三样是同一个层级的三个属性"，
 * 窄屏也不会把任何一枚推出屏幕。类型格带该类型的**语义色底**（见 [ItemTypePalette]），
 * 库 / 文件夹格用中性 tonal 底（`surfaceContainerHigh`），不抢类型的颜色身份。
 *
 * @param folderLabel null = 库里没有文件夹（不给一个永远无选项的下拉）。
 */
@Composable
private fun OwnerTileRow(
    type: FormTypeChoice?,
    vaultLabel: String?,
    folderLabel: String?,
    onClick: (OwnerSheet) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (type != null) {
            val palette = paletteFor(type)
            OwnerTile(
                icon = choiceIcon(type),
                caption = stringResource(R.string.item_field_type),
                value = stringResource(type.labelRes()),
                container = palette.container,
                accent = palette.content,
                onClick = { onClick(OwnerSheet.Type) },
                modifier = Modifier.weight(1f),
            )
        }
        if (vaultLabel != null) {
            OwnerTile(
                icon = Icons.Filled.Save,
                caption = stringResource(R.string.save_target_label),
                value = vaultLabel,
                container = MaterialTheme.colorScheme.surfaceContainerHigh,
                accent = MaterialTheme.colorScheme.onSurface,
                onClick = { onClick(OwnerSheet.Vault) },
                modifier = Modifier.weight(1f),
            )
        }
        if (folderLabel != null) {
            OwnerTile(
                icon = Icons.Filled.Folder,
                caption = stringResource(R.string.item_folder),
                value = folderLabel,
                container = MaterialTheme.colorScheme.surfaceContainerHigh,
                accent = MaterialTheme.colorScheme.onSurface,
                onClick = { onClick(OwnerSheet.Folder) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * 归属条上的一格：第一行「图标 + 字段名 + ▾」，第二行**当前值**。
 *
 * 整格都是热区（C3：不再有"卡片 + 另一个按钮"两个控件干同一件事）。
 * 宽 = 调用方 `weight` 分配给它的宽度（同一行等宽），值独占整格内宽、`maxLines = 1`
 * 且 `Ellipsis`（不再像 `AssistChip` 那样被图标和箭头挤成两个字）。
 *
 * @param container 格底（类型格=类型浅底，中性格=surfaceContainerHigh）。
 * @param accent 图标与值文字的颜色（类型格=类型强调色，中性格=onSurface）。
 */
@Composable
private fun OwnerTile(
    icon: ImageVector,
    caption: String,
    value: String,
    container: Color,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = VaultixCorner.Small,
        color = container,
        modifier = modifier.heightIn(min = OWNER_TILE_MIN_HEIGHT),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
            verticalArrangement = Arrangement.Center,
        ) {
            // 2026-12-31：▾ 用 weight(1f) 推到每格右缘，三格第一行共用一条对齐轴
            // （原先紧跟 caption，随「类型 / 保存到 / 文件夹」字长左右浮动）。
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(OWNER_TILE_CAPTION_ICON),
                )
                Spacer(Modifier.width(Spacing.xs))
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = muted,
                    modifier = Modifier.size(OWNER_TILE_CHEVRON),
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 分格最小高度：两行内容 16 + 20 + 上下 8×2 ≈ 52，取 56 与类型卡片同档。 */
private val OWNER_TILE_MIN_HEIGHT = 56.dp

/** 第一行字段名前的图标：比主图标小一档，给第二行的值让出宽度。 */
private val OWNER_TILE_CAPTION_ICON = 14.dp

/** 字段名后的下拉箭头：右对齐到格子右缘，只作"可点开"的暗示，不占第二行宽度。 */
private val OWNER_TILE_CHEVRON = 12.dp

/**
 * 库格上的文案；返回 null = **不显示这格**（单库 / 编辑态没有可选意义）。
 *
 * 勾了多个时写「首个库名 +N」而不是把名字全串起来：归属条是**摘要**，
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

/** 文件夹格上的文案：没选 / 选中的文件夹已不在列表里 ⇒ 「无文件夹」。 */
@Composable
internal fun ownerFolderLabel(folders: List<VaultFolder>, folderId: String?): String =
    folders.firstOrNull { it.id == folderId }?.name ?: stringResource(R.string.item_folder_none)
