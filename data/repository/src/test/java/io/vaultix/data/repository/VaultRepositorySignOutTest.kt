package io.vaultix.data.repository

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import io.vaultix.crypto.SymmetricCryptoKey
import io.vaultix.data.bitwarden.auth.BitwardenAuthRepository
import io.vaultix.data.bitwarden.sync.BitwardenSyncService
import io.vaultix.data.repository.kdbx.KdbxFileSourceResolver
import io.vaultix.database.dao.CipherDao
import io.vaultix.database.dao.FolderDao
import io.vaultix.database.dao.PendingOpDao
import io.vaultix.database.dao.VaultDao
import io.vaultix.datastore.LocalUnlockKeyStore
import io.vaultix.datastore.SecureCredentialStore
import io.vaultix.datastore.VaultixPreferences
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * 「退出数据库」流程（`.ai/ISSUES.md` #60 第 3 步）：
 * 清会话 + 清本地缓存（快速解锁凭据 / token / 待推送队列 / 密文条目与文件夹
 * / 同步基线），**保留 vault 行**（与 [VaultRepositoryImpl.removeVault] 的差别）。
 *
 * ⚠️ 断言刻意逐条覆盖「清什么」与「**不清**什么」：
 * 这一条最容易出的错是「顺手把 vault 行也删了」——那会把「退出数据库」变成
 * 「移除库」，用户的库会从列表里消失（数据还在服务端，但用户以为丢了）。
 */
class VaultRepositorySignOutTest {

    /**
     * 来源解析：本测试只走 Bitwarden 路径，KDBX 来源一律返回 null。
     *
     * ⚠️ 用真的 SAM 实例而不是 `mockk`：`KdbxFileSourceResolver` 是 fun interface
     * **且带一个默认方法**（`readBytes`），mock 掉会连默认实现一起抹掉。
     */
    private val kdbxFileSources = KdbxFileSourceResolver { null }
    private val vaultDao = mockk<VaultDao>(relaxed = true)
    private val cipherDao = mockk<CipherDao>(relaxed = true)
    private val folderDao = mockk<FolderDao>(relaxed = true)
    private val pendingOpDao = mockk<PendingOpDao>(relaxed = true)
    private val authRepository = mockk<BitwardenAuthRepository>()
    private val syncService = mockk<BitwardenSyncService>()
    private val credentials = mockk<SecureCredentialStore>(relaxed = true)
    private val localUnlockKeyStore = mockk<LocalUnlockKeyStore>(relaxed = true)
    /** 房子化：退出数据库顺手删该库的房间信封（门锁是全局的，不动）。 */
    private val houseKeyStore = mockk<HouseKeyStore>(relaxed = true)
    private val localUnlockEnrollment = mockk<LocalUnlockEnrollment>(relaxed = true)
    private val preferences = mockk<VaultixPreferences>(relaxed = true)
    /**
     * 远端库文件的**本地缓存**（批次 B1，2026-09-30）。
     *
     * 「退出数据库」的用户语义包含「清掉本地那份副本」⇒ 缓存条目必须一并删除
     * （虽然只是一份密文，但"退了还在"与预期相反）。
     */
    private val kdbxFileCache = mockk<io.vaultix.data.repository.kdbx.KdbxFileCache>(relaxed = true)

    /** 2027-01-01：signOut 的 KDBX 收尾清理与 SAF 授权释放（本测试不关心，relaxed 即可）。 */
    private val kdbxVaultCleanup = mockk<io.vaultix.data.repository.kdbx.KdbxVaultCleanup>(relaxed = true)
    private val kdbxUriPermissionReleaser =
        mockk<io.vaultix.data.repository.kdbx.KdbxUriPermissionReleaser>(relaxed = true)

    /** 断言「按 `origin` 清缓存」用的假 origin（缓存键就是它）。 */
    private val kdbxOrigin = "webdav:cred-1:https://dav.example.com/valkjin.kdbx"
    private val sessions = VaultSessionManager(KdbxSessionFlow())
    private lateinit var repo: VaultRepositoryImpl

    private val vaultId = "https://vault.example.com"

    @Before
    fun setUp() {
        repo = VaultRepositoryImpl(
            vaultDao = vaultDao,
            cipherDao = cipherDao,
            folderDao = folderDao,
            // 组织 / 集合（v4，2026-10-21）：signOut 会清这两张表；本测试不关心，
            // 用 relaxed mock（不 relaxed 的话 clearVault 未打桩会抛 MockKException）。
            organizationDao = io.mockk.mockk(relaxed = true),
            collectionDao = io.mockk.mockk(relaxed = true),
            pendingOpDao = pendingOpDao,
            authRepository = authRepository,
            sessions = sessions,
            syncService = syncService,
            credentials = credentials,
            localUnlockKeyStore = localUnlockKeyStore,
            houseKeyStore = houseKeyStore,
            localUnlockEnrollment = localUnlockEnrollment,
            preferences = preferences,
            kdbxSessions = KdbxSessionFlow(),
            kdbxFileSources = kdbxFileSources,
            // 批次 B1（2026-09-30）：远端库文件的本地缓存。本测试断言它被清（见下方用例）。
            kdbxFileCache = kdbxFileCache,
            kdbxVaultCleanup = kdbxVaultCleanup,
            kdbxUriPermissionReleaser = kdbxUriPermissionReleaser,
        )
        coEvery { credentials.remove(any()) } returns Unit
        coEvery { credentials.getString(any()) } returns null
        // 批次 B1：清缓存要按 origin ⇒ 给 vault 行一个真的 origin（否则会走"静默跳过"）。
        val row = mockk<io.vaultix.database.entity.VaultEntity>(relaxed = true)
        io.mockk.every { row.origin } returns kdbxOrigin
        coEvery { vaultDao.get(vaultId) } returns row
        // removeRoomEnvelope 读范围镜像（空集 ⇒ 不会走到 setQuickUnlockScope）。
        io.mockk.every { preferences.quickUnlockScope() } returns flowOf(emptySet())
        coEvery { preferences.setKdbxKeyFileUri(any(), any()) } returns Unit
        // `logout` 是非挂起函数（只清内存/加密存储），故用 every 而非 coEvery（见 ISSUES #11）
        io.mockk.every { authRepository.logout(any()) } returns Unit
    }

    @Test
    fun signOut_clearsSessionAndLocalCache_butKeepsVaultRow() = runTest {
        sessions.unlock(vaultId, SymmetricCryptoKey.random())

        repo.signOut(vaultId)

        // 1) 内存会话清零：退出后任何解密入口都拿不到密钥
        assertNull(sessions.keyOf(vaultId))
        // 1c) 该库的房间信封删除（房子化：门锁是全局的，退出单库不动门锁）
        // ⚠️ 信封删除已下沉到 `LocalUnlockEnrollment.removeRoom`（本测试里是 mock）；
        //    `houseKeyStore` 那一步由 `LocalUnlockEnrollmentTest` 单独守。
        // 清理前 + 收尾时各删一次房间（幂等双清，防止长清理窗口内被并发补封重封）。
        coVerify(exactly = 2) { localUnlockEnrollment.removeRoom(vaultId) }
        // 2) 认证凭据清除（token / refresh / protected key / host→server 登记）
        verify(exactly = 1) { authRepository.logout(vaultId) }
        // 3) 本地缓存四件套：待推送队列 / 密文条目 / 文件夹 / 同步基线
        coVerify(exactly = 1) { pendingOpDao.clearVault(vaultId) }
        coVerify(exactly = 1) { cipherDao.clearVault(vaultId) }
        coVerify(exactly = 1) { folderDao.clearVault(vaultId) }
        coVerify(exactly = 1) { vaultDao.updateRevision(vaultId, null) }
        // 4) ★ vault 行**必须保留**（这是「退出」与「移除库」的唯一区别）
        coVerify(exactly = 0) { vaultDao.delete(any()) }
        // 5) **远端库文件的本地缓存一并清**（批次 B1）——按 origin 删条目。
        //    ⚠️ 这条变红 = 「退出登录」后本地还留着一份 kdbx 副本（与用户预期相反）。
        coVerify(exactly = 1) { kdbxFileCache.remove(kdbxOrigin) }
    }

    @Test
    fun signOut_keepsVaultRowForUnknownVault() = runTest {
        // 未知库退出不抛错，且同样不删行（幂等）
        repo.signOut(vaultId)
        coVerify(exactly = 0) { vaultDao.delete(any()) }
    }
}
