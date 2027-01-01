package io.vaultix.data.repository

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import io.vaultix.crypto.SecureBytes
import io.vaultix.crypto.SymmetricCryptoKey
import io.vaultix.data.bitwarden.auth.AuthSession
import io.vaultix.data.bitwarden.auth.BitwardenAuthRepository
import io.vaultix.data.bitwarden.sync.BitwardenSyncService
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
import io.vaultix.domain.UnlockResult
import io.vaultix.model.VaultKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 2026-12-27「全局门锁覆盖全部库」的两个接线点：
 *
 * 1. **Bitwarden 主密码解锁成功后自动补封房间信封**：旧实现只在新增库
 *    （`registerVaultRow` → `autoEnrollNewVault`）试过一次，解锁路径完全缺失；
 *    冷启动 / 首次登录后该库永远"待纳入"。现在 `doUnlock` 两条成功路径
 *    （本地解锁 / 完整登录）都在会话建立后调 `enrollJustAuthenticated`。
 * 2. **关掉最后一把门锁时同步清空范围镜像**：回退门锁（`rollbackLocks`）直接调
 *    repository 的禁用方法，旧写法只在控制器里清镜像 ⇒ 留下"房间被连带清掉、
 *    镜像还在"的漂移。
 */
class VaultRepositoryBitwardenEnrollTest {

    private val vaultId = "https://vault.example.com"
    private val email = "alice@example.com"
    private val password = "correct horse battery staple"

    private val vaultDao = mockk<VaultDao>()
    private val cipherDao = mockk<CipherDao>(relaxed = true)
    private val folderDao = mockk<FolderDao>(relaxed = true)
    private val organizationDao = mockk<OrganizationDao>(relaxed = true)
    private val collectionDao = mockk<CollectionDao>(relaxed = true)
    private val pendingOpDao = mockk<PendingOpDao>(relaxed = true)
    private val authRepository = mockk<BitwardenAuthRepository>(relaxed = true)
    private val syncService = mockk<BitwardenSyncService>(relaxed = true)
    private val credentials = mockk<SecureCredentialStore>(relaxed = true)
    private val localUnlockKeyStore = mockk<LocalUnlockKeyStore>(relaxed = true)
    private val houseKeyStore = mockk<HouseKeyStore>(relaxed = true)
    private val localUnlockEnrollment = mockk<LocalUnlockEnrollment>(relaxed = true)
    private val preferences = mockk<VaultixPreferences>(relaxed = true)

    private fun repo(): VaultRepositoryImpl = VaultRepositoryImpl(
        vaultDao = vaultDao,
        cipherDao = cipherDao,
        folderDao = folderDao,
        organizationDao = organizationDao,
        collectionDao = collectionDao,
        pendingOpDao = pendingOpDao,
        authRepository = authRepository,
        sessions = VaultSessionManager(KdbxSessionFlow()),
        syncService = syncService,
        credentials = credentials,
        localUnlockKeyStore = localUnlockKeyStore,
        houseKeyStore = houseKeyStore,
        localUnlockEnrollment = localUnlockEnrollment,
        preferences = preferences,
        kdbxSessions = KdbxSessionFlow(),
        kdbxFileSources = KdbxFileSourceResolver { null },
        kdbxFileCache = mockk(relaxed = true),
        kdbxVaultCleanup = mockk(relaxed = true),
        kdbxUriPermissionReleaser = mockk(relaxed = true),
    )

    private fun bitwardenRow() = VaultEntity(
        id = vaultId,
        kind = VaultKind.BITWARDEN.name,
        displayName = "Bitwarden",
        origin = vaultId,
        account = email,
        createdAt = 0L,
    )

    private fun freshKey() = SymmetricCryptoKey(
        ByteArray(32) { 0x11 },
        ByteArray(32) { 0x22 },
    )

    @Test
    fun `Bitwarden本地主密码解锁成功_顺手调用自动补封房间信封`() = runTest {
        coEvery { vaultDao.get(vaultId) } returns bitwardenRow()
        coEvery { authRepository.unlockWithMasterKey(vaultId, email, password) } returns freshKey()

        val outcome = repo().unlockVault(vaultId, password)

        assertEquals(UnlockResult.Success, outcome)
        // 补封必须走带房钥匙守卫的入口：房钥匙不在内存时会如实跳过，不写孤儿信封。
        coVerify(exactly = 1) {
            localUnlockEnrollment.enrollJustAuthenticated(
                vaultId,
                force = false,
                masterPasswordOf = any(),
            )
        }
    }

    @Test
    fun `Bitwarden完整登录成功_同样自动补封房间信封`() = runTest {
        coEvery { vaultDao.get(vaultId) } returns bitwardenRow()
        // 本地解不开 ⇒ 走完整登录（authRepository.login 返回登录结果）。
        coEvery { authRepository.unlockWithMasterKey(vaultId, email, password) } returns null
        val login = AuthSession(
            server = vaultId,
            email = email,
            accessToken = "token",
            refreshToken = "refresh",
            expiresIn = 3600,
            masterKey = SecureBytes.of(ByteArray(32) { 0x33 }),
        )
        coEvery { authRepository.login(vaultId, email, password, any(), any()) } returns Result.success(login)
        every { authRepository.unpackAccountKey(vaultId, any()) } returns Result.success(freshKey())

        val outcome = repo().unlockVault(vaultId, password)

        assertEquals(UnlockResult.Success, outcome)
        coVerify(exactly = 1) {
            localUnlockEnrollment.enrollJustAuthenticated(
                vaultId,
                force = false,
                masterPasswordOf = any(),
            )
        }
    }

    @Test
    fun `关掉最后一把门锁_范围镜像同步清空`() = runTest {
        // 另一把锁（PIN）也没有了 ⇒ 房间信封会被 HouseKeyStore 连带清掉，镜像必须归零。
        coEvery { houseKeyStore.hasAnyLock() } returns false
        coEvery { preferences.setQuickUnlockScope(emptySet()) } just Runs

        repo().disableFingerprintLock()

        coVerify(exactly = 1) { preferences.setQuickUnlockScope(emptySet()) }
    }

    @Test
    fun `另一把门锁还在_不动范围镜像`() = runTest {
        coEvery { houseKeyStore.hasAnyLock() } returns true

        repo().disablePinLock()

        coVerify(exactly = 0) { preferences.setQuickUnlockScope(any()) }
    }
}
