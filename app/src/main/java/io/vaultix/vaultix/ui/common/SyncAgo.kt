/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 「上次同步 2 分钟前」—— 库身份带里同步状态下方的时间说明（2026-12-20）。
 *
 * ## 为什么显示相对时间而不是时间戳
 *
 * 用户看的是"这份数据新不新"（刚刚改的有没有传上去 / 云端那份多久没拉了），
 * 绝对时间还需要自己在脑子里做减法。⇒ 60 秒内「刚刚」、60 分钟内「N 分钟前」、
 * 24 小时内「N 小时前」、7 天内「N 天前」，再早直接给日期（月日）。
 *
 * ## 纯函数 + 注入 zone，可 JVM 单测
 *
 * 分档计算与资源拼装分开，`syncAgoOf` 不依赖 Android/Compose，单测直接钉住边界；
 * 中文文案在 [syncAgoLabel] 里走 `stringResource`（禁止在 Kotlin 里硬编码）。
 *
 * ## 与 `VaultSummary.lastSyncedAt` 的约定
 *
 * null = 从未同步 / 该库不适用（本地 SAF 库、Bitwarden 库）⇒ 调用方不显示这一行，
 * 不要兜成"刚刚"或当前时间。时钟回拨导致的"未来时间戳"按「刚刚」处理，不显示负数。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.vaultix.vaultix.R
import java.time.Instant
import java.time.ZoneId

/** 相对时间的分档（先算档位再拼文案：便于 JVM 单测，见 [syncAgoOf]）。 */
sealed interface SyncAgo {
    /** 60 秒内（含时钟回拨产生的"未来"时间戳）。 */
    data object JustNow : SyncAgo

    /** 1–59 分钟。 */
    data class Minutes(val count: Int) : SyncAgo

    /** 1–23 小时。 */
    data class Hours(val count: Int) : SyncAgo

    /** 1–6 天。 */
    data class Days(val count: Int) : SyncAgo

    /** 满 7 天：只给月日（`12月19日`）。 */
    data class OnDate(val month: Int, val day: Int) : SyncAgo
}

private const val MILLIS_PER_SECOND = 1_000L
private const val SECONDS_PER_MINUTE = 60
private const val MINUTES_PER_HOUR = 60
private const val HOURS_PER_DAY = 24
private const val DAYS_BEFORE_DATE = 7

/**
 * 时间戳 → 相对时间档位（纯函数）。
 *
 * @param nowMs 当前时间（毫秒）
 * @param syncedAtMs 上次同步时间；null = 不显示（返回 null）
 * @param zone 满 7 天后折算日期的时区（单测注入 UTC，UI 用系统默认）
 */
internal fun syncAgoOf(
    nowMs: Long,
    syncedAtMs: Long?,
    zone: ZoneId = ZoneId.systemDefault(),
): SyncAgo? {
    if (syncedAtMs == null) return null
    val elapsedMs = nowMs - syncedAtMs
    val oneMinuteMs = SECONDS_PER_MINUTE * MILLIS_PER_SECOND
    if (elapsedMs < oneMinuteMs) return SyncAgo.JustNow
    val minutes = elapsedMs / oneMinuteMs
    if (minutes < MINUTES_PER_HOUR) return SyncAgo.Minutes(minutes.toInt())
    val hours = minutes / MINUTES_PER_HOUR
    if (hours < HOURS_PER_DAY) return SyncAgo.Hours(hours.toInt())
    val days = hours / HOURS_PER_DAY
    if (days < DAYS_BEFORE_DATE) return SyncAgo.Days(days.toInt())
    val date = Instant.ofEpochMilli(syncedAtMs).atZone(zone).toLocalDate()
    return SyncAgo.OnDate(date.monthValue, date.dayOfMonth)
}

/** 档位 → 显示文案（走资源，禁止硬编码中文）。 */
@Composable
fun syncAgoLabel(ago: SyncAgo): String = when (ago) {
    SyncAgo.JustNow -> stringResource(R.string.sync_ago_just_now)
    is SyncAgo.Minutes -> stringResource(R.string.sync_ago_minutes, ago.count)
    is SyncAgo.Hours -> stringResource(R.string.sync_ago_hours, ago.count)
    is SyncAgo.Days -> stringResource(R.string.sync_ago_days, ago.count)
    is SyncAgo.OnDate -> stringResource(R.string.sync_ago_on_date, ago.month, ago.day)
}
