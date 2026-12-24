/*
 * Vaultix — app:ui:security
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.security

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.datastore.SecurityCenterPreferences
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.security.PasswordBreachChecker
import io.vaultix.vaultix.security.PasswordBreachException
import io.vaultix.vaultix.security.VaultPasswordHealth
import io.vaultix.vaultix.session.ActiveVaultStore
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 「密码安全中心」数据源（2026-12-24，用户要求把库的安全中心接进库统计）。
 *
 * ## 数据流与状态边界
 *
 * - **本地体检**（弱密码 / 重复密码 / 未设密码）：订阅当前活跃库的 `observeItems` **实时重算**，
 *   纯内存、零网络。锁态或没有活跃库 → `report = null`（整页画引导解锁空态，**不谎报 0 风险**）。
 * - **泄露检测**（HIBP k-anonymity）：**只由 `checkBreaches()` 触发**（按钮点击），不随页面打开自动联网。
 *   进度与结果单独放在 `_breach` StateFlow，进度跳动只重组进度条，不重跑本地强度评分。
 * - **切库防串结果**：[BreachState.forVaultId] 记录这批结果属于哪个库；切到别的库时组合层自动
 *   回退成「未检测」显示（即便旧请求晚一步完成，也不会把 A 库的泄露结论挂到 B 库头上）。
 * - 密码明文与哈希**均不落盘、不记日志**；对外 `UiState` 只暴露条目列表与计数。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VaultSecurityViewModel @Inject constructor(
    activeVaultStore: ActiveVaultStore,
    vaultRepository: VaultRepository,
    itemRepository: ItemRepository,
    private val breachChecker: PasswordBreachChecker,
    private val securityPreferences: SecurityCenterPreferences,
) : ViewModel() {

    enum class BreachStatus { IDLE, RUNNING, DONE, FAILED }

    data class BreachState(
        val status: BreachStatus = BreachStatus.IDLE,
        val done: Int = 0,
        val total: Int = 0,
        /** `SHA-1 大写 hex` → 泄露出现次数（仅含 >0 的命中项）。 */
        val compromisedCounts: Map<String, Int> = emptyMap(),
        /** 失败时的 HTTP 码；`-1` 代表网络/IO 异常。 */
        val errorHttpCode: Int? = null,
        val forVaultId: String? = null,
    )

    data class CompromisedItem(val item: VaultItem, val occurrences: Int)

    data class UiState(
        val vaultId: String? = null,
        val vaultName: String = "",
        val isUnlocked: Boolean = false,
        val report: VaultPasswordHealth.Report? = null,
        val breach: BreachState = BreachState(),
        val compromisedEntries: List<CompromisedItem> = emptyList(),
        /** 当前库是否已被用户「忽略检查」：隐藏风险与泄露提示、总览转绿。 */
        val riskIgnored: Boolean = false,
    ) {
        val hasLocalIssues: Boolean get() = (report?.riskItemCount ?: 0) > 0
        val hasCompromised: Boolean get() = compromisedEntries.isNotEmpty()
    }

    private data class AnalysisKey(val vaultId: String?, val unlocked: Boolean, val vaultName: String)

    private data class Analysis(
        val key: AnalysisKey,
        val report: VaultPasswordHealth.Report?,
        val loginItems: List<VaultItem>,
    )

    private val _breach = MutableStateFlow(BreachState())
    private var breachJob: Job? = null

    private val analysisFlow = combine(
        activeVaultStore.activeVaultId,
        vaultRepository.observeVaults(),
    ) { id, vaults ->
        val vault = vaults.firstOrNull { it.id == id }
        AnalysisKey(id, vault?.unlocked == true, vault?.name.orEmpty())
    }
        .distinctUntilChanged()
        .flatMapLatest { key ->
            if (key.vaultId == null || !key.unlocked) {
                flowOf(Analysis(key, report = null, loginItems = emptyList()))
            } else {
                itemRepository.observeItems(key.vaultId).map { items ->
                    Analysis(
                        key = key,
                        report = VaultPasswordHealth.analyze(items),
                        loginItems = items.filter { it.type == VaultItemType.Login },
                    )
                }
            }
        }

    private val latestAnalysis = MutableStateFlow<Analysis?>(null)

    val state: StateFlow<UiState> = combine(
        analysisFlow.onEach { latestAnalysis.value = it },
        _breach,
        securityPreferences.ignoredVaultIds,
    ) { analysis, rawBreach, ignoredIds ->
        val effectiveBreach =
            if (rawBreach.forVaultId == analysis.key.vaultId) rawBreach else BreachState()
        val compromised = buildCompromisedList(
            key = analysis.key,
            loginItems = analysis.loginItems,
            breach = effectiveBreach,
        )
        UiState(
            vaultId = analysis.key.vaultId,
            vaultName = analysis.key.vaultName,
            isUnlocked = analysis.key.unlocked && analysis.report != null,
            report = analysis.report,
            breach = effectiveBreach,
            compromisedEntries = compromised,
            riskIgnored = analysis.key.vaultId != null && analysis.key.vaultId in ignoredIds,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SUBSCRIBE_STOP_MS),
        initialValue = UiState(),
    )

    /** 手动触发匿名泄露检测（只查当前活跃库的非空登录密码、按密码去重）。 */
    fun checkBreaches() {
        if (_breach.value.status == BreachStatus.RUNNING) return
        val analysis = latestAnalysis.value ?: return
        val vaultId = analysis.key.vaultId
        if (vaultId == null || !analysis.key.unlocked) return
        val passwords = analysis.loginItems
            .map { it.password }
            .filter { it.isNotEmpty() }
            .toSet()

        breachJob?.cancel()
        breachJob = viewModelScope.launch {
            _breach.value = BreachState(
                status = BreachStatus.RUNNING,
                total = passwords.size,
                forVaultId = vaultId,
            )
            try {
                val result = breachChecker.checkPasswords(passwords) { done, total ->
                    _breach.update { current ->
                        if (current.forVaultId == vaultId) current.copy(done = done, total = total) else current
                    }
                }
                _breach.value = BreachState(
                    status = BreachStatus.DONE,
                    done = passwords.size,
                    total = passwords.size,
                    compromisedCounts = result,
                    forVaultId = vaultId,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: PasswordBreachException) {
                // Checker 已把网络/IO 异常统一收敛成 PasswordBreachException（httpCode = -1），此处不再兜泛 Exception。
                _breach.value = BreachState(
                    status = BreachStatus.FAILED,
                    errorHttpCode = error.httpCode,
                    forVaultId = vaultId,
                )
            }
        }
    }

    /** 忽略 / 恢复当前活跃库的风险提示；按库存持久化，切库不影响。 */
    fun setRiskIgnored(ignored: Boolean) {
        val vaultId = latestAnalysis.value?.key?.vaultId ?: return
        viewModelScope.launch {
            securityPreferences.setIgnored(vaultId, ignored)
        }
    }

    private fun buildCompromisedList(
        key: AnalysisKey,
        loginItems: List<VaultItem>,
        breach: BreachState,
    ): List<CompromisedItem> {
        if (breach.status != BreachStatus.DONE || breach.forVaultId != key.vaultId) return emptyList()
        if (breach.compromisedCounts.isEmpty()) return emptyList()
        return loginItems.mapNotNull { item ->
            if (item.password.isEmpty()) return@mapNotNull null
            val hash = PasswordBreachChecker.sha1HexUpper(item.password)
            val count = breach.compromisedCounts[hash] ?: 0
            if (count > 0) CompromisedItem(item, count) else null
        }.sortedByDescending { it.occurrences }
    }

    private companion object {
        const val SUBSCRIBE_STOP_MS = 5_000L
    }
}
