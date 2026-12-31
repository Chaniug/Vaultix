/*
 * Vaultix — app:ui · onboarding
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 本文件是**原创实现**：三张图形均为本文件用 `Canvas` 基本图元（圆角矩形 / 圆 / 弧）
 * 手绘，未复用任何上游素材、未引用任何第三方插画库。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.onboarding

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 引导页的三张插画（**代码画的矢量图**，2026-10-24）。
 *
 * ## 为什么不用图片资源
 *
 * 1. **颜色必须跟主题走**：动态取色下 `primary` 可以是任意色相，位图要么固定一套色
 *    （在别的主题下显得像贴上去的），要么准备 N 套。Canvas 直接吃 `colorScheme`，
 *    深浅色、动态色自动成立；
 * 2. **体积**：三张插画位图在 xxhdpi 下要 200KB 上下，而这里一共不到 200 行代码；
 * 3. **不担心版权**：没有任何外部素材要标注来源。
 *
 * ## 统一规格（三张图共享，**不要各画各的**）
 *
 * | 项 | 值 | 理由 |
 * |---|---|---|
 * | 画布 | [ARTWORK_BOX] 正方形 | 三张图并排翻页时视觉重量一致 |
 * | 主体 | 占画布 [BODY_RATIO] | 留白够多才不会在 2.0x 字体下挤到文字 |
 * | 描边 | 画布边长的 [STROKE_RATIO] | 换算成 dp 后约 4dp，细线在小屏不糊 |
 * | 配色 | 只用 `primary` / `primaryContainer` / `onPrimaryContainer` / `surfaceVariant` | 一屏最多两个色相 |
 *
 * ⚠️ **不画文字、不画数字**：插画里的文字不参与字体缩放，2.0x 下会和正文比例失衡；
 * 而且插画里的字无法被翻译。
 *
 * ⚠️ **所有几何比例都必须是具名常量**（detekt `MagicNumber` 是硬门禁）。
 * 这不是为了过检查：这些数字彼此耦合（改主体大小要同步改缝宽、线长），
 * 散在算式里没人能一次改对。
 */
internal val ARTWORK_BOX: Dp = 168.dp

/**
 * 三张插画的选择器。
 *
 * 用 enum 而不是三个 `@Composable` 分开调：页面里是 `when (page)` 选一个，
 * 枚举能让"少画一张"变成编译错误而不是运行时空位。
 */
internal enum class OnboardingArtwork { Vault, TwoVaults, Autofill }

/** 按页取插画（页面只关心"第几页"，不关心画的是什么）。 */
@Composable
internal fun OnboardingArtworkImage(artwork: OnboardingArtwork, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val container = MaterialTheme.colorScheme.primaryContainer
    val onContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val muted = MaterialTheme.colorScheme.surfaceVariant

    // 2026-12-31 动态化（方案 B）：整张画布共享一条 0..1 循环相位。
    // 只在 Canvas 的 draw lambda 里读 State ⇒ 每帧只重绘插画区域（168dp 方框），不重组页面。
    val phase = rememberInfiniteTransition(label = "onboarding-artwork").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = ARTWORK_CYCLE_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "onboarding-artwork-phase",
    )

    Canvas(modifier = modifier.size(ARTWORK_BOX)) {
        val stroke = size.minDimension * STROKE_RATIO
        val t = phase.value
        // 三页共用一层柔和光晕底（2026-12-12 审美整改 A）：让插画从「线框图」
        // 变成有厚度的柔光图形。光晕用 primary 派生、随主题走，不引入固定色值。
        drawArtworkAura(primary, t)
        when (artwork) {
            OnboardingArtwork.Vault -> drawVault(primary, container, onContainer, stroke, t)
            OnboardingArtwork.TwoVaults ->
                drawTwoVaults(primary, container, onContainer, muted, stroke, t)

            OnboardingArtwork.Autofill -> drawAutofill(primary, container, onContainer, stroke, t)
        }
    }
}

/**
 * 三页共用的柔光底（2026-12-12 审美整改 A · 渐变玻璃风格）。
 *
 * 两层：① 中心径向渐变（primary 低 alpha → 全透明）撑出光晕；
 * ② 两枚小装饰点，让画面不是死板的居中对称。全部从 [primary] 派生 alpha，
 * 深浅色 / 动态取色下都成立，且不含文字与固定色值（沿用文件头「不用图片」的纪律）。
 *
 * 2026-12-31：光晕随 [t] 呼吸、两枚装饰点反相漂浮（[t] ∈ 0..1 首尾无缝循环）。
 */
private fun DrawScope.drawArtworkAura(primary: Color, t: Float) {
    val cycle = TWO_PI * t
    val breath = HALF + HALF * sin(cycle)
    val cx = size.width / HALF
    val cy = size.height * AURA_CENTER_Y_RATIO
    val auraRadius = size.minDimension * AURA_RADIUS_RATIO *
        (AURA_BREATH_MIN_RADIUS + AURA_BREATH_RADIUS_GAIN * breath)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                primary.copy(alpha = AURA_CENTER_ALPHA * (AURA_BREATH_MIN_ALPHA + AURA_BREATH_ALPHA_GAIN * breath)),
                primary.copy(alpha = AURA_EDGE_ALPHA),
            ),
            center = Offset(cx, cy),
            radius = auraRadius,
        ),
        radius = auraRadius,
        center = Offset(cx, cy),
    )
    val dotRadius = size.minDimension * AURA_DOT_RADIUS_RATIO
    val drift = size.minDimension * AURA_DOT_DRIFT_RATIO
    drawCircle(
        color = primary.copy(alpha = AURA_DOT_ALPHA),
        radius = dotRadius,
        center = Offset(
            size.width * AURA_DOT1_X + sin(cycle) * drift,
            size.height * AURA_DOT1_Y + cos(cycle) * drift,
        ),
    )
    drawCircle(
        color = primary.copy(alpha = AURA_DOT_ALPHA * AURA_DOT2_ALPHA_SCALE),
        radius = dotRadius * AURA_DOT2_RADIUS_SCALE,
        center = Offset(
            size.width * AURA_DOT2_X - sin(cycle) * drift,
            size.height * AURA_DOT2_Y - cos(cycle) * drift,
        ),
    )
}

/**
 * 第 1 页：**盾牌**（"只有你打得开"）。
 *
 * 画法：一个圆角方形底（`primaryContainer`）+ 上面一枚描边的盾形轮廓 + 中心一个锁孔。
 * 盾牌用路径拼太容易画歪，这里用「直线收肩 + 两段二次曲线收底」：比贝塞尔好控制，
 * 且不会出现尖角毛刺。
 */
private fun DrawScope.drawVault(
    primary: Color,
    container: Color,
    onContainer: Color,
    stroke: Float,
    t: Float,
) {
    val side = size.minDimension * BODY_RATIO
    val left = (size.width - side) / HALF
    val top = (size.height - side) / HALF

    // 底板：2026-12-12 改「玻璃质感」——半透明白底 + 主色细描边，曲率仍与 Panel 同档。
    // 半透明让下层光晕透上来，比纯色底更有厚度；描边把边界说死（同 EntryCard 的判据）。
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                container.copy(alpha = GLASS_TOP_ALPHA),
                container.copy(alpha = GLASS_BOTTOM_ALPHA),
            ),
        ),
        topLeft = Offset(left, top),
        size = Size(side, side),
        cornerRadius = CornerRadius(side * PLATE_CORNER_RATIO, side * PLATE_CORNER_RATIO),
    )
    drawRoundRect(
        color = primary.copy(alpha = GLASS_EDGE_ALPHA),
        topLeft = Offset(left, top),
        size = Size(side, side),
        cornerRadius = CornerRadius(side * PLATE_CORNER_RATIO, side * PLATE_CORNER_RATIO),
        style = Stroke(width = stroke * GLASS_EDGE_STROKE_SCALE),
    )

    val shieldWidth = side * SHIELD_WIDTH_RATIO
    val shieldHeight = side * SHIELD_HEIGHT_RATIO
    val sx = (size.width - shieldWidth) / HALF
    val sy = (size.height - shieldHeight) / HALF
    val cx = size.width / HALF
    val shoulder = sy + shieldHeight * SHIELD_SHOULDER_RATIO
    val bottom = sy + shieldHeight
    val path = Path().apply {
        moveTo(sx, sy)
        lineTo(sx + shieldWidth, sy)
        lineTo(sx + shieldWidth, shoulder)
        // 右侧下落到底部中点，再沿左侧回到肩线。
        quadraticTo(sx + shieldWidth, bottom, cx, bottom)
        quadraticTo(sx, bottom, sx, shoulder)
        close()
    }
    drawPath(path, color = onContainer, style = Stroke(width = stroke, cap = StrokeCap.Round))

    // 锁孔：上圆下短柄。太小会糊，半径按盾宽的 LOCK_HOLE_RATIO 起。
    val holeCenterY = sy + shieldHeight * LOCK_HOLE_Y_RATIO
    val holeCenter = Offset(cx, holeCenterY)
    val holeRadius = shieldWidth * LOCK_HOLE_RATIO
    // 2026-12-31 方案 B：锁孔外扩一圈脉冲（每周期两次）—— 像"正在验证"的呼吸提示。
    val pulse = (t * LOCK_PULSE_CYCLES) % 1f
    drawCircle(
        color = primary.copy(alpha = (1f - pulse) * LOCK_PULSE_ALPHA),
        radius = holeRadius * (1f + LOCK_PULSE_RADIUS_GAIN * pulse),
        center = holeCenter,
        style = Stroke(width = stroke * LOCK_PULSE_STROKE_SCALE),
    )
    drawCircle(
        color = primary,
        radius = holeRadius,
        center = holeCenter,
    )
    drawLine(
        color = primary,
        start = Offset(cx, holeCenterY),
        end = Offset(cx, sy + shieldHeight * LOCK_STEM_BOTTOM_RATIO),
        strokeWidth = stroke * LOCK_STEM_STROKE_SCALE,
        cap = StrokeCap.Round,
    )
}

/**
 * 第 2 页：**两个并排的库**（云端 + 本地），刻意画成**同样大小**。
 *
 * ⚠️ 这张图是第 2 页论点的视觉表达：「两个库地位一样」。如果画成一朵云 + 一个文件，
 * 云的视觉重量天然比文件大，观感会立刻暗示"云端更重要" —— 与文案自相矛盾。
 * 所以两个都是同样的圆角方块，只用**内部图元**区分：左边三横线（条目列表），
 * 右边一条竖脊 + 两横边（文件装订边）。中间一条**虚线** = "两个入口并列"（不是流程箭头）。
 */
private fun DrawScope.drawTwoVaults(
    primary: Color,
    container: Color,
    onContainer: Color,
    muted: Color,
    stroke: Float,
    t: Float,
) {
    val side = size.minDimension * BODY_RATIO
    val gap = side * CARD_GAP_RATIO
    val left = (size.width - (side * HALF + gap)) / HALF
    val rightLeft = left + leftOfRightCard(side, gap)
    val top = (size.height - side) / HALF
    // 2026-12-31 方案 B：两卡反相轻摆（±2.5% 卡宽），暗示"并列、彼此呼应"而不偏袒任一库。
    val sway = sin(TWO_PI * t) * side * CARD_SWAY_RATIO
    val leftTop = top + sway
    val rightTop = top - sway
    val radius = CornerRadius(side * PLATE_CORNER_RATIO, side * PLATE_CORNER_RATIO)

    // 两块底板：一块 primaryContainer，一块 surfaceVariant（2026-12-12 同改玻璃质感）。
    // ⚠️ 不是"主次"：两块用**同一套**渐变 alpha + 描边，静态截屏时只看得出"两个都在这"，
    //    绝不能一块精致一块素——那会重新暗示"云端更重要"，与第 2 页论点冲突。
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                container.copy(alpha = GLASS_TOP_ALPHA),
                container.copy(alpha = GLASS_BOTTOM_ALPHA),
            ),
        ),
        topLeft = Offset(left, leftTop),
        size = Size(side, side),
        cornerRadius = radius,
    )
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                muted.copy(alpha = GLASS_TOP_ALPHA),
                muted.copy(alpha = GLASS_BOTTOM_ALPHA),
            ),
        ),
        topLeft = Offset(rightLeft, rightTop),
        size = Size(side, side),
        cornerRadius = radius,
    )
    drawRoundRect(
        color = primary.copy(alpha = GLASS_EDGE_ALPHA),
        topLeft = Offset(left, leftTop),
        size = Size(side, side),
        cornerRadius = radius,
        style = Stroke(width = stroke * GLASS_EDGE_STROKE_SCALE),
    )
    drawRoundRect(
        color = primary.copy(alpha = GLASS_EDGE_ALPHA),
        topLeft = Offset(rightLeft, rightTop),
        size = Size(side, side),
        cornerRadius = radius,
        style = Stroke(width = stroke * GLASS_EDGE_STROKE_SCALE),
    )

    // 左：三横线（条目列表），长度递减。
    val lineX = left + side * CARD_PADDING_RATIO
    val lineW = side * (1f - CARD_PADDING_RATIO * HALF)
    LIST_LINES.forEach { (y, w) ->
        drawLine(
            color = onContainer,
            start = Offset(lineX, leftTop + side * y),
            end = Offset(lineX + lineW * w, leftTop + side * y),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }

    // 右：文件装订边（一条竖脊 + 上下两条横边）。颜色用 `onContainer` ——
    // 底板是 surfaceVariant，两者对比度够（深色下也成立）。
    val spineX = rightLeft + side * SPINE_X_RATIO
    val spineTop = rightTop + side * SPINE_TOP_RATIO
    val spineBottom = rightTop + side * SPINE_BOTTOM_RATIO
    val spineRight = rightLeft + side * SPINE_RIGHT_RATIO
    drawLine(onContainer, Offset(spineX, spineTop), Offset(spineX, spineBottom), stroke, StrokeCap.Round)
    drawLine(onContainer, Offset(spineX, spineTop), Offset(spineRight, spineTop), stroke, StrokeCap.Round)
    drawLine(onContainer, Offset(spineX, spineBottom), Offset(spineRight, spineBottom), stroke, StrokeCap.Round)

    // 中缝虚线：不是流程箭头，只是"两个入口并列"的呼吸线。
    // 2026-12-31 方案 B：相位随 [t] 连线流动（一个周期恰好走完「实段 + 虚段」⇒ 首尾无缝）。
    val dashOn = stroke * DASH_ON_SCALE
    val dashOff = stroke * DASH_OFF_SCALE
    val dash = PathEffect.dashPathEffect(
        intervals = floatArrayOf(dashOn, dashOff),
        phase = -t * (dashOn + dashOff),
    )
    val seamX = left + side + gap / HALF
    drawLine(
        color = primary,
        start = Offset(seamX, top + side * SEAM_TOP_RATIO),
        end = Offset(seamX, top + side * SEAM_BOTTOM_RATIO),
        strokeWidth = stroke * SEAM_STROKE_SCALE,
        cap = StrokeCap.Round,
        pathEffect = dash,
    )
}

/** 右侧卡片相对左卡起点的水平偏移（左卡宽 + 缝宽）。 */
private fun leftOfRightCard(side: Float, gap: Float): Float = side + gap

/**
 * 第 3 页：**指纹 + 浏览器页框**（"替你在浏览器里填"）。
 *
 * 只画两件事：一枚指纹（同心弧）叠在一个页面框的右下角。指纹用 3 条同心弧
 * 而不是满圈 —— 满圈在小尺寸下会和页面框的圆角糊在一起。
 */
private fun DrawScope.drawAutofill(
    primary: Color,
    container: Color,
    onContainer: Color,
    stroke: Float,
    t: Float,
) {
    val side = size.minDimension * BODY_RATIO
    val left = (size.width - side) / HALF
    val top = (size.height - side) / HALF
    val radius = CornerRadius(side * PLATE_CORNER_RATIO, side * PLATE_CORNER_RATIO)

    // 页面框：偏左上，给右下角的指纹留位（2026-12-12 同改玻璃质感）。
    val pageW = side * PAGE_WIDTH_RATIO
    val pageH = side * PAGE_HEIGHT_RATIO
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                container.copy(alpha = GLASS_TOP_ALPHA),
                container.copy(alpha = GLASS_BOTTOM_ALPHA),
            ),
        ),
        topLeft = Offset(left, top),
        size = Size(pageW, pageH),
        cornerRadius = radius,
    )
    drawRoundRect(
        color = primary.copy(alpha = GLASS_EDGE_ALPHA),
        topLeft = Offset(left, top),
        size = Size(pageW, pageH),
        cornerRadius = radius,
        style = Stroke(width = stroke * GLASS_EDGE_STROKE_SCALE),
    )

    // 页框顶部一条横线（地址栏）+ 两条内容条。
    val barY = top + pageH * PAGE_BAR_Y_RATIO
    drawLine(
        color = onContainer,
        start = Offset(left + pageW * PAGE_INSET_RATIO, barY),
        end = Offset(left + pageW * (1f - PAGE_INSET_RATIO), barY),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
    val contentW = pageW * (1f - PAGE_INSET_RATIO * HALF)
    PAGE_LINES.forEach { (y, w) ->
        val lineY = top + pageH * y
        drawLine(
            color = onContainer,
            start = Offset(left + pageW * PAGE_INSET_RATIO, lineY),
            end = Offset(left + pageW * PAGE_INSET_RATIO + contentW * w, lineY),
            strokeWidth = stroke * SEAM_STROKE_SCALE,
            cap = StrokeCap.Round,
        )
    }

    // 指纹：右下角，同心弧（右上方向开口，像真实的指纹走向）。
    val fpCenter = Offset(
        left + pageW * FINGERPRINT_X_RATIO,
        top + pageH * FINGERPRINT_Y_RATIO,
    )
    val baseR = side * FINGERPRINT_RADIUS_RATIO
    FINGERPRINT_RINGS.forEachIndexed { ring, scale ->
        // 半径越大扫过的角度越小，避免三圈等距显得像靶心。
        val sweepAngle = FINGERPRINT_BASE_SWEEP + FINGERPRINT_SWEEP_PER_RING * scale
        // 2026-12-31 方案 B：三环按相位错开明暗（周期 1，首尾无缝）—— 像指纹在「扫描」。
        val wave = HALF + HALF * sin(TWO_PI * (t - ring * FINGERPRINT_RING_PHASE_SHIFT))
        val alpha = FINGERPRINT_MIN_ALPHA + (1f - FINGERPRINT_MIN_ALPHA) * wave
        drawArc(
            color = primary.copy(alpha = alpha),
            startAngle = FINGERPRINT_START_ANGLE,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = Offset(fpCenter.x - baseR * scale, fpCenter.y - baseR * scale),
            size = Size(baseR * scale * DIAMETER, baseR * scale * DIAMETER),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

/** 「2」在几何里的语义是"取一半"，比字面量 2f 更不容易被误读成某种系数。 */
private const val HALF = 2f

/** 半径 → 直径。与 [HALF] 数值相同但**语义不同**，故分开命名：混用会让"这里为什么乘 2"失去线索。 */
private const val DIAMETER = 2f

/** 描边宽度占画布边长的比例（2.4% × 168dp ≈ 4dp）。 */
private const val STROKE_RATIO = 0.024f

/** 主体（盾 / 库 / 页面）占画布边长的比例 —— 三张图共用，保证视觉重量一致。 */
private const val BODY_RATIO = 0.56f

/** 底板圆角占主体边长的比例（视觉上接近 12–16dp，与 `VaultixCorner.Panel` 同档）。 */
private const val PLATE_CORNER_RATIO = 0.10f

/** 第 1 页：盾牌宽 / 高占主体的比例。 */
private const val SHIELD_WIDTH_RATIO = 0.52f
private const val SHIELD_HEIGHT_RATIO = 0.66f

/** 盾牌"肩线"在盾高上的位置（0 = 顶，1 = 底）。 */
private const val SHIELD_SHOULDER_RATIO = 0.62f

/** 锁孔：半径占盾宽、圆心与短柄末端在盾高上的位置。 */
private const val LOCK_HOLE_RATIO = 0.09f
private const val LOCK_HOLE_Y_RATIO = 0.42f
private const val LOCK_STEM_BOTTOM_RATIO = 0.56f

/** 锁孔短柄的画线宽度 = 普通描边 × 该系数（略粗才看得出是"柄"而不是一个点）。 */
private const val LOCK_STEM_STROKE_SCALE = 1.2f

/** 第 2 页：两张卡之间的缝占卡宽的比例。 */
private const val CARD_GAP_RATIO = 0.16f

/** 第 2 页：卡内文字条距卡边的留白比例。 */
private const val CARD_PADDING_RATIO = 0.18f

/** 第 2 页左卡的三条列表线：`(y 位置占卡高, 长度占可用宽)`，长度递减像真的列表。 */
private val LIST_LINES = listOf(0.30f to 1f, 0.46f to 0.72f, 0.62f to 0.86f)

/** 第 2 页右卡（文件装订边）：竖脊与两条横边的位置。 */
private const val SPINE_X_RATIO = 0.22f
private const val SPINE_TOP_RATIO = 0.20f
private const val SPINE_BOTTOM_RATIO = 0.80f
private const val SPINE_RIGHT_RATIO = 0.78f

/** 中缝虚线的上下端点与线宽系数。 */
private const val SEAM_TOP_RATIO = 0.25f
private const val SEAM_BOTTOM_RATIO = 0.75f

/**
 * 虚线的实/虚段长度（乘描边宽）：实段 2 倍、虚段 1.6 倍。
 *
 * 这两条同时也是第 3 页内容条与中缝线的线宽系数（0.8 倍描边）——
 * 三处都是"比主描边细一档的辅线"，共用一个常量才不会各细各的。
 */
private const val DASH_ON_SCALE = 2f
private const val DASH_OFF_SCALE = 1.6f
private const val SEAM_STROKE_SCALE = 0.8f

/** 第 3 页：页面框占主体的宽 / 高比例（偏矮，给指纹留右下角）。 */
private const val PAGE_WIDTH_RATIO = 0.88f
private const val PAGE_HEIGHT_RATIO = 0.70f

/** 第 3 页：页框内元素的左右留白占页宽的比例。 */
private const val PAGE_INSET_RATIO = 0.12f

/** 第 3 页：地址栏在页高上的位置。 */
private const val PAGE_BAR_Y_RATIO = 0.26f

/** 第 3 页页框内的两条内容条：`(y 位置占页高, 长度占可用宽)`。 */
private val PAGE_LINES = listOf(0.48f to 0.8f, 0.66f to 0.55f)

/** 第 3 页指纹：圆心占页框宽 / 高、基准半径占主体边长、三圈各自的半径缩放。 */
private const val FINGERPRINT_X_RATIO = 0.86f
private const val FINGERPRINT_Y_RATIO = 0.84f
private const val FINGERPRINT_RADIUS_RATIO = 0.17f
private val FINGERPRINT_RINGS = listOf(1f, 0.66f, 0.36f)

/** 第 3 页指纹的弧：起始角与"每圈多扫的角度"（外圈扫得更少 ⇒ 更像指纹）。 */
private const val FINGERPRINT_START_ANGLE = 110f
private const val FINGERPRINT_BASE_SWEEP = 210f
private const val FINGERPRINT_SWEEP_PER_RING = 40f

// ---------------------------------------------------------------------------
// 2026-12-12 审美整改 A · 渐变玻璃风格（光晕底 + 半透明底板 + 细描边）
// 全部为比例 / alpha 常量，随 colorScheme 派生，深浅色与动态取色通用。
// ---------------------------------------------------------------------------

/** 光晕中心相对画布的高度位置（略高于正中，给标题留视觉重心）。 */
private const val AURA_CENTER_Y_RATIO = 0.44f

/** 光晕半径占画布短边的比例。 */
private const val AURA_RADIUS_RATIO = 0.48f

/** 光晕中心的 alpha → 边缘 alpha（边缘全透明，避免硬边圆环）。 */
private const val AURA_CENTER_ALPHA = 0.20f
private const val AURA_EDGE_ALPHA = 0f

/** 装饰小点：半径占画布短边、中心 alpha、两枚点的坐标比例。 */
private const val AURA_DOT_RADIUS_RATIO = 0.022f
private const val AURA_DOT_ALPHA = 0.35f
private const val AURA_DOT1_X = 0.86f
private const val AURA_DOT1_Y = 0.18f
private const val AURA_DOT2_X = 0.14f
private const val AURA_DOT2_Y = 0.82f
private const val AURA_DOT2_RADIUS_SCALE = 1.4f
private const val AURA_DOT2_ALPHA_SCALE = 0.7f

/** 玻璃底板：顶部 → 底部的 alpha（上浅下略深，模拟受光的玻璃厚度）。 */
private const val GLASS_TOP_ALPHA = 0.92f
private const val GLASS_BOTTOM_ALPHA = 0.72f

/** 玻璃底板描边：alpha 与线宽系数（比主描边细一档，只勾边界不抢主体）。 */
private const val GLASS_EDGE_ALPHA = 0.45f
private const val GLASS_EDGE_STROKE_SCALE = 0.6f

// ---------------------------------------------------------------------------
// 2026-12-31 动态化 · 方案 B（微动效）
// 所有效果都只依赖一次 0..1 循环相位（首尾无缝），三种信号互相错开：
// 光晕呼吸 / 锁孔脉冲 / 虚线流动 / 卡片反相轻摆 / 指纹错峰明暗。
// ---------------------------------------------------------------------------

/** 一个循环周期（毫秒）。1.8s 是「有呼吸感但不催」的节奏。 */
private const val ARTWORK_CYCLE_MS = 1800

/** 完整的 2π；用 `PI * 2` 派生而非写死小数，避免手写 6.28 被误当系数。 */
private val TWO_PI: Float = (PI * 2).toFloat()

/** 光晕呼吸：半径与中心 alpha 的波动区间（最低值 → 最低值 + 增益）。 */
private const val AURA_BREATH_MIN_RADIUS = 0.93f
private const val AURA_BREATH_RADIUS_GAIN = 0.07f
private const val AURA_BREATH_MIN_ALPHA = 0.72f
private const val AURA_BREATH_ALPHA_GAIN = 0.28f

/** 两枚装饰点的漂移幅度（占画布短边比例）。 */
private const val AURA_DOT_DRIFT_RATIO = 0.025f

/** 第 1 页锁孔脉冲：每周期扩散次数、终点半径倍数、起始 alpha、描边粗细系数。 */
private const val LOCK_PULSE_CYCLES = 2f
private const val LOCK_PULSE_RADIUS_GAIN = 1.15f
private const val LOCK_PULSE_ALPHA = 0.5f
private const val LOCK_PULSE_STROKE_SCALE = 0.75f

/** 第 2 页两卡反相轻摆的幅度（占卡宽比例，±2.5%）。 */
private const val CARD_SWAY_RATIO = 0.025f

/** 第 3 页指纹扫描：每环最低 alpha 与相邻环的相位错开量（占周期比例）。 */
private const val FINGERPRINT_MIN_ALPHA = 0.26f
private const val FINGERPRINT_RING_PHASE_SHIFT = 0.16f
