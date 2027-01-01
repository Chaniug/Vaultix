package io.vaultix.data.repository

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * 移除库（本地删除）流程：
 * 清内存会话 → 快速解锁痕迹清理 → 待推送队列清空（先于删行，防止同服务器
 * 重加账号后旧队列误推）→ vault 行删除（ciphers/folders 走外键级联）。
 */
class VaultRepositoryRemoveTest {

    private val vaultDao = mockk<VaultDao>()
    private val cipherDao = mockk<CipherDao>(relaxed = true)
    private val folderDao = mockk<FolderDao>(relaxed = true)
    private val pendingOpDao = mockk<PendingOpDao>()
    private val authRepository = mockk<BitwardenAuthRepository>()
    private val syncService = mockk<BitwardenSyncService>()
    private val credentials = mockk<SecureCredentialStore>()
    private val localUnlockKeyStore = mockk<LocalUnlockKeyStore>()
    /** 房子化：移除库顺手删该库的房间信封（门锁是全局的，不动）。 */
    private val houseKeyStore = mockk<HouseKeyStore>(relaxed = true)
    private val localUnlockEnrollment = mockk<LocalUnlockEnrollment>(relaxed = true)
    private val preferences = mockk<VaultixPreferences>()
    /**
     * 来源解析：本测试只走 Bitwarden 路径，KDBX 来源一律返回 null。
     *
     * ⚠️ 用真的 SAM 实例而不是 `mockk`：`KdbxFileSourceResolver` 是 fun interface
     * **且带一个默认方法**（`readBytes`），mock 掉会连默认实现一起抹掉 ——
     * "没打桩的调用静默返回 null"这种失败就混进来了。
     */
    private val kdbxFileSources = KdbxFileSourceResolver { null }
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
            // 批次 B1：远端库文件的本地缓存（`removeVault` 会按 origin 清它）。
            // 本测试的 `vaultDao.get` 未打桩 ⇒ 走「取不到 origin 则静默跳过」分支；
            // 断言它真被清在 `VaultRepositorySignOutTest`（那里给了真的 origin）。
            kdbxFileCache = io.mockk.mockk(relaxed = true),
            kdbxVaultCleanup = io.mockk.mockk(relaxed = true),
            kdbxUriPermissionReleaser = io.mockk.mockk(relaxed = true),
        )
        // removeRoomEnvelope 读范围镜像（空集 ⇒ 不会走到 setQuickUnlockScope）。
        io.mockk.every { preferences.quickUnlockScope() } returns flowOf(emptySet())
        io.mockk.every { preferences.defaultVaultId } returns flowOf(null)
        io.mockk.every { preferences.activeVaultId } returns flowOf(null)
        io.mockk.every { authRepository.logout(any()) } returns Unit
        coEvery { pendingOpDao.clearVault(vaultId) } returns Unit
        coEvery { vaultDao.delete(vaultId) } returns Unit
    }

    @Test
    fun removeVault_locksSession_clearsQueueThenDeletesRow() = runTest {
        sessions.unlock(vaultId, SymmetricCryptoKey.random())

        repo.removeVault(vaultId)

        // 内存会话已清零：移除后任何解密入口都拿不到密钥
        assertNull(sessions.keyOf(vaultId))
        // 该库的房间信封删除（房子化：门锁是全局的，移除单库不动门锁）。
        // ⚠️ 验证的是**转发目标**而不是 `houseKeyStore`：信封与范围镜像的删除
        //   已下沉到 `LocalUnlockEnrollment.removeRoom`（本测试里它是 mock），
        //   `houseKeyStore` 那一步在 `LocalUnlockEnrollmentTest` 里单独守。
        // 删前 + 删行后各清一次（双清兜底防并发补封在删除窗口内重封出孤儿信封）。
        coVerify(exactly = 2) { localUnlockEnrollment.removeRoom(vaultId) }
        // 凭据与 host→server 登记一并清除（防残留会话被后续请求复用）
        io.mockk.verify(exactly = 1) { authRepository.logout(vaultId) }
        // 队列清理先于删行（同服务器重加账号时不允许残留旧离线改动）
        coVerifyOrder {
            pendingOpDao.clearVault(vaultId)
            vaultDao.delete(vaultId)
        }
    }

    @Test
    fun removeVault_isIdempotentForUnknownVault() = runTest {
        // 未知库删除不抛错（列表已无该行时再次触发也无害）
        repo.removeVault(vaultId)
        coVerify(exactly = 1) { vaultDao.delete(vaultId) }
    }
}
