package io.vaultix.data.repository.kdbx

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.vaultix.data.kdbx.Kdbx
import io.vaultix.data.kdbx.KdbxFileSource
import io.vaultix.data.kdbx.KdbxFileStat
import io.vaultix.data.kdbx.KdbxFileWriteResult
import io.vaultix.data.repository.KdbxItemRepository
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.VaultEntity
import io.vaultix.model.VaultItem
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * KDBX 预写变更日志（WAL）端到端回归：证明「秒回列表」与「杀后台/锁库不丢数据」同时成立。
 */
class KdbxWalWriteBackTest {

    @After
    fun tearDown() {
        Kdbx.lockAll()
    }

    @Test
    fun `WAL先加密落盘且内存立即可见_不跑整库文件写入_后台合并后清WAL`() = runTest {
        val env = Env(autoSchedule = false)

        val result = env.repo.create(VAULT_ID, item("新加的密码", "secret-pw-123"))

        assertTrue("WAL 受理应立即成功：$result", result.isSuccess)
        // 内存会话已经可见新条目（列表回来立即可见），但还没写整库 kdbx 文件（未跑全库编码）。
        assertTrue(Kdbx.contentOf(VAULT_ID)!!.items.any { it.title == "新加的密码" })
        assertEquals(0, env.source.writes.size)
        // WAL 文件已在盘上，且内容被加密（不含标题/密码明文字节）。
        val walFiles = env.walDir.listFiles()!!.flatMap { dir -> dir.listFiles().orEmpty().asList() }
        assertEquals(1, walFiles.size)
        val raw = walFiles.single().readBytes()
        val rawText = raw.decodeToString()
        assertFalse("WAL 落盘必须加密，不得含明文标题", rawText.contains("新加的密码"))
        assertFalse("WAL 落盘必须加密，不得含明文密码", rawText.contains("secret-pw-123"))

        env.repo.flushPendingWal(VAULT_ID)
        assertEquals("后台合并落盘写了一次文件", 1, env.source.writes.size)
        assertFalse("落盘成功后 WAL 已清理", env.walStore.hasPending(VAULT_ID))
    }

    @Test
    fun `模拟保存后立刻杀后台_重开库后WAL自动重放且不重复_连改多笔合并落盘`() = runTest {
        val env = Env(autoSchedule = false)
        // 杀后台前连点 3 笔：新增 A、新增 B、再修改 A（均只落 WAL + 改内存）。
        val r1 = env.repo.create(VAULT_ID, item("条目A", "pw-A"))
        val r2 = env.repo.create(VAULT_ID, item("条目B", "pw-B"))
        assertTrue(r1.isSuccess && r2.isSuccess)
        val idA = Kdbx.contentOf(VAULT_ID)!!.items.first { it.title == "条目A" }.id
        env.repo.update(VAULT_ID, item("条目A改", "pw-A2").copy(id = idA))

        // 模拟进程被杀：直接锁掉内存会话（尚未落进 .kdbx 正式文件）。
        Kdbx.lockAll()
        assertEquals("旧磁盘文件不应含有没落盘的 WAL 条目", 0, env.source.writes.size)

        // 模拟下次冷启动重新解锁：从 source 里保存的原始库文件重新打开。
        Kdbx.unlock(VAULT_ID, env.source, PASSWORD).getOrThrow()
        assertFalse("未重放前内存里还没有 WAL 条目", Kdbx.contentOf(VAULT_ID)!!.items.any { it.title.startsWith("条目") })

        val recovered = env.repo.recoverWalForVault(VAULT_ID)
        assertEquals(3, recovered)
        assertTrue(Kdbx.contentOf(VAULT_ID)!!.items.any { it.title == "条目A改" && it.password == "pw-A2" })
        assertTrue(Kdbx.contentOf(VAULT_ID)!!.items.any { it.title == "条目B" })

        env.repo.flushPendingWal(VAULT_ID)
        assertEquals("3 笔未落盘改动合并成一次全库文件写入", 1, env.source.writes.size)
        assertFalse(env.walStore.hasPending(VAULT_ID))

        // 再调一次恢复也不应重复生成条目（幂等防线）。
        env.repo.recoverWalForVault(VAULT_ID)
        env.repo.flushPendingWal(VAULT_ID)
        assertEquals(1, Kdbx.contentOf(VAULT_ID)!!.items.count { it.title == "条目A改" })
        assertEquals(1, Kdbx.contentOf(VAULT_ID)!!.items.count { it.title == "条目B" })
    }

    @Test
    fun `锁库期间WAL不丢也不落盘_解锁重放恢复`() = runTest {
        val env = Env(autoSchedule = false)
        env.repo.create(VAULT_ID, item("锁前保存", "keep-me"))
        Kdbx.lock(VAULT_ID)

        env.repo.flushPendingWal(VAULT_ID)
        assertEquals(0, env.source.writes.size)
        assertTrue("锁库后 WAL 文件仍在盘上", env.walStore.hasPending(VAULT_ID))

        Kdbx.unlock(VAULT_ID, env.source, PASSWORD).getOrThrow()
        env.repo.recoverWalForVault(VAULT_ID)
        env.repo.flushPendingWal(VAULT_ID)
        assertEquals(1, env.source.writes.size)
        assertFalse(env.walStore.hasPending(VAULT_ID))
    }

    private fun item(title: String, password: String) = VaultItem(
        id = "",
        title = title,
        username = "user",
        password = password,
    )

    private class Env(autoSchedule: Boolean) {
        val root: File = kotlin.io.path.createTempDirectory("kdbx-wal-test").toFile().apply { deleteOnExit() }
        val walDir = File(root, "wal")
        val walStore = FileKdbxWalStore(rootDir = walDir, crypto = SimpleXorCrypto())
        private val vaultDao = mockk<VaultDao>(relaxed = true)
        private val cloudSync = mockk<KdbxCloudSyncCoordinator>(relaxed = true)
        val source = RecordingSource()
        val repo: KdbxItemRepository

        init {
            coEvery { vaultDao.get(VAULT_ID) } returns VaultEntity(
                id = VAULT_ID,
                kind = "KDBX",
                displayName = "WAL测试库",
                origin = VAULT_ID,
                account = null,
                revisionDate = null,
                createdAt = 0L,
            )
            every { cloudSync.hasCloudSource(VAULT_ID) } returns false
            every { cloudSync.fileSourceFor(VAULT_ID) } returns source
            repo = KdbxItemRepository(
                vaultDao = vaultDao,
                cloudSync = cloudSync,
                fileCache = mockk(relaxed = true),
                kdbxSessions = mockk(relaxed = true),
                autoUploader = mockk(relaxed = true),
                walStore = walStore,
            ).also { it.autoScheduleWalFlushForTesting = autoSchedule }
        }

        init {
            // 建库会把初始库字节写入 source，测试计数清零；文件内容保留在 source.lastBytes 供重开。
            kotlinx.coroutines.runBlocking {
                Kdbx.createVault(VAULT_ID, source, "WAL测试", PASSWORD).getOrThrow()
            }
            source.writes.clear()
        }
    }

    /** 仅单测用的可逆异或流（非加密安全实现，只验证「落盘字节不等于明文」与往返）。 */
    private class SimpleXorCrypto : KdbxWalCrypto {
        override fun encrypt(plain: ByteArray): ByteArray =
            ByteArray(plain.size) { (plain[it].toInt() xor 0x5A).toByte() }
        override fun decrypt(data: ByteArray): ByteArray =
            ByteArray(data.size) { (data[it].toInt() xor 0x5A).toByte() }
    }

    private class RecordingSource : KdbxFileSource {
        val writes = mutableListOf<ByteArray>()
        private var lastBytes: ByteArray? = null

        override suspend fun stat(): KdbxFileStat = KdbxFileStat(
            versionToken = "t",
            sizeBytes = (lastBytes?.size ?: 0).toLong(),
            remoteId = VAULT_ID,
            displayName = "wal.kdbx",
        )

        override suspend fun read(): ByteArray = lastBytes ?: error("库尚未初始化")

        override suspend fun testConnection(): Result<Unit> = Result.success(Unit)

        override suspend fun write(
            bytes: ByteArray,
            expectedVersion: String?,
            force: Boolean,
            failIfExists: Boolean,
        ): KdbxFileWriteResult {
            lastBytes = bytes.copyOf()
            writes += bytes
            return KdbxFileWriteResult(versionToken = "t", sizeBytes = bytes.size.toLong(), remoteId = VAULT_ID)
        }
    }

    private companion object {
        const val VAULT_ID = "content://test/wal-vault.kdbx"
        const val PASSWORD = "wal-test-master-password"
    }
}
