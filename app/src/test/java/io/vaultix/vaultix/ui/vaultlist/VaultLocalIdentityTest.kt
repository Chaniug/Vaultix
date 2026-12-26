/*
 * Vaultix — app:test
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.vaultlist

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import io.vaultix.vaultix.ui.rules.stripComments
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 本地 KDBX 身份色在深浅模式下的固定色板门禁（2026-12-26 方案 A）。 */
class VaultLocalIdentityTest {

    private fun schemeOf(background: Color): ColorScheme =
        darkColorScheme().copy(background = background)

    @Test
    fun `深浅判定以生效色板的背景为准`() {
        assertFalse(isDarkColorScheme(schemeOf(Color(0xFFFAFBFD))))
        assertTrue(isDarkColorScheme(schemeOf(Color(0xFF101216))))
        assertTrue(isDarkColorScheme(schemeOf(Color(0xFF000000))))
        // 动态取色下壁纸可能把 tertiary 染成粉色，但背景仍是深色 ⇒ 判定不受影响。
        assertTrue(isDarkColorScheme(schemeOf(Color(0xFF0F0D10))))
    }

    @Test
    fun `本地库身份色脱离动态第三强调色并固定深浅双档`() {
        val source = stripComments(
            File("src/main/java/io/vaultix/vaultix/ui/vaultlist/VaultListScreen.kt").readText(),
        )
        val localBranch = source.substring(
            startIndex = source.indexOf("localKdbx ->"),
            endIndex = source.indexOf("else -> VaultIdentity(", startIndex = source.indexOf("localKdbx ->")),
        )
        assertFalse("本地库不得读受动态取色影响的 tertiary", localBranch.contains("scheme.tertiary"))
        assertTrue("本地库必须有固定深色强调色", localBranch.contains("LocalKdbxAccentDark"))
        assertTrue("本地库必须有固定浅色强调色", localBranch.contains("LocalKdbxAccentLight"))
        assertTrue("深色卡片 tint 必须单独压低",
            source.contains("CARD_TINT_ALPHA_DARK = 0.10f") &&
                source.contains("if (isDarkColorScheme(scheme)) CARD_TINT_ALPHA_DARK else CARD_TINT_ALPHA"))
        assertTrue("固定色板须与品牌固定 tertiary 同值（避免另起色系）",
            source.contains("LocalKdbxAccentDark = Color(0xFF9CC5A6)") &&
                source.contains("LocalKdbxContainerDark = Color(0xFF24462F)") &&
                source.contains("LocalKdbxAccentLight = Color(0xFF3F6B4A)") &&
                source.contains("LocalKdbxContainerLight = Color(0xFFE4EDE6)"))
    }

    @Test
    fun `库列表布局方案A的纵向节奏与内联添加入口不被破坏`() {
        val source = stripComments(
            File("src/main/java/io/vaultix/vaultix/ui/vaultlist/VaultListScreen.kt").readText(),
        )
        assertFalse("不得恢复右下悬浮 ExtendedFAB", source.contains("ExtendedFloatingActionButton"))
        assertFalse("独立路由不压悬浮底栏，不得过度预留 118dp inset",
            source.contains("rememberBottomDockInset"))
        assertTrue("添加入口必须内联在列表末尾",
            source.contains("private fun AddVaultInlineRow(") &&
                source.contains("item(key = \"vault-list-add\")"))
        assertTrue("静止态隐藏上沿色条、水印降到 4%",
            source.contains("BAR_ALPHA_IDLE = 0f") && source.contains("WATERMARK_ALPHA = 0.04f"))
        assertTrue("卡片间距收到 14dp、底部留白收到 32dp",
            source.contains("VAULT_CARD_GAP = 14.dp") &&
                source.contains("bottom = Spacing.xl + Spacing.sm"))
    }
}
