/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.items

import io.vaultix.vaultix.ui.rules.stripComments
import io.vaultix.vaultix.ui.rules.functionBody

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 条目列表「M3 质感」的**六条可机检规范**（2026-11-12 第八轮 / #282 第 5 项起）。
 *
 * 用户反馈：「按域名显示之类的分组还不错，但是 UI 之类的可以稍微做的好看一点吗……
 * 参考一下 material3 的设计风格，**在不增加太多性能开销的情况下**，提升条目的质感，
 * 在外观和字体字号，显示效果，条目上的同步，验证码，通行密钥之类的小点缀上下点功夫」。
 *
 * 与 `LiquidGlassDockRulesTest` 同理：这些全是「编译过、detekt 查不到、真机才看得出来」
 * 的写法问题 —— 副标题截断、列表/详情两页一致性、点缀是否成组、有没有每行开销。
 * CI 没有真机，也跑不了 instrumented test，只能扫源码把写法钉住。
 *
 * ⚠️ 判据会随用户反馈**反转**，别把它当誓言：2026-12-30 包 E2 用共享底板替代组内散卡，
 *    #283 推翻了「计数胶囊」，
 *    #285 又推翻了 #282 的「分组头成块」（规则 3）并新增「组内紧 / 组间松」（规则 6）。
 *
 * ⚠️ 本文件刻意**不动**的运行时判据（云状态三态、按域名分组）由
 *    `CloudSyncBadgeTest` / `ItemsGroupingSiteTest` 负责；本文件只钉「显示层怎么写」。
 */
class ItemsRowStyleTest {

    private val mainRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val itemsDir = File(mainRoot, "java/io/vaultix/vaultix/ui/items")

    private fun itemsSource(): String =
        stripComments(File(itemsDir, "ItemsScreen.kt").readText())

    // ------------------------------------------------------------------ 规则 1

    /**
     * **副标题必须恒定一行，且类型徽标与详情页同款。**
     *
     * 长用户名不截断会把卡片撑成两行（一屏条目数跟着变）；标题的 `maxLines = 1` 是**本轮
     * 才补齐的行为变更**（见规则 5），此前密码页会折行，不是「早就如此」；
     * 类型此前是 `primary` 纯文字，与详情页 `ItemDetailScreen` 的
     * `TypeBadge(..., BadgeTone.NEUTRAL)` 不是一套语言 —— 8.4 点名的「同一规格在不同页
     * 长得不一样」。同时钉住「不许靠放大字号 / 加粗字重来提质感」（项目 8.8 §5）。
     */
    @Test
    fun `副标题恒定一行且类型徽标与详情页一致`() {
        val body = functionBody(itemsSource(), "ItemRowSubtitle")
        assertTrue("ItemRowSubtitle 函数体没找到", body.isNotEmpty())
        val textCalls = Regex("""\bText\s*\(""").findAll(body).count()
        val singleLine = Regex("""maxLines\s*=\s*1""").findAll(body).count()
        val missing = buildList {
            if (textCalls != 2) add("用户名 Text 应 2 处，实际 $textCalls")
            if (singleLine != textCalls) {
                add("每个 Text 都要 maxLines = 1，实际 $singleLine / $textCalls")
            }
            if (!body.contains("overflow = TextOverflow.Ellipsis")) add("缺 Ellipsis")
            if (!body.contains("TypeBadge(")) add("类型没走 TypeBadge（列表与详情会分叉）")
            if (!body.contains("BadgeTone.NEUTRAL")) add("类型徽标 tone 与详情页不一致")
            if (body.contains("fontSize")) add("不许改字号")
            if (body.contains("fontWeight")) add("不许改字重")
            if (body.contains("Brush.")) add("不许引入渐变（每行绘制开销）")
        }
        assertTrue("副标题规范：\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    // ------------------------------------------------------------------ 规则 2

    /**
     * **行尾点缀整组一个 tonal 底，不是每枚图标各包一个。**
     *
     * 用户点名「同步 / 验证码 / 通行密钥之类的小点缀」。做法必须守住「不增加太多
     * 性能开销」：整组一个 `Modifier.background` = 一次绘制、零新增 composable 层级、
     * 零状态、零动画；四枚圆点各包一层既吵，也违背 `CapabilityIcon` 的克制结论。
     *
     * 「没有点缀时早退」同样重要：本地 KDBX 的普通条目不该每行多一颗空灰点。
     * 三个共享组件（详情页 / 库列表也在用）不许被就地替换掉。
     */
    @Test
    fun `行尾点缀整组一个底且无点缀时早退`() {
        val body = functionBody(itemsSource(), "ItemRowTrailing")
        assertTrue("ItemRowTrailing 函数体没找到", body.isNotEmpty())
        val backgrounds = Regex("""\.background\s*\(""").findAll(body).count()
        val missing = buildList {
            if (backgrounds != 1) {
                add("应只有 1 个容器底（整组），实际 $backgrounds —— 每图标各包一个会加噪与开销")
            }
            if (!body.contains("CircleShape")) add("容器不是胶囊")
            if (!Regex("""if\s*\(!hasRowTrailing\(item, cloud\)\)\s*return""")
                    .containsMatchIn(body)
            ) {
                add("没有「无点缀 ⇒ 不画胶囊」的早退")
            }
            listOf("CloudSyncIcon(", "CapabilityIcon(").forEach { call ->
                if (!body.contains(call)) add("共享组件 $call 被换掉了（详情页会跟着变）")
            }
            // 2026-12-31 方案 1：库级云归顶部 VaultStatusRow，一屏一次，不再每行重复。
            if (!functionBody(itemsSource(), "VaultStatusRow").contains("VaultSourceCloudIcon(")) {
                add("库级云 VaultSourceCloudIcon 未归位到 VaultStatusRow")
            }
            listOf("fontSize", "fontWeight", "animate", "derivedStateOf", "Brush.", "graphicsLayer")
                .forEach { token ->
                    if (body.contains(token)) add("行尾不许出现 $token（每行开销 / 放大字号）")
                }
        }
        assertTrue("行尾点缀规范：\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    // ------------------------------------------------------------------ 规则 3

    /**
     * **分组头是「无背景 section header」，计数低调、不许有可点击暗示（#285 反转 #282）。**
     *
     * #282 把分组头做成 `surfaceContainerLow` 底 + 完整圆角的卡片，理由是「与卡片同属
     * 一个面、读成分节」。#283 只推翻了计数胶囊：`tertiaryContainer` + `CircleShape` 的
     * 高对比圆点在 M3 里读作 chip / badge，制造第二个假目标（整条 Row 才是唯一可点
     * 区域）⇒ 计数只许 `onSurfaceVariant` 纯文字、无容器底 / 形状 / 内边距。
     *
     * #285 用户反馈「域名每条分组与所在分组里的条目感觉不太紧密，不像一个整体」「一条
     * 一条的域名分组条，感觉让页面有一种分割的割裂感」⇒ **第 1 条的「成块」也被反转**：
     * 分组头与下面的条目是两张同形状的「面」并排，头就读成插进列表的**分割条**。
     * M3 的 section header 是**无背景**小标题；整体感交给间距（见 [规则 6]）。
     *
     * ⚠️ 折叠交互（`.clickable` + 箭头旋转）、`stateDescription` 读屏态、
     *    `weight(1f)` 右对齐、不放大字号字重 —— 这些既有约束继续钉住，别顺手删。
     */
    @Test
    fun `分组头无背景成节且计数低调无点击暗示`() {
        val body = functionBody(itemsSource(), "GroupHeader")
        assertTrue("GroupHeader 函数体没找到", body.isNotEmpty())
        // 「count.toString()」之后就是计数 Text 的剩余参数与函数收尾，足够单独判定
        // 计数有没有被套进 chip 外壳。
        val countBlock = body.substringAfter("count.toString()", "")
        val missing = buildList {
            // ★ #285：整条头一个背景都不许有（#282 的「恰好 1 个」判据作废）。
            if (Regex("""\.background\s*\(""").findAll(body).count() != 0) {
                add("分组头不许有容器底（#285：带底 + 圆角会读成插进列表的分割条）")
            }
            if (body.contains("RoundedCornerShape") || body.contains(".clip(")) {
                add("分组头不该再有圆角 / 裁切（那是卡片的形状，不是 section header）")
            }
            if (!body.contains(".clickable(onClick = onToggle)")) add("折叠交互丢了")
            // 计数那组判据抽走：本函数原本 11 个 if，detekt 圈复杂度评到 15（上限 14）。
            addAll(groupHeaderCountViolations(body, countBlock))
            if (!body.contains("colorScheme.onSurface")) add("标题没降到正文色")
            if (!body.contains("weight(1f)")) add("标题没占权重，计数不会右对齐")
            if (!body.contains("stateDescription")) add("读屏展开态丢了")
            if (body.contains("fontSize") || body.contains("fontWeight")) add("不许放大字号/加粗")
        }
        assertTrue("分组头规范：\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    /** 计数「低调」的四条判据；拆出来只为让规则 3 守住 detekt `CyclomaticComplexMethod ≤14`。 */
    private fun groupHeaderCountViolations(body: String, countBlock: String): List<String> = buildList {
        if (countBlock.contains("CircleShape") || countBlock.contains(".background(")) {
            add("计数仍是胶囊 / 带底（#283 已作废，会读作可点击 chip）")
        }
        if (countBlock.contains(".padding(")) add("计数仍带内边距，会读成 chip")
        if (body.contains("tertiaryContainer")) add("计数仍用 tertiary 高对比色")
        if (!body.contains("colorScheme.onSurfaceVariant")) add("计数没降到次要文字色")
    }

    // ------------------------------------------------------------------ 规则 6

    /**
     * **包 E2（2026-12-30 反转 #285 的「组内 4dp 卡间距」）：Inset Grouped 一张圆角底板 + 组内细分割线。**
     *
     * 用户拍板去线框化：每条密码不再是一张独立 0.5dp 描边 Card（一屏 200 条线框盒子），
     * 而是**整组共享一张 22dp 圆角底板**（首行上圆角 / 中间直角 / 末行下圆角拼接），
     * 组内行距 [GROUP_ITEM_GAP] = 0dp，行间用缩进细分割线（[ItemRow] 的 `HorizontalDivider`）分隔；
     * 组与组之间仍由 [GROUP_SECTION_GAP] 拉开（组间 > 组内）。
     *
     * #285 的「分组头无背景 section header」由规则 3 继续钉住，不因底板化而回退。
     *
     * ⚠️ 2026-12-31 分态收紧：E2 只适用于 [grouped = true]。不分组在数据层仍是一个
     *    含全部条目的大组，零间距会让整屏连成一条带色大板、呼吸感全无 ⇒ 不分组恢复
     *    独立散卡（[UNGROUPED_ITEM_GAP] = 8dp + 0.5dp 描边 + 独立圆角 + 无分割线）。
     */
    @Test
    fun `分组底板组内零间距共享圆角且有缩进分割线`() {
        val source = itemsSource()
        val list = functionBody(source, "ItemsList")
        assertTrue("ItemsList 函数体没找到", list.isNotEmpty())
        val section = constDp("GROUP_SECTION_GAP")
        val inner = constDp("GROUP_ITEM_GAP")
        val header = constDp("GROUP_HEADER_GAP")
        val missing = buildList {
            if (!list.contains("Arrangement.spacedBy(0.dp)")) add("列表没保持 spacedBy(0)")
            if (section <= 0f) add("组间间距 GROUP_SECTION_GAP 必须大于 0")
            if (inner != 0f) add("组内行间距必须为 0（行与行拼接成一张底板），实际 $inner")
            if (header < 0f || section <= header) add("组间间距必须大于分组头与底板间距")
            if (list.contains("ITEM_CARD_GAP")) {
                add("列表仍在使用旧的 8dp 散卡间距常量 ITEM_CARD_GAP")
            }
            listOf("GROUP_SECTION_GAP", "GROUP_ITEM_GAP", "GROUP_HEADER_GAP").forEach { name ->
                if (!list.contains(name)) add("$name 定义了却没在 ItemsList 里用")
            }
            if (!list.contains("groupIndex == 0")) add("首组没单独收间距（会多出组间空白）")
            if (!list.contains("firstItemId")) add("组内首条没识别（首行上圆角无法判断）")
            if (!list.contains("lastItemId")) add("组内末条没识别（末行下圆角与末行无分割线无法判断）")
            if (!list.contains("groupItemShape(")) add("没调用 groupItemShape 给行分配位置圆角")
            if (!list.contains("showBottomDivider = grouped && !isLastInGroup")) {
                add("没按「分组态非末行才画分割线」传 showBottomDivider")
            }
            addAll(insetGroupRowStyleViolations(source))
        }
        assertTrue("分组底板规范：\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    /** 不分组必须保留独立散卡呼吸缝（2026-12-31 用户真机反馈「呼吸感没有了」）。 */
    @Test
    fun `不分组模式恢复独立散卡间距与描边`() {
        val list = functionBody(itemsSource(), "ItemsList")
        assertTrue("不分组间距 UNGROUPED_ITEM_GAP 必须 > 0", constDp("UNGROUPED_ITEM_GAP") > 0f)
        assertTrue("ItemsList 必须按 grouped 分态使用 UNGROUPED_ITEM_GAP",
            list.contains("UNGROUPED_ITEM_GAP"))
        assertTrue("ItemRow 必须按 grouped 分态决定描边",
            functionBody(itemsSource(), "ItemRow").contains("showBorder = !grouped"))
    }

    /** ItemRow 内部去描边与分割线判据（拆出为守 detekt 圈复杂度 ≤14）。 */
    private fun insetGroupRowStyleViolations(source: String): List<String> = buildList {
        val rowBody = functionBody(source, "ItemRow")
        if (!rowBody.contains("showBorder = !grouped")) add("ItemRow 没按 grouped 分态决定描边")
        if (!rowBody.contains("HorizontalDivider(")) add("ItemRow 缺行底缩进分割线 HorizontalDivider")
    }

    // ------------------------------------------------------------------ 规则 4

    /**
     * **美化不许改判据。**
     *
     * #282 只动「怎么画」：`ItemRowSubtitle` 的三种 `displayMode` 分支、
     * `hasRowTrailing` 的四项判据都属于 #278 之后钉过的逻辑，不许在美化里被顺手合并
     * （例如只判 `cloud != null` ⇒ 收藏 / TOTP 条目会行尾空白却仍画胶囊，或反之）。
     *
     * ⚠️ 2026-12-31 语义归位：仅把第一项从 `cloud != null` 收紧为
     *    `cloud == ItemCloudBadge.PENDING`（库级云移入 VaultStatusRow、SYNCED 静默），
     *    其余三项与 `ItemRowSubtitle` 分支一字不动；`cloudSyncBadgeOrNull` 纯函数与
     *    `CloudSyncBadgeTest` 全部保留，语义判据没有合并。
     *
     * ⚠️ 云状态三态与分组逻辑的运行时行为另有 `CloudSyncBadgeTest` /
     *    `ItemsGroupingSiteTest`，本条不重复钉，避免两处规则漂移。
     */
    @Test
    fun `美化不改显示偏好与点缀判据`() {
        val source = itemsSource()
        // `hasRowTrailing` 是表达式体函数（没有 `{`），不能用 functionBody 取，
        // 直接截到下一个 private fun 之前 —— 它后面紧跟的就是 ItemRowTrailing 的 KDoc。
        val trailing = source
            .substringAfter("private fun hasRowTrailing", "")
            .substringBefore("private fun ItemRowTrailing", "")
        val subtitle = functionBody(source, "ItemRowSubtitle")
        val missing = buildList {
            listOf(
                "cloud == ItemCloudBadge.PENDING",
                "item.favorite",
                "item.totp.isNullOrBlank()",
                "fido2Credentials",
            ).forEach { token ->
                if (!trailing.contains(token)) add("hasRowTrailing 漏了 $token")
            }
            if (!subtitle.contains("ItemsCardDisplayMode.All")) add("All 分支丢了")
            if (!subtitle.contains("ItemsCardDisplayMode.TitleUsername")) add("TitleUsername 分支丢了")
            if (!subtitle.contains("VaultItemType.Login")) add("Login 判断丢了")
        }
        assertTrue("判据被改动：\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    // ------------------------------------------------------------------ 规则 5

    /**
     * **标题恒定一行 —— #282 唯一的【显示行为变更】，必须单列一条钉住。**
     *
     * 密码页 `ItemRow` 此前标题会折行，而 TOTP / 卡包 / 通行密钥三个列表共用的
     * `EntryCard` 早已 `maxLines = 1`（见 `EntryCard.kt` 的 `EntryCardTitleLineHeight`
     * KDoc）—— 密码页是唯一例外。8.4 点名的「同一规格在不同页长得不一样」正是这类
     * 廉价感来源，故本轮把漏掉的这一处补齐：长标题由折行改为 Ellipsis 截断，
     * 并用统一行高收窄文本块。
     *
     * ⚠️ 这不是纯美化：若哪天要恢复折行，必须四个列表一起改，别只把这里删回去。
     *    规则 1 的 KDoc 曾误写「标题早就 maxLines = 1」，与代码注释矛盾，已订正。
     */
    @Test
    fun `标题恒定一行且四页规格一致`() {
        val body = functionBody(itemsSource(), "ItemRow")
        assertTrue("ItemRow 函数体没找到", body.isNotEmpty())
        val missing = buildList {
            if (!body.contains("style = MaterialTheme.typography.titleMedium")) {
                add("标题字号被改（8.8 §5：不靠放大字号提质感）")
            }
            if (!body.contains("maxLines = 1")) {
                add("标题丢了 maxLines = 1 —— 会退回折行，与其余三个列表分叉")
            }
            if (!body.contains("TextOverflow.Ellipsis")) add("标题缺 Ellipsis")
            if (!body.contains("lineHeight = EntryCardTitleLineHeight")) {
                add("标题没用统一行高（默认 24sp 余量会把文本块往下推）")
            }
            if (body.contains("fontSize")) add("不许改字号")
        }
        assertTrue("标题规范：\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    // ----------------------------------------------------------------- helpers

    /** 读一个私有 `val NAME = N.dp` 的数值；读不到返回 -1 让断言明确失败。 */
    /** 解析间距常量：既支持 `.dp` 字面量，也支持 `Spacing.*` / `UiSize.*` 令牌。 */
    private fun constDp(name: String): Float {
        val source = itemsSource()
        val literal = Regex("""private val """ + Regex.escape(name) + """\s*=\s*([\d.]+)\.dp""")
            .find(source)?.groupValues?.get(1)?.toFloatOrNull()
        if (literal != null) return literal
        val token = Regex("""private val """ + Regex.escape(name) + """\s*=\s*\w+\.(\w+)""")
            .find(source)?.groupValues?.get(1)
        return when (token) {
            "HairGap" -> 2f
            "xs" -> 4f
            "TightGap" -> 6f
            "sm" -> 8f
            "RowVerticalPadding" -> 10f
            "md" -> 12f
            "lg" -> 16f
            "TouchTarget" -> 48f
            else -> -1f
        }
    }



}
