/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation

/**
 * 密码框「显示 / 隐藏」变换的**唯一口径**（2026-12-26 复用排查 P1-5）。
 *
 * 此前 `if (visible) VisualTransformation.None else PasswordVisualTransformation()`
 * 在 8 个文件里内联重复，另有 3 份私有 `String.visualTransformation` /
 * `passwordTransformation` 辅助函数。统一收编到此后，所有密码框的可见性语义一致；
 * 各页仍保留自己的 Composable 字段结构（label / supportingText / imeAction 各异，
 * 合并整个 Composable 反而会制造过度抽象）。
 */
internal fun passwordTransformation(visible: Boolean): VisualTransformation =
    if (visible) VisualTransformation.None else PasswordVisualTransformation()
