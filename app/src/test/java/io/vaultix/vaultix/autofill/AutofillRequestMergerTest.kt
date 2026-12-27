/*
 * Vaultix — app:test
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.vaultix.autofill

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AutofillRequestMergerTest {

    @Test
    fun `八笔并发同key请求_底层计算只跑一次且全部拿到结果`() = runTest {
        val count = AtomicInteger(0)
        val merger = AutofillRequestMerger<String>(resultTtlMs = 400L)
        val computeScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.test.StandardTestDispatcher(testScheduler),
        )
        val results = java.util.Collections.synchronizedList(mutableListOf<String>())

        try {
            repeat(8) {
                launch {
                    results += merger.result(computeScope, "qq-login") {
                        count.incrementAndGet()
                        delay(100)
                        "filled"
                    }
                }
            }
            advanceUntilIdle()

            assertEquals(1, count.get())
            assertEquals(8, results.size)
            assertEquals(setOf("filled"), results.toSet())
        } finally {
            computeScope.cancel()
        }
    }

    @Test
    fun `前七笔交付协程被取消_共享计算不被打断最后一笔仍拿到结果`() = runTest {
        val count = AtomicInteger(0)
        val merger = AutofillRequestMerger<String>(resultTtlMs = 400L)
        val computeScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.test.StandardTestDispatcher(testScheduler),
        )
        var lastResult: String? = null

        try {
            val jobs = (1..8).map { index ->
                launch {
                    val r = merger.result(computeScope, "qq-login") {
                        count.incrementAndGet()
                        delay(200)
                        "computed"
                    }
                    if (index == 8) lastResult = r
                }
            }
            // 只推进 1ms：8 笔交付都已挂上同一个在途 Deferred，但 compute 的 delay(200) 尚未完成。
            testScheduler.advanceTimeBy(1)
            testScheduler.runCurrent()
            assertEquals("应共享同一笔在途计算", 1, count.get())

            // 模拟系统对前 7 笔撤销 cancellationSignal（只取消各自交付协程），最后让第 8 笔拿结果。
            jobs.dropLast(1).forEach { it.cancel() }
            advanceUntilIdle()

            assertEquals("取消前 7 笔交付不得打断或重算共享计算", 1, count.get())
            assertEquals("computed", lastResult)
        } finally {
            computeScope.cancel()
        }
    }

    @Test
    fun `短TTL内同key复用结果_超过TTL重新计算_不同key互不串用`() = runTest {
        var now = 10_000L
        val count = AtomicInteger(0)
        val merger = AutofillRequestMerger<String>(resultTtlMs = 400L, nowMs = { now })

        val first = merger.result(backgroundScope, "a") { "r${count.incrementAndGet()}" }
        val second = merger.result(backgroundScope, "a") { "r${count.incrementAndGet()}" }
        assertEquals("r1", first)
        assertEquals("r1", second)
        assertEquals(1, count.get())

        assertEquals("r2", merger.result(backgroundScope, "b") { "r${count.incrementAndGet()}" })
        now += 500L
        assertEquals("r3", merger.result(backgroundScope, "a") { "r${count.incrementAndGet()}" })
    }
}
