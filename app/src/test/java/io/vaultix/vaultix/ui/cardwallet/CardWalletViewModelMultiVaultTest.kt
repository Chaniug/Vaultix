/*
 * Vaultix — app:test · ui:cardwallet
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.cardwallet

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.domain.VaultSaveOutcome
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
 * 卡包新建多库写入回归（2026-12-19，用户实机反馈「卡包界面点击新建卡包，好像都没有
 * 选择库的选项」后补上）。
 *
 * 钉住：
 * 1. 只写勾选且已解锁的库；重复 id 去重；未解锁 / 未知 id 不写；
 * 2. 每个目标库拿到自己的副本（id 清空）；
 * 3. 部分库失败时：成功库照常落库，事件带已成功库名 + 失败明细（不静默）；saving 复位。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CardWalletViewModelMultiVaultTest {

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
    fun `多库新建写入去重且过滤未解锁_每个库拿到独立副本`() = runTest {
        val repository = mockk<ItemRepository>()
        stubItems(repository)
        val capturedA = slot<VaultItem>()
        val capturedB = slot<VaultItem>()
        coEvery { repository.createItem("vault-a", capture(capturedA)) } returns
            Result.success(VaultSaveOutcome.Queued)
        coEvery { repository.createItem("vault-b", capture(capturedB)) } returns
            Result.success(VaultSaveOutcome.Synced)

        val viewModel = cardWalletViewModel(repository)

        viewModel.saveEvents.test {
            viewModel.createCard(sampleCard(), listOf("vault-a", "vault-b", "vault-a", "vault-c", "unknown"))
            assertThat(awaitItem())
                .isEqualTo(CardWalletViewModel.SaveEvent.SavedToVaults(listOf("A 库", "B 库")))
            cancelAndIgnoreRemainingEvents()
        }

        coVerify(exactly = 1) { repository.createItem("vault-a", any()) }
        coVerify(exactly = 1) { repository.createItem("vault-b", any()) }
        coVerify(exactly = 0) { repository.createItem("vault-c", any()) }
        coVerify(exactly = 0) { repository.createItem("unknown", any()) }
        assertThat(capturedA.captured.id).isEmpty()
        assertThat(capturedB.captured.id).isEmpty()
        assertThat(viewModel.saving.value).isFalse()
    }

    @Test
    fun `一个库失败时其它库照常写入并如实汇报失败明细`() = runTest {
        val repository = mockk<ItemRepository>()
        stubItems(repository)
        coEvery { repository.createItem("vault-a", any()) } returns
            Result.success(VaultSaveOutcome.Queued)
        coEvery { repository.createItem("vault-b", any()) } throws IllegalStateException("B 库不可写")

        val viewModel = cardWalletViewModel(repository)

        viewModel.saveEvents.test {
            viewModel.createCard(sampleCard(), setOf("vault-a", "vault-b"))
            assertThat(awaitItem()).isEqualTo(
                CardWalletViewModel.SaveEvent.PartiallySaved(
                    savedVaultNames = listOf("A 库"),
                    failed = listOf(VaultWriteFailure("B 库", "B 库不可写")),
                ),
            )
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(viewModel.saving.value).isFalse()
    }

    @Test
    fun `单库成功不弹提示_保持安静保存`() = runTest {
        val repository = mockk<ItemRepository>()
        stubItems(repository)
        coEvery { repository.createItem("vault-a", any()) } returns
            Result.success(VaultSaveOutcome.Synced)

        val viewModel = cardWalletViewModel(repository)

        viewModel.saveEvents.test {
            viewModel.createCard(sampleCard(), setOf("vault-a"))
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        coVerify(exactly = 1) { repository.createItem("vault-a", any()) }
        assertThat(viewModel.saving.value).isFalse()
    }

    // ────────────────────────────── 夹具 ──────────────────────────────

    private fun stubItems(repository: ItemRepository) {
        coEvery { repository.observeItems(any()) } returns flowOf(emptyList())
        coEvery { repository.observeSyncStates(any()) } returns flowOf(emptyMap())
    }

    private fun cardWalletViewModel(repository: ItemRepository): CardWalletViewModel {
        val vaultRepository = mockk<VaultRepository>(relaxed = true)
        coEvery { vaultRepository.observeVaults() } returns flowOf(listOf(vaultA, vaultB, vaultLocked))
        val activeVaultStore = mockk<ActiveVaultStore>(relaxed = true)
        every { activeVaultStore.activeVaultId } returns MutableStateFlow<String?>("vault-a")
        every { activeVaultStore.current() } returns "vault-a"
        return CardWalletViewModel(
            activeVaultStore = activeVaultStore,
            itemRepository = repository,
            vaultRepository = vaultRepository,
        )
    }

    private fun sampleCard() = VaultItem(
        id = "legacy-id",
        title = "我的银行卡",
        type = VaultItemType.Card,
    )
}
