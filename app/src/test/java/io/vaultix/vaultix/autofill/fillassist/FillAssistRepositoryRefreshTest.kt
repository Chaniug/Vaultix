/*
 * Vaultix — app:autofill · fillassist 单测
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License version 3 of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.autofill.fillassist

import android.content.Context
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * `FillAssistRepository` 的非阻塞刷新、失败退避与元数据持久化回归。
 *
 * 背景（2026-12-27 真机反馈「QQ 上偶尔第一次弹得慢、第二次快很多」）：
 * 旧实现把 `refreshIfStale()` 串行 `await` 在 `buildResponse` 之前，每 6 小时或上次失败后，
 * 填充热路径直接同步等待 GitHub manifest 下载（默认 OkHttp 10s 超时），拉失败后还不更新时间戳，
 * 导致随后每次填充都重试联网。这里钉死：失败退避且持久化、新鲜不联网、并发只跑一次。
 */
class FillAssistRepositoryRefreshTest {

    @get:Rule
    val tmp: TemporaryFolder = TemporaryFolder()

    private val cid = "cid-1"
    private val formsJson: String =
        "{\"schemaVersion\":\"1.0.0\",\"hosts\":{\"qq.com\":{\"forms\":[{\"category\":\"login\"," +
            "\"fields\":{\"username\":[\"input#user1\"],\"password\":[\"input[type='password']\"]}}]}}}"

    private fun repo(clock: () -> Long = { NOW_BASE }): FillAssistRepository {
        val context = mockk<Context>()
        every { context.filesDir } returns tmp.root
        return FillAssistRepository(context).also { it.nowMs = clock }
    }

    private fun seedCache(fetchedAt: Long) {
        val escaped = formsJson.replace("\\", "\\\\").replace("\"", "\\\"")
        File(tmp.root, "fill-assist-cache.json").writeText(
            "{\"fetchedAtMillis\":$fetchedAt,\"cid\":\"$cid\",\"forms\":\"$escaped\"}",
        )
    }

    private fun manifestJson(c: String = cid): String =
        "{\"maps\":{\"forms\":{\"v1\":{\"filename\":\"forms.v1.json\",\"cid\":\"$c\"}}}}"

    @Test
    fun `新鲜缓存时绝不发起网络请求`() = runBlocking {
        seedCache(fetchedAt = NOW_BASE)
        val calls = AtomicInteger(0)
        val r = repo(clock = { NOW_BASE + ONE_MIN_MS }).also { repo ->
            repo.httpGetOverride = { calls.incrementAndGet(); null }
        }

        assertThat(r.refreshIfStale()).isTrue()
        assertThat(calls.get()).isEqualTo(0)
        assertThat(r.currentRules().forHost("qq.com")).isNotEmpty()
    }

    @Test
    fun `过期刷新成功后时间戳持久化_新实例同样不再联网`() = runBlocking {
        seedCache(fetchedAt = NOW_BASE)
        var now = NOW_BASE + SEVEN_HOURS_MS
        val calls = AtomicInteger(0)
        val urls = mutableListOf<String>()
        val r = repo(clock = { now }).also { repo ->
            repo.httpGetOverride = { url ->
                calls.incrementAndGet()
                synchronized(urls) { urls += url }
                manifestJson()
            }
        }

        assertThat(r.refreshIfStale()).isTrue()
        assertThat(calls.get()).isEqualTo(1)
        assertThat(urls.first()).endsWith("manifest.json")

        // 模拟进程被杀后新实例：从 fill-assist-meta.properties 恢复 fetchedAt，继续走新鲜短路。
        val afterRestart = repo(clock = { now }).also { repo ->
            repo.httpGetOverride = { calls.incrementAndGet(); null }
        }
        assertThat(afterRestart.refreshIfStale()).isTrue()
        assertThat(calls.get()).isEqualTo(1)
        assertThat(afterRestart.currentRules().forHost("qq.com")).isNotEmpty()
        now += ONE_MIN_MS
    }

    @Test
    fun `刷新失败后持久化退避时间戳_退避期内不重试_退避过后才重试`() = runBlocking {
        seedCache(fetchedAt = 0L)
        var now = NOW_BASE
        val calls = AtomicInteger(0)
        val failing: (String) -> String? = {
            calls.incrementAndGet()
            null
        }

        val first = repo(clock = { now }).also { it.httpGetOverride = failing }
        assertThat(first.refreshIfStale()).isFalse()
        assertThat(calls.get()).isEqualTo(1)

        // 5 分钟后 + 跨进程重建：仍处退避期，绝不重连 GitHub。
        now += FIVE_MIN_MS
        val afterRestart = repo(clock = { now }).also { it.httpGetOverride = failing }
        assertThat(afterRestart.refreshIfStale()).isFalse()
        assertThat(calls.get()).isEqualTo(1)

        // 超过 15 分钟退避窗口后允许下一次尝试。
        now += SIXTEEN_MIN_MS
        assertThat(afterRestart.refreshIfStale()).isFalse()
        assertThat(calls.get()).isEqualTo(2)
    }

    @Test
    fun `currentRules_只读本地缓存绝不触发网络`() {
        seedCache(fetchedAt = 0L)
        val r = repo().also { repo ->
            repo.httpGetOverride = { throw AssertionError("currentRules 不得联网") }
        }
        assertThat(r.currentRules().forHost("qq.com")).isNotEmpty()
    }

    @Test
    fun `refreshIfStaleAsync_网络卡住时也立即返回不阻塞调用方`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val r = repo().also { repo ->
                repo.httpGetOverride = {
                    started.countDown()
                    release.await(LATCH_WAIT_SEC, TimeUnit.SECONDS)
                    null
                }
            }
            val t0 = System.nanoTime()
            r.refreshIfStaleAsync(scope)
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)

            assertThat(elapsedMs).isLessThan(ASYNC_RETURN_BUDGET_MS)
            assertThat(started.await(LATCH_WAIT_SEC, TimeUnit.SECONDS)).isTrue()
        } finally {
            release.countDown()
            scope.cancel()
        }
    }

    @Test
    fun `并发刷新只执行一次网络拉取`() = runBlocking {
        seedCache(fetchedAt = 0L)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger(0)
        val r = repo().also { repo ->
            repo.httpGetOverride = {
                calls.incrementAndGet()
                started.countDown()
                release.await(LATCH_WAIT_SEC, TimeUnit.SECONDS)
                manifestJson()
            }
        }

        val a = async(Dispatchers.IO) { r.refreshIfStale() }
        assertThat(started.await(LATCH_WAIT_SEC, TimeUnit.SECONDS)).isTrue()
        val b = async(Dispatchers.IO) { r.refreshIfStale() }
        release.countDown()
        a.await()
        b.await()

        assertThat(calls.get()).isEqualTo(1)
    }

    private companion object {
        const val NOW_BASE = 1_800_000_000_000L
        const val ONE_MIN_MS = 60_000L
        const val FIVE_MIN_MS = 5L * ONE_MIN_MS
        const val SIXTEEN_MIN_MS = 16L * ONE_MIN_MS
        const val SEVEN_HOURS_MS = 7L * 60L * ONE_MIN_MS
        const val ASYNC_RETURN_BUDGET_MS = 300L
        const val LATCH_WAIT_SEC = 2L
    }
}
