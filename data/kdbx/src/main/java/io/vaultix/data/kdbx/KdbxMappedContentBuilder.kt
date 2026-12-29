/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.data.kdbx

import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.Group
import app.keemobile.kotpass.models.Meta
import io.vaultix.model.VaultFolder
import io.vaultix.model.VaultItem
import java.util.UUID

/**
 * 一次 `toMappedContent` 的遍历累加器（用完即弃，不跨调用持有）。
 *
 * 拆成独立类的原因：detekt 的 `CyclomaticComplexMethod` 会把局部函数分支算进外层函数，
 * 而单文件多顶层类又受 `MatchingDeclarationName` 约束 ⇒ 独立成同名文件最干净。
 *
 * 增量复用：仅当某条目的源 `Entry` 引用与 `folderId` 都未变时复用上次 `VaultItem`；
 * `binaryNames` 与 `groupPaths` 每轮照常全量重建，保证索引与全量映射完全一致。
 */
internal class KdbxMappedContentBuilder(
    private val meta: Meta,
    private val rootUuid: UUID,
    private val prevIndex: Map<UUID, Triple<Entry, String?, VaultItem>>,
) {
    private val items = mutableListOf<VaultItem>()
    private val trash = mutableListOf<KdbxTrashItem>()
    private val folders = mutableListOf<VaultFolder>()
    private val groupPaths = mutableMapOf<UUID, String>()
    private val binaryNames = linkedMapOf<String, String>()
    private val nextIndex = HashMap<UUID, Triple<Entry, String?, VaultItem>>()
    private var recycleBinCount = 0

    fun build(root: Group): KdbxMappedContent {
        walk(root, parentPath = "", inRecycleBin = false)
        return KdbxMappedContent(
            items = items,
            folders = folders,
            recycleBinCount = recycleBinCount,
            trashItems = trash,
            groupPaths = groupPaths,
            binaryNames = binaryNames,
            rootGroupUuid = root.uuid,
        ).also { mapped -> mapped.entryReuseIndex = nextIndex }
    }

    private fun walk(group: Group, parentPath: String, inRecycleBin: Boolean) {
        val isRoot = group.uuid == rootUuid
        // 根分组是数据库根、不是用户建的文件夹：根的路径为空串，直属子分组才是顶层文件夹。
        val currentPath = when {
            isRoot -> ""
            parentPath.isEmpty() -> group.name
            else -> "$parentPath/${group.name}"
        }
        groupPaths[group.uuid] = currentPath
        // 回收站整棵子树都不进列表（对齐 Bitwarden 的 deletedDate 语义：回收站是独立视图）。
        val nowInRecycleBin = inRecycleBin || (!isRoot && isRecycleBin(group, meta, meta.recycleBinUuid))
        if (!isRoot && !nowInRecycleBin) {
            folders += VaultFolder(id = folderIdOf(group.uuid), name = currentPath)
        }
        val folderId = if (isRoot) null else folderIdOf(group.uuid)
        group.entries.forEach { entry -> appendEntry(entry, folderId, nowInRecycleBin) }
        group.groups.forEach { child -> walk(child, currentPath, nowInRecycleBin) }
    }

    private fun appendEntry(entry: Entry, folderId: String?, nowInRecycleBin: Boolean) {
        collectBinaryNames(entry)
        val old = prevIndex[entry.uuid]
        val mappedItem = if (old != null && old.first === entry && old.second == folderId) {
            old.third
        } else {
            entry.toVaultItem(folderId = folderId, binaryNames = binaryNames)
        }
        nextIndex[entry.uuid] = Triple(entry, folderId, mappedItem)
        if (nowInRecycleBin) {
            recycleBinCount++
            trash += KdbxTrashItem(
                item = mappedItem,
                lastModifiedAtMillis = entry.times?.lastModificationTime?.toEpochMilli(),
            )
        } else {
            items += mappedItem
        }
    }

    private fun collectBinaryNames(entry: Entry) {
        // binaryNames 有共享收集副作用：复用旧 VaultItem 时也必须补齐，保证索引结果一致。
        entry.binaries.forEach { ref ->
            val hash = ref.hash.hex()
            val name = ref.name.takeIf { it.isNotBlank() } ?: binaryNames[hash] ?: KDBX_FALLBACK_ATTACHMENT_NAME
            binaryNames[hash] = name
        }
    }
}
