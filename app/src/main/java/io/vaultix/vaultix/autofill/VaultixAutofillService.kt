/*
 * Vaultix — app:autofill
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * 部分匹配/解析逻辑移植自 Bastion（GPL-3.0，Copyright 2025 JoyinJoester），
 * 移植处均保留溯源声明（见 match/ 与 parser/ 包内对应文件）。
 */
package io.vaultix.vaultix.autofill

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.widget.inline.InlinePresentationSpec
import dagger.hilt.android.AndroidEntryPoint
import io.vaultix.common.logging.VaultixLog
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.vaultix.R
import io.vaultix.vaultix.VaultixApplication
import io.vaultix.vaultix.autofill.engine.AutofillCandidateSource
import io.vaultix.vaultix.autofill.engine.AutofillCredentialMapper
import io.vaultix.vaultix.autofill.engine.AutofillDatasetFactory
import io.vaultix.vaultix.autofill.engine.AutofillDatasets
import io.vaultix.vaultix.autofill.engine.FillPlanner
import io.vaultix.vaultix.autofill.engine.VaultCandidates
import io.vaultix.vaultix.autofill.fillassist.FillAssistRepository
import io.vaultix.vaultix.autofill.fillassist.FillAssistRules
import io.vaultix.vaultix.autofill.match.AutofillFillTargetPolicy
import io.vaultix.vaultix.autofill.match.AutofillRequestContextPolicy
import io.vaultix.vaultix.autofill.model.FieldHint
import io.vaultix.vaultix.autofill.model.ParsedStructure
import io.vaultix.vaultix.autofill.parser.AssistStructureParser
import io.vaultix.vaultix.autofill.save.AutofillSaveInfo
import io.vaultix.vaultix.autofill.save.AutofillSaveMatcher
import io.vaultix.vaultix.autofill.save.AutofillSaveIntents
import io.vaultix.vaultix.autofill.save.PendingSaveStore
import io.vaultix.vaultix.session.ActiveVaultStore
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 系统自动填充服务（M2-a）。
 *
 * 链路：`AssistStructure` → [AssistStructureParser] → [BitwardenLikeAutofillMatcher]
 * → [FillPlanner] → [FillResponse]（下拉 Dataset）。与 `MainActivity` 同进程同 UID，
 * 直接经 Hilt 读取已解锁库的解密明文；库全部锁定时改为认证回灌（[AutofillActivity] 引导解锁）。
 */
@AndroidEntryPoint
class VaultixAutofillService : AutofillService() {

    @Inject
    lateinit var vaultRepository: VaultRepository

    @Inject
    lateinit var prefs: VaultixPreferences

    /** 候选来源（活跃库解析 / 条目映射 / 域匹配宽严）——与解锁后回灌共用同一实现。 */
    @Inject
    lateinit var candidates: AutofillCandidateSource

    /** 「解锁即回填」的暂存（库锁定时把本次请求的字段 id 存下来）。 */
    @Inject
    lateinit var pendingFillStore: PendingFillStore

    /** 填充辅助规则（站点级选择器）；拉不到时行为等同没有它。 */
    @Inject
    lateinit var fillAssistRepository: FillAssistRepository

    /**
     * 「待确认保存」的明文暂存（#187）。
     *
     * ⚠️ 必须由 Service 持有并**在拉起界面前** stage：明文只在这一层与 ViewModel 之间流转，
     * 中间那句 `startActivity` 只带一次性票据（见 `AutofillSaveIntents`）。
     */
    @Inject
    lateinit var pendingSaveStore: PendingSaveStore

    @Inject
    lateinit var neverAutoUnlock: io.vaultix.data.repository.NeverAutoUnlockCoordinator

    @Inject
    lateinit var totpTickets: TotpTicketStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val responseMerger = AutofillRequestMerger<FillResponse?>(resultTtlMs = REQUEST_RESULT_TTL_MS)

    override fun onCreate() {
        val tCreateStart = SystemClock.elapsedRealtime()
        super.onCreate()
        val tAfterSuper = SystemClock.elapsedRealtime()
        // 预热一律放 Default 后台协程：主线程绝不 runBlocking，否则进程被系统强停后冷拉起时，
        // Service 的 runBlocking 会直接堵住系统在主线程派发的 onFillRequest（实测可达 200ms+）。
        AutofillConfigCache.observe(scope, prefs)
        scope.launch { AutofillConfigCache.preload(prefs) }
        scope.launch { runCatching { fillAssistRepository.warmUp() }.let { } }
        // 规则刷新后台异步触发（对齐 Bitwarden FillAssistManagerImpl），填充热路径只读本地快照。
        fillAssistRepository.refreshIfStaleAsync(scope)
        scope.launch {
            runCatching { neverAutoUnlock.restoreIfNeeded() }.let { }
            // Keyguard / Bitwarden 同款：Service 起来就把已解锁库的候选共享流提前热好，点击输入框时走内存热值。
            runCatching {
                val unlocked = vaultRepository.observeUnlockedVaultIds().first()
                if (unlocked.isNotEmpty()) candidates.collectCandidates(unlocked)
            }.let { }
        }
        val tCreateEnd = SystemClock.elapsedRealtime()
        val appEnd = VaultixApplication.appOnCreateEndMs
        VaultixLog.d(VaultixApplication.STARTUP_LOG_TAG) {
            val afterApp = if (appEnd > 0) tCreateStart - appEnd else -1L
            "fillServiceOnCreate afterAppEndMs=$afterApp " +
                "serviceHiltMs=${tAfterSuper - tCreateStart} bodyMs=${tCreateEnd - tAfterSuper} " +
                "totalMs=${tCreateEnd - tCreateStart}"
        }
    }

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        val enterElapsedMs = SystemClock.elapsedRealtime()
        val appEnd = VaultixApplication.appOnCreateEndMs
        VaultixLog.d(VaultixApplication.STARTUP_LOG_TAG) {
            val sinceApp = if (appEnd > 0) enterElapsedMs - appEnd else -1L
            "fillRequestEnter sinceAppOnCreateMs=$sinceApp"
        }
        val receivedAtNanos = System.nanoTime()
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }
        val isInCompatMode = request.flags and FillRequest.FLAG_COMPATIBILITY_MODE_REQUEST != 0
        val inlineSpec: InlinePresentationSpec? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            request.inlineSuggestionsRequest?.inlinePresentationSpecs?.firstOrNull()
        } else {
            null
        }
        // scope 是 Dispatchers.Default：解析结构 / 首次读规则快照也挪到后台，主线程只留系统入口与回调。
        val deliveryJob: Job = scope.launch {
            val parsed = parseRequestStructure(structure)
            if (parsed == null || AutofillRequestContextPolicy.isBlockedPackage(parsed.packageName, packageName)) {
                completeWithResponse(cancellationSignal, callback, null, receivedAtNanos)
                return@launch
            }
            if (AutofillConfigCache.fillAssistEnabled) fillAssistRepository.refreshIfStaleAsync(scope)
            val response = responseMerger.result(scope, mergeKeyOf(parsed, isInCompatMode)) {
                logFillRequest(parsed)
                runCatching { buildResponse(parsed, inlineSpec, isInCompatMode) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        AutofillLogger.d("buildResponse failed: ${it.javaClass.simpleName}")
                    }
                    .getOrNull()
            }
            if (inlineSpec != null) {
                val remaining = INLINE_MIN_RESPONSE_MS -
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - receivedAtNanos)
                if (remaining > 0) delay(remaining)
            }
            completeWithResponse(cancellationSignal, callback, response, receivedAtNanos)
        }
        cancellationSignal.setOnCancelListener { deliveryJob.cancel() }
    }

    private suspend fun parseRequestStructure(structure: AssistStructure): ParsedStructure? =
        withContext(Dispatchers.Default) {
            runCatching {
                val rules = if (AutofillConfigCache.fillAssistEnabled) {
                    fillAssistRepository.currentRules()
                } else {
                    FillAssistRules.EMPTY
                }
                AssistStructureParser.parse(structure = structure, fillAssistRules = rules)
            }.onFailure {
                if (it is CancellationException) throw it
                AutofillLogger.d("parseStructure failed: ${it.javaClass.simpleName}")
            }.getOrNull()
        }

    private suspend fun completeWithResponse(
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
        response: FillResponse?,
        receivedAtNanos: Long,
    ) {
        val costMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - receivedAtNanos)
        VaultixLog.d(VaultixApplication.STARTUP_LOG_TAG) { "fillResponseReady sinceFillEnterMs=$costMs" }
        withContext(Dispatchers.Main) {
            if (!cancellationSignal.isCanceled) callback.onSuccess(response)
        }
    }

    private fun mergeKeyOf(parsed: ParsedStructure, isInCompatMode: Boolean): String =
        "${parsed.packageName}|${parsed.webDomain}|${fieldSequence(parsed)}|" +
            "${AutofillDatasets.allFillableIds(parsed).size}|compat=$isInCompatMode"

    private fun logFillRequest(parsed: ParsedStructure) {
        AutofillLogger.d(
            "fillRequest pkg=${parsed.packageName} webDomain=${parsed.webDomain} " +
                "fallback=${parsed.fallbackWebDomain} webView=${parsed.webView} " +
                "fields=${parsed.fields.size} hints=${parsed.fields.groupingBy { it.hint }.eachCount()} " +
                "targets=${AutofillFillTargetPolicy.fillTargets(parsed).size} " +
                "user=${parsed.usernameId != null} pass=${parsed.passwordId != null} " +
                "seq=${fieldSequence(parsed)}",
        )
    }

    /**
     * 保存回调：先异步算好要不要弹（四道闸过滤），再**唯一一次**回调框架。
     *
     * 不提前 `callback.onSuccess()` 丢回调、也不在协程里直接 `startActivity`：
     * 有确认页意图时走 `callback.onSuccess(pi.intentSender)` 由系统框架在保存会话落定后拉起
     * （对齐 Bitwarden / Keyguard / KeePassDX），无保存价值时走无参 `callback.onSuccess()` 安静吞掉。
     */
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        scope.launch {
            val pendingIntent = runCatching { buildSavePendingIntent(request) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            if (pendingIntent != null) {
                callback.onSuccess(pendingIntent.intentSender)
            } else {
                callback.onSuccess()
            }
        }
    }

    /**
     * 保存四道闸（返回 `null` = 不打扰用户）：
     * 1. 开关关闭 / 解析为空 / 屏蔽包名（含 Vaultix 自身）→ null；
     * 2. 跨屏归并字段有效性：密码必须来自最后一屏且非空非掩码圆点串，账号借同 `originKey` 前屏且非空；
     * 3. **库内已有完全相同凭据**（同站 + 同账号 + 密码逐字相等）→ 不弹（密码变了才会弹更新）；
     * 4. 通过上述闸才暂存票据并构造系统 `IntentSender`。
     */
    private suspend fun buildSavePendingIntent(request: SaveRequest): PendingIntent? {
        if (!AutofillConfigCache.autofillSavePrompt) return null
        val contexts = parseSaveContexts(request)
        val last = contexts.lastOrNull() ?: return null
        if (AutofillRequestContextPolicy.isBlockedPackage(last.packageName, packageName)) return null
        val candidate = AutofillSaveMatcher.resolveSaveCandidate(
            contexts.map { p ->
                AutofillSaveMatcher.ContextInput(
                    originKey = p.webDomain ?: p.fallbackWebDomain ?: p.packageName,
                    username = saveValueOf(p, AutofillSaveMatcher.SAVE_USERNAME_HINTS),
                    password = saveValueOf(p, AutofillSaveMatcher.SAVE_PASSWORD_HINTS),
                )
            },
        )
        if (candidate == null) {
            AutofillLogger.d("saveRequest 跳过：字段不完整或为掩码值")
            return null
        }
        val webDomain = last.webDomain ?: last.fallbackWebDomain
        val uri = AutofillSaveMatcher.targetUri(webDomain, last.packageName)
        if (isCredentialAlreadySaved(uri, candidate)) {
            AutofillLogger.d("saveRequest 抑制：库内已有完全相同凭据 domain=$webDomain")
            return null
        }
        return createSavePendingIntent(last, candidate, webDomain)
    }

    /** 解析全部 `fillContexts`（对齐 Bitwarden 遍历所有上下文），解析失败的单帧跳过。 */
    private suspend fun parseSaveContexts(request: SaveRequest): List<ParsedStructure> {
        val rules = if (AutofillConfigCache.fillAssistEnabled) {
            fillAssistRepository.currentRules()
        } else {
            FillAssistRules.EMPTY
        }
        return request.fillContexts.mapNotNull { ctx ->
            runCatching {
                AssistStructureParser.parse(structure = ctx.structure, fillAssistRules = rules)
            }.getOrNull()
        }
    }

    /** 查所有已解锁库（`collectCandidatesOrEmpty` 自带 2s 超时保护）是否已有同站同账号同密码条目。 */
    private suspend fun isCredentialAlreadySaved(
        uri: String?,
        candidate: AutofillSaveMatcher.SaveCandidate,
    ): Boolean {
        val unlockedIds = runCatching { vaultRepository.observeUnlockedVaultIds().first() }
            .getOrDefault(emptySet())
        if (unlockedIds.isEmpty()) return false
        val credentials = collectCandidatesOrEmpty(unlockedIds).credentials
        val existing = credentials.map { c ->
            AutofillSaveMatcher.ExistingLogin(
                username = c.username,
                password = c.password,
                uris = c.uris.map { it.uri },
            )
        }
        return AutofillSaveMatcher.alreadySaved(existing, uri, candidate.username, candidate.password)
    }

    /** 明文只进 [PendingSaveStore]，Intent 只带一次性票据；交系统 `IntentSender` 启动。 */
    private fun createSavePendingIntent(
        last: ParsedStructure,
        candidate: AutofillSaveMatcher.SaveCandidate,
        webDomain: String?,
    ): PendingIntent {
        val token = pendingSaveStore.stage(
            username = candidate.username,
            password = candidate.password,
            packageName = last.packageName,
            webDomain = webDomain,
        )
        val intent = AutofillSaveIntents.create(
            context = this,
            packageName = last.packageName,
            webDomain = webDomain,
            token = token,
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        AutofillLogger.d("saveRequest 拉起确认页 domain=$webDomain")
        return PendingIntent.getActivity(
            this,
            saveRequestSeq.getAndIncrement(),
            intent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * 取某类语义字段的**可保存值**（隐藏字段与非输入值一律跳过）。
     *
     * 为什么不是「第一个匹配 hint 的字段」：真实登录页里 `USERNAME` 语义位常被
     * 页头的搜索框占用（`AutofillFillTargetPolicy` 在填充侧专门处理这件事，
     * 保存侧却漏了）。宁可让后一个真账号框胜出，也不要存进搜索词。
     */
    private fun saveValueOf(parsed: ParsedStructure, hints: List<FieldHint>): String =
        AutofillSaveMatcher.pickSaveValue(
            candidates = parsed.fields
                .filter { it.isVisible }
                .map { it.hint to it.value },
            preferredHints = hints,
        )

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /**
     * 解析 → 匹配 → 规划 → Dataset；任何异常都退化为「无响应」，不阻塞被填充的 App。
     */
    private suspend fun buildResponse(
        parsed: ParsedStructure,
        inlineSpec: InlinePresentationSpec?,
        isInCompatMode: Boolean,
    ): FillResponse? {
        val ids = AutofillDatasets.allFillableIds(parsed)
        if (ids.isEmpty()) {
            // 页面上没有值得填充的字段（搜索框 / 昵称框 / 订阅框 …）→ **直接不响应**。
            //
            // 对齐 Bitwarden：`AutofillRequest.Unfillable` 时 `fillCallback.onSuccess(null)`
            // ——「This effectively disables autofill for this view set and allows the
            // AutofillService to be unbound」；其 FillResponseBuilder 在无可填 id 时同样返回 null。
            // 此前这里用的是「全部可见字段」，于是任何页面都能凑出 ids，再挂一个认证响应
            // ⇒ 搜索框也会把填充 UI 勾出来（用户反馈的误弹）。
            AutofillLogger.d("noFillTarget → 不响应（非凭据字段，避免误弹）")
            return null
        }

        // 2FA 第二步页面（只有验证码框）→ **完全不响应**：既不列条目，也不弹
        // 「没有匹配的密码 / 点此搜索」。验证码在上一步填账号密码时就已复制进剪贴板
        // （对齐上游 `Unfillable → onSuccess(null)`，详见 AutofillFillTargetPolicy.isOtpOnly）。
        if (AutofillFillTargetPolicy.isOtpOnly(parsed)) {
            AutofillLogger.d("otpOnly → 不响应（验证码已在剪贴板，无需弹任何东西）")
            return null
        }

        val unlockedNow = vaultRepository.observeUnlockedVaultIds().first()
        // Never 档自动恢复（对齐 Bitwarden 官方 userAutoUnlockKey）：仅当信封在或恢复在跑时才真的执行恢复
        // （Keystore 解密 + 房间信封秒开通常几十毫秒）；真锁后信封已焚则零等待直给解锁入口，绝不空等。
        val unlocked = if (unlockedNow.isNotEmpty()) {
            unlockedNow
        } else if (neverAutoUnlock.hasEnvelope() || neverAutoUnlock.isRestoring.value) {
            withTimeoutOrNull(AUTO_RESTORE_WAIT_MS) { neverAutoUnlock.restoreIfNeeded() }
            vaultRepository.observeUnlockedVaultIds().first()
        } else {
            unlockedNow
        }
        // 「库里一条都没有」是锁态/无匹配两个分支的共同短路条件：
        // 解锁一个空库没有意义，在空库里搜索也永远搜不到 —— 两者都不该弹填充面板。
        // ⚠️ 判据必须用密文行数（锁态可读），不能用 observeItems（锁态恒空 ⇒ 会吞掉真条目）。
        val hasItems = runCatching { candidates.anyVaultHasItems() }.getOrDefault(true)
        if (!hasItems) {
            // 锁态：无从得知匹配 ⇒ 解锁也白解；解锁态：一条都没有 ⇒ 搜索也搜不到。
            AutofillLogger.d("emptyVault: no items at all → save-only（不弹解锁/搜索）")
            return saveOnlyResponse(parsed, isInCompatMode)
        }
        if (unlocked.isEmpty()) {
            AutofillLogger.d("locked: no unlocked vault → unlock fallback")
            // ★ 解锁即回填（`.ai/ISSUES.md` #60 第 4 步）：
            // 这次请求的字段 id 只能在此刻拿到，而用户解锁后系统**不会**重发请求 ——
            // 暂存下来，解锁完成后由 AutofillActivity 用同一批 id 构造 Dataset 回灌。
            // 不暂存的后果就是用户回到浏览器还得再点一次（「解锁完还要再验证一次」）。
            pendingFillStore.stage(parsed)
            // #308：FillResponse / Presentation / PendingIntent 组装切主线程（契约见下方主分支注释）。
            return withContext(Dispatchers.Main) {
                AutofillDatasets.buildFallback(
                    context = this@VaultixAutofillService,
                    ids = ids,
                    authIntent = AutofillIntents.pending(
                        context = this@VaultixAutofillService,
                        intent = AutofillIntents.create(
                            context = this@VaultixAutofillService,
                            mode = AutofillIntents.MODE_UNLOCK,
                            title = getString(R.string.autofill_unlock_title),
                            subtitle = getString(R.string.autofill_unlock_subtitle),
                        ),
                        // ⚠️⚠️ **绝不加 `FLAG_ACTIVITY_NEW_TASK`**（2026-09-13 定案，系统日志实证）。
                        // 这是 **dataset 级认证意图**：系统会以「能收回 EXTRA_AUTHENTICATION_RESULT」
                        // 的方式启动它，`AutofillActivity` 解锁完靠 `setResult` 把候选回灌回去。
                        // 一旦带 NEW_TASK，Activity 被推进**独立 task** ⇒ 系统在启动后 ~16ms 就
                        // 判定「本次认证没有返回」（系统日志原文：`onAuthenticationResult(): empty intent`）
                        // ⇒ 我们随后构造的 FillResponse **被整个丢弃** ⇒ 用户看到的现象就是
                        // 「指纹明明解锁成功了，却什么都没发生，只能反复解锁」。
                        // 同一条规则也写在 `AutofillIntents` 与 `AndroidManifest` 的 `AutofillActivity`
                        // 注释里（"不设 NEW_TASK（认证型意图）"）—— 这里曾经与服务端脱节。
                        requestCode = REQUEST_UNLOCK,
                    ),
                    title = getString(R.string.autofill_unlock_title),
                    subtitle = getString(R.string.autofill_unlock_subtitle),
                    // ⚠️⚠️ **锁定态同样必须挂 SaveInfo**（#187，2026-10-26）。
                    // 之前这里漏了，而 `onSaveRequest` 的前提是 FillResponse 上挂着 SaveInfo ——
                    // ⇒ 用户「第一次在某站点登录」时库往往是锁着的（冷启动直接来浏览器），
                    //   于是这一路径**永远**不会收到保存提示，保存功能等于只对"已解锁用户"生效。
                    // 下面「无匹配」分支本来就挂了（那里还有一段解释），锁态分支是漏网的那个。
                    saveInfo = AutofillSaveInfo.build(parsed, isInCompatMode),
                    inlineSpec = inlineSpec,
                )
            }
        }

        val sources = candidates.singleActiveVault(unlocked)
        val vault = collectCandidatesOrEmpty(sources)
        // Edge 等浏览器不上报 webDomain → 用地址栏 / 结构文本兜底域名参与匹配。
        val webDomain = candidates.webDomainOf(parsed)
        val matched = candidates.matchLogins(vault.credentials, parsed, webDomain)
        val plan = FillPlanner.plan(
            context = AutofillCredentialMapper.toFillContext(parsed, webDomain),
            matchedLogins = matched,
            cards = vault.cards,
            identities = vault.identities,
            totpProvider = AutofillDatasetFactory::totpCode,
            serverOrigin = vault.serverOrigin,
        )

        val saveInfo = buildSaveInfoOrNull(parsed, isInCompatMode)
        // 带 TOTP 的条目挂点选专用轻回调（AutofillTotpCallbackActivity），点选哪条才复制哪条验证码
        // （受 autoCopyTotp 开关门控）；普通无 TOTP 条目一律框架直填，不走 MODE_COPY_TOTP。
        val copyTotp = AutofillConfigCache.autoCopyTotp
        // 上限保护：FillResponse 经 Binder 传输有大小限制，条目多时不截断会导致
        // 整个响应失败（表现为「浏览器里一点反应都没有」）。
        val suggestions = plan.suggestions.take(MAX_DATASETS)

        // ★ #308 线程契约：AutofillValue.forText / Dataset.Builder / FillResponse.Builder
        //   必须在**主线程**构造（framework 会对 forText 打 "not called on main thread" 警告，
        //   OEM 差异下可能偶发填充 UI 异常）。但图标走 Coil 磁盘缓存，属 I/O，不能进主线程。
        //   故先把所有图标在 Default（当前协程）预生成，再切 Main 只做纯对象组装。
        val icons = suggestions.map { AutofillDatasetFactory.prepareIcon(this, it) }

        // 组装（含 builder / addDataset / header / build）整体在主线程完成。
        val (response, added) = withContext(Dispatchers.Main) {
            val b = FillResponse.Builder()
            saveInfo?.let { b.setSaveInfo(it) }
            var count = 0
            suggestions.forEachIndexed { index, suggestion ->
                val dataset = AutofillDatasetFactory.datasetFor(
                    context = this@VaultixAutofillService,
                    parsed = parsed,
                    suggestion = suggestion,
                    icon = icons[index],
                    inlineSpec = inlineSpec,
                    copyTotpEnabled = copyTotp,
                    totpTickets = totpTickets,
                )
                if (dataset != null) {
                    b.addDataset(dataset)
                    count++
                }
            }
            if (count > 0) {
                // 品牌头（2026-11-09）：面板里每行都是「图标 + 两行字」的通用造型，
                // 十几家密码管理器长得一模一样，没有头用户分不清是谁给的。
                //
                // ⚠️ 包在 `runCatching` 里是**故意的**：`setHeader` 有两个会抛的入口
                //   （FillResponse 上已挂整表认证 / 一个 dataset 都没有），我方两条都不满足，
                //   但厂商 ROM 的 framework 实现未必一致。头是锦上添花，
                //   **绝不能因为它让整次填充失败** —— 用户要的是密码能填进去。
                attachBrandHeader(b, count)
                b.build() to count
            } else {
                null to 0
            }
        }
        AutofillLogger.d(
            "fillResponse domain=$webDomain active=${sources.firstOrNull() ?: "-"} " +
                "unlocked=${unlocked.size} candidates=${vault.credentials.size} " +
                "matched=${matched.size} datasets=$added",
        )
        if (response != null) {
            return response
        }

        AutofillLogger.d("noMatch domain=$webDomain candidates=${vault.credentials.size} → search fallback")
        // #308：FillResponse / Presentation 组装切主线程（契约见主分支注释）。
        return withContext(Dispatchers.Main) {
            AutofillDatasets.buildFallback(
                context = this@VaultixAutofillService,
                ids = ids,
                authIntent = AutofillIntents.pending(
                    context = this@VaultixAutofillService,
                    intent = AutofillIntents.create(
                        context = this@VaultixAutofillService,
                        mode = AutofillIntents.MODE_SEARCH,
                        title = getString(R.string.autofill_no_match_title),
                        subtitle = getString(R.string.autofill_no_match_subtitle),
                    ),
                    // ⚠️ 同上（`MODE_UNLOCK` 那处的长注释）：**dataset 级认证意图不能带 NEW_TASK**，
                    // 否则 `setResult` 的认证回灌会被系统丢掉（"empty intent"）。
                    requestCode = REQUEST_SEARCH,
                ),
                title = getString(R.string.autofill_no_match_title),
                subtitle = getString(R.string.autofill_no_match_subtitle),
                saveInfo = saveInfo,
                inlineSpec = inlineSpec,
            )
        }
    }

    /**
     * 读活跃库候选，设 2s 硬超时（对齐 Bitwarden `GET_CIPHERS_TIMEOUT_MS`）。
     * 冷启动读库慢时降级为空候选：用户仍能拿到「打开 Vaultix」入口，而不是
     * 让整笔请求被系统拖到取消（真机曾实测 2.55s `JobCancellationException`）。
     */
    private suspend fun collectCandidatesOrEmpty(sources: Set<String>): VaultCandidates =
        withTimeoutOrNull(GET_CIPHERS_TIMEOUT_MS) {
            candidates.collectCandidates(sources)
        } ?: run {
            AutofillLogger.d("collectCandidates timeout=${GET_CIPHERS_TIMEOUT_MS}ms → 降级空候选")
            VaultCandidates(emptyList(), emptyList(), emptyList(), null)
        }

    /** 构造 SaveInfo 并对缺失原因留痕（早退分支不静默）。 */
    private fun buildSaveInfoOrNull(parsed: ParsedStructure, isInCompatMode: Boolean) =
        AutofillSaveInfo.build(parsed, isInCompatMode).also {
            if (it == null) {
                AutofillLogger.d("saveInfo skipped: 兼容模式或可见密码框缺失 → 不挂保存提示")
            }
        }

    /**
     * 给响应挂品牌头（`FillResponse.Builder.setHeader` 仅 API 28+）。
     *
     * 抽成独立函数而不是在 `buildResponse` 里多套一层 `if`：后者会把主函数的
     * 圈复杂度顶过 detekt 阈值；头本身是锦上添花，失败吞掉也不能影响整次填充。
     */
    private fun attachBrandHeader(builder: FillResponse.Builder, count: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        runCatching { AutofillDatasets.header(this, count)?.let { builder.setHeader(it) } }
    }

    /**
     * 空库（或无条目可展示）时的响应：**只挂 SaveInfo，不挂 Dataset / 认证**。
     *
     * Android 官方 `SaveInfo` 文档明确这是合法且推荐的写法：
     * 「the service knows how to fill the screen, but the user has no data for it.
     * In that case, the FillResponse should contain just the SaveInfo, but no Datasets.」
     * 用户体感：填充面板不弹；登录提交后仍会提示「保存新登录」（对齐 Bitwarden 保存语义）。
     *
     * ⚠️ 不能图省事返回 `null`：框架只在 FillResponse 带 SaveInfo 时才回调 `onSaveRequest`，
     * 返回 null 等于把「新条目保存」也一起关掉。
     */
    private suspend fun saveOnlyResponse(parsed: ParsedStructure, isInCompatMode: Boolean): FillResponse? {
        val saveInfo = AutofillSaveInfo.build(parsed, isInCompatMode) ?: run {
            AutofillLogger.d("saveOnly: 账号/密码框缺失，无 SaveInfo → 完全不响应")
            return null
        }
        return withContext(Dispatchers.Main) {
            FillResponse.Builder().setSaveInfo(saveInfo).build()
        }
    }

    /**
     * 字段序列诊断串：`USERNAME,UNKNOWN(hid),PASSWORD,…`（最多 [LOG_FIELD_SEQ_LIMIT] 项）。
     *
     * 为什么值得单独打一行：账号框填不进去时，有两种完全不同的病因 ——
     * ①真账号框在序列里是 `UNKNOWN`（升格没生效）；②它前面/后面有个假 `USERNAME`
     * （展示节点被误判）把语义位占了。只看 `hints={}` 计数无法区分，看序列一眼就能定。
     */
    private fun fieldSequence(parsed: ParsedStructure): String = parsed.fields
        .take(LOG_FIELD_SEQ_LIMIT)
        .joinToString(",") { field -> field.hint.name + if (field.isVisible) "" else "(hid)" }

    /** 一次填充请求内汇总的候选集合见 [io.vaultix.vaultix.autofill.engine.VaultCandidates]。 */

    private companion object {
        const val REQUEST_UNLOCK = 1001
        const val REQUEST_SEARCH = 1002

        /** 保存确认页 `PendingIntent` 的自增 requestCode（配合 FLAG_CANCEL_CURRENT 防互相覆盖）。 */
        private val saveRequestSeq = AtomicInteger(10_000)

        /** 下拉面板最多给几条建议（超出转「在 Vaultix 中搜索」，防响应过大被系统丢弃）。 */
        const val MAX_DATASETS = 10

        /**
         * 「从不」档自动恢复的等待窗口。恢复本身是纯软件（Keystore 解密一次 +
         * 每库一次 AES-GCM），几十毫秒量级；窗口给到秒级只兜「冷启动时 DataStore
         * 首值晚到」的尾部（Bitwarden 同位置的等待是 500ms，只等 UNLOCKING 终态）。
         */
        const val AUTO_RESTORE_WAIT_MS = 1_200L

        /** 同构填充请求完成结果的短缓存窗口（毫秒）：吸收焦点抖动连发的同构请求。 */
        const val REQUEST_RESULT_TTL_MS = 400L

        /** 字段序列诊断串最多打几项（避免长页面把日志刷爆）。 */
        const val LOG_FIELD_SEQ_LIMIT = 12

        /**
         * 键盘内联建议的最小响应耗时（对齐 Keyguard `ea1476c9`）：Gboard 等输入法会丢掉
         * 紧随请求到达的内联响应。仅内联请求生效，按实际耗时抵扣，非内联零延迟。
         */
        const val INLINE_MIN_RESPONSE_MS = 500L

        /** 取活跃库候选的硬超时（对齐 Bitwarden `GET_CIPHERS_TIMEOUT_MS`）。 */
        const val GET_CIPHERS_TIMEOUT_MS = 2_000L
    }
}
