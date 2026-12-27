/*
 * Vaultix — app:autofill
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.vaultix.autofill

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.autofill.AutofillManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.vaultix.R
import io.vaultix.vaultix.autofill.engine.AutofillDatasetFactory
import io.vaultix.vaultix.autofill.engine.AutofillDatasets
import io.vaultix.vaultix.autofill.engine.IconSource
import io.vaultix.vaultix.autofill.engine.createAutofillItemIcon
import io.vaultix.vaultix.autofill.model.FillCategory
import io.vaultix.vaultix.util.VaultixClipboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * 单条 TOTP 条目的「点选即回调」Activity（参照 Bitwarden 官方 `AutofillCallbackActivity` 契约）。
 *
 * - 声明 `singleTop` + `noHistory` + 透明主题，IntentSender 独立唯一（无 `NEW_TASK`）；
 * - 点选这一条的当下才实时算**这一条**的 TOTP 写安全剪贴板（绝不会串到别的候选，TOTP 码最新鲜）；
 * - 组装完成后立即 `setResult(RESULT_OK, Intent().putExtra(EXTRA_AUTHENTICATION_RESULT, 这一条的 Dataset))`
 *   并 `finish()`，不回填整个 `FillResponse`、不经 `AutofillActivity` 认证流。
 */
@AndroidEntryPoint
class AutofillTotpCallbackActivity : ComponentActivity() {

    @Inject
    lateinit var totpTickets: TotpTicketStore

    @Inject
    lateinit var prefs: VaultixPreferences

    @Inject
    lateinit var clipboard: VaultixClipboard

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            // 极短生命周期内若发生配置变更重建，取消本次并交回原请求，避免重复消费票据 / 重复 setResult。
            cancelAndFinish()
            return
        }
        lifecycleScope.launch {
            val entries = AutofillTotpCallbackIntents.entriesOf(intent)
            if (entries.isEmpty()) {
                cancelAndFinish()
                return@launch
            }
            val icon = withContext(Dispatchers.IO) {
                createAutofillItemIcon(
                    context = this@AutofillTotpCallbackActivity,
                    iconUrl = AutofillTotpCallbackIntents.iconUrlOf(intent),
                    title = AutofillTotpCallbackIntents.titleOf(intent),
                    category = AutofillTotpCallbackIntents.categoryOf(intent) ?: FillCategory.LOGIN,
                )
            }
            val dataset = AutofillDatasets.build(
                context = this@AutofillTotpCallbackActivity,
                entries = entries,
                title = AutofillTotpCallbackIntents.titleOf(intent),
                subtitle = AutofillTotpCallbackIntents.subtitleOf(intent),
                datasetId = AutofillTotpCallbackIntents.datasetIdOf(intent),
                authIntent = null,
                category = AutofillTotpCallbackIntents.categoryOf(intent) ?: FillCategory.LOGIN,
                icon = IconSource.Ready(icon),
            )
            if (dataset == null) {
                cancelAndFinish()
                return@launch
            }
            copySelectedTotp()
            withContext(Dispatchers.Main) {
                setResult(
                    Activity.RESULT_OK,
                    Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset),
                )
                finish()
            }
        }
    }

    private suspend fun copySelectedTotp() {
        val ticket = AutofillTotpCallbackIntents.totpTicketOf(intent) ?: return
        val enabled = runCatching { prefs.autoCopyTotp.first() }.getOrDefault(false)
        if (!enabled) return
        val secret = totpTickets.consume(ticket) ?: return
        val code = withContext(Dispatchers.Default) { AutofillDatasetFactory.totpCode(secret) } ?: return
        val clearMs = runCatching { prefs.clipboardClearMs.first() }.getOrDefault(60_000L)
        withContext(Dispatchers.Main) {
            clipboard.copy(text = code, sensitive = true, autoClearMs = clearMs)
            Toast.makeText(this@AutofillTotpCallbackActivity, getString(R.string.copy_totp), Toast.LENGTH_SHORT).show()
        }
    }

    private fun cancelAndFinish() {
        setResult(Activity.RESULT_CANCELED)
        finish()
    }
}
