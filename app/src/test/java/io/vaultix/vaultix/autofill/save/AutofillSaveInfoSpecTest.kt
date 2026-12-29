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
 * [AutofillSaveInfo.resolveSaveSpec] 纯函数契约（P1-3）：
 * 1. 平台常量值精确锁死（防 stub jar 字段运行时读成 0 的假绿）；
 * 2. 纯账号页（无密码框）不挂登录保存，不再把 `SAVE_DATA_TYPE_PASSWORD` 挂到只有账号 id 的 SaveInfo 上；
 * 3. 有密码框时恒带 `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`，修「跳走不弹保存」；绝不误开跨屏 `FLAG_DELAY_SAVE`。
 */
class AutofillSaveInfoSpecTest {

    @Test
    fun `platform constants match framework values and live in distinct domains`() {
        assertThat(AutofillSaveInfo.SAVE_TYPE_PASSWORD).isEqualTo(1)
        assertThat(AutofillSaveInfo.SAVE_TYPE_USERNAME).isEqualTo(8)
        assertThat(AutofillSaveInfo.SAVE_TYPE_EMAIL_ADDRESS).isEqualTo(16)
        assertThat(AutofillSaveInfo.SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE).isEqualTo(1)
    }

    @Test
    fun `username only without password field returns null`() {
        assertThat(
            AutofillSaveInfo.resolveSaveSpec(
                usernameId = "user-id",
                passwordId = null,
                isEmailUsername = false,
            ),
        ).isNull()
    }

    @Test
    fun `username plus password builds spec with invisible flag and both type bits`() {
        val spec = AutofillSaveInfo.resolveSaveSpec(
            usernameId = "u",
            passwordId = "p",
            isEmailUsername = false,
        )!!
        assertThat(spec.requiredIds).containsExactly("u", "p").inOrder()
        assertThat(spec.typeFlags).isEqualTo(AutofillSaveInfo.SAVE_TYPE_USERNAME or AutofillSaveInfo.SAVE_TYPE_PASSWORD)
        assertThat(spec.flags).isEqualTo(AutofillSaveInfo.SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE)
        // 不启用跨屏 FLAG_DELAY_SAVE（= 4）
        assertThat(spec.flags and 4).isEqualTo(0)
    }

    @Test
    fun `email username adds email bit while password only never adds username bits`() {
        val email = AutofillSaveInfo.resolveSaveSpec("u", "p", isEmailUsername = true)!!
        assertThat(email.typeFlags).isEqualTo(
            AutofillSaveInfo.SAVE_TYPE_USERNAME or
                AutofillSaveInfo.SAVE_TYPE_PASSWORD or
                AutofillSaveInfo.SAVE_TYPE_EMAIL_ADDRESS,
        )

        val passOnly = AutofillSaveInfo.resolveSaveSpec<String>(null, "p", isEmailUsername = true)!!
        assertThat(passOnly.typeFlags).isEqualTo(AutofillSaveInfo.SAVE_TYPE_PASSWORD)
        assertThat(passOnly.requiredIds).containsExactly("p")
        assertThat(passOnly.flags).isEqualTo(AutofillSaveInfo.SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE)
    }

    @Test
    fun `same id for username and password is deduplicated in requiredIds`() {
        val spec = AutofillSaveInfo.resolveSaveSpec("same", "same", isEmailUsername = false)!!
        assertThat(spec.requiredIds).containsExactly("same")
    }
}
