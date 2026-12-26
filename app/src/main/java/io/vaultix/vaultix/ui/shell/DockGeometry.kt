/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.shell

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * 底栏几何的**单一真源**（纯计算，无 Composable / 无状态）。
 *
 * L2 的挖洞与 L3 的透镜裁切必须共用 [lensRect]，任何层都不得再自己写
 * `rowWidth` / `Spacing.sm` / `boxWidth / 2` 的平移公式 —— 这正是 2026-12-26
 * 三轮真机返工的根因。改布局只需改 [DockLayoutSpec]，几何与不变量自动跟着走。
 */
data class DockGeometry(
    val containerWidth: Dp,
    val spec: DockLayoutSpec = DefaultDockLayoutSpec,
) {
    /** L2 内容区宽（外层已扣左右 padding）。 */
    val rowWidth: Dp get() = containerWidth - spec.rowPaddingX * 2

    /** 每个等分槽宽。 */
    val slotWidth: Dp get() = rowWidth / spec.slotCount

    /** 透镜中心 y：所有槽一致，恒为 barHeight/2 − lift（居中，上下自然探出）。 */
    val lensCenterY: Dp get() = spec.barHeight / 2f - spec.lensLift

    /**
     * 透镜向底栏左右外侧可探出的最大距离（= 外层留白 + 行内留白）。
     * 等于 L2 内容区左缘到屏幕左缘的距离 ⇒ 靠边时透镜边缘刚好贴屏幕，绝不飞出屏幕。
     */
    val lensHorizontalInset: Dp get() = spec.outerPaddingX + spec.rowPaddingX

    fun slotFocus(slot: Int): Float = dockSlotFocus(slot, spec)

    fun tabIndex(slot: Int): Int? = dockSlotTabIndex(slot, spec)

    fun isAddSlot(slot: Int): Boolean = slot == spec.addSlotIndex

    /** 透镜在 L2 内容区坐标系中的矩形（px）；L2 挖洞与 L3 裁切共用。 */
    fun lensRect(x: Float, density: Density): Rect = with(density) {
        val slot = (x.coerceIn(0f, 1f) * spec.slotCount).toInt().coerceIn(0, spec.slotCount - 1)
        val size = spec.lensSize(isAddSlot(slot))
        dockLensRectInRowPx(
            rowWidthPx = rowWidth.toPx(),
            horizontalInsetPx = lensHorizontalInset.toPx(),
            x = x,
            centerYPx = lensCenterY.toPx(),
            lensSizePx = Size(size.width.toPx(), size.height.toPx()),
        )
    }
}

/** 第 [slot] 个等分槽的中心，0（最左）→ 1（最右）；抽纯函数供单测钉住。 */
internal fun dockSlotFocus(
    slot: Int,
    spec: DockLayoutSpec = DefaultDockLayoutSpec,
): Float = (slot + spec.slotCenter) / spec.slotCount

/** 槽号 → Tab 下标；中央「+」槽返回 null。 */
internal fun dockSlotTabIndex(
    slot: Int,
    spec: DockLayoutSpec = DefaultDockLayoutSpec,
): Int? = when (slot) {
    in 0 until spec.addSlotIndex -> slot
    spec.addSlotIndex -> null
    in spec.addSlotIndex + 1 until spec.slotCount -> slot - 1
    else -> null
}

/**
 * 透镜相对 L0 中心（TopCenter）的水平偏移。
 * 保留为纯函数以钉住历史坐标口径；绘制层统一走 [DockGeometry.lensRect]。
 */
internal fun dockLensOffsetX(
    boxWidth: Dp,
    x: Float,
    padX: Dp = Spacing.sm,
): Dp = padX + (boxWidth - padX * 2).coerceAtLeast(1.dp) * x.coerceIn(0f, 1f) - boxWidth / 2f

/**
 * 透镜在 DockRow 内容区坐标系中的矩形（px）。
 *
 * 2026-12-26 用户对照参考项目后修正口径：held lens 应当**骑在底栏上、上下各探出一点**，
 * 而不是完全缩进底栏里。因此：
 * - **纵向不硬钳**：透镜高 64dp > 底栏 60dp，居中后自然上下各探出 2dp；
 * - **横向钳到屏幕内**：允许向底栏左右外侧探出最多 [horizontalInsetPx]
 *   （= 外层留白 + 行内留白，即 L2 内容区左缘到屏幕的距离），靠边时透镜边缘刚好贴
 *   屏幕左右缘，**像参考图那样略出底栏，但绝不飞出屏幕被裁掉**。
 */
internal fun dockLensRectInRowPx(
    rowWidthPx: Float,
    horizontalInsetPx: Float,
    x: Float,
    centerYPx: Float,
    lensSizePx: Size,
): Rect {
    val halfW = lensSizePx.width / 2f
    val halfH = lensSizePx.height / 2f
    val minCenter = halfW - horizontalInsetPx
    val maxCenter = (rowWidthPx - halfW + horizontalInsetPx).coerceAtLeast(minCenter)
    val cx = (rowWidthPx * x.coerceIn(0f, 1f)).coerceIn(minCenter, maxCenter)
    return Rect(
        left = cx - halfW,
        top = centerYPx - halfH,
        right = cx + halfW,
        bottom = centerYPx + halfH,
    )
}

/**
 * 透镜胶囊/椭圆轮廓路径；圆角比例取自 [DockLayoutSpec.lensCornerPercent]（50%，与底栏胶囊同源）。
 *
 * 沿同一路径绘制光学层、L2 挖洞与 L3 裁切，杜绝裁角断边或三层形状不一致。
 */
internal fun lensCapsulePath(rect: Rect, cornerPercent: Float): Path = Path().apply {
    addRoundRect(
        RoundRect(
            left = rect.left,
            top = rect.top,
            right = rect.right,
            bottom = rect.bottom,
            cornerRadius = CornerRadius(rect.height * cornerPercent),
        ),
    )
}

