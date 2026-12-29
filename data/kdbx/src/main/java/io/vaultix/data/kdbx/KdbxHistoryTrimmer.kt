/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * Licensed under the GNU General Public License v3 (or later).
 */
package io.vaultix.data.kdbx

import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.modifiers.modifyContent
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.Group

/**
 * `<History>` 原生历史快照写入侧封顶（防内存与文件随编辑次数无限膨胀）。
 *
 * ## 为什么需要它
 * kotpass 的 `withHistory` 只做 `history + historicEntry` 尾部追加、从不按库配置裁剪；
 * 而上游 KeePassXC / KeePassDX 都按 `meta.historyMaxItems`（默认 10，`-1` 不限，`0` 不留）
 * 封顶保留最近 N 版。没有封顶时，改同一条密码 N 次就在 kotpass 会话树里常驻 N 份完整
 * 明文历史快照，且每次全库编码与往返自检都要把全部旧快照编码、解码一遍。
 *
 * ## 为什么不用 kotpass 自带的 `cleanupHistory`
 * `cleanupHistory` 还会按 `maintenanceHistoryDays` 过滤超期历史：某些第三方库该值异常时
 * 会误删近期历史。这里只做确定性的「最近 N 版」条数封顶。
 *
 * ## 零无谓分配
 * 单趟遍历：分组下没有任何条目超限、子分组也没变时**原样返回该 `Group` 引用**（不 `copy`），
 * 整库都无超限时直接返回原 `database` 实例（不触发 `modifyContent` 的新 `Content` 分配）。
 */
internal object KdbxHistoryTrimmer {

    fun trimToMetaLimit(database: KeePassDatabase): KeePassDatabase {
        val maxItems = database.content.meta.historyMaxItems
        if (maxItems < 0) return database
        val root = database.content.group
        val trimmed = trimGroup(root, maxItems)
        if (trimmed === root) return database
        return database.modifyContent { copy(group = trimmed) }
    }

    private fun trimGroup(group: Group, maxItems: Int): Group {
        var entriesChanged = false
        val nextEntries = ArrayList<Entry>(group.entries.size)
        for (entry in group.entries) {
            if (entry.history.size > maxItems) {
                nextEntries += entry.copy(history = entry.history.takeLast(maxItems))
                entriesChanged = true
            } else {
                nextEntries += entry
            }
        }
        var groupsChanged = false
        val nextGroups = ArrayList<Group>(group.groups.size)
        for (child in group.groups) {
            val nextChild = trimGroup(child, maxItems)
            if (nextChild !== child) groupsChanged = true
            nextGroups += nextChild
        }
        if (!entriesChanged && !groupsChanged) return group
        return group.copy(
            entries = if (entriesChanged) nextEntries else group.entries,
            groups = if (groupsChanged) nextGroups else group.groups,
        )
    }
}
