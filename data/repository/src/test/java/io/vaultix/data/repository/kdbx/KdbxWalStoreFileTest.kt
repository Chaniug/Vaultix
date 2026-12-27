/*
 * Vaultix — data:repository 单测
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.data.repository.kdbx

import io.vaultix.model.VaultItem
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** `FileKdbxWalStore` 真实落盘、跨实例（进程死亡重开）恢复、原子改名与 fsync 契约。 */
class KdbxWalStoreFileTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** 测试加解密假实现（非安全用途，只验证落盘字节与重放恢复一一对应）。 */
    private val fakeCrypto = object : KdbxWalCrypto {
        override fun encrypt(plain: ByteArray): ByteArray =
            plain.map { (it.toInt() xor KEY_MASK).toByte() }.toByteArray()

        override fun decrypt(data: ByteArray): ByteArray =
            data.map { (it.toInt() xor KEY_MASK).toByte() }.toByteArray()
    }

    @Test
    fun `append落盘后_新实例无需共享内存即可按序读回全部未清理记录`() = runTest {
        val dir = folder.newFolder("wal")
        val store1 = FileKdbxWalStore(dir, fakeCrypto)

        val s1 = store1.append("vault-1", KdbxWalRecord(kind = KdbxWalKinds.SOFT_DELETE, itemId = "kdbx-entry:a"))
        val s2 = store1.append("vault-1", createRecord("账号A"))
        val s3 = store1.append("vault-1", KdbxWalRecord(kind = KdbxWalKinds.PURGE, itemId = "kdbx-entry:b"))
        assertTrue(s1 in 1L until s2 && s2 < s3)

        // 模拟进程被强杀后重启：全新实例、无内存缓存，从磁盘恢复。
        val store2 = FileKdbxWalStore(dir, fakeCrypto)
        val recovered = store2.pending("vault-1")
        assertEquals(listOf(s1, s2, s3), recovered.map { it.seq })
        assertEquals(KdbxWalKinds.SOFT_DELETE, recovered[0].record.kind)
        assertEquals("账号A", recovered[1].record.item?.title)
        assertEquals("kdbx-entry:b", recovered[2].record.itemId)
        assertFalse(dir.listFiles().orEmpty().any { it.name.endsWith(".tmp") })

        // 落盘自清到 s2 后，重启实例只保留 s3。
        store2.clearUpTo("vault-1", s2)
        assertEquals(listOf(s3), store2.pending("vault-1").map { it.seq })

        // 新实例继续追加，序号基于磁盘最大序号递增，绝不覆盖旧序号。
        val s4 = store2.append("vault-1", createRecord("账号B"))
        assertTrue(s4 > s3)
        assertEquals(listOf(s3, s4), store2.pending("vault-1").map { it.seq })
    }

    @Test
    fun `WAL写入路径必须包含flush与fd_sync且rename后才返回序号`() {
        val root = generateSequence(File(".").canonicalFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }
        val src = File(
            root,
            "data/repository/src/main/java/io/vaultix/data/repository/kdbx/KdbxWalStore.kt",
        ).readText()
        assertTrue(src.contains("writeFileAndSync(tmp, encrypted)"))
        assertTrue(src.contains("output.flush()"))
        assertTrue(src.contains("output.fd.sync()"))
        // 调用点顺序：先 writeFileAndSync 确保内容落盘，再 renameTo 改目录项。
        assertTrue(
            src.indexOf("writeFileAndSync(tmp, encrypted)") in 0 until src.indexOf("tmp.renameTo(target)"),
        )
    }

    private fun createRecord(title: String) = KdbxWalRecord(
        kind = KdbxWalKinds.CREATE,
        item = VaultItem(
            id = "kdbx-entry:fixed-uuid-1",
            title = title,
            username = "user",
            password = "pass",
        ),
    )

    private companion object {
        const val KEY_MASK = 0x5A
    }
}
