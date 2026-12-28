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
