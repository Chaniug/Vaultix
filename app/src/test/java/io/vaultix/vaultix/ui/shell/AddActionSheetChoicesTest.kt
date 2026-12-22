/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.shell

import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.ui.common.FormTypeChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 方案 C（2026-12-22）：加号面板「其他类型」图标行的候选集合。 */
class AddActionSheetChoicesTest {

    @Test
    fun `每个Tab都是4真实类型加WiFi加条码共6枚`() {
        listOf(
            VaultixNavItem.Passwords,
            VaultixNavItem.Authenticator,
            VaultixNavItem.CardWallet,
            VaultixNavItem.Settings,
        ).forEach { tab ->
            val choices = standaloneChoices(tab)
            assertEquals(6, choices.size)
            assertEquals(4, choices.count { it is FormTypeChoice.Real })
            assertTrue(choices.contains(FormTypeChoice.Wifi))
            assertTrue(choices.contains(FormTypeChoice.Barcode))
        }
    }

    @Test
    fun `密码页排除真实Login但保留WiFi`() {
        val choices = standaloneChoices(VaultixNavItem.Passwords)
        assertFalse(choices.contains(FormTypeChoice.Real(VaultItemType.Login)))
        assertTrue(choices.contains(FormTypeChoice.Wifi))
    }

    @Test
    fun `卡包页排除真实Card`() {
        val choices = standaloneChoices(VaultixNavItem.CardWallet)
        assertFalse(choices.contains(FormTypeChoice.Real(VaultItemType.Card)))
        assertTrue(choices.contains(FormTypeChoice.Real(VaultItemType.Login)))
    }

    @Test
    fun `验证码页排除真实Login`() {
        val choices = standaloneChoices(VaultixNavItem.Authenticator)
        assertFalse(choices.contains(FormTypeChoice.Real(VaultItemType.Login)))
    }
}
