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
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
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
    fun `多房间冷启动恢复除默认库外其余有房信封库也全部恢复`() = runTest {
        val house1 = newHouse()
        house1.enrollPinLock("482915")
        house1.sealRoom("bw-vault", "bw-key".toByteArray())
        house1.sealRoom("kdbx-default", "kdbx-key".toByteArray())
        val coord1 = coordinator(house1)
        every { vaultPrefs.defaultVaultId } returns flowOf("kdbx-default")
        assertTrue(coord1.saveEnvelope())

        val house2 = newHouse()
        val coord2 = coordinator(house2)
        assertTrue(coord2.restoreIfNeeded())
        assertTrue(house2.isUnlocked)
        coVerify(exactly = 1) { doorLocks.ensureVaultUnlocked("kdbx-default") }
        coVerify(exactly = 1) { doorLocks.ensureVaultUnlocked("bw-vault") }
    }

    @Test
    fun `恢复目标排序保持旧首选并去重追加其余房间`() {
        assertEquals(listOf("kdbx", "bw", "kdbx2"), orderRestoreTargets("kdbx", listOf("bw", "kdbx", "kdbx2")))
        assertEquals(listOf("bw", "kdbx"), orderRestoreTargets("not-room", listOf("bw", "kdbx")))
        assertEquals(emptyList<String>(), orderRestoreTargets("only-default-no-room", emptyList()))
        assertEquals(emptyList<String>(), orderRestoreTargets(null, emptyList()))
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

    @Test
    fun `awaitRestoreSettled超时只放弃等待不掐死后台恢复_稍后仍完整解开`() = runBlocking {
        val house1 = newHouse()
        house1.enrollPinLock("482915")
        house1.sealRoom("v1", "room-payload".toByteArray())
        assertTrue(coordinator(house1).saveEnvelope())

        // 卡在「读信封、尚未收编房钥匙」这一步：这样恢复在途时 house.isUnlocked 仍为 false。
        val releaseEnvelopeRead = CountDownLatch(1)
        val enteredEnvelopeRead = CountDownLatch(1)
        val realEnvelope = storeMap[NEVER_AUTO_UNLOCK_STORAGE_KEY]
        every { credentials.getString(NEVER_AUTO_UNLOCK_STORAGE_KEY) } answers {
            enteredEnvelopeRead.countDown()
            releaseEnvelopeRead.await(2, TimeUnit.SECONDS)
            realEnvelope
        }

        val house2 = newHouse()
        val coord2 = coordinator(house2)
        val job = coord2.ensureRestoreJob()
        assertTrue(enteredEnvelopeRead.await(2, TimeUnit.SECONDS))

        // 等待窗口只有 50ms：应当超时返回 false，且共享后台恢复协程不被取消。
        val settledInWindow = coord2.awaitRestoreSettled(50L)
        assertFalse(settledInWindow)
        assertTrue("超时后共享恢复任务必须仍在运行", job.isActive)

        releaseEnvelopeRead.countDown()
        withTimeout(2_000L) { job.join() }
        assertTrue("后台恢复未被超时掐死，最终房钥匙完整进入内存", house2.isUnlocked)
    }

    @Test
    fun `恢复途中用户手动真锁_锁世代失效且信封已焚_绝不锁后复活房钥匙`() = runBlocking {
        val house1 = newHouse()
        house1.enrollPinLock("482915")
        house1.sealRoom("v1", "room-payload".toByteArray())
        assertTrue(coordinator(house1).saveEnvelope())

        val enteredRoomOpen = CompletableFuture<Unit>()
        val releaseRoomOpen = CompletableFuture<Unit>()
        coEvery { doorLocks.ensureVaultUnlocked(any()) } coAnswers {
            enteredRoomOpen.complete(Unit)
            releaseRoomOpen.get(2, TimeUnit.SECONDS)
            EnsureVaultUnlockOutcome.Opened
        }

        val house2 = newHouse()
        val coord2 = coordinator(house2)
        val restoreCall = async(Dispatchers.Default) { coord2.restoreIfNeeded() }
        withTimeout(2_000L) { enteredRoomOpen.get(2, TimeUnit.SECONDS) }

        // 关键竞态：信封已收编进内存、房间还没开完时，用户执行手动真锁（焚信封 + 世代 +1 + 钥匙清零）。
        house2.lock()
        releaseRoomOpen.complete(Unit)
        val restored = withTimeout(2_000L) { restoreCall.await() }

        assertFalse("恢复过程中发生过手动真锁，最终结果必须判为未恢复成功", restored)
        assertFalse("手动真锁后房钥匙绝不在内存", house2.isUnlocked)
        assertFalse("手动真锁已焚毁 Never 信封", coord2.hasEnvelope())
        assertFalse("后续重试也绝不能恢复", coord2.restoreIfNeeded())
    }
}
