/*
 * Vaultix — core:datastore (test)
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 详情页「备注默认遮罩」偏好位（A5，2026-12-23，`mask_notes`）。
 *
 * 借鉴 Keepass2Android #3383 的取向，钉住三件事：
 *
 * 1. **默认必须是 `true`（遮罩）**：这是隐私开关 —— 升级后的老用户没碰过设置时，
 *    备注也应先遮住，绝不能因为"默认值写反"而把恢复码 / 安全问题铺在详情页上；
 * 2. **写口真的落盘且键名稳定**：`setMaskNotes(false)` 后用**硬编码字面量键**读回 `false`，
 *    防止"键名漂移后写进一个没人读的键"（表现为开关自己弹回去）；
 * 3. **回写 `true` 能恢复遮罩**：关掉再打开要能回默认，不留粘滞的 `false`。
 *
 * 用真 DataStore（官方工厂 + 临时目录）而非内存桩，理由同 [VaultixPreferencesDevRelaxTest]。
 */
class VaultixPreferencesMaskNotesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val storeScope = CoroutineScope(Dispatchers.IO + Job())

    private val dataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(scope = storeScope) {
            // ⚠️ 不要用 `tempFolder.newFile(...)`：预创建空文件会致 DataStore 原子 rename 失败
            //    （详见 VaultixPreferencesDevRelaxTest 同位置注释）。
            File(tempFolder.root, "vaultix-mask-notes.preferences_pb")
        }
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    private fun prefs() = VaultixPreferences(dataStore)

    @Test
    fun `默认遮罩_升级用户未碰过设置时备注也先遮住`() = runBlocking {
        assertThat(prefs().maskNotes.first()).isTrue()
    }

    @Test
    fun `setMaskNotes写入后按稳定键名mask_notes读回`() = runBlocking {
        prefs().setMaskNotes(false)

        // 用硬编码字面量键读原始存储：钉住键名本身，而非只看同一类的读路径。
        val raw = dataStore.data.first()[booleanPreferencesKey("mask_notes")]
        assertThat(raw).isFalse()
        assertThat(prefs().maskNotes.first()).isFalse()
    }

    @Test
    fun `关掉再打开能回默认遮罩_不留粘滞false`() = runBlocking {
        val prefs = prefs()
        prefs.setMaskNotes(false)
        assertThat(prefs.maskNotes.first()).isFalse()

        prefs.setMaskNotes(true)
        assertThat(prefs.maskNotes.first()).isTrue()
    }

    @Test
    fun `直接写入mask_notes键能被maskNotes读到`() = runBlocking {
        dataStore.edit { it[booleanPreferencesKey("mask_notes")] = false }

        assertThat(prefs().maskNotes.first()).isFalse()
    }
}
