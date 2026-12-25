/*
 * Vaultix — app:ui · passkeys
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.passkeys

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.vaultix.vaultix.R
import io.vaultix.vaultix.passkey.PasskeyCredentialIdRepair
import io.vaultix.vaultix.ui.common.DialogTextButton
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * 「修复凭证 ID」对话框（2026-12-25）。
 *
 * 用于修正 KeePassXC 导入 Bitwarden JSON 时被写成 null UUID 的 `credentialId`
 * （keepassxc#13667：非 UUID 的 `b64.` 形态被转成 `AAAAAAAAAAAAAAAAAAAAAA`，见
 * [PasskeyCredentialIdRepair]）。该损坏不可逆 —— 原字节已丢，只能让用户从 Bitwarden
 * 导出 JSON 里把原始 `credentialId` 粘回来。
 *
 * 输入框接受 `b64.<base64url>` / UUID 文本 / 裸 base64url（含标准 base64），
 * 保存前由 [PasskeyCredentialIdRepair.parseUserInput] 归一为无填充 base64url；
 * 仍是占位值 / 解不出来时实时报错并禁用保存。
 *
 * 损坏的条目预填空串（不预填 `AAAA…`，否则用户容易误点保存）。
 */
@Composable
internal fun EditPasskeyCredentialIdDialog(
    row: PasskeyRow,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val initial = if (row.isCredentialIdDamaged) "" else row.credential.credentialId
    var input by remember(row.key) { mutableStateOf(initial) }
    val parsed = remember(input) { PasskeyCredentialIdRepair.parseUserInput(input) }
    val errorRes = credentialIdInputErrorRes(parsed)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.passkey_edit_credential_id_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.passkey_edit_credential_id_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Spacing.sm))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(stringResource(R.string.passkey_field_credential_id)) },
                    placeholder = { Text(stringResource(R.string.passkey_edit_credential_id_placeholder)) },
                    singleLine = true,
                    isError = errorRes != null,
                    supportingText = errorRes?.let { res ->
                        { Text(stringResource(res)) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (row.isCredentialIdDamaged) {
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        text = stringResource(R.string.passkey_credential_id_damaged_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            DialogTextButton(
                text = stringResource(R.string.action_save),
                enabled = parsed is PasskeyCredentialIdRepair.Parsed.Ok,
                onClick = {
                    val ok = parsed as? PasskeyCredentialIdRepair.Parsed.Ok ?: return@DialogTextButton
                    onConfirm(ok.value)
                    onDismiss()
                },
            )
        },
        dismissButton = {
            DialogTextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
            )
        },
    )
}

/** 把解析错误映射成文案资源；空输入不算错（只是保存按钮禁用）。 */
private fun credentialIdInputErrorRes(parsed: PasskeyCredentialIdRepair.Parsed): Int? =
    when (parsed) {
        is PasskeyCredentialIdRepair.Parsed.Ok -> null
        PasskeyCredentialIdRepair.Parsed.Empty -> null
        PasskeyCredentialIdRepair.Parsed.StillNullUuid ->
            R.string.passkey_edit_credential_id_error_placeholder
        PasskeyCredentialIdRepair.Parsed.NotCredentialId ->
            R.string.passkey_edit_credential_id_error_invalid
    }
