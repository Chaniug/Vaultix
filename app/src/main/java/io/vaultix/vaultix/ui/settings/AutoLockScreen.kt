/*
 * Vaultix — app:ui:settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.datastore.VaultTimeout
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.SubpageShell
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * 「自动锁定」独立二级设置页（用户 2026-12-28 拍板 C1 方案：全胶囊流 + 内嵌门禁一体卡）。
 *
 * - 替代原 `AutoLockDialog`（弹窗套弹窗、取消/完成文案横跳全部取消）；
 * - **即选即生效并留在本页**：顶部摘要卡实时更新，按顶栏返回回到「密码库与解锁」；
 * - 「进入 App 时仍需验证」只在选中「从不」时出现并紧贴从不分组底部（归属关系一目了然）；
 * - 自定义分钟在本页内就地展开输入 + 快捷分钟胶囊，绝不弹二级弹窗；
 * - 配色全部读主题角色（`primary` / `primaryContainer` / `surfaceContainerLow`），切紫色主题自动跟随。
 */
@Composable
fun AutoLockScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val globalTimeout by viewModel.globalVaultTimeout.collectAsStateWithLifecycle()
    val viewGateEnabled by viewModel.autoViewGateOnNever.collectAsStateWithLifecycle()
    SubpageShell(
        title = stringResource(R.string.setting_auto_lock),
        onBack = onBack,
        contentModifier = Modifier.padding(bottom = Spacing.xxl),
    ) {
        AutoLockScreenContent(
            current = globalTimeout ?: VaultTimeout.DEFAULT,
            viewGateEnabled = viewGateEnabled,
            onSelect = viewModel::setGlobalVaultTimeout,
            onViewGateChange = viewModel::setAutoViewGateOnNever,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AutoLockScreenContent(
    current: VaultTimeout,
    viewGateEnabled: Boolean?,
    onSelect: (VaultTimeout) -> Unit,
    onViewGateChange: (Boolean) -> Unit,
) {
    var customExpanded by rememberSaveable { mutableStateOf(current is VaultTimeout.Custom) }

    AutoLockHeroCard(current = current, viewGateEnabled = viewGateEnabled)

    SettingsGroupTitle(stringResource(R.string.auto_lock_group_timed))
    SectionCapsuleCard {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CapsuleGap),
            verticalArrangement = Arrangement.spacedBy(CapsuleGap),
        ) {
            AutoLockScreenLogic.TIMED_PILL_TIMEOUTS.forEach { timeout ->
                TimeoutOptionPill(
                    label = timeoutPillLabel(timeout),
                    icon = timeoutPillIcon(timeout),
                    selected = timeout == current,
                    onClick = {
                        customExpanded = false
                        onSelect(timeout)
                    },
                )
            }
        }
        if (current == VaultTimeout.Never) {
            NeverGateInlineCard(viewGateEnabled = viewGateEnabled, onViewGateChange = onViewGateChange)
        }
    }

    SettingsGroupTitle(stringResource(R.string.auto_lock_group_condition))
    SectionCapsuleCard {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CapsuleGap),
            verticalArrangement = Arrangement.spacedBy(CapsuleGap),
        ) {
            AutoLockScreenLogic.CONDITION_PILL_TIMEOUTS.forEach { timeout ->
                TimeoutOptionPill(
                    label = timeoutPillLabel(timeout),
                    icon = timeoutPillIcon(timeout),
                    selected = timeout == current,
                    onClick = {
                        customExpanded = false
                        onSelect(timeout)
                    },
                )
            }
            val isCustom = current is VaultTimeout.Custom
            TimeoutOptionPill(
                label = customPillLabel(isCustom, current),
                icon = Icons.Filled.Edit,
                selected = isCustom,
                onClick = {
                    if (isCustom) {
                        customExpanded = true
                    } else {
                        customExpanded = true
                        onSelect(VaultTimeout.Custom(initialCustomMinutes(current)))
                    }
                },
            )
        }

        val showCustomPanel = customExpanded || current is VaultTimeout.Custom
        if (showCustomPanel) {
            CustomMinutesInlinePanel(
                initialMinutes = (current as? VaultTimeout.Custom)?.vaultTimeoutInMinutes ?: DEFAULT_CUSTOM_MINUTES,
                onApply = { minutes -> onSelect(VaultTimeout.Custom(minutes)) },
            )
        }
        if (current == VaultTimeout.OnSystemLock) {
            Text(
                text = stringResource(R.string.auto_lock_on_system_lock_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.sm, start = Spacing.xs, end = Spacing.xs),
            )
        }
    }

    Text(
        text = stringResource(R.string.auto_lock_page_footer),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
    )
}

@Composable
private fun AutoLockHeroCard(current: VaultTimeout, viewGateEnabled: Boolean?) {
    val spec = AutoLockScreenLogic.summarySpec(current, viewGateEnabled)
    val title = if (spec.formatTitleWithLabel) {
        stringResource(R.string.auto_lock_summary_timed_fmt, vaultTimeoutLabel(current))
    } else {
        stringResource(spec.titleRes)
    }
    val heroIcon = when {
        current != VaultTimeout.Never -> Icons.Filled.Schedule
        viewGateEnabled == true -> Icons.Filled.Shield
        else -> Icons.Filled.AllInclusive
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg)
            .padding(top = Spacing.sm),
        shape = RoundedCornerShape(HeroCorner),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(HeroIconBoxSize)
                    .clip(RoundedCornerShape(HeroIconCorner))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(heroIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.auto_lock_summary_kicker),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    text = stringResource(spec.subtitleRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
        }
    }
}

@Composable
private fun SectionCapsuleCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
        shape = RoundedCornerShape(SectionCorner),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(Spacing.md + 2.dp)) {
            content()
        }
    }
}

@Composable
private fun NeverGateInlineCard(viewGateEnabled: Boolean?, onViewGateChange: (Boolean) -> Unit) {
    val enabled = viewGateEnabled != null
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
        shape = RoundedCornerShape(InnerCardCorner),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(InnerCardCorner))
                .clickable(enabled = enabled) { onViewGateChange(viewGateEnabled != true) }
                .heightIn(min = 64.dp)
                .padding(start = Spacing.md, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(Spacing.sm + 2.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.auto_view_gate_title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Text(
                    text = stringResource(R.string.auto_view_gate_desc_short),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            SettingsSwitch(value = viewGateEnabled, onCheckedChange = onViewGateChange, enabled = enabled)
        }
    }
}

@Composable
private fun CustomMinutesInlinePanel(initialMinutes: Int, onApply: (Int) -> Unit) {
    var draft by remember(initialMinutes) { mutableStateOf(initialMinutes.toString()) }
    var invalid by remember(initialMinutes) { mutableStateOf(false) }
    val apply: () -> Unit = {
        val value = AutoLockScreenLogic.parseCustomMinutes(draft)
        if (value == null) {
            invalid = true
        } else {
            invalid = false
            onApply(value)
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
        shape = RoundedCornerShape(InnerCardCorner),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = AutoLockScreenLogic.sanitizeCustomInput(it)
                        invalid = false
                    },
                    singleLine = true,
                    isError = invalid,
                    suffix = { Text(stringResource(R.string.auto_lock_minutes_unit)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { apply() }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Spacing.sm))
                Button(
                    onClick = apply,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.auto_lock_custom_apply), fontWeight = FontWeight.SemiBold)
                }
            }
            if (invalid) {
                Text(
                    text = stringResource(R.string.auto_lock_custom_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
            Row(
                modifier = Modifier.padding(top = Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                AutoLockScreenLogic.QUICK_CUSTOM_MINUTES.forEach { minutes ->
                    Text(
                        text = stringResource(R.string.auto_lock_custom_quick_fmt, minutes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(percent = 50))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable {
                                invalid = false
                                onApply(minutes)
                            }
                            .padding(horizontal = Spacing.sm + 2.dp, vertical = Spacing.xs),
                    )
                }
            }
        }
    }
}

@Composable
private fun TimeoutOptionPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg: Color = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val fg: Color = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .widthIn(min = PillMinWidth)
            .clip(RoundedCornerShape(PillCorner))
            .background(bg)
            .semantics(mergeDescendants = true) { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = if (selected) Icons.Filled.Check else icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(PillIconSize),
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun customPillLabel(isCustom: Boolean, current: VaultTimeout): String =
    if (isCustom) vaultTimeoutLabel(current) else stringResource(R.string.auto_lock_custom_minutes_label)

private fun initialCustomMinutes(current: VaultTimeout): Int =
    (current as? VaultTimeout.Custom)?.vaultTimeoutInMinutes ?: DEFAULT_CUSTOM_MINUTES

@Composable
private fun timeoutPillLabel(timeout: VaultTimeout): String = if (timeout == VaultTimeout.Immediately) {
    stringResource(R.string.auto_lock_pill_immediate)
} else {
    vaultTimeoutLabel(timeout)
}

private fun timeoutPillIcon(timeout: VaultTimeout): ImageVector = when (timeout) {
    VaultTimeout.Immediately -> Icons.Filled.Timer
    VaultTimeout.OnSystemLock -> Icons.Filled.Lock
    VaultTimeout.OnAppRestart -> Icons.Filled.Refresh
    VaultTimeout.Never -> Icons.Filled.AllInclusive
    else -> Icons.Filled.Schedule
}

private const val DEFAULT_CUSTOM_MINUTES = 15
private val HeroCorner = 24.dp
private val HeroIconBoxSize = 48.dp
private val HeroIconCorner = 15.dp
private val SectionCorner = 22.dp
private val InnerCardCorner = 16.dp
private val CapsuleGap = 8.dp
private val PillMinWidth = 78.dp
private val PillCorner = 12.dp
private val PillIconSize = 16.dp
