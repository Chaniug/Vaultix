package io.vaultix.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 「顶部模糊」独立偏好（2026-12-24）。
 *
 * 用真 DataStore（与 `OnboardingPreferencesTest` 同套夹具纪律：不用预创建空文件、
 * 不手写假 MemoryStore），重点钉三件事：默认 true、写后能读回、**键名不漂移**。
 */
class GlassPreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val storeScope = CoroutineScope(Dispatchers.IO + Job())

    private val store: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(scope = storeScope) {
            File(tempFolder.root, "glass_prefs_test.preferences_pb")
        }
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun `默认开启顶部模糊`() = runBlocking {
        val prefs = GlassPreferences(store)
        assertTrue(prefs.topBarBlur.first())
    }

    @Test
    fun `关闭后再开启都能读回`() = runBlocking {
        val prefs = GlassPreferences(store)
        prefs.setTopBarBlur(false)
        assertFalse(GlassPreferences(store).topBarBlur.first())
        prefs.setTopBarBlur(true)
        assertTrue(GlassPreferences(store).topBarBlur.first())
    }

    @Test
    fun `写入的持久化键名与默认值一致`() = runBlocking {
        GlassPreferences(store).setTopBarBlur(false)
        val rawKey = booleanPreferencesKey("top_bar_blur")
        assertFalse(store.data.first()[rawKey] ?: true)

        // 反过来：外部直接写自写键名，读取侧也必须认（证明读写同一键）。
        store.edit { it[booleanPreferencesKey("top_bar_blur")] = true }
        assertTrue(GlassPreferences(store).topBarBlur.first())
    }
}
