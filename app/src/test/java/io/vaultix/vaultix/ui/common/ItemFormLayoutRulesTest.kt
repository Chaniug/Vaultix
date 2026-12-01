/*
 * Vaultix — app:test · ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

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
    private val form: String =
        stripComments(File(repoRoot, "java/io/vaultix/vaultix/ui/common/ItemFormDialog.kt").readText())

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
        assertTrue(
            "类型筹码下方必须说明「创建后不可更改」，否则编辑态找不到类型选择器会被当成 bug",
            form.contains("R.string.item_type_locked_hint"),
        )
    }

    /** 只剥整行 `//` 注释：断言全是代码原文，块注释不必处理。 */
    private fun stripComments(text: String): String = text
        .lines()
        .filterNot { it.trim().startsWith("//") }
        .joinToString("\n")
}
