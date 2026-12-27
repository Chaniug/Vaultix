/*
 * Vaultix — data:kdbx (test)
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.data.kdbx

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** 钥匙坯开库的「按库单飞 + 同盐共享派生」并发回归（2026-12-27）。 */
class KdbxKeyMaterialSingleFlightTest {

    private val vaultId = "sf-vault-test"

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
    fun `并发两路开同一库_第二路在锁内复用第一路会话即使传错compositeKey也成功`() = runBlocking {
        val password = "single-flight-pass"
        val bytes = KdbxCreator.createEmpty(name = "单飞", password = password).bytes
        val material = KdbxKeyMaterial.verify(InMemorySource(bytes), password)!!

        val firstEnteredRead = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val readCalls = AtomicInteger(0)
        val gatedSource = object : KdbxFileSource by InMemorySource(bytes) {
            override suspend fun read(): ByteArray {
                if (readCalls.getAndIncrement() == 0) {
                    firstEnteredRead.complete(Unit)
                    releaseFirst.await()
                }
                return bytes
            }
        }

        val first = async(Dispatchers.Default) {
            KdbxKeyMaterial.unlock(vaultId, gatedSource, material.compositeKey)
        }
        firstEnteredRead.await()
        // 第二路故意传全 0 的错误 compositeKey：若不单飞而是各开各的，第二路必然开库失败。
        val wrongComposite = ByteArray(32)
        val second = async(Dispatchers.Default) {
            KdbxKeyMaterial.unlock(vaultId, InMemorySource(bytes), wrongComposite)
        }

        releaseFirst.complete(Unit)
        val r1 = withTimeout(15_000L) { first.await() }
        val r2 = withTimeout(15_000L) { second.await() }

        assertTrue("第一路应成功：$r1", r1.isSuccess)
        assertTrue("第二路必须搭车复用第一路会话（否则错 compositeKey 必失败）：$r2", r2.isSuccess)
        assertEquals(r1.getOrThrow().content.items.size, r2.getOrThrow().content.items.size)
        assertTrue(Kdbx.isUnlocked(vaultId))
    }

    @Test
    fun `预派生加速器可直接用于命中跳过KDF且kdfDigest与文件一致`() = runBlocking {
        val password = "pre-derive-pass"
        val bytes = KdbxCreator.createEmpty(name = "预派生", password = password).bytes
        val material = KdbxKeyMaterial.verify(InMemorySource(bytes), password)!!

        val derived = KdbxKeyMaterial.deriveFileAccelerator(bytes, material.compositeKey)
        assertTrue("预派生应返回加速器与摘要", derived != null)
        val (key, digest) = derived!!

        val opened = KdbxKeyMaterial.unlock(
            vaultId = vaultId,
            source = InMemorySource(bytes),
            compositeKey = material.compositeKey,
            cachedTransformedKey = key,
            expectedKdfDigest = digest,
        ).getOrThrow()
        assertTrue("用预派生加速器开库应命中跳过 KDF", opened.usedAccelerator)
        assertTrue(Kdbx.isUnlocked(vaultId))
    }

    private class InMemorySource(private val bytes: ByteArray) : KdbxFileSource {
        override suspend fun stat(): KdbxFileStat = KdbxFileStat(
            versionToken = "v1",
            sizeBytes = bytes.size.toLong(),
            remoteId = "mem",
            displayName = "sf.kdbx",
        )

        override suspend fun read(): ByteArray = bytes.copyOf()

        override suspend fun write(
            bytes: ByteArray,
            expectedVersion: String?,
            force: Boolean,
            failIfExists: Boolean,
        ): KdbxFileWriteResult =
            KdbxFileWriteResult(versionToken = "v2", sizeBytes = bytes.size.toLong(), remoteId = "mem")

        override suspend fun testConnection(): Result<Unit> = Result.success(Unit)
    }
}
