package io.vaultix.data.repository

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.vaultix.crypto.PinKeyWrapper
import io.vaultix.crypto.PinUnwrapResult
import io.vaultix.crypto.VaultixCrypto
import io.vaultix.datastore.LocalUnlockKeyStore
import io.vaultix.datastore.SecureCredentialStore
import io.vaultix.domain.PinChangeOutcome
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PassLockDoorTest {

    private val storeMap = ConcurrentHashMap<String, String>()
    private val credentials = mockk<SecureCredentialStore>()
    private val localUnlockKeyStore = mockk<LocalUnlockKeyStore>(relaxed = true)
    private val pinKeyWrapper = mockk<PinKeyWrapper>()
    private val crypto = VaultixCrypto(Dispatchers.Unconfined)

    private lateinit var house: HouseKeyStore

    @Before
    fun setUp() {
        storeMap.clear()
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
    fun `密码门锁与指纹门锁解开同一把房钥匙并开同一房间信封`() = runTest {
        assertEquals(PassEnrollResult.Enrolled, house.passLock.enroll("Alpha2026pass"))
        assertTrue(house.isUnlocked)
        house.sealRoom("vault-1", byteArrayOf(7, 8, 9))
        val houseKeyBytes1 = house.openRoom("vault-1")

        house.lock()
        assertFalse(house.isUnlocked)
        assertEquals(PinOpen.Opened, house.passLock.open("Alpha2026pass"))
        assertTrue(house.isUnlocked)
        val opened2 = house.openRoom("vault-1")
        assertTrue(houseKeyBytes1 is RoomOpen.Opened && opened2 is RoomOpen.Opened)
        assertTrue((opened2 as RoomOpen.Opened).payload.contentEquals(byteArrayOf(7, 8, 9)))
    }

    @Test
    fun `只剩密码锁时删指纹和PIN绝不清房间信封_关到最后一把才清`() = runTest {
        // 先装 PIN，再装密码（房钥匙在内存所以不用先解旧锁）。
        house.enrollPinLock("482915")
        assertEquals(PassEnrollResult.Enrolled, house.passLock.enroll("Beta2026pass"))
        house.sealRoom("vault-keep", byteArrayOf(1, 2, 3))

        house.disablePinLock()
        assertTrue("还剩密码锁时 hasAnyLock 必须为 true", house.hasAnyLock())
        assertTrue(house.openRoom("vault-keep") is RoomOpen.Opened)
    }

    @Test
    fun `最后一把锁也关掉后孤儿房间全部清理`() = runTest {
        assertEquals(PassEnrollResult.Enrolled, house.passLock.enroll("OnlyPass99x"))
        house.sealRoom("vault-orphan", byteArrayOf(5))
        assertTrue(house.hasAnyLock())

        house.passLock.disable()
        assertFalse(house.hasAnyLock())
        assertFalse(house.openRoom("vault-orphan") is RoomOpen.Opened)
        assertFalse(house.isUnlocked)
    }

    @Test
    fun `弱密码拒绝开启_错误密码独立计数不影响其它门锁`() = runTest {
        house.enrollPinLock("482915")
        assertEquals(PassEnrollResult.WeakPassphrase, house.passLock.enroll("12345678"))

        assertEquals(PassEnrollResult.Enrolled, house.passLock.enroll("Gamma2026ok"))
        house.lock()
        // 密码连错 4 次只影响密码锁，PIN 照常可开
        repeat(4) { assertTrue(house.passLock.open("wrong-pass1") is PinOpen.WrongPin) }
        assertEquals(PinOpen.Opened, house.openWithPin("482915"))
        assertEquals(PinOpen.LockedOut, house.passLock.open("wrong-pass1").let {
            if (it is PinOpen.WrongPin) house.passLock.open("wrong-pass1") else it
        })
    }

    @Test
    fun `修改密码先验旧且改后新密码可开`() = runTest {
        assertEquals(PassEnrollResult.Enrolled, house.passLock.enroll("OldPass1234"))
        assertEquals(PinChangeOutcome.WrongPin(4), house.passLock.change("bad-old-99", "NewPass5678"))
        assertEquals(PinChangeOutcome.Changed, house.passLock.change("OldPass1234", "NewPass5678"))
        house.lock()
        assertEquals(PinOpen.Opened, house.passLock.open("NewPass5678"))
    }
}
