/*
 * Vaultix — app:test
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.vaultix.autofill.shortcut

import io.mockk.every
import io.mockk.mockk
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.session.ActiveVaultStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ManualFillViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `活跃库未解锁但其它库已解锁_提示锁定而非空白列表`() = runTest {
        val activeFlow = MutableStateFlow<String?>("v-kdbx")
        val unlockedFlow = MutableStateFlow<Set<String>>(setOf("v-bw"))
        val vm = viewModel(activeFlow, unlockedFlow)
        val jobs = subscribe(vm)
        advanceUntilIdle()

        assertTrue("活跃库未解锁，即使别的库开着也应引导解锁", vm.locked.value)
        assertTrue(vm.rows.value.isEmpty())
        jobs.forEach { it.cancel() }
    }

    @Test
    fun `活跃库解锁后_不再报锁定且只展示该库登录候选`() = runTest {
        val activeFlow = MutableStateFlow<String?>("v1")
        val unlockedFlow = MutableStateFlow<Set<String>>(setOf("v1"))
        val itemRepo = mockk<ItemRepository> {
            every { observeItems("v1") } returns flowOf(
                listOf(
                    VaultItem(id = "i1", title = "QQ", username = "alice", password = "pw"),
                    VaultItem(id = "i2", title = "招行", type = VaultItemType.Card),
                ),
            )
        }
        val vm = viewModel(activeFlow, unlockedFlow, itemRepo)
        val jobs = subscribe(vm)
        advanceUntilIdle()

        assertFalse(vm.locked.value)
        assertEquals(listOf("QQ"), vm.rows.value.map { it.title })
        jobs.forEach { it.cancel() }
    }

    @Test
    fun `活跃库首帧为空时_不误判为锁定也不退化成遍历其它库`() = runTest {
        val activeFlow = MutableStateFlow<String?>(null)
        val unlockedFlow = MutableStateFlow<Set<String>>(setOf("v1"))
        val vm = viewModel(activeFlow, unlockedFlow)
        val jobs = subscribe(vm)
        advanceUntilIdle()

        assertFalse(vm.locked.value)
        assertTrue(vm.rows.value.isEmpty())

        // 首帧就绪且该库已解锁 → 候选立即填充（同一 VM 订阅态下验证首帧后重发射）
        val itemRepo = mockk<ItemRepository> {
            every { observeItems("v1") } returns flowOf(
                listOf(VaultItem(id = "i1", title = "GitHub", password = "secret")),
            )
        }
        val vm2 = viewModel(activeFlow, unlockedFlow, itemRepo)
        val jobs2 = subscribe(vm2)
        activeFlow.value = "v1"
        advanceUntilIdle()
        assertFalse(vm2.locked.value)
        assertEquals(listOf("GitHub"), vm2.rows.value.map { it.title })
        (jobs + jobs2).forEach { it.cancel() }
    }

    @Test
    fun `活跃库锁着即使条目流吐出数据也不进候选列表`() = runTest {
        val activeFlow = MutableStateFlow<String?>("v-locked")
        val unlockedFlow = MutableStateFlow<Set<String>>(emptySet())
        val itemRepo = mockk<ItemRepository> {
            every { observeItems("v-locked") } returns flowOf(
                listOf(VaultItem(id = "secret", title = "秘密", password = "must-not-leak")),
            )
        }
        val vm = viewModel(activeFlow, unlockedFlow, itemRepo)
        val job = backgroundScope.launch { vm.rows.collect {} }
        advanceUntilIdle()

        assertTrue(vm.rows.value.isEmpty())
        job.cancel()
    }

    private fun kotlinx.coroutines.CoroutineScope.subscribe(vm: ManualFillViewModel) = listOf(
        launch { vm.locked.collect {} },
        launch { vm.rows.collect {} },
    )

    private fun viewModel(
        activeFlow: MutableStateFlow<String?>,
        unlockedFlow: MutableStateFlow<Set<String>>,
        itemRepo: ItemRepository = mockk { every { observeItems(any()) } returns flowOf(emptyList()) },
        vaultRepo: VaultRepository = mockk {
            every { observeUnlockedVaultIds() } returns unlockedFlow
        },
    ): ManualFillViewModel {
        val store = mockk<ActiveVaultStore> { every { activeVaultId } returns activeFlow }
        val notifier = mockk<SmartCopyNotifier>(relaxed = true)
        return ManualFillViewModel(vaultRepo, itemRepo, notifier, store)
    }
}
