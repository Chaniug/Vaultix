package io.vaultix.data.repository

import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.domain.LocalUnlockEnrollOutcome
import io.vaultix.domain.LocalUnlockPrepareOutcome
import io.vaultix.domain.PassEnrollOutcome
import io.vaultix.domain.PinChangeOutcome
import io.vaultix.domain.PinUnlockOutcome
import io.vaultix.domain.RoomUnlockOutcome
import io.vaultix.domain.VaultRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
class HouseDoorLockRepositoryImpl @Inject constructor(
    private val houseKeyStore: HouseKeyStore,
    private val vaultRepository: VaultRepository,
    private val enrollment: LocalUnlockEnrollment,
    private val reconciler: RoomReconciler,
    private val preWarmer: KdbxRoomPreWarmer? = null,
) : HouseDoorLockRepository {

    override suspend fun hasFingerprintLock(): Boolean = houseKeyStore.hasFingerprintEnvelope()

    override suspend fun hasPinLock(): Boolean = houseKeyStore.hasPinEnvelope()

    override suspend fun hasPassLock(): Boolean = houseKeyStore.passLock.hasEnvelope()

    override suspend fun isHouseKeyInMemory(): Boolean = houseKeyStore.isUnlocked

    override suspend fun enrollPass(passphrase: String): PassEnrollOutcome =
        when (houseKeyStore.passLock.enroll(passphrase)) {
            PassEnrollResult.Enrolled -> PassEnrollOutcome.Enrolled
            PassEnrollResult.WeakPassphrase -> PassEnrollOutcome.WeakPassphrase
            PassEnrollResult.HouseKeyUnavailable -> PassEnrollOutcome.HouseKeyUnavailable
        }

    override suspend fun openHouseWithPass(passphrase: String): PinUnlockOutcome =
        houseKeyStore.passLock.open(passphrase).toPinUnlockOutcome()

    override suspend fun changePass(currentPass: String, newPass: String): PinChangeOutcome =
        houseKeyStore.passLock.change(currentPass, newPass)

    override suspend fun disablePass() {
        houseKeyStore.passLock.disable()
    }

    override suspend fun openTargetWithUnlockedHouse(
        targetVaultId: String,
        masterPassword: String?,
    ): RoomUnlockOutcome {
        val first = vaultRepository.unlockVaultFromRoom(targetVaultId)
        if (first !is RoomUnlockOutcome.Unavailable || !houseKeyStore.isUnlocked) {
            return first
        }
        val outcomes = enrollment.prepareForVaults(listOf(targetVaultId)) { masterPassword }
        val prepared = outcomes.values
            .filterIsInstance<LocalUnlockPrepareOutcome.Ready>()
            .map { it.prepared }
        if (prepared.isEmpty()) return first
        val sealed = enrollment.sealRoomsForVaults(prepared)
        val enrolledAny = sealed.values.any { it == LocalUnlockEnrollOutcome.Enrolled }
        if (!enrolledAny) return first
        return vaultRepository.unlockVaultFromRoom(targetVaultId)
    }

    override suspend fun ensureVaultUnlocked(vaultId: String): EnsureVaultUnlockOutcome {
        val unlocked = runCatching { vaultRepository.observeUnlockedVaultIds().first() }
            .getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                emptySet()
            }
        if (vaultId in unlocked) return EnsureVaultUnlockOutcome.AlreadyUnlocked
        if (!houseKeyStore.isUnlocked) return EnsureVaultUnlockOutcome.NeedsDoorLock

        val hadRoom = houseKeyStore.hasRoom(vaultId)
        val result = openTargetWithUnlockedHouse(vaultId, masterPassword = null)
        io.vaultix.common.logging.VaultixLog.d("VaultixDoorLock") {
            "按需开库结果 hadRoom=$hadRoom outcome=${result::class.simpleName}"
        }
        return when (result) {
            RoomUnlockOutcome.Opened -> EnsureVaultUnlockOutcome.Opened
            RoomUnlockOutcome.StaleCredentials -> EnsureVaultUnlockOutcome.NeedsMasterPassword
            is RoomUnlockOutcome.Unavailable -> {
                if (!hadRoom) {
                    EnsureVaultUnlockOutcome.NeedsMasterPassword
                } else {
                    EnsureVaultUnlockOutcome.Failed(result.detail)
                }
            }
        }
    }

    override suspend fun reconcileRooms() {
        reconciler.reconcileOnce()
        // 进门后闲时温和预开有信封的 KDBX 房间会话（fire-and-forget，不拖慢进门放行）。
        preWarmer?.schedule()
    }

    private fun PinOpen.toPinUnlockOutcome(): PinUnlockOutcome = when (this) {
        PinOpen.Opened -> PinUnlockOutcome.Opened
        is PinOpen.WrongPin -> PinUnlockOutcome.WrongPin(remainingAttempts)
        PinOpen.LockedOut -> PinUnlockOutcome.LockedOut
        is PinOpen.Unavailable -> PinUnlockOutcome.Unavailable(detail)
    }
}
