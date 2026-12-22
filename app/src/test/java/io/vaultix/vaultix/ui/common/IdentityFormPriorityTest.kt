/*
 * Vaultix — app:test · ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import com.google.common.truth.Truth.assertThat
import io.vaultix.vaultix.R
import org.junit.Test

/**
 * 身份表单「高频优先 + 更多」（2026-12-22 方案 B）的集合守恒测试。
 *
 * 钉住三件最容易改错的事：
 * 1. 高频 6 + 折叠 12 = 全集 18，且两组无交集 —— 折叠绝不能让字段"消失"（#284）；
 * 2. 高频集合用 res id 定位，索引随 [IDENTITY_LABELS] 顺序变化自动跟随；
 * 3. 「已填 N 项」只数非空值，且只数折叠区自己的字段。
 */
class IdentityFormPriorityTest {

    @Test
    fun `高频6项与折叠12项恰好覆盖全集18字段且无交集`() {
        val primary = identityIndicesOf(IDENTITY_PRIMARY_LABELS)
        val more = identityIndicesExcept(IDENTITY_PRIMARY_LABELS)
        assertThat(primary).hasSize(6)
        assertThat(more).hasSize(12)
        assertThat(primary.toSet().intersect(more.toSet())).isEmpty()
        assertThat((primary + more).toSet()).containsExactlyElementsIn(0 until 18)
    }

    @Test
    fun `高频字段索引按标签定位顺序正确`() {
        // 称谓(0) 名(1) 姓(3) 公司(11) 邮箱(12) 电话(13)
        assertThat(identityIndicesOf(IDENTITY_PRIMARY_LABELS))
            .containsExactly(0, 1, 3, 11, 12, 13)
            .inOrder()
    }

    @Test
    fun `折叠区按原字段顺序且不含高频字段`() {
        // 中间名(2) 地址1..国家(4..10) 身份证(14) 用户名(15) 护照(16) 驾照(17)
        assertThat(identityIndicesExcept(IDENTITY_PRIMARY_LABELS))
            .containsExactly(2, 4, 5, 6, 7, 8, 9, 10, 14, 15, 16, 17)
            .inOrder()
    }

    @Test
    fun `已填计数只数折叠区非空字段`() {
        val values = List(18) { "" }.toMutableList().apply {
            this[0] = "张三"          // 高频，不计
            this[2] = "中间"          // 折叠，计
            this[4] = "地址"          // 折叠，计
            this[7] = "  "           // 纯空白，不计
            this[15] = "user"        // 折叠，计
        }
        val more = identityIndicesExcept(IDENTITY_PRIMARY_LABELS)
        assertThat(countFilledIdentity(values, more)).isEqualTo(3)
    }

    @Test
    fun `高频集合用res id定义而非硬编码下标`() {
        assertThat(IDENTITY_PRIMARY_LABELS).containsExactly(
            R.string.identity_title,
            R.string.identity_first_name,
            R.string.identity_last_name,
            R.string.identity_company,
            R.string.identity_email,
            R.string.identity_phone,
        ).inOrder()
    }
}
