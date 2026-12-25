/*
 * Vaultix — app:ui:glass
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.GlassStyleScope
import dev.chrisbanes.haze.glass.GlassTransformPivot
import dev.chrisbanes.haze.glass.GlassTransformTarget
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass

/**
 * 液态玻璃（Liquid Glass）观感的**唯一实现点**。
 *
 * ## 一轮返工（2026-10-27 真机反馈）
 *
 * 第一版把 `graphicsLayer { renderEffect = 模糊 }` 挂在包住底栏图标的 Box 上 ——
 * `RenderEffect` 模糊的是**该图层的输出，含全部子内容** ⇒ 图标文字+中央「+」被一起糊成
 * 灰雾。**这个 KDoc 上一版写的"必须挂最外层 Box"是错的**，真机截图直接证伪。
 *
 * ## 现在的结构（对齐 chrisbanes/Haze 的源→消费分离）
 *
 * ```
 * ┌ 源：Modifier.liquidGlassSource（Tab 内容区：录一份进 contentLayer，并照常回屏）
 * └ 浮层：LiquidGlassLayer
 *      ├─ 层 A：Modifier.liquidGlassBackdrop —— 只画"模糊后的源"，带 clip 与 renderEffect
 *      └─ 层 B：content() —— 图标 / 文字 / 中央「+」，完全不含任何模糊
 * ```
 *
 * `Box` 的兄弟节点各画各的层，所以层 B 不会被层 A 的 `RenderEffect` 波及。
 * 这是 StackOverflow「内容放在同一层里也会受效果影响，解法是两个叠加的 Box」
 * 所说的做法，也是 Haze `hazeEffect` 内部对源图层的处理方式。
 *
 * ## 🔴 2026-10-28（第三轮）：源必须**照常回屏**，模糊必须挂在**中转层**
 *
 * 第二轮把源写成"只录不画、屏幕不落像素"，自称是与 Haze 的"唯一有意分歧"。
 * 结果是**除底栏外整屏没有像素** ⇒ 露出窗口底色 ⇒ 用户报「开启液态玻璃后整个页面变白」。
 * 现在：源 `record` 后 `drawLayer(contentLayer)` 回屏；模糊只挂 `effectLayer`。
 * **与 Haze 零分歧**。细节与五条约束见 `LiquidGlassSource.kt` 文件头。
 *
 * ## 🔴 为什么填充 / 高光 / 描边画在层 B 上，而不是层 A
 *
 * 层 A 上有 `renderEffect`：**在同一图层内先画填充再挂效果，填充自己也会被糊**（虽然
 * 半透明纯色糊了看不出，但上沿高光那条 1~6dp 的细带会被糊没 —— 而它恰恰是"玻璃"与
 * "塑料板"的观感分界）。所以视觉装饰一律画在**上层（层 B）的 `drawBehind`**：
 * 它盖在模糊结果之上，是清晰的。
 *
 * ## 2026-11-06：折射补上了，但没有走回读那条路
 *
 * 上面那段旧结论成立于「把背景 `toImageBitmap()` 再喂给 Paint.shader」的写法。
 * 现在 [glassRenderEffect] 用 `createRuntimeShaderEffect` 让 AGSL 直接采样
 * RenderNode 自己的内容，与模糊合成一条 RenderEffect 链 —— 全程留在 GPU，
 * 不需要每帧回读。细节与三档降级见 `LiquidGlassOptics.kt` 文件头。
 *
 * ⇒ 当前观感 = 模糊 + AGSL 边缘折射/分色（API 33+） + 上沿高光 / 下沿暗线 /
 *   内描边（所有版本）。低版本或 shader 创建失败时自动退回「仅模糊 + 静态光学装饰」。
 *
 * ## 2026-11-11 第七轮（#281）：常态磨砂与液态玻璃**共用这条链路**
 *
 * 原来「关液态玻璃」= 一块不透明 `Surface`，用户要「平常状态也能隐约看到下方内容」。
 * 本轮把开关语义从「有没有模糊」改成「哪种材质」：[DockMaterial.Frosted] 用更大半径的
 * 模糊 + 更实的填充、不挂 AGSL；[DockMaterial.Liquid] 保持全套光学。
 * ⚠️ 两档的层 A / 层 B / 坐标偏移 / 测量结果**完全一致**，只是效果链末端与绘制层数不同。
 *
 * ## 2026-11-12 第八轮（#282）：去掉细边线 + 中心更透、边缘更立
 *
 * 用户两条反馈：① 两档底栏外框都有一圈「很小很小的边线」，视觉效果不好；
 * ② 开液态玻璃后「透明效果还是不够」。根因分别是旧第 ⑧ 层那圈 1dp 整圈内描边
 * （两档共有）与 #281 回提后的 0.50/0.62 填充。
 *
 * ⚠️ 这不是把 #281 的「回提防薄」推翻重来：#281 补的**边缘厚度**（镜面 rim 0.62 /
 *   内阴影 0.26 / 上沿高光 0.48 / 8dp 阴影）本轮**一个不动**，玻璃的「自我」由边缘提供，
 *   不再依赖中心填充的浓度。所以本轮只把中心填充降到 0.44/0.56、去掉那圈细线，
 *   并提中心 clarity / 降下沿渐晕 ⇒ **中心更透、边缘更立**，既回应「不够透」又不会变薄。
 *   模糊半径（24dp / 30dp）也保持 #281 口径不动，避免「越改越糊 / 越改越薄」来回摇摆。
 *
 * ## 2026-11-12 第九轮（#283）：深色档「外围脏」= 白高光 + 黑内阴影 + 黑外影全开满
 *
 * 用户反馈「深色模式下，常态化底栏和开启液态玻璃后，底栏外围有点脏脏的，
 * 周围的光照与深色模式对比存在问题」，并要求「仔细看看优秀的项目是如何处理的」。
 * 取证三条规范：
 * 1. Material 官方深色规范：深色下 elevation 靠**表面色阶**（越高越亮）表达，
 *    并明确 "Don't use light glows in place of dark shadows"；M3 elevation 规则把
 *    自定义 `Modifier.shadow(8.dp)` 列为反模式（`Surface(tonalElevation)` 才是正解）。
 * 2. iOS 26 / Apple 设计资源：深色玻璃 tint/stroke 用 `white 0.10`、specular 高光
 *    **从 0.1–0.2 起步**、阴影只留 mild（`shadowOpacity 0.12`）；并直接警告
 *    「blur + tint + gloss + shadow + stroke 全开满 ⇒ card turns into muddy gray」。
 * 3. 玻璃拟态深色口径：面板白仅 5%–12%，玻璃自身保持中性、亮度来自背后内容。
 *
 * 本文件此前恰好三者全开满：`sheen = Color.White` 配 0.48/0.62 高光、
 * `Color.Black` 3dp 内阴影与下沿渐晕、外层 8dp 黑 elevation 阴影 ⇒ 近黑底上
 * 白边刺眼、黑影与黑内阴影糊成一圈灰黑脏晕。
 *
 * ⇒ 引入**深色光照档**（`glassLighting()` 一处定义、全链路一致）：[LiquidGlassStyle.sheenScale] /
 *    [LiquidGlassStyle.shadeScale] / [LiquidGlassStyle.shadowElevation]。所有白色高光
 *    走 `style.sheenAt(...)`、所有黑色暗部走 `style.shadeAt(...)`，深色下分别按
 *    [LiquidGlass.DARK_SHEEN_SCALE] / [LiquidGlass.DARK_SHADE_SCALE] 收敛，
 *    外圈阴影降到 [LiquidGlass.DarkShadowElevation]；**浅色档一个数值没动**。
 * ⚠️ `style.sheen` 仍是 `Color.White`（受光边不随主题变色，既有单测继续钉住），
 *    收敛的是**强度**不是色相 —— 所以 #281 的边缘厚度判据（rim / 内阴影宽度 /
 *    模糊半径 / 填充）全部保留，本轮不改透明度、不回退 #282 的去细边线。
 * ⚠️ AGSL 里的 `SHADER_CLARITY` 不动：它照亮的是「透出来的内容」而非玻璃表面，
 *    0.075 本就极淡，且深色下模糊内容偏暗正需要这点提亮。
 */

/**
 * 2026-11-11 第七轮（#281）：底栏材质**分档**。
 *
 * 11-09 那轮为了「淡淡看到下方条目」把模糊 24→18dp、填充 0.40→0.38/0.52、
 * 阴影 8→6dp 一路调淡；#280 又只补了动态光学。用户这轮反馈「质感和通透感还很薄、
 * 整体效果不强」—— 根因不是**不够透**，是**透得没有玻璃的自我**：一大片 0.38 的
 * 半透明盖在 18dp 模糊上，背后的条目形状还读得出来，和图标抢视觉，边界又薄，
 * 结果既不像玻璃也不像板。
 *
 * ⇒ 本轮反向修正：模糊加大（透出来的是**色块**而不是可辨文字），填充才有余量回提；
 *   再补沿轮廓的**内阴影**做厚度。两件事分开：
 *
 * | 材质 | 开关 | 模糊 | 填充 | 光学 |
 * |---|---|---|---|---|
 * | [DockMaterial.Frosted] | 关（默认） | 30dp | 0.74 / 0.80 | 静态磨砂，无 AGSL / 无流光 |
 * | [DockMaterial.Liquid] | 开 | 24dp | 0.44 / 0.56 | AGSL 折射 / 分色 / 跟手流光 |
 *
 * ⚠️ 两档**共用同一条**「源 → 效果层 → 消费」链路与同一个 [LiquidGlassLayer]，
 *    不另起一套采样 —— 本项目已因「同一规则写两处」栽过三次（#120/#193/#195）。
 * ⚠️ 只改观感；采样、层级、坐标偏移、底栏边界与大小一行未动。
 * ⚠️ #282 把 Liquid 填充从 0.50/0.62 再降到 0.44/0.56（用户「透明效果不够」），
 *    Frosted 保持 0.74/0.80 不动；两档边界仍靠 rim / 内阴影，不靠填充浓度。
 */

/**
 * 底栏材质档位。
 *
 * @property Frosted 常态磨砂：更实的填充 + 更大的模糊，隐约透出下方内容的色块，
 *   不折射、不流光、不跟手 —— 「平常状态」应当安静。
 * @property Liquid 液态玻璃：更透、有边缘折射 / 色散 / 按压流光 / 跟随手指的高光。
 */
enum class DockMaterial { Frosted, Liquid }

/** 设置开关 → 材质。抽成纯函数是为了 JVM 单测能钉住「开关关 = 磨砂而不是实色」。 */
internal fun dockMaterialOf(liquidGlass: Boolean): DockMaterial =
    if (liquidGlass) DockMaterial.Liquid else DockMaterial.Frosted

/**
 * 液态玻璃的视觉参数（集中一处，避免各处拼参数导致观感漂移）。
 *
 * ## 2026-11-09 精装修：从 thin 调淡到 ultraThin 与 thin 之间
 *
 * 用户装机后要的是「透过底栏**淡淡**看到下方密码条目」，而原来的 thin 档偏实。
 * 这一轮把填充与三层装饰一起压淡，但**不动任何结构**：
 * 源→消费分离、`drawGlass` 的绘制顺序、降级档全不透明、采样偏移，一行未改。
 *
 * ⚠️ 硬边界（`8.4-UI·观感-part3.md` + `LiquidGlassTest` 反向锁定）：
 * 1. 填充 alpha 必须 `< 1f` 且 **深色 > 浅色**（深色背景糊完接近黑，太薄会分不清边界）；
 * 2. `FALLBACK_ALPHA` **保持 1f** —— API 30 及以下没有真模糊，半透明会让列表文字穿栏；
 *    本轮调淡只对「真模糊档」生效，降级档仍是实色底栏；
 * 3. 不在 `ui/glass/` 之外另叠半透明蒙层假装磨砂（会和真模糊打架）。
 */
object LiquidGlass {
    /**
     * 填充不透明度 —— 基准取自 chrisbanes/Haze 的 `HazeMaterials`（Apache-2.0）：
     *
     * | 档位 | light | dark |
     * |---|---|---|
     * | ultraThin | 0.35 | 0.55 |
     * | thin | 0.60 | 0.65 |
     * | regular | 0.73 | 0.80 |
     * | thick | 0.83 | 0.90 |
     * | ultraThick | 0.92 | 0.97 |
     *
     * 第一版取的 0.62 / 0.48（**深色比浅色更透**）是拍脑袋定的，方向反了：
     * 深色主题下背景本身更暗、模糊结果更接近黑，填充再薄就分不清"玻璃"与"背景"。
     * Haze 五档**全部是深色更实**。
     *
 * ⇒ 旧值取 **thin**（0.60 / 0.65）；精装修先降到 0.40 / 0.55，
 *    22:20 用户真机反馈「常态还是看不到条目」后再降到 0.38 / 0.52。
 *
 * ⚠️ **2026-11-11 #281 反向修正**：连续两轮调淡之后，用户反馈「质感和通透感还很薄、
 *    整体效果不强」。玻璃感来自「透出的内容」与「玻璃自身」的**对比**，不是越透越好：
 *    0.38 的填充几乎没有自我，只剩一层雾。本轮回提到 **0.50 / 0.62**
 *    （仍在 ultraThin 与 thin 之间），同时把模糊从 18dp 提到 24dp ——
 *    模糊更充分 ⇒ 透出来的是柔和色块而非可辨文字 ⇒ 填充回提也不会挡内容。
 *
 * ⚠️ **2026-11-12 #282 再降到 0.44 / 0.56**：用户这轮反馈「开液态玻璃后透明效果
 *    还是不够」。与 #281 的「薄」不矛盾 —— 那轮缺的是**玻璃的自我**，已由 rim / 内阴影 /
 *    高光 / 阴影这圈**边缘厚度**补齐；这轮要的是**中心能看到更多下方内容**，
 *    所以只降中心填充、保留全部边缘。0.44 仍高于 #280 之前的 0.38 薄档，
 *    不会退回「一大片雾」。⚠️ `LiquidGlassTest` 的 0.45 下界同步作废为 0.42（留痕）。
 *
 * ⚠️ **2026-12-21 标准配方（方案 A）**：模糊半径 24dp → 5dp 后，「填充够不够实」
 *    这个前提也变了 —— 模糊变小后不再需要那么实。浅色 0.44 → **0.34**、深色
 *    0.56 → **0.46**（保持「深色更实」的差），浅色 0.34 与 liquid-glass-dock 的
 *    浅色 tint 34% 同档。
 */
// ⚠️ 2026-12-24 用户真机反馈「底栏液态玻璃强度太高，按钮文字与选中态看不清，但折射好看」：
//    在 Haze Glass 链路上填充重新提到浅 0.46 / 深 0.58，让文字与选中 pill 在折射背景上有对比；
//    同时把 Haze `clear` 的折射强度/位移/细节调低（见 `LiquidGlassLayer`），保留折射观感。
const val FILL_ALPHA_LIGHT = 0.52f
const val FILL_ALPHA_DARK = 0.64f

/** Haze Glass「液态玻璃」档的光学参数（2026-12-24 晚：折射更可读 + 中性白 tint 修脏灰）。 */
const val LIQUID_HAZE_REFRACTION_STRENGTH = 0.62f
const val GLASS_INTERACTION_LIGHT_RADIUS = 0.7f
// 2026-12-25：折射带从 0.28 扩到 0.42、按压折射倍率提到 1.8（Haze 上限 2.0），
// 配合以手指为轴的材质局部收缩 0.94，让「透镜放大」在真机上真正可读。
const val LIQUID_HAZE_REFRACTION_HEIGHT = 0.42f
const val LIQUID_PRESS_REFRACTION = 1.8f
const val LIQUID_PRESS_MATERIAL_SCALE = 0.94f
const val LIQUID_HAZE_REFRACTION_DETAIL = 0.40f
const val LIQUID_HAZE_DEPTH = 0.80f
val LIQUID_HAZE_REFRACTION_DISPLACEMENT = 38.dp
val LIQUID_HAZE_BLUR_RADIUS = 7.dp

/**
 * Haze Glass 液态玻璃档的**中性白 tint**（叠在折射后的内容上，不是底色）。
 *
 * 为什么不用 `style.fill`：它是主题 `surfaceContainerHigh` 的灰白（浅色 ~#EBEAE9）/
 * 深灰（#282827），而这是**冷灰色**不是彩色玻璃 —— 叠上模糊后整块发灰发脏
 * （用户 2026-12-24「底栏看起来脏兮兮的、灰暗」）。改用中性白薄 tint：
 * 浅色 0.14 让透出来的条目色彩更干净、更亮；深色 0.10 只提一点「玻璃白」而不发灰。
 * 符合 Apple Liquid Glass / Haze 示例里 tint 用 `Color.White.copy(alpha = 0.16f)` 的口径。
 */
const val LIQUID_TINT_ALPHA_LIGHT = 0.14f
const val LIQUID_TINT_ALPHA_DARK = 0.10f
const val LIQUID_SPECULAR_ALPHA_LIGHT = 0.58f
const val LIQUID_SPECULAR_ALPHA_DARK = 0.42f
const val LIQUID_EDGE_SHADOW_ALPHA_LIGHT = 0.12f
const val LIQUID_EDGE_SHADOW_ALPHA_DARK = 0.24f
// 2026-12-25：环境色响应从 0.35/0.22 收敛到 0.14/0.08。
// 真机实测「密码页（列表铺到底）底栏均值 228.5 vs 卡包页（底栏下留白）209.7」：
// 高 ambientResponse 让玻璃颜色随背后有无条目大幅漂移，留白页掉成灰板。
// 收敛后底栏亮度由自身 tint + 常驻采光负责，环境色只作轻微呼应。
const val LIQUID_AMBIENT_ALPHA_LIGHT = 0.14f
const val LIQUID_AMBIENT_ALPHA_DARK = 0.08f
const val LIQUID_CHROMA_LIGHT = 0.14f
const val LIQUID_CHROMA_DARK = 0.12f
const val FROSTED_SPECULAR_ALPHA_LIGHT = 0.45f
const val FROSTED_SPECULAR_ALPHA_DARK = 0.38f
const val FROSTED_EDGE_SHADOW_ALPHA_LIGHT = 0.12f
const val FROSTED_EDGE_SHADOW_ALPHA_DARK = 0.20f
const val FROSTED_AMBIENT_ALPHA_LIGHT = 0.15f
const val FROSTED_AMBIENT_ALPHA_DARK = 0.08f
const val LIQUID_LIGHT_BIAS_VERTICAL = -0.6f
const val LIQUID_LIGHT_BIAS_HORIZONTAL = 0f

/**
 * 常态**磨砂**档的填充不透明度（#281 新增）。
 *
 * 取 Haze `regular`（0.73 / 0.80）口径：用户要的是「隐约看到下方内容」，
 * 不是「透过底栏读列表」。比液态玻璃明显更实，两档一眼能分出来，开关才有意义。
 * 30dp 模糊 + 0.74/0.80 填充 ⇒ 只剩色块轮廓，文字完全不可读，图标对比度也稳。
 */
const val FROSTED_FILL_ALPHA_LIGHT = 0.74f
const val FROSTED_FILL_ALPHA_DARK = 0.80f

/**
 * 两档模糊半径：磨砂比液态玻璃更"雾"，符合「磨砂」而非「清玻璃」的语义。
 *
 * ⚠️ **2026-12-21 标准配方（方案 A）**：液态玻璃 24 → **5dp**。
 *    模糊 >20dp 会把下方内容糊成一块灰雾、折射没有可弯折的高频细节 ——
 *    这正是 24dp 那版「像磨砂板而不像液态玻璃」的根因（liquid-glass-dock：
 *    「模糊要小」；liquid-miuix：折射位移 ≥ 2× 模糊半径）。
 *    折射同步抬到 [LiquidGlass.RefractionDepth] = 14dp（2.8×）。
 */
val LiquidBlurRadius = 5.dp
val FrostedBlurRadius = 30.dp

    /**
     * 降级（无模糊硬件能力）时**直接画实色**，而不是"半透明 + 一点补偿"。
     *
     * Haze 的做法同样是降级成 flat scrim（`fallbackColorEffect`），而不是留半透明糊弄：
     * 半透明的底栏浮在滚动内容上，文字会**穿过**底栏（读不清），那才是真正不可用的状态。
     * ⇒ 无模糊 = 主题色 `surfaceContainerHigh` **全不透明**，观感等同第一版的实心底栏。
     * ⚠️ 本轮「默认开」在低版本走的就是这一档，所以默认开不会造成可用性回退。
     */
    const val FALLBACK_ALPHA = 1f

    /** 上沿高光带高（占整体高度的比例）。#281：0.16 → 0.20，边界受光面更可读。 */
    const val EDGE_HIGHLIGHT_FRACTION = 0.20f

    /**
     * 上沿高光透明度（0.55 → 0.32 → **0.42**）。
     *
     * 22:37 用户反馈「玻璃效果看不出来」：填充已经很透，但当列表条目不足一屏、
     * 或静止时胶囊后面恰好是空白，透出来的就是**纯背景** —— 此时唯一能证明
     * 「这是一块玻璃而不是实色板」的，只剩上沿高光与内描边。
     * ⇒ 适度回提装饰，但不回到 0.55 那种塑料感；填充透明度保持不变。
     */
    const val TOP_SHEEN_ALPHA = 0.48f

    /** 磨砂档上沿高光：刻意比液态玻璃淡，保持「平常状态」的安静。 */
    const val FROSTED_TOP_SHEEN_ALPHA = 0.18f

    /** 内描边透明度（深色下白描边要更淡；单测钉住 dark < light）。 */
    const val STROKE_ALPHA_LIGHT = 0.42f
    const val STROKE_ALPHA_DARK = 0.28f

    /** 磨砂档内描边：填充已经很实，描边再重会变成塑料圈。 */
    const val FROSTED_STROKE_ALPHA_LIGHT = 0.26f
    const val FROSTED_STROKE_ALPHA_DARK = 0.16f

    /**
     * 阴影高度（8 → 6 → **8dp**，仅浅色档）。
     *
     * 11-09 因「玻璃调淡」把它降到 6dp；#281 填充回提、又补了内阴影，
     * 8dp 才把半透明胶囊从滚动内容里托起来，不会重新压成塑料板。
     *
     * ⚠️ #283：深色档不走这个值，改用 [DarkShadowElevation] —— 见其 KDoc。
     */
    val ShadowElevation = 8.dp

    /**
     * 深色档外圈阴影（#283）：8dp → **2dp**。
     *
     * Material 官方深色规范：深色下 elevation 靠**表面色阶**表达（越高越亮），
     * 并明确 "Don't use light glows in place of dark shadows"；M3 elevation 规则也把
     * 自定义 `Modifier.shadow(8.dp)` 列为反模式。本项目底栏已经用
     * `surfaceContainerHigh` 这一档色角色表达层次，再叠一圈 8dp 黑影，在近黑底上
     * 既托不起来、又和黑色内阴影连成一片灰黑脏晕 —— 正是用户说的「外围有点脏脏的」。
     *
     * ⇒ 深色只留极轻的一圈（对齐 Apple「Shadows: keep them mild」，
     *    `shadowOpacity 0.12`）；浅色档 8dp 完全不动。
     */
    val DarkShadowElevation = 2.dp

    /**
     * 深色档**白色高光**强度缩放（#283）。
     *
     * Apple 深色玻璃的 specular 从 0.1–0.2 起步、tint 用 `white 0.10`；
     * 玻璃拟态深色口径是面板白 5%–12%。本项目深色下仍用 `Color.White` 配
     * 0.48 上沿高光 / 0.62 镜面 rim，等于把浅色档的光照强度原样搬到近黑底上 ⇒
     * 白边刺眼、与黑内阴影叠出脏灰。0.35 把 0.48 → 0.17、0.62 → 0.22，
     * 落在规范建议的区间；收敛的是**强度**，`sheen` 色相仍恒为白（既有单测钉住）。
     */
    const val DARK_SHEEN_SCALE = 0.35f

    /**
     * 深色档**黑色暗部**强度缩放（#283）。
     *
     * 3dp `Color.Black` 内阴影、下沿黑渐晕、`RIM_LINE_ALPHA` 黑线在浅色底上读作
     * 「玻璃的厚度」；在深色底上是黑上加黑 —— 厚度读不出来，只糊成一圈污渍。
     * 0.45 保留方向感（上淡下暗仍成立），但不再压出脏边。
     */
    const val DARK_SHADE_SCALE = 0.45f

    // ── 2026-11-10 第四轮：沿轮廓的光学规格 ──────────────────────────────
    //
    // 旧实现用 `drawRect` 画「顶部 1dp 亮线 + 矩形内描边 + 底部矩形暗线」，
    // 外层 `.clip(Pill)` 之后，药丸**两端半圆既没有高光也没有描边** ⇒ 玻璃看起来
    // 像「上下有边、左右没边」的一块板。真实液态玻璃的边界靠**沿轮廓**的
    // specular rim 定义（iOS 26 HIG / PrismalAGSL / LiquidGlassBar 口径一致）。
    // ⇒ 现在填充 / 高光带 / 镜面 rim / 内描边一律按 [Shape] 的 Outline 画。

    /** 背景饱和度增益。1 = 原样；Haze vibrancy / Prismal saturation 常用 1.3~1.5。2026-12-21 标准配方：1.38 → 1.50。 */
    const val SATURATION = 1.50f

    /** 镜面 rim 线宽。#281：1.6 → 2dp，边界才有"玻璃有厚度"而不是"画了条边"。 */
    val SpecularWidth = 2.dp

    /** 镜面 rim 上沿强度（垂直渐变起点）。#281：0.52 → 0.62，配合回提的填充拉开层次。 */
    const val SPECULAR_ALPHA = 0.62f

    /** 磨砂档镜面 rim：只留一条极弱受光边，不与液态玻璃抢"玻璃感"。 */
    const val FROSTED_SPECULAR_ALPHA = 0.24f

    // ── 2026-11-11 第七轮（#281）：沿轮廓的**内阴影** ──────────────────
    //
    // 之前只有「上沿高光 + 一圈内描边」，边缘缺少暗部 ⇒ 玻璃像是"贴"在内容上，
    // 没有厚度、也不浮起。真实玻璃的厚边来自全内反射：上沿受光、下沿偏暗，
    // 侧沿介于两者之间。这里沿 Outline 描一圈带垂直渐变的 Stroke，中心透明、
    // 下沿最暗；层 B 已 `.clip(shape)`，描边外侧那一半会被裁掉 ⇒ 正好是内阴影。
    // ⚠️ 与其余装饰同口径：只画颜色、不碰尺寸，圆角两端连续不断。

    /** 液态玻璃内阴影峰值（下沿）。 */
    const val INNER_SHADOW_ALPHA = 0.26f

    /** 磨砂档内阴影峰值：填充更实，暗边要更轻，否则整圈发灰。 */
    const val FROSTED_INNER_SHADOW_ALPHA = 0.12f

    /** 内阴影上沿保留的暗度比例（上沿主要受光，不该和下沿一样暗）。 */
    const val INNER_SHADOW_TOP_FACTOR = 0.15f

    /** 内阴影沿轮廓的描边宽度。比镜面 rim 宽，读作"厚度"而不是"又一条亮线"。 */
    val InnerShadowWidth = 3.dp

    /** 镜面 rim 侧沿强度（渐变中段，明显弱于上沿，形成方向感）。 */
    const val SPECULAR_TAIL_ALPHA = 0.10f

    /** 内描边宽度：与镜面 rim 分工 —— 后者给"光"，前者给"与背景的分界"。 */
    val InnerStrokeWidth = 1.dp

    /**
     * 边缘折射位移深度（喂给 AGSL 的 `uDepth`）。
     *
     * 2026-12-21 标准配方：5 → **14dp**（= 2.8× 模糊半径 5dp，满足「折射 ≥ 2× 模糊半径」）。
     */
    val RefractionDepth = 14.dp

    /** 边缘 RGB 分色幅度（喂给 AGSL 的 `uPart`）。2026-12-21 标准配方：1.2 → 2.8dp。 */
    val ChromaticAberration = 2.8.dp

    /** 按压时折射深度的增量比例：玻璃被"按厚"，而不改变胶囊尺寸。 */
    const val PRESS_REFRACTION_GAIN = 0.35f

    /** 按压时镜面 rim 的增亮比例。 */
    const val PRESS_SHEEN_GAIN = 0.45f

    /** 按压焦点高光峰值：光源落在被按 tab 的上沿。 */
    const val FOCUS_SHEEN_ALPHA = 0.62f

    /** 焦点高光半径占胶囊宽度的比例。 */
    const val FOCUS_RADIUS_FRACTION = 0.60f

    /** 焦点高光比镜面 rim 略宽，才能读作"光晕扫过"而不是"又一条边"。 */
    const val FOCUS_WIDTH_FACTOR = 1.5f

    // ── 2026-11-10 第五轮（#278 玻璃精修，参考 FlClash / prism_ui）──────────
    //
    // FlClash 的底栏玻璃（plugins/prism_ui，liquid_glass.frag + navigation_dock.dart）
    // 在触摸时做三件事，本轮搬的是其中最"值钱"的一件：
    // ① 触摸光晕：`uGlow(center, strength, reach)`，径向高斯，加在被按位置而**不是槽中心**
    //   （"UIKit lights the bar from the finger"）；strength = peak * press²（压得越深越亮），
    //   亮起 120ms / 熄灭 360ms 非对称。② 透镜位移带：折射沿法线在 rim 附近的一条带内最强。
    //   ③ 色散沿法线镜像方向分开红蓝。②③ 上一轮已有对应物（uDepth/uPart），本轮只补 ①。
    //
    // ⚠️ 光晕是纯 shader uniform：底栏边界、大小、内容测量全程不变 —— 与第四轮同一条硬边界。

    /** 触摸光晕峰值（径向高斯的中心强度，会再乘 intensity²）。FlClash 用 0.06+wash，本项目的底栏更窄，取大些。 */
    const val TOUCH_GLOW_PEAK = 0.32f

    /**
     * 触摸光晕**半径** = 胶囊高度 × 该系数。
     *
     * 🔴 2026-11-11 第六轮：从 0.9 改为 **0.42**。旧值不是"太大"的问题，是**量纲错了**：
     * #278 的 shader 写 `exp(-d² / uGlow.w)`，数学上把 w 当**方差**用，而这里传的是**半径**
     * ⇒ 实际可见半径只有 `√w`。以 60dp 胶囊 ≈156px 算，旧值 w≈140px 时光晕只有 ≈12px，
     * 真机上几乎看不见 —— 用户说的「点击的那种流光没做出来」就是它。
     * 现在 shader 改成 `exp(-d² / w²)`，w 才是真半径；0.42 × 156 ≈ 65px，
     * 光晕覆盖约大半个胶囊高度，读作"从手指亮开"而不是一个白点。
     */
    const val TOUCH_GLOW_REACH_FACTOR = 0.42f

    // ── 2026-11-11 第六轮：通透厚度 + 表面流光 + 按压透镜 ──────────────
    //
    // #277 把折射/色散/光晕全放进 API 33+ 的 AGSL，#278 又只补了 shader 内的光晕。
    // 后果有两个：① Android 12/12L（31-32）只能看到模糊 + 静态 rim，点按时玻璃毫无光学反应；
    // ② 光晕画在层 A（模糊背景）上，又被层 B 的 0.38/0.52 实色填充盖掉一层 ⇒ 双重衰减。
    //
    // ⇒ 本轮把「玻璃表面」的活搬回层 B 的 drawBehind：厚度感（静态）与流光（按压）
    //   一律沿 Outline 填充，画在填充之上、图标之下，**覆盖 31+ 所有真模糊档**，
    //   不依赖 AGSL。shader 只保留"透出来的内容"该有的折射 / 透镜 / 分色。
    // ⚠️ 与第四/第五轮同一条硬边界：全部只改颜色与渐变中心，不碰任何尺寸。

    /**
     * 玻璃中心「通透」提亮峰值（静态，沿轮廓填充的**横向三段渐变**）。抵消模糊后的灰雾感。
     *
     * ⚠️ 刻意不用径向渐变：胶囊宽高比 ≈6:1，按宽度取半径会在高度方向铺满整条底栏，
     *    「中心亮、两端淡」完全读不出来 —— 见 [INNER_VIGNETTE_START_FRACTION]。
     * ⚠️ #282：0.10 → **0.13**，配合更低的填充让中心读作「亮而清的玻璃」而不是「灰雾」；
     *    仍是极淡增益（单测上界 0.4），不是往玻璃上糊白。
     */
    const val INNER_CLARITY_ALPHA = 0.13f

    /** 下沿渐晕峰值：与中心提亮配对，做出上透下压的厚度，而不是一块平板。#282：0.09 → 0.06，别把下沿压太暗。 */
    const val INNER_VIGNETTE_ALPHA = 0.06f

    /**
     * 表面流光内部光斑峰值（再乘 intensity²）。
     *
     * 关键在**画在哪**：它在层 B 的 drawBehind、填充之上，所以不会被填充吃掉；
     * 与 shader 里那个照亮模糊背景的 `uGlow` 是两层，一内一表，才有玻璃的层次。
     */
    const val SURFACE_GLOW_ALPHA = 0.30f

    /** 表面光斑半径 = 胶囊宽度 × 该系数（比 shader 光晕宽，读作"表面反射"）。 */
    const val SURFACE_GLOW_RADIUS_FRACTION = 0.34f

    /** 斜向扫光带峰值（乘 intensity）：一条随手指横向移动的高光带，不是又一个斑点。 */
    const val SWEEP_ALPHA = 0.16f

    /** 扫光带宽度占胶囊宽度的比例。 */
    const val SWEEP_WIDTH_FRACTION = 0.42f

    /** 扫光带倾斜量（终点相对起点的竖直偏移，占胶囊高度比例）。 */
    const val SWEEP_TILT_FRACTION = 0.85f

    /** 按压透镜：手指下内容被径向推开的强度（乘 uGlow.z 与 uDepth，喂给 AGSL）。 */
    const val LENS_STRENGTH = 2.0f

    /** shader 内玻璃中心提亮（33+ 档与 31-32 的 [INNER_CLARITY_ALPHA] 同职责）。#282：0.055 → 0.075，透出的内容更清。 */
    const val SHADER_CLARITY = 0.075f

    // 几何比例也进参数表：detekt `MagicNumber` 会钉住 `Brush` 实参里的裸浮点，
    // 且「参数集中一处」本来就是本文件的纪律。
    /**
     * 下沿渐晕起点（占胶囊高度比例）：之上完全不压暗，保住中心通透。
     *
     * ⚠️ 通透提亮刻意**不用** `Brush.radialGradient`：胶囊宽高比 ≈6:1，按宽度取半径
     * 会在高度方向铺满整条底栏，「中心亮、两端淡」完全读不出来。改用横向三段线性渐变。
     */
    const val INNER_VIGNETTE_START_FRACTION = 0.52f

    /** 扫光带半宽系数：把"全宽比例"折成单侧半宽。 */
    const val SWEEP_HALF_FACTOR = 0.5f

    /**
     * 下沿暗线的**基准 alpha**（#283 由 `Color` 常量改为标量）。
     *
     * 固定黑叠 alpha，不随主题反色（玻璃的暗边在两个主题里都是暗的）。
     * #281：0.10 → 0.18，原来那条下沿暗线几乎看不见，玻璃读不出"压在内容上"。
     * ⚠️ #283：深色下由 `style.shadeAt(RIM_LINE_ALPHA)` 再乘 `shadeScale` —— 改成标量
     *    才能让「同一个暗部口径」走统一的深色收敛，不再留一处绕开缩放的死常量。
     */
    const val RIM_LINE_ALPHA = 0.18f
}

/**
 * 按压联动参数（2026-11-10 第四轮）。
 *
 * ⚠️ **纯绘制参数，绝不含任何尺寸**：`drawGlass` 只拿它调高光强度与光源位置，
 * `liquidGlassBackdrop` 只拿 [intensity] 调折射深度。两者都不碰 `Modifier.size/height/
 * width/padding` —— 底栏的高度、留白、圆角**不随按压变化**。
 * 这是 #205「底栏高度塌 0」之后定下的边界：**观感状态不许参与测量**。
 *
 * @param intensity 0（松手）→ 1（按住），由 spring 驱动。
 * @param focusX 光源水平位置，0（最左）→ 1（最右）；#278 起是**手指的精确位置**，
 *   松手时回 0.5（居中）—— 之前是槽中心，FlClash 口径是"光跟着手指"。
 * @param focusY 光源垂直位置，0（顶沿）→ 1（底沿）；手指在胶囊内的高度，松手回 0.5。
 */
data class GlassPress(
    val intensity: Float = 0f,
    val focusX: Float = 0.5f,
    val focusY: Float = 0.5f,
)

/**
 * 无按压时的常量 State。
 *
 * ⚠️ [LiquidGlassLayer] 收的是 `State<GlassPress>` 而不是裸值：按压是 spring 动画，
 * 若把值传进来，`VaultixBottomDock` 每帧都会在**组合期**读它 ⇒ 整条底栏（5 个 tab、
 * 各自的 `animateFloatAsState`）每帧重组，按压那 200ms 最容易掉帧。
 * 收 State 后只在 `drawBehind` / `drawWithContent` 的**绘制阶段**读 `.value`，
 * Compose 只 invalidate 绘制、不重组 content —— 动画期间零重组。
 */
internal val NoGlassPress: State<GlassPress> = mutableStateOf(GlassPress())

/**
 * 系统是否支持**真模糊**。
 *
 * 只有 API 31+ 可以。低版本返回 false，UI 侧据此给出"降级为实心底栏"的说明 ——
 * **不要静默降级**：用户打开开关却看不到模糊，会以为开关坏了。
 *
 * @param sdkInt 显式入参只为可单测；业务代码不要传。
 */
fun isLiquidGlassBlurSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.S

/**
 * 是否真的会把模糊挂上去（开关 × 系统能力）。
 *
 * 抽成纯函数是为了能在 JVM 单测里验证门槛逻辑 —— `RenderEffect` 本身在单测环境拿不到。
 */
internal fun shouldApplyBlur(requested: Boolean, sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    requested && isLiquidGlassBlurSupported(sdkInt)

/**
 * 液态玻璃的绘制参数（由调用方从主题取，本文件不读 `MaterialTheme`）。
 *
 * @param fill **必须带 alpha**（真模糊档）：不透明的填充会把模糊结果整块盖掉。
 * @param stroke 仅降级实色档用的分界描边色（#282 起真模糊两档不画这圈细线）。
 * @param sheen 上沿高光色（固定白，深色下仍成立）。
 * @param sheenScale #283 白色受光的**强度档**：浅色 1f、深色 [LiquidGlass.DARK_SHEEN_SCALE]。
 * @param shadeScale #283 黑色暗部的**强度档**：浅色 1f、深色 [LiquidGlass.DARK_SHADE_SCALE]。
 * @param shadowElevation #283 外圈阴影：深色 [LiquidGlass.DarkShadowElevation]，浅色
 *   [LiquidGlass.ShadowElevation]。由 style 携带，绘制层与布局层读的是**同一个值**。
 *
 * ## ⚠️ 为什么色相不变、只收敛强度
 *
 * 深色下把白高光改成灰、或把黑内阴影改成浅色，都会让玻璃失去「受光 / 背光」的方向感；
 * Material 官方也明确 "Don't use light glows in place of dark shadows"。所以改的是**强度**：
 * 所有白色走 [sheenAt]、所有黑色走 [shadeAt]，一处定义、全链路一致，
 * 不留任何一处绕开缩放的死常量（#283 把 `RimLineColor` 改成标量正是为此）。
 */
data class LiquidGlassStyle(
    val fill: Color,
    val stroke: Color,
    val sheen: Color,
    val sheenScale: Float = 1f,
    val shadeScale: Float = 1f,
    val shadowElevation: Dp = LiquidGlass.ShadowElevation,
) {
    /** 白色受光的唯一出口：深色档按 [sheenScale] 收敛 alpha，色相仍是 [sheen]。 */
    fun sheenAt(alpha: Float): Color =
        sheen.copy(alpha = (alpha * sheenScale).coerceIn(0f, 1f))

    /** 黑色暗部的唯一出口：固定黑叠 alpha，深色档按 [shadeScale] 收敛。 */
    fun shadeAt(alpha: Float): Color =
        Color.Black.copy(alpha = (alpha * shadeScale).coerceIn(0f, 1f))
}

/**
 * #283 深色光照档的**单一定义点**。
 *
 * 抽成纯函数有两个理由：① `liquidGlassStyle` 已经有填充 / 描边两组 `when`，再塞三个
 * `if (darkTheme)` 会撞 detekt `CyclomaticComplexMethod ≤14`；② 更重要 —— 三个档位
 * （白高光 / 黑暗部 / 外圈阴影）本就该**一起**切换，散在三个 if 里将来极可能只改一处。
 * 浅色档三个值恒为「原样 / 原样 / 8dp」，一个数值没动。
 */
private data class GlassLighting(
    val sheenScale: Float,
    val shadeScale: Float,
    val shadowElevation: Dp,
)

private fun glassLighting(darkTheme: Boolean): GlassLighting = if (darkTheme) {
    GlassLighting(
        sheenScale = LiquidGlass.DARK_SHEEN_SCALE,
        shadeScale = LiquidGlass.DARK_SHADE_SCALE,
        shadowElevation = LiquidGlass.DarkShadowElevation,
    )
} else {
    GlassLighting(
        sheenScale = 1f,
        shadeScale = 1f,
        shadowElevation = LiquidGlass.ShadowElevation,
    )
}

/**
 * 按深浅色取一套风格。
 *
 * @param blurAvailable 有没有真模糊。**没有时填充直接拉到不透明**（见 [LiquidGlass.FALLBACK_ALPHA]）：
 *   这是"降级成实心底栏"，不是"半透明凑合"。
 * @param material #281 的两档材质。默认值 [DockMaterial.Liquid] 保证老调用点行为不变。
 *
 * ⚠️ #283：深色档额外带一套收敛后的光照强度与外圈阴影。填充 / 描边 / 模糊半径 /
 *    内阴影宽度这些「边缘厚度」参数一个没动 —— 本轮只治「外围脏」，不动玻璃的通透与形状。
 */
fun liquidGlassStyle(
    darkTheme: Boolean,
    surface: Color,
    onSurface: Color,
    blurAvailable: Boolean = true,
    material: DockMaterial = DockMaterial.Liquid,
): LiquidGlassStyle {
    val frosted = material == DockMaterial.Frosted
    val alpha = when {
        !blurAvailable -> LiquidGlass.FALLBACK_ALPHA
        frosted && darkTheme -> LiquidGlass.FROSTED_FILL_ALPHA_DARK
        frosted -> LiquidGlass.FROSTED_FILL_ALPHA_LIGHT
        darkTheme -> LiquidGlass.FILL_ALPHA_DARK
        else -> LiquidGlass.FILL_ALPHA_LIGHT
    }
    val strokeAlpha = when {
        frosted && darkTheme -> LiquidGlass.FROSTED_STROKE_ALPHA_DARK
        frosted -> LiquidGlass.FROSTED_STROKE_ALPHA_LIGHT
        darkTheme -> LiquidGlass.STROKE_ALPHA_DARK
        else -> LiquidGlass.STROKE_ALPHA_LIGHT
    }
    val lighting = glassLighting(darkTheme)
    return LiquidGlassStyle(
        fill = surface.copy(alpha = alpha),
        stroke = onSurface.copy(alpha = strokeAlpha),
        sheen = Color.White,
        sheenScale = lighting.sheenScale,
        shadeScale = lighting.shadeScale,
        shadowElevation = lighting.shadowElevation,
    )
}

/**
 * 原生模糊的创建已收进 `LiquidGlassOptics.androidBlurEffect`：那里还要把它作为
 * AGSL 链的内层复用，两处各写一遍会出现「模糊半径改了一处、另一处没改」的漂移。
 * 本文件的 `drawGlass` 只负责**不依赖平台**的静态光学装饰。
 */

/**
 * 液态玻璃图层（= 上面结构图里的"浮层"）。
 *
 * ## 🔴 本函数最长的一行注释：层 A 与层 B 必须**分开**
 *
 * ```kotlin
 * Box(modifier) {
 *     Box(Modifier.matchParentSize().liquidGlassBackdrop(…))   // ← 层 A：唯一带模糊的东西
 *     Box(Modifier.drawBehind { drawGlass(…) }) { content() }   // ← 层 B：图标，零模糊
 * }
 * ```
 *
 * 只要把这两件事写进**同一个** `Box` 的 modifier 链（第一版的写法），
 * `renderEffect` 就会连层 B 一起糊。要验证有没有写错，看**图标清不清晰**就够了。
 *
 * @param shape 外轮廓（底栏是药丸形）。
 * @param enabled 是否挂模糊链路。#281 起两档材质都传 true —— 开关决定的是
 *   [material]（磨砂 / 液态玻璃），不是"有没有模糊"。API < 31 时由 [shouldApplyBlur] 降级。
 * @param source 背景源；null 时等同一块纯色背景（预览 / 无源的场合）。
 * @param style 填充 / 描边 / 高光配色。
 * @param material #281 材质档位：只换模糊半径、是否走 AGSL、绘制哪几层光学装饰，
 *   **不换层级结构**。默认值保证老调用点仍是液态玻璃。
 */
@Composable
fun LiquidGlassLayer(
    shape: Shape,
    enabled: Boolean,
    style: LiquidGlassStyle,
    modifier: Modifier = Modifier,
    source: LiquidGlassSource? = null,
    material: DockMaterial = DockMaterial.Liquid,
    /** 按压联动。收 State 是为了在绘制阶段读值，动画期间不重组（见 [NoGlassPress]）。 */
    press: State<GlassPress> = NoGlassPress,
    /** Haze Glass 的按压交互源：与宿主按压手势共享，驱动跟手光照 / 折射 / 缩放。 */
    interactionSource: androidx.compose.foundation.interaction.InteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val blur = shouldApplyBlur(requested = enabled)
    // 2026-12-24 质感升级：底栏改为 Haze 2.1.0 Glass，复用主壳同一 HazeState，
    // 不再额外录整屏 contentLayer / 整屏 effectLayer；自研链路保留作无 HazeState 的回退。
    val hazeState = LocalVaultixHazeState.current
    if (blur && hazeState != null) {
        // 2026-12-24 晚（用户反馈「底栏脏兮兮、光照光强不对、灰暗」）：
        // ① 底色不再用主题冷灰 `style.fill`（浅色 0.52 的灰白 + 浅色板偏灰 ⇒ 整条发灰；
        //    深色 0.64 的深灰叠在暗底上 ⇒ 发脏）。改为 Haze 官方口径的**中性 tint**：
        //    浅色白 0.14 / 深色白 0.10（深色更「薄」但靠 rim 立边），玻璃的亮度来自背后内容。
        // ② 不再叠自绘 `drawGlassOverlay`：Haze Glass 自带 specular rim + edge shadow 高光，
        //    再画一圈 2dp 的 drawSpecularRim 就是**两道高光边**（真机上读作「边发虚、脏」）。
        // ③ 边缘高光/暗边走 Haze 的 specularIntensity / edgeShadow / ambientResponse，
        //    深色下按 Haze legacyDarkClear 配方收敛，浅色下按 clear 配方拉亮。
        // Haze Glass 只接受 RoundedCornerShape；原先把圆角写死 percent=50（CircleShape 恰好等价，
        // 但换别的外观就会不一致）。这里按调用方传入的 shape 取，不是 Rounded 才回退胶囊。
        val hazeShape = shape as? RoundedCornerShape ?: RoundedCornerShape(percent = 50)
        val glassStyle = rememberHazeGlassStyle(material = material, style = style, cornerShape = hazeShape)
        Box(
            modifier = modifier
                .clip(shape)
                .hazeGlass(
                    input = HazeInput.Sources(hazeState),
                    style = glassStyle,
                    performanceMode = HazePerformanceMode.Balanced,
                    interactionSource = interactionSource,
                    // 2026-12-25：按压透镜只缩放玻璃材质、以手指为轴心，按钮图标与文字不动
                    // ⇒ 有「按进玻璃、局部透镜隆起」的放大感，又不会让整条底栏跟着晃。
                    interactionTransformTarget = GlassTransformTarget.MaterialOnly,
                    interactionTransformPivot = GlassTransformPivot.Pointer,
                ),
        ) {
            content()
        }
        return
    }
    // #281：两档共用同一条链路，只换半径与"要不要走 AGSL"。
    val radius = when (material) {
        DockMaterial.Frosted -> LiquidGlass.FrostedBlurRadius
        DockMaterial.Liquid -> LiquidGlass.LiquidBlurRadius
    }
    val radiusPx = with(density) { radius.toPx() }
    val opticsEnabled = material == DockMaterial.Liquid
    // 折射的基础参数集中在这里算，避免 `liquidGlassBackdrop` 里再写一份 dp 字面量。
    // 按压增量在绘制阶段叠加（见 [Modifier.liquidGlassBackdrop]），胶囊尺寸一个像素都不动。
    val depthPx = with(density) { LiquidGlass.RefractionDepth.toPx() }
    val partPx = with(density) { LiquidGlass.ChromaticAberration.toPx() }
    // 浮层相对源的偏移。**必须是 state**：坐标系每帧都可能变（旋转、手势条、字号），
    // 而 `drawWithCache` 只在 key 变化时重建 —— 用普通字段会停在首帧的偏移上（底栏错位一截）。
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(modifier = modifier) {
        if (blur && source != null) {
            // ★ 层 A：只画"源被模糊之后的样子"。这里**不能**再画任何填充 ——
            //   同一个 renderEffect 会把它自己的填充也糊掉（见文件头 KDoc 的第四条注释）。
            //
            // ⚠️ `.clip(shape)` 是层 A 的第一要务：源录的是整块 Tab 区域，比胶囊高得多，
            //   不裁剪就会把一大块糊影画到胶囊外面去。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(shape)
                    // 位置要在 backdrop **之前**更新：修饰符链按顺序执行，
                    // 放后面会让首帧用旧 offset 画一次（真机上表现为底栏糊影往上错一截）。
                    // ⚠️ `boundsInRoot()` 要取**自己**的位置，所以这个节点外的
                    //   `onGloballyPositioned` 拿到的就是本层 —— 与 [backdrop] 同尺寸。
                    .onGloballyPositioned { coords ->
                        val own = coords.boundsInRoot()
                        val src = source.bounds
                        // ⚠️ 符号别手写：底栏在源下方 ⇒ 该值 y 为负，绘制时按**同值**平移。
                        val next = backdropOffset(sourceBounds = src, layerBounds = own)
                        if (next != offset) offset = next
                    }
                    .liquidGlassBackdrop(
                        source = source,
                        offset = offset,
                        radiusPx = radiusPx,
                        depthPx = depthPx,
                        partPx = partPx,
                        press = press,
                        opticsEnabled = opticsEnabled,
                    ),
            )
        }
        // ★ 层 B：视觉装饰 + 内容。装饰画在 `drawBehind`，因此永远是清晰的。
        //
        // 🔴 这一层必须是**唯一参与父 Box 测量**的子节点（2026-10-28 第四轮修复）。
        //
        //   原先它和层 A 一样写 `matchParentSize()` ⇒ 父 Box 里**没有一个可测量的子节点**
        //   ⇒ 高度只能取约束下限 = **0** ⇒ `clip(shape)` 把 0 高的区域裁成空
        //   ⇒ **整条底栏不可见**（用户报「打开液态玻璃后，底栏消失不见了」）。
        //
        //   `matchParentSize()` 的语义是「尺寸跟随父，且**不参与**父的尺寸计算」——
        //   全都用它，就等于没有谁告诉父 Box "你该多高"。这不是"没生效"，是"算出来就是 0"。
        //   第二轮的"整页变白"把这个问题盖住了（屏幕一片白时看不出底栏没了）。
        //
        //   ⇒ 这里改成按内容测量：`fillMaxWidth()` 只锁宽度，高度随 [content]。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .drawBehind {
                    if (enabled) {
                        drawGlass(
                            style = style,
                            density = density,
                            shape = shape,
                            // ★ 绘制阶段读 State：按压 spring 每帧只 invalidate 绘制，
                            //   不会把 5 个 tab 拖进重组。
                            press = press.value,
                            blurAvailable = blur,
                            material = material,
                        )
                    }
                },
        ) {
            content()
        }
    }
}


/**
 * 底栏 Haze Glass 的 `GlassStyle`（2026-12-24 晚从 [LiquidGlassLayer] 抽出：
 * 函数体里 `when` + 多个 `if (dark)` 把圈复杂度顶到 22 超过 detekt 上限 14）。
 *
 * - Frosted：`GlassStyle.regular` + `style.fill` 作底色（更实的磨砂）；
 * - Liquid：`GlassStyle.clear`（边缘折射）+ 中性白薄 tint（不再用主题冷灰 `style.fill`，
 *   那会把浅色染灰、深色染脏），顶光从上方 `BiasAlignment(0, -0.6)` 打下来。
 */
/**
 * 填充 + 上沿高光带 + 沿轮廓镜面 rim + 内描边。**画在浮层的上层**（层 B 的 `drawBehind`）。
 *
 * ## 2026-11-10 第四轮：所有几何一律按 [Shape] 的 Outline 画
 *
 * 旧版全部用 `drawRect`：填充是矩形、上沿高光是矩形横带、亮线是矩形顶边、
 * 内描边是矩形四边。层 B 外面虽然 `.clip(Pill)`，但**被裁掉的正是药丸两端的半圆**
 * ⇒ 圆角处既没有高光也没有描边，玻璃读起来像「上下有边、左右没边」的一块板。
 * 用户这轮的「注意底栏的边界」指的就是它。
 *
 * 现在 [drawOutline] 用同一个 `shape.createOutline(...)` 画，圆角连续。
 * **液态玻璃档七层**：① 填充（含上亮下暗的厚度渐变）；② 上沿渐隐高光带；
 * ③ 沿轮廓内阴影（#281，上淡下暗的厚度）；④ 内部通透厚度（#280 静态）；
 * ⑤ 按压表面流光（#280 光斑 + 斜扫光带）；⑥ 沿轮廓镜面 rim（上亮 → 侧淡 → 下沿暗线）；
 * ⑦ 按压焦点 rim 高光。
 * **磨砂档（#281）四层**：①② 同上但高光更淡 → ③ 更弱的内阴影 → 一条极弱受光 rim。
 * ④⑤ 是**填充类**且画在层 B 的 drawBehind，覆盖 API 31+ 所有真模糊档，
 * 不依赖 API 33 的 AGSL —— 见 `LiquidGlassOptics.kt` 与 #280 的施工记录。
 *
 * ⚠️ **#282 删掉了原第 ⑧ 层「一圈 1dp 整圈内描边」**：用户反馈两档外框都有「很小很小的
 *    边线、视觉效果不好」。边界改由 ③ 内阴影（3dp 厚边）与 ⑥ 镜面 rim 立住 —— 它们是
 *    「有厚度的受光 / 暗部」，不是一条细线。降级实色档仍保留一圈分界（见 `if (!blurAvailable)`），
 *    那是给不透明板收边，与真模糊两档无关；`细描边不回潮` 由 `LiquidGlassDockRulesTest` 规则 11 钉住。
 *
 * ⚠️ 降级档（`blurAvailable = false`）填充已是不透明实色，只画 ① 与内描边：
 * 给实色板叠镜面/暗线会变成两道塑料描边（旧版就靠那个 `if` 挡住）。
 *
 * ⚠️ **本函数只读 `size`，从不写任何尺寸**；[press] 只改颜色 alpha 与折射深度，
 * 因此按压不会改变底栏的边界与大小（#205 的教训）。
 */
internal fun DrawScope.drawGlass(
    style: LiquidGlassStyle,
    density: Density,
    shape: Shape,
    press: GlassPress,
    blurAvailable: Boolean,
    material: DockMaterial,
) {
    val frosted = material == DockMaterial.Frosted
    val outline = shape.createOutline(size, layoutDirection, density)
    val fill = style.fill
    // ① 填充：真模糊档叠一道极轻的竖向渐变做"厚度"；降级档不加（不透明色做渐变=两块塑料）。
    drawOutline(
        outline = outline,
        brush = if (blurAvailable) {
            Brush.verticalGradient(listOf(fill, fill.copy(alpha = fill.alpha * 0.94f)))
        } else {
            Brush.verticalGradient(listOf(fill, fill))
        },
    )

    // ② 上沿渐隐高光带：仍按轮廓填充，靠 gradient 自己衰减，不需要 clipRect。
    //    #281 磨砂档更淡（"平常状态"不抢眼），液态玻璃回提到 0.48。
    val band = (size.height * LiquidGlass.EDGE_HIGHLIGHT_FRACTION).coerceAtLeast(1f)
    val sheenAlpha = if (frosted) {
        LiquidGlass.FROSTED_TOP_SHEEN_ALPHA
    } else {
        LiquidGlass.TOP_SHEEN_ALPHA
    }
    drawOutline(
        outline = outline,
        brush = Brush.verticalGradient(
            colors = listOf(style.sheenAt(sheenAlpha), Color.Transparent),
            startY = 0f,
            endY = band,
        ),
    )

    val strokeWidth = with(density) { LiquidGlass.InnerStrokeWidth.toPx() }
    if (!blurAvailable) {
        drawOutline(outline = outline, color = style.stroke, style = Stroke(width = strokeWidth))
        return
    }

    // ③ 内阴影（#281，两档共有）：沿轮廓描一圈"上淡下暗"的透明渐变，
    //    层 B 的 clip 会裁掉描边外侧那一半 ⇒ 读作玻璃的厚边而不是又一条亮线。
    drawInsetShadow(
        style = style,
        outline = outline,
        density = density,
        alpha = if (frosted) {
            LiquidGlass.FROSTED_INNER_SHADOW_ALPHA
        } else {
            LiquidGlass.INNER_SHADOW_ALPHA
        },
    )

    if (frosted) {
        // 磨砂档：只留一条极弱受光 rim。**不画**中心提亮 / 表面流光 / 焦点高光 ——
        // 那些是液态玻璃的身份特征；常态磨砂应当安静，且不与图标抢注意力。
        drawOutline(
            outline = outline,
            brush = Brush.verticalGradient(
                colors = listOf(
                    style.sheenAt(LiquidGlass.FROSTED_SPECULAR_ALPHA),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = size.height,
            ),
            style = Stroke(width = with(density) { LiquidGlass.SpecularWidth.toPx() }),
        )
    } else {
        // ④ 通透厚度（静态，液态玻璃档 31+ 全档）：中心提亮 + 下沿渐晕。
        drawOpticalBody(style = style, outline = outline)

        // ⑤ 表面流光（按压，液态玻璃档 31+ 全档）：画在 rim 之前才不会盖住边缘高光。
        drawSurfaceSweep(style = style, outline = outline, press = press)

        // ⑥ 镜面 rim：垂直渐变让"上沿受光、侧沿弱、下沿压暗"，圆角不断。
        drawSpecularRim(style = style, outline = outline, density = density, press = press)

        // ⑦ 焦点 rim 高光：只在按住时画，光源跟随手指（函数内自己挡 intensity=0）。
        drawFocusSheen(style = style, outline = outline, density = density, press = press)
    }

    // #282：真模糊两档**不再画那圈 1dp 整圈细描边** —— 用户反馈「外框有很小很小的
    // 边线、视觉效果不好」。边界改由 ③ 内阴影（3dp 厚边）与 ⑥ 镜面 rim 立住：
    // 它们是「有厚度的受光 / 暗部」，不是一条细线；降级实色档那一圈在上方 return 前保留。
}

// ── Haze 内置 Glass 预设的「明暗响应」参数（照抄 Haze 2.1.0 BuiltInGlassStyle 两档 replay） ──
//
// Light / Dark 之间有差异的只有 contrast / whitePoint / chromaMultiplier 三个
// （`specularIntensity` / `edgeShadow` / `ambientResponse` 已被本项目自己的配比覆盖；
// `contentNormalBlend` / `specularExponent` / `fresnelExponent` 两档同值，无需钉）。
// 命名带上 material 名：REGULAR = `GlassStyle.regular`（磨砂）、CLEAR = `GlassStyle.clear`（液态）。
private const val REGULAR_LIGHT_CONTRAST = 0f
private const val REGULAR_DARK_CONTRAST = 0.08f
private const val REGULAR_LIGHT_WHITE_POINT = 0.55f
private const val REGULAR_DARK_WHITE_POINT = -0.22f
private const val REGULAR_LIGHT_CHROMA_MULTIPLIER = 1.5f
private const val REGULAR_DARK_CHROMA_MULTIPLIER = 1.1f
private const val CLEAR_LIGHT_CONTRAST = 0.08f
private const val CLEAR_DARK_CONTRAST = 0.12f
private const val CLEAR_LIGHT_WHITE_POINT = 0.17f
private const val CLEAR_DARK_WHITE_POINT = -0.18f
private const val CLEAR_LIGHT_CHROMA_MULTIPLIER = 1.05f
private const val CLEAR_DARK_CHROMA_MULTIPLIER = 1f

/**
 * 把 Haze 内置 Glass 预设的**明暗响应**按 App 主题（[dark]）钉死（2026-12-25）。
 *
 * ## 为什么必须自己钉
 *
 * `GlassStyle.regular` / `GlassStyle.clear` 是**自适应**预设：Haze 解析样式时读的是
 * `Configuration.uiMode`（`GlassSystemAppearance`，见 2.1.0 源码
 * `readPlatformGlassSystemAppearance`；官方文档也写明 "follow the system appearance
 * supplied by the Compose host … changing only MaterialTheme does not select a
 * different built-in material response"）。
 *
 * 本 App 有**自己的**主题模式（设置 → 外观：跟随系统 / 浅色 / 深色 / 纯黑），
 * `VaultixTheme` 只换 `MaterialTheme` 的 colorScheme，**从不改 `Configuration.uiMode`**
 * ⇒ 手动选「深色」而系统还是浅色时，Haze 仍按**浅色**响应渲染：
 * `whitePoint` 浅 0.55 / 深 −0.22（整体曝光白点）、`contrast` 浅 0 / 深 0.08、
 * `chromaMultiplier` 浅 1.5 / 深 1.1 ⇒ 近黑底上把整块玻璃提成**亮灰白**，
 * 白字/图标对比度掉光（2026-12-25 用户截图：深色下 ⋮ 菜单面板与底栏像浅色玻璃）。
 *
 * ## 数值与「跟随系统」逐值一致
 *
 * 三组常量照抄 Haze 内置预设（[BuiltInGlassStyle] Light / Dark 两档），
 * 用 [dark] 选一档写回 —— 「跟随系统」时结果与 Haze 自己选的完全一样，不改原有观感；
 * 手动切浅 / 深色时也得到与主题一致的那一档。⚠️ 升级 Haze 时对照其预设表复核。
 */
internal fun GlassStyleScope.pinGlassToneToAppTheme(
    dark: Boolean,
    material: DockMaterial,
) {
    when (material) {
        DockMaterial.Frosted -> {
            contrast(if (dark) REGULAR_DARK_CONTRAST else REGULAR_LIGHT_CONTRAST)
            whitePoint(if (dark) REGULAR_DARK_WHITE_POINT else REGULAR_LIGHT_WHITE_POINT)
            chromaMultiplier(
                if (dark) REGULAR_DARK_CHROMA_MULTIPLIER else REGULAR_LIGHT_CHROMA_MULTIPLIER,
            )
        }
        DockMaterial.Liquid -> {
            contrast(if (dark) CLEAR_DARK_CONTRAST else CLEAR_LIGHT_CONTRAST)
            whitePoint(if (dark) CLEAR_DARK_WHITE_POINT else CLEAR_LIGHT_WHITE_POINT)
            chromaMultiplier(
                if (dark) CLEAR_DARK_CHROMA_MULTIPLIER else CLEAR_LIGHT_CHROMA_MULTIPLIER,
            )
        }
    }
}

@Composable
private fun rememberHazeGlassStyle(
    material: DockMaterial,
    style: LiquidGlassStyle,
    cornerShape: RoundedCornerShape,
): GlassStyle =
    remember(material, style, cornerShape) {
        val dark = isDarkSurface(style.fill)
        when (material) {
            DockMaterial.Frosted -> GlassStyle.regular.then {
                backgroundColor(style.fill)
                shape(cornerShape)
                chromaticAberrationStrength(0f)
                specularIntensity(
                    if (dark) LiquidGlass.FROSTED_SPECULAR_ALPHA_DARK else LiquidGlass.FROSTED_SPECULAR_ALPHA_LIGHT,
                )
                edgeShadow(
                    Color.Black.copy(
                        alpha = if (dark) {
                            LiquidGlass.FROSTED_EDGE_SHADOW_ALPHA_DARK
                        } else {
                            LiquidGlass.FROSTED_EDGE_SHADOW_ALPHA_LIGHT
                        },
                    ),
                )
                ambientResponse(
                    if (dark) LiquidGlass.FROSTED_AMBIENT_ALPHA_DARK else LiquidGlass.FROSTED_AMBIENT_ALPHA_LIGHT,
                )
                // 2026-12-25：Haze 内置预设按「系统 uiMode」选明暗响应，不认 App 主题 —— 钉死。
                pinGlassToneToAppTheme(dark = dark, material = DockMaterial.Frosted)
                glassInteractionDefaults()
                pressed {
                    animateGlassPress(to = 0.8f, refraction = 1.04f, whitePoint = 0.03f)
                }
            }
            // 液态玻璃：clear 的浅模糊 + 边缘折射（折射位移 ≥ 2× 模糊半径）。
            // 2026-12-24 晚：折射强度 0.52 → 0.62、细节 0.32 → 0.40，让边缘折射更可读；
            // 模糊 9dp → 7dp 仍是「薄模糊」。底色改中性白 tint。
            DockMaterial.Liquid -> GlassStyle.clear.then {
                optics {
                    copy(
                        refractionStrength = LiquidGlass.LIQUID_HAZE_REFRACTION_STRENGTH,
                        refractionHeightFraction = LiquidGlass.LIQUID_HAZE_REFRACTION_HEIGHT,
                        refractionDisplacement = LiquidGlass.LIQUID_HAZE_REFRACTION_DISPLACEMENT,
                        refractionDetailIntensity = LiquidGlass.LIQUID_HAZE_REFRACTION_DETAIL,
                        blurRadius = OpticalSizeValue.Fixed(LiquidGlass.LIQUID_HAZE_BLUR_RADIUS),
                        depth = OpticalSizeValue.Fixed(LiquidGlass.LIQUID_HAZE_DEPTH),
                    )
                }
                backgroundColor(liquidBaseColor(dark))
                tint(
                    Color.White.copy(
                        alpha = if (dark) {
                            LiquidGlass.LIQUID_TINT_ALPHA_DARK
                        } else {
                            LiquidGlass.LIQUID_TINT_ALPHA_LIGHT
                        },
                    ),
                )
                shape(cornerShape)
                chromaticAberrationStrength(
                    if (dark) LiquidGlass.LIQUID_CHROMA_DARK else LiquidGlass.LIQUID_CHROMA_LIGHT,
                )
                specularIntensity(
                    if (dark) LiquidGlass.LIQUID_SPECULAR_ALPHA_DARK else LiquidGlass.LIQUID_SPECULAR_ALPHA_LIGHT,
                )
                edgeShadow(
                    Color.Black.copy(
                        alpha = if (dark) {
                            LiquidGlass.LIQUID_EDGE_SHADOW_ALPHA_DARK
                        } else {
                            LiquidGlass.LIQUID_EDGE_SHADOW_ALPHA_LIGHT
                        },
                    ),
                )
                ambientResponse(
                    if (dark) LiquidGlass.LIQUID_AMBIENT_ALPHA_DARK else LiquidGlass.LIQUID_AMBIENT_ALPHA_LIGHT,
                )
                // 2026-12-24 晚：顶光从居中略偏上打下来（Haze 默认 Alignment.Center 会把高光
                // 落在胶囊正中心，看起来像一块「发亮的板」）；顶光才有液态玻璃的「上沿亮、
                // 下沿暗」厚度。BiasAlignment(0, -0.6) 左右对称、不偏袒哪一侧。
                lightPosition(
                    BiasAlignment(
                        horizontalBias = LiquidGlass.LIQUID_LIGHT_BIAS_HORIZONTAL,
                        verticalBias = LiquidGlass.LIQUID_LIGHT_BIAS_VERTICAL,
                    ),
                )
                // 2026-12-25：同 Frosted —— Haze 按系统 uiMode 选明暗响应，改按 App 主题钉死。
                pinGlassToneToAppTheme(dark = dark, material = DockMaterial.Liquid)
                glassInteractionDefaults()
                // 2026-12-25：放大跟手光圈 + 强化镜面折射（对齐 iOS 26 / Haze 2.1 按压口径）。
                // 原 refraction=1.08 仅 +8%，真机读不出「透镜放大」；0.9 半径让光晕覆盖更大范围。
                interactionLightRadiusFraction(LIQUID_INTERACTION_LIGHT_RADIUS)
                pressed {
                    animateGlassPress(
                        to = 1f,
                        refraction = LiquidGlass.LIQUID_PRESS_REFRACTION,
                        whitePoint = 0.08f,
                        scale = LiquidGlass.LIQUID_PRESS_MATERIAL_SCALE,
                    )
                }
            }
        }
    }

/**
 * Haze Glass 官方交互配方（2026-12-24 对照 chrisbanes/haze 2.1.0 文档）：
 * - 光照半径 0.7（官方示例值），让点击高光只照亮被按的那一小块玻璃而不是整条底栏；
 * - 光照位置过渡用临界阻尼 spring（官方 `dampingRatio = 1f, StiffnessMedium`），不来回荡；
 * - 按压响应只改光学（光照 / 折射倍率 / 白点）且走非对称 spring，**不做整材质缩放**
 *   —— 用户反馈缩放让「整条底栏看起来在晃、按钮像是错位」；按钮自身的微放大由
 *   DockTabItem 负责（独立弹簧、不牵动胶囊）。
 */
private fun dev.chrisbanes.haze.glass.GlassStyleScope.glassInteractionDefaults() {
    interactionLightRadiusFraction(LiquidGlass.GLASS_INTERACTION_LIGHT_RADIUS)
    interactionPositionAnimationSpec(
        spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium),
    )
}

/** 按压时在 `GlassInteractionScope` 里声明光学增强（到 / 离场用官方示例的两种 spring）。 */
private fun dev.chrisbanes.haze.glass.GlassInteractionScope.animateGlassPress(
    to: Float,
    refraction: Float,
    whitePoint: Float,
    /** Haze 按压缩放上限 1f（只支持收缩）；null = 不做材质缩放。 */
    scale: Float? = null,
) {
    animate(
        toSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
        fromSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
    ) {
        lightingIntensity(to)
        refractionMultiplier(refraction)
        whitePointDelta(whitePoint)
        if (scale != null) scale(scale)
    }
}

/**
 * Haze Glass 链路上的**自绘表面光学层**（2026-12-24）：Haze 负责折射 / 模糊 / 底色，
 * 本函数只补它没有的「玻璃自身表面」——上沿高光带、内阴影厚边、镜面 rim、
 * 中心通透提亮与按压流光。与 [drawGlass] 共用同一批子层，但不画填充：
 * 填充交给 Haze 的 `backgroundColor`，否则会把折射结果整块盖死。
 *
 * 为什么需要它：卡包等页面底部是空白背景，没有高频内容可折射 ⇒ 底栏只剩素色板，
 * 与其他页（下方是列表）观感不一致。补上表面光学后各页观感一致，且按压时
 * [drawSurfaceSweep] / [drawFocusSheen] 仍能给出跟手流光。
 */
internal fun DrawScope.drawGlassOverlay(
    style: LiquidGlassStyle,
    density: Density,
    shape: Shape,
    press: GlassPress,
    material: DockMaterial,
) {
    val frosted = material == DockMaterial.Frosted
    val outline = shape.createOutline(size, layoutDirection, density)
    val band = (size.height * LiquidGlass.EDGE_HIGHLIGHT_FRACTION).coerceAtLeast(1f)
    val sheenAlpha = if (frosted) {
        LiquidGlass.FROSTED_TOP_SHEEN_ALPHA
    } else {
        LiquidGlass.TOP_SHEEN_ALPHA
    }
    drawOutline(
        outline = outline,
        brush = Brush.verticalGradient(
            colors = listOf(style.sheenAt(sheenAlpha), Color.Transparent),
            startY = 0f,
            endY = band,
        ),
    )
    drawInsetShadow(
        style = style,
        outline = outline,
        density = density,
        alpha = if (frosted) {
            LiquidGlass.FROSTED_INNER_SHADOW_ALPHA
        } else {
            LiquidGlass.INNER_SHADOW_ALPHA
        },
    )
    if (frosted) {
        drawOutline(
            outline = outline,
            brush = Brush.verticalGradient(
                colors = listOf(
                    style.sheenAt(LiquidGlass.FROSTED_SPECULAR_ALPHA),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = size.height,
            ),
            style = Stroke(width = with(density) { LiquidGlass.SpecularWidth.toPx() }),
        )
    } else {
        drawOpticalBody(style = style, outline = outline)
        drawSurfaceSweep(style = style, outline = outline, press = press)
        drawSpecularRim(style = style, outline = outline, density = density, press = press)
        drawFocusSheen(style = style, outline = outline, density = density, press = press)
    }
}

/**
 * 沿轮廓的**内阴影**（#281）：上沿只留极淡暗度，中段透明，下沿最暗。
 *
 * 之前玻璃只有「上沿高光 + 一圈内描边」，边缘缺暗部 ⇒ 像是"贴"在内容上，
 * 既没厚度也不浮起。真实玻璃的厚边来自全内反射，上受光、下偏暗。
 *
 * ⚠️ 用 [drawOutline] + [Stroke]：描边中心落在轮廓线上，层 B 的 `.clip(shape)`
 *    正好把外侧那半裁掉 ⇒ 留下的就是内阴影，圆角两端连续不断（规则 1）。
 * ⚠️ 只画颜色，不碰任何尺寸。
 */
private fun DrawScope.drawInsetShadow(
    style: LiquidGlassStyle,
    outline: Outline,
    density: Density,
    alpha: Float,
) {
    val top = alpha * LiquidGlass.INNER_SHADOW_TOP_FACTOR
    drawOutline(
        outline = outline,
        brush = Brush.verticalGradient(
            colors = listOf(
                style.shadeAt(top),
                Color.Transparent,
                style.shadeAt(alpha),
            ),
            startY = 0f,
            endY = size.height,
        ),
        style = Stroke(width = with(density) { LiquidGlass.InnerShadowWidth.toPx() }),
    )
}

/**
 * 玻璃内部的「通透厚度」（第六轮，静态；液态玻璃档 31+ 全档）。
 *
 * 只做模糊 + 饱和度时，胶囊中心离边缘 >`uDepth × 3`（≈39px）的区域是**零光学变化**
 * 的一块模糊底图，再叠一层 0.38/0.52 填充 ⇒ 读作"蒙了雾的板"，而不是透亮的玻璃。
 * 这里沿 [Outline] 补两层极淡的填充：横向的「中心亮、两端淡」提亮 + 下沿渐晕，
 * 做出「上透下压」。两层都刻意不用径向渐变（见 [LiquidGlass.INNER_VIGNETTE_START_FRACTION]）。
 *
 * ⚠️ 画在层 B 的 `drawBehind`，**液态玻璃档覆盖 API 31+ 所有真模糊档**，不依赖 AGSL；
 *    33+ 的 shader 另有 [LiquidGlass.SHADER_CLARITY] 负责照亮"透出来的内容"，两者分工。
 *    #281 起磨砂档刻意不画：它要的是均匀雾面，不是"中心透亮"的清玻璃。
 * ⚠️ 降级档不画（[drawGlass] 已提前 return）—— 实色板做厚度渐变等于两块塑料。
 */
private fun DrawScope.drawOpticalBody(style: LiquidGlassStyle, outline: Outline) {
    drawOutline(
        outline = outline,
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                style.sheenAt(LiquidGlass.INNER_CLARITY_ALPHA),
                Color.Transparent,
            ),
            startX = 0f,
            endX = size.width,
        ),
    )
    drawOutline(
        outline = outline,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                style.shadeAt(LiquidGlass.INNER_VIGNETTE_ALPHA),
            ),
            startY = size.height * LiquidGlass.INNER_VIGNETTE_START_FRACTION,
            endY = size.height,
        ),
    )
}

/**
 * 按压时的**表面流光**（第六轮）：内部光斑 + 斜向扫光带。
 *
 * #278 的触摸光晕只存在于 API 33+ 的 AGSL 里，且画在层 A（模糊背景）上，
 * 又被层 B 的实色填充盖掉一层 ⇒ 31-32 完全没有点击光学反馈，33+ 也淡到看不见。
 * 这里把"玻璃表面该有的反射"画在层 B、填充之上：**液态玻璃档 31+ 全档可见**。
 *
 * ① 光斑：径向渐隐，中心是手指精确位置，强度乘 `intensity²`（轻碰微亮、压实才亮）；
 * ② 扫光带：斜向线性渐变，横向随手指移动，读作"一道光扫过玻璃"而不是一个亮点。
 *
 * ⚠️ 两次都走 [drawOutline]（规则 1 钉住），不碰任何尺寸（规则 4 钉住）；
 *    与 shader 内照亮模糊背景的 `uGlow` 是**一表一里**两层，不是重复实现。
 */
private fun DrawScope.drawSurfaceSweep(
    style: LiquidGlassStyle,
    outline: Outline,
    press: GlassPress,
) {
    if (press.intensity <= 0f) return
    val strength = press.intensity
    val cx = size.width * press.focusX
    val cy = size.height * press.focusY
    drawOutline(
        outline = outline,
        brush = Brush.radialGradient(
            colors = listOf(
                style.sheenAt(LiquidGlass.SURFACE_GLOW_ALPHA * strength * strength),
                Color.Transparent,
            ),
            center = Offset(cx, cy),
            radius = size.width * LiquidGlass.SURFACE_GLOW_RADIUS_FRACTION,
        ),
    )
    val halfWidth = size.width * LiquidGlass.SWEEP_WIDTH_FRACTION * LiquidGlass.SWEEP_HALF_FACTOR
    val tilt = size.height * LiquidGlass.SWEEP_TILT_FRACTION
    drawOutline(
        outline = outline,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                style.sheenAt(LiquidGlass.SWEEP_ALPHA * strength),
                Color.Transparent,
            ),
            start = Offset(cx - halfWidth, -tilt),
            end = Offset(cx + halfWidth, size.height + tilt),
        ),
    )
}

/** 沿轮廓的镜面 rim（拆出来是为了让 `drawGlass` 不贴 detekt 复杂度上限）。 */
private fun DrawScope.drawSpecularRim(
    style: LiquidGlassStyle,
    outline: Outline,
    density: Density,
    press: GlassPress,
) {
    val width = with(density) { LiquidGlass.SpecularWidth.toPx() }
    val peak = (LiquidGlass.SPECULAR_ALPHA *
        (1f + LiquidGlass.PRESS_SHEEN_GAIN * press.intensity)).coerceAtMost(1f)
    drawOutline(
        outline = outline,
        brush = Brush.verticalGradient(
            colors = listOf(
                style.sheenAt(peak),
                style.sheenAt(LiquidGlass.SPECULAR_TAIL_ALPHA),
                style.shadeAt(LiquidGlass.RIM_LINE_ALPHA),
            ),
            startY = 0f,
            endY = size.height,
        ),
        style = Stroke(width = width),
    )
}

/**
 * 按压时的焦点 rim 高光：径向渐隐，沿轮廓描一遍，读作"光晕扫到被按的位置"。
 *
 * 第六轮起自己挡 `intensity = 0`（[drawGlass] 不再包 `if`），与 [drawSurfaceSweep] 同口径：
 * 松手后不留任何残余高光，也不让绘制层在常态多做一次判断分支外的计算。
 */
private fun DrawScope.drawFocusSheen(
    style: LiquidGlassStyle,
    outline: Outline,
    density: Density,
    press: GlassPress,
) {
    if (press.intensity <= 0f) return
    val width = with(density) { LiquidGlass.SpecularWidth.toPx() } *
        LiquidGlass.FOCUS_WIDTH_FACTOR
    drawOutline(
        outline = outline,
        brush = Brush.radialGradient(
            colors = listOf(
                style.sheenAt(LiquidGlass.FOCUS_SHEEN_ALPHA * press.intensity),
                Color.Transparent,
            ),
            // #278：焦点随手指（focusX/focusY 都是精确触控位置），不再是"上沿的槽中心"。
            center = Offset(size.width * press.focusX, size.height * press.focusY),
            radius = size.width * LiquidGlass.FOCUS_RADIUS_FRACTION,
        ),
        style = Stroke(width = width),
    )
}

/**
 * 深色判定的亮度中点。
 *
 * 0.5 不是随手取的：WCAG 的相对亮度在中点附近最容易分错，而 Material 的深浅两套
 * `colorScheme` 里 `surfaceContainerHigh` 恰好分别落在 0.02~0.15（深）与 0.85~0.95（浅），
 * 离 0.5 都足够远 ⇒ 判定不会因为主题微调而翻转。
 */
private const val DARK_LUMINANCE_THRESHOLD = 0.5f

/** 深色判定：取实际渲染底色的亮度，**不要**用 `isSystemInDarkTheme()`。 */
internal fun isDarkSurface(surface: Color): Boolean = surface.luminance() <= DARK_LUMINANCE_THRESHOLD

/**
 * 液态玻璃的**稳定底色**（对齐 Haze 2.1 `GlassStyle.material3()` 的 containerColor 口径）。
 *
 * 真机实测：`backgroundColor(Color.Transparent)` 会让底栏完全由捕获内容决定 ——
 * 密码页（列表铺到底）均值 228.5，卡包 / 设置（底栏下留白）209.7，光照与折射全掉。
 * Haze 官方明确「内置样式不随底下内容自适应明暗」，底色应由材质自己给定：
 * 中性白 / 中性黑半透明定锚，既压住留白页掉色，又保留 38% 捕获内容供折射与透出。
 */
const val LIQUID_BASE_ALPHA_LIGHT = 0.62f
const val LIQUID_BASE_ALPHA_DARK = 0.55f

/** 按压光圈半径占底栏最短边的比例（Haze 默认 0.7；放大到 0.9 让镜面折射更可读）。 */
const val LIQUID_INTERACTION_LIGHT_RADIUS = 0.9f

private fun liquidBaseColor(dark: Boolean): Color =
    if (dark) Color.Black.copy(alpha = LIQUID_BASE_ALPHA_DARK)
    else Color.White.copy(alpha = LIQUID_BASE_ALPHA_LIGHT)
