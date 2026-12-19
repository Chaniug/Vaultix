/*
 * Vaultix — app:test · ui:items
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.items

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.vaultix.data.repository.BitwardenSyncOrchestrator
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.FolderRepository
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.KdbxSyncRepository
import io.vaultix.domain.OrganizationRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.domain.VaultSaveOutcome
import io.vaultix.domain.VaultSessionRepository
import io.vaultix.model.VaultFolder
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.session.ActiveVaultStore
import io.vaultix.vaultix.ui.common.VaultWriteFailure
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
 * 新建条目多库写入回归（2026-12-19）。
 *
 * 钉住：
 * 1. 只写勾选且已解锁的库；重复 id 去重（同一库只写一次，避免重复写入）；
 * 2. 每个目标库拿到自己的副本：id 清空；非表单所属库清空 folderId（避免跨库文件夹污染）；
 * 3. 部分库失败时：成功库照常落库，事件带已成功库名 + 失败明细（不静默）；saving 复位。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ItemsViewModelMultiVaultTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val vaultA = VaultSummary(
        id = "vault-a",
        kind = VaultKind.BITWARDEN,
        name = "A 库",
        origin = "https://a.example",
        unlocked = true,
    )
    private val vaultB = VaultSummary(
        id = "vault-b",
        kind = VaultKind.KDBX,
        name = "B 库",
        origin = "file://saf/b",
        unlocked = true,
    )
    private val vaultLocked = VaultSummary(
        id = "vault-c",
        kind = VaultKind.KDBX,
        name = "C 库",
        origin = "file://saf/c",
        unlocked = false,
    )

    @Test
    fun `多库新建写入去重且过滤未解锁_跨库副本清 folderId`() = runTest {
        val repository = mockk<ItemRepository>()
        stubItems(repository)
        val capturedA = slot<VaultItem>()
        val capturedB = slot<VaultItem>()
        coEvery { repository.createItem("vault-a", capture(capturedA)) } returns
            Result.success(VaultSaveOutcome.Queued)
        coEvery { repository.createItem("vault-b", capture(capturedB)) } returns
            Result.success(VaultSaveOutcome.Synced)

        val viewModel = itemsViewModel(repository)
        val item = sampleItem()

        viewModel.saveEvents.test {
            // 重复的 vault-a、未解锁 vault-c、未知 id 都不应产生额外写入
            viewModel.createItem(item, listOf("vault-a", "vault-b", "vault-a", "vault-c", "unknown"))
            assertThat(awaitItem())
                .isEqualTo(ItemsViewModel.SaveEvent.SavedToVaults(listOf("A 库", "B 库")))
            cancelAndIgnoreRemainingEvents()
        }

        coVerify(exactly = 1) { repository.createItem("vault-a", any()) }
        coVerify(exactly = 1) { repository.createItem("vault-b", any()) }
        coVerify(exactly = 0) { repository.createItem("vault-c", any()) }
        coVerify(exactly = 0) { repository.createItem("unknown", any()) }
        // 当前库（vault-a）保留 folderId；写去 B 库时清掉（文件夹 id 是库内局部标识）
        assertThat(capturedA.captured.folderId).isEqualTo("folder-a")
        assertThat(capturedB.captured.folderId).isNull()
        assertThat(capturedA.captured.id).isEmpty()
        assertThat(capturedB.captured.id).isEmpty()
        assertThat(viewModel.state.value.saving).isFalse()
    }

    @Test
    fun `一个库失败时其它库照常写入并如实汇报失败明细`() = runTest {
        val repository = mockk<ItemRepository>()
        stubItems(repository)
        coEvery { repository.createItem("vault-a", any()) } returns
            Result.success(VaultSaveOutcome.Queued)
        coEvery { repository.createItem("vault-b", any()) } throws IllegalStateException("B 库不可写")

        val viewModel = itemsViewModel(repository)

        viewModel.saveEvents.test {
            viewModel.createItem(sampleItem(), setOf("vault-a", "vault-b"))
            assertThat(awaitItem()).isEqualTo(
                ItemsViewModel.SaveEvent.PartiallySaved(
                    savedVaultNames = listOf("A 库"),
                    failed = listOf(VaultWriteFailure("B 库", "B 库不可写")),
                ),
            )
            cancelAndIgnoreRemainingEvents()
        }

        assertThat(viewModel.state.value.saving).isFalse()
    }

    @Test
    fun `所有库都失败时汇报全部失败明细`() = runTest {
        val repository = mockk<ItemRepository>()
        stubItems(repository)
        coEvery { repository.createItem("vault-a", any()) } returns
            Result.failure(IllegalStateException("A 库失败"))
        coEvery { repository.createItem("vault-b", any()) } returns
            Result.failure(IllegalStateException("B 库失败"))

        val viewModel = itemsViewModel(repository)

        viewModel.saveEvents.test {
            viewModel.createItem(sampleItem(), setOf("vault-a", "vault-b"))
            assertThat(awaitItem()).isEqualTo(
                ItemsViewModel.SaveEvent.AllFailed(
                    listOf(
                        VaultWriteFailure("A 库", "A 库失败"),
                        VaultWriteFailure("B 库", "B 库失败"),
                    ),
                ),
            )
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.state.value.saving).isFalse()
    }

    // ────────────────────────────── 夹具 ──────────────────────────────

    private fun stubItems(repository: ItemRepository) {
        coEvery { repository.observeItems(any()) } returns flowOf(emptyList())
        coEvery { repository.observeSyncStates(any()) } returns flowOf(emptyMap())
    }

    private fun itemsViewModel(repository: ItemRepository): ItemsViewModel {
        val vaultRepository = mockk<VaultRepository>(relaxed = true)
        coEvery { vaultRepository.observeVaults() } returns flowOf(listOf(vaultA, vaultB, vaultLocked))
        val sessions = mockk<VaultSessionRepository>(relaxed = true)
        val orchestrator = mockk<BitwardenSyncOrchestrator>(relaxed = true)
        every { orchestrator.statusByVault } returns MutableStateFlow(emptyMap())
        val kdbxSync = mockk<KdbxSyncRepository>(relaxed = true)
        val folderRepository = mockk<FolderRepository>(relaxed = true)
        coEvery { folderRepository.observeFolders(any()) } returns flowOf(
            listOf(VaultFolder(id = "folder-a", name = "默认")),
        )
        val organizationRepository = mockk<OrganizationRepository>(relaxed = true)
        coEvery { organizationRepository.observeOrganizations(any()) } returns flowOf(emptyList())
        val activeVaultStore = mockk<ActiveVaultStore>(relaxed = true)
        every { activeVaultStore.activeVaultId } returns MutableStateFlow<String?>("vault-a")
        every { activeVaultStore.current() } returns "vault-a"
        val preferences = mockk<VaultixPreferences>(relaxed = true)

        return ItemsViewModel(
            savedStateHandle = SavedStateHandle(mapOf(ItemsViewModel.ARG_VAULT_ID to "vault-a")),
            vaultRepository = vaultRepository,
            sessionRepository = sessions,
            itemRepository = repository,
            syncOrchestrator = orchestrator,
            kdbxSyncRepository = kdbxSync,
            folderRepository = folderRepository,
            organizationRepository = organizationRepository,
            activeVaultStore = activeVaultStore,
            preferences = preferences,
        )
    }

    private fun sampleItem() = VaultItem(
        id = "",
        title = "示例条目",
        type = VaultItemType.Login,
        username = "alice",
        password = "not-a-real-password",
        folderId = "folder-a",
    )
}
