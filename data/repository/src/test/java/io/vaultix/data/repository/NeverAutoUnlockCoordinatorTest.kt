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
import io.vaultix.crypto.PinKeyWrapper
import io.vaultix.crypto.PinUnwrapResult
import io.vaultix.crypto.VaultixCrypto
import io.vaultix.datastore.SecureCredentialStore
import io.vaultix.datastore.VaultTimeout
import io.vaultix.datastore.VaultTimeoutPreferences
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.HouseDoorLockRepository
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Never 档专用自动恢复信封的三条安全铁律与进程死亡恢复验证（2026-12-27）。 */
class NeverAutoUnlockCoordinatorTest {

    private val storeMap = ConcurrentHashMap<String, String>()
    private val credentials = mockk<SecureCredentialStore>()
    private val localUnlockKeyStore = mockk<io.vaultix.datastore.LocalUnlockKeyStore>(relaxed = true)
    private val pinKeyWrapper = mockk<PinKeyWrapper>()
    private val crypto = VaultixCrypto(Dispatchers.Unconfined)

    private lateinit var timeoutFlow: MutableStateFlow<VaultTimeout>
    private val timeoutPrefs = mockk<VaultTimeoutPreferences>()
    private val vaultPrefs = mockk<VaultixPreferences>()
    private val doorLocks = mockk<HouseDoorLockRepository>()

    @Before
    fun setUp() {
        storeMap.clear()
        timeoutFlow = MutableStateFlow(VaultTimeout.Never)
        every { timeoutPrefs.globalVaultTimeout() } returns timeoutFlow
        every { vaultPrefs.defaultVaultId } returns flowOf("v1")
        coEvery { doorLocks.ensureVaultUnlocked(any()) } returns EnsureVaultUnlockOutcome.Opened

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
            PinUnwrapResult.Opened(Base64.getDecoder().decode(parts[2]))
        }
    }

    private fun newHouse(): HouseKeyStore = HouseKeyStore(credentials, localUnlockKeyStore, pinKeyWrapper, crypto)

    private fun coordinator(house: HouseKeyStore) = NeverAutoUnlockCoordinator(
        houseKeyStore = house,
        timeoutPrefs = timeoutPrefs,
        vaultPreferences = vaultPrefs,
        credentials = credentials,
        doorLocks = Lazy { doorLocks },
    )

    @Test
    fun `手动真锁焚毁信封_手动锁后绝不可自动恢复`() = runTest {
        val house = newHouse()
        assertTrue(house.enrollPinLock("482915") is LockEnrollResult.Enrolled)
        val coord = coordinator(house)
        assertTrue(coord.saveEnvelope())
        assertTrue(coord.hasEnvelope())

        house.lock()

        assertFalse(house.isUnlocked)
        assertFalse("真锁后 Never 信封必须已焚毁", coord.hasEnvelope())
        assertFalse(coord.restoreIfNeeded())
        assertFalse(house.isUnlocked)
        coVerify(exactly = 0) { doorLocks.ensureVaultUnlocked(any()) }
    }

    @Test
    fun `模拟进程被系统杀掉而未执行lock_新进程实例可无感恢复房钥匙与房间`() = runTest {
        val house1 = newHouse()
        house1.enrollPinLock("482915")
        house1.sealRoom("v1", "room-payload".toByteArray())
        val coord1 = coordinator(house1)
        assertTrue(coord1.saveEnvelope())

        // 模拟 force-stop：不调用 house1.lock()，直接丢弃旧进程对象，新建共享同一加密存储的新 HouseKeyStore。
        val house2 = newHouse()
        assertFalse(house2.isUnlocked)
        val coord2 = coordinator(house2)

        assertTrue("Never 信封未被真锁焚毁，新进程应能无感恢复", coord2.restoreIfNeeded())
        assertTrue(house2.isUnlocked)
        coVerify(exactly = 1) { doorLocks.ensureVaultUnlocked("v1") }
    }

    @Test
    fun `档位切离Never时即使有残留信封也拒绝恢复并立即焚毁`() = runTest {
        val house1 = newHouse()
        house1.enrollPinLock("482915")
        assertTrue(coordinator(house1).saveEnvelope())

        timeoutFlow.value = VaultTimeout.FiveMinutes

        val house2 = newHouse()
        val ok = coordinator(house2).restoreIfNeeded()

        assertFalse(ok)
        assertFalse(house2.isUnlocked)
        assertFalse(coordinator(house2).hasEnvelope())
    }
}
