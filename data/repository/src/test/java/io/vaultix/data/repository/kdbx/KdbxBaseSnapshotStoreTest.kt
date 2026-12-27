package io.vaultix.data.repository.kdbx

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KdbxBaseSnapshotStoreTest {

    @Test
    fun `文件实现保存覆盖读取一致且不残留临时文件`() = runTest {
        val dir = kotlin.io.path.createTempDirectory("kdbx-base-snap").toFile().apply { deleteOnExit() }
        val store = FileKdbxBaseSnapshotStore(dir)
        val first = byteArrayOf(1, 2, 3, 4, 5)
        val second = byteArrayOf(9, 8, 7, 6)

        store.save("vault-1", first)
        assertArrayEquals(first, store.load("vault-1"))
        store.save("vault-1", second)
        assertArrayEquals(second, store.load("vault-1"))
        assertEquals(1, dir.listFiles().orEmpty().size)
        assertFalse(dir.listFiles().orEmpty().any { it.name.endsWith(".tmp") })

        store.clear("vault-1")
        assertNull(store.load("vault-1"))
    }

    @Test
    fun `密文Base快照不含输入之外内容且空字节忽略`() = runTest {
        val store = InMemoryKdbxBaseSnapshotStore()
        store.save("v", byteArrayOf())
        assertNull(store.load("v"))
        val data = ByteArray(64) { (it * 3).toByte() }
        store.save("v", data)
        data.fill(0)
        assertEquals(64, store.load("v")!!.size)
        assertTrue(store.load("v")!!.any { it.toInt() != 0 })
    }
}
