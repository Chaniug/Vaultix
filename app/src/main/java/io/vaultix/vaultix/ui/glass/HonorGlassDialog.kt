/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import com.hihonor.uikit.transparency.api.HnSceneType
import com.hihonor.uikit.transparency.api.HnWidgetSize

/**
 * 居中对话框的荣耀原生琉璃外壳（U1，2026-12-31）。
 *
 * 与 `HonorGlassDropdownPopup` / `HonorGlassBottomSheetPopup` 同源：独立透明 Popup 窗口 +
 * `HnVisualEffectLayout`，因而能吃到**跨窗真模糊**（主窗口列表对弹窗而言是窗口外背景）。
 * 尺寸、圆角、veil 参数与 `DialogShell` 原 `BasicAlertDialog` 完全对齐，只是底板材质
 * 从实色换成系统琉璃；`DialogSurface` 通过 `LocalDialogSurfaceGlass` 知道自己已在玻璃壳内，
 * 不再重复画不透明 Surface。
 */
@Composable
internal fun HonorGlassDialogPopup(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    if (!isHonorGlassRuntimeSupported(context)) {
        onDismissRequest()
        return
    }
    val positionProvider = remember { HonorDialogPositionProvider }
    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = HONOR_POPUP_PROPERTIES,
    ) {
        HonorGlassWindowPanel(
            modifier = Modifier
                .fillMaxWidth(HONOR_DIALOG_WIDTH_RATIO)
                .wrapContentHeight()
                .heightIn(max = HONOR_DIALOG_MAX_HEIGHT),
            cornerRadius = HONOR_DIALOG_CORNER,
            widgetSize = HnWidgetSize.BIG,
            scene = HnSceneType.GENERAL,
            darkVeilAlpha = HONOR_DIALOG_DARK_VEIL,
            lightVeilAlpha = HONOR_DIALOG_LIGHT_VEIL,
            rimMargin = 0.dp,
            darkSignal = rememberHonorGlassDarkSignal(),
            content = content,
        )
    }
}

/** 居中定位器：由 Popup 测量后的实际尺寸决定偏移，不受 anchors 影响。 */
private object HonorDialogPositionProvider : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(
        ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0),
        ((windowSize.height - popupContentSize.height) / 2).coerceAtLeast(0),
    )
}

/** 与 `DialogShell` 原 BasicAlertDialog 口径一致的单一真源。 */
internal val HONOR_DIALOG_CORNER = 28.dp
internal const val HONOR_DIALOG_WIDTH_RATIO = 0.92f
internal val HONOR_DIALOG_MAX_HEIGHT = 520.dp
private const val HONOR_DIALOG_DARK_VEIL = 0.82f
private const val HONOR_DIALOG_LIGHT_VEIL = 0.88f
