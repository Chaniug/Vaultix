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

    @Test
    fun `D1 空三态与就绪态分流`() {
        // ① 完全没有库：即使外部误传 statsReady=true 也必须是 EMPTY_VAULTS（横幅只给添加引导）
        assertEquals(VaultHeroStatsState.EMPTY_VAULTS, vaultHeroStatsState(0, false, false))
        assertEquals(VaultHeroStatsState.EMPTY_VAULTS, vaultHeroStatsState(0, true, true))
        // ② 有库但当前浏览库未解锁 / 未选库：即使残留旧 stats 也不能画数字
        assertEquals(VaultHeroStatsState.LOCKED_OR_NONE, vaultHeroStatsState(2, false, true))
        assertEquals(VaultHeroStatsState.LOCKED_OR_NONE, vaultHeroStatsState(2, false, false))
        // ③ 当前浏览库已解锁但统计尚未发出（null）：走 LOADING，绝不画 0
        assertEquals(VaultHeroStatsState.LOADING, vaultHeroStatsState(1, true, false))
        // ④ 浏览库已解锁且统计已就绪：才画完整统计
        assertEquals(VaultHeroStatsState.READY, vaultHeroStatsState(1, true, true))
    }
}
