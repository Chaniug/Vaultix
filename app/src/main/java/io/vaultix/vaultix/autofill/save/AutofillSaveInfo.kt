/*
 * Vaultix — app:autofill · save
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.autofill.save

import android.os.Build
import android.service.autofill.SaveInfo
import android.view.autofill.AutofillId
import io.vaultix.vaultix.autofill.model.FieldHint
import io.vaultix.vaultix.autofill.model.ParsedStructure

/**
 * 保存提示（`SaveInfo`）构造。
 *
 * ⚠️ **没有 SaveInfo 就永远不会有 `onSaveRequest`**——框架只在 FillResponse 里带了
 * SaveInfo 时才会在用户提交表单后回调保存（此前 `onSaveRequest` 是空实现，
 * 根因就是响应里没挂 SaveInfo）。
 *
 * requiredIds（API 28+）传账号 + 密码框：两者都有值时才提示保存，
 * 避免「只填了个搜索词就弹保存」。
 */
object AutofillSaveInfo {

    fun build(parsed: ParsedStructure): SaveInfo? {
        // SaveInfo.Builder 需要 API 27+；API 26 上不挂保存提示（好过运行时 NoSuchMethodError）。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
        val visible = parsed.fields.filter { it.isVisible }
        val usernameField = AutofillSaveMatcher.SAVE_USERNAME_HINTS.firstNotNullOfOrNull { hint ->
            visible.firstOrNull { it.hint == hint }
        }
        val passwordField = AutofillSaveMatcher.SAVE_PASSWORD_HINTS.firstNotNullOfOrNull { hint ->
            visible.firstOrNull { it.hint == hint }
        }
        val ids: List<AutofillId> = listOfNotNull(
            usernameField?.id ?: parsed.usernameId,
            passwordField?.id ?: parsed.passwordId,
        ).distinct()
        if (ids.isEmpty()) return null
        var types = SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD
        if (usernameField?.hint == FieldHint.EMAIL_ADDRESS) {
            types = types or SaveInfo.SAVE_DATA_TYPE_EMAIL_ADDRESS
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            SaveInfo.Builder(types, ids.toTypedArray()).build()
        } else {
            @Suppress("DEPRECATION")
            SaveInfo.Builder(types).build()
        }
    }
}
