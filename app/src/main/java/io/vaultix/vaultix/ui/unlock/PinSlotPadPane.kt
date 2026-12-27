package io.vaultix.vaultix.ui.unlock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.vaultix.domain.PIN_MIN_LENGTH
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * `N4` 六槽光标盘 + 无框数字键盘（定稿 §8）。
 * 满 6 位自动提交；错误只用颜色与文字反馈，严禁抖动/弹簧动画（8.13 门禁）。
 */
@Composable
internal fun PinSlotPadPane(
    state: UnlockViewModel.UiState,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onSwitchToPass: () -> Unit,
    onSwitchToMasterPassword: () -> Unit,
    onCollapse: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.pin_field_new),
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.fingerprintLockEnabled) {
                TextButton(onClick = onCollapse, enabled = !state.pinSubmitting) {
                    Text(stringResource(R.string.door_unlock_collapse))
                }
            }
        }

        Spacer(Modifier.height(Spacing.xl))
        PinSlotRow(filled = state.pinLength, hasError = state.pinError != null)
        Spacer(Modifier.height(Spacing.md))

        state.pinError?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.height(Spacing.lg))
        BorderlessNumericPad(
            enabled = !state.pinSubmitting,
            onDigit = onDigit,
            onBackspace = onBackspace,
            showPassSwitch = state.passLockEnabled,
            onSwitchToPass = onSwitchToPass,
        )
        TextButton(onClick = onSwitchToMasterPassword, enabled = !state.pinSubmitting) {
            Text(stringResource(R.string.door_unlock_master_password))
        }
    }
}

@Composable
private fun PinSlotRow(filled: Int, hasError: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        for (index in 0 until PIN_MIN_LENGTH) {
            val active = index == filled && filled < PIN_MIN_LENGTH
            val borderColor = when {
                hasError -> MaterialTheme.colorScheme.error
                active -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant
            }
            Box(
                modifier = Modifier
                    .width(32.dp)
                    .height(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = if (active) 1.5.dp else 1.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(10.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (index < filled) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            ),
                    )
                } else if (active) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 6.dp)
                            .width(12.dp)
                            .height(2.dp)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}

@Composable
private fun BorderlessNumericPad(
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    showPassSwitch: Boolean,
    onSwitchToPass: () -> Unit,
) {
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        rows.forEach { rowDigits ->
            Row(modifier = Modifier.fillMaxWidth()) {
                rowDigits.forEach { digit ->
                    PadCell(modifier = Modifier.weight(1f), enabled = enabled, onClick = { onDigit(digit) }) {
                        Text(digit.toString(), fontSize = 24.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (showPassSwitch) {
                PadCell(modifier = Modifier.weight(1f), enabled = enabled, onClick = onSwitchToPass) {
                    Text(
                        text = stringResource(R.string.door_unlock_use_password_short),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            PadCell(modifier = Modifier.weight(1f), enabled = enabled, onClick = { onDigit('0') }) {
                Text("0", fontSize = 24.sp, fontWeight = FontWeight.Medium)
            }
            PadCell(modifier = Modifier.weight(1f), enabled = enabled, onClick = onBackspace) {
                Icon(
                        Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = stringResource(R.string.door_unlock_backspace_desc),
                    )
            }
        }
    }
}

@Composable
private fun PadCell(
    modifier: Modifier = Modifier,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = { content() },
    )
}
