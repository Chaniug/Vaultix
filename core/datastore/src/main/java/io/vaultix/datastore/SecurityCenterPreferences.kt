/*
 * Vaultix — core:datastore
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 密码安全中心的「忽略风险提示」偏好（2026-12-24，用户需求）。
 *
 * ## 为什么按库存（`Set<vaultId>`）
 *
 * 忽略是「我已知晓这个库的风险、暂时不想再被提示」的意图，只应对当前库生效；
 * 切到另一个密码库如果也被静默忽略，就变成「假安全」。集合键随库增删自动失效，
 * 不需要额外的清理逻辑。
 *
 * ## 默认值与降级
 *
 * 默认空集合 = 不忽略。读取仍走 [safePreferencesFlow]，文件损坏/首次运行退回空偏好，
 * 只会退成「正常提示风险」，不会退成「静默忽略」。
 */
@Singleton
class SecurityCenterPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    private companion object {
        /** 持久化键名：键名是对用户数据的接口，改名 = 用户的忽略记录被重置。 */
        val IGNORED_VAULT_IDS = stringSetPreferencesKey("security_center_ignored_vault_ids")
    }

    /** 已忽略风险提示的密码库 id 集合。 */
    val ignoredVaultIds: Flow<Set<String>> =
        dataStore.safePreferencesFlow().map { it[IGNORED_VAULT_IDS] ?: emptySet() }

    /** 写入某个库的忽略状态；`ignored = false` 即恢复检查提示。 */
    suspend fun setIgnored(vaultId: String, ignored: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[IGNORED_VAULT_IDS] ?: emptySet()
            prefs[IGNORED_VAULT_IDS] =
                if (ignored) current + vaultId else current - vaultId
        }
    }
}
