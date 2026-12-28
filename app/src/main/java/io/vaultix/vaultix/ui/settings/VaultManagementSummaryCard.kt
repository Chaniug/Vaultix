package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.R
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.remote.CloudAccount
import io.vaultix.vaultix.ui.common.SummaryHeroCard
import io.vaultix.vaultix.ui.common.SummaryPill
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixCorner

private val InnerCorner = 16.dp

/**
 * G2 库概况摘要卡（2026-12-28 用户拍板）：L2 紫雾底 + 内嵌就地展开选默认（去弹窗）。
 * 选默认调用只写默认库的写口，不切换当前浏览库，也不打扰正在使用的条目列表。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VaultManagementSummaryCard(
    vaults: List<VaultSummary>,
    defaultVaultId: String?,
    onSetDefaultOnly: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val overview = buildVaultOverview(vaults = vaults, defaultVaultId = defaultVaultId)
    SummaryHeroCard {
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
                text = stringResource(R.string.settings_add_vault_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SummaryHeroCard
        }
        Surface(
            shape = RoundedCornerShape(InnerCorner),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(Spacing.sm)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(VaultixCorner.Pill)
                        .clickable { expanded = !expanded }
                        .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_vault_default_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = overview.defaultVaultName ?: stringResource(R.string.settings_active_vault_none),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    SummaryPill(
                        text = stringResource(
                            if (expanded) R.string.vault_summary_collapse else R.string.vault_summary_change,
                        ),
                        onClick = { expanded = !expanded },
                        tonal = true,
                    )
                }
                if (expanded) {
                    vaults.forEach { item ->
                        val isDef = item.id == overview.defaultVaultId
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(VaultixCorner.Small)
                                .background(
                                    if (isDef) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                                    } else {
                                        androidx.compose.ui.graphics.Color.Transparent
                                    },
                                )
                                .clickable {
                                    onSetDefaultOnly(item.id)
                                    expanded = false
                                }
                                .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
                        ) {
                            Icon(
                                imageVector = if (isDef) {
                                    Icons.Filled.CheckCircle
                                } else {
                                    Icons.Filled.RadioButtonUnchecked
                                },
                                contentDescription = null,
                                tint = if (isDef) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    if (item.unlocked) R.string.vault_badge_unlocked else R.string.vault_badge_locked,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.vault_summary_default_only_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Spacing.xs),
                    )
                }
            }
        }
    }
}

/**
 * M1 外置中性来源坞（替代底部沉底的「库的来源」组）：三来源 1 步直达 + 网盘账号带真实状态行。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VaultSourceDockCard(
    accounts: List<CloudAccount>?,
    onAddBitwarden: () -> Unit,
    onAddLocalKdbx: () -> Unit,
    onAddCloudKdbx: () -> Unit,
    onOpenCloudAccounts: () -> Unit,
) {
    SettingsGroupTitle(stringResource(R.string.vault_management_group_sources))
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
    imageVector: androidx.compose.ui.graphics.vector.ImageVector,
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
