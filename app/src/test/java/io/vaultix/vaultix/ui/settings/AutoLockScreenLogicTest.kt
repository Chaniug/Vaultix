/*
 * Vaultix — app:test
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.vaultix.ui.settings

import io.vaultix.datastore.VaultTimeout
import io.vaultix.vaultix.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AutoLockScreenLogicTest {

    @Test
    fun `从不档摘要按门禁开关三态严格映射_未知时不猜开关状态`() {
        val on = AutoLockScreenLogic.summarySpec(VaultTimeout.Never, viewGateEnabled = true)
        assertEquals(R.string.auto_lock_summary_never_title, on.titleRes)
        assertEquals(R.string.auto_lock_summary_never_gate_on, on.subtitleRes)
        assertFalse(on.formatTitleWithLabel)

        val off = AutoLockScreenLogic.summarySpec(VaultTimeout.Never, viewGateEnabled = false)
        assertEquals(R.string.auto_lock_summary_never_gate_off, off.subtitleRes)

        val unknown = AutoLockScreenLogic.summarySpec(VaultTimeout.Never, viewGateEnabled = null)
        assertEquals(R.string.auto_lock_summary_never_unknown, unknown.subtitleRes)
    }

    @Test
    fun `特殊档位与时间自定义档的摘要标题与参数模式正确`() {
        val immediate = AutoLockScreenLogic.summarySpec(VaultTimeout.Immediately, true)
        assertEquals(R.string.auto_lock_summary_immediate_title, immediate.titleRes)

        val sysLock = AutoLockScreenLogic.summarySpec(VaultTimeout.OnSystemLock, true)
        assertEquals(R.string.auto_lock_summary_syslock_title, sysLock.titleRes)
        assertEquals(R.string.auto_lock_on_system_lock_note, sysLock.subtitleRes)

        val restart = AutoLockScreenLogic.summarySpec(VaultTimeout.OnAppRestart, false)
        assertEquals(R.string.auto_lock_summary_restart_title, restart.titleRes)

        val five = AutoLockScreenLogic.summarySpec(VaultTimeout.FiveMinutes, true)
        assertEquals(R.string.auto_lock_summary_timed_fmt, five.titleRes)
        assertEquals(true, five.formatTitleWithLabel)

        val custom = AutoLockScreenLogic.summarySpec(VaultTimeout.Custom(12), true)
        assertEquals(true, custom.formatTitleWithLabel)
    }

    @Test
    fun `自定义分钟输入只保留数字并限长`() {
        val maxDigits = AutoLockPresets.CUSTOM_MINUTES_DIGITS
        assertEquals("123", AutoLockScreenLogic.sanitizeCustomInput("a1b2c3"))
        assertEquals("9".repeat(maxDigits), AutoLockScreenLogic.sanitizeCustomInput("9".repeat(maxDigits + 5)))
        assertEquals("", AutoLockScreenLogic.sanitizeCustomInput("分钟"))
    }

    @Test
    fun `自定义分钟合法范围为一到上限_越界与非法一律拒绝`() {
        val max = AutoLockPresets.MAX_CUSTOM_MINUTES
        assertEquals(1, AutoLockScreenLogic.parseCustomMinutes("1"))
        assertEquals(5, AutoLockScreenLogic.parseCustomMinutes("05"))
        assertEquals(max, AutoLockScreenLogic.parseCustomMinutes(max.toString()))
        assertNull(AutoLockScreenLogic.parseCustomMinutes("0"))
        assertNull(AutoLockScreenLogic.parseCustomMinutes((max + 1).toString()))
        assertNull(AutoLockScreenLogic.parseCustomMinutes(""))
        assertNull(AutoLockScreenLogic.parseCustomMinutes("abc"))
        assertNull(AutoLockScreenLogic.parseCustomMinutes("-5"))
    }

    @Test
    fun `C1胶囊分组顺序钉死_从不位于时长组末位`() {
        assertEquals(8, AutoLockScreenLogic.TIMED_PILL_TIMEOUTS.size)
        assertEquals(VaultTimeout.Immediately, AutoLockScreenLogic.TIMED_PILL_TIMEOUTS.first())
        assertEquals(VaultTimeout.Never, AutoLockScreenLogic.TIMED_PILL_TIMEOUTS.last())
        assertEquals(
            listOf(VaultTimeout.OnSystemLock, VaultTimeout.OnAppRestart),
            AutoLockScreenLogic.CONDITION_PILL_TIMEOUTS,
        )
    }
}
