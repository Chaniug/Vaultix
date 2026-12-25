/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.passkey

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通行密钥 credentialId 损坏识别 / 修复输入归一的单测（2026-12-25）。
 *
 * 背景：KeePassXC 的 Bitwarden JSON 导入（keepassxc#13667）把非 UUID 的 credentialId
 * （Bitwarden 写成 `b64.<base64url>`，Firefox 的 32 字节凭证就是这一种）静默转成
 * null UUID ⇒ `KPEX_PASSKEY_CREDENTIAL_ID = "AAAAAAAAAAAAAAAAAAAAAA"`，
 * 断言 rawId 与 RP 记录失配、登录必然失败。原字节不可逆，只能让用户粘贴原始值修正，
 * 本文件钉住「识别」与「粘贴值归一」两条契约，并扫描 UI/日志接线。
 */
class PasskeyCredentialIdRepairTest {

    private val repoRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")

    private fun read(relative: String): String =
        File(repoRoot, "java/io/vaultix/vaultix/$relative").readText()

    // ------------------------------------------------------------------ 纯函数

    @Test
    fun `识别null UUID占位`() {
        assertTrue("KeePassXC 写出的 22 个 A", PasskeyCredentialIdRepair.isDamaged("AAAAAAAAAAAAAAAAAAAAAA"))
        assertTrue("带填充的 base64url", PasskeyCredentialIdRepair.isDamaged("AAAAAAAAAAAAAAAAAAAAAA=="))
        assertTrue("UUID 文本形态的全零", PasskeyCredentialIdRepair.isDamaged(PasskeyCredentialIdRepair.NULL_UUID_TEXT))
        assertTrue(
            "误带 b64. 前缀的占位",
            PasskeyCredentialIdRepair.isDamaged("b64.AAAAAAAAAAAAAAAAAAAAAA"),
        )
        assertFalse("正常 UUID 不算损坏", PasskeyCredentialIdRepair.isDamaged("5698f18a-41e0-e865-0104-c989aee7dc18"))
        assertFalse(
            "正常 base64url 不算损坏",
            PasskeyCredentialIdRepair.isDamaged("CNcLdOn1RSKkJeXc1AEH5w"),
        )
        assertFalse("空串不算损坏", PasskeyCredentialIdRepair.isDamaged(""))
    }

    @Test
    fun `解析b64前缀为无填充base64url`() {
        // Bitwarden 导出 JSON 原样（32 字节凭证的 b64. 形态）。
        val parsed = PasskeyCredentialIdRepair.parseUserInput("b64.CNcLdOn1RSKkJeXc1AEH5w")
        assertEquals(PasskeyCredentialIdRepair.Parsed.Ok("CNcLdOn1RSKkJeXc1AEH5w"), parsed)
        // 前后空白 / 大写前缀 / 裸 base64url 都接受。
        assertEquals(
            PasskeyCredentialIdRepair.Parsed.Ok("CNcLdOn1RSKkJeXc1AEH5w"),
            PasskeyCredentialIdRepair.parseUserInput("  B64.CNcLdOn1RSKkJeXc1AEH5w \n"),
        )
        assertEquals(
            PasskeyCredentialIdRepair.Parsed.Ok("CNcLdOn1RSKkJeXc1AEH5w"),
            PasskeyCredentialIdRepair.parseUserInput("CNcLdOn1RSKkJeXc1AEH5w"),
        )
    }

    @Test
    fun `标准base64输入归一为base64url`() {
        // 3 字节 0xFB 0xFF 0xBF → 标准 base64 "u2//" 含 '/'，等价的 base64url 是 "u__-"? 用可验证的字节。
        // 0xFB 0xFF 0xBF 标准 base64 = "+/+/"，base64url = "-_-_"。
        val parsed = PasskeyCredentialIdRepair.parseUserInput("+/+/")
        assertEquals(PasskeyCredentialIdRepair.Parsed.Ok("-_-_"), parsed)
    }

    @Test
    fun `UUID文本输入归一为16字节base64url`() {
        // ...0001 的 16 字节 → 全 0 的前 15 字节 + 0x01 → base64url 22 字符，末位 1。
        assertEquals(
            PasskeyCredentialIdRepair.Parsed.Ok("AAAAAAAAAAAAAAAAAAAAAQ"),
            PasskeyCredentialIdRepair.parseUserInput("00000000-0000-0000-0000-000000000001"),
        )
    }

    @Test
    fun `拒绝占位值空串与非法输入`() {
        assertEquals(
            PasskeyCredentialIdRepair.Parsed.StillNullUuid,
            PasskeyCredentialIdRepair.parseUserInput("AAAAAAAAAAAAAAAAAAAAAA"),
        )
        assertEquals(
            PasskeyCredentialIdRepair.Parsed.StillNullUuid,
            PasskeyCredentialIdRepair.parseUserInput("b64.AAAAAAAAAAAAAAAAAAAAAA"),
        )
        assertEquals(
            PasskeyCredentialIdRepair.Parsed.StillNullUuid,
            PasskeyCredentialIdRepair.parseUserInput(PasskeyCredentialIdRepair.NULL_UUID_TEXT),
        )
        assertEquals(PasskeyCredentialIdRepair.Parsed.Empty, PasskeyCredentialIdRepair.parseUserInput("   "))
        assertEquals(
            PasskeyCredentialIdRepair.Parsed.NotCredentialId,
            PasskeyCredentialIdRepair.parseUserInput("not a credential id !!!"),
        )
    }

    // ------------------------------------------------------------------ 源码接线

    @Test
    fun `列表与详情给出损坏提示并开放KDBX编辑入口`() {
        val screen = read("ui/passkeys/PasskeysScreen.kt")
        val vm = read("ui/passkeys/PasskeysViewModel.kt")
        val dialog = read("ui/passkeys/EditPasskeyCredentialIdDialog.kt")
        assertTrue("列表行要按 row.isCredentialIdDamaged 标出损坏", screen.contains("row.isCredentialIdDamaged"))
        assertTrue("详情框要展示损坏告警", screen.contains("passkey_credential_id_damaged_warning"))
        assertTrue("编辑入口要按库类型（KDBX）开放", screen.contains("canEditCredentialId = state.isKdbx"))
        assertTrue("页面要挂编辑对话框", screen.contains("EditPasskeyCredentialIdDialog("))
        assertTrue("保存后要有 Snackbar 反馈", screen.contains("PasskeyEventSnackbar("))
        assertTrue("ViewModel 要提供 updateCredentialId", vm.contains("fun updateCredentialId("))
        assertTrue(
            "编辑写回必须走 updateFido2Credentials（KDBX 侧走 applyPasskeys）",
            vm.contains("itemRepository.updateFido2Credentials(vaultId, target.id, updated)"),
        )
        assertTrue("ViewModel 载入时要记录损坏计数", vm.contains("damagedCredentialIds="))
        assertTrue("对话框保存前校验归一结果", dialog.contains("PasskeyCredentialIdRepair.parseUserInput(input)"))
        assertTrue("非法输入不得允许保存", dialog.contains("enabled = parsed is PasskeyCredentialIdRepair.Parsed.Ok"))
    }

    @Test
    fun `断言前日志点明损坏原因`() {
        val activity = read("passkey/PasskeyGetActivity.kt")
        assertTrue(
            "签名前要识别 null UUID 占位并写日志（便于现场定位，而不是当成签名 bug）",
            activity.contains("PasskeyCredentialIdRepair.isDamaged(cred.credentialId)"),
        )
    }
}
