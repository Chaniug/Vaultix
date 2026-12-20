/*
 * Vaultix — app:test · ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 「上次同步 2 分钟前」分档纯函数单测（2026-12-20）。
 *
 * 钉住的是边界与 null 语义：null = 不显示（本地库 / 从未同步），未来时间戳（时钟回拨）
 * 按「刚刚」，7 天以内走相对时间、满 7 天折算成注入时区的月日。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.common

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncAgoTest {

    private val now = Instant.parse("2026-12-20T08:00:00Z").toEpochMilli()

    private fun agoOf(elapsedMs: Long): SyncAgo? =
        syncAgoOf(nowMs = now, syncedAtMs = now - elapsedMs, zone = ZoneOffset.UTC)

    @Test
    fun `null 同步时间不显示`() {
        assertNull(syncAgoOf(nowMs = now, syncedAtMs = null))
    }

    @Test
    fun `一分钟内含未来时间戳都算刚刚`() {
        assertEquals(SyncAgo.JustNow, agoOf(0))
        assertEquals(SyncAgo.JustNow, agoOf(59_999))
        // 时钟回拨：syncedAt 在未来 5 秒 ⇒ 显示「刚刚」而不是负数分钟。
        assertEquals(SyncAgo.JustNow, agoOf(-5_000))
    }

    @Test
    fun `分钟小时天的分档边界`() {
        assertEquals(SyncAgo.Minutes(1), agoOf(60_000))
        assertEquals(SyncAgo.Minutes(59), agoOf(59 * 60_000L + 59_999))
        assertEquals(SyncAgo.Hours(1), agoOf(60 * 60_000L))
        assertEquals(SyncAgo.Hours(23), agoOf(23 * 3_600_000L + 59 * 60_000L))
        assertEquals(SyncAgo.Days(1), agoOf(24 * 3_600_000L))
        assertEquals(SyncAgo.Days(6), agoOf(7 * 86_400_000L - 1))
    }

    @Test
    fun `满七天折算为月日并按注入时区计算`() {
        val syncedAt = Instant.parse("2026-12-01T23:30:00Z").toEpochMilli()
        val tenDaysLater = syncedAt + 10 * 86_400_000L
        assertEquals(
            SyncAgo.OnDate(month = 12, day = 1),
            syncAgoOf(nowMs = tenDaysLater, syncedAtMs = syncedAt, zone = ZoneOffset.UTC),
        )
        // 东八区已跨到 12-02 07:30 ⇒ 月日不同：证明 zone 真被用到（不是硬编码 UTC）。
        assertEquals(
            SyncAgo.OnDate(month = 12, day = 2),
            syncAgoOf(
                nowMs = tenDaysLater,
                syncedAtMs = syncedAt,
                zone = ZoneId.of("Asia/Shanghai"),
            ),
        )
    }
}
