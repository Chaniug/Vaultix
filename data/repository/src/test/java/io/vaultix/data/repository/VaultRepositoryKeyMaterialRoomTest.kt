package io.vaultix.data.repository

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.vaultix.data.bitwarden.auth.BitwardenAuthRepository
import io.vaultix.data.bitwarden.sync.BitwardenSyncService
import io.vaultix.data.kdbx.Kdbx
import io.vaultix.data.kdbx.KdbxFileSource
import io.vaultix.data.kdbx.KdbxFileStat
import io.vaultix.data.kdbx.KdbxFileWriteResult
import io.vaultix.data.repository.kdbx.KdbxFileSourceResolver
import io.vaultix.database.dao.CipherDao
import io.vaultix.database.dao.CollectionDao
import io.vaultix.database.dao.FolderDao
import io.vaultix.database.dao.OrganizationDao
import io.vaultix.database.dao.PendingOpDao
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.VaultEntity
import io.vaultix.datastore.LocalUnlockKeyStore
import io.vaultix.datastore.SecureCredentialStore
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.LocalUnlockEnrollOutcome
import io.vaultix.domain.LocalUnlockPrepareOutcome
import io.vaultix.domain.RoomUnlockOutcome
import io.vaultix.model.VaultKind
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * `KV2` 钥匙坯房间端到端测试：用内存 map 当真房间信封存储，
 * 真实走 `LocalUnlockEnrollment` 封装与 `VaultRepositoryImpl` 开库。
 */
class VaultRepositoryKeyMaterialRoomTest {

    private val vaultId = "kv-room-test"
    private val password = "super-secret-master-9931"

    private val rooms = ConcurrentHashMap<String, ByteArray>()
    private val house = mockk<HouseKeyStore>(relaxed = true)
    private val kdbxSessionFlow = KdbxSessionFlow()
    private val sessions = VaultSessionManager(kdbxSessionFlow)
    private val vaultDao = mockk<VaultDao>(relaxed = true)
    private val preferences = mockk<VaultixPreferences>(relaxed = true)

    private var createdBytes: ByteArray? = null
    private val kdbxBytes: ByteArray
        get() = createdBytes ?: ByteArray(0)
    private val fileSource = mockk<KdbxFileSource>(relaxed = true)

    private lateinit var enrollment: LocalUnlockEnrollment
    private lateinit var repo: VaultRepositoryImpl

    @Before
    fun setUp() {
        rooms.clear()
        Kdbx.lockAll()
        val seedSource = mockk<KdbxFileSource>(relaxed = true)
        coEvery { seedSource.stat() } returns KdbxFileStat(versionToken = "seed")
        coEvery { seedSource.write(any(), any(), any(), any()) } answers {
            createdBytes = firstArg()
            KdbxFileWriteResult(versionToken = "seed")
        }
        runBlockingTestSeed(seedSource)
        coEvery { fileSource.read() } answers { kdbxBytes.copyOf() }
        coEvery { fileSource.stat() } returns KdbxFileStat(versionToken = "v1")
        coEvery {
            fileSource.write(any(), any(), any(), any())
        } returns KdbxFileWriteResult(versionToken = "v2")

        every { house.isUnlocked } returns true
        coEvery { house.hasAnyLock() } returns true
        coEvery { house.hasRoom(any()) } answers { rooms.containsKey(firstArg()) }
        coEvery { house.sealRoom(any(), any()) } answers {
            // 真 HouseKeyStore.sealRoom 返回前会清零入参 ⇒ 这里必须先存副本。
            rooms[firstArg()] = secondArg<ByteArray>().copyOf()
        }
        coEvery { house.openRoom(any()) } answers {
            val raw = rooms[firstArg()] ?: return@answers RoomOpen.NotEnrolled
            RoomOpen.Opened(raw.copyOf())
        }

        coEvery { vaultDao.get(vaultId) } returns VaultEntity(
            id = vaultId,
            kind = VaultKind.KDBX.name,
            displayName = "KDBX",
            origin = vaultId,
            account = null,
            createdAt = 0L,
        )
        every { preferences.kdbxKeyFileUri(vaultId) } returns flowOf(null)
        every { preferences.quickUnlockScope() } returns flowOf(emptySet())
        coEvery { preferences.setQuickUnlockScope(any()) } returns Unit

        val resolver = KdbxFileSourceResolver { origin -> if (origin == vaultId) fileSource else null }
        enrollment = LocalUnlockEnrollment(
            sessions = sessions,
            houseKeyStore = house,
            vaultDao = vaultDao,
            preferences = preferences,
            kdbxFileSources = resolver,
        )
        repo = VaultRepositoryImpl(
            vaultDao = vaultDao,
            cipherDao = mockk<CipherDao>(relaxed = true),
            folderDao = mockk<FolderDao>(relaxed = true),
            organizationDao = mockk<OrganizationDao>(relaxed = true),
            collectionDao = mockk<CollectionDao>(relaxed = true),
            pendingOpDao = mockk<PendingOpDao>(relaxed = true),
            authRepository = mockk<BitwardenAuthRepository>(relaxed = true),
            sessions = sessions,
            syncService = mockk<BitwardenSyncService>(relaxed = true),
            credentials = mockk<SecureCredentialStore>(relaxed = true),
            localUnlockKeyStore = mockk<LocalUnlockKeyStore>(relaxed = true),
            houseKeyStore = house,
            localUnlockEnrollment = enrollment,
            preferences = preferences,
            kdbxSessions = kdbxSessionFlow,
            kdbxFileSources = resolver,
            kdbxFileCache = mockk(relaxed = true),
            kdbxVaultCleanup = mockk(relaxed = true),
            kdbxUriPermissionReleaser = mockk(relaxed = true),
        )
    }

    private fun runBlockingTestSeed(seedSource: KdbxFileSource) {
        kotlinx.coroutines.runBlocking {
            Kdbx.createVault(vaultId, seedSource, "测试 KDBX", password).getOrThrow()
            Kdbx.lock(vaultId)
        }
    }

    @After
    fun tearDown() {
        Kdbx.lockAll()
        rooms.clear()
    }

    @Test
    fun `新封KDBX信封不再含主密码且能直接快解`() = runTest {
        val outcomes = enrollment.prepareForVaults(listOf(vaultId)) { password }
        assertTrue(outcomes[vaultId] is LocalUnlockPrepareOutcome.Ready)
        val prepared = listOf((outcomes[vaultId] as LocalUnlockPrepareOutcome.Ready).prepared)
        val sealed = enrollment.sealRoomsForVaults(prepared)

        assertTrue(sealed[vaultId] is LocalUnlockEnrollOutcome.Enrolled)
        val raw = rooms[vaultId]!!
        assertTrue(KdbxRoomPayload.isKeyMaterialPayload(raw))
        assertFalse("信封字节里绝不能出现主密码明文", String(raw, StandardCharsets.ISO_8859_1).contains(password))
        assertFalse("只封信封不该把库打开进内存", Kdbx.isUnlocked(vaultId))

        assertTrue(repo.unlockVaultFromRoom(vaultId) is RoomUnlockOutcome.Opened)
        assertTrue(Kdbx.isUnlocked(vaultId))
    }

    @Test
    fun `旧密码信封首次打开后自动升级为不含主密码的KV2`() = runTest {
        val legacy = KdbxUnlockPayload.encode(password, null)
        rooms[vaultId] = legacy

        assertTrue(repo.unlockVaultFromRoom(vaultId) is RoomUnlockOutcome.Opened)
        val upgraded = rooms[vaultId]!!
        assertTrue("旧信封必须已原地升级成 KV2", KdbxRoomPayload.isKeyMaterialPayload(upgraded))
        assertFalse(String(upgraded, StandardCharsets.ISO_8859_1).contains(password))

        // 第二次走升级后的 KV2（此刻加速器为空 ⇒ 开完自动回填）再锁再开，验证闭环稳定。
        Kdbx.lock(vaultId)
        assertFalse(Kdbx.isUnlocked(vaultId))
        assertTrue(repo.unlockVaultFromRoom(vaultId) is RoomUnlockOutcome.Opened)
        val secondRaw = rooms[vaultId]!!
        val decoded = KdbxRoomPayload.decode(secondRaw) as KdbxRoomPayload.Decode.Ok
        assertNotNull("第二次 KV2 开库后应已回填加速器", decoded.transformedKey)

        Kdbx.lock(vaultId)
        assertTrue("第三次直接命中加速器秒开", repo.unlockVaultFromRoom(vaultId) is RoomUnlockOutcome.Opened)
    }
}
