package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.SummaryHeroCard
import io.vaultix.vaultix.ui.common.SummaryPill
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.util.AutofillStatusChecker

/**
 * 设置首页顶部的紧凑「当前安全姿态」横幅（2026-12-30 方案 B 拍板）。
 *
 * ## 为什么加这张横幅
 *
 * 此前设置子页（锁与安全、自动填充、外观、网盘账号）顶部都有紫雾摘要横幅，唯独设置首页
 * 一上来就是组标题与列表——用户进设置最常见的两个确认动作（「我现在在看哪个库、锁了没有」
 * 「自动填充是不是生效」）反而要逐行读副标题或点进二级页。
 *
 * ## 三态纪律（与 [R.string.settings_active_vault_none] 同源）
 * - 当前库 `active == null` 时不拿「默认库」冒充；未解锁时明确显示「已锁定」；
 * - 锁超时 [viewModel.globalVaultTimeout] 为 `null`（尚未读出）时**不画档位文字**，不拿默认档冒充；
 * - 自动填充状态走 [AutofillStatusChecker] 的权威 `Settings.Secure` 判据，并在 ON_RESUME 时刷新。
 *
 * 全部文案复用现有字符串 key，右侧只放一枚可点胶囊「锁与安全」直达锁设置页。
 */
@Composable
internal fun SettingsStatusHeroCard(
    viewModel: SettingsViewModel,
    onOpenUnlockMethod: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active by viewModel.activeVault.collectAsStateWithLifecycle()
    val globalTimeout by viewModel.globalVaultTimeout.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var autofillEnabled by remember { mutableStateOf(AutofillStatusChecker.check(context).systemEnabled) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                autofillEnabled = AutofillStatusChecker.check(context).systemEnabled
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val title = active?.name ?: stringResource(R.string.settings_active_vault_none)
    val lockStateText = stringResource(
        if (active?.unlocked == true) R.string.vault_status_unlocked else R.string.vault_status_locked,
    )
    val timeoutText = globalTimeout?.let { vaultTimeoutLabel(it) }
    val autofillText = stringResource(
        if (autofillEnabled) R.string.autofill_status_enabled else R.string.autofill_status_disabled,
    )

    SummaryHeroCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        if (active != null) lockStateText else null,
                        timeoutText,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SummaryPill(
                text = stringResource(R.string.lock_and_security_title),
                onClick = onOpenUnlockMethod,
                tonal = true,
            )
        }
        Text(
            text = autofillText,
            style = MaterialTheme.typography.bodySmall,
            color = if (autofillEnabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}
