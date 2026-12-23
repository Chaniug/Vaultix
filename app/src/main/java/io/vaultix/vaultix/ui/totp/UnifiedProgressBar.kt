/*
 * Vaultix — app:ui:totp
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 「验证码页统一的倒计时进度条」移植自 Bastion（GPL-3.0，Copyright 2025 JoyinJoester）的
 * `ui/components/UnifiedProgressBar.kt`：
 *   - 放在**列表之上、顶栏之下**，整页共用**一条**进度条（不再每行一条）；
 *   - 进度 = **本周期已过时间 / 周期**（从 0 涨到 1，然后随周期翻转重置）；
 *   - 剩余 ≤ 5s 时进度色切 `error`，否则 `primary`；轨道用容器色；
 *   - 右侧固定展示 `"{剩余}s"`（labelLarge / SemiBold），其后是**可选的尾部插槽**
 *     （上游用它放验证器页的「通行密钥」入口，见 main-shell-migration.md §6.1.2）；
 *   - 平滑视觉走绘制层动画（`rememberTotpSmoothProgress`），数据源保持秒级。
 * 本文件为独立实现：2026-12-23 起改用自绘胶囊（drawBehind + 绘制层读进度值），
 * 并缩短补间时长以降帧耗；上游额外的 WAVE 形态与 AppSettings.ProgressBarStyle 开关未搬运。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.totp

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.vaultix.common.TotpGenerator
import io.vaultix.vaultix.ui.theme.Spacing

/** 进度条高度：自绘细胶囊比 M3 默认厚条更贴合卡片语言，也不抢验证码焦点。 */
private val BAR_HEIGHT = 8.dp

/** 「即将过期」阈值：剩余 ≤ 该秒数时进度改警示色（上游同值）。 */
private const val EXPIRING_SECONDS = 5

/**
 * 平滑补间时长（ms）。
 *
 * 数据源仍是 1Hz；补间只负责把每秒 1 格的跳变润一下。原先补满整秒（1000ms）意味着
 * 只要验证码页在前台就**几乎全程 60fps 重绘**这一条；改成 320ms 后每秒只动前约三分之一
 * 时间、其余时间静止（每秒增量只有约 1/30 屏宽，观感仍是轻推而不是跳变），
 * 逐帧绘制量约降到三分之一 —— 省电与高级感之间的取舍点。
 */
private const val SMOOTH_ANIM_MS = 320

/**
 * 验证码页的统一倒计时进度条。
 *
 * @param periodSeconds 当前进度条所依据的周期（取**最快翻转**那条条目的周期）。
 * @param nowSeconds 秒级时钟（与列表共用同一份 tick，避免第二个定时器）。
 * @param trailingContent 尾部插槽（本项目用于「通行密钥」入口按钮）。
 */
@Composable
fun UnifiedTotpProgressBar(
    periodSeconds: Int,
    nowSeconds: Long,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val elapsed = TotpGenerator.progress(periodSeconds, nowSeconds)
    val remaining = TotpGenerator.remainingSeconds(periodSeconds, nowSeconds)
    // 周期翻转（1 → 0）时直接 snap，避免动画倒着卷回去（对齐 Bastion 同款处理）。
    val progress = rememberSmoothProgress(elapsed)
    val barColor = if (remaining <= EXPIRING_SECONDS) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(BAR_HEIGHT)
                .clip(RoundedCornerShape(percent = 50))
                .drawBehind {
                    // 轨道与填充都画在绘制层：进度值在 draw 阶段才读取（drawBehind 里读
                    // State.value 只触发重绘、不触发重组），秒跳与补间都不会重组整行。
                    val radius = CornerRadius(size.height / 2f)
                    drawRoundRect(color = trackColor, cornerRadius = radius)
                    val fraction = progress.value.coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        drawRoundRect(
                            color = barColor,
                            size = Size(size.width * fraction, size.height),
                            cornerRadius = radius,
                        )
                    }
                },
        )
        Text(
            text = "${remaining}s",
            // 等宽数字（tnum）：29s → 28s 时标签宽度不抖。
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = barColor,
        )
        trailingContent?.invoke()
    }
}

/**
 * 只给进度条用的「空行占位」——无验证码条目时仍占住进度条那一行的高度，
 * 避免顶栏与空态之间出现高度跳变（上游同样在该场景改走「独立成行的兜底入口」）。
 */
@Composable
fun UnifiedTotpProgressPlaceholder(trailingContent: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.weight(1f))
        trailingContent()
    }
}

/**
 * 平滑进度：对**秒级阶梯值**施加短线性补间（数据源保持 1Hz，省功耗），
 * 翻转时 `snap()`。移植自 Bastion `rememberTotpSmoothProgress`。
 *
 * 返回 `State<Float>` 而不是拆箱后的 Float：调用方在 `drawBehind` 里读 `.value`，
 * 补间帧只重绘这一小条、不触发重组。
 */
@Composable
private fun rememberSmoothProgress(target: Float): State<Float> {
    val clamped = target.coerceIn(0f, 1f)
    var lastTarget by remember { mutableFloatStateOf(clamped) }
    val wrapDetected = clamped < lastTarget - 0.5f
    val animated = animateFloatAsState(
        targetValue = clamped,
        animationSpec = if (wrapDetected) {
            snap()
        } else {
            tween(durationMillis = SMOOTH_ANIM_MS, easing = LinearEasing)
        },
        label = "unified_totp_progress",
    )
    SideEffect { lastTarget = clamped }
    return animated
}
