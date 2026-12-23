/*
 * Vaultix — app:ui · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.domain.FolderRepository
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.session.ActiveVaultStore
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

/**
 * 「库统计」卡片的数据源（B1，2026-12-23；借鉴 KeePassXC 2.8 数据库统计、补上 Vaultix 的
 * **验证码与通行密钥计数**）。
 *
 * ## 统计什么、为什么是这几个数
 *
 * | 指标 | 来源 | 含义 |
 * |---|---|---|
 * | 条目 | `items.size` | 当前库的条目总数 |
 * | 验证码 | `items.count { !it.totp.isNullOrBlank() }` | 带 TOTP 密钥的条目数 |
 * | 通行密钥 | `items.sumOf { it.fido2Credentials.size }` | **凭证**总数（一条登录可挂多个，与 `ConversionStats.passkeyCount` 同口径） |
 * | 文件夹 | `folders.size` | 文件夹数 |
 * | 类型明细 | 按 [VaultItemType] 计数 | 登录 / 银行卡 / 身份 / 安全笔记 / SSH 密钥 |
 *
 * ## 锁态必须给 `null`，不能给 0
 *
 * `ItemRepository.observeItems` 在库锁定时**故意发空列表**（不泄密，见其 KDoc）。
 * 若拿它直接算数，锁定中的库会显示「0 条目 · 0 验证码」—— 那是**谎报**（把"不知道"
 * 说成"没有"）。⇒ 先看 `VaultSummary.unlocked`：未解锁 / 还没有活跃库一律 `null`，
 * 卡片的调用方据此**整组不画**（与「全部密码库」组在无库时不画的同一条纪律）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VaultStatsViewModel @Inject constructor(
    activeVaultStore: ActiveVaultStore,
    vaultRepository: VaultRepository,
    private val itemRepository: ItemRepository,
    private val folderRepository: FolderRepository,
) : ViewModel() {

    /** 当前库的聚合统计（见类 KDoc 的指标表）。 */
    data class VaultStats(
        val total: Int,
        val logins: Int,
        val cards: Int,
        val identities: Int,
        val notes: Int,
        val sshKeys: Int,
        val withTotp: Int,
        val passkeys: Int,
        val folders: Int,
    )

    /**
     * 活跃库的统计；**null = 还没读出来 / 未解锁 / 无活跃库**（调用方不画整组）。
     *
     * ⚠️ `combine(...).distinctUntilChanged()` 放在 `flatMapLatest` **之前**：
     *    `observeVaults()` 在同步状态变化时会重新发射整张表，若不先压成
     *    `(id, unlocked)` 二元组，每次同步刷新都会把条目流拆掉重订一遍。
     */
    val stats: StateFlow<VaultStats?> = combine(
        activeVaultStore.activeVaultId,
        vaultRepository.observeVaults(),
    ) { id, vaults ->
        id to (vaults.firstOrNull { it.id == id }?.unlocked == true)
    }
        .distinctUntilChanged()
        .flatMapLatest { (id, unlocked) ->
            if (id == null || !unlocked) {
                flowOf(null)
            } else {
                combine(
                    itemRepository.observeItems(id),
                    folderRepository.observeFolders(id),
                ) { items, folders -> buildStats(items, folders.size) }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    companion object {
        /**
         * 从条目与文件夹数聚合出统计（纯函数，单测直接调）。
         *
         * 口径与 `VaultConverterRepositoryImpl` 的 `ConversionStats` 对齐：
         * `withTotp` 数**条目**、`passkeys` 数**凭证**。
         */
        fun buildStats(items: List<VaultItem>, folderCount: Int): VaultStats = VaultStats(
            total = items.size,
            logins = items.count { it.type == VaultItemType.Login },
            cards = items.count { it.type == VaultItemType.Card },
            identities = items.count { it.type == VaultItemType.Identity },
            notes = items.count { it.type == VaultItemType.SecureNote },
            sshKeys = items.count { it.type == VaultItemType.SshKey },
            withTotp = items.count { !it.totp.isNullOrBlank() },
            passkeys = items.sumOf { it.fido2Credentials.size },
            folders = folderCount,
        )
    }
}
