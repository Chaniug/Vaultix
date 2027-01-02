/*
 * Vaultix — app:ui · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.vaultix.R
import io.vaultix.vaultix.isDevBuild
import io.vaultix.vaultix.ui.honorpreview.HonorSecuritySelfCheckActivity
import io.vaultix.vaultix.ui.honorpreview.HonorTranslucentPreviewActivity
import io.vaultix.vaultix.ui.honorpreview.TranslucentBridge
import io.vaultix.vaultix.ui.motionpreview.SharedViewBridge
import io.vaultix.vaultix.ui.motionpreview.SharedViewPreviewActivity
import io.vaultix.vaultix.ui.onboarding.OnboardingScreen
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.util.SystemSettingsIntents

/**
 * 「开发者设置」全屏页（2027-01-02 用户要求：把散落在设置页与外观页的 dev 调试入口
 * 统一收进一个页面，并按「环境测试 / 实验室功能 / 待上线功能」三类归档，方便后续维护）。
 *
 * ## 只在 dev 包存在
 *
 * 宿主调用点（[SettingsScreen]）以 `if (isDevBuild && showDeveloperSettings)` 门禁；
 * `isDevBuild` 是编译期常量，release 正式包里整段被 R8 裁掉，不存在可达路径。
 *
 * ## 三类归档口径（后续新功能按类放，不要再散回别的页面）
 *
 * - **环境测试**：依赖真实设备 / 系统能力的试验与自检（荣耀原生玻璃体验场、设备与触控
 *   安全自检、无缝过渡预览），以及调试期辅助（保持不锁、查看与导出日志）；
 * - **实验室功能**：产品向的实验开关 —— 目前没有，留空位并写明；
 * - **待上线功能**：已开发但还未进入正式链路的界面（首次启动引导预览）。
 *
 * ## 为什么用全屏 Dialog 而不是新路由
 *
 * 设置页有**两个**调用点（独立 `SettingsRoute` 与主界面设置 Tab 内嵌）。做成路由要
 * 给 `SettingsScreen`、`MainShellScreen` 与导航图三处同时加参数；而 dev 页本身只在
 * 调试期用，全屏 Dialog 不改导航图、两处调用点天然一致。子对话框（日志 / 引导预览）
 * 也一并收在本文件，宿主不用再一个个挂状态。
 */
@Composable
internal fun DeveloperSettingsDialog(
    onDismiss: () -> Unit,
    viewModel: SettingsViewModel,
) {
    if (!isDevBuild) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        DeveloperSettingsScreen(onBack = onDismiss, viewModel = viewModel)
    }
}

@Composable
private fun DeveloperSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel,
) {
    var showLogs by rememberSaveable { mutableStateOf(false) }
    var showOnboarding by rememberSaveable { mutableStateOf(false) }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            DeveloperSettingsHeader(onBack = onBack)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = Spacing.xxl),
            ) {
                SettingsGroupTitle(stringResource(R.string.developer_section_env))
                EnvTestGroup(
                    viewModel = viewModel,
                    onOpenLogs = { showLogs = true },
                )
                SettingsGroupTitle(stringResource(R.string.developer_section_lab))
                LabGroup()
                SettingsGroupTitle(stringResource(R.string.developer_section_upcoming))
                UpcomingGroup(onOpenOnboarding = { showOnboarding = true })
            }
        }
    }
    if (showLogs) {
        DeveloperLogsDialog(onDismiss = { showLogs = false })
    }
    if (showOnboarding) {
        OnboardingPreviewDialog(onDismiss = { showOnboarding = false })
    }
}

@Composable
private fun DeveloperSettingsHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
            )
        }
        Text(
            text = stringResource(R.string.developer_settings_entry),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = Spacing.xs),
        )
    }
}

/** 环境测试：设备/系统能力试验入口 + 调试辅助开关。 */
@Composable
private fun EnvTestGroup(
    viewModel: SettingsViewModel,
    onOpenLogs: () -> Unit,
) {
    val context = LocalContext.current
    val glassSupported = remember { TranslucentBridge.isSupported(context) }
    val sharedViewSupported = remember { SharedViewBridge.isSupported() }
    SettingsGroupCard {
        SettingsRow(
            icon = { Icon(Icons.Filled.BlurOn, contentDescription = null) },
            title = stringResource(R.string.honor_glass_entry_title),
            subtitle = if (glassSupported) {
                stringResource(
                    R.string.honor_glass_entry_desc_fmt,
                    stringResource(TranslucentBridge.levelLabelRes(TranslucentBridge.materialLevel(context))),
                    stringResource(TranslucentBridge.materialLabelRes(TranslucentBridge.currentMaterial(context))),
                )
            } else {
                stringResource(R.string.honor_glass_entry_unsupported)
            },
            enabled = glassSupported,
            onClick = {
                context.startActivity(Intent(context, HonorTranslucentPreviewActivity::class.java))
            },
        )
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.Shield, contentDescription = null) },
            title = stringResource(R.string.honor_self_check_entry_title),
            subtitle = stringResource(R.string.honor_self_check_entry_desc),
            onClick = {
                context.startActivity(Intent(context, HonorSecuritySelfCheckActivity::class.java))
            },
        )
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.Animation, contentDescription = null) },
            title = stringResource(R.string.setting_shared_view_preview_entry),
            subtitle = if (sharedViewSupported) {
                stringResource(R.string.setting_shared_view_preview_entry_desc)
            } else {
                stringResource(R.string.setting_shared_view_unsupported)
            },
            enabled = sharedViewSupported,
            onClick = {
                context.startActivity(Intent(context, SharedViewPreviewActivity::class.java))
            },
        )
        SettingsDivider()
        RelaxLockRow(viewModel = viewModel)
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.BugReport, contentDescription = null) },
            title = stringResource(R.string.developer_logs_entry),
            subtitle = stringResource(R.string.developer_logs_entry_desc),
            onClick = onOpenLogs,
        )
    }
}

/** 保持不锁（开发用）：偏好与开关同向（true = 保持不锁），直接透传。 */
@Composable
private fun RelaxLockRow(viewModel: SettingsViewModel) {
    val relaxScreenLock by viewModel.devRelaxScreenLock.collectAsStateWithLifecycle()
    SettingsRow(
        icon = { Icon(Icons.Filled.LockOpen, contentDescription = null) },
        title = stringResource(R.string.developer_relax_lock_title),
        subtitle = if (relaxScreenLock == true) {
            stringResource(R.string.developer_relax_lock_desc_relaxed)
        } else {
            stringResource(R.string.developer_relax_lock_desc_normal)
        },
        trailing = {
            SettingsSwitch(
                value = relaxScreenLock,
                onCheckedChange = viewModel::setDevRelaxScreenLock,
            )
        },
    )
}

/** 实验室功能：产品向的实验开关 —— 目前没有，留空位。 */
@Composable
private fun LabGroup() {
    SettingsGroupCard {
        SettingsRow(
            icon = { Icon(Icons.Filled.Science, contentDescription = null) },
            title = stringResource(R.string.developer_lab_empty_title),
            subtitle = stringResource(R.string.developer_lab_empty_desc),
        )
    }
}

/** 待上线功能：已开发但未进入正式链路的内容。 */
@Composable
private fun UpcomingGroup(onOpenOnboarding: () -> Unit) {
    SettingsGroupCard {
        SettingsRow(
            icon = { Icon(Icons.Filled.School, contentDescription = null) },
            title = stringResource(R.string.developer_onboarding_entry),
            subtitle = stringResource(R.string.developer_onboarding_entry_desc),
            onClick = onOpenOnboarding,
        )
    }
}

/**
 * 首次启动引导预览（2026-12-31）：全屏 Dialog 里跑 [OnboardingScreen] 三页。
 * 跳过 / 开始使用只关闭预览，不写 `onboarding_seen`、不切根路由，可反复看。
 */
@Composable
private fun OnboardingPreviewDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        OnboardingScreen(
            onFinished = onDismiss,
            onOpenAutofillSettings = { SystemSettingsIntents.openAutofillSettings(context) },
        )
    }
}
