package io.vaultix.vaultix.session

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** 统一门锁定稿 §6.1：活跃库只随「用户选择意图与库存在性」变，不随解锁状态弹回。 */
@OptIn(ExperimentalCoroutinesApi::class)
class ActiveVaultStoreTest {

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
    fun resolveReturnsDefaultVault() = runTest {
        val store = store(selected = null, saved = "vault-a", ids = listOf("vault-a", "vault-b"))
        assertThat(store.resolve()).isEqualTo("vault-a")
    }

    @Test
    fun lockedVaultStaysActiveAndDoesNotFallBack() = runTest {
        // 定稿核心：默认库此刻锁着也照样返回它（由 ensureVaultUnlocked 去开），绝不跳去别的已解锁库。
        val store = store(
            selected = null, saved = "vault-a", ids = listOf("vault-a", "vault-b"), unlocked = setOf("vault-b"),
        )
        assertThat(store.resolve()).isEqualTo("vault-a")
    }

    @Test
    fun sessionSelectionWinsOverSavedDefaultAndLockedState() = runTest {
        val store = store(selected = null, saved = "vault-a", ids = listOf("vault-a", "vault-b"))
        store.select("vault-b")
        assertThat(store.resolve()).isEqualTo("vault-b")
    }

    @Test
    fun coldStartPrefersDefaultOverPersistedActiveVault() = runTest {
        val store = store(
            selected = "content://kdbx", saved = "bitwarden-1", ids = listOf("content://kdbx", "bitwarden-1"),
        )
        assertThat(store.resolve()).isEqualTo("bitwarden-1")
    }

    @Test
    fun fallbackUsesStableListOrderWhenNothingSelected() = runTest {
        val store = store(selected = null, saved = null, ids = listOf("vault-b", "vault-a"))
        assertThat(store.resolve()).isEqualTo("vault-b")
    }

    @Test
    fun deletedDefaultFallsBackToExistingVault() = runTest {
        val store = store(selected = null, saved = "deleted-id", ids = listOf("vault-a"))
        assertThat(store.resolve()).isEqualTo("vault-a")
    }

    @Test
    fun resolveReturnsNullWhenNoVaultsExist() = runTest {
        val store = store(selected = null, saved = "vault-a", ids = emptyList())
        assertThat(store.resolve()).isNull()
    }

    @Test
    fun selectTakesEffectImmediatelyAndDoesNotTouchDefaultVault() = runTest {
        val preferences = mockk<VaultixPreferences>(relaxed = true)
        every { preferences.activeVaultId } returns flowOf(null)
        every { preferences.defaultVaultId } returns flowOf("vault-a")
        val repository = mockk<VaultRepository>()
        every { repository.observeVaults() } returns flowOf(listOf(vs("vault-a"), vs("vault-b")))
        val store = ActiveVaultStore(preferences, repository)

        store.activeVaultId.first { it != null }
        store.select("vault-b")

        assertThat(store.current()).isEqualTo("vault-b")
        coVerify(timeout = 2_000) { preferences.setActiveVaultId("vault-b") }
        coVerify(exactly = 0) { preferences.setDefaultVaultId(any()) }
    }

    @Test
    fun setDefaultIfAbsentDelegatesToAtomicPreferenceWrite() = runTest {
        val preferences = mockk<VaultixPreferences>(relaxed = true)
        every { preferences.activeVaultId } returns flowOf(null)
        every { preferences.defaultVaultId } returns flowOf(null)
        coEvery { preferences.trySetDefaultVaultIfAbsent("vault-new") } returns true
        val repository = mockk<VaultRepository>()
        every { repository.observeVaults() } returns flowOf(emptyList())
        val store = ActiveVaultStore(preferences, repository)

        assertThat(store.setDefaultIfAbsent("vault-new")).isTrue()
        coVerify(exactly = 1) { preferences.trySetDefaultVaultIfAbsent("vault-new") }
        coVerify(exactly = 0) { preferences.setDefaultVaultId(any()) }
    }

    private fun vs(id: String, unlocked: Boolean = false) = VaultSummary(
        id = id, kind = VaultKind.BITWARDEN, name = id, account = null, origin = id, unlocked = unlocked,
    )

    private fun store(
        selected: String?,
        saved: String?,
        ids: List<String>,
        unlocked: Set<String> = emptySet(),
    ): ActiveVaultStore {
        val preferences = mockk<VaultixPreferences>(relaxed = true)
        every { preferences.activeVaultId } returns flowOf(selected)
        every { preferences.defaultVaultId } returns flowOf(saved)
        val repository = mockk<VaultRepository>()
        every { repository.observeVaults() } returns flowOf(ids.map { vs(it, it in unlocked) })
        return ActiveVaultStore(preferences, repository)
    }
}
