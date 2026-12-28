/*
 * Vaultix — app:ui · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 信息架构（对齐 Bastion「设置 → 自动填充」二级页 AutofillSettingsV2Screen）
 *
 * Bastion 的自动填充设置是一个**独立的二级页**，页内先给一张**三态状态卡**
 * （未启用 errorContainer / 需注意 tertiaryContainer / 正常 primaryContainer），再按
 * SectionCard 分组（系统设置 / 填充行为 / 验证器 / 保存行为 / 黑名单…）。Vaultix 原先把
 * 这些项平铺在设置首页，且**没有状态卡**——用户无法一眼看出「到底是没启用，还是启用了
 * 但填不出来」。本页按 Bastion 的结构补齐：
 *
 * - 顶部状态卡（三态，可刷新）
 * - 系统设置：系统自动填充服务
 * - 通行密钥：凭据提供商状态 + 已保存数量（Android 14+ 才显示）
 * - 填充行为：严格匹配 / 允许子域名匹配 / 快速填充磁贴
 * - 验证器：填充后自动复制验证码
 * - 保存行为：登录成功后是否询问保存
 * - 其他：权限管理
 *
 * 未搬运 Bastion 的「黑名单 / 屏蔽字段 / 智能标题 / 通知时长 / 密码建议 / 诊断」等分组
 * ——Vaultix 没有对应能力，搬过来只会是点不动的假开关。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.layout.padding

import io.vaultix.vaultix.ui.common.SubpageShell

import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.vaultix.R
import io.vaultix.vaultix.autofill.shortcut.AutofillTileService
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner
import io.vaultix.vaultix.util.AutofillStatus
import io.vaultix.vaultix.util.AutofillStatusChecker

/**
 * 自动填充二级设置页（设置首页「自动填充」入口进入，也是系统凭据设置的落地页）。
 *
 * 状态每次回前台刷新（跳系统设置开启后返回要能立刻看到变化），顶栏另有手动刷新。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutofillSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val savePrompt by viewModel.autofillSavePrompt.collectAsStateWithLifecycle()
    val autoCopyTotp by viewModel.autoCopyTotp.collectAsStateWithLifecycle()
    val copyNextOnExpiring by viewModel.totpCopyNextOnExpiring.collectAsStateWithLifecycle()
    val baseDomainMatch by viewModel.autofillBaseDomainMatch.collectAsStateWithLifecycle()
    val exactDomainOnly by viewModel.autofillExactDomainOnly.collectAsStateWithLifecycle()
    val fillAssistEnabled by viewModel.fillAssistEnabled.collectAsStateWithLifecycle()
    var tileUnsupported by rememberSaveable { mutableStateOf(false) }

    var status by remember { mutableStateOf(AutofillStatusChecker.check(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = AutofillStatusChecker.check(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val passkeySupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    SubpageShell(
        title = stringResource(R.string.group_autofill),
        onBack = onBack,
        actions = {
            IconButton(onClick = { status = AutofillStatusChecker.check(context) }) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.autofill_status_refresh),
                )
            }
        },
        contentModifier = Modifier
            .padding(bottom = Spacing.xxl),
    ) {
            AutofillSummaryHeroCard(
                status = status,
                passkeySupported = passkeySupported,
                prefToggles = listOf(
                    AutofillPrefToggle(
                        label = stringResource(R.string.setting_auto_copy_totp),
                        value = autoCopyTotp,
                        onChange = viewModel::setAutoCopyTotp,
                    ),
                    AutofillPrefToggle(
                        label = stringResource(R.string.setting_copy_next_totp),
                        value = copyNextOnExpiring,
                        onChange = viewModel::setTotpCopyNextOnExpiring,
                    ),
                    AutofillPrefToggle(
                        label = stringResource(R.string.setting_autofill_save_prompt),
                        value = savePrompt,
                        onChange = viewModel::setAutofillSavePrompt,
                    ),
                ),
                actions = AutofillSummaryActions(
                    onOpenAutofillSettings = { openSystemAutofillSettings(context, status.systemEnabled) },
                    onOpenProviderSettings = { openCredentialProviderSettings(context) },
                    onAddTile = { requestAddTile(context) { tileUnsupported = true } },
                ),
            )

            FillBehaviorSection(
                exactDomainOnly = exactDomainOnly,
                baseDomainMatch = baseDomainMatch,
                fillAssistEnabled = fillAssistEnabled,
                viewModel = viewModel,
            )
    }

    if (tileUnsupported) {
        LongTextInfoDialog(
            title = stringResource(R.string.setting_manual_fill_tile),
            body = stringResource(R.string.setting_manual_fill_tile_hint),
            onDismiss = { tileUnsupported = false },
        )
    }
}

internal fun statusDescription(status: AutofillStatus): Int = when {
    !status.systemEnabled -> R.string.autofill_status_disabled_desc
    status.needsAttention -> R.string.autofill_status_attention_desc
    else -> R.string.autofill_status_enabled_desc
}

/**
 * 填充行为组：精确域名 / 基域匹配 / 填充辅助 / 快捷磁贴。
 *
 * 拆成独立 composable 纯粹是为了让 [AutofillSettingsScreen] 守住 detekt `LongMethod`
 * （≤150 行）——四行里三行是自带 Switch 的开关，行数刚性很大。
 *
 * ⚠️ 三个开关参数是 **`Boolean?` 而非 `Boolean`**，这是刻意设计，别顺手"修"成非空：
 * 上层直接从 ViewModel 收 `StateFlow<Boolean?>`，`null` = 「偏好还没读出来」。
 * 如果这里接 `Boolean`，调用点就必须写 `?: false` 之类把 `null` 压成一个确定的答案 ——
 * 那正是 `.ai/ISSUES.md` #84「三种空」要避免的"拿假答案冒充事实"（冷启动进设置页
 * 看到开关从"关"跳到"开"）。保持可空，让 `null` 一路走到 [SettingsSwitch] 去渲染占位。
 */
@Composable
private fun FillBehaviorSection(
    exactDomainOnly: Boolean?,
    baseDomainMatch: Boolean?,
    fillAssistEnabled: Boolean?,
    viewModel: SettingsViewModel,
) {
    SettingsGroupTitle(stringResource(R.string.group_autofill_behavior))
    SettingsGroupCard {
        SettingsRow(
            icon = { Icon(Icons.Filled.Shield, contentDescription = null) },
            title = stringResource(R.string.setting_autofill_exact_domain),
            subtitle = stringResource(R.string.setting_autofill_exact_domain_desc),
            trailing = {
                SettingsSwitch(
                    value = exactDomainOnly,
                    onCheckedChange = viewModel::setAutofillExactDomainOnly,
                )
            },
        )
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.Language, contentDescription = null) },
            title = stringResource(R.string.setting_autofill_base_domain),
            subtitle = stringResource(R.string.setting_autofill_base_domain_desc),
            trailing = {
                SettingsSwitch(
                    value = baseDomainMatch,
                    onCheckedChange = viewModel::setAutofillBaseDomainMatch,
                )
            },
        )
        SettingsDivider()
        // 填充辅助（对齐 Bitwarden 自动填充页的 FillAssistSwitch）：站点级选择器规则，
        // 命中白名单站点时**以规则为准**（不再靠文本启发式猜账号 / 密码框）。
        // 上游默认关（受 feature flag 双重门控），这里默认开 —— 规则只覆盖白名单，
        // 未命中的主机行为与关闭时完全一致。
        SettingsRow(
            icon = { Icon(Icons.Filled.AutoFixHigh, contentDescription = null) },
            title = stringResource(R.string.setting_fill_assist),
            subtitle = stringResource(R.string.setting_fill_assist_desc),
            trailing = {
                SettingsSwitch(
                    value = fillAssistEnabled,
                    onCheckedChange = viewModel::setFillAssistEnabled,
                )
            },
        )
    }
}

/**
 * 把「快速填充」磁贴加到快捷设置。
 *
 * Android 13+ 用系统 API 弹确认框（`StatusBarManager.requestAddTileService`）；
 * 更低版本没有公开 API，只能引导用户手动拖动（系统不允许应用替用户改快捷设置布局，
 * 所以这里**没有也不该有**「开关」——磁贴的增删权限在系统手里）。
 */
private fun requestAddTile(context: Context, onUnsupported: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        onUnsupported()
        return
    }
    val manager = context.getSystemService(StatusBarManager::class.java)
    val added = runCatching {
        manager.requestAddTileService(
            ComponentName(context, AutofillTileService::class.java),
            context.getString(R.string.tile_manual_fill),
            Icon.createWithResource(context, R.drawable.ic_stat_lock),
            ContextCompat.getMainExecutor(context),
        ) { }
    }.isSuccess
    if (!added) onUnsupported()
}

/** 打开系统自动填充设置：优先请求直接把 Vaultix 设为服务，失败回退到服务列表。 */
private fun openSystemAutofillSettings(context: Context, enabled: Boolean) {
    // 已启用时 REQUEST_SET_AUTOFILL_SERVICE 解析到的 AutofillPickerTrampolineActivity
    // 会直接 finish 不弹 UI（真机实测「点击不动」），故直接退到系统「密码与安全」页。
    if (enabled && startSystemSettings(context, Intent(Settings.ACTION_SECURITY_SETTINGS))) return
    // 未启用时直接请求把 Vaultix 设为自动填充服务（API 26）。
    val direct = Intent("android.settings.REQUEST_SET_AUTOFILL_SERVICE").apply {
        data = Uri.parse("package:${context.packageName}")
    }
    if (startSystemSettings(context, direct)) return
    // 兜底链逐级降级：部分 ROM 没有 AUTOFILL_SERVICE_SETTINGS，再退到安全设置页。
    if (startSystemSettings(context, Intent("android.settings.AUTOFILL_SERVICE_SETTINGS"))) return
    startSystemSettings(context, Intent(Settings.ACTION_SECURITY_SETTINGS))
}

private fun startSystemSettings(context: Context, intent: Intent): Boolean = runCatching {
    context.startActivity(intent)
    true
}.getOrDefault(false)

/**
 * 打开「启用本应用为 Credential Provider」的系统界面。
 *
 * Android 14+ 用 [androidx.credentials.CredentialManager.createSettingsPendingIntent]
 * ——系统据此展示自家 provider 的启用开关（此前的 REQUEST_SET_AUTOFILL_SERVICE 在
 * 部分设备上无反应，且老自动填充与凭据提供商是两个独立设置项，互不替代）。
 * 低版本没有 Credential Provider，退化到老自动填充设置页。
 */
private fun openCredentialProviderSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val pendingIntent = runCatching {
            androidx.credentials.CredentialManager.create(context).createSettingsPendingIntent()
        }.getOrNull()
        if (pendingIntent != null) {
            val sent = runCatching { pendingIntent.send(context, 0, null) }.isSuccess
            if (sent) return
        }
    }
    openSystemAutofillSettings(context, AutofillStatusChecker.check(context).systemEnabled)
}

