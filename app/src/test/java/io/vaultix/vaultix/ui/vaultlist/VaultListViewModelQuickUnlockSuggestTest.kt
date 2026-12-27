package io.vaultix.vaultix.ui.vaultlist

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.vaultix.data.repository.BitwardenSyncOrchestrator
import io.vaultix.data.repository.LegacyQuickUnlockCleanup
import io.vaultix.data.repository.LocalUnlockEnrollment
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.KdbxSyncRepository
import io.vaultix.domain.UnlockRecoveryRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * 库列表「启用快速解锁」横幅的候选判定（#222 P1 + 2026-12-25 房子化口径对齐）。
 *
 * 本类守的不变量：
 * 1. **前一个已启用 ≠ 全都已启用**：后面的新库必须仍被选中；
 * 2. **真的都启用才不提示**：不能靠"第一个"下结论；
 * 3. **「以后再说」生效**：`dismissed` 时整批不提示；
 * 4. **没有门锁时不提示**：`quickUnlockEntryAvailable()` 为假（指纹 KEK 失效且无 PIN）时
 *    不弹「启用」横幅，避免引导用户去配一个按了也开不了的门锁；
 * 5. **保持响应性**：任一库纳入范围后横幅要**自动消失**，而不是等列表再变一次。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VaultListViewModelQuickUnlockSuggestTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val vaultRepository = mockk<VaultRepository>(relaxed = true)
    private val preferences = mockk<VaultixPreferences>(relaxed = true)
    private val enrollment = mockk<LocalUnlockEnrollment>(relaxed = true)

    private fun viewModel() = VaultListViewModel(
        vaultRepository = vaultRepository,
        preferences = preferences,
        syncOrchestrator = mockk<BitwardenSyncOrchestrator>(relaxed = true),
        localUnlockEnrollment = enrollment,
        kdbxSyncRepository = mockk<KdbxSyncRepository>(relaxed = true),
        legacyQuickUnlockCleanup = mockk<LegacyQuickUnlockCleanup>(relaxed = true),
        unlockRecovery = mockk<UnlockRecoveryRepository>(relaxed = true),
    )

    private fun summary(id: String) = VaultSummary(
        id = id,
        kind = VaultKind.BITWARDEN,
        name = id,
        origin = id,
        unlocked = true,
    )

    private fun stubBase(enrolled: Set<String>, dismissed: Boolean = false) {
        every { vaultRepository.quickUnlockEntryAvailable() } returns flowOf(true)
        every { enrollment.observeEnrolledVaultIds() } returns flowOf(enrolled)
        every { preferences.isQuickUnlockPromptDismissed() } returns flowOf(dismissed)
    }

    @Test
    fun `前一个库已启用_仍能发现后面的新库`() = runTest(dispatcher) {
        val old = summary("old")
        val fresh = summary("fresh")

        every { vaultRepository.observeVaults() } returns flowOf(listOf(old, fresh))
        every { vaultRepository.observeUnlockedVaultIds() } returns flowOf(setOf("old", "fresh"))
        stubBase(enrolled = setOf("old"))

        val vm = viewModel()
        val job = launch { vm.quickUnlockSuggest.collect {} }
        advanceUntilIdle()

        assertThat(vm.quickUnlockSuggest.value?.id).isEqualTo("fresh")

        job.cancel()
    }

    @Test
    fun `全部已启用_才不显示横幅`() = runTest(dispatcher) {
        val a = summary("a")
        val b = summary("b")

        every { vaultRepository.observeVaults() } returns flowOf(listOf(a, b))
        every { vaultRepository.observeUnlockedVaultIds() } returns flowOf(setOf("a", "b"))
        stubBase(enrolled = setOf("a", "b"))

        val vm = viewModel()
        val job = launch { vm.quickUnlockSuggest.collect {} }
        advanceUntilIdle()

        assertThat(vm.quickUnlockSuggest.value).isNull()

        job.cancel()
    }

    @Test
    fun `未解锁的库不参与候选`() = runTest(dispatcher) {
        val locked = summary("locked").copy(unlocked = false)

        every { vaultRepository.observeVaults() } returns flowOf(listOf(locked))
        every { vaultRepository.observeUnlockedVaultIds() } returns flowOf(emptySet())
        stubBase(enrolled = emptySet())

        val vm = viewModel()
        val job = launch { vm.quickUnlockSuggest.collect {} }
        advanceUntilIdle()

        assertThat(vm.quickUnlockSuggest.value).isNull()

        job.cancel()
    }

    @Test
    fun `以后再说_整批不提示`() = runTest(dispatcher) {
        val fresh = summary("fresh")

        every { vaultRepository.observeVaults() } returns flowOf(listOf(fresh))
        every { vaultRepository.observeUnlockedVaultIds() } returns flowOf(setOf("fresh"))
        stubBase(enrolled = emptySet(), dismissed = true)

        val vm = viewModel()
        val job = launch { vm.quickUnlockSuggest.collect {} }
        advanceUntilIdle()

        assertThat(vm.quickUnlockSuggest.value).isNull()

        job.cancel()
    }

    @Test
    fun `没有可用门锁时不提示横幅`() = runTest(dispatcher) {
        val only = summary("only")

        every { vaultRepository.observeVaults() } returns flowOf(listOf(only))
        every { vaultRepository.observeUnlockedVaultIds() } returns flowOf(setOf("only"))
        every { vaultRepository.quickUnlockEntryAvailable() } returns flowOf(false)
        every { enrollment.observeEnrolledVaultIds() } returns flowOf(emptySet())
        every { preferences.isQuickUnlockPromptDismissed() } returns flowOf(false)

        val vm = viewModel()
        val job = launch { vm.quickUnlockSuggest.collect {} }
        advanceUntilIdle()

        assertThat(vm.quickUnlockSuggest.value).isNull()

        job.cancel()
    }

    @Test
    fun `库纳入后_提示自动消失`() = runTest(dispatcher) {
        val only = summary("only")
        val enrolled = MutableStateFlow<Set<String>>(emptySet())

        every { vaultRepository.observeVaults() } returns flowOf(listOf(only))
        every { vaultRepository.observeUnlockedVaultIds() } returns flowOf(setOf("only"))
        every { vaultRepository.quickUnlockEntryAvailable() } returns flowOf(true)
        every { enrollment.observeEnrolledVaultIds() } returns enrolled
        every { preferences.isQuickUnlockPromptDismissed() } returns flowOf(false)

        val vm = viewModel()
        val job = launch { vm.quickUnlockSuggest.collect {} }
        advanceUntilIdle()
        assertThat(vm.quickUnlockSuggest.value?.id).isEqualTo("only")

        // 房间信封自动补封成功（真源变化）⇒ 只读提示应立即消失。
        enrolled.value = setOf("only")
        advanceUntilIdle()

        assertThat(vm.quickUnlockSuggest.value).isNull()

        job.cancel()
    }
}
