/*
 * Vaultix — app:ui · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.R
import io.vaultix.vaultix.remote.CloudAccount
import io.vaultix.vaultix.ui.common.SummaryHeroCard
import io.vaultix.vaultix.ui.common.SummaryPill
import io.vaultix.vaultix.ui.vaultlist.kdbxSyncLineText
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner

private val HERO_ROW_ICON_BOX = 32.dp
private val HERO_ROW_ICON_SIZE = 18.dp
private val MINI_BADGE_SIZE = 14.dp

/**
 * D1 横幅内逐库动作（2026-12-30 方案 B 拍板版）。
 *
 * - **★ 留在行尾**调 [onSetDefaultOnly]（只写默认库，不切当前浏览，设默认 1 步直达），⋮ 里不重复放；
 * - **行尾只留 ★ + ⋮ 两个动作**（配额 = 2）：[onSync] 收进 ⋮ 菜单第一项（仅 `canSyncToRemote` 的库显示），
 *   不再让 3 个 48dp 按钮（共 152dp）挤占库名与副标题宽度；
 * - 点行 [onSelect] 由调用方执行「已解锁 → 切浏览目标 / 未解锁 → 先开后切」。
 */
internal class VaultHeroActions(
    val onSelect: (VaultSummary) -> Unit,
    val onSetDefaultOnly: (String) -> Unit,
    val onLock: (VaultSummary) -> Unit,
    val onSync: (VaultSummary) -> Unit,
    val onMoveToCloud: () -> Unit,
    val onSignOut: (VaultSummary) -> Unit,
    val onRemove: (VaultSummary) -> Unit,
)

/**
 * D1 上方「选库」紫雾摘要横幅（2026-12-30 方案 B 拆分版）：
 * 只放标题 + 原生库行（职责单一：选库 / 设默认 / 库操作）。
 *
 * 当前浏览库的完整统计已拆到下方独立的 [VaultStatsContent] 白底卡（由 `VaultManagementScreen` 组装），
 * 不再把「点库切浏览」和「点统计进安全中心」两类点击热区塞进同一张近 680dp 高的紫雾大卡里。
 */
@Composable
internal fun VaultManagementSummaryCard(
    vaults: List<VaultSummary>,
    activeVaultId: String?,
    defaultVaultId: String?,
    busyVaultId: String?,
    actions: VaultHeroActions,
    modifier: Modifier = Modifier,
) {
    val overview = buildVaultOverview(vaults = vaults, defaultVaultId = defaultVaultId)
    SummaryHeroCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.vault_summary_header),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            SummaryPill(
                text = stringResource(R.string.vault_summary_overview_fmt, overview.totalCount, overview.unlockedCount),
                onClick = null,
                tonal = true,
            )
        }
        if (vaults.isEmpty()) {
            Text(
                text = stringResource(R.string.vault_summary_empty_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SummaryHeroCard
        }
        vaults.forEach { vault ->
            HeroVaultRow(
                vault = vault,
                isActive = vault.id == activeVaultId,
                isDefault = vault.id == overview.defaultVaultId,
                busy = busyVaultId == vault.id,
                actions = actions,
            )
        }
    }
}

/**
 * 横幅内的原生库行（不带 20dp 卡片行缩进，左缘与「密码库总览」标题对齐，不画内层白底卡）。
 */
@Composable
private fun HeroVaultRow(
    vault: VaultSummary,
    isActive: Boolean,
    isDefault: Boolean,
    busy: Boolean,
    actions: VaultHeroActions,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(VaultixCorner.Small)
            .clickable(onClick = { actions.onSelect(vault) }, role = Role.Button)
            .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        HeroVaultIcon(isChecked = isActive && vault.unlocked, kind = vault.kind)
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = vault.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isDefault) {
                    Text(
                        text = stringResource(R.string.settings_vault_default_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        modifier = Modifier.padding(start = Spacing.xs),
                    )
                }
            }
            Text(
                text = vaultStatusSubtitle(vault = vault),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            // 行尾配额 = 2（★ + ⋮）：标准 IconButton 48dp（不写 36dp 假尺寸），总占位仅 96dp。
            horizontalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(UiSize.InlineProgress))
            } else {
                IconButton(onClick = { actions.onSetDefaultOnly(vault.id) }) {
                    Icon(
                        imageVector = if (isDefault) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = stringResource(
                            if (isDefault) {
                                R.string.vault_status_default_already
                            } else {
                                R.string.settings_vault_set_default
                            },
                        ),
                        tint = if (isDefault) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.content_desc_more_options),
                        )
                    }
                    HeroVaultMenu(
                        expanded = menuExpanded,
                        vault = vault,
                        onDismiss = { menuExpanded = false },
                        actions = actions,
                    )
                }
            }
        }
    }
}

/**
 * 图标槽：始终保留库类型图标（云库 / 本地），当前已解锁浏览库用主色描边浅底 + 右下角小勾角标区分，
 * 不再用一整颗实心圆 ✓ 把「它是云库还是 KDBX 文件」的类型信息遮掉（未解锁永不画 ✓）。
 */
@Composable
private fun HeroVaultIcon(isChecked: Boolean, kind: VaultKind) {
    val typeIcon = if (kind == VaultKind.BITWARDEN) Icons.Filled.Cloud else Icons.Filled.Storage
    Box(modifier = Modifier.size(HERO_ROW_ICON_BOX)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isChecked) 0.14f else 0.08f))
                .then(
                    if (isChecked) {
                        Modifier.border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = typeIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(HERO_ROW_ICON_SIZE),
            )
        }
        if (isChecked) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(MINI_BADGE_SIZE)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .padding(1.dp),
            )
        }
    }
}

/** 行尾 ⋮ 菜单（★ 设默认在行尾不重复；同步收在菜单第一项，仅可同步库显示；破坏性动作置底标红）。 */
@Composable
private fun HeroVaultMenu(
    expanded: Boolean,
    vault: VaultSummary,
    onDismiss: () -> Unit,
    actions: VaultHeroActions,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (vault.canSyncToRemote()) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.vault_action_sync)) },
                leadingIcon = { Icon(Icons.Filled.Sync, contentDescription = null) },
                onClick = {
                    onDismiss()
                    actions.onSync(vault)
                },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.vault_action_lock)) },
            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
            onClick = {
                onDismiss()
                actions.onLock(vault)
            },
        )
        if (vault.canMoveToCloud()) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.vault_action_move_to_cloud)) },
                leadingIcon = { Icon(Icons.Filled.CloudUpload, contentDescription = null) },
                onClick = {
                    onDismiss()
                    actions.onMoveToCloud()
                },
            )
        }
        if (vault.canSignOutOfDevice()) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.vault_action_signout)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
                onClick = {
                    onDismiss()
                    actions.onSignOut(vault)
                },
            )
        }
        HorizontalDivider()
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.error,
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.vault_remove_menu)) },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                onClick = {
                    onDismiss()
                    actions.onRemove(vault)
                },
            )
        }
    }
}

/** 状态副标题：解锁态 + 网盘同步态（默认库状态由行尾 ★ 与库名旁小标签表达，不再重复一遍）。 */
@Composable
private fun vaultStatusSubtitle(vault: VaultSummary): String {
    val unlocked = stringResource(
        if (vault.unlocked) R.string.vault_status_unlocked else R.string.vault_status_locked,
    )
    val sync = kdbxSyncLineText(vault)
    return listOfNotNull(unlocked, sync).joinToString(" · ")
}

/**
 * 独立「添加密码库」卡（D1 定稿：只保留三来源 1 步直达 + 网盘账号状态行，与库列表/统计彻底分开）。
 */
@Composable
internal fun VaultSourceDockCard(
    accounts: List<CloudAccount>?,
    onAddBitwarden: () -> Unit,
    onAddLocalKdbx: () -> Unit,
    onAddCloudKdbx: () -> Unit,
    onOpenCloudAccounts: () -> Unit,
) {
    SettingsGroupTitle(stringResource(R.string.vault_add_fab))
    SettingsGroupCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
        ) {
            SourceShortcutButton(
                label = stringResource(R.string.vault_src_bw_short),
                imageVector = Icons.Filled.Cloud,
                onClick = onAddBitwarden,
                modifier = Modifier.weight(1f),
            )
            SourceShortcutButton(
                label = stringResource(R.string.vault_src_local_short),
                imageVector = Icons.Filled.Folder,
                onClick = onAddLocalKdbx,
                modifier = Modifier.weight(1f),
            )
            SourceShortcutButton(
                label = stringResource(R.string.vault_src_cloud_short),
                imageVector = Icons.Filled.CloudDownload,
                onClick = onAddCloudKdbx,
                modifier = Modifier.weight(1f),
            )
        }
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.Cloud, contentDescription = null) },
            title = stringResource(R.string.cloud_accounts_title),
            subtitle = cloudDockSubtitle(accounts),
            onClick = onOpenCloudAccounts,
        )
    }
}

@Composable
private fun SourceShortcutButton(
    label: String,
    imageVector: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = VaultixCorner.Small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.clip(VaultixCorner.Small).clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Spacing.sm, horizontal = Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Icon(imageVector, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun cloudDockSubtitle(accounts: List<CloudAccount>?): String = when {
    accounts == null -> stringResource(R.string.cloud_accounts_loading)
    accounts.isEmpty() -> stringResource(R.string.cloud_summary_empty_desc)
    else -> stringResource(
        R.string.cloud_summary_ok_desc_fmt,
        accounts.size,
        accounts.sumOf { it.vaultCount },
    )
}
