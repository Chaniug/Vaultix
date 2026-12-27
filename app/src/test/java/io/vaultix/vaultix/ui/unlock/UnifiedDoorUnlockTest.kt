package io.vaultix.vaultix.ui.unlock

import androidx.lifecycle.SavedStateHandle
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.domain.PinUnlockOutcome
import io.vaultix.domain.RoomResealRepository
import io.vaultix.domain.RoomUnlockOutcome
import io.vaultix.domain.UnlockRecoveryRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 统一门锁平权与「只开目标库」专项测试（定稿 §4 / §8）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UnifiedDoorUnlockTest {

    private val vaultDaoRepo = mockk<VaultRepository>(relaxed = true)
    private val doorLocks = mockk<HouseDoorLockRepository>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `PIN解锁通过后只开目标库并触发纯对账`() = runTest {
        val vm = buildVm(
            pinOpen = { coEvery { vaultDaoRepo.openHouseWithPin(any()) } returns PinUnlockOutcome.Opened },
        )
        advanceUntilIdle()
        vm.selectDoorPane(DoorPane.PinSlots)

        for (d in charArrayOf('1', '2', '3', '4', '5', '6')) vm.onPinDigit(d)
        advanceUntilIdle()

        coVerify(exactly = 1) { vaultDaoRepo.unlockVaultFromRoom("target") }
        coVerify(exactly = 0) { vaultDaoRepo.unlockVaultFromRoom("other") }
        assertEquals(DoorPane.PinSlots, vm.state.value.doorPane)
        assertFalse(vm.state.value.pinSubmitting)
    }

    @Test
    fun `密码锁开启后输密码平权只开目标库并清缓冲`() = runTest {
        coEvery { doorLocks.openHouseWithPass("Alpha1234") } returns PinUnlockOutcome.Opened
        val vm = buildVm(pinOpen = {})
        advanceUntilIdle()
        vm.selectDoorPane(DoorPane.Passphrase)
        vm.onPassInputChange("Alpha1234")
        assertEquals(9, vm.state.value.passLength)

        vm.submitPass()
        advanceUntilIdle()

        coVerify(exactly = 1) { doorLocks.openHouseWithPass("Alpha1234") }
        coVerify(exactly = 1) { vaultDaoRepo.unlockVaultFromRoom("target") }
        coVerify(exactly = 0) { vaultDaoRepo.unlockVaultFromRoom("other") }
        assertEquals(0, vm.state.value.passLength)
        assertFalse(vm.state.value.passSubmitting)
    }

    @Test
    fun `密码错误时留在密码页给四态提示且不计PIN状态`() = runTest {
        coEvery { doorLocks.openHouseWithPass(any()) } returns PinUnlockOutcome.WrongPin(remainingAttempts = 3)
        val vm = buildVm(pinOpen = {})
        advanceUntilIdle()
        vm.selectDoorPane(DoorPane.Passphrase)
        vm.onPassInputChange("WrongPass9")
        vm.submitPass()
        advanceUntilIdle()

        assertEquals(DoorPane.Passphrase, vm.state.value.doorPane)
        assertNotNull(vm.state.value.passError)
        assertEquals(0, vm.state.value.pinLength)
        assertNullPinError(vm)
        assertFalse(vm.state.value.passSubmitting)
    }

    private fun assertNullPinError(vm: UnlockViewModel) {
        assertEquals(null, vm.state.value.pinError)
    }

    private fun kotlinx.coroutines.test.TestScope.buildVm(pinOpen: () -> Unit): UnlockViewModel {
        val target = VaultSummary(
            id = "target", kind = VaultKind.BITWARDEN, name = "目标库", account = null, origin = "s", unlocked = false,
        )
        val other = target.copy(id = "other")
        every { vaultDaoRepo.observeVaults() } returns flowOf(listOf(target, other))
        every { vaultDaoRepo.quickUnlockEntryAvailable() } returns flowOf(true)
        every { vaultDaoRepo.pinLockAvailable() } returns flowOf(true)
        every { vaultDaoRepo.fingerprintLockAvailable() } returns flowOf(true)
        coEvery { vaultDaoRepo.unlockVaultFromRoom("target") } returns RoomUnlockOutcome.Opened
        pinOpen()

        val prefs = mockk<VaultixPreferences>(relaxed = true)
        every { prefs.defaultVaultId } returns flowOf("target")
        val ctx = mockk<android.content.Context>(relaxed = true)
        every { ctx.getString(any()) } returns "res"
        every { ctx.getString(any(), *anyVararg()) } returns "res_fmt"

        val dispatcher = StandardTestDispatcher(testScheduler)
        val seams = UnlockViewModelSeams().apply {
            scope = this@buildVm
            io = dispatcher
            ioContextOverride = dispatcher
            doorLocks = this@UnifiedDoorUnlockTest.doorLocks
        }
        return UnlockViewModel(
            savedStateHandle = SavedStateHandle(mapOf(UnlockViewModel.ARG_VAULT_ID to "target")),
            vaultRepository = vaultDaoRepo,
            unlockRecovery = mockk<UnlockRecoveryRepository>(relaxed = true),
            roomReseal = mockk<RoomResealRepository>(relaxed = true),
            preferences = prefs,
            context = ctx,
            seams = seams,
        ).also {
            it.startObservers()
            advanceUntilIdle()
        }
    }
}
