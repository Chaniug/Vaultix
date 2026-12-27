/*
 * Vaultix — app:ui:cardwallet
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 卡包 Tab 的**容器与列表**（Docs/progress/main-shell-migration.md §6.1.3）。
 * 参考 Bastion `ui/cardwallet/CardWalletContent.kt`（容器结构，53 行）后**按 Vaultix
 * 条目模型重写**：Bastion 的 pane 以「私有条目类型（BankCard/Document/BillingAddress）」
 * 为参数，Vaultix 无这些类型，故不搬 pane，只搬纯视觉组件（[CardBrandIcon]）。
 * 内容源 = 当前活跃库内 `Cipher type=3`（[io.vaultix.model.VaultItemType.Card]）条目。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.cardwallet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.session.ActiveVaultStore
import io.vaultix.vaultix.ui.common.MultiVaultWriteReport
import io.vaultix.vaultix.ui.common.SaveTargetVault
import io.vaultix.vaultix.ui.common.VaultWriteFailure
import io.vaultix.vaultix.ui.common.resolveSaveTargetIds
import io.vaultix.vaultix.ui.common.supportsCardEntries
import io.vaultix.vaultix.ui.common.toSaveTargetVaults
import io.vaultix.vaultix.ui.common.writeItemToTargets
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 卡包 Tab。
 *
 * 库 id 取自 [ActiveVaultStore]（**不是**路由参数）——主界面是 Tab 容器，
 * 不携带 vaultId（Docs/progress/main-shell-migration.md A4）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CardWalletViewModel @Inject constructor(
    private val activeVaultStore: ActiveVaultStore,
    private val itemRepository: ItemRepository,
    private val vaultRepository: VaultRepository,
    private val doorLocks: io.vaultix.domain.HouseDoorLockRepository? = null,
    private val houseKeyStore: io.vaultix.data.repository.HouseKeyStore? = null,
) : ViewModel() {

    /**
     * 卡包内容 = 活跃库内的银行卡 + 身份 / 个人信息条目（2026-11-09 22:20 用户反馈）。
     *
     * 改前只筛 [VaultItemType.Card]，于是 Bitwarden 的 `TYPE_IDENTITY` 与 KDBX
     * `KdbxItemMapper.toVaultIdentity` 产出的身份条目**都被这一行挡在卡包外**，
     * 只能混在密码条目页里看到，用户报「卡包里看不到个人信息」。
     *
     * ⚠️ 这是**纯客户端展示归置**：不改任何条目类型、不搬数据、不碰
     * Bitwarden / KDBX 的 mapper 与远程同步（用户 21:14 明确划的边界）。
     * 密码页仍是这些条目的数据源，两边都能看到，不是互斥。
     */
    val cards: StateFlow<List<VaultItem>> = activeVaultStore.activeVaultId
        .flatMapLatest { vaultId ->
            if (vaultId.isNullOrBlank()) emptyFlow() else itemRepository.observeItems(vaultId)
        }
        .map { items ->
            items.filter { it.type == VaultItemType.Card || it.type == VaultItemType.Identity }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    /**
     * 当前活跃库**能不能建银行卡**（A3 · 2026-10-13）。
     *
     * KDBX 的 mapper 只产 Login / SecureNote，写回对 Card 字段静默丢弃
     * ★ 11-07：KDBX 侧已解除限制 —— writer/mapper 对 Card 载荷双向保真，
     *    见 [supportsCardEntries]。这里保留 StateFlow 是为了库类型尚未解析时
     *    仍能有一致的显隐口径，不再承担"拦截空壳条目"的职责。
     *
     * 初始值 `true`（加载中不闪避）：库摘要流首发很快，FAB 不会可见地跳变。
     */
    val cardCreationSupported: StateFlow<Boolean> = activeVaultStore.activeVaultId
        .flatMapLatest { vaultId ->
            if (vaultId.isNullOrBlank()) {
                flowOf(false)
            } else {
                vaultRepository.observeVaults()
                    .map { vaults -> supportsCardEntries(vaults.firstOrNull { it.id == vaultId }?.kind) }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = true,
        )

    /**
     * 新建卡片表单的「保存到库」候选（全部库 + 实时解锁态，口径与 `ItemsViewModel` /
     * `TotpCodesViewModel` 同源）。
     *
     * 只有新建时可多选；编辑沿用条目详情页那条路（各库独立，不跨库联动）。
     * 2026-12-19 21:09 用户实机反馈「卡包界面点击新建卡包，好像都没有选择库的选项」
     * —— 卡包是三种新建入口里唯一没接多库保存的（条目 / 验证码 / 通行密钥都已接）。
     */
    val saveTargets: StateFlow<List<SaveTargetVault>> = io.vaultix.vaultix.ui.common.observeSaveTargetsFlow(
        vaultRepository,
        houseKeyStore,
    ).stateIn(scope = viewModelScope, started = SharingStarted.Eagerly, initialValue = emptyList())

    /** 保存结果的可见提示（与验证码 / 条目表单同一口径：单库成功保持安静）。 */
    sealed interface SaveEvent {
        data class SavedToVaults(val vaultNames: List<String>) : SaveEvent
        data class PartiallySaved(
            val savedVaultNames: List<String>,
            val failed: List<VaultWriteFailure>,
        ) : SaveEvent
        data class AllFailed(val failed: List<VaultWriteFailure>) : SaveEvent
        data class Failed(val message: String?) : SaveEvent
    }

    private val _saveEvents = Channel<SaveEvent>(Channel.BUFFERED)
    val saveEvents: Flow<SaveEvent> = _saveEvents.receiveAsFlow()

    /**
     * 当前活跃库 id（只读快照）。
     *
     * 表单需要的「基准库」：默认勾选的库 + 文件夹归属判断（`SaveTargetSelectionState` 的
     * `currentVaultId`）。与 [cards] 同源 —— 都是 [ActiveVaultStore]，不在界面另取一份。
     */
    val currentVaultId: String? get() = activeVaultStore.current()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    /** 新建卡片（「+」按钮触发的表单回传）。id 由 data 层分配。 */
    fun createCard(item: VaultItem) {
        createCard(item, targetVaultIds = setOfNotNull(activeVaultStore.current()))
    }

    /**
     * 新建卡片到指定目标库（新建表单勾选多个已解锁库时调用）。
     *
     * 与 `ItemsViewModel.createItem(item, targetVaultIds)` 同口径：
     * - 目标经 [resolveSaveTargetIds] 去重 / 过滤未解锁 / 兜底当前库；
     * - 逐库独立写入（[writeItemToTargets]）：一个库失败不影响其它库，部分失败必须可见；
     * - 每个目标库只拿到自己的副本（id 清空）。
     */
    fun createCard(item: VaultItem, targetVaultIds: Collection<String>) {
        val formVaultId = activeVaultStore.current() ?: return
        if (item.title.isBlank() || _saving.value) return
        _saving.value = true
        // ⚠️ `saving` 必须在 finally 里复位（#297 的教训：异常逃逸会让闸门永久卡住）。
        viewModelScope.launch {
            val available = saveTargets.value
            val report = try {
                writeItemToTargets(
                    itemRepository = itemRepository,
                    item = item,
                    targetVaultIds = resolveSaveTargetIds(targetVaultIds, available, formVaultId),
                    formVaultId = formVaultId,
                    vaultNames = available.associate { it.id to it.name },
                    ensureTargetReady = { id -> io.vaultix.vaultix.ui.common.openSaveTargetIfNeeded(doorLocks, id) },
                )
            } finally {
                _saving.value = false
            }
            saveEventOf(report)?.let { _saveEvents.send(it) }
        }
    }

    /** 多库写入结果 → 提示事件；单库成功返回 null（保持历史上的安静保存）。 */
    private fun saveEventOf(report: MultiVaultWriteReport): SaveEvent? {
        val single = report.singleResult
        return when {
            single != null -> if (single.succeeded) null else SaveEvent.Failed(single.error)
            report.results.isEmpty() -> SaveEvent.Failed(null)
            report.allSucceeded -> SaveEvent.SavedToVaults(report.succeeded.map { it.vaultName })
            report.succeeded.isEmpty() -> SaveEvent.AllFailed(report.failures())
            else -> SaveEvent.PartiallySaved(
                savedVaultNames = report.succeeded.map { it.vaultName },
                failed = report.failures(),
            )
        }
    }

    /**
     * 「按住后滑动删除」（与密码列表同一手势语义）：走**软删除**进回收站，可恢复。
     * 卡包 Tab 因此不必切到详情页也能删卡，同时保留误删的安全网。
     */
    fun deleteCard(item: VaultItem) {
        val vaultId = activeVaultStore.current() ?: return
        viewModelScope.launch { itemRepository.softDeleteItem(vaultId = vaultId, itemId = item.id) }
    }
}
