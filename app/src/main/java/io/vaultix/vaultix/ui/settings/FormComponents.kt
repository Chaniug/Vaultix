/*
 * Vaultix — app:ui:settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 「数据管理」链路共用的表单三件套（输入框 / 提交按钮 / 字段提示）。
 *
 * ## 为什么抽出来
 *
 * 它们原是 [ImportExportScreen] 里的 private 组件。格式转换页（ConversionScreen，
 * 施工单 W5）要用的是一模一样的三件套 —— 直接复制一份就会有两份实现，
 * 而这类组件**改一处漏一处**的代价极高（比如某天给密码框加「粘贴保护」，
 * 只改一份 = 另一个页面静默少一层防护）。
 *
 * 与 SettingsComponents.kt 的分界：那个文件是「设置行」体系（分组标题 / 行 /
 * 分组卡片 / 分隔线），本文件是「表单控件」体系，互不依赖。
 *
 * ## 2026-12-23 UI 打磨（用户反馈「设置里好多 UI 不好看」）
 * - 输入框改走 [FormTextField]：`surfaceContainerLow` 填充 + 细边 + 12dp 圆角
 *   （与设置页分组卡同一色阶），不再是 M3 默认白底 + 灰描边那种"另一套控件"；
 * - 提交按钮改走 [PrimaryActionButton]（主色实心、48dp 高、内联转圈自带语义），
 *   不再是 40dp 的 tonal 按钮（与全项目主 CTA 规格统一）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import io.vaultix.vaultix.ui.common.PrimaryActionButton
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner

/**
 * 表单输入框的统一外观（2026-12-23）。
 *
 * 为什么不用 M3 `OutlinedTextField` 默认配色：那套是「白底 + 1dp 灰边 + 小圆角」，
 * 在设置页一堆 `surfaceContainerLow` 圆角卡片旁边像另一种控件。这里统一成
 * 低对比填充 + 细边（`outlineVariant` 半透明）+ [VaultixCorner.Small]，
 * 常态不抢眼、聚焦时只把边框换成主色。
 *
 * 所有页面（导入导出、格式转换、输出库名）的输入框都走这里，
 * 加新表单项时请复用而不是再写一个裸 `OutlinedTextField`。
 */
@Composable
internal fun FormTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    imeAction: ImeAction = ImeAction.Next,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction,
        ),
        trailingIcon = trailingIcon,
        shape = VaultixCorner.Small,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            disabledBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = UiSize.TightGap),
    )
}

/** 密码输入框（带「显示 / 隐藏」切换），导出 / 导入 / 转换共用。 */
@Composable
internal fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: (Boolean) -> Unit,
    imeAction: ImeAction,
) {
    FormTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        imeAction = imeAction,
        keyboardType = KeyboardType.Password,
        visualTransformation = if (visible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailingIcon = {
            IconButton(onClick = { onToggleVisible(!visible) }) {
                Icon(
                    imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = null,
                )
            }
        },
    )
}

/**
 * 提交按钮（带忙碌态）。
 *
 * 委托给 [PrimaryActionButton]：主色实心、48dp 高、满宽，忙碌时转圈 + 文案
 * 与全项目主 CTA 完全一致（此前这里自己拼了一个 40dp 的 `FilledTonalButton`，
 * 与新建库 / 解锁等页的按钮规格不同）。
 */
@Composable
internal fun ActionButton(
    text: String,
    icon: ImageVector,
    enabled: Boolean,
    busy: Boolean,
    busyText: String,
    onClick: () -> Unit,
) {
    PrimaryActionButton(
        text = text,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        enabled = enabled,
        busy = busy,
        busyText = busyText,
        icon = icon,
    )
}

/** 字段级错误提示（红色小字）。 */
@Composable
internal fun FieldHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(
            start = Spacing.lg,
            end = Spacing.lg,
            top = UiSize.HairGap,
            bottom = Spacing.xs,
        ),
    )
}
