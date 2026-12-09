package io.vaultix.vaultix.ui.common

import io.vaultix.model.VaultItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 钉住虚拟筹码的互斥高亮 / 点击映射 / marker 残留守卫。 */
class FormTypeChoiceTest {

    @Test
    fun `登录与WiFi底层同类型但高亮互斥`() {
        assertEquals(
            FormTypeChoice.Wifi,
            selectedChoice(VaultItemType.Login, wifiEnabled = true, barcodeEnabled = false),
        )
        assertEquals(
            FormTypeChoice.Real(VaultItemType.Login),
            selectedChoice(VaultItemType.Login, wifiEnabled = false, barcodeEnabled = false),
        )
    }

    @Test
    fun `安全笔记与条码底层同类型但高亮互斥`() {
        assertEquals(
            FormTypeChoice.Barcode,
            selectedChoice(VaultItemType.SecureNote, wifiEnabled = false, barcodeEnabled = true),
        )
        assertEquals(
            FormTypeChoice.Real(VaultItemType.SecureNote),
            selectedChoice(VaultItemType.SecureNote, wifiEnabled = false, barcodeEnabled = false),
        )
    }

    @Test
    fun `两个模式同时为真时WiFi优先不出现双高亮`() {
        // 防御态：状态意外同时为真时也只高亮一枚，界面不会出现两个选中筹码。
        assertEquals(
            FormTypeChoice.Wifi,
            selectedChoice(VaultItemType.Login, wifiEnabled = true, barcodeEnabled = true),
        )
    }

    @Test
    fun `点击WiFi映射到Login且关闭条码`() {
        val selection = FormTypeChoice.Wifi.toSelection()
        assertEquals(VaultItemType.Login, selection.type)
        assertTrue(selection.wifiEnabled)
        assertFalse(selection.barcodeEnabled)
    }

    @Test
    fun `点击条码映射到SecureNote且关闭WiFi`() {
        val selection = FormTypeChoice.Barcode.toSelection()
        assertEquals(VaultItemType.SecureNote, selection.type)
        assertFalse(selection.wifiEnabled)
        assertTrue(selection.barcodeEnabled)
    }

    @Test
    fun `切真实类型时两个模式都关闭清marker`() {
        val selection = FormTypeChoice.Real(VaultItemType.Identity).toSelection()
        assertEquals(VaultItemType.Identity, selection.type)
        assertFalse(selection.wifiEnabled)
        assertFalse(selection.barcodeEnabled)
    }

    @Test
    fun `筹码列表为5真实加2虚拟`() {
        val choices = buildChoices(VaultItemType.entries.toList())
        assertEquals(7, choices.size)
        assertEquals(FormTypeChoice.Wifi, choices[5])
        assertEquals(FormTypeChoice.Barcode, choices[6])
    }
}
