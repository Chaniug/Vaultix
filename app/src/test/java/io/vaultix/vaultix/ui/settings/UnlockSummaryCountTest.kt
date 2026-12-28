package io.vaultix.vaultix.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class UnlockSummaryCountTest {
    @Test
    fun `已开启解锁方式计数在 0 到 3 之间准确`() {
        assertEquals(0, countEnabledUnlockMethods(false, false, false))
        assertEquals(1, countEnabledUnlockMethods(true, false, false))
        assertEquals(2, countEnabledUnlockMethods(true, true, false))
        assertEquals(3, countEnabledUnlockMethods(true, true, true))
    }
}
