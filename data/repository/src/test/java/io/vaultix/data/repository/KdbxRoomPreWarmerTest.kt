/*
 * Vaultix — data:repository (test)
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.data.repository

import dagger.Lazy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.data.kdbx.Kdbx
import io.vaultix.data.kdbx.KdbxFileSource
import io.vaultix.data.kdbx.KdbxFileStat
import io.vaultix.data.kdbx.KdbxFileWriteResult
import io.vaultix.data.kdbx.KdbxKeyMaterial
import io.vaultix.data.repository.kdbx.KdbxFileSourceResolver
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.VaultEntity
import io.vaultix.model.VaultKind
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KdbxRoomPreWarmerTest {

    private val kId = "warm-kdbx-1"
    private val bwId = "warm-bw-1"
    private val password = "warm-pass-123"

    @After
    fun tearDown() {
        Kdbx.lockAll()
    }

    @Test
    fun `无加速器的KDBX信封先补加速器再预开内存会话_Bitwarden库不预开`() = runBlocking {
        val source = MemSource()
        Kdbx.createVault(kId, source, "预热库", password).getOrThrow()
        Kdbx.lockAll()
        val material = KdbxKeyMaterial.verify(source, password)!!

        var envelope = KdbxRoomPayload.encode(material.compositeKey)
        val sealed = mutableListOf<ByteArray>()
        val house = mockk<HouseKeyStore>()
        every { house.isUnlocked } returns true
        coEvery { house.roomVaultIds() } returns listOf(kId, bwId)
        coEvery { house.openRoom(kId) } answers { RoomOpen.Opened(envelope.copyOf()) }
        coEvery { house.sealRoom(eq(kId), any()) } answers {
            val bytes = secondArg<ByteArray>()
            envelope = bytes.copyOf()
            sealed += bytes
            Unit
        }

        val dao = mockk<VaultDao>()
        coEvery { dao.get(kId) } returns row(kId, VaultKind.KDBX)
        coEvery { dao.get(bwId) } returns row(bwId, VaultKind.BITWARDEN)
        val resolver = KdbxFileSourceResolver { source }
        val warmer = KdbxRoomPreWarmer(
            houseKeyStore = house,
            kdbxSessions = mockk(relaxed = true),
            vaultDao = dao,
            kdbxFileSources = Lazy { resolver },
        )

        val openedCount = warmer.preWarmPassNow()

        assertEquals("应预开出 1 个 KDBX 会话", 1, openedCount)
        assertTrue("预开后 KDBX 会话已在内存（切过去即 AlreadyUnlocked）", Kdbx.isUnlocked(kId))
        assertTrue("缺加速器时应把新盐加速器回填进信封", sealed.isNotEmpty())
        val decoded = KdbxRoomPayload.decode(envelope) as KdbxRoomPayload.Decode.Ok
        assertNotNull(decoded.transformedKey)
        assertTrue(decoded.kdfDigest!!.contentEquals(KdbxKeyMaterial.kdfDigestOf(source.read())))
    }

    @Test
    fun `房钥匙不在内存时预热器绝不开库`() = runBlocking {
        val house = mockk<HouseKeyStore>()
        every { house.isUnlocked } returns false
        val warmer = KdbxRoomPreWarmer(
            houseKeyStore = house,
            kdbxSessions = mockk(relaxed = true),
            vaultDao = mockk(relaxed = true),
            kdbxFileSources = Lazy { KdbxFileSourceResolver { null } },
        )

        assertEquals(0, warmer.preWarmPassNow())
        coVerify(exactly = 0) { house.openRoom(any()) }
    }

    @Test
    fun `预热途中真锁_刚补完加速器或开好会话也绝不残留`() = runBlocking {
        val source = MemSource()
        Kdbx.createVault(kId, source, "预热库", password).getOrThrow()
        Kdbx.lockAll()
        val material = KdbxKeyMaterial.verify(source, password)!!

        var houseReady = true
        var envelope = KdbxRoomPayload.encode(material.compositeKey)
        val house = mockk<HouseKeyStore>()
        every { house.isUnlocked } answers { houseReady }
        coEvery { house.roomVaultIds() } returns listOf(kId)
        coEvery { house.openRoom(kId) } answers { RoomOpen.Opened(envelope.copyOf()) }
        coEvery { house.sealRoom(eq(kId), any()) } answers {
            envelope = secondArg<ByteArray>().copyOf()
            // 模拟刚好在信封回填这一刻发生了真锁。
            houseReady = false
            Unit
        }

        val dao = mockk<VaultDao>()
        coEvery { dao.get(kId) } returns row(kId, VaultKind.KDBX)
        val warmer = KdbxRoomPreWarmer(
            houseKeyStore = house,
            kdbxSessions = mockk(relaxed = true),
            vaultDao = dao,
            kdbxFileSources = Lazy { KdbxFileSourceResolver { source } },
        )

        val count = warmer.preWarmPassNow()

        assertEquals(0, count)
        assertFalse("预热途中真锁后绝不能残留预开的 KDBX 会话", Kdbx.isUnlocked(kId))
    }

    @Test
    fun `房钥匙恢复流变true自动触发预开_Never后台恢复不经解锁页也覆盖`() = runBlocking {
        val source = MemSource()
        Kdbx.createVault(kId, source, "预热库", password).getOrThrow()
        Kdbx.lockAll()
        val material = KdbxKeyMaterial.verify(source, password)!!
        val envelope = KdbxRoomPayload.encode(material.compositeKey)

        val unlockedFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
        val house = mockk<HouseKeyStore>()
        every { house.isUnlockedFlow } returns unlockedFlow
        every { house.isUnlocked } answers { unlockedFlow.value }
        coEvery { house.roomVaultIds() } returns listOf(kId)
        coEvery { house.openRoom(kId) } returns RoomOpen.Opened(envelope.copyOf())
        coEvery { house.sealRoom(eq(kId), any()) } returns Unit
        val dao = mockk<VaultDao>()
        coEvery { dao.get(kId) } returns row(kId, VaultKind.KDBX)

        val testScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
        )
        try {
            val warmer = KdbxRoomPreWarmer(
                houseKeyStore = house,
                kdbxSessions = mockk(relaxed = true),
                vaultDao = dao,
                kdbxFileSources = Lazy { KdbxFileSourceResolver { source } },
            )
            warmer.scopeOverride = testScope
            warmer.initialDelayMs = 0L
            warmer.startObservingHouseKey()
            // 幂等重复启动也不应叠加订阅
            warmer.startObservingHouseKey()

            kotlinx.coroutines.delay(200)
            coVerify(exactly = 0) { house.openRoom(any()) }

            // 模拟 Never 后台恢复完成：不经 UnlockViewModel 回调也应触发一轮预开
            unlockedFlow.value = true
            kotlinx.coroutines.withTimeout(60_000L) {
                while (!Kdbx.isUnlocked(kId)) kotlinx.coroutines.delay(50)
            }
            assertTrue("Never 后台恢复后应自动预开 KDBX 房间", Kdbx.isUnlocked(kId))
        } finally {
            testScope.cancel()
        }
    }

    private fun row(id: String, kind: VaultKind) = VaultEntity(
        id = id,
        kind = kind.name,
        displayName = id,
        origin = id,
        account = null,
        createdAt = 0L,
    )

    private class MemSource : KdbxFileSource {
        private var content: ByteArray? = null

        override suspend fun stat(): KdbxFileStat = KdbxFileStat(
            versionToken = "v1",
            sizeBytes = (content?.size ?: 0).toLong(),
            remoteId = "mem",
            displayName = "w.kdbx",
        )

        override suspend fun read(): ByteArray = content ?: error("no bytes")

        override suspend fun write(
            bytes: ByteArray,
            expectedVersion: String?,
            force: Boolean,
            failIfExists: Boolean,
        ): KdbxFileWriteResult {
            content = bytes.copyOf()
            return KdbxFileWriteResult(versionToken = "v1", sizeBytes = bytes.size.toLong(), remoteId = "mem")
        }

        override suspend fun testConnection(): Result<Unit> = Result.success(Unit)
    }
}
