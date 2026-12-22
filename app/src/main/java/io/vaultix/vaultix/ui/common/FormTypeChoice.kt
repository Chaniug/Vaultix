package io.vaultix.vaultix.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.saveable.Saver
import io.vaultix.model.BarcodeEntry
import io.vaultix.model.VaultBarcodeMeta
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultWifiMeta
import io.vaultix.model.WifiEntry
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

// ---- rememberSaveable 序列化（2026-12-22 方案 C：加号面板类型透传） --------------------

/**
 * 稳定字符串键：`real:<type.name>` / `wifi` / `barcode`。用枚举 name 而非序号，
 * 将来加类型也不会把旧存档读串位。抽成纯函数便于 JVM 单测往返。
 */
internal fun FormTypeChoice.storageKey(): String = when (this) {
    is FormTypeChoice.Real -> "real:${type.name}"
    FormTypeChoice.Wifi -> "wifi"
    FormTypeChoice.Barcode -> "barcode"
}

/** 反序列化；未知键兜底成 Login，绝不返回 null 让导航层拿到空类型。 */
internal fun formTypeChoiceFrom(key: String?): FormTypeChoice = when (key) {
    "wifi" -> FormTypeChoice.Wifi
    "barcode" -> FormTypeChoice.Barcode
    else -> key?.removePrefix("real:")?.let { raw ->
        runCatching { VaultItemType.valueOf(raw) }.getOrNull()
    }?.let { FormTypeChoice.Real(it) } ?: FormTypeChoice.Real(VaultItemType.Login)
}

/** 供 MainShellScreen 的 `pendingNewType` 跨配置变更保存。 */
val FormTypeChoiceSaver = Saver<FormTypeChoice, String>(
    save = { it.storageKey() },
    restore = { formTypeChoiceFrom(it) },
)

/**
 * 加号面板选中筹码 → 新建表单的空白条目（方案 C）。
 *
 * WiFi / 条码是「虚拟筹码」：底层仍是 Login / SecureNote，靠 marker 让
 * `ItemFormDialog` 的 `WifiEntry.isWifi(initial)` / `BarcodeEntry.isBarcode(initial)`
 * 自动进入对应模式（与详情 / 表单口径一致，不新增字段类型码）。
 */
fun blankItemFor(choice: FormTypeChoice): VaultItem = when (choice) {
    is FormTypeChoice.Real -> VaultItem(id = "", title = "", type = choice.type)
    FormTypeChoice.Wifi -> VaultItem(id = "", title = "", type = VaultItemType.Login).let { item ->
        item.copy(customFields = WifiEntry.withMeta(item.customFields, VaultWifiMeta()))
    }
    FormTypeChoice.Barcode -> VaultItem(id = "", title = "", type = VaultItemType.SecureNote).let { item ->
        item.copy(customFields = BarcodeEntry.withMeta(item.customFields, VaultBarcodeMeta()))
    }
}
