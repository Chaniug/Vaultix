/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Licensed under the GNU General Public License v3 (or later).
 */
package io.vaultix.data.repository.kdbx

import io.vaultix.common.logging.VaultixLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * KDBX 三方合并的**密文基线（Base 快照）**存储：上次成功与远端对齐时那一版的 `.kdbx` 密文字节。
 *
 * ## 为什么是密文落盘
 *
 * `.kdbx` 本身就是端到端加密格式——把密文快照放在 App 私有目录**不违反「明文不落盘」铁律**，
 * 且进程重启后仍在，三方合并随时拿得到共同祖先 `base`（对比只存内存的方案，进程死后祖先丢失
 * 就只能退回粗粒度冲突二选一）。
 *
 * ## 更新时机红线
 *
 * 只在「本地内容已被确认与远端某版本一致」时更新（上传成功拿到新 ETag / 拉取替换会话成功）；
 * 上传被拒（412）或落盘自检失败时**绝不推进** Base 快照。
 */
interface KdbxBaseSnapshotStore {
    suspend fun save(vaultId: String, encryptedBytes: ByteArray)
    suspend fun load(vaultId: String): ByteArray?
    suspend fun clear(vaultId: String)
}

/** 文件实现：私有目录 `.tmp` 写入 + fsync + 原子改名替换。 */
class FileKdbxBaseSnapshotStore(
    private val dir: File,
) : KdbxBaseSnapshotStore {

    override suspend fun save(vaultId: String, encryptedBytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        if (encryptedBytes.isEmpty()) return@withContext
        synchronized(lock) {
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, fileName(vaultId))
            val tmp = File(dir, "${target.name}.tmp")
            runCatching {
                FileOutputStream(tmp).use { out ->
                    out.write(encryptedBytes)
                    out.flush()
                    out.fd.sync()
                }
                if (target.exists() && !target.delete()) error("旧 Base 快照替换失败")
                if (!tmp.renameTo(target)) error("Base 快照原子改名失败")
            }.onFailure { error ->
                tmp.delete()
                VaultixLog.w(TAG) { "写密文 Base 快照失败：${error.message}" }
            }
        }
    }

    override suspend fun load(vaultId: String): ByteArray? = withContext(Dispatchers.IO) {
        val target = File(dir, fileName(vaultId))
        if (!target.exists() || target.length() == 0L) return@withContext null
        runCatching { target.readBytes() }.getOrNull()
    }

    override suspend fun clear(vaultId: String): Unit = withContext(Dispatchers.IO) {
        File(dir, fileName(vaultId)).delete()
    }

    private fun fileName(vaultId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(vaultId.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(24)
        return "$hex.kdbx"
    }

    private companion object {
        val lock = Any()
        const val TAG = "VaultixKdbxBase"
    }
}

/** 内存实现（JVM 单测与默认构造使用）。 */
class InMemoryKdbxBaseSnapshotStore : KdbxBaseSnapshotStore {
    private val map = ConcurrentHashMap<String, ByteArray>()

    override suspend fun save(vaultId: String, encryptedBytes: ByteArray) {
        if (encryptedBytes.isNotEmpty()) map[vaultId] = encryptedBytes.copyOf()
    }

    override suspend fun load(vaultId: String): ByteArray? = map[vaultId]?.copyOf()

    override suspend fun clear(vaultId: String) {
        map.remove(vaultId)
    }
}
