package io.vaultix.vaultix.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.data.repository.LegacyQuickUnlockCleanup
import io.vaultix.data.repository.LocalUnlockEnrollment
import io.vaultix.datastore.GlassPreferences
import io.vaultix.datastore.VaultTimeout
import io.vaultix.datastore.VaultTimeoutPreferences
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.datastore.VaultixPreferencesDefaults
import io.vaultix.domain.KdbxSyncRepository
import io.vaultix.domain.UnlockRecoveryRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.security.AutoLockController
import io.vaultix.vaultix.session.ActiveVaultStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import io.vaultix.vaultix.ui.items.ItemsCardDisplayMode
import io.vaultix.vaultix.ui.items.ItemsGroupMode
import io.vaultix.vaultix.ui.items.ItemsSiteMatchMode
import io.vaultix.vaultix.ui.items.encodeGroupModeStorage
import io.vaultix.vaultix.ui.items.siteMatchModeFromGroupStorage
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** 乐观开关写入的兜底超时：DataStore 一般几十毫秒，3 秒还没回流就按失败处理。 */

/**
 * 设置页（最小版）。偏好值全部来自 [VaultixPreferences]（DataStore，非敏感），
 * 保存即实时生效（主题 / 防截屏由 MainActivity 收集，锁定由 AutoLockController
 * 收集，剪贴板清除由详情页收集）。
 */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModel @Inject constructor(
    private val preferences: VaultixPreferences,
    /**
     * 自动锁定档位（全局默认 + 每库覆盖）。
     *
     * ⚠️ 2026-09-30 从 [VaultixPreferences] 抽出后**单独注入**：那组 11 个函数曾把
     * `VaultixPreferences` 顶到 detekt 的 40 上限之上（见 [VaultTimeoutPreferences] 的 KDoc）。
     * 本页只需要「全局默认」这一件事，别再把它并回 `preferences`。
     */
    private val vaultTimeoutPrefs: VaultTimeoutPreferences,
    /** 玻璃材质扩展偏好（顶部模糊，独立成类不顶 `VaultixPreferences` 函数上限）。 */
    private val glassPreferences: GlassPreferences,
    private val vaultRepository: VaultRepository,
    private val autoLockController: AutoLockController,
    private val activeVaultStore: ActiveVaultStore,
    /**
     * 快速解锁（生物识别）登记备料器。
     *
     * ⚠️ 注入具体实现而非 `VaultRepository` 的接口方法：多库备料入口故意**不在**
     * [VaultRepository] 上，否则 `VaultRepositoryImpl` 会突破 detekt `TooManyFunctions`
     * 的 40 上限（它本就顶格）。详见 [QuickUnlockController] 的 KDoc。
     */
    private val localUnlockEnrollment: LocalUnlockEnrollment,
    /**
     * KDBX 网盘同步（逐库「同步」动作要用）。
     *
     * ⚠️ 与 [vaultRepository] 分开注入：两者的仲裁语义根本不同
     * （服务端 revision 仲裁 vs 条件写 + 用户拍板），见 [VaultActionsController]。
     */
    private val kdbxSyncRepository: KdbxSyncRepository,
    /**
     * 旧「每库信封」模型残留的检测与清理（房子化批次 2）。
     *
     * ⚠️ 注入到 [QuickUnlockController] 而不是在这里直接用：清理时机由**那次登记会话
     * 的结果**决定（只有新体系真站起来才清），本 ViewModel 拿不到那个时机。
     */
    private val legacyQuickUnlockCleanup: LegacyQuickUnlockCleanup,
    /**
     * 快速解锁失效善后（批次 4，定稿 §6）。
     *
     * ⚠️ 注入到 [QuickUnlockController] 而不是在这里直接用：本轮的唯一用途是读
     * 「指纹门锁待重装」标记来渲染副标题，那是控制器状态组装的一部分。
     */
    private val unlockRecovery: UnlockRecoveryRepository,
    /** Bitwarden 同步编排器：逐库「移除 / 退出」后清运行时状态（见 VaultActionsController）。 */
    private val bitwardenSync: io.vaultix.data.repository.BitwardenSyncOrchestrator,
) : ViewModel() {
    data class UiState(
        val clipboardClearMs: Long = 30_000L,
        /**
         * 动态取色 / 防截屏。
         *
         * ⚠️ **可空，null = 偏好还没从磁盘读出来**（`.ai/ISSUES.md` #84「三种空」）。
         * 为什么不能给个默认布尔值顶上：这两个值驱动的是**开关**，而默认值
         * （true）只是「键不存在时的兜底」，不是用户的设置 —— 拿它渲染第一帧，
         * 用户会看到开关**先开后关**（2026-09-14 真机报告：进 App 后立刻点设置，
         * 防截屏从开启突然变成关闭）。「不确定」必须与「是/否」区分开。
         */
        val dynamicColor: Boolean? = null,
        val screenSecurity: Boolean? = null,
    )

    /**
     * **全局默认**档位（设置首页「自动锁定」行）。
     *
     * ⚠️ 可空、初值 `null` = 「偏好还没从磁盘读出来」——与 [UiState] 那段契约同一条：
     * 拿 [VaultTimeout.DEFAULT] 顶上会让副标题**先显示一个假答案再跳**。
     * 渲染侧拿到 null 就不给这一行副标题。
     *
     * ★ 2026-09-30 晚：**每库覆盖的 UI 入口已按用户要求移除**（原话「感觉冗余了」），
     * 所以本 ViewModel 不再暴露逐库档位（`vaultTimeouts` / `setVaultTimeout(vaultId,…)` /
     * `clearVaultTimeoutOverride` 都已删）。档位现在是**单一来源**：所有库跟随这一个值。
     * 逐库覆盖的**数据层仍保留**（见 `VaultTimeoutPreferences.vaultTimeoutOverride` 的 KDoc：
     * 既有数据要能被正确解读、清理迁移要用、单测钉住回退顺序），只是没有 UI 能写它。
     */
    val globalVaultTimeout: StateFlow<VaultTimeout?> = vaultTimeoutPrefs.globalVaultTimeout()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    /**
     * 「从不」档的**界面门禁**（2026-10-30，默认 `true`）。
     *
     * `true` = 档位选「从不」时，熄屏 / 冷启动恢复后进入 App 仍要一次指纹；
     * `false` = 完全免验证（旧行为）。
     *
     * ⚠️ 它**不是**"自动锁定"的替代品，也不是新的档位：档位管「密钥要不要清」，
     * 本开关只管「界面要不要挡」。自动填充在两种取值下都直通
     * （用户原话「填充并不会受影响」）。
     */
    /**
     * 乐观写入的暂存值。
     *
     * 落盘是 `writeScope.launch` 的异步活儿，而 `Switch` 是**受控组件**：
     * 写入完成前 `checked` 还是旧值，thumb 会先回弹一次再滑回来 —— 用户看到的
     * 「从开到关闪一下才停下来」有一半来自这里。点下时先发新值，落盘回流后再撤。
     */
    /**
     * **开发者设置：熄屏 / 进程重建是否仍要求验证**（2026-10-30；仅 debug 构建有入口）。
     *
     * `true` = **保持不锁**（开发用）：`OnAppRestart` 档退化成 `Never`；
     * `false`（默认）= 与正式版一致：清掉后台或熄屏回来后要指纹/主密码。
     *
     * ⚠️ 语义与偏好键同向（`dev_relax_screen_lock_v2`）。翻正之前它是反的，结果
     * UI 再取反一次、两个负号抵消，开关**怎么点都不动**（#213）。
     *
     * ⚠️ 可空、初值 `null` = 还没读出来 —— 与 [UiState] 那段契约同一条，
     * 消费侧（`SettingsSwitch`）拿到 null 时**不猜**状态。
     */
    val devRelaxScreenLock: StateFlow<Boolean?> = preferences.devRelaxScreenLock
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    init {
        // ★ 2026-09-30 一次性迁移：清掉「D3 那版 UI（档位每库一份）」留下的覆盖键。
        //
        // 为什么放在这里而不是 Application 启动钩子：这是**幂等**且**不改变行为**的
        // 清理（那些键的值与全局相同），晚跑没有代价；而它要纠正的那个症状
        // （「改了全局、库纹丝不动」）恰好只在本 ViewModel 名下发生
        // —— 全局行与覆盖对话框都在这一页。
        // 门控键（`vault_timeout_scope_v2`）保证只跑一次：此后用户**有意**
        // 在 ⋮ 里建立的覆盖不会被清掉。
        viewModelScope.launch { vaultTimeoutPrefs.purgeLegacyPerVaultTimeoutsOnce() }
    }

    val state: StateFlow<UiState> = combine(
        preferences.clipboardClearMs,
        preferences.dynamicColor,
        preferences.screenSecurity,
    ) { clearMs, dynamic, secure ->
        UiState(
            clipboardClearMs = clearMs,
            dynamicColor = dynamic,
            screenSecurity = secure,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UiState(),
    )

    /** 主题模式原始值（system / light / dark；UI 侧用 ThemeMode.from 解析显示与回传）。 */
    val themeMode: StateFlow<String> = preferences.themeMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = VaultixPreferencesDefaults.THEME_MODE,
        )

    /**
     * 主题色档位原始值（blue / teal / slate / indigo）。
     * UI 侧用 [io.vaultix.vaultix.ui.theme.VaultixAccentPalette.from] 解析，未知值回退蓝档。
     */
    val accentPalette: StateFlow<String> = preferences.accentPalette
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = VaultixPreferencesDefaults.ACCENT_PALETTE,
        )

    // ---- 布尔型设置项：**一律是 `Boolean?`，初值 `null`** ----------------------
    //
    // 下面这一组（OLED 纯黑 / 各类开关）的 `Boolean?` 不是可选用法，是**契约**：
    //
    //   null  = 「偏好还没从磁盘读出来」（.ai/ISSUES.md #84「三种空」）
    //   true  = 明确的"开"
    //   false = 明确的"关"
    //
    // ⚠️ **不要把 `initialValue` 改回 `true`/`false`**。那等于替用户先答一次题：
    //   冷启动后快速进设置页，开关会从"假值"跳到"真值"，看上去像在闪烁
    //   （2026-09-16 真机报告，动态取色开关）。反方向（`?: true`）同样错，
    //   那正是 2026-09-14「防截屏先开后关」的成因。**两个方向都试过，都错**：
    //   问题不在默认值取什么，而在**不该在不知道的时候给答案**。
    //
    // 渲染侧由 `SettingsSwitch(value: Boolean?)` 接住：拿到 null 就用同尺寸占位撑住
    // 布局（且占位仍可点，避免点击被吞 —— 见该组件 KDoc）。
    // 因此**新加开关时初值一律写 `null`**，别写具体值。

    /** OLED 纯黑（深色模式 surface/background 纯黑）。 */
    val oledPureBlack: StateFlow<Boolean?> = preferences.oledPureBlack
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    /** 底栏液态玻璃（半透明 + 实时模糊）。 */
    val liquidGlassDock: StateFlow<Boolean?> = preferences.liquidGlassDock
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    /** 回收站自动清理档位（天；0 = 不自动清空），与回收站页顶栏入口共用同一偏好。 */
    val trashAutoDeleteDays: StateFlow<Int> = preferences.trashAutoDeleteDays
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = VaultixPreferencesDefaults.TRASH_AUTO_DELETE_DAYS,
        )

    /**
     * 详情页**备注**默认是否遮罩（A5，2026-12-23）。
     *
     * ⚠️ 与同类开关一致用 `Boolean?`、初值 `null`（偏好未读出时不替用户猜状态，
     *    见本类上方「布尔型设置项」契约与 `SettingsSwitch` 的 KDoc）。
     */
    val maskNotes: StateFlow<Boolean?> = preferences.maskNotes
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    /** 自动填充保存提示（登录成功后询问保存 / 更新凭据，默认开）。 */
    val autofillSavePrompt: StateFlow<Boolean?> = preferences.autofillSavePrompt
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun setAutofillSavePrompt(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutofillSavePrompt(enabled) }
    }

    /**
     * 检查更新时用**国内加速镜像**打开下载页（默认关）。
     *
     * ⚠️ 与其它开关一样初值取 `null`（=「偏好还没读出来」），**不要**写 `false` ——
     * 否则对话框里的开关会先按"关"渲染一帧，再从磁盘读到的真值跳一下（见本类顶部
     * 那段「布尔型设置项一律 `Boolean?`、初值 `null`」的契约说明）。
     *
     * 语义边界见 [io.vaultix.datastore.VaultixPreferences.updateUseMirror]：
     * 只影响「前往下载」打开的地址，不改 `api.github.com` 的检查请求。
     */
    val updateUseMirror: StateFlow<Boolean?> = preferences.updateUseMirror
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun setUpdateUseMirror(enabled: Boolean) {
        viewModelScope.launch { preferences.setUpdateUseMirror(enabled) }
    }

    /** 自动填充后自动复制验证码（条目带 TOTP 而页面没有验证码框时）。 */
    val autoCopyTotp: StateFlow<Boolean?> = preferences.autoCopyTotp
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun setAutoCopyTotp(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoCopyTotp(enabled) }
    }

    /**
     * 验证码**临期**（剩余 ≤ 警示阈值）时，复制的是**下一个**码（2026-09-21 新增开关）。
     *
     * ⚠️ 语义是「你点复制的那一刻给哪个码」，**不是**定时器自动写剪贴板
     * （参考实现 Bastion 也是如此：其 `codeToCopy` 只决定"复制哪一个"）。
     * 默认 `true` = 保持既有行为（该行为 2026-09-18 就在验证码页里了），
     * 加开关只为让用户能关掉，不静默改变已有观感。
     */
    val totpCopyNextOnExpiring: StateFlow<Boolean?> = preferences.totpCopyNextOnExpiring
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun setTotpCopyNextOnExpiring(enabled: Boolean) {
        viewModelScope.launch { preferences.setTotpCopyNextOnExpiring(enabled) }
    }

    /** 域匹配：允许基域 / 子域名命中（默认开，对齐 Bitwarden）。 */
    val autofillBaseDomainMatch: StateFlow<Boolean?> = preferences.autofillBaseDomainMatch
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun setAutofillBaseDomainMatch(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutofillBaseDomainMatch(enabled) }
    }

    /** 域匹配：仅精确域（默认关）。关掉「严格匹配」是浏览器填不出来时的首选排查动作。 */
    val autofillExactDomainOnly: StateFlow<Boolean?> = preferences.autofillExactDomainOnly
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun setAutofillExactDomainOnly(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutofillExactDomainOnly(enabled) }
    }

    /**
     * 「填充辅助」（对齐 Bitwarden 自动填充设置页的 `FillAssistSwitch`，默认开）。
     *
     * 关掉后不再按站点规则覆盖启发式识别；规则表缓存仍保留（下次打开立即生效，
     * 不必等 6 小时节流）。
     */
    val fillAssistEnabled: StateFlow<Boolean?> = preferences.fillAssistEnabled
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun setFillAssistEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setFillAssistEnabled(enabled) }
    }

    // ---- 条目列表显示选项（与密码 Tab 的「显示选项」弹层共用同一份偏好）----

    /** 分组方式（不分组 / 类型 / 文件夹 / 首字母）。 */
    val itemsGroupMode: StateFlow<ItemsGroupMode> = preferences.itemsGroupMode
        .map(ItemsGroupMode::from)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ItemsGroupMode.None,
        )

    fun setItemsGroupMode(mode: ItemsGroupMode) {
        val encoded = encodeGroupModeStorage(mode, itemsSiteMatchMode.value)
        viewModelScope.launch { preferences.setItemsGroupMode(encoded) }
    }

    /** 网站归并口径（宽松主域名 / 严格同域名；随 `items_group_mode` 的 `_strict` 后缀持久化）。 */
    val itemsSiteMatchMode: StateFlow<ItemsSiteMatchMode> = preferences.itemsGroupMode
        .map(::siteMatchModeFromGroupStorage)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ItemsSiteMatchMode.Relaxed,
        )

    fun setItemsSiteMatchMode(mode: ItemsSiteMatchMode) {
        val encoded = encodeGroupModeStorage(itemsGroupMode.value, mode)
        viewModelScope.launch { preferences.setItemsGroupMode(encoded) }
    }

    /** 卡片信息密度（全部 / 标题+用户名 / 仅标题）。 */
    val itemsCardDisplayMode: StateFlow<ItemsCardDisplayMode> = preferences.itemsCardDisplayMode
        .map(ItemsCardDisplayMode::from)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ItemsCardDisplayMode.All,
        )

    fun setItemsCardDisplayMode(mode: ItemsCardDisplayMode) {
        viewModelScope.launch { preferences.setItemsCardDisplayMode(mode.storageKey) }
    }

    /** 卡片是否显示左侧图标。 */
    val itemsShowIcon: StateFlow<Boolean?> = preferences.itemsShowIcon
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun setItemsShowIcon(enabled: Boolean) {
        viewModelScope.launch { preferences.setItemsShowIcon(enabled) }
    }

    /** 详情页备注默认是否遮罩（见 [maskNotes]；入参不取反）。 */
    fun setMaskNotes(enabled: Boolean) {
        viewModelScope.launch { preferences.setMaskNotes(enabled) }
    }

    /**
     * **当前活跃库**（null = 全锁）。
     *
     * Vaultix 是「单活跃库」语义（Docs/progress/main-shell-migration.md §0）：主界面 Tab、
     * autofill 候选、Credential Provider 候选、保存回写目标**全部**只认这一项。
     * 设置页是它唯一的对外切换入口。
     */
    val activeVault: StateFlow<VaultSummary?> = combine(
        activeVaultStore.activeVaultId,
        vaultRepository.observeVaults(),
    ) { id, vaults -> vaults.firstOrNull { it.id == id } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    /**
     * 可**切换**目标 = 已解锁的库 ∪ 当前默认库。
     *
     * ⚠️ 2026-09-14（`.ai/decisions/库选择与快速解锁-逻辑定稿.md` §7 任务 2 / issue #96）：
     * 原先**只列已解锁库** ⇒ 未解锁的 KDBX 根本不在列表里，用户「看不到我的库」，
     * 以为库丢了。现在把全部库都列出来（见 [allVaults]），由 UI 对未解锁项标注
     * 「未解锁，点击输入密码」并跳解锁页 —— 「找得到」优先于「点得动」。
     */
    val switchableVaults: StateFlow<List<VaultSummary>> = vaultRepository.observeVaults()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    /**
     * **默认库**（冷启动先开哪个；null = 未设置 → 退回「`createdAt` 最早」的既有逻辑）。
     *
     * ⚠️ 与 [activeVault] 是两个概念：活跃库是「本次会话在看谁」（切库即变），
     * 默认库是「下次冷启动先开谁」（**只在本页明确修改时才变**）。
     * 二者写入点分离见 `ActiveVaultStore` 的类注释。
     */
    val defaultVault: StateFlow<VaultSummary?> = combine(
        preferences.defaultVaultId,
        vaultRepository.observeVaults(),
    ) { id, vaults -> vaults.firstOrNull { it.id == id } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    /**
     * 切换活跃库：主界面 Tab / autofill / CP 三处**同时**生效（单一活跃库语义）。
     *
     * ⚠️ **不写默认库** —— 临时切库不该改掉冷启动默认库（见 `ActiveVaultStore.select`）。
     */
    fun selectVault(vaultId: String) = activeVaultStore.select(vaultId)

    /**
     * 设某库为**默认库**（「冷启动先开这个」）。
     *
     * 同时把活跃库切过去：用户点这一项时意图就是「以后开这个」，若只改默认库而不切，
     * 界面上会立刻出现「活跃库 A、默认库 B」的不一致观感，用户无法判断哪句话算数。
     */
    fun setDefaultVault(vaultId: String) {
        activeVaultStore.select(vaultId)
        activeVaultStore.setDefault(vaultId)
    }

    /**
     * 只改默认启动库、不切当前活跃库（2026-12-28 用户拍板「设默认避免切来切去」）。
     * 与 [setDefaultVault] 区分：摘要在内嵌选默认 / 切库抽屉里用纯默认写口。
     */
    fun setDefaultOnly(vaultId: String) {
        activeVaultStore.setDefault(vaultId)
    }

    /**
     * 写**全局默认**档位（设置页「自动锁定」行）—— 所有库随之生效。
     *
     * ⚠️ 不触碰任何库的覆盖键：用户在某库 ⋮ 里显式指定过的档位**不受影响**
     * （这正是「全局默认 + 每库可覆盖」的意思）。
     */
    fun setGlobalVaultTimeout(timeout: VaultTimeout) {
        viewModelScope.launch { vaultTimeoutPrefs.setGlobalVaultTimeout(timeout) }
    }

    /** 「从不」档「进入 App 时仍需验证」开关（界面门禁，不影响自动填充；三态读取不拿默认值冒充）。 */
    val autoViewGateOnNever: StateFlow<Boolean?> = vaultTimeoutPrefs.autoViewGateOnNever
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun setAutoViewGateOnNever(enabled: Boolean) {
        vaultTimeoutPrefs.writeAutoViewGateOnNever = enabled
    }

    /**
     *
     * `SettingsSwitch` 回调传入的已经是新值。在调用点再取反一次会接成
     * `f(!x) = x` 的恒等映射 —— 症状是"开关永远不动"（`.ai/ISSUES.md` #213）。
     */
    fun setClipboardClearMs(ms: Long) {
        viewModelScope.launch { preferences.setClipboardClearMs(ms) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferences.setDynamicColor(enabled) }
    }

    fun setScreenSecurity(enabled: Boolean) {
        viewModelScope.launch { preferences.setScreenSecurity(enabled) }
    }

    /**
     * 开发者设置：熄屏 / 进程重建后是否**保持不锁**（见 [devRelaxScreenLock]）。
     *
     * ⚠️ **入参语义与 [devRelaxScreenLock] 的值完全一致**，不做任何取反：
     * `true` = 不锁。UI 侧直接 `onCheckedChange = viewModel::setDevRelaxScreenLock`。
     * 一旦在调用点写成 `setDevRelaxScreenLock(!it)`，就会与 `Switch` 内部
     * "传进来的已经是 `!checked`"再抵消一次 ⇒ 写回旧值、开关纹丝不动（#213）。
     *
     * ⚠️ 写口是 `VaultixPreferences` 上的一个 write-only **属性** `writeDevRelaxScreenLock`
     * （`@set:JvmName("setDevRelaxScreenLock")`，它的 Java 侧名字才是 `set…`），
     * 不是 `suspend fun` —— 那个类已顶格 40 个函数，见那边的 KDoc。所以这里**不需要**
     * `viewModelScope.launch`：写入自带应用级 scope，且本键只影响"下次锁不锁"。
     *
     * ⚠️ Kotlin 的 property setter 名字**永远不参与**成员解析：`@set:JvmName` 只影响
     * JVM 方法名（给 Java 调用方与反射看）。从 Kotlin 里写必须用**属性本身的名字**
     * （`writeDevRelaxScreenLock = …`）—— 写成 `setDevRelaxScreenLock = …` 会
     * `Unresolved reference`（CI 实测过）。
     */
    fun setDevRelaxScreenLock(enabled: Boolean) {
        preferences.writeDevRelaxScreenLock = enabled
    }

    /** 主题模式（system / light / dark），MainActivity 收集后实时切换。 */
    fun setThemeMode(mode: String) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    /** 主题色档位（blue / teal / slate / indigo），MainActivity 收集后实时切换。 */
    fun setAccentPalette(raw: String) {
        viewModelScope.launch { preferences.setAccentPalette(raw) }
    }

    /** OLED 纯黑开关。 */
    fun setOledPureBlack(enabled: Boolean) {
        viewModelScope.launch { preferences.setOledPureBlack(enabled) }
    }

    /** 底栏液态玻璃开关。 */
    fun setLiquidGlassDock(enabled: Boolean) {
        viewModelScope.launch { preferences.setLiquidGlassDock(enabled) }
    }

    /** 顶部模糊（三态：null = 未读出，见 [topBarBlur] KDoc）。 */
    val topBarBlur: StateFlow<Boolean?> = glassPreferences.topBarBlur
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    /** 写顶部模糊开关。 */
    fun setTopBarBlur(enabled: Boolean) {
        viewModelScope.launch { glassPreferences.setTopBarBlur(enabled) }
    }

    /** App 液态玻璃叠加属性（三态：null = 未读出；与荣耀属性互斥，全关时底栏为磨砂）。 */
    val liquidGlassOverlay: StateFlow<Boolean?> = glassPreferences.liquidGlassOverlay
        .map<Boolean, Boolean?> { it }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    /** 荣耀液态玻璃叠加属性（三态：null = 未读出；与 App 属性互斥）。 */
    val honorGlassOverlay: StateFlow<Boolean?> = glassPreferences.honorGlassOverlay
        .map<Boolean, Boolean?> { it }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    fun setLiquidGlassOverlay(enabled: Boolean) {
        viewModelScope.launch { glassPreferences.setLiquidGlassOverlay(enabled) }
    }

    fun setHonorGlassOverlay(enabled: Boolean) {
        viewModelScope.launch { glassPreferences.setHonorGlassOverlay(enabled) }
    }

    /** 厂商无缝过渡动画开关（三态：null = 未读出；默认 false 关闭，2026-12-30 路线 S1）。 */
    val sharedViewTransition: StateFlow<Boolean?> =
        preferences.sharedViewTransitionEnabled
            .map<Boolean, Boolean?> { it }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = null,
            )

    /** 写厂商无缝过渡动画开关（写口为非 suspend 属性 setter，内部应用级 scope 落盘）。 */
    fun setSharedViewTransition(enabled: Boolean) {
        preferences.writeSharedViewTransitionEnabled = enabled
    }

    /** 回收站自动清理档位（天；0 = 不自动清空）。 */
    fun setTrashAutoDeleteDays(days: Int) {
        viewModelScope.launch { preferences.setTrashAutoDeleteDays(days) }
    }

    // ---- 快速解锁（能力级：两个开关 + 统一生效范围）----

    /**
     * 「快速解锁」设置交互（2026-09-16 从「每库三选一」重构为**能力级**）。
     *
     * 本类是**唯一**的快速解锁设置入口：指纹与 PIN 两个**并列**开关 + 一份统一生效范围。
     *
     * ⚠️ 旧的单库入口（`startQuickUnlockEnroll` / `confirmKdbxPassword` / `enrollWithCipher`）
     * 与那两个控制器（`BiometricEnrollController` / `PinSettingsController`）**已删除**：
     * 它们各自演化出了重复实现（`VaultListViewModel` 里甚至复制了一份），
     * 收敛到一处才能避免"只修好一边"。
     */
    val quickUnlock: QuickUnlockController by lazy {
        QuickUnlockController(
            vaultRepository = vaultRepository,
            enrollment = localUnlockEnrollment,
            preferences = preferences,
            cleanup = legacyQuickUnlockCleanup,
            // 失效善后（批次 4）：本轮只用来读「指纹门锁待重装」标记。
            recovery = unlockRecovery,
            scope = viewModelScope,
        )
    }

    /** 立即锁定全部库：AutoLockController 会自增锁定代次，导航壳自动回库列表。 */
    fun lockAllNow() = autoLockController.lockAllNow()

    /**
     * **逐库动作**（锁定 / 同步 / 退出 / 移除）—— 2026-09-18 取代全局「退出数据库」。
     *
     * ★ 为什么删掉全局「退出数据库」（定稿 §11.10）：它是**全局**动作、**范围不可见**，
     * 误点一次用户就以为数据丢了。改成逐库之后，范围就写在被点的那一行上，
     * 不可能再误伤别的库；「退出 / 移除」也只在**有退出这回事**的库上出现。
     */
    val vaultActions: VaultActionsController by lazy {
        VaultActionsController(
            vaultRepository = vaultRepository,
            kdbxSyncRepository = kdbxSyncRepository,
            scope = viewModelScope,
            bitwardenSync = bitwardenSync,
        )
    }

    companion object {
        /** 剪贴板清除候选（ms）：0 = 关闭。默认 30s 与详情页一致。 */
        val CLIPBOARD_PRESETS_MS: List<Long> = listOf(0L, 10_000L, 30_000L, 60_000L, 300_000L)
    }
}
