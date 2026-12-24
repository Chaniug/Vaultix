/*
 * Vaultix — app:ui:cardwallet
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 卡包 Tab 界面。视觉组件（品牌图标）来自 Bastion（见 [CardBrandIcon]），
 * 容器与列表按 Vaultix 条目模型重写（Bastion 的 pane 依赖其私有条目类型，不搬）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.cardwallet

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.IconButton
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.Flow
import io.vaultix.vaultix.ui.common.LocalScrollTopTick
import io.vaultix.vaultix.ui.common.ScrollToTopEffect
import io.vaultix.vaultix.ui.glass.GlassFab
import io.vaultix.vaultix.ui.glass.GlassIconButton
import io.vaultix.vaultix.ui.common.EmptyState
import io.vaultix.vaultix.ui.common.DockInsetSnackbarHost
import io.vaultix.vaultix.ui.common.VaultixSearchTopAppBar
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.common.CardBrandDetector
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.DialogTextButton
import io.vaultix.vaultix.ui.common.ItemFormDialog
import io.vaultix.vaultix.ui.common.PressAndSwipeToDelete
import io.vaultix.vaultix.ui.common.SaveTargetVault
import io.vaultix.vaultix.ui.common.multiVaultFailureMessage
import io.vaultix.vaultix.ui.common.multiVaultPartialMessage
import io.vaultix.vaultix.ui.common.multiVaultSavedMessage
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.platform.LocalContext
import io.vaultix.vaultix.ui.common.TopBarTitle
import io.vaultix.vaultix.ui.common.VaultixExpressiveTopBar
import io.vaultix.vaultix.ui.common.rememberImmersiveBarPadding
import io.vaultix.vaultix.ui.common.TopBarState
import io.vaultix.vaultix.ui.common.rememberScrollCollapseFraction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import io.vaultix.vaultix.ui.glass.vaultixHazeSourceFromLocal
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixCorner

/**
 * 卡包 Tab（Docs/08 S20 最小版 / main-shell-migration §6.1.3）。
 *
 * @param embedded 主界面 Tab 内嵌模式：隐藏返回键与 FAB（「+」由底部导航条统一承载）。
 * @param addRequest 「+」请求计数（非零即触发新建表单，避免重复弹窗）。
 * @param onAddConsumed 表单已弹出，通知宿主清零请求。
 * @param onOpenItem 点击某张卡 → 打开条目详情（与密码 Tab 同一条二级路由）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardWalletScreen(
    embedded: Boolean = false,
    addRequest: Int = 0,
    onAddConsumed: () -> Unit = {},
    onOpenItem: (VaultItem) -> Unit = {},
    /** 底部叠层悬浮栏占用的高度（宿主给；非内嵌时为 0）——列表要留出它，否则末条被压住。 */
    bottomInset: Dp = 0.dp,
    viewModel: CardWalletViewModel = hiltViewModel(),
) {
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val cardCreationSupported by viewModel.cardCreationSupported.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val saveTargets by viewModel.saveTargets.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    CardSaveEventSnackbar(viewModel.saveEvents, snackbarHostState, context)
    var creating by remember { mutableStateOf<VaultItem?>(null) }
    /** 「+」被库类型闸门挡下时用一条提示说明原因，不再静默无反应。 */
    var creationBlocked by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    ScrollToTopEffect(LocalScrollTopTick.current) { listState.animateScrollToItem(0) }
    val (collapse, barPadding) = TopBarState.rememberFor(listState)

    LaunchedEffect(addRequest) {
        if (addRequest > 0) {
            // ⚠️ 不能不消费：宿主按「计数非零」触发，不清的话下次重组还会再进这里。
            // 11-07：KDBX 已放行银行卡；若将来某类库确实不支持，也**不要静默吞掉** ——
            // 点「+」却什么都没发生是最难自查的反馈，宁可提示原因。
            if (cardCreationSupported) {
                creating = VaultItem(id = "", title = "", type = VaultItemType.Card)
            } else {
                creationBlocked = true
            }
            onAddConsumed()
        }
    }

    // 搜索（2026-09-13 用户反馈「卡包里面没有搜索按钮」）。
    // 卡片条目通常只有个位数，**在页面内过滤**就够，不必给 ViewModel 加 query 状态
    // （密码 / 验证码页的 query 还要参与「切库后重查」，那两页才必须放在 ViewModel）。
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // 2026-11-17：视图模式。false=展开（平铺，默认行为不变），true=收拢（堆叠钱包）。
    // rememberSaveable：切 Tab / 旋转后保持用户上次选的视图。
    var collapsed by rememberSaveable { mutableStateOf(false) }
    val closeSearch: () -> Unit = { searchActive = false; query = "" }
    val visibleCards = remember(cards, query) { filterCards(cards, query) }
    // 搜索态自己消费返回：主界面是根路由（栈里没有上一层），不拦就会直接退回桌面。
    BackHandler(enabled = searchActive) { closeSearch() }

    val searchScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    // 轻量选中态（2026-09-16）：卡包页没有像密码页那样的批量操作，所以不需要一整套
    // 多选（复选框、批量工具条）。删除防误触只需要「先选中」这一个语义 ⇒ 用**单值**
    // 记录当前选中的那张卡，长按进入、删除或点击取消。
    // 抽成 holder 是为了让主函数的圈复杂度守住 detekt `CyclomaticComplexMethod`（≤14）。
    val selection = rememberCardSelection(visibleCards)
    val selectedCardId = selection.selectedId
    // 返回键优先取消选中（与搜索态同一优先级思路：先退一层"模式"，再退路由）。
    // ⚠️ `enabled` 与搜索态互斥：搜索态自己的 BackHandler 要先消费。
    BackHandler(enabled = selectedCardId != null && !searchActive) { selection.clear() }

    Scaffold(
        // 悬浮底栏是叠层（不在 Scaffold.bottomBar）⇒ Snackbar 默认落屏幕底部会被胶囊遮住；
        // 按 bottomInset 抬到 Dock 之上（同 SelectionActionBar 的 dockInset 做法，2026-12-21）。
        snackbarHost = { DockInsetSnackbarHost(snackbarHostState, bottomInset) },
        // 沉浸式：顶栏浮在内容之上（状态栏内边距由顶栏自己处理，见 [VaultixExpressiveTopBar]）。
        // ⚠️ 搜索态是例外：那时换成一条**固定高度**的真实 `topBar`，必须让 Scaffold 帮它
        // 预留状态栏高度，否则搜索输入框会被状态栏压住。
        contentWindowInsets = if (searchActive) {
            ScaffoldDefaults.contentWindowInsets
        } else {
            WindowInsets(0, 0, 0, 0)
        },
        topBar = {
            if (searchActive) {
                VaultixSearchTopAppBar(
                    searchTerm = query,
                    placeholder = stringResource(R.string.card_wallet_search_hint),
                    onSearchTermChange = { query = it },
                    onClose = closeSearch,
                    clearIconContentDescription = stringResource(R.string.card_wallet_search_close),
                    scrollBehavior = searchScrollBehavior,
                )
            }
        },
        floatingActionButton = {
            // ⚠️ 选中态下隐藏 FAB：此时用户的意图是"对这张卡做点什么"（左滑删除），
            // 一个"新建"按钮悬在那里与当前语义冲突，也容易误点。
            // ⚠️ 库类型不支持时隐藏「+」；宿主发来的新建请求由提示条解释原因。
            // 三个条件收成文件级纯函数：主 composable 贴着 detekt 复杂度上限，
            // 且"什么时候不该出现 +"这条判据值得被单测直接钉（见 cardWalletFabVisible）。
            if (cardWalletFabVisible(
                    embedded = embedded,
                    selectionActive = selectedCardId != null,
                    creationSupported = cardCreationSupported,
                )
            ) {
                GlassFab(
                    icon = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.nav_add),
                    onClick = {
                        creating = VaultItem(id = "", title = "", type = VaultItemType.Card)
                    },
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(modifier = Modifier.fillMaxSize().vaultixHazeSourceFromLocal()) {
                // 搜索态归零：Scaffold 已按 `contentWindowInsets` 为搜索栏预留了高度。
                val topInset = if (searchActive) 0.dp else barPadding
                if (visibleCards.isEmpty()) {
                    // ★ 2026-10-19：改用统一的 [EmptyState]，并**补上标题**（审计 §2.6）。
                    //   改前这里只有一个内联 `Box` + 一句灰字，**没有标题** ——
                    //   全项目 6 处空态里唯一一处，用户分不清"我还没有卡"和"加载失败"。
                    EmptyState(
                        title = stringResource(
                            cardEmptyTitleRes(
                                hasCards = cards.isNotEmpty(),
                                creationSupported = cardCreationSupported,
                            ),
                        ),
                        body = stringResource(
                            cardEmptyStateRes(
                                hasCards = cards.isNotEmpty(),
                                creationSupported = cardCreationSupported,
                            ),
                        ),
                        topInset = topInset,
                        bottomInset = bottomInset,
                    )
                } else if (showStacked(collapsed, searchActive)) {
                    CollapsedCardStackHost(visibleCards, topInset, bottomInset) { collapsed = false }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        // 顶部留白走 contentPadding（**不是**外层容器 padding）：
                        // 外层 padding 会把视口整体下压，内容永远画不到顶栏区域，
                        // 「收起后顶栏透明、内容从下方穿过」就不成立（顶栏下留一条死区）。
                        // 与密码 / 验证码列表同一套留白结构（卡片不再自带外边距）。
                        contentPadding = PaddingValues(
                            start = Spacing.lg,
                            top = topInset,
                            end = Spacing.lg,
                            bottom = Spacing.sm + bottomInset,
                        ),
                        verticalArrangement = Arrangement.spacedBy(CARD_GAP),
                    ) {
                        items(visibleCards, key = { it.id }) { item ->
                            // 「长按选中 → 左滑 → 松手过半 → 二次确认」（软删除进回收站），
                            // 与密码 / 验证码 / 通行密钥列表**同一套纪律**。
                            // ⚠️ 2026-09-16：卡包页此前没有多选机制，删除是"直接左滑"。
                            // 用户反馈误触太多 ⇒ 补一个**轻量选中态**（见 [selectedCardId]）：
                            // 长按卡片选中它，选中后左滑才可删；点其他卡片或返回键取消。
                            PressAndSwipeToDelete(
                                onDelete = { viewModel.deleteCard(item) },
                                selectable = selectedCardId == item.id,
                            ) {
                                CardWalletRow(
                                    item = item,
                                    isSelected = selectedCardId == item.id,
                                    // 已选中时点击 = 取消选中（给用户一个不退出的"取消"路径）；
                                    // 否则照旧打开详情。两个分支都收进 holder，主函数不新增条件。
                                    onClick = { if (!selection.handleTap(item, onOpenItem)) Unit },
                                    onLongClick = { selection.toggle(item.id) },
                                )
                            }
                        }
                    }
                }
            }
            if (!searchActive) {
                VaultixExpressiveTopBar(
                    title = TopBarTitle(stringResource(R.string.nav_card_wallet)),
                    collapseFraction = collapse,
                    modifier = Modifier.align(Alignment.TopCenter),
                    actions = {
                        // 2026-12-22：顶栏按钮液态玻璃化（开启时走玻璃珠，关闭时回退裸图标）。
                        GlassIconButton(
                            icon = Icons.Filled.Search,
                            contentDescription = stringResource(R.string.card_wallet_search_hint),
                            onClick = { searchActive = true },
                        )
                        CardWalletViewToggle(collapsed = collapsed, onToggle = { collapsed = !collapsed })
                    },
                )
            }
        }
    }

    CardCreationDialogs(
        creationBlocked = creationBlocked,
        creating = creating,
        saving = saving,
        saveTargets = saveTargets,
        currentVaultId = viewModel.currentVaultId,
        onBlockedDismiss = { creationBlocked = false },
        onDismiss = { creating = null },
        onSave = { item, targets ->
            viewModel.createCard(item, targets)
            creating = null
        },
    )
}


/**
 * 新建卡片保存结果 → Snackbar（与验证码页 `TotpDialogs` 的同一套口径）。
 *
 * 抽成独立 composable：主函数 [CardWalletScreen] 贴着 detekt `LongMethod ≤150`，
 * 而「逐种事件拼提示文案」是独立的一段。
 */
@Composable
private fun CardSaveEventSnackbar(
    events: Flow<CardWalletViewModel.SaveEvent>,
    snackbarHostState: SnackbarHostState,
    context: Context,
) {
    LaunchedEffect(events) {
        events.collect { event ->
            val message = when (event) {
                is CardWalletViewModel.SaveEvent.SavedToVaults ->
                    multiVaultSavedMessage(context, event.vaultNames)
                is CardWalletViewModel.SaveEvent.PartiallySaved ->
                    multiVaultPartialMessage(context, event.savedVaultNames, event.failed)
                is CardWalletViewModel.SaveEvent.AllFailed ->
                    context.getString(
                        R.string.item_save_failed,
                        multiVaultFailureMessage(context, event.failed),
                    )
                is CardWalletViewModel.SaveEvent.Failed ->
                    context.getString(
                        R.string.item_save_failed,
                        event.message ?: context.getString(R.string.error_unknown_no_detail),
                    )
            }
            snackbarHostState.showSnackbar(message)
        }
    }
}

/**
 * 卡包的两个创建相关弹窗（被库闸门挡下的说明 + 新建表单）。
 * 从主函数抽出，仅为把 [CardWalletScreen] 压回 detekt `LongMethod ≤150`。
 */
@Composable
private fun CardCreationDialogs(
    creationBlocked: Boolean,
    creating: VaultItem?,
    saving: Boolean,
    saveTargets: List<SaveTargetVault>,
    currentVaultId: String?,
    onBlockedDismiss: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (VaultItem, Set<String>) -> Unit,
) {
    if (creationBlocked) {
        CardCreationBlockedDialog(onDismiss = onBlockedDismiss)
    }
    val draft = creating
    if (draft != null) {
        ItemFormDialog(
            title = stringResource(R.string.card_wallet_new),
            initial = draft,
            saving = saving,
            typeEditable = false,
            // 2026-12-19：卡包新建也走「保存到库」多选（与条目 / 验证码 / 通行密钥同口径）。
            // 单库时 SaveTargetSection 自行不渲染，归属条上也不会出库筹码。
            saveTargets = saveTargets,
            currentVaultId = currentVaultId,
            onDismiss = onDismiss,
            onSave = onSave,
        )
    }
}

/**
 * 是否显示堆叠视图：仅收拢态、且不在搜索中。
 * 抽成纯函数是为了不让 `collapsed && !searchActive` 的分支挤进主函数的
 * detekt `CyclomaticComplexMethod`（主函数本就贴着 ≤14 上限）。
 */
private fun showStacked(collapsed: Boolean, searchActive: Boolean): Boolean =
    collapsed && !searchActive

/**
 * 收拢态分支的宿主：搜索态强制平铺（堆叠会藏卡片，与搜索冲突），
 * 这里的调用条件由 [showStacked] 保证。抽出来只为给主函数让出 detekt 行数。
 */
@Composable
private fun CollapsedCardStackHost(
    cards: List<VaultItem>,
    topInset: Dp,
    bottomInset: Dp,
    onExpand: () -> Unit,
) {
    CollapsedCardStack(
        cards = cards,
        topInset = topInset,
        bottomInset = bottomInset,
        onExpand = onExpand,
    )
}

/** 视图切换按钮：收拢时显示「展开」图标，展开时显示「收拢」图标（2026-12-22 起可走玻璃珠）。 */
@Composable
private fun CardWalletViewToggle(collapsed: Boolean, onToggle: () -> Unit) {
    GlassIconButton(
        icon = if (collapsed) Icons.Filled.ViewAgenda else Icons.Filled.Dashboard,
        contentDescription = stringResource(
            if (collapsed) R.string.card_wallet_expand else R.string.card_wallet_collapse,
        ),
        onClick = onToggle,
    )
}

/** 收拢态最多画几层卡（顶层完整 + 下面几层露边）。 */
private const val COLLAPSED_STACK_LAYERS = 3
/** 堆叠时每层下移量（dp）——露出资深卡的上沿，读作"一摞"。 */
private val STACK_LAYER_OFFSET = 12.dp
/** 堆叠时每层的旋转角（度），底层更大，做出手随意放上的不齐感。 */
private const val STACK_LAYER_ROTATION = 2.5f
/** 堆叠时每层的水平缩进（dp）。 */
private val STACK_LAYER_INSET = 6.dp
/** 顶层卡的外圈投影（dp）。 */
private val STACK_TOP_SHADOW = 10.dp

/**
 * 收拢态的"钱包堆栈"（2026-11-17）：把卡片错层叠放，像一摞卡插在钱包里。
 *
 * 设计取舍：
 * - **静态**：不做翻转/展开动画（用户历来对堆叠转场动效评价不佳）；
 *   点整块 = 展开回平铺，打开详情只在展开态的列表里走。
 * - **复用卡面**：每层仍是 [CardWalletRow]，银行卡/名片造型不变，只是叠在一起。
 * - **下面几层是装饰**：`enabled = false` 的 clickable 吃掉手势但不当按钮，
 *   只有顶层可点；无障碍语义整块合并成一句"N 张卡，点按展开"。
 * - 手势不碰删除：长按 / 左滑删都在展开态里，收拢态没有误触路径。
 */
@Composable
private fun CollapsedCardStack(
    cards: List<VaultItem>,
    topInset: Dp,
    bottomInset: Dp,
    onExpand: () -> Unit,
) {
    val count = cards.size
    val expandLabel = stringResource(R.string.card_wallet_expand)
    val countLabel = stringResource(R.string.card_wallet_stack_count, count)
    // graphicsLayer{} 的作用域没有 Density ⇒ 在合成期先把 dp 换算成 px。
    val density = LocalDensity.current
    val layerOffsetPx = with(density) { STACK_LAYER_OFFSET.toPx() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = Spacing.lg,
                top = topInset + Spacing.xl,
                end = Spacing.lg,
                bottom = bottomInset + Spacing.xl,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onExpand,
            )
            .semantics(mergeDescendants = true) { contentDescription = "$countLabel，$expandLabel" },
        contentAlignment = Alignment.TopCenter,
    ) {
        // 从最底层画到最顶层：index 越大越靠上（后绘制的盖住先绘制的）。
        val layerCount = count.coerceAtMost(COLLAPSED_STACK_LAYERS)
        for (layer in (layerCount - 1) downTo 0) {
            val card = cards[layer]
            // cards[0] 是顶层（最后绘制、盖在最上）：depth=0，不旋转不下移；
            // layer 越大越靠底，错层与旋转越多。
            val isTop = layer == 0
            val depth = layer.toFloat()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        rotationZ = if (isTop) 0f else depth * STACK_LAYER_ROTATION
                        // 底层往上移、露出上沿，才读得出"一摞"；往下会被顶层完全盖住。
                        translationY = -depth * layerOffsetPx
                    }
                    .padding(horizontal = STACK_LAYER_INSET * depth)
                    .then(
                        if (isTop) Modifier.shadow(STACK_TOP_SHADOW, VaultixCorner.Panel) else Modifier,
                    ),
            ) {
                CardWalletRow(
                    item = card,
                    isSelected = false,
                    onClick = onExpand,
                    onLongClick = {},
                )
            }
        }
    }
}

/**
 * 「+」被库类型闸门挡下时的说明弹框（11-07）。
 *
 * 抽成独立 Composable 有两个原因：主函数贴着 detekt `LongMethod` 上限 150；
 * 且「点新建却什么都没发生」必须有明确反馈，这条判据值得被单独看见。
 */
@Composable
private fun CardCreationBlockedDialog(onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.card_wallet_creation_blocked_title)) },
        text = { Text(stringResource(R.string.card_wallet_creation_blocked_body)) },
        // 纯展示 ⇒ 低强调 TextButton + 「关闭」（见 DialogTextButton 的 KDoc）。
        confirmButton = {
            DialogTextButton(
                text = stringResource(R.string.action_close),
                onClick = onDismiss,
            )
        },
    )
}

private val CARD_GAP = Spacing.sm

/**
 * 卡包页的「+」**该不该出现**（A3 后有三重条件）。
 *
 * 三条各管一件事，缺一条都会出一种坏味道：
 * 1. `embedded`（主界面 Tab 内嵌）——「+」由底部导航条统一承载，页内再放一个是双入口；
 * 2. `selectionActive`（长按选中态）—— 此时用户意图是"对这张卡做点什么"，悬一个新建按钮易误点；
 * 3. `creationSupported`（库类型闸门，见 [io.vaultix.vaultix.ui.common.supportsCardEntries]）
 *    —— 11-07 起 KDBX 已支持银行卡；这里仍保留判据，供未来新增库类型时统一收口。
 *
 * 抽成文件级纯函数：主 composable 贴着 detekt `CyclomaticComplexMethod` 上限
 * （同 [rememberCardSelection] 被抽成 holder 的理由），且这条判据值得被单测直接钉。
 */
private fun cardWalletFabVisible(
    embedded: Boolean,
    selectionActive: Boolean,
    creationSupported: Boolean,
): Boolean = !embedded && !selectionActive && creationSupported

/**
 * 卡包空态文案（三选一，A3 后多了一个"库类型不支持"分支）。
 *
 * - 有卡但被搜索词滤空 ⇒「没有匹配的卡片」；
 * - 没卡且建得成 ⇒「还没有银行卡。按 + 添加一张。」；
 * - 没卡且**建不成**（未来新增的受限库类型）⇒ 说明这个库不支持卡片 ——
 *   此时界面上根本没有「+」，文案不能再教用户去按一个不存在的按钮。
 *   ⚠️ 11-07 起 KDBX 已支持银行卡，正常不会走到这一支。
 */
private fun cardEmptyStateRes(hasCards: Boolean, creationSupported: Boolean): Int = when {
    hasCards -> R.string.card_wallet_no_match_body
    creationSupported -> R.string.card_wallet_empty_body
    else -> R.string.card_wallet_empty_kdbx_body
}

/**
 * 空态**标题**（正文见 [cardEmptyStateRes]）。
 *
 * ⚠️ 2026-10-19：这里原来没有标题，只有一句正文。拆成"标题 + 正文"是为了让用户一眼分清
 * 「搜索没命中」和「我这个库本来就没有卡」—— 这两件事以前都是同一团灰字。
 */
private fun cardEmptyTitleRes(hasCards: Boolean, creationSupported: Boolean): Int = when {
    hasCards -> R.string.card_wallet_no_match_title
    creationSupported -> R.string.card_wallet_empty_title
    else -> R.string.card_wallet_empty_kdbx_title
}

/**
 * 卡包搜索过滤：标题 / 备注 / 用户名任一命中即可（不区分大小写）。
 *
 * 抽成**顶层私有函数**（而不是页面内的 lambda）有两个原因：纯函数好单测；
 * 且 detekt `CyclomaticComplexMethod` 会把它算进调用方的复杂度，独立后互不影响。
 */
private fun filterCards(cards: List<VaultItem>, query: String): List<VaultItem> {
    val keyword = query.trim()
    if (keyword.isEmpty()) return cards
    return cards.filter { item ->
        item.title.contains(keyword, ignoreCase = true) ||
            item.username.contains(keyword, ignoreCase = true) ||
            item.notes.contains(keyword, ignoreCase = true)
    }
}

/**
 * 卡包页的**轻量选中态**：记住"当前被选中的那一张卡"，作为左滑删除的前置门槛
 * （2026-09-16 用户反馈「直接滑动就删除」误触太多）。
 *
 * ## 为什么是"单值"而不是一整套多选
 *
 * 密码 / 验证码页的多选是为了**批量操作**（底栏统计 + 批量删）。卡包页没有批量需求，
 * 防误触只需要「先选中」这一个语义 ⇒ 用一个 `String?` 就够，不必引入复选框、
 * 批量工具条、底栏统计那一整套（那会把 CardWalletScreen 的分支数推过
 * detekt `CyclomaticComplexMethod`）。
 *
 * ## 三条规则
 *
 * 1. **长按切换**（点同一张 = 取消）；
 * 2. **点其他卡 = 打开详情；已有选中时点任何卡 = 先取消选中**（给用户一个明确的
 *    "退出选中态"路径，不必去按返回键）；
 * 3. **选中项从列表里消失（切库 / 搜索过滤 / 已删除）自动清空** —— 否则会出现
 *    "幽灵选中"：屏上没有任何卡片高亮，但状态里还记着一个 id。
 *
 * ⚠️ 用 `rememberSaveable`：旋转屏幕后选中态不该丢（否则用户会以为"我明明选中了"）。
 */
@Composable
private fun rememberCardSelection(visibleCards: List<VaultItem>): CardSelectionState {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    // 选中项不在当前可见列表里 ⇒ 清空（切库 / 搜索词变化 / 该条已被删除）。
    LaunchedEffect(visibleCards, selectedId) {
        if (selectedId != null && visibleCards.none { it.id == selectedId }) {
            selectedId = null
        }
    }
    return remember(selectedId) { CardSelectionState(selectedId) { selectedId = it } }
}

/**
 * [rememberCardSelection] 的返回值：选中 id + 两个动作。
 *
 * ⚠️ 动作不是直接暴露 `setter`：调用点（[CardWalletRow] 的 onClick/onLongClick）
 * 里写 `if (selected != null) … else …` 会把分支数堆进主 composable。
 * 收成方法后，调用点各只剩**一次函数调用**。
 */
private class CardSelectionState(
    val selectedId: String?,
    private val update: (String?) -> Unit,
) {
    /** 长按：选中 / 取消选中。 */
    fun toggle(id: String) {
        update(if (selectedId == id) null else id)
    }

    /** 清除选中（返回键 / 点到别处）。 */
    fun clear() = update(null)

    /**
     * 单击：已有选中 ⇒ 只取消选中（不打开详情）；无选中 ⇒ 打开详情。
     *
     * @return 是否已把这次点击消费掉（`true` = 用于取消选中）。
     */
    fun handleTap(item: VaultItem, onOpen: (VaultItem) -> Unit): Boolean {
        if (selectedId == null) {
            onOpen(item)
            return false
        }
        clear()
        return true
    }
}

/**
 * 卡包条目：**按条目类型分发到两种造型**，不再共用一条列表行模板。
 *
 * 详见 [BankCardFace] / [IdentityCardFace] 的文件头：银行卡要做成实体卡，
 * 身份条目要做成名片。这两者刻意不统一 —— 旧版强行套同一个 `EntryCard` 行模板，
 * 结果是「一张银行卡看起来和一条密码记录一样」，用户认不出手里有什么。
 *
 * ⚠️ 三个交互契约原样透传，换造型不动语义：
 *   整卡点击开详情 / 长按选中 / 选中态有可见描边（左滑删除的前置门槛）。
 */
@Composable
private fun CardWalletRow(
    item: VaultItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (item.type == VaultItemType.Identity) {
        IdentityCardFace(
            item = item,
            selected = isSelected,
            onClick = onClick,
            onLongClick = onLongClick,
        )
        return
    }
    val card = item.card
    val brand = remember(card?.number, card?.brand) {
        CardBrandDetector.detect(card?.number.orEmpty(), card?.brand.orEmpty())
    }
    BankCardFace(
        item = item,
        brand = brand,
        selected = isSelected,
        onClick = onClick,
        onLongClick = onLongClick,
    )
}
