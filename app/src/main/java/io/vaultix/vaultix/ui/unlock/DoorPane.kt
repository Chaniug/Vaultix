package io.vaultix.vaultix.ui.unlock

/** 解锁页口令区域状态（定稿 §8 UI：默认 `N1` 连体指纹页 / `N4` 六槽 PIN 盘 / 密码框 / 库主密码兜底）。 */
enum class DoorPane { DefaultSplit, PinSlots, Passphrase, MasterPassword }

/** 默认面板纯函数：有指纹默认 `N1`；无指纹时直接落到已启用口令输入态（绝不让人多点一步）。 */
fun defaultDoorPane(hasFingerprint: Boolean, hasPin: Boolean, hasPass: Boolean): DoorPane = when {
    hasFingerprint -> DoorPane.DefaultSplit
    hasPin -> DoorPane.PinSlots
    hasPass -> DoorPane.Passphrase
    else -> DoorPane.MasterPassword
}

/**
 * 是否允许自动弹指纹门锁：「启用指纹锁 + 停在 `N1`」且满足以下之一：
 * - 已探明房钥匙不在内存（`houseKeyInMemory == false`）；
 * - `Never` 界面门禁正在生效（`viewGateLocked == true`，房钥匙虽然在内存，但进 App 仍要主动验身份）。
 * 非门禁时房钥匙探测中（`null`）或已在内存（`true`）不自动弹，杜绝迟到恢复完成后弹窗漂到主界面。
 */
internal fun shouldAutoPromptFingerprint(state: UnlockViewModel.UiState): Boolean =
    state.fingerprintLockEnabled &&
        state.doorPane == DoorPane.DefaultSplit &&
        (state.viewGateLocked || state.houseKeyInMemory == false)
