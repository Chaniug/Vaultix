package io.vaultix.data.repository

import io.mockk.every
import io.mockk.mockk
import io.vaultix.datastore.SecureCredentialStore
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HouseLockLegacyCleanupTest {

    @Test
    fun `升级清理只删退役键与目录_绝不删门锁信封与房间信封`() = runTest {
        val data = ConcurrentHashMap<String, String>()
        val credentials = mockk<SecureCredentialStore>(relaxed = true)
        every { credentials.getString(any()) } answers { data[firstArg()] }
        every { credentials.putString(any(), any()) } answers { data[firstArg()] = secondArg() }
        every { credentials.remove(any()) } answers { data.remove(firstArg<String>()) }
        every { credentials.keysWithPrefix(any()) } answers {
            data.keys.filter { it.startsWith(firstArg<String>()) }.toList()
        }
        data["house_lock_auto"] = "auto-blob"
        data["house_user_locked::v1"] = "1"
        data["house_lock_fingerprint"] = "fp-envelope"
        data["house_lock_pin"] = "pin-envelope"
        data["house_room::v1"] = "room-envelope"

        val dir = Files.createTempDirectory("vx-cleanup-test").toFile()
        try {
            val kdfDir = File(dir, "kdf_derived").apply { mkdirs() }
            File(kdfDir, "cached.key").writeText("derived")
            val context = mockk<android.content.Context>(relaxed = true)
            every { context.filesDir } returns dir

            HouseLockLegacyCleanup(context, credentials).runIfNeeded()

            assertFalse(data.containsKey("house_lock_auto"))
            assertFalse(data.keys.any { it.startsWith("house_user_locked::") })
            assertTrue(data.containsKey("house_lock_fingerprint"))
            assertTrue(data.containsKey("house_lock_pin"))
            assertTrue(data.containsKey("house_room::v1"))
            assertFalse("kdf_derived 目录应被删除", kdfDir.exists())
            assertTrue("迁移完成标记已写入", data["house_lock_v2_cleanup_done"] == "1")
        } finally {
            dir.deleteRecursively()
        }
    }
}
