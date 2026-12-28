/*
 * Vaultix — app:ui:settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import androidx.annotation.StringRes
import io.vaultix.datastore.VaultTimeout
import io.vaultix.vaultix.R

/**
 * 「自动锁定」独立页（C1 方案）的纯逻辑：摘要文案映射、胶囊档位顺序与自定义分钟校验。
 * 抽成无 Compose 依赖的纯函数，供 JVM 单测直接钉死三态与边界。
 */
internal object AutoLockScreenLogic {

    /** 时长胶囊（从不排在本组末位，与用户 2026-12-28 拍板的 C1 原型一致）。 */
    val TIMED_PILL_TIMEOUTS: List<VaultTimeout> = listOf(
        VaultTimeout.Immediately,
        VaultTimeout.OneMinute,
        VaultTimeout.FiveMinutes,
        VaultTimeout.FifteenMinutes,
        VaultTimeout.ThirtyMinutes,
        VaultTimeout.OneHour,
        VaultTimeout.FourHours,
        VaultTimeout.Never,
    )

    val CONDITION_PILL_TIMEOUTS: List<VaultTimeout> = listOf(
        VaultTimeout.OnSystemLock,
        VaultTimeout.OnAppRestart,
    )

    /** 自定义分钟面板里的快捷分钟（点击直接生效并收起输入面板）。 */
    val QUICK_CUSTOM_MINUTES: List<Int> = listOf(10, 15, 30, 60)

    data class SummarySpec(
        @param:StringRes val titleRes: Int,
        @param:StringRes val subtitleRes: Int,
        /** true 时标题用 `auto_lock_summary_timed_fmt` 拼接 `vaultTimeoutLabel(current)`。 */
        val formatTitleWithLabel: Boolean = false,
    )

    /**
     * 顶部摘要卡文案：「从不」副说明对 `viewGateEnabled` 严格三态（null = 偏好未读出，不猜开/关）。
     */
    fun summarySpec(current: VaultTimeout, viewGateEnabled: Boolean?): SummarySpec = when (current) {
        VaultTimeout.Never -> SummarySpec(
            titleRes = R.string.auto_lock_summary_never_title,
            subtitleRes = when (viewGateEnabled) {
                true -> R.string.auto_lock_summary_never_gate_on
                false -> R.string.auto_lock_summary_never_gate_off
                null -> R.string.auto_lock_summary_never_unknown
            },
        )
        VaultTimeout.Immediately -> SummarySpec(
            titleRes = R.string.auto_lock_summary_immediate_title,
            subtitleRes = R.string.auto_lock_summary_timed_sub,
        )
        VaultTimeout.OnSystemLock -> SummarySpec(
            titleRes = R.string.auto_lock_summary_syslock_title,
            subtitleRes = R.string.auto_lock_on_system_lock_note,
        )
        VaultTimeout.OnAppRestart -> SummarySpec(
            titleRes = R.string.auto_lock_summary_restart_title,
            subtitleRes = R.string.auto_lock_summary_condition_sub,
        )
        else -> SummarySpec(
            titleRes = R.string.auto_lock_summary_timed_fmt,
            subtitleRes = R.string.auto_lock_summary_timed_sub,
            formatTitleWithLabel = true,
        )
    }

    /** 自定义分钟输入过滤（只留数字、限长 [AutoLockPresets.CUSTOM_MINUTES_DIGITS] 位）。 */
    fun sanitizeCustomInput(raw: String): String =
        raw.filter { it.isDigit() }.take(AutoLockPresets.CUSTOM_MINUTES_DIGITS)

    /** 解析自定义分钟：合法返回 1..[AutoLockPresets.MAX_CUSTOM_MINUTES] 的整数，非法返回 null。 */
    fun parseCustomMinutes(raw: String): Int? {
        val value = raw.toIntOrNull() ?: return null
        return value.takeIf { it in 1..AutoLockPresets.MAX_CUSTOM_MINUTES }
    }
}
