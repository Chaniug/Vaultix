package io.vaultix.vaultix.ui.totp

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.vaultix.vaultix.ui.common.LocalScrollTopTick
import io.vaultix.vaultix.ui.common.ScrollToTopEffect
import io.vaultix.vaultix.ui.glass.vaultixHazeSourceFromLocal
import io.vaultix.common.OtpType
import io.vaultix.common.TotpConfig
import io.vaultix.common.TotpGenerator
import io.vaultix.model.VaultItem
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.glass.GlassFab
import io.vaultix.vaultix.ui.glass.GlassIconButton
import io.vaultix.vaultix.ui.common.DialogTextButton
import io.vaultix.vaultix.ui.common.CloudSyncIcon
import io.vaultix.vaultix.ui.common.DockInsetSnackbarHost
import io.vaultix.vaultix.ui.common.EmptyState
import io.vaultix.vaultix.ui.common.EntryCard
import io.vaultix.vaultix.ui.common.EntryCardIconSpacing
import io.vaultix.vaultix.ui.common.EntryCardTextSpacing
import io.vaultix.vaultix.ui.common.EntryCardTitleLineHeight
import io.vaultix.vaultix.ui.common.SaveTargetVault
import io.vaultix.vaultix.ui.common.SaveTargetSection
import io.vaultix.vaultix.ui.common.multiVaultFailureMessage
import io.vaultix.vaultix.ui.common.multiVaultPartialMessage
import io.vaultix.vaultix.ui.common.multiVaultSavedMessage
import io.vaultix.vaultix.ui.common.rememberSaveTargetSelection
import io.vaultix.vaultix.ui.common.PressAndSwipeToDelete
import io.vaultix.vaultix.ui.common.SelectionActionBar
import io.vaultix.vaultix.ui.common.SiteIconByHost
import io.vaultix.vaultix.ui.common.TopBarTitle
import io.vaultix.vaultix.ui.common.VaultixExpressiveTopBar
import io.vaultix.vaultix.ui.shell.BottomDockOccupiedHeight
import io.vaultix.vaultix.ui.common.FormGroupCard
import io.vaultix.vaultix.ui.common.FieldIcon
import io.vaultix.vaultix.ui.common.FormFieldText
import io.vaultix.vaultix.ui.common.FullScreenDialogShell
import io.vaultix.vaultix.ui.common.VaultixSearchTopAppBar
import io.vaultix.vaultix.ui.common.rememberDiscardGate
import io.vaultix.vaultix.ui.common.rememberImmersiveBarPadding
import io.vaultix.vaultix.ui.common.TopBarState
import io.vaultix.vaultix.ui.common.rememberScrollCollapseFraction
import io.vaultix.vaultix.ui.common.toggleSelection
import io.vaultix.vaultix.ui.common.VaultixWavyProgress
import io.vaultix.vaultix.ui.qr.QrScannerContent
import io.vaultix.vaultix.ui.theme.UiSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * 验证码统一界面（对齐 Bitwarden 的 TOTP 总览 + Bastion 独立验证器视图）。
 *
 * - 实时滚动验证码（逐秒刷新 + 进度条），点按复制当前码；
 *   **当前码剩余 ≤5 秒时，复制的是下一个码**（对齐 Bastion `codeToCopy`，
 *   2026-09-18 用户要求）——避免用户粘过去时那个码已经失效；
 * - 搜索发行方/账号；
 * - 条目分「已绑定 / 独立」两种徽标；独立项可「绑定到密码条目」；
 * - 编辑 / 删除；右下角新增独立验证码；
 * - 顶栏「通行密钥」按钮进入通行密钥列表（PasskeysRoute）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TotpCodesScreen(
    onBack: () -> Unit,
    onOpenPasskeys: () -> Unit,
    /** 主界面 Tab 内嵌模式：隐藏返回键与 FAB（「+」由底部导航条统一承载）。 */
    embedded: Boolean = false,
    /** 外部「+」请求计数：非零即打开新建 TOTP 表单。 */
    addRequest: Int = 0,
    onAddConsumed: () -> Unit = {},
    /** 底部叠层悬浮栏占用的高度（宿主给；非内嵌时为 0）——列表要留出它，否则末条被压住。 */
    bottomInset: Dp = 0.dp,
    viewModel: TotpCodesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 提到 Scaffold 外：底部批量操作条（全选 / 已选数）也要用它，
    // 与列表同源才不会出现「底栏说全选了、列表没勾上」。
    // ⚠️ 基于已收集的 `state`（Compose State）派生，而非 `viewModel.filteredEntries()`
    // 直读 `_state.value`——后者不感知快照，Tab 切换时偶发不刷新
    // （用户反馈「密码页新建的含验证码条目，在验证码页搜不到」）。
    val entries = rememberTotpEntries(state)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // 提前解析：下面的回调不是 composable，拿不到 `stringResource`。
    val copiedNextHint = stringResource(R.string.totp_copied_next)
    var searchActive by rememberSaveable { mutableStateOf(false) }
    // 搜索态自己消费返回手势：主界面是根路由（栈里没有上一层），不拦就会直接退回桌面。
    BackHandler(enabled = searchActive) {
        searchActive = false
        viewModel.setQuery("")
    }
    var editing by remember { mutableStateOf<TotpEntry?>(null) }
    var binding by remember { mutableStateOf<TotpEntry?>(null) }
    var importOpen by remember { mutableStateOf(false) }
    // 长按多选（对齐 Bastion：长按条目 → 选择框 + 底部批量条）。
    // 用「集合非空」当开关，省掉一个必须与它同步的布尔量（两者不一致是最容易出的错）。
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    val selectionMode = selectedIds.isNotEmpty()
    // 多选态优先吃掉返回手势：否则一按返回就整页退出，前面勾的条目全白勾了。
    BackHandler(enabled = selectionMode) { selectedIds = emptySet() }

    // 实时时钟：每秒推进，驱动所有验证码滚动刷新（见 [TotpTickerEffect]）。
    // ⚠️ 2026-12-23 省电：存成 State 对象向下传，不在本 composable 里拆箱读取 ——
    //    否则秒针每跳一次都会重组整个页面（Scaffold / 顶栏 / 弹层 / 列表定义全重算）；
    //    现在只有真正读 `.value` 的进度条与各行的派生状态响应 tick。
    val nowSeconds = remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    TotpTickerEffect { nowSeconds.longValue = it }

    // 底部导航条「+」→ 打开新建 TOTP 表单（Tab 内嵌时不展示自己的 FAB）
    LaunchedEffect(addRequest) {
        if (addRequest > 0) {
            editing = TotpEntry.empty()
            onAddConsumed()
        }
    }
    // 每次进入组合都刷新一次活跃库：锁屏恢复 / 同步完成后 `activeVaultId` 可能
    // 仍是 null，导致 vaultIdState 为 ""、验证码列表空白（见 ViewModel.refresh 注释）。
    LaunchedEffect(Unit) { viewModel.refresh() }

    Scaffold(
        // 悬浮底栏是叠层（不在 Scaffold.bottomBar）⇒ Snackbar 默认落屏幕底部会被胶囊遮住；
        // 按 bottomInset 抬到 Dock 之上（同 SelectionActionBar 的 dockInset 做法，2026-12-21）。
        snackbarHost = { DockInsetSnackbarHost(snackbarHostState, bottomInset) },
        // 顶栏改为**浮在内容之上**的画法（沉浸式，见 [VaultixExpressiveTopBar]）：
        // Scaffold 不再为顶栏预留空间，状态栏内边距由顶栏自己处理。
        contentWindowInsets = if (searchActive) {
            ScaffoldDefaults.contentWindowInsets
        } else {
            WindowInsets(0, 0, 0, 0)
        },
        topBar = {
            // 搜索态仍需固定高度顶栏（输入框不能塞进会折叠的大标题里）。
            if (searchActive) {
                VaultixSearchTopAppBar(
                    searchTerm = state.query,
                    placeholder = stringResource(R.string.totp_search_hint),
                    onSearchTermChange = viewModel::setQuery,
                    onClose = {
                        searchActive = false
                        viewModel.setQuery("")
                    },
                    clearIconContentDescription = stringResource(R.string.items_search_clear),
                    scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(),
                )
            }
        },
        floatingActionButton = {
            if (!embedded) {
                GlassFab(
                    icon = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.totp_add_title),
                    onClick = { editing = TotpEntry.empty() },
                )
            }
        },
        // 多选态才出现：平时不占一寸屏幕（对齐 Bastion 底部批量操作条的出现时机）。
        bottomBar = {
            if (selectionMode) {
                TotpSelectionBar(
                    entries = entries,
                    selectedIds = selectedIds,
                    onSelectionChange = { selectedIds = it },
                    onDelete = { victims ->
                        victims.forEach(viewModel::deleteTotp)
                        selectedIds = emptySet()
                    },
                )
            }
        },
    ) { padding ->
        val listState = rememberLazyListState()
        ScrollToTopEffect(LocalScrollTopTick.current) { listState.animateScrollToItem(0) }
        val (collapse, barPadding) = TopBarState.rememberFor(listState)
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            // ⚠️ 搜索态必须归零：此时 Scaffold 已按 `ScaffoldDefaults.contentWindowInsets`
            // 为搜索顶栏预留了高度，这里再叠一次就是「双重留白」= 纯黑大横幅。
            //
            // ⚠️ 让位**必须做在滚动内容里**（`contentPadding` / 列表首项），不能做在滚动容器外
            // 的 `Column.padding(top)`：做在外面，整页（含进度条）被永久下压，内容永远画不到
            // 顶栏区域 ⇒「收起后顶栏透明、内容从下方穿过」不成立 = 用户反馈的「验证码页不沉浸」。
            // 这与密码页 [ItemsList] 的写法是同一条约束（`.ai/ISSUES.md` #67）。
            val topInset = if (searchActive) 0.dp else barPadding + Spacing.sm
            Box(modifier = Modifier.fillMaxSize().vaultixHazeSourceFromLocal()) {
                TotpBody(
                state = state,
                entries = entries,
                listState = listState,
                nowSeconds = nowSeconds,
                collapse = collapse,
                selectionMode = selectionMode,
                selectedIds = selectedIds,
                topInset = topInset,
                bottomInset = bottomInset,
                onOpenPasskeys = onOpenPasskeys,
                onToggleSelect = { id -> selectedIds = toggleSelection(selectedIds, id) },
                onEdit = { entry -> editing = entry },
                onDeleteEntry = { entry ->
                    // 删完必须把 id 从选中集合里摘掉，否则底栏还会统计一条已不存在的条目。
                    selectedIds = selectedIds - entry.itemId
                    viewModel.deleteTotp(entry)
                },
                // 两个**展示偏好**（2026-09-21）：隐藏数字 / 临期是否换码。
                // 由 ViewModel 从偏好层下发，界面只消费、不自己读偏好。
                codesHidden = state.codesHidden,
                copyNextOnExpiring = state.copyNextOnExpiring,
                onBind = { entry -> if (!entry.bound) binding = entry },
                onCopy = viewModel::copyCode,
                // 临期换码时提示一句（文案在 [TotpBody] 里解析；这里只给出口）。
                // 用页面级 `snackbarHostState`——它本来就为「批量导入结果」存在，
                // 复用而不新增一个宿主，避免屏幕上出现两块 Snackbar 底板。
                onCopyNext = {
                    scope.launch { snackbarHostState.showSnackbar(copiedNextHint) }
                },
                )
            }
            if (!searchActive) {
                TotpOverlayTopBar(
                    collapseFraction = collapse,
                    embedded = embedded,
                    codesHidden = state.codesHidden,
                    onToggleCodesHidden = { viewModel.setCodesHidden(!state.codesHidden) },
                    onBack = onBack,
                    onSearch = { searchActive = true },
                    onImport = { importOpen = true },
                )
            }
        }
    }

    TotpDialogs(
        editing = editing,
        binding = binding,
        importOpen = importOpen,
        viewModel = viewModel,
        snackbarHostState = snackbarHostState,
        onEditingChange = { editing = it },
        onBindingChange = { binding = it },
        onImportOpenChange = { importOpen = it },
    )
}

/**
 * 由已收集的 [TotpCodesViewModel.UiState] 派生「当前要展示的验证码条目」。
 *
 * 必须吃 `state.items` / `state.query` 两个 Compose State（而非 `viewModel.filteredEntries()`
 * 直读 `_state.value`）——后者不感知快照，Tab 切换 / `SaveableStateProvider` 恢复时偶发不刷新
 * （用户反馈「密码页新建的含验证码条目，在验证码页搜不到」）。`remember` 把派生结果绑定到这两个
 * 输入：任一变化即重算，且不会因选区等无关状态变化而白算。抽成 helper 也是为了给主 composable
 * 瘦身、守 detekt `LongMethod ≤150`。
 */
@Composable
private fun rememberTotpEntries(state: TotpCodesViewModel.UiState): List<TotpEntry> =
    remember(state.items, state.query) {
        state.items.toTotpEntries().filter { it.matches(state.query) }
    }

/**
 * 每秒推进一次的时钟（驱动所有验证码滚动刷新）。
 *
 * 抽出来是为了把「重读一次时间」这件事从主 composable 里挪走 —— 主函数要守
 * detekt `LongMethod ≤150`。
 */
@Composable
private fun TotpTickerEffect(onTick: (Long) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        // 页面不可见时让时钟挂起：否则后台仍每秒重组一次整页 TOTP 列表，
        // 所有可见条目跟着重算一遍验证码，纯属空转耗电。
        // repeatOnLifecycle 每次回到 STARTED 都会重新执行 block ⇒ 回前台立即补一次
        // 当前时间，不会出现「切回来还显示旧秒数」的窗口；前台每秒 tick 的节奏不变。
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                onTick(System.currentTimeMillis() / MILLIS_PER_SECOND)
                delay(TOTP_TICK_MS)
            }
        }
    }
}

/**
 * 空态正文（整页为空 / 筛选后为空两个面孔）。
 *
 * 两个分支的差别只在 [title] 传不传，但重复两遍 `Column + padding(topInset)` 会
 * 让主 composable 越 detekt `LongMethod` 门禁；且「空态要让开顶栏高度」这条约束
 * 本就该只写一次。
 */
/**
 * 加载中占位（冷启动 / 解锁后条目流尚未发首帧）。
 *
 * ⚠️ 它存在的**唯一**理由：不要把"还没加载完"显示成"还没有验证码"（见 `UiState.loading`）。
 * 刻意只放一个转圈、不做骨架屏 —— 这一屏通常只有几百毫秒，骨架屏反而容易被读成"内容错位"。
 */
/**
 * 验证码页主体：**四个空态 + 列表**的完整分流（从 [TotpCodesScreen] 抽出）。
 *
 * 四个 `when` 分支的顺序**有语义**，不能重排：
 * 1. `loading` —— 流还没发首帧（冷启动 1~2 秒的假空态）；
 * 2. `unlocked == false` —— 库锁着（条目都在，只是读不出来）；
 * 3. `items.isEmpty()` —— 真的没有验证码；
 * 4. `entries.isEmpty()` —— 有验证码但被搜索词筛没了。
 *
 * 抽出来的直接原因：内联这几处会把 [TotpCodesScreen] 顶破 detekt 的
 * LongMethod（实测 153 > 150）与 CyclomaticComplexMethod（15 > 14）。
 */
@Composable
private fun TotpBody(
    state: TotpCodesViewModel.UiState,
    entries: List<TotpEntry>,
    listState: LazyListState,
    nowSeconds: State<Long>,
    collapse: Float,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    topInset: Dp,
    bottomInset: Dp,
    onOpenPasskeys: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onEdit: (TotpEntry) -> Unit,
    onDeleteEntry: (TotpEntry) -> Unit,
    onBind: (TotpEntry) -> Unit,
    onCopy: (String) -> Unit,
    /**
     * 「临期时复制了下一个码」的轻提示出口。
     *
     * 由 [TotpCodesScreen] 注入（它持有 `snackbarHostState`），而不是在这里就地拿 ——
     * [TotpBody] 只负责列表与空态分流，不该知道 SnackbarHost 在哪。
     * **只有这一条路径提示**，普通复制保持安静（2026-09-13 用户明确要求去掉复制提示；
     * 这里提示的不是"复制成功了"，而是"你复制的和屏幕上显示的不是同一个"，
     * 属于必须说明的例外）。
     */
    onCopyNext: () -> Unit,
    /** 隐藏验证码数字（用户偏好，2026-09-21；只影响渲染）。 */
    codesHidden: Boolean,
    /** 临期是否改复制下一个码（用户偏好，2026-09-21）。 */
    copyNextOnExpiring: Boolean,
) {
    when {
        // ⚠️ **必须排在空态前面**：冷启动 / 解锁后条目流还没发首帧时，
        // `state.items` 同样是空的 —— 若直接落进 `TotpEmptyBody`，用户看到的就是
        // 「还没有验证码」这个**假状态**（实测 1~2 秒才变真）。
        // 这就是用户报的「冷启动瞬间点验证码页有 1~2 秒空白」。
        state.loading -> TotpLoadingBody()

        // ⚠️ 与密码页同一类坑（2026-09-15 用户报的「切到 KDBX 后验证码页也全白」）：
        // 活跃库锁定时条目流必然是空的，但**不能说「还没有验证码」**——
        // 那同样是假状态。锁定时要如实说"锁着"。
        state.unlocked == false -> TotpEmptyBody(
            topInset = topInset,
            title = stringResource(R.string.items_locked_title),
            message = stringResource(R.string.items_locked_body),
        )

        state.items.isEmpty() -> TotpEmptyBody(
            topInset = topInset,
            title = stringResource(R.string.totp_empty_title),
            message = stringResource(R.string.totp_empty_body),
        )

        entries.isEmpty() -> TotpEmptyBody(
            topInset = topInset,
            message = stringResource(R.string.totp_empty_body),
        )

        else -> LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // 与密码列表同一套留白结构（卡片不再自带外边距，见 [EntryCard]）。
            // 顶部 = 状态栏 + 顶栏高（随收起动画变短）；
            // 底部留出叠层悬浮底栏的高度，否则最后一条被胶囊压住。
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = topInset,
                end = Spacing.lg,
                bottom = Spacing.sm + bottomInset,
            ),
            verticalArrangement = Arrangement.spacedBy(TOTP_CARD_GAP),
        ) {
            // 整页一条倒计时进度条，「通行密钥」入口挂在它右侧。
            // 作为**列表首项**：随滚动一起滑走，于是收起后内容能穿过透明顶栏 ——
            // 沉浸感与进度条收起是同一个动作（见 [TotpPageProgress] 的折叠包装）。
            item(key = "page_progress") {
                TotpPageProgress(
                    entries = entries,
                    nowSeconds = nowSeconds,
                    collapseFraction = collapse,
                    onOpenPasskeys = onOpenPasskeys,
                )
            }
            items(entries, key = { it.itemId }) { entry ->
                TotpRow(
                    entry = entry,
                    nowSeconds = nowSeconds,
                    serverOrigin = state.serverOrigin,
                    actions = TotpRowActions(
                        isSelectionMode = selectionMode,
                        isSelected = entry.itemId in selectedIds,
                        // 缺省 true：新建刚可见、还没入队的那一瞬间不该闪一下「未同步」。
                        synced = state.syncStates[entry.itemId] ?: true,
                        onToggleSelect = { onToggleSelect(entry.itemId) },
                        onEdit = { onEdit(entry) },
                        onDelete = { onDeleteEntry(entry) },
                        onBind = { onBind(entry) },
                        onCopy = onCopy,
                        onCopyNext = onCopyNext,
                        copyNextOnExpiring = copyNextOnExpiring,
                        codesHidden = codesHidden,
                    ),
                )
            }
        }
    }
}

@Composable
private fun TotpLoadingBody() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        VaultixWavyProgress()
    }
}

@Composable
private fun TotpEmptyBody(topInset: Dp, message: String, title: String? = null) {
    Column(modifier = Modifier.fillMaxSize().padding(top = topInset)) {
        if (title == null) {
            EmptyTotpState(message = message)
        } else {
            EmptyTotpState(title = title, message = message)
        }
    }
}

/**
 * 多选态的底部批量操作条（仅此时出现）。
 *
 * 抽出来是为了把 [TotpCodesScreen] 压回 detekt `LongMethod ≤150` 门禁内 ——
 * 「全选 / 清空 / 删除」三组动作在这里闭环，主函数只留一个状态出口。
 */
@Composable
private fun TotpSelectionBar(
    entries: List<TotpEntry>,
    selectedIds: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    onDelete: (List<TotpEntry>) -> Unit,
) {
    SelectionActionBar(
        selectedCount = selectedIds.size,
        // ⚠️ 主 Tab 页底部有悬浮 Dock（叠层不让位）⇒ 必须让出这块高度，
        //    否则操作栏被压在 Dock 底下（用户反馈「看不到也点不到」）。
        dockInset = BottomDockOccupiedHeight,
        onClear = { onSelectionChange(emptySet()) },
        onDelete = { onDelete(entries.filter { it.itemId in selectedIds }) },
    )
}

/**
 * 浮在内容之上的大标题顶栏（沉浸式，见 [VaultixExpressiveTopBar]）。
 *
 * 与 [TotpSelectionBar] 同理：主 composable 的行数与圈复杂度都要留给门禁，
 * 顶栏这种自成一体的区块抽出去最省事，也不损失可读性。
 */
@Composable
private fun BoxScope.TotpOverlayTopBar(
    collapseFraction: Float,
    embedded: Boolean,
    codesHidden: Boolean,
    onToggleCodesHidden: () -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onImport: () -> Unit,
) {
    VaultixExpressiveTopBar(
        title = TopBarTitle(stringResource(R.string.totp_screen_title)),
        collapseFraction = collapseFraction,
        modifier = Modifier.align(Alignment.TopCenter),
        // ★ 2026-09-21：点标题「验证码」切换数字显隐（用户要求）。
        // 复用组件自带的 `onTitleClick` / `titleExpanded` —— 列表页正是用它做「点库名展开快捷筛选」，
        // 所以**箭头、点击、无障碍提示都是现成的**，与密码条目页是同一套交互词汇。
        // ⚠️ 语义映射：`titleExpanded` = 「已展开（箭头朝上，可收起）」
        //    ⇒ 展开时传 true、隐藏时传 false。
        onTitleClick = onToggleCodesHidden,
        titleExpanded = !codesHidden,
        titleClickHint = stringResource(
            if (codesHidden) R.string.totp_title_hint_show else R.string.totp_title_hint_hide,
        ),
        navigationIcon = if (embedded) {
            null
        } else {
            {
                GlassIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                )
            }
        },
        actions = {
            // 2026-12-22：顶栏按钮液态玻璃化（开启时走玻璃珠，关闭时回退裸图标）。
            GlassIconButton(
                icon = Icons.Filled.Search,
                contentDescription = stringResource(R.string.totp_search_hint),
                onClick = onSearch,
            )
            GlassIconButton(
                icon = Icons.Filled.FileDownload,
                contentDescription = stringResource(R.string.totp_import_button),
                onClick = onImport,
            )
        },
    )
}

/**
 * 三个对话框（编辑 / 绑定密码条目 / 导入）。
 *
 * 抽出来是为让 [TotpCodesScreen] 守住 detekt 门禁（2026-09-12：主函数曾达 151 行 /
 * 圈复杂度 15，均超阈值 —— 上一轮加 `embedded` / `addRequest` 参数时被推过线）。
 * 对话框本身是独立交互单元，与页面骨架无耦合，拆出后主函数只剩「骨架 + 状态分发」。
 */
@Composable
private fun TotpDialogs(
    editing: TotpEntry?,
    binding: TotpEntry?,
    importOpen: Boolean,
    viewModel: TotpCodesViewModel,
    snackbarHostState: SnackbarHostState,
    onEditingChange: (TotpEntry?) -> Unit,
    onBindingChange: (TotpEntry?) -> Unit,
    onImportOpenChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val saveTargets by viewModel.saveTargets.collectAsStateWithLifecycle()
    // 保存结果提示（多库部分失败 / 失败必须可见）：复用页面唯一 Snackbar 宿主。
    LaunchedEffect(viewModel) {
        viewModel.saveEvents.collect { event ->
            val message = when (event) {
                is TotpCodesViewModel.SaveEvent.SavedToVaults ->
                    multiVaultSavedMessage(context, event.vaultNames)
                is TotpCodesViewModel.SaveEvent.PartiallySaved ->
                    multiVaultPartialMessage(context, event.savedVaultNames, event.failed)
                is TotpCodesViewModel.SaveEvent.AllFailed ->
                    resources.getString(
                        R.string.item_save_failed,
                        multiVaultFailureMessage(context, event.failed),
                    )
                is TotpCodesViewModel.SaveEvent.Failed ->
                    resources.getString(
                        R.string.item_save_failed,
                        event.message ?: resources.getString(R.string.error_unknown_no_detail),
                    )
            }
            snackbarHostState.showSnackbar(message)
        }
    }
    editing?.let { entry ->
        TotpEditDialog(
            entry = entry,
            // 编辑既有验证码永远只改当前库：不显示多选目标（空列表 ⇒ 组件不渲染）。
            saveTargets = if (entry.totpRaw.isEmpty()) saveTargets else emptyList(),
            currentVaultId = viewModel.vaultId,
            onDismiss = { onEditingChange(null) },
            onSave = { issuer, account, config, targets ->
                viewModel.saveTotp(
                    entryId = entry.itemId.takeIf { it.isNotEmpty() && entry.totpRaw.isNotEmpty() },
                    issuer = issuer,
                    account = account,
                    config = config,
                    targetVaultIds = targets,
                )
                onEditingChange(null)
            },
            onDelete = if (entry.totpRaw.isNotEmpty()) {
                {
                    viewModel.deleteTotp(entry)
                    onEditingChange(null)
                }
            } else {
                null
            },
        )
    }

    binding?.let { entry ->
        LoginPickerDialog(
            candidates = viewModel.loginCandidates(entry.itemId),
            onDismiss = { onBindingChange(null) },
            onPick = { login ->
                viewModel.bindStandaloneToLogin(entry, login.id)
                onBindingChange(null)
            },
        )
    }

    if (importOpen) {
        ImportDialogWithOutcome(
            viewModel = viewModel,
            snackbarHostState = snackbarHostState,
            onSingle = { onEditingChange(it) },
            onDismiss = { onImportOpenChange(false) },
        )
    }
}

/**
 * 空态 / 锁定态。
 *
 * ★ 2026-10-19：改用统一的 [EmptyState]（审计 §2.6）。
 *
 * ⚠️ 这里**必须**保持"标题可空"这一条：验证码页的「锁定」态只给一句
 * 「已锁定，解锁后查看验证码」，标题留空是有意的 —— 那种情况下用户已经在解锁页
 * 看过标题了，再来一个标题是重复。`title` 为空时退化成"只有正文"，
 * 由 [EmptyState] 的 `title` 必填位承接一个空串之外的做法：**直接传 message 当标题**
 * （见下面两处调用点的 `if` 分支），这样空态永远不会出现"没有标题"的形态。
 */
@Composable
private fun EmptyTotpState(title: String? = null, message: String) {
    EmptyState(title = title ?: message, body = if (title == null) null else message)
}

/**
 * 单个验证码行：实时码 + 整页进度条 + 长按多选。
 *
 * ## 按钮精简（2026-09-13，对齐 Bastion `TotpCodeCard`）
 * 此前卡片底部挂着「复制 / 编辑 / 移除 / 绑定」四个按钮，其中：
 * - **复制图标**多余 —— 整行点击就是复制（上游同款），再画一个图标是同一个动作的第二个入口；
 * - **编辑 / 移除 / 绑定**属于低频动作，直接铺在卡片上会把「一眼要读的验证码」挤下去。
 * 上游把它们收进右上角 `MoreVert` 下拉菜单，本行照此办理；选择态下同一个位置换成
 * `Checkbox`（点击整行即勾选）。
 *
 * @param isSelectionMode 是否处于多选态（决定点击语义与右上角控件）。
 * @param isSelected 本行是否被勾选。
 * @param onToggleSelect 切换本行勾选（长按 = 勾选本行并进入多选态）。
 */
/**
 * 单条验证码行的交互与状态打包（见 [TotpRow] 的参数说明）。
 *
 * 只是参数聚合，不含行为 —— 定义为 `private data class` 而非 interface，
 * 是为了让它能继续留在同一个文件里、不改动任何可见性。
 */
private data class TotpRowActions(
    val isSelectionMode: Boolean,
    val isSelected: Boolean,
    val synced: Boolean,
    val onToggleSelect: () -> Unit,
    val onDelete: () -> Unit,
    val onEdit: () -> Unit,
    val onBind: () -> Unit,
    val onCopy: (String) -> Unit,
    /**
     * 「临期时复制了下一个码」的通知（只用于提示，不携带内容）。
     *
     * 与 [onCopy] 分开而不是给它加个布尔参数：两者是**不同的语义** ——
     * [onCopy] 是"把这段文本放进剪贴板"，本项是"刚才那一下换码了，你看到的和复制的不是同一个"。
     * 收进 [TotpRowActions] 而非做成第 5 个参数，也是为了让 [TotpRow] 继续守住
     * detekt `LongParameterList ≤8`。
     */
    val onCopyNext: () -> Unit,
    /**
     * 临期（剩余 ≤ 警示阈值）时是否改复制**下一个**码（用户偏好，2026-09-21 加开关）。
     *
     * ⚠️ 与 [onCopyNext] 分工不同：那个是"换码了，告知一声"的**回调**，本项是"要不要换"的**开关**。
     */
    val copyNextOnExpiring: Boolean,
    /**
     * 是否隐藏验证码数字（用户偏好，2026-09-21）。
     *
     * ⚠️ **只影响渲染**：`code` 的原始值仍会原样交给 [onCopy] / 自动填充 ——
     * 这是"隐藏不影响复制与填充"这条验收项的落点。
     */
    val codesHidden: Boolean,
)

/**
 * 屏幕上要显示的验证码串（隐藏偏好打开时只留前几位）。
 *
 * ⚠️ **先遮罩、再分组**：反过来会把 [groupCode] 插进去的空格也算进长度，
 * 保留位数就会算错（6 位分组后是 `123 456` 共 7 字符 ⇒ 会多留一位）。
 * ⚠️ 只影响**显示**；复制与自动填充一律用**原始**码（见 [TotpGenerator.mask] 的 KDoc）。
 */
private fun displayCode(code: String, hidden: Boolean): String =
    if (hidden) groupCode(TotpGenerator.mask(code)) else groupCode(code)

/**
 * 「下一个码」预览要显示的串。
 *
 * ⚠️ 隐藏时**必须一起遮**：下一个码同样是**有效验证码**（一秒后就变成当前码），
 * 只遮当前码等于没遮。
 */
private fun previewNextCode(code: String, hidden: Boolean): String =
    if (hidden) TotpGenerator.mask(code) else code

/**
 * 构造「点一下复制」的动作。
 *
 * ★ 2026-09-21 修掉一处**谎报成功**：原实现是
 * `{ if (isExpiring) onCopyNext() else onCopy(code) }` —— 临期分支**只调了提示回调**
 * （调用点把它接到 Snackbar），**根本没有把码放进剪贴板**；配套算出来的 `codeToCopy`
 * 因此成了**死变量**。用户点下去看到「已复制下一个验证码」，粘出来却是空的。
 * ⇒ 正确顺序是「**先复制、再提示**」，且两者必须由**同一个判据**派生，否则还会劈叉。
 *
 * 抽成独立函数还有个次要好处：让 [TotpRow] 的 `if/else` 少两处，
 * 守住 detekt `CyclomaticComplexMethod ≤14`。
 *
 * @param copyNextOnExpiring 用户偏好（设置页可关）。关掉时临期也复制当前码，**且不提示**
 *   —— 因为压根没发生换码，提示会变成另一种谎报。
 */
private fun copyAction(
    code: String,
    nextCode: String,
    isExpiring: Boolean,
    copyNextOnExpiring: Boolean,
    onCopy: (String) -> Unit,
    onCopyNext: () -> Unit,
): () -> Unit = if (copyNextOnExpiring && isExpiring) {
    {
        onCopy(nextCode)
        onCopyNext()
    }
} else {
    { onCopy(code) }
}

@Composable
private fun TotpRow(
    entry: TotpEntry,
    nowSeconds: State<Long>,
    serverOrigin: String?,
    /**
     * 本行的交互与状态（勾选态 / 云同步 / 四个回调）。
     *
     * 打成一个包传入是为了守住 detekt `LongParameterList ≤8` —— 逐项摊开是 12 个参数。
     * 这些量本就是「这一行怎么表现、被点了做什么」的一个整体，收拢语义上也更顺。
     */
    actions: TotpRowActions,
) {
    val isSelectionMode = actions.isSelectionMode
    val isSelected = actions.isSelected
    val synced = actions.synced
    val onToggleSelect = actions.onToggleSelect
    val onDelete = actions.onDelete
    val onEdit = actions.onEdit
    val onBind = actions.onBind
    val onCopy = actions.onCopy
    val onCopyNext = actions.onCopyNext
    val config = entry.toConfig()
    val isHotp = entry.type == OtpType.HOTP
    // ⚠️ 2026-12-23 降功耗：不再每秒重算 HMAC。
    //    旧写法直接吃 `nowSeconds: Long`，秒针一跳整行重组并重算「当前码 + 下一个码」
    //    两次 HMAC —— 而验证码本身每周期（通常 30s）才变一次。
    //    现在只订阅 `step`（时间步）与 `isExpiring`（临期布尔）两个派生状态：
    //    · step 只在跨周期时变 ⇒ 每周期只算一次当前码 + 一次下一个码；
    //    · isExpiring 只在进入/离开最后 5 秒时翻转；
    //    · HOTP 完全不依赖时间，step 恒 0，不再随秒重组。
    //    `nowSeconds` 仍是同一份秒级时钟（不新增定时器），只是读得足够深。
    val stepSeconds = totpStepSeconds(entry)
    val step by remember(config, nowSeconds) {
        derivedStateOf { if (isHotp) 0L else nowSeconds.value / stepSeconds }
    }
    // ★ `generateUi` 而非 `generate`（2026-10-10）：失败返回 **null**，而不是一个静态的
    //   占位码。原先走 `generate` 时，一条密钥坏掉的条目会显示**永不变化的 `000000`**，
    //   页面不报错、也不提示 ⇒ 用户一遍遍复制这个死码，还以为是自己或对方站点的问题。
    //   现在 null 会一路落到下面的错误态（[TotpCodeUnavailable]），把话说清楚。
    //
    //   ⚠️ 判据必须只在**这一处**取：`entry.type == HOTP` 下面仍用同一份 `config`，
    //      而 nextCode 也走同一个入口 —— 三处若各写一套"算不算失败"的判断，必然劈叉。
    val code = remember(config, step) {
        TotpGenerator.generateUi(config, step * stepSeconds)
    }
    // 下一个时间步的验证码（HOTP 无此概念 ⇒ 复用当前码，配合下面的 [isExpiring] 短路，
    // 永远不会被复制走）。直接取下一个时间步起点（与 `nowSeconds + period` 同周期口径）。
    // ⚠️ 当前码算不出来时**不再尝试下一个**：同一条密钥、只差一个时间步，
    //    结果必然也是失败。这里直接复用 null，省掉一次注定失败的 HMAC。
    val nextCode = remember(config, step, code) {
        when {
            isHotp || code == null -> code
            else -> TotpGenerator.generateUi(config, (step + 1) * stepSeconds)
        }
    }
    // 点一下即复制（对齐 Bastion 验证器页：整行可点 → 复制）。
    //
    // ⚠️ 2026-09-18 起：**临期（剩余 ≤5 秒）时复制的是下一个码**，而不是那个粘过去
    //    可能已经失效的当前码。这是 Bastion `codeToCopy` 的同款行为，也是用户明确要求的
    //    「参考 bastion，只剩 5 秒的时候自动复制下一个验证码」。
    //    判据与验证码转警示色的阈值共用 [TOTP_HOT_WARNING_SECONDS]：**同一个「快过期了」
    //    概念在两处必须是同一个数**，否则会出现「码变红了但复制到的还是它」的错位。
    // HOTP 基于计数器、无时间衰减 ⇒ 不参与临期换码。
    val isExpiring by remember(entry.type, entry.period, nowSeconds) {
        derivedStateOf {
            !isHotp &&
                TotpGenerator.remainingSeconds(entry.period, nowSeconds.value) <= TOTP_HOT_WARNING_SECONDS
        }
    }
    // 显示/复制/提示这三个量全部由**纯函数**派生（见文件末尾 [displayCode] /
    // [previewNextCode] / [copyAction]）：① 判据只在一处成立，不会两处漂移；
    // ② [TotpRow] 本身已经很长，直接在体里堆 if/else 会顶穿 detekt `CyclomaticComplexMethod ≤14`。
    //
    // ⚠️ 2026-10-10：`code` 现在可为 null（计算失败）。null 时**不走**这三个纯函数，
    //    而是落到下面的 [TotpCodeUnavailable] 分支 —— 否则会退化成显示空字符串，
    //    用户看到一块空白，比看到 `000000` 更难判断（"是不是还没加载出来？"）。
    val shownCode = code?.let { displayCode(it, actions.codesHidden) }
    //
    // ⚠️ 2026-09-13 用户反馈「点击复制大家都知道的操作，不需要提示」—— 复制后的
    // `SnackbarHost` 提示已删除。它除了啰嗦，还会在悬浮胶囊底栏上方压出一块自带
    // surface 底板的深色方块（用户看到的「底栏外一圈黑色」），观感很脏。
    // 页面级 SnackbarHost **保留**：批量导入的结果提示仍然要用它。
    //
    // ⚠️ 由此带来一个**必须**的补偿：临期换码时，用户点下去看得见的是「当前那个大码」，
    //    而剪贴板里进的是**下一个码** —— 没有反馈的话，粘出来的数字对不上眼前这一屏，
    //    只能读成"复制错了"。所以只在换码这一种情况下说明一句（[onCopyNext]）；
    //    非临期（绝大多数情况）仍然保持 2026-09-13 定下的「安静复制」，不提示。
    //
    // ⚠️ 2026-10-10：`code` 为 null（算不出来）时 `copyNow` 必须是**空操作** ——
    //    否则会把 null 交给 `onCopy`（往剪贴板塞 "null" 四个字符，或直接 NPE）。
    //    用户在这一行看到的也是错误态，本来就不该有"复制"这个动作。
    val copyNow: () -> Unit = if (code == null) {
        {}
    } else {
        copyAction(
            code = code,
            nextCode = nextCode ?: code,
            isExpiring = isExpiring,
            copyNextOnExpiring = actions.copyNextOnExpiring,
            onCopy = onCopy,
            onCopyNext = onCopyNext,
        )
    }

    // 卡片外框与密码 / 卡包列表完全一致（见 [EntryCard]）；内边距由卡片统一给 16dp。
    // 「长按选中 → 左滑 → 二次确认」包在外层：长按**选中**由 [EntryCard] 的 `onLongClick`
    // 独占，本容器只负责滑动删除信号（见 [PressAndSwipeToDelete]）。
    // ⚠️ 2026-09-16：**必须已选中才允许左滑**（用户反馈「直接滑动就删除」误触太多）——
    // 未选中时组件完全不挂手势，与密码列表同一套纪律。
    PressAndSwipeToDelete(
        onDelete = onDelete,
        selectable = isSelected,
    ) {
        EntryCard(
            // 多选态下点击 = 勾选（上游 `cardInteractionModifier` 同款分支）。
            // ⚠️ 长按选中由 [EntryCard] 自己的 `onLongClick` 独占；外层
            // [PressAndSwipeToDelete] 只负责「长按成立后进入拖拽删除」的信号，
            // 不再回调选中，避免一次长按触发两次 toggle（净无操作）导致无法进入多选。
            onClick = if (isSelectionMode) onToggleSelect else copyNow,
            onLongClick = if (isSelectionMode) null else onToggleSelect,
            selected = isSelected,
        ) {
            // ⚠️ 2026-10-10（第二次）：标题行同样抽出 —— 见 [TotpRowHeader] 的 KDoc。
            TotpRowHeader(
                entry = entry,
                serverOrigin = serverOrigin,
                synced = synced,
                isSelectionMode = isSelectionMode,
                isSelected = isSelected,
                onToggleSelect = onToggleSelect,
                onEdit = onEdit,
                onDelete = onDelete,
                onBind = onBind,
            )
            if (entry.account.isNotBlank()) {
                Text(
                    text = entry.account,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = EntryCardTextSpacing),
                )
            }
            Spacer(Modifier.height(Spacing.sm))
            // ⚠️ 2026-10-10：算不出码时**整行换成一条说明**，而不是把空串/占位码画进大码位。
            //    判据是 `code == null`（唯一来源是 TotpGenerator.generateUi）。
            //
            //    ⚠️ 2026-10-10（第二次）：这一整块抽成 [TotpCodeArea] —— 它把 [TotpRow] 的
            //    圈复杂度顶到了 **19**，越过 detekt `CyclomaticComplexMethod ≤14` ⇒ 推送即红。
            //    本地自查脚本**不跑 detekt**，所以是 CI 先发现的（见下）。
            //    本文件的 KDoc 早已写明该用哪一招：「抽成独立 composable 是为了让
            //    [TotpRow] 守住 detekt 上限」—— 新加一个判空分支时就该顺手再抽一层，
            //    而不是等门禁变红。**同一条规则对 `LongMethod ≤150` 也适用**（整行现在
            //    只差几行就到线）。
            TotpCodeArea(
                code = code,
                shownCode = shownCode,
                nextCode = nextCode,
                isHotp = isHotp,
                isExpiring = isExpiring,
                counter = entry.counter,
                codesHidden = actions.codesHidden,
            )
            // 倒计时不再逐行画进度条：整页共用顶部的统一进度条（见 [UnifiedTotpProgressBar]），
            // 既统一观感，也省掉每行每秒一次的绘制/动画开销（用户要求「降低功耗」）。
        }
    }
}

/**
 * 验证码条目的**标题行**：站点图标 · 标题 · 绑定徽标 · 云同步态 · 多选/菜单。
 *
 * ## 为什么抽出来（2026-10-10）
 *
 * 与 [TotpCodeArea] 同因：这些分支（`isSelectionMode` 二选一、`!synced`、
 * `entry.bound`）留在 [TotpRow] 里会让它同时逼近 detekt 的
 * `CyclomaticComplexMethod ≤14` 与 `LongMethod ≤150` 两条线 —— 而它每次
 * 加功能都要再长一截。**按"一屏内可命名的视觉单元"切分，比按行数硬压更可持续。**
 *
 * ## ⚠️ 多选态下点击/长按的归属
 *
 * 长按选中由 [EntryCard] 自己的 `onLongClick` 独占；[PressAndSwipeToDelete] 只负责
 * 「长按成立后进入拖拽删除」的信号。这里只画勾选框 ⇄ 菜单，**不接管**点击语义
 * （点击在 [TotpRow] 的 `onClick` 上）。
 */
@Composable
private fun TotpRowHeader(
    entry: TotpEntry,
    serverOrigin: String?,
    synced: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onBind: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        // 站点图标（库内服务器地址 + 条目域名），取不到回退首字母 ——
        // 与密码列表同一套观感（见 [SiteIconByHost]）。
        SiteIconByHost(
            domain = entry.domain,
            fallbackText = entry.title,
            serverOrigin = serverOrigin,
        )
        Spacer(Modifier.width(EntryCardIconSpacing))
        Text(
            text = entry.title.ifBlank { stringResource(R.string.totp_screen_title) },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            // 与条目卡统一收窄行高（见 [EntryCardTitleLineHeight] 的 KDoc）。
            lineHeight = EntryCardTitleLineHeight,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Badge(entry.bound)
        // 云端同步状态（待推送 = 云加斜杠，error 色跳出来）。见 `.ai/ISSUES.md` #76。
        if (!synced) CloudSyncIcon(synced = false)
        if (isSelectionMode) {
            Checkbox(checked = isSelected, onCheckedChange = { onToggleSelect() })
        } else {
            TotpRowMenu(
                bound = entry.bound,
                onEdit = onEdit,
                onDelete = onDelete,
                onBind = if (entry.bound) null else onBind,
            )
        }
    }
}

/**
 * 验证码展示区：**算不出来 ⇒ 说明一行；算得出来 ⇒ 大码 + 右侧副信息**。
 *
 * ## 为什么单独抽出来（2026-10-10）
 *
 * 不是为了复用（只此一处调用），而是为了 **detekt 门禁**：这一块含
 * `code == null` / `isHotp` / `remaining` 三个分支，把它们留在 [TotpRow] 里
 * 会把那个函数的圈复杂度顶到 **19**，越过 `CyclomaticComplexMethod ≤14`。
 * 本文件的 KDoc 早写明该抽层，只是加"失败态"时忘了照做 ⇒ 由 CI 抓到。
 *
 * ## 三个判据为什么必须在这里集中
 *
 * - `code == null`：**唯一来源**是 [TotpGenerator.generateUi]，三处（大码/复制/预览）
 *   都从这一个 null 派生，不各自重算"算不算失败"；
 * - `shownCode`：由 [displayCode] 纯函数给出（隐藏态 ⇒ 掩码）；
 * - `nextCode`：HOTP 无"下一个"概念 ⇒ 调用方已复用当前码，这里靠 `isHotp` 短路，
 *   因此**永远不会**出现"HOTP 也画一个 Next 预览"。
 *
 * @param code 当前验证码；`null` = 计算失败（此时整块退化成 [TotpCodeUnavailable]）。
 * @param shownCode 已按「是否隐藏」处理过的可显示文本（`code != null` 时才有值）。
 * @param nextCode 下一个时间步的验证码；与 `code` 同一次失败 ⇒ 同为 null 时整块不画。
 */
@Composable
private fun TotpCodeArea(
    code: String?,
    shownCode: String?,
    nextCode: String?,
    isHotp: Boolean,
    isExpiring: Boolean,
    counter: Long,
    codesHidden: Boolean,
) {
    if (code == null) {
        TotpCodeUnavailable()
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // 「码牌」：大码放进一块低对比圆角色块（surfaceContainerHigh），让它成为卡片
        // 唯一焦点；临期时换淡 errorContainer 底 + error 色字，不必盯着顶部进度条也知道
        // 「快过期了，先别念」。纯色容器，无渐变/动画/阴影（OLED 省电与观感纪律）。
        Surface(
            shape = RoundedCornerShape(Spacing.md),
            color = if (isExpiring) {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = TOTP_PLATE_TINT_ALPHA)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            modifier = Modifier.weight(1f),
        ) {
            SelectionContainer {
                Text(
                    text = shownCode.orEmpty(),
                    // 对齐 Bastion `TotpCodeCard`（40sp / 普通模式 32–36sp）：
                    // 验证码是「一眼读出来照着敲」的数字；**等宽**保证每秒刷新时数字宽度
                    // 不抖，分组空格（[groupCode]）比 letterSpacing 更利于口头念读。
                    // 34sp：加码牌内边距后仍能单行放下 8 位分组码 + 右侧 Next 块。
                    fontSize = TOTP_CODE_FONT_SP,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isExpiring) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                )
            }
        }
        if (isHotp) {
            // HOTP 基于计数器，无时间衰减：展示当前 counter 而非倒计时
            Text(
                text = stringResource(R.string.totp_hotp_counter, counter),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            // 下一个验证码预览（用户 2026-09-18 要求：「在验证码条目上也显示下一个
            // 验证码，比较小字的那种」，对齐 Bastion `TotpCodeCard` 的 Next 块）。
            //
            // 为什么值得占这一块位置：验证码是「念给对面听 / 手抄到另一台设备」的
            // 东西，而换码是每 30 秒一次的悬崖 —— 当前码只剩几秒时，用户需要的是
            // 提前读到下一个，而不是等它跳完再看。把它摆在**大码正右方**，视线不用
            // 移动就能对照；等当前码过期，它会原地升格成新的大码。
            //
            // ⚠️ 用 `labelSmall` + 等宽（对齐 Bastion）：小一号且不喧宾夺主，
            //    等宽保证每秒刷新时宽度不抖（与上面大码同因）。
            // ⚠️ **不给 `SelectionContainer`**：这一块只在 5 秒内才有意义，
            //    真正要选中复制走的是整行点击（见 [copyNow]）。包上会让长按选择
            //    落到这个小码上，反而抢走整行手势。
            // ⚠️ 隐藏时预览也要遮：否则"藏了当前码、亮着下一个码" —— 下一个码
            // 同样是**有效验证码**，等于没藏（它会在一秒后变成当前码）。
            //
            // ⚠️ 2026-10-10：`nextCode` 现在也可能为 null（与 `code` 同一次失败）。
            //    null 时**整块不画** —— 大码那边已经有一条明确的错误说明，
            //    这里再挂一个空的 "Next" 标签只会多加一处噪声。
            nextCode?.let {
                NextCodePreview(code = previewNextCode(it, codesHidden))
            }
        }
    }
}

/**
 * 「验证码算不出来」的占位说明（2026-10-10 新增）。
 *
 * ## 它修的是什么
 *
 * 原先密钥坏掉的条目会走到 `TotpGenerator.generate` 的 catch 分支，拿到一串
 * **恒定的 `000000`** 并当成正常验证码画进大码位置。页面不报错、没有任何提示，
 * 用户看到的就是一个**永远不变、也永远不对**的码 —— 而他能想到的所有解释
 * （"也许要等刷新""也许是我抄错了""也许这网站不认")都是错的，无从收敛。
 *
 * ⇒ 现在失败编码成 `null`，这条说明替代大码出现：一句话讲清"为什么没有码"，
 *   并且**由构造保证它不可能被误当成验证码**（没有数字，复制动作也已被置空）。
 *
 * ## 为什么不用现成的 `totp_invalid_secret`
 *
 * 那条串（「密钥无法解析（格式不正确）」）是**编辑表单**里的校验提示，语义是
 * "你刚输入的这个串不合法"。而这里的情况是"**已存进库的**某个条目算不出码"，
 * 用户没在输入任何东西 —— 用同一句话会把人引向"我该去改什么"，实际上他需要的是
 * 知道"这条已经不可用了、要重新绑定/导入"。
 *
 * ## ⚠️ 刻意不提供"编辑"按钮
 *
 * 卡片右上角本来就有 [TotpRowMenu]，编辑入口在那里。在这里再放一个会让同一动作
 * 出现两处，且与"整行点击=复制"的手势区重叠。
 */
@Composable
private fun TotpCodeUnavailable() {
    Text(
        text = stringResource(R.string.totp_code_unavailable),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
}

/**
 * 行内的「下一个验证码」小字预览（对齐 Bastion `TotpCodeCard` 的 Next 块）。
 *
 * 竖排两行、整体贴右：上行是浅色 `Next` 标签（说明下面那个数字是什么），
 * 下行是等宽小字验证码。抽成独立 composable 是为了让 [TotpRow] 守住
 * detekt `LongMethod ≤150` —— 它本来就贴着线。
 *
 * @param code 下一个时间步的验证码（调用方算好；HOTP 不会走到这里）。
 */
@Composable
private fun NextCodePreview(code: String) {
    // 小胶囊块：与左侧「码牌」同一套 tonal 容器，但没有 SelectionContainer
    // （长按选择留给整行复制手势，见 [TotpCodeArea] 注释）。
    Column(
        horizontalAlignment = Alignment.End,
        modifier = Modifier
            .clip(RoundedCornerShape(Spacing.sm))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
    ) {
        Text(
            text = stringResource(R.string.totp_next_label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = groupCode(code),
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * ⋮ 图标的**视觉右移量**（#300，6dp）。
 *
 * M3 `IconButton` 容器恒 48dp（`material3-android:1.5.0-alpha16` 的 StateLayerSize），
 * 20dp 图标居中 ⇒ 左右各留 14dp；原设计意图是图标右缘距容器 8dp（对应旧版「36dp 视觉
 * 宽度」），故需右移 14 − 8 = 6dp。**只移动图标视觉，不动 48dp 触摸热区。**
 *
 * 抽成常量供源码门禁测试核对，避免后人改数值时失去理由（见
 * `TotpRowMenuAlignmentTest`）。
 */
internal val TotpRowMenuIconVisualNudge = 6.dp

/**
 * 验证码行右上角菜单（对齐 Bastion：低频操作收进 `MoreVert`，不铺在卡片上）。
 *
 * @param onBind 「绑定到密码条目」；已绑定时传 `null`（菜单里不出现该行）。
 */
@Composable
private fun TotpRowMenu(
    bound: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onBind: (() -> Unit)?,
) {
    // ★ 2026-11-05：⋮ 里的「移除」此前也是一点就删，是编辑表单之外**第二条**绕过确认
    //   的入口。文案按 bound 分支（清配置 / 删整条），与 TotpEditDialog 用同一套字符串，
    //   不另起一套口径。
    var expanded by remember { mutableStateOf(false) }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    val removeLabel = stringResource(
        if (bound) R.string.totp_remove_bound else R.string.totp_remove_entry,
    )
    val removeMessage = stringResource(
        if (bound) R.string.totp_remove_confirm_bound else R.string.totp_remove_confirm_entry,
    )
    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = { Text(stringResource(R.string.totp_remove_confirm_title)) },
            text = { Text(removeMessage) },
            confirmButton = {
                DialogTextButton(
                    text = removeLabel,
                    contentColor = MaterialTheme.colorScheme.error,
                    onClick = {
                        showRemoveConfirm = false
                        onDelete()
                    },
                )
            },
            dismissButton = {
                DialogTextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showRemoveConfirm = false },
                )
            },
        )
    }
    Box {
        // ★ #300（2026-11-17）：**热区 48dp 不动，图标视觉右缘贴回原设计位**。
        //
        // 2026-10-19 把 `Modifier.size(36.dp)` 换成 `minimumInteractiveComponentSize()` 时，
        // 注释按「容器 36dp、图标 20dp 居中 ⇒ 左右各留 8dp」推算，声称"贴右距离与改前一致"。
        // 但反编译 `material3-android:1.5.0-alpha16` 证实 **M3 IconButton 的容器恒为 48dp**
        // （字节码 StateLayerSize = 48），20dp 图标居中实际左右各留 **14dp** —— 比注释假设
        // 多缩了 6dp。图标视觉右缘从距卡片内缘 8dp 变成 14dp，即用户看到的「偏左了一点」。
        //
        // 修法把两件事彻底分开：
        //  · 热区：`minimumInteractiveComponentSize()` 保留 ⇒ ≥48dp 可点（M3 下限机制，
        //    比手写 `heightIn(min = 48.dp)` 正确：后者连水波纹一起拉大）；
        //  · 视觉：图标仍 20dp，用 `offset(x = 6.dp)` 把它推回原设计的贴右位置，
        //    距容器右缘 14 − 6 = 8dp，与「36dp 视觉宽度」那版逐像素一致。
        // ⚠️ 只 offset 图标、不 offset IconButton：热区仍以按钮中心为准，点击手感不变；
        //    20dp 图标右移 6dp 后仍在 48dp 容器内（左 20 / 右 14），不会被裁。
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.content_desc_more_options),
                modifier = Modifier
                    .size(UiSize.SecondaryIcon)
                    .offset(x = TotpRowMenuIconVisualNudge),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (onBind != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.totp_action_bind)) },
                    onClick = {
                        expanded = false
                        onBind()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.totp_action_edit)) },
                onClick = {
                    expanded = false
                    onEdit()
                },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.totp_remove_action)) },
                onClick = {
                    expanded = false
                    showRemoveConfirm = true
                },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
            )
        }
    }
}

/**
 * 绑定态徽标：**只画图标，不再写「已绑定 / 独立」两个字**。
 *
 * ## 2026-11-10 改了什么（用户：节约空间又提升美观度）
 *
 * 旧版是一个带文字的 `Surface` chip（「已绑定」约 48dp 宽）。标题行里同时挤着
 * 站点图标、标题、`Badge`、`CloudSyncIcon`、⋮ 菜单 —— 每多一个色块，标题可用的
 * `weight(1f)` 就少一截，长站点名会被截掉。而且**每张卡都写着「已绑定」**，
 * 这行字已经不携带区分信息了，只是在重复占地方。
 *
 * ⇒ 换成 26dp 的圆形图标徽标（省约 22dp），两态用「链接 / 计时器」区分：
 *   已绑定 = `Link`（它关联到某个登录条目），独立 = `Timer`（纯验证码）。
 *
 * ⚠️ 文字没有丢：`stringResource` 原样进 `Icon.contentDescription`，
 *    读屏与 UI 测试仍能拿到「已绑定 / 独立」。这是把**视觉**让给空间，不是删语义。
 * ⚠️ 不用 `IconButton`：这里不是可点动作，挂点击语义会骗用户（且抢 ⋮ 的触摸区）。
 */
@Composable
private fun Badge(bound: Boolean) {
    val description = stringResource(
        if (bound) R.string.totp_badge_bound else R.string.totp_badge_standalone,
    )
    val image = if (bound) Icons.Filled.Link else Icons.Filled.Timer
    val color = if (bound) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = CircleShape,
        modifier = Modifier.size(BOUND_BADGE_SIZE),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = image,
                contentDescription = description,
                tint = color,
                modifier = Modifier.size(BOUND_BADGE_ICON_SIZE),
            )
        }
    }
}

/** 圆形徽标直径：比「已绑定」三个字的 chip 窄一半，但仍是 24dp 以上的可见落点。 */
private val BOUND_BADGE_SIZE = 26.dp

/** 徽标内图标：留出 6dp 环形呼吸，不顶到圆边。 */
private val BOUND_BADGE_ICON_SIZE = 14.dp

/**
 * 整页统一倒计时进度条 + 「通行密钥」入口，**随列表滚动收起**。
 *
 * 抽成独立 composable 的原因：主函数已贴着 detekt `LongMethod ≤150` 的门禁线，
 * 而这段逻辑（挑「最近过期」的条目决定周期、空列表时用占位条）与主流程无耦合。
 *
 * 「通行密钥」入口挂在进度条右侧，**空列表时也必须渲染**
 * （[UnifiedTotpProgressPlaceholder]）—— 否则用户在一条验证码都没有时，
 * 会彻底失去进入通行密钥页的路径（对齐 Bastion）。
 *
 * ## 滚动收起（2026-09-13）
 *
 * 对齐 Bastion `TotpListContent.kt`：列表一往下滚，整条进度条**高度 44dp → 0 + 淡出**。
 * 用户反馈「从上往下滑动的时候，倒计时条不变小」—— 此前本行是**静态**占位的，
 * 不随滚动变化，既挡视物也和顶栏的收起动作对不齐。
 *
 * ⚠️ 收起判据复用顶栏那个 [rememberScrollCollapseFraction]（同一条 [listState]），
 * **不要另起一套阈值** —— 否则进度条与顶栏会在不同时刻收起，看起来像两个动画打架。
 *
 * @param collapseFraction 0 = 完全展开，1 = 完全收起（与顶栏同源）。
 */
@Composable
private fun TotpPageProgress(
    entries: List<TotpEntry>,
    nowSeconds: State<Long>,
    collapseFraction: Float,
    onOpenPasskeys: () -> Unit,
) {
    val passkeyEntry: @Composable () -> Unit = {
        // tonal 圆形按钮：与详情页 2FA 眼睛按钮同一套控件语言，不再是裸图标。
        FilledTonalIconButton(onClick = onOpenPasskeys) {
            Icon(
                imageVector = Icons.Filled.Fingerprint,
                contentDescription = stringResource(R.string.totp_passkey_button),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
    // 只有这一处读秒级时钟：整行进度条随 tick 重组（轻量），列表与页面外壳不再跟着重算。
    val now = nowSeconds.value
    val soonest = entries.minByOrNull { TotpGenerator.remainingSeconds(it.period, now) }
    // 高度随收起动画收缩到 0；clipToBounds 防止内容在压扁过程中溢出到下一行。
    val barHeight by animateDpAsState(
        targetValue = lerp(TOTP_PROGRESS_BAR_HEIGHT, 0.dp, collapseFraction),
        animationSpec = tween(durationMillis = TOTP_PROGRESS_COLLAPSE_MS),
        label = "totp_progress_bar_height",
    )
    Box(
        modifier = Modifier
            .height(barHeight)
            .clipToBounds()
            .graphicsLayer { alpha = 1f - collapseFraction },
    ) {
        if (soonest == null) {
            UnifiedTotpProgressPlaceholder(trailingContent = passkeyEntry)
        } else {
            UnifiedTotpProgressBar(
                periodSeconds = soonest.period,
                nowSeconds = now,
                trailingContent = passkeyEntry,
            )
        }
    }
}

/** 每 3 位分组显示，便于人工录入（123456 → 123 456）。 */
private fun groupCode(code: String): String {
    if (code.length <= TOTP_CODE_GROUP) {
        return code
    }
    return buildString {
        code.forEachIndexed { index, c ->
            if (index > 0 && index % TOTP_CODE_GROUP == 0) append(' ')
            append(c)
        }
    }
}

private const val TOTP_TICK_MS = 1000L
private const val TOTP_CODE_GROUP = 3
private const val MILLIS_PER_SECOND = 1000

/**
 * 统一倒计时进度条**展开**时的高度（对齐 Bastion `lerp(44.dp, 0.dp, ...)` 的起点）。
 * 收起时压到 0，与顶栏大标题的收起同步，滚动时不再有「一条横杠赖在屏幕上」的割裂感。
 */
private val TOTP_PROGRESS_BAR_HEIGHT = 44.dp

/** 进度条随滚动收起 / 展开的动画时长（对齐 Bastion `tween(200)`）。 */
private const val TOTP_PROGRESS_COLLAPSE_MS = 200

/**
 * 验证码字号（对齐 Bastion `TotpCodeCard`：统一进度条模式 40sp / 普通 32–36sp）。
 * 取 34sp：放进「码牌」内边距后仍单行放得下 8 位分组码 + 右侧 Next 小胶囊。
 */
private val TOTP_CODE_FONT_SP = 34.sp

/** 临期时「码牌」底色（errorContainer 叠加透明度，避免实心红块抢眼）。 */
private const val TOTP_PLATE_TINT_ALPHA = 0.22f

/** 剩余秒数 ≤ 它时验证码转 `error` 警示色（对齐 Bastion 的 5 秒阈值）。 */
private const val TOTP_HOT_WARNING_SECONDS = 5

// ⚠️ 2026-10-19：原 `TOTP_MENU_BUTTON_SIZE = 36.dp` 已删。
//   它同时被当成"触控区"和"视觉尺寸"用 —— 于是视觉贴右了，热区也塌到 36dp。
//   现在两者的分工是：**热区 = M3 的 48dp（`minimumInteractiveComponentSize`）**，
//   **视觉 = 图标 20dp + 两侧内边距**，两者互不牵连（审计 §3.2）。


// 类型固定参数（对齐 Bastion TotpData 的固定口径）
private const val MOTP_FIXED_PERIOD = 10
private const val MOTP_FIXED_DIGITS = 6
private const val DEFAULT_EDIT_PERIOD = 30
private const val DEFAULT_EDIT_DIGITS = 6

/**
 * 验证码计算的时间步长（秒）：与 [TotpGenerator] 内部口径一致 ——
 * mOTP 固定 10s、HOTP 不随时间变化，其余类型取条目 period（非法值兜底 30s）。
 *
 * 把「秒级时钟」折叠成「周期序号」后，HMAC 每周期只算一次（见 [TotpRow] 的派生状态）。
 */
private fun totpStepSeconds(entry: TotpEntry): Int = when {
    entry.type == OtpType.MOTP -> MOTP_FIXED_PERIOD
    entry.period > 0 -> entry.period
    else -> DEFAULT_EDIT_PERIOD
}

// ===== 编辑 / 新增对话框（类型对齐 Bastion：TOTP/HOTP/Steam/Yandex/mOTP）=====

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TotpEditDialog(
    entry: TotpEntry,
    /** 新建时可选的「保存到库」目标（单库 / 编辑态为空表 ⇒ 不显示选择区）。 */
    saveTargets: List<SaveTargetVault>,
    currentVaultId: String?,
    onDismiss: () -> Unit,
    onSave: (issuer: String, account: String, config: TotpConfig, targets: Set<String>) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var issuer by remember { mutableStateOf(entry.issuer) }
    var account by remember { mutableStateOf(entry.account) }
    var secret by remember { mutableStateOf(entry.secret) }
    var type by remember { mutableStateOf(entry.type) }
    var period by remember { mutableStateOf(entry.period.toString()) }
    var digits by remember { mutableStateOf(entry.digits.toString()) }
    var algorithm by remember { mutableStateOf(entry.algorithm) }
    var counter by remember { mutableStateOf(entry.counter.toString()) }
    var pin by remember { mutableStateOf(entry.pin) }
    var showError by remember { mutableStateOf(false) }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    // 扫码覆盖层（2026-11-09）：全屏 Dialog 内嵌相机，结果直接回填 secret。
    var scanning by remember { mutableStateOf(false) }
    // 保存到库：与条目表单共用同一个助手（默认只勾当前库，勾选可跨重建保持）。
    val targetSelection = rememberSaveTargetSelection(saveTargets, currentVaultId, resetKey = entry)

    // 与 ItemFormDialog 同一条纪律：壳不知道脏不脏，由调用点判。
    // 这里字段少且都是值类型，直接与进入时的 entry 比即可（新增时是一张空白模板，
    // 什么都不填就退出 ⇒ isDirty = false，不会被拦）。
    // ⚠️ 2026-11-06：九个字段的 `||` 曾全堆在本函数里，一处就贡献 8 点圈复杂度
    //   （detekt CyclomaticComplexMethod 判 22 > 14，CI 连红两次）。拆成两个纯函数，
    //   比较项与顺序逐项保持不变 —— 只挪位置，不改判定口径。
    val isDirty = isIdentityDirty(entry, issuer, account, secret, type) ||
        isParamsDirty(entry, period, digits, algorithm, counter, pin)
    val requestClose = rememberDiscardGate(
        isDirty = { isDirty },
        onDismiss = onDismiss,
    )

    // ★ 2026-11-05：同一个「移除」此前会随数据变后果 —— 绑定在登录条目上只清 TOTP 配置，
    //   独立条目则整条删除。用户点之前无从知道，还和「取消 / 保存」挤在同一条底栏。
    //   ⇒ 文案与确认正文都按 bound 分支如实说明，落锤前再确认一次。
    val removeLabel = stringResource(
        if (entry.bound) R.string.totp_remove_bound else R.string.totp_remove_entry,
    )
    if (showRemoveConfirm && onDelete != null) {
        TotpRemoveConfirmDialog(
            bound = entry.bound,
            removeLabel = removeLabel,
            onDismiss = { showRemoveConfirm = false },
            onConfirm = {
                showRemoveConfirm = false
                onDelete()
            },
        )
    }

    // ⚠️ 2026-09-13 第二轮用户反馈：「编辑条目，验证码条目不是全屏显示，看起来不舒服。」
    // ⇒ 与条目编辑一致，改成整页（见 [FullScreenDialogShell]）：
    // 顶部「添加/编辑验证码」标题行 + 可滚动字段区 + 底部固定的「移除 / 取消 / 保存」。
    FullScreenDialogShell(
        title = stringResource(
            if (entry.totpRaw.isEmpty()) R.string.totp_add_title else R.string.totp_edit_title,
        ),
        onDismiss = requestClose,
        confirmEnabled = true,
        confirmLabel = stringResource(R.string.action_save),
        destructive = if (onDelete == null) {
            null
        } else {
            {
                TextButton(onClick = { showRemoveConfirm = true }) {
                    Text(removeLabel, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        onConfirm = {
            if (secret.isBlank()) {
                showError = true
            } else {
                onSave(
                    issuer,
                    account,
                    buildTotpConfig(type, secret, period, digits, algorithm, counter, pin),
                    targetSelection.resolvedIds(currentVaultId),
                )
            }
        },
    ) {
        // ⚠️ 2026-09-20 用户反馈：「验证码界面不透明，上边标题部分和下方部分遮住了显示内容。」
        // 除让位不足外，本页还有自己的问题：**字段是平铺的裸 OutlinedTextField**，
        // 没有分组卡片 ⇒ 滚动时输入框的描边直接切在标题栏/底部条下面，
        // 看起来就是"被遮住"。与条目编辑统一成卡片（[FormGroupCard]），
        // 卡片底色 `surfaceContainerHighest` 明显区别于栏的 `surface`，穿越才看得出来。
        // 11-07：与 ItemFormDialog 统一 —— 字段名 14sp、前置语义徽章、
        // 字段间距 12dp（8.4 §74 阶梯第 2 档）。此前是裸 16sp + 8dp，
        // 两页并排看完全像两套设计。
        FormGroupCard {
            // 新建时可保存到多个已解锁库（单库 / 编辑态不渲染）。
            SaveTargetSection(
                targets = targetSelection.targets,
                selectedIds = targetSelection.selectedIds,
                onSelectionChange = targetSelection.onSelectionChange,
            )
            TypeDropdown(type) { type = it }
            Spacer(Modifier.height(Spacing.md))
            OutlinedTextField(
                value = issuer,
                onValueChange = { issuer = it },
                label = { FormFieldText(stringResource(R.string.totp_field_issuer)) },
                leadingIcon = { FieldIcon(Icons.Filled.Language) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.md))
            OutlinedTextField(
                value = account,
                onValueChange = { account = it },
                label = { FormFieldText(stringResource(R.string.totp_field_account)) },
                leadingIcon = { FieldIcon(Icons.Filled.Person) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.md))
            OutlinedTextField(
                value = secret,
                onValueChange = { secret = it },
                label = { FormFieldText(secretLabel(type)) },
                leadingIcon = { FieldIcon(Icons.Filled.Key) },
                // ★ 2026-11-09（用户反馈第 2 条）：此前本页**只能手打密钥**，
                //   而扫码能力早就做完了（`QrScannerContent`，登录条目的 TOTP 字段一直在用）。
                //   验证码页是「专门录验证码」的地方，反而没有扫的入口 —— 说不通。
                //   与登录条目那边**同一个组件、同一种交互**（全屏 Dialog 内嵌相机，
                //   结果直接回填），不另写一套。
                trailingIcon = {
                    IconButton(onClick = { scanning = true }) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = stringResource(R.string.item_scan_totp),
                        )
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // 参数卡：按类型出对应的可调参数（Steam 无可调参数 ⇒ 不出卡）。
        // ⚠️ 2026-11-06：类型分支与错误提示整块挪进 [TotpTypeParamsCard]，
        //   顺序仍是「参数卡 → 错误提示」，只是不再由本函数亲自持有这些分支。
        TotpTypeParamsCard(
            type = type,
            values = TotpParamValues(period, digits, algorithm, counter, pin),
            onPeriodChange = { period = it },
            onDigitsChange = { digits = it },
            onAlgorithmChange = { algorithm = it },
            onCounterChange = { counter = it },
            onPinChange = { pin = it },
            showError = showError,
        )
        // 11-07：TOTP 只有两张卡，内容不到半屏 ⇒ 用户反馈「没铺满、靠上」。
        // 补一张只读配置预览（全部复用已有字符串，不新增文案），
        // 既是有信息量的内容，也把视觉重心往下压一点。
        // 2026-11-09 抽成 [TotpPreviewCard]（#256）：本函数加扫码按钮后过不了
        // LongMethod ≤150；那张卡是纯展示、零状态，抽出去不牵连任何逻辑。
        Spacer(Modifier.height(Spacing.xl))
        TotpPreviewCard(issuer = issuer, account = account, type = type)
    }

    // 扫码覆盖层（2026-11-09 抽出，#256）：163 行的对话框再加这十几行就过
    // detekt `LongMethod ≤150` 的线。抽出来的不是"为了过门禁的一段代码"——
    // 它是一个**完整的覆盖层**（开关 + 全屏 Dialog + 结果回填），有自己的语义。
    SecretScanOverlay(visible = scanning, onResult = { secret = it }, onVisibleChange = { scanning = it })
}

/**
 * 编辑页底部的只读配置预览卡（2026-11-07 加，2026-11-09 从 `TotpEditDialog` 抽出，#256）。
 *
 * 存在的理由不是"信息量"（这些字段上面刚填过），而是**版式**：
 * TOTP 只有两张卡、内容不到半屏，用户反馈「没铺满、靠上」。这张卡把视觉重心往下压。
 *
 * 纯展示、零状态 —— 抽出前后行为完全一致，也不新增任何字符串
 * （空值回落到字段名本身）。
 */
@Composable
private fun TotpPreviewCard(issuer: String, account: String, type: OtpType) {
    val issuerFallback = stringResource(R.string.totp_field_issuer)
    val accountFallback = stringResource(R.string.totp_field_account)
    FormGroupCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Timer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(32.dp),
            )
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = issuer.ifBlank { issuerFallback },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = account.ifBlank { accountFallback },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = typeLabel(type),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.tertiary,
        )
    }
}

/**
 * 密钥扫码覆盖层（#256）。
 *
 * 与登录条目的 TOTP 字段**同一个组件、同一种交互**（全屏 Dialog 内嵌相机，
 * 结果直接回填），不另写一套相机 / 权限逻辑。
 *
 * @param onResult 扫到的文本（`otpauth://` 导入串或裸密钥），由调用方决定怎么用。
 * @param onVisibleChange 关掉时回调 false —— 相机与权限请求随之释放。
 */
@Composable
private fun SecretScanOverlay(
    visible: Boolean,
    onResult: (String) -> Unit,
    onVisibleChange: (Boolean) -> Unit,
) {
    if (!visible) return
    Dialog(
        onDismissRequest = { onVisibleChange(false) },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        QrScannerContent(
            onResult = { text ->
                onResult(text)
                onVisibleChange(false)
            },
            onBack = { onVisibleChange(false) },
        )
    }
}

/** 脏判定的「身份」四字段：与进入时 [TotpEntry] 的值逐项比。 */
private fun isIdentityDirty(
    entry: TotpEntry,
    issuer: String,
    account: String,
    secret: String,
    type: OtpType,
): Boolean = issuer != entry.issuer ||
    account != entry.account ||
    secret != entry.secret ||
    type != entry.type

/** 脏判定的「参数」五字段：数值字段按原口径转成字符串再比。 */
private fun isParamsDirty(
    entry: TotpEntry,
    period: String,
    digits: String,
    algorithm: String,
    counter: String,
    pin: String,
): Boolean = period != entry.period.toString() ||
    digits != entry.digits.toString() ||
    algorithm != entry.algorithm ||
    counter != entry.counter.toString() ||
    pin != entry.pin

/** 参数卡只传值：五个 setter 精确回写各自字段，不整包覆盖同帧内的其它输入。 */
private data class TotpParamValues(
    val period: String,
    val digits: String,
    val algorithm: String,
    val counter: String,
    val pin: String,
)

/** 移除确认框：文案按 bound 分支，底栏按钮共用同一个 removeLabel。 */
@Composable
private fun TotpRemoveConfirmDialog(
    bound: Boolean,
    removeLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val removeMessage = stringResource(
        if (bound) R.string.totp_remove_confirm_bound else R.string.totp_remove_confirm_entry,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.totp_remove_confirm_title)) },
        text = { Text(removeMessage) },
        confirmButton = {
            DialogTextButton(
                text = removeLabel,
                contentColor = MaterialTheme.colorScheme.error,
                onClick = onConfirm,
            )
        },
        dismissButton = {
            DialogTextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
            )
        },
    )
}

/** 参数卡 + 错误提示：类型分支与两处条件原本都堆在 [TotpEditDialog] 内。 */
@Composable
private fun TotpTypeParamsCard(
    type: OtpType,
    values: TotpParamValues,
    onPeriodChange: (String) -> Unit,
    onDigitsChange: (String) -> Unit,
    onAlgorithmChange: (String) -> Unit,
    onCounterChange: (String) -> Unit,
    onPinChange: (String) -> Unit,
    showError: Boolean,
) {
    if (type != OtpType.STEAM) {
        Spacer(Modifier.height(Spacing.md))
        FormGroupCard {
            when (type) {
                OtpType.MOTP -> TotpMotpFields(values.pin, onPinChange = onPinChange)
                OtpType.STEAM -> Unit
                OtpType.HOTP -> TotpHotpFields(
                    counter = values.counter,
                    onCounterChange = onCounterChange,
                    digits = values.digits,
                    onDigitsChange = onDigitsChange,
                    algorithm = values.algorithm,
                    onAlgorithmChange = onAlgorithmChange,
                )
                OtpType.TOTP, OtpType.YANDEX -> TotpTimedFields(
                    period = values.period,
                    onPeriodChange = onPeriodChange,
                    digits = values.digits,
                    onDigitsChange = onDigitsChange,
                    algorithm = values.algorithm,
                    onAlgorithmChange = onAlgorithmChange,
                )
            }
        }
    }
    if (showError) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.totp_invalid_secret),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** mOTP 专属字段:PIN 码(密钥为原始字符串,固定 10s / 6 位)。 */
@Composable
private fun TotpMotpFields(pin: String, onPinChange: (String) -> Unit) {
    OutlinedTextField(
        value = pin,
        onValueChange = onPinChange,
        label = { Text(stringResource(R.string.totp_field_pin)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        text = stringResource(R.string.totp_motp_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Spacing.xs),
    )
}

/** HOTP 专属字段:计数器 + 位数 + 算法(步长由 counter 代替,无刷新周期)。 */
@Composable
private fun TotpHotpFields(
    counter: String,
    onCounterChange: (String) -> Unit,
    digits: String,
    onDigitsChange: (String) -> Unit,
    algorithm: String,
    onAlgorithmChange: (String) -> Unit,
) {
    Row {
        OutlinedTextField(
            value = counter,
            onValueChange = onCounterChange,
            label = { Text(stringResource(R.string.totp_field_counter)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Spacing.sm))
        OutlinedTextField(
            value = digits,
            onValueChange = onDigitsChange,
            label = { Text(stringResource(R.string.totp_field_digits)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
    }
    AlgorithmDropdown(algorithm, onSelected = onAlgorithmChange)
}

/** TOTP / Yandex 通用字段:刷新周期 + 位数 + 算法。 */
@Composable
private fun TotpTimedFields(
    period: String,
    onPeriodChange: (String) -> Unit,
    digits: String,
    onDigitsChange: (String) -> Unit,
    algorithm: String,
    onAlgorithmChange: (String) -> Unit,
) {
    Row {
        OutlinedTextField(
            value = period,
            onValueChange = onPeriodChange,
            label = { Text(stringResource(R.string.totp_field_period)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Spacing.sm))
        OutlinedTextField(
            value = digits,
            onValueChange = onDigitsChange,
            label = { Text(stringResource(R.string.totp_field_digits)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(Spacing.sm))
    AlgorithmDropdown(algorithm, onSelected = onAlgorithmChange)
}

/** 按类型归一化参数并构造 [TotpConfig](mOTP/Steam 的固定口径在此收敛)。 */
private fun buildTotpConfig(
    type: OtpType,
    secret: String,
    period: String,
    digits: String,
    algorithm: String,
    counter: String,
    pin: String,
): TotpConfig {
    val p = period.toIntOrNull()?.coerceAtLeast(1) ?: DEFAULT_EDIT_PERIOD
    val d = digits.toIntOrNull()?.coerceIn(1, 10) ?: DEFAULT_EDIT_DIGITS
    return TotpConfig(
        secret = secret.trim(),
        period = if (type == OtpType.MOTP) MOTP_FIXED_PERIOD else p,
        digits = if (type == OtpType.MOTP) MOTP_FIXED_DIGITS else d,
        algorithm = if (type == OtpType.STEAM || type == OtpType.MOTP) "SHA1" else algorithm,
        type = type,
        counter = counter.toLongOrNull() ?: 0L,
        pin = pin.trim(),
    )
}

@Composable
private fun secretLabel(type: OtpType): String = stringResource(
    when (type) {
        OtpType.MOTP -> R.string.totp_field_motp_secret
        else -> R.string.totp_field_secret
    },
)

/** 导入对话框 + 结果处理：单条预填编辑、批量提示计数、失败提示原因。 */
@Composable
private fun ImportDialogWithOutcome(
    viewModel: TotpCodesViewModel,
    snackbarHostState: SnackbarHostState,
    onSingle: (TotpEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    // 事件回调（非 composition）里无法调 stringResource，提前解析固定文案
    val invalidMessage = stringResource(R.string.totp_import_invalid)
    val unsupportedMessage = stringResource(R.string.totp_import_unsupported)
    ImportDialog(
        onDismiss = onDismiss,
        onImport = { raw ->
            when (val outcome = viewModel.importTotp(raw)) {
                is ImportOutcome.Single -> onSingle(outcome.entry)
                is ImportOutcome.Multiple -> scope.launch {
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.totp_import_imported, outcome.count),
                    )
                }
                ImportOutcome.Unsupported -> scope.launch {
                    snackbarHostState.showSnackbar(unsupportedMessage)
                }
                ImportOutcome.Invalid -> scope.launch {
                    snackbarHostState.showSnackbar(invalidMessage)
                }
            }
            onDismiss()
        },
    )
}

/** 粘贴导入对话框：otpauth / motp / otpauth-migration / 裸密钥。 */
@Composable
private fun ImportDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.totp_import_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.totp_import_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Spacing.sm))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.totp_import_label)) },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            DialogTextButton(
                text = stringResource(R.string.totp_import_action),
                onClick = { onImport(text) },
                enabled = text.isNotBlank(),
            )
        },
        dismissButton = {
            DialogTextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
            )
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypeDropdown(value: OtpType, onSelected: (OtpType) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = typeLabel(value),
            onValueChange = {},
            readOnly = true,
            label = { FormFieldText(stringResource(R.string.totp_field_type)) },
            leadingIcon = { FieldIcon(Icons.Filled.Category) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            OtpType.entries.forEach { candidate ->
                DropdownMenuItem(
                    text = { Text(typeLabel(candidate)) },
                    onClick = { onSelected(candidate); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun typeLabel(type: OtpType): String = stringResource(
    when (type) {
        OtpType.TOTP -> R.string.totp_type_totp
        OtpType.HOTP -> R.string.totp_type_hotp
        OtpType.STEAM -> R.string.totp_type_steam
        OtpType.YANDEX -> R.string.totp_type_yandex
        OtpType.MOTP -> R.string.totp_type_motp
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlgorithmDropdown(value: String, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.totp_field_algorithm)) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ALGORITHMS.forEach { alg ->
                DropdownMenuItem(text = { Text(alg) }, onClick = { onSelected(alg); expanded = false })
            }
        }
    }
}

@Composable
private fun LoginPickerDialog(
    candidates: List<VaultItem>,
    onDismiss: () -> Unit,
    onPick: (VaultItem) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.totp_bind_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.totp_bind_message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Spacing.sm))
                if (candidates.isEmpty()) {
                    Text(stringResource(R.string.passkey_select_login), style = MaterialTheme.typography.bodyMedium)
                } else {
                    // ⚠️ heightIn(max) 而不是 height(240.dp)：只有 1~2 个候选时，
                    //    固定高度会在弹窗里留一大块黑空白（用户报「弹窗大小不对」）。
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                        items(candidates, key = { it.id }) { login ->
                            TextButton(onClick = { onPick(login) }, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    login.title.ifBlank { login.username },
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Start,
                                )
                            }
                        }
                    }
                }
            }
        },
        // confirmButton 是 M3 AlertDialog 的**必需参数**（不是"主操作"的语义声明）：
        // 只给 dismissButton 会解析到 content 重载而编译失败。旧版为此塞了一个空的
        // dismissButton = { } 占位，那是纯粹的噪音，删掉即可。
        confirmButton = {
            DialogTextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
            )
        },
    )
}

private val ALGORITHMS = listOf("SHA1", "SHA256", "SHA512")

/** 卡片之间的纵向间距（与密码列表一致）。 */
private val TOTP_CARD_GAP = Spacing.sm
