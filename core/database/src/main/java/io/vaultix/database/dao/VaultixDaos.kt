/*
 * Vaultix — core:database
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import io.vaultix.database.entity.CipherEntity
import io.vaultix.database.entity.CollectionEntity
import io.vaultix.database.entity.FolderEntity
import io.vaultix.database.entity.OrganizationEntity
import io.vaultix.database.entity.PendingOpEntity
import io.vaultix.database.entity.VaultEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    @Query("SELECT * FROM vaults ORDER BY createdAt")
    fun observeAll(): Flow<List<VaultEntity>>

    @Query("SELECT * FROM vaults WHERE id = :id")
    suspend fun get(id: String): VaultEntity?

    @Upsert suspend fun upsert(vault: VaultEntity)

    @Query("UPDATE vaults SET revisionDate = :revision WHERE id = :id")
    suspend fun updateRevision(id: String, revision: String?)

    /**
     * ★ 更新 KDBX 网盘同步状态（2026-09-17 新增）。
     *
     * 单独一个方法而不是让调用方 `upsert` 整个 VaultEntity：
     * `upsert` 要求**手上有一份完整的实体**，而同步路径上只关心这三个字段 ——
     * 用"读出来改一改写回去"的做法会有丢字段的风险
     * （比如别人并发改了 displayName，就会被这次 upsert 覆盖回旧值）。
     */
    @Query(
        """
        UPDATE vaults
        SET syncStatus = :status, remoteVersionToken = :versionToken, lastSyncedAt = :syncedAt
        WHERE id = :id
        """,
    )
    suspend fun updateSyncState(
        id: String,
        status: String?,
        versionToken: String?,
        syncedAt: Long?,
    )

    @Query("DELETE FROM vaults WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface CipherDao {
    @Query("SELECT * FROM ciphers WHERE vaultId = :vaultId AND deletedDate IS NULL ORDER BY id")
    fun observeByVault(vaultId: String): Flow<List<CipherEntity>>

    /**
     * 未删除条目的**密文行数**（锁态可用：只数行，不解密）。
     *
     * 自动填充据此判断「库里一条都没有」时不再弹解锁 / 搜索入口；
     * 口径必须与 [observeByVault] 一致（同一 `deletedDate IS NULL`）。
     */
    @Query("SELECT COUNT(*) FROM ciphers WHERE vaultId = :vaultId AND deletedDate IS NULL")
    suspend fun countActiveByVault(vaultId: String): Int

    /** 回收站行（deletedDate 非空，最近删除在前）。 */
    @Query("SELECT * FROM ciphers WHERE vaultId = :vaultId AND deletedDate IS NOT NULL ORDER BY deletedDate DESC")
    fun observeTrashByVault(vaultId: String): Flow<List<CipherEntity>>

    /** 回收站行一次性快照（自动清理扫描用；口径与 [observeTrashByVault] 一致）。 */
    @Query("SELECT * FROM ciphers WHERE vaultId = :vaultId AND deletedDate IS NOT NULL ORDER BY deletedDate DESC")
    suspend fun getTrashByVault(vaultId: String): List<CipherEntity>

    @Query("SELECT * FROM ciphers WHERE vaultId = :vaultId ORDER BY id")
    suspend fun listByVault(vaultId: String): List<CipherEntity>

    /**
     * 该库全部密文行数（含回收站；与 [listByVault] 同口径）。
     * 同步空库保护只需要计数，不应把整库 `encryptedPayload` 读进内存。
     */
    @Query("SELECT COUNT(*) FROM ciphers WHERE vaultId = :vaultId")
    suspend fun countAllByVault(vaultId: String): Int

    /** 该库全部行 id（含回收站；只取主键，不读 `encryptedPayload`）。 */
    @Query("SELECT id FROM ciphers WHERE vaultId = :vaultId")
    suspend fun listIdsByVault(vaultId: String): List<String>

    @Query("SELECT * FROM ciphers WHERE id = :id")
    suspend fun get(id: String): CipherEntity?

    /** 单条目流（详情页用；删除/换 id 后自动重发）。 */
    @Query("SELECT * FROM ciphers WHERE id = :id")
    fun observe(id: String): Flow<CipherEntity?>

    @Upsert suspend fun upsertAll(items: List<CipherEntity>)

    @Query("DELETE FROM ciphers WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM ciphers WHERE vaultId = :vaultId")
    suspend fun clearVault(vaultId: String)
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders WHERE vaultId = :vaultId ORDER BY id")
    fun observeByVault(vaultId: String): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE vaultId = :vaultId")
    suspend fun listByVault(vaultId: String): List<FolderEntity>

    @Upsert suspend fun upsertAll(items: List<FolderEntity>)

    /**
     * 单行写入（2026-10-27 · 文件夹 CRUD）。
     *
     * ⚠️ 此前**只有** [upsertAll] 这个"整体替换"入口 —— 那是为 sync 的
     * 服务端全量收敛设计的。文件夹的新建/改名需要一个"只动这一行"的写，
     * 用 `upsertAll(listOf(row))` 也能达到同样效果，但语义上会被误读成"同步写"。
     */
    @Upsert suspend fun upsertOne(row: FolderEntity)

    @Query("DELETE FROM folders WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun get(id: String): FolderEntity?

    @Query("DELETE FROM folders WHERE vaultId = :vaultId")
    suspend fun clearVault(vaultId: String)
}

/**
 * 组织（v4，2026-10-21）。
 *
 * ⚠️ 没有任何写路径走"读出来改一改写回去"：sync 是**整体替换**语义
 * （`upsertAll` + 按服务端集合 `deleteByIds`），与 folders 一致 —— 组织在
 * Vaultix 里不可创建，服务端才是唯一真源。
 */
@Dao
interface OrganizationDao {
    @Query("SELECT * FROM organizations WHERE vaultId = :vaultId ORDER BY id")
    fun observeByVault(vaultId: String): Flow<List<OrganizationEntity>>

    @Query("SELECT * FROM organizations WHERE vaultId = :vaultId")
    suspend fun listByVault(vaultId: String): List<OrganizationEntity>

    @Upsert suspend fun upsertAll(items: List<OrganizationEntity>)

    @Query("DELETE FROM organizations WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM organizations WHERE vaultId = :vaultId")
    suspend fun clearVault(vaultId: String)
}

/** 集合（v4）。语义与 [OrganizationDao] 相同：sync 整体替换。 */
@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections WHERE vaultId = :vaultId ORDER BY id")
    fun observeByVault(vaultId: String): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections WHERE vaultId = :vaultId")
    suspend fun listByVault(vaultId: String): List<CollectionEntity>

    @Upsert suspend fun upsertAll(items: List<CollectionEntity>)

    @Query("DELETE FROM collections WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM collections WHERE vaultId = :vaultId")
    suspend fun clearVault(vaultId: String)
}

@Dao
interface PendingOpDao {
    /** 按入队顺序取待推送操作。 */
    @Query("SELECT * FROM pending_ops WHERE vaultId = :vaultId ORDER BY localId")
    suspend fun listByVault(vaultId: String): List<PendingOpEntity>

    /** 该库待推送操作涉及的 cipherId（去重；不读 payload）。 */
    @Query("SELECT DISTINCT cipherId FROM pending_ops WHERE vaultId = :vaultId")
    suspend fun listCipherIdsByVault(vaultId: String): List<String>

    /**
     * 观察「尚未推上云」的条目 id 集合（列表云图标的判据，见 `.ai/ISSUES.md` #76）。
     *
     * 只取**条目级**操作（CREATE / UPDATE），因为它们对应「某条内容还没同步」；
     * 删除类（SOFT_DELETE / DELETE / RESTORE）的条目在列表里本就不可见，
     * 让它们参与判定只会把已删条目标成「待推送」。
     *
     * 用 Flow 而非挂起函数：推送成功后队列行被删掉，图标要**自动**从云加斜杠变成云。
     */
    @Query(
        "SELECT DISTINCT cipherId FROM pending_ops " +
            "WHERE vaultId = :vaultId AND op IN ('CREATE', 'UPDATE')",
    )
    fun observeItemLevelIds(vaultId: String): Flow<List<String>>

    @Upsert suspend fun enqueue(op: PendingOpEntity)

    /**
     * ★ 把某个临时本地 id 上的待推送操作**整体改指**到服务端 id。
     *
     * 场景：离线新建的条目用本地 UUID 入队，推送成功后服务端另分配一个 id，
     * 本地行随之迁移（见 `BitwardenSyncService.remapCreatedLocalRow`）。
     * 若只迁移条目行而留下队列，后续那些 UPDATE/DELETE 会拿着**已不存在的
     * 临时 id** 去请求服务端 ⇒ 404 ⇒ 被当成自定义失败弃单 ⇒ 用户那笔编辑消失。
     *
     * ⚠️ 与之配套的另一半在 `flushPending`（内存里已读出的 op 列表也要跟着改，
     *    否则**本次**循环里排在后面的那几条仍然是旧 id）—— 两处缺一不可。
     */
    @Query("UPDATE pending_ops SET cipherId = :newId WHERE cipherId = :oldId")
    suspend fun repointCipherId(oldId: String, newId: String)

    @Query("DELETE FROM pending_ops WHERE localId = :localId")
    suspend fun remove(localId: Long)

    @Query("UPDATE pending_ops SET retryCount = retryCount + 1 WHERE localId = :localId")
    suspend fun incrementRetry(localId: Long)

    @Query("DELETE FROM pending_ops WHERE vaultId = :vaultId")
    suspend fun clearVault(vaultId: String)
}
