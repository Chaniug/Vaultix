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
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 玻璃材质扩展偏好：顶栏与状态栏相接处的「顶部模糊」（2026-12-24，用户选定方案）。
 *
 * ## 为什么独立成类（不放进 [VaultixPreferences]）
 *
 * [VaultixPreferences] 的 KDoc 明文写着「函数数贴着 detekt `TooManyFunctions`（≤40），
 * 下一个再加时同样要提取，别堆回来」——它与 [VaultTimeoutPreferences] 同一处理：
 * 注入同一个 `DataStore<Preferences>` 实例（同一文件、同一份存储），只是把「这一件事」
 * 单独成类，调用方按需注入。
 *
 * ## 默认值与降级
 *
 * 默认 **true**（新键，不存在旧版本残留 `false` 把默认开挡住的问题 —— 与
 * `liquid_glass_dock_v2` 换键重来的教训同源）。**低版本安全网在 UI 层**：
 * 真正生效还要乘 `isLiquidGlassBlurSupported()`（API 31+），Android 12 以下自动
 * 回退原有实色顶栏，不静默出半透明糊字。
 */
@Singleton
class GlassPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    private companion object {
        /** 持久化键名：键名是对用户数据的接口，改名 = 老用户开关被重置，测试里硬编码钉住。 */
        val TOP_BAR_BLUR = booleanPreferencesKey("top_bar_blur")
        val HONOR_GLASS_DOCK = booleanPreferencesKey("honor_glass_dock_v2")
        val LIQUID_GLASS_DOCK = booleanPreferencesKey("liquid_glass_dock_v2")
    }

    /** 顶部模糊：默认开启；与底栏液态玻璃属性互相独立。 */
    val topBarBlur: Flow<Boolean> =
        dataStore.safePreferencesFlow().map { it[TOP_BAR_BLUR] ?: true }

    /** 写「顶部模糊」开关。 */
    suspend fun setTopBarBlur(enabled: Boolean) {
        dataStore.edit { it[TOP_BAR_BLUR] = enabled }
    }

    /**
     * 底栏液态玻璃属性（2026-12-30 用户拍板「磨砂为默认底衬，液态属性往上叠加替换」模型）：
     * - 两个液态玻璃属性都关闭时，底栏回落为磨砂玻璃；
     * - 任一液态玻璃开启即替代磨砂；两种液态玻璃互斥（开后一种自动关掉前一种）。
     * 读取侧同样做互斥收敛（历史残留双 true 时优先荣耀），保证 UI 永不同时渲染两层琉璃。
     */
    val liquidGlassOverlay: Flow<Boolean> =
        dataStore.safePreferencesFlow().map { prefs ->
            (prefs[LIQUID_GLASS_DOCK] ?: true) && prefs[HONOR_GLASS_DOCK] != true
        }

    val honorGlassOverlay: Flow<Boolean> =
        dataStore.safePreferencesFlow().map { prefs -> prefs[HONOR_GLASS_DOCK] ?: false }

    /** 写「App 液态玻璃」属性：开启时自动关闭荣耀液态玻璃属性。 */
    suspend fun setLiquidGlassOverlay(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[LIQUID_GLASS_DOCK] = enabled
            if (enabled) prefs[HONOR_GLASS_DOCK] = false
        }
    }

    /** 写「荣耀液态玻璃」属性：开启时自动关闭 App 液态玻璃属性。 */
    suspend fun setHonorGlassOverlay(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[HONOR_GLASS_DOCK] = enabled
            if (enabled) prefs[LIQUID_GLASS_DOCK] = false
        }
    }
}
