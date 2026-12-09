/*
 * Vaultix — core:model
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 条码 / 二维码条目 = SecureNote 类型 + 一个特殊 customField 标记（[BarcodeEntry.MARKER]）。
 *
 * 与 WifiEntry 同构：不新增 VaultItemType（Bitwarden 只有 5 种类型码），
 * marker 走普通 customFields ⇒ 双库 Mapper / Writer / Conversion 零改动。
 *
 * 字段映射（无侵入）：
 *   - 名称（用户备注，如「超市会员卡」）→ VaultItem.title
 *   - 码内容（要编码进二维码的字符串）→ VaultItem.password
 *     （复用密码字段的遮蔽 / 复制能力；条码值常是账号或票据，默认不该明文显示）
 *   - 码制（QR_CODE / CODE_128 / EAN_13 …）→ 本 marker 的 JSON
 * ---------------------------------------------------------------------------
 */
package io.vaultix.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 条码条目的专属元数据（序列化进 marker customField 的 value）。 */
@Serializable
data class VaultBarcodeMeta(
    /** ZXing `BarcodeFormat.name`（如 QR_CODE / CODE_128 / EAN_13）；未知值原样保留。 */
    val format: String = "QR_CODE",
)

/** 条码条目标记的读写与判定（纯逻辑，无 Android / Compose 依赖）。 */
object BarcodeEntry {

    /** marker 字段名。前缀 `vaultix_` 降低与用户自建字段撞名的概率。 */
    const val MARKER = "vaultix_barcode_meta"

    /** 默认码制：ZXing BarcodeFormat.name。 */
    const val DEFAULT_FORMAT = "QR_CODE"

    private val JsonCodec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    /** 该条目是否为条码条目（存在 marker 字段即判定，值损坏也不改变判定）。 */
    fun isBarcode(item: VaultItem): Boolean = isBarcode(item.customFields)

    fun isBarcode(fields: List<VaultCustomField>): Boolean =
        fields.any { it.name.equals(MARKER, ignoreCase = true) }

    /** 解析 marker 的 JSON；损坏 / 缺失返回 null（不假装知道）。 */
    fun metaOf(item: VaultItem): VaultBarcodeMeta? = metaOf(item.customFields)

    fun metaOf(fields: List<VaultCustomField>): VaultBarcodeMeta? {
        val raw = fields.firstOrNull { it.name.equals(MARKER, ignoreCase = true) }?.value
            ?: return null
        return runCatching { JsonCodec.decodeFromString<VaultBarcodeMeta>(raw) }.getOrNull()
    }

    /**
     * 把 [meta] 写入字段列表：已有 marker 则替换其值，否则追加。
     * 保留其余字段的顺序与内容不变。
     */
    fun withMeta(
        fields: List<VaultCustomField>,
        meta: VaultBarcodeMeta,
    ): List<VaultCustomField> {
        val value = JsonCodec.encodeToString(VaultBarcodeMeta.serializer(), meta)
        val replaced = fields.map { field ->
            if (field.name.equals(MARKER, ignoreCase = true)) {
                field.copy(value = value, type = CustomFieldType.Text)
            } else {
                field
            }
        }
        return if (replaced.any { it.name.equals(MARKER, ignoreCase = true) }) {
            replaced
        } else {
            replaced + VaultCustomField(name = MARKER, value = value, type = CustomFieldType.Text)
        }
    }

    /** 从字段列表移除 marker（用于「取消条码模式」或 UI 展示时隐藏）。 */
    fun withoutMarker(fields: List<VaultCustomField>): List<VaultCustomField> =
        fields.filterNot { it.name.equals(MARKER, ignoreCase = true) }
}
