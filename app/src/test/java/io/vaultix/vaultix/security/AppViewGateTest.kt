/*
 * Vaultix — app:security 单测
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.vaultix.security

import android.content.Context
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.vaultix.data.repository.HouseKeyStore
import io.vaultix.datastore.VaultTimeout
import io.vaultix.datastore.VaultTimeoutPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** `AppViewGate` 全局单态界面门禁的触发、释放与真锁优先级回归。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppViewGateTest {

    private class Fixture(testScope: TestScope) {
        val gateScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScope.testScheduler))
        val houseUnlockedFlow = MutableStateFlow(true)
        val switchFlow = MutableStateFlow(true)
        val timeoutFlow = MutableStateFlow<VaultTimeout>(VaultTimeout.Never)

        val house: HouseKeyStore = mockk(relaxed = true) {
            every { isUnlockedFlow } returns houseUnlockedFlow
            every { isUnlocked } answers { houseUnlockedFlow.value }
        }
        val timeoutPrefs: VaultTimeoutPreferences = mockk {
            every { autoViewGateOnNever } returns switchFlow
            every { globalVaultTimeout() } returns timeoutFlow
        }
        val gate: AppViewGate = AppViewGate(
            context = mockk<Context>(relaxed = true),
            houseKeyStore = house,
            timeoutPrefs = timeoutPrefs,
        ).also { it.scopeOverride = gateScope }

        fun dispose() = gateScope.cancel()
    }

    @Test
    fun `Never且开关开且有门锁_冷启动立起门禁_过验后放行`() = runTest {
        val f = Fixture(this)
        coEvery { f.house.hasAnyLock() } returns true
        f.gate.start()
        advanceUntilIdle()

        assertTrue("冷启动 Never 应立起界面门禁", f.gate.isViewLocked.value)

        f.gate.unlockView()
        assertFalse("过验后界面门禁标记立即清除", f.gate.isViewLocked.value)
        f.dispose()
    }

    @Test
    fun `开关关闭或档位切离Never_门禁立即释放`() = runTest {
        val f = Fixture(this)
        coEvery { f.house.hasAnyLock() } returns true
        f.gate.start()
        advanceUntilIdle()
        assertTrue(f.gate.isViewLocked.value)

        f.switchFlow.value = false
        advanceUntilIdle()
        assertFalse("关掉开关后门禁必须立刻释放", f.gate.isViewLocked.value)

        f.switchFlow.value = true
        advanceUntilIdle()
        // 开关重新打开不会主动把当前会话重新锁屏（只在熄屏/冷启动立门），先手动触发熄屏验证立门。
        f.gate.onScreenOff()
        advanceUntilIdle()
        assertTrue("Never 下熄屏重新立起门禁", f.gate.isViewLocked.value)

        f.timeoutFlow.value = VaultTimeout.OneMinute
        advanceUntilIdle()
        assertFalse("切离 Never 档位后门禁必须释放", f.gate.isViewLocked.value)
        f.dispose()
    }

    @Test
    fun `手动真锁导致房钥匙清零_自动清掉门禁标记不留僵尸门`() = runTest {
        val f = Fixture(this)
        coEvery { f.house.hasAnyLock() } returns true
        f.gate.start()
        advanceUntilIdle()
        assertTrue(f.gate.isViewLocked.value)

        // 模拟手动真锁：isUnlockedFlow 从 true 变 false。
        f.houseUnlockedFlow.value = false
        advanceUntilIdle()

        assertFalse("真锁后面不应再叠一层界面门禁", f.gate.isViewLocked.value)
        f.dispose()
    }

    @Test
    fun `熄屏触发仅在Never开关开且房钥匙在手时生效_非Never或已真锁不立门`() = runTest {
        val f = Fixture(this)
        coEvery { f.house.hasAnyLock() } returns true
        f.switchFlow.value = false
        f.gate.start()
        advanceUntilIdle()
        assertFalse(f.gate.isViewLocked.value)

        // 开关开着但档位非 Never ⇒ 熄屏由真锁超时机制负责，界面门禁不插手。
        f.switchFlow.value = true
        f.timeoutFlow.value = VaultTimeout.FiveMinutes
        f.gate.onScreenOff()
        advanceUntilIdle()
        assertFalse("非 Never 档熄屏不走界面门禁", f.gate.isViewLocked.value)

        // Never 但房钥匙不在内存 ⇒ 本来就已经是锁屏页，无需界面门禁标记。
        f.timeoutFlow.value = VaultTimeout.Never
        f.houseUnlockedFlow.value = false
        f.gate.onScreenOff()
        advanceUntilIdle()
        assertFalse("房钥匙不在内存时熄屏不额外立门", f.gate.isViewLocked.value)
        f.dispose()
    }
}
