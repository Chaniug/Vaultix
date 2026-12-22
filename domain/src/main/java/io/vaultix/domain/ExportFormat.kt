/*
 * Vaultix — domain
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 导出格式选择（2026-12-23 · A1「Bitwarden 兼容模式」+ A2「明文 JSON」）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.domain

/**
 * 备份导出形态。
 *
 * | 形态 | 加密 | 文件密码 | 说明 |
 * |---|---|---|---|
 * | [ENCRYPTED] | 是 | 必需 | 默认；与 Bitwarden 官方客户端**加密导出**互操作 |
 * | [BITWARDEN_COMPATIBLE] | 是 | 必需 | 「Bitwarden 兼容模式」：仍是密码保护的加密信封，但载荷按官方
 *   明文导出器（`json.rs`）口径整理——`encrypted` 归零、`passwordProtected` /
 *   `encKeyValidation_DO_NOT_EDIT` 两个信封字段**不进载荷**（官方明文结构没有它们） |
 * | [PLAIN_JSON] | 否 | 不需要 | 明文 JSON：官方明文导出结构（`encrypted=false` + folders/items） |
 *
 * ## 为什么兼容模式不是「再发明一种格式」
 *
 * 官方 `bitwarden-exporters/src/json.rs` 只有两种形态：加密信封（`EncryptedJsonExport`）
 * 与明文（`JsonExport`，`encrypted=false`）。Vaultix 的加密载荷此前直接序列化
 * `BitwardenPlainExport`（`encrypted` 默认 `false`、且 `encodeDefaults=true` 会把
 * 所有默认值字段写出来），一旦载荷内出现 `encrypted:true` 或其他客户端按
 * 「`encrypted=true` ⇒ 应是加密信封」判定的字段，声明式导入器就会误判。
 * 兼容模式（参照 Keyguard r20261217 的「Bitwarden compatibility mode for JSON exports」）
 * 把载荷整理成**纯明文结构**后再加密——官方两种形态各自只认自己的字段集。
 *
 * ## 安全
 *
 * [PLAIN_JSON] **任何拿到文件的人都能读到全部凭据**：UI 必须经二次确认弹窗，
 * 且不收集文件密码（密码字段整组隐藏）。
 */
enum class ExportFormat {
    /** 默认加密导出（与官方加密 JSON 一致）。 */
    ENCRYPTED,

    /** 加密信封 + 官方明文口径载荷（Bitwarden 兼容模式）。 */
    BITWARDEN_COMPATIBLE,

    /** 明文 JSON（不加密）。 */
    PLAIN_JSON;

    /** 是否需要文件密码（明文导出不需要）。 */
    val needsPassword: Boolean get() = this != PLAIN_JSON

    /** 是否以明文形态导出。 */
    val isPlain: Boolean get() = this == PLAIN_JSON

    /** 兼容模式（载荷按官方明文口径整理）。 */
    val isBitwardenCompatible: Boolean get() = this == BITWARDEN_COMPATIBLE
}
