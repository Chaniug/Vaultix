/*
 * Vaultix — app:test · passkey
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.passkey

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultSaveOutcome
import io.vaultix.model.VaultFido2Credential
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultUri
import io.vaultix.vaultix.ui.common.VaultWriteFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「一把通行密钥同时存进多个库的**同一条登录条目**」回归（2026-12-19）。
 *
 * 钉住五件最容易造成**数据污染**的事：
 * 1. 认定同一条目要**双证据**（账号 + 站点；缺网址时还要标题），只凭账号相同绝不认定；
 * 2. 匹配到 0 条 / ≥2 条的库一律**不写**（不猜、不自动新建）；
 * 3. 主库那条必写，且同一库只写一次（按 vaultId 去重）；
 * 4. 同一 `credentialId` 不重复追加，已存在的库**不调用仓储**（不谎报刚写过）；
 * 5. 一库失败不影响其它库；取消原样上抛。
 */
class PasskeyLoginMatchTest {

    private val source = login(
        id = "a1",
        title = "GitHub",
        username = "Alice@Example.com",
        uri = "https://github.com/login",
    )

    @Test
    fun `同账号同站认定为同一条目且忽略大小写与空白`() {
        val peer = login("b1", "GitHub 主号", " alice@example.com ", "https://www.github.com/")
        assertTrue(isSameLoginAcrossVaults(source, peer))
    }

    @Test
    fun `账号相同但站点不同绝不认定`() {
        val peer = login("b1", "GitLab", "alice@example.com", "https://gitlab.com/login")
        assertFalse(isSameLoginAcrossVaults(source, peer))
    }

    @Test
    fun `任一侧缺网址时还要求标题相同`() {
        val noUriSameTitle = login("b1", "github", "alice@example.com", uri = null)
        val noUriOtherTitle = login("b2", "GitLab", "alice@example.com", uri = null)
        assertTrue(isSameLoginAcrossVaults(source, noUriSameTitle))
        assertFalse(isSameLoginAcrossVaults(source, noUriOtherTitle))
    }

    @Test
    fun `没有账号时退用标题认定`() {
        val noAccount = login("a2", "GitHub", username = "", uri = "https://github.com")
        val peer = login("b1", " github ", username = "", uri = "https://github.com")
        assertTrue(isSameLoginAcrossVaults(noAccount, peer))
        // 账号与标题都空 ⇒ 无从认定
        val blank = login("a3", "", username = "", uri = null)
        assertFalse(isSameLoginAcrossVaults(blank, login("b3", "", username = "", uri = null)))
    }

    @Test
    fun `非登录条目一律不认定`() {
        val note = login("b1", "GitHub", "alice@example.com", "https://github.com")
            .copy(type = VaultItemType.SecureNote)
        assertFalse(isSameLoginAcrossVaults(source, note))
    }

    @Test
    fun `匹配排除自身并保持库内顺序`() {
        val first = login("b1", "GitHub", "alice@example.com", "https://github.com")
        val second = login("b2", "GitHub 备用", "alice@example.com", "https://github.com")
        val other = login("b3", "GitLab", "alice@example.com", "https://gitlab.com")
        val matched = matchPeerLogins(source, listOf(other, first, source.copy(id = "a1"), second))
        assertEquals(listOf("b1", "b2"), matched.map { it.id })
    }

    @Test
    fun `唯一匹配可写而歧义与缺失都不可写`() {
        val peerItem = login("b1", "GitHub", "alice@example.com", "https://github.com")
        val unique = PeerLoginMatch("b", "B 库", listOf(peerItem))
        val ambiguous = PeerLoginMatch("c", "C 库", listOf(source.copy(id = "c1"), source.copy(id = "c2")))
        val missing = PeerLoginMatch("d", "D 库", emptyList())
        assertEquals("b1", unique.unique?.id)
        assertFalse(unique.ambiguous)
        assertNull(ambiguous.unique)
        assertTrue(ambiguous.ambiguous)
        assertNull(missing.unique)
        assertFalse(missing.ambiguous)
    }

    @Test
    fun `主库必写且同一库只写一次`() {
        val primary = PasskeyLoginWriteTarget("a", "A 库", source)
        val peerB = PeerLoginMatch("b", "B 库", listOf(login("b1", "GitHub", "alice@example.com", "https://github.com")))
        // 主库也被"勾选"了一次，且 B 库出现两遍 ⇒ 仍只有两个落点，主库落点是用户选中的那条
        val targets = resolvePasskeyLoginTargets(
            primary = primary,
            peers = listOf(peerB, peerB, PeerLoginMatch("a", "A 库", listOf(source.copy(id = "a9")))),
            selectedVaultIds = setOf("a", "b"),
        )
        assertEquals(listOf("a", "b"), targets.map { it.vaultId })
        assertEquals("a1", targets.first().item.id)
    }

    @Test
    fun `未勾选或匹配不唯一的库不进落点但主库仍写`() {
        val primary = PasskeyLoginWriteTarget("a", "A 库", source)
        val peers = listOf(
            PeerLoginMatch("b", "B 库", listOf(source.copy(id = "b1"))),
            PeerLoginMatch("c", "C 库", listOf(source.copy(id = "c1"), source.copy(id = "c2"))),
            PeerLoginMatch("d", "D 库", emptyList()),
        )
        assertEquals(
            listOf("a"),
            resolvePasskeyLoginTargets(primary, peers, selectedVaultIds = setOf("c", "d")).map { it.vaultId },
        )
        assertEquals(
            listOf("a", "b"),
            resolvePasskeyLoginTargets(primary, peers, selectedVaultIds = setOf("b", "c", "d")).map { it.vaultId },
        )
    }

    @Test
    fun `同一凭据不重复追加`() {
        val cred = VaultFido2Credential(credentialId = "cred-1")
        val existing = listOf(cred)
        assertSame(existing, appendCredentialOnce(existing, cred))
        assertEquals(2, appendCredentialOnce(existing, cred.copy(credentialId = "cred-2")).size)
        // credentialId 为空（异常数据）时不做去重判断，宁可多一条也不丢凭据
        val blank = VaultFido2Credential(credentialId = "")
        assertEquals(2, appendCredentialOnce(listOf(blank), blank).size)
    }

    @Test
    fun `已含该凭据的库不调用仓储也不算失败`() {
        val cred = VaultFido2Credential(credentialId = "cred-1")
        val repository = mockk<ItemRepository>()
        coEvery { repository.updateFido2Credentials("a", "a1", any()) } returns
            Result.success(VaultSaveOutcome.Synced)
        val targets = listOf(
            PasskeyLoginWriteTarget("a", "A 库", source),
            PasskeyLoginWriteTarget("b", "B 库", source.copy(id = "b1", fido2Credentials = listOf(cred))),
        )

        val report = runBlocking { appendPasskeyToLogins(repository, cred, targets) }

        assertTrue(report.allSucceeded)
        assertTrue(report.results.last().alreadyPresent)
        assertNull(report.results.last().outcome)
        coVerify(exactly = 1) { repository.updateFido2Credentials("a", "a1", any()) }
        coVerify(exactly = 0) { repository.updateFido2Credentials("b", any(), any()) }
    }

    @Test
    fun `追加时保留条目已有凭据`() {
        val old = VaultFido2Credential(credentialId = "old")
        val cred = VaultFido2Credential(credentialId = "new")
        val repository = mockk<ItemRepository>()
        coEvery { repository.updateFido2Credentials("a", "a1", any()) } returns
            Result.success(VaultSaveOutcome.Synced)
        val item = source.copy(fido2Credentials = listOf(old))

        runBlocking {
            appendPasskeyToLogins(repository, cred, listOf(PasskeyLoginWriteTarget("a", "A 库", item)))
        }

        coVerify(exactly = 1) {
            repository.updateFido2Credentials("a", "a1", listOf(old, cred))
        }
    }

    @Test
    fun `一库失败不影响其它库且失败如实回报`() {
        val cred = VaultFido2Credential(credentialId = "cred-1")
        val repository = mockk<ItemRepository>()
        coEvery { repository.updateFido2Credentials("a", "a1", any()) } returns
            Result.success(VaultSaveOutcome.Synced)
        coEvery { repository.updateFido2Credentials("b", "b1", any()) } throws
            IllegalStateException("B 库不可写")
        val targets = listOf(
            PasskeyLoginWriteTarget("a", "A 库", source),
            PasskeyLoginWriteTarget("b", "B 库", source.copy(id = "b1")),
        )

        val report = runBlocking { appendPasskeyToLogins(repository, cred, targets) }

        assertFalse(report.allSucceeded)
        assertEquals(listOf("A 库"), report.succeeded.map { it.vaultName })
        assertEquals(listOf(VaultWriteFailure("B 库", "B 库不可写")), report.failures())
    }

    @Test
    fun `取消原样上抛而不是当成保存失败`() {
        val repository = mockk<ItemRepository>()
        coEvery { repository.updateFido2Credentials("a", "a1", any()) } throws CancellationException("取消")
        val targets = listOf(PasskeyLoginWriteTarget("a", "A 库", source))

        assertThrows(CancellationException::class.java) {
            runBlocking {
                appendPasskeyToLogins(repository, VaultFido2Credential(credentialId = "cred-1"), targets)
            }
        }
    }

    private fun login(id: String, title: String, username: String, uri: String?): VaultItem = VaultItem(
        id = id,
        title = title,
        username = username,
        type = VaultItemType.Login,
        uris = listOfNotNull(uri?.let { VaultUri(it) }),
    )
}
