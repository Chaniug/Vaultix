/*
 * Vaultix — data:bitwarden（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.data.bitwarden.sync

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.vaultix.data.bitwarden.api.BitwardenVaultApi
import io.vaultix.data.bitwarden.auth.BitwardenAuthRepository
import io.vaultix.data.bitwarden.di.BitwardenApiFactory
import io.vaultix.data.bitwarden.model.CipherDto
import io.vaultix.data.bitwarden.model.SyncResponse
import io.vaultix.database.dao.CipherDao
import io.vaultix.database.dao.CollectionDao
import io.vaultix.database.dao.FolderDao
import io.vaultix.database.dao.OrganizationDao
import io.vaultix.database.dao.PendingOpDao
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.CipherEntity
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test

/**
 * 下载落库增量更新 + 待推送保护（2026-12-23 提速）。
 *
 * 原先每次 `/sync` 都会把服务端全部条目无条件 `upsertAll`，即使内容完全没变也会
 * 重写整库行并触发 Room Flow 全量重发（列表全部重新解密/重组）。本类钉住两条：
 * 1. 内容未变的本地行不被重写，只有新增/变化的条目进入 `upsertAll`；
 * 2. 队列中仍有待推送操作的条目必须整行跳过（#91），不能被服务端旧版覆盖。
 */
class BitwardenSyncIncrementalPersistTest {

    private val vaultId = "https://vault.example.com"
    private val server = vaultId
    private val json = Json { ignoreUnknownKeys = true }

    private val vaultDao = mockk<VaultDao>(relaxed = true)
    private val cipherDao = mockk<CipherDao>(relaxed = true)
    private val folderDao = mockk<FolderDao>(relaxed = true)
    private val organizationDao = mockk<OrganizationDao>(relaxed = true)
    private val collectionDao = mockk<CollectionDao>(relaxed = true)
    private val pendingOpDao = mockk<PendingOpDao>(relaxed = true)
    private val authRepository = mockk<BitwardenAuthRepository>(relaxed = true)
    private val preferences = mockk<io.vaultix.datastore.VaultixPreferences>(relaxed = true)
    private val api = mockk<BitwardenVaultApi>()
    private val apiFactory = mockk<BitwardenApiFactory>()

    private lateinit var service: BitwardenSyncService

    private val cipherA = CipherDto(id = "c1", type = 1, name = "A", revisionDate = "2026-12-23T01:00:00Z")
    private val cipherB = CipherDto(id = "c2", type = 1, name = "B", revisionDate = "2026-12-23T01:00:00Z")
    private val cipherBChanged =
        CipherDto(id = "c2", type = 1, name = "B2", revisionDate = "2026-12-23T02:00:00Z")

    @Before
    fun setUp() {
        service = BitwardenSyncService(
            apiFactory = apiFactory,
            vaultDao = vaultDao,
            cipherDao = cipherDao,
            folderDao = folderDao,
            organizationDao = organizationDao,
            collectionDao = collectionDao,
            pendingOpDao = pendingOpDao,
            authRepository = authRepository,
            json = json,
            preferences = preferences,
        )
        every { apiFactory.vault(server) } returns api
        coEvery { api.revisionDate() } throws IllegalStateException("no revision endpoint")
        every { preferences.pendingPruneFingerprint(vaultId) } returns flowOf(null)
        coEvery { vaultDao.get(vaultId) } returns null
        coEvery { pendingOpDao.listByVault(vaultId) } returns emptyList()
        coEvery { pendingOpDao.listCipherIdsByVault(vaultId) } returns emptyList()
        coEvery { folderDao.listByVault(vaultId) } returns emptyList()
        coEvery { organizationDao.listByVault(vaultId) } returns emptyList()
        coEvery { collectionDao.listByVault(vaultId) } returns emptyList()
        coEvery { vaultDao.updateRevision(any(), any()) } just runs
        coEvery { cipherDao.upsertAll(any()) } just runs
        coEvery { folderDao.upsertAll(any()) } just runs
    }

    private fun entityOf(dto: CipherDto) = CipherEntity(
        id = dto.id,
        vaultId = vaultId,
        type = dto.type,
        encryptedPayload = json.encodeToString(CipherDto.serializer(), dto),
        revisionDate = dto.revisionDate,
        deletedDate = null,
        folderId = null,
        favorite = false,
    )

    @Test
    fun `内容未变的条目不会被重写_只有变化的条目落库`() = runTest {
        val upserts = mutableListOf<List<CipherEntity>>()
        val localRows = mutableListOf<CipherEntity>()
        coEvery { cipherDao.listByVault(vaultId) } answers { localRows.toList() }
        coEvery { cipherDao.countAllByVault(vaultId) } answers { localRows.size }
        coEvery { cipherDao.listIdsByVault(vaultId) } answers { localRows.map { it.id } }
        coEvery { cipherDao.upsertAll(capture(upserts)) } answers {
            localRows.clear()
            localRows.addAll(upserts.last())
        }
        coEvery { api.sync() } returnsMany listOf(
            SyncResponse(ciphers = listOf(cipherA, cipherB)),
            SyncResponse(ciphers = listOf(cipherA, cipherBChanged)),
        )

        service.sync(vaultId, server, force = true)
        service.sync(vaultId, server, force = true)

        assertThat(upserts).hasSize(2)
        assertThat(upserts[0].map { it.id }).containsExactly("c1", "c2")
        assertThat(upserts[1].map { it.id }).containsExactly("c2")
        assertThat(upserts[1].single().encryptedPayload).contains("B2")
    }

    @Test
    fun `待推送条目整行跳过_不被服务端旧版覆盖`() = runTest {
        val upserts = mutableListOf<List<CipherEntity>>()
        coEvery { cipherDao.listByVault(vaultId) } returns listOf(entityOf(cipherA))
        coEvery { cipherDao.countAllByVault(vaultId) } returns 1
        coEvery { cipherDao.listIdsByVault(vaultId) } returns listOf("c1")
        coEvery { pendingOpDao.listCipherIdsByVault(vaultId) } returns listOf("c1")
        coEvery { cipherDao.upsertAll(capture(upserts)) } just runs
        coEvery { api.sync() } returns SyncResponse(ciphers = listOf(cipherA, cipherB))

        service.sync(vaultId, server, force = true)

        assertThat(upserts).hasSize(1)
        assertThat(upserts.single().map { it.id }).containsExactly("c2")
        coVerify(exactly = 0) { cipherDao.deleteByIds(any()) }
    }
}
