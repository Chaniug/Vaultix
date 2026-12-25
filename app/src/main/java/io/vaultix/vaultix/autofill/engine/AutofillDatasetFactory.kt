/*
 * Vaultix — app:autofill · engine
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 「解锁后回填」的整体时序对齐 Bitwarden Android 官方客户端
 * `data/autofill/util/AutofillIntentUtils.kt:109-119`
 * （`createAutofillSelectionResultIntent`：把 Dataset 经
 * `AutofillManager.EXTRA_AUTHENTICATION_RESULT` 回传）与其
 * `AutofillCipherProviderImpl` 的 `takeUnless { isVaultLocked() }` 取舍：
 *   - 库锁定时**不**给候选，只给一条认证入口；
 *   - 用户完成解锁 → 用**同一次**填充请求的目标字段构造 Dataset 回传，
 *     而不是让用户回到浏览器再点一次。
 * 本文件为独立编写。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.autofill.engine

import android.app.PendingIntent
import android.content.Context
import android.service.autofill.Dataset
import android.view.autofill.AutofillId
import android.widget.inline.InlinePresentationSpec
import io.vaultix.common.OtpUriParser
import io.vaultix.common.TotpGenerator
import io.vaultix.vaultix.R
import io.vaultix.vaultix.autofill.AutofillIntents
import io.vaultix.vaultix.autofill.model.FillCategory
import io.vaultix.vaultix.autofill.model.FillSuggestion
import io.vaultix.vaultix.autofill.model.ParsedStructure
import io.vaultix.vaultix.util.VaultixClipboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 「建议 → Dataset」的**唯一**实现（Service 与解锁后回灌的 [AutofillActivity] 共用）。
 *
 * 为什么必须共用：Dataset 上挂的认证意图（二次验证 / 填充后复制验证码）是**语义**，
 * 不是外观。若解锁回灌另写一份，就会出现「解锁后填进去的密码不触发验证码复制」
 * 这种只在特定路径复现的偏差 —— 而两条路径的产物本该逐字段一致
 * （与 [AutofillDatasets] 的注释同一理由）。
 */
object AutofillDatasetFactory {

    /**
     * 后台预生成条目图标位图（#308）。
     *
     * framework 要求 `AutofillValue.forText()` / `Dataset.Builder` 在主线程构造，
     * 但图标走 Coil **磁盘缓存**读取（[createAutofillItemIcon]），属 I/O、必须留在后台。
     * 故把它从 [datasetFor] 的组装流程里拆出来：调用方在 Default 线程算好 [IconSource.Ready]，
     * 再切到 Main 线程调 [datasetFor] 并传入，组装阶段就不再碰磁盘。
     */
    fun prepareIcon(context: Context, suggestion: FillSuggestion): IconSource = IconSource.Ready(
        createAutofillItemIcon(
            context = context,
            iconUrl = suggestion.iconUrl,
            title = suggestion.title,
            category = suggestion.category,
        ),
    )

    /**
     * 单条建议 → Dataset。
     *
     * 只有「主密码二次验证」（[FillSuggestion.requiresReprompt]）才挂认证意图。
     * ⚠️ **验证码复制不再走认证回灌**（2026-12-25 真机取证）：此前带 TOTP 的条目走
     * `MODE_COPY_TOTP`，依赖 `AutofillActivity` 的 `setResult` 回灌 Dataset；Firefox/GeckoView
     * 会出现同一时刻多个 AutofillSession 快速切换，认证结果回来时
     * `onAuthenticationResult(): sessionId=2147483647 not active`，系统丢弃回灌数据，
     * 表现为「验证码复制了但没填进去，返回再点才有」。改为随 FillResponse 直接复制
     * （见 [copyTotpIfEnabled]，对齐 Bitwarden），所有普通条目一律框架直填。
     */
    fun datasetFor(
        context: Context,
        parsed: ParsedStructure,
        suggestion: FillSuggestion,
        /**
         * 图标来源（#308）：**必传**，由调用方在后台经 [prepareIcon] 算好后传入；
         * 主线程组装路径传 [IconSource.Ready]，确保 Main 零磁盘 I/O。
         * 仍想现算的调用方传 [IconSource.FromUrl]（自行保证不在 Main 调用）。
         */
        icon: IconSource,
        /** 键盘内联建议规格（API 30+，由 Service 从本次 FillRequest 取；null 时只出菜单）。 */
        inlineSpec: InlinePresentationSpec? = null,
    ): Dataset? {
        val entries = AutofillDatasets.entriesFor(parsed, suggestion)
        if (entries.isEmpty()) return null
        val authIntent = if (suggestion.requiresReprompt) {
            repromptIntent(context, suggestion, entries)
        } else {
            null
        }
        return AutofillDatasets.build(
            context = context,
            entries = entries,
            title = suggestion.title,
            subtitle = suggestion.subtitle,
            datasetId = suggestion.id,
            authIntent = authIntent,
            category = suggestion.category,
            // 图标优先用**站点图标**，取不到才画字母头像（见 [AutofillItemIcon]）：
            // 面板里一屏可能全是同一类条目，靠类别矢量图标分不出谁是谁。
            icon = icon,
            inlineSpec = inlineSpec,
        )
    }

    private fun repromptIntent(
        context: Context,
        suggestion: FillSuggestion,
        entries: List<Pair<AutofillId, String>>,
    ): PendingIntent = AutofillIntents.pending(
        context = context,
        intent = AutofillIntents.create(
            context = context,
            mode = AutofillIntents.MODE_REPROMPT,
            title = suggestion.title,
            subtitle = suggestion.subtitle,
            datasetId = suggestion.id,
            entries = entries,
            category = suggestion.category,
        ),
        // ⚠️ 绝不能用 `suggestion.id.hashCode()`（#187）：PendingIntent 用
        // FLAG_UPDATE_CURRENT 时「requestCode 相同 + filterEquals」就复用并改写 extras，
        // 撞号会让用户点第 2 行却填进第 1 条的密码。详见 [RequestCodes]。
        requestCode = RequestCodes.next(),
    )

    /**
     * 卡片 / 身份建议 → Dataset。
     *
     * 这两类**不做**二次验证（与 Service 侧同款取舍）：它们的字段语义与登录不同，
     * 认证意图挂上去只会多一次弹窗而没有对应副作用。
     */
    fun plainDatasetFor(
        context: Context,
        parsed: ParsedStructure,
        suggestion: FillSuggestion,
    ): Dataset? = datasetFor(
        context = context,
        parsed = parsed,
        suggestion = suggestion,
        // 维持旧行为：历史调用点均不在 Main，按 URL 现算（等价于原来的 icon=null 回退）。
        icon = IconSource.FromUrl(suggestion.iconUrl),
    )

    /** TOTP 密钥 → 当前验证码；解析或计算失败返回 null（不阻塞账号密码填充）。 */
    fun totpCode(raw: String): String? = runCatching {
        val config = OtpUriParser.parse(raw) ?: return null
        TotpGenerator.generate(config)
    }.getOrNull()

    /**
     * 随填充响应直接复制首条带 TOTP 的验证码（对齐 Bitwarden `AutofillCompletionManagerImpl`）。
     *
     * 只在响应确实产出了 dataset 之后调用，受 `autoCopyTotp` 门控；走 [VaultixClipboard]
     * 的安全剪贴板（IS_SENSITIVE + 按偏好自动清除），**安静复制、不弹 Toast**，
     * 且不再依赖 `AutofillActivity` 的认证回灌 ——  Firefox/GeckoView 的 session 提前失效时
     * 也不会再出现「验证码复制了但没填进去」。
     */
    suspend fun copyTotpIfEnabled(
        suggestions: List<FillSuggestion>,
        enabled: Boolean,
        autoClearMs: suspend () -> Long,
        clipboard: VaultixClipboard,
    ) {
        if (!enabled) return
        val secret = suggestions.firstNotNullOfOrNull { it.totpSecret?.takeIf(String::isNotBlank) } ?: return
        val code = withContext(Dispatchers.IO) { totpCode(secret) } ?: return
        clipboard.copy(text = code, autoClearMs = autoClearMs())
    }

    /** 类别 → 面板图标（转发 [AutofillDatasets.iconFor]；调用方少一个 import）。 */
    fun iconFor(category: FillCategory): Int = AutofillDatasets.iconFor(category)

    /** 兜底图标：类别缺失时统一按登录（与 [AutofillIntents.create] 的默认一致）。 */
    val defaultIconRes: Int = R.drawable.ic_autofill_login
}
