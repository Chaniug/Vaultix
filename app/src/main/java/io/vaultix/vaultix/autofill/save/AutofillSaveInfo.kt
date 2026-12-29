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

    // ── 平台常量精确镜像（`javap -constants` 核对过 android.jar 的 ConstantValue）──
    //
    // 纯 JVM 单测里直接引用部分 stub 字段会拿到非预期值；这里用显式字面量并在单测锁死数值。
    // 注意 `SAVE_TYPE_PASSWORD` 与 `SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE` 虽然都是 1，
    // 但分别属于 `type` 参数域与 `setFlags` 参数域，**绝不混用**。

    /** `SaveInfo.SAVE_DATA_TYPE_PASSWORD`（= 1）。 */
    internal const val SAVE_TYPE_PASSWORD = 1

    /** `SaveInfo.SAVE_DATA_TYPE_USERNAME`（= 8）。 */
    internal const val SAVE_TYPE_USERNAME = 8

    /** `SaveInfo.SAVE_DATA_TYPE_EMAIL_ADDRESS`（= 16）。 */
    internal const val SAVE_TYPE_EMAIL_ADDRESS = 16

    /**
     * `SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`（= 1，API 35 公开常量名；flag 位在旧版本已被识别）。
     *
     * 作用：用户输完密码点登录直接 `finish` 跳走、页面所有输入框一起不可见时，系统框架据此
     * 通知服务补发 `onSaveRequest`，修「原生 App 登录后跳走从不弹保存提示」。不挂跨屏
     * `FLAG_DELAY_SAVE`（= 4）：我方尚无跨窗口合并 username 字段的支撑，贸然开只会漏保存。
     */
    internal const val SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE = 1

    /** 纯 JVM 可测的保存计划（泛型 ID：单测直接喂字符串，不构造 `AutofillId`）。 */
    internal data class SaveSpec<T>(
        val typeFlags: Int,
        val requiredIds: List<T>,
        val flags: Int,
    )

    /**
     * 决定要不要挂登录保存提示、挂什么 type 与 flags（纯函数，对齐 Bitwarden `SAVE_INFO_NO_PASSWORD_FIELD` 策略）。
     *
     * - **没有可见密码框（`passwordId == null`）直接返回 `null`**：纯账号/邮箱首屏不弹「保存密码」，
     *   也不会带 `SAVE_DATA_TYPE_PASSWORD` 空口号（旧实现 `ids` 非空就建 `SaveInfo`，纯账号页也会挂密码保存）。
     * - 有密码框：恒挂 `SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE`；`usernameId` 非空才叠 `USERNAME` 位（`distinct` 防同 id 重复），
     *   账号语义是邮箱时再叠 `EMAIL_ADDRESS` 位。
     */
    internal fun <T> resolveSaveSpec(
        usernameId: T?,
        passwordId: T?,
        isEmailUsername: Boolean,
    ): SaveSpec<T>? {
        if (passwordId == null) return null
        val required = listOfNotNull(usernameId, passwordId).distinct()
        var typeFlags = SAVE_TYPE_PASSWORD
        if (usernameId != null) {
            typeFlags = typeFlags or SAVE_TYPE_USERNAME
        }
        if (isEmailUsername && usernameId != null) {
            typeFlags = typeFlags or SAVE_TYPE_EMAIL_ADDRESS
        }
        return SaveSpec(
            typeFlags = typeFlags,
            requiredIds = required,
            flags = SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE,
        )
    }

    fun build(parsed: ParsedStructure): SaveInfo? {
        // SaveInfo.Builder 需要 API 27+；setFlags 自 API 26 起就有（SDK api-versions.xml 核对）。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
        val visible = parsed.fields.filter { it.isVisible }
        val usernameField = AutofillSaveMatcher.SAVE_USERNAME_HINTS.firstNotNullOfOrNull { hint ->
            visible.firstOrNull { it.hint == hint }
        }
        val passwordField = AutofillSaveMatcher.SAVE_PASSWORD_HINTS.firstNotNullOfOrNull { hint ->
            visible.firstOrNull { it.hint == hint }
        }
        val spec = resolveSaveSpec(
            usernameId = usernameField?.id ?: parsed.usernameId,
            passwordId = passwordField?.id ?: parsed.passwordId,
            isEmailUsername = usernameField?.hint == FieldHint.EMAIL_ADDRESS,
        ) ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            SaveInfo.Builder(spec.typeFlags, spec.requiredIds.toTypedArray<AutofillId>())
                .setFlags(spec.flags)
                .build()
        } else {
            @Suppress("DEPRECATION")
            SaveInfo.Builder(spec.typeFlags)
                .setFlags(spec.flags)
                .build()
        }
    }
}
