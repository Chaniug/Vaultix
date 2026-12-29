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
import io.vaultix.vaultix.autofill.model.ParsedStructure

/**
 * 保存提示（`SaveInfo`）构造。
 *
 * ⚠️ **没有 SaveInfo 就永远不会有 `onSaveRequest`**——框架只在 FillResponse 里带了
 * SaveInfo 时才会在合适的保存事件上回调保存。
 *
 * ## 字段声明契约（2026-12-29 修正，对齐 AOSP `SaveInfo` javadoc 与 Bitwarden `AutofillPartition.Login`）
 *
 * 1. **`type` 只给 `SAVE_DATA_TYPE_PASSWORD`**：AOSP 明说 type 主要用于系统保存 UI 选文案
 *    （"just `SAVE_DATA_TYPE_PASSWORD` would be enough"），不再叠 `USERNAME` 位。
 * 2. **`requiredIds` 只放可见密码框**：密码为空时框架不触发保存；
 *    **可见账号框放 `optionalIds`**（非空才调 `setOptionalIds`，空数组会抛 `IllegalArgumentException`）。
 *    这样当用户选用 Vaultix 的 Dataset 且未改动任何字段时，`Dataset` 覆盖 required + optional
 *    全部字段并与屏幕一致 ⇒ 命中 AOSP 第 4 条「存在完全匹配屏幕的 Dataset」，**框架直接不发 `onSaveRequest`**。
 * 3. **兼容模式（`FLAG_COMPATIBILITY_MODE_REQUEST`）一律不挂 `SaveInfo`**（对齐 Bitwarden
 *    `SaveInfoBuilderImpl`：兼容模式下密码字段给的是掩码字符，不能可靠保存）。
 * 4. `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`（非兼容模式）保留，修原生 App 登录后跳走不弹保存。
 */
object AutofillSaveInfo {

    // ── 平台常量精确镜像（`javap -constants` 核对过 android.jar 的 ConstantValue）──
    // 注意 `SAVE_TYPE_PASSWORD` 与 `SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE` 虽然都是 1，但分属两个参数域，绝不混用。

    /** `SaveInfo.SAVE_DATA_TYPE_PASSWORD`（= 1）。 */
    internal const val SAVE_TYPE_PASSWORD = 1

    /** `SaveInfo.SAVE_DATA_TYPE_USERNAME`（= 8，保留供单测锁数值）。 */
    internal const val SAVE_TYPE_USERNAME = 8

    /** `SaveInfo.SAVE_DATA_TYPE_EMAIL_ADDRESS`（= 16，保留供单测锁数值）。 */
    internal const val SAVE_TYPE_EMAIL_ADDRESS = 16

    /** `SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`（= 1，flags 参数域）。 */
    internal const val SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE = 1

    /** 纯 JVM 可测的保存计划（泛型 ID：单测直接喂字符串，不构造 `AutofillId`）。 */
    internal data class SaveSpec<T>(
        val typeFlags: Int,
        val requiredIds: List<T>,
        val optionalIds: List<T>,
        val flags: Int,
    )

    /**
     * 纯函数：决定登录页要不要挂保存、挂什么 type / requiredIds / optionalIds / flags。
     *
     * - 兼容模式或无密码框 → `null`；
     * - `usernameId` 与 `passwordId` 相同时只留 `requiredIds`（不重复放进 `optionalIds`）；
     * - 只要求密码框 id，不强制要求同屏一定有账号框（分屏登录密码屏可由保存流程借前屏账号）。
     */
    internal fun <T> resolveSaveSpec(
        usernameId: T?,
        passwordId: T?,
        isInCompatMode: Boolean = false,
    ): SaveSpec<T>? {
        if (passwordId == null || isInCompatMode) return null
        val optional = if (usernameId != null && usernameId != passwordId) listOf(usernameId) else emptyList()
        return SaveSpec(
            typeFlags = SAVE_TYPE_PASSWORD,
            requiredIds = listOf(passwordId),
            optionalIds = optional,
            flags = SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE,
        )
    }

    fun build(parsed: ParsedStructure, isInCompatMode: Boolean = false): SaveInfo? {
        // SaveInfo.Builder 需要 API 27+；setFlags 自 API 26 起就有，setOptionalIds 自 API 27 起有。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1 || isInCompatMode) return null
        val visible = parsed.fields.filter { it.isVisible }
        val usernameField = AutofillSaveMatcher.SAVE_USERNAME_HINTS.firstNotNullOfOrNull { hint ->
            visible.firstOrNull { it.hint == hint }
        }
        val passwordField = AutofillSaveMatcher.SAVE_PASSWORD_HINTS.firstNotNullOfOrNull { hint ->
            visible.firstOrNull { it.hint == hint }
        }
        val spec = resolveSaveSpec(
            usernameId = usernameField?.id,
            passwordId = passwordField?.id,
            isInCompatMode = isInCompatMode,
        ) ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            SaveInfo.Builder(spec.typeFlags, spec.requiredIds.toTypedArray<AutofillId>())
                .setFlags(spec.flags)
                .apply { applyOptionalIds(this, spec.optionalIds) }
                .build()
        } else {
            @Suppress("DEPRECATION")
            SaveInfo.Builder(spec.typeFlags)
                .setFlags(spec.flags)
                .apply { applyOptionalIds(this, spec.optionalIds) }
                .build()
        }
    }

    private fun applyOptionalIds(builder: SaveInfo.Builder, ids: List<AutofillId>) {
        // setOptionalIds 传空数组会抛 IllegalArgumentException，非空才调。
        if (ids.isNotEmpty()) builder.setOptionalIds(ids.toTypedArray())
    }
}
