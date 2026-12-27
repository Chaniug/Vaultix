/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import io.vaultix.common.logging.VaultixLog
import io.vaultix.data.repository.HouseKeyStore
import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.domain.VaultSaveOutcome
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

/**
 * 「新建时可保存到多个库」的**纯逻辑**（不碰 Compose 运行时，JVM 单测直接跑）。
 *
 * ## 语义边界（2026-12-19 用户确认）
 *
 * - 只在**新建**（条目 / 通行密钥 / 验证码）时允许一次写入多个**已解锁**的库；
 * - 每个库各得到一份**独立副本**（独立 id），之后修改 / 删除各库互不影响 ——
 *   不做跨库配对表，也不联动修改 / 删除；
 * - 不允许把同一份数据重复写进同一个库：目标 id 先去重、再按库列表顺序固定写出；
 * - 未解锁的库绝不作为写入目标（仓储在未解锁时会失败，这里提前过滤避免半途失败）。
 *
 * 把判断集中在这里而不是散在三个入口（条目表单 / 验证码表单 / 通行密钥创建）里：
 * 那三处曾出现「同一口径各自写一遍」的漂移，规则必须只有一个真源。
 */

/**
 * 一个可选的保存目标库（[VaultSummary] 的 UI 投影，不含账号密文等敏感信息）。
 *
 * [houseUnlockable]：当前会话未开，但腰间房钥匙在内存且该库有房间信封 ⇒ 保存时可凭房间信封
 * 毫秒级免密打开（「只开目标库」下其它库会话虽关着，并不是要你重新输主密码）。
 * [selectable] 才是「能否勾选写入」的唯一判据。
 */
data class SaveTargetVault(
    val id: String,
    val name: String,
    val kind: VaultKind,
    val unlocked: Boolean,
    val houseUnlockable: Boolean = false,
) {
    val selectable: Boolean get() = unlocked || houseUnlockable
}

/** 把库摘要投影成「保存到库」候选（顺序沿用库列表顺序）。 */
fun List<VaultSummary>.toSaveTargetVaults(
    houseUnlockableIds: Set<String> = emptySet(),
): List<SaveTargetVault> = map { vault ->
    SaveTargetVault(
        id = vault.id,
        name = vault.name,
        kind = vault.kind,
        unlocked = vault.unlocked,
        houseUnlockable = !vault.unlocked && vault.id in houseUnlockableIds,
    )
}

/** 房钥匙在内存时返回当前有房间信封的库 id 集合（这些库可被房间信封秒开写入），否则空集。 */
suspend fun currentHouseUnlockableIds(houseKeyStore: HouseKeyStore): Set<String> {
    if (!houseKeyStore.isUnlocked) return emptySet()
    return runCatching { houseKeyStore.roomVaultIds().toSet() }
        .onFailure { if (it is CancellationException) throw it }
        .getOrDefault(emptySet())
}

/** 「保存到库」候选流：同时跟随库列表、房钥匙在内存态与房间信封集合变化（多处表单共用同一真源）。 */
@OptIn(ExperimentalCoroutinesApi::class)
fun observeSaveTargetsFlow(
    vaultRepository: VaultRepository,
    houseKeyStore: HouseKeyStore?,
): Flow<List<SaveTargetVault>> {
    val vaultsFlow = vaultRepository.observeVaults()
    if (houseKeyStore == null) return vaultsFlow.map { it.toSaveTargetVaults() }
    return combine(vaultsFlow, houseKeyStore.isUnlockedFlow, houseKeyStore.roomsVersion) { vaults, _, _ ->
        vaults
    }.mapLatest { vaults -> vaults.toSaveTargetVaults(currentHouseUnlockableIds(houseKeyStore)) }
}

/** 写前确保目标库会话已打开（房钥匙在手时直接走房间信封秒开，不切活跃库、不弹密码/指纹）。 */
suspend fun openSaveTargetIfNeeded(doorLocks: HouseDoorLockRepository?, vaultId: String): Boolean {
    if (doorLocks == null) return true
    val outcome = runCatching { doorLocks.ensureVaultUnlocked(vaultId) }
        .onFailure { if (it is CancellationException) throw it }
        .getOrNull()
    return outcome is EnsureVaultUnlockOutcome.Opened || outcome is EnsureVaultUnlockOutcome.AlreadyUnlocked
}

/**
 * 「保存到库」选择区的状态打包（供表单与通行密钥弹窗共用，避免参数表继续膨胀）。
 */
data class SaveTargetSelectionState(
    val targets: List<SaveTargetVault> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val onSelectionChange: (Set<String>) -> Unit = {},
) {
    /**
     * 点保存时再规范化一次（去重 / 过滤未解锁 / 兜底当前库）：
     * UI 上的勾选可能与服务端刚下发的解锁态漂移，真值以这一刻的库列表为准。
     */
    fun resolvedIds(fallbackVaultId: String?): Set<String> =
        resolveSaveTargetIds(selectedIds, targets, fallbackVaultId).toSet()
}

/**
 * 打开新建表单时的默认选择：**只勾当前库**（若当前库已解锁且存在于列表里）；
 * 否则退到第一个已解锁库；没有任何已解锁库时为空集（表单保存会失败并如实提示）。
 */
fun defaultSaveTargetIds(available: List<SaveTargetVault>, currentVaultId: String?): Set<String> {
    val unlockedIds = available.filter { it.selectable }.map { it.id }
    val preferred = currentVaultId?.takeIf { it in unlockedIds } ?: unlockedIds.firstOrNull()
    return preferred?.let { setOf(it) } ?: emptySet()
}

/**
 * 切换某个库的勾选：
 * - 不可写入（未解锁且房钥匙也开不了）/ 不存在的库不响应；
 * - 取消勾选时**至少保留一个**目标（否则保存没有去处）；
 * - Set 天然去重，重复点击同一库不会产生重复写入。
 */
fun toggleSaveTarget(
    selected: Set<String>,
    vaultId: String,
    available: List<SaveTargetVault>,
): Set<String> {
    val target = available.firstOrNull { it.id == vaultId } ?: return selected
    if (!target.selectable) return selected
    if (vaultId in selected) {
        if (selected.size <= 1) return selected
        return selected - vaultId
    }
    return selected + vaultId
}

/**
 * 规范化真正要写入的目标库列表（**唯一真源**，三处新建入口都走它）：
 *
 * 1. 去掉首尾空白 / 空 id / 重复 id（同一份数据绝不重复写同一个库）；
 * 2. 库列表已加载时：只保留其中 `unlocked == true` 的库；显式选择与未解锁库全无交集时
 *    回退到「当前库（若已解锁）→ 否则第一个已解锁库」；连一个已解锁库都没有时返回空表；
 * 3. 库列表尚未加载（或测试夹具未提供）时：不清空显式选择，空则回退当前库 ——
 *    不能因为概览流还没到就把用户要存的目标库静默丢掉；
 * 4. 输出顺序固定按 [available] 的库顺序（稳定、可预期，也天然去重）。
 */
fun resolveSaveTargetIds(
    selected: Collection<String>,
    available: List<SaveTargetVault>,
    fallbackVaultId: String?,
): List<String> {
    val requested = selected.asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .toList()
    if (available.isEmpty()) {
        if (requested.isNotEmpty()) return requested
        return listOfNotNull(fallbackVaultId?.takeIf { it.isNotBlank() })
    }
    val unlockedIds = available.filter { it.selectable }.map { it.id }
    val unlockedSet = unlockedIds.toSet()
    val picked = requested.filter { it in unlockedSet }.toSet()
    val effective = when {
        picked.isNotEmpty() -> picked
        fallbackVaultId != null && fallbackVaultId in unlockedSet -> setOf(fallbackVaultId)
        else -> setOfNotNull(unlockedIds.firstOrNull())
    }
    return available.map { it.id }.filter { it in effective }
}

/**
 * 把表单快照转成**目标库**要写的那一份：
 * - `id` 必须清空（每个库由 data 层分配自己的 id；绝不能把源库 id 当作目标库的新条目 id）；
 * - `folderId` 只在表单所属库保留：文件夹 id 是库内局部标识，带到别的库要么找不到
 *   （KDBX 报错）要么挂错文件夹（数据污染）⇒ 对其它目标库置空，落到该库根目录；
 * - 其余字段原样保留，各库拿到一份完整的独立副本。
 */
fun VaultItem.forSaveTarget(targetVaultId: String, formVaultId: String?): VaultItem {
    val base = copy(id = "")
    return if (formVaultId != null && targetVaultId != formVaultId) {
        base.copy(folderId = null)
    } else {
        base
    }
}

/**
 * 单个目标库的写入结果。
 *
 * ⚠️ 成功判据是 [outcome] 非空**或** [alreadyPresent]，不是 `error == null`：仓储失败时异常的
 * `message` 可能为 null（例如无消息的异常），那种失败仍必须算失败。
 *
 * [alreadyPresent] = 该库**本来就已是目标状态**（例如那条登录条目已含同一个 credentialId），
 * 于是**没有调用仓储**：既不能算失败，也不该谎报"刚写了一次"。
 */
data class VaultWriteResult(
    val vaultId: String,
    val vaultName: String,
    val outcome: VaultSaveOutcome?,
    val error: String?,
    val alreadyPresent: Boolean = false,
    val errorRes: Int? = null,
) {
    val succeeded: Boolean get() = outcome != null || alreadyPresent
}

/** 一次多库写入的汇总（保持目标库顺序）。 */
data class MultiVaultWriteReport(val results: List<VaultWriteResult>) {
    /** 恰好只有一个目标库时的结果（空表与多库时均为 null）。 */
    val singleResult: VaultWriteResult? get() = results.singleOrNull()
    val succeeded: List<VaultWriteResult> get() = results.filter { it.succeeded }
    val failed: List<VaultWriteResult> get() = results.filterNot { it.succeeded }
    val allSucceeded: Boolean get() = results.isNotEmpty() && failed.isEmpty()

    /** 失败明细（库名 + 原因），供各入口统一汇报。 */
    fun failures(): List<VaultWriteFailure> =
        failed.map { VaultWriteFailure(it.vaultName, it.error, it.errorRes) }
}

/** 一个目标库写入失败的可见明细（库名 + 可空的失败原因；[reasonRes] 非空时优先按资源解析文案）。 */
data class VaultWriteFailure(val vaultName: String, val reason: String?, val reasonRes: Int? = null)

/**
 * 逐库写入同一条新建条目，返回每个库的结果（成功/失败都收集，不半途丢弃）。
 *
 * - 每个目标库独立 try/catch：一个库失败不影响其它库的写入（部分成功仍要如实回报）；
 * - 写前经 [ensureTargetReady] 确认会话已开：房钥匙在手的房间库由调用方在此用房间信封秒开
 *   （不开活跃库、不弹指纹/密码）；打不开如实计入该库失败，不静默丢目标；
 * - `CancellationException` 原样上抛（结构化并发），其余 Throwable 收口成失败结果
 *   —— 与 `ItemsViewModel.createItem` 的 #297 策略一致：写路径异常不能逃逸到
 *   `CoroutineExceptionHandler` 把 App 带崩；
 * - 每个库写入前经 [forSaveTarget] 生成各自的副本（清 id / 清跨库 folderId）。
 */
@Suppress("TooGenericExceptionCaught") // 写路径中断要留痕并如实汇报，见 KDoc
suspend fun writeItemToTargets(
    itemRepository: ItemRepository,
    item: VaultItem,
    targetVaultIds: List<String>,
    formVaultId: String?,
    vaultNames: Map<String, String>,
    ensureTargetReady: suspend (String) -> Boolean = { true },
): MultiVaultWriteReport {
    val results = targetVaultIds.map { vaultId ->
        val name = vaultNames[vaultId] ?: vaultId
        try {
            if (!ensureTargetReady(vaultId)) {
                VaultWriteResult(
                    vaultId = vaultId,
                    vaultName = name,
                    outcome = null,
                    error = null,
                    errorRes = R.string.save_target_open_failed,
                )
            } else {
                val result = itemRepository.createItem(vaultId, item.forSaveTarget(vaultId, formVaultId))
                VaultWriteResult(
                    vaultId = vaultId,
                    vaultName = name,
                    outcome = result.getOrNull(),
                    error = result.exceptionOrNull()?.message,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // 与 data 层 `ItemRepositoryImpl.SYNC_TAG` 同一个 tag：一次新建的写路径在日志里连续可查。
            VaultixLog.w(SYNC_TAG) {
                "多库写路径中断：vaultId=$vaultId 抛出 ${e.javaClass.simpleName} ⇒ 该库未落库"
            }
            VaultWriteResult(vaultId, name, outcome = null, error = e.message)
        }
    }
    return MultiVaultWriteReport(results)
}

private const val SYNC_TAG = "VaultixSync"
