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
 * [AutofillSaveInfo.resolveSaveSpec] 纯函数契约：
 * 1. 平台常量值精确锁死；
 * 2. 兼容模式（`FLAG_COMPATIBILITY_MODE_REQUEST`）或无密码框一律不挂保存（防 Edge 掩码假密码误弹）；
 * 3. `type` 恒为 `SAVE_TYPE_PASSWORD`，`requiredIds` 只放密码框、账号框放 `optionalIds`（对齐 Bitwarden 与 AOSP 第 4 条）；
 * 4. 非兼容模式有密码框时保留 `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`，绝不误开跨屏 `FLAG_DELAY_SAVE`。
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
        assertThat(AutofillSaveInfo.resolveSaveSpec(usernameId = "user-id", passwordId = null)).isNull()
    }

    @Test
    fun `compat mode never builds save spec even when both fields exist`() {
        assertThat(AutofillSaveInfo.resolveSaveSpec("u", "p", isInCompatMode = true)).isNull()
        assertThat(AutofillSaveInfo.resolveSaveSpec<String>(null, "p", isInCompatMode = true)).isNull()
    }

    @Test
    fun `username plus password uses password type with password required and username optional`() {
        val spec = AutofillSaveInfo.resolveSaveSpec(usernameId = "u", passwordId = "p")!!
        assertThat(spec.typeFlags).isEqualTo(AutofillSaveInfo.SAVE_TYPE_PASSWORD)
        assertThat(spec.requiredIds).containsExactly("p")
        assertThat(spec.optionalIds).containsExactly("u")
        assertThat(spec.flags).isEqualTo(AutofillSaveInfo.SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE)
        // 不启用跨屏 FLAG_DELAY_SAVE（= 4）
        assertThat(spec.flags and 4).isEqualTo(0)
    }

    @Test
    fun `password only screen keeps password required and empty optional`() {
        val passOnly = AutofillSaveInfo.resolveSaveSpec<String>(null, "p")!!
        assertThat(passOnly.typeFlags).isEqualTo(AutofillSaveInfo.SAVE_TYPE_PASSWORD)
        assertThat(passOnly.requiredIds).containsExactly("p")
        assertThat(passOnly.optionalIds).isEmpty()
        assertThat(passOnly.flags).isEqualTo(AutofillSaveInfo.SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE)
    }

    @Test
    fun `same id for username and password is not duplicated into optionalIds`() {
        val spec = AutofillSaveInfo.resolveSaveSpec("same", "same")!!
        assertThat(spec.requiredIds).containsExactly("same")
        assertThat(spec.optionalIds).isEmpty()
    }
}
