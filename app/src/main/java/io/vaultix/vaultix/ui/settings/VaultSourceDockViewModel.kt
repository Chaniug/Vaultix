package io.vaultix.vaultix.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.vaultix.remote.CloudAccount
import io.vaultix.vaultix.remote.CloudAccountInventory
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 库管理「来源坞」的网盘账号状态源：独立于 SettingsViewModel 构造函数，避免牵动既有测试夹具。 */
@HiltViewModel
class VaultSourceDockViewModel @Inject constructor(
    private val inventory: CloudAccountInventory,
) : ViewModel() {

    /** null = 尚未读完（三态分离，不用 emptyList 冒充「没有账号」）。 */
    private val _accounts = MutableStateFlow<List<CloudAccount>?>(null)
    val accounts: StateFlow<List<CloudAccount>?> = _accounts.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val loaded = runCatching { withContext(Dispatchers.IO) { inventory.list() } }.getOrDefault(emptyList())
            _accounts.value = loaded
        }
    }
}
