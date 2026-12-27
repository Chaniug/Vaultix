package io.vaultix.data.repository.kdbx

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.coVerify
import io.vaultix.data.kdbx.Kdbx
import io.vaultix.data.kdbx.KdbxFileSource
import io.vaultix.data.kdbx.KdbxFileStat
import io.vaultix.data.kdbx.KdbxFileWriteResult
import io.vaultix.data.repository.KdbxSessionFlow
import io.vaultix.data.repository.VaultSessionManager
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.VaultEntity
import io.vaultix.domain.KdbxSyncReport
import io.vaultix.model.VaultItem
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 验证「本地有未推改动 ≠ 冲突」与「远端仅 eTag 变明文未变 ⇒ 先推本地不报冲突」。 */
class KdbxSyncPullFakeConflictTest {

    @After
    fun tearDown() {
        Kdbx.lockAll()
    }

    @Test
    fun `pull在本地有未推改动时先走sync先推而不直接返回Conflict`() = runTest {
        val coordinator = mockk<KdbxCloudSyncCoordinator>(relaxed = true)
        val dao = mockk<VaultDao>(relaxed = true)
        coEvery { coordinator.hasUnsyncedLocalEdits(VAULT_ID) } returns true
        coEvery { coordinator.sync(VAULT_ID, true) } returns KdbxSyncResult.Uploaded("new-tag")
        val repo = KdbxSyncRepositoryImpl(
            coordinator = coordinator,
            vaultDao = dao,
            kdbxSessions = mockk<KdbxSessionFlow>(relaxed = true),
            sessions = mockk<VaultSessionManager>(relaxed = true),
        )

        val report = repo.pull(VAULT_ID)

        assertTrue("先推成功应返回 Uploaded 而非 Conflict：$report", report is KdbxSyncReport.Uploaded)
        assertFalse(report is KdbxSyncReport.Conflict)
        coVerify(exactly = 1) { coordinator.sync(VAULT_ID, true) }
    }

    @Test
    fun `远端仅eTag变化明文等于基线_本地新增一条后sync自动条件写推本地`() = runTest {
        val origin = "onedrive:acct:drv:item"
        val vaultDao = mockk<VaultDao>(relaxed = true)
        val row = VaultEntity(
            id = VAULT_ID,
            kind = "KDBX",
            displayName = "云库",
            origin = origin,
            account = null,
            revisionDate = null,
            createdAt = 0L,
            syncStatus = KdbxSyncStatus.REMOTE_CHANGED.name,
            remoteVersionToken = "etag-t1",
        )
        coEvery { vaultDao.get(VAULT_ID) } returns row

        val source = CloudSource()
        Kdbx.createVault(VAULT_ID, source, "云库", PASSWORD).getOrThrow()
        source.writes.clear()
        // 建立与当前远端文件对应的基线指纹（明文 == 基线）。
        Kdbx.rebaseBaselineOnSession(VAULT_ID)

        // 远端 eTag 变成 etag-t2（元数据假阳性），但远端字节内容仍是原来的那一版（未变）；
        // 本机此时新增了一条密码（本地未推改动）。
        source.remoteTag = "etag-t2"
        Kdbx.rebaseBaselineOnSession(VAULT_ID)
        Kdbx.createItem(
            VAULT_ID, folderId = null,
            item = VaultItem(id = "", title = "手机刚加的条目", password = "new-pw"),
        ).getOrThrow()

        val orchestrator = KdbxSyncOrchestrator(vaultDao = vaultDao) { origin2 ->
            if (origin2 == origin) source else null
        }
        val outcome = orchestrator.sync(VAULT_ID, origin, localChangedSinceLastSync = true)

        assertTrue("远端明文未变时应自动推本地成功而非报冲突：$outcome", outcome is SyncOutcome.Uploaded)
        assertFalse(outcome is SyncOutcome.NeedsUserDecision)
        assertEquals("etag-t2", source.lastWriteExpectedVersion)
        // 硬核验证：推上云端的字节清空内存重新解锁后，能真实读回手机刚加的那条新条目。
        assertTrue(source.writes.isNotEmpty())
        Kdbx.lock(VAULT_ID)
        Kdbx.unlock(VAULT_ID, source, PASSWORD).getOrThrow()
        assertTrue(Kdbx.contentOf(VAULT_ID)!!.items.any { it.title == "手机刚加的条目" })
    }

    private class CloudSource : KdbxFileSource {
        var remoteTag = "etag-t1"
        private var contentBytes: ByteArray? = null
        val writes = mutableListOf<ByteArray>()
        var lastWriteExpectedVersion: String? = null

        override val isRemote: Boolean get() = true

        override suspend fun stat(): KdbxFileStat = KdbxFileStat(
            versionToken = remoteTag,
            sizeBytes = (contentBytes?.size ?: 0).toLong(),
            remoteId = "item",
            displayName = "cloud.kdbx",
        )

        override suspend fun read(): ByteArray = contentBytes ?: error("no bytes")
        override suspend fun readRemoteCurrent(): ByteArray = contentBytes ?: error("no bytes")

        override suspend fun write(
            bytes: ByteArray,
            expectedVersion: String?,
            force: Boolean,
            failIfExists: Boolean,
        ): KdbxFileWriteResult {
            lastWriteExpectedVersion = expectedVersion
            if (!force && expectedVersion != null && expectedVersion != remoteTag) {
                throw io.vaultix.data.kdbx.KdbxFileConflictException(remoteTag, "412")
            }
            contentBytes = bytes.copyOf()
            remoteTag = "etag-after-write"
            writes += bytes
            return KdbxFileWriteResult(versionToken = remoteTag, sizeBytes = bytes.size.toLong(), remoteId = "item")
        }

        override suspend fun testConnection(): Result<Unit> = Result.success(Unit)
    }

    private companion object {
        const val VAULT_ID = "vault-kdbx-fake-conflict"
        const val PASSWORD = "correct horse battery staple"
    }
}
