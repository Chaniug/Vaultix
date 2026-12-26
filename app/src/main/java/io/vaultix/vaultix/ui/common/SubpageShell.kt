/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.glass.subpageTopBarBackground
import io.vaultix.vaultix.ui.glass.subpageTopBlurSource
import io.vaultix.vaultix.ui.glass.subpageTopBarColors
import io.vaultix.vaultix.ui.glass.rememberSubpageTopBlur
import io.vaultix.vaultix.ui.glass.topBarContentPadding

/**
 * 二级页统一骨架（2026-12-26 复用排查 P0-2）。
 *
 * 此前 11 个设置 / 权限 / 导入导出二级页逐行复制同一套：
 * `rememberSubpageTopBlur()` + `Scaffold` + `TopAppBar`（模糊背景 / 配色 / 返回钮）+
 * `Column`（录源 / 滚动 / `topBarContentPadding`）。顶栏模糊或留白一改就要同步 11 个文件，
 * 极易漏页。收编到此后，差异只通过 [title] / [actions] / [snackbarHost] / [contentModifier] 表达。
 *
 * 刻意**不**做成全仓 `PageLayoutSpec`：它只收这一个确实逐字重复的 Composable 骨架，
 * 不碰各页自己的内容布局、不引入新的抽象层（见 `Docs/progress/ui-layout-audit-2026-12-26.html`）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubpageShell(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHostState: SnackbarHostState? = null,
    /** 各页特有的内容修饰，如 `.imePadding()` / `.padding(bottom = Spacing.xxl)`。 */
    contentModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val topBlur = rememberSubpageTopBlur()
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                modifier = Modifier.subpageTopBarBackground(topBlur),
                colors = subpageTopBarColors(topBlur),
                title = { Text(title) },
                actions = actions,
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
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .subpageTopBlurSource(topBlur)
                .verticalScroll(rememberScrollState())
                .padding(topBarContentPadding(padding))
                .then(contentModifier),
            content = content,
        )
    }
}
