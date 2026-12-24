/*
 * Vaultix — app:ui · settings (test)
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 生物识别不可用的细分原因（2026-12-25 借鉴 Keepass2Android #3388「弱生物识别硬件」提示）。
 *
 * 以前只有一个 `deviceCanAuthenticate(): Boolean`，把「无硬件 / 未录入 / 只有弱生物识别
 * （Class 2，如 2D 人脸）/ 需系统安全更新 / 硬件暂时不可用」全部压成一句
 * 「本设备未设置锁屏或生物识别」—— 用户不知道去哪修。
 *
 * 这里用源码形状钉住：枚举与探测函数在位、`biometricSummary` 按原因分支、
 * 调用点把原因传进去（防止有人把它退化成 boolean）。
 */
class BiometricUnavailableReasonTest {

    private val mainDir = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val javaDir = File(mainDir, "java")

    private fun read(rel: String): String = File(javaDir, rel).readText()

    @Test
    fun `生物识别不可用原因枚举与探测区分弱硬件`() {
        val prompter = read("io/vaultix/vaultix/ui/common/BiometricPrompter.kt")
        assertTrue(
            "必须定义 BiometricUnavailableReason 枚举",
            prompter.contains("enum class BiometricUnavailableReason"),
        )
        for (reason in listOf(
            "NoHardware",
            "NotEnrolled",
            "WeakOnly",
            "SecurityUpdateRequired",
            "HardwareUnavailable",
        )) {
            assertTrue("枚举缺少 $reason", prompter.contains(reason))
        }
        assertTrue(
            "必须先用 BIOMETRIC_STRONG（与 deviceCanAuthenticate 同口径）",
            prompter.contains("BiometricManager.Authenticators.BIOMETRIC_STRONG"),
        )
        assertTrue(
            "强生物识别不成功时再探测 BIOMETRIC_WEAK 判弱硬件",
            prompter.contains("BiometricManager.Authenticators.BIOMETRIC_WEAK"),
        )
        assertTrue(
            "必须把 SecurityUpdateRequired 映射出来",
            prompter.contains("BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED"),
        )
        assertTrue(
            "必须把 NO_HARDWARE 映射出来",
            prompter.contains("BIOMETRIC_ERROR_NO_HARDWARE"),
        )
    }

    @Test
    fun `解锁方式页把不可用原因传入并按原因给文案`() {
        val dialogs = read("io/vaultix/vaultix/ui/settings/QuickUnlockDialogs.kt")
        assertTrue(
            "QuickUnlockSettingsRows 必须接收 biometricUnavailableReason 参数",
            dialogs.contains("biometricUnavailableReason: BiometricUnavailableReason"),
        )
        assertTrue(
            "biometricSummary 必须按不可用原因分支",
            dialogs.contains("BiometricUnavailableReason.WeakOnly ->"),
        )
        assertTrue(
            "弱硬件原因必须给出专属文案（不能落回笼统的「不支持」）",
            dialogs.contains("quick_unlock_biometric_weak_only"),
        )
        val screen = read("io/vaultix/vaultix/ui/settings/UnlockMethodScreen.kt")
        assertTrue(
            "解锁方式页必须把探测结果传进去（别又退回 boolean）",
            screen.contains("biometricUnavailableReason = biometricUnavailableReason(context)"),
        )
    }
}
