package io.vaultix.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeakPinCheckerTest {

    @Test
    fun `常见弱口令字典与模式全部识别为弱`() {
        listOf("123456", "000000", "111111", "654321", "234567", "654321", "789012", "121212", "123123").forEach {
            assertTrue("$it 应判为弱 PIN", WeakPinChecker.isWeak(it))
        }
        assertTrue(WeakPinChecker.isWeak("987654"))
    }

    @Test
    fun `无明显规律PIN不误报为弱`() {
        listOf("482915", "709382", "615027").forEach {
            assertFalse("$it 不应误报", WeakPinChecker.isWeak(it))
        }
    }

    @Test
    fun `密码锁强度要求至少8位且含字母与数字`() {
        assertFalse(WeakPinChecker.isStrongPassphrase("123456"))
        assertFalse(WeakPinChecker.isStrongPassphrase("abcdefgh"))
        assertFalse(WeakPinChecker.isStrongPassphrase("a1b2c3"))
        assertTrue(WeakPinChecker.isStrongPassphrase("Vaultix2026"))
        assertTrue(WeakPinChecker.isStrongPassphrase("mypass123"))
    }
}
