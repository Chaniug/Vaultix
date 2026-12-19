/*
 * Vaultix — app:passkey
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.passkey

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.SaveTargetSection
import io.vaultix.vaultix.ui.common.SaveTargetSelectionState

/**
 * 选中**既有登录条目**时的「保存到库」多选区。
 *
 * 与新建登录那条路径的区别：新建是「每库各存一份独立副本」，这里是
 * 「每个勾选的库各自找**同一条登录条目**，把同一个通行密钥追加进去」。
 *
 * 因此必须把匹配结果**摊开给用户看**：
 * - 唯一匹配 ⇒ 可勾，并显示「库名 → 条目名」，用户一眼能确认写的是哪条；
 * - 匹配到多条 ⇒ **不可勾** + 说明条数（无法确定是哪一条，猜 = 污染）；
 * - 没有匹配 ⇒ **不可勾** + 说明缺失（不自动替用户在别库新建条目）。
 *
 * 单独成文件的两个原因：① `PasskeyCreateSheet` 已贴着 detekt 行数上限；
 * ② detekt 的圈复杂度会把**同文件**私有函数的复杂度累加进调用方，helper 必须跨文件。
 */
@Composable
fun PasskeyPeerTargetSection(
    saveTargets: SaveTargetSelectionState,
    peers: List<PeerLoginMatch>,
) {
    if (peers.isEmpty()) return
    SaveTargetSection(
        targets = saveTargets.targets,
        selectedIds = saveTargets.selectedIds,
        onSelectionChange = saveTargets.onSelectionChange,
        blockedIds = peers.filter { it.unique == null }.map { it.vaultId }.toSet(),
        notes = peers.map { peerNote(it) },
        hintRes = R.string.passkey_peer_hint,
    )
}

/** 逐库一句话：写哪条 / 为什么不能写。 */
@Composable
private fun peerNote(peer: PeerLoginMatch): String {
    val item = peer.unique
    return when {
        item != null -> stringResource(
            R.string.passkey_peer_matched,
            peer.vaultName,
            item.title.ifBlank { item.username },
        )
        peer.ambiguous -> stringResource(
            R.string.passkey_peer_ambiguous,
            peer.vaultName,
            peer.candidates.size,
        )
        else -> stringResource(R.string.passkey_peer_missing, peer.vaultName)
    }
}
