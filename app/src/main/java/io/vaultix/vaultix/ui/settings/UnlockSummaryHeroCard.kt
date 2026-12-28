package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.SummaryHeroCard
import io.vaultix.vaultix.ui.common.SummaryPill
import io.vaultix.vaultix.ui.theme.Spacing

internal data class UnlockSummaryState(
    val loaded: Boolean,
    val biometricOn: Boolean,
    val pinOn: Boolean,
    val passwordOn: Boolean,
    val passwordLoaded: Boolean,
)

internal data class UnlockSummaryActions(
    val onToggleBiometric: () -> Unit,
    val onTogglePin: () -> Unit,
    val onTogglePassword: () -> Unit,
    val onChangePin: () -> Unit,
)

internal fun countEnabledUnlockMethods(biometricOn: Boolean, pinOn: Boolean, passwordOn: Boolean): Int =
    (if (biometricOn) 1 else 0) + (if (pinOn) 1 else 0) + (if (passwordOn) 1 else 0)

/**
 * 快速解锁摘要卡（2026-12-28 用户拍板推广）：L2 紫雾底 + 三方式状态胶囊。
 * 胶囊触发与下方明细开关完全相同的原方法，开启仍需系统验证，绝不绕过。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UnlockSummaryHeroCard(
    state: UnlockSummaryState,
    actions: UnlockSummaryActions,
) {
    SummaryHeroCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.settings_quick_unlock),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            if (state.loaded && state.passwordLoaded) {
                val count = countEnabledUnlockMethods(state.biometricOn, state.pinOn, state.passwordOn)
                SummaryPill(
                    text = stringResource(R.string.unlock_summary_enabled_fmt, count),
                    onClick = null,
                    tonal = true,
                )
            }
        }
        Text(
            text = stringResource(R.string.unlock_summary_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.fillMaxWidth(),
        ) {
            SummaryPill(
                text = stringResource(R.string.quick_unlock_section_biometric),
                selected = state.loaded && state.biometricOn,
                enabled = state.loaded,
                onClick = actions.onToggleBiometric,
            )
            SummaryPill(
                text = stringResource(R.string.pin_section_title),
                selected = state.loaded && state.pinOn,
                enabled = state.loaded,
                onClick = actions.onTogglePin,
            )
            SummaryPill(
                text = stringResource(R.string.pass_lock_title),
                selected = state.passwordLoaded && state.passwordOn,
                enabled = state.passwordLoaded,
                onClick = actions.onTogglePassword,
            )
        }
        if (state.loaded && state.pinOn) {
            SummaryPill(
                text = stringResource(R.string.pin_change),
                onClick = actions.onChangePin,
                tonal = true,
            )
        }
    }
}
