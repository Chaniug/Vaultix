package io.vaultix.vaultix.ui.unlock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.PrimaryActionButton
import io.vaultix.vaultix.ui.common.passwordTransformation
import io.vaultix.vaultix.ui.theme.Spacing

/** 密码门锁输入面板（字母数字口令，系统键盘，不自动提交）。 */
@Composable
internal fun PassLockInputPane(
    state: UnlockViewModel.UiState,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onSwitchToPin: () -> Unit,
    onSwitchToMasterPassword: () -> Unit,
    onCollapse: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(state.passLength) {
        if (state.passLength == 0 && text.isNotEmpty()) text = ""
    }

    Column(modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.pass_lock_title),
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.fingerprintLockEnabled) {
                TextButton(onClick = onCollapse, enabled = !state.passSubmitting) {
                    Text(stringResource(R.string.door_unlock_collapse))
                }
            }
        }
        Spacer(Modifier.height(Spacing.md))
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                onInputChange(it)
            },
            label = { Text(stringResource(R.string.pass_lock_input_label)) },
            singleLine = true,
            visualTransformation = passwordTransformation(visible),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (!state.passSubmitting && text.isNotBlank()) onSubmit()
            }),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = null,
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        state.passError?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        PrimaryActionButton(
            text = stringResource(R.string.unlock_submit),
            onClick = {
                text = ""
                onSubmit()
            },
            enabled = state.passLength > 0,
            busy = state.passSubmitting,
        )
        TextButton(
            onClick = onSwitchToMasterPassword,
            enabled = !state.passSubmitting,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text(stringResource(R.string.door_unlock_master_password))
        }
        if (state.pinUnlockAvailable) {
            TextButton(
                onClick = {
                    text = ""
                    onSwitchToPin()
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text(stringResource(R.string.door_unlock_switch_to_pin))
            }
        }
    }
}
