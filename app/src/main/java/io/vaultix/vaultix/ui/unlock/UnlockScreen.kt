package io.vaultix.vaultix.ui.unlock

import android.content.Context
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.vaultix.model.VaultKind
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.BiometricPrompter
import io.vaultix.vaultix.ui.common.PrimaryActionButton
import io.vaultix.vaultix.ui.common.TwoFactorStep
import io.vaultix.vaultix.ui.common.VaultixWavyProgress
import io.vaultix.vaultix.ui.common.passwordTransformation
import io.vaultix.vaultix.ui.common.rememberFragmentActivity
import io.vaultix.vaultix.ui.error.unlockErrorText
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * 解锁页（统一门锁定稿 §8）：门锁属于 App 全局。
 *
 * - 有指纹锁 → 默认 `N1` 连体 Split Button 屏（指纹主角，口令收进右片菜单）；
 * - 无指纹锁 → 直接进已启用的 PIN / 密码输入态；
 * - 库主密码页仅作首次绑定与兜底，表单保持独立干净。
 */
@Composable
fun UnlockScreen(
    onUnlocked: () -> Unit,
    onNoVault: () -> Unit = {},
    onSwitchVault: (() -> Unit)? = null,
    viewModel: UnlockViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = rememberFragmentActivity()
    val context = LocalContext.current
    val unlockTitle = stringResource(R.string.quick_unlock_biometric_title)
    val cancelText = stringResource(R.string.action_cancel)
    val switchVisible = onSwitchVault != null && state.twoFactor == null && !state.viewGateLocked

    // 「从不」界面门禁期间禁止用返回键绕过验证回主界面（手动真锁有自己的根导航，不受影响）。
    BackHandler(enabled = state.viewGateLocked) { }

    val promptCancelRef = remember { java.util.concurrent.atomic.AtomicReference<(() -> Unit)?>(null) }

    // 离开解锁页（例如房钥匙开房间成功跳主界面）必须主动撤掉系统 BiometricPrompt：
    // 它挂在宿主 Activity 窗口上，Compose 导航跳页本身不会关闭它，否则弹窗会漂到主界面上。
    DisposableEffect(viewModel) {
        onDispose {
            val cancelHandle: (() -> Unit)? = promptCancelRef.getAndSet(null)
            cancelHandle?.invoke()
            viewModel.onBiometricPromptDismissed()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                UnlockViewModel.Event.Unlocked -> {
                    promptCancelRef.getAndSet(null)?.invoke()
                    onUnlocked()
                }
                is UnlockViewModel.Event.PromptForUnlock -> {
                    // 双重保险：非门禁态且房钥匙已在内存时，迟到弹窗事件绝不弹；界面门禁态照常允许过指纹门锁。
                    val currentState = viewModel.state.value
                    if (currentState.houseKeyInMemory == true && !currentState.viewGateLocked) return@collect
                    val host = activity ?: run {
                        viewModel.onBiometricPromptDismissed()
                        return@collect
                    }
                    promptCancelRef.getAndSet(null)?.invoke()
                    promptCancelRef.set(
                        BiometricPrompter(host).authenticate(
                            cipher = event.cipher,
                            title = unlockTitle,
                            subtitle = context.getString(R.string.quick_unlock_biometric_subtitle),
                            cancelText = cancelText,
                            onSuccess = { cipher -> viewModel.completeLocalUnlock(cipher) },
                            onError = { msg, cancelled, systemAbort ->
                                viewModel.onBiometricPromptError(msg, cancelled, systemAbort)
                            },
                        ),
                    )
                }
            }
        }
    }

    AutoPromptQuickUnlock(
        localUnlockAvailable = shouldAutoPromptFingerprint(state),
        hasTwoFactor = state.twoFactor != null,
        submitting = state.submitting,
        autoPromptAborts = state.autoPromptAborts,
        onPrompt = viewModel::startLocalUnlock,
    )

    Scaffold { padding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding)) {
            val viewportHeight = maxHeight
            Box(modifier = Modifier.fillMaxSize()) {
                // P2 静态十六进制密钥暗纹（底层背景，不拦截触摸）。
                UnlockHexPatternOverlay(modifier = Modifier.matchParentSize())
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = viewportHeight)
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(horizontal = Spacing.xxl)
                        .padding(bottom = Spacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val vault = state.vault
                    val twoFactor = state.twoFactor
                    if (vault == null) {
                        if (state.noVaultToUnlock) {
                            LaunchedEffect(Unit) { onNoVault() }
                        } else {
                            Spacer(Modifier.height(120.dp))
                            VaultixWavyProgress()
                        }
                        return@Column
                    }
                    if (twoFactor != null) {
                        TwoFactorStep(
                            providers = twoFactor.providers,
                            selectedProvider = twoFactor.provider,
                            submitting = state.submitting,
                            error = state.error,
                            onProviderSelected = viewModel::selectTwoFactorProvider,
                            onSubmit = viewModel::submitCode,
                            onBack = viewModel::backToPassword,
                        )
                        return@Column
                    }

                    UnlockPaneContent(state = state, viewModel = viewModel)

                    if (switchVisible) {
                        TextButton(
                            onClick = { onSwitchVault?.invoke() },
                            enabled = !state.submitting,
                            modifier = Modifier.padding(top = Spacing.md),
                        ) {
                            Text(stringResource(R.string.unlock_switch_vault))
                        }
                    }
                    Spacer(Modifier.height(Spacing.xl))
                }
            }
        }
    }
}

@Composable
private fun MasterPasswordPane(
    state: UnlockViewModel.UiState,
    viewModel: UnlockViewModel,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        VaultHeader(
            kind = state.vault?.kind ?: VaultKind.BITWARDEN,
            name = state.vault?.name.orEmpty(),
            account = state.vault?.account,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = stringResource(R.string.door_unlock_master_password_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.md))
        OutlinedTextField(
            value = state.password,
            onValueChange = viewModel::onPasswordChange,
            label = { Text(stringResource(R.string.unlock_password)) },
            singleLine = true,
            visualTransformation = passwordTransformation(state.passwordVisible),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { viewModel.submit() }),
            trailingIcon = {
                IconButton(onClick = { viewModel.onPasswordVisibleChange(!state.passwordVisible) }) {
                    Icon(
                        imageVector = if (state.passwordVisible) {
                            Icons.Filled.VisibilityOff
                        } else {
                            Icons.Filled.Visibility
                        },
                        contentDescription = null,
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        state.error?.let { unlockErrorText(it)?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        } }
        PrimaryActionButton(
            text = stringResource(R.string.unlock_submit),
            onClick = viewModel::submit,
            enabled = state.password.isNotEmpty(),
            busy = state.submitting,
            modifier = Modifier.padding(top = Spacing.lg),
        )
        if (state.localUnlockAvailable || state.pinUnlockAvailable || state.passLockEnabled) {
            TextButton(
                onClick = {
                    viewModel.selectDoorPane(
                        defaultDoorPane(
                            hasFingerprint = state.fingerprintLockEnabled,
                            hasPin = state.pinUnlockAvailable,
                            hasPass = state.passLockEnabled,
                        ),
                    )
                },
            ) {
                Text(stringResource(R.string.door_unlock_back_to_doors))
            }
        }
    }
}

@Composable
private fun VaultHeader(kind: VaultKind, name: String, account: String?) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(
                if (kind == VaultKind.BITWARDEN) R.drawable.ic_vault_bitwarden else R.drawable.ic_vault_kdbx,
            ),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(32.dp),
        )
    }
    Spacer(Modifier.height(Spacing.md))
    Text(text = name, style = MaterialTheme.typography.titleLarge)
    account?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AutoPromptQuickUnlock(
    localUnlockAvailable: Boolean,
    hasTwoFactor: Boolean,
    submitting: Boolean,
    autoPromptAborts: Int,
    onPrompt: () -> Unit,
) {
    val prompted = remember { mutableStateOf(false) }
    var attempts by remember { mutableIntStateOf(0) }
    var handledAborts by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    val eligible = localUnlockAvailable && !hasTwoFactor && !submitting
    LaunchedEffect(eligible, autoPromptAborts) {
        if (!eligible) return@LaunchedEffect
        if (autoPromptAborts > handledAborts) {
            handledAborts = autoPromptAborts
            if (attempts < MAX_AUTO_PROMPT_ATTEMPTS) prompted.value = false
        }
        if (prompted.value) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (prompted.value) return@repeatOnLifecycle
            if (powerManager?.isInteractive != true) return@repeatOnLifecycle
            prompted.value = true
            attempts++
            onPrompt()
        }
    }
}

@Composable
private fun UnlockPaneContent(
    state: UnlockViewModel.UiState,
    viewModel: UnlockViewModel,
) {
            if (state.viewGateLocked) {
                Text(
                    text = stringResource(R.string.unlock_view_locked_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = Spacing.sm),
                )
            }
            if (!state.viewGateLocked && state.houseKeyInMemory == true && state.vault?.unlocked == false) {
                // 房钥匙已在内存、目标库正在后台秒开：不渲染 N1 / PIN / 密码面板，杜绝解锁页一闪与误触。
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.xxl, bottom = Spacing.xxl),
                    contentAlignment = Alignment.Center,
                ) {
                    VaultixWavyProgress()
                }
                return
            }
            when (state.doorPane) {
                DoorPane.DefaultSplit -> DoorLockDefaultPane(
                    state = state,
                    onStartFingerprint = viewModel::startLocalUnlock,
                    onSelectPane = viewModel::selectDoorPane,
                )
                DoorPane.PinSlots -> PinSlotPadPane(
                    state = state,
                    onDigit = viewModel::onPinDigit,
                    onBackspace = viewModel::onPinBackspace,
                    onSwitchToPass = { viewModel.selectDoorPane(DoorPane.Passphrase) },
        onSwitchToMasterPassword = { viewModel.selectDoorPane(DoorPane.MasterPassword) },
                    onCollapse = viewModel::exitPinMode,
                )
                DoorPane.Passphrase -> PassLockInputPane(
                    state = state,
                    onInputChange = viewModel::onPassInputChange,
                    onSubmit = viewModel::submitPass,
                    onSwitchToPin = { viewModel.selectDoorPane(DoorPane.PinSlots) },
        onSwitchToMasterPassword = { viewModel.selectDoorPane(DoorPane.MasterPassword) },
                    onCollapse = { viewModel.selectDoorPane(DoorPane.DefaultSplit) },
                )
                DoorPane.MasterPassword -> MasterPasswordPane(state = state, viewModel = viewModel)
            }

}

private const val MAX_AUTO_PROMPT_ATTEMPTS = 2
