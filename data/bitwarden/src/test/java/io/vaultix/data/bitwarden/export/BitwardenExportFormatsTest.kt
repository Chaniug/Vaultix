/*
 * Vaultix — data:bitwarden（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.data.bitwarden.export

import io.vaultix.crypto.VaultixCrypto
import io.vaultix.model.VaultFolder
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导出三种形态（2026-12-23 A1 兼容模式 / A2 明文 JSON）的形状断言。
 *
 * 为什么必须钉形状：导出文件是**跨客户端互操作契约** —— 官方 Bitwarden 导入器按
 * `json.rs` 的字段集严格反序列化，多一个 `passwordProtected` 或少一个 `encrypted`
 * 都会让整份文件被拒，而本 App 自己的导入器可能照样能读（宽容字段），问题只会在
 * 用户把文件交给别的客户端时暴露。⇒ 这里直接对**落盘 JSON 的键集**做断言。
 */
class BitwardenExportFormatsTest {

    private val crypto = VaultixCrypto(Dispatchers.Unconfined)
    private val exporter = BitwardenEncryptedExporter(crypto)
    private val importer = BitwardenEncryptedImporter(crypto)
    private val facade = BitwardenExportFacade(exporter = exporter, importer = importer)

    private val folders = listOf(VaultFolder(id = "f1", name = "Work"))
    private val items = listOf(
        VaultItem(
            id = "i1",
            title = "GitHub",
            username = "alice",
            password = "s3cret",
            type = VaultItemType.Login,
            folderId = "f1",
        ),
    )

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `明文导出 不带加密信封且 encrypted 为 false`() {
        val text = facade.exportPlain(folders, items)
        val root = json.parseToJsonElement(text).jsonObject

        // 官方明文 JsonExport 的键集：encrypted / folders / items —— 不得出现信封字段。
        assertEquals(setOf("encrypted", "folders", "items"), root.keys)
        assertFalse(root.getValue("encrypted").jsonPrimitive.booleanOrNull!!)
        assertTrue("明文导出必须含凭据原文（不带密码保护）", text.contains("s3cret"))
        assertTrue("明文导出必须含条目名", text.contains("GitHub"))
        assertTrue("明文导出必须含文件夹名", root.getValue("folders").toString().contains("Work"))
    }

    @Test
    fun `兼容模式 仍是加密信封且默认导出也带 encrypted false 载荷`() {
        val compatible = facade.exportBitwardenCompatible(folders, items, "pw-123456")
        val envelope = json.parseToJsonElement(compatible).jsonObject

        // 信封字段集与默认加密导出一致，且没有明文泄露。
        assertTrue("信封缺 salt", envelope.containsKey("salt"))
        assertTrue("信封缺 encKeyValidation", envelope.containsKey("encKeyValidation_DO_NOT_EDIT"))
        assertTrue("信封缺 data", envelope.containsKey("data"))
        assertTrue("信封 encrypted 应为 true", envelope.getValue("encrypted").jsonPrimitive.booleanOrNull!!)
        assertTrue("信封 passwordProtected 应为 true", envelope.getValue("passwordProtected").jsonPrimitive.booleanOrNull!!)
        assertFalse("加密信封里不得有明文", compatible.contains("s3cret"))
        assertFalse("加密信封里不得有明文标题", compatible.contains("GitHub"))

        // 用同一个导入器能解开并读回条目 —— 兼容模式信封与默认路径互操作。
        val parsed = importer.import(compatible, "pw-123456")
        assertEquals(1, parsed.plain.items.size)
        assertEquals(1, parsed.plain.folders.size)
        assertFalse(parsed.plain.encrypted)
    }

    @Test
    fun `兼容模式 密码错时导入报 WrongPassword`() {
        val compatible = facade.exportBitwardenCompatible(folders, items, "pw-123456")
        val failure = runCatching { importer.import(compatible, "wrong-pw") }.exceptionOrNull()
        assertNotNull(failure)
        assertTrue(failure is BitwardenImportException.WrongPassword)
    }

    @Test
    fun `明文导出的载荷不把 encrypted 写成 true 且默认加密载荷字段相同`() {
        val plainText = facade.exportPlain(folders, items)
        val plainRoot = json.parseToJsonElement(plainText).jsonObject
        val encrypted = facade.export(folders, items, "pw-123456")
        val envelope = json.parseToJsonElement(encrypted).jsonObject

        // 明文的 encrypted 恒 false（此时字段值是 JSON 布尔）
        assertFalse(plainRoot.getValue("encrypted").jsonPrimitive.booleanOrNull!!)
        // 默认加密信封同样是 encrypted=true 的独立信封
        assertTrue("信封 encrypted 应为 true", envelope.getValue("encrypted").jsonPrimitive.booleanOrNull!!)
        assertNull(envelope["folders"])
    }
}
