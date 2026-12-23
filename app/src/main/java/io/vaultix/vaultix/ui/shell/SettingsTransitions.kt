/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the
 * terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 设置二级页转场（2026-11-12 建，2026-12-23 v4 改回无位移短淡入淡出）。
 *
 * ## 一句话
 *
 * 直接复用 Tab 切换那套「近乎无感」的短淡入淡出（`tabSwitchEnter` /
 * `tabSwitchExit`：140ms、进入起步 alpha 0.95、退出目标 alpha 0.05、**零位移**）。
 *
 * ## 演进记录（★ 不要再把横向滑动加回来）
 *
 * | 版本 | 参数 | 结果 |
 * |---|---|---|
 * | v1 | 180ms 对称、位移 1/16、alpha 0.92→1 | 真机出现一帧 50~74ms（布局 39.6ms），用户报「卡顿」 |
 * | v2 | 让位 60ms / 进入 130ms、位移 1/24、alpha 0.95 | 不对称导致旧页先退场，用户报「和常见项目完全不对」 |
 * | v3 | 官方 `slideIntoContainer`，Material 3 Shared Axis X | 2026-12-23 反馈：点设置项「闪一下然后像往右边滑」 |
 * |      | （300/200ms、1/4 屏位移） | **浅色下尤其难受** |
 * | **v4（当前）** | 复用 Tab 的 `tabSwitchEnter/Exit`（140ms、高起步 alpha、无位移） | 等待真机确认 |
 *
 * v3 的问题不是时长或缓动，而是**横向位移本身**：设置页整屏都是浅色大底，
 * 两页一左一右错位时浅色内容在边缘来回切，读起来就是「闪一下 + 往右挪」。
 * 无位移淡入淡出在浅色下是白叠白、深色下靠高起步 alpha 把背景漏光压到约 1% 以下
 * （推导见 `TabTransitions.kt`），不存在位移与错位，观感最稳。
 *
 * ## 为什么复用 [tabSwitchEnter] / [tabSwitchExit]
 *
 * · 时长 140ms、进入/退出等长、起步 alpha 0.95 —— 是项目 2026-09-13 修「深色 Tab 切换
 *   闪一下」时定下的抗闪烁参数，直接复用来避免两套参数漂移；
 * · 零位移 = 没有横向错位，也没有旧页让位时的边缘空窗；
 * · 返回（pop）与前进用同一套，方向感不再刻意设计（用户早已要求“几乎没动效”）。
 * 本文件**不写任何 `fadeIn` / `fadeOut` 字面量**（交由 TabTransitions 单点维护），
 * 也不引入 `slideIntoContainer` / `slideOutOfContainer`。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.shell

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.navigation.NavBackStackEntry

/**
 * 前进（设置首页 → 二级页）：无位移短淡入。
 *
 * 注意：`tabSwitchEnter` 是普通函数，不是本 receiver 的成员 —— 这里保留扩展 receiver
 * 只是为了让 `VaultixApp` 的调用点（`{ settingsEnter() }`）保持同一套 API。
 */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.settingsEnter(): EnterTransition =
    tabSwitchEnter()

/** 前进：旧页无位移短淡出（与进入等长、高起步/高收尾 alpha，防漏背景）。 */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.settingsExit(): ExitTransition =
    tabSwitchExit()

/** 返回：与 [settingsEnter] 同一套（不做方向区分，避免再引入横向位移）。 */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.settingsPopEnter(): EnterTransition =
    tabSwitchEnter()

/** 返回：与 [settingsExit] 同一套。 */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.settingsPopExit(): ExitTransition =
    tabSwitchExit()
