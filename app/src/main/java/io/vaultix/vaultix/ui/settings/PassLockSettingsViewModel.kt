package io.vaultix.vaultix.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.domain.WeakPinChecker
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.domain.PassEnrollOutcome
import io.vaultix.domain.PinChangeOutcome
import io.vaultix.vaultix.R
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 「密码解锁」这一行的设置状态与弹窗状态（`2A` 三行独立开关）。 */
@HiltViewModel
class PassLockSettingsViewModel @Inject constructor(
    private val doorLocks: HouseDoorLockRepository,
) : ViewModel() {

    data class PassDialog(
        val isChange: Boolean,
        val old: String = "",
        val pass: String = "",
        val confirm: String = "",
        val errorRes: Int? = null,
        val errorArg: Int? = null,
        val errorDetail: String? = null,
        val submitting: Boolean = false,
    )

    data class UiState(
        val loaded: Boolean = false,
        val enabled: Boolean = false,
        val busy: Boolean = false,
        val dialog: PassDialog? = null,
        val changeDone: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val enabled = doorLocks.hasPassLock()
            _state.update { it.copy(loaded = true, enabled = enabled, busy = false) }
        }
    }

    /** 开关回调：关 = 直接禁用；开 = 弹开启密码框。 */
    fun onSwitchToggle() {
        val current = _state.value
        if (!current.loaded || current.busy) return
        if (current.enabled) {
            _state.update { it.copy(busy = true) }
            viewModelScope.launch {
                doorLocks.disablePass()
                _state.update { it.copy(enabled = false, busy = false) }
            }
        } else {
            _state.update { it.copy(dialog = PassDialog(isChange = false)) }
        }
    }

    /** 点行：已启用 = 修改密码；未启用 = 开启设置。 */
    fun onRowClick() {
        val current = _state.value
        if (!current.loaded || current.busy || current.dialog != null) return
        _state.update { it.copy(dialog = PassDialog(isChange = current.enabled)) }
    }

    fun onOldChange(v: String) = updateDialog { it.copy(old = v, errorRes = null, errorDetail = null) }
    fun onPassChange(v: String) = updateDialog { it.copy(pass = v, errorRes = null, errorDetail = null) }
    fun onConfirmChange(v: String) = updateDialog { it.copy(confirm = v, errorRes = null, errorDetail = null) }

    fun dismissDialog() {
        _state.update { it.copy(dialog = null, changeDone = false) }
    }

    fun dismissChangeDone() {
        _state.update { it.copy(changeDone = false) }
    }

    fun submit() {
        val dialog = _state.value.dialog ?: return
        if (dialog.submitting) return
        val validation = validateInput(dialog)
        if (validation != null) {
            updateDialog { it.copy(errorRes = validation) }
            return
        }
        updateDialog { it.copy(submitting = true, errorRes = null, errorDetail = null) }
        viewModelScope.launch {
            if (dialog.isChange) submitChange(dialog) else submitEnroll(dialog)
        }
    }

    private suspend fun submitEnroll(dialog: PassDialog) {
        when (doorLocks.enrollPass(dialog.pass)) {
            PassEnrollOutcome.Enrolled -> {
                _state.update { it.copy(enabled = true, busy = false, dialog = null, changeDone = false) }
                launchReconcile()
            }
            PassEnrollOutcome.WeakPassphrase -> {
                updateDialog { it.copy(submitting = false, errorRes = R.string.pass_lock_err_weak) }
            }
            PassEnrollOutcome.HouseKeyUnavailable -> {
                updateDialog {
                    it.copy(submitting = false, errorRes = R.string.pass_lock_err_house_key_not_ready)
                }
            }
        }
    }

    private suspend fun submitChange(dialog: PassDialog) {
        when (val outcome = doorLocks.changePass(dialog.old, dialog.pass)) {
            PinChangeOutcome.Changed -> {
                _state.update { it.copy(enabled = true, busy = false, dialog = null, changeDone = true) }
            }
            is PinChangeOutcome.WrongPin -> {
                updateDialog {
                    it.copy(
                        submitting = false,
                        errorRes = R.string.pin_error_wrong,
                        errorArg = outcome.remainingAttempts,
                    )
                }
            }
            PinChangeOutcome.LockedOut -> {
                updateDialog { it.copy(submitting = false, errorRes = R.string.pass_lock_err_locked_out) }
            }
            is PinChangeOutcome.PinTooShort -> {
                updateDialog { it.copy(submitting = false, errorRes = R.string.pass_lock_err_weak) }
            }
            is PinChangeOutcome.Unavailable -> {
                updateDialog {
                    it.copy(submitting = false, errorDetail = outcome.detail)
                }
            }
        }
    }

    private fun validateInput(dialog: PassDialog): Int? {
        if (dialog.isChange && dialog.old.isBlank()) return R.string.pass_lock_err_current_required
        if (!WeakPinChecker.isStrongPassphrase(dialog.pass)) return R.string.pass_lock_err_weak
        if (dialog.pass != dialog.confirm) return R.string.pass_lock_err_mismatch
        return null
    }

    private fun launchReconcile() {
        viewModelScope.launch { runCatching { doorLocks.reconcileRooms() } }
    }

    private fun updateDialog(transform: (PassDialog) -> PassDialog) {
        _state.update { state -> state.copy(dialog = state.dialog?.let(transform)) }
    }
}
