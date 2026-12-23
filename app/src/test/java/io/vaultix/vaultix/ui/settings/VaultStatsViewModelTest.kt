/*
 * Vaultix — app:test · ui:settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.vaultix.domain.FolderRepository
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultFido2Credential
import io.vaultix.model.VaultFolder
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.session.ActiveVaultStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * 「库统计」卡片（B1，2026-12-23）的数据源测试。
 *
 * 钉死四件事：
 *
 * 1. **口径与转换统计一致**：`withTotp` 数**条目**（空串 / null 的 totp 不算）、
 *    `passkeys` 数**凭证**（一条登录挂多个就加多个，与 `ConversionStats.passkeyCount` 同口径）；
 * 2. **首帧 / 锁态必须是 null**：`ItemRepository.observeItems` 在锁态发空列表，
 *    若直接拿它算数，锁着的库会显示「0 条目」—— 那是"把不知道说成没有"；
 * 3. **解锁后给出真实计数**（类型明细 + 文件夹数）；
 * 4. **锁定后回到 null**（卡片整组消失，而不是停在旧数字上）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VaultStatsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `buildStats 按类型与凭证口径计数`() {
        val items = listOf(
            item("1", VaultItemType.Login, totp = "JBSWY3DPEHPK3PXP"),
            item("2", VaultItemType.Login, totp = "   "),
            item("3", VaultItemType.Card),
            item("4", VaultItemType.Identity),
            item("5", VaultItemType.SecureNote),
            item("6", VaultItemType.SshKey),
            item("7", VaultItemType.Login, passkeys = 2),
        )

        val stats = VaultStatsViewModel.buildStats(items, folderCount = 3)

        assertThat(stats.total).isEqualTo(7)
        assertThat(stats.logins).isEqualTo(3)
        assertThat(stats.cards).isEqualTo(1)
        assertThat(stats.identities).isEqualTo(1)
        assertThat(stats.notes).isEqualTo(1)
        assertThat(stats.sshKeys).isEqualTo(1)
        assertThat(stats.withTotp).isEqualTo(1)
        assertThat(stats.passkeys).isEqualTo(2)
        assertThat(stats.folders).isEqualTo(3)
    }

    @Test
    fun `空库统计全零`() {
        val stats = VaultStatsViewModel.buildStats(emptyList(), folderCount = 0)

        assertThat(stats).isEqualTo(VaultStatsViewModel.VaultStats(0, 0, 0, 0, 0, 0, 0, 0, 0))
    }

    @Test
    fun `未解锁的库不给统计_返回 null`() = runTest {
        val store = mockk<ActiveVaultStore>(relaxed = true)
        every { store.activeVaultId } returns MutableStateFlow(VAULT_ID)
        val vaultRepo = mockk<VaultRepository>(relaxed = true)
        // 锁态：即便条目流（故意）发空列表，也不能算成 0 条目
        every { vaultRepo.observeVaults() } returns flowOf(listOf(summary(unlocked = false)))
        val itemRepo = mockk<ItemRepository>(relaxed = true)
        every { itemRepo.observeItems(VAULT_ID) } returns flowOf(emptyList())
        val folderRepo = mockk<FolderRepository>(relaxed = true)
        every { folderRepo.observeFolders(VAULT_ID) } returns flowOf(emptyList())

        val vm = VaultStatsViewModel(store, vaultRepo, itemRepo, folderRepo)

        vm.stats.test {
            assertThat(awaitItem()).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `已解锁的库给出真实统计`() = runTest {
        val items = listOf(
            item("1", VaultItemType.Login, totp = "JBSWY3DPEHPK3PXP", passkeys = 1),
            item("2", VaultItemType.Card),
            item("3", VaultItemType.Login, passkeys = 2),
        )
        val vm = vaultStatsViewModel(unlocked = true, items = items, folders = 2)

        vm.stats.test {
            val stats = awaitItem()
            assertThat(stats).isNotNull()
            assertThat(stats!!.total).isEqualTo(3)
            assertThat(stats.logins).isEqualTo(2)
            assertThat(stats.cards).isEqualTo(1)
            assertThat(stats.withTotp).isEqualTo(1)
            assertThat(stats.passkeys).isEqualTo(3)
            assertThat(stats.folders).isEqualTo(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `库锁定后统计回到 null`() = runTest {
        val vaultsFlow = MutableStateFlow(listOf(summary(unlocked = true)))
        val store = mockk<ActiveVaultStore>(relaxed = true)
        every { store.activeVaultId } returns MutableStateFlow(VAULT_ID)
        val vaultRepo = mockk<VaultRepository>(relaxed = true)
        every { vaultRepo.observeVaults() } returns vaultsFlow
        val itemRepo = mockk<ItemRepository>(relaxed = true)
        every { itemRepo.observeItems(VAULT_ID) } returns flowOf(listOf(item("1", VaultItemType.Login)))
        val folderRepo = mockk<FolderRepository>(relaxed = true)
        every { folderRepo.observeFolders(VAULT_ID) } returns flowOf(emptyList())

        val vm = VaultStatsViewModel(store, vaultRepo, itemRepo, folderRepo)

        vm.stats.test {
            assertThat(awaitItem()?.total).isEqualTo(1)
            vaultsFlow.value = listOf(summary(unlocked = false))
            assertThat(awaitItem()).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    // ────────────────────────────── 夹具 ──────────────────────────────

    private fun vaultStatsViewModel(
        unlocked: Boolean,
        items: List<VaultItem>,
        folders: Int,
    ): VaultStatsViewModel {
        val store = mockk<ActiveVaultStore>(relaxed = true)
        every { store.activeVaultId } returns MutableStateFlow(VAULT_ID)
        val vaultRepo = mockk<VaultRepository>(relaxed = true)
        every { vaultRepo.observeVaults() } returns flowOf(listOf(summary(unlocked)))
        val itemRepo = mockk<ItemRepository>(relaxed = true)
        every { itemRepo.observeItems(VAULT_ID) } returns flowOf(items)
        val folderRepo = mockk<FolderRepository>(relaxed = true)
        every { folderRepo.observeFolders(VAULT_ID) } returns flowOf(
            (1..folders).map { VaultFolder(id = "folder-$it", name = "文件夹 $it") },
        )
        return VaultStatsViewModel(store, vaultRepo, itemRepo, folderRepo)
    }

    private fun summary(unlocked: Boolean): VaultSummary = VaultSummary(
        id = VAULT_ID,
        kind = VaultKind.BITWARDEN,
        name = "测试库",
        origin = "https://example.invalid",
        unlocked = unlocked,
    )

    private fun item(
        id: String,
        type: VaultItemType,
        totp: String? = null,
        passkeys: Int = 0,
    ): VaultItem = VaultItem(
        id = id,
        title = "条目$id",
        type = type,
        totp = totp,
        fido2Credentials = (1..passkeys).map {
            VaultFido2Credential(credentialId = "$id-cred-$it")
        },
    )

    private companion object {
        const val VAULT_ID = "vault-stats"
    }
}
