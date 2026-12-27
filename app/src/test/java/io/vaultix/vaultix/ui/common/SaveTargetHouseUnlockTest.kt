/*
 * Vaultix — app:test · ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultSaveOutcome
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultKind
import io.vaultix.vaultix.R
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「房钥匙在手即可选保存到该库（保存时房间信封秒开）」纯逻辑回归（2026-12-27）。 */
class SaveTargetHouseUnlockTest {

    private val unlockedA = SaveTargetVault("a", "A 库", VaultKind.BITWARDEN, unlocked = true)
    private val houseB = SaveTargetVault("b", "B 库", VaultKind.KDBX, unlocked = false, houseUnlockable = true)
    private val noRoomC = SaveTargetVault("c", "C 库", VaultKind.KDBX, unlocked = false, houseUnlockable = false)

    @Test
    fun `房钥匙可开的库可勾选且解析保留_真正锁着的库仍不可选`() {
        val all = listOf(unlockedA, houseB, noRoomC)
        assertTrue(houseB.selectable)
        assertFalse(noRoomC.selectable)

        val picked = toggleSaveTarget(setOf("a"), "b", all)
        assertEquals(setOf("a", "b"), picked)
        assertEquals(picked, toggleSaveTarget(picked, "c", all))

        assertEquals(listOf("a", "b"), resolveSaveTargetIds(listOf("c", "b", "a"), all, "a"))
        assertEquals(setOf("b"), defaultSaveTargetIds(all, currentVaultId = "b"))
    }

    @Test
    fun `写前秒开失败的目标库不调用createItem_且如实报失败不影响其它库`() = runBlocking {
        val repository = mockk<ItemRepository>()
        coEvery { repository.createItem("a", any()) } returns Result.success(VaultSaveOutcome.Queued)
        val item = VaultItem(id = "", title = "新密码", type = VaultItemType.Login)

        val report = writeItemToTargets(
            itemRepository = repository,
            item = item,
            targetVaultIds = listOf("a", "b"),
            formVaultId = "a",
            vaultNames = mapOf("a" to "A 库", "b" to "B 库"),
            ensureTargetReady = { id -> id != "b" },
        )

        assertEquals(1, report.succeeded.size)
        assertEquals(1, report.failed.size)
        assertEquals(R.string.save_target_open_failed, report.failures().single().reasonRes)
        coVerify(exactly = 1) { repository.createItem("a", any()) }
        coVerify(exactly = 0) { repository.createItem("b", any()) }
    }

    @Test
    fun `openSaveTargetIfNeeded 按门锁开库结果决定可否写入`() = runBlocking {
        val doorLocks = mockk<HouseDoorLockRepository>()
        coEvery { doorLocks.ensureVaultUnlocked("ok") } returns EnsureVaultUnlockOutcome.Opened
        coEvery { doorLocks.ensureVaultUnlocked("mp") } returns EnsureVaultUnlockOutcome.NeedsMasterPassword

        assertTrue(openSaveTargetIfNeeded(doorLocks, "ok"))
        assertFalse(openSaveTargetIfNeeded(doorLocks, "mp"))
        assertTrue(openSaveTargetIfNeeded(null, "any"))
    }
}
