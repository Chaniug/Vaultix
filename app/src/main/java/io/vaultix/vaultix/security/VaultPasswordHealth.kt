/*
 * Vaultix — app:security
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.security

import io.vaultix.common.PasswordStrength
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType

/**
 * 密码库**本地密码健康体检**（2026-12-24，用户要求「库统计接入安全中心：密码泄露、密码检测」）。
 *
 * ## 口径（对齐 Bitwarden Vault Health / KeePassXC 的「只针对登录密码」惯例）
 *
 * 只分析 `type == Login` 的条目密码；银行卡 CVV、安全笔记里的文本**不算密码健康指标**，避免误报。
 *
 * | 指标 | 判定 | 排序 |
 * |---|---|---|
 * | 弱密码 | `password` 非空且 `PasswordStrength.score <= 40`（`WEAK` 档，与表单强度条同源） | 分数从低到高（最弱在前） |
 * | 重复密码 | 非空 `password` 完全相同、出现 ≥ 2 次的组（精确相等，不 trim —— 前后空格也是密码一部分） | 组内条目数从多到少 |
 * | 未设密码 | 登录条目 `password` 为空白 | 按标题字典序 |
 * | 风险条目并集 | 上面三类去重后的条目 id 集合 | 供总览给「共需关注 N 个条目」 |
 *
 * 纯函数、纯本机：**不发任何网络请求，也不打印任何密码内容**。
 */
object VaultPasswordHealth {

    /** `PasswordStrength` 里 WEAK 档的上界（score <= 40 为弱）。 */
    const val WEAK_SCORE_MAX = 40

    data class Report(
        val totalLoginCount: Int,
        val weakItems: List<VaultItem>,
        val duplicateGroups: List<List<VaultItem>>,
        val missingPasswordItems: List<VaultItem>,
        val riskItemCount: Int,
    ) {
        /** 被重复使用的密码涉及的去重条目总数（一个密码组不重叠，直接求和）。 */
        val reusedItemCount: Int get() = duplicateGroups.sumOf { it.size }

        /** 重复密码**组数**（比如 1 个密码被 3 个站点用 → 1 组、3 个条目受影响）。 */
        val reusedPasswordCount: Int get() = duplicateGroups.size

        /** 本地三项是否全部干净（不含联网泄露检测结论）。 */
        val isLocalClean: Boolean get() = riskItemCount == 0
    }

    fun analyze(items: List<VaultItem>): Report {
        val logins = items.filter { it.type == VaultItemType.Login }
        val nonBlank = logins.filter { it.password.isNotEmpty() }
        val weak = nonBlank
            .map { it to PasswordStrength.score(it.password) }
            .filter { (_, score) -> score <= WEAK_SCORE_MAX }
            .sortedBy { (_, score) -> score }
            .map { (item, _) -> item }
        val groups = nonBlank
            .groupBy { it.password }
            .values
            .filter { it.size >= MIN_DUPLICATE_GROUP }
            .map { group -> group.sortedBy { it.title } }
            .sortedByDescending { it.size }
        val missing = logins
            .filter { it.password.isBlank() }
            .sortedBy { it.title }

        val riskIds = HashSet<String>()
        weak.forEach { riskIds.add(it.id) }
        missing.forEach { riskIds.add(it.id) }
        groups.forEach { group -> group.forEach { riskIds.add(it.id) } }

        return Report(
            totalLoginCount = logins.size,
            weakItems = weak,
            duplicateGroups = groups,
            missingPasswordItems = missing,
            riskItemCount = riskIds.size,
        )
    }

    private const val MIN_DUPLICATE_GROUP = 2
}
