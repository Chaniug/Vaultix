/*
 * Vaultix — app:ui:security
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.security

import androidx.compose.foundation.layout.padding

import io.vaultix.vaultix.ui.common.SubpageShell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.common.PasswordStrength
import io.vaultix.model.VaultItem
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.PrimaryActionButton
import io.vaultix.vaultix.ui.settings.SettingsDivider
import io.vaultix.vaultix.ui.settings.SettingsGroupCard
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import io.vaultix.vaultix.ui.common.SummaryHeroCard
import io.vaultix.vaultix.ui.common.SummaryPill
import io.vaultix.vaultix.ui.settings.SettingsGroupTitle
import io.vaultix.vaultix.ui.settings.SettingsRow
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner

/** 每个问题分组最多渲染的条目行数（防长库一次组合几百行；weakItems 已按最弱排序）。 */
private const val MAX_ROWS_PER_GROUP = 30
private const val HTTP_TOO_MANY_REQUESTS = 429

/**
 * 「密码安全中心」二级页（2026-12-24）：库统计卡片点进来落到这里。
 *
 * 结构：
 * 1. 总览大卡（库名 + 本地风险结论 + 弱密码 / 复用 / 泄露 三个数字块）；
 * 2. 泄露密码检测卡（手动点「开始匿名泄露检测」才联网走 HIBP k-anonymity，附隐私说明）；
 * 3. 四类问题条目分组（泄露命中 / 弱密码 / 重复密码 / 未填写密码），**点任意条目跳详情改密码**；
 * 4. 锁态 / 无库空态（引导先去解锁，绝不把「不知道」画成 0 风险）。
 *
 * 顶栏本身也接入了二级页顶部模糊（与本轮其它设置二级页一致）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VaultSecurityScreen(
    onBack: () -> Unit,
    /** 点击某个风险条目：跳详情页去改密码（vaultId, itemId）。 */
    onOpenItem: (vaultId: String, itemId: String) -> Unit,
    /** 空态时去解锁页。 */
    onUnlockVault: (vaultId: String) -> Unit = {},
    viewModel: VaultSecurityViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(SecurityFilter.ALL) }
    SubpageShell(
        title = stringResource(R.string.security_center_title),
        onBack = onBack,
        contentModifier = Modifier
            .padding(bottom = Spacing.xxl),
    ) {
            val report = state.report
            if (!state.isUnlocked || report == null || state.vaultId == null) {
                // 锁态 / 空态：SubpageShell 的 Column 已挂录源与滚动，这里不重复叠加。
                LockedNotice(
                    modifier = Modifier.fillMaxSize(),
                    onUnlock = state.vaultId?.let { id -> { onUnlockVault(id) } },
                )
                return@SubpageShell
            }
            SecurityHeroCard(
                report = report,
                state = state,
                filter = filter,
                onFilterChange = { filter = it },
                onStartBreach = viewModel::checkBreaches,
                onIgnore = { viewModel.setRiskIgnored(true) },
                onRestore = { viewModel.setRiskIgnored(false) },
            )
            if (!state.riskIgnored) {
                SecurityRiskSections(
                    state = state,
                    report = report,
                    filter = filter,
                    onStartBreach = viewModel::checkBreaches,
                    onOpenItem = onOpenItem,
                )
            }
    }
}

/** 未忽略风险时的风险区块；按摘要卡胶囊 filter 过滤显示。 */
@Composable
private fun SecurityRiskSections(
    state: VaultSecurityViewModel.UiState,
    report: io.vaultix.vaultix.security.VaultPasswordHealth.Report,
    filter: SecurityFilter,
    onStartBreach: () -> Unit,
    onOpenItem: (vaultId: String, itemId: String) -> Unit,
) {
    if (filter != SecurityFilter.ALL && !hasAnyItemInFilter(filter, state, report)) {
        FilterEmptyHint()
    }
    CompromisedSection(
        state = state,
        visible = isSecuritySectionVisible(filter, SecurityFilter.COMPROMISED),
        onStartBreach = onStartBreach,
        onOpenItem = onOpenItem,
    )
    WeakSection(
        vaultId = state.vaultId,
        report = report,
        visible = isSecuritySectionVisible(filter, SecurityFilter.WEAK),
        onOpenItem = onOpenItem,
    )
    ReusedSection(
        vaultId = state.vaultId,
        report = report,
        visible = isSecuritySectionVisible(filter, SecurityFilter.REUSED),
        onOpenItem = onOpenItem,
    )
    MissingSection(
        vaultId = state.vaultId,
        report = report,
        visible = isSecuritySectionVisible(filter, SecurityFilter.MISSING),
        onOpenItem = onOpenItem,
    )
}

@Composable
private fun CompromisedSection(
    state: VaultSecurityViewModel.UiState,
    visible: Boolean,
    onStartBreach: () -> Unit,
    onOpenItem: (vaultId: String, itemId: String) -> Unit,
) {
    if (!visible) return
    BreachCard(
        breach = state.breach,
        compromisedCount = state.compromisedEntries.size,
        onStart = onStartBreach,
    )
    if (state.compromisedEntries.isEmpty()) return
    SettingsGroupTitle(stringResource(R.string.security_group_compromised))
    SettingsGroupCard {
        val shown = state.compromisedEntries.take(MAX_ROWS_PER_GROUP)
        shown.forEachIndexed { index, entry ->
            if (index > 0) SettingsDivider()
            SecurityItemRow(
                item = entry.item,
                subtitle = stringResource(
                    R.string.security_item_sub_compromised_fmt,
                    displayAccount(entry.item.username),
                    entry.occurrences,
                ),
                titleError = true,
                onClick = { state.vaultId?.let { id -> onOpenItem(id, entry.item.id) } },
            )
        }
        OverflowNote(total = state.compromisedEntries.size)
    }
}

@Composable
private fun WeakSection(
    vaultId: String?,
    report: io.vaultix.vaultix.security.VaultPasswordHealth.Report,
    visible: Boolean,
    onOpenItem: (vaultId: String, itemId: String) -> Unit,
) {
    if (!visible) return
    IssueGroupSection(
        title = stringResource(R.string.security_group_weak),
        subtitle = stringResource(R.string.security_group_weak_desc),
        items = report.weakItems,
        subtitleOf = { item ->
            stringResource(
                R.string.security_item_sub_weak_fmt,
                displayAccount(item.username),
                PasswordStrength.score(item.password),
            )
        },
        onOpen = { item -> vaultId?.let { id -> onOpenItem(id, item.id) } },
    )
}

@Composable
private fun ReusedSection(
    vaultId: String?,
    report: io.vaultix.vaultix.security.VaultPasswordHealth.Report,
    visible: Boolean,
    onOpenItem: (vaultId: String, itemId: String) -> Unit,
) {
    if (!visible || report.duplicateGroups.isEmpty()) return
    SettingsGroupTitle(stringResource(R.string.security_group_reused))
    Text(
        text = stringResource(R.string.security_group_reused_desc),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
    )
    SettingsGroupCard {
        val flat = report.duplicateGroups.flatMap { group -> group.map { it to group.size } }
        val shown = flat.take(MAX_ROWS_PER_GROUP)
        shown.forEachIndexed { index, (item, groupSize) ->
            if (index > 0) SettingsDivider()
            SecurityItemRow(
                item = item,
                subtitle = stringResource(
                    R.string.security_item_sub_reused_fmt,
                    displayAccount(item.username),
                    groupSize,
                ),
                titleError = false,
                onClick = { vaultId?.let { id -> onOpenItem(id, item.id) } },
            )
        }
        OverflowNote(total = flat.size)
    }
}

@Composable
private fun MissingSection(
    vaultId: String?,
    report: io.vaultix.vaultix.security.VaultPasswordHealth.Report,
    visible: Boolean,
    onOpenItem: (vaultId: String, itemId: String) -> Unit,
) {
    if (!visible) return
    IssueGroupSection(
        title = stringResource(R.string.security_group_missing),
        subtitle = null,
        items = report.missingPasswordItems,
        subtitleOf = { item ->
            stringResource(R.string.security_item_sub_plain, displayAccount(item.username))
        },
        onOpen = { item -> vaultId?.let { id -> onOpenItem(id, item.id) } },
    )
}

private fun hasAnyItemInFilter(
    filter: SecurityFilter,
    state: VaultSecurityViewModel.UiState,
    report: io.vaultix.vaultix.security.VaultPasswordHealth.Report,
): Boolean = when (filter) {
    SecurityFilter.ALL -> true
    SecurityFilter.COMPROMISED -> state.compromisedEntries.isNotEmpty()
    SecurityFilter.WEAK -> report.weakItems.isNotEmpty()
    SecurityFilter.REUSED -> report.duplicateGroups.isNotEmpty()
    SecurityFilter.MISSING -> report.missingPasswordItems.isNotEmpty()
}

@Composable
private fun FilterEmptyHint() {
    Text(
        text = stringResource(R.string.security_filter_empty_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
    )
}

@Composable
private fun SecurityHeroCard(
    report: io.vaultix.vaultix.security.VaultPasswordHealth.Report,
    state: VaultSecurityViewModel.UiState,
    filter: SecurityFilter,
    onFilterChange: (SecurityFilter) -> Unit,
    onStartBreach: () -> Unit,
    onIgnore: () -> Unit,
    onRestore: () -> Unit,
) {
    SummaryHeroCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(
                imageVector = if (report.isLocalClean || state.riskIgnored) {
                    Icons.Filled.CheckCircle
                } else {
                    Icons.Filled.Shield
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = when {
                    state.riskIgnored -> stringResource(R.string.security_ignored_title)
                    report.isLocalClean -> stringResource(R.string.security_hero_title_clean)
                    else -> stringResource(R.string.security_hero_title_issues_fmt, report.riskItemCount)
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = stringResource(R.string.security_center_scope_fmt, state.vaultName),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = if (state.riskIgnored) {
                stringResource(R.string.security_ignored_desc)
            } else {
                stringResource(R.string.security_center_local_note)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.riskIgnored) {
            SummaryPill(
                text = stringResource(R.string.security_ignore_restore),
                onClick = onRestore,
                tonal = true,
            )
            return@SummaryHeroCard
        }
        SecurityFilterPills(
            report = report,
            state = state,
            filter = filter,
            onFilterChange = onFilterChange,
        )
        BreachQuickRow(breach = state.breach, compromisedCount = state.compromisedEntries.size, onStart = onStartBreach)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            SummaryPill(
                text = stringResource(R.string.security_ignore_action),
                onClick = onIgnore,
            )
        }
    }
}

@Composable
private fun SecurityFilterPills(
    report: io.vaultix.vaultix.security.VaultPasswordHealth.Report,
    state: VaultSecurityViewModel.UiState,
    filter: SecurityFilter,
    onFilterChange: (SecurityFilter) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        FilterChipItem(
            label = stringResource(R.string.security_hero_metric_weak),
            count = report.weakItems.size.toString(),
            selected = filter == SecurityFilter.WEAK,
            onClick = { onFilterChange(nextSecurityFilter(filter, SecurityFilter.WEAK)) },
        )
        FilterChipItem(
            label = stringResource(R.string.security_hero_metric_reused),
            count = report.reusedItemCount.toString(),
            selected = filter == SecurityFilter.REUSED,
            onClick = { onFilterChange(nextSecurityFilter(filter, SecurityFilter.REUSED)) },
        )
        if (report.missingPasswordItems.isNotEmpty() || filter == SecurityFilter.MISSING) {
            FilterChipItem(
                label = stringResource(R.string.security_group_missing),
                count = report.missingPasswordItems.size.toString(),
                selected = filter == SecurityFilter.MISSING,
                onClick = { onFilterChange(nextSecurityFilter(filter, SecurityFilter.MISSING)) },
            )
        }
        if (state.compromisedEntries.isNotEmpty() || filter == SecurityFilter.COMPROMISED) {
            FilterChipItem(
                label = stringResource(R.string.security_hero_metric_breach),
                count = state.compromisedEntries.size.toString(),
                selected = filter == SecurityFilter.COMPROMISED,
                onClick = { onFilterChange(nextSecurityFilter(filter, SecurityFilter.COMPROMISED)) },
            )
        }
    }
}

@Composable
private fun FilterChipItem(label: String, count: String, selected: Boolean, onClick: () -> Unit) {
    SummaryPill(text = "$label $count", selected = selected, tonal = !selected, onClick = onClick)
}

@Composable
private fun BreachQuickRow(
    breach: VaultSecurityViewModel.BreachState,
    compromisedCount: Int,
    onStart: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = when (breach.status) {
                VaultSecurityViewModel.BreachStatus.RUNNING -> stringResource(
                    R.string.security_breach_running_fmt,
                    breach.done,
                    breach.total,
                )
                VaultSecurityViewModel.BreachStatus.DONE -> if (compromisedCount == 0) {
                    stringResource(R.string.security_breach_done_clean_fmt, breach.total)
                } else {
                    stringResource(R.string.security_breach_done_hit_fmt, compromisedCount)
                }
                VaultSecurityViewModel.BreachStatus.FAILED -> breachErrorText(breach.errorHttpCode)
                VaultSecurityViewModel.BreachStatus.IDLE -> stringResource(R.string.security_breach_not_checked)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        SummaryPill(
            text = stringResource(
                if (breach.status == VaultSecurityViewModel.BreachStatus.DONE ||
                    breach.status == VaultSecurityViewModel.BreachStatus.FAILED
                ) {
                    R.string.security_breach_btn_retry_short
                } else {
                    R.string.security_breach_btn_start_short
                },
            ),
            selected = breach.status == VaultSecurityViewModel.BreachStatus.IDLE,
            tonal = breach.status != VaultSecurityViewModel.BreachStatus.IDLE,
            enabled = breach.status != VaultSecurityViewModel.BreachStatus.RUNNING,
            onClick = onStart,
        )
    }
}

@Composable
private fun HeroMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BreachCard(
    breach: VaultSecurityViewModel.BreachState,
    compromisedCount: Int,
    onStart: () -> Unit,
) {
    SettingsGroupTitle(stringResource(R.string.security_breach_title))
    SettingsGroupCard {
        Column(modifier = Modifier.padding(Spacing.lg)) {
            Text(
                text = stringResource(R.string.security_breach_desc_idle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SpacerGap()
            when (breach.status) {
                VaultSecurityViewModel.BreachStatus.DONE -> {
                    BreachResultText(
                        clean = compromisedCount == 0,
                        text = if (compromisedCount == 0) {
                            stringResource(R.string.security_breach_done_clean_fmt, breach.total)
                        } else {
                            stringResource(R.string.security_breach_done_hit_fmt, compromisedCount)
                        },
                    )
                    SpacerGap()
                }
                VaultSecurityViewModel.BreachStatus.FAILED -> {
                    BreachResultText(clean = false, text = breachErrorText(breach.errorHttpCode))
                    SpacerGap()
                }
                else -> Unit
            }
            PrimaryActionButton(
                text = when (breach.status) {
                    VaultSecurityViewModel.BreachStatus.DONE,
                    VaultSecurityViewModel.BreachStatus.FAILED,
                    -> stringResource(R.string.security_breach_btn_retry)
                    else -> stringResource(R.string.security_breach_btn_start)
                },
                onClick = onStart,
                busy = breach.status == VaultSecurityViewModel.BreachStatus.RUNNING,
                busyText = stringResource(
                    R.string.security_breach_running_fmt,
                    breach.done,
                    breach.total,
                ),
                icon = Icons.Filled.Security,
            )
        }
    }
}

@Composable
private fun BreachResultText(clean: Boolean, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Icon(
            imageVector = if (clean) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (clean) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(UiSize.InlineIcon),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun breachErrorText(httpCode: Int?): String = when {
    httpCode == HTTP_TOO_MANY_REQUESTS -> stringResource(R.string.security_breach_error_rate_limit)
    httpCode == null || httpCode < 0 -> stringResource(R.string.security_breach_error_network)
    else -> stringResource(R.string.security_breach_error_http_fmt, httpCode)
}

@Composable
private fun IssueGroupSection(
    title: String,
    subtitle: String?,
    items: List<VaultItem>,
    subtitleOf: @Composable (VaultItem) -> String,
    onOpen: (VaultItem) -> Unit,
) {
    if (items.isEmpty()) return
    SettingsGroupTitle(title)
    if (subtitle != null) {
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        )
    }
    SettingsGroupCard {
        val shown = items.take(MAX_ROWS_PER_GROUP)
        shown.forEachIndexed { index, item ->
            if (index > 0) SettingsDivider()
            SecurityItemRow(
                item = item,
                subtitle = subtitleOf(item),
                titleError = false,
                onClick = { onOpen(item) },
            )
        }
        OverflowNote(total = items.size)
    }
}

@Composable
private fun SecurityItemRow(
    item: VaultItem,
    subtitle: String,
    titleError: Boolean,
    onClick: () -> Unit,
) {
    SettingsRow(
        icon = {
            Icon(
                imageVector = if (titleError) Icons.Filled.Warning else Icons.Filled.Key,
                contentDescription = null,
                tint = if (titleError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        },
        title = item.title.ifBlank { stringResource(R.string.security_item_untitled) },
        subtitle = subtitle,
        onClick = onClick,
        trailing = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

@Composable
private fun OverflowNote(total: Int) {
    if (total > MAX_ROWS_PER_GROUP) {
        Text(
            text = stringResource(
                R.string.security_more_items_fmt,
                MAX_ROWS_PER_GROUP,
                total - MAX_ROWS_PER_GROUP,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(Spacing.lg),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LockedNotice(modifier: Modifier, onUnlock: (() -> Unit)?) {
    Column(
        modifier = modifier.padding(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            modifier = Modifier.size(UiSize.InlineIcon),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(R.string.security_center_locked_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.security_center_locked_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onUnlock != null) {
            PrimaryActionButton(
                text = stringResource(R.string.security_center_action_unlock),
                onClick = onUnlock,
            )
        }
    }
}

@Composable
private fun displayAccount(username: String): String =
    if (username.isBlank()) stringResource(R.string.security_no_username) else username

@Composable
private fun SpacerGap() {
    Spacer(modifier = Modifier.height(Spacing.md))
}
