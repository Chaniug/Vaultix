package io.vaultix.vaultix.ui.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** [placeholderToggleTarget] 的奇偶反转意图纯函数测试（2026-12-30 方案 B）。 */
class SwitchPlaceholderIntentTest {

    @Test
    fun `偏好未读出时无论点多少次都不写库`() {
        for (clicks in 0..6) {
            assertThat(placeholderToggleTarget(clicks, value = null)).isNull()
        }
    }

    @Test
    fun `真实值为开且点了一次时回调关闭而不是固定打开`() {
        assertThat(placeholderToggleTarget(1, value = true)).isFalse()
    }

    @Test
    fun `真实值为关且点了一次时回调打开`() {
        assertThat(placeholderToggleTarget(1, value = false)).isTrue()
    }

    @Test
    fun `连点两次意图相互抵消不写库`() {
        assertThat(placeholderToggleTarget(2, value = true)).isNull()
        assertThat(placeholderToggleTarget(2, value = false)).isNull()
        assertThat(placeholderToggleTarget(4, value = true)).isNull()
    }

    @Test
    fun `点三次仍按奇数次执行一次反转`() {
        assertThat(placeholderToggleTarget(3, value = true)).isFalse()
        assertThat(placeholderToggleTarget(3, value = false)).isTrue()
    }

    @Test
    fun `零点击时不写库`() {
        assertThat(placeholderToggleTarget(0, value = true)).isNull()
        assertThat(placeholderToggleTarget(0, value = false)).isNull()
    }
}
