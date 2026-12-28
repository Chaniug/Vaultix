package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixCorner

/**
 * 主界面就地底部切库抽屉（2026-12-28 用户拍板 S2 少点击方案）：
 * - 不再 navigateToRoot 清栈跳到「我的密码库」页，原地在当前页面上方弹出；
 * - 点库行立即走 `switchVaultSmart` 切库（已解锁秒切，未解锁走原解锁链），成功后自动收起；
 * - 点右侧「设默认 / 默认库」胶囊只改默认启动库，不切走当前库、不收起抽屉，所见即所得。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultSwitchSheet(
    onDismiss: () -> Unit,
    onPickVault: (VaultSummary) -> Unit,
    onAddVault: () -> Unit,
    viewModel: VaultSwitchSheetViewModel = hiltViewModel(),
) {
    val vaults by viewModel.vaults.collectAsStateWithLifecycle()
    val activeId by viewModel.activeVaultId.collectAsStateWithLifecycle()
    val defaultId by viewModel.defaultVaultId.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.items_switch_vault),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                SummaryPill(
                    text = stringResource(R.string.vault_add_fab),
                    onClick = onAddVault,
                    tonal = true,
                )
            }
            vaults.forEach { vault ->
                VaultSwitchRow(
                    vault = vault,
                    isActive = vault.unlocked && vault.id == activeId,
                    isDefault = vault.id == defaultId,
                    onPick = { onPickVault(vault) },
                    onSetDefault = { viewModel.setDefaultOnly(vault.id) },
                )
            }
            Text(
                text = stringResource(R.string.vault_switch_sheet_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
    }
}

@Composable
private fun VaultSwitchRow(
    vault: VaultSummary,
    isActive: Boolean,
    isDefault: Boolean,
    onPick: () -> Unit,
    onSetDefault: () -> Unit,
) {
    Surface(
        shape = VaultixCorner.Panel,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier
                .clickable(onClick = onPick)
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        ) {
            Icon(
                imageVector = when {
                    isActive -> Icons.Filled.CheckCircle
                    !vault.unlocked -> Icons.Filled.Lock
                    vault.kind == VaultKind.BITWARDEN -> Icons.Filled.Cloud
                    else -> Icons.Filled.Storage
                },
                contentDescription = null,
                tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Spacing.xl),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = vault.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    if (isDefault) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(Spacing.sm),
                        )
                        Text(
                            text = stringResource(R.string.settings_vault_default_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = stringResource(
                            if (vault.unlocked) R.string.vault_badge_unlocked else R.string.vault_badge_locked,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SummaryPill(
                text = stringResource(
                    if (isDefault) R.string.settings_vault_default_badge else R.string.vault_switch_set_default_short,
                ),
                selected = isDefault,
                tonal = !isDefault,
                enabled = !isDefault,
                onClick = onSetDefault,
            )
        }
    }
}
