/*
 * Vaultix — data:repository（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * **A4（2026-12-23）：KDBX 同步 / reload 之后不许把已解锁库"误锁"**。
 *
 * 背景（KeePassDX 4.6.2 #2852「Fix unwanted lock after reload or merge」的观察）：
 * 在 Vaultix 里「已解锁」是**两个会话来源的并集** ——
 *
 * ```
 * combine(sessions.unlockedIds, kdbxSessions.revisionFlow) { unlocked, _ ->
 *     unlocked + Kdbx.unlockedIds() }
 * ```
 *
 * 而 KDBX 拉取（`resolveUsingRemote` → `Kdbx.replaceSession`）只换 `KdbxSessionStore`
 * 里的会话，**不碰** `VaultSessionManager` 那把 Bitwarden 密钥。
 * 旧实现成功后只 `kdbxSessions.bump()`；`combine` 配对时若 `unlockedIds` 那一侧
 * 还是早先缓存的那帧（不含该 KDBX 库的空集），发出的并集就缺了这个库 ——
 * 界面闪回「已锁」，用户以为同步把库锁上了。
 *
 * ⇒ 修复：拉取成功时再 `sessions.bump()` 一次（`unlockedIds` 重发当前值），
 *   与 `kdbxSessions.bump()` 成对出现。
 *
 * ⚠️ 本文件用**真实** `VaultSessionManager` + 真实 `Kdbx.sessionRevision()`，不用 mock ——
 * 被钉住的恰恰是「真实 StateFlow 有没有重发」这件事，mock 掉就什么都测不到。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.repository.kdbx

import app.cash.turbine.test
import io.mockk.coEvery
import io.mockk.mockk
import io.vaultix.data.kdbx.Kdbx
import io.vaultix.data.kdbx.KdbxFileSource
import io.vaultix.data.kdbx.KdbxFileStat
import io.vaultix.data.kdbx.KdbxFileWriteResult
import io.vaultix.data.repository.KdbxSessionFlow
import io.vaultix.data.repository.VaultSessionManager
import io.vaultix.database.dao.VaultDao
import io.vaultix.domain.KdbxSyncReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KdbxReloadSessionTest {

    @After
    fun tearDown() {
        // 会话是进程级单例 ⇒ 必须清干净（与 KdbxItemRepositoryTest 同一纪律）。
        Kdbx.lock(VAULT_ID)
    }

    /**
     * 拉取成功 ⇒ `sessions.unlockedIds` 必须**重新发一次当前值**（值不变也要）。
     *
     * 没有 `sessions.bump()` 时 `unlockedIds` 从头到尾只有一个空集发射 ——
     * 这里的第二次 `awaitItem()` 会超时失败，这就是本用例的红/绿。
     */
    @Test
    fun `远端覆盖成功后_unlockedIds必须重发当前值`() = runTest {
        val sessions = VaultSessionManager(KdbxSessionFlow())
        val kdbxSessions = KdbxSessionFlow()
        val coordinator = mockk<KdbxCloudSyncCoordinator>()
        coEvery { coordinator.resolveUsingRemote(VAULT_ID, true) } returns KdbxSyncResult.Downloaded
        val repo = KdbxSyncRepositoryImpl(coordinator, mockk<VaultDao>(relaxed = true), kdbxSessions, sessions)

        sessions.unlockedIds.test {
            assertEquals(emptySet<String>(), awaitItem())

            val report = repo.resolveUsingRemote(VAULT_ID)

            assertEquals(KdbxSyncReport.Downloaded, report)
            // ★ 被钉住的：必须收到第二次发射（值仍是空集，但这是一次新的发射）。
            assertEquals(emptySet<String>(), awaitItem())
        }
    }

    /**
     * **反证 / 端到端**：按 `VaultRepositoryImpl.observeUnlockedVaultIds` 的 combine 形状，
     * 同步成功后发出的解锁集合里**必须**还有那个 KDBX 库 —— 证明「同步成功 ≠ 误锁」。
     */
    @Test
    fun `同步成功后_combine发出的解锁集合仍包含该KDBX库`() = runTest {
        val sessions = VaultSessionManager(KdbxSessionFlow())
        val kdbxSessions = KdbxSessionFlow()
        val coordinator = mockk<KdbxCloudSyncCoordinator>()
        coEvery { coordinator.resolveUsingRemote(VAULT_ID, true) } returns KdbxSyncResult.Downloaded
        val repo = KdbxSyncRepositoryImpl(coordinator, mockk<VaultDao>(relaxed = true), kdbxSessions, sessions)

        // 摆一个**真实**的已解锁 KDBX 会话（走创建路径：初始空库没有 KDF 负担）。
        // ⚠️ 会话存储是进程级单例：上一个用例若留下同名会话，createVault 会覆盖它
        //    （幂等）；但为防前一个测试（同 JVM 的其它用例）也占了同名 id，这里先清一次。
        Kdbx.lock(VAULT_ID)
        Kdbx.createVault(VAULT_ID, sinkSource(), "测试库", PASSWORD).getOrThrow()
        assertTrue("前置条件：库必须处于已解锁态", VAULT_ID in Kdbx.unlockedIds())

        val unlockedAndKdbx: Flow<Set<String>> = combine(
            sessions.unlockedIds,
            kdbxSessions.revisionFlow,
        ) { unlocked, _ -> unlocked + Kdbx.unlockedIds() }
        unlockedAndKdbx.test {
            // ⚠️ 只断言「包含该库」而不是「恰好只有它」：KDBX 会话存储是进程级单例，
            //    同 JVM 里别的用例可能也留下了已解锁会话（全量跑时真实发生过）。
            assertTrue(VAULT_ID in awaitItem())

            assertEquals(KdbxSyncReport.Downloaded, repo.resolveUsingRemote(VAULT_ID))

            // 同步完毕再发一帧：两路都 bump 过 ⇒ combine 会收到**两帧**（先 kdbxSessions
            // 后 sessions，顺序不保证），两帧都必须包含该库（不能"同步成功却闪回已锁"）。
            repeat(2) { assertTrue(VAULT_ID in awaitItem()) }
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** 创建路径只需要一个能吃下字节的来源（`read()` 不该被调用）。 */
    private fun sinkSource(): KdbxFileSource = mockk {
        coEvery { stat() } returns KdbxFileStat(versionToken = "token")
        coEvery {
            write(bytes = any(), expectedVersion = any(), force = any(), failIfExists = any())
        } returns KdbxFileWriteResult(versionToken = "token")
        coEvery { read() } throws AssertionError("创建路径不应读远端文件")
    }

    private companion object {
        const val VAULT_ID = "kdbx-reload-session"
        const val PASSWORD = "correct horse battery staple"
    }
}
