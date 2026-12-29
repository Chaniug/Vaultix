/*
 * Vaultix — data:repository（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.data.repository

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * [SharedItemFlowCache] 生命周期对账单测（纯协程、虚拟时钟零 sleep）：
 * 直接验证真实协程取消与 `flow { finally }` 行为，不靠任何测试专用后门方法。
 *
 * 注：对账父作用域显式用 `StandardTestDispatcher(testScheduler)` 而非 `backgroundScope` ——
 * `backgroundScope` 按 kotlinx-coroutines-test 设计不被 `advanceUntilIdle()` 驱动。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SharedItemFlowCacheTest {

    @Test
    fun `pure staleIds never removes first-snapshot or never-seen new items`() {
        assertThat(SharedItemFlowCache.staleIds(null, setOf("a"), setOf("new-one"))).isEmpty()
        assertThat(SharedItemFlowCache.staleIds(setOf("a"), setOf("a"), setOf("a", "fresh"))).isEmpty()
        assertThat(SharedItemFlowCache.staleIds(setOf("a", "gone"), setOf("a"), setOf("a", "gone")))
            .containsExactly("gone")
        assertThat(SharedItemFlowCache.staleIds(setOf("gone"), emptySet(), emptySet())).isEmpty()
    }

    @Test
    fun `same id shares flow and removing from liveIds cancels its child job and evicts cache`() = runTest {
        val live = MutableStateFlow(setOf("a", "b"))
        val cancelledCount = mutableMapOf<String, Int>()
        val cacheScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())

        try {
            val cache = SharedItemFlowCache(
                parentScope = cacheScope,
                liveIds = live,
                flowFactory = { id, entryScope ->
                    flow<String> {
                        try {
                            emit("initial-$id")
                            awaitCancellation()
                        } finally {
                            cancelledCount[id] = (cancelledCount[id] ?: 0) + 1
                        }
                    }.shareIn(entryScope, started = SharingStarted.Eagerly, replay = 1)
                },
            )

            advanceUntilIdle()
            val flowB1 = cache.observe("b")
            advanceUntilIdle()
            assertThat(cache.observe("b")).isSameInstanceAs(flowB1)
            assertThat(cancelledCount["b"]).isNull() // 存活期不取消

            // 库 b 被移除：liveIds 从 {a,b} → {a}，对账取消 b 的子 Job（触发 finally 一次）
            live.value = setOf("a")
            advanceUntilIdle()
            assertThat(cancelledCount["b"]).isEqualTo(1)
            assertThat(cancelledCount["a"]).isNull()

            // 移除后若再被查询：重新创建新实例（旧流确实已被摘除，而不是复用死流）
            val flowB2 = cache.observe("b")
            assertThat(flowB2).isNotSameInstanceAs(flowB1)
        } finally {
            cacheScope.cancel()
        }
    }

    @Test
    fun `entry created before first liveIds emission is not pruned by that first snapshot`() = runTest {
        val live = MutableStateFlow(setOf("a"))
        val cacheScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())

        try {
            val cache = SharedItemFlowCache(
                parentScope = cacheScope,
                liveIds = live,
                flowFactory = { _, _ ->
                    MutableSharedFlow<String>(replay = 1).also { it.tryEmit("seed") }
                },
            )

            // 在对账协程还没跑首份快照前，抢先建一个不在快照里的新库条目（模拟建库后早于快照到达）
            val earlyFlow = cache.observe("early-new")
            advanceUntilIdle()

            // 首份快照只含 "a"：previousIds == null ⇒ 不摘 early-new（同一个实例复用证明没被替换）
            assertThat(cache.observe("early-new")).isSameInstanceAs(earlyFlow)
        } finally {
            cacheScope.cancel()
        }
    }
}
