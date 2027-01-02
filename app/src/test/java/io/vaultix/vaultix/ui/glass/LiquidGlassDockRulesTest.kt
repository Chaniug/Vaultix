/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.glass

import io.vaultix.vaultix.ui.rules.stripComments
import io.vaultix.vaultix.ui.rules.functionBodyWithReceiver

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.ui.shell.DefaultDockLayoutSpec
import io.vaultix.vaultix.ui.shell.DockGeometry
import io.vaultix.vaultix.ui.shell.dockLensRectInRowPx
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 液态玻璃底栏的**十二条可机检规范**（第四轮建 1–6，#278 补 7，#280 补 8–9，#281 补 10，#282 补 11，#283 补 12）。
 *
 * 用户这轮反馈「点击效果和玻璃的效果都没有做完善，注意底栏的边界和大小」。
 * 对应的三类缺陷都是「编译过、detekt 查不到、真机上才看得出来」：
 *
 * 1. `drawRect` 画高光 / 描边 ⇒ 被 `clip(Pill)` 裁掉两端半圆 ⇒ **边界断在圆角**；
 * 2. 模糊不提饱和度 ⇒ 背后内容糊成灰雾 ⇒ **玻璃像蒙了层雾**；
 * 3. 玻璃态与实色态各写一份布局 / 写死高度 ⇒ 两种外观悄悄分叉、甚至高度塌 0（#205）。
 *
 * ⚠️ 与 `DialogStyleRulesTest` 同理：这些是**源码写法**问题，只能扫文本钉住；
 *    CI 没有真机，也跑不了 instrumented test。
 */
class LiquidGlassDockRulesTest {

    private val mainRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val uiDir = File(mainRoot, "java/io/vaultix/vaultix/ui")
    private val glassDir = File(uiDir, "glass")

    private fun glassSource(name: String): String = stripComments(File(glassDir, name).readText())

    /** 汇总底栏所有分层源文件（Spec / Geometry / Style / 主壳），供架构门禁统一检查。 */
    private fun dockSource(): String =
        File(uiDir, "shell").listFiles { f -> f.isFile && f.extension == "kt" }
            .orEmpty()
            .sortedBy { it.name }
            .joinToString("\n") { stripComments(it.readText()) }

    // ------------------------------------------------------------------ 规则 1

    /**
     * **玻璃的所有几何装饰必须按 Shape 的 Outline 画。**
     *
     * 旧实现用 `drawRect` 画顶部亮线、底部暗线和矩形内描边。层 B 虽然 `.clip(Pill)`，
     * 但被裁掉的恰恰是药丸两端的半圆 —— 圆角处既没高光也没描边，玻璃读起来像
     * 「上下有边、左右没边」的一块板。这就是用户说的「注意底栏的边界」。
     */
    @Test
    fun `玻璃装饰一律按轮廓绘制_不许退回矩形`() {
        val source = glassSource("LiquidGlass.kt")
        val offenders = listOf(
            "drawGlass",
            "drawSpecularRim",
            "drawFocusSheen",
            // #280 新增的两层「填充类」光学也必须沿 Outline，否则药丸两端会缺光。
            "drawOpticalBody",
            "drawSurfaceSweep",
            // #281 沿轮廓的内阴影同理：用 drawRect 会让圆角两端缺暗部。
            "drawInsetShadow",
        )
            .mapNotNull { name ->
                val body = functionBodyWithReceiver(source, name)
                when {
                    body.isEmpty() -> "$name：找不到函数体"
                    body.contains("drawRect(") -> "$name：出现 drawRect"
                    !body.contains("drawOutline(") -> "$name：没有 drawOutline"
                    else -> null
                }
            }

        assertTrue(
            "玻璃装饰必须沿轮廓绘制（drawOutline + shape.createOutline），" +
                "退回 drawRect 会让药丸两端的高光与描边被裁掉：\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    // ------------------------------------------------------------------ 规则 2

    /**
     * **三档外观必须共用同一套形状与行布局。**
     *
     * #120 / #193 / #195 栽过三次「同一规则写两处、只改一处」：实色 `Surface` 与
     * 两条 `LiquidGlassLayer` 分支（#281 的磨砂 / 液态玻璃）若各自写 shape / 高度，
     * 改一处就会静默分叉。
     * `VaultixCorner.Pill` 至少 3 处（layer shape / shadow shape / Surface shape），
     * `DockRow(` 至少 3 处（定义 + 三条分支各一次调用）。
     */
    @Test
    fun `两种外观共用形状与行布局`() {
        val dock = dockSource()
        val pills = Regex("""VaultixCorner\.Pill""").findAll(dock).count()
        val rows = Regex("""\bDockRow\s*\(""").findAll(dock).count()

        assertTrue(
            "玻璃态与实色态必须共用规格：VaultixCorner.Pill 出现 $pills 次（应 ≥3）、" +
                "DockRow( 出现 $rows 次（应 ≥3）",
            pills >= 3 && rows >= 3,
        )
    }

    // ------------------------------------------------------------------ 规则 3

    /**
     * **玻璃层不许写死高度。**
     *
     * #205 的整条底栏消失，根因是层 B 也写 `matchParentSize()` ⇒ 父 Box 高度塌 0。
     * 现在层 B 只 `fillMaxWidth()`，高度**由 content 测量**（2.0x 字号下才不会被裁字）。
     * 谁再加回 `.height(...)`，要么重现塌 0，要么让大字号下的 tab 文字被切掉。
     */
    @Test
    fun `玻璃层不许写死高度_尺寸必须由内容测量`() {
        val layer = functionBodyWithReceiver(glassSource("LiquidGlass.kt"), "LiquidGlassLayer")
        assertTrue("LiquidGlassLayer 函数体没找到", layer.isNotEmpty())
        assertTrue(
            "玻璃层出现固定高度：层 B 只能 fillMaxWidth() + 内容测量，" +
                "写死 height 会重现 #205 或裁掉大字号 tab 文字",
            !layer.contains(".height("),
        )
    }

    // ------------------------------------------------------------------ 规则 4

    /**
     * **按压联动只准进绘制参数，不准碰测量。**
     *
     * 第四轮给玻璃加了「按住变厚、光源跟着手指」的联动。它只能是颜色 alpha /
     * shader uniform / 径向渐变中心，一旦有人把 press 接进 `size/height/width/padding`，
     * 底栏就会在按下瞬间**改变边界与大小** —— 正是用户特意提醒的那一项。
     */
    @Test
    fun `按压联动只进绘制参数_不许改变边界与大小`() {
        val sizeCall = Regex("""\.(size|height|width|padding|aspectRatio|heightIn|widthIn)\s*\(""")
        val offenders = listOf(
            "LiquidGlass.kt" to glassSource("LiquidGlass.kt"),
            "LiquidGlassSource.kt" to glassSource("LiquidGlassSource.kt"),
            "VaultixBottomDock.kt" to dockSource(),
        ).flatMap { (name, text) ->
            text.lineSequence()
                .filter { line -> line.contains("press", ignoreCase = true) || line.contains("focusX") }
                .filter { line -> sizeCall.containsMatchIn(line) }
                .map { line -> "$name → ${line.trim().take(100)}" }
        }.toList()

        assertTrue(
            "按压相关代码里出现尺寸调用（press 只能调绘制参数，不能改变底栏边界与大小）：\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    // ------------------------------------------------------------------ 规则 5

    /**
     * **饱和度增强必须覆盖所有有模糊的档位。**
     *
     * Haze vibrancy / PrismalAGSL saturation / LiquidGlassBar 1.5× 都做同一件事：
     * 只模糊会把彩色条目洗成中性灰，玻璃就成了「雾」。用 ColorFilter 串在模糊之后，
     * 31-32（`plain`）与 33+（AGSL 链的 inner）**都必须拿到同一份 saturated**。
     * 少接一处就会出现「同一台机器换主题 / 换版本玻璃不一样」。
     */
    @Test
    fun `饱和度链覆盖有模糊的所有档位`() {
        val optics = glassSource("LiquidGlassOptics.kt")
        val missing = buildList {
            if (!optics.contains("createColorFilterEffect")) add("没有 createColorFilterEffect")
            if (!optics.contains("LiquidGlass.SATURATION")) add("没有引用 SATURATION 常量")
            if (!optics.contains("plain = saturated.asComposeRenderEffect()")) {
                add("31-32 的 plain 没走饱和度")
            }
            if (!optics.contains("blur = saturated")) add("33+ 的 AGSL 内层没走饱和度")
        }

        assertTrue(
            "饱和度链不完整：\n" + missing.joinToString("\n"),
            missing.isEmpty(),
        )
    }

    // ------------------------------------------------------------------ 规则 6

    /**
     * **降级档（无真模糊）不叠镜面与暗线。**
     *
     * 降级时 `style.fill` 已经是全不透明实色，再画镜面 rim / 下沿暗线，
     * 等于给一块塑料板描两道边。旧版靠 `if (blurAvailable)` 挡住，
     * 重排成 `drawOutline` 之后这个闸门必须留在 `drawGlass` 里并**提前 return**。
     */
    @Test
    fun `降级档只画填充与内描边_不叠镜面装饰`() {
        val body = functionBodyWithReceiver(glassSource("LiquidGlass.kt"), "drawGlass")
        assertTrue("drawGlass 函数体没找到", body.isNotEmpty())
        assertTrue(
            "降级档必须 `if (!blurAvailable)` 后提前 return，" +
                "否则实色底栏会被叠上镜面高光与 rim 暗线",
            Regex("""if\s*\(!blurAvailable\)\s*\{[^}]*return""").containsMatchIn(body),
        )
    }

    // ------------------------------------------------------------------ 规则 7

    /**
     * **触摸光晕（#278）只进 shader uniform 与绘制，不许参与测量。**
     *
     * FlClash 的 "lights the bar from the finger" 依赖**精确触控位置**。位置只能
     * 折算成 `uGlow` 的 xy/strength/reach；谁把它接进尺寸 modifier，底栏就会
     * 跟着手指变大变小。这条钉三个事实：shader 里有 `uGlow` uniform、
     * backdrop 把 `focusX/focusY` 折算成光心、峰值常量走 [LiquidGlass.TOUCH_GLOW_PEAK]。
     */
    @Test
    fun `触摸光晕只进uniform_不许参与测量`() {
        val optics = glassSource("LiquidGlassOptics.kt")
        val backdrop = glassSource("LiquidGlassSource.kt")
        val missing = buildList {
            if (!optics.contains("uniform float4 uGlow")) add("shader 缺 uGlow uniform")
            if (!backdrop.contains("pressValue.focusX")) add("backdrop 没把 focusX 折算成光心")
            if (!backdrop.contains("pressValue.focusY")) add("backdrop 没把 focusY 折算成光心")
            if (!backdrop.contains("LiquidGlass.TOUCH_GLOW_PEAK")) add("强度没走常量")
        }
        assertTrue("触摸光晕接线不完整：\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    // ------------------------------------------------------------------ 规则 8

    /**
     * **光晕量纲按半径，且「表面流光」必须走绘制层。**
     *
     * 两条都是 #280 修的「编译过、detekt 查不到、真机才看得出来」：
     *
     * 1. #278 的 shader 写 `exp(-d² / uGlow.w)`，把**半径**当方差 ⇒ 有效半径缩成
     *    `√w ≈12px`；必须改成 `uGlow.w * uGlow.w`。AGSL 是运行时编译、CI 覆盖不到，
     *    只能扫源码把这条钉住，否则下一位"顺手简化"就退回去了。
     * 2. #277/#278 把折射 / 色散 / 光晕全放进 API 33+ 的 AGSL ⇒ 31-32 点按时玻璃
     *    毫无光学反应，且层 A 的光晕还被层 B 的实色填充盖掉一层。现在
     *    `drawOpticalBody` / `drawSurfaceSweep` 画在层 B，31+ 全档可见。
     */
    @Test
    fun `光晕量纲按半径且表面流光走绘制层`() {
        val glass = glassSource("LiquidGlass.kt")
        val optics = glassSource("LiquidGlassOptics.kt")
        val missing = buildList {
            if (!optics.contains("uGlow.w * uGlow.w")) {
                add("shader 没按 w² 衰减，光晕会缩成 √w")
            }
            if (!optics.contains("sdfNormal")) add("折射法线没走 SDF 梯度")
            if (!optics.contains("uClarity")) add("缺中心通透提亮 uniform")
            if (!optics.contains("uLens")) add("缺按压透镜 uniform")
            val body = functionBodyWithReceiver(glass, "drawGlass")
            if (body.isEmpty()) add("drawGlass 函数体没找到")
            if (!body.contains("drawOpticalBody(")) add("drawGlass 没接通透厚度")
            if (!body.contains("drawSurfaceSweep(")) add("drawGlass 没接表面流光")
            val sweep = functionBodyWithReceiver(glass, "drawSurfaceSweep")
            if (!sweep.contains("press.focusX")) add("表面光斑没跟随手指 X")
            if (!sweep.contains("press.focusY")) add("表面光斑没跟随手指 Y")
            // 新绘制层不许自带 API 门槛；门槛只在 Optics 里，否则 31-32 又丢效果。
            listOf("drawOpticalBody", "drawSurfaceSweep").forEach { name ->
                if (functionBodyWithReceiver(glass, name).contains("SDK_INT")) {
                    add("$name 里有 SDK_INT 门槛，31-32 会丢效果")
                }
            }
        }
        assertTrue(
            "光晕量纲 / 绘制层接线不完整：\n" + missing.joinToString("\n"),
            missing.isEmpty(),
        )
    }

    // ------------------------------------------------------------------ 规则 9

    /**
     * **按压要真的跟手，且亮灭时序非对称。**
     *
     * #279 的记录写「亮 120ms / 灭 360ms 非对称」，代码却让同一条 spring 管两个方向；
     * `DockRow` 也只在 down 上报一次位置，名字叫「跟随手指」其实钉在按下点。
     * 本轮两处都补上，同时用量化上报守住 #277 那条「动画期间零重组」。
     */
    @Test
    fun `按压持续跟手且亮灭时序非对称`() {
        val dock = dockSource()
        val missing = buildList {
            if (!dock.contains("DOCK_TRACKING_QUANTUM")) {
                add("位置上报没量化，逐事件写 state 会重现按压期重组")
            }
            if (!dock.contains("event.changes.firstOrNull { it.id == pointerId }")) {
                add("手势循环没按首指持续读取位置（多指会跳指或钉在按下点）")
            }
            if (!dock.contains("dx >= slopPx && dx > dy")) {
                add("斜向滑动缺水平主导判定，会误触发拖动切 Tab")
            }
            if (!dock.contains("onPress(nx, ny)")) add("移动位置没回传宿主")
            if (!dock.contains("if (pressing) GlassPressInSpec else GlassPressOutSpec")) {
                add("intensity 没按方向切 spec，非对称时序没接上")
            }
            if (!dock.contains("durationMillis = 120")) add("亮起不是 120ms")
            if (!dock.contains("durationMillis = 360")) add("熄灭不是 360ms")
        }
        assertTrue(
            "跟手 / 时序接线不完整：\n" + missing.joinToString("\n"),
            missing.isEmpty(),
        )
    }

    // ------------------------------------------------------------------ 规则 10

    /**
     * **常态磨砂必须与液态玻璃共用同一条采样链路，且跳过 AGSL。**
     *
     * #281 用户要「不开液态玻璃时，平常状态的底栏也能通透磨砂、隐约看到下方内容」。
     * 三个最容易静默出错、编译与 detekt 都查不到的点：
     *
     * 1. 源层仍写成 `liquidGlassDock && isLiquidGlassBlurSupported()` ⇒ 关开关时
     *    `contentLayer` 没登记，磨砂糊到的是**空背景**，真机表现为"底栏变灰了一块"；
     * 2. 在 `ui/shell` 另起一套采样 / 另画半透明蒙层 ⇒ 与真模糊打架，
     *    也重演 #120/#193/#195「同一规则写两处」；
     * 3. 磨砂也走 [glassRenderEffect] ⇒ 每帧编译/更新 AGSL uniform，
     *    而常态本该安静且零额外开销。
     *
     * 同时钉住 API < 31 的实色降级仍在 —— 半透明 + 无模糊 = 列表文字穿栏。
     */
    @Test
    fun `常态磨砂共用采样链路且跳过AGSL`() {
        val glass = glassSource("LiquidGlass.kt")
        val optics = glassSource("LiquidGlassOptics.kt")
        val source = glassSource("LiquidGlassSource.kt")
        val dock = dockSource()
        val shell = stripComments(File(uiDir, "shell/MainShellScreen.kt").readText())
        val missing = buildList {
            if (!glass.contains("enum class DockMaterial")) add("没定义两档材质")
            if (!glass.contains("val opticsEnabled = material == DockMaterial.Liquid")) {
                add("LiquidGlassLayer 没按材质决定是否走 AGSL")
            }
            if (!functionBodyWithReceiver(glass, "drawGlass").contains("drawInsetShadow(")) {
                add("drawGlass 没接 #281 的内阴影")
            }
            if (!dock.contains("dockMaterialOf(liquidGlass)")) add("底栏没按开关选材质")
            if (!dock.contains("material == DockMaterial.Liquid")) add("液态玻璃分支没接上")
            if (!dock.contains("material = DockMaterial.Frosted")) add("磨砂分支没接上")
            if (!dock.contains("Surface(")) add("API<31 的实色降级分支丢了")
            if (!optics.contains("frostedRenderEffect")) add("磨砂没有独立效果入口")
            if (!source.contains("if (!opticsEnabled)")) add("backdrop 没按材质切效果")
            if (!source.contains("frostedRenderEffect(blurRadiusPx = radiusPx)")) {
                add("backdrop 没接磨砂效果")
            }
            if (!shell.contains("val glassSourceActive = isLiquidGlassBlurSupported()")) {
                add("源层没对两档材质统一开启")
            }
            if (shell.contains("glassSourceActive = liquidGlassDock")) {
                add("源层仍乘开关，关掉液态玻璃时磨砂会糊到空背景")
            }
        }
        assertTrue(
            "常态磨砂链路不完整：\n" + missing.joinToString("\n"),
            missing.isEmpty(),
        )
    }

    // ----------------------------------------------------------------- 规则 11

    /**
     * **真模糊两档不许再画整圈细描边（#282）。**
     *
     * 用户反馈「通常模式和液态玻璃下，底栏外框都有很小很小的一圈边线，视觉效果不好」。
     * 根因是旧第 ⑧ 层：沿 Outline 用 `style.stroke` 描一圈 1dp 线，两档共有。
     * 现在边界交给 ③ 内阴影（3dp 厚边）与 ⑥ 镜面 rim —— 「有厚度的受光/暗部」，
     * 不是一条细线。降级实色档（`drawGlass` 里 `if (!blurAvailable)` 提前 return 之前）
     * 仍允许画一圈给不透明板收边；那句在 `return` **之前**。
     *
     * ⇒ 钉法：取 `drawGlass` 函数体，第一个 `return`（降级档）之后不许再出现
     *    `style.stroke`。谁把那圈细线加回真模糊路径，这条立刻红。
     */
    @Test
    fun `真模糊两档不画整圈细描边`() {
        val body = functionBodyWithReceiver(glassSource("LiquidGlass.kt"), "drawGlass")
        assertTrue("drawGlass 函数体没找到", body.isNotEmpty())
        val afterFallbackReturn = body.substringAfter("return", "")
        assertTrue(
            "#282：真模糊两档不画 1dp 整圈 `style.stroke` 细描边；" +
                "降级实色档那一圈必须在 `if (!blurAvailable) { … return }` 之前。",
            !afterFallbackReturn.contains("style.stroke"),
        )
    }

    // ----------------------------------------------------------------- 规则 12

    /**
     * **深色光照档必须一处定义、全链路生效（#283）。**
     *
     * 用户反馈深色底栏「外围有点脏脏的、周围光照与深色模式对比有问题」。根因是
     * 白高光 + 黑内阴影 + 8dp 黑外影三者全开满，而三者散落在 6 个绘制函数与布局层里。
     * 这类改动最容易出现「改了 7 处、漏了第 8 处」—— 漏掉的那处会继续用满强度，
     * 在深色下重新长出一道刺眼白边或一圈脏黑晕，编译、detekt、既有单测全查不出来。
     *
     * ⇒ 钉三件事：
     * 1. 绘制层不许出现任何绕开缩放的 `style.sheen.copy(` / `Color.Black.copy(` /
     *    已作废的 `RimLineColor`，白色一律走 `sheenAt`、黑色一律走 `shadeAt`；
     * 2. 三个档位由 `glassLighting(darkTheme)` **一处定义**并全链路接进 style
     *    （散成三个 `if` 既容易漏改，也会撞 detekt 的复杂度上限），style 自己提供入口函数；
     * 3. 布局层 `.shadow(...)` 读 `glassStyle.shadowElevation`，不许写死 8dp 常量
     *    （Material 深色规范：elevation 靠表面色阶，不靠自定义 drop shadow）。
     */
    @Test
    fun `深色光照全链路走统一入口且阴影由style携带`() {
        val glass = glassSource("LiquidGlass.kt")
        val dock = dockSource()
        val drawn = listOf(
            "drawGlass",
            "drawInsetShadow",
            "drawOpticalBody",
            "drawSurfaceSweep",
            "drawSpecularRim",
            "drawFocusSheen",
        ).joinToString("\n") { name -> functionBodyWithReceiver(glass, name) }
        // ⚠️ 拆成两个小函数：detekt `CyclomaticComplexMethod ≤14`，一条条堆 if 会把
        //    **用例本身**判红（本轮实测 18），与本文件 stripComments 拆小函数同理。
        val missing = lightingDrawIssues(drawn) + lightingWiringIssues(glass, dock)
        assertTrue(
            "深色光照档接线不完整：\n" + missing.joinToString("\n"),
            missing.isEmpty(),
        )
    }

    /** 规则 12 上半：绘制层不许留任何绕开深色缩放的写法。 */
    private fun lightingDrawIssues(drawn: String): List<String> = buildList {
        listOf(
            "style.sheen.copy(" to "仍有白色高光直接 style.sheen.copy，深色档不会收敛",
            "Color.Black.copy(" to "仍有黑色暗部直接 Color.Black.copy，深色档不会收敛",
            "RimLineColor" to "还在引用已作废的 RimLineColor",
        ).forEach { (needle, reason) ->
            if (drawn.contains(needle)) add(reason)
        }
        listOf("style.sheenAt(", "style.shadeAt(").forEach { entry ->
            if (!drawn.contains(entry)) add("绘制层没走 $entry")
        }
    }

    /** 规则 12 下半：三档一处定义、全链路接进 style，底栏阴影读 style 不写死。 */
    private fun lightingWiringIssues(glass: String, dock: String): List<String> = buildList {
        listOf(
            "fun sheenAt(" to "LiquidGlassStyle 没提供 sheenAt 统一入口",
            "fun shadeAt(" to "LiquidGlassStyle 没提供 shadeAt 统一入口",
            "fun glassLighting(darkTheme: Boolean)" to "缺深色光照档的单一定义点",
            "val lighting = glassLighting(darkTheme)" to "liquidGlassStyle 没取光照档",
            "lighting.sheenScale" to "sheenScale 没接进 style",
            "lighting.shadeScale" to "shadeScale 没接进 style",
            "lighting.shadowElevation" to "shadowElevation 没接进 style",
            "LiquidGlass.DARK_SHEEN_SCALE" to "深色档没引用 DARK_SHEEN_SCALE",
            "LiquidGlass.DARK_SHADE_SCALE" to "深色档没引用 DARK_SHADE_SCALE",
            "LiquidGlass.DarkShadowElevation" to "深色档没引用 DarkShadowElevation",
        ).forEach { (needle, reason) ->
            if (!glass.contains(needle)) add(reason)
        }
        if (!dock.contains(".shadow(elevation = glassStyle.shadowElevation")) {
            add("底栏阴影没读 style 的档位值")
        }
        if (dock.contains(".shadow(elevation = LiquidGlass.ShadowElevation")) {
            add("底栏阴影仍写死浅色档 8dp，深色下会重现脏边")
        }
    }

    // ----------------------------------------------------------------- 规则 13

    /**
     * **Haze Glass 路径不叠自绘 overlay，且液态玻璃用中性白 tint（2026-12-24 晚）。**
     *
     * 用户真机反馈：「底栏脏兮兮、光照光强不对、灰暗」。
     * 根因：① Haze Glass 的 `backgroundColor` 用了主题冷灰 `style.fill`（浅色 #EBEAE9 / 深色 #282827）
     * ⇒ 浅色整条发灰、深色发脏；② 另一层 `drawGlassOverlay` 又画了自绘的 2dp specular rim，
     * 与 Haze 内置 rim 叠成两道光边；③ 顶光定在胶囊正中（灯打在钢板中心），不像液态玻璃。
     * ⇒ 钉住：Haze 分支调用 `rememberHazeGlassStyle`（内部 `tint(White 0.14/0.10)`），
     * 且 `LiquidGlassLayer` 的 Haze 分支里不再出现 `drawGlassOverlay`。
     */
    @Test
    fun `Haze分支不叠自绘overlay且液态玻璃走中性白tint`() {
        val glass = glassSource("LiquidGlass.kt")
        val layer = functionBodyWithReceiver(glass, "LiquidGlassLayer")
        val hazePart = layer.substringBefore("rememberHazeGlassStyle(").let { layer } // full body
        assertTrue(
            "Haze 路径必须调 rememberHazeGlassStyle（抽出的 GlassStyle 构建）",
            layer.contains("rememberHazeGlassStyle("),
        )
        assertTrue(
            "Haze 分支不得再叠自绘 drawGlassOverlay（Haze 自带 rim ⇒ 双层高光边 = 脏）",
            !layer.contains("drawGlassOverlay("),
        )
        val hazeStyle = functionBodyWithReceiver(glass, "rememberHazeGlassStyle")
        assertTrue("液态玻璃必须用中性白 tint", hazeStyle.contains("tint("))
        // 2026-12-25：交互不做整材质缩放 —— 以手指为轴收缩会在中央「+」玻璃珠与底栏间
        // 露出细小错位光圈（点左偏左、点右偏右）。透镜放大只由折射倍率与折射带表达。
        assertTrue("Haze 分支不得启用交互材质缩放", !glass.contains("interactionTransformTarget"))
        assertTrue("tint 取 LIQUID_TINT_ALPHA_LIGHT / DARK 常量", hazeStyle.contains("LIQUID_TINT_ALPHA_LIGHT"))
        // 2026-12-25：对齐 Haze 2.1 `GlassStyle.material3()` 口径，底色改由材质给定
        // （中性白 .62 / 中性黑 .55 半透明定锚），不再透明听任捕获内容决定明暗 ——
        // 否则卡包 / 设置等留白页底栏会掉成灰板（真机 209.7 vs 密码页 228.5）。
        assertTrue("液态玻璃必须用稳定半透明底色定锚", hazeStyle.contains("backgroundColor(liquidBaseColor(dark))"))
        assertTrue(
            "稳定底色常量必须在位",
            glass.contains("LIQUID_BASE_ALPHA_LIGHT = 0.62f") &&
                glass.contains("LIQUID_BASE_ALPHA_DARK = 0.55f"),
        )
        assertTrue("必须设顶部光源 BiasAlignment", hazeStyle.contains("lightPosition("))
    }

    // ----------------------------------------------------------------- 规则 14

    /**
     * **Haze Glass 的样式必须用调用方传入的 shape；按压坐标必须是像素（2026-12-24 夜）。**
     *
     * 两条「编译过但真机上错」的遗漏：
     * 1. `rememberHazeGlassStyle` 里把 `shape(...)` 写死成 `RoundedCornerShape(percent = 50)`，
     *    忽略了 `LiquidGlassLayer(shape=…)` —— 胶囊碰巧等价（圆角 50%），但换形状就不一致；
     * 2. `PressInteraction.Press(Offset)` 被喂了 0..1 的归一化坐标，而 Haze 按**像素**
     *    把它 clamp 到节点尺寸 ⇒ 高光钉在左上角（0..1px），不跟手。
     */
    @Test
    fun `Haze样式用传入shape且按压位置用像素`() {
        val glass = glassSource("LiquidGlass.kt")
        val dock = dockSource()
        val hazeStyle = functionBodyWithReceiver(glass, "rememberHazeGlassStyle")
        assertTrue("rememberHazeGlassStyle 必须接收 shape 参数", glass.contains("cornerShape: RoundedCornerShape"))
        assertTrue("rememberHazeGlassStyle 必须使用传入的 cornerShape", hazeStyle.contains("shape(cornerShape)"))
        assertTrue("不得再写死 RoundedCornerShape(percent = 50)", !hazeStyle.contains("RoundedCornerShape(percent = 50)"))
        assertTrue(
            "按压位置必须走 onPressPx 像素坐标（不能用 0..1 归一化 x/y 拼 Offset 喂给 Haze）",
            dock.contains("onPressPx = { pos ->") && dock.contains("PressInteraction.Press(pos)"),
        )
        assertTrue("DockRow 必须上报像素位置", dock.contains("onPressPx(down.position)"))
    }

    // ----------------------------------------------------------------- 规则 15

    /**
     * **Haze 内置 Glass 预设的明暗响应必须按 App 主题钉死（2026-12-25）。**
     *
     * Haze `GlassStyle.regular` / `clear` 的 Light / Dark 响应按**系统**
     * `Configuration.uiMode` 选（`GlassSystemAppearance`）；本 App 的主题模式只换
     * `MaterialTheme`，从不改 uiMode ⇒ 手动选「深色」而系统还是浅色时，玻璃拿的是
     * 浅色档 `whitePoint = 0.55`（深色档 −0.22）、`chromaMultiplier 1.5`（深色 1.1），
     * 近黑底上被整体提成**亮灰白**（用户截图：深色下 ⋮ 菜单面板与底栏发亮、白字看不清）。
     *
     * ⇒ 两处 Haze 样式构造（`rememberHazeGlassStyle` 的两个材质分支、`LiquidGlassSheet`）
     * 都必须调 `pinGlassToneToAppTheme`，helper 写齐三个外观差异参数、按材质分两档。
     */
    @Test
    fun `Haze玻璃明暗响应按App主题钉死_不认系统uiMode`() {
        val glass = glassSource("LiquidGlass.kt")
        val sheet = glassSource("GlassSheet.kt")
        val tone = functionBodyWithReceiver(glass, "pinGlassToneToAppTheme")
        val missing = listOf("contrast(", "whitePoint(", "chromaMultiplier(")
            .filterNot { tone.contains(it) }
        assertTrue(
            "pinGlassToneToAppTheme 必须写齐 contrast / whitePoint / chromaMultiplier：$missing",
            missing.isEmpty(),
        )
        assertTrue(
            "磨砂 / 液态两种材质都要各自钉一套",
            tone.contains("DockMaterial.Frosted") && tone.contains("DockMaterial.Liquid"),
        )
        // 数值照抄 Haze 2.1.0 内置预设（深色档 whitePoint 为负，浅色档为正）。
        assertTrue(
            "Regular 两档常量必须与 Haze 预设一致（浅 0.55 / 深 −0.22）",
            glass.contains("REGULAR_DARK_WHITE_POINT = -0.22f") &&
                glass.contains("REGULAR_LIGHT_WHITE_POINT = 0.55f"),
        )
        assertTrue(
            "Clear 两档常量必须与 Haze 预设一致（浅 0.17 / 深 −0.18）",
            glass.contains("CLEAR_DARK_WHITE_POINT = -0.18f") &&
                glass.contains("CLEAR_LIGHT_WHITE_POINT = 0.17f"),
        )
        val hazeStyle = functionBodyWithReceiver(glass, "rememberHazeGlassStyle")
        val callsInStyle = Regex("pinGlassToneToAppTheme\\(").findAll(hazeStyle).count()
        assertTrue(
            "rememberHazeGlassStyle 的 Frosted / Liquid 两个分支都要钉（实际 $callsInStyle 处）",
            callsInStyle == 2,
        )
        val sheetBody = functionBodyWithReceiver(sheet, "LiquidGlassSheet")
        assertTrue(
            "LiquidGlassSheet 的 Haze 样式也要钉（菜单 / 面板不走底栏那条路）",
            sheetBody.contains("pinGlassToneToAppTheme("),
        )
        assertTrue(
            "LiquidGlassSheet 的 remember 键里要带 darkTheme（切深浅色要重建 style）",
            sheet.contains("remember(style, shape, darkTheme)"),
        )
    }

    // ----------------------------------------------------------------- 规则 16

    /**
     * **纯黑（OLED）主题下面板不能用 `surface`（= Color.Black）做填充底色（2026-12-25）。**
     *
     * 用户开着「深色 + 纯黑背景 + 动态取色 + 液态玻璃 + 顶部模糊」。`applyPureBlack` 把
     * `surface` 压成 `Color.Black` ⇒ `LiquidGlassSheet` 原先传 `scheme.surface` 做 `fill`，
     * 面板就是「80% 不透明的纯黑玻璃」：和页面底一个颜色，`edgeShadow` 又是黑，只剩一圈
     * 反光、读作一块黑洞。修法：纯黑时填充基色换一档容器色 `surfaceContainerHigh`
     * （纯黑主题 #1C1C1C），与顶栏 `topBarBackdropColor` 同一思路。
     */
    @Test
    fun `纯黑主题下面板填充基色不能是纯黑surface`() {
        val sheet = glassSource("GlassSheet.kt")
        assertTrue(
            "纯黑时填充基色必须换 surfaceContainerHigh（不能直接用 scheme.surface = Color.Black）",
            sheet.contains("if (scheme.surface == Color.Black) scheme.surfaceContainerHigh"),
        )
        assertTrue("liquidGlassStyle 的 surface 参数要接换过的 fillBase", sheet.contains("surface = fillBase"))
        // 非纯黑场景保持原样（仍是 surface），避免改变浅色 / 普通深色的既有观感。
        assertTrue(
            "非纯黑必须回落到 scheme.surface，不能一律换成容器色",
            sheet.contains("else scheme.surface"),
        )
    }

    // ----------------------------------------------------------------- helpers





    /**
     * 局部放大镜透明化（2026-12-26，A′）：中央「+」槽正圆 + L2 在透镜区挖洞 +
     * L3 无实底 + 互补双行裁切。槽位映射与坐标口径由纯函数钉住。
     */
    @Test
    fun `放大镜统一椭圆胶囊透明且底层在透镜区挖洞`() {
        val dock = dockSource()
        assertTrue("所有槽统一椭圆胶囊透镜、不再切正圆",
            dock.contains("val lensWidth: Dp = 76.dp") &&
                dock.contains("val lensHeight: Dp = 64.dp") &&
                dock.contains("fun lensSize(isAddSlot: Boolean): DpSize = DpSize(lensWidth, lensHeight)"))
        assertTrue("透镜圆角必须与底栏胶囊同源（50% 两端半圆）",
            dock.contains("val lensCornerPercent: Float = 0.50f") &&
                dock.contains("lensCapsulePath(rect, Spec.lensCornerPercent)"))
        assertTrue("透镜纵向居中，探出量由尺寸差决定", dock.contains("val lensLift: Dp = 0.dp"))
        assertTrue("必须区分中央加号槽", dock.contains("fun isAddSlot(slot: Int): Boolean = slot == spec.addSlotIndex"))
        assertTrue("透镜不得铺不透明实底", !dock.contains("drawRect(color = baseColor)"))
        assertTrue("L2 必须在透镜区挖洞以根治双弧线",
            dock.contains("clipPath(lensCapsulePath(rect, Spec.lensCornerPercent), ClipOp.Difference)"))
        assertTrue("L3 必须绘制完整主色行与常态行互补裁切",
            dock.contains("DockLensTabsRow(") && dock.contains("rememberDockLensRectInRow("))
        assertTrue("槽位映射必须走纯函数", dock.contains("dockSlotTabIndex("))
        assertTrue("透镜矩形必须由纯函数计算", dock.contains("dockLensRectInRowPx("))
        assertTrue("透镜位置必须在绘制期读 State 以避免逐帧重组",
            dock.contains("state.x.floatValue") && dock.contains("derivedStateOf"))
        assertTrue("L3 透镜必须抽成 DockLensOverlay 并用 matchParentSize 隔离测量",
            dock.contains("private fun BoxScope.DockLensOverlay(") &&
                dock.contains(".matchParentSize()"))
        val dragElse = "} else {\n" +
            "                        onPress(nx, ny)\n" +
            "                        onPressPx(change.position)"
        assertTrue("拖动期间不得逐帧写宿主 focus / Haze Press", dock.contains(dragElse))
    }

    /** 规范化架构门禁：配置集中、几何单一真源、视觉可插拔、挖洞与裁切同源。 */
    @Test
    fun `底栏布局量化契约与可插拔架构不被破坏`() {
        val dock = dockSource()
        assertTrue("尺寸与外观必须集中在 DockLayoutSpec",
            dock.contains("data class DockLayoutSpec(") &&
                dock.contains("val DefaultDockLayoutSpec = DockLayoutSpec()"))
        assertTrue("几何计算必须收编在 DockGeometry", dock.contains("data class DockGeometry("))
        assertTrue("L2 与 L3 必须共用 DockGeometry.lensRect（不得各算各的）",
            dock.contains("geometry.lensRect(state.x.floatValue, density)"))
        assertTrue("透镜材质必须可插拔", dock.contains("interface DockLensStyle") &&
            dock.contains("fun dockLensStyleOf("))
        assertTrue("低版本必须同时关闭 lens 手势与透镜",
            dock.contains("val lensEnabled = liquidGlass && blurAvailable"))
        assertTrue("淡出期 L2 挖洞必须与 L3 alpha 同步",
            dock.contains("state.alpha.floatValue <= Spec.lensMinAlpha"))
        assertTrue("中央玻璃珠宽高必须同取自 Spec.bubbleSize，不得口径分叉",
            dock.contains(".width(Spec.bubbleSize)") &&
                dock.contains(".height(if (glass) Spec.bubbleSize"))
    }

    /** 透镜矩形在 DockRow 内容区坐标系内的口径：中心 x = rowWidth*x，y 与槽位尺寸无关。 */
    @Test
    fun `透镜矩形在行坐标系内与槽位中心对齐`() {
        val regular = dockLensRectInRowPx(
            rowWidthPx = 1000f, horizontalInsetPx = 60f, x = 0.5f, centerYPx = 120f,
            lensSizePx = Size(300f, 200f),
        )
        assertEquals(350f, regular.left)
        assertEquals(650f, regular.right)
        assertEquals(20f, regular.top)
        assertEquals(220f, regular.bottom)
        val add = dockLensRectInRowPx(
            rowWidthPx = 1000f, horizontalInsetPx = 60f, x = 0.5f, centerYPx = 120f,
            lensSizePx = Size(200f, 200f),
        )
        assertEquals(regular.center.y, add.center.y)
    }

    /** 2026-12-26 参考图口径：上下略探出底栏，左右靠边时贴屏幕即止、绝不飞出屏幕。 */
    @Test
    fun `透镜骑在底栏上且左右不飞出屏幕`() {
        val rowW = 1000f
        val inset = 60f // L2 内容区左缘到屏幕左缘的距离
        val size = Size(300f, 288f) // 高 > 底栏 240f ⇒ 上下各探出 24f
        for (x in listOf(0f, 0.01f, 0.1f, 0.5f, 0.9f, 0.99f, 1f)) {
            val r = dockLensRectInRowPx(
                rowWidthPx = rowW, horizontalInsetPx = inset, x = x,
                centerYPx = 120f, lensSizePx = size,
            )
            assertTrue("x=$x 左缘飞出屏幕", r.left >= -inset)
            assertTrue("x=$x 右缘飞出屏幕", r.right <= rowW + inset)
            assertEquals("x=$x 上沿须探出底栏", -24f, r.top)
            assertEquals("x=$x 下沿须探出底栏", 264f, r.bottom)
        }
        val leftmost = dockLensRectInRowPx(rowW, inset, 0f, 120f, size)
        val rightmost = dockLensRectInRowPx(rowW, inset, 1f, 120f, size)
        assertEquals(-inset, leftmost.left)
        assertEquals(rowW + inset, rightmost.right)
    }

    /** 2026-12-26 宽度链与溢出不变量：改任何尺寸前先过这一关，避免容器/按钮/透镜挤出界。 */
    @Test
    fun `底栏宽度链与溢出不变量不被破坏`() {
        val dock = dockSource()
        val spec = DefaultDockLayoutSpec
        // 以 360dp 宽屏（1080px @3x）为基准：L0 = 360 - 2*12 = 336dp，L2 = 336 - 2*8 = 320dp
        val geometry = DockGeometry(containerWidth = 360.dp - spec.outerPaddingX * 2, spec = spec)
        assertEquals(320.dp, geometry.rowWidth)
        assertEquals(64.dp, geometry.slotWidth)

        // ① 水平探出上限必须恰等于 L2 内容区左缘到屏幕的距离（贴屏幕即止，不飞出）
        assertEquals(spec.outerPaddingX + spec.rowPaddingX, geometry.lensHorizontalInset)
        // ② 透镜上下探出量必须 ≤ L0 上留白（否则透镜顶缘会冲出 L0 容器压到内容）
        val overflowY = (spec.lensHeight - spec.barHeight) / 2f
        assertTrue("透镜上探不得超出 L0 上留白", overflowY <= spec.outerPaddingTop)
        // ③ 中央玻璃珠、选中 pill 必须落在单槽内，不得挤压相邻 Tab
        assertTrue("玻璃珠必须 ≤ 槽宽", spec.bubbleSize <= geometry.slotWidth)
        assertTrue("选中 pill 必须 ≤ 槽宽 - 2*4dp inset", spec.bubbleSize <= geometry.slotWidth - 8.dp)
        // ④ L0 总高恒定，不随透镜尺寸变化（配合 DockLensOverlay.matchParentSize 隔离测量）
        assertEquals(86.dp, spec.totalHeight)
        assertTrue(spec.lensHeight > spec.barHeight)
        assertTrue("L3 必须与 L2 同宽同坐标系",
            dock.contains(".matchParentSize()") && dock.contains(".padding(horizontal = Spec.rowPaddingX)"))
    }

    /**
     * 2027-01-02：**只有「自己采样背景」的层（`source != null`，如底栏胶囊）才允许走 hazeGlass。**
     *
     * 底栏中央 52dp「+」玻璃珠传 `source = null`，契约是「叠在底栏已模糊过的玻璃上、只画装饰」。
     * Haze 分支一度只判 `hazeState != null` ⇒ 玻璃珠被再套一次 hazeGlass：重新采样页面原始背景，
     * 并再画一套 specular rim / edgeShadow / 边缘折射带；在 52dp 小圆上就是玻璃珠外圈「包了一层
     * 发虚的环」（深 / 浅色都出现，用户真机截图）。⇒ 源码钉死：Haze 分支条件必须带 `source != null`。
     */
    @Test
    fun `装饰玻璃珠不得走 hazeGlass_仅采样层走 Haze 分支`() {
        val source = glassSource("LiquidGlass.kt")
        val body = functionBodyWithReceiver(source, "LiquidGlassLayer")
        assertTrue("找不到 LiquidGlassLayer 函数体", body.isNotEmpty())
        assertTrue(
            "Haze 分支必须同时要求 source != null（否则 source = null 的玻璃珠会再采样 + 第二套 rim）",
            body.contains("if (blur && hazeState != null && source != null)"),
        )
        // 玻璃珠（AddButton）仍必须传 source = null，走自绘 drawGlass 分支
        val dock = dockSource()
        assertTrue("底栏中央玻璃珠必须保持 source = null（不自行采样）",
            dock.contains("source = null"))
    }


}
