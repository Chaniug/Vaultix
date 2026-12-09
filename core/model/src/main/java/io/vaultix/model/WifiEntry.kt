/*
 * Vaultix — core:model
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * WiFi 条目 = Login 类型 + 一个特殊 customField 标记（[WifiEntry.MARKER]）。
 *
 * ## 为什么不新增 VaultItemType
 *
 * Bitwarden 服务端只有 5 种类型码（1~5），没有 WiFi。新增独立类型会在同步时
 * 类型不守恒（写回必被拒或漂移）。复用 Login + marker 的方案：
 *   - Bitwarden：marker 是普通 cipher.fields，双向保真；
 *   - KDBX：marker 名字不带 `VPX_` / 非标准键，走普通自定义字段读写，双向保真；
 *   - ⇒ 双库 Mapper / Writer / Conversion **一行都不用改**。
 *
 * 字段映射（无侵入）：
 *   - SSID（网络名）→ [VaultItem.title]
 *   - WiFi 密码 → [VaultItem.password]
 *   - 企业身份（EAP Identity）→ [VaultItem.username]
 *   - 加密方式 / 隐藏网络 / 原始认证类型 → 本 marker 的 JSON
 *
 * ## 为什么 marker 存字符串而非 WifiAuthType 枚举
 *
 * core:model 不依赖 core:common（枚举在那边）。存枚举名字符串让本模块自包含，
 * UI 侧用 `WifiAuthType.valueOf` 还原——字符串是两模块的稳定契约。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** WiFi 条目的专属元数据（序列化进 marker customField 的 value）。 */
@Serializable
data class VaultWifiMeta(
    /** 认证类型枚举名（core:common 的 WifiAuthType.name）；未知值原样保留。 */
    val auth: String = "NONE",
    /** 是否为隐藏网络。 */
    val hidden: Boolean = false,
    /** 原始 `T` 字段值（认证类型认不出时供 UI 提示，正常为空）。 */
    val raw: String = "",
)

/** WiFi 条目标记的读写与判定（纯逻辑，无 Android / Compose 依赖）。 */
object WifiEntry {

    /** marker 字段名。前缀 `vaultix_` 降低与用户自建字段撞名的概率。 */
    const val MARKER = "vaultix_wifi_meta"

    private val JsonCodec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    /** 该条目是否为 WiFi 条目（存在 marker 字段即判定，值损坏也不改变判定）。 */
    fun isWifi(item: VaultItem): Boolean = isWifi(item.customFields)

    fun isWifi(fields: List<VaultCustomField>): Boolean =
        fields.any { it.name.equals(MARKER, ignoreCase = true) }

    /** 解析 marker 的 JSON；损坏 / 缺失返回 null（不假装知道）。 */
    fun metaOf(item: VaultItem): VaultWifiMeta? = metaOf(item.customFields)

    fun metaOf(fields: List<VaultCustomField>): VaultWifiMeta? {
        val raw = fields.firstOrNull { it.name.equals(MARKER, ignoreCase = true) }?.value
            ?: return null
        return runCatching { JsonCodec.decodeFromString<VaultWifiMeta>(raw) }.getOrNull()
    }

    /**
     * 把 [meta] 写入字段列表：已有 marker 则替换其值，否则追加。
     * 保留其余字段的顺序与内容不变。
     */
    fun withMeta(
        fields: List<VaultCustomField>,
        meta: VaultWifiMeta,
    ): List<VaultCustomField> {
        val value = JsonCodec.encodeToString(VaultWifiMeta.serializer(), meta)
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

    /** 从字段列表移除 marker（用于「取消 WiFi 模式」或 UI 展示时隐藏）。 */
    fun withoutMarker(fields: List<VaultCustomField>): List<VaultCustomField> =
        fields.filterNot { it.name.equals(MARKER, ignoreCase = true) }
}
