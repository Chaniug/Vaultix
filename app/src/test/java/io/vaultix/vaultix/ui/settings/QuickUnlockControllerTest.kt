/*
 * Vaultix — app:ui · settings (test)
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import io.vaultix.domain.PIN_MIN_LENGTH
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「快速解锁」**开关语义**的单测（批次 3 改写，2026-09-29）。
 *
 * ## 这批用例钉死的是**房子化后的开关语义**，不是旧的三态推导
 *
 * 旧模型下开关由「范围内 N 个库配好了几个」推导 ⇒ `On` / `Partial(n)` / `Off` 三态，
 * 用户**主动关掉**某能力后会被显示成"还差 n 个没配完"，从而以为自己没操作成功 ——
 * 那正是 issue #93「谎报状态的开关」的成因。
 *
 * 房子化后开关只对应**一把全局门锁**：开门锁 = 一次 wrap，要么成功要么不变
 * ⇒ **「部分完成」在结构上不存在**，`Partial` 随之删除（定稿 §5.1）。
 *
 * ⇒ 本文件现在钉三件事：
 * 1. **开关 = 门锁的存在性**（[lockState]，二值，与"库配好了几个"无关）；
 * 2. **范围语义**（[assemble]）：默认全勾、房间信封存在性单维度、每库 `ready` 是复合判定；
 * 3. **新 PIN 的本地判定**（[newPinInvalid]，2026-10-14 从类里移到文件级后才可测）：
 *    位数优先于一致性，登记与修改共用同一条阈值。
 *
 * ## 为什么测这两个**纯函数**而不是整个控制器
 *
 * 控制器内部硬编码 `Dispatchers.IO`（`withContext`），纯 JVM 下 `runTest`
 * **无法确定性推进**那次线程跳转 ⇒ 强写会得到间歇性红的测试（批次 2 遗留 #1）。
 * 把判定逻辑放到文件级纯函数上，就既能被测试直接钉住，又不必 mock
 * Repository / Preferences / Cleanup 一整套依赖。
 *
 * ⚠️ 这是**有代价的取舍**：本文件证明的是"判定逻辑正确"，
 * **不是**"整条编排流程正确"。后者仍要靠批次 5 的真机验收。
 */
class QuickUnlockControllerTest {

    private fun summary(id: String, kind: VaultKind = VaultKind.BITWARDEN) =
        VaultSummary(id = id, kind = kind, name = id, origin = "")

    private fun state(
        vaultIds: List<String> = listOf("a"),
        enrolledIds: Set<String> = emptySet(),
        biometricLock: Boolean = false,
        pinLock: Boolean = false,
    ) = assemble(
        vaults = vaultIds.map(::summary),
        enrolledIds = enrolledIds,
        biometricLock = biometricLock,
        pinLock = pinLock,
    )

    // ---- 开关 = 门锁的存在性（二值）----

    @Test
    fun `门锁装着就是 On`() {
        assertEquals(QuickUnlockController.CapabilityState.On, lockState(lockExists = true))
    }

    @Test
    fun `门锁没装就是 Off`() {
        assertEquals(QuickUnlockController.CapabilityState.Off, lockState(lockExists = false))
    }

    @Test
    fun `开关与库配好了几个无关`() {
        // 门锁装着、但没有任何一个库建了房间信封 —— 旧模型会把它推导成 Off（或 Partial），
        // 新模型如实显示 On：门锁**确实**装上了（房子化后那是唯一的开关事实）。
        // 若哪天这里变回 Off，说明有人又把按库进度接了回来（#93 复发）。
        val ui = state(vaultIds = listOf("a", "b"), biometricLock = true)

        assertEquals(QuickUnlockController.CapabilityState.On, ui.biometric)
        assertTrue(ui.rows.none { it.roomReady })
    }

    // ---- 房间信封真源（2026-12-27：全库覆盖，不再有每库 inScope）----

    @Test
    fun `已纳入集合就是房间信封真源_不再有每库范围`() {
        // 全局门锁覆盖全部库：`roomReady` 只看房间信封在不在（入参 enrolledIds 即真源）。
        // 不存在"在范围内但没信封"或"范围外"的第三种状态。
        val ui = state(vaultIds = listOf("a", "b"), enrolledIds = setOf("a"))

        assertTrue(ui.rows.first { it.vaultId == "a" }.roomReady)
        assertFalse(ui.rows.first { it.vaultId == "b" }.roomReady)
    }

    @Test
    fun `房间信封的存在性是单维度且与方式无关`() {
        // 房间信封是**共享**的（两把门锁包同一把房钥匙），所以它只跟 vaultId 有关，
        // 不跟"选了指纹还是 PIN"有关 —— 这是动作表重排的核心（批次 2）。
        val ui = state(
            vaultIds = listOf("a", "b"),
            enrolledIds = setOf("a"),
            biometricLock = true,
            pinLock = true,
        )

        assertTrue(ui.rows.first { it.vaultId == "a" }.roomReady)
        assertFalse(ui.rows.first { it.vaultId == "b" }.roomReady)
    }

    @Test
    fun `有库待首次解锁时_不回退新开的门锁`() {
        // 开启快速解锁时锁着的 Bitwarden 库 = 待纳入（下次主密码解锁成功自动补封）：
        // 这时虽然一个房间都没封成，但门锁不能回退，否则用户「开了开关却什么都没发生」。
        assertFalse(
            shouldRollbackLocks(
                roomsRequested = true,
                locksOpened = true,
                anySkipped = false,
                anyPending = true,
                anyRoomSealed = false,
            ),
        )
        // 对照：没有任何待纳入、也没封成房间 ⇒ 仍按「不半新半旧」回退。
        assertTrue(
            shouldRollbackLocks(
                roomsRequested = true,
                locksOpened = true,
                anySkipped = false,
                anyPending = false,
                anyRoomSealed = false,
            ),
        )
    }

    @Test
    fun `每库的 ready 是门锁在且房间在的复合判定`() {
        // 门锁装着、房间没建 ⇒ 这个库**现在打不开**，但开关本身是 On。
        // 两者回答的不是同一个问题，别混（混了就会用 ready 去推开关）。
        val withRoom = state(vaultIds = listOf("a"), enrolledIds = setOf("a"), biometricLock = true)
        val withoutRoom = state(vaultIds = listOf("a"), enrolledIds = emptySet(), biometricLock = true)

        assertTrue(withRoom.rows.single().biometricReady)
        assertTrue(withRoom.rows.single().pinReady == false) // PIN 门锁没装
        assertFalse(withoutRoom.rows.single().biometricReady)
        assertEquals(QuickUnlockController.CapabilityState.On, withoutRoom.biometric)
    }

    @Test
    fun `两种门锁各自独立推导`() {
        // 只装了指纹锁 ⇒ 指纹 On、PIN Off。若某天两者被合并成一个状态，这条会立刻红。
        val ui = state(vaultIds = listOf("a"), enrolledIds = setOf("a"), biometricLock = true)

        assertEquals(QuickUnlockController.CapabilityState.On, ui.biometric)
        assertEquals(QuickUnlockController.CapabilityState.Off, ui.pin)
        assertTrue(ui.rows.single().biometricReady)
        assertFalse(ui.rows.single().pinReady)
    }

    // ---- 动作表：只开还没装的门锁（批次 2 动作表第 2 条）----

    @Test
    fun `两把锁都没装时两种方式都要开`() {
        val ui = state(biometricLock = false, pinLock = false)

        val locks = locksToOpen(
            setOf(
                QuickUnlockController.UnlockMethod.BIOMETRIC,
                QuickUnlockController.UnlockMethod.PIN,
            ),
            ui,
        )

        assertEquals(
            setOf(
                QuickUnlockController.UnlockMethod.BIOMETRIC,
                QuickUnlockController.UnlockMethod.PIN,
            ),
            locks,
        )
    }

    @Test
    fun `已装着的门锁不重开`() {
        // ★ 动作表第 2 条：用户再勾一次"指纹"不该再按一次指纹。
        // 若这里返回含 BIOMETRIC 的集合，用户每次进向导都会被要求重按一次指纹，
        // 第一反应是"锁坏了"。
        val ui = state(biometricLock = true, pinLock = false)

        val locks = locksToOpen(
            setOf(
                QuickUnlockController.UnlockMethod.BIOMETRIC,
                QuickUnlockController.UnlockMethod.PIN,
            ),
            ui,
        )

        assertEquals(setOf(QuickUnlockController.UnlockMethod.PIN), locks)
    }

    @Test
    fun `两把锁都已装时什么都不开`() {
        // 此时本次只是换了个勾选项 ⇒ 后面只做纯软件封装（不碰 Keystore、不弹认证）。
        val ui = state(biometricLock = true, pinLock = true)

        val locks = locksToOpen(
            setOf(
                QuickUnlockController.UnlockMethod.BIOMETRIC,
                QuickUnlockController.UnlockMethod.PIN,
            ),
            ui,
        )

        assertTrue(locks.isEmpty())
    }

    // ---- 顺序约束：封房间前的两道闸（定稿 §5）----

    @Test
    fun `一把门锁都没有时拒绝封房间并说明原因`() {
        val ui = state(biometricLock = false, pinLock = false)

        val blocker = roomSealingBlocker(
            pending = listOf("a"),
            locksToOpen = emptySet(),
            ui = ui,
            houseKeyReady = true,
        )

        // 非 null = 拦下。文案要点是"先开一种解锁方式"，不是含糊的"失败"。
        assertEquals(1, blocker?.failed?.size)
        // ⚠️ 2026-10-21 §3.4：断言改看**资源 id**，不再断言中文原文。
        //   断言原文等于把"文案在这里"当成契约，文案一进 strings.xml 就失效，
        //   而且它分不清"该翻译的没翻译"（正是 §3.4 要查的那个洞）。
        assertEquals(
            text(R.string.quick_unlock_need_a_lock_first),
            blocker!!.failed.single().reason,
        )
    }

    @Test
    fun `门锁在但房钥匙不在内存时也要拦下`() {
        // ★ 顺序约束的**第二层**：房钥匙明文仅存内存（硬约束 #1）⇒ 进程重启即失
        // （Never 档的 auto 信封恢复发生在进程启动时，到向导这一步钥匙算已回来）；
        // 此时门锁信封还在也解不出钥匙，封了也是白封。
        val ui = state(biometricLock = true, pinLock = false)

        val blocked = roomSealingBlocker(
            pending = listOf("a"),
            locksToOpen = emptySet(),
            ui = ui,
            houseKeyReady = false,
        )
        val allowed = roomSealingBlocker(
            pending = listOf("a"),
            locksToOpen = emptySet(),
            ui = ui,
            houseKeyReady = true,
        )

        assertEquals(1, blocked?.failed?.size)
        assertEquals(
            text(R.string.quick_unlock_need_unlock_first),
            blocked!!.failed.single().reason,
        )
        assertEquals(null, allowed)
    }

    @Test
    fun `本次会开门锁时不拦（开门锁会把房钥匙带进内存）`() {
        // 首启流程 = 先包门锁、再建房间 ⇒ 两道闸随开门锁自动满足。
        val ui = state(biometricLock = false, pinLock = false)

        val blocker = roomSealingBlocker(
            pending = listOf("a"),
            locksToOpen = setOf(QuickUnlockController.UnlockMethod.BIOMETRIC),
            ui = ui,
            houseKeyReady = false,
        )

        assertEquals(null, blocker)
    }

    @Test
    fun `没有房间要封时不拦`() {
        // 用户可能只是想开一把锁，房间早就封好了 ⇒ 开门锁本身就是目的。
        val ui = state(biometricLock = false, pinLock = false)

        val blocker = roomSealingBlocker(
            pending = emptyList(),
            locksToOpen = emptySet(),
            ui = ui,
            houseKeyReady = false,
        )

        assertEquals(null, blocker)
    }

    // ---- 批次 4：指纹门锁「待重装」标记（定稿 §6）----

    @Test
    fun `门锁开着且有待重装标记_如实呈现`() {
        // 用户重录过指纹 ⇒ 信封还在盘上（所以开关是 On）但已解不开。
        // UI 必须能拿到这个第三态，否则要么谎报「已生效」(#93)，要么谎报「已关闭」。
        val ui = assemble(
            vaults = listOf(summary("a")),
            enrolledIds = setOf("a"),
            biometricLock = true,
            pinLock = false,
            biometricRearmPending = true,
        )

        assertEquals(QuickUnlockController.CapabilityState.On, ui.biometric)
        assertTrue(ui.biometricRearmPending)
    }

    @Test
    fun `门锁关着时不呈现待重装标记`() {
        // 标记与信封同生共死（关锁即清）。真出现"标记在但锁关了"只可能是读盘竞态
        // 的一瞬间 —— 那种瞬间宁可不说：在「已关闭」的行上写「需重新启用」
        // 是自相矛盾的两句话，用户只会更困惑。
        val ui = assemble(
            vaults = listOf(summary("a")),
            enrolledIds = setOf("a"),
            biometricLock = false,
            pinLock = false,
            biometricRearmPending = true,
        )

        assertEquals(QuickUnlockController.CapabilityState.Off, ui.biometric)
        assertFalse(ui.biometricRearmPending)
    }

    @Test
    fun `默认无标记_老调用点不需要改`() {
        // 参数有默认值 ⇒ 批次 3 的调用点（与测试）逐字不变即通过。
        val ui = state(biometricLock = true)

        assertFalse(ui.biometricRearmPending)
    }

    @Test
    fun `库类型直接取自入参`() {
        // ⚠️ 走旁路缓存会退化成"所有库都被当成 Bitwarden"，
        // 表现为 KDBX 库登记时**不问主密码** ⇒ 静默地建不出信封。
        val ui = assemble(
            vaults = listOf(summary("k", VaultKind.KDBX), summary("b", VaultKind.BITWARDEN)),
            enrolledIds = emptySet(),
            biometricLock = false,
            pinLock = false,
        )

        assertTrue(ui.rows.first { it.vaultId == "k" }.needsMasterPassword)
        assertFalse(ui.rows.first { it.vaultId == "b" }.needsMasterPassword)
    }

    // ---- 新 PIN 本地判定（#161：登记与修改共用同一条阈值）----

    /**
     * 位数与一致性**都不过**时，报的是位数 —— 顺序即纪律：
     * 位数判定 O(1)，一致性判定也 O(1)，但报错的优先级必须是位数
     * （用户第一件事是把 PIN 凑到规定长度）。
     */
    @Test
    fun `位数不够时报位数_即使两次也不一致`() {
        val entry = QuickUnlockController.Dialog.PinEntry(pin = "123", confirm = "999")

        assertEquals(
            text(R.string.quick_unlock_pin_too_short, PIN_MIN_LENGTH),
            newPinInvalid(entry),
        )
    }

    @Test
    fun `位数够但两次不一致_报不一致`() {
        val entry = QuickUnlockController.Dialog.PinEntry(pin = "123456", confirm = "123457")

        assertEquals(text(R.string.quick_unlock_pin_mismatch), newPinInvalid(entry))
    }

    @Test
    fun `位数够且一致_放行`() {
        val entry = QuickUnlockController.Dialog.PinEntry(pin = "123456", confirm = "123456")

        assertNull(newPinInvalid(entry))
    }
}
