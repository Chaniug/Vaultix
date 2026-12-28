package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import io.vaultix.vaultix.ui.common.SummaryHeroCard
import io.vaultix.vaultix.ui.common.SummaryPill
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixCorner

/** 自动填充摘要卡的动作集合（参数对象化，守住 LongParameterList ≤ 8）。 */
internal data class AutofillSummaryActions(
    val onOpenAutofillSettings: () -> Unit,
    val onOpenProviderSettings: () -> Unit,
    val onAddTile: () -> Unit,
)

internal data class AutofillPrefToggle(
    val label: String,
    val value: Boolean?,
    val onChange: (Boolean) -> Unit,
)

private val SmallIconSize = 14.dp

/**
 * 自动填充摘要卡（2026-12-28 用户拍板推广）：
 * - 量化系统填充就绪度（密码填充 + 通行密钥 2 项）；
 * - 未就绪项直接给「去开启」动作胶囊（跳原系统设置逻辑，不做 App 内假开关）；
 * - 三个 App 内高频偏好直接做成胶囊开关（null 未读出时禁用不冒充关闭/开启）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AutofillSummaryHeroCard(
    status: io.vaultix.vaultix.util.AutofillStatus,
    passkeySupported: Boolean,
    prefToggles: List<AutofillPrefToggle>,
    actions: AutofillSummaryActions,
) {
    val readyCount = (if (status.systemEnabled) 1 else 0) + (if (status.credentialProviderEnabled) 1 else 0)
    SummaryHeroCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(
                    if (status.systemEnabled) R.string.autofill_status_enabled else R.string.autofill_status_disabled,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (passkeySupported) {
                SummaryPill(text = "$readyCount/2", onClick = null, tonal = true)
            }
        }
        Text(
            text = stringResource(statusDescription(status)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.fillMaxWidth(),
        ) {
            SummaryPill(
                text = stringResource(
                    if (status.systemEnabled) R.string.setting_autofill else R.string.autofill_status_go_to_settings,
                ),
                selected = status.systemEnabled,
                tonal = !status.systemEnabled,
                onClick = actions.onOpenAutofillSettings,
                leading = if (status.systemEnabled) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(SmallIconSize)) }
                } else {
                    null
                },
            )
            if (passkeySupported) {
                SummaryPill(
                    text = stringResource(R.string.group_passkey),
                    selected = status.credentialProviderEnabled,
                    tonal = !status.credentialProviderEnabled,
                    onClick = actions.onOpenProviderSettings,
                    leading = if (status.credentialProviderEnabled) {
                        { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(SmallIconSize)) }
                    } else {
                        null
                    },
                )
            }
            SummaryPill(
                text = stringResource(R.string.setting_manual_fill_tile),
                onClick = actions.onAddTile,
            )
        }
        if (!passkeySupported) {
            Text(
                text = stringResource(R.string.passkey_android_version_unsupported, android.os.Build.VERSION.RELEASE),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.autofill_summary_pref_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.fillMaxWidth(),
        ) {
            prefToggles.forEach { toggle ->
                SummaryPill(
                    text = toggle.label,
                    selected = toggle.value == true,
                    enabled = toggle.value != null,
                    onClick = { toggle.onChange(toggle.value != true) },
                    leading = if (toggle.value == true) {
                        { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(SmallIconSize)) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
