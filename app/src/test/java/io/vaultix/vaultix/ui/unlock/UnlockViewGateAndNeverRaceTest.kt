/*
 * Vaultix — app 单测
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.vaultix.ui.unlock

import androidx.lifecycle.SavedStateHandle
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.data.repository.NeverAutoUnlockCoordinator
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.domain.PinUnlockOutcome
import io.vaultix.domain.RoomResealRepository
import io.vaultix.domain.RoomUnlockOutcome
import io.vaultix.domain.UnlockRecoveryRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.security.AppViewGate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「从不」界面门禁与后台恢复在解锁页的协同回归（2026-12-27）：
 * - 门禁期间房钥匙在内存也**绝不**自动放行，且能正常弹指纹 / PIN 过验；
 * - 门禁过验后门禁标记被清除并放行；
 * - 非门禁的纯 Never 恢复在途时，绝不提前把房钥匙标成「不在内存」去抢弹指纹，恢复落定后自动开库。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UnlockViewGateAndNeverRaceTest {

    @Test
    fun `界面门禁激活时_房钥匙在内存也不自动开库_自动指纹门控开启且点击能发弹窗事件`() = runTest {
        val events = mutableListOf<UnlockViewModel.Event>()
        val gateFlow = MutableStateFlow(true)
        val gate = mockk<AppViewGate>(relaxed = true) { every { isViewLocked } returns gateFlow }
        val vm = buildVm(
            houseKeyInMemory = true,
            appViewGate = gate,
            onEvent = { events.add(it) },
        )
        advanceUntilIdle()
        runCurrent()

        assertTrue(vm.state.value.viewGateLocked)
        assertFalse("门禁期间即使房钥匙在内存也不发 Unlocked", events.contains(UnlockViewModel.Event.Unlocked))
        coVerify(exactly = 0) { doorLocksOf().ensureVaultUnlocked(any()) }
        assertTrue("界面门禁下即使房钥匙在手也应自动弹指纹", shouldAutoPromptFingerprint(vm.state.value))

        vm.startLocalUnlock()
        advanceUntilIdle()
        runCurrent()
        assertTrue(
            "门禁下点指纹按钮必须真正发出 PromptForUnlock，不能被 houseKeyInMemory=true 吞掉",
            events.any { it is UnlockViewModel.Event.PromptForUnlock },
        )
    }

    @Test
    fun `门禁期间PIN验证通过_清除界面门禁标记并放行进入`() = runTest {
        val events = mutableListOf<UnlockViewModel.Event>()
        val gateFlow = MutableStateFlow(true)
        val gate = mockk<AppViewGate>(relaxed = true) {
            every { isViewLocked } returns gateFlow
            every { unlockView() } answers { gateFlow.value = false }
        }
        val vm = buildVm(
            houseKeyInMemory = true,
            appViewGate = gate,
            onEvent = { events.add(it) },
        )
        advanceUntilIdle()
        runCurrent()

        // 门禁默认停在 N1 指纹门锁；模拟用户切到 PIN 面板再输入 6 位 PIN。
        vm.enterPinMode()
        listOf('4', '8', '2', '9', '1', '5').forEach(vm::onPinDigit)
        advanceUntilIdle()
        runCurrent()

        io.mockk.coVerify(atLeast = 1) { gate.unlockView() }
        assertFalse(gateFlow.value)
        assertFalse(vm.state.value.viewGateLocked)
        assertTrue("PIN 过验后必须发 Unlocked 放行", events.contains(UnlockViewModel.Event.Unlocked))
    }

    @Test
    fun `非门禁的Never恢复在途_恢复期间保持探测态不抢弹指纹_落定后自动开库`() = runTest {
        val events = mutableListOf<UnlockViewModel.Event>()
        val never = mockk<NeverAutoUnlockCoordinator> {
            every { isRestoring } returns MutableStateFlow(false)
            every { houseKeyUnlockedFlow } returns MutableStateFlow(false)
            coEvery { canRestoreFromEnvelope() } returns true
            coEvery { awaitRestoreSettled(any()) } coAnswers { delay(200L); true }
        }
        var probeCount = 0
        val vm = buildVm(
            houseKeyInMemory = false,
            neverAutoUnlock = never,
            onEvent = { events.add(it) },
            customize = { door, _ ->
                coEvery { door.isHouseKeyInMemory() } answers {
                    probeCount++
                    probeCount > 1
                }
            },
        )
        runCurrent()

        assertEquals("恢复在途时 houseKeyInMemory 必须保持探测中 null", null, vm.state.value.houseKeyInMemory)
        assertFalse("恢复在途绝不能允许自动弹指纹", shouldAutoPromptFingerprint(vm.state.value))
        assertFalse(events.any { it is UnlockViewModel.Event.PromptForUnlock })

        advanceTimeBy(250L)
        advanceUntilIdle()
        runCurrent()

        assertEquals(true, vm.state.value.houseKeyInMemory)
        assertTrue("恢复落定后自动开库并放行", events.contains(UnlockViewModel.Event.Unlocked))
        assertFalse("全程不得发出指纹弹窗事件", events.any { it is UnlockViewModel.Event.PromptForUnlock })
    }

    private var lastDoorLocks: HouseDoorLockRepository? = null
    private fun doorLocksOf(): HouseDoorLockRepository = checkNotNull(lastDoorLocks)

    private fun TestScope.buildVm(
        houseKeyInMemory: Boolean,
        appViewGate: AppViewGate? = null,
        neverAutoUnlock: NeverAutoUnlockCoordinator? = null,
        onEvent: (UnlockViewModel.Event) -> Unit,
        customize: (HouseDoorLockRepository, VaultRepository) -> Unit = { _, _ -> },
    ): UnlockViewModel {
        val repository = mockk<VaultRepository>(relaxed = true)
        every { repository.observeVaults() } returns flowOf(
            listOf(
                VaultSummary(
                    id = "v1",
                    kind = VaultKind.BITWARDEN,
                    name = "库 v1",
                    account = null,
                    origin = "https://vault.example.com",
                    unlocked = false,
                ),
            ),
        )
        every { repository.fingerprintLockAvailable() } returns flowOf(true)
        every { repository.pinLockAvailable() } returns flowOf(true)
        every { repository.quickUnlockEntryAvailable() } returns flowOf(true)
        coEvery { repository.openHouseWithPin(any()) } returns PinUnlockOutcome.Opened
        coEvery { repository.unlockVaultFromRoom(any()) } returns RoomUnlockOutcome.Opened

        val door = mockk<HouseDoorLockRepository>(relaxed = true)
        coEvery { door.hasPassLock() } returns false
        coEvery { door.isHouseKeyInMemory() } returns houseKeyInMemory
        coEvery { door.ensureVaultUnlocked(any()) } returns EnsureVaultUnlockOutcome.Opened
        coEvery { door.reconcileRooms() } returns Unit
        lastDoorLocks = door

        customize(door, repository)

        val prefs = mockk<VaultixPreferences>(relaxed = true)
        every { prefs.defaultVaultId } returns flowOf("v1")

        val ioTest = StandardTestDispatcher(testScheduler)
        val seams = UnlockViewModelSeams().apply {
            // 常驻 collect 协程挂 backgroundScope，随 runTest 结束自动取消。
            scope = this@buildVm.backgroundScope
            io = ioTest
            ioContextOverride = ioTest
            doorLocks = door
            this.neverAutoUnlock = neverAutoUnlock
            this.appViewGate = appViewGate
        }
        val ctx = mockk<android.content.Context>(relaxed = true)
        every { ctx.getString(any<Int>()) } returns "res"
        coEvery { repository.prepareFingerprintUnlock() } returns mockk(relaxed = true)

        val vm = UnlockViewModel(
            SavedStateHandle(mapOf(UnlockViewModel.ARG_VAULT_ID to "v1")),
            repository,
            mockk<UnlockRecoveryRepository>(relaxed = true),
            mockk<RoomResealRepository>(relaxed = true),
            prefs,
            ctx,
            seams,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.events.collect { event -> onEvent(event) }
        }
        runCurrent()
        vm.startObservers()
        return vm
    }
}
