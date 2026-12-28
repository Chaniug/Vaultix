package io.vaultix.vaultix.ui.common

import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.session.ActiveVaultStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test

class VaultSwitchSheetViewModelTest {

    @Test
    fun `抽屉里设默认只调 setDefault 绝不切当前活跃库`() {
        val activeStore = mockk<ActiveVaultStore>(relaxed = true) {
            every { activeVaultId } returns MutableStateFlow("current-vault")
        }
        val repo = mockk<VaultRepository> {
            every { observeVaults() } returns flowOf(
                listOf(VaultSummary(id = "v2", kind = VaultKind.KDBX, name = "B库", origin = "content://b")),
            )
        }
        val prefs = mockk<VaultixPreferences> {
            every { defaultVaultId } returns flowOf("v1")
        }
        val vm = VaultSwitchSheetViewModel(repo, activeStore, prefs)

        vm.setDefaultOnly("v2")

        verify(exactly = 1) { activeStore.setDefault("v2") }
        verify(exactly = 0) { activeStore.select(any()) }
        assertEquals("current-vault", vm.activeVaultId.value)
    }
}
