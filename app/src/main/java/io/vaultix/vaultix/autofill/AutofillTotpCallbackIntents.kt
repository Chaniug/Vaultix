/*
 * Vaultix — app:autofill
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.vaultix.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.autofill.AutofillId
import androidx.core.content.IntentCompat
import io.vaultix.vaultix.autofill.engine.RequestCodes
import io.vaultix.vaultix.autofill.model.FillCategory

/** 「点选单条复制该条 TOTP」回调意图的纯打包工具（Intent 只带票据与回填值，绝不带长期 TOTP 密钥）。 */
object AutofillTotpCallbackIntents {

    fun pending(
        context: Context,
        entries: List<Pair<AutofillId, String>>,
        title: String,
        subtitle: String,
        datasetId: String?,
        category: FillCategory,
        iconUrl: String?,
        totpTicket: String,
    ): PendingIntent {
        val requestCode = RequestCodes.next()
        val intent = Intent(context, AutofillTotpCallbackActivity::class.java)
            .setData(Uri.parse("vaultix://autofill-totp-callback/$requestCode"))
            .putParcelableArrayListExtra(EXTRA_IDS, ArrayList(entries.map { it.first }))
            .putStringArrayListExtra(EXTRA_VALUES, ArrayList(entries.map { it.second }))
            .putExtra(EXTRA_TITLE, title)
            .putExtra(EXTRA_SUBTITLE, subtitle)
            .putExtra(EXTRA_DATASET_ID, datasetId)
            .putExtra(EXTRA_CATEGORY, category.name)
            .putExtra(EXTRA_ICON_URL, iconUrl)
            .putExtra(EXTRA_TOTP_TICKET, totpTicket)
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun entriesOf(intent: Intent): List<Pair<AutofillId, String>> {
        val ids = IntentCompat.getParcelableArrayListExtra(intent, EXTRA_IDS, AutofillId::class.java).orEmpty()
        val values = intent.getStringArrayListExtra(EXTRA_VALUES).orEmpty()
        val size = minOf(ids.size, values.size)
        return (0 until size).map { index -> ids[index] to values[index] }
    }

    fun titleOf(intent: Intent): String = intent.getStringExtra(EXTRA_TITLE).orEmpty()
    fun subtitleOf(intent: Intent): String = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty()
    fun datasetIdOf(intent: Intent): String? = intent.getStringExtra(EXTRA_DATASET_ID)
    fun iconUrlOf(intent: Intent): String? = intent.getStringExtra(EXTRA_ICON_URL)
    fun totpTicketOf(intent: Intent): String? = intent.getStringExtra(EXTRA_TOTP_TICKET)

    fun categoryOf(intent: Intent): FillCategory? {
        val raw = intent.getStringExtra(EXTRA_CATEGORY) ?: return null
        return FillCategory.entries.firstOrNull { it.name == raw }
    }

    private const val EXTRA_IDS = "vaultix.totp_cb.ids"
    private const val EXTRA_VALUES = "vaultix.totp_cb.values"
    private const val EXTRA_TITLE = "vaultix.totp_cb.title"
    private const val EXTRA_SUBTITLE = "vaultix.totp_cb.subtitle"
    private const val EXTRA_DATASET_ID = "vaultix.totp_cb.dataset_id"
    private const val EXTRA_CATEGORY = "vaultix.totp_cb.category"
    private const val EXTRA_ICON_URL = "vaultix.totp_cb.icon_url"
    private const val EXTRA_TOTP_TICKET = "vaultix.totp_cb.ticket"
}
