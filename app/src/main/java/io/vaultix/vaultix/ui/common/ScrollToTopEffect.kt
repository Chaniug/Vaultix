/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * 底栏双击当前 Tab 的「回到顶部」接线（2026-12-24）。
 *
 * 只在 [tick] 比上次处理的值更大时触发 [onScrollToTop]；`rememberSaveable`
 * 让切 Tab / 返回时重新进入组合不会重复滚动（否则每次切回来都会被拉回顶部）。
 */
@Composable
fun ScrollToTopEffect(tick: Int, onScrollToTop: suspend () -> Unit) {
    var handled by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(tick) {
        if (tick > handled) {
            handled = tick
            onScrollToTop()
        }
    }
}

/** 当前 Tab 的回顶请求计数；由 MainShellScreen 在 AnimatedContent 内容里按 tab 下发。 */
val LocalScrollTopTick = compositionLocalOf { 0 }
