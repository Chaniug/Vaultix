package io.vaultix.vaultix.ui.unlock

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.error.unlockErrorText
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * `N1` 连体 Split Button 默认解锁屏（定稿 §8）：
 * 上方单层 squircle 品牌徽标（无圆饼叠放），下方连体钮（左片指纹主按钮 + 右片恒定菜单）。
 */
@Composable
internal fun DoorLockDefaultPane(
    state: UnlockViewModel.UiState,
    onStartFingerprint: () -> Unit,
    onSelectPane: (DoorPane) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 品牌徽记：与桌面自适应图标同源（深海军蓝底板 + 折纸 V 前景，含背景色墨阱），
        // 替代通用盾牌占位。固定品牌配色不随主题漂移，浅/深色背景上对比度均稳定。
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colorResource(R.color.ic_launcher_background)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(80.dp),
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = stringResource(R.string.door_unlock_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = stringResource(R.string.door_unlock_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(48.dp))

        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp),
            horizontalArrangement = Arrangement.spacedBy(SplitGap),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clip(DoorLeftShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(enabled = !state.submitting, onClick = onStartFingerprint),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Fingerprint,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = stringResource(R.string.door_unlock_fingerprint),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.titleSmall,
                )
            }

            Box {
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(56.dp)
                        .clip(DoorRightShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable { menuOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.ArrowDropDown,
                        contentDescription = stringResource(R.string.door_unlock_more_methods),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                DoorLockMenu(
                    expanded = menuOpen,
                    onDismiss = { menuOpen = false },
                    state = state,
                    onSelectPane = onSelectPane,
                )
            }
        }

        unlockErrorText(state.error)?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = Spacing.md),
            )
        }
    }
}

private val SplitGap = 3.dp
private val DoorLeftShape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 6.dp, bottomEnd = 6.dp)
private val DoorRightShape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 28.dp, bottomEnd = 28.dp)

@Composable
private fun DoorLockMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    state: UnlockViewModel.UiState,
    onSelectPane: (DoorPane) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (state.pinUnlockAvailable) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.pin_unlock_enter)) },
                onClick = {
                    onDismiss()
                    onSelectPane(DoorPane.PinSlots)
                },
            )
        }
        if (state.passLockEnabled) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.pass_lock_title)) },
                onClick = {
                    onDismiss()
                    onSelectPane(DoorPane.Passphrase)
                },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.door_unlock_master_password)) },
            onClick = {
                onDismiss()
                onSelectPane(DoorPane.MasterPassword)
            },
        )
    }
}
