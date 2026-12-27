package io.vaultix.data.repository

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.RoomUnlockOutcome
import io.vaultix.domain.VaultRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class HouseDoorLockRepositoryImplTest {

    private val house = mockk<HouseKeyStore>(relaxed = true)
    private val vaultRepo = mockk<VaultRepository>(relaxed = true)
    private val enrollment = mockk<LocalUnlockEnrollment>(relaxed = true)
    private val reconciler = mockk<RoomReconciler>(relaxed = true)

    private fun impl() = HouseDoorLockRepositoryImpl(house, vaultRepo, enrollment, reconciler)

    @Test
    fun `ensureVaultUnlocked_房钥匙不在内存时返回NeedsDoorLock且不开库`() = runTest {
        every { vaultRepo.observeUnlockedVaultIds() } returns flowOf(emptySet())
        every { house.isUnlocked } returns false

        assertEquals(EnsureVaultUnlockOutcome.NeedsDoorLock, impl().ensureVaultUnlocked("a"))
        coVerify(exactly = 0) { vaultRepo.unlockVaultFromRoom(any()) }
    }

    @Test
    fun `ensureVaultUnlocked_房钥匙在内存且有信封时直接开目标库`() = runTest {
        every { vaultRepo.observeUnlockedVaultIds() } returns flowOf(emptySet())
        every { house.isUnlocked } returns true
        coEvery { house.hasRoom("a") } returns true
        coEvery { vaultRepo.unlockVaultFromRoom("a") } returns RoomUnlockOutcome.Opened

        assertEquals(EnsureVaultUnlockOutcome.Opened, impl().ensureVaultUnlocked("a"))
        coVerify(exactly = 1) { vaultRepo.unlockVaultFromRoom("a") }
        coVerify(exactly = 0) { vaultRepo.unlockVaultFromRoom(neq("a")) }
    }

    @Test
    fun `ensureVaultUnlocked_无信封且开房失败时返回NeedsMasterPassword`() = runTest {
        every { vaultRepo.observeUnlockedVaultIds() } returns flowOf(emptySet())
        every { house.isUnlocked } returns true
        coEvery { house.hasRoom("a") } returns false
        coEvery { vaultRepo.unlockVaultFromRoom("a") } returns RoomUnlockOutcome.Unavailable("not enrolled")
        coEvery { enrollment.prepareForVaults(any(), any()) } returns emptyMap()

        assertEquals(EnsureVaultUnlockOutcome.NeedsMasterPassword, impl().ensureVaultUnlocked("a"))
    }
}
