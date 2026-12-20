/*
 * Vaultix — app:autofill
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * 自动填充认证回灌（authentication）的 Intent 契约：Service 构造 PendingIntent，
 * AutofillActivity 消费并在认证后回灌 Dataset。集中于此避免两侧 key 漂移。
 */
package io.vaultix.vaultix.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.autofill.AutofillId
import androidx.core.content.IntentCompat
import io.vaultix.vaultix.autofill.model.FillCategory

/** Service ↔ AutofillActivity 的 Intent 约定。 */
object AutofillIntents {

    /** 模式：引导解锁（库全部锁定）。 */
    const val MODE_UNLOCK = 0

    /** 模式：主密码二次验证后回填（cipher.reprompt = Password）。 */
    const val MODE_REPROMPT = 1

    /** 模式：无匹配项，跳到 Vaultix 搜索。 */
    const val MODE_SEARCH = 2

    /**
     * 模式：回填 Dataset 后**自动复制验证码**（对齐 Bitwarden「填充后自动复制 TOTP」）。
     *
     * 框架直填（setValue）时服务层无从感知用户是否点选，只有走 dataset 认证回调
     * 这条 API 26 就有的路径，才能保证「复制」发生在真正填充之后
     * （Bastion 同款取舍：不用 API 33 的 FillEventHistory）。
     */
    const val MODE_COPY_TOTP = 3

    private const val EXTRA_MODE = "vaultix.autofill.mode"
    /**
     * TOTP 密钥的**一次性票据**（不是密钥本身，#195，2026-10-26）。
     *
     * PendingIntent 会被系统保存（甚至被 `dumpsys` 带出来），而 TOTP 密钥是
     * **长期共享秘密** —— 不像验证码 30 秒就换，泄露它等于永久拿到二次验证能力。
     * 所以 extras 里只放这张票据，密钥由 [TotpTicketStore] 留在内存里。
     */
    private const val EXTRA_TOTP_TICKET = "vaultix.autofill.totp_ticket"
    private const val EXTRA_TITLE = "vaultix.autofill.title"
    private const val EXTRA_SUBTITLE = "vaultix.autofill.subtitle"
    private const val EXTRA_DATASET_ID = "vaultix.autofill.dataset_id"
    private const val EXTRA_IDS = "vaultix.autofill.ids"
    private const val EXTRA_VALUES = "vaultix.autofill.values"

    /**
     * 建议类别（[FillCategory] 的 `name`，可空）。
     *
     * 用途仅一个：认证回灌时（[MODE_REPROMPT] / [MODE_COPY_TOTP]）重建 Dataset 要还原
     * **条目图标**（登录 / 银行卡 / 身份各不相同）。不回传类别就只能一律给登录图标，
     * 卡片条目的二次验证行会顶着地球图标，观感不一致。
     */
    private const val EXTRA_CATEGORY = "vaultix.autofill.category"

    /**
     * MainActivity 由此开启时：解锁完成即自动 finish 返回原 App（AutofillActivity 的
     * MODE_UNLOCK 解锁桥在用）。用户回到浏览器再点一次即秒填，不再被晾在 Vaultix 主界面。
     */
    const val EXTRA_MAIN_UNLOCK_EXIT = "vaultix.autofill.main_unlock_exit"

    /**
     * 标记「本次启动属于**凭据提供商（CP）**流程」。
     *
     * ⚠️ 这个标记**长期只写不读**（直到 2026-09-13）：CP 服务与
     * `CredentialProviderActivity` 都往里塞，却没人读 ⇒ 解锁 Activity 无从区分
     * 「autofill 的解锁」（有暂存可回灌）与「CP 的解锁」（无暂存、只需 finish）。
     * 后者会掉进**无限解锁环**（详见 [AutofillActivity.credentialFlow]）。
     * 定义收在此处（而非 passkey 包）是为了让只读方 [AutofillActivity] 不必依赖
     * `@RequiresApi(34)` 的 CP 类。
     */
    const val EXTRA_CREDENTIAL_FLOW = "io.vaultix.credential.flow"

    /** 本次启动是否来自凭据提供商（CP）流程。 */
    fun isCredentialFlow(intent: Intent): Boolean =
        intent.getBooleanExtra(EXTRA_CREDENTIAL_FLOW, false)

    /**
     * 构造认证回灌用的显式 Intent。
     *
     * ⚠️ 统一**不再**附加 `NEW_TASK|CLEAR_TOP`：dataset 级认证（[MODE_REPROMPT] /
     * [MODE_COPY_TOTP]）由系统以「能收回认证结果」的方式启动——intent 自带 NEW_TASK
     * 会把认证 Activity 推进独立 task 且 singleTask 复用实例时走 onNewIntent，
     * 导致 `EXTRA_AUTHENTICATION_RESULT` 丢失，表现为「验证码复制成功但密码没填进」
     * （dc7ac19 前的闪回正掩盖了这一点）。引导型用途（MODE_UNLOCK / MODE_SEARCH /
     * Credential Provider 解锁触发）由调用方按需补 `NEW_TASK`，见各调用点。
     */
    fun create(
        context: Context,
        mode: Int,
        title: String,
        subtitle: String,
        datasetId: String? = null,
        entries: List<Pair<AutofillId, String>> = emptyList(),
        totpTicket: String? = null,
        category: FillCategory? = null,
    ): Intent = Intent(context, AutofillActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .putExtra(EXTRA_MODE, mode)
        .putExtra(EXTRA_TOTP_TICKET, totpTicket)
        .putExtra(EXTRA_TITLE, title)
        .putExtra(EXTRA_SUBTITLE, subtitle)
        .putExtra(EXTRA_DATASET_ID, datasetId)
        .putExtra(EXTRA_CATEGORY, category?.name)
        .putParcelableArrayListExtra(EXTRA_IDS, ArrayList(entries.map { it.first }))
        .putStringArrayListExtra(EXTRA_VALUES, ArrayList(entries.map { it.second }))

    /** 包装为 PendingIntent（系统用它拉起认证界面，必须 IMMUTABLE）。 */
    fun pending(context: Context, intent: Intent, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun modeOf(intent: Intent): Int = intent.getIntExtra(EXTRA_MODE, MODE_UNLOCK)
    fun titleOf(intent: Intent): String = intent.getStringExtra(EXTRA_TITLE).orEmpty()
    fun subtitleOf(intent: Intent): String = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty()
    fun datasetIdOf(intent: Intent): String? = intent.getStringExtra(EXTRA_DATASET_ID)

    /** 建议类别（未知 / 未携带 → null，由调用方决定默认图标）。 */
    fun categoryOf(intent: Intent): FillCategory? {
        val raw = intent.getStringExtra(EXTRA_CATEGORY) ?: return null
        return FillCategory.entries.firstOrNull { it.name == raw }
    }

    /** 待自动复制的 TOTP **票据**（仅 [MODE_COPY_TOTP] 携带；密钥用 [TotpTicketStore] 换）。 */
    fun totpTicketOf(intent: Intent): String? = intent.getStringExtra(EXTRA_TOTP_TICKET)

    /** 待回填的「目标字段 → 值」（与 [AutofillIntents.create] 入参顺序一致）。 */
    fun entriesOf(intent: Intent): List<Pair<AutofillId, String>> {
        val ids = IntentCompat
            .getParcelableArrayListExtra(intent, EXTRA_IDS, AutofillId::class.java)
            .orEmpty()
        val values = intent.getStringArrayListExtra(EXTRA_VALUES).orEmpty()
        val size = minOf(ids.size, values.size)
        return (0 until size).map { index -> ids[index] to values[index] }
    }
}
