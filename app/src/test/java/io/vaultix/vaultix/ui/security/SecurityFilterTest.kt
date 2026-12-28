package io.vaultix.vaultix.ui.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityFilterTest {

    @Test
    fun `点选胶囊进入筛选再点一次回到全部`() {
        assertEquals(SecurityFilter.WEAK, nextSecurityFilter(SecurityFilter.ALL, SecurityFilter.WEAK))
        assertEquals(SecurityFilter.ALL, nextSecurityFilter(SecurityFilter.WEAK, SecurityFilter.WEAK))
        assertEquals(SecurityFilter.REUSED, nextSecurityFilter(SecurityFilter.WEAK, SecurityFilter.REUSED))
    }

    @Test
    fun `筛选某类时只展示该类 全部时全部展示`() {
        for (section in SecurityFilter.entries.filter { it != SecurityFilter.ALL }) {
            assertTrue(isSecuritySectionVisible(SecurityFilter.ALL, section))
            assertTrue(isSecuritySectionVisible(section, section))
            if (section != SecurityFilter.WEAK) {
                assertFalse(isSecuritySectionVisible(SecurityFilter.WEAK, section))
            }
        }
        assertFalse(isSecuritySectionVisible(SecurityFilter.WEAK, SecurityFilter.REUSED))
    }
}
