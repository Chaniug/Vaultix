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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
private val HERO_ROW_ICON_SIZE = 20.dp
private val HERO_ROW_ACTION_BUTTON = 36.dp
private const val HERO_DIVIDER_ALPHA = 0.5f

/**
 * D1 横幅内逐库动作（2026-12-29 用户拍板 D1）。
 *
 * 与旧版的三处刻意差异（均已拍板）：
 * - **★ 回到行尾**调 [onSetDefaultOnly]（只写默认库，不切当前浏览、不打断正在看的条目列表，
 *   与 `setDefaultOnly` 的语义严格一致），⋮ 里不再重复放「设为默认库」；
 * - **同步**保留在行尾（仅 `canSyncToRemote` 的库显示）；
 * - 点行 [onSelect] 由调用方执行「已解锁 → 切浏览目标 / 未解锁 → 去解锁页」。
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
 * D1 库总览摘要横幅（替代旧「G2 摘要卡 + 独立全部密码库组 + 独立库统计组」三段式）：
 * 上方紫雾横幅内直接平铺**原生库行**，横幅底部固定放**当前浏览库的完整统计**（[statsBottom]），
 * 库行位置固定不动，切换浏览目标只换底部数字、绝不上下跳动。
 */
@Composable
internal fun VaultManagementSummaryCard(
    vaults: List<VaultSummary>,
    activeVaultId: String?,
    defaultVaultId: String?,
    busyVaultId: String?,
    actions: VaultHeroActions,
    statsBottom: @Composable () -> Unit,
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
        vaults.forEachIndexed { index, vault ->
            if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = HERO_DIVIDER_ALPHA))
            }
            HeroVaultRow(
                vault = vault,
                isActive = vault.id == activeVaultId,
                isDefault = vault.id == overview.defaultVaultId,
                busy = busyVaultId == vault.id,
                actions = actions,
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(top = Spacing.xs),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        statsBottom()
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
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HeroVaultIcon(isChecked = isActive && vault.unlocked, kind = vault.kind)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = vault.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = vaultStatusSubtitle(vault = vault, isDefault = isDefault),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(UiSize.InlineProgress))
            } else {
                IconButton(
                    onClick = { actions.onSetDefaultOnly(vault.id) },
                    modifier = Modifier.size(HERO_ROW_ACTION_BUTTON),
                ) {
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
                if (vault.canSyncToRemote()) {
                    IconButton(
                        onClick = { actions.onSync(vault) },
                        modifier = Modifier.size(HERO_ROW_ACTION_BUTTON),
                    ) {
                        Icon(
                            Icons.Filled.Sync,
                            contentDescription = stringResource(R.string.vault_action_sync),
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(HERO_ROW_ACTION_BUTTON),
                    ) {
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

/** 图标槽：当前已解锁浏览库给实心主色圆 + ✓；其余库只画库类型图标（未解锁永不画 ✓）。 */
@Composable
private fun HeroVaultIcon(isChecked: Boolean, kind: VaultKind) {
    Box(
        modifier = Modifier
            .size(HERO_ROW_ICON_BOX)
            .clip(CircleShape)
            .then(
                if (isChecked) Modifier.background(MaterialTheme.colorScheme.primary) else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isChecked) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(HERO_ROW_ICON_SIZE),
            )
        } else {
            Icon(
                imageVector = if (kind == VaultKind.BITWARDEN) Icons.Filled.Cloud else Icons.Filled.Storage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(UiSize.InlineIcon),
            )
        }
    }
}

/** 行尾 ⋮ 菜单（星标已在行尾，故菜单不再重复「设为默认库」；破坏性动作置底标红）。 */
@Composable
private fun HeroVaultMenu(
    expanded: Boolean,
    vault: VaultSummary,
    onDismiss: () -> Unit,
    actions: VaultHeroActions,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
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

/** 状态副标题：默认标记 + 解锁态 + 网盘同步态（沿用唯一口径 `kdbxSyncLineText`）。 */
@Composable
private fun vaultStatusSubtitle(vault: VaultSummary, isDefault: Boolean): String {
    val default = if (isDefault) stringResource(R.string.settings_vault_default_badge) else null
    val unlocked = stringResource(
        if (vault.unlocked) R.string.vault_status_unlocked else R.string.vault_status_locked,
    )
    val sync = kdbxSyncLineText(vault)
    return listOfNotNull(default, unlocked, sync).joinToString(" · ")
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
