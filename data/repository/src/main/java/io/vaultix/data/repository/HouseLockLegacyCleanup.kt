package io.vaultix.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.vaultix.datastore.SecureCredentialStore
import java.io.File
import java.security.KeyStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 一次性升级清理（统一门锁定稿 §7）：清掉退役机制留在盘上的免认证信封与派生缓存。
 *
 * 只删：旧 `house_lock_auto` 免认证房钥匙信封、`house_user_locked::` 前缀标记、
 * `files/kdf_derived/` 派生密钥缓存目录，以及两把废弃的免认证 Keystore 别名
 * （`vaultix_auto_unlock_kek` 与 `vaultix_kdf_derived_kek`）。
 * **绝不删** 指纹门锁 KEK（`vaultix_local_unlock_kek`）、PIN/密码门锁信封、有效房间信封或任何库行。
 */
@Singleton
class HouseLockLegacyCleanup @Inject constructor(
    @ApplicationContext private val context: Context,
    private val credentials: SecureCredentialStore,
) {
    suspend fun runIfNeeded() = withContext(Dispatchers.IO) {
        if (credentials.getString(DONE_KEY) == "1") return@withContext
        runCatching {
            credentials.remove(LEGACY_AUTO_ENVELOPE)
            credentials.keysWithPrefix(LEGACY_USER_LOCKED_PREFIX).forEach { credentials.remove(it) }
            runCatching { File(context.filesDir, KDF_CACHE_DIR_NAME).deleteRecursively() }
            runCatching { deleteLegacyKeystoreKeys() }
            credentials.putString(DONE_KEY, "1")
        }
    }

    private fun deleteLegacyKeystoreKeys() {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        // 只删两把退役的免认证专用别名；指纹门锁 KEK 是 vaultix_local_unlock_kek，绝不在此列。
        RETIRED_KEYSTORE_ALIASES.forEach { alias ->
            if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
        }
    }

    private companion object {
        const val DONE_KEY = "house_lock_v2_cleanup_done"
        const val LEGACY_AUTO_ENVELOPE = "house_lock_auto"
        const val LEGACY_USER_LOCKED_PREFIX = "house_user_locked::"
        const val KDF_CACHE_DIR_NAME = "kdf_derived"
        const val KDF_DERIVED_KEY_ALIAS = "vaultix_kdf_derived_kek"
        const val LEGACY_AUTO_UNLOCK_ALIAS = "vaultix_auto_unlock_kek"
        val RETIRED_KEYSTORE_ALIASES = listOf(KDF_DERIVED_KEY_ALIAS, LEGACY_AUTO_UNLOCK_ALIAS)
    }
}
