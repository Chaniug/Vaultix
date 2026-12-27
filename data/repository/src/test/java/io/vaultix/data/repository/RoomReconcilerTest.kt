package io.vaultix.data.repository

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.crypto.SymmetricCryptoKey
import io.vaultix.data.repository.kdbx.KdbxFileSourceResolver
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.VaultEntity
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultKind
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomReconcilerTest {

    private val house = mockk<HouseKeyStore>(relaxed = true)
    private val enrollment = mockk<LocalUnlockEnrollment>(relaxed = true)
    private val vaultDao = mockk<VaultDao>()
    private val sessions = mockk<VaultSessionManager>()
    private val pending = PendingKeyMaterialStore()

    private fun row(id: String, kind: VaultKind) = VaultEntity(
        id = id, kind = kind.name, displayName = id, origin = id, account = null, createdAt = 0L,
    )

    private fun reconciler() = RoomReconciler(house, enrollment, vaultDao, sessions).apply {
        house.pendingMaterialsFieldForTest(pending)
    }

    @Test
    fun `结构门禁_对账器绝不依赖VaultRepository`() {
        val fieldTypes = RoomReconciler::class.java.declaredFields.map { it.type.name }
        assertFalse(fieldTypes.any { it == VaultRepository::class.java.name })
    }

    @Test
    fun `房钥匙不在内存时什么都不封`() = runTest {
        every { house.isUnlocked } returns false
        reconciler().reconcileOnce()
        coVerify(exactly = 0) { house.sealRoom(any(), any()) }
        coVerify(exactly = 0) { vaultDao.observeAll() }
    }

    @Test
    fun `有待封compositeKey暂存时直接封成KV2信封且不开库`() = runTest {
        every { house.isUnlocked } returns true
        coEvery { house.hasRoom("k1") } returns false
        coEvery { vaultDao.observeAll() } returns flowOf(listOf(row("k1", VaultKind.KDBX)))
        coEvery { vaultDao.get("k1") } returns row("k1", VaultKind.KDBX)
        val composite = ByteArray(32) { 0x6B }
        house.pendingMaterialsFieldForTest(pending)
        pending.put("k1", composite, null, null)

        reconciler().reconcileOnce()

        assertEquals("暂存应已被消费", 0, pending.size)
        coVerify(exactly = 1) {
            house.sealRoom("k1", withArg { payload ->
                val decoded = KdbxRoomPayload.decode(payload) as KdbxRoomPayload.Decode.Ok
                assertTrue(decoded.compositeKey.contentEquals(composite))
            })
        }
        coVerify(exactly = 0) { enrollment.autoEnrollUnlocked(any(), any(), any()) }
        composite.fill(0)
    }

    @Test
    fun `Bitwarden会话在内存且无信封时复用自动补封`() = runTest {
        every { house.isUnlocked } returns true
        coEvery { house.hasRoom("b1") } returns false
        coEvery { vaultDao.observeAll() } returns flowOf(listOf(row("b1", VaultKind.BITWARDEN)))
        coEvery { vaultDao.get("b1") } returns row("b1", VaultKind.BITWARDEN)
        coEvery { sessions.keyOf("b1") } returns mockk<SymmetricCryptoKey>(relaxed = true)
        house.pendingMaterialsFieldForTest(pending)
        coEvery { enrollment.autoEnrollUnlocked("b1", any(), any()) } returns true

        reconciler().reconcileOnce()
        coVerify(exactly = 1) { enrollment.autoEnrollUnlocked("b1", any(), any()) }
    }

    private fun HouseKeyStore.pendingMaterialsFieldForTest(store: PendingKeyMaterialStore) {
        every { pendingMaterials } returns store
    }
}
