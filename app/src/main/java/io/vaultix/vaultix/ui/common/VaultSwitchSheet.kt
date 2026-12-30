package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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

/**
 * 主界面就地底部切库抽屉（2026-12-28 用户拍板 S2 少点击方案；2026-12-30 视觉重制）：
 * - 不再 navigateToRoot 清栈跳到「我的密码库」页，原地在当前页面上方弹出；
 * - 点库行立即走 `switchVaultSmart` 切库（已解锁秒切，未解锁走原解锁链），成功后自动收起；
 * - 点右侧「设默认」只改默认启动库，不切走当前库、不收起抽屉，所见即所得。
 *
 * ## 2026-12-30 美化要点（对齐 Inset Grouped 分组语言）
 * - 库行不再各自一张孤立灰卡，改为**一张 22dp 圆角共享底板 + 缩进细分割线**（与密码列表一致）；
 * - 「添加密码库」与「设默认」改用轻量 `TextButton` 文字动作，去掉笨重的大圆饼胶囊；
 * - 「默认库」不再画成禁用态（旧写法背景色与行底同色导致徽章隐形），改为主色淡底小徽章；
 * - 默认身份只在标题旁小星与右侧徽章各表一次，去掉副标题里重复的「★ 默认库」字样。
 */
private val SheetPanelCorner = 22.dp
private val IconSlotSize = 40.dp
private val IconSlotCorner = 12.dp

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
                .padding(bottom = Spacing.lg)
                .navigationBarsPadding(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.xs, bottom = Spacing.md),
            ) {
                Text(
                    text = stringResource(R.string.items_switch_vault),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onAddVault) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.vault_add_fab),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = Spacing.xs),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(SheetPanelCorner),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    vaults.forEachIndexed { index, vault ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 72.dp, end = Spacing.lg),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                        VaultSwitchRow(
                            vault = vault,
                            isActive = vault.unlocked && vault.id == activeId,
                            isDefault = vault.id == defaultId,
                            onPick = { onPickVault(vault) },
                            onSetDefault = { viewModel.setDefaultOnly(vault.id) },
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.vault_switch_sheet_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.md),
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
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(0.dp))
            .background(if (isActive) scheme.primary.copy(alpha = 0.06f) else Color.Transparent)
            .clickable(onClick = onPick)
            .heightIn(min = 72.dp)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    ) {
        // 图标槽只表达「库类型」（云端 / 本地 KDBX），不再拿勾图标顶替类型；
        // 当前活跃库用 primary 淡底高亮。
        Box(
            modifier = Modifier
                .size(IconSlotSize)
                .clip(RoundedCornerShape(IconSlotCorner))
                .background(
                    if (isActive) {
                        scheme.primary.copy(alpha = 0.14f)
                    } else {
                        scheme.surfaceContainerHighest
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (vault.kind == VaultKind.BITWARDEN) {
                    Icons.Filled.Cloud
                } else {
                    Icons.Filled.Storage
                },
                contentDescription = null,
                tint = if (isActive) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(Spacing.xl),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = vault.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isDefault) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.padding(top = Spacing.xs),
            ) {
                if (!vault.unlocked) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                }
                Text(
                    text = stringResource(
                        if (vault.unlocked) R.string.vault_badge_unlocked else R.string.vault_badge_locked,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        if (isDefault) {
            // 纯状态徽章（onClick = null 走 SummaryPill 的 24dp 轻量徽章规格），不伪装成可点按钮。
            SummaryPill(
                text = stringResource(R.string.settings_vault_default_badge),
                onClick = null,
                selected = false,
                tonal = true,
            )
        } else {
            TextButton(onClick = onSetDefault) {
                Text(
                    text = stringResource(R.string.vault_switch_set_default_short),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
