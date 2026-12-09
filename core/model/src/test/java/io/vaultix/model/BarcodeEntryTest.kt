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

/** 钉住条码 marker 的判定 / 往返 / 不污染普通字段契约。 */
class BarcodeEntryTest {

    @Test
    fun `空字段列表不是条码`() {
        assertFalse(BarcodeEntry.isBarcode(VaultItem(id = "1", title = "x")))
        assertNull(BarcodeEntry.metaOf(VaultItem(id = "1", title = "x")))
    }

    @Test
    fun `带marker即判定为条码且往返无损`() {
        val meta = VaultBarcodeMeta(format = "CODE_128")
        val fields = BarcodeEntry.withMeta(emptyList(), meta)
        assertTrue(BarcodeEntry.isBarcode(fields))
        assertEquals(meta, BarcodeEntry.metaOf(fields))
        assertEquals(1, fields.size)
        assertEquals(BarcodeEntry.MARKER, fields[0].name)
    }

    @Test
    fun `写入marker保留原有自定义字段`() {
        val existing = VaultCustomField(name = "备注键", value = "v", type = CustomFieldType.Text)
        val result = BarcodeEntry.withMeta(listOf(existing), VaultBarcodeMeta())
        assertEquals(2, result.size)
        assertEquals(existing, result[0])
        assertTrue(BarcodeEntry.isBarcode(result))
    }

    @Test
    fun `重复写入marker替换值不重复追加`() {
        val first = BarcodeEntry.withMeta(emptyList(), VaultBarcodeMeta(format = "QR_CODE"))
        val second = BarcodeEntry.withMeta(first, VaultBarcodeMeta(format = "EAN_13"))
        assertEquals(1, second.size)
        assertEquals("EAN_13", BarcodeEntry.metaOf(second)?.format)
    }

    @Test
    fun `损坏marker值仍判定为条码但meta为null`() {
        val broken = listOf(VaultCustomField(name = BarcodeEntry.MARKER, value = "{not json"))
        assertTrue(BarcodeEntry.isBarcode(broken))
        assertNull(BarcodeEntry.metaOf(broken))
    }

    @Test
    fun `移除marker后不再判定为条码`() {
        val fields = BarcodeEntry.withMeta(emptyList(), VaultBarcodeMeta())
        assertTrue(BarcodeEntry.isBarcode(fields))
        val cleaned = BarcodeEntry.withoutMarker(fields)
        assertTrue(cleaned.isEmpty())
        assertFalse(BarcodeEntry.isBarcode(cleaned))
    }
}
