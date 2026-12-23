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

import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import dagger.hilt.android.AndroidEntryPoint
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.vaultix.R
import io.vaultix.vaultix.autofill.engine.AutofillCandidateSource
import io.vaultix.vaultix.autofill.engine.AutofillCredentialMapper
import io.vaultix.vaultix.autofill.engine.AutofillDatasetFactory
import io.vaultix.vaultix.autofill.engine.AutofillDatasets
import io.vaultix.vaultix.autofill.engine.FillPlanner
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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

    /** TOTP 密钥的短期暂存（#195）：Intent 里只有票据，密钥从这里换。 */
    @Inject
    lateinit var totpTickets: TotpTicketStore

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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeJob: Job? = null

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }
        val job = scope.launch {
            // 填充辅助开关（设置 → 自动填充 → 填充行为）。关掉后**完全不读规则表**：
            // 识别退回纯启发式，行为与搬运 Fill Assist 之前一致。
            // 上游同样以 `settingsRepository.isFillAssistEnabled` 门控
            // （`AutofillParserImpl` 里 `isFillAssistEnabled` 为假就直接走启发式分支）。
            //
            // ⚠️ 开关是偏好流，只能挂起读取 —— 故整段解析都放在协程里（`onFillRequest`
            // 本身不是挂起函数，同文件曾因此在编译期报「suspend 只能在协程里调用」）。
            val fillAssistEnabled = runCatching { prefs.fillAssistEnabled.first() }.getOrDefault(true)
            // 填充辅助：按站点选择器精确识别字段（读内存/磁盘缓存，廉价）。
            val parsed = AssistStructureParser.parse(
                structure = structure,
                fillAssistRules = if (fillAssistEnabled) {
                    fillAssistRepository.currentRules()
                } else {
                    FillAssistRules.EMPTY
                },
            )
            // 诊断（仅元数据）：浏览器填充静默失效时靠它定位「是没解析到字段，还是没匹配到条目」；
            // `targets=0` 表示页面上没有值得填充的字段（搜索框 / 昵称框 …）→ 本次有意不响应。
            // `seq=` 是**字段序列**（语义+可见性），用于定位「账号框为什么没被认成 USERNAME」
            // —— 只看计数分不清「真账号框是 UNKNOWN」还是「被假 USERNAME 占了位」。
            AutofillLogger.d(
                "fillRequest pkg=${parsed.packageName} webDomain=${parsed.webDomain} " +
                    "fallback=${parsed.fallbackWebDomain} webView=${parsed.webView} " +
                    "fields=${parsed.fields.size} hints=${parsed.fields.groupingBy { it.hint }.eachCount()} " +
                    "targets=${AutofillFillTargetPolicy.fillTargets(parsed).size} " +
                    "user=${parsed.usernameId != null} pass=${parsed.passwordId != null} " +
                    "seq=${fieldSequence(parsed)}",
            )
            // 对齐 Bitwarden blocked URIs：系统界面 / 设置 / 本应用自身不提供填充。
            if (AutofillRequestContextPolicy.isBlockedPackage(parsed.packageName, packageName)) {
                withContext(Dispatchers.Main) { callback.onSuccess(null) }
                return@launch
            }
            // 规则表刷新（6 小时节流、失败静默）：只影响**后续**填充，绝不阻塞本次。
            // 开关关闭时不刷新 —— 省掉无意义的联网与磁盘写。
            if (fillAssistEnabled) runCatching { fillAssistRepository.refreshIfStale() }
            val response = runCatching { buildResponse(parsed) }.getOrNull()
            withContext(Dispatchers.Main) {
                if (!cancellationSignal.isCanceled) callback.onSuccess(response)
            }
        }
        activeJob = job
        cancellationSignal.setOnCancelListener { job.cancel() }
    }

    /**
     * 保存回调：用户在 App / 网页提交登录表单后由框架调用（**前提是 FillResponse 挂了
     * `SaveInfo`**，见 [AutofillSaveInfo]）。
     *
     * 这里只做「取当前账号密码 + 拉起确认界面」，真正的落库在 [AutofillSaveActivity]：
     * 保存要写密文，必须在解锁会话里进行，且要让用户确认存成什么名字。
     */
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        // 先回执：框架不等我们，保存界面自己异步起。
        callback.onSuccess()
        scope.launch { handleSaveRequest(request) }
    }

    /**
     * 保存请求的实际处理（在 [scope] 里跑：要读偏好、要解析结构）。
     *
     * ⚠️ 2026-10-26 修了三处（`.ai/ISSUES.md` #187）：
     *
     * 1. **`parse` 必须带 `fillAssistRules`**。原写法是方法引用
     *    `AssistStructureParser::parse`，于是 `fillAssistRules` 永远取默认的
     *    `FillAssistRules.EMPTY` ⇒ 在填充时**认得出**字段的站点（靠站点选择器），
     *    到了保存时**认不出**，用户看到"能填但不能存"。
     * 2. **取字段不再"第一个是账号、第一个是密码"**。那种取法在真实页面上很容易抓到
     *    搜索框 / 验证码框 / 隐藏输入，把错误的值存进库里（比不存更糟）。改为复用
     *    `AutofillFillTargetPolicy.fillTargets` 的判定顺序，并跳过隐藏字段。
     * 3. **明文不再进 Intent**：交给 [PendingSaveStore] 暂存，Intent 只带一次性票据。
     */
    private suspend fun handleSaveRequest(request: SaveRequest) {
        val structure = request.fillContexts.lastOrNull()?.structure ?: return
        if (!prefs.autofillSavePrompt.first()) return

        val fillAssistEnabled = runCatching { prefs.fillAssistEnabled.first() }.getOrDefault(true)
        val parsed = runCatching {
            AssistStructureParser.parse(
                structure = structure,
                fillAssistRules = if (fillAssistEnabled) {
                    fillAssistRepository.currentRules()
                } else {
                    FillAssistRules.EMPTY
                },
            )
        }.getOrNull() ?: return

        val username = saveValueOf(parsed, AutofillSaveMatcher.SAVE_USERNAME_HINTS)
        val password = saveValueOf(parsed, AutofillSaveMatcher.SAVE_PASSWORD_HINTS)
        if (username.isEmpty() && password.isEmpty()) {
            AutofillLogger.d("saveRequest: 没有取到可保存的值，放弃")
            return
        }
        val webDomain = parsed.webDomain ?: parsed.fallbackWebDomain
        val token = pendingSaveStore.stage(
            username = username,
            password = password,
            packageName = parsed.packageName,
            webDomain = webDomain,
        )
        AutofillLogger.d(
            "saveRequest pkg=${parsed.packageName} domain=$webDomain " +
                "hasUser=${username.isNotEmpty()} hasPass=${password.isNotEmpty()}",
        )
        val intent = AutofillSaveIntents.create(
            context = this@VaultixAutofillService,
            packageName = parsed.packageName,
            webDomain = webDomain,
            token = token,
        )
        withContext(Dispatchers.Main) { startActivity(intent) }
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
        activeJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    /**
     * 解析 → 匹配 → 规划 → Dataset；任何异常都退化为「无响应」，不阻塞被填充的 App。
     */
    private suspend fun buildResponse(parsed: ParsedStructure): FillResponse? {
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
        // ★ 自动恢复等待窗口（2026-09-29，对齐 Bitwarden AutofillCipherProviderImpl
        //   isVaultLocked 的 firstWithTimeoutOrNull(500) { status != UNLOCKING }）：
        //   「从不」档进程被杀后，AutoRestoreTrigger 正在后台恢复会话（解信封 →
        //   逐库开房间，纯软件、无 KDF、无网络，量级在几十毫秒）。
        //   先等它一小会，恢复完成就**直接列条目**，不打扰用户解锁；
        //   超时（非 Never 档 / 信封不可解 / 冷启动太慢）才走「解锁 Vaultix」回灌。
        val unlocked = if (unlockedNow.isNotEmpty()) {
            unlockedNow
        } else {
            withTimeoutOrNull(AUTO_RESTORE_WAIT_MS) {
                vaultRepository.observeUnlockedVaultIds().first { it.isNotEmpty() }
            }.let { restored -> restored ?: unlockedNow }
        }
        // 「库里一条都没有」是锁态/无匹配两个分支的共同短路条件：
        // 解锁一个空库没有意义，在空库里搜索也永远搜不到 —— 两者都不该弹填充面板。
        // ⚠️ 判据必须用密文行数（锁态可读），不能用 observeItems（锁态恒空 ⇒ 会吞掉真条目）。
        val hasItems = runCatching { candidates.anyVaultHasItems() }.getOrDefault(true)
        if (!hasItems) {
            // 锁态：无从得知匹配 ⇒ 解锁也白解；解锁态：一条都没有 ⇒ 搜索也搜不到。
            AutofillLogger.d("emptyVault: no items at all → save-only（不弹解锁/搜索）")
            return saveOnlyResponse(parsed)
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
                    saveInfo = AutofillSaveInfo.build(parsed),
                )
            }
        }

        val sources = candidates.singleActiveVault(unlocked)
        val vault = candidates.collectCandidates(sources)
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

        val saveInfo = AutofillSaveInfo.build(parsed)
        // 填充后自动复制验证码（对齐 Bitwarden：**无条件**复制，受 autoCopyTotp 开关门控）
        val copyTotp = prefs.autoCopyTotp.first()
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
                    copyTotpEnabled = copyTotp,
                    totpTickets = totpTickets,
                    icon = icons[index],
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
        if (response != null) return response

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
            )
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
    private suspend fun saveOnlyResponse(parsed: ParsedStructure): FillResponse? {
        val saveInfo = AutofillSaveInfo.build(parsed) ?: run {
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

        /** 下拉面板最多给几条建议（超出转「在 Vaultix 中搜索」，防响应过大被系统丢弃）。 */
        const val MAX_DATASETS = 10

        /**
         * 「从不」档自动恢复的等待窗口。恢复本身是纯软件（Keystore 解密一次 +
         * 每库一次 AES-GCM），几十毫秒量级；窗口给到秒级只兜「冷启动时 DataStore
         * 首值晚到」的尾部（Bitwarden 同位置的等待是 500ms，只等 UNLOCKING 终态）。
         */
        const val AUTO_RESTORE_WAIT_MS = 1_000L

        /** 字段序列诊断串最多打几项（避免长页面把日志刷爆）。 */
        const val LOG_FIELD_SEQ_LIMIT = 12
    }
}
