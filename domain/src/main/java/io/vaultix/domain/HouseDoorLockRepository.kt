package io.vaultix.domain

/**
 * 全局门锁仓储（指纹 / PIN / 密码三把平行门锁的统一领域入口，2026-12-27 定稿）。
 *
 * 独立于 [VaultRepository]：后者实现类已顶 detekt 40 函数上限，且测试里有大量手写假实现。
 */
interface HouseDoorLockRepository {

    suspend fun hasFingerprintLock(): Boolean

    suspend fun hasPinLock(): Boolean

    suspend fun hasPassLock(): Boolean

    /** 房钥匙是否已在内存（本进程内至少开过一把门锁且尚未真锁）。 */
    suspend fun isHouseKeyInMemory(): Boolean

    suspend fun enrollPass(passphrase: String): PassEnrollOutcome

    suspend fun openHouseWithPass(passphrase: String): PinUnlockOutcome

    suspend fun changePass(currentPass: String, newPass: String): PinChangeOutcome

    suspend fun disablePass()

    /**
     * 房钥匙已在内存的前提下，开目标库（无信封但手头有凭据时顺手封 `KV2` 后重试一次）。
     * 只开 [targetVaultId]，**绝不**顺带打开其它库。
     */
    suspend fun openTargetWithUnlockedHouse(
        targetVaultId: String,
        masterPassword: String? = null,
    ): RoomUnlockOutcome

    /** 按需确保某库解锁（切库 / 搜索命中 / 自动填充共用）。 */
    suspend fun ensureVaultUnlocked(vaultId: String): EnsureVaultUnlockOutcome

    /** 触发一次纯对账补封（只封信封、绝不开库，异步后台调用）。 */
    suspend fun reconcileRooms()
}

/** `ensureVaultUnlocked` 的结论。 */
sealed interface EnsureVaultUnlockOutcome {
    data object Opened : EnsureVaultUnlockOutcome
    data object AlreadyUnlocked : EnsureVaultUnlockOutcome
    data object NeedsDoorLock : EnsureVaultUnlockOutcome
    data object NeedsMasterPassword : EnsureVaultUnlockOutcome
    data class Failed(val detail: String) : EnsureVaultUnlockOutcome
}

/** 密码门锁开启结论。 */
sealed interface PassEnrollOutcome {
    data object Enrolled : PassEnrollOutcome
    data object WeakPassphrase : PassEnrollOutcome
    data object HouseKeyUnavailable : PassEnrollOutcome
}
