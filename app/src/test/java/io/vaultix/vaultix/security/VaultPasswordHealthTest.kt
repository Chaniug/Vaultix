package io.vaultix.vaultix.security

import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 本地密码体检纯函数口径（只针对登录类密码；风险并集去重）。 */
class VaultPasswordHealthTest {

    @Test
    fun `弱密码阈值与未设密码只统计登录类型`() {
        val items = listOf(
            login("w1", "弱密码", password = "abc"),
            login("s1", "强密码", password = "Tr0ub4dor&3x!QpZ9"),
            login("m1", "空密码登录", password = ""),
            VaultItem(id = "c1", title = "银行卡", type = VaultItemType.Card, password = "abc"),
            VaultItem(id = "n1", title = "笔记", type = VaultItemType.SecureNote, password = ""),
        )
        val report = VaultPasswordHealth.analyze(items)

        assertEquals(3, report.totalLoginCount)
        assertEquals(listOf("w1"), report.weakItems.map { it.id })
        assertEquals(listOf("m1"), report.missingPasswordItems.map { it.id })
        assertEquals(2, report.riskItemCount)
        assertFalse(report.isLocalClean)
    }

    @Test
    fun `重复密码分组只算登录且风险并集去重`() {
        // 同一个密码 "abc" 又是弱密码又被 2 个条目复用 ⇒ 风险条目数应为 2 而不是 4。
        val weakShared = "abc"
        val sharedOther = "SharedStrong#2026!Pass"
        val items = listOf(
            login("a", "A站", password = weakShared),
            login("b", "B站", password = weakShared),
            login("c", "C站", password = sharedOther),
            login("d", "D站", password = sharedOther),
            login("e", "E站", password = sharedOther),
            VaultItem(id = "card-dup", title = "卡", type = VaultItemType.Card, password = sharedOther),
        )
        val report = VaultPasswordHealth.analyze(items)

        assertEquals(2, report.reusedPasswordCount)
        assertEquals(5, report.reusedItemCount)
        // 组按大小降序：3 条那组在前
        assertEquals(3, report.duplicateGroups.first().size)
        assertTrue(report.duplicateGroups.all { group -> group.none { it.type != VaultItemType.Login } })
        // 弱密码组只包含 a、b（复用 + 弱，但风险并集去重）
        assertEquals(setOf("a", "b"), report.weakItems.map { it.id }.toSet())
        assertEquals(5, report.riskItemCount)
    }

    @Test
    fun `干净库报告为零风险`() {
        val report = VaultPasswordHealth.analyze(
            listOf(login("s1", "强密码", password = "Tr0ub4dor&3x!QpZ9")),
        )
        assertTrue(report.isLocalClean)
        assertEquals(0, report.riskItemCount)
        assertEquals(0, report.reusedItemCount)
        assertEquals(1, report.totalLoginCount)
    }

    private fun login(id: String, title: String, password: String): VaultItem =
        VaultItem(id = id, title = title, username = "$id@example.com", password = password, type = VaultItemType.Login)
}
