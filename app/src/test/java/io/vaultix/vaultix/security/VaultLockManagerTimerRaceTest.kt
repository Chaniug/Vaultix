package io.vaultix.vaultix.security

import android.content.Context
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.datastore.VaultTimeout
import io.vaultix.datastore.VaultTimeoutPreferences
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 超时定时器并发安全门禁（2026-12-27 审计 R8）：
 * 守 `timerJobMap` 线程安全、0ms 立即定时器不残留死任务、旧定时器不误删/误触发新定时器。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VaultLockManagerTimerRaceTest {

    @Test
    fun `R8_Immediately零延迟定时器触发后_不残留已完成的幽灵定时器条目`() = runTest {
        val (m, repository) = manager(VaultTimeout.Immediately)
        // Immediately 在退后台即建 0ms 定时器。
        m.onAppBackgrounded()
        settle()
        advanceUntilIdle()

        assertEquals("零延迟定时器触发后 map 必须已清干净", 0, m.timerCountForTest())
        coVerify(atLeast = 1) { repository.lockAll() }
    }

    @Test
    fun `R8_重排更晚的新定时器后_旧定时器到点绝不误触发锁定也不误删新定时器`() = runTest {
        val (m, repository) = manager(VaultTimeout.OneMinute)
        m.onAppBackgrounded()
        settle()

        // 推 30 秒（旧 timer 还差 30 秒到期）后重排（亮屏补偿或再次退后台都会重排）：
        advanceTimeBy(30_000L)
        runCurrent()
        m.checkForVaultTimeout("vault-1") // UserChanged → 重排 1 分钟
        settle()
        coVerify(exactly = 0) { repository.lockAll() }

        // 走满「从最开始算的 1 分钟」（即旧 timer 早已到点的时刻）：
        // 新 timer 还有 30 秒，此时绝不能锁，且 timer 计数仍为 1（没被旧任务误删）。
        advanceTimeBy(29_000L)
        runCurrent()
        coVerify(exactly = 0) { repository.lockAll() }
        assertEquals(1, m.timerCountForTest())

        // 再走满新 timer 剩余时间 ⇒ 应当锁定且 map 清空。
        advanceTimeBy(2_000L)
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.lockAll() }
        assertTrue(m.timerCountForTest() == 0)
    }

    private fun TestScope.manager(timeout: VaultTimeout): Pair<VaultLockManagerImpl, VaultRepository> {
        val timeoutPrefs = mockk<VaultTimeoutPreferences>(relaxed = true)
        every { timeoutPrefs.vaultTimeout(any()) } returns flowOf(timeout)
        val repository = mockk<VaultRepository>(relaxed = true)
        every { repository.observeVaults() } returns flowOf(listOf(vault()))
        every { repository.observeUnlockedVaultIds() } returns flowOf(setOf("vault-1"))

        val prefs = mockk<VaultixPreferences>(relaxed = true)
        every { prefs.devRelaxScreenLock } returns flowOf(false)

        val m = VaultLockManagerImpl(
            context = mockk<Context>(relaxed = true),
            vaultRepository = repository,
            vaultTimeoutPrefs = timeoutPrefs,
            preferences = prefs,
            clipboard = mockk(relaxed = true),
            sensitiveCache = mockk(relaxed = true),
        )
        m.testingIoDispatcher = StandardTestDispatcher(testScheduler)
        m.startObservingVaults()
        settle()
        return m to repository
    }

    private fun TestScope.settle() {
        repeat(20) { runCurrent() }
    }

    private fun vault() = VaultSummary(
        id = "vault-1",
        kind = VaultKind.BITWARDEN,
        name = "库",
        account = null,
        origin = "https://vault.example.com",
        unlocked = true,
    )
}
