/*
 * Vaultix — app:ui:security
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import io.vaultix.vaultix.ui.glass.rememberSubpageTopBlur
import io.vaultix.vaultix.ui.glass.subpageTopBarBackground
import io.vaultix.vaultix.ui.glass.subpageTopBarColors
import io.vaultix.vaultix.ui.glass.subpageTopBlurSource
import io.vaultix.vaultix.ui.glass.topBarContentPadding
import io.vaultix.vaultix.ui.settings.SettingsDivider
import io.vaultix.vaultix.ui.settings.SettingsGroupCard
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
@OptIn(ExperimentalMaterial3Api::class)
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
    val topBlur = rememberSubpageTopBlur()

    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.subpageTopBarBackground(topBlur),
                colors = subpageTopBarColors(topBlur),
                title = { Text(stringResource(R.string.security_center_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        val report = state.report
        if (!state.isUnlocked || report == null || state.vaultId == null) {
            LockedNotice(
                modifier = Modifier
                    .fillMaxSize()
                    .subpageTopBlurSource(topBlur)
                    .verticalScroll(rememberScrollState())
                    .padding(topBarContentPadding(padding)),
                onUnlock = state.vaultId?.let { id -> { onUnlockVault(id) } },
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .subpageTopBlurSource(topBlur)
                .verticalScroll(rememberScrollState())
                .padding(topBarContentPadding(padding))
                .padding(bottom = Spacing.xxl),
        ) {
            SecurityHeroCard(
                vaultName = state.vaultName,
                report = report,
                state = state,
                onIgnore = { viewModel.setRiskIgnored(true) },
                onRestore = { viewModel.setRiskIgnored(false) },
            )
            if (!state.riskIgnored) {
                SecurityRiskSections(
                    state = state,
                    report = report,
                    onStartBreach = viewModel::checkBreaches,
                    onOpenItem = onOpenItem,
                )
            }
        }
    }
}

/** 未忽略风险时的全部风险区块；忽略后整块不渲染，避免继续提示弱密码 / 复用 / 泄露。 */
@Composable
private fun SecurityRiskSections(
    state: VaultSecurityViewModel.UiState,
    report: io.vaultix.vaultix.security.VaultPasswordHealth.Report,
    onStartBreach: () -> Unit,
    onOpenItem: (vaultId: String, itemId: String) -> Unit,
) {
    BreachCard(
        breach = state.breach,
        compromisedCount = state.compromisedEntries.size,
        onStart = onStartBreach,
    )
    if (state.compromisedEntries.isNotEmpty()) {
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
        onOpen = { item -> state.vaultId?.let { id -> onOpenItem(id, item.id) } },
    )
    if (report.duplicateGroups.isNotEmpty()) {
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
                    onClick = { state.vaultId?.let { id -> onOpenItem(id, item.id) } },
                )
            }
            OverflowNote(total = flat.size)
        }
    }
    IssueGroupSection(
        title = stringResource(R.string.security_group_missing),
        subtitle = null,
        items = report.missingPasswordItems,
        subtitleOf = { item ->
            stringResource(R.string.security_item_sub_plain, displayAccount(item.username))
        },
        onOpen = { item -> state.vaultId?.let { id -> onOpenItem(id, item.id) } },
    )
}

@Composable
private fun SecurityHeroCard(
    vaultName: String,
    report: io.vaultix.vaultix.security.VaultPasswordHealth.Report,
    state: VaultSecurityViewModel.UiState,
    onIgnore: () -> Unit,
    onRestore: () -> Unit,
) {
    // 忽略态一律转绿（primaryContainer），不再用 errorContainer 提醒风险。
    val clean = report.isLocalClean || state.riskIgnored
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        shape = VaultixCorner.Panel,
        colors = CardDefaults.cardColors(
            containerColor = if (clean) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
            },
        ),
    ) {
        Column(modifier = Modifier.padding(Spacing.lg)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(
                    imageVector = if (clean) Icons.Filled.CheckCircle else Icons.Filled.Shield,
                    contentDescription = null,
                    tint = if (clean) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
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
                text = stringResource(R.string.security_center_scope_fmt, vaultName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            Text(
                text = if (state.riskIgnored) {
                    stringResource(R.string.security_ignored_desc)
                } else {
                    stringResource(R.string.security_center_local_note)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            if (state.riskIgnored) {
                SpacerGap()
                OutlinedButton(onClick = onRestore) {
                    Text(stringResource(R.string.security_ignore_restore))
                }
                return@Column
            }
            SpacerGap()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                HeroMetric(
                    label = stringResource(R.string.security_hero_metric_weak),
                    value = report.weakItems.size.toString(),
                    modifier = Modifier.weight(1f),
                )
                HeroMetric(
                    label = stringResource(R.string.security_hero_metric_reused),
                    value = report.reusedItemCount.toString(),
                    modifier = Modifier.weight(1f),
                )
                HeroMetric(
                    label = stringResource(R.string.security_hero_metric_breach),
                    value = if (state.breach.status == VaultSecurityViewModel.BreachStatus.DONE) {
                        state.compromisedEntries.size.toString()
                    } else {
                        stringResource(R.string.security_hero_breach_untested)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedButton(onClick = onIgnore) {
                Text(stringResource(R.string.security_ignore_action))
            }
        }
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
