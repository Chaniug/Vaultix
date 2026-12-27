/*
 * Vaultix — app:session
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 * ---------------------------------------------------------------------------
 * 全局唯一活跃库（统一门锁定稿 §6.1 修订：只看用户选择意图与库存在性，不再绑定 `unlocked` 集合）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.session

import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Singleton
class ActiveVaultStore @Inject constructor(
    private val preferences: VaultixPreferences,
    private val vaultRepository: VaultRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _activeVaultId = MutableStateFlow<String?>(null)

    val activeVaultId: StateFlow<String?> = _activeVaultId.asStateFlow()

    /** 本进程内用户显式选过的库（仅内存，不写默认库键）。 */
    private var sessionSelectedId: String? = null

    init {
        scope.launch {
            combine(
                preferences.activeVaultId,
                preferences.defaultVaultId,
                vaultRepository.observeVaults(),
            ) { selected, saved, vaults ->
                val orderedIds = vaults.map { it.id }
                if (sessionSelectedId != null && sessionSelectedId !in orderedIds) {
                    sessionSelectedId = null
                }
                pick(sessionSelectedId ?: selected, saved, orderedIds, sessionSelectedId != null)
            }
                .distinctUntilChanged()
                .collect { _activeVaultId.value = it }
        }
    }

    /** 权威解析当前活跃库（挂起、每次真实重算，并回写 [activeVaultId]）。 */
    suspend fun resolve(): String? {
        val orderedIds = vaultRepository.observeVaults().first().map { it.id }
        val resolved = pick(
            selected = sessionSelectedId ?: preferences.activeVaultId.first(),
            saved = preferences.defaultVaultId.first(),
            orderedIds = orderedIds,
            fromSession = sessionSelectedId != null,
        )
        _activeVaultId.value = resolved
        return resolved
    }

    private fun pick(
        selected: String?,
        saved: String?,
        orderedIds: List<String>,
        fromSession: Boolean,
    ): String? = when {
        orderedIds.isEmpty() -> null
        fromSession && selected != null && selected in orderedIds -> selected
        saved != null && saved in orderedIds -> saved
        selected != null && selected in orderedIds -> selected
        else -> orderedIds.firstOrNull()
    }

    fun select(vaultId: String) {
        if (vaultId.isBlank()) return
        sessionSelectedId = vaultId
        _activeVaultId.value = vaultId
        scope.launch { preferences.setActiveVaultId(vaultId) }
    }

    fun setDefault(vaultId: String?) {
        scope.launch { preferences.setDefaultVaultId(vaultId) }
    }

    suspend fun setDefaultIfAbsent(vaultId: String): Boolean {
        if (vaultId.isBlank()) return false
        return preferences.trySetDefaultVaultIfAbsent(vaultId)
    }

    fun current(): String? = _activeVaultId.value
}
