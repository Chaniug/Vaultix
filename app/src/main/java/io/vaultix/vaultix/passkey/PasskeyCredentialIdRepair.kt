/*
 * Vaultix — app:passkey
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.passkey

import io.vaultix.common.WebAuthn

/**
 * 通行密钥 `credentialId` 的「导入损坏」识别与编辑归一（2026-12-25）。
 *
 * ## 背景（上游 bug，非本应用造成）
 *
 * KeePassXC 的 Bitwarden JSON 导入（2.7.7 ~ 2.8.x，issue #13667；修复 PR #13668 截至
 * 2026-12-25 未合入）把 `login.fido2Credentials[].credentialId` 当作 UUID 解析。
 * Bitwarden 对非 16 字节的凭证写的是 `b64.<base64url>` 前缀形态（Firefox 生成的通行密钥
 * 通常是 32 字节随机 ID → 正是这一档），转换失败后**静默变成 null UUID** ⇒
 * `KPEX_PASSKEY_CREDENTIAL_ID` 被写成 base64url(16 个 0x00) = [NULL_UUID_BASE64URL]。
 *
 * 断言时 [WebAuthn.rawIdFromStored] 按「原样回传存储文本」发出这个值 ⇒ 与依赖方记录的
 * credentialId 逐字节失配 ⇒ 手机端拿该 KDBX 库登录必然失败。
 *
 * 原字节在导入时已丢失、无法自动还原，只能在用户从 Bitwarden 导出 JSON 里取回原始
 * `credentialId` 后手工修正。本对象提供：
 *
 * 1. [isDamaged]：识别 null UUID 占位（用于列表提示 / 断言前诊断日志）；
 * 2. [parseUserInput]：把用户粘贴的文本（`b64.xxx` / UUID 文本 / 裸 base64url / 标准 base64）
 *    归一为 KDBX 生态的 canonical 存储形态（无填充 base64url 文本）。
 *
 * ⚠️ 归一**只用于编辑入口**。读路径（[io.vaultix.data.kdbx.KdbxPasskeyCodec.toCredential]）
 * 必须继续原样保留字段文本（#293）：已注册凭证的文本就是 RP 拿到的那份，任何重编码都
 * 会让 `rawId` 逐字节失配。本对象不参与读路径。
 */
object PasskeyCredentialIdRepair {

    /** base64url(16 个 0x00) —— KeePassXC 把非 UUID 的 credentialId 转成 null UUID 后的落库值。 */
    const val NULL_UUID_BASE64URL = "AAAAAAAAAAAAAAAAAAAAAA"

    /** 同一损坏的 UUID 文本形态（有些工具 / 手工导入会写成这种）。 */
    const val NULL_UUID_TEXT = "00000000-0000-0000-0000-000000000000"

    /** Bitwarden SDK 的显式前缀：`b64.<base64url>`。 */
    private const val B64_PREFIX = "b64."

    /** null UUID 的字节数。 */
    private const val NULL_UUID_BYTES = 16

    /** 用户输入解析结果（[edit dialog][io.vaultix.vaultix.ui.passkeys.EditPasskeyCredentialIdDialog] 消费）。 */
    sealed interface Parsed {
        /** 合法：`value` 为 canonical 存储形态（无填充 base64url 文本）。 */
        data class Ok(val value: String) : Parsed

        /** 还没填（空串）。 */
        data object Empty : Parsed

        /** 仍是 null UUID 占位（等于没修）。 */
        data object StillNullUuid : Parsed

        /** 不是可解码的 credentialId（既不是 UUID 文本，也不是 base64/base64url）。 */
        data object NotCredentialId : Parsed
    }

    /**
     * 这条通行密钥的 credentialId 是否已被导入工具损坏成 null UUID 占位。
     *
     * 只认「全零 16 字节」这一确定性特征。KeePassXC develop 版改成 `QByteArray::fromHex`
     * 后，对 `b64.` 前缀得到的是**任意错乱字节**（非全零）——那种值无法与合法 ID 区分，
     * 只能靠用户对照 Bitwarden 导出 JSON 发现，再走编辑入口修正。
     */
    fun isDamaged(storedId: String): Boolean {
        val trimmed = storedId.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.equals(NULL_UUID_TEXT, ignoreCase = true)) return true
        return stripB64Prefix(trimmed).trimEnd('=') == NULL_UUID_BASE64URL
    }

    /**
     * 把编辑框输入归一成可写入 KDBX 的 canonical credentialId。
     *
     * 接受的输入形态（对齐 [WebAuthn.credentialIdBytes] 的三态 + `b64.` 前缀）：
     * - `b64.<base64url>`（Bitwarden 导出 JSON 原样）→ 剥前缀；
     * - UUID 文本 → 转 16 字节；
     * - 裸 base64url / 标准 base64（可带 `=` 填充）。
     * 统一输出 **无填充 base64url 文本** —— KeePassXC 的 canonical 存储形态，
     * 也是断言响应 `rawId` 期望的文本（[WebAuthn.rawIdFromStored] 对裸 base64 原样回传）。
     */
    fun parseUserInput(raw: String): Parsed {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return Parsed.Empty
        val bytes = WebAuthn.credentialIdBytes(stripB64Prefix(trimmed))
            ?: return Parsed.NotCredentialId
        if (bytes.isEmpty()) return Parsed.NotCredentialId
        if (bytes.size == NULL_UUID_BYTES && bytes.all { it == 0.toByte() }) {
            return Parsed.StillNullUuid
        }
        return Parsed.Ok(WebAuthn.base64Url(bytes))
    }

    /** 剥掉大小写不敏感的 `b64.` 前缀；没有前缀时原样返回（trim 后）。 */
    private fun stripB64Prefix(text: String): String =
        if (text.startsWith(B64_PREFIX, ignoreCase = true)) {
            text.substring(B64_PREFIX.length).trim()
        } else {
            text.trim()
        }
}
