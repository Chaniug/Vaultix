package io.vaultix.vaultix.ui.common

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.IntSize

/**
 * M3 官方 [MotionScheme] 动效令牌桥（2026-12-30 拍板包 E1）。
 *
 * ## 为什么统一走它，而不是各页面手写 tween / spring
 *
 * 项目此前散落着手写 `tween(90/120/200/360)` 与 8 种不同阻尼的 `spring(...)`：
 * 空间属性（位移 / 尺寸 / 缩放）和透明度属性混用同一档曲线，导致「尺寸还在过冲、
 * 透明度已经切完」或「透明度跟着弹簧回弹闪一下」。
 *
 * M3 `MaterialTheme.motionScheme` 提供 6 个官方分轨令牌（本工程 material3 已含）：
 * - **空间轨**（位移、尺寸、缩放）：`defaultSpatialSpec` / `fastSpatialSpec` / `slowSpatialSpec`
 * - **效果轨**（透明度、颜色淡入淡出）：`defaultEffectsSpec` / `fastEffectsSpec` / `slowEffectsSpec`
 *
 * ## 铁律边界（别拿去替换有契约的动画）
 *
 * - **不用于跨页 NavHost 的 `SizeTransform`**（当年 v3 横滑闪屏教训）；
 * - **不碰 `QuickFilterPanel` 的 200ms 契约**：它与 `rememberQuickFilterRowInset` 必须
 *   同为 `tween(GROUP_ANIM_MS)`，换弹簧会让面板中途高出列表让位、压住第一条密码。
 */
@Composable
fun motionSpatialDefault(): FiniteAnimationSpec<Float> =
    MaterialTheme.motionScheme.defaultSpatialSpec()

@Composable
fun motionSpatialFast(): FiniteAnimationSpec<Float> =
    MaterialTheme.motionScheme.fastSpatialSpec()

@Composable
fun motionSpatialSizeDefault(): FiniteAnimationSpec<IntSize> =
    MaterialTheme.motionScheme.defaultSpatialSpec()

@Composable
fun motionEffectsDefault(): FiniteAnimationSpec<Float> =
    MaterialTheme.motionScheme.defaultEffectsSpec()

@Composable
fun motionEffectsFast(): FiniteAnimationSpec<Float> =
    MaterialTheme.motionScheme.fastEffectsSpec()
