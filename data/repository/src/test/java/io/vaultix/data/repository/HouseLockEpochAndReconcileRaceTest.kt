package io.vaultix.data.repository

import java.util.Base64
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.crypto.PinKeyWrapper
import io.vaultix.crypto.PinUnwrapResult
import io.vaultix.crypto.VaultixCrypto
import io.vaultix.data.repository.kdbx.KdbxFileSourceResolver
import io.vaultix.datastore.SecureCredentialStore
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.VaultEntity
import io.vaultix.model.VaultKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

/**
 * 统一门锁竞态防护门禁（2026-12-27 审计 R1 / R6 / R7）：
 * 钉死「解锁在途遇真锁不得锁后复活」「补封失败不丢暂存钥匙坯」「已删库不重封幽灵信封」「旧升级不抹加速器」。
 */
class HouseLockEpochAndReconcileRaceTest {

    private val storeMap = ConcurrentHashMap<String, String>()
    private val credentials = mockk<SecureCredentialStore>()
    private val localUnlockKeyStore = mockk<io.vaultix.datastore.LocalUnlockKeyStore>(relaxed = true)
    private val pinKeyWrapper = mockk<PinKeyWrapper>()
    private val crypto = VaultixCrypto(Dispatchers.Unconfined)

    /** 测试钩子：模拟 Argon2 解包期间外部发生了真锁（如超时锁 / 用户手动锁）。 */
    private var duringUnwrap: (() -> Unit)? = null
    private lateinit var house: HouseKeyStore

    @Before
    fun setUp() {
        storeMap.clear()
        duringUnwrap = null
        every { credentials.putString(any(), any()) } answers { storeMap[firstArg()] = secondArg() }
        every { credentials.putStringDurable(any(), any()) } answers {
            storeMap[firstArg()] = secondArg()
            true
        }
        every { credentials.getString(any()) } answers { storeMap[firstArg()] }
        every { credentials.remove(any()) } answers { storeMap.remove(firstArg<String>()) }
        every { credentials.keysWithPrefix(any()) } answers {
            storeMap.keys.filter { it.startsWith(firstArg<String>()) }.toList()
        }
        every { pinKeyWrapper.wrap(any(), any()) } answers {
            "PENV:${firstArg<String>()}:" + Base64.getEncoder().encodeToString(secondArg<ByteArray>().copyOf())
        }
        every { pinKeyWrapper.unwrap(any(), any()) } answers {
            duringUnwrap?.invoke()
            val parts = secondArg<String>().split(":", limit = 3)
            if (parts.size != 3 || parts[0] != "PENV" || parts[1] != firstArg<String>()) {
                PinUnwrapResult.WrongPin
            } else {
                PinUnwrapResult.Opened(Base64.getDecoder().decode(parts[2]))
            }
        }
        house = HouseKeyStore(credentials, localUnlockKeyStore, pinKeyWrapper, crypto)
    }

    @Test
    fun `对照组_PIN解锁期间无真锁_正常收编房钥匙`() = runTest {
        assertEquals(LockEnrollResult.Enrolled, house.enrollPinLock("482915"))
        house.lock()
        assertEquals(PinOpen.Opened, house.openWithPin("482915"))
        assertTrue(house.isUnlocked)
    }

    @Test
    fun `R1_PIN解包在途发生真锁_迟到的房钥匙绝不复活回内存`() = runTest {
        assertEquals(LockEnrollResult.Enrolled, house.enrollPinLock("482915"))
        house.lock()
        duringUnwrap = { house.lock() }

        val result = house.openWithPin("482915")

        assertFalse("锁库后迟到的房钥匙绝不能再置为已解锁", house.isUnlocked)
        assertNotEquals(PinOpen.Opened, result)
    }

    @Test
    fun `R1_密码门锁解包在途发生真锁_房钥匙同样不复活`() = runTest {
        assertEquals(PassEnrollResult.Enrolled, house.passLock.enroll("Alpha2026pass"))
        house.lock()
        duringUnwrap = { house.lock() }

        val result = house.passLock.open("Alpha2026pass")

        assertFalse(house.isUnlocked)
        assertNotEquals(PinOpen.Opened, result)
    }

    @Test
    fun `R7_补封sealRoom失败时暂存钥匙坯不丢不清零_下次真成功才移除`() = runTest {
        val houseMock = mockk<HouseKeyStore>(relaxed = true)
        val pendingStore = PendingKeyMaterialStore()
        every { houseMock.isUnlocked } returns true
        every { houseMock.pendingMaterials } returns pendingStore
        coEvery { houseMock.hasRoom("k1") } returns false

        var failSeal = true
        coEvery { houseMock.sealRoom(any(), any()) } answers {
            if (failSeal) error("simulated lock between openRoom and seal") else Unit
        }

        val vaultDao = mockk<VaultDao>()
        val row = VaultEntity(
            id = "k1", kind = VaultKind.KDBX.name, displayName = "k1", origin = "k1", account = null, createdAt = 0L,
        )
        coEvery { vaultDao.observeAll() } returns flowOf(listOf(row))
        coEvery { vaultDao.get("k1") } returns row

        val reconciler = RoomReconciler(
            houseMock, mockk(relaxed = true), vaultDao, mockk(relaxed = true),
        )
        pendingStore.put("k1", ByteArray(32) { 0x6B }, null, null)

        reconciler.reconcileOnce()
        assertEquals("seal 失败时暂存绝不能被 take 掉", 1, pendingStore.size)
        val stillIntact = pendingStore.peek("k1")!!.encodeRoom { bytes, _, _ ->
            bytes.all { (it.toInt() and 0xFF) == 0x6B }
        }
        assertTrue("失败时暂存字节也不应被清零", stillIntact)

        failSeal = false
        reconciler.reconcileOnce()
        assertEquals("真正落盘成功后暂存才被移除", 0, pendingStore.size)
    }

    @Test
    fun `R6_库行在补封前已被删除_补封器绝不重封幽灵信封`() = runTest {
        val houseMock = mockk<HouseKeyStore>(relaxed = true)
        val pendingStore = PendingKeyMaterialStore()
        every { houseMock.isUnlocked } returns true
        every { houseMock.pendingMaterials } returns pendingStore
        coEvery { houseMock.hasRoom("gone") } returns false

        val vaultDao = mockk<VaultDao>()
        val staleRow = VaultEntity(
            id = "gone", kind = VaultKind.KDBX.name, displayName = "gone", origin = "gone",
            account = null, createdAt = 0L,
        )
        coEvery { vaultDao.observeAll() } returns flowOf(listOf(staleRow))
        coEvery { vaultDao.get("gone") } returns null

        pendingStore.put("gone", ByteArray(32) { 0x7F }, null, null)
        RoomReconciler(houseMock, mockk(relaxed = true), vaultDao, mockk(relaxed = true)).reconcileOnce()

        coVerify(exactly = 0) { houseMock.sealRoom(any(), any()) }
    }

    @Test
    fun `R7_已是KV2带加速器时_onlyIfLegacy升级绝不重封抹掉加速器`() = runTest {
        val houseMock = mockk<HouseKeyStore>(relaxed = true)
        every { houseMock.isUnlocked } returns true
        val existingKv2 = KdbxRoomPayload.encode(
            ByteArray(32) { 0x11 }, ByteArray(32) { 0x22 }, ByteArray(32) { 0x33 },
        )
        coEvery { houseMock.openRoom("v1") } answers { RoomOpen.Opened(existingKv2.copyOf()) }

        val enrollment = LocalUnlockEnrollment(
            sessions = mockk(relaxed = true),
            houseKeyStore = houseMock,
            vaultDao = mockk(relaxed = true),
            preferences = mockk<VaultixPreferences>(relaxed = true),
            kdbxFileSources = KdbxFileSourceResolver { null },
        )

        assertTrue(enrollment.upgradeLegacyRoomEnvelope("v1", onlyIfLegacy = true))
        coVerify(exactly = 0) { houseMock.sealRoom(any(), any()) }
        assertTrue(existingKv2.any { it.toInt() != 0 })
    }
}
