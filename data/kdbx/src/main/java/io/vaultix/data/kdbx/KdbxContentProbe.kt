/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * Licensed under the GNU General Public License v3 (or later).
 */
package io.vaultix.data.kdbx

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 只读内容指纹探针（独立 object，不占 `Kdbx` 函数名额）。
 *
 * 用于判断「远端下载回来的字节，其**明文内容**是否与上次同步基线一致」——
 * 区分 OneDrive `eTag` 元数据假阳性变化与远端真实分叉，不污染当前内存会话。
 */
object KdbxContentProbe {

    /**
     * 用当前已解锁会话的凭据与桥解码 [bytes]（不替换 `KdbxSessionStore` 里的当前会话），
     * 返回其映射内容指纹；未解锁、解不开或密码不匹配返回 null。
     */
    suspend fun fingerprintOf(vaultId: String, bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        val current = KdbxSessionStore.get(vaultId) ?: return@withContext null
        val opened = KdbxOpener.reopen(
            bytes = bytes,
            credentials = current.credentials,
            label = current.credentialLabel,
            bridge = current.bridge,
        ).getOrNull() ?: return@withContext null
        KdbxEncoder.contentFingerprint(opened.content)
    }

    /**
     * 当前已解锁会话的内容指纹（2027-01-01）：与 [fingerprintOf] 同口径。
     *
     * 用于「远端令牌变了、但明文内容没变」的对账（另一端只是打开即保存 / 重编码）：
     * 后台校验拿到远端新字节后，与当前会话指纹相同 ⇒ 按一致处理，不报「远程有改动」。
     * 未解锁返回 null（调用方保守退回「内容变了」）。
     */
    fun currentFingerprintOf(vaultId: String): String? =
        KdbxSessionStore.get(vaultId)?.let { KdbxEncoder.contentFingerprint(it.content) }
}
