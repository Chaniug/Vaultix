/*
 * Vaultix — app:ui:shell（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.shell

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.vaultix.session.ActiveVaultStore
import io.vaultix.vaultix.util.VaultixClipboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * `switchVaultSmart`「先开后切」契约测试：开库成功才切活跃库，失败保持原活跃库不动。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainShellViewModelSwitchTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `已解锁库直接原地切不经过开库等待`() = runTest(dispatcher) {
        val store = mockStore("bw")
        val doorLocks = mockk<HouseDoorLockRepository>(relaxed = true)
        val vm = makeVm(store, doorLocks)
        val events = mutableListOf<String>()

        vm.switchVaultSmart(
            vaultId = "kdbx",
            alreadyUnlocked = true,
            onEnterMainShell = { events += "enter" },
            onNeedDoorLock = { id -> events += "needDoor:$id" },
        )
        advanceUntilIdle()

        assertThat(events).containsExactly("enter")
        io.mockk.verify(exactly = 1) { store.select("kdbx") }
        coVerify(exactly = 0) { doorLocks.ensureVaultUnlocked(any()) }
    }

    @Test
    fun `未解锁但房钥匙在手时先开库成功再切活跃库`() = runTest(dispatcher) {
        val order = mutableListOf<String>()
        val store = mockStore("bw") {
            order += "select:$it"
        }
        val doorLocks = mockk<HouseDoorLockRepository>(relaxed = true) {
            coEvery { isHouseKeyInMemory() } returns true
            coEvery { ensureVaultUnlocked("kdbx") } coAnswers {
                order += "open"
                EnsureVaultUnlockOutcome.Opened
            }
        }
        val vm = makeVm(store, doorLocks)
        val outcomes = mutableListOf<String>()

        vm.switchVaultSmart(
            vaultId = "kdbx",
            alreadyUnlocked = false,
            onEnterMainShell = { order += "enter"; outcomes += "enter" },
            onNeedDoorLock = { id -> outcomes += "door:$id" },
        )
        advanceUntilIdle()

        assertThat(order).containsExactly("open", "select:kdbx", "enter").inOrder()
        assertThat(outcomes).containsExactly("enter")
    }

    @Test
    fun `信封失效需要主密码时保持原活跃库不变并走解锁回调`() = runTest(dispatcher) {
        val store = mockStore("bw")
        val doorLocks = mockk<HouseDoorLockRepository>(relaxed = true) {
            coEvery { isHouseKeyInMemory() } returns true
            coEvery { ensureVaultUnlocked("kdbx") } returns EnsureVaultUnlockOutcome.NeedsMasterPassword
        }
        val vm = makeVm(store, doorLocks)
        val events = mutableListOf<String>()

        vm.switchVaultSmart(
            vaultId = "kdbx",
            alreadyUnlocked = false,
            onEnterMainShell = { events += "enter" },
            onNeedDoorLock = { id -> events += "needDoor:$id" },
        )
        advanceUntilIdle()

        assertThat(events).containsExactly("needDoor:kdbx")
        io.mockk.verify(exactly = 0) { store.select("kdbx") }
    }

    @Test
    fun `房钥匙不在内存时直接走门锁解锁回调且不改活跃库`() = runTest(dispatcher) {
        val store = mockStore("bw")
        val doorLocks = mockk<HouseDoorLockRepository>(relaxed = true) {
            coEvery { isHouseKeyInMemory() } returns false
        }
        val vm = makeVm(store, doorLocks)
        val events = mutableListOf<String>()

        vm.switchVaultSmart(
            vaultId = "kdbx",
            alreadyUnlocked = false,
            onEnterMainShell = { events += "enter" },
            onNeedDoorLock = { id -> events += "needDoor:$id" },
        )
        advanceUntilIdle()

        assertThat(events).containsExactly("needDoor:kdbx")
        io.mockk.verify(exactly = 0) { store.select(any()) }
        coVerify(exactly = 0) { doorLocks.ensureVaultUnlocked(any()) }
    }

    private fun mockStore(initial: String?, onSelect: (String) -> Unit = {}): ActiveVaultStore =
        mockk<ActiveVaultStore>(relaxed = true) {
            every { activeVaultId } returns MutableStateFlow(initial)
            every { select(any()) } answers {
                onSelect(firstArg())
            }
        }

    private fun makeVm(store: ActiveVaultStore, doorLocks: HouseDoorLockRepository): MainShellViewModel =
        MainShellViewModel(
            activeVaultStore = store,
            vaultRepository = mockk<VaultRepository>(relaxed = true),
            clipboard = mockk<VaultixClipboard>(relaxed = true),
            preferences = mockk<VaultixPreferences>(relaxed = true),
            doorLocks = doorLocks,
        )
}
