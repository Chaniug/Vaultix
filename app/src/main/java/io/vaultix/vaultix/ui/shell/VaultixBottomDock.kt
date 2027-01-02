/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 窄屏底部导航条（悬浮胶囊 + 中央「+」按钮）。
 * 抽取自 Bastion 项目（GPL-3.0，Copyright 2025 JoyinJoester）的
 * ui/SimpleMainScreen.kt 内联实现（原为 bottomBar lambda 内约 110 行）：
 *   - 悬浮胶囊规格：RoundedCornerShape(50) + surfaceContainerHigh + tonal3/shadow6，
 *     height(60dp)，外层留白 start/end=12dp, top=6dp, bottom=20dp（总高 82dp）
 *   - 布局：左 2 Tab + 中间「+」+ 右 2 Tab（各 weight(1f) 均分）
 *   - 中央「+」：圆角方块（**非 FAB**）RoundedCornerShape(16dp) + primary，
 *     52×48dp，图标 26dp；行为随当前 Tab 变化（对齐 Bastion `when(currentTab)`）
 *
 * 同时**原样保留** Bastion 在该处沉淀的两条踩坑注释（见 [DockTabItem] 与
 * [VaultixBottomDock] 的 KDoc）——这两条是「点一个 tab 旁边跟着闪」的真实根因，
 * 简单化改写会重新引入该缺陷。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.glass.DockMaterial
import io.vaultix.vaultix.ui.glass.GlassBubbleInkDark
import io.vaultix.vaultix.ui.glass.GlassBubbleInkLight
import io.vaultix.vaultix.ui.glass.GlassPress
import io.vaultix.vaultix.ui.glass.LiquidGlassLayer
import io.vaultix.vaultix.ui.glass.LiquidGlassSource
import io.vaultix.vaultix.ui.glass.dockMaterialOf
import io.vaultix.vaultix.ui.glass.isDarkSurface
import io.vaultix.vaultix.ui.glass.liquidGlassStyle
import io.vaultix.vaultix.ui.glass.shouldApplyBlur
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner
import io.vaultix.vaultix.ui.theme.Spacing
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 悬浮胶囊底栏（2026-12-26 规范化）。
 *
 * ## 四层尺寸契约（唯一真源 [DefaultDockLayoutSpec] + [DockGeometry]）
 * - **L0** 外层留白：总高恒 [DockLayoutSpec.totalHeight]（86dp）；
 * - **L1** 胶囊本体 `glassModifier` + `LiquidGlassLayer`：高 [DockLayoutSpec.barHeight]；
 * - **L2** [DockRow] 内容：高 [DockLayoutSpec.barHeight]，等分槽；中央玻璃珠 [DockLayoutSpec.bubbleSize]；
 * - **L3** [DockLens] 透镜：外观由 [DockLensStyle] 决定，尺寸由 [DockLayoutSpec.lensSize] 决定，
 *   **只经 [DockLensOverlay] 的 `matchParentSize()` 绘制，绝不参与 L0/L1/L2 测量**。
 *
 * 改尺寸 / 美化 / 扩展只动 [DefaultDockLayoutSpec] 或注入新 Spec / [DockLensStyle]，
 * 本文件不写死规格，几何计算统一走 [DockGeometry]。
 */
internal val Spec: DockLayoutSpec = DefaultDockLayoutSpec
internal val DockBarHeight: Dp get() = Spec.barHeight

/** 松手哨兵：负值 = 当前没有任何槽被按住。 */
private const val DOCK_NO_PRESS = -1f

/** 松手后光源回到正中（正好是中央「+」的槽中心）。 */
internal fun dockIdleFocus(): Float = dockSlotFocus(Spec.addSlotIndex, Spec)

/**
 * 按压时整项的缩放（2026-12-24）：轻微放大 → 松手 spring 回弹恢复。
 * 1.04 足够可感，又不会让整条底栏看起来在晃。
 */
private const val DOCK_PRESS_SCALE = 1.06f

/** 加号的按压缩放：同样先略微放大，松手回弹恢复。 */
private const val ADD_PRESS_SCALE = 1.08f

/** 切换 Tab 时新选中项的「落位」弹入起点（0.90 → 1.0）。 */
private const val SELECT_POP_START = 0.86f

/** 底栏 Tab 双击判定窗口（ms）：与系统双击超时对齐，避免误触。 */
private const val DOCK_DOUBLE_TAP_MS = 350L

/**
 * 2026-12-24 果冻弹性（对照 kizaki-R/compose-liquid-glass 的 LiquidGlassPillSwitcher）：
 * 按钮按压用低阻尼高刚度 spring（damping 0.45 / stiffness 620），按下略放大、松手过冲回弹；
 * 底栏胶囊按压时整体轻微压扁 + 横向微胀（体积守恒的果冻感），松手 spring 过冲恢复。
 */
private val DockJellySpring = spring<Float>(
    dampingRatio = 0.45f,
    stiffness = 620f,
)
private const val DOCK_SQUASH_X = 0.014f
private const val DOCK_SQUASH_Y = -0.038f

/** 2026-12-24：选中态滑动玻璃药丸（透明填充 + 白 rim + 顶光，双弹簧滑动）。 */
private val DockSlideSpring = spring<Dp>(dampingRatio = 0.58f, stiffness = 420f)
private val DOCK_PILL_INSET = 4.dp
private val DOCK_PILL_HEIGHT = UiSize.TouchTarget
// 2026-12-25 三态 A「三层渐进」：按动用 12% 主色底（介于未按透明与选中 22% 之间），
// 图标同步提亮到主色；原来 22% 中性灰在玻璃上太淡、且与选中态不是同一色阶。
private const val DOCK_GLASS_PRESSED_ALPHA = 0.12f

/** 放大镜手势回调（由 [DockRow] 的 pointerInput 在绘制/手势阶段上报原始坐标）。 */
internal data class DockLensHandlers(
    val onStart: (Float) -> Unit = {},
    val onShow: () -> Unit = {},
    val onMove: (Float) -> Unit = {},
    val onEnd: (Float, Boolean) -> Unit = { _, _ -> },
)

/** 按钮按压时的「外圈液态玻璃」透镜参数（2026-12-24）。 */
private const val LENS_BODY_ALPHA = 0.26f
private const val LENS_DARK_BODY_ALPHA = 0.22f
private const val LENS_GLOW_FALLOFF_FACTOR = 0.24f
private const val LENS_GLOW_CENTER_Y = 0.34f
private const val LENS_GLOW_RADIUS_FACTOR = 0.72f

/** 图标 one-shot 弹跳的起点：松手时 1.12 → 1.0，spring 过冲后停在 1.0（配合整体按压变大）。 */
private const val ICON_BOUNCE_START = 1.12f

/**
 * 是否叠加 M3 pressed state layer（10%，官方 StateTokens.PressedStateLayerOpacity）。
 * 默认关：玻璃态下半透明层会被模糊吃掉，项目自绘 pill 更可靠（见 [DockTabItem] KDoc）。
 * 想对比 M3 合规手感时改成 true 即可，其余逻辑不用动 —— 施工单里「可单独开关」的那一项。
 */
private const val USE_M3_STATE_LAYER = false
private const val M3_PRESSED_LAYER_ALPHA = 0.10f

/**
 * 玻璃态下选中 / 按压 pill 的不透明度（2026-11-09 精装修）。
 *
 * 原来 pill 是**实色** `secondaryContainer` / `primaryContainer`，浮在半透明玻璃上
 * 像贴了一块塑料。带 alpha 后读作「玻璃里一块更浓的玻璃」，材质才贯通。
 * ⚠️ 只改 alpha，**颜色仍瞬切**（[DockTabItem] KDoc 的老 bug 不复发）。
 */
// 2026-12-24：0.55 在下层折射内容上几乎看不见「停在哪一页」；提到 0.82，
// 既保留玻璃下的通透，又让选中 / 按压 pill 明确可辨。
private const val DOCK_GLASS_PILL_ALPHA = 0.82f

/**
 * 玻璃态下给 pill 叠 alpha；透明色保持透明。
 *
 * 抽成**纯函数**而不是内联在 [DockTabItem] 里：那个函数本来贴着 detekt
 * `CyclomaticComplexMethod ≤14` 的上限，内联一个 `if + &&` 会把它推到 15。
 */
private fun glassPillColor(color: Color, glass: Boolean): Color =
    if (glass && color != Color.Transparent) {
        color.copy(alpha = DOCK_GLASS_PILL_ALPHA)
    } else {
        color
    }

/** spring 参数集中一处，tab / 加号 / 图标共用同一套物理手感。 */
private val DockSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = Spring.StiffnessMedium,
)

/**
 * 玻璃按压**光强**的非对称时序（FlClash 口径：亮 120ms / 灭 360ms）。
 *
 * 🔴 #279 的记录写了「亮起 120ms / 熄灭 360ms 非对称」，但代码一直让 `DockSpring`
 * 一条 spring 同时管按下和松手 —— 文档与实现不符，本轮补上。
 * 快亮慢灭是"灯被点亮"的手感：按下立刻有反馈，松手留一点余辉扫过玻璃。
 *
 * ⚠️ 只换 `animationSpec`（组合期的一个普通值），不把动画值提到组合期读 ——
 *    #277 那条「动画期间零重组」的纪律原样保留。
 * ⚠️ focusX/focusY 仍走 [DockSpring]：位置是连续跟随，用 tween 会在每次移动时重启，
 *    反而追不上手指。
 */
private val GlassPressInSpec = tween<Float>(durationMillis = 120, easing = FastOutSlowInEasing)
private val GlassPressOutSpec = tween<Float>(durationMillis = 360, easing = FastOutSlowInEasing)

/**
 * 手指位置上报的量化步长（占胶囊宽 / 高的比例）。
 *
 * #278 只在 `awaitFirstDown` 报一次，注释写着「期间手指移动不跟随」—— 这跟
 * 「跟随手指的触摸光晕」是相悖的。本轮改成持续上报，但**量化到 1/50 才写一次 state**：
 * 写 `pressedFocus` 会让 `VaultixBottomDock` 重组一次，若每个 move 事件都写，
 * 就把 #277 花大力气消掉的「手势期间重组」又请回来了。
 * 0.02 ≈ 窄屏胶囊 7px，肉眼看是连续的（后面还有 spring 平滑），重组却稀疏。
 */
private const val DOCK_TRACKING_QUANTUM = 0.02f

/**
 * 悬浮胶囊底栏的**总视觉占位高度**（胶囊 60 + 上留白 6 + 下留白 20 = 86dp）。
 *
 * 底栏改成**叠层悬浮**后（见 [AdaptiveMainScaffold]），内容会一直铺到屏幕底 ——
 * 好处是胶囊周围那圈留白能透出内容（酷安观感），代价是最后一条会被胶囊压住，
 * 所以各页列表必须把它算进 `contentPadding` 的底部。
 *
 * ⚠️ 2026-10-19：**这个常量只对默认字号成立**。2.0x 字号下 tab 的文字会把胶囊撑高
 * （见 [DockTabItem] 的 `heightIn`），此时真实占位比 86dp 大。所以：
 * - **列表让位一律调 [rememberBottomDockInset]**（它会按当前字号补上增量）；
 * - 只有「需要在非组合环境里引用一个名义值」的地方（如 `SelectionActionBar` 的文档、
 *   预览里的示意留白）才直接用这个常量。
 */
val BottomDockOccupiedHeight: Dp = DockBarHeight + UiSize.TightGap + UiSize.SecondaryIcon

/**
 * 2.0x 字号下 tab 文字把胶囊撑高的**增量上限**。
 *
 * 依据：tab 文字 12sp → 2.0x 时 24sp，行高约 32sp ≈ **16dp 增量**（12sp 行高约 16dp）。
 * 取 16dp 而不是精确测量：这里是**让位**用的保守值，宁可多留 16dp 的空白，
 * 也不能少留导致最后一条被压住 —— 多留的空白在默认字号下是透明的，看不出来。
 */
private val DOCK_MAX_FONT_GROWTH = 16.dp

/**
 * 列表底部应留出的高度 = 胶囊底栏占位 + **字体放大增量** + 系统手势条高度。
 *
 * 手势条高度随机型 / 横竖屏变化，故不做成常量。
 *
 * ⚠️ 2026-10-19：补上字体增量。改前只算 86dp + 手势条，2.0x 字号下胶囊被 tab 文字撑高
 * ⇒ 最后一条列表项仍然会被压住一截（审计 §3.3）。增量按 [LocalDensity] 的 `fontScale`
 * 线性插值：1.0x → 0，2.0x → [DOCK_MAX_FONT_GROWTH]，中间档按比例。
 */
@Composable
fun rememberBottomDockInset(): Dp {
    val fontScale = LocalDensity.current.fontScale
    // 只对"超过 1.0 的部分"补偿；用户把字号调小（<1.0）时不多留空白。
    val growth = DOCK_MAX_FONT_GROWTH * ((fontScale - 1f) / 1f).coerceIn(0f, 1f)
    return BottomDockOccupiedHeight +
        growth +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
}

/**
 * 窄屏底部导航条：悬浮胶囊 + 中央「+」。
 *
 * ## ⚠️ 为什么「+」是圆角方块而不是 FAB
 * 对齐 Bastion 实测样式（酷安规格）：胶囊内中央一块接近撑满高度的主色圆角方形，
 * 视觉上与两侧 tab 同层，而非悬浮于其上的 FAB。**勿改成 FloatingActionButton。**
 *
 * ## ⚠️ 为什么 tab 项必须用 [key] 包裹
 * 见 [DockTabItem] KDoc —— 嵌套函数 + 无 key 会导致组合身份不稳定，
 * 表现为「点一个 tab、旁边那个 pill 也跟着闪」。
 *
 * @param tabs 数据 tab（**不含设置**；设置由调用方决定是否固定在末尾）。
 * @param selected 当前选中项。
 * @param onSelect 切换 tab。
 * @param onAdd 中央「+」点击；入参为当前 Tab，由宿主按 [VaultixNavItem.addTarget] 分发。
 */
@Composable
fun VaultixBottomDock(
    tabs: List<VaultixNavItem>,
    selected: VaultixNavItem,
    onSelect: (VaultixNavItem) -> Unit,
    onAdd: (VaultixNavItem) -> Unit,
    /** 快速双击某个 Tab（含已选中 Tab）：宿主动作（回到列表顶部）。 */
    onTabReselect: (VaultixNavItem) -> Unit = {},
    modifier: Modifier = Modifier,
    /**
     * 液态玻璃底栏（设置页「主题模式 → 液态玻璃底栏」，默认关）。
     *
     * #281 起开关不再决定「有没有模糊」，而是决定**材质档位**：
     * - `true` → [DockMaterial.Liquid]：更透 + AGSL 折射 / 分色 / 跟手流光；
     * - `false` → [DockMaterial.Frosted]：常态磨砂，更实的填充 + 更大的模糊，
     *   隐约透出下方内容，但不折射、不流光（用户 2026-11-11 反馈）。
     *
     * 两档都走同一条 `LiquidGlassLayer` 链路；API < 31 统一降级为实色 `Surface`。
     * 参数放在末尾且给默认值，是为了让既有调用点与预览一行都不改。
     */
    liquidGlass: Boolean = false,
    /**
     * 旧自研玻璃源（2026-10-27 第二轮起）—— **Haze 迁移后它只在无 `LocalVaultixHazeState`
     * 的回退链路（`LiquidGlassLayer` 的自研分支）里用到**；主壳路径改用
     * `LocalVaultixHazeState`（一处源、多个效果共享，见 `ui/glass/VaultixHaze.kt`）。
     *
     * ⚠️ 为 null 时退化成"一块纯色玻璃"（不糊任何东西）—— 预览 / 单测环境就是这种情况。
     * **不要**因此把模糊挂回自己身上：那正是用户截图里"图标全糊"的那个 bug。
     */
    glassSource: LiquidGlassSource? = null,
) {
    // ★ 2026-11-10 第四轮：按压状态提升到这里，玻璃本体才能跟着"被按厚"。
    //
    // 之前按压缩放 / 图标弹跳 / pill 换色都只发生在**被按的那一个 item 内部**，
    // 玻璃层对此一无所知 ⇒ 按下时"玻璃"毫无反应，用户说点击效果没做完善。
    // 现在把「有没有在按、按在哪个槽」折算成 [GlassPress] 的两个绘制参数：
    //   intensity → 镜面 rim 增亮、AGSL 折射变深；focusX/focusY → 光晕落在手指上。
    //   #278 第五轮：focus 从「槽中心」升级为**手指的精确位置**（FlClash 口径
    //   "lights the bar from the finger"），由 DockRow 的 pointerInput 上报；
    //   #280 第六轮：移动期间持续跟手 + 光强亮 120 / 灭 360 非对称时序。
    // ⚠️ 三者都**只进 drawBehind / shader uniform**，绝不进任何 Modifier 的尺寸参数。
    //    底栏的边界与大小在按压全程恒定（#205「高度塌 0」之后定下的硬边界）。
    var pressedFocus by remember { mutableFloatStateOf(DOCK_NO_PRESS) }
    var pressedFocusY by remember { mutableFloatStateOf(Spec.slotCenter) }
    // 2026-12-24：Haze Glass 胶囊的整体按压反馈由此 interactionSource 驱动
    // （跟手光照 / 折射倍率 / 轻微缩放），与 DockRow 的指针位置同步。
    val dockInteractionSource = remember { MutableInteractionSource() }
    var pressActive by remember { mutableStateOf(false) }
    var lastPressOffset by remember { mutableStateOf(Offset.Zero) }
    // ⚠️ 刻意**不用 `by`**：动画值一旦在组合期读，spring 每帧都会重组整条底栏。
    //   收成 State 再交给玻璃层，由 `drawBehind` / `drawWithContent` 在绘制阶段读
    //   ⇒ 动画期间零重组，手感才稳（见 [NoGlassPress] 的说明）。
    val pressing = pressedFocus >= 0f
    // 整条胶囊的果冻形变：按下 1→1 目标值，低阻尼 spring 让松手时过冲回弹。
    val dockSquash = animateFloatAsState(
        targetValue = if (pressing) 1f else 0f,
        animationSpec = DockJellySpring,
    )
    val pressIntensity = animateFloatAsState(
        targetValue = if (pressing) 1f else 0f,
        // #280：按方向切亮 120 / 灭 360，兑现 #279 写了却没做的非对称时序。
        animationSpec = if (pressing) GlassPressInSpec else GlassPressOutSpec,
    )
    val focusX = animateFloatAsState(
        targetValue = if (pressing) pressedFocus else dockIdleFocus(),
        animationSpec = DockSpring,
    )
    val focusY = animateFloatAsState(
        targetValue = if (pressing) pressedFocusY else Spec.slotCenter,
        animationSpec = DockSpring,
    )
    val glassPress = remember {
        derivedStateOf { GlassPress(pressIntensity.value, focusX.value, focusY.value) }
    }
    val lensDark = isDarkSurface(MaterialTheme.colorScheme.surface)
    val haptic = LocalHapticFeedback.current
    // 触觉放在**松手确认**时（clickable 的 onClick），与选中色瞬切同一刻；
    // 不在 Press 时给，否则长按后取消也会震一下。系统关闭触感时 Compose 自动不响。
    val handleSelect: (VaultixNavItem) -> Unit = { item ->
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        onSelect(item)
    }
    val handleAdd: (VaultixNavItem) -> Unit = { tab ->
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        onAdd(tab)
    }
    val lens = rememberDockLensHandlers(tabs, selected, handleSelect, handleAdd)
    // ⚠️ 只把**稳定控制器引用**传给 DockLens，绝不在此读 lens.x / lens.visible ——
    // 否则每帧拖动都会重组整条底栏（含 Haze 玻璃重采样）⇒ 真机明显卡顿。

    // 外层留白：bottom 20dp 让胶囊明显抬离系统手势条，底部透出内容（酷安观感）。
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = Spacing.md, end = Spacing.md, top = UiSize.TightGap, bottom = UiSize.SecondaryIcon)
    ) {
        // ★ 2026-11-11 第七轮（#281）：由「实色 / 液态玻璃」两态改为**三档**。
        //
        // 用户原话：「不开液态玻璃的话，平常状态下的底栏，能做一下通透磨砂，
        // 能隐约看到下方内容的效果吗」—— 原来 else 分支是 `surfaceContainerHigh`
        // **全不透明**，底下铺了内容也一点看不见。#281 让常态走 [DockMaterial.Frosted]：
        // 更实的填充 + 更大的模糊，隐约透出条目色块，但不折射 / 不流光 / 不跟手。
        //
        // 🔴 第一版错在哪（2026-10-27 第二轮，仍然有效）：把
        //    `graphicsLayer { renderEffect = 模糊 }` 直接挂在本层，会糊掉本图层的一切，
        //    包括 [DockRow] 的图标与文字 ⇒ 真机上整条胶囊变成灰雾（用户截图）。
        //    ⇒ 模糊只能作用于"采样 [glassSource] 的那一层"，DockRow 必须在另一层。
        // ⚠️ 真模糊档**不能**再套 Surface：不透明底色会把模糊结果整块盖掉
        //    （见 ui/glass/LiquidGlass.kt 的顺序说明）；阴影改走外层 `.shadow(...)`。
        // ⚠️ 判深浅**不能看 `isSystemInDarkTheme()`** —— 本 App 有自己的「主题模式」
        //   （浅色 / 深色 / 跟随系统 + 动态取色 + OLED 纯黑）。取实际底色亮度最可靠。
        //
        // ⚠️ 三路分支刻意**不抽公共 lambda**：规则 2 钉住「三档共用 DockRow /
        //    VaultixCorner.Pill」，把调用点收成一处后，将来改间距/中央「+」会静默漏两处
        //    （#120/#193/#195 已栽过三次）。只把 style / modifier 收成局部变量。
        val surface = MaterialTheme.colorScheme.surfaceContainerHigh
        val blurAvailable = shouldApplyBlur(requested = true)
        // 隐患修复：API < 31 没有模糊/L3 透镜，必须同时关掉 lens 手势，
        // 否则会出现「按住拖动切了 Tab 却没有任何透镜反馈」。
        val lensEnabled = liquidGlass && blurAvailable
        val lensHandlers = if (lensEnabled) lens.handlers else DockLensHandlers()
        val lensStyle = dockLensStyleOf(liquidGlass, blurAvailable)
        val material = dockMaterialOf(liquidGlass)
        val glassStyle = liquidGlassStyle(
            darkTheme = isDarkSurface(surface),
            surface = surface,
            onSurface = MaterialTheme.colorScheme.onSurface,
            blurAvailable = blurAvailable,
            material = material,
        )
        // #283：外圈阴影由 style 携带（深色 2dp / 浅色 8dp）。深色下 8dp 黑影在近黑底
        // 上托不起玻璃，反而与 3dp 黑内阴影连成一圈灰黑脏晕 —— Material 深色规范明确
        // elevation 应靠表面色阶表达，本项目已用 surfaceContainerHigh。别在这里写死常量。
        val glassModifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val q = dockSquash.value
                scaleX = 1f + DOCK_SQUASH_X * q
                scaleY = 1f + DOCK_SQUASH_Y * q
            }
            .shadow(elevation = glassStyle.shadowElevation, shape = VaultixCorner.Pill)

        when {
            !blurAvailable -> {
                // API < 31：没有 RenderEffect，半透明会让列表文字穿过底栏 ⇒ 保持原实色。
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = VaultixCorner.Pill,
                    color = surface,
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                ) {
                    DockRow(
                        tabs = tabs,
                        selected = selected,
                        onSelect = handleSelect,
                        onAdd = handleAdd,
                        onTabReselect = onTabReselect,
                        lens = lensHandlers,
                    )
                }
            }

            material == DockMaterial.Liquid -> {
                LiquidGlassLayer(
                    shape = VaultixCorner.Pill,
                    enabled = true,
                    source = glassSource,
                    style = glassStyle,
                    material = DockMaterial.Liquid,
                    press = glassPress,
                    interactionSource = dockInteractionSource,
                    modifier = glassModifier,
                ) {
                    DockRow(
                        tabs = tabs,
                        selected = selected,
                        onSelect = handleSelect,
                        onAdd = handleAdd,
                        onTabReselect = onTabReselect,
                        lens = lensHandlers,
                        lensController = lens,
                        glass = true,
                        onPress = { x, y ->
                            pressedFocus = x
                            pressedFocusY = y
                        },
                        // ⚠️ Haze 的 PressInteraction 位置是**像素坐标**（clamp 到节点尺寸）——
                        // 不再把 0..1 的归一化 x/y 直接塞进去（那会让高光钉在左上角）。
                        onPressPx = { pos ->
                            if (pos != null) {
                                // 2026-12-25：移动期间持续上报 Press(pos)，Haze 的
                                // interactionPositionAnimationSpec 会 spring 平滑光圈位置 ——
                                // 只在首次按下 emit 一次会让「放大光圈」钉死在落点、不跟手。
                                lastPressOffset = pos
                                pressActive = true
                                dockInteractionSource.tryEmit(PressInteraction.Press(pos))
                            } else if (pressActive) {
                                pressActive = false
                                dockInteractionSource.tryEmit(
                                    PressInteraction.Release(PressInteraction.Press(lastPressOffset)),
                                )
                            }
                        },
                    )
                }
            }

            else -> {
                // 常态磨砂：不传 press（用 NoGlassPress），也不给 DockRow 上报位置 ⇒
                // 静止与滚动期间都不写状态，零重组；选中 pill 保持实色。
                LiquidGlassLayer(
                    shape = VaultixCorner.Pill,
                    enabled = true,
                    source = glassSource,
                    style = glassStyle,
                    material = DockMaterial.Frosted,
                    modifier = glassModifier,
                ) {
                    DockRow(
                        tabs = tabs,
                        selected = selected,
                        onSelect = handleSelect,
                        onAdd = handleAdd,
                        onTabReselect = onTabReselect,
                        lens = lensHandlers,
                    )
                }
            }
        }
        if (lensEnabled) DockLensOverlay(lens, tabs, lensDark, maxWidth, lensStyle)
    }
}

/**
 * L3 透镜浮层：用 `matchParentSize()` 把透镜尺寸与 L0 容器测量彻底隔离。
 *
 * 透镜尺寸变化若直接挂在 L0 `BoxWithConstraints` 下，
 * 跨槽切换尺寸会撑高整条底栏 ⇒ 真机「左右拖动底栏上下摆动」；
 * 同时 [DockGeometry.lensRect] 让透镜上下各探出底栏 2dp、左右贴屏幕即止，不飞出屏幕。
 */
@Composable
private fun BoxScope.DockLensOverlay(
    lens: DockLensController,
    tabs: List<VaultixNavItem>,
    dark: Boolean,
    boxWidth: Dp,
    style: DockLensStyle,
) {
    // 与 DockRow 用同一层 padding，L3 容器即与 DockRow 内容区逐像素重合：
    // 挖洞与放大行共用 DockGeometry.lensRect，无需手工换算偏移；matchParentSize 隔离测量不变。
    Box(
        modifier = Modifier
            .matchParentSize()
            .padding(horizontal = Spec.rowPaddingX),
    ) {
        DockLens(
            modifier = Modifier.fillMaxSize(),
            tabs = tabs,
            state = lens,
            dark = dark,
            rowWidth = boxWidth - Spec.rowPaddingX * 2,
            style = style,
        )
    }
}

/**
 * 胶囊内的 tab 行（两种外观共用）。
 *
 * 抽出来是为了让"实色"与"液态玻璃"两条分支**共用同一份布局**：
 * 否则以后调 tab 间距 / 中央「+」尺寸时只会改一处，
 * 而另一条分支会静默停在旧规格（本项目已因"同一规则写两处"栽过三次，#120/#193/#195）。
 *
 * ## #278 第五轮 / #280 第六轮：触摸光晕的位置来源
 * 行级 `pointerInput` 观察手势，上报**手指的精确位置**（0~1 分数）；
 * 松手 / 取消上报 [DOCK_NO_PRESS]。⚠️ 观察**不消费**任何事件 —— clickable 的
 * 点击、长按、无障碍语义全部原样保留；`requireUnconsumed = false` 是为了
 * 即使子项先消费了移动事件也照样能看到按下位置。
 *
 * #278 只在按下那一瞬报一次，光其实钉死在按下点；
 * #280 改为**移动期间持续上报**，并用 [DOCK_TRACKING_QUANTUM] 量化，避免每个 move
 * 事件都写 state 把整条底栏拖进重组。位置仍由 spring 平滑，不会逐帧抖。
 */
@Composable
internal fun DockRow(
    tabs: List<VaultixNavItem>,
    selected: VaultixNavItem,
    onSelect: (VaultixNavItem) -> Unit,
    onAdd: (VaultixNavItem) -> Unit,
    onTabReselect: (VaultixNavItem) -> Unit,
    /** 玻璃态下选中 / 按压 pill 带 alpha，让材质贯通；实心态默认 false 不受影响。 */
    glass: Boolean = false,
    /**
     * 上报按压位置：x = 0（最左）→ 1（最右），y = 0（顶沿）→ 1（底沿）；
     * 松手传 x = [DOCK_NO_PRESS]。宿主只把它折算成 [GlassPress] 的绘制参数，
     * **不参与本行的测量**。
     */
    onPress: (Float, Float) -> Unit = { _, _ -> },
    /**
     * 原始指针位置（像素）上报，供 Haze Glass 的 `PressInteraction` 用；
     * null = 松手。与 [onPress] 的 0..1 归一化坐标区分开（Haze 按 px clamp 到位）。
     */
    onPressPx: (Offset?) -> Unit = {},
    /** 局部放大镜手势回调；默认空实现，保证预览 / 旧调用点零影响。 */
    lens: DockLensHandlers = DockLensHandlers(),
    /** 透镜控制器：只在其绘制期读位置/可见性，用来把 L2 在透镜区「挖洞」（零重组）。 */
    lensController: DockLensController? = null,
    /** true（默认，App 液态原行为）= 按住 120ms 未动也浮透镜；false（荣耀透镜）= 仅拖动达到阈值才浮出。 */
    lensShowOnHold: Boolean = true,
    /**
     * 荣耀原生档：`+` 珠改由荣耀 `HnVisualEffectLayout` 原生玻璃渲染（[HonorNativeGlassBubble]），
     * 与底栏同材质。仅 [HonorGlassDockSurface] 的 L2 可见层传 true；其余档保持自绘 `LiquidGlassLayer`。
     */
    nativeBubble: Boolean = false,
) {
    // 2026-12-24：快速双击同一 Tab（≤350ms）→ 通知宿主「回到顶部」。
    // 用数组存上次点击时间与 ordinal，避免写 State 引起整行重组；判断只在点击回调里做。
    val lastTap = remember { LongArray(2) }
    val gestureScope = rememberCoroutineScope()
    val handleTabClick: (VaultixNavItem) -> Unit = { item ->
        val now = android.os.SystemClock.uptimeMillis()
        val gap = now - lastTap[0]
        val isDouble = lastTap[1] == item.ordinal.toLong() && gap in 0..DOCK_DOUBLE_TAP_MS
        lastTap[0] = if (isDouble) 0L else now
        lastTap[1] = if (isDouble) -1L else item.ordinal.toLong()
        onSelect(item)
        if (isDouble) onTabReselect(item)
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            // 两侧内缩 8dp：选中 pill 不会贴着胶囊两端圆角，五个按钮视觉更居中。
            .padding(horizontal = Spacing.sm)
            .height(DockBarHeight)
            .pointerInput(lensShowOnHold) {
                awaitDockGesture(
                    scope = gestureScope,
                    slopPx = Spec.lensDragSlopDp.dp.toPx(),
                    onPress = onPress,
                    onPressPx = onPressPx,
                    lens = lens,
                    showLensOnHold = lensShowOnHold,
                )
            },
    ) {
        // 透镜矩形在绘制期读 State ⇒ 拖动只 invalidate 绘制，不触发组合重组。
        val rowWidth = maxWidth
        val lensRectInRow = rememberDockLensRectInRow(rowWidth, lensController)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val rect = lensRectInRow()
                    if (rect == null) {
                        drawContent()
                    } else {
                        // 挖洞：底栏底色（L1 的 Haze 层）保留磨砂感，但 L2 的常态图标、
                        // 选中药丸与中央玻璃珠 rim 在透镜区不画 ⇒ 双弧线从根上不存在。
                        clipPath(lensCapsulePath(rect, Spec.lensCornerPercent), ClipOp.Difference) {
                            this@drawWithContent.drawContent()
                        }
                    }
                },
        ) {
            val selectedTabIndex = tabs.indexOf(selected)
            if (glass && selectedTabIndex >= 0) {
                SlidingGlassPill(
                    slot = if (selectedTabIndex < 2) selectedTabIndex else selectedTabIndex + 1,
                    rowWidth = rowWidth,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }
            // 布局：左 2 个 + 中间「+」+ 右 2 个（不足则用 Spacer 占位保持「+」居中）。
            val leftTabs = tabs.take(2)
            val rightTabs = tabs.drop(2).take(2)
            Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                leftTabs.forEachIndexed { index, item ->
                    key(item) {
                        DockTabItem(
                            item = item,
                            isSelected = item == selected,
                            onClick = { handleTabClick(item) },
                            modifier = Modifier.weight(1f),
                            glass = glass,
                        )
                    }
                }
                repeat(2 - leftTabs.size) { Spacer(modifier = Modifier.weight(1f)) }

                // 中央「+」：独立函数无法访问 RowScope.weight，故此处显式传 weight 修饰符。
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    AddButton(
                        currentTab = selected,
                        onAdd = onAdd,
                        glass = glass,
                        nativeBubble = nativeBubble,
                    )
                }

                rightTabs.forEachIndexed { index, item ->
                    key(item) {
                        DockTabItem(
                            item = item,
                            isSelected = item == selected,
                            onClick = { handleTabClick(item) },
                            modifier = Modifier.weight(1f),
                            glass = glass,
                        )
                    }
                }
                repeat(2 - rightTabs.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

/** 绘制期读 State 算透镜矩形（统一走 [DockGeometry.lensRect]）；null = 未显示。不触发重组。 */
@Composable
private fun rememberDockLensRectInRow(
    rowWidth: Dp,
    controller: DockLensController?,
): () -> Rect? {
    val density = LocalDensity.current
    val geometry = DockGeometry(containerWidth = rowWidth + Spec.rowPaddingX * 2, spec = Spec)
    return {
        val state = controller
        if (state == null || state.alpha.floatValue <= Spec.lensMinAlpha) {
            null
        } else {
            geometry.lensRect(state.x.floatValue, density)
        }
    }
}

/**
 * 中央「+」：液态玻璃档 = 52dp 嵌入式玻璃珠（D′），其余档 = 实心 primary 方块（52×48，圆角 16dp）。
 *
 * ## ⚠️ 不许旋转（2026-11-09 用户在预览页当场否决）
 * 「+」有四次对称，旋转 90° 的终态与初始态完全相同 ⇒ 松手后看不到任何结果；
 * 而过渡过程中它会变成「×」，× 在界面语义里是「关闭 / 取消」，与「新建」相反。
 * ⇒ 这里只做压缩回弹，符号恒为「+」。
 * 判据：**动作按钮的形状变化，不能让用户以为它变成了另一个功能。**
 *
 * ## 2026-12-21 晚第九轮（D′ 内嵌玻璃珠）→ 第十轮修订（用户：「玻璃珠的光照效果有点蠢，
 * 没有液态玻璃的那种效果」）
 * 上一版是手工画的「静态径向渐变 + 白点 + rim」—— 只是贴纸式高光，动起来只把白点提亮，
 * 确实没有液态玻璃的味。⇒ 现在玻璃珠**直接复用底栏同一套 [LiquidGlassLayer] + `drawGlass`**
 * （同一份 [LiquidGlassStyle]：沿用底栏的 surface / 明暗收敛）：
 * ① 填充 → ② 上沿渐隐高光带 → ③ 沿轮廓内阴影 → ④ 通透厚度（中心提亮 + 下沿渐晕）→
 * ⑤ 按压表面流光（光斑 + 斜扫光带）→ ⑥ 镜面 rim（按压增亮）→ ⑦ 按压焦点 rim 高光。
 * `source = null`：不自己采样背景（不做 blur）—— 珠就叠在底栏的玻璃层上，透出的就是
 * 底栏已经模糊过的背景。「光」的「活」全交给 [GlassPress]：`pressIntensity` 用
 * [GlassPressInSpec]（亮 120ms / 灭 360ms）驱动，和底栏按压是同一套光影。
 * 磨砂 / 实色档（`glass = false`）保持原实心 `primary` 方块。
 *
 * 用自绘 Box + clickable（与 [DockTabItem] 同一模式），不用 Surface 的默认 ripple：
 * 玻璃态下 ripple 会被半透明层吃掉（见 [DockTabItem] KDoc）。
 */
@Composable
private fun AddButton(
    currentTab: VaultixNavItem,
    onAdd: (VaultixNavItem) -> Unit,
    /** true = 液态玻璃档：按钮底 = 嵌入式玻璃珠（同底栏的 [LiquidGlassLayer]）。 */
    glass: Boolean = false,
    /** true = 荣耀原生档：珠底改由 [HonorNativeGlassBubble]（`HnVisualEffectLayout`）渲染。 */
    nativeBubble: Boolean = false,
) {
    val addLabel = stringResource(R.string.nav_add)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) ADD_PRESS_SCALE else 1f,
        animationSpec = DockJellySpring,
    )
    // 按压强度（0→1）：收成 State 交给玻璃层在绘制期读（不进组合读值、不参与尺寸/布局）。
    val pressIntensity = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = GlassPressInSpec,
    )
    val bubblePress = remember {
        derivedStateOf { GlassPress(intensity = pressIntensity.value) }
    }
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkSurface(scheme.surface)
    val bubbleStyle = liquidGlassStyle(
        darkTheme = dark,
        surface = scheme.surfaceContainerHigh,
        onSurface = scheme.onSurface,
        blurAvailable = true,
        material = DockMaterial.Liquid,
    )
    val addIcon: @Composable () -> Unit = {
        Icon(
            imageVector = Icons.Default.Add,
            // 整项已在 Box 层声明名字，图标不重复播报。
            contentDescription = null,
            tint = when {
                !glass -> scheme.onPrimary
                dark -> GlassBubbleInkDark
                else -> GlassBubbleInkLight
            },
            modifier = Modifier.size(Spec.addIconSize),
        )
    }
    Box(
        modifier = Modifier
            .width(Spec.bubbleSize)
            .height(if (glass) Spec.bubbleSize else UiSize.TouchTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (glass) {
                    Modifier
                } else {
                    Modifier
                        .clip(VaultixCorner.Panel)
                        .background(scheme.primary)
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = { onAdd(currentTab) },
            )
            .semantics { contentDescription = addLabel },
        contentAlignment = Alignment.Center,
    ) {
        if (glass) {
            if (nativeBubble) {
                // 2027-01-02 荣耀原生档：珠底走原生 HnVisualEffectLayout（与底栏 L1 同一材质），
                // 图标仍由 Compose 画在其上；按压缩放由外层 graphicsLayer 负责。
                HonorNativeGlassBubble(modifier = Modifier.fillMaxSize())
                addIcon()
            } else {
                LiquidGlassLayer(
                    shape = CircleShape,
                    enabled = true,
                    source = null,
                    style = bubbleStyle,
                    material = DockMaterial.Liquid,
                    press = bubblePress,
                    interactionSource = interactionSource,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // 内容必须撑满 52×52：LiquidGlassLayer 的层 B 按内容量高，
                    // 只放一个 26dp 图标会让 shape 变成 52×26 的扁椭圆。
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        addIcon()
                    }
                }
            }
        } else {
            addIcon()
        }
    }
}


/**
 * 新选中项的弹簧落位缩放：首次组合不播（避免启动时底栏跳一下），之后每次
 * `isSelected` 变为 true 播一次 `SELECT_POP_START → 1f`。返回 [State] 供
 * `graphicsLayer` 在绘制阶段读，动画期间不重组 [DockTabItem]。
 */
@Composable
private fun rememberSelectPopScale(isSelected: Boolean): State<Float> {
    val pop = remember { Animatable(1f) }
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(isSelected) {
        if (!armed) {
            armed = true
            return@LaunchedEffect
        }
        if (isSelected) {
            pop.snapTo(SELECT_POP_START)
            pop.animateTo(1f, DockJellySpring)
        }
    }
    return remember { derivedStateOf { pop.value } }
}

/**
 * 底栏单个 tab 项（悬浮胶囊内的图标 + 文字）。
 *
 * ## ⚠️ 必须是【顶层】composable
 * 不能定义在 `bottomBar` / 其他 lambda 内部再经 forEach 调用 —— 嵌套函数在每次
 * 重组时会被重新定义，导致内部 `remember` / 动画的组合身份不稳定，点击一个 tab
 * 触发整行重组时动画状态会重启，表现为「**点一个、旁边那个 pill 也跟着闪**」。
 * 同时调用处必须用 `key(item.key)` 包裹，保证每个 tab 有稳定的组合槽。
 *
 * ## ⚠️ 选中色必须【瞬切】，不可用 animateColorAsState
 * 此前 Bastion 用 `animateColorAsState(tween(200))`，点击新 tab 时「新 pill 渐现」
 * 与「旧 pill 渐隐」两个动画并行 200ms，期间两个 pill 同时处于中间色，用户感知
 * 就是「**点一个、旁边那个也跟着闪**」。且下方 contentTint 本就是瞬间切换，
 * 背景若走渐变会与文字色不同步、更显抖动。改为瞬切后选中态与文字色严格同步。
 *
 * ## 11-07：按压反馈 ≠ 选中态渐变
 * 上面禁的是「**跨 tab、200ms、两个 pill 并行**」的选中色动画；而用户反馈
 * 「点击没什么区别，尤其液态玻璃下」指的是「**单个 tab 按下期间**」没有即时反馈。
 * 这两件事可以同时成立：选中色仍瞬切、不变；press 只改**被按的那一个** item 的
 * 自身底色与缩放，松手即回。因 `key(item)` 保证组合槽稳定，press 不会扩散到兄弟节点，
 * 故不会重现「旁边跟着闪」。这是组件内按压反馈，不违反 #87「不要花哨页面转场」。
 *
 * ⚠️ 玻璃态下 ripple 会被半透明层吃掉 ⇒ 这里**不用** `indication`，而是自绘瞬时 pill。
 *    实心态用 `surfaceContainerHigh` / `primaryContainer` 等**具名实色档**；
 *    玻璃态由 [DOCK_GLASS_PILL_ALPHA] 给同一批颜色叠 alpha，让材质贯通。
 *    两者都只改「被按的那一个」item，选中色仍瞬切。
 *
 * ## 2026-11-09 方案 ③：弹簧、选中形变、图标 one-shot
 * - **弹簧**：`tween(90)` → `DockSpring`，按压吸入、松手回弹（T1 那段原来空白）。
 * - **选中形变**：pill 圆角 33%(≈16dp) → 50%(胶囊)，用同一条 spring 连续变化；
 *   **颜色仍瞬切**（下面的 `pillColor` 还是 `when` 表达式）—— 形变与颜色解耦，
 *   才不会重现「跨 tab、200ms、两个 pill 并行渐变」那个老 bug。
 * - **图标 one-shot**：`Animatable` 只在 `PressInteraction.Release` 时播一次，
 *   0.76 → 1.0（spring 过冲后停住），**绝不循环**；循环会持续重组、滚动掉帧。
 *   ⚠️ 它依赖 [key] 保证的组合槽稳定，否则会重现「点一个、旁边跟着闪」。
 * - **M3 state layer** 由 [USE_M3_STATE_LAYER] 单独开关，默认关（玻璃态可靠性优先）。
 */
@Composable
private fun DockTabItem(
    item: VaultixNavItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** 见 [DOCK_GLASS_PILL_ALPHA]：只影响 pill 的 alpha，颜色仍瞬切。 */
    glass: Boolean = false,
) {
    val label = stringResource(item.labelRes)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) DOCK_PRESS_SCALE else 1f,
        animationSpec = DockJellySpring,
    )
    val pressLens = rememberPressLensIntensity(pressed)
    val darkPill = isDarkSurface(MaterialTheme.colorScheme.surfaceContainerHigh)

    // 图标 one-shot：只在「松手」时播一次，spring 过冲后停在 1.0。
    // 用 Animatable 而不是 animateXxxAsState —— 后者表达的是「状态」，
    // 表达不了「一次性事件播完即停」。key(item) 保证组合槽稳定，动画不会扩散到兄弟节点。
    // （按压位置上报已上移到 DockRow 的 pointerInput，#278。）
    val iconBounce = remember { Animatable(1f) }
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    iconBounce.snapTo(ICON_BOUNCE_START)
                    iconBounce.animateTo(1f, DockSpring)
                }
                else -> Unit
            }
        }
    }

    // 选中 pill 的形状形变：33%(≈16dp / 48dp) → 50%(全圆角胶囊)。
    // 用 percent 而不是 dp，「16dp 圆角」与「全圆角」才能落在同一条连续曲线上。
    val cornerPercent by animateFloatAsState(
        targetValue = if (isSelected) 50f else 33f,
        animationSpec = DockSpring,
    )
    val pillShape = RoundedCornerShape(percent = cornerPercent.toInt())

    // 2026-12-24 切换反馈：新选中的 tab 做一次弹簧「落位」缩放（0.90→1.0）。
    // 抽成独立函数把分支挪出 DockTabItem（复杂度贴 14 上限）；颜色仍瞬切 ⇒ 不会「点一个旁边跟着闪」。
    val selectPop = rememberSelectPopScale(isSelected)

    // 选中色块包住「图标+文字」整体（酷安样式，圆角矩形非细长条）。
    // ⚠️ 选中态仍**瞬切**（见 KDoc）；press 时换到相邻色档，让玻璃上也能看见按下。
    val pillColor = when {
        isSelected && pressed -> MaterialTheme.colorScheme.primaryContainer
        isSelected -> MaterialTheme.colorScheme.secondaryContainer
        pressed -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    // 2026-12-24：玻璃态选中由滑动透明药丸承担；按下只给淡反馈。分支抽到纯函数（控复杂度）。
    val effectivePillColor = tabPillColor(
        glass = glass,
        pressed = pressed,
        baseColor = pillColor,
        pressedColor = MaterialTheme.colorScheme.primary.copy(alpha = DOCK_GLASS_PRESSED_ALPHA),
    )
    val contentTint = dockContentTint(isSelected, pressed, MaterialTheme.colorScheme)
    // M3 pressed state layer（官方 0.10）。默认关；开关见文件头常量。
    val stateLayer = if (USE_M3_STATE_LAYER && pressed) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = M3_PRESSED_LAYER_ALPHA)
    } else {
        Color.Transparent
    }
    Box(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(pillShape)
            .background(stateLayer)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                // ★ 2026-10-19：自绘 tab 必须**自己声明语义**。
                //   这是导航不是按钮 —— 读屏要报「密码，标签页，已选中」
                //   而不是「密码，按钮」。缺 `role` + `selected` 时 TalkBack 完全读不出
                //   "我现在在哪一页"，这对 4 个 tab 的底栏是**功能缺失**，不是观感问题。
                //   `role` 让读屏按"标签页"播报；`selected` 提供选中态；
                //   `onClickLabel` 与 `CollectionInfo` 由 `selected` 自动推导，无需手写。
                role = Role.Tab,
                onClick = { onClick() },
            )
            .semantics {
                // ⚠️ 必须写显式 `selected`：`clickable` 的 `role` 只影响播报措辞，
                //    **不会**自动带上选中态 —— 那句"已选中"完全来自这里。
                this.selected = isSelected
                // 图标与文字都会被子节点并入；给整项一个稳定名字，避免读到两遍。
                contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 56.dp)
                // ⚠️ 2026-10-19：`height(48.dp)` → `heightIn(min = 48.dp)`。
                //    固定高在 2.0x 字体下会把「22dp 图标 + 12sp 文字」裁掉下半截；
                //    `heightIn` 保 48dp 的下限（触摸目标不缩），但允许它随字号长高。
                //    代价是 60dp 的胶囊可能被撑高 —— 这是**对的**取舍：宁可底栏变高，
                //    也不能让 tab 文字被裁成半个字（见 .ai/conventions/8.4 §字体缩放）。
                .heightIn(min = UiSize.TouchTarget)
                .graphicsLayer {
                    scaleX = selectPop.value
                    scaleY = selectPop.value
                }
                .clip(pillShape)
                .background(effectivePillColor, pillShape)
                // 按压时只在这一个按钮的外圈画透镜高光 + rim，整条底栏不再跟着晃/扫光。
                .drawBehind {
                    drawPressedGlassLens(
                        shape = pillShape,
                        intensity = glassLensIntensity(pressLens.value),
                        dark = darkPill,
                    )
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = item.icon,
                // 名字已在 Box 层声明，图标不再重复播报。
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier
                    .size(Spec.tabIconSize)
                    // graphicsLayer 在绘制阶段读 Animatable，只重绘不重组；
                    // 播完停在 1.0，不会持续消耗帧。
                    .graphicsLayer {
                        scaleX = iconBounce.value
                        scaleY = iconBounce.value
                    },
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = contentTint,
            )
        }
    }
}


/** 被按按钮透镜强度（按 120ms 亮 / 松 360ms 灭）；抽出来避免 DockTabItem 超复杂度上限。 */
@Composable
private fun rememberPressLensIntensity(pressed: Boolean): State<Float> =
    animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (pressed) GlassPressInSpec else GlassPressOutSpec,
    )


/** 玻璃态用透明底（选中交给滑动药丸），仅按压给淡填充；非玻璃档走原 pill 色。 */
private fun tabPillColor(glass: Boolean, pressed: Boolean, baseColor: Color, pressedColor: Color): Color =
    if (!glass) glassPillColor(baseColor, glass) else if (pressed) pressedColor else Color.Transparent

/**
 * 底栏按钮三态图标 / 文字色（2026-12-25 三态 A）：
 * 未按 = onSurfaceVariant，按动 = 提亮到 primary（与 12% 主色底呼应），选中 = primary。
 * 抽成纯函数避免把 `DockTabItem` 的圈复杂度推过 detekt 14 上限。
 */
private fun dockContentTint(
    isSelected: Boolean,
    pressed: Boolean,
    scheme: androidx.compose.material3.ColorScheme,
): Color = if (isSelected || pressed) scheme.primary else scheme.onSurfaceVariant

/**
 * 按压透镜强度：只有按下时才亮（0→1），不再给选中态叠一个常亮光斑 ——
 * 2026-12-24 晚：选中由 [SlidingGlassPill] 的柔和药丸表达；常亮透镜 + 选中药丸叠一起
 * 在同一格里会读成「里面又套了一层圈」。
 */
private fun glassLensIntensity(press: Float): Float = press

/** 选中态滑动玻璃药丸：极低 alpha 主色 + 顶部高光 + 上亮下暗 rim（透明，不遮背景）。 */
@Composable
private fun SlidingGlassPill(slot: Int, rowWidth: Dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkSurface(scheme.surfaceContainerHigh)
    val slotWidth = rowWidth / Spec.slotCount
    val pillWidth = (slotWidth - DOCK_PILL_INSET * 2).coerceAtLeast(1.dp)
    val targetX = slotWidth * slot + DOCK_PILL_INSET
    val x by animateDpAsState(targetValue = targetX, animationSpec = DockSlideSpring, label = "dock-pill-x")
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .offset(x = x)
            .width(pillWidth)
            .height(DOCK_PILL_HEIGHT)
            .drawBehind { drawSelectedGlassPill(shape = shape, primary = scheme.primary, dark = dark) },
    )
}

private fun DrawScope.drawSelectedGlassPill(shape: Shape, primary: Color, dark: Boolean) {
    val outline = shape.createOutline(size, layoutDirection, this)
    drawOutline(
        outline = outline,
        brush = Brush.verticalGradient(
            colors = listOf(
                // 2026-12-25 三态 A：选中 22%/12% 明显高于按动 12% 主色底，三态层级连续。
                primary.copy(alpha = if (dark) 0.30f else 0.22f),
                primary.copy(alpha = if (dark) 0.18f else 0.12f),
            ),
        ),
    )
    drawOutline(
        outline = outline,
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = if (dark) 0.18f else 0.52f), Color.Transparent),
            startY = 0f,
            endY = size.height * 0.58f,
        ),
    )
    // 2026-12-24 晚（用户「底栏按钮点击感觉有两层、内层透明的圈圈边框很明显」）：
    // 选中 pill 不再画 1.1dp 一圈白色 rim —— 整条胶囊的 Haze Glass 边缘已有自己的
    // specular rim，两道边叠起来就是「双层圈」。现在只用 tint 填充 + 顶部柔光
    // 表达「选中的那一格」，边界交给底栏玻璃本体。
}

/**
 * 被按按钮的「外圈液态玻璃」：内部径向透镜提亮（上 1/3 处高光）+
 * 沿胶囊轮廓一圈受光 rim（上亮 → 侧淡 → 下沿压暗）。
 *
 * 为什么画在按钮自己身上而不是底栏级：用户 2026-12-24 反馈底栏级跟手光斑
 * 「让整条底栏看起来在晃」，期望的是按钮外围局部一圈液态玻璃质感。
 * 只读 [size] 与传入的 [intensity]，不改任何测量参数；强度从 0 起动画，松手渐隐。
 */
private fun DrawScope.drawPressedGlassLens(shape: Shape, intensity: Float, dark: Boolean) {
    if (intensity <= 0f) return
    val outline = shape.createOutline(size, layoutDirection, this)
    val body = (if (dark) LENS_DARK_BODY_ALPHA else LENS_BODY_ALPHA) * intensity
    drawOutline(
        outline = outline,
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = body),
                Color.White.copy(alpha = body * LENS_GLOW_FALLOFF_FACTOR),
                Color.Transparent,
            ),
            center = Offset(size.width / 2f, size.height * LENS_GLOW_CENTER_Y),
            radius = size.maxDimension * LENS_GLOW_RADIUS_FACTOR,
        ),
    )
    // 2026-12-24 晚：不再沿按钮轮廓描 1.6dp 的 rim 圈 —— 那是用户截图里看到的
    // 「两道透明的圈圈边框」（按钮自身外周一道 + 选中 pill / 底栏玻璃一道）。
    // 现在按下只在按钮内部给一层柔和的径向提亮（像光透进玻璃），不画轮廓边。
}

/**
 * 按住底栏时浮出的局部放大镜透镜（2026-12-25，对齐 iOS 26 / LiquidGlassBar 的 held lens）。
 *
 * ## 底栏四层结构（改动前先认清哪一层归谁）
 * - **L0 外层留白** [BoxWithConstraints]：尺寸只由 [DockRow] 决定，L3 禁止参与测量；
 * - **L1 胶囊本体** `glassModifier`（squash / shadow）+ [LiquidGlassLayer]（Haze 采样与按压光晕）；
 * - **L2 行内容** [DockRow]（各 Tab 按钮 + 中央「+」玻璃珠，各有独立按压态）；
 * - **L3 独立透镜** 本 Composable，绘在 L1/L2 之后，尺寸变化绝不能反向撑动 L0/L1/L2。
 *
 * 与旧实现（录制底栏离屏层再局部缩放）的关键差别：
 * - 独立 Composable 绘在底栏之后，由 [DockGeometry.lensRect] 控制：上下各探出底栏 2dp，
 *   左右靠边时贴屏幕即止（像参考图那样略出底栏但不飞出屏幕）；
 * - 位置只取 [state.x]（DockRow 原始指针归一化坐标），**不经过 focusX 的 spring** ⇒
 *   不会从中央「+」idle 位置飞过来，也不会跨 Tab 弹簧鬼畜；
 * - [state.x] 只在 `drawBehind` / `drawWithContent` 的绘制期读（与 L2 挖洞共用
 *   `dockLensRectInRowPx`），配合 `derivedStateOf` 派生槽号 ⇒ 同槽内连续拖动**零重组**，
 *   只在跨槽时重组一次切换透镜尺寸（修复滑动卡顿）；
 * - 2026-12-26 透明化（对齐 jk_bottom_navigation 1.1.0 / LiquidGlassBar / shayann07）：
 *   ① L2 [DockRow] 在透镜区用 `ClipOp.Difference` 挖洞，底栏底色继续由 L1 的 Haze 提供磨砂，
 *      **底层玻璃珠与选中药丸的 rim 在透镜区根本不画** ⇒ 双弧线从根上不存在；
 *   ② L3 只画低 alpha tint + 细高光 / 棱镜 rim，不铺不透明实底 ⇒ 背景透出；
 *   ③ 图标行画两遍互补裁切：常态行减掉透镜区，透镜内按 [DOCK_LENS_CONTENT_SCALE]
 *      以透镜中心为锚点缩放并裁切主色行 ⇒ 图标跨透镜边缘时半常态半主色，不再整块跳变。
 */
@Composable
private fun DockLens(
    modifier: Modifier = Modifier,
    tabs: List<VaultixNavItem>,
    state: DockLensController,
    dark: Boolean,
    /** 与 [DockRow] 内容区同宽（外层已扣 rowPaddingX）。 */
    rowWidth: Dp,
    /** 可插拔透镜视觉策略；新增效果不改几何、L2 挖洞与手势。 */
    style: DockLensStyle,
) {
    val visible by state.visible
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = if (visible) 120 else 180),
        label = "dock-lens-alpha",
    )
    // 把淡入淡出值同步给 L2 挖洞（绘制期读，不触发重组），保证两者同生同灭。
    SideEffect { state.alpha.floatValue = alpha }
    if (alpha <= Spec.lensMinAlpha) return
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val geometry = DockGeometry(containerWidth = rowWidth + Spec.rowPaddingX * 2, spec = Spec)
    Box(modifier = modifier.graphicsLayer { this.alpha = alpha }) {
        // ① 光学层完全交给可插拔策略（透明档无实底，背景透出）。
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    with(style) {
                        drawOptics(
                            rect = geometry.lensRect(state.x.floatValue, density),
                            spec = Spec,
                            dark = dark,
                            primary = scheme.primary,
                            alpha = alpha,
                        )
                    }
                },
        )
        // ② 主色放大行：与 L2 同坐标系，clip 到透镜胶囊并以透镜中心为锚点放大。
        if (style.showMagnifiedRow) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithContent {
                        val rect = geometry.lensRect(state.x.floatValue, density)
                        clipPath(lensCapsulePath(rect, Spec.lensCornerPercent)) {
                            withTransform({
                                scale(
                                    scaleX = style.contentScale,
                                    scaleY = style.contentScale,
                                    pivot = rect.center,
                                )
                            }) {
                                this@drawWithContent.drawContent()
                            }
                        }
                    },
            ) {
                DockLensTabsRow(
                    tabs = tabs,
                    tint = scheme.primary,
                    addTint = if (dark) GlassBubbleInkDark else GlassBubbleInkLight,
                    rowWidth = rowWidth,
                )
            }
        }
    }
}

/** 透镜内主色放大行：与 [DockRow] 的 5 等分槽逐像素对齐（App 透镜与荣耀小透镜共用同一行）。 */
@Composable
internal fun DockLensTabsRow(
    tabs: List<VaultixNavItem>,
    tint: Color,
    addTint: Color,
    rowWidth: Dp,
) {
    val leftTabs = tabs.take(2)
    val rightTabs = tabs.drop(2).take(2)
    Row(
        modifier = Modifier
            .width(rowWidth)
            .height(DockBarHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leftTabs.forEach { item ->
            DockLensSlotContent(item, tint, Modifier.weight(1f))
        }
        repeat(2 - leftTabs.size) { Spacer(modifier = Modifier.weight(1f)) }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                tint = addTint,
                modifier = Modifier.size(Spec.addIconSize),
            )
        }
        rightTabs.forEach { item ->
            DockLensSlotContent(item, tint, Modifier.weight(1f))
        }
        repeat(2 - rightTabs.size) { Spacer(modifier = Modifier.weight(1f)) }
    }
}

/** 透镜内单个 Tab 的图标与文字，尺寸 / 样式与 [DockTabItem] 一致。 */
@Composable
private fun DockLensSlotContent(
    item: VaultixNavItem,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(Spec.tabIconSize),
        )
        Text(
            text = stringResource(item.labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 放大镜的稳定控制器：把位置 / 可见性 State 收在对象里，让 [VaultixBottomDock] 只持有
 * 引用而不在组合期读值 ⇒ 拖动时整条底栏（含 Haze 玻璃）零重组。
 */
internal class DockLensController(
    val x: MutableFloatState,
    val visible: MutableState<Boolean>,
    /** 透镜当前绘制 alpha；L2 挖洞与此同步，避免淡出期常态图标突然重现与放大行重叠。 */
    val alpha: MutableFloatState,
) {
    var handlers: DockLensHandlers = DockLensHandlers()
    var pendingX: Float = 0.5f
    var settleJob: Job? = null
}

/**
 * 放大镜位置只取原始指针坐标，绝不经过 focusX 的 spring（避免跨 Tab 鬼畜与 idle 起跳）。
 *
 * 三处防竞态：
 * - `pendingX` 与 `x` 分离：淡出未完成时再次按下，旧透镜留在原位淡完，新透镜在
 *   120ms 后出现于新按下点，不会瞬移；
 * - `settleJob` 每次开始/结束都取消：180ms 内连续拖动不会让上一笔的定时器熄灭新透镜；
 * - 拖到中央「+」槽走 [onAdd]，不再误用 `tabs[1]` 切到验证码。
 */
@Composable
internal fun rememberDockLensHandlers(
    tabs: List<VaultixNavItem>,
    selected: VaultixNavItem,
    onSelect: (VaultixNavItem) -> Unit,
    onAdd: (VaultixNavItem) -> Unit,
): DockLensController {
    val state = remember {
        DockLensController(
            x = mutableFloatStateOf(0.5f),
            visible = mutableStateOf(false),
            alpha = mutableFloatStateOf(0f),
        )
    }
    val scope = rememberCoroutineScope()
    state.handlers = DockLensHandlers(
        onStart = {
            state.settleJob?.cancel()
            state.settleJob = null
            state.pendingX = it
            state.visible.value = false
        },
        onShow = {
            state.settleJob?.cancel()
            state.settleJob = null
            state.x.floatValue = state.pendingX
            state.visible.value = true
        },
        onMove = { state.pendingX = it; state.x.floatValue = it },
        onEnd = { x, dragged ->
            state.settleJob?.cancel()
            state.settleJob = null
            if (dragged) {
                val slot = (x * Spec.slotCount).toInt().coerceIn(0, Spec.slotCount - 1)
                state.x.floatValue = dockSlotFocus(slot)
                state.pendingX = state.x.floatValue
                val tab = dockSlotTabIndex(slot)?.let(tabs::getOrNull)
                if (tab != null) onSelect(tab) else onAdd(selected)
                state.settleJob = scope.launch {
                    delay(Spec.lensSettleMs)
                    state.visible.value = false
                }
            } else {
                state.visible.value = false
            }
        },
    )
    return state
}

/**
 * 底栏手势：按住 120ms 或水平位移 ≥8dp 才浮出透镜；拖动时消费事件并在松手时
 * 由 [DockLensHandlers.onEnd] 吸附切换 Tab，未达阈值则完全交给子项 clickable。
 *
 * 抽成独立挂起函数把 [DockRow] 的圈复杂度压回 detekt 14 以内。
 */
private suspend fun PointerInputScope.awaitDockGesture(
    scope: CoroutineScope,
    slopPx: Float,
    onPress: (Float, Float) -> Unit,
    onPressPx: (Offset?) -> Unit,
    lens: DockLensHandlers,
    showLensOnHold: Boolean = true,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val pointerId = down.id
        var lastX = (down.position.x / size.width).coerceIn(0f, 1f)
        var lastY = (down.position.y / size.height).coerceIn(0f, 1f)
        val downX = down.position.x
        val downY = down.position.y
        var dragged = false
        onPress(lastX, lastY)
        onPressPx(down.position)
        lens.onStart(lastX)
        // showLensOnHold=true（App 液态原口径）：按住 120ms 也浮透镜；
        // showLensOnHold=false（荣耀口径）：不启动按住计时，只有真正水平拖动越过 slopPx 才 onShow。
        val holdJob = if (showLensOnHold) {
            scope.launch {
                delay(Spec.lensHoldMs)
                lens.onShow()
            }
        } else {
            null
        }
        try {
            while (true) {
                val event = awaitPointerEvent()
                // 只跟随首指：多指时绝不切到第二根手指，避免坐标突变导致透镜乱跳。
                val change = event.changes.firstOrNull { it.id == pointerId }
                if (change == null || !change.pressed) break
                val dx = abs(change.position.x - downX)
                val dy = abs(change.position.y - downY)
                val nx = (change.position.x / size.width).coerceIn(0f, 1f)
                val ny = (change.position.y / size.height).coerceIn(0f, 1f)
                // 水平主导才判拖动切 Tab：斜向/竖向滑动列表不会误触发透镜与切页。
                if (!dragged && dx >= slopPx && dx > dy) {
                    dragged = true
                    holdJob?.cancel()
                    // onShow 幂等：无论此前是否因 hold 浮出过，越过拖动阈值都确保透镜出现并定位到手指当前位置。
                    lens.onShow()
                    change.consume()
                }
                val moved = abs(nx - lastX) >= DOCK_TRACKING_QUANTUM ||
                    abs(ny - lastY) >= DOCK_TRACKING_QUANTUM
                if (moved) {
                    lastX = nx
                    lastY = ny
                    if (dragged) {
                        // 拖动期间只移动独立透镜：不再逐帧写宿主 focus / emit Haze Press，
                        // 否则每帧都会触发整条底栏重组 + Haze 背景重采样（真机滑动卡顿）。
                        lens.onMove(nx)
                        change.consume()
                    } else {
                        onPress(nx, ny)
                        onPressPx(change.position)
                    }
                }
            }
        } finally {
            holdJob?.cancel()
            lens.onEnd(lastX, dragged)
            onPressPx(null)
            onPress(DOCK_NO_PRESS, Spec.slotCenter)
        }
    }
}
