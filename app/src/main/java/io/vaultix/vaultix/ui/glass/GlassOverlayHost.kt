/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/**
 * 「壳层级玻璃浮层」宿主（2026-12-21，液态玻璃延伸）。
 *
 * ## 为什么需要它
 *
 * 玻璃源（`LiquidGlassSource`）只能在**录源子树之外**的浮层里采样。页面里的菜单（如条目页
 * ⋮ 更多菜单）挂在页面组合内部 —— 也就是录源子树之内 —— 在那里套玻璃会「一边录一边读同一
 * 块 layer」。解法是**投递**：页面把浮层内容交给壳层的 [GlassOverlayHost]，由壳层在根 Box
 * （录源子树之外、底栏之后）渲染，并顺手把玻璃源带过去。
 *
 * 同时持有 [source]（壳层创建时注入），浮层内容直接用 [LiquidGlassSheet] 即可真模糊。
 *
 * 生命周期：一次只显示一个浮层（[show] 覆盖上一个）；[clear] 关闭。
 */
class GlassOverlayHost(
    /** 主窗口录源；null = 无源（浮层退化为只有玻璃装饰）。 */
    val source: LiquidGlassSource?,
) {
    internal var content: (@Composable BoxScope.() -> Unit)? by mutableStateOf(null)

    /** 显示一个全屏叠加层（内容在壳层根 Box 的坐标系里自行定位）。 */
    fun show(content: @Composable BoxScope.() -> Unit) {
        this.content = content
    }

    /** 关闭当前浮层。 */
    fun clear() {
        content = null
    }
}

/**
 * 壳层提供的 [GlassOverlayHost]。默认 null = 没有宿主（预览 / 未接入的场合），
 * 页面读到 null 应退回普通实现（如 M3 `DropdownMenuPopup`）。
 */
val LocalGlassOverlayHost = staticCompositionLocalOf<GlassOverlayHost?> { null }

/**
 * 在壳层根 Box 里渲染当前投递的浮层；没有内容时一个节点都不画。
 *
 * ⚠️ 必须放在录源子树**之外**、且晚于底栏与内容绘制（`MainShellScreen` 的根 Box 末尾）。
 */
@Composable
fun GlassOverlayHostRender(host: GlassOverlayHost, modifier: Modifier = Modifier) {
    val content = host.content ?: return
    Box(modifier = modifier.fillMaxSize()) {
        content()
    }
}
