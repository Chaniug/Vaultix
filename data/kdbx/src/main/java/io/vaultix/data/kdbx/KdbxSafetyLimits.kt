/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * Licensed under the GNU General Public License v3 (or later).
 */
package io.vaultix.data.kdbx

import app.keemobile.kotpass.database.header.KdfParameters
import java.io.FilterInputStream
import java.io.InputStream

/**
 * 外部 KDBX 文件的「资源消耗上限」纯逻辑守卫（KDF 内存参数 + 外层字节流读取上限）。
 *
 * ## 为什么 KDF 内存检查放在 Kotlin 而不是 `KotpassKdfBridge.java` 里
 * kotpass `KdfParameters.Argon2.memory` 的类型是 **`ULong`（inline value class）**，其 getter 在 JVM 字节码里
 * 是带 `-` 后缀的 mangled 名称，Java 源码无法直接调用；Kotlin 原生读 `memory` 并用 `ULong` 比较，
 * **天然不受 `toInt()` 溢出影响**（kotpass `Argon2Kdf` 内部 `memory.toInt() / 1024` 在 memory > 2GB 时会溢出）。
 *
 * ## 为什么上限取「JVM 堆上限的 1/3，且绝对不超过 512 MiB」
 * kotpass `Argon2Engine` 的块是 `Array(memoryBlocks) { Block() }` —— **几万到几十万个 Java 对象铺在 Java 堆上**
 * （不是 native 内存）。因此限制它的唯一可靠口径就是 App 自己的堆预算：
 * - KeePassXC 常见默认 64 MiB（kotpass 默认 32 MiB）在常规手机堆（≥256 MiB）下照常放行；
 * - 桌面高参数库若超过本机堆预算，给出明确的「参数超上限」提示让用户用 KeePassXC 降档，而不是 OOM 闪退后误报密码错。
 *
 * 外层流上限只承诺**防外层密文块头虚报超大 `length` 拉流分配**（密文流物理长度不可能超过文件本身），
 * **不声称能防内层 gzip 解压炸弹**（解压发生在 kotpass 内部，外层流计数看不到）。
 */
internal object KdbxSafetyLimits {

    /** Argon2 内存绝对硬顶：512 MiB（任何设备都不允许单次派生吃超 512 MiB）。 */
    internal const val ABSOLUTE_ARGON2_CAP_BYTES: Long = 512L * 1024L * 1024L

    private const val HEAP_DIVISOR: Long = 3L
    private const val BYTE_MASK: Int = 0xFF
    private const val CAUSE_CHAIN_MAX_DEPTH: Int = 10

    /** 参数超安全上限专用异常（与「密码错」「IO 失败」区分，避免误报成密码不正确）。 */
    class LimitExceededException(
        val requestedText: String,
        val limitBytes: Long,
    ) : RuntimeException("资源参数超出安全上限：请求=$requestedText，上限=$limitBytes")

    /** 按 JVM 堆上限计算 Argon2 内存允许值（纯函数：`min(512MiB, heapMax / 3)`，下限保护为 1）。 */
    internal fun maxArgon2BytesForHeap(heapMaxBytes: Long): Long =
        minOf(ABSOLUTE_ARGON2_CAP_BYTES, (heapMaxBytes / HEAP_DIVISOR).coerceAtLeast(1L))

    /** 当前进程默认 Argon2 内存上限（供 Java 桥调用的无参版本）。 */
    fun defaultMaxArgon2Bytes(): Long = maxArgon2BytesForHeap(Runtime.getRuntime().maxMemory())

    /** 单参数重载（供 Java `KotpassKdfBridge` 直接调用，不依赖默认参数桥接）。 */
    fun ensureArgon2MemoryAllowed(parameters: KdfParameters) {
        ensureArgon2MemoryAllowed(parameters, defaultMaxArgon2Bytes())
    }

    /**
     * 校验 KDF 参数是否在内存上限内（`ULong` 原生比较，绝不先 `toInt()`）；非 Argon2（如 AES-KDF）直接放行。
     */
    internal fun ensureArgon2MemoryAllowed(parameters: KdfParameters, limitBytes: Long) {
        if (parameters !is KdfParameters.Argon2) return
        val requested: ULong = parameters.memory
        if (limitBytes <= 0L || requested > limitBytes.toULong()) {
            throw LimitExceededException(requested.toString(), limitBytes)
        }
    }

    /** 沿 `cause` 链查找是否为资源上限异常（kotpass 内部若包装异常也能识别）。 */
    internal fun isLimitException(error: Throwable?): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < CAUSE_CHAIN_MAX_DEPTH) {
            if (current is LimitExceededException) return true
            current = current.cause
            depth++
        }
        return false
    }

    /**
     * 外层字节读取上限流：最多读出 [maxBytes] 字节；若流里**真的还有**第 `maxBytes + 1` 个字节，
     * 立即抛 [LimitExceededException]。
     *
     * 实现细节：每次向底层最多多请求 `remaining + 1` 字节——所以合法文件哪怕比调用方缓冲小得多、
     * 哪怕恰好等于 `maxBytes`（下次读到 `-1` EOF），都能正常读完不抛异常；只有真的超限才拒绝。
     */
    fun cappedInputStream(source: InputStream, maxBytes: Long): InputStream {
        require(maxBytes >= 0L) { "maxBytes must be >= 0" }
        return CappedInputStream(source, maxBytes)
    }

    private class CappedInputStream(
        source: InputStream,
        private val maxBytes: Long,
    ) : FilterInputStream(source) {
        private var count: Long = 0L
        private val singleByte = ByteArray(1)

        override fun read(): Int {
            val n = read(singleByte, 0, 1)
            return if (n < 0) -1 else singleByte[0].toInt() and BYTE_MASK
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            val remaining = maxBytes - count
            val toRead = minOf(len.toLong(), remaining + 1L).coerceAtLeast(0L).toInt()
            val n = super.read(b, off, toRead)
            if (n > 0) {
                count += n
                if (count > maxBytes) throw limitException()
            }
            return n
        }

        override fun skip(n: Long): Long {
            val remaining = (maxBytes - count + 1L).coerceAtLeast(0L)
            val skipped = super.skip(minOf(n, remaining))
            count += skipped
            if (count > maxBytes) throw limitException()
            return skipped
        }

        private fun limitException(): LimitExceededException =
            LimitExceededException(count.toString(), maxBytes)
    }
}
