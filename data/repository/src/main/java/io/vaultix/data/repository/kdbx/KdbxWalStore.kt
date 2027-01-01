/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Licensed under the GNU General Public License v3 (or later).
 */
package io.vaultix.data.repository.kdbx

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.vaultix.common.logging.VaultixLog
import io.vaultix.model.VaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/** WAL 记录类型（覆盖条目增、改、软删、恢复、彻底删五种条目变更）。 */
object KdbxWalKinds {
    const val CREATE = "create"
    const val UPDATE = "update"
    const val SOFT_DELETE = "soft_delete"
    const val RESTORE = "restore"
    const val PURGE = "purge"
}

/**
 * 一条预写变更日志（WAL）记录。`create` 时 `item.id` 已预分配固定 `kdbx-entry:<uuid>`，
 * 重放幂等绝不重复建条目。明文只在内存出现，落盘前由 [KdbxWalCrypto] 加密。
 */
data class KdbxWalRecord(
    val kind: String,
    val item: VaultItem? = null,
    val itemId: String? = null,
) {
    fun toJsonString(): String {
        val obj = buildJsonObject {
            put("kind", JsonPrimitive(kind))
            item?.let { put("itemJson", JsonPrimitive(codecJson.encodeToString(VaultItem.serializer(), it))) }
            itemId?.let { put("itemId", JsonPrimitive(it)) }
        }
        return obj.toString()
    }

    companion object {
        private val codecJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun fromJsonString(raw: String): KdbxWalRecord {
            val obj = codecJson.parseToJsonElement(raw).jsonObject
            val kind = obj["kind"]?.jsonPrimitive?.content.orEmpty()
            val item = obj["itemJson"]?.jsonPrimitive?.content?.let { text ->
                codecJson.decodeFromString(VaultItem.serializer(), text)
            }
            val itemId = obj["itemId"]?.jsonPrimitive?.content
            return KdbxWalRecord(kind = kind, item = item, itemId = itemId)
        }
    }
}

/** 一条带单调序号的 WAL 记录。 */
data class PendingWalEntry(val seq: Long, val record: KdbxWalRecord)

/** WAL 对称加解密抽象（生产走 Android Keystore AES-GCM；单测用内存假实现）。 */
interface KdbxWalCrypto {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(data: ByteArray): ByteArray
}

/** 生产 Keystore 实现：专用别名 `vaultix_kdbx_wal_kek`（非生物绑定，解锁设备后可用），AES-256-GCM。 */
class KeystoreWalCrypto : KdbxWalCrypto {
    override fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain)
        return iv + body
    }

    override fun decrypt(data: ByteArray): ByteArray {
        require(data.size > IV_BYTES) { "WAL 密文长度异常" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_BITS, data, 0, IV_BYTES))
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
    }

    private fun secretKey(): javax.crypto.SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "vaultix_kdbx_wal_kek"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val KEY_SIZE_BITS = 256
    }
}

/**
 * KDBX 预写变更日志（WAL）存储：文件名即递增序号（零填充），每条独立加密落盘。
 *
 * ## 为什么按「一条一个序号文件」设计
 *
 * 无需任何数据库表或总索引文件：追加 = 写新序号文件（毫秒级原子 rename），
 * 落盘完成后清理 = 删除序号 `<= coveredSeq` 的文件。天然原子、无索引与数据不一致窗口。
 */
interface KdbxWalStore {
    suspend fun append(vaultId: String, record: KdbxWalRecord): Long
    suspend fun pending(vaultId: String): List<PendingWalEntry>
    suspend fun clearUpTo(vaultId: String, maxSeqInclusive: Long)
    suspend fun clearVault(vaultId: String)
    suspend fun hasPending(vaultId: String): Boolean
}

/** 基于私有目录的文件 WAL 实现（密文落盘，AES-GCM 加密）。 */
class FileKdbxWalStore(
    private val rootDir: File,
    private val crypto: KdbxWalCrypto,
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
) : KdbxWalStore {

    private val lock = Any()
    private val seqCounters = ConcurrentHashMap<String, AtomicLong>()

    override suspend fun append(vaultId: String, record: KdbxWalRecord): Long = withContext(Dispatchers.IO) {
        val bytes = record.toJsonString().toByteArray(Charsets.UTF_8)
        synchronized(lock) {
            val dir = vaultDir(vaultId).apply { if (!exists()) mkdirs() }
            val key = dir.absolutePath
            val counter = seqCounters.getOrPut(key) { AtomicLong(scanMaxSeq(dir)) }
            val seq = counter.updateAndGet { prev -> maxOf(prev + 1, scanMaxSeq(dir) + 1) }
            val encrypted = crypto.encrypt(bytes)
            val target = File(dir, fileName(seq))
            val tmp = File(dir, "${target.name}.tmp")
            // 文件内容必须 fsync 成功才算落盘（物理断电时只靠 OS page cache 会丢最后一条已返回 Queued 的写入）；
            // 失败如实抛出让上层报保存失败、不碰内存会话，绝不静默降级成「以为写稳了」。
            writeFileAndSync(tmp, encrypted)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                error("WAL 文件落盘失败")
            }
            // 目录项持久化 best-effort（Android/Linux 支持对目录 fsync；部分桌面文件系统不支持对目录开流则忽略）。
            runCatching { FileOutputStream(dir).use { it.fd.sync() } }
            seq
        }
    }

    override suspend fun pending(vaultId: String): List<PendingWalEntry> = withContext(Dispatchers.IO) {
        val dir = vaultDir(vaultId)
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(EXT) }.orEmpty()
            .sortedBy { it.nameWithoutExtension.toLongOrNull() ?: Long.MAX_VALUE }
        files.mapNotNull { file ->
            val seq = file.nameWithoutExtension.toLongOrNull() ?: return@mapNotNull null
            val record = runCatching {
                val plain = crypto.decrypt(file.readBytes())
                KdbxWalRecord.fromJsonString(plain.decodeToString())
            }.getOrElse { error ->
                VaultixLog.w(TAG) { "跳过损坏 WAL 文件 seq=$seq (${error.javaClass.simpleName})" }
                null
            }
            record?.let { PendingWalEntry(seq = seq, record = it) }
        }
    }

    override suspend fun clearUpTo(vaultId: String, maxSeqInclusive: Long): Unit = withContext(Dispatchers.IO) {
        synchronized(lock) {
            vaultDir(vaultId).listFiles { f -> f.isFile && f.name.endsWith(EXT) }.orEmpty().forEach { file ->
                val seq = file.nameWithoutExtension.toLongOrNull()
                if (seq != null && seq <= maxSeqInclusive) file.delete()
            }
        }
    }

    override suspend fun clearVault(vaultId: String): Unit = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val dir = vaultDir(vaultId)
            dir.listFiles().orEmpty().forEach { it.delete() }
            // 2027-01-01（F7）：文件删完后空目录也一并删掉，不留 no_backup/kdbx_wal/<hash>/ 残骸。
            dir.delete()
        }
    }

    override suspend fun hasPending(vaultId: String): Boolean = withContext(Dispatchers.IO) {
        vaultDir(vaultId).listFiles { f -> f.isFile && f.name.endsWith(EXT) }.orEmpty().isNotEmpty()
    }

    private fun vaultDir(vaultId: String): File = File(rootDir, shortHash(vaultId))

    private fun fileName(seq: Long): String = String.format("%020d%s", seq, EXT)

    private fun scanMaxSeq(dir: File): Long =
        dir.listFiles { f -> f.isFile && f.name.endsWith(EXT) }.orEmpty()
            .mapNotNull { it.nameWithoutExtension.toLongOrNull() }
            .maxOrNull() ?: 0L

    private companion object {
        const val TAG = "VaultixKdbxWal"
        const val EXT = ".enc"
    }
}

/** 纯内存 WAL 实现（供 JVM 单测与未传文件的测试构造使用；生产 Hilt 注入 [FileKdbxWalStore]）。 */
class InMemoryKdbxWalStore : KdbxWalStore {
    private val data = ConcurrentHashMap<String, ConcurrentHashMap<Long, KdbxWalRecord>>()
    private val counters = ConcurrentHashMap<String, AtomicLong>()

    override suspend fun append(vaultId: String, record: KdbxWalRecord): Long {
        val seq = counters.getOrPut(vaultId) { AtomicLong(0) }.incrementAndGet()
        data.getOrPut(vaultId) { ConcurrentHashMap() }[seq] = record
        return seq
    }

    override suspend fun pending(vaultId: String): List<PendingWalEntry> =
        data[vaultId].orEmpty().entries.sortedBy { it.key }.map { PendingWalEntry(it.key, it.value) }

    override suspend fun clearUpTo(vaultId: String, maxSeqInclusive: Long) {
        data[vaultId]?.entries?.removeAll { it.key <= maxSeqInclusive }
    }

    override suspend fun clearVault(vaultId: String) {
        data.remove(vaultId)
    }

    override suspend fun hasPending(vaultId: String): Boolean = !data[vaultId].isNullOrEmpty()
}

private const val BYTE_MASK = 0xff
private const val SHORT_HASH_LEN = 24

/** 参考 Monica（D:\Vaultix-refs\monica-android）原子写：write → flush → fd.sync() → close 后再 rename。 */
private fun writeFileAndSync(file: File, bytes: ByteArray) {
    FileOutputStream(file).use { output ->
        output.write(bytes)
        output.flush()
        output.fd.sync()
    }
}

private fun shortHash(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it.toInt() and BYTE_MASK) }.take(SHORT_HASH_LEN)
}
