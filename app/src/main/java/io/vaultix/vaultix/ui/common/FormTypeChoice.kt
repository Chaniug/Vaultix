package io.vaultix.vaultix.ui.common

import androidx.annotation.StringRes
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.R

/**
 * 类型筹码行的**显示项**。
 *
 * 底层存储类型仍只有 [VaultItemType] 的 5 个值（对应 Bitwarden 的 5 个类型码，
 * 绝不新增）；WiFi 与条码是「虚拟筹码」——点击后存储的仍是 Login / SecureNote，
 * 靠 marker 区分。把「显示项」与「存储类型」解耦，才能让第 6、7 枚筹码出现
 * 而不破坏同步守恒。
 */
sealed interface FormTypeChoice {
    data class Real(val type: VaultItemType) : FormTypeChoice
    data object Wifi : FormTypeChoice
    data object Barcode : FormTypeChoice
}

/** 筹码文案。WiFi / 条码复用既有字符串资源，避免多份真源。 */
@StringRes
fun FormTypeChoice.labelRes(): Int = when (this) {
    is FormTypeChoice.Real -> itemTypeLabelRes(type)
    FormTypeChoice.Wifi -> R.string.dock_add_wifi
    FormTypeChoice.Barcode -> R.string.item_type_barcode
}

/**
 * 当前表单状态对应的高亮筹码。
 *
 * ★ 关键：`Real(Login)` 与 `Wifi` 底层同为 Login，`Real(SecureNote)` 与 `Barcode`
 *   同为 SecureNote ⇒ 必须靠 [wifiEnabled] / [barcodeEnabled] 区分，
 *   否则两枚会同时高亮 / 都不高亮。
 */
fun selectedChoice(
    type: VaultItemType,
    wifiEnabled: Boolean,
    barcodeEnabled: Boolean,
): FormTypeChoice = when {
    wifiEnabled && type == VaultItemType.Login -> FormTypeChoice.Wifi
    barcodeEnabled && type == VaultItemType.SecureNote -> FormTypeChoice.Barcode
    else -> FormTypeChoice.Real(type)
}

/**
 * 把筹码点击拆成「存储类型 + 模式开关」三元组。
 *
 * 切到真实类型时两个模式都关闭 ⇒  Marker 不会被写进非对应类型（残留守卫）。
 */
data class TypeSelection(
    val type: VaultItemType,
    val wifiEnabled: Boolean,
    val barcodeEnabled: Boolean,
)

fun FormTypeChoice.toSelection(): TypeSelection = when (this) {
    is FormTypeChoice.Real -> TypeSelection(type, wifiEnabled = false, barcodeEnabled = false)
    FormTypeChoice.Wifi -> TypeSelection(VaultItemType.Login, wifiEnabled = true, barcodeEnabled = false)
    FormTypeChoice.Barcode -> TypeSelection(VaultItemType.SecureNote, wifiEnabled = false, barcodeEnabled = true)
}

/** 构造筹码列表：真实类型在前，两个虚拟筹码追加在末尾。 */
fun buildChoices(selectableTypes: List<VaultItemType>): List<FormTypeChoice> =
    selectableTypes.map { FormTypeChoice.Real(it) } +
        listOf(FormTypeChoice.Wifi, FormTypeChoice.Barcode)
