package io.vaultix.vaultix.ui.settings

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.R
import io.vaultix.vaultix.remote.CloudAccount
import io.vaultix.vaultix.remote.CloudAccountKind
import io.vaultix.vaultix.ui.common.SummaryHeroCard
import io.vaultix.vaultix.ui.common.SummaryPill
import io.vaultix.vaultix.ui.theme.Spacing

/** 由摘要卡或表单发起 OneDrive 登录：拿不到 Activity 时如实报错，不静默吞点击。 */
internal fun launchOneDriveFromSummary(
    activity: Activity?,
    viewModel: CloudAccountsViewModel,
    forceAccountChooser: Boolean = false,
) {
    if (activity == null) {
        viewModel.reportMissingActivity()
    } else {
        viewModel.signInOneDrive(activity, forceAccountChooser = forceAccountChooser)
    }
}

/**
 * 网盘账号健康摘要卡（2026-12-28 用户拍板推广）：
 * - 三态分离：加载中 ≠ 空 ≠ 有账号；异常时直接内嵌「登录 / 重填凭据」动作，不用往下翻卡片找按钮。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CloudAccountsSummaryCard(
    state: CloudAccountsViewModel.UiState,
    onOneDriveSignIn: () -> Unit,
    onShowAddForm: () -> Unit,
    onReconfigure: (CloudAccount) -> Unit,
) {
    val problemAccounts = state.accounts.filter { !it.connected || state.oneDriveIssues.containsKey(it.storedId) }
    SummaryHeroCard(horizontalPadding = 0.dp) {
        when {
            state.loading -> {
                Text(
                    text = stringResource(R.string.cloud_accounts_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            state.accounts.isEmpty() -> {
                Text(
                    text = stringResource(R.string.cloud_summary_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.cloud_summary_empty_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    SummaryPill(
                        text = stringResource(R.string.cloud_accounts_onedrive_signin),
                        onClick = onOneDriveSignIn,
                        selected = true,
                    )
                    SummaryPill(
                        text = stringResource(R.string.cloud_accounts_add),
                        onClick = onShowAddForm,
                        tonal = true,
                    )
                }
            }

            problemAccounts.isNotEmpty() -> {
                Text(
                    text = stringResource(R.string.cloud_summary_issue_title_fmt, problemAccounts.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                )
                problemAccounts.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = state.oneDriveIssues[item.storedId]
                                    ?: stringResource(R.string.cloud_accounts_disconnected),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SummaryPill(
                            text = stringResource(
                                if (item.kind == CloudAccountKind.ONEDRIVE) {
                                    R.string.cloud_summary_relogin
                                } else {
                                    R.string.cloud_summary_reconfigure
                                },
                            ),
                            onClick = {
                                if (item.kind == CloudAccountKind.ONEDRIVE) {
                                    onOneDriveSignIn()
                                } else {
                                    onReconfigure(item)
                                }
                            },
                            selected = true,
                        )
                    }
                }
            }

            else -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.cloud_summary_ok_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = stringResource(
                        R.string.cloud_summary_ok_desc_fmt,
                        state.accounts.size,
                        state.accounts.sumOf { it.vaultCount },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    state.accounts.forEach { item ->
                        SummaryPill(
                            text = item.label,
                            onClick = null,
                            selected = true,
                        )
                    }
                }
            }
        }
    }
}
