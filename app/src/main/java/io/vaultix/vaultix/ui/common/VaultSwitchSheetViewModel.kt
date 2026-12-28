package io.vaultix.vaultix.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.session.ActiveVaultStore
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * 主界面就地切库抽屉的数据源（2026-12-28 用户拍板「少点击、不跳页」）。
 *
 * 关键边界：切库只切活跃库；抽屉里的「设默认」调 [setDefaultOnly]，只写默认库偏好，
 * 绝不顺带切走当前正在浏览的库。
 */
@HiltViewModel
class VaultSwitchSheetViewModel @Inject constructor(
    vaultRepository: VaultRepository,
    private val activeVaultStore: ActiveVaultStore,
    preferences: VaultixPreferences,
) : ViewModel() {

    val vaults: StateFlow<List<VaultSummary>> = vaultRepository.observeVaults()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val activeVaultId: StateFlow<String?> = activeVaultStore.activeVaultId

    val defaultVaultId: StateFlow<String?> = preferences.defaultVaultId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    fun setDefaultOnly(vaultId: String) {
        activeVaultStore.setDefault(vaultId)
    }

    private companion object {
        const val STOP_MS = 5_000L
    }
}
