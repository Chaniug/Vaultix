/*
 * Vaultix — app:autofill · save（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.autofill.save

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 保存抑制纯逻辑（[AutofillSaveMatcher.resolveSaveCandidate] 与 [AutofillSaveMatcher.alreadySaved]）契约测试。
 *
 * 针对真机反馈：Edge 登录用库里已有的账号密码、没改任何值，登录成功后仍弹「保存」。
 */
class AutofillSaveDecisionTest {

    // ---- 跨屏归并与字段有效性 ----

    @Test
    fun `单屏完整账号密码原样产出候选`() {
        val c = AutofillSaveMatcher.resolveSaveCandidate(
            listOf(AutofillSaveMatcher.ContextInput("example.com", " alice@x.com ", "S3cret!")),
        )!!
        assertThat(c.username).isEqualTo("alice@x.com")
        assertThat(c.password).isEqualTo("S3cret!")
    }

    @Test
    fun `只有密码没有账号且借不到前屏账号时不弹`() {
        assertThat(
            AutofillSaveMatcher.resolveSaveCandidate(
                listOf(AutofillSaveMatcher.ContextInput("example.com", "", "S3cret!")),
            ),
        ).isNull()
    }

    @Test
    fun `密码为空或最后一屏已无密码时不弹_不拿前一屏残留密码凑数`() {
        val two = listOf(
            AutofillSaveMatcher.ContextInput("example.com", "alice", "OldPw"),
            AutofillSaveMatcher.ContextInput("example.com", "alice", ""),
        )
        assertThat(AutofillSaveMatcher.resolveSaveCandidate(two)).isNull()
        assertThat(
            AutofillSaveMatcher.resolveSaveCandidate(
                listOf(AutofillSaveMatcher.ContextInput("example.com", "alice", "   ")),
            ),
        ).isNull()
    }

    @Test
    fun `分屏登录密码屏同 origin 可借前屏账号_跨 origin 绝不借`() {
        val borrowed = AutofillSaveMatcher.resolveSaveCandidate(
            listOf(
                AutofillSaveMatcher.ContextInput("accounts.example.com", "bob", ""),
                AutofillSaveMatcher.ContextInput("accounts.example.com", "", "Pw12345"),
            ),
        )!!
        assertThat(borrowed.username).isEqualTo("bob")
        assertThat(borrowed.password).isEqualTo("Pw12345")

        // 不同 origin（例如跳到了搜索页或第三方登录页）→ 不借
        assertThat(
            AutofillSaveMatcher.resolveSaveCandidate(
                listOf(
                    AutofillSaveMatcher.ContextInput("login.example.com", "bob", ""),
                    AutofillSaveMatcher.ContextInput("search.example.com", "", "Pw12345"),
                ),
            ),
        ).isNull()
        // originKey 为 null 时不借
        assertThat(
            AutofillSaveMatcher.resolveSaveCandidate(
                listOf(
                    AutofillSaveMatcher.ContextInput(null, "bob", ""),
                    AutofillSaveMatcher.ContextInput(null, "", "Pw12345"),
                ),
            ),
        ).isNull()
    }

    @Test
    fun `多个前屏同 origin 时借最近的一个账号`() {
        val c = AutofillSaveMatcher.resolveSaveCandidate(
            listOf(
                AutofillSaveMatcher.ContextInput("example.com", "first", ""),
                AutofillSaveMatcher.ContextInput("example.com", "second", ""),
                AutofillSaveMatcher.ContextInput("example.com", "", "Pw12345"),
            ),
        )!!
        assertThat(c.username).isEqualTo("second")
    }

    @Test
    fun `掩码圆点密码和掩码账号一律拦截_混合真密码不误伤`() {
        assertThat(AutofillSaveMatcher.isMaskedValue("••••••••••")).isTrue()
        assertThat(AutofillSaveMatcher.isMaskedValue("●●●●●●●●")).isTrue()
        assertThat(AutofillSaveMatcher.isMaskedValue("******")).isTrue()
        // 短密码（<6 位）与含非掩码字符的真密码不能被误判
        assertThat(AutofillSaveMatcher.isMaskedValue("***")).isFalse()
        assertThat(AutofillSaveMatcher.isMaskedValue("••••••a1")).isFalse()
        assertThat(AutofillSaveMatcher.isMaskedValue("My•Real•Pass")).isFalse()

        assertThat(
            AutofillSaveMatcher.resolveSaveCandidate(
                listOf(AutofillSaveMatcher.ContextInput("example.com", "alice", "••••••••••")),
            ),
        ).isNull()
        assertThat(
            AutofillSaveMatcher.resolveSaveCandidate(
                listOf(AutofillSaveMatcher.ContextInput("example.com", "●●●●●●●●", "RealPw123")),
            ),
        ).isNull()
    }

    // ---- 库内完全相同凭据抑制 ----

    private val existing = listOf(
        AutofillSaveMatcher.ExistingLogin(
            username = "Alice@Example.com",
            password = "ExactPw! ",
            uris = listOf("https://mail.example.com"),
        ),
    )

    @Test
    fun `同站同账号密码逐字相同即判定已保存_跨子域基域匹配也认`() {
        assertThat(
            AutofillSaveMatcher.alreadySaved(
                existing,
                uri = "https://accounts.example.com",
                username = "alice@example.com",
                password = "ExactPw! ",
            ),
        ).isTrue()
    }

    @Test
    fun `密码有任何改动或前后空格差异都不再抑制`() {
        assertThat(
            AutofillSaveMatcher.alreadySaved(existing, "https://example.com", "alice@example.com", "ExactPw!"),
        ).isFalse()
        assertThat(
            AutofillSaveMatcher.alreadySaved(existing, "https://example.com", "alice@example.com", "ExactPw!2"),
        ).isFalse()
    }

    @Test
    fun `不同主域不同账号不抑制_空 uri 时同账号同密码无 uri 条目兜底`() {
        assertThat(
            AutofillSaveMatcher.alreadySaved(existing, "https://other.org", "alice@example.com", "ExactPw! "),
        ).isFalse()
        assertThat(
            AutofillSaveMatcher.alreadySaved(existing, "https://example.com", "bob@example.com", "ExactPw! "),
        ).isFalse()

        val noUri = listOf(AutofillSaveMatcher.ExistingLogin("u", "p123456", emptyList()))
        assertThat(AutofillSaveMatcher.alreadySaved(noUri, "https://new-site.com", "u", "p123456")).isTrue()
    }

    @Test
    fun `安卓 App URI 精确匹配已保存条目`() {
        val appItem = listOf(AutofillSaveMatcher.ExistingLogin("u", "p123456", listOf("androidapp://com.demo.app")))
        assertThat(
            AutofillSaveMatcher.alreadySaved(appItem, "androidapp://com.demo.app", "u", "p123456"),
        ).isTrue()
        assertThat(
            AutofillSaveMatcher.alreadySaved(appItem, "androidapp://com.other.app", "u", "p123456"),
        ).isFalse()
    }
}
