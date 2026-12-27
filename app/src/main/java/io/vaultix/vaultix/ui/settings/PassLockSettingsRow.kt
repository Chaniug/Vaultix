package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Password
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.DialogOutlinedActionButton
import io.vaultix.vaultix.ui.common.DialogTextButton
import io.vaultix.vaultix.ui.common.PrimaryActionButton
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * 「密码解锁」独立行（`2A` 三行之一）：开关管启停、点行管修改/开启。
 */
@Composable
fun PassLockSettingsRow(
    viewModel: PassLockSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SettingsRow(
        icon = { Icon(Icons.Filled.Password, contentDescription = null) },
        title = stringResource(R.string.pass_lock_title),
        subtitle = when {
            !state.loaded -> null
            state.enabled -> stringResource(R.string.pass_lock_summary_on)
            else -> stringResource(R.string.pass_lock_summary_off)
        },
        trailing = {
            SettingsSwitch(
                value = if (state.loaded) state.enabled else null,
                onCheckedChange = { viewModel.onSwitchToggle() },
            )
        },
        onClick = viewModel::onRowClick,
    )
}

/** 「密码解锁」的设置弹窗宿主（开启 / 修改 / 修改完成确认）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PassLockSettingsHost(
    viewModel: PassLockSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    state.dialog?.let { dialog ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDialog,
            title = {
                val titleRes = if (dialog.isChange) R.string.pass_lock_change_title else R.string.pass_lock_enroll_title
                Text(stringResource(titleRes))
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.pass_lock_input_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Spacing.md))
                    if (dialog.isChange) {
                        PassInputField(
                            value = dialog.old,
                            label = stringResource(R.string.pass_lock_field_current),
                            onChange = viewModel::onOldChange,
                        )
                        Spacer(Modifier.height(Spacing.md))
                    }
                    PassInputField(
                        value = dialog.pass,
                        label = stringResource(R.string.pass_lock_field_new),
                        onChange = viewModel::onPassChange,
                    )
                    Spacer(Modifier.height(Spacing.md))
                    PassInputField(
                        value = dialog.confirm,
                        label = stringResource(R.string.pass_lock_field_confirm),
                        onChange = viewModel::onConfirmChange,
                    )
                    val errorText = dialog.errorRes?.let { res ->
                        if (dialog.errorArg != null) stringResource(res, dialog.errorArg) else stringResource(res)
                    } ?: dialog.errorDetail
                    errorText?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = Spacing.sm),
                        )
                    }
                }
            },
            confirmButton = {
                PrimaryActionButton(
                    text = stringResource(R.string.action_continue),
                    onClick = viewModel::submit,
                    enabled = !dialog.submitting,
                    busy = dialog.submitting,
                    fillMaxWidth = false,
                )
            },
            dismissButton = {
                DialogOutlinedActionButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = viewModel::dismissDialog,
                )
            },
        )
    }
    if (state.changeDone) {
        AlertDialog(
            onDismissRequest = viewModel::dismissChangeDone,
            title = { Text(stringResource(R.string.pass_lock_change_done_title)) },
            text = { Text(stringResource(R.string.pass_lock_change_done_body)) },
            confirmButton = {
                DialogTextButton(
                    text = stringResource(R.string.action_continue),
                    onClick = viewModel::dismissChangeDone,
                )
            },
        )
    }
}

@Composable
private fun PassInputField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
}
