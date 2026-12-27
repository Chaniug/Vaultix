/*
 * Vaultix — data:kdbx (test)
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.data.kdbx

import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 「钥匙坯」开库与写回的门禁（2026-12-27 定稿 §3 / 批次 1）。
 *
 * 最重要的一条是 [钥匙坯会话写回后用真实原密码复开内容完整]：它证明
 * 占位 Credentials 没有漏进写回链路，绝不产生「写坏库」事故。
 */
class KdbxKeyMaterialTest {

    private val vaultId = "kv-bridge-test-vault"

    @Before
    fun setUp() {
        Kdbx.lockAll()
        KdbxTransformKeyCache.clear()
    }

    @After
    fun tearDown() {
        Kdbx.lockAll()
    }

    @Test
    fun `只验取钥匙坯与真实成功凭据的compositeKey逐字节一致`() = runBlocking {
        val password = "master-密码-abc"
        val keyFile = ByteArray(32) { (it + 7).toByte() }
        val bytes = KdbxCreator.createEmpty(name = "钥匙坯一致性", password = password, keyFileBytes = keyFile).bytes

        val opened = KdbxOpener.open(bytes, password, keyFile).getOrThrow()
        val expectedComposite = KotpassKdfBridge.compositeKey(opened.credentials)
        val verified = KdbxOpener.verifyKeyMaterial(bytes, password, keyFile)

        assertNotNull(verified)
        assertArrayEquals(expectedComposite, verified!!.compositeKey)
        assertNotNull("刚跑完真实 KDF，内存加速器应当可直接取到", verified.transformedKey)
        assertEquals(32, verified.transformedKey!!.size)
    }

    @Test
    fun `加速器摘要匹配时真的跳过KDF_塞错加速器会解不开`() = runBlocking {
        val password = "correct-horse-battery"
        val source = MemorySource(KdbxCreator.createEmpty(name = "加速器", password = password).bytes)
        val material = KdbxKeyMaterial.verify(source, password)!!

        // 塞入 32 字节全 0x99 的假加速器 + 正确摘要 ⇒ 若代码偷偷跑了 KDF 就会成功，这里必须失败。
        val poisoned = ByteArray(KEY_MATERIAL_BYTES) { 0x99.toByte() }
        val poisonedResult = KdbxKeyMaterial.unlock(
            vaultId = vaultId,
            source = source,
            compositeKey = material.compositeKey,
            cachedTransformedKey = poisoned,
            expectedKdfDigest = material.kdfDigest,
        )
        assertTrue("错加速器若也能解开，说明根本没有走加速器跳过逻辑", poisonedResult.isFailure)
        assertFalse(Kdbx.isUnlocked(vaultId))

        // 正确的加速器 + 正确摘要 ⇒ 命中成功且 usedAccelerator = true。
        val hit = KdbxKeyMaterial.unlock(
            vaultId = vaultId,
            source = source,
            compositeKey = material.compositeKey,
            cachedTransformedKey = material.transformedKey,
            expectedKdfDigest = material.kdfDigest,
        ).getOrThrow()
        assertTrue(hit.usedAccelerator)
        assertTrue(Kdbx.isUnlocked(vaultId))
    }

    @Test
    fun `摘要失配时自动用compositeKey重算_错加速器也不影响成功`() = runBlocking {
        val password = "salt-change-proof"
        val source = MemorySource(KdbxCreator.createEmpty(name = "换盐", password = password).bytes)
        val material = KdbxKeyMaterial.verify(source, password)!!
        val wrongDigest = ByteArray(KEY_MATERIAL_BYTES) { 0x11 }
        val poisonedKey = ByteArray(KEY_MATERIAL_BYTES) { 0x22 }

        val res = KdbxKeyMaterial.unlock(
            vaultId = vaultId,
            source = source,
            compositeKey = material.compositeKey,
            cachedTransformedKey = poisonedKey,
            expectedKdfDigest = wrongDigest,
        ).getOrThrow()

        assertFalse(res.usedAccelerator)
        assertArrayEquals(material.transformedKey, res.transformedKey)
        assertTrue(Kdbx.isUnlocked(vaultId))
    }

    @Test
    fun `金牌测试_钥匙坯会话写回后用真实原密码复开内容完整`() = runBlocking {
        val password = "gold-standard-pw-2026"
        val source = MemorySource(KdbxCreator.createEmpty(name = "写回金牌", password = password).bytes)
        val material = KdbxKeyMaterial.verify(source, password)!!

        KdbxKeyMaterial.unlock(
            vaultId = vaultId,
            source = source,
            compositeKey = material.compositeKey,
            cachedTransformedKey = material.transformedKey,
            expectedKdfDigest = material.kdfDigest,
        ).getOrThrow().let { assertTrue(it.usedAccelerator) }

        val pending = Kdbx.createItem(
            vaultId = vaultId,
            folderId = null,
            item = VaultItem(
                id = "11111111-2222-3333-4444-555555555555",
                title = "由钥匙坯会话新建",
                type = VaultItemType.Login,
            ),
        ).getOrThrow()

        // 主写路径的往返自检必须过（占位 Credentials 若被误用在这里就会暴露）。
        val checked = Kdbx.verifyWrite(vaultId, pending.bytes)
        assertTrue("往返自检必须安全可写：${checked}", checked.isSuccess)

        // 保存后的信封加速器应当已刷新为最新（换盐后的新派生值），供上层回写房间信封。
        val snap = KdbxKeyMaterial.snapshot(vaultId)
        assertNotNull(snap)
        assertArrayEquals(material.compositeKey, snap!!.compositeKey)

        source.current = pending.bytes
        Kdbx.lock(vaultId)
        assertNull(KdbxKeyMaterial.snapshot(vaultId))

        // 用真实原密码走旧密码路径复开 —— 这是用户唯一不会丢数据的最终判据。
        val reopened = Kdbx.unlock(vaultId, source, password).getOrThrow()
        assertTrue(reopened.items.any { it.title == "由钥匙坯会话新建" })
    }

    @Test
    fun `钥匙坯会话拉取远端换盐新字节时reopen用同一compositeKey成功`() = runBlocking {
        val password = "pull-reopen-test"
        val originBytes = KdbxCreator.createEmpty(name = "远端同步", password = password).bytes
        val source = MemorySource(originBytes)
        val material = KdbxKeyMaterial.verify(source, password)!!

        KdbxKeyMaterial.unlock(
            vaultId = vaultId,
            source = source,
            compositeKey = material.compositeKey,
        ).getOrThrow().let { assertNotNull(it.content) }

        // 用另一份带新盐的文件（同密码同 compositeKey）模拟远端同步下来的新版本。
        val remoteBytes = KdbxCreator.createEmpty(name = "远端同步", password = password).bytes
        Kdbx.replaceSession(vaultId, remoteBytes)
        assertTrue(Kdbx.isUnlocked(vaultId))
    }

    @Test
    fun `错误compositeKey开库失败且不产生会话`() = runBlocking {
        val source = MemorySource(KdbxCreator.createEmpty(name = "错钥匙", password = "pw").bytes)
        val wrongComposite = ByteArray(KEY_MATERIAL_BYTES) { 0x77 }
        val res = KdbxKeyMaterial.unlock(vaultId = vaultId, source = source, compositeKey = wrongComposite)
        assertTrue(res.isFailure)
        assertFalse(Kdbx.isUnlocked(vaultId))
    }

    private class MemorySource(
        @Volatile var current: ByteArray,
    ) : KdbxFileSource {
        override suspend fun stat(): KdbxFileStat = KdbxFileStat(sizeBytes = current.size.toLong())

        override suspend fun read(): ByteArray = current.copyOf()

        override suspend fun write(
            bytes: ByteArray,
            expectedVersion: String?,
            force: Boolean,
            failIfExists: Boolean,
        ): KdbxFileWriteResult {
            current = bytes.copyOf()
            return KdbxFileWriteResult(sizeBytes = bytes.size.toLong())
        }

        override suspend fun testConnection(): Result<Unit> = Result.success(Unit)
    }

}
