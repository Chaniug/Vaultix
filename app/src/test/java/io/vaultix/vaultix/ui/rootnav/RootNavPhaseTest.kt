/*
 * Vaultix — app:ui:rootnav（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.rootnav

import com.google.common.truth.Truth.assertThat
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import org.junit.Test

/**
 * [resolveRootNavState] 纯函数相位判定测试：守住「KDBX 首轮恢复期间不闪解锁页」与「查看锁最高优先」。
 */
class RootNavPhaseTest {

    private fun kdbx(id: String, unlocked: Boolean = false) = VaultSummary(
        id = id,
        kind = VaultKind.KDBX,
        name = id,
        origin = "content://$id",
        unlocked = unlocked,
    )

    @Test
    fun `默认 KDBX 库首轮恢复进行中即使摘要与集合均显示未解锁也停在 Splash`() {
        val state = resolveRootNavState(
            vaults = listOf(kdbx("bw", false), kdbx("local-kdbx", false)),
            unlockedIds = emptySet(),
            defaultVaultId = "local-kdbx",
            viewGateLocked = false,
            startupRestorePending = true,
        )
        assertThat(state).isEqualTo(RootNavState.Splash)
    }

    @Test
    fun `首轮恢复完成且 KDBX 会话就绪后直接进主图`() {
        val state = resolveRootNavState(
            vaults = listOf(kdbx("bw", false), kdbx("local-kdbx", true)),
            unlockedIds = setOf("local-kdbx"),
            defaultVaultId = "local-kdbx",
            viewGateLocked = false,
            startupRestorePending = false,
        )
        assertThat(state).isEqualTo(RootNavState.VaultUnlockedGraph)
    }

    @Test
    fun `恢复进行中但已有其它已解锁库会话可直通时不为等预开而卡 Splash`() {
        val state = resolveRootNavState(
            vaults = listOf(kdbx("bw", true), kdbx("local-kdbx", false)),
            unlockedIds = setOf("bw"),
            defaultVaultId = "local-kdbx",
            viewGateLocked = false,
            startupRestorePending = true,
        )
        assertThat(state).isEqualTo(RootNavState.VaultUnlockedGraph)
    }

    @Test
    fun `查看层门禁锁优先于恢复中与已解锁会话_防止后台预开替用户开门`() {
        val lockedByGate = resolveRootNavState(
            vaults = listOf(kdbx("local-kdbx", true)),
            unlockedIds = setOf("local-kdbx"),
            defaultVaultId = "local-kdbx",
            viewGateLocked = true,
            startupRestorePending = true,
        )
        assertThat(lockedByGate).isEqualTo(RootNavState.VaultLocked("local-kdbx"))

        val gateDuringRestore = resolveRootNavState(
            vaults = listOf(kdbx("local-kdbx", false)),
            unlockedIds = emptySet(),
            defaultVaultId = "local-kdbx",
            viewGateLocked = true,
            startupRestorePending = true,
        )
        assertThat(gateDuringRestore).isEqualTo(RootNavState.VaultLocked("local-kdbx"))
    }

    @Test
    fun `首轮恢复落定后仍无解锁会话才落带默认库 id 的 VaultLocked`() {
        val state = resolveRootNavState(
            vaults = listOf(kdbx("bw", false), kdbx("local-kdbx", false)),
            unlockedIds = emptySet(),
            defaultVaultId = "local-kdbx",
            viewGateLocked = false,
            startupRestorePending = false,
        )
        assertThat(state).isEqualTo(RootNavState.VaultLocked("local-kdbx"))
    }

    @Test
    fun `无库且恢复未在跑时走 Onboarding`() {
        val state = resolveRootNavState(
            vaults = emptyList(),
            unlockedIds = emptySet(),
            defaultVaultId = null,
            viewGateLocked = false,
            startupRestorePending = false,
        )
        assertThat(state).isEqualTo(RootNavState.Onboarding)
    }
}
