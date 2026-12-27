package io.vaultix.vaultix.ui.unlock

import android.content.Context
import io.vaultix.common.logging.VaultixLog
import io.vaultix.common.logging.redact
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.FingerprintUnlockFailureReason
import io.vaultix.domain.PIN_MIN_LENGTH
import io.vaultix.domain.PinUnlockOutcome
import io.vaultix.domain.RoomResealOutcome
import io.vaultix.domain.RoomResealRepository
import io.vaultix.domain.RoomUnlockOutcome
import io.vaultix.domain.UnlockRecoveryRepository
import io.vaultix.domain.UnlockResult
import io.vaultix.domain.VaultRepository
import io.vaultix.domain.EnsureVaultUnlockOutcome
import io.vaultix.domain.HouseDoorLockRepository
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.TwoFactorProvider
import io.vaultix.vaultix.ui.error.UnlockUiError
import io.vaultix.vaultix.ui.error.toUnlockUiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import javax.inject.Inject

/**
 * 解锁页（Docs/08 S6）：主密码 →（若 2FA）验证码步骤 → 解锁。
 *
 * 2FA 期间主密码保留在内存（完成/放弃即清）；库信息从
 * [VaultRepository.observeVaults] 按 vaultId 取。
 *
 * 两条**语义完全不同**的路径（`.ai/ISSUES.md` #60）：
 * | 来源 | 状态 | 页面内容 | 恢复成本 |
 * |---|---|---|---|
 * | 真锁（超时 / 冷启动 / 退出数据库）| `doorPane` = false | 主密码（+2FA）+ 生物识别 | 联网重登 |
 * | 查看层锁（主页锁按钮）| `doorPane` = true | **只有生物识别** | 一次认证 |
 *
 * ⚠️ 查看层锁分支**绝不能**渲染主密码 / 2FA 区块：那会让用户以为密钥被清了，
 * 而实际上密钥就在内存里 —— 用户原话「填充时解锁完还要再验证一次，逻辑太稀烂」。
 */
@HiltViewModel
class UnlockViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val vaultRepository: VaultRepository,
    /**
     * 指纹门锁失效后的善后（批次 4，定稿 §6）。
     *
     * 解锁页是**用户主动解锁**的入口 —— 只有这里有 UI 能如实呈现
     * 「指纹锁需要重新启用 / 已关闭」并给出下一步，故失效矩阵接在这个调用点。
     * `AutofillActivity` 的自动填充路径不接（没有可呈现的界面，降级留给这里）。
     */
    private val unlockRecovery: UnlockRecoveryRepository,
    /**
     * 房间信封重包（批次 4，定稿 §6 目标 3）：某库主密码变更后，把它的信封
     * 用刚输的密码重包一遍，让快速解锁自此自愈（否则每周都要重输主密码）。
     */
    private val roomReseal: RoomResealRepository,
    /**
     * 生效范围（`house_room::` 的镜像）。
     *
     * ⚠️ 为**解锁提速**而注入（2026-09-29）：候选库筛选需要「哪些库在快速解锁
     * 范围内」这一个事实，而它就在偏好里（DataStore，**零 Keystore**）。
     * 旧实现绕道 `VaultRepository.fingerprintQuickUnlockAvailable(id)` ——
     * 快速解锁判定走轻量全局状态流，不逐库过 Keystore。
     */
    private val preferences: VaultixPreferences,
    /**
     * 只用来把**我们自己写的**文案（[LocalUnlockMessage] 里的资源 id）解析成一句话。
     *
     * ⚠️ 为什么不把文案从 ViewModel 挪到 Composable：解锁失败的原因要经
     * `UnlockUiError.Unknown(message)` 往上抛，而 `Unknown` 携带的是 `String?`
     * （它有前缀「出错了：」的语义，见 `ErrorText.kt`）。改成携带资源 id 会牵动
     * 整个 `UnlockUiError` 家族的契约 —— 那是另一件事，不该顺手做。
     * ⇒ 本轮只把「文案存在哪里」修对（`strings.xml`），解析点仍在 ViewModel。
     */
    @ApplicationContext private val context: Context,

    /**
     * ★ 测试接缝（生产由 Hilt 提供一个**全空**实例，行为与从前一字不差）。
     *
     * ## 为什么必须是构造参数（#174 / #176 / #220 三次返工的共同根因）
     *
     * `init` 在**构造期间**执行。此前接缝是三个「构造后赋值」的 `var`，于是
     * `init` 里那句「接缝为 null 才自启」**恒为真** ——
     * 观察协程永远拿 `viewModelScope`（= `Dispatchers.Main`）当作用域，
     * 测试注入的 `TestScope` 一次都没生效；而 `observersStarted` 的 CAS 守卫
     * 又让测试工厂随后那次 `startObservers()` **静默返回**，连日志都没有。
     *
     * 症状就是 #174 修了三轮仍在 CI 偶发：`prewarmCipher` 里
     * `withContext(Dispatchers.IO)` 真的跳了线程池，回到 `Dispatchers.Main` 时
     * `@After resetMain()` 已把它卸下 ⇒ `TestMainDispatcher.isDispatchNeeded` 抛
     * `Dispatchers.Main was accessed…`。异常归到**下一条**正在跑的用例头上，
     * 所以每次都换受害者、看起来像"随机"。
     *
     * ⇒ 接缝的赋值时机必须早于「用到它的第一个协程」，构造参数是唯一能保证
     *   这一点的位置。（默认值不行、Hilt 注入 `CoroutineScope` 也不行，
     *   四种失败尝试见 [UnlockViewModelSeams] 的 KDoc。）
     */
    private val seams: UnlockViewModelSeams = UnlockViewModelSeams(),
) : ViewModel() {

    /**
     * 观察协程是否已启动（[startObservers] 的幂等守卫）。
     *
     * 生产在 `init` 里置 true；单测由测试工厂在"设完接缝之后"调 [startObservers] 置 true。
     */
    private val observersStarted = java.util.concurrent.atomic.AtomicBoolean(false)

    /** 本页所有"发起即返回"的协程都挂在这里。生产 = `viewModelScope`，测试 = [seams].scope。 */
    private val scope: CoroutineScope get() = seams.scope ?: viewModelScope

    /** 本页所有"后台活"用的调度器。生产 = `Dispatchers.IO`，测试 = [UnlockViewModelSeams.io]。 */
    private val io: CoroutineDispatcher get() = seams.io ?: Dispatchers.IO
    private val doorLocks: HouseDoorLockRepository? get() = seams.doorLocks

    /**
     * 真正执行"后台活"的调度器。生产 = [io]；测试 = [UnlockViewModelSeams.ioContextOverride]。
     *
     * ## #176：为什么在 [io] 之外还要一个"拦截"口
     *
     * 把 [io] 换成 `StandardTestDispatcher(testScheduler)` 只让虚拟时钟推得动，
     * **不等于"续体不跳线程"**：`StandardTestDispatcher` 跑任务时**不恢复**原协程的
     * `ContinuationInterceptor` ⇒ 跨 `withContext(io)` 的续体恢复时，上下文里既没有
     * 拦截器也没有 `Dispatchers.Main`，于是
     * `DispatchedContinuation.resumeCancellableWith` → `TestMainDispatcher.isDispatchNeeded` → 炸。
     *
     * 测试里把它设成 `runTest` 自己的 `StandardTestDispatcher(testScheduler)`：
     * 它**不是** `TestDispatcher` 子类，不会被 `runTest` 收编进虚拟时钟，
     * 只是把任务**内联执行**且**不改变上下文** ⇒ 续体恢复时拦截器还在 ⇒ 永不碰 Main。
     *
     * ⚠️ 只设 [UnlockViewModelSeams.io] 而忘了设本字段 ⇒ 仍然会偶发踩 `Dispatchers.Main`。
     */
    private val ioContext: CoroutineContext
        get() = (seams.ioContextOverride ?: io) as CoroutineContext

    data class TwoFactorUi(
        val providers: List<Int>,
        val provider: Int,
    )

    data class UiState(
        val vault: VaultSummary? = null,
        val noVaultToUnlock: Boolean = false,
        val password: String = "",
        val passwordVisible: Boolean = false,
        val submitting: Boolean = false,
        val error: UnlockUiError? = null,
        val twoFactor: TwoFactorUi? = null,
        val localUnlockAvailable: Boolean = false,
        val fingerprintLockEnabled: Boolean = false,
        val pinUnlockAvailable: Boolean = false,
        val passLockEnabled: Boolean = false,
        val doorPane: DoorPane = DoorPane.MasterPassword,
        val pinLength: Int = 0,
        val pinError: String? = null,
        val pinSubmitting: Boolean = false,
        val passLength: Int = 0,
        val passError: String? = null,
        val passSubmitting: Boolean = false,
        val autoPromptAborts: Int = 0,
        /** B1 定稿：取消指纹不再自动聚焦弹键盘 ⇒ 恒 0（保留字段兼容 MasterPassword 表单签名）。 */
        val biometricCancelTick: Int = 0,
        /**
         * 房钥匙是否在内存（三态，别把「未知」塌成 false 去抢弹指纹）：
         * `null` = 初始探测尚未完成（不自动弹）；`false` = 房钥匙不在，可走正常门锁；
         * `true` = 腰间房钥匙已在手，切任何已纳入库只开房间信封，**绝不**再弹指纹。
         */
        val houseKeyInMemory: Boolean? = null,
    )

    sealed interface Event {
        data object Unlocked : Event

        /**
         * UI 收到后立即弹 BiometricPrompt（cipher 已 init，等待用户认证）。
         *
         * @param rest 除目标库之外、本次认证成功后可**顺带解封**的库（只含已启用快速
         *   解锁的锁定库）。空 = 只开目标库（查看锁场景恒为空）。
         *   ⚠️ 必须随事件携带而不是让 `completeLocalUnlock` 自己去查：认证期间
         *   库列表可能变化，届时再查会解封用户**发起认证时并不存在**的库。
         */
        data class PromptForUnlock(
            val cipher: javax.crypto.Cipher,
            val rest: List<String> = emptyList(),
        ) : Event
    }

    /**
     * 要解锁的库 id。
     *
     * 两种来源（2026-09-11 起）：
     *  1. [UnlockRoute] 带参数进入（从库列表点某个锁定的库）→ 直接用该 id；
     *  2. [UnlockEntryRoute] 无参数进入（**根导航在锁定态直达**，对齐 Bitwarden
     *     `VaultUnlockRoute.Standard`）→ 自动选中第一个已锁定的库。
     *
     * 用 `var` 是因为第 2 种情况下库列表是异步到达的；在解析出之前保持空串，
     * 各入口方法会先判空。
     */
    var vaultId: String = savedStateHandle.get<String>(ARG_VAULT_ID).orEmpty()
        private set

    /**
     * 构造期就定下查看锁：路由带 vaultId 时（查看层锁场景）必须**同步**读标记。
     *
     * 为什么不能只靠下面的流订阅：自动弹认证的判定（[UnlockScreen]）在首帧就生效，
     * 锁状态一律由仓库解锁流给出（单一真锁层）。
     * 没启用快速解锁的用户在那一步什么都点不出来。
     */
    private val _state = MutableStateFlow(UiState())
        val state: StateFlow<UiState> = _state.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /**
     * **提前备好的** BiometricPrompt cipher（见 [prewarmCipher]）。
     *
     * 只在主线程读写，故无需额外同步。
     */
    private var preparedCipher: javax.crypto.Cipher? = null

    /**
     * PIN 输入的**明文缓冲**。刻意不放进 [UiState]（见 `pinLength` 的说明）；
     * 每次提交后立刻抹掉，不让它比这次提交活得更久。
     */
    private var pinBuffer: String = ""
    private var passBuffer: String = ""
    private var paneTouched: Boolean = false
    private val autoOpenAttempted = mutableSetOf<String>()

    // ⚠️ 必须在下方 `init` 块**之前**声明：生产 init 会同步调 startObservers() → tryOpenWithExistingHouseKey()，
    //    若这两个字段声明在 init 之后，构造期字段仍是 null，会当场抛 NPE 闪退（2026-12-27 真机事故实证）。
    private val secretAttemptSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private val reconcileScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * ★ 「本次会话里用户为**哪个库**输过主密码」+ 那个密码（#243）。
     *
     * ## 为什么需要留一个副本（而不是继续读 [UiState.password]）
     *
     * 两条路径的**时序**决定读 state 靠不住：
     *
     * - `submit()` 成功后会立刻 `password = ""`（正确：不该让它多活一秒）；
     * - 而补建房间信封发生在**指纹/房间解锁失败之后** —— 那时 state 里早就是空串了。
     *
     * ⇒ 成功那一刻**抢在清空之前**记下来，只保留到下一次认证；[vaultId] 相同才认，
     * 绝不拿"某个库的密码"去试另一个库。
     *
     * ⚠️ 内存里多留一份明文是该有的代价吗？—— 是，且是**有界**的：只留最近一个库、
     * 下一次提交/认证即覆盖，进程死亡随内存消失。KDBX 的房间信封本来就必须
     * 存这份主密码（加密后落盘），否则快速解锁对 KDBX 无从成立。
     */
    private var lastPasswordVaultId: String? = null
    private var lastPassword: String = ""

    /** 记下「刚刚为 [id] 输对的那份密码」，并清掉上一次（只留最近一个库）。 */
    private fun rememberPassword(id: String, password: String) {
        lastPasswordVaultId = id
        lastPassword = password
    }

    /**
     * 忘掉暂存的主密码（信封建好 / 换库 / 解锁失败之后都要调）。
     *
     * ⚠️ `String` 无法原地擦除（不可变），这里只能**断开引用**让 GC 回收 ——
     *   所以判据是"能不留就不留"，而不是"擦得干净"。真正的保护是**不缓存**：
     *   它只活到「为用户刚输的那一次认证补建房间信封」为止。
     */
    private fun forgetPassword() {
        lastPasswordVaultId = null
        lastPassword = ""
    }

    /** App 门已开（房钥匙在内存）时，用户点开某个锁着的库 → 直接用钥匙坯秒开，不再索要指纹/密码。 */
    private fun tryOpenWithExistingHouseKey(id: String) {
        val repo = doorLocks ?: run {
            _state.update { it.copy(houseKeyInMemory = false) }
            return
        }
        val attemptId = secretAttemptSeq.incrementAndGet()
        val startNs = System.nanoTime()
        scope.launch {
            val keyReady = withContext(ioContext) {
                runCatching { repo.isHouseKeyInMemory() }.getOrDefault(false)
            }
            if (!keyReady) {
                _state.update { it.copy(houseKeyInMemory = false, submitting = false) }
                return@launch
            }
            _state.update { it.copy(houseKeyInMemory = true) }
            val outcome = withContext(ioContext) {
                runCatching { repo.ensureVaultUnlocked(id) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    .getOrNull()
            }
            val costMs = (System.nanoTime() - startNs) / 1_000_000L
            VaultixLog.d("VaultixSwitch") { "解锁页自动秒开结束 outcome=$outcome costMs=$costMs" }
            if (outcome is EnsureVaultUnlockOutcome.Opened || outcome is EnsureVaultUnlockOutcome.AlreadyUnlocked) {
                if (attemptId != secretAttemptSeq.get()) return@launch
                _state.update { it.copy(submitting = false, error = null) }
                _events.send(Event.Unlocked)
                reconcileInBackground()
                return@launch
            }
            if (attemptId != secretAttemptSeq.get()) return@launch
            when (outcome) {
                EnsureVaultUnlockOutcome.NeedsDoorLock -> {
                    // 房钥匙中途被锁（如超时全锁）⇒ 交还门锁层，允许重新走指纹。
                    _state.update { it.copy(houseKeyInMemory = false, submitting = false) }
                }
                EnsureVaultUnlockOutcome.NeedsMasterPassword -> {
                    // 目标库缺房间信封/需库主密码 ⇒ 直接给库主密码表单，绝不弹指纹。
                    _state.update { it.copy(doorPane = DoorPane.MasterPassword, submitting = false) }
                }
                is EnsureVaultUnlockOutcome.Failed -> {
                    _state.update {
                        it.copy(
                            submitting = false,
                            error = UnlockUiError.Unknown(context.getString(R.string.quick_unlock_local_failed)),
                        )
                    }
                }
                else -> Unit
            }
        }
    }

    /**
     * 启动各条观察协程。
     *
     * ## ★ 为什么拆成显式方法（#174 的第一层修法，保留）
     *
     * 生产由 `init` 调；测试工厂在**设完接缝之后**自己调。这样"何时启动"是可控的，
     * 测试才有机会在协程跑起来之前把 [seams] 布置好。
     *
     * ⚠️ **但光有这一层不够** —— 真正让它生效的是 [seams] 改为**构造参数**：
     * 之前三个接缝是构造后才赋值的 `var`，`init` 那一刻恒为 null，守卫条件恒真，
     * 于是 `init` 总是抢先启动（`observersStarted` 的 CAS 又让测试那次静默返回）。
     * 详见 [seams] 的 KDoc。判据始终是同一句：
     * **接缝的生效范围必须覆盖"用到它的第一个协程"**。
     */
    init {
        // 生产：seams.scope 恒 null ⇒ 构造完立刻开始观察（行为与从前一致）。
        // 单测：seams 是**构造参数**，测试工厂传进来的实例已带 scope ⇒ 这里不启动，
        // 由测试在设好全部接缝后自己调 [startObservers]（否则 init 会抢先一步用
        // viewModelScope 起协程，注入的 scope 就永远轮不上 —— 见 [seams] 的 KDoc）。
        if (seams.scope == null) startObservers()
    }

    /**
     * 启动观察协程（幂等：重复调用不会起第二份）。
     *
     * 生产走 `init`；测试必须先构造好带 [UnlockViewModelSeams.scope] 的实例再调
     * —— 详见 `init` 上的说明。
     */
    internal fun startObservers() {
        if (!observersStarted.compareAndSet(false, true)) return
        // 路由已带目标库时立即起跑自动秒开，不等 Room observeVaults 首次查询多跑一拍。
        vaultId.takeIf { it.isNotBlank() }
            ?.takeIf { autoOpenAttempted.add(it) }
            ?.let(::tryOpenWithExistingHouseKey)
        scope.launch {
            val keyInMem = doorLocks?.let { repo ->
                withContext(ioContext) {
                    runCatching { repo.isHouseKeyInMemory() }.getOrDefault(false)
                }
            } ?: false
            _state.update { it.copy(houseKeyInMemory = keyInMem) }
        }
        scope.launch {
            val hasPass = runCatching { doorLocks?.hasPassLock() ?: false }.getOrDefault(false)
            _state.update { st ->
                st.copy(
                    passLockEnabled = hasPass,
                    doorPane = if (!paneTouched) {
                        defaultDoorPane(st.fingerprintLockEnabled, st.pinUnlockAvailable, hasPass)
                    } else {
                        st.doorPane
                    },
                )
            }
        }
        scope.launch {
            vaultRepository.observeVaults().collect { vaults ->
                if (vaultId.isBlank()) vaultId = resolveTargetVaultId(vaults)
                val target = vaults.firstOrNull { v -> v.id == vaultId }
                _state.update { it.copy(vault = target, noVaultToUnlock = target == null) }
                if (target != null && !target.unlocked && autoOpenAttempted.add(target.id)) {
                    tryOpenWithExistingHouseKey(target.id)
                }
            }
        }
        scope.launch {
            vaultRepository.observeVaults()
                .map { vaults -> resolveTargetVaultId(vaults) }
                .filter { it.isNotBlank() }
                .distinctUntilChanged()
                .collectLatest {
                    vaultRepository.quickUnlockEntryAvailable().collect { available ->
                        _state.update { it.copy(localUnlockAvailable = available) }
                        if (available) prewarmCipher()
                    }
                }
        }
        scope.launch {
            vaultRepository.fingerprintLockAvailable().collect { available ->
                _state.update { st ->
                    st.copy(
                        fingerprintLockEnabled = available,
                        doorPane = if (!paneTouched) {
                            defaultDoorPane(available, st.pinUnlockAvailable, st.passLockEnabled)
                        } else {
                            st.doorPane
                        },
                    )
                }
            }
        }
        scope.launch {
            vaultRepository.pinLockAvailable().collect { available ->
                _state.update { st ->
                    st.copy(
                        pinUnlockAvailable = available,
                        doorPane = if (!paneTouched) {
                            defaultDoorPane(st.fingerprintLockEnabled, available, st.passLockEnabled)
                        } else {
                            st.doorPane
                        },
                    )
                }
            }
        }
    }

    // ---- 统一门锁（指纹 / PIN / 密码）---- 门后只开一个目标房间 ----

    /** 切换解锁口令面板；只有启用指纹锁时才允许收起回 `DefaultSplit`。 */
    fun selectDoorPane(pane: DoorPane) {
        val st = _state.value
        if (pane == DoorPane.DefaultSplit && !st.fingerprintLockEnabled) return
        // 用户换门：作废旧门在途结果（不立刻清对方 submitting，由在途协程自己收尾，避免重入）。
        secretAttemptSeq.incrementAndGet()
        paneTouched = true
        pinBuffer = ""
        passBuffer = ""
        _state.update {
            it.copy(
                doorPane = pane,
                pinLength = 0,
                pinError = null,
                passLength = 0,
                passError = null,
                error = null,
            )
        }
    }

    fun enterPinMode() = selectDoorPane(DoorPane.PinSlots)

    fun exitPinMode() {
        if (_state.value.fingerprintLockEnabled) selectDoorPane(DoorPane.DefaultSplit)
    }

    fun onPinDigit(digit: Char) {
        val current = _state.value
        if (current.doorPane != DoorPane.PinSlots || current.pinSubmitting) return
        if (digit !in '0'..'9') return
        if (pinBuffer.length >= PIN_MIN_LENGTH) return
        pinBuffer += digit
        _state.update { it.copy(pinLength = pinBuffer.length, pinError = null) }
        if (pinBuffer.length == PIN_MIN_LENGTH) {
            // 同步置提交旗标再 launch：不依赖 Main.immediate 是否立即执行，杜绝满 6 位连点重入。
            val attemptId = secretAttemptSeq.incrementAndGet()
            _state.update { it.copy(pinSubmitting = true, pinError = null) }
            scope.launch { submitPin(attemptId) }
        }
    }

    fun onPinBackspace() {
        val current = _state.value
        if (current.doorPane != DoorPane.PinSlots || current.pinSubmitting) return
        if (pinBuffer.isEmpty()) return
        pinBuffer = pinBuffer.dropLast(1)
        _state.update { it.copy(pinLength = pinBuffer.length, pinError = null) }
    }

    private suspend fun submitPin(attemptId: Long) {
        val id = vaultId
        val vault = _state.value.vault
        if (id.isBlank() || vault == null) {
            pinBuffer = ""
            _state.update { it.copy(pinLength = 0, pinSubmitting = false) }
            return
        }
        val pin = pinBuffer
        pinBuffer = ""
        val outcome = withContext(ioContext) {
            when (val house = vaultRepository.openHouseWithPin(pin)) {
                PinUnlockOutcome.Opened -> openRoomWithEnrollFallback(id).toPinOutcome()
                else -> house
            }
        }
        finishSecretUnlock(outcome, isPin = true, attemptId = attemptId)
    }

    fun onPassInputChange(value: String) {
        val st = _state.value
        if (st.doorPane != DoorPane.Passphrase || st.passSubmitting) return
        passBuffer = value
        _state.update { it.copy(passLength = value.length, passError = null) }
    }

    fun submitPass() {
        val st = _state.value
        if (st.doorPane != DoorPane.Passphrase || st.passSubmitting || passBuffer.isBlank()) return
        val pass = passBuffer
        passBuffer = ""
        _state.update { it.copy(passSubmitting = true, passError = null) }
        val attemptId = secretAttemptSeq.incrementAndGet()
        scope.launch {
            val outcome = withContext(ioContext) {
                val house = doorLocks?.openHouseWithPass(pass)
                    ?: PinUnlockOutcome.Unavailable(context.getString(R.string.quick_unlock_local_failed))
                when (house) {
                    PinUnlockOutcome.Opened -> openRoomWithEnrollFallback(vaultId).toPinOutcome()
                    else -> house
                }
            }
            finishSecretUnlock(outcome, isPin = false, attemptId = attemptId)
        }
    }

    private suspend fun finishSecretUnlock(outcome: PinUnlockOutcome, isPin: Boolean, attemptId: Long) {
        val isCurrent = attemptId == secretAttemptSeq.get()
        _state.update { st -> reduceSecretFinish(st, outcome, isPin, isCurrent) }
        if (!isCurrent || outcome != PinUnlockOutcome.Opened) return
        _events.send(Event.Unlocked)
        reconcileInBackground()
    }

    private fun reduceSecretFinish(
        st: UiState,
        outcome: PinUnlockOutcome,
        isPin: Boolean,
        isCurrent: Boolean,
    ): UiState {
        if (!isCurrent) {
            // 过期结果只收掉自己那把锁的 submitting 旗标，绝不动新尝试的错误、面板或跳转。
            return if (isPin) st.copy(pinSubmitting = false) else st.copy(passSubmitting = false)
        }
        if (outcome == PinUnlockOutcome.Opened) {
            return st.copy(
                pinSubmitting = false,
                pinLength = 0,
                pinError = null,
                passSubmitting = false,
                passLength = 0,
                passError = null,
                error = null,
                twoFactor = null,
            )
        }
        val msg = pinFailureText(outcome)
        return if (isPin) {
            st.copy(pinSubmitting = false, pinLength = 0, pinError = msg)
        } else {
            st.copy(passSubmitting = false, passLength = 0, passError = msg)
        }
    }

    /** 门锁已开、开房间失败的映射（两套 sealed 的分支一一对应）。 */
    private fun RoomUnlockOutcome.toPinOutcome(): PinUnlockOutcome = when (this) {
        RoomUnlockOutcome.Opened -> PinUnlockOutcome.Opened
        RoomUnlockOutcome.StaleCredentials -> PinUnlockOutcome.StaleCredentials
        is RoomUnlockOutcome.Unavailable -> PinUnlockOutcome.Unavailable(detail)
    }

    /**
     * ★ **门锁已开**之后开目标库，信封缺失时补建并重试一次（#243）。
     *
     * 与 `LocalUnlockFanout` 里那段同源（那里服务于「一次认证开多库」的扇出，
     * 这里服务于「单库 + PIN」），三步完全一致：
     *
     * 1. `unlockVaultFromRoom(id)`；
     * 2. 若结论是 `Unavailable`（`NotEnrolled` / `Damaged` 都归这里）⇒ 补建房间信封
     *    ——房子化后这一步**纯软件**，房钥匙就在内存里，不需要第二次认证；
     * 3. 补建成功就**再开一次**（凭据就是刚验过的那一份，不会再失败）。
     *
     * ⚠️ 不抽到 repository 里当"自动补建"：那是**策略**（什么时候值得补、用谁的主密码），
     * 而 repository 只该提供能力（`enrollVaultAfterFingerprintUnlock`）。
     * 把它藏进 `unlockVaultFromRoom` 会让"开库"这个方法意外产生副作用（写盘），
     * 也让 `StaleCredentials` 那条自愈路径与它纠缠不清。
     */
    private suspend fun openRoomWithEnrollFallback(id: String): RoomUnlockOutcome {
        val first = runCatching { vaultRepository.unlockVaultFromRoom(id) }
            .rethrowCancellation()
            .getOrElse { RoomUnlockOutcome.Unavailable(openFailedText(it)) }
        if (first !is RoomUnlockOutcome.Unavailable) return first
        val enrolled = runCatching {
            vaultRepository.enrollVaultAfterFingerprintUnlock(id) { target ->
                if (target == lastPasswordVaultId) lastPassword else null
            }
        }.rethrowCancellation().getOrDefault(false)
        if (!enrolled) return first
        return runCatching { vaultRepository.unlockVaultFromRoom(id) }
            .rethrowCancellation()
            .getOrElse { RoomUnlockOutcome.Unavailable(openFailedText(it)) }
    }

    /**
     * 「开库抛异常」时该给用户看的那一句。
     *
     * ⚠️ 兜底文案**不进 Kotlin**（审计 §3.4：我们自己写的字必须能翻、能被孤儿串检查看见）。
     * 拿到异常消息时仍原样用它 —— 那是能定位问题的信息，套一句通用话反而把它盖住。
     * 这个 `detail` 最终会经 `lockMessageOf(...)` 认一次标识、认不出就当成话来展示，
     * 所以这里返回人话是对的（返回资源名会变成一句英文标识上屏）。
     */
    private fun openFailedText(error: Throwable): String =
        error.message?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.local_unlock_room_open_failed)

    /**
     * PIN 失败的文案。
     *
     * ⚠️ **四态必须给出四句不同的话**：它们的用户动作互不相同 —— 重试 / 等主密码 /
     * 重设 / 报告数据损坏。合成一句「解锁失败」等于把用户丢在原地，这也是项目
     * 反复强调的「假状态」在文案层的表现。
     */
    private fun pinFailureText(outcome: PinUnlockOutcome): String = when (outcome) {
        is PinUnlockOutcome.WrongPin ->
            context.getString(R.string.pin_error_wrong, outcome.remainingAttempts)
        PinUnlockOutcome.LockedOut -> context.getString(R.string.pin_error_locked_out)
        PinUnlockOutcome.StaleCredentials -> context.getString(R.string.pin_error_stale)
        is PinUnlockOutcome.Unavailable -> outcome.detail
        PinUnlockOutcome.Opened -> ""
    }

    /**
     * 从**一次**库列表发射里解析出「本次要解锁哪个库」。
     *
     * 规则（顺序有意义）：
     * 1. **路由带参**（从库列表点某个库 / 手动查看锁）→ 只认这个库；
     * 2. **手动查看锁**（用户点了主页锁按钮点名的那一库）→ 只认它（ISSUES #60）；
     * 3. **默认库** → 冷启动 / 自动门禁后先开用户设的那一库（2026-12-21 用户反馈：
     *    设了 Bitwarden 为默认库，清后台后却总停在 `valk.kdbx` 的解锁页）；
     * 4. 其余情况才退回「查看层锁 / 第一个未解锁的库」。
     *
     * ⚠️ 自动查看锁（`AutoViewGate` 给每个「从不」库批量打的标记）**不参与第 2 步**：
     * 它是一组库，集合迭代先后会随机挑库，不能顶替用户的默认库。
     *
     * ⚠️ 本函数只把 [vaultId] 当**「路由带参」**用（来自 `savedStateHandle`，构造期即定，
     * 且必须仍在该次发射的列表里）。**绝不依赖它被异步补写后的值** ——
     * 那正是 #88 竞态的根源：两个协程并发收集同一条流，读 `var` 的时机不确定。
     */
    private suspend fun resolveTargetVaultId(vaults: List<VaultSummary>): String {
        val routed = vaultId
        if (routed.isNotBlank()) {
            return if (vaults.any { it.id == routed }) routed else ""
        }
        val defaultId = runCatching { preferences.defaultVaultId.first() }.getOrNull()
        if (defaultId != null && isUnlockTargetOf(defaultId, vaults)) return defaultId
        return (vaults.firstOrNull { !it.unlocked } ?: vaults.firstOrNull())?.id.orEmpty()
    }

    private fun isUnlockTargetOf(vaultId: String, vaults: List<VaultSummary>): Boolean {
        val target = vaults.firstOrNull { it.id == vaultId } ?: return false
        return !target.unlocked
    }

    /** 用户点了「生物识别 / 设备 PIN 解锁」：准备解密 Cipher 并交给 UI 弹认证。 */
    fun startLocalUnlock() = startBiometricUnlock()

    /**
     * 后台把 BiometricPrompt 要用的 cipher 先备好。
     *
     * 为什么值得多此一举：自动弹认证（见 `UnlockScreen.AutoPromptQuickUnlock`）要等
     * `localUnlockAvailable` 首帧 → 再 `prepareFingerprintUnlock` → 再等 Activity RESUMED，
     * 三次握手串起来就是用户感知的「指纹不能第一时间弹出来」。可用状态一到位就
     * 提前把最后一步做掉，等真正要弹时只剩「把 cipher 交给系统」这一件事。
     *
     * 房子化后门锁是**全局**的（不再按库取 cipher），参数只留作日志锚点也失去意义，
     * 故无参。
     */
    private fun localUnlockUnavailableMessage(reason: FingerprintUnlockFailureReason): String =
        if (reason == FingerprintUnlockFailureReason.Invalidated) {
            context.getString(R.string.local_unlock_biometric_invalidated)
        } else {
            context.getString(R.string.quick_unlock_local_failed)
        }

    private fun prewarmCipher() {
        if (preparedCipher != null) return
        scope.launch {
            preparedCipher = withContext(ioContext) {
                runCatching { vaultRepository.prepareFingerprintUnlock() }.getOrNull()
            }
        }
    }

    private fun startBiometricUnlock() {
        val current = _state.value
        if (current.submitting || !current.fingerprintLockEnabled) return
        if (current.houseKeyInMemory == true) {
            val target = current.vault?.id?.takeIf { it.isNotBlank() } ?: vaultId
            if (target.isNotBlank()) tryOpenWithExistingHouseKey(target)
            return
        }
        _state.update { it.copy(submitting = true, error = null) }
        scope.launch {
            val cipher = preparedCipher ?: withContext(ioContext) {
                vaultRepository.prepareFingerprintUnlock()
            }
            if (_state.value.houseKeyInMemory == true) {
                _state.update { it.copy(submitting = false) }
                val target = _state.value.vault?.id?.takeIf { it.isNotBlank() } ?: vaultId
                if (target.isNotBlank()) tryOpenWithExistingHouseKey(target)
                return@launch
            }
            if (cipher == null) {
                val reason = withContext(ioContext) {
                    runCatching { vaultRepository.fingerprintUnlockFailureReason() }
                        .getOrDefault(FingerprintUnlockFailureReason.Unavailable)
                }
                _state.update {
                    it.copy(
                        submitting = false,
                        error = UnlockUiError.Unknown(localUnlockUnavailableMessage(reason)),
                    )
                }
            } else {
                preparedCipher = null
                _events.send(Event.PromptForUnlock(cipher = cipher, rest = emptyList()))
            }
        }
    }

    /**
     * 指纹认证成功：只开目标库 [vaultId]（不扇出其余库），放行后在后台跑纯对账补封房间信封。
     * 形参 [forViewLock] / [rest] 仅为旧调用点签名兼容保留，已不再消费（假锁与扇出均退役）。
     */
    @Suppress("UNUSED_PARAMETER")
    fun completeLocalUnlock(
        cipher: javax.crypto.Cipher,
        forViewLock: Boolean = false,
        rest: List<String> = emptyList(),
    ) {
        scope.launch {
            val fanout = withContext(ioContext) {
                LocalUnlockFanout.unlockAll(
                    repository = vaultRepository,
                    first = vaultId,
                    rest = emptyList(),
                    cipher = cipher,
                    recovery = unlockRecovery,
                    roomEnroller = { target, _ ->
                        val enrolled = vaultRepository.enrollVaultAfterFingerprintUnlock(target) { id ->
                            if (id == lastPasswordVaultId) lastPassword else null
                        }
                        if (enrolled) forgetPassword()
                        enrolled
                    },
                )
            }
            when (val result = fanout.first) {
                RoomUnlockOutcome.Opened -> {
                    _state.update {
                        it.copy(submitting = false, password = "", twoFactor = null, error = null)
                    }
                    _events.send(Event.Unlocked)
                    reconcileInBackground()
                }
                RoomUnlockOutcome.StaleCredentials -> {
                    resealStaleRoomIfPossible()
                    _state.update {
                        it.copy(
                            submitting = false,
                            error = UnlockUiError.Unknown(localUnlockFailureText(isKdbx = true)),
                        )
                    }
                }
                is RoomUnlockOutcome.Unavailable -> {
                    val isKdbx = _state.value.vault?.kind == VaultKind.KDBX
                    val message = lockMessageOf(result.detail)?.resolve(context)
                        ?: result.detail.ifBlank { localUnlockFailureText(isKdbx) }
                    _state.update {
                        it.copy(submitting = false, error = UnlockUiError.Unknown(message))
                    }
                }
            }
        }
    }

    /** 放行后后台跑「纯对账补封」：只补房间信封、绝不开其它库（进程级 scope 活过导航）。 */
    private fun reconcileInBackground() {
        val repo = doorLocks ?: return
        reconcileScope.launch { runCatching { repo.reconcileRooms() } }
    }

    /**
     * 快速解锁走到 `StaleCredentials` 时，若用户**刚输过一次密码**，顺手把它
     * 用来重包该库的房间信封（定稿 §6 目标 3）。
     *
     * ## 为什么需要「刚输过一次」
     *
     * `StaleCredentials` 的意思是「门锁开了、房钥匙拿到了，但信封里那份主密码
     * 已经过时」。重包要一份**当前有效**的主密码 —— 唯一可能的来源就是用户
     * 上一次输进 [UiState.password] 的那个。这个值在提交成功后会清空，
     * 但 `StaleCredentials` 恰恰**不是**成功路径，故此刻它还在。
     *
     * ## 失败一律静默（有意）
     *
     * 重包是**次要的自我修复**：它的成败不该改变用户看到的主提示（「请输入当前主密码」）。
     * 更重要的是失败**不能**变成另一个错误 —— 那会把一句清楚的指引升级成
     * 两条互相矛盾的报错。用户下一次走正常解锁时若仍 Stale，会再到这里重试。
     *
     * ## 只在 KDBX 上有意义
     *
     * Bitwarden 库的房间信封包的是会话 full key（派生自当前会话），
     * 与用户输入的密码无关 ⇒ 它压根不会 Stale。
     */
    private suspend fun resealStaleRoomIfPossible() {
        val candidate = _state.value.password
        if (candidate.isBlank()) return
        runCatching {
            when (val outcome = roomReseal.resealRoom(vaultId, candidate)) {
                RoomResealOutcome.Resealed ->
                    VaultixLog.d(TAG) { "reseal ${redact(vaultId)} → 房间信封已用刚输的密码重包" }
                else ->
                    VaultixLog.d(TAG) { "reseal ${redact(vaultId)} → 未重包（$outcome），下次解锁再试" }
            }
        }.onFailure {
            VaultixLog.w(TAG, it) { "reseal ${redact(vaultId)} → 异常" }
        }
    }

    /**
     * 本地解锁失败时的兜底文案。
     *
     * ⚠️ KDBX 必须**单独一句**：它的包裹物是主密码，「指纹过了但打不开」
     * 的唯一合理解释是主密码被改过（定稿 §4.4 D3）。若沿用 Bitwarden 那句
     * 「请用主密码登录」，用户会以为指纹坏了 —— 而他真正需要做的是**输新主密码**。
     *
     * 说明：ViewModel 层没有 `stringResource`，故此处返回字面量；
     * `detail` 非空时（仓储给了具体原因）优先用 detail。
     */
    private fun localUnlockFailureText(isKdbx: Boolean): String =
        (if (isKdbx) {
            LocalUnlockMessage.VaultOpenFailedKdbx
        } else {
            LocalUnlockMessage.VaultOpenFailed
        }).resolve(context)

    /** 认证对话框被系统错误终止（非用户取消）时收起 busy 态。 */
    fun onBiometricPromptDismissed() {
        _state.update { it.copy(submitting = false) }
    }

    /**
     * BiometricPrompt 报错（用户取消 / 超时 / 硬件不可用 / 被系统撤销…）。
     *
     * **无论哪种错误都必须把 submitting 复位**——它是「认证中」的唯一标志，
     * 与指纹按钮、主密码按钮的 enabled 状态、转圈指示器都直接挂钩；
     * 漏复位就会把整页锁死（用户体感：指纹解锁按钮点了没反应）。
     *
     * 用户/系统取消保持安静（那是「改用主密码」的正常路径），其余错误给出原因，
     * 否则用户只会看到按钮毫无反应。
     *
     * ⚠️ `systemAbort` 与 `cancelled` **必须分开**：前者表示「这次压根没弹成」，
     * 要把自动弹出的机会还回来（[UiState.autoPromptAborts]）；后者只表示「安静收起」。
     * 将两者混为一谈，就会得到「覆盖安装后有时候不弹、且再也不弹」。
     */
    fun onBiometricPromptError(message: String, cancelled: Boolean, systemAbort: Boolean) {
        _state.update {
            it.copy(
                submitting = false,
                    error = if (cancelled) it.error else UnlockUiError.Unknown(message),
                autoPromptAborts = if (systemAbort) it.autoPromptAborts + 1 else it.autoPromptAborts,
                // 只有**用户主动放弃**才计焦点移交次数；系统侧终止会重新自动弹，
                // 若也跟着聚焦主密码框，键盘会挤住下一次认证弹窗（Keyguard 同款坑）。
                biometricCancelTick = it.biometricCancelTick,
            )
        }
    }

    fun onPasswordChange(value: String) = _state.update { it.copy(password = value, error = null) }
    fun onPasswordVisibleChange(visible: Boolean) =
        _state.update { it.copy(passwordVisible = visible) }

    fun selectTwoFactorProvider(provider: Int) = _state.update { state ->
        val tf = state.twoFactor ?: return@update state
        state.copy(twoFactor = tf.copy(provider = provider), error = null)
    }

    /** 放弃 2FA 回到密码步骤（密码保留）。 */
    fun backToPassword() = _state.update { it.copy(twoFactor = null, error = null) }

    fun submit() {
        val current = _state.value
        if (current.password.isBlank()) {
            _state.update { it.copy(error = UnlockUiError.FieldsMissing) }
            return
        }
        if (current.submitting) return

        _state.update { it.copy(submitting = true, error = null) }
        scope.launch {
            // ★ KDBX 与 Bitwarden 的解锁是**两条完全不同的路**（M2 阶段 A）：
            // KDBX 认的是文件（离线、无账号、无 2FA），Bitwarden 认的是账号（联网 + 可能 2FA）。
            // 走错一条的后果不是「报错」而是「报错信息完全对不上」（如 KDBX 库被拿去联网 prelogin）。
            val target = _state.value.vault
            // PBKDF2 / Argon2 派生是秒级 CPU 活（Bitwarden 默认 600k 次迭代），
            // 必须离开主线程，否则「登录」按钮按下到转圈之间会整页卡住。
            val result = withContext(ioContext) {
                if (target?.kind == VaultKind.KDBX) {
                    vaultRepository.unlockKdbxVault(vaultId, current.password)
                } else {
                    vaultRepository.unlockVault(vaultId, current.password)
                }
            }
            handleSubmitResult(result, submitTwoFactor = false)
        }
    }

    /** 2FA 步骤：提交验证码完成解锁。 */
    fun submitCode(code: String) {
        val current = _state.value
        val tf = current.twoFactor ?: return
        if (current.submitting || code.isBlank()) return
        _state.update { it.copy(submitting = true, error = null) }
        scope.launch {
            val result = withContext(ioContext) {
                vaultRepository.unlockVaultWithTwoFactor(
                    vaultId = vaultId,
                    masterPassword = current.password,
                    provider = tf.provider,
                    code = code.trim(),
                )
            }
            handleSubmitResult(result, submitTwoFactor = true)
        }
    }

    private suspend fun handleSubmitResult(result: UnlockResult, submitTwoFactor: Boolean) {
        when (result) {
            UnlockResult.Success -> {
                // ★ #243：**必须**在下面那次 `password = ""` 之前记 —— 之后就读不到了。
                //   详见 [rememberPassword] 的 KDoc。空串不记：那说明本次没输密码
                //   （KDBX 走的是房间/其它路径），不能伪装成"验过"。
                _state.value.password.takeIf { it.isNotBlank() && vaultId.isNotBlank() }?.let {
                    rememberPassword(vaultId, it)
                }
                // 成功解锁 = 密钥已在内存 → 查看锁标记失去意义（真锁 / 退出数据库后
                // 残留的标记若不清，根导航会立刻把用户弹回解锁页）。
                _state.update {
                    it.copy(
                        submitting = false,
                        password = "",
                        twoFactor = null,
                        error = null,
                    )
                }
                _events.send(Event.Unlocked)
                reconcileInBackground()
            }
            is UnlockResult.TwoFactorRequired -> {
                // 切到验证码步骤；主密码保留在内存直到完成/放弃
                _state.update {
                    it.copy(
                        submitting = false,
                        error = null,
                        twoFactor = TwoFactorUi(
                            providers = result.providers,
                            provider = TwoFactorProvider.defaultOf(result.providers),
                        ),
                    )
                }
            }
            UnlockResult.TwoFactorInvalid -> {
                _state.update { it.copy(submitting = false, error = UnlockUiError.TwoFactorInvalid) }
            }
            else -> {
                if (submitTwoFactor &&
                    (result == UnlockResult.Network || result is UnlockResult.Unknown)
                ) {
                    // 网络等瞬时错误：留在 2FA 步骤可重试
                    _state.update { it.copy(submitting = false, error = result.toUnlockUiError()) }
                } else {
                    _state.update {
                        it.copy(
                            submitting = false,
                            password = "",
                            twoFactor = null,
                            error = result.toUnlockUiError(),
                        )
                    }
                }
            }
        }
    }

    // ---- ★ #174：给单测的两个把手（不含任何业务逻辑，见各自 KDoc）----

    /** 把本 VM 实际使用的 [scope] 交出去（调用方用 Job 同一性判定）。 */
    internal fun probeOwnScope(): CoroutineScope = scope

    /**
     * 观察协程是否已经启动 —— **构造刚完成、测试尚未调用 [startObservers] 时必须为 false**。
     *
     * 这是 #220 的正面判据：此前 `init` 无条件抢先启动，注入的 scope 从未生效，
     * 而所有用例仍然"看起来绿"（因为它们用的是 `Dispatchers.setMain` 那个 unconfined 替身，
     * 同步跑完就结束）。只有把「init 有没有抢跑」变成一条可断言的探针，
     * 才能保证 `UnlockViewModelTest.overrideScopeIsActuallyUsedByTheViewModel` 不是空断言。
     */
    internal fun probeObserversStarted(): Boolean = observersStarted.get()

    companion object {
        const val ARG_VAULT_ID = "vaultId"

        /**
         * 日志 tag（用 `android.util.Log` 而非 `VaultixLog`：本类单测跑纯 JVM，
         * 后者默认实现会碰 native 层。`testOptions.unitTests.isReturnDefaultValues`
         * 已置 true，故 `Log.d` 在测试里是安全的 no-op）。
         */
        private const val TAG = "VaultixUnlockVm"
    }
}

/**
 * 把 `RoomUnlockOutcome.Unavailable.detail` 里的**内部标识**认回枚举（认不出返回 null）。
 *
 * ⚠️ `detail` 这个字段承载了两种东西：仓储翻译好的**人话**，以及
 * `LocalUnlockFanout` 在门锁失败时填的**枚举名**（`name`）。后者绝对不能直接上屏，
 * 否则用户会看到 `DegradedRoomsRemoved` 这种字符串。
 * 用 `entries.firstOrNull { it.name == detail }` 而不是 `valueOf`：`valueOf` 会抛
 * `IllegalArgumentException`，而这里恰恰是**失败路径**，不能因为一条文案再崩一次。
 */
private fun lockMessageOf(detail: String): LocalUnlockMessage? =
    LocalUnlockMessage.entries.firstOrNull { it.name == detail }

/**
 * [UnlockViewModel] 的**测试接缝容器**：生产恒为空（Hilt 直接 new 一个全 null 的实例）。
 *
 * ## 为什么不能像从前那样用「构造后赋值的 var」
 *
 * `init` 在构造**期间**执行，构造后赋值永远赶不上。于是
 * `if (scope == null) startObservers()` 在测试里恒为真 ⇒ 观察协程永远挂在
 * `viewModelScope`（`Dispatchers.Main`）上，测试注入的 `TestScope` **从未生效**。
 *
 * 而 `observersStarted` 的 CAS 守卫又让测试工厂随后那次 `startObservers()` 直接返回，
 * 连一行日志都不留 —— 这就是 #174 / #176 修了三次、CI 仍然偶发
 * `Dispatchers.Main was accessed…` 的原因（异常还总是归到**下一条**用例头上）。
 *
 * ## 为什么不能用别的位置
 *
 * | 位置 | 结果 |
 * |---|---|
 * | 构造参数默认值里读 `viewModelScope` / `this` | `Cannot access '<this>' before …` |
 * | Hilt `@Provides` 注入 `CoroutineScope` / `dagger.Lazy` | `Injection of an @HiltViewModel class is prohibited` |
 * | `scopeOverride: CoroutineScope? = null` 当构造参数 | `CoroutineScope cannot be provided`（可空 + 默认值照解析不误） |
 * | **本类（`@Inject constructor()` 空参，字段可写）** | ✅ Dagger 能直接绑定，且**构造参数在 `init` 之前就绪** |
 *
 * ⚠️ 三个字段必须由调用方**在构造 VM 之前**写好；构造之后再改对 `init` 无效。
 */
class UnlockViewModelSeams @Inject constructor() {
    /** 生产 null ⇒ `viewModelScope`；测试传 `TestScope`（`runTest` 的 `this`）。 */
    internal var scope: CoroutineScope? = null

    /** 生产 null ⇒ `Dispatchers.IO`；测试传可推进虚拟时间的调度器。 */
    internal var io: CoroutineDispatcher? = null

    /**
     * 生产 null ⇒ 直接用 [io]；测试传一个**可内联执行**的 `StandardTestDispatcher`。
     *
     * 详见 `UnlockViewModel.ioContext` 的 KDoc（#176：为什么只有 [io] 还不够）。
     */
    internal var ioContextOverride: CoroutineDispatcher? = null

    internal var doorLocks: HouseDoorLockRepository? = null
}

/** `runCatching` 不吞协程取消：文件级扩展避免每个调用点各写一个 `throw` 顶破 detekt `ThrowsCount`。 */
private fun <T> Result<T>.rethrowCancellation(): Result<T> =
    onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
