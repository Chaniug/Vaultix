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
 * 厂商无缝过渡动画偏好（`shared_view_transition_enabled`）契约测试（2026-12-30 路线 S1）：
 * 1. 默认必须为 `false`（关闭），不得把实验动画默认强推给用户；
 * 2. 同一键写入 `true` 后能从读取流正确读回（键名不串、无反义翻转）。
 */
class VaultixPreferencesSharedViewTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val storeScope = CoroutineScope(Dispatchers.IO + Job())

    private val dataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "vaultix_shared_view.preferences_pb")
        }
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun defaultIsOff(): Unit = runBlocking {
        assertThat(VaultixPreferences(dataStore).sharedViewTransitionEnabled.first()).isFalse()
    }

    @Test
    fun writeTrueReadsBackTrue(): Unit = runBlocking {
        dataStore.edit { it[booleanPreferencesKey("shared_view_transition_enabled")] = true }
        assertThat(VaultixPreferences(dataStore).sharedViewTransitionEnabled.first()).isTrue()
    }
}
