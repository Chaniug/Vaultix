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
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultSaveOutcome
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「新建时多库保存」纯逻辑回归（2026-12-19）。
 *
 * 钉住四件容易漂移的事：
 * 1. 默认只勾当前库；未解锁库不可选；至少保留一个勾选（不能全取消）；
 * 2. 目标库去重 + 过滤未解锁 + 固定顺序输出（避免重复写入 / 写进锁定库）；
 * 3. 跨库副本清 id、清非本库 folderId（避免把源库 id 或文件夹 id 污染到别库）；
 * 4. 结果汇总：成功判据以 outcome 为准（失败但 error 为 null 也算失败）。
 */
class SaveTargetsTest {

    private val vaultA = SaveTargetVault("a", "A 库", VaultKind.BITWARDEN, unlocked = true)
    private val vaultB = SaveTargetVault("b", "B 库", VaultKind.KDBX, unlocked = true)
    private val locked = SaveTargetVault("c", "C 库", VaultKind.KDBX, unlocked = false)

    @Test
    fun `默认只勾当前库`() {
        assertEquals(setOf("a"), defaultSaveTargetIds(listOf(vaultA, vaultB), currentVaultId = "a"))
        assertEquals(setOf("b"), defaultSaveTargetIds(listOf(vaultA, vaultB), currentVaultId = "b"))
    }

    @Test
    fun `当前库不可用时回退到第一个已解锁库`() {
        assertEquals(
            setOf("a"),
            defaultSaveTargetIds(listOf(locked, vaultA, vaultB), currentVaultId = "c"),
        )
    }

    @Test
    fun `没有任何已解锁库时默认为空`() {
        assertTrue(defaultSaveTargetIds(listOf(locked), currentVaultId = "c").isEmpty())
        assertTrue(defaultSaveTargetIds(emptyList(), currentVaultId = "a").isEmpty())
    }

    @Test
    fun `未解锁库不能勾选`() {
        val selected = setOf("a")
        assertEquals(selected, toggleSaveTarget(selected, "c", listOf(vaultA, vaultB, locked)))
        assertEquals(selected, toggleSaveTarget(selected, "不存在", listOf(vaultA, vaultB, locked)))
    }

    @Test
    fun `最后一个勾选不能取消`() {
        val selected = setOf("a")
        assertEquals(selected, toggleSaveTarget(selected, "a", listOf(vaultA, vaultB)))
    }

    @Test
    fun `可以同时勾选多个已解锁库`() {
        val selected = toggleSaveTarget(setOf("a"), "b", listOf(vaultA, vaultB, locked))
        assertEquals(setOf("a", "b"), selected)
        assertEquals(setOf("a"), toggleSaveTarget(selected, "b", listOf(vaultA, vaultB, locked)))
    }

    @Test
    fun `解析目标库时去重并过滤未解锁与未知库`() {
        val resolved = resolveSaveTargetIds(
            selected = listOf("b", "a", "b", "c", "unknown", "  "),
            available = listOf(vaultA, vaultB, locked),
            fallbackVaultId = "a",
        )
        // 去重；过滤未解锁 c 与未知；输出按库列表顺序（a → b），不随输入顺序抖动
        assertEquals(listOf("a", "b"), resolved)
    }

    @Test
    fun `显式选择全被过滤时回退到当前库`() {
        val resolved = resolveSaveTargetIds(
            selected = listOf("c"),
            available = listOf(vaultA, vaultB, locked),
            fallbackVaultId = "b",
        )
        assertEquals(listOf("b"), resolved)
    }

    @Test
    fun `没有任何已解锁库时解析为空`() {
        assertTrue(
            resolveSaveTargetIds(
                selected = listOf("a", "b"),
                available = listOf(locked),
                fallbackVaultId = "c",
            ).isEmpty(),
        )
    }

    @Test
    fun `库列表尚未加载时保留显式选择不静默丢目标`() {
        val resolved = resolveSaveTargetIds(
            selected = listOf("b", "a", "b"),
            available = emptyList(),
            fallbackVaultId = "a",
        )
        assertEquals(listOf("b", "a"), resolved)
        assertEquals(listOf("a"), resolveSaveTargetIds(emptyList(), emptyList(), "a"))
    }

    @Test
    fun `跨库副本清 id 且清空非本库的 folderId`() {
        val item = VaultItem(
            id = "src-id",
            title = "示例",
            type = VaultItemType.Login,
            folderId = "folder-of-a",
        )
        val forA = item.forSaveTarget(targetVaultId = "a", formVaultId = "a")
        val forB = item.forSaveTarget(targetVaultId = "b", formVaultId = "a")
        assertEquals("", forA.id)
        assertEquals("folder-of-a", forA.folderId)
        assertEquals("", forB.id)
        assertNull(forB.folderId)
        // 原对象不被就地修改
        assertEquals("src-id", item.id)
        assertEquals("folder-of-a", item.folderId)
    }

    @Test
    fun `结果汇总以 outcome 为成功判据`() {
        val ok = VaultWriteResult("a", "A 库", VaultSaveOutcome.Synced, error = null)
        val failWithNullMessage = VaultWriteResult("b", "B 库", outcome = null, error = null)
        val report = MultiVaultWriteReport(listOf(ok, failWithNullMessage))
        assertTrue(ok.succeeded)
        assertFalse(failWithNullMessage.succeeded)
        assertFalse(report.allSucceeded)
        assertEquals(listOf("A 库"), report.succeeded.map { it.vaultName })
        assertEquals(listOf(VaultWriteFailure("B 库", null)), report.failures())
        assertNull(report.singleResult)
    }

    @Test
    fun `单目标报告暴露 singleResult`() {
        val report = MultiVaultWriteReport(
            listOf(VaultWriteResult("a", "A 库", VaultSaveOutcome.Queued, error = null)),
        )
        assertEquals("a", report.singleResult?.vaultId)
        assertTrue(report.allSucceeded)
    }

    @Test
    fun `选择状态在保存时再规范化一次`() {
        val state = SaveTargetSelectionState(
            targets = listOf(vaultA, vaultB, locked),
            selectedIds = setOf("b", "c"),
        )
        // 未解锁的 c 被剔除，输出按库列表顺序
        assertEquals(setOf("b"), state.resolvedIds(fallbackVaultId = "a"))
        // 显式选择全被过滤 ⇒ 回退当前库
        assertEquals(
            setOf("a"),
            state.copy(selectedIds = setOf("c")).resolvedIds(fallbackVaultId = "a"),
        )
    }

    @Test
    fun `逐库写入时一个库抛异常不影响其它库`() {
        val repository = mockk<ItemRepository>()
        coEvery { repository.createItem("a", any()) } returns Result.success(VaultSaveOutcome.Synced)
        coEvery { repository.createItem("b", any()) } throws IllegalStateException("B 库不可写")
        val item = VaultItem(id = "src", title = "示例", type = VaultItemType.Login)

        val report = runBlocking {
            writeItemToTargets(
                itemRepository = repository,
                item = item,
                targetVaultIds = listOf("a", "b"),
                formVaultId = "a",
                vaultNames = mapOf("a" to "A 库", "b" to "B 库"),
            )
        }

        assertEquals(listOf("A 库"), report.succeeded.map { it.vaultName })
        assertEquals(listOf(VaultWriteFailure("B 库", "B 库不可写")), report.failures())
        coVerify(exactly = 1) { repository.createItem("a", any()) }
        coVerify(exactly = 1) { repository.createItem("b", any()) }
    }

    @Test
    fun `取消必须原样上抛而不是当成保存失败`() {
        val repository = mockk<ItemRepository>()
        coEvery { repository.createItem("a", any()) } throws CancellationException("取消")
        val item = VaultItem(id = "src", title = "示例", type = VaultItemType.Login)

        assertThrows(CancellationException::class.java) {
            runBlocking {
                writeItemToTargets(
                    itemRepository = repository,
                    item = item,
                    targetVaultIds = listOf("a"),
                    formVaultId = "a",
                    vaultNames = mapOf("a" to "A 库"),
                )
            }
        }
    }
}
