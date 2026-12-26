/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.shell

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize

/**
 * 底栏布局与外观的**唯一可调配置入口**（2026-12-26 规范化）。
 *
 * ## 为什么集中在这里
 * 底栏曾经把尺寸/留白/透镜规格散落在主壳、L2、L3 与手势里，改一处常漏另一处
 * （78dp 容器钳制全宽行、926 双弧线、拖动上下摆动皆源于此）。现在：
 * - **改布局/美化**：只改 [DefaultDockLayoutSpec] 或注入一份新 Spec；
 * - **绘制层**：只读 Spec，不写死尺寸字面量；
 * - **几何层**：[DockGeometry] 只由 Spec + containerWidth 派生，供 L2/L3 共用；
 * - **策略层**：[DockLensStyle] 决定透镜怎么画，不改几何与手势。
 *
 * 字段按「外层留白 → 胶囊 → 行内容 → 透镜几何 → 透镜外观 → 手势」分组，
 * 默认值全部来自 [Spacing] / [UiSize] 或已验真的既定规格。
 */
data class DockLayoutSpec(
    // ── L0 外层留白 ────────────────────────────────────────────────────────
    val outerPaddingX: Dp = Spacing.md,
    val outerPaddingTop: Dp = UiSize.TightGap,
    val outerPaddingBottom: Dp = UiSize.SecondaryIcon,
    // ── L1 胶囊本体 ────────────────────────────────────────────────────────
    val barHeight: Dp = 60.dp,
    // ── L2 行内容 ──────────────────────────────────────────────────────────
    val rowPaddingX: Dp = Spacing.sm,
    val slotCount: Int = 5,
    val addSlotIndex: Int = 2,
    /** 槽中心归一化偏移（取中心而非左边缘）。 */
    val slotCenter: Float = 0.5f,
    val bubbleSize: Dp = 52.dp,
    val addIconSize: Dp = 26.dp,
    val tabIconSize: Dp = 22.dp,
    // ── L3 透镜几何 ────────────────────────────────────────────────────────
    /**
     * 透镜规格（2026-12-26 椭圆/胶囊方案 A 定稿）：比旧版 78×72dp 小一圈，
     * 所有槽统一为横向椭圆胶囊，不再为中央「+」切正圆。
     */
    val lensWidth: Dp = 76.dp,
    /** 略高于 [barHeight]（60dp）⇒ 上下各探出 2dp，保持「骑在底栏上」的 held lens。 */
    val lensHeight: Dp = 64.dp,
    /** 50% 两端半圆：与底栏胶囊同一条圆角曲线，透镜即「底栏的迷你镜像」。 */
    val lensCornerPercent: Float = 0.50f,
    /** 透镜纵向居中，探出量由 lensHeight 与 barHeight 的差决定。 */
    val lensLift: Dp = 0.dp,
    // ── L3 透镜外观 ────────────────────────────────────────────────────────
    val lensContentScale: Float = 1.35f,
    val lensTintAlpha: Float = 0.10f,
    val lensRimWidth: Dp = 1.dp,
    val lensPrismWidth: Dp = 1.5.dp,
    val lensPrismAlpha: Float = 0.35f,
    // ── 手势时序 ──────────────────────────────────────────────────────────
    val lensHoldMs: Long = 120L,
    val lensDragSlopDp: Float = 8f,
    val lensSettleMs: Long = 180L,
    val lensMinAlpha: Float = 0.01f,
) {
    /** L0 高度恒为胶囊高 + 上下留白，不随透镜尺寸变化。 */
    val totalHeight: Dp get() = barHeight + outerPaddingTop + outerPaddingBottom

    /** 所有槽统一同一枚圆角矩形透镜（中央「+」不再切正圆，避免形状跳变）。 */
    fun lensSize(isAddSlot: Boolean): DpSize = DpSize(lensWidth, lensHeight)
}

/** 默认规格：与 v0.15.4 真机验真的尺寸逐项一致。 */
val DefaultDockLayoutSpec = DockLayoutSpec()
