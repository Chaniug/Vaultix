/*
 * Vaultix — data:kdbx (test)
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.data.kdbx

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 前台手动切库优先：后台预热让路回归。 */
class KdbxKeyMaterialForegroundPriorityTest {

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
    fun `前台开库未结束时_后台预热先让路不读取文件源`() = runBlocking {
        val password = "yield-pass-123"
        val bytes = KdbxCreator.createEmpty(name = "让位", password = password).bytes
        val material = KdbxKeyMaterial.verify(InMemorySource(bytes), password)!!

        val fgEntered = CompletableDeferred<Unit>()
        val releaseFg = CompletableDeferred<Unit>()
        val fgSource = object : KdbxFileSource by InMemorySource(bytes) {
            override suspend fun read(): ByteArray {
                fgEntered.complete(Unit)
                releaseFg.await()
                return bytes
            }
        }
        val bgReads = AtomicInteger(0)
        val bgSource = object : KdbxFileSource by InMemorySource(bytes) {
            override suspend fun read(): ByteArray {
                bgReads.incrementAndGet()
                return bytes
            }
        }

        val fg = async(Dispatchers.Default) {
            KdbxKeyMaterial.unlock("fg-vault", fgSource, material.compositeKey)
        }
        fgEntered.await()

        val bg = async(Dispatchers.Default) {
            KdbxKeyMaterial.unlock("bg-vault", bgSource, material.compositeKey, isBackground = true)
        }
        delay(500)
        assertEquals("前台开库期间后台预热不得读取源文件抢占资源", 0, bgReads.get())

        releaseFg.complete(Unit)
        assertTrue(withTimeout(30_000L) { fg.await() }.isSuccess)
        assertTrue(withTimeout(30_000L) { bg.await() }.isSuccess)
        assertEquals(1, bgReads.get())
    }

    private class InMemorySource(private val bytes: ByteArray) : KdbxFileSource {
        override suspend fun stat(): KdbxFileStat = KdbxFileStat(
            versionToken = "v1",
            sizeBytes = bytes.size.toLong(),
            remoteId = "mem",
            displayName = "p.kdbx",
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
