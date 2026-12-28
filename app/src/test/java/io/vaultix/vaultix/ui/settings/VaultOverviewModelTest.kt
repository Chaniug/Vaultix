package io.vaultix.vaultix.ui.settings

import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VaultOverviewModelTest {

    private fun v(id: String, name: String, unlocked: Boolean) = VaultSummary(
        id = id,
        kind = VaultKind.KDBX,
        name = name,
        origin = "content://$id",
        unlocked = unlocked,
    )

    @Test
    fun `正常概况统计默认库名称与已解锁数`() {
        val m = buildVaultOverview(
            vaults = listOf(v("a", "默认库", true), v("b", "工作库", false), v("c", "个人库", true)),
            defaultVaultId = "a",
        )
        assertEquals(3, m.totalCount)
        assertEquals(2, m.unlockedCount)
        assertEquals("a", m.defaultVaultId)
        assertEquals("默认库", m.defaultVaultName)
    }

    @Test
    fun `默认库不在现有列表时不虚构默认名称`() {
        val m = buildVaultOverview(vaults = listOf(v("a", "A", true)), defaultVaultId = "removed-id")
        assertNull(m.defaultVaultId)
        assertNull(m.defaultVaultName)
    }

    @Test
    fun `空库列表概况为零`() {
        val m = buildVaultOverview(emptyList(), defaultVaultId = null)
        assertEquals(0, m.totalCount)
        assertEquals(0, m.unlockedCount)
        assertNull(m.defaultVaultName)
    }
}
