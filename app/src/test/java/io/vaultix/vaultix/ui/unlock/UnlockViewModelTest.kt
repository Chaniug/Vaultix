package io.vaultix.vaultix.ui.unlock

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.RoomResealRepository
import io.vaultix.domain.UnlockRecoveryRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.domain.VaultSessionRepository
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * 解锁页「指纹入口」可用性状态的门禁（2026-09-13 修 #88）。
 *
 * ## 钉死的是什么
 * 解锁页有没有指纹入口，只取决于 [UnlockViewModel.UiState.localUnlockAvailable]。
 * 它的**唯一写入点**是订阅 `vaultRepository.fingerprintQuickUnlockAvailable(id)` 的那一处；
 * 而 `id` 过去是从一个**跨协程共享的 `var vaultId`** 里读的 ——
 * 「选库」（协程 A）与「订阅可用性」（协程 C）并发收集同一个 `observeVaults()`，
 * 若 C 那次发射先到，`vaultId` 仍是空串，C 就提前 return、**再也不订阅**
 * ⇒ 状态永久停在初值 `false`。
 *
 * 用户观感（实测）：
 * - 解锁页**没有指纹图标**、**也不自动弹**生物识别（`eligible` 里含同一项）；
 * - 不是 100%（纯竞态）；「手动返回」「清掉后台重开」才恢复 —— 因为那会重建 ViewModel，重掷一次。
 *
 * ⚠️ 与"钥匙坏了"无关：`LocalUnlockKeyStore.keyAvailable` 只在 KEK
 * `MISSING`/`INVALIDATED` 时为 false，而这两种**重启进程也救不回来** ——
 * 所以「重开就有」本身就把方向指向了这里的**状态固化**。
 *
 * ## 为什么这么写用例
 * 真机上的竞态是**不确定**的（两个 Room 查询谁先返回不定）。测试里要的是
 * **确定性调度**：让"先启动的 A 拿到的发射晚到"，把坏的那次交错固定下来。
 * 这样它既是复现，也是回归门禁 —— 修好后仍然必须通过。
 *
 * ## ★ #174：这里曾经在 CI 上红（本地绿），修的是等待方式，不是断言
 *
 * `candidateVaultsExcludeTheTargetItself` 在 CI 上稳定报
 * `IllegalStateException: Dispatchers.Main was accessed when the platform
 * dispatcher was absent…`（`TestMainDispatcher.isDispatchNeeded`）。
 *
 * 机理：真正把 `PromptForUnlock` 发出来之前，`UnlockViewModel` 要在
 * `withContext(Dispatchers.IO)` 的真线程上跑完候选库筛选，**续体再回
 * `Dispatchers.Main`**；而 `Dispatchers.Main` 在 JVM 单测上只是一具替身
 * （`kotlinx-coroutines-android` 不在测试 classpath 上），本文件的 `@After`
 * 一 `resetMain()` 它就没了，那一刻真线程恰好 resume ⇒ 炸。
 * 同文件的另外两条用例走同一段代码却没红 ⇒ 是**竞态**，不是必现。
 *
 * ⇒ 修法与 [StaleRoomResealTest] 一致：给 VM 注入本测试自己的 `TestScope`，
 * `candidateVaultIds` 的 `withContext(Dispatchers.IO)` 于是在虚拟时间里完成，
 * `advanceUntilIdle()` 能**确定性地**等到最后一跳，全程不碰 `Dispatchers.Main`。
 * ⚠️ 断言一条没放宽（变异验证：把 VM 侧的 `scope` 换回 `viewModelScope`，
 * 这三条用例会在**每个**协程续体处重新踩上 `Dispatchers.Main`）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UnlockViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    /** 一个「已存在但处于锁定态」的库 —— 正是解锁页要服务的那种库。 */
    private val lockedVaults = listOf(vaultSummary(id = "vault-1"))

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun fingerprintEntryAppearsEvenIfFirstCollectorGetsTheVaultListLate() = runTest {
        // 坏交错：A（先启动、负责补 vaultId）拿到的发射**晚到**；
        // C（负责订阅可用性）先看到同一份库列表 ⇒ 旧实现在这里读到的 vaultId 还是空串。
        var collectCount = 0
        val viewModel = unlockViewModel {
            if (collectCount++ == 0) {
                flow {
                    delay(VaultIdArrivesLateMillis)
                    emit(lockedVaults)
                }
            } else {
                flowOf(lockedVaults)
            }
        }

        advanceUntilIdle()

        assertThat(viewModel.state.value.localUnlockAvailable).isTrue()
    }

    @Test
    fun fingerprintEntryAppearsInTheUsualOrder() = runTest {
        val viewModel = unlockViewModel { flowOf(lockedVaults) }

        advanceUntilIdle()

        assertThat(viewModel.state.value.localUnlockAvailable).isTrue()
    }

    @Test
    fun defaultVaultWinsOverAutomaticallyViewLockedVaults() = runTest {
        // 用户真机（2026-12-21）：Bitwarden 是默认库，但熄屏/清后台后自动门禁给两库都
        // 打了标记，旧实现取「第一个查看锁」= valk.kdbx ⇒ 每次都停在 KDBX 解锁页。
        // 无路由参数时目标库必须按默认库解析；自动门禁只是把界面收回，不指定是谁。
        val kdbx = vaultSummary(id = "content://kdbx", unlocked = true)
        val bitwarden = vaultSummary(id = "bitwarden-1", unlocked = true)
        val viewModel = unlockViewModel(
            defaultVaultId = bitwarden.id,
            viewLockedIds = setOf(kdbx.id, bitwarden.id),
            autoViewLockedIds = setOf(kdbx.id, bitwarden.id),
        ) { flowOf(listOf(kdbx, bitwarden)) }

        advanceUntilIdle()

        assertThat(viewModel.vaultId).isEqualTo(bitwarden.id)
        assertThat(viewModel.state.value.vault?.id).isEqualTo(bitwarden.id)
        assertThat(viewModel.state.value.viewLockAuto).isTrue()
    }

    @Test
    fun fingerprintEntryStaysHiddenWhenNoLockIsEnrolled() = runTest {
        // 反向门禁：一把门锁都没装（快速解锁从未启用）时，入口**必须**不出现 ——
        // 修竞态不能让"本来就不该有"变成"总有"。
        //
        // ★ #243 改变了这里的**条件**（从"该库不在范围"变成"没装门锁"）：
        //   入口现在只由门锁决定（信封可在认证那一刻补建），但"没装门锁"这一条
        //   依旧是硬边界 —— 没有门锁 = 没有房钥匙 = 谁也补不出信封。
        val viewModel = unlockViewModel(available = false) { flowOf(lockedVaults) }

        advanceUntilIdle()

        assertThat(viewModel.state.value.localUnlockAvailable).isFalse()
    }

    @Test
    fun fingerprintEntryMustStillAppearWhenTheVaultHasNoRoomEnvelopeYet() = runTest {
        // ★ #243 的回归门禁（真机 2026-11-04）。
        //
        // 用户装着指纹、库也解开过，只是"封房间"那一步还没轮到它：
        // `fingerprintQuickUnlockAvailable` 会是 false（不在范围里），但入口**必须**给 ——
        // 否则用户永远按不到那个能补建信封的按钮（症状原文：「该库未纳入快速解锁」）。
        val viewModel = unlockViewModel(
            available = true,
            // 范围里一个库都没有 = 该库尚无房间信封。
            scope = emptySet(),
        ) { flowOf(lockedVaults) }

        advanceUntilIdle()

        assertThat(viewModel.state.value.localUnlockAvailable).isTrue()
    }

    // ---- 候选库筛选（2026-09-29 提速修复，方案 C）----
    //
    // 一次认证要顺带开的"其余库"只可能是**已建房间信封（已纳入）**、且**当前锁着**、
    // 且**不是本次目标**的库。旧实现逐库订阅 `fingerprintQuickUnlockAvailable(id)`
    // （每库一次 Keystore 往返 ⇒ 用户感知"指纹过了却要等好几秒"）；
    // 现在只读一次范围快照，在内存里求交。下面三条钉死这个筛选语义。
    //
    // ## ⚠️ #174：这三条以前是"事件级"用例，现在拆成两层
    //
    // 它们原本要**真的走到弹认证**才拿得到候选库（`Event.PromptForUnlock.rest`）。
    // 可那条路的最后一段是 `viewModelScope` 上的一次真实线程跳转 —— 在 CI 上会踩
    // 被卸下的 `Dispatchers.Main`（见类 KDoc），而且**每个用例都要多花一次真实的
    // 线程往返**才谈得上断言。
    //
    // 拆法：
    // 1. **纯筛选逻辑**用 `candidateVaultIds` 直接断言（下面三条）—— 确定、快、不碰调度器；
    // 2. **"筛出来的东西确实随事件发出去"**这条线，由
    //    [promptCarriesTheFilteredCandidateVaults] 一条端到端用例钉死。
    //
    // 这样既不丢覆盖面，也不必让三条用例各自赌一次线程时序。

    @Test
    fun candidateVaultsExcludeTheTargetItself() = runTest {
        // 目标库由核心段单独开，不该出现在"其余库"里（否则白开一次、还多算一次失败）。
        val viewModel = unlockViewModel(
            vaultFlow = {
                flowOf(
                    listOf(
                        vaultSummary(id = "target"),
                        vaultSummary(id = "other"),
                    ),
                )
            },
            scope = setOf("target", "other"),
        )
        advanceUntilIdle()

        val candidates = viewModel.candidateVaultIdsForTest("target")

        assertThat(candidates).containsExactly("other")
    }

    @Test
    fun candidateVaultsExcludeVaultsOutsideTheQuickUnlockScope() = runTest {
        // 只走主密码的库不在范围内：对它们开房间必然 NotEnrolled，纯浪费。
        val viewModel = unlockViewModel(
            vaultFlow = {
                flowOf(
                    listOf(
                        vaultSummary(id = "target"),
                        vaultSummary(id = "inScope"),
                        vaultSummary(id = "outOfScope"),
                    ),
                )
            },
            scope = setOf("target", "inScope"),
        )
        advanceUntilIdle()

        val candidates = viewModel.candidateVaultIdsForTest("target")

        assertThat(candidates).containsExactly("inScope")
    }

    @Test
    fun candidateVaultsExcludeAlreadyUnlockedVaults() = runTest {
        // 已解锁的库密钥就在内存里，再开一次房间是纯浪费。
        val viewModel = unlockViewModel(
            vaultFlow = {
                flowOf(
                    listOf(
                        vaultSummary(id = "target"),
                        vaultSummary(id = "stillLocked"),
                        vaultSummary(id = "alreadyOpen", unlocked = true),
                    ),
                )
            },
            scope = setOf("target", "stillLocked", "alreadyOpen"),
        )
        advanceUntilIdle()

        val candidates = viewModel.candidateVaultIdsForTest("target")

        assertThat(candidates).containsExactly("stillLocked")
    }

    @Test
    fun promptCarriesTheFilteredCandidateVaults() = runTest {
        // ★ 端到端那一条：筛选结果必须**真的随事件发出去**。
        //   （上三条只证明"筛选函数选得对"，不证明"调用点用了它"——
        //   把 `candidateVaultIds(vaultId)` 换成 `emptyList()` 时，只有本条会红。）
        val viewModel = unlockViewModel(
            vaultFlow = {
                flowOf(
                    listOf(
                        vaultSummary(id = "target"),
                        vaultSummary(id = "other"),
                    ),
                )
            },
            scope = setOf("target", "other"),
        )
        advanceUntilIdle()

        val prompt = startAndCapturePrompt(viewModel)

        assertThat(prompt.rest).containsExactly("other")
    }

    @Test
    fun overrideScopeIsActuallyUsedByTheViewModel() = runTest {
        // ★ 结构门禁（#220）：本文件所有"确定性等待"都建立在两个前提上 ——
        //   ① `init` **没有**抢跑；② VM 真的把协程挂在我注入的 scope 上。
        //   任一不成立，"确定性等待"就是错觉（此前三次修复都栽在这里）。
        val viewModel = unlockViewModel(startObservers = false) { flowOf(lockedVaults) }

        // ① init 不得自启 —— 这是 #220 的正面判据。
        //   若有人把 seams 改回"构造后赋值的 var"，init 会立刻启动，本条必红。
        assertWithMessage("init 不得启动观察协程（接缝必须早于第一个协程）")
            .that(viewModel.probeObserversStarted())
            .isFalse()

        // ② 注入的作用域就是本测试的 TestScope（同一个 Job）。
        assertThat(viewModel.probeOwnScope().coroutineContext[Job])
            .isSameInstanceAs(coroutineContext[Job])

        // ③ 启动之后，guard 才置位。
        viewModel.startObservers()
        assertThat(viewModel.probeObserversStarted()).isTrue()
    }

    /**
     * 走到「弹认证」那一步并截获 [UnlockViewModel.Event.PromptForUnlock]。
     *
     * 为什么不能直接读 `state`：候选库是**随事件携带**的（`Event.PromptForUnlock.rest`），
     * 刻意不进 UiState（认证期间库列表可能变化，进 state 会让 UI 读到过期值）。
     * 故必须从事件流里取。
     */
    private suspend fun TestScope.startAndCapturePrompt(
        viewModel: UnlockViewModel,
    ): UnlockViewModel.Event.PromptForUnlock {
        val prompts = mutableListOf<UnlockViewModel.Event.PromptForUnlock>()
        // 收集必须在 `startLocalUnlock()` 之前就绪，故用 `backgroundScope`
        // （runTest 结束时会自动取消，不会让测试挂住）。
        val collector = backgroundScope.launch {
            viewModel.events.collect {
                if (it is UnlockViewModel.Event.PromptForUnlock) prompts += it
            }
        }
        // ⚠️ 必须先让收集协程真正**跑起来**再触发解锁：`backgroundScope` 上的
        //   `launch` 是惰性的（要等一次调度才执行到 `collect`），若紧接着就
        //   `startLocalUnlock()`，事件可能在**收集器挂上之前**就发出去了 —— 悬空事件被丢。
        runCurrent()
        check(collector.isActive) { "事件收集协程没起来" }
        viewModel.startLocalUnlock()
        // ★ #174：VM 的 scope 与后台调度器都换成了本测试的虚拟调度器，故这里推进的
        //   是**确定性的虚拟时间**，不需要再赌真实线程池的时序（旧写法是 `delay(1)`
        //   轮询 + 5s 超时，且在 CI 上会踩到被卸下的 `Dispatchers.Main`）。
        //
        //   为什么推 1ms 就够：`startBiometricUnlock` 的链路是
        //   `launch`（0ms）→ `withContext(io)` → `candidateVaultIds` 里 `Flow.first()`
        //   （0ms）→ `_events.send`（0ms）。没有一处 `delay`。
        //   ⚠️ 不要换成 `advanceUntilIdle()`：实测它会把事件推过 `Channel` 的
        //   缓冲刷新点，结果"事件已发出、`prompts` 仍为空"。
        advanceTimeBy(1)
        runCurrent()
        return prompts.singleOrNull()
            ?: error("没有收到 PromptForUnlock 事件（cipher 未就绪？）")
    }

    private fun TestScope.unlockViewModel(
        available: Boolean = true,
        scope: Set<String> = emptySet(),
        /**
         * 是否启动观察协程。**只验作用域注入的用例传 false**：
         * 它们不需要任何协程真的跑起来，而启动后一旦有续体落到
         * `Dispatchers.Main`（`@After resetMain()` 已卸下）就会偶发炸。
         */
        startObservers: Boolean = true,
        defaultVaultId: String? = null,
        viewLockedIds: Set<String> = emptySet(),
        autoViewLockedIds: Set<String> = emptySet(),
        vaultFlow: () -> Flow<List<VaultSummary>>,
    ): UnlockViewModel {
        val repository = mockk<VaultRepository>()
        every { repository.observeVaults() } answers { vaultFlow() }
        every { repository.fingerprintQuickUnlockAvailable(any()) } returns flowOf(available)
        // ★ #243：**入口判据**换成了 `quickUnlockEntryAvailable`（= 装过任意一把门锁），
        //   不再要求"该库已在范围里"（理由见 `VaultRepository.quickUnlockEntryAvailable`）。
        //   本文件里 `available` 这个参数现在代表"门锁装没装"。
        every { repository.quickUnlockEntryAvailable() } returns flowOf(available)
        // PIN 入口是**另一条独立**的可用性流：本文件测的是指纹入口，
        // 所以这里恒为 false（PIN 入口不渲染，不干扰断言）。要测 PIN 请另开用例。
        // 房子化后门锁是全局的（不再按库），无参。
        every { repository.pinLockAvailable() } returns flowOf(false)
        // 弹认证需要一个可用的 cipher：relaxed 的 mockk 无法返回非 null 的 javax 对象，
        // 故显式造一个未 init 的 AES Cipher（只被透传，不会被本层使用）。
        coEvery { repository.prepareFingerprintUnlock() } returns
            javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")

        val sessions = mockk<VaultSessionRepository>()
        every { sessions.observeViewLockedVaultIds() } returns flowOf(viewLockedIds)
        every { sessions.isViewLocked(any()) } answers { firstArg<String>() in viewLockedIds }
        // ★ #245：`viewLockAuto` 与 `viewLocked` 在**同一次**状态更新里写入，
        //   所以即使本文件测的是真锁分支，这条也必须给桩（否则 MockK 抛
        //   "no answer found" —— 它不是"多写了"，而是这条路径必经）。
        every { sessions.isAutoViewLocked(any()) } answers { firstArg<String>() in autoViewLockedIds }

        // 失效善后：本文件测的是「指纹入口显不显示」，一次都没走到门锁失败分支，
        // 故给 relaxed mock —— 真要测 rearm/降级分叉请用 `LocalUnlockFanoutTest`。
        val recovery = mockk<UnlockRecoveryRepository>(relaxed = true)
        // 房间信封重包：同上，本文件不覆盖 Stale 分支
        //（那条路径见 `StaleRoomResealTest`）。
        val reseal = mockk<RoomResealRepository>(relaxed = true)

        // 房间信封真源（2026-12-27 起候选库按真源筛，不再读 QUICK_UNLOCK_SCOPE 镜像）。
        val prefs = mockk<VaultixPreferences>(relaxed = true)
        coEvery { repository.quickUnlockEnrolledVaultIds() } returns scope
        // 目标库解析在无路由参数时要问默认库（2026-12-21 冷启动默认库修复）。
        every { prefs.defaultVaultId } returns flowOf(defaultVaultId)

        // ★ #220：接缝必须**作为构造参数**传进去。
        //
        //   从前是构造后给 var 赋值，而 `init` 在**构造期间**就跑 ——
        //   那一刻字段恒为 null ⇒ `init` 总是抢先用 `viewModelScope`（`Dispatchers.Main`）
        //   启动观察协程，而 `observersStarted` 的 CAS 又让下面那次 `startObservers()`
        //   静默返回。于是：注入从未生效，CI 偶发踩被卸下的 `Dispatchers.Main`。
        //   详见 `UnlockViewModelSeams` 的 KDoc。
        val seams = UnlockViewModelSeams().apply {
            // ⚠️ 必须写 `this.scope`：外层函数有个同名参数 `scope: Set<String>`（候选库范围），
            //    裸 `scope =` 会被解析成给那个 val 赋值 ⇒ 编译期 "val cannot be reassigned"。
            this.scope = this@unlockViewModel
            // 后台调度器：虚拟时钟要能推得动。
            io = StandardTestDispatcher(testScheduler)
            // IO 段拦截：`StandardTestDispatcher` 跑任务时不恢复拦截器 ⇒ 续体恢复时
            // 会去问 `Dispatchers.Main`；传一个非 `TestDispatcher` 子类的实例让它
            // **内联执行且不改上下文**，续体恢复时拦截器还在 ⇒ 全程不碰 Main（#176）。
            ioContextOverride = StandardTestDispatcher(testScheduler)
        }
        return UnlockViewModel(
            SavedStateHandle(),
            repository,
            sessions,
            recovery,
            reseal,
            prefs,
            textContext(),
            seams,
        ).also {
            // 接缝已在构造期就绪 ⇒ init 不会自启，这里才是唯一的启动点。
            if (startObservers) it.startObservers()
        }
    }

    private fun vaultSummary(id: String, unlocked: Boolean = false) = VaultSummary(
        id = id,
        kind = VaultKind.BITWARDEN,
        name = "示例库",
        account = "user@example.com",
        origin = "https://vault.example.com",
        unlocked = unlocked,
    )

    private companion object {
        /** 让"晚到的发射"与"立即返回的发射"之间的先后关系明确，不依赖实现细节的时序。 */
        const val VaultIdArrivesLateMillis = 50L
    }
    /** 只给 ViewModel 解析文案用的假 Context：返回资源**名**，让断言能看出取的是哪条。 */
    private fun textContext(): android.content.Context {
        val ctx = mockk<android.content.Context>(relaxed = true)
        every { ctx.getString(any()) } answers { resourceName(firstArg()) }
        every { ctx.getString(any(), *anyVararg()) } answers { resourceName(firstArg()) }
        return ctx
    }

    /**
     * 把资源 id 反射回**符号名**。
     *
     * ⚠️ 为什么不用 Robolectric 的 `context.getString` 真解析：本模块单测不跑
     * Android 运行时（全是纯 JVM + mockk），引 Robolectric 是为了这一件事付整个
     * 运行时的代价。而断言真正关心的是"用的是哪条资源"，不是"那条资源的中文写了什么"
     * —— 后者一改文案就会红，反而把文案钉死在测试里（那正是 §3.4 要治的病）。
     */
    private fun resourceName(id: Int): String =
        io.vaultix.vaultix.R.string::class.java.fields
            .firstOrNull { it.getInt(null) == id }
            ?.name
            ?: "unknown_$id"

}
