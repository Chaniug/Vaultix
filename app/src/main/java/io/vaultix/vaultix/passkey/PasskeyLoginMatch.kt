/*
 * Vaultix — app:passkey
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.passkey

import io.vaultix.common.logging.VaultixLog
import io.vaultix.domain.ItemRepository
import io.vaultix.model.VaultFido2Credential
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.autofill.match.UriMatcher
import io.vaultix.vaultix.ui.common.MultiVaultWriteReport
import io.vaultix.vaultix.ui.common.VaultWriteResult
import kotlinx.coroutines.CancellationException

/**
 * 「一个通行密钥同时存进多个库的**同一条登录条目**」的纯逻辑（JVM 可单测）。
 *
 * ## 为什么需要"匹配"而不是直接按 id 写
 *
 * 多库写入定稿（2026-12-19）**不做跨库配对表**：两库里的同一条账号是两条独立数据，
 * id 各不相同、也没有任何关联字段。所以「B 库里的同一条目」只能**按内容认定**。
 *
 * 认定错的代价是把凭据塞进别人的条目（用户最在意的"数据污染"），因此判据取**双证据**：
 *
 * 1. **账号相同**（`username` 去空白、忽略大小写）；`username` 为空时退用 `title`；
 * 2. **站点相容**：两边都有网址时必须同站；任一边没网址时，**还要求标题也相同**
 *    —— 只凭账号就认定太危险（两个库都可能有 `alice@gmail.com`，一个 GitHub 一个 GitLab）。
 *
 * ## 歧义与缺失一律不写
 *
 * - 某库匹配到 **0 条** ⇒ 该库不可选（不自动新建条目：那是另一个决定，不该顺手替用户做）；
 * - 某库匹配到 **≥2 条** ⇒ 该库不可选（无法确定是哪一条，猜 = 污染）。
 *
 * 两种情况都在 UI 上说明原因，让用户自己去那个库处理，而不是静默跳过或猜一条写进去。
 */

/** 一个目标库的写入落点（库 + 该库里那条登录条目的当前明文）。 */
data class PasskeyLoginWriteTarget(
    val vaultId: String,
    val vaultName: String,
    val item: VaultItem,
)

/**
 * 某个其它库对「当前所选登录条目」的匹配结果。
 *
 * [unique] 非空才是可勾选的目标；[ambiguous] / 空结果都不可勾（见文件头 KDoc）。
 */
data class PeerLoginMatch(
    val vaultId: String,
    val vaultName: String,
    val candidates: List<VaultItem>,
) {
    val unique: VaultItem? get() = candidates.singleOrNull()
    val ambiguous: Boolean get() = candidates.size > 1
}

/**
 * 两条登录条目是否可认定为「同一条」（跨库副本）。
 *
 * 只比内容，不比 id —— 跨库 id 天然不同。判据见文件头 KDoc 的双证据。
 */
fun isSameLoginAcrossVaults(source: VaultItem, candidate: VaultItem): Boolean {
    if (candidate.type != VaultItemType.Login) return false
    if (!sameAccount(source, candidate)) return false
    val sourceUris = source.uris.map { it.uri }.filter { it.isNotBlank() }
    val candidateUris = candidate.uris.map { it.uri }.filter { it.isNotBlank() }
    if (sourceUris.isEmpty() || candidateUris.isEmpty()) {
        // 缺网址 ⇒ 账号这一条证据不足以认定，必须标题也对得上。
        return sameTitle(source, candidate)
    }
    // ⚠️ UriMatcher.sameSite 对空串宽容（返回 true），故上面已先滤空。
    return sourceUris.any { s -> candidateUris.any { c -> UriMatcher.sameSite(s, c) } }
}

private fun sameAccount(source: VaultItem, candidate: VaultItem): Boolean {
    val account = source.username.trim()
    if (account.isNotEmpty()) {
        return account.equals(candidate.username.trim(), ignoreCase = true)
    }
    // 没账号的条目（例如只记了站点）退用标题；标题也空 ⇒ 无从认定。
    return sameTitle(source, candidate)
}

private fun sameTitle(source: VaultItem, candidate: VaultItem): Boolean {
    val title = source.title.trim()
    return title.isNotEmpty() && title.equals(candidate.title.trim(), ignoreCase = true)
}

/** 在一个库的登录条目里找出与 [source] 同一条的候选（保持该库原顺序）。 */
fun matchPeerLogins(source: VaultItem, peerLogins: List<VaultItem>): List<VaultItem> =
    peerLogins.filter { it.id != source.id && isSameLoginAcrossVaults(source, it) }

/**
 * 追加凭据：已含同一 `credentialId` 时**原样返回**（调用方据此跳过写入）。
 *
 * 这是「避免同一份数据被重复写入」的最后一道闸：即使流程重入 / UV 结转导致同一凭据
 * 被保存两次，也不会在条目里堆出两份相同凭据。
 */
fun appendCredentialOnce(
    existing: List<VaultFido2Credential>,
    credential: VaultFido2Credential,
): List<VaultFido2Credential> {
    val id = credential.credentialId
    if (id.isNotBlank() && existing.any { it.credentialId == id }) return existing
    return existing + credential
}

/**
 * 把同一个凭据逐库追加进各自的登录条目，返回每库结果（成功 / 已存在 / 失败都收集）。
 *
 * - 每库独立 try/catch：一库失败不影响其它库（部分成功必须如实回报）；
 * - `CancellationException` 原样上抛（结构化并发，与 #297 同一纪律）；
 * - 已含该凭据的库**不调用仓储**（记 `alreadyPresent`）：避免无意义写入污染同步队列与修改时间；
 * - 整体替换语义由 `updateFido2Credentials` 承担（它按 credentialId 保留其它凭据的原密文）。
 */
@Suppress("TooGenericExceptionCaught") // 写路径中断要留痕并如实汇报，见 KDoc
suspend fun appendPasskeyToLogins(
    itemRepository: ItemRepository,
    credential: VaultFido2Credential,
    targets: List<PasskeyLoginWriteTarget>,
): MultiVaultWriteReport {
    val results = targets.map { target ->
        val merged = appendCredentialOnce(target.item.fido2Credentials, credential)
        if (merged === target.item.fido2Credentials) {
            VaultWriteResult(target.vaultId, target.vaultName, outcome = null, error = null, alreadyPresent = true)
        } else {
            writeOne(itemRepository, target, merged)
        }
    }
    return MultiVaultWriteReport(results)
}

@Suppress("TooGenericExceptionCaught") // 同上：边界本就该宽
private suspend fun writeOne(
    itemRepository: ItemRepository,
    target: PasskeyLoginWriteTarget,
    merged: List<VaultFido2Credential>,
): VaultWriteResult = try {
    val result = itemRepository.updateFido2Credentials(target.vaultId, target.item.id, merged)
    VaultWriteResult(
        vaultId = target.vaultId,
        vaultName = target.vaultName,
        outcome = result.getOrNull(),
        error = result.exceptionOrNull()?.message,
    )
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    VaultixLog.w(SYNC_TAG) {
        "多库通行密钥写路径中断：vaultId=${target.vaultId} 抛出 ${e.javaClass.simpleName} ⇒ 该库未落库"
    }
    VaultWriteResult(target.vaultId, target.vaultName, outcome = null, error = e.message)
}

/**
 * 把「主库所选条目 + 勾选的其它库唯一匹配」解析成写入落点。
 *
 * - 主库那条**必写**（它是用户选中的目标，不受勾选影响）；
 * - 其它库只取 [PeerLoginMatch.unique]：歧义 / 无匹配一律不进落点（防污染）；
 * - 按 vaultId 去重：主库即使也被勾上，也只写一次。
 */
fun resolvePasskeyLoginTargets(
    primary: PasskeyLoginWriteTarget,
    peers: List<PeerLoginMatch>,
    selectedVaultIds: Set<String>,
): List<PasskeyLoginWriteTarget> {
    val byVault = linkedMapOf(primary.vaultId to primary)
    peers.forEach { peer ->
        val item = peer.unique ?: return@forEach
        if (peer.vaultId !in selectedVaultIds) return@forEach
        // 主库已在表里 ⇒ 不覆盖（同一库只写一次，且落点是用户选中的那条）。
        if (peer.vaultId !in byVault) {
            byVault[peer.vaultId] = PasskeyLoginWriteTarget(peer.vaultId, peer.vaultName, item)
        }
    }
    return byVault.values.toList()
}

/** 与 data 层 / 条目写路径同一个 tag：一次保存的链路在日志里连续可查。 */
private const val SYNC_TAG = "VaultixSync"
