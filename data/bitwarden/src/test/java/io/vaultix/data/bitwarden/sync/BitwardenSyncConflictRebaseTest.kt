/*
 * Vaultix — data:bitwarden（单测）
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.data.bitwarden.sync

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.vaultix.data.bitwarden.api.BitwardenVaultApi
import io.vaultix.data.bitwarden.auth.BitwardenAuthRepository
import io.vaultix.data.bitwarden.di.BitwardenApiFactory
import io.vaultix.data.bitwarden.model.CipherRequest
import io.vaultix.data.bitwarden.model.CipherResponse
import io.vaultix.data.bitwarden.model.SyncResponse
import io.vaultix.database.dao.CipherDao
import io.vaultix.database.dao.CollectionDao
import io.vaultix.database.dao.FolderDao
import io.vaultix.database.dao.OrganizationDao
import io.vaultix.database.dao.PendingOpDao
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.CipherEntity
import io.vaultix.database.entity.PendingOpEntity
import io.vaultix.datastore.VaultixPreferences
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * 409 与 Vaultwarden「HTTP 400 out of date」的防丢与零覆盖风险重推测试。
 * 参考 keyguard 原则：无三方 Base 时绝不盲推本地字段盖远端。
 */
class BitwardenSyncConflictRebaseTest {

    private val vaultId = "https://vault.example.com"
    private val server = vaultId
    private val cipherId = "cipher-1"
    private val localBaseline = "2026-12-27T15:00:00.000Z"

    private val vaultDao = mockk<VaultDao>(relaxed = true)
    private val cipherDao = mockk<CipherDao>(relaxed = true)
    private val folderDao = mockk<FolderDao>(relaxed = true)
    private val organizationDao = mockk<OrganizationDao>(relaxed = true)
    private val collectionDao = mockk<CollectionDao>(relaxed = true)
    private val pendingOpDao = mockk<PendingOpDao>(relaxed = true)
    private val authRepository = mockk<BitwardenAuthRepository>(relaxed = true)
    private val preferences = mockk<VaultixPreferences>(relaxed = true)
    private val api = mockk<BitwardenVaultApi>()
    private val apiFactory = mockk<BitwardenApiFactory>()

    private lateinit var service: BitwardenSyncService

    private fun updateOp(retryCount: Int = 0): PendingOpEntity {
        val payload = """{"type":1,"name":"2.local-name","login":{"password":"2.local-pass"},""" +
            """"lastKnownRevisionDate":"$localBaseline"}"""
        return PendingOpEntity(
            localId = 21L,
            vaultId = vaultId,
            cipherId = cipherId,
            op = "UPDATE",
            payload = payload,
            createdAt = 1L,
            retryCount = retryCount,
        )
    }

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
            json = Json { ignoreUnknownKeys = true },
            preferences = preferences,
        )
        every { apiFactory.vault(server) } returns api
        coEvery { pendingOpDao.listByVault(vaultId) } returns listOf(updateOp())
        coEvery { pendingOpDao.remove(any()) } just runs
        coEvery { pendingOpDao.incrementRetry(any()) } just runs
        coEvery { cipherDao.upsertAll(any()) } just runs
        coEvery { cipherDao.deleteByIds(any()) } just runs
        coEvery { vaultDao.get(vaultId) } returns null
        coEvery { cipherDao.listByVault(vaultId) } returns emptyList()
        coEvery { folderDao.listByVault(vaultId) } returns emptyList()
        coEvery { organizationDao.listByVault(vaultId) } returns emptyList()
        coEvery { collectionDao.listByVault(vaultId) } returns emptyList()
        coEvery { vaultDao.updateRevision(any(), any()) } just runs
        every { preferences.pendingPruneFingerprint(vaultId) } returns flowOf(null)
        coEvery { api.revisionDate() } throws IllegalStateException("no revision endpoint")
        coEvery { api.sync() } returns SyncResponse()
    }

    private fun seedLocalRow(baseline: String = localBaseline) {
        coEvery { cipherDao.get(cipherId) } returns CipherEntity(
            id = cipherId,
            vaultId = vaultId,
            type = 1,
            encryptedPayload = """{"id":"$cipherId","type":1,"name":"2.local-name","revisionDate":"$baseline"}""",
            revisionDate = baseline,
        )
    }

    private fun httpError(code: Int, body: String = "{}"): HttpException = HttpException(
        Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())),
    )

    @Test
    fun `Vaultwarden 400 out-of-date 响应绝不能当确定性失败弃单`() = runTest {
        seedLocalRow()
        coEvery { api.updateCipher(any(), any()) } throws httpError(
            400,
            """{"message":"The client copy of this cipher is out of date. Resync the client and try again."}""",
        )
        coEvery { api.cipher(cipherId) } returns CipherResponse(cipherId, "2026-12-27T15:05:00.000Z")

        val result = service.sync(vaultId, server, force = true)

        coVerify(exactly = 0) { pendingOpDao.remove(any()) }
        coVerify(exactly = 0) { cipherDao.deleteByIds(any()) }
        coVerify(exactly = 1) { pendingOpDao.incrementRetry(21L) }
        assertThat(result).isInstanceOf(SyncOutcome.RetryableError::class.java)
    }

    @Test
    fun `409 且服务端 revisionDate 仅时间格式微差 1s 内_自动规范化基线重推成功且不丢用户字段`() = runTest {
        // 服务端精确格式比本地多 300ms（≤1s 容差内：服务端并未收到他端新写入）。
        val serverExact = "2026-12-27T15:00:00.300Z"
        seedLocalRow(localBaseline)
        coEvery { api.cipher(cipherId) } returns CipherResponse(cipherId, serverExact)
        val bodySlot = mutableListOf<CipherRequest>()
        var calls = 0
        coEvery { api.updateCipher(any(), capture(bodySlot)) } answers {
            calls++
            if (calls == 1) throw httpError(409)
            CipherResponse(cipherId, "2026-12-27T15:00:00.400Z")
        }

        val result = service.flushPending(vaultId, server)

        assertThat(result.isSuccess).isTrue()
        assertThat(bodySlot).hasSize(2)
        assertThat(bodySlot[1].lastKnownRevisionDate).isEqualTo(serverExact)
        // 用户编辑的字段原样保留，没被远端任何字段覆盖。
        assertThat(bodySlot[1].name).isEqualTo("2.local-name")
        assertThat(bodySlot[1].login?.password).isEqualTo("2.local-pass")
        coVerify(exactly = 1) { pendingOpDao.remove(21L) }
        coVerify(exactly = 0) { pendingOpDao.incrementRetry(any()) }
    }

    @Test
    fun `409 且远端在他端确有更新版本_绝不盲推覆盖本地直接写远端`() = runTest {
        seedLocalRow(localBaseline)
        coEvery { api.cipher(cipherId) } returns CipherResponse(cipherId, "2026-12-27T15:01:00.000Z")
        coEvery { api.updateCipher(any(), any()) } throws httpError(409)

        val result = service.flushPending(vaultId, server)

        assertThat(result.isFailure).isTrue()
        // PUT 只尝试最初那一次，绝不在无 Base 时二次 PUT 盖掉他端字段。
        coVerify(exactly = 1) { api.updateCipher(any(), any()) }
        coVerify(exactly = 0) { pendingOpDao.remove(any()) }
        coVerify(exactly = 1) { pendingOpDao.incrementRetry(21L) }
    }

    @Test
    fun `重试次数已达上限后_不再额外发起拉取基线与重推`() = runTest {
        coEvery { pendingOpDao.listByVault(vaultId) } returns listOf(updateOp(retryCount = 3))
        seedLocalRow()
        coEvery { api.updateCipher(any(), any()) } throws httpError(409)
        coEvery { api.cipher(any()) } throws AssertionError("超限后不应再拉基线")

        val result = service.flushPending(vaultId, server)

        assertThat(result.isFailure).isTrue()
        coVerify(exactly = 0) { api.cipher(any()) }
        coVerify(exactly = 1) { api.updateCipher(any(), any()) }
        coVerify(exactly = 1) { pendingOpDao.incrementRetry(21L) }
    }

    @Test
    fun `普通 400 校验错误仍然按确定性失败弃单`() = runTest {
        seedLocalRow()
        coEvery { api.updateCipher(any(), any()) } throws httpError(400, """{"message":"Invalid type value"}""")

        service.flushPending(vaultId, server)

        coVerify(exactly = 1) { pendingOpDao.remove(21L) }
        coVerify(exactly = 0) { pendingOpDao.incrementRetry(any()) }
    }
}
