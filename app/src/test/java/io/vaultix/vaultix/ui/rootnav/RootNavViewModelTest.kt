package io.vaultix.vaultix.ui.rootnav

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.datastore.OnboardingPreferences
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import io.vaultix.vaultix.security.AppViewGate
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * 根导航状态映射单测（2026-09-12 启动死锁修复的门禁）。
 *
 * 背景：全新安装（一个库都没有）时旧实现把状态判成 `VaultLocked`，`startDestination`
 * 被固化成解锁页 → 解锁页没有库可解锁 → 永久转圈。以下用例把「无库 ≠ 锁定」钉死。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RootNavViewModelTest {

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
    fun noVaultGoesToOnboardingNotUnlock() = runTest {
        val viewModel = rootNavViewModel(vaults = emptyList(), unlockedIds = emptySet())

        viewModel.rootNavState.test {
            assertThat(awaitItem()).isInstanceOf(RootNavState.Onboarding::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun lockedVaultsGoToUnlockScreen() = runTest {
        val locked = vaultSummary(id = "vault-1", unlocked = false)
        val viewModel = rootNavViewModel(vaults = listOf(locked), unlockedIds = emptySet())

        viewModel.rootNavState.test {
            assertThat(awaitItem()).isInstanceOf(RootNavState.VaultLocked::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun unlockedVaultGoesToMainGraph() = runTest {
        val unlocked = vaultSummary(id = "vault-1", unlocked = true)
        val viewModel = rootNavViewModel(vaults = listOf(unlocked), unlockedIds = setOf("vault-1"))

        viewModel.rootNavState.test {
            assertThat(awaitItem()).isInstanceOf(RootNavState.VaultUnlockedGraph::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun viewGateLocksUiEvenWhenVaultSessionIsUnlocked() = runTest {
        val unlocked = vaultSummary(id = "vault-1", unlocked = true)
        val repository = mockk<VaultRepository>()
        every { repository.observeVaults() } returns flowOf(listOf(unlocked))
        every { repository.observeUnlockedVaultIds() } returns flowOf(setOf("vault-1"))
        val preferences = mockk<VaultixPreferences>(relaxed = true)
        every { preferences.defaultVaultId } returns flowOf("vault-1")
        val onboarding = mockk<OnboardingPreferences>(relaxed = true)
        val gateFlow = MutableStateFlow(true)
        val gate = mockk<AppViewGate> { every { isViewLocked } returns gateFlow }

        val viewModel = RootNavViewModel(repository, preferences, onboarding, gate)
        viewModel.rootNavState.test {
            assertThat(awaitItem()).isEqualTo(RootNavState.VaultLocked("vault-1"))
            gateFlow.value = false
            assertThat(awaitItem()).isEqualTo(RootNavState.VaultUnlockedGraph)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun sessionTruthWinsWhenSummaryIsStale() = runTest {
        // 库摘要尚未投影出 unlocked、但会话里已有密钥：不能把用户弹回解锁页
        val stale = vaultSummary(id = "vault-1", unlocked = false)
        val viewModel = rootNavViewModel(vaults = listOf(stale), unlockedIds = setOf("vault-1"))

        viewModel.rootNavState.test {
            assertThat(awaitItem()).isInstanceOf(RootNavState.VaultUnlockedGraph::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun unlockedVaultGoesToUnlockedGraphWithoutViewLock() = runTest {
        val unlocked = vaultSummary(id = "vault-1", unlocked = true)
        val viewModel = rootNavViewModel(vaults = listOf(unlocked), unlockedIds = setOf("vault-1"))
        viewModel.rootNavState.test {
            assertThat(awaitItem()).isInstanceOf(RootNavState.VaultUnlockedGraph::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    /**
     * 全锁时优先把**用户设的默认库**交给解锁页（`.ai/decisions/库选择与快速解锁-逻辑定稿.md`
     * §1⑤ / §7 任务 5）。
     *
     * 此前 `else -> VaultLocked()` 不带 vaultId，解锁页只能自己挑「`ORDER BY createdAt`
     * 最早的库」⇒ 默认库设成 KDBX 也不生效，冷启动仍落 Bitwarden。
     */
    @Test
    fun lockedStateCarriesDefaultVaultIdWhenSet() = runTest {
        val bitwarden = vaultSummary(id = "bitwarden-1", unlocked = false)
        val kdbx = vaultSummary(id = "content://kdbx", unlocked = false)
        val viewModel = rootNavViewModel(
            // createdAt 顺序：Bitwarden 在前（老用户就是这种情形）
            vaults = listOf(bitwarden, kdbx),
            unlockedIds = emptySet(),
            defaultVaultId = "content://kdbx",
        )

        viewModel.rootNavState.test {
            assertThat(awaitItem()).isEqualTo(RootNavState.VaultLocked("content://kdbx"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun lockedStateFallsBackToFirstVaultWhenDefaultUnset() = runTest {
        // 默认库为空 ⇒ 行为与以前完全一致（列表第一个 = createdAt 最早）——老用户零变化
        val bitwarden = vaultSummary(id = "bitwarden-1", unlocked = false)
        val kdbx = vaultSummary(id = "content://kdbx", unlocked = false)
        val viewModel = rootNavViewModel(
            vaults = listOf(bitwarden, kdbx),
            unlockedIds = emptySet(),
            defaultVaultId = null,
        )

        viewModel.rootNavState.test {
            assertThat(awaitItem()).isEqualTo(RootNavState.VaultLocked("bitwarden-1"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun staleDefaultVaultIdForRemovedVaultFallsBackToFirst() = runTest {
        // 默认库已被移除：不能把用户钉在一个不存在的库上（否则解锁页解析不出目标 → 转圈）
        val bitwarden = vaultSummary(id = "bitwarden-1", unlocked = false)
        val viewModel = rootNavViewModel(
            vaults = listOf(bitwarden),
            unlockedIds = emptySet(),
            defaultVaultId = "vault-gone",
        )

        viewModel.rootNavState.test {
            assertThat(awaitItem()).isEqualTo(RootNavState.VaultLocked("bitwarden-1"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** 构造被测 ViewModel。`onboarding` 可传入以便对写入做 `coVerify`。 */
    private fun rootNavViewModel(
        vaults: List<VaultSummary>,
        unlockedIds: Set<String>,
        defaultVaultId: String? = null,
        onboardingSeen: Boolean = false,
        onboarding: OnboardingPreferences = mockk(relaxed = true),
    ): RootNavViewModel {
        val repository = mockk<VaultRepository>()
        every { repository.observeVaults() } returns flowOf(vaults)
        every { repository.observeUnlockedVaultIds() } returns flowOf(unlockedIds)
        val preferences = mockk<VaultixPreferences>(relaxed = true)
        every { preferences.defaultVaultId } returns flowOf(defaultVaultId)
        every { onboarding.onboardingSeen } returns flowOf(onboardingSeen)
        return RootNavViewModel(repository, preferences, onboarding)
    }

    // ───────────────── 首次启动引导的准入判定（2026-10-24，#184）─────────────────
    // 这四条钉的正是「无库」与「没看过」必须**同时**成立的语义。
    // 任一条件写错都不会崩，只会让引导出现在不该出现的场景里 / 永远不出现。

    @Test
    fun onboardingShowsWhenNoVaultAndNeverSeen() = runTest {
        val viewModel = rootNavViewModel(
            vaults = emptyList(),
            unlockedIds = emptySet(),
            onboardingSeen = false,
        )

        viewModel.showOnboarding.test {
            assertThat(awaitItem()).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun onboardingHiddenAfterSeenEvenWithoutVault() = runTest {
        // 老用户把库删光了：同一个 Onboarding 根状态，但不该被再引导一遍
        val viewModel = rootNavViewModel(
            vaults = emptyList(),
            unlockedIds = emptySet(),
            onboardingSeen = true,
        )

        viewModel.showOnboarding.test {
            assertThat(awaitItem()).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun onboardingHiddenForReturningUserWithVault() = runTest {
        // 从旧版本升级上来的老用户：`onboarding_seen` 键根本不存在（读作 false），
        // 但已有库 ⇒ 不能拦。
        val viewModel = rootNavViewModel(
            vaults = listOf(vaultSummary(id = "vault-1", unlocked = false)),
            unlockedIds = emptySet(),
            onboardingSeen = false,
        )

        viewModel.showOnboarding.test {
            assertThat(awaitItem()).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun finishingOnboardingMarksSeenAndOnlyOptionallyFillSetup() = runTest {
        val onboarding = mockk<OnboardingPreferences>(relaxed = true)
        every { onboarding.onboardingSeen } returns flowOf(false)
        val viewModel = rootNavViewModel(
            vaults = emptyList(),
            unlockedIds = emptySet(),
            onboarding = onboarding,
        )

        // 「跳过」/ 看完：只记"看过了"，自动填充这一步**还没问**。
        viewModel.finishOnboarding(fillSetupAsked = false)
        coVerify(exactly = 1) { onboarding.markOnboardingSeen() }
        coVerify(exactly = 0) { onboarding.markFillSetupPrompted() }

        // 第 3 页点了「去开启自动填充」：两个都记。
        viewModel.finishOnboarding(fillSetupAsked = true)
        coVerify(exactly = 2) { onboarding.markOnboardingSeen() }
        coVerify(exactly = 1) { onboarding.markFillSetupPrompted() }
    }

    private fun vaultSummary(id: String, unlocked: Boolean) = VaultSummary(
        id = id,
        kind = VaultKind.BITWARDEN,
        name = "示例库",
        account = "user@example.com",
        origin = "https://vault.example.com",
        unlocked = unlocked,
    )
}
