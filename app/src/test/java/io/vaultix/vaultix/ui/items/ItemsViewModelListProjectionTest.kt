/*
 * Vaultix — app:test · ui:items
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.items

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.vaultix.data.repository.BitwardenSyncOrchestrator
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.FolderRepository
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.KdbxSyncRepository
import io.vaultix.domain.OrganizationRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.session.ActiveVaultStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * R2-2：[ItemsViewModel.listProjection] 原子列表快照与过滤输入切片契约。
 *
 * 注意：被测投影内部 `flowOn(Dispatchers.Default)` 走真线程池，故流级用例用 `runBlocking` +
 * `withTimeout` 真实时钟（不用 `runTest` 虚拟时钟，否则挂起瞬间虚拟时间跳到超时点误报失败）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ItemsViewModelListProjectionTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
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

    @Test
    fun `过滤输入切片不含 syncNote 与 syncStates 等无关状态`(): Unit = runBlocking {
        val vm = makeViewModel(MutableStateFlow(listOf(item("1", "Alpha"))))
        val base = ItemsViewModel.UiState(
            items = listOf(item("1", "Alpha")),
            query = "al",
        )
        val noise = base.copy(
            syncNote = ItemsViewModel.SyncNote.Skipped,
            syncStates = mapOf("1" to false, "2" to true),
            autoOpening = true,
            saving = true,
        )
        assertThat(vm.toListFilterInput(base)).isEqualTo(vm.toListFilterInput(noise))
        // 过滤维度任一变化必须进切片（触发 distinctUntilChanged 放行）
        assertThat(vm.toListFilterInput(base)).isNotEqualTo(
            vm.toListFilterInput(base.copy(query = "beta")),
        )
        assertThat(vm.toListFilterInput(base)).isNotEqualTo(
            vm.toListFilterInput(base.copy(quickFilter = ItemsQuickFilter.Favorite)),
        )
    }

    @Test
    fun `listProjection 每次发射的快照内 query 与 items 同源一致`(): Unit = runBlocking {
        val itemsFlow = MutableStateFlow(
            listOf(
                item("1", "Alpha", favorite = true),
                item("2", "Beta", favorite = false),
                item("3", "Alpine", favorite = false),
            ),
        )
        val vm = makeViewModel(itemsFlow)

        val initial = withTimeout(5_000) { vm.listProjection.first { it.items.size == 3 } }
        assertThat(initial.query).isEmpty()

        // 搜索 Alp：结果只能是 Alpha / Alpine，且快照 query 与结果同批发出
        vm.setQuery("Alp")
        val searched = withTimeout(5_000) { vm.listProjection.first { it.query == "Alp" } }
        assertThat(searched.query).isEqualTo("Alp")
        assertThat(searched.items.map { it.title }).containsExactly("Alpha", "Alpine")

        // 叠加收藏筛选：快照内 query / quickFilter / items 三者一致
        vm.setQuickFilter(ItemsQuickFilter.Favorite)
        val fav = withTimeout(5_000) {
            vm.listProjection.first { it.query == "Alp" && it.quickFilter == ItemsQuickFilter.Favorite }
        }
        assertThat(fav.items.map { it.id }).containsExactly("1")

        // 先复位收藏筛选，再连续快速改词：查 "Bet" 的快照里绝不允许混入 Alpha
        vm.setQuickFilter(ItemsQuickFilter.All)
        vm.setQuery("Bet")
        val beta = withTimeout(5_000) { vm.listProjection.first { it.query == "Bet" } }
        assertThat(beta.items.map { it.title }).containsExactly("Beta")
    }

    @Test
    fun `已解锁库条目流首值未到达时 itemsLoaded 为 false 首值到达后同快照变 true`(): Unit = runBlocking {
        val itemsFlow = kotlinx.coroutines.flow.MutableSharedFlow<List<VaultItem>>(replay = 1)
        val vm = makeViewModel(itemsFlow)
        val notLoaded = withTimeout(5_000) { vm.listProjection.first { !it.itemsLoaded } }
        assertThat(notLoaded.items).isEmpty()

        itemsFlow.emit(listOf(item("1", "Alpha")))
        val loaded = withTimeout(5_000) { vm.listProjection.first { it.itemsLoaded } }
        assertThat(loaded.items.map { it.id }).containsExactly("1")
    }

    private fun item(id: String, title: String, favorite: Boolean = false) = VaultItem(
        id = id,
        title = title,
        type = VaultItemType.Login,
        username = "user_$id",
        password = "pw",
        favorite = favorite,
    )

    private fun makeViewModel(itemsFlow: kotlinx.coroutines.flow.Flow<List<VaultItem>>): ItemsViewModel {
        val repository = mockk<ItemRepository>()
        coEvery { repository.observeItems(any()) } returns itemsFlow
        coEvery { repository.observeSyncStates(any()) } returns flowOf(emptyMap())
        val vaultRepository = mockk<VaultRepository>(relaxed = true)
        coEvery { vaultRepository.observeVaults() } returns flowOf(listOf(vaultA))
        val orchestrator = mockk<BitwardenSyncOrchestrator>(relaxed = true)
        every { orchestrator.statusByVault } returns MutableStateFlow(emptyMap())
        val folderRepository = mockk<FolderRepository>(relaxed = true)
        coEvery { folderRepository.observeFolders(any()) } returns flowOf(emptyList())
        val organizationRepository = mockk<OrganizationRepository>(relaxed = true)
        coEvery { organizationRepository.observeOrganizations(any()) } returns flowOf(emptyList())
        val activeVaultStore = mockk<ActiveVaultStore>(relaxed = true)
        every { activeVaultStore.activeVaultId } returns MutableStateFlow("vault-a")
        every { activeVaultStore.current() } returns "vault-a"

        return ItemsViewModel(
            savedStateHandle = SavedStateHandle(mapOf(ItemsViewModel.ARG_VAULT_ID to "vault-a")),
            vaultRepository = vaultRepository,
            itemRepository = repository,
            syncOrchestrator = orchestrator,
            kdbxSyncRepository = mockk<KdbxSyncRepository>(relaxed = true),
            folderRepository = folderRepository,
            organizationRepository = organizationRepository,
            activeVaultStore = activeVaultStore,
            preferences = mockk<VaultixPreferences>(relaxed = true),
        )
    }
}
