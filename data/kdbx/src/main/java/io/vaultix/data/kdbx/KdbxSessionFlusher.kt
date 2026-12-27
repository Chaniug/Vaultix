/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * Licensed under the GNU General Public License v3 (or later).
 */
package io.vaultix.data.kdbx

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 一次后台编码批次的产物：密文字节 + 编码输入会话的内容指纹（供写盘前 CAS 核对）。 */
class KdbxEncodedBatch(
    val bytes: ByteArray,
    val fingerprint: String,
)

/**
 * KDBX 内存最新会话的「合并编码 + 自洽自检」器（独立 object，不占 `Kdbx` 的函数名额）。
 *
 * 本地优先 WAL 写回下，条目写只改内存会话立即返回，全库 Argon2 编码与往返自检由后台这里
 * 合并执行（连续改 5 笔只在后台编码 1 次最新会话）。
 *
 * 自检以编码时取到的同一个不可变 `session` 的 `database` 与 `content` 为基准：即使编码途中
 * 用户又提交了新改动，本轮自检不会拿新会话比旧字节而误报失败；写盘方再用 [KdbxEncodedBatch.fingerprint]
 * 与当前会话指纹做 CAS 核对，不一致则丢弃本轮字节重编（绝不旧字节盖新字节）。
 */
object KdbxSessionFlusher {

    suspend fun encodeAndVerifyLatest(vaultId: String): Result<KdbxEncodedBatch> = withContext(Dispatchers.IO) {
        val session = KdbxSessionStore.get(vaultId)
            ?: return@withContext Result.failure(KdbxFailure(KdbxOpenError.NotUnlocked))
        val fingerprint = KdbxEncoder.contentFingerprint(session.content)
        val bytes = runCatching { KdbxEncoder.encode(session.database, session.bridge) }
            .getOrElse { error ->
                return@withContext Result.failure(
                    KdbxFailure(KdbxOpenError.Unknown("编码失败（${error.javaClass.simpleName}）"), error),
                )
            }
        val checked = KdbxRoundTrip.verifyEncoded(
            bytes,
            session.database,
            session.credentials,
            session.bridge,
        )
        if (checked.isSafeToWrite) {
            Result.success(KdbxEncodedBatch(bytes = bytes, fingerprint = fingerprint))
        } else {
            Result.failure(KdbxWriteFailure.RoundTripFailed(checked))
        }
    }

    /** 当前会话内容指纹（写盘 CAS 核对用；未解锁返回 null）。 */
    fun currentFingerprint(vaultId: String): String? =
        KdbxSessionStore.get(vaultId)?.let { session -> KdbxEncoder.contentFingerprint(session.content) }

    /** 把写回基线推进到当前内存最新会话（落盘成功后调用）。 */
    fun recordBaselineOfCurrent(vaultId: String) {
        KdbxSessionStore.get(vaultId)?.let { session -> KdbxBaseStore.record(vaultId, session.content) }
    }
}
