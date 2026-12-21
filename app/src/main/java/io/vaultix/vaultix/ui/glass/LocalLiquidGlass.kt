/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 设置「液态玻璃底栏」开关的 CompositionLocal 形式（2026-12-21，液态玻璃延伸）。
 *
 * 页面内部的浮件（多选操作条 / 菜单 / FAB 等）拿不到宿主参数，但需要知道
 * 「用户是不是开了液态玻璃」来决定要不要走玻璃材质 ⇒ 由 `MainShellScreen` 在根 Box
 * 处 Provide，默认 false（预览页 / 未接入的宿主保持现状，不会突然变玻璃）。
 *
 * ⚠️ 只管**视觉档位**；能不能真模糊仍由各浮层的条件决定（是否在录源子树之外）。
 */
val LocalLiquidGlassEnabled = staticCompositionLocalOf { false }
