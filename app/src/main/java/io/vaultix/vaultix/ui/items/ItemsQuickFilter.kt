/*
 * Vaultix — app:ui:items
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 快捷筛选（顶栏点库名展开的那一排）。
 *
 * 语义参考 Bastion（GPL-3.0，Copyright 2025 JoyinJoester）的
 * `PasswordListQuickFilterItem` / `PasswordListTopSection` 的标题点击展开快捷筛选条：
 *   - 点击大标题 → 展开/收起一排筛选 chip（收起后为列表腾出一行空间）；
 *   - 每个 chip 是一个**独立的谓词**（验证码 / 通行密钥 / SSH / 笔记 …），
 *     与「分组方式」正交：分组决定怎么排，筛选决定显示哪些。
 * 维度按 Vaultix 模型裁剪：Bitwarden canonical 的 5 种类型 + 通行密钥 / 收藏，
 * 加上 Vaultix 以 `customFields` marker 实现的 WiFi（[WifiEntry]）与条码（[BarcodeEntry]）。
 * Bastion 的附件 / 本地专属等维度在 Vaultix 没有对应数据，故不搬。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.items

import io.vaultix.model.BarcodeEntry
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.WifiEntry

/**
 * 快捷筛选维度。
 *
 * ⚠️ **单选而非多选**：多选需要「交集 / 并集」的取舍说明，而列表顶部只有一行 chip，
 * 用户看不出当前是哪种组合（Bastion 的多选 chip 也配了「已选 N 项」的说明行）。
 * 单选语义一眼可懂：标题后面挂的就是当前筛选。
 */
enum class ItemsQuickFilter(val storageKey: String) {
    /** 全部（默认；无筛选）。 */
    All("all"),

    /** 含验证码（`totp` 非空）。 */
    Totp("totp"),

    /** 含通行密钥（`fido2Credentials` 非空）。 */
    Passkey("passkey"),

    /** SSH 密钥条目。 */
    Ssh("ssh"),

    /** 安全笔记。 */
    Note("note"),

    /** WiFi 网络（Login + [WifiEntry.MARKER]）。 */
    Wifi("wifi"),

    /** 条码 / 二维码（SecureNote + [BarcodeEntry.MARKER]）。 */
    Barcode("barcode"),

    /** 收藏。 */
    Favorite("favorite"),
    ;

    companion object {
        fun from(storageKey: String?): ItemsQuickFilter =
            entries.firstOrNull { it.storageKey == storageKey } ?: All
    }
}

/**
 * 按快捷筛选过滤（纯函数，便于 JVM 单测）。
 *
 * ⚠️ 谓词口径必须与**对应页面**一致，否则会出现「筛出 3 条、点进验证码页只有 2 条」：
 * - [ItemsQuickFilter.Totp] 用 `totp` 非空白 —— 与 `TotpCodesScreen` 的口径一致；
 * - [ItemsQuickFilter.Passkey] 用 `fido2Credentials` 非空 —— 与 `PasskeysScreen` 一致；
 *   注意它**只对登录条目有意义**（通行密钥永远挂在登录条目上），但服务端数据可能不干净，
 *   因此这里不额外限定类型，只按「有没有凭证」判。
 * - [ItemsQuickFilter.Wifi] / [ItemsQuickFilter.Barcode] 用 marker 字段判定 ——
 *   与 `ItemFormDialog` / `ItemDetailScreen` 一致（见 [WifiEntry.isWifi]、[BarcodeEntry.isBarcode]）；
 *   WiFi 条目本身是 Login、条码条目本身是 SecureNote，不能按 `type` 筛。
 */
fun List<VaultItem>.applyQuickFilter(filter: ItemsQuickFilter): List<VaultItem> = when (filter) {
    ItemsQuickFilter.All -> this
    else -> filter { matchesQuickFilter(it, filter) }
}

/**
 * 单个条目是否命中快捷筛选（[applyQuickFilter] 与计数共用同一谓词，避免两处口径漂移）。
 */
private fun matchesQuickFilter(item: VaultItem, filter: ItemsQuickFilter): Boolean = when (filter) {
    ItemsQuickFilter.All -> true
    ItemsQuickFilter.Totp -> !item.totp.isNullOrBlank()
    ItemsQuickFilter.Passkey -> item.fido2Credentials.isNotEmpty()
    ItemsQuickFilter.Ssh -> item.type == VaultItemType.SshKey
    ItemsQuickFilter.Note -> item.type == VaultItemType.SecureNote
    // 2026-12-22 上游补齐：WiFi = Login + marker、条码 = SecureNote + marker（不能按 type 筛）
    ItemsQuickFilter.Wifi -> WifiEntry.isWifi(item)
    ItemsQuickFilter.Barcode -> BarcodeEntry.isBarcode(item)
    ItemsQuickFilter.Favorite -> item.favorite
}

/**
 * 各快捷筛选在**未筛选全集**中的条目数（面板 chip 后缀用，2026-12-23）。
 *
 * 用 [matchesQuickFilter] 同一谓词统计，不会出现「chip 写 3 条、点进去只有 2 条」。
 */
fun List<VaultItem>.countsByQuickFilter(): Map<ItemsQuickFilter, Int> =
    ItemsQuickFilter.entries.associateWith { mode ->
        if (mode == ItemsQuickFilter.All) size else count { matchesQuickFilter(it, mode) }
    }

/** 各组织在未筛选全集中的条目数（与 [applyOrganizationFilter] 同口径）。 */
fun List<VaultItem>.countsByOrganization(organizationIds: List<String>): Map<String, Int> =
    organizationIds.associateWith { id -> count { it.organizationId == id } }

/**
 * 按标签筛选（2026-12-23，Phase 4）：精确匹配（标签大小写敏感，与 KeePassXC 语义一致）。
 * `null` ⇒ 原样返回（不筛）；与快捷筛选 / 组织 / 搜索词按 AND 组合。
 */
fun List<VaultItem>.applyTagFilter(tag: String?): List<VaultItem> =
    if (tag == null) this else filter { item -> item.tags.any { it == tag } }

/**
 * 标签筛选项（标签 → 条目数），按「次数降序 → 名称」排序：常用标签排前面。
 * 弹层里的 `FlowRow` 与顶栏摘要共用同一份结果。
 */
fun List<VaultItem>.tagFilterOptions(): List<Pair<String, Int>> =
    flatMap { it.tags }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .map { it.key to it.value }

/**
 * 按组织筛选（2026-10-21，P1 组织视图）。
 *
 * `organizationId == null` ⇒ 原样返回（不筛）。判据用 `item.organizationId`：
 * 只有组织条目才带它，个人条目恒为 null ⇒ 选任一组织时个人条目自然被排除，
 * 这正是"组织视图"该有的语义。
 *
 * ⚠️ **不做"未共享"这个反向筛选**：Bitwarden 网页端有「我的条目」，
 * 但它在服务端是"没有 organizationId"，与"不知道归属"无法区分
 * —— 条目还没同步完时会把全部条目都算成个人条目，让用户以为数据丢了。
 */
fun List<VaultItem>.applyOrganizationFilter(organizationId: String?): List<VaultItem> =
    if (organizationId == null) this else filter { it.organizationId == organizationId }
