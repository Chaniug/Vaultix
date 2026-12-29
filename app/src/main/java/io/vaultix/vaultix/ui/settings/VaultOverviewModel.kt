package io.vaultix.vaultix.ui.settings

import io.vaultix.model.VaultSummary

/** 密码库管理摘要卡的概况模型（纯逻辑，供 JVM 单测验证）。 */
data class VaultOverviewModel(
    val totalCount: Int,
    val unlockedCount: Int,
    val defaultVaultId: String?,
    val defaultVaultName: String?,
)

fun buildVaultOverview(
    vaults: List<VaultSummary>,
    defaultVaultId: String?,
): VaultOverviewModel {
    val match = vaults.firstOrNull { it.id == defaultVaultId }
    return VaultOverviewModel(
        totalCount = vaults.size,
        unlockedCount = vaults.count { it.unlocked },
        defaultVaultId = match?.id,
        defaultVaultName = match?.name,
    )
}

/**
 * D1 摘要横幅底部统计区的空三态与就绪态（纯逻辑，单测钉死「绝不拿 0 冒充不知道」）。
 *
 * - [EMPTY_VAULTS]：一个库都没有 ⇒ 横幅只显示「去下方添加」引导，不画任何统计/锁定占位；
 * - [LOCKED_OR_NONE]：有库，但当前没有已解锁的浏览库（未选库或该库锁定）⇒ 显示解锁提示，绝不画 0；
 * - [LOADING]：当前浏览库已解锁，但统计流还没发首个值（`stats == null`）⇒ 显示「正在读取…」；
 * - [READY]：浏览库已解锁且统计已就绪 ⇒ 渲染完整统计块。
 */
enum class VaultHeroStatsState {
    EMPTY_VAULTS,
    LOCKED_OR_NONE,
    LOADING,
    READY,
}

fun vaultHeroStatsState(
    vaultsCount: Int,
    browsingUnlocked: Boolean,
    statsReady: Boolean,
): VaultHeroStatsState = when {
    vaultsCount <= 0 -> VaultHeroStatsState.EMPTY_VAULTS
    !browsingUnlocked -> VaultHeroStatsState.LOCKED_OR_NONE
    !statsReady -> VaultHeroStatsState.LOADING
    else -> VaultHeroStatsState.READY
}
