/*
 * Vaultix — app:autofill · save
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * URI 归一与更新判定思路参考 Bastion `AutofillSaveActivity`（GPL-3.0，
 * Copyright 2025 JoyinJoester）与 Bitwarden 保存流程：网页存 `https://host`、
 * App 存 `androidapp://包名`；已存在「同 URI + 同账号」条目时提示更新而非新建。
 */
package io.vaultix.vaultix.autofill.save

import io.vaultix.common.UriFormat
import io.vaultix.vaultix.autofill.model.FieldHint
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.autofill.match.UriMatcher
import java.util.Locale

/** 保存流程的纯判定（无 Android 框架依赖，可 JVM 单测）。 */
object AutofillSaveMatcher {

    /**
     * 保存时可当「账号」的字段语义（按优先级）：注册 / 登录页常把账号框标成
     * `emailAddress` 或电话，只认 `USERNAME` 会把注册邮箱漏掉。
     */
    val SAVE_USERNAME_HINTS: List<FieldHint> = listOf(
        FieldHint.USERNAME,
        FieldHint.EMAIL_ADDRESS,
        FieldHint.PHONE_NUMBER,
    )

    /**
     * 保存时可当「密码」的字段语义（按优先级）：注册 / 改密页密码框常是 `newPassword`
     * （[FieldHint.NEW_PASSWORD]），只认 `PASSWORD` 会存成空密码。
     * 新密码优先于旧密码，避免改密页保存成旧密码。
     */
    val SAVE_PASSWORD_HINTS: List<FieldHint> = listOf(
        FieldHint.NEW_PASSWORD,
        FieldHint.PASSWORD,
    )

    /** 按语义优先级取第一个非空可见值（纯函数，便于单测）。 */
    fun pickSaveValue(
        candidates: List<Pair<FieldHint, String?>>,
        preferredHints: List<FieldHint>,
    ): String {
        preferredHints.forEach { hint ->
            candidates.firstOrNull { (fieldHint, value) ->
                fieldHint == hint && !value.isNullOrBlank()
            }?.let { return it.second.orEmpty() }
        }
        return ""
    }

    /**
     * 本次保存要写入条目的 URI：
     * - 网页：`https://<host>`（浏览器场景用地址栏/结构兜底域名同样生效）；
     * - 原生 App：`androidapp://<package>`（Bitwarden 官方形态，其它客户端也认）；
     * - 两者都没有 → null（仍然可以保存，只是条目不带 URI，后续无法自动匹配）。
     */
    fun targetUri(webDomain: String?, packageName: String?): String? {
        val host = webDomain?.trim()?.takeIf { it.isNotBlank() }
        if (host != null) return "https://${host.lowercase(Locale.ROOT)}"
        val pkg = packageName?.trim()?.takeIf { it.isNotBlank() }
        return pkg?.let { UriFormat.androidAppUri(it) }
    }

    /**
     * 找「同一站点 / 同一 App + 同一账号」的既有条目（Bitwarden 保存时的更新判定）：
     * 命中即提示「更新密码」，避免同一账号反复存出重复条目。
     *
     * 判定顺序：URI 相同（基域口径）且账号相同 → 仅账号相同（URI 缺失时兜底）。
     * 账号为空时不按账号匹配（否则会把所有无名条目当成同一个）。
     */
    fun findExisting(items: List<VaultItem>, uri: String?, username: String): VaultItem? {
        val candidates = items.filter { it.type == VaultItemType.Login }
        val name = username.trim()
        val byUriAndName = candidates.firstOrNull { item ->
            sameUri(item, uri) && name.isNotBlank() && item.username.equals(name, ignoreCase = true)
        }
        if (byUriAndName != null) return byUriAndName
        if (name.isBlank() || uri.isNullOrBlank()) return null
        return candidates.firstOrNull { item ->
            item.username.equals(name, ignoreCase = true) && item.uris.isEmpty()
        }
    }

    /** 默认条目名：优先域名（去掉 www.），其次应用包名。 */
    fun defaultTitle(webDomain: String?, packageName: String?, appLabel: String?): String {
        val host = webDomain?.trim()?.takeIf { it.isNotBlank() }
        if (host != null) return host.lowercase(Locale.ROOT).removePrefix("www.")
        val label = appLabel?.trim()?.takeIf { it.isNotBlank() }
        if (label != null) return label
        return packageName.orEmpty()
    }

    /** 一个 `FillContext` 提取出的保存候选输入（纯数据，便于 JVM 单测与跨屏归并）。 */
    data class ContextInput(
        val originKey: String?,
        val username: String,
        val password: String,
    )

    /** 归并后的可保存登录凭据。 */
    data class SaveCandidate(
        val username: String,
        val password: String,
    )

    /**
     * 跨屏归并 + 字段有效性过滤（纯函数，对齐 Bitwarden `processSaveRequest` 与 `toSaveItemWithEarlierUsername`）：
     *
     * - **密码只看最后一个上下文**（`last`）：最后一屏已不是密码表单就不保存，绝不拿更早页面残留的密码
     *   跨页硬凑（防止登录跳走后的搜索页 / 确认页误弹）；
     * - 最后一屏 `password` 为空或为掩码圆点串（兼容模式 `"••••••••"`）→ 返回 null；
     * - 账号优先取 `last.username`；为空时只从**更早且 `originKey` 完全相同**的上下文里倒序借一个非空账号
     *   （绝不跨站点借账号）；借不到 → 返回 null（不弹空账号的保存卡片）；
     * - `username` 为掩码串同样拒绝。
     */
    fun resolveSaveCandidate(contexts: List<ContextInput>): SaveCandidate? {
        val last = contexts.lastOrNull() ?: return null
        val password = last.password
        if (password.isBlank() || isMaskedValue(password)) return null
        val username = last.username.takeIf { it.isNotBlank() }
            ?: contexts.dropLast(1)
                .lastOrNull {
                    last.originKey != null &&
                        it.originKey == last.originKey &&
                        it.username.isNotBlank() &&
                        !isMaskedValue(it.username)
                }
                ?.username
            ?: return null
        if (username.isBlank() || isMaskedValue(username)) return null
        return SaveCandidate(username = username.trim(), password = password)
    }

    /**
     * 是否为系统掩码串（`•` / `●` / `*` 组成的 6 位及以上等长串）：兼容模式下 Android 把密码框
     * 文本以圆点暴露给辅助功能/自动填充，绝不可当成真实密码保存或覆盖条目。
     */
    fun isMaskedValue(value: String): Boolean {
        val t = value.trim()
        return t.length >= MASK_MIN_LENGTH && t.all { it == '•' || it == '●' || it == '*' }
    }

    /** 查重用的最小已有登录凭据投影（由 `AutofillCredential` / `VaultItem` 映射而来，纯 JVM 可测）。 */
    data class ExistingLogin(
        val username: String,
        val password: String,
        val uris: List<String>,
    )

    /**
     * 是否已存在**完全相同凭据**（同站/同 URI 口径 + 同账号忽略大小写 + **密码逐字相等不 trim**）：
     * 命中即说明这次登录没有带来任何新秘密，无需弹「保存 / 更新密码」打扰用户。
     *
     * 密码若被用户修改过（哪怕只差 1 个字符）返回 false —— 那时才应该弹「更新密码」。
     */
    fun alreadySaved(
        items: List<ExistingLogin>,
        uri: String?,
        username: String,
        password: String,
    ): Boolean {
        val name = username.trim()
        if (password.isEmpty() || isMaskedValue(password) || name.isEmpty()) return false
        return items.any { item ->
            item.username.trim().equals(name, ignoreCase = true) &&
                item.password == password &&
                matchesSavedUris(item.uris, uri)
        }
    }

    private fun matchesSavedUris(savedUris: List<String>, uri: String?): Boolean {
        if (uri.isNullOrBlank()) return savedUris.isEmpty()
        if (savedUris.isEmpty()) return true
        return savedUris.any { saved -> uriEquals(saved, uri) }
    }

    private fun sameUri(item: VaultItem, uri: String?): Boolean {
        if (uri.isNullOrBlank()) return false
        return item.uris.any { saved -> uriEquals(saved.uri, uri) }
    }

    private const val MASK_MIN_LENGTH = 6

    /** 基域口径相等（与匹配器一致）：`https://a.example.com` 与 `example.com` 视为同一站点。 */
    private fun uriEquals(left: String, right: String): Boolean {
        if (left.equals(right, ignoreCase = true)) return true
        val l = UriMatcher.hostOf(left) ?: return false
        val r = UriMatcher.hostOf(right) ?: return false
        return UriMatcher.baseDomainMatch(l, r)
    }
}
