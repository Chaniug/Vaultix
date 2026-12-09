/*
 * Vaultix — core:model (test)
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 钉住 WiFi marker 的判定 / 往返 / 不污染普通字段契约。 */
class WifiEntryTest {

    @Test
    fun `空字段列表不是WiFi`() {
        assertFalse(WifiEntry.isWifi(VaultItem(id = "1", title = "x")))
        assertNull(WifiEntry.metaOf(VaultItem(id = "1", title = "x")))
    }

    @Test
    fun `带marker即判定为WiFi且往返无损`() {
        val meta = VaultWifiMeta(auth = "WPA", hidden = true, raw = "")
        val fields = WifiEntry.withMeta(emptyList(), meta)
        assertTrue(WifiEntry.isWifi(fields))
        assertEquals(meta, WifiEntry.metaOf(fields))
        assertEquals(1, fields.size)
        assertEquals(WifiEntry.MARKER, fields[0].name)
    }

    @Test
    fun `写入marker保留原有自定义字段`() {
        val existing = VaultCustomField(name = "备注键", value = "v", type = CustomFieldType.Text)
        val result = WifiEntry.withMeta(
            listOf(existing),
            VaultWifiMeta(auth = "NONE"),
        )
        assertEquals(2, result.size)
        assertEquals(existing, result[0])
        assertTrue(WifiEntry.isWifi(result))
    }

    @Test
    fun `重复写入marker替换值不重复追加`() {
        val first = WifiEntry.withMeta(emptyList(), VaultWifiMeta(auth = "WPA"))
        val second = WifiEntry.withMeta(first, VaultWifiMeta(auth = "WEP", hidden = true))
        assertEquals(1, second.size)
        assertEquals(VaultWifiMeta(auth = "WEP", hidden = true), WifiEntry.metaOf(second))
    }

    @Test
    fun `移除marker后不再是WiFi`() {
        val with = WifiEntry.withMeta(
            listOf(VaultCustomField(name = "k", value = "v")),
            VaultWifiMeta(auth = "WPA"),
        )
        val without = WifiEntry.withoutMarker(with)
        assertEquals(1, without.size)
        assertEquals("k", without[0].name)
        assertFalse(WifiEntry.isWifi(without))
    }

    @Test
    fun `marker判定大小写不敏感`() {
        val upper = VaultCustomField(name = WifiEntry.MARKER.uppercase(), value = "{}")
        assertTrue(WifiEntry.isWifi(listOf(upper)))
    }

    @Test
    fun `损坏的JSON不抛异常且返回null`() {
        val broken = listOf(VaultCustomField(name = WifiEntry.MARKER, value = "not-json"))
        assertTrue(WifiEntry.isWifi(broken)) // 判定仍为 WiFi（字段存在）
        assertNull(WifiEntry.metaOf(broken)) // 但解析不出元数据
    }

    @Test
    fun `未知字段被忽略`() {
        val raw = """{"auth":"WPA","hidden":true,"raw":"","future":"x"}"""
        val fields = listOf(VaultCustomField(name = WifiEntry.MARKER, value = raw))
        assertEquals(
            VaultWifiMeta(auth = "WPA", hidden = true, raw = ""),
            WifiEntry.metaOf(fields),
        )
    }
}
