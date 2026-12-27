package io.vaultix.vaultix.ui.unlock

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.domain.RoomResealRepository
import io.vaultix.domain.UnlockRecoveryRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 解锁页房钥匙复用与防抢弹门禁（2026-12-27 用户真机竞态反馈 R3 + 截图漂弹窗 R10）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UnlockExistingHouseKeyRaceTest {

    private lateinit var doorLocksMock: HouseDoorLockRepository

    @Test
    fun `shouldAutoPromptFingerprint_三态门控真值表`() {
        val base = UnlockViewModel.UiState(
            fingerprintLockEnabled = true,
            doorPane = DoorPane.DefaultSplit,
            houseKeyInMemory = null,
        )
        assertFalse("房钥匙探测中(null)绝不能抢弹", shouldAutoPromptFingerprint(base))
        assertFalse("房钥匙已在内存(true)绝不自动弹", shouldAutoPromptFingerprint(base.copy(houseKeyInMemory = true)))
        assertTrue("房钥匙不在内存(false)且默认N1屏允许自动弹", shouldAutoPromptFingerprint(base.copy(houseKeyInMemory = false)))
        assertFalse(
            "非 N1 面板不自动弹",
            shouldAutoPromptFingerprint(base.copy(houseKeyInMemory = false, doorPane = DoorPane.PinSlots)),
        )
        assertFalse(
            "未启用指纹锁不自动弹",
            shouldAutoPromptFingerprint(base.copy(houseKeyInMemory = false, fingerprintLockEnabled = false)),
        )
    }

    @Test
    fun `R3_房钥匙已在内存_进入锁定目标库直接秒开_全程不发指纹弹窗事件`() = runTest {
        val events = mutableListOf<UnlockViewModel.Event>()
        val vm = buildVm(
            defaultVaultId = "v2",
            vaults = listOf(summary("v1", unlocked = true), summary("v2", unlocked = false)),
            houseKeyInMemory = true,
            roomOutcome = EnsureVaultUnlockOutcome.Opened,
            onEvent = { events.add(it) },
        )

        advanceUntilIdle()
        runCurrent()
        coVerify(atLeast = 1) { doorLocksMock.ensureVaultUnlocked("v2") }

        assertTrue(
            "应发 Unlocked：实际 events=$events pane=${vm.state.value.doorPane} hkInMem=${vm.state.value.houseKeyInMemory}",
            events.contains(UnlockViewModel.Event.Unlocked),
        )
        assertFalse(events.any { it is UnlockViewModel.Event.PromptForUnlock })
        assertEquals(true, vm.state.value.houseKeyInMemory)
        assertFalse(shouldAutoPromptFingerprint(vm.state.value))

        events.clear()
        vm.startLocalUnlock()
        advanceUntilIdle()
        runCurrent()
        assertFalse("手动点指纹按钮在房钥匙在手时也不弹", events.any { it is UnlockViewModel.Event.PromptForUnlock })
    }

    @Test
    fun `R3_房钥匙在手但目标库缺信封_直接落库主密码面板且不弹指纹`() = runTest {
        val events = mutableListOf<UnlockViewModel.Event>()
        val vm = buildVm(
            defaultVaultId = "kdbx1",
            vaults = listOf(summary("kdbx1", unlocked = false)),
            houseKeyInMemory = true,
            roomOutcome = EnsureVaultUnlockOutcome.NeedsMasterPassword,
            onEvent = { events.add(it) },
        )

        advanceUntilIdle()
        runCurrent()

        assertEquals(DoorPane.MasterPassword, vm.state.value.doorPane)
        assertFalse(events.any { it is UnlockViewModel.Event.PromptForUnlock })
        assertFalse(vm.state.value.submitting)
    }

    @Test
    fun `冷启动对照_房钥匙不在内存时_自动弹指纹门控保持可用`() = runTest {
        val vm = buildVm(
            defaultVaultId = "v1",
            vaults = listOf(summary("v1", unlocked = false)),
            houseKeyInMemory = false,
            roomOutcome = EnsureVaultUnlockOutcome.NeedsDoorLock,
            onEvent = {},
        )

        advanceUntilIdle()
        runCurrent()

        assertEquals(false, vm.state.value.houseKeyInMemory)
        assertTrue("真冷启动房钥匙不在内存，自动指纹门控不能被误杀", shouldAutoPromptFingerprint(vm.state.value))
    }

    private fun summary(id: String, unlocked: Boolean) = VaultSummary(
        id = id,
        kind = VaultKind.BITWARDEN,
        name = "库 $id",
        account = null,
        origin = "https://vault.example.com",
        unlocked = unlocked,
    )

    private fun TestScope.buildVm(
        defaultVaultId: String,
        vaults: List<VaultSummary>,
        houseKeyInMemory: Boolean,
        roomOutcome: EnsureVaultUnlockOutcome,
        onEvent: (UnlockViewModel.Event) -> Unit,
    ): UnlockViewModel {
        val repository = mockk<VaultRepository>(relaxed = true)
        every { repository.observeVaults() } returns flowOf(vaults)
        every { repository.fingerprintLockAvailable() } returns flowOf(true)
        every { repository.pinLockAvailable() } returns flowOf(false)
        every { repository.quickUnlockEntryAvailable() } returns flowOf(true)

        val doorLocks = mockk<HouseDoorLockRepository>(relaxed = true)
        coEvery { doorLocks.hasPassLock() } returns false
        coEvery { doorLocks.isHouseKeyInMemory() } returns houseKeyInMemory
        coEvery { doorLocks.ensureVaultUnlocked(any()) } returns roomOutcome
        coEvery { doorLocks.reconcileRooms() } returns Unit
        doorLocksMock = doorLocks

        val prefs = mockk<VaultixPreferences>(relaxed = true)
        every { prefs.defaultVaultId } returns flowOf(defaultVaultId)

        val seams = UnlockViewModelSeams().apply {
            scope = this@buildVm
            io = StandardTestDispatcher(testScheduler)
            ioContextOverride = StandardTestDispatcher(testScheduler)
            this.doorLocks = doorLocks
        }
        val ctx = mockk<android.content.Context>(relaxed = true)
        every { ctx.getString(any<Int>()) } returns "res"

        val vm = UnlockViewModel(
            SavedStateHandle(),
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

    @Test
    fun `生产默认seams构造期自动启动观察_路由带vaultId不抛NPE`() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        var vm: UnlockViewModel? = null
        try {
            val repository = mockk<VaultRepository>(relaxed = true)
            every { repository.observeVaults() } returns flowOf(listOf(summary("v1", unlocked = false)))
            every { repository.fingerprintLockAvailable() } returns flowOf(true)
            every { repository.pinLockAvailable() } returns flowOf(false)
            every { repository.quickUnlockEntryAvailable() } returns flowOf(true)
            val doorLocks = mockk<HouseDoorLockRepository>(relaxed = true)
            coEvery { doorLocks.isHouseKeyInMemory() } returns true
            coEvery { doorLocks.ensureVaultUnlocked(any()) } returns EnsureVaultUnlockOutcome.Opened
            coEvery { doorLocks.reconcileRooms() } returns Unit
            val prefs = mockk<VaultixPreferences>(relaxed = true)
            every { prefs.defaultVaultId } returns flowOf("v1")
            // scope 留 null（与生产一致，触发 init 内同步 startObservers()）；
            // io 指定测试调度器避免真线程异步 resume 回 Main。
            val ioTest = StandardTestDispatcher(testScheduler)
            val seams = UnlockViewModelSeams().apply {
                this.doorLocks = doorLocks
                this.io = ioTest
                this.ioContextOverride = ioTest
            }
            val ctx = mockk<android.content.Context>(relaxed = true)
            every { ctx.getString(any<Int>()) } returns "res"

            val created = UnlockViewModel(
                SavedStateHandle(mapOf(UnlockViewModel.ARG_VAULT_ID to "v1")),
                repository,
                mockk<UnlockRecoveryRepository>(relaxed = true),
                mockk<RoomResealRepository>(relaxed = true),
                prefs,
                ctx,
                seams,
            )
            vm = created
            assertEquals("v1", created.vaultId)
            advanceUntilIdle()
            assertEquals(true, created.state.value.houseKeyInMemory)
        } finally {
            vm?.viewModelScope?.cancel()
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }
}
