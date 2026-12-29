/*
 * Vaultix — data:kdbx（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Licensed under the GNU General Public License v3 (or later).
 */
package io.vaultix.data.kdbx

import app.keemobile.kotpass.database.header.KdfParameters
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import okio.ByteString.Companion.toByteString
import org.junit.Test

/**
 * [KdbxSafetyLimits] 纯 JVM 边界测试：
 * - Argon2 `ULong` 内存参数在 `toInt()` 溢出之前就拦住（含 `ULong.MAX_VALUE` 极端值）；
 * - 边界精确到 1 字节：等于上限放行、超 1 字节即拒；非 Argon2（AES-KDF）不受内存参数上限约束；
 * - 外层流上限流：合法短文件（含等于上限）正常读到 EOF，真超 1 字节立即抛 `LimitExceededException`。
 */
class KdbxSafetyLimitsTest {

    private fun argon2(memoryBytes: ULong) = KdfParameters.Argon2(
        variant = KdfParameters.Argon2.Variant.Argon2id,
        salt = ByteArray(16).toByteString(),
        parallelism = 2u,
        memory = memoryBytes,
        iterations = 3u,
        version = 0x13u,
        secretKey = null,
        associatedData = null,
    )

    @Test
    fun `heap budget formula caps at 512 MiB and keeps KeePassXC default 64 MiB open`() {
        val mb = 1024L * 1024L
        // 2 GiB 堆 → 1/3 = 682 MiB，被 512 MiB 硬顶截断
        assertThat(KdbxSafetyLimits.maxArgon2BytesForHeap(2L * 1024L * mb)).isEqualTo(512L * mb)
        // 512 MiB 堆 → 1/3 ≈ 170.6 MiB（大于常见 64 MiB 默认库）
        val limit512 = KdbxSafetyLimits.maxArgon2BytesForHeap(512L * mb)
        assertThat(limit512).isEqualTo(512L * mb / 3L)
        assertThat(limit512).isGreaterThan(64L * mb)
        // 256 MiB 堆 → 1/3 ≈ 85.3 MiB，仍能放下 64 MiB
        assertThat(KdbxSafetyLimits.maxArgon2BytesForHeap(256L * mb)).isGreaterThan(64L * mb)
    }

    @Test
    fun `exact boundary passes and plus one byte or ULong MAX_VALUE is rejected`() {
        val limit = 128L * 1024L * 1024L
        KdbxSafetyLimits.ensureArgon2MemoryAllowed(argon2(limit.toULong()), limit) // 不抛即过

        val oneOver = runCatching {
            KdbxSafetyLimits.ensureArgon2MemoryAllowed(argon2(limit.toULong() + 1uL), limit)
        }
        assertThat(oneOver.isFailure).isTrue()
        assertThat(KdbxSafetyLimits.isLimitException(oneOver.exceptionOrNull())).isTrue()

        // ULong.MAX_VALUE 转成 Int 会溢出成负数/乱值；这里必须在 ULong 比较阶段直接拒绝且不溢出
        val maxU = runCatching {
            KdbxSafetyLimits.ensureArgon2MemoryAllowed(argon2(ULong.MAX_VALUE), limit)
        }
        assertThat(maxU.isFailure).isTrue()
        val ex = maxU.exceptionOrNull()
        assertThat(ex).isInstanceOf(KdbxSafetyLimits.LimitExceededException::class.java)
        assertThat((ex as KdbxSafetyLimits.LimitExceededException).limitBytes).isEqualTo(limit)
        assertThat(ex.requestedText).isEqualTo(ULong.MAX_VALUE.toString())
    }

    @Test
    fun `AES KDF parameters are not limited by Argon2 memory guard`() {
        val aes = KdfParameters.Aes(rounds = 600_000uL, seed = ByteArray(32).toByteString())
        // 即使上限只有 1 字节，AES-KDF 也不分配 Argon2 块，必须直接放行
        KdbxSafetyLimits.ensureArgon2MemoryAllowed(aes, limitBytes = 1L)
    }

    @Test
    fun `isLimitException walks wrapped cause chain and ignores ordinary errors`() {
        val inner = KdbxSafetyLimits.LimitExceededException("999", 100L)
        val wrapped = IllegalStateException("decode wrapper", IllegalArgumentException(inner))
        assertThat(KdbxSafetyLimits.isLimitException(wrapped)).isTrue()
        assertThat(KdbxSafetyLimits.isLimitException(IllegalArgumentException("bad password"))).isFalse()
        assertThat(KdbxSafetyLimits.isLimitException(null)).isFalse()
    }

    @Test
    fun `capped input stream allows exact and shorter payloads and throws on overflow`() {
        val payload = ByteArray(100) { (it % 7).toByte() }

        // ① 上限远大于文件：用 64 KiB 大缓冲反复读也能干净读到 EOF（不会因 len > remaining 误杀）
        KdbxSafetyLimits.cappedInputStream(ByteArrayInputStream(payload), maxBytes = 500L).use { input ->
            val out = input.readBytes()
            assertThat(out.size).isEqualTo(100)
            assertThat(input.read()).isEqualTo(-1)
        }

        // ② 恰好等于上限：全部读完且不抛
        KdbxSafetyLimits.cappedInputStream(ByteArrayInputStream(payload), maxBytes = 100L).use { input ->
            assertThat(input.readBytes()).hasLength(100)
        }

        // ③ 超 1 字节：读过程立即抛 LimitExceededException
        val overBuf = runCatching {
            KdbxSafetyLimits.cappedInputStream(ByteArrayInputStream(payload), maxBytes = 99L).use { input ->
                input.readBytes()
            }
        }
        assertThat(KdbxSafetyLimits.isLimitException(overBuf.exceptionOrNull())).isTrue()

        // ④ 单字节 read() 也受同一上限约束
        val overSingle = runCatching {
            KdbxSafetyLimits.cappedInputStream(ByteArrayInputStream(payload), maxBytes = 10L).use { input ->
                var total = 0
                while (input.read() != -1) total++
            }
        }
        assertThat(KdbxSafetyLimits.isLimitException(overSingle.exceptionOrNull())).isTrue()
    }
}
