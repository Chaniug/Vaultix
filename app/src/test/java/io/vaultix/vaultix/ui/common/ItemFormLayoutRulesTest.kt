/*
 * Vaultix — app:test · ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import io.vaultix.vaultix.ui.rules.stripComments

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 新建条目表单的布局纪律防退化测试。
 *
 * 为什么静态扫描：身份 18 个字段的分组边界、卡片索引、字段间距都是"编译能过、
 * 运行不崩，但改错就静默错位"的形状 —— 字段会被写进另一个字段的格子，
 * detekt 与纯函数单测都抓不到。钉住源码形状比构造 Compose 测试便宜得多。
 *
 * 真源：[`.ai/conventions/8.4-UI·观感-part1.md`](../../../../../../../.ai/conventions/8.4-UI·观感-part1.md)
 * 的间距阶梯，以及 2026-12-02 身份分组改动（只加小标题、不动字段顺序与间距）。
 */
class ItemFormLayoutRulesTest {

    private val repoRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val form: String = readSource("ItemFormDialog.kt")
    private val ownerBar: String = readSource("ItemOwnerBar.kt")
    private val ownerSheets: String = readSource("ItemOwnerSheets.kt")
    private val typeSheet: String = readSource("ItemTypeChoiceSheet.kt")

    private fun readSource(name: String): String =
        stripComments(File(repoRoot, "java/io/vaultix/vaultix/ui/common/$name").readText())

    @Test
    fun `身份分组按字段定位而不是硬编码下标`() {
        assertTrue(
            "分组边界必须走 identityRange(first,last)，否则字段顺序一调就静默错位",
            form.contains("private fun identityRange(first: Int, last: Int)"),
        )
        assertTrue(
            "四组边界必须引用真实字段：姓名 / 地址 / 联系方式 / 证件账号",
            form.contains("identityRange(R.string.identity_title, R.string.identity_last_name)") &&
                form.contains("identityRange(R.string.identity_address1, R.string.identity_country)") &&
                form.contains("identityRange(R.string.identity_company, R.string.identity_phone)") &&
                form.contains("identityRange(R.string.identity_ssn, R.string.identity_license)"),
        )
    }

    @Test
    fun `字段之间仍是12dp标尺`() {
        assertTrue(
            "身份/卡片字段之间必须保持 Spacing.md(12dp)，见 8.4-part1；加分组标题不是改间距的理由",
            form.contains("Column(verticalArrangement = Arrangement.spacedBy(Spacing.md))"),
        )
    }

    @Test
    fun `新建表单说明类型创建后不可更改`() {
        // 2026-12-19 C4：这句从表单常驻灰字搬进**类型弹层顶部**（首屏省 16~32dp）。
        // 断言跟着搬，不是删掉 —— 「创建后不可更改」仍必须在用户选类型的那一刻看得到，
        // 否则编辑态找不到类型选择器会被当成 bug。
        assertTrue(
            "类型弹层顶部必须说明「创建后不可更改」，否则编辑态找不到类型选择器会被当成 bug",
            typeSheet.contains("R.string.item_type_locked_hint"),
        )
        assertTrue(
            "KDBX 裁剪说明也必须在同一个弹层里，否则用户以为「功能没做完」",
            typeSheet.contains("R.string.item_type_kdbx_hint"),
        )
    }

    @Test
    fun `元信息走归属条而不是平铺在字段之前`() {
        // 2026-12-19 方案 B：库 + 文件夹 + 类型原来占 353dp，把密码顶到屏幕外。
        assertTrue(
            "名称下方必须是 ItemOwnerBar（一行状态筹码），不能退回三段带标题的表单区",
            form.contains("ItemOwnerBar("),
        )
        assertTrue(
            "表单正文不得再平铺「保存到库」区（它已进 VaultTargetSheet）",
            !form.contains("SaveTargetSection("),
        )
        assertTrue(
            "卡 1 只装类型专属字段：TypeFieldsCard 而不是带归属分界的旧写法",
            form.contains("private fun TypeFieldsCard(") && !form.contains("TypeFieldsDivider"),
        )
    }

    @Test
    fun `类型与库都只有一个热区`() {
        // C3：原来「当前类型卡片」+「更换类型」按钮两个控件干同一件事，横向多占 ~120dp。
        assertTrue(
            "类型筹码整枚即入口，直接开 TypeChoiceSheet",
            ownerBar.contains("TypeChoiceSheet("),
        )
        // ⚠️ 断言只写**资源名**、不写 `R.string.` 前缀：该字符串已随按钮一起删除
        //    （被"取代"的删，见 check_orphan_strings 判据），写成完整引用会被
        //    check_compile_smells 当成悬空资源引用判红。
        assertTrue(
            "不得再出现第二个「更换类型」按钮",
            !form.contains("item_type_change") && !ownerBar.contains("item_type_change"),
        )
        assertTrue(
            "单库 / 编辑态不出库筹码（没有可选意义）",
            ownerBar.contains("if (saveTargets.targets.size <= 1) return null"),
        )
    }

    @Test
    fun `归属条分格等宽铺满一行_不再横向滚动被推出屏幕`() {
        // 2026-12-19 21:05 实机反馈「选取文件夹的按钮比较靠右，视觉效果不太好吧」：
        // 三枚贴合内容宽 + 横向滚动的筹码，第三枚会被另两枚挤出屏幕右沿。
        // ⇒ 改用 weight(1f) 等宽铺满（OwnerTileRow），且不得再用 horizontalScroll。
        assertTrue(
            "归属条必须用等宽铺满一行的 OwnerTileRow",
            ownerBar.contains("private fun OwnerTileRow("),
        )
        assertTrue(
            "分格必须 weight(1f) 等宽",
            ownerBar.contains("modifier = Modifier.weight(1f)"),
        )
        assertTrue(
            "不得再用横向滚动把第三格推出屏幕",
            !ownerBar.contains("horizontalScroll(") && !ownerBar.contains("rememberScrollState("),
        )
        assertTrue(
            "不得再有单格宽度上限（等宽后无意义）",
            !ownerBar.contains("OWNER_CHIP_MAX_WIDTH"),
        )
    }

    @Test
    fun `归属条每格是说明加值_值不再被 AssistChip 的图标挤成两个字`() {
        // 2026-12-20 实机反馈：三枚 AssistChip 被截成「val…」「无…」「条码/二维码被遮住」。
        // ⇒ 自绘分格：第一行「图标 + 字段名 + ▾」，第二行独占整格宽度的当前值。
        assertTrue(
            "归属条不得退回 AssistChip（chrome 占掉 ~76dp 只剩两个字）",
            !ownerBar.contains("AssistChip("),
        )
        assertTrue(
            "每格必须有字段名（caption）说明这一格是什么",
            ownerBar.contains("caption = stringResource(R.string.item_field_type)") &&
                ownerBar.contains("caption = stringResource(R.string.save_target_label)") &&
                ownerBar.contains("caption = stringResource(R.string.item_folder)"),
        )
        assertTrue(
            "当前值必须走 maxLines=1 + Ellipsis，不得 Clip 硬裁",
            ownerBar.contains("overflow = TextOverflow.Ellipsis"),
        )
        assertTrue(
            "类型格必须取该类型的语义配色",
            ownerBar.contains("paletteFor(type)"),
        )
    }

    @Test
    fun `名称占位用浅色_不再像已经填好的值`() {
        // 2026-12-20 实机反馈「名称这里的提示字体颜色太深了，感觉像已经填写好的」：
        // 占位改走 outline（浅色 3.77:1 / 深色 5.8:1，24sp 大号文本过 AA），不用 onSurfaceVariant。
        assertTrue(
            "名称占位必须用 outline",
            form.contains("color = MaterialTheme.colorScheme.outline"),
        )
    }

    @Test
    fun `类型弹层每类一色且文字不再被裁切`() {
        // 2026-12-20 实机反馈：类型弹层全是同一灰底 + 长名称被遮住；
        // 用户问「每种类型是否考虑用不同颜色来显示类型的多样呢」。
        assertTrue(
            "类型卡片必须取各自的类型配色",
            typeSheet.contains("val palette = paletteFor(choice)"),
        )
        assertTrue(
            "类型卡片文字必须允许换行/省略号，不得默认 Clip",
            typeSheet.contains("overflow = TextOverflow.Ellipsis") &&
                !typeSheet.contains("maxLines = 1,"),
        )
    }

    @Test
    fun `文件夹弹层选中态是整行底色而不是远端勾`() {
        // 2026-12-19 21:05 实机反馈（同一处）：文件夹弹层的勾画在整行最右侧，读作
        // 「按钮太靠右」⇒ 选中态改整行 secondaryContainer 底，不再画 Check 图标。
        assertTrue(
            "文件夹弹层选中行要铺底色",
            ownerSheets.contains("secondaryContainer"),
        )
        assertTrue(
            "不得再画远端 Check 勾",
            !ownerSheets.contains("Icons.Filled.Check"),
        )
    }

    @Test
    fun `表单三处对齐轴统一_2FA扫码在框内且箭头与网址动作对齐`() {
        // 2026-12-31 精修：三条肉眼可见的对齐缺口，不改配色、不改既有布局契约。
        assertTrue("2FA 扫码必须收进 trailingIcon，让输入框与用户名/密码右缘齐平",
            Regex("""trailingIcon\s*=\s*\{\s*IconButton\(onClick = onScanTotp\)""").containsMatchIn(form))
        assertTrue("网址区两个动作必须两端对齐，不回到各占半行居中",
            form.contains("horizontalArrangement = Arrangement.SpaceBetween"))
        assertTrue("归属条 ▾ 箭头必须右对齐到每格右缘",
            ownerBar.contains("Spacer(Modifier.weight(1f))") && !ownerBar.contains("OWNER_TILE_CHEVRON_GAP"))
    }

    @Test
    fun `卡包新建也接了保存到库多选`() {
        // 2026-12-19 21:09 实机反馈「卡包界面点击新建卡包，好像都没有选择库的选项」
        // ⇒ CardWalletScreen 的 ItemFormDialog 必须传 saveTargets / currentVaultId。
        val screen = stripComments(
            File(repoRoot, "java/io/vaultix/vaultix/ui/cardwallet/CardWalletScreen.kt").readText(),
        )
        assertTrue(
            "卡包新建表单必须传 saveTargets（单库时 SaveTargetSection 自身不渲染）",
            screen.contains("saveTargets = saveTargets"),
        )
        assertTrue(
            "卡包新建表单必须传 currentVaultId（默认勾选基准库）",
            screen.contains("currentVaultId = "),
        )
    }

}
