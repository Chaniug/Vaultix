/*
 * Vaultix — app:passkey
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * 通行密钥「注册（attestation）」宿主：由 Credential Provider 的 CREATE 候选 PendingIntent 拉起。
 *
 * 行为（对齐 Bitwarden：通行密钥永远绑定到登录条目）：
 *  - 用户选择目标登录条目（或新建一个登录条目）；
 *  - 设备验证（生物识别 / 设备凭据）后生成 P-256 密钥对，私钥落库（VaultItem.fido2.keyValue），
 *    公钥写入 attestationObject；
 *  - 经 `PendingIntentHandler.setCreateCredentialResponse` 回灌给 Credential Manager。
 *
 * 注：attestation 用 `none`（软件密钥，密钥材料存于库内，与 Bitwarden 一致）；signCount 恒 0
 * （同步型 passkey 不推进计数器，避免多设备分叉，WebAuthn §6.1.1 允许）。
 * 浏览器流程（系统给了 `clientDataHash`）回传的 `clientDataJSON` **仍是自建的真实 JSON** ——
 * 官方那句 "set a placeholder value for clientDataJSON" 带前置条件 `If you retrieve an origin`
 * （仅经特权应用名单拿到 origin 的场景适用），本模块走「自证式读取」不适用；而 W3C WebAuthn L2
 * §7.1 要求 RP 解析 clientDataJSON **明文**校验 `C.challenge`，空占位符必然失败。详见
 * `.ai/issues/03` 的 #43（该条已推翻更早的 #35）。
 */
package io.vaultix.vaultix.passkey

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialCustomException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.provider.PendingIntentHandler
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import io.vaultix.common.WebAuthn
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.PasskeyKeyAlgorithm
import io.vaultix.model.VaultFido2Credential
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.R
import io.vaultix.vaultix.autofill.AutofillLogger
import io.vaultix.vaultix.autofill.match.UriMatcher
import io.vaultix.vaultix.passkey.CredentialProviderIntentUtils.consumeUserPreVerified
import io.vaultix.vaultix.session.ActiveVaultStore
import io.vaultix.vaultix.ui.common.MultiVaultWriteReport
import io.vaultix.vaultix.ui.common.SaveTargetSection
import io.vaultix.vaultix.ui.common.SaveTargetSelectionState
import io.vaultix.vaultix.ui.common.SaveTargetVault
import io.vaultix.vaultix.ui.common.multiVaultFailureMessage
import io.vaultix.vaultix.ui.common.multiVaultPartialMessage
import io.vaultix.vaultix.ui.common.resolveSaveTargetIds
import io.vaultix.vaultix.ui.common.toSaveTargetVaults
import io.vaultix.vaultix.ui.common.writeItemToTargets
import io.vaultix.vaultix.ui.theme.VaultixTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import javax.inject.Inject
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * WebAuthn / CredentialManager 的 `InvalidStateError` 类型串。
 *
 * 值取自 `androidx.credentials.exceptions.domerrors.InvalidStateError.Companion`
 * 里的 `TYPE_CREATE_PUBLIC_KEY_CREDENTIAL_INVALID_STATE_ERROR`
 * （`javap -constants` 读出来就是 `"androidx.credentials.TYPE_INVALID_STATE_ERROR"`）。
 *
 * ⚠️ 只能手抄这个值，不能直接引用那个常量：在 credentials 1.6.0 里它是 **`internal`**
 * （CI 实测 `Cannot access … it is internal`），而 `CreateCredentialInvalidStateException`
 * **这个类不存在**（解包 aar 逐个核对过）。
 * ⇒ 「custom type + 规范串」是唯一公开路径；裸写 `"InvalidStateError"`
 * 会被 GMS 当成未知类型，RP 就收不到规范错误。
 * ⚠️ 升级 credentials 时重新 `javap -constants` 核一次这个值有没有变。
 */
private const val INVALID_STATE_ERROR_TYPE = "androidx.credentials.TYPE_INVALID_STATE_ERROR"

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@AndroidEntryPoint
class PasskeyCreateActivity : FragmentActivity() {

    @Inject
    lateinit var vaultRepository: VaultRepository

    @Inject
    lateinit var itemRepository: ItemRepository

    @Inject
    lateinit var activeVaultStore: ActiveVaultStore

    @Inject
    lateinit var houseKeyStore: io.vaultix.data.repository.HouseKeyStore

    @Inject
    lateinit var doorLocks: io.vaultix.domain.HouseDoorLockRepository

    private var biometricPrompt: BiometricPrompt? = null

    /**
     * 本次流程内**已完成**设备验证（由解锁那一步的认证结转而来）。
     *
     * 为真时确认按钮**不再弹生物识别**，直接创建通行密钥。
     * 安全依据见 `.ai/decisions/通行密钥UV豁免-定稿.md`。
     *
     * ⚠️ **一次性**结论，只服务本 Activity 的这一次流程；不得提升为进程级/持久状态。
     */
    private var preVerifiedByUnlock: Boolean = false

    private lateinit var requestJson: String
    private lateinit var rpId: String
    private lateinit var rpName: String
    private lateinit var userName: String
    private lateinit var userDisplayName: String
    private var origin: String = ""

    /** 调用方包名（原生 App 流程会写入 `clientDataJSON.androidPackageName`）。 */
    private var callerPackageName: String = ""

    /**
     * 浏览器流程下系统给出的 `clientDataHash`（原生流程为 null）。
     *
     * ⚠️ **注册流程（attestation = `none`）没有任何签名**，所以它不参与密码学运算，
     * 只用于**自检对比**：把自建的 `clientDataJSON` 哈希一遍，与系统给的这份比对并打日志。
     * 二者通常不相等（系统那份来自浏览器），属**预期**，不是故障信号——
     * RP 校验的是 `clientDataJSON` 明文的 `type` / `challenge` / `origin` 三项语义
     * （W3C WebAuthn L2 §7.1），不是逐字节相等。
     */
    private var clientDataHash: ByteArray? = null

    /**
     * 是否浏览器发起的创建请求（系统给了 `clientDataHash`）。
     *
     * 唯一作用是决定 `clientDataJSON` 里**是否写 `androidPackageName`**：
     * 浏览器流程必须不写（浏览器那份 JSON 里没有该字段）；原生 App 流程可写。
     *
     * ⚠️ 无论哪条流程，回传的 `clientDataJSON` **都必须是自建的真实 JSON**，
     * 不能回传空占位符（2026-09-12 修正）——见
     * [io.vaultix.common.WebAuthn.buildCreateClientDataJson] 的 KDoc（规范 §5.8.1.1 / §7.1）。
     * 旧实现（2026-09-11）在浏览器流程回传空字节数组，被 GitHub 等站点以
     * "Security key authentication failed" 拒收。
     */
    private var browserFlow: Boolean = false

    /**
     * 可选的保存/查看目标库：**全部已解锁库**（按库列表顺序）。
     *
     * - `selectedVaultId` 是**主库**：决定「保存到哪个登录条目」的候选来自哪个库；
     * - 新建登录条目时，[saveTargetIds] 里的每个库各存一份独立副本；
     * - 选中既有登录条目时，[saveTargetIds] 里的其它库各自找**同一条目**追加同一个凭据
     *   （匹配判据与不可勾的原因见 [PasskeyLoginMatch] / [peerMatchesFor]）。
     */
    private val unlockedVaultIds = mutableStateOf<List<String>>(emptyList())
    private val vaultNameMap = mutableStateOf<Map<String, String>>(emptyMap())
    /** 「保存到库」多选候选（含未解锁库，供置灰展示）。 */
    private val saveTargetVaults = mutableStateOf<List<SaveTargetVault>>(emptyList())
    private val loginCandidates = mutableStateOf<List<VaultItem>>(emptyList())
    /** 各已解锁库的登录条目（一次读齐：切库与跨库匹配都不必再读盘）。 */
    private val loginsByVault = mutableStateOf<Map<String, List<VaultItem>>>(emptyMap())

    private var selectedVaultId by mutableStateOf("")
    /** 勾选的保存目标库集合（默认只勾主库；至少保留一个）。 */
    private var saveTargetIds by mutableStateOf<Set<String>>(emptySet())
    private var selectedLoginId by mutableStateOf<String?>(null)
    private var createNewLogin by mutableStateOf(false)
    private var isCreating by mutableStateOf(false)
    /**
     * 部分库保存失败时的可见提示：非空时先弹确认框，用户点「完成」后才回传成功响应
     * —— 避免「通行密钥已创建但有一份没存上」被静默吞掉。
     */
    private var partialSaveWarning by mutableStateOf<String?>(null)
    private var pendingResponseJson by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestJson = intent.getStringExtra(PasskeyProviderIntents.EXTRA_REQUEST_JSON).orEmpty()
        rpId = intent.getStringExtra(PasskeyProviderIntents.EXTRA_RP_ID).orEmpty()
        rpName = intent.getStringExtra(PasskeyProviderIntents.EXTRA_RP_NAME).orEmpty().ifBlank { rpId }
        userName = intent.getStringExtra(PasskeyProviderIntents.EXTRA_USER_NAME).orEmpty()
        userDisplayName = intent
            .getStringExtra(PasskeyProviderIntents.EXTRA_USER_DISPLAY_NAME)
            .orEmpty()
            .ifBlank { userName }

        // ⚠️ 不直接读已收紧的 `callingAppInfo.origin`（1.6.0 起为 internal），走兼容层。
        //
        // origin 推导顺序（2026-10-26 #196 起与 GET 侧统一）：
        //   1) `CallingAppOrigin` 兼容层（系统亲自签发的调用方身份，最权威）；
        //   2) 请求 JSON 里调用方自带的 `origin`（浏览器/App 自述，只能退居其次）。
        //
        // ★ 删掉了旧的第三级 `?: "https://$rpId"` —— 那是**凭空构造**：
        //   rpId 为空时得到 `"https://"`，rpId 非空时得到一个"看起来合法"的 origin，
        //   于是任何"没带 origin"的请求都会被自动判成合法，校验形同虚设。
        //   现在推导不出就留空，交给下面的 [PasskeyOriginPolicy] 明确拒绝。
        val providerReq = runCatching {
            PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
        }.getOrNull()
        // ★ #299 三条来源，优先级：CP 透传 > caller 自证 > requestJson.origin。
        //   CP 层（VaultixCredentialProviderService）用真实 callingAppInfo 读出的 origin
        //   放在 EXTRA_ORIGIN 传过来——浏览器流程（Via/Chrome WebView）下第二条自证读取
        //   会因为取回的 callingAppInfo 丢了签名信息而返回 null，正是这条补上。
        //   三条都仍是"实际来源"，不是凭空构造；下面 PasskeyOriginPolicy 照旧严格校验。
        val originFromProvider = intent.getStringExtra(PasskeyProviderIntents.EXTRA_ORIGIN)
            ?.takeIf { it.isNotBlank() }
        // clientDataHash 只挂在 CreatePublicKeyCredentialRequest 上（基类没有）→ 需下转型。
        // 由 Service 经 Intent 透传（对齐 GET 侧的 `option.clientDataHash`）。
        // 必须提前到 origin 推导之前：浏览器流程不得走 apk-key-hash 兜底（见下）。
        clientDataHash = intent.getByteArrayExtra(PasskeyProviderIntents.EXTRA_CLIENT_DATA_HASH)
        browserFlow = clientDataHash != null

        val originFromCaller = CallingAppOrigin.originOrNull(providerReq?.callingAppInfo)
            ?.takeIf { it.isNotBlank() }
            // ★ 原生 App 流程（Telegram 等）：CallingAppInfo 没有网页 origin，
            //   按 AndroidX / Bitwarden / Bastion 的既定做法，用调用方签名证书哈希
            //   推导 `android:apk-key-hash:<base64url>` 作为 origin。
            // ⚠️ 只在**非浏览器流程**（clientDataHash == null）启用兜底：
            //   浏览器流程若自证 origin 读取失败，必须留给 requestJson / Policy，
            //   否则会把 `android:apk-key-hash:<浏览器签名>` 当网页 origin 写进
            //   clientDataJSON，必然被 RP 拒绝（也会绕过 rpId 主机校验）。
            ?: if (PasskeyOriginPolicy.allowApkKeyHashFallback(clientDataHash)) {
                CallingAppOrigin.apkKeyHashOriginOrNull(providerReq?.callingAppInfo)
                    ?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        val originFromRequest = runCatching {
            JSONObject(requestJson).optString("origin").takeIf { it.isNotBlank() }
        }.getOrNull()
        origin = originFromProvider ?: originFromCaller ?: originFromRequest.orEmpty()
        callerPackageName = CallingAppOrigin.packageNameOrNull(providerReq?.callingAppInfo).orEmpty()

        if (requestJson.isBlank() || rpId.isBlank()) {
            fail(CreateCredentialUnknownException("Missing create parameters"))
            return
        }

        // ★ RP 归属校验（#196）：origin 的主机必须等于 rpId 或是它的可注册后缀。
        // 不做这步的话，任何能构造 `CreatePublicKeyCredentialRequest` 的调用方
        // 都能让本应用给 `rpId = bank.example` 生成密钥、origin 随便写。
        // ℹ️ 用户可见文案**不含域名**（reason 只进日志）：这条提示会出现在别的 App 里。
        val verdict = PasskeyOriginPolicy.check(origin, rpId)
        AutofillLogger.d(
            "PKC origin provider=${originFromProvider ?: "-"} " +
                "caller=${originFromCaller ?: "-"} request=${originFromRequest ?: "-"} " +
                "rpId=$rpId verdict=${verdict.javaClass.simpleName}",
        )
        if (verdict is PasskeyOriginPolicy.Verdict.Rejected) {
            AutofillLogger.d("PKC rejected: ${verdict.reason}")
            fail(CreateCredentialUnknownException("Origin does not match relying party"))
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val ids = vaultRepository.observeUnlockedVaultIds().first()
            val vaults = vaultRepository.observeVaults().first()
            // ★ 默认查看/新建目标 = **唯一活跃库**（与 GET 侧只查活跃库一致）；
            // 但**保存目标**允许勾选其它已解锁库（2026-12-19：一个通行密钥同时备份到多个库）。
            // 未解锁库不进入可选写入集，只在列表里置灰提示。
            val active = activeVaultStore.resolve()?.takeIf { it in ids } ?: ids.minOrNull()
            val unlockedOrdered = vaults.map { it.id }.filter { it in ids }.ifEmpty { ids.toList() }
            val targets = vaults.toSaveTargetVaults(
                io.vaultix.vaultix.ui.common.currentHouseUnlockableIds(houseKeyStore),
            )
            withContext(Dispatchers.Main) {
                unlockedVaultIds.value = unlockedOrdered
                saveTargetVaults.value = targets
                vaultNameMap.value = vaults.associate { it.id to it.name }
                if (active == null) {
                    fail(CreateCredentialUnknownException("Vault is locked"))
                    return@withContext
                }
                selectedVaultId = active
                saveTargetIds = setOf(active)
                loadLogins(selectedVaultId)
                // ★ 本流程内已做过设备验证 ⇒ 确认按钮不再弹冗余的**第二次生物识别**。
                //
                // 为什么在这里判定、为什么安全（`.ai/decisions/通行密钥UV豁免-定稿.md`）：
                //  - 走到这一行**已证明库是解锁的**（`active != null` 只在
                //    `observeUnlockedVaultIds()` 非空且活跃库在其中时才可能）
                //    ⇒ 满足 §3 **I5**「创建前库仍未上锁」；
                //  - `consumeUserPreVerified()` 读完即清零 ⇒ 满足 **I1** 一次性；
                //  - 标记唯一来源是 `AutofillActivity` 的生物识别成功且解封成功分支
                //    ⇒ 满足 **I2 / I6**。
                //
                // ⚠️ 与 GET 侧同款：**只跳过生物识别，不跳过确认卡片**。
                //    卡片是用户对「把这条通行密钥存进哪个库的哪条登录」的显式同意，
                //    与"设备用户在场"是两件事。
                preVerifiedByUnlock = intent.consumeUserPreVerified()
                AutofillLogger.d(
                    "PKC create: preVerified=$preVerifiedByUnlock → " +
                        if (preVerifiedByUnlock) "确认后跳过生物识别" else "确认后弹 UV",
                )
                showUi()
            }
        }
    }

    override fun finish() {
        biometricPrompt?.cancelAuthentication()
        biometricPrompt = null
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun loadLogins(vaultId: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            // 一次读齐**全部已解锁库**的登录条目：跨库「同一条目」匹配要用别的库的条目，
            // 切库时也不必再读一次盘（此前只读当前库 ⇒ 无从判断别库有没有同一条）。
            val byVault = unlockedVaultIds.value.associateWith { id ->
                runCatching { itemRepository.observeItems(id).first() }
                    .getOrDefault(emptyList())
                    .filter { it.type == VaultItemType.Login }
            }
            // ⚠️ 2026-09-21 用户反馈：「选取密码条目的时候还需要我自己滑动查找，有点费力」。
            // 此前这里是 `items.filter { it.type == Login }` —— **全库登录条目平铺**：
            // 不排序、不预选，库一大就得自己翻半天。
            // 现在按「与 RP 同站」重排：**匹配项置顶**，并**默认预选第一条匹配**
            // （与 Bitwarden 的手感一致：多数情况直接点「创建」即可，不必翻列表）。
            val logins = byVault[vaultId].orEmpty().sortedByDescending { it.matchesRpId(rpId) }
            // 已有选择（或换库前选过且仍存在）就保留，避免把用户的选择覆盖掉。
            val preselected = selectedLoginId?.takeIf { id -> logins.any { it.id == id } }
                ?: logins.firstOrNull { it.matchesRpId(rpId) }?.id
            withContext(Dispatchers.Main) {
                loginsByVault.value = byVault
                loginCandidates.value = logins
                if (preselected != null) selectedLoginId = preselected
                saveTargetIds = defaultSaveSelection(preselected)
            }
        }
    }

    /**
     * 其它已解锁库对「当前所选登录条目」的匹配结果（顺序沿用库列表顺序）。
     *
     * 匹配不到 / 匹配到多条的库**不可勾选**，原因在 UI 上逐库说明 —— 猜一条写进去就是污染。
     */
    private fun peerMatchesFor(source: VaultItem): List<PeerLoginMatch> =
        unlockedVaultIds.value.filter { it != selectedVaultId }.map { id ->
            PeerLoginMatch(
                vaultId = id,
                vaultName = vaultNameMap.value[id].orEmpty(),
                candidates = matchPeerLogins(source, loginsByVault.value[id].orEmpty()),
            )
        }

    /**
     * 默认勾选：主库 + **唯一匹配**的其它库。
     *
     * 用户诉求就是「一个通行密钥同时存进两个库的同一条目」，所以唯一匹配默认勾上；
     * 歧义 / 无匹配的库不勾（也不可选），避免替用户猜。
     */
    private fun defaultSaveSelection(loginId: String?): Set<String> {
        val base = setOf(selectedVaultId)
        // 新建登录是「各库独立副本」，不该因为别库恰好有同账号条目就默认多写一份。
        if (createNewLogin) return base
        val source = loginId?.let { id -> loginCandidates.value.firstOrNull { it.id == id } }
            ?: return base
        return base + peerMatchesFor(source).filter { it.unique != null }.map { it.vaultId }
    }

    /**
     * 该条目是否与本请求的 RP「同站」（用于排序与预选，**不是**授权门）。
     *
     * ⚠️ [UriMatcher.sameSite] 的语义是**宽容**的：任一侧为 null/空白即返回 `true`
     * （它服务的是自动填充那种"宁可多列不可漏列"的场景）。所以这里**必须先挡空值** ——
     * 否则一个没填网址的条目也会被算作"匹配"，排序与预选立刻失去意义。
     */
    private fun VaultItem.matchesRpId(rpId: String): Boolean {
        if (rpId.isBlank()) return false
        return uris.any { it.uri.isNotBlank() && UriMatcher.sameSite(it.uri, rpId) }
    }

    /**
     * 当前 UI 状态下的跨库「同一条目」匹配结果。
     *
     * 新建登录 / 还没选条目时返回空表 —— 那两种情形没有「同一条目」可谈，
     * 多选区退回「各库各存一份独立副本」的语义。
     */
    private fun currentPeerMatches(): List<PeerLoginMatch> {
        if (createNewLogin) return emptyList()
        val id = selectedLoginId ?: return emptyList()
        val source = loginCandidates.value.firstOrNull { it.id == id } ?: return emptyList()
        return peerMatchesFor(source)
    }

    private fun showUi() {
        setContent {
            VaultixTheme {
                PasskeyCreateSheet(
                    rpName = rpName,
                    rpId = rpId,
                    userName = userName,
                    vaults = unlockedVaultIds.value.map { id -> id to (vaultNameMap.value[id].orEmpty()) },
                    vaultName = vaultNameMap.value[selectedVaultId].orEmpty(),
                    onVaultSelected = {
                        selectedVaultId = it
                        selectedLoginId = null
                        createNewLogin = false
                        // 切库 ⇒ 保存目标回到「只勾当前库」：否则上一个库会留在勾选里，
                        // 用户以为换了库，实际却往两个库都写了一份（静默的意外写入）。
                        saveTargetIds = setOf(it)
                        loadLogins(it)
                    },
                    logins = loginCandidates.value,
                    selectedLoginId = selectedLoginId,
                    onLoginSelected = {
                        selectedLoginId = it
                        createNewLogin = false
                        // 换条目 ⇒ 重算默认勾选：上一条目的跨库匹配结果不能留到下一条身上。
                        saveTargetIds = defaultSaveSelection(it)
                    },
                    createNewLogin = createNewLogin,
                    onToggleNewLogin = {
                        createNewLogin = it
                        if (it) {
                            selectedLoginId = null
                            // 新建登录：至少把当前查看的库纳入保存目标（切库后不会落空）
                            saveTargetIds = saveTargetIds + selectedVaultId
                        }
                    },
                    saveTargets = SaveTargetSelectionState(
                        targets = saveTargetVaults.value,
                        selectedIds = saveTargetIds,
                        onSelectionChange = { saveTargetIds = it },
                    ),
                    peers = currentPeerMatches(),
                    isCreating = isCreating,
                    onConfirm = { onConfirmClicked() },
                    onCancel = { cancel() },
                )
                partialSaveWarning?.let { warning ->
                    AlertDialog(
                        onDismissRequest = {}, // 必须点确认：让用户看见「哪一份没存上」
                        title = { Text(stringResource(R.string.passkey_partial_save_title)) },
                        text = { Text(warning) },
                        confirmButton = {
                            TextButton(onClick = { finishWithPendingResponse() }) {
                                Text(stringResource(R.string.action_done))
                            }
                        },
                    )
                }
            }
        }
    }

    /**
     * 用户点了确认：已预验证则**直接创建**，否则先做设备验证。
     *
     * 两条路的**授权语义完全相同**（用户都显式点了确认）；差别只在"设备用户在场"
     * 要不要再证明一次 —— 本流程内刚证明过就不再重复。
     */
    private fun onConfirmClicked() {
        if (preVerifiedByUnlock) {
            // ⚠️ 不是绕过 UV，而是结转**本次流程内已完成**的验证结论。
            AutofillLogger.d("PKC confirm: 结转解锁时的 UV，跳过生物识别直接创建")
            createPasskey()
            return
        }
        verifyUser()
    }

    private fun verifyUser() {
        val executor = ContextCompat.getMainExecutor(this)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = createPasskey()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = cancel()
        }
        val prompt = BiometricPrompt(this, executor, callback)
        biometricPrompt = prompt
        prompt.authenticate(promptInfo())
    }

    private fun promptInfo(): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.passkey_create_title))
            .setSubtitle(getString(R.string.passkey_create_biometric_title))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText(getString(R.string.action_cancel))
        }
        return builder.build()
    }

    private fun createPasskey() {
        val vaultId = selectedVaultId
        if (vaultId.isBlank()) {
            fail(CreateCredentialUnknownException("No vault selected"))
            return
        }
        // ★ 尊重 RP 的 `excludeCredentials`（#208）：本次请求的 rpId 下**已经有过**的凭证
        // 一律不再创建第二把 —— 规范（WebAuthn §6.3）要求此时中止并返回 InvalidStateError。
        //
        // ⚠️ 判定的凭证集合 = [loginCandidates]（活跃库里的登录条目）：通行密钥只挂在
        // 登录条目上，而本流程的写入目标也只有这一处 ⇒ 它就是"已有的全部"。
        // ⚠️ 在启动协程**之前**判定：`fail()` 要 `setResult` + `finish`，必须在主线程。
        val excluded = PasskeyExcludePolicy.excludedIds(requestJson)
        val conflict = PasskeyExcludePolicy.firstConflict(
            excluded = excluded,
            existing = loginCandidates.value.flatMap { it.fido2Credentials },
            rpId = rpId,
        )
        if (conflict != null) {
            AutofillLogger.d("PKC exclude hit: rpId=$rpId excluded=${excluded.size}")
            // ⚠️ 用自定义 type 而不是 UnknownException：语义是"已有凭证"，
            //   RP 能据此给用户"这站点已经注册过"的提示。消息里**不带** credentialId。
            //
            // ⚠️⚠️ type **必须**是 `androidx.credentials.TYPE_INVALID_STATE_ERROR`
            //   （= CredentialManager 侧 `InvalidStateError` 的规范类型串），**不能**自己造
            //   `"InvalidStateError"`（2026-10-30 修正）：
            //   GMS 按 type 字符串分派，裸串会落进"未知类型"⇒ 浏览器
            //   `navigator.credentials.create()` 拿到的 reject 原因不是规范的
            //   `InvalidStateError`，站点没法提示"已注册过"。
            //
            // ⚠️ 这个串**只能手写**：`InvalidStateError.Companion.TYPE_CREATE_PUBLIC_KEY_
            //   CREDENTIAL_INVALID_STATE_ERROR` 在 1.6.0 里是 **internal**（CI 实测
            //   `Cannot access ... it is internal`），库也没有 `CreateCredentialInvalidState
            //   Exception` 这个类（解包 aar 逐个核对过）⇒ 公开路径只有"custom type + 规范串"。
            //   ⇒ 别改成引用那个常量，会编译不过。
            fail(
                CreateCredentialCustomException(
                    INVALID_STATE_ERROR_TYPE,
                    "Credential already registered",
                ),
            )
            return
        }
        isCreating = true
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                // 2026-12-25：按 RP 的 pubKeyCredParams 协商曲线（默认 ES256）——
                // RP 声明了 ES384/ES512 才发；顺序按 RP 给定优先级。选择规则隔离在
                // [PasskeyCreateAlgorithm.negotiate] 纯函数里（可 JVM 单测）。
                val ecdsa = PasskeyCreateAlgorithm.negotiate(requestJson)
                val key = WebAuthn.generateKeyPair(algorithm = ecdsa)
                val cose = WebAuthn.encodeCose(key.publicX, key.publicY, ecdsa)
                val authData = WebAuthn.buildAuthenticatorData(
                    rpId = rpId,
                    userPresent = true,
                    userVerified = true,
                    counter = 0,
                    withAttested = true,
                    credentialId = key.credentialId,
                    cosePublicKey = cose,
                )
                val attObj = WebAuthn.buildNoneAttestationObject(authData)
                val json = JSONObject(requestJson)
                val challenge = decodeChallenge(json.getString("challenge"))
                // ⚠️ **注册侧必须始终自建真实 clientDataJSON（2026-09-12 根因修复）**
                //
                // 旧实现（2026-09-11）在浏览器流程回传 `ByteArray(0)` 占位符，依据是 Android
                // 官方文档那句 "set a placeholder value for clientDataJSON"。该句有**前置条件**
                // `If you retrieve an origin`——特指经 `CallingAppInfo.getOrigin(privilegedAllowlist)`
                // + 特权应用名单拿到 origin 的场景（Google Password Manager 走那条路）。
                // Vaultix 的 `CallingAppOrigin` 走「自证式读取」、**不用特权名单**，故不适用。
                //
                // 规范层面 RP 一定会解析 clientDataJSON **明文**逐项校验（W3C WebAuthn L2 §7.1）：
                //   - `C.type` 必须为 "webauthn.create"；
                //   - `C.challenge` 必须等于 base64url(options.challenge)；
                //   - `C.origin` 必须与 RP origin 匹配。
                // 空字节数组连 JSON 解析都过不了 → GitHub 报 "Security key authentication failed"。
                //
                // 浏览器流程与原生流程的**唯一差别**是 androidPackageName：
                // 浏览器那份 JSON 里没有该字段，写进去会让 RP 重算哈希时与浏览器签名不符
                // （Bastion 实测：Microsoft 登录失败）。注册流程 attestation = none，无签名，
                // 但字段仍需保持一致，避免调用方自行重算比对时失配。
                val clientDataBytes = WebAuthn.buildCreateClientDataJson(
                    challenge = challenge,
                    origin = origin,
                    androidPackageName = if (browserFlow) null else callerPackageName,
                )
                // 自检：仅日志诊断。浏览器流程下通常不相等，属预期（见 clientDataHash KDoc）。
                AutofillLogger.d(
                    "PK create clientDataJson type=webauthn.create origin=$origin " +
                        "cdjLen=${clientDataBytes.size} browserFlow=$browserFlow " +
                        "jsonMatchesBrowserHash=" +
                        "${WebAuthn.clientDataJsonMatchesHash(clientDataBytes, clientDataHash)}",
                )
                val userId = json.optJSONObject("user")?.optString("id")?.takeIf { it.isNotBlank() }
                // ★ 尊重 RP 的 `authenticatorSelection.residentKey`（#197）。
                // 旧实现硬编码 true —— 库里所有凭证都自称可发现，是**语义造假**而非崩溃，
                // 但会让条件发现流程列出 RP 明确声明为 discouraged 的凭证。
                val discoverable = PasskeyAuthenticatorSelection.isDiscoverable(requestJson)
                val cred = VaultFido2Credential(
                    credentialId = WebAuthn.base64Url(key.credentialId),
                    rpId = rpId,
                    rpName = rpName,
                    userName = userName,
                    userDisplayName = userDisplayName,
                    // ⚠️ #284：userHandle 是 KDBX 读侧的必填字段（`toCredential` 缺一即
                    //   返回 null）。WebAuthn 规范里 `user.id` 必填，但 RP 传空时不能让
                    //   整条凭证在 KDBX 里"存了却读不回来" ⇒ 用合法随机值兜底，
                    //   有真实值一律用真实值（别覆盖 RP 的记录）。
                    userHandle = userId ?: WebAuthn.randomUserHandle(),
                    keyAlgorithm = ecdsa.label,
                    keyType = "public-key",
                    keyCurve = PasskeyCreateAlgorithm.curveLabel(ecdsa),
                    keyValue = WebAuthn.base64Url(key.privateKeyPkcs8),
                    creationDate = Instant.now().toString(),
                    counter = 0,
                    discoverable = discoverable,
                )
                // ⚠️ selectedLoginId 是**可变 UI 状态**：判空后再读一次、用 `!!` 断言，
                //    两次读取之间隔着挂起点，`onToggleNewLogin` / `onLoginSelected` 完全可能
                //    已经把它置空 —— 真机上就是凭据创建流程里的一次 NPE（#291）。
                //    取一次局部快照：空值自然落到「新建」，非空分支由 Kotlin 智能转换保证。
                val targetLoginId = if (createNewLogin) null else selectedLoginId
                // 新建登录条目：按勾选的多个已解锁库逐库写入（各库独立副本，部分失败可见）；
                // 更新既有登录：主库那条 + 勾选库里的**同一条目**，追加同一把凭据（不新建条目）。
                val saveWarning = savePasskeyCredential(cred, targetLoginId, vaultId)
                // ⚠️ 四个必需入参一项都不能少：浏览器（Chromium）解析
                // `AuthenticatorAttestationResponse` 时会**必读** `publicKeyAlgorithm`，
                // 缺了就直接拒收整份响应（真机现场见 WebAuthn.buildCreateResponseJson 的 KDoc）。
                val responseJson = WebAuthn.buildCreateResponseJson(
                    credentialId = key.credentialId,
                    clientDataJson = clientDataBytes,
                    attestationObject = attObj,
                    authenticatorData = authData,
                    publicKeySpki = key.publicKeySpki,
                    algorithm = ecdsa.coseAlg,
                )
                withContext(Dispatchers.Main) {
                    if (saveWarning == null) {
                        finishWithResponse(responseJson)
                    } else {
                        // 至少一个库写入成功 ⇒ 凭据已创建：先让用户确认「部分库保存失败」，
                        // 点确认后再回传成功响应（不静默吞掉失败，也不把已创建的凭据说成失败）。
                        pendingResponseJson = responseJson
                        partialSaveWarning = saveWarning
                        isCreating = false
                    }
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    isCreating = false
                    fail(CreateCredentialUnknownException(it.message))
                }
            }
        }
    }

    private fun decodeChallenge(b64: String): ByteArray =
        runCatching {
            android.util.Base64.decode(
                b64,
                android.util.Base64.URL_SAFE
                    or android.util.Base64.NO_PADDING
                    or android.util.Base64.NO_WRAP,
            )
        }.getOrNull()
            ?: android.util.Base64.decode(b64, android.util.Base64.DEFAULT)

    /**
     * 落库通行密钥（两条路都支持多库，语义不同）：
     * - 选中既有登录条目（[targetLoginId] 非空）：主库那条 + 勾选库里的**同一条目**，
     *   各库追加**同一把**凭据（匹配不到 / 歧义的库不写，见 [PasskeyLoginMatch]）；
     * - 新建登录条目：按勾选的多个已解锁库逐库写入（每库一份独立副本，id 各自分配）。
     *
     * @return null = 全部成功；非空 = 部分库失败的可见提示（调用方先确认再回传响应）；
     *   所有目标库都失败时抛异常，按创建失败回传（不能把没存上的东西说成成功）。
     */
    private suspend fun savePasskeyCredential(
        cred: VaultFido2Credential,
        targetLoginId: String?,
        vaultId: String,
    ): String? {
        val report = if (targetLoginId != null) {
            appendToExistingLogins(cred, targetLoginId, vaultId)
        } else {
            createLoginInTargets(cred, vaultId)
        }
        if (report.succeeded.isEmpty()) {
            error("无库写入成功：" + multiVaultFailureMessage(applicationContext, report.failures()))
        }
        if (report.allSucceeded) return null
        return multiVaultPartialMessage(
            applicationContext,
            report.succeeded.map { it.vaultName },
            report.failures(),
        )
    }

    /**
     * 既有登录条目：把同一把凭据追加进主库那条 + 勾选库里匹配到的同一条目。
     *
     * ⚠️ 条目快照取不到时**直接失败**，绝不拿空凭据表去整体替换 ——
     * `updateFido2Credentials` 是整体替换语义，凭据表读空就等于抹掉该条目已有的通行密钥。
     */
    private suspend fun appendToExistingLogins(
        cred: VaultFido2Credential,
        targetLoginId: String,
        vaultId: String,
    ): MultiVaultWriteReport {
        val login = loginCandidates.value.firstOrNull { it.id == targetLoginId }
            ?: error("所选登录条目已不存在，未写入")
        val primary = PasskeyLoginWriteTarget(
            vaultId = vaultId,
            vaultName = vaultNameMap.value[vaultId].orEmpty(),
            item = login,
        )
        val targets = resolvePasskeyLoginTargets(
            primary = primary,
            peers = peerMatchesFor(login),
            selectedVaultIds = saveTargetIds,
        )
        return appendPasskeyToLogins(itemRepository, cred, targets)
    }

    /** 新建登录条目：按勾选的已解锁库逐库写入独立副本。 */
    private suspend fun createLoginInTargets(
        cred: VaultFido2Credential,
        vaultId: String,
    ): MultiVaultWriteReport {
        val item = VaultItem(
            id = "",
            title = rpName.ifBlank { rpId },
            username = userName,
            type = VaultItemType.Login,
            fido2Credentials = listOf(cred),
        )
        return writeItemToTargets(
            itemRepository = itemRepository,
            item = item,
            targetVaultIds = resolveSaveTargetIds(
                selected = saveTargetIds.ifEmpty { setOf(vaultId) },
                available = saveTargetVaults.value,
                fallbackVaultId = vaultId,
            ),
            formVaultId = vaultId,
            vaultNames = vaultNameMap.value,
            ensureTargetReady = { id -> io.vaultix.vaultix.ui.common.openSaveTargetIfNeeded(doorLocks, id) },
        )
    }

    /** 回传创建成功的响应并结束（普通成功与「部分库失败、用户确认后」共用同一出口）。 */
    private fun finishWithResponse(responseJson: String) {
        val resultIntent = Intent()
        PendingIntentHandler.setCreateCredentialResponse(
            resultIntent,
            CreatePublicKeyCredentialResponse(responseJson),
        )
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }

    /** 用户在部分保存失败提示框点了「完成」：清掉提示并回传已创建好的响应。 */
    private fun finishWithPendingResponse() {
        val json = pendingResponseJson ?: return
        partialSaveWarning = null
        pendingResponseJson = null
        finishWithResponse(json)
    }

    private fun fail(e: CreateCredentialException) {
        val resultIntent = Intent()
        PendingIntentHandler.setCreateCredentialException(resultIntent, e)
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }

    private fun cancel() {
        val resultIntent = Intent()
        PendingIntentHandler.setCreateCredentialException(
            resultIntent,
            CreateCredentialCancellationException("Cancelled"),
        )
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PasskeyCreateSheet(
    rpName: String,
    rpId: String,
    userName: String,
    vaults: List<Pair<String, String>>,
    vaultName: String,
    onVaultSelected: (String) -> Unit,
    logins: List<VaultItem>,
    selectedLoginId: String?,
    onLoginSelected: (String) -> Unit,
    createNewLogin: Boolean,
    onToggleNewLogin: (Boolean) -> Unit,
    /** 「保存到库」多选状态（单库时不显示）：新建=各库独立副本，既有条目=各库同一条目。 */
    saveTargets: SaveTargetSelectionState,
    /** 其它已解锁库对当前所选登录条目的匹配结果（新建登录时为空表）。 */
    peers: List<PeerLoginMatch>,
    isCreating: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    var vaultExpanded by remember { mutableStateOf(false) }
    var loginExpanded by remember { mutableStateOf(false) }
    // 条目搜索关键字（2026-09-21 新增：用户反馈「还得自己滑动查找，有点费力」）。
    var loginQuery by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xl),
        ) {
            Column(
                modifier = Modifier
                    .padding(Spacing.xl)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Text(
                    text = stringResource(R.string.passkey_create_for, rpName.ifBlank { rpId }),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (userName.isNotBlank()) Text(text = userName, style = MaterialTheme.typography.bodyMedium)

                if (vaults.size > 1) {
                    ExposedDropdownMenuBox(expanded = vaultExpanded, onExpandedChange = { vaultExpanded = it }) {
                        OutlinedTextField(
                            value = vaultName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.passkey_select_vault)) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = vaultExpanded, onDismissRequest = { vaultExpanded = false }) {
                            vaults.forEach { (id, name) ->
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = { onVaultSelected(id); vaultExpanded = false },
                                )
                            }
                        }
                    }
                }

                if (!createNewLogin) {
                    // ⚠️ 2026-09-21：由「只读下拉」改为「可搜索下拉」。
                    // 列表已由调用方按 RP 同站匹配重排（匹配项在最前）**并预选**，
                    // 这里再叠一层关键字过滤 ⇒ 库大时也能一步定位，不必滑动翻找。
                    val query = loginQuery.trim()
                    val filtered = if (query.isBlank()) {
                        logins
                    } else {
                        logins.filter {
                            it.title.contains(query, ignoreCase = true) ||
                                it.username.contains(query, ignoreCase = true)
                        }
                    }
                    ExposedDropdownMenuBox(expanded = loginExpanded, onExpandedChange = { loginExpanded = it }) {
                        OutlinedTextField(
                            // 展开时显示关键字（可编辑），收起时回显当前选择：一个控件兼作
                            // 「搜索框」与「已选值展示」，避免在窄对话框里再挤一行。
                            value = if (loginExpanded) {
                                loginQuery
                            } else {
                                logins.firstOrNull { it.id == selectedLoginId }
                                    ?.let { it.title.ifBlank { it.username } }
                                    .orEmpty()
                            },
                            onValueChange = { loginQuery = it; loginExpanded = true },
                            singleLine = true,
                            label = { Text(stringResource(R.string.passkey_create_choose_login)) },
                            placeholder = { Text(stringResource(R.string.items_search_hint)) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = loginExpanded, onDismissRequest = {
                            loginExpanded = false
                            loginQuery = ""
                        }) {
                            if (filtered.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.items_search_empty)) },
                                    onClick = {},
                                    enabled = false,
                                )
                            }
                            filtered.forEach { login ->
                                DropdownMenuItem(
                                    text = { Text(login.title.ifBlank { login.username }) },
                                    onClick = {
                                        onLoginSelected(login.id)
                                        loginExpanded = false
                                        loginQuery = ""
                                    },
                                )
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = createNewLogin, onCheckedChange = onToggleNewLogin)
                    Text(text = stringResource(R.string.passkey_create_new_login))
                }

                // 多库保存：新建登录 ⇒ 每库一份独立副本；选中既有条目 ⇒ 每库的同一条目追加同一把密钥。
                if (createNewLogin) {
                    SaveTargetSection(
                        targets = saveTargets.targets,
                        selectedIds = saveTargets.selectedIds,
                        onSelectionChange = saveTargets.onSelectionChange,
                    )
                } else {
                    PasskeyPeerTargetSection(saveTargets = saveTargets, peers = peers)
                }

                Button(onClick = onConfirm, enabled = !isCreating, modifier = Modifier.fillMaxWidth()) {
                    Text(text = stringResource(R.string.passkey_create_confirm))
                }
                TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        }
    }
}
