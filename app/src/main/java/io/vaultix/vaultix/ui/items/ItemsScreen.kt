package io.vaultix.vaultix.ui.items

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.annotation.StringRes
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.vaultix.ui.common.LocalScrollTopTick
import io.vaultix.vaultix.ui.common.ScrollToTopEffect
import io.vaultix.vaultix.ui.glass.vaultixHazeSourceFromLocal
import io.vaultix.model.VaultFolder
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultOrganization
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.glass.GlassIconButton
import io.vaultix.vaultix.ui.glass.glassDecoPill
import io.vaultix.vaultix.ui.glass.glassButtonInk
import io.vaultix.vaultix.ui.glass.GlassOverlayHost
import io.vaultix.vaultix.ui.glass.LiquidGlassSheet
import io.vaultix.vaultix.ui.glass.LocalHonorGlassEnabled
import io.vaultix.vaultix.ui.glass.isHonorGlassRuntimeSupported
import io.vaultix.vaultix.ui.glass.LocalGlassOverlayHost
import io.vaultix.vaultix.ui.glass.LocalLiquidGlassEnabled
import io.vaultix.vaultix.ui.glass.isDarkSurface
import io.vaultix.vaultix.ui.common.AppLabel
import io.vaultix.vaultix.ui.common.Capability
import io.vaultix.vaultix.ui.common.CapabilityIcon
import io.vaultix.vaultix.ui.common.EmptyState
import io.vaultix.vaultix.ui.common.DockInsetSnackbarHost
import io.vaultix.vaultix.ui.common.capabilityTint
import io.vaultix.vaultix.ui.common.CloudSyncIcon
import io.vaultix.vaultix.ui.common.KdbxSourceTarget
import io.vaultix.vaultix.ui.common.VaultSourceCloudIcon
import io.vaultix.vaultix.ui.common.kdbxSourceTargetOf
import io.vaultix.vaultix.ui.common.kdbxSyncLineRes
import io.vaultix.vaultix.ui.common.syncLineToneOf
import io.vaultix.vaultix.ui.common.EntryCard
import io.vaultix.vaultix.ui.common.EntryCardIconSize
import io.vaultix.vaultix.ui.common.VaultixMorphingProgress
import io.vaultix.vaultix.ui.common.selectableItemTypes
import io.vaultix.vaultix.ui.common.SaveTargetVault
import io.vaultix.vaultix.ui.common.multiVaultFailureMessage
import io.vaultix.vaultix.ui.common.multiVaultPartialMessage
import io.vaultix.vaultix.ui.common.multiVaultSavedMessage
import io.vaultix.vaultix.ui.common.EntryCardIconSpacing
import io.vaultix.vaultix.ui.common.EntryCardTextSpacing
import io.vaultix.vaultix.ui.common.EntryCardTitleLineHeight
import io.vaultix.vaultix.ui.common.ItemFormDialog
import io.vaultix.vaultix.ui.common.FormTypeChoice
import io.vaultix.vaultix.ui.common.blankItemFor
import io.vaultix.vaultix.ui.common.ItemFilter
import io.vaultix.vaultix.ui.common.PressAndSwipeToDelete
import io.vaultix.vaultix.ui.common.SelectionActionBar
import io.vaultix.vaultix.ui.common.KdbxConflictChoice
import io.vaultix.vaultix.ui.common.KdbxConflictDialog
import io.vaultix.vaultix.ui.common.SyncAgo
import io.vaultix.vaultix.ui.common.SyncBadge
import io.vaultix.vaultix.ui.common.syncAgoLabel
import io.vaultix.vaultix.ui.common.syncAgoOf
import io.vaultix.vaultix.ui.common.SyncStatusDot
import io.vaultix.vaultix.ui.common.SiteIcon
import io.vaultix.vaultix.ui.common.syncStatusDotColor
import io.vaultix.vaultix.ui.common.syncStatusDotDescription
import io.vaultix.vaultix.ui.common.TopBarTitle
import io.vaultix.vaultix.ui.common.VaultixExpressiveTopBar
import io.vaultix.vaultix.ui.common.VaultixSearchTopAppBar
import io.vaultix.vaultix.ui.common.itemTypeLabelRes
import io.vaultix.vaultix.ui.common.BadgeTone
import io.vaultix.vaultix.ui.common.TypeBadge
import io.vaultix.vaultix.ui.common.rememberImmersiveBarPadding
import io.vaultix.vaultix.ui.common.TopBarState
import io.vaultix.vaultix.ui.common.rememberScrollCollapseFraction
import io.vaultix.vaultix.ui.common.MiddleEllipsizedText
import io.vaultix.vaultix.ui.common.MiddleEllipsizedTextInIntrinsicScope
import io.vaultix.vaultix.ui.common.toggleSelection
import io.vaultix.vaultix.ui.common.VaultCardInfo
import io.vaultix.vaultix.ui.common.syncBadgeColor
import io.vaultix.vaultix.ui.common.syncBadgeLabel
import io.vaultix.vaultix.ui.common.vaultCardInfoOf
import io.vaultix.vaultix.ui.common.vaultTopBarTitle
import io.vaultix.vaultix.ui.common.vaultOriginLabel
import io.vaultix.vaultix.ui.shell.BottomDockOccupiedHeight
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import io.vaultix.vaultix.ui.common.motionSpatialFast
import androidx.compose.ui.platform.LocalView
import io.vaultix.vaultix.ui.motionpreview.SharedViewBridge

/**
 * 条目列表（Docs/08 S7 最小版）+ 新建条目对话框（S10 最小版）。
 *
 * - 大标题随滚动缩放（Docs/16 §4 交互基线）；
 * - 同步状态提示条 + 手动同步 / 立即锁定动作；
 * - 行点击 → 详情页；空态居中引导；新建走 dirty 队列 + 轻量推送。
 */

/** 同步成功/跳过提示的自动消失延迟（ms）。 */
private const val NOTE_DISMISS_DELAY_MS = 2_000L

/**
 * Inset Grouped 分组底板的圆角半径（2026-12-30 包 E2，对齐方案视觉稿 22dp）。
 * 整组共享一张圆角底板：仅组内首行带上圆角、末行带下圆角、单条组四角全圆角。
 */
private val GROUP_CARD_CORNER = 22.dp

/** 行间细分割线宽度（0.5dp 细线，替代每行 0.5dp 外描边卡框）。 */
private val GROUP_DIVIDER_THICKNESS = 0.5.dp

/** 底板模式下的行垂直内边距（12dp，比散卡 16dp 紧凑，一屏多看 2~3 条）。 */
private val GROUP_ROW_VERTICAL_PADDING = Spacing.md

/**
 * #285 第 2 项：**分组的 Gestalt 接近性**（组内紧 / 组间松）。
 *
 * 此前 `LazyColumn` 用统一的 `Arrangement.spacedBy(ITEM_CARD_GAP)`，于是
 * 「分组头 ↔ 首条」「条 ↔ 条」「上一组末条 ↔ 下一组分组头」三段间距**全相等**。
 * 分组头自己又是一张带底、带完整圆角的卡片 ⇒ 它读起来不是"这一组的标题"，
 * 而是插在列表里的一条**分割条**，用户原话「让页面有一种分割的割裂感」。
 *
 * ⇒ 间距改由每个 item 自己给（列表 `spacedBy(0)`），三档拉开：
 *
 * | 位置 | 间距 | 语义 |
 * |---|---|---|
 * | 组与组之间 | [GROUP_SECTION_GAP] 20dp | 「这是另一组」 |
 * | 组内条目之间 | [GROUP_ITEM_GAP] 4dp | 「这些是同一组」 |
 * | 分组头 ↔ 首条 | [GROUP_HEADER_GAP] 2dp + 头自身的 4dp 下内边距 | 标题贴着内容 |
 *
 * 同时把分组头的独立卡底去掉（见 [GroupHeader] 的 #285 段）：M3 的 section header
 * 是**无背景**的小标题，有背景有圆角的是卡片 —— 两张同形状的卡并排正是割裂感的来源。
 * ⚠️ 2026-12-31 更正：上表仅适用于 [grouped = true] 的分段列表。不分组模式在 E2 里被
 *    误当成「一个包含全部条目的超大组」，零间距拼成贯穿全屏的大色板 ⇒ 现恢复独立散卡
 *    （[UNGROUPED_ITEM_GAP] = 8dp + 独立圆角 + 0.5dp 描边，底色中性）。
 */
private val GROUP_SECTION_GAP = 20.dp

/**
 * 组内条目纵向间距：**0dp**（2026-12-30 包 E2 Inset Grouped）。
 * 行与行不再各自独立成卡，而是零间距拼接成一张 22dp 圆角底板，行间用缩进细线分隔；
 * 组与组之间仍由 [GROUP_SECTION_GAP] 拉开，满足「组内一体 / 组间分明」。
 */
private val GROUP_ITEM_GAP = 0.dp

/** 分组头与首条之间的额外间距（头自身还有 `Spacing.xs` 的下内边距）。 */
private val GROUP_HEADER_GAP = UiSize.HairGap

/**
 * 不分组模式的条目间距：**8dp**（2026-12-31，恢复 E2 之前的独立散卡呼吸感）。
 * 刻意不叫 `ITEM_CARD_GAP`：E2 的规则测试禁止该旧名，避免两套间距真源混淆。
 */
private val UNGROUPED_ITEM_GAP = Spacing.sm

/** 分组折叠/展开的箭头动画时长（对齐 Bastion 的 200ms 补间）。 */
private const val GROUP_ANIM_MS = 200

/**
 * `LazyColumn` 的 `contentType`：**决定滚动时哪些项可以复用彼此的 composition**。
 *
 * ## 为什么必须写（省电的真头，不是微优化）
 *
 * `LazyColumn` 复用 composition 的前提是「新旧两项**结构相同**」。`key` 只保证
 * 「同一张卡在数据刷新后找得回自己的状态」，**不参与复用判定**。
 * 缺 `contentType` 时 LazyColumn 只能保守处理 —— **宁可重建也不复用**：
 * 每滚一下就有若干张卡被完整重组（`PressAndSwipeToDelete` → `EntryCard` →
 * `Row` → `SiteIcon` 整条链走一遍），CPU 与电池就在这里被消耗。
 *
 * ⚠️ **这不是内存泄漏**（`LazyColumn` 照样只组合可见项），是**重复劳动**：
 * 内存占用不变，但滚动时多出成倍的重组。
 *
 * ## 为什么只分两类（而不是每种卡片一个）
 *
 * 复用只在「结构相同」之间发生；分得越细越安全，但也越难命中。这里刻意只区分
 * **列表项**与**标题/状态行**两类 —— 前者（密码/验证码/通行密钥/SSH 各页）内部
 * 结构本来就统一，后者的 `VaultStatusRow` / `GroupHeader` 与之毫无共同点。
 *
 * ⚠️ 本常量与自动填充（`autofill/engine/AutofillItemIcon`）**无关**：
 * 填充面板走的是独立渲染链路，不经过本列表，**不得**借"省电"之名改填充侧行为。
 */
private object ItemsContentType {
    /** 密码/验证码/通行密钥等**条目卡片**（同构，可互相复用）。 */
    const val ITEM = "item"

    /** 「密码库状态」行与分组标题（结构与条目不同，禁止与 [ITEM] 混用）。 */
    const val HEADER = "header"
}

/**
 * `FilterChip` 的视觉高度（M3 规格：选中/未选中态均为 32dp，横向内边距 8dp + 描边 1dp）。
 *
 * ⚠️ 它是**面板高度算式的一半**（见 [QUICK_FILTER_ROW_HEIGHT]）。此前把 32 写死在
 * 注释里、把 48 写死成常量，于是"M3 改了 chip 高度"或"我们改了内边距"时，
 * 让位常数必须靠人记得手动改 —— 现在它是因子，不是人肉同步的对象。
 */
private val FILTER_CHIP_HEIGHT = 32.dp

/** chip 错位淡入：单枚时长 / 相邻间隔 / 起始下滑像素（2026-11-17）。 */
private const val QUICK_FILTER_CHIP_APPEAR_MS = 220
private const val QUICK_FILTER_CHIP_STAGGER_MS = 30
private const val QUICK_FILTER_CHIP_SLIDE_PX = 8f

/**
 * 列表顶部的「密码库状态」行：**来源 + 条目数**（2026-09-30 用户要求）。
 *
 * 例：`vault.bitwarden.com` · `42 个条目`；`OneDrive · Vaultix/我的库.kdbx` · `12 个条目`。
 *
 * ## 长文本怎么处理（用户问「需要分开或者是缩小字号吗」）
 *
 * **不缩字号**（理由见 `ui/common/MiddleEllipsis.kt` 的文件头：它是常驻信息，
 * 缩字号等于每一眼都在付代价，而且小屏缩得最狠）。改用两条各自的规则：
 *
 * 1. **来源（域名 / 路径）走中间省略**（保头保尾）：路径的头（哪台服务器）与尾
 *    （哪个文件）最关键，中间目录最可省。尾部省略会把"打开的是哪个库"先吃掉；
 * 2. **条目数与同步角标另起一行**（2026-10-01 施工单 L1）：它们**不参与压缩**，
 *    也就永远不会被长路径挤掉 —— 这是本块信息的"锚点"：
 *    来源可以被省略号截，但"有多少条 / 云端是不是旧的"必须始终完整可读。
 *
 * ⇒ 最坏情况（WebDAV 长路径 + 窄屏）长这样（**两行**）：
 * ```
 * 🗄 WebDAV · nas.local:50…我的密码库.kdbx
 *    云端有更新 · 12 个条目
 * ```
 *
 * ## 为什么是**冷**色的一行小字，而不是卡片 / 徽标
 *
 * 它是"我在哪"的**环境信息**，不是待办、不是状态告警（告警有 [SyncNoteBanner] 与
 * 同步提示条各司其职）。做成卡片会与真正的条目卡片抢视觉权重 ——
 * 用户扫列表时第一眼应该落在条目上，不是落在"我在哪个库"。
 */
@Composable
private fun VaultStatusRow(
    card: VaultCardInfo,
    modifier: Modifier = Modifier,
    /** 库级云（[ItemCloudBadge.CLOUD_VAULT]）归属此处：一屏只画一次，不再每行重复。 */
    cloud: ItemCloudBadge? = null,
) {
    // ★ 2026-10-01（施工单 L1）：**两行**。
    //   一行放不下"长来源 + 角标 + 条目数"三样 —— 用户原话是"右边的密码库名称 +
    //   路径条目放一起，一行很长"。挤在一行时，唯一的解法是**牺牲某一项的宽度**
    //   （来源被折短 / 条目数被挤成省略号），而这两项恰恰都是不该丢的。
    //   ⇒ 竖着分两行：第一行只放来源，第二行放角标与条目数。
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Storage,
                contentDescription = null,
                modifier = Modifier.size(UiSize.MicroIcon),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(Spacing.sm))
            // 来源独占整行宽度、由 [MiddleEllipsizedText] 自己决定折到几个字符。
            MiddleEllipsizedText(
                text = card.origin,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
            // 2026-12-31 语义归位：KDBX 网盘库的「库在云上」是库级常量，
            // 从每条行尾移到这里，一屏只画一次；本地 KDBX 依旧不画（cloud = null）。
            if (cloud == ItemCloudBadge.CLOUD_VAULT) {
                Spacer(Modifier.width(Spacing.xs))
                VaultSourceCloudIcon()
            }
        }
        if (card.syncBadge != null || card.countText != null) {
            Row(
                // 缩进对齐来源文字（图标 + 图标后的间隙）⇒ 两行是一个整体信息块，
                // 而不是两个各自为政的行。
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = UiSize.MicroIcon + Spacing.sm, top = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 同步角标放在条目数**之前**：它比"有多少条"更紧急（云端可能还是旧的）。
                if (card.syncBadge != null) {
                    Text(
                        text = syncBadgeLabel(card.syncBadge),
                        // ⚠️ 两行之后"来源"不再替这一行吸收挤压 ⇒ 第二行的**可压缩项换成角标**
                        //    （`fill = false`：只占文字实际宽度，不把条目数顶到行尾）。
                        //    角标文案都很短（"云端有更新"），正常屏宽下压不到它头上。
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.labelMedium,
                        color = syncBadgeColor(card.syncBadge),
                        maxLines = 1,
                    )
                }
                if (card.countText != null) {
                    if (card.syncBadge != null) Spacer(Modifier.width(Spacing.sm))
                    // ⚠️ **不压缩**：条目数是这一行的锚点信息。分两行之后它已有整行
                    //    可用，不再需要跟长路径抢宽度 —— 这正是拆行的收益。
                    Text(
                        text = card.countText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * chip 行（[QuickFilterChips]）的上下内边距。**面板高与列表让位共用这一对值**
 * （见 [QUICK_FILTER_ROW_HEIGHT]），改它不会漏掉任何一端。
 *
 * ⚠️ 2026-10-24（用户反馈「全部、验证码、通行密钥这些展开栏目和底下的密码条目隔得很近」）：
 * 下内边距从 `Spacing.sm`(8dp) 提到 [Spacing.md](12dp)。
 *
 * 为什么只动下边、不动上边：**这两条缝挨着的邻居不一样**。
 * 上边挨着顶栏（顶栏展开时有不透明底色、收起时是浮着的按钮），8dp 够了；
 * 下边挨着**第一张条目卡片**，而卡片底色 `surfaceContainerLow` 与页面背景的对比度只有
 * 1.049（见 `EntryCard` 的 KDoc）—— 一条 8dp 的缝在像素上几乎读不出来，
 * 观感就是「chip 行坐在第一张卡片上」。12dp + 卡片自身的 0.5dp 描边，
 * 才让"面板结束 / 列表开始"这条边界成立（`.ai/conventions/8.4` 判据⑨）。
 */
private val QUICK_FILTER_ROW_PADDING_TOP = Spacing.sm
private val QUICK_FILTER_ROW_PADDING_BOTTOM = Spacing.md

/**
 * 展开后的快捷筛选 chip 行高度（上下内边距 + 32dp 高的 FilterChip）。
 *
 * 列表要按这个值**加高顶部留白**，否则 chip 行会直接压在第一条条目上
 * （`.ai/ISSUES.md` #62 记着「筛选条必须浮在内容之上」——浮着是对的，
 * 但**清单必须同步让位**，两件事不矛盾）。
 *
 * ⚠️ 2026-10-24 起它是**算式**，不再是字面量 48dp：内边距一改（见
 * [QUICK_FILTER_ROW_PADDING_BOTTOM]），面板与让位自动同步，不会再出现
 * "改了 chip 行内边距却忘了改让位常数"这种半截修复。
 */
private val QUICK_FILTER_ROW_HEIGHT =
    QUICK_FILTER_ROW_PADDING_TOP + FILTER_CHIP_HEIGHT + QUICK_FILTER_ROW_PADDING_BOTTOM

/**
 * 组织 chip 行高度（2026-10-21）：与上面那行同规格（上边不另加、下方留 [Spacing.sm]）。
 *
 * ⚠️ 只有「库里有组织」时才多这一行 —— 个人账号用户看到的面板高度必须与以前完全一致，
 * 否则他们会莫名多出一截空白（本项目的判据：**新增状态不能改变旧场景的观感**）。
 * ⇒ 正因为要保持这部分"完全一致"，[OrganizationFilterChips] 的下内边距**仍是 8dp**，
 *   上边距由上一行自带的下内边距提供（2026-10-24 前是 `bottom = Spacing.sm` 自守）。
 */
private val QUICK_FILTER_ORG_ROW_HEIGHT = Spacing.sm + FILTER_CHIP_HEIGHT

/**
 * 展开态面板与下方列表之间**额外**让出的呼吸缝（2026-10-24，用户反馈「隔得很近」）。
 *
 * 与面板高度用**同一个** `animateDpAsState` 驱动（见 [rememberQuickFilterRowInset]），
 * 因此它天然与 `expandVertically` 逐帧同步 —— 不会在动画中途露出缝隙或压住首条。
 *
 * 为什么不是把 12dp 直接加进 [QUICK_FILTER_ROW_PADDING_BOTTOM]：那会让「面板有多高」
 * 与「列表要让多少」共用一对内边距值，日后调任何一个都会牵动另一个。
 * 呼吸缝是**面板之外的空白**，是列表让位的职责，所以留在这里。
 */
private val QUICK_FILTER_LIST_GAP = Spacing.sm

/**
 * 搜索态的返回手势：主界面是**根路由**（导航栈里没有上一层），不拦系统返回就会
 * 直接结束 Activity 退回桌面 —— 用户期望的是「退出搜索、回到列表」。
 */
@Composable
private fun SearchBackHandler(enabled: Boolean, onClose: () -> Unit) {
    BackHandler(enabled = enabled) { onClose() }
}

/**
 * 展开后的快捷筛选 chip 行让位高（随展开/收起动画变化）。
 *
 * 抽成独立函数的原因有两个：`animateDpAsState` 的 label 得在这里写；主 composable
 * 已贴着 detekt `LongMethod ≤150` 的门禁线。
 *
 * ⚠️ 两条与 [QuickFilterPanel] 的契约（改一头必须改另一头）：
 * ① `animationSpec` 必须与面板的 `expandVertically` 同为 `tween(GROUP_ANIM_MS)`
 *   —— 不同源会在动画中途错位一帧（`.ai/conventions/8.4` 第 ⑦ 条）；
 * ② 值必须等于「面板真实高度 + [QUICK_FILTER_LIST_GAP]」。面板高度是
 *   `上下内边距 + 32dp chip`（有组织时再加一行），2026-10-24 起这份算式只在这里
 *   和 [QUICK_FILTER_ROW_HEIGHT] 各写一次。
 */
@Composable
private fun rememberQuickFilterRowInset(expanded: Boolean, organizationRow: Boolean = false): Dp =
    animateDpAsState(
        // 2026-10-21：有组织时面板多一行（组织 chip 行），让位必须同步加高
        // —— 否则组织 chip 行会压住第一条条目（与 #62 同一类问题）。
        // 2026-12-23：标签入口已并入第一排 chip（不再单独占一行），故仍只有组织行这一档。
        targetValue = if (!expanded) {
            0.dp
        } else if (organizationRow) {
            QUICK_FILTER_ROW_HEIGHT + QUICK_FILTER_ORG_ROW_HEIGHT + QUICK_FILTER_LIST_GAP
        } else {
            QUICK_FILTER_ROW_HEIGHT + QUICK_FILTER_LIST_GAP
        },
        animationSpec = tween(GROUP_ANIM_MS),
        label = "items_filter_row_inset",
    ).value

/**
 * 列表顶部让位 = 沉浸式顶栏高 + 展开中的筛选行高。**这两个量都只能喂给
 * `LazyColumn.contentPadding`，绝不能做成外层容器的 padding。**
 *
 * ⚠️ 2026-09-13 用户反馈「密码条目往下滑动时上方还是不能透明，不够沉浸」。根因是
 * 状态栏让位被写成了 `Column` 里的**固定 `Spacer(Modifier.height(barPadding))`** ——
 * 列表视口被整体下压，内容永远画不到顶栏那一条带子里 ⇒ 顶栏再半透明也没有东西透出来。
 * 这与 `.ai/ISSUES.md` #67 是**同一个根因**，只是当时只修了验证码页 / 卡包页，密码页漏了。
 * 现在改成与 `TotpCodesScreen` / `CardWalletScreen` 完全一致的写法：让位只走
 * `contentPadding`，列表从 y=0 开始铺。
 *
 * ⚠️ 同步横幅（`SyncNoteBanner`）是列表的**兄弟节点**、不随列表滚动：它出现时会自己
 * 占掉「状态栏 + 横幅高」那一段。此时 `contentPadding` 若再加一份 `barPadding`，
 * 横幅与首条之间就会凭空多出一条 `barPadding` 的空白（旧 bug：下拉刷新区大块空白）。
 * 因此横幅可见时**只留筛选行高**。
 *
 * ⚠️ 搜索态是例外：`Scaffold` 已按 `ScaffoldDefaults.contentWindowInsets` 为搜索顶栏
 * 预留了高度（见调用点的 `contentWindowInsets`），这里必须归零。
 */

private fun itemsTopInset(
    searchActive: Boolean,
    barPadding: Dp,
    filterRowInset: Dp,
    bannerVisible: Boolean,
): Dp = when {
    searchActive -> 0.dp
    bannerVisible -> filterRowInset
    else -> barPadding + filterRowInset
}

/**
 * ⚠️ 2026-11-08：这里原有的「外壳下移 + 列表让位 + 逐项绘制补偿 + 滚动锚点」
 * 四件套**已整条拆除**（#182 补偿链，见 `.ai` 11-08 part3）。
 *
 * 它诞生于「展开筛选时偷偷把列表滚回顶部、但画面一像素不跳」。当晚用户否决了
 * 「偷偷回顶部」并加了「展开筛选时回到列表顶部」开关 —— 开关打开就等于**明确要求
 * 位置改变**，「画面不跳」这个目标本身不再成立，补偿链只剩负债：
 *
 * - 切筛选时两个 `LaunchedEffect` 都写 `listState`，锚点 `scrollToItem(0, 56)` 会被
 *   清成 0，首项净下沉 56dp ⇒ chips 与第一张卡片之间凭空多出一条空白（第 2 次起必现）；
 * - `holding` 判据拿 `filter == All` 冒充「列表在顶部」，开关一开就被永久锁死；
 * - 更根本的是 foundation 明确保证 `scrollToItem` 的 offset **不保证生效**：条目不够
 *   填满视口时会走 `toScrollBack` 把 offset 钳回 0 ⇒ SSH 这类短列表**补不回来**；
 * - 空态吃含 reveal 的 `topInset` 却没有 `compensate()`，额外再沉 56dp。
 *
 * 现在的口径：**让位只走 [itemsTopInset] → `LazyColumn.contentPadding.top`**（72dp），
 * 首项天然落在 chips 下方 8dp；滚动位置只在 [rememberFilterBarCollapse] **一处**写，
 * 且必须过偏好开关门控。位置类状态不再绑成「需要运行时凑齐的等式」。
 */

/**
 * 顶栏收起度 —— 把两条**与"筛选"耦合**的规则收在这里（主函数才能守住 detekt `LongMethod`）。
 *
 * **规则一：切换快筛 = 换了一份数据视图 ⇒ 列表回到顶部（但受偏好开关门控）。**
 * 2026-10-24 用户反馈「往下滑的时候点筛选会直接返回最上面，不友好」⇒ 默认**不回顶部**。
 * 只有用户在「显示选项」里打开「展开筛选时回到列表顶部」、且面板确实展开时才回。
 * ⚠️ **本函数是全页唯一允许写 `listState` 滚动位置的地方**（2026-11-08 收口）：
 * 此前另有 `rememberListEdgeHolder` 也在写，两处互相抢滚动位，是筛选区空白的根因之一。
 * 新增任何「回顶部 / 滚动到某处」的需求都请加在这里，不要再开第二个 `LaunchedEffect`。
 *
 * **规则二：筛选面板展开期间，收起度冻结为「展开」。**
 * 2026-09-15 用户实测：点开面板后连续切筛选（全部→验证码→通行密钥→SSH→**再点回全部**），
 * 标题会从 26sp 缩成 16sp、像"被滑下去了"，而且**那个状态下再点 chip 更卡**。
 * 根因是一圈**互相喂的状态**：收起度 ← 列表滚动位；而 `contentPadding.top` 里含着
 * `filterRowInset`（面板展开多出约 56dp）与 `barPadding`（又由收起度驱动）
 * ⇒ 面板一展开，顶部内边距变大，LazyColumn 把这份位移记进
 * `firstVisibleItemScrollOffset`：**视觉上列表还在顶部，判据 `offset > 8dp` 却已经成立**。
 * 面板展开时顶栏本来就该是展开的（标题刚被点过）⇒ 直接冻结，把回路切断。
 *
 * @param jumpToTop 「展开筛选时回到列表顶部」偏好；false 时**完全不碰**滚动位置。
 */
@Composable
private fun rememberFilterBarCollapse(
    listState: LazyListState,
    panelExpanded: Boolean,
    filter: ItemsQuickFilter,
    jumpToTop: Boolean,
): Float {
    // 唯一滚动位写入点：开关关闭 ⇒ 一个字节都不碰；打开 ⇒ 展开面板 / 换分类时直接回顶。
    // 不传 scrollOffset：拆掉补偿链后不再需要「首项向上滚出 56dp」这个不可靠的锚点
    // （短列表会被 foundation 钳回 0，见上方拆除说明）。
    LaunchedEffect(panelExpanded, filter, jumpToTop) {
        if (jumpToTop && panelExpanded) listState.scrollToItem(0)
    }
    val scrollCollapse = rememberScrollCollapseFraction(listState)
    return if (panelExpanded) 0f else scrollCollapse
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemsScreen(
    onBack: () -> Unit,
    onLocked: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenItem: (VaultItem) -> Unit,
    /**
     * 验证码页出口；**null = 宿主不需要该入口**。
     *
     * 主界面（[io.vaultix.vaultix.ui.shell.MainShellScreen]）底部已有「验证码」页签，
     * 传 null 就不会在 ⋮ 菜单里重复出现；autofill 的条目路由（`ItemsRoute`）没有底部
     * 导航，必须传真值，否则那一侧将**没有任何**通往验证码页的路。
     */
    onOpenTotp: (() -> Unit)? = null,
    /**
     * 主界面 Tab 内嵌模式（main-shell-migration 阶段 2）：
     * 隐藏返回键（无上层可返回）与 FAB（「+」由底部导航条统一承载）。
     */
    embedded: Boolean = false,
    /**
     * 「切换密码库」出口（null = 只有一个库，菜单项隐藏）。
     *
     * issue #96：多库并存时此前**没有**任何语义正确的切库入口 —— 用户能碰到的
     * 只有「锁定」（语义相反），于是「添加了 KDBX 却找不到怎么进去」。
     */
    onSwitchVault: (() -> Unit)? = null,
    /**
     * 当前活跃库**未解锁**时，空态里「去解锁」的出口（2026-09-15 加的兜底）。
     *
     * 正常不该走到：设置页点未解锁的库会直接去解锁页。此出口是防「活跃库落在锁定库上」
     * 这一类静默状态（冷启动恢复 / 未来新入口）——兜底也要能自救，而不只是显示一句话。
     */
    onUnlockVault: () -> Unit = {},
    /** 外部「+」请求计数：非零即打开新建表单（宿主在消费后清零，避免重复弹出）。 */
    addRequest: Int = 0,
    onAddConsumed: () -> Unit = {},
    /**
     * 动作面板选中的新建项（方案 C，2026-12-22）：真实类型 + WiFi / 条码虚拟筹码。
     * 只影响 `CreateItemDialog` 的 blankItem；`ItemFormDialog` 从 marker 判定 WiFi/条码模式，
     * `fallbackFormType` 再按库类型兜底（KDBX 只收 Login / SecureNote）。默认真实 Login。
     */
    initialNewItemType: FormTypeChoice = FormTypeChoice.Real(VaultItemType.Login),
    /** 底部叠层悬浮栏占用的高度（宿主给；非内嵌时为 0）——列表要留出它，否则末条被压住。 */
    bottomInset: Dp = 0.dp,
    viewModel: ItemsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listProjection by viewModel.listProjection.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val organizations by viewModel.organizations.collectAsStateWithLifecycle()
    val groupMode by viewModel.groupMode.collectAsStateWithLifecycle()
    val siteMatchMode by viewModel.siteMatchMode.collectAsStateWithLifecycle()
    val cardDisplayMode by viewModel.cardDisplayMode.collectAsStateWithLifecycle()
    val showIcon by viewModel.showIcon.collectAsStateWithLifecycle()
    val jumpToTop by viewModel.filterJumpToTop.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    // 下拉刷新 state 提到这里：整页叠层的顶栏细线共享同一份拖动/同步进度（2026-12-21 方案 A）。
    val pullState = rememberPullToRefreshState()
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var displayOptionsOpen by rememberSaveable { mutableStateOf(false) }
    // 顶栏点库名 → 展开快捷筛选条（对齐 Bastion `titleExpanded`）。
    // **默认收起**（用户要求就是「点库名展开」这个动作本身；一直摊开会让列表少一行）。
    // 走 rememberSaveable：切 Tab 回来仍保持展开（用户刚点开就切走再回来，不该又收起来）。
    var quickFiltersExpanded by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    ScrollToTopEffect(LocalScrollTopTick.current) { listState.animateScrollToItem(0) }
    val collapse = rememberFilterBarCollapse(
        listState,
        quickFiltersExpanded,
        state.quickFilter,
        jumpToTop,
    )
    val (_, barPadding) = TopBarState.rememberFor(collapse)
    // ⚠️ 挤在一行是有意的：主 composable 贴着 detekt `LongMethod ≤150` 的门禁线
    // （2026-09-13 这一批加了「让位走 contentPadding」后曾到 152 行，靠压这行回到 147）。
    val filterRowInset = rememberQuickFilterRowInset(quickFiltersExpanded, organizations.isNotEmpty())
    // 让位只走 contentPadding（见 [itemsTopInset]）：不再有外壳下移 / 反向补偿这一层。
    val listTopInset = itemsTopInset(searchActive, barPadding, filterRowInset, state.syncNote != null)
    // 「这个库在哪 · 有多少条」（2026-09-30 用户要求）：在本层算一次，供 ⋮ 菜单卡片与
    // 列表状态行**共用**（各算各的迟早出现"卡片 42 条、列表 41 条"）。
    // ⚠️ 未解锁时 countText 为 null：条目数不可知 ≠ 0。
    val vaultCard = state.vault?.let { v -> vaultCardInfoOf(v, state.items.size).copy(syncDot = state.syncDot) }
    // 搜索关闭动作（点 × 与系统返回共用）：退出搜索态 + 清空输入。
    val closeSearch: () -> Unit = { searchActive = false; viewModel.setQuery("") }
    SearchBackHandler(enabled = searchActive, onClose = closeSearch)
    // 折叠起来的分组 key（默认全部展开；存 saveable，切 Tab 回来不丢）。
    var collapsedGroups by rememberSaveable { mutableStateOf(emptySet<String>()) }
    // 长按多选（对齐 Bastion：长按条目 → 选择框 + 底部批量操作条）。
    // 用「集合非空」当开关，省掉一个必须与它同步的布尔量。
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    // 多选态优先吃掉返回手势：否则一按返回就整页退出，前面勾的全白勾了。
    BackHandler(enabled = selectedIds.isNotEmpty()) { selectedIds = emptySet() }

    // 分组（纯逻辑在 ItemsGrouping.kt；不分组时只有一项、标题为空 → UI 不画分组头）。
    val groups = rememberGroupedItems(listProjection.items, folders, groupMode, siteMatchMode)

    // 底部导航条「+」→ 打开新建表单（Tab 内嵌时不展示自己的 FAB）
    AddRequestEffect(addRequest, onAddConsumed) {
        showCreateDialog = true
    }

    SaveEventSnackbar(viewModel = viewModel, hostState = snackbarHostState)

    Scaffold(
        // 悬浮底栏是叠层 ⇒ Snackbar 按 bottomInset 抬到 Dock 之上（同 SelectionActionBar 的 dockInset）。
        snackbarHost = { DockInsetSnackbarHost(snackbarHostState, bottomInset) },
        // 顶栏改为**浮在内容之上**（沉浸式，见 [VaultixExpressiveTopBar]）：
        // Scaffold 不再为顶栏预留高度，状态栏内边距由顶栏自己处理。
        contentWindowInsets =
            if (searchActive) ScaffoldDefaults.contentWindowInsets else WindowInsets(0, 0, 0, 0),
        topBar = {
            // 搜索态保留固定高度顶栏（输入框不能塞进会折叠的大标题里）。
            if (searchActive) {
                ItemsSearchBar(viewModel = viewModel, onClose = closeSearch)
            }
        },
        floatingActionButton = {
            // 2026-10-01 起 KDBX 也能新建（阶段 B 写回上线），不再有"只读库不画 +"这回事。
            if (!embedded) {
                FloatingActionButton(onClick = { showCreateDialog = true }) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.items_new_item))
                }
            }
        },
        // 多选态才出现，平时不占一寸屏幕（对齐 Bastion 底部批量操作条的出现时机）。
        bottomBar = {
            if (selectedIds.isNotEmpty()) {
                ItemsSelectionBar(
                    visibleItems = listProjection.items,
                    selectedIds = selectedIds,
                    onSelectionChange = { selectedIds = it },
                    onDelete = { victims -> victims.forEach(viewModel::deleteItem) },
                )
            }
        },
    ) { padding ->
        val syncing by viewModel.isSyncing.collectAsStateWithLifecycle()
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(modifier = Modifier.fillMaxSize().vaultixHazeSourceFromLocal()) {
                // 沉浸式状态栏让位**只走列表的 contentPadding**（见 [itemsTopInset]），
                // 这里**不再**放固定 Spacer —— 放了列表就永远滑不到顶栏之下，顶栏再半透明
                // 也透不出内容（用户反馈的「上方不能透明、不够沉浸」）。
                // 同步横幅是列表的**兄弟节点**（不随列表滚动），必须自己让开状态栏高度，
                // 否则会被顶栏半透明地压住；对应地，它可见时列表只留筛选行高，免得叠出空白。
                ItemsSyncNoteHost(
                    viewModel = viewModel,
                    note = state.syncNote,
                    topPadding = if (searchActive) 0.dp else barPadding,
                    vaultName = state.vault?.name.orEmpty(),
                )
                ItemsPullToRefresh(
                    syncing = syncing,
                    onRefresh = viewModel::retrySync,
                    state = pullState,
                ) {
                    // 空态与列表的分流抽到 [ItemsBody]：本函数已贴着 detekt 的
                    // LongMethod ≤150（内联分支会直接顶破），且这里的参数传递本就很长。
                    ItemsBody(
                        projection = listProjection,
                        state = state,
                        groups = groups,
                        listState = listState,
                        groupMode = groupMode,
                        collapsedGroups = collapsedGroups,
                        displayMode = cardDisplayMode,
                        showIcon = showIcon,
                        selectedIds = selectedIds,
                        listTopInset = listTopInset,
                        bottomInset = bottomInset,
                        organizations = organizations,
                        onUnlockVault = onUnlockVault,
                        onClearFilters = viewModel::clearFilters,
                        onOpenItem = onOpenItem,
                        onToggleGroup = { key -> collapsedGroups = toggleSelection(collapsedGroups, key) },
                        onToggleSelect = { item -> selectedIds = toggleSelection(selectedIds, item.id) },
                        onDelete = { item ->
                            // 删完必须把 id 摘掉，否则底栏还会统计一条已不存在的条目。
                            selectedIds = selectedIds - item.id
                            viewModel.deleteItem(item)
                        },
                    )
                }
            }
            if (!searchActive) {
                // 顶栏 + 筛选层抽成 [ItemsTopLayer]（2026-11-09，#256）：
                // 这 30 行是纯接线，与主 Composable 的逻辑无耦合，
                // 但把 LongMethod 顶到 151 —— 第三次撞同一道线，说明该拆的是它。
                ItemsTopLayer(
                    state = state,
                    organizations = organizations,
                    embedded = embedded,
                    collapse = collapse,
                    barPadding = barPadding,
                    vaultCard = vaultCard,
                    quickFiltersExpanded = quickFiltersExpanded,
                    onToggleFilters = { quickFiltersExpanded = !quickFiltersExpanded },
                    onDismissFilters = { quickFiltersExpanded = false },
                    onDisplayOptions = { displayOptionsOpen = true },
                    onToggleSearch = { searchActive = true },
                    onBack = onBack,
                    onOpenTotp = onOpenTotp,
                    onOpenTrash = onOpenTrash,
                    onOpenFolders = onOpenFolders,
                    onLocked = onLocked,
                    onSwitchVault = onSwitchVault,
                    viewModel = viewModel,
                )
            }
            // 方案 A 顶栏下沿细线：整页叠层，按 barPadding 定位（在同步横幅之上，不占布局）。
            PullRefreshHairline(
                state = pullState,
                syncing = syncing,
                modifier = Modifier.align(Alignment.TopCenter)
                    .padding(top = if (searchActive) 0.dp else barPadding),
            )
        }
    }

    ItemDisplayOptionsHost(viewModel, displayOptionsOpen, onDismiss = { displayOptionsOpen = false })

    // 新建条目对话框的完整接线（2026-11-09 把保存 lambda 也收进宿主，见其 KDoc）。
    NewItemDialogHost(
        viewModel = viewModel,
        visible = showCreateDialog,
        folders = folders,
        vaultKind = state.vault?.kind,
        initialType = initialNewItemType,
        saving = state.saving,
        onDismiss = { showCreateDialog = false },
        onSave = { item, targets ->
            viewModel.createItem(item, targets)
            showCreateDialog = false
        },
        onCreateFolder = viewModel::createFolder,
    )
}

/**
 * 新建条目对话框的宿主（2026-10-27 抽出，#199；2026-11-09 扩参 + 收拢 lambda，#256）。
 *
 * 抽出的原因与 [ItemDisplayOptionsHost] 完全相同：主 Composable 贴着 detekt
 * `LongMethod ≤150` 的门禁线，加「文件夹管理」菜单项后到 151。
 * 这十几行是**一组完整的宿主接线**（把表单的开关 / 依赖数据 / 动作喂给对话框），
 * 拆出来有独立含义 —— 比继续压注释可读得多。
 *
 * ⚠️ **2026-11-09 第二次撞同一道线**：给表单加 `onCreateFolder` 后主 Composable 又到 151。
 * 这次的修法不是再抽一个新函数，而是把**原来留在主 Composable 里的那个 lambda 也搬进来**——
 * 保存成功后"关对话框"是**宿主**的职责（对话框自己不该管谁把它关掉），
 * 同一个语义单元的代码分居两处，才是这里反复超线的真正原因。
 *
 * @param onSave 保存条目。调用方负责"关掉对话框"，接线方不必知道这件事。
 */
@Composable
private fun NewItemDialogHost(
    viewModel: ItemsViewModel,
    visible: Boolean,
    folders: List<VaultFolder>,
    vaultKind: VaultKind?,
    initialType: FormTypeChoice,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (VaultItem, Set<String>) -> Unit,
    onCreateFolder: (name: String, onCreated: (String) -> Unit) -> Unit,
) {
    if (!visible) return
    val saveTargets by viewModel.saveTargets.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 已有标签（库内全部条目去重排序）供新建表单自动补全；一次算好传下去。
    val knownTags = remember(state.items) {
        state.items.flatMap { it.tags }.distinct().sorted()
    }
    CreateItemDialog(
        folders = folders,
        vaultKind = vaultKind,
        initialType = initialType,
        saving = saving,
        saveTargets = saveTargets,
        currentVaultId = viewModel.vaultId,
        knownTags = knownTags,
        onDismiss = onDismiss,
        onSave = onSave,
        onCreateFolder = onCreateFolder,
    )
}

/**
 * 「显示选项」浮层的宿主（2026-10-21 从主 Composable 抽出）。
 *
 * 抽出的原因：主 Composable 贴着 detekt `LongMethod ≤150` 的门禁线，加了组织筛选后到 153。
 * 这 9 行是**一组完整的宿主接线**（把 ViewModel 的四个状态/动作喂给浮层），
 * 拆出来有独立含义 —— 比继续压注释可读得多。
 */
@Composable
private fun ItemDisplayOptionsHost(
    viewModel: ItemsViewModel,
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    val groupMode by viewModel.groupMode.collectAsStateWithLifecycle()
    val siteMatchMode by viewModel.siteMatchMode.collectAsStateWithLifecycle()
    val cardDisplayMode by viewModel.cardDisplayMode.collectAsStateWithLifecycle()
    val showIcon by viewModel.showIcon.collectAsStateWithLifecycle()
    val filterJumpToTop by viewModel.filterJumpToTop.collectAsStateWithLifecycle()
    DisplayOptionsHost(
        visible = visible,
        groupMode = groupMode,
        siteMatchMode = siteMatchMode,
        cardDisplayMode = cardDisplayMode,
        showIcon = showIcon,
        filterJumpToTop = filterJumpToTop,
        onDismiss = onDismiss,
        onGroupMode = viewModel::setGroupMode,
        onCardDisplayMode = viewModel::setCardDisplayMode,
        onShowIcon = viewModel::setShowIcon,
        onFilterJumpToTop = viewModel::setFilterJumpToTop,
        onSiteMatchMode = viewModel::setSiteMatchMode,
    )
}

/**
 * 宿主「+」请求 → 打开新建表单；消费后由 [onConsumed] 清零，避免重复弹出。
 *
 * ⚠️ 2026-10-01 起**不再有"只读库要拦在这里"这一支**：KDBX 的条目写回上线（阶段 B），
 * 新建对两种库都成立。历史上这里会在 KDBX 库上弹一句"暂为只读"并把请求消费掉
 * （那是 `.ai/ISSUES.md` #106 的诚实拒绝，现在换成真支持）。
 */
@Composable
private fun AddRequestEffect(
    addRequest: Int,
    onConsumed: () -> Unit,
    onShow: () -> Unit,
) {
    LaunchedEffect(addRequest) {
        if (addRequest > 0) {
            onShow()
            onConsumed()
        }
    }
}

/**
 * 列表主体：空态与条目的分流（从 [ItemsScreen] 抽出，见调用处注释）。
 *
 * 三个空态各有前提，**不能混用**：库锁定 → 「输入主密码后即可查看」；
 * 整库为空 → 引导插画；搜索无果 → 「换个词试试」。
 */
@Composable
private fun ItemsBody(
    projection: ItemsViewModel.ListProjection,
    state: ItemsViewModel.UiState,
    groups: List<ItemsGroup>,
    listState: LazyListState,
    groupMode: ItemsGroupMode,
    collapsedGroups: Set<String>,
    displayMode: ItemsCardDisplayMode,
    showIcon: Boolean,
    selectedIds: Set<String>,
    /** 列表顶部让位，直接喂 `LazyColumn.contentPadding.top`（见 [itemsTopInset]）。 */
    listTopInset: Dp,
    bottomInset: Dp,
    organizations: List<VaultOrganization>,
    onUnlockVault: () -> Unit,
    onClearFilters: () -> Unit,
    onOpenItem: (VaultItem) -> Unit,
    onToggleGroup: (String) -> Unit,
    onToggleSelect: (VaultItem) -> Unit,
    onDelete: (VaultItem) -> Unit,
    /** 「这个库在哪 · 有多少条」（null = 未知则不画）。见 [ItemsScreen] 里的 `vaultCard`。 */
    vaultCard: VaultCardInfo? = null,
) {
    // ★ 前方预取（2026-12-20）：可见窗口之后一屏的远程站点图标提前 enqueue 进 Coil 内存缓存
    //   （非品牌站点首次进入视野时「首字母 → 图标」闪烁的根治点，见 SiteIconPrefetch.kt）。
    //   挂在 ItemsBody（而非 ItemsList）里：ItemsList 的 LazyColumn DSL 里不宜再嵌 LaunchedEffect，
    //   而这里两样输入（groups、collapsedGroups）都在身边。
    SiteIconPrefetchEffect(
        listState = listState,
        allItems = remember(groups, collapsedGroups) { visibleItemsInOrder(groups, collapsedGroups) },
        serverOrigin = state.vault?.origin,
        showIcon = showIcon,
    )
    if (projection.items.isEmpty()) {
        val vaultSummaryLoading = state.vault?.let { it.unlocked && !projection.itemsLoaded } != false
        if (state.autoOpening || vaultSummaryLoading) {
            // 房钥匙秒开中 / 库摘要未读出 / 已解锁但条目流首值未到（未知 ≠ 空库，未知 ≠ 已锁定）：只画加载进度。
            Box(
                modifier = Modifier.fillMaxWidth().padding(top = listTopInset + Spacing.xxl),
                contentAlignment = Alignment.TopCenter,
            ) {
                VaultixMorphingProgress()
            }
            return
        }
        // 空态 / 搜不到 / 被筛选筛空：同样要让位，否则文案与插画被半透明顶栏压住。
        // ⚠️ 库锁定时**不能**显示「还没有保存的密码」——那是本页最误导人的一句话
        // （2026-09-15 用户报的空白页 bug）：条目都在，只是密文读不出来。
        // ⚠️ 2026-12-23：筛选到 0 条且搜索框为空时也不能回落「还没有保存的密码」
        //   （条目都在，只是被筛选藏起来）；把当前筛选摘要传下去单列一种空态。
        ItemsEmptyState(
            query = projection.query,
            topInset = listTopInset,
            locked = state.vault?.unlocked == false,
            filterSummary = filterSummaryOf(projection, organizations),
            onUnlock = onUnlockVault,
            onClearFilters = onClearFilters,
        )
        return
    }
    // 「这个库在哪 · 有多少条」由**本层**算好后传进来（顶栏的 ⋮ 菜单卡片用的是同一份，
    // 见 [ItemsScreen] 里的 `vaultCard`）—— 两处各算各的迟早差一条。
    ItemsList(
        groups = groups,
        listState = listState,
        grouped = groupMode != ItemsGroupMode.None,
        collapsedGroups = collapsedGroups,
        displayMode = displayMode,
        showIcon = showIcon,
        serverOrigin = state.vault?.origin,
        vaultOrigin = state.vault?.origin,
        topInset = listTopInset,
        bottomInset = bottomInset,
        onToggleGroup = onToggleGroup,
        selectedIds = selectedIds,
        onToggleSelect = onToggleSelect,
        onOpenItem = onOpenItem,
        syncStates = state.syncStates,
        // ★ 2026-11-10 第三轮：这里原本只传 `kind`，把「库在不在云上」这件事丢掉了 ——
        //   判据在 [cloudSyncBadgeOrNull] 里，它需要 origin 才能分出
        //   「OneDrive 上的 KDBX」（云端库徽标）与「本地文件」（不画）。
        vaultKind = state.vault?.kind,
        onDelete = onDelete,
        vaultCard = vaultCard,
    )
}

@Composable
private fun ItemsEmptyState(
    query: String,
    topInset: Dp,
    /** 当前库**未解锁**：空列表是「读不到」而非「没有」，文案必须区分开。 */
    locked: Boolean = false,
    /** 当前生效的筛选摘要（快捷筛选 · 组织名）；null = 无筛选。 */
    filterSummary: String? = null,
    onUnlock: () -> Unit = {},
    onClearFilters: () -> Unit = {},
) {
    Box(modifier = Modifier.fillMaxSize().padding(top = topInset)) {
        when {
            locked -> LockedItemsState(onUnlock = onUnlock)
            query.isNotBlank() -> NoSearchResultState()
            filterSummary != null -> FilteredEmptyState(summary = filterSummary, onClearFilters = onClearFilters)
            else -> EmptyItemsState()
        }
    }
}

/**
 * 当前筛选摘要（顶栏副标题 / 空态共用同一口径）：快捷筛选 + 组织名，`·` 连接。
 *
 * 2026-12-23：组织筛选此前没有任何回显（收起面板后标题仍只显示库名），
 * 与快捷筛选也不再互斥；两处都走这一个函数，避免「顶栏显示了、空态没显示」的漂移。
 */
@Composable
private fun filterSummaryOf(
    state: ItemsViewModel.UiState,
    organizations: List<VaultOrganization>,
): String? = filterSummaryText(state.quickFilter, state.organizationFilter, state.tagFilter, organizations)

/** 列表空态专用：与列表本体同源（读同一个 [ItemsViewModel.ListProjection] 的筛选维度，避免错拍）。 */
@Composable
private fun filterSummaryOf(
    projection: ItemsViewModel.ListProjection,
    organizations: List<VaultOrganization>,
): String? = filterSummaryText(
    projection.quickFilter,
    projection.organizationFilter,
    projection.tagFilter,
    organizations,
)

@Composable
private fun filterSummaryText(
    quickFilter: ItemsQuickFilter,
    organizationId: String?,
    tagFilter: String?,
    organizations: List<VaultOrganization>,
): String? {
    val quick = quickFilter.takeIf { it != ItemsQuickFilter.All }
        ?.let { stringResource(quickFilterLabelRes(it)) }
    val org = organizationId?.let { id ->
        organizations.firstOrNull { it.id == id }?.name
    }
    val tag = tagFilter?.let { "#$it" }
    return listOfNotNull(quick, org, tag).joinToString(" · ").ifBlank { null }
}

/** 被筛选筛空（不是库为空，也不是搜索无果）：说清当前条件并提供一键清除。 */
@Composable
private fun FilteredEmptyState(summary: String, onClearFilters: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.items_filter_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = stringResource(R.string.items_filter_empty_body, summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.md))
        TextButton(onClick = onClearFilters) {
            Text(stringResource(R.string.items_filter_clear))
        }
    }
}

/**
 * 库未解锁时的空态（2026-09-15 用户反馈的空白页 bug 的**兜底**）。
 *
 * 正常路径不会走到这里 —— 设置页点未解锁的库会直接去解锁页。但只要有任何一条路径
 * 让活跃库落在锁定库上（冷启动恢复、外部切库、未来新入口），本页就会是空的；
 * 那时**必须说清楚是"锁着"**，而不是说"你没有条目"。所以这个兜底是必要的，
 * 它把一类"静默错误"降级成"可理解的状态"。
 */
@Composable
private fun LockedItemsState(onUnlock: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.items_locked_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = stringResource(R.string.items_locked_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.sm),
        )
        TextButton(
            onClick = onUnlock,
            modifier = Modifier.padding(top = Spacing.md),
        ) {
            Text(stringResource(R.string.items_locked_action))
        }
    }
}

/**
 * 下拉刷新的伸手区：只留 M3 的嵌套滚动检测 + 触发（松手才刷新、阈值 96dp）。
 *
 * 指示器画法已移出本函数（2026-12-21 方案 A）：由 [PullRefreshHairline] 作为整页叠层画在
 * 顶栏下沿。历史：M3 默认 Indicator 压在容器顶部（首条卡片上）——既会露「指示器到首条之间
 * 一段纯背景」的空隙，又会盖住首卡文字（用户 2026-12-21 截图反馈「太显眼」）。
 */
@Composable
private fun ItemsPullToRefresh(
    syncing: Boolean,
    onRefresh: () -> Unit,
    state: PullToRefreshState,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = syncing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
        state = state,
        // 2026-12-21「拖动即进度 · 松手才刷新」：
        //   • Material3 的触发点在 onPreFling（松手）—— 拖动期间绝不会触发；
        //   • 此前只在 syncing 时才画指示器 ⇒ 拖动过程 0 反馈，手一松就同步，体感像误触；
        //   • 同日用户拍板方案 A：指示器不再用 M3 那个 40dp 圆底 Indicator（压在首卡上太抢眼，
        //     而同步横幅已说明状态），改由整页叠层的 [PullRefreshHairline]（顶栏下沿 2dp 细线）
        //     表达 —— slot 留空，免得默认 Indicator 又画出来；
        //   • threshold 80 → 96dp（DragMultiplier 0.5 ⇒ 实际要拉 192dp），进一步防误触。
        threshold = 96.dp,
        indicator = {},
        content = content,
    )
}

/** 下拉刷新细线的几何：2dp 高 · 扫光段占 35% · 一次滑过 1200ms（同 `VaultixMorphingProgressBar` 节奏）。 */
private val PULL_LINE_HEIGHT = UiSize.HairGap
private const val PULL_LINE_SEGMENT = 0.35f
private const val PULL_LINE_SWEEP_MS = 1200

/**
 * 下拉刷新「顶栏下沿细线」（2026-12-21 用户拍板方案 A，替代 40dp 圆底云朵）。
 *
 * - 拖动中（!syncing）：线以中点为中心向两侧展开，宽度 = `distanceFraction × 屏宽`；
 *   到阈值时铺满；未到阈值松手 → 框架动画把 fraction 收回 0，线自然缩回。
 * - 同步中（syncing）：全宽淡轨 + 35% 亮段循环滑过；同步结束 `syncing=false` ⇒ fraction
 *   从 1 动画回 0，线收掉（与 [PullToRefreshBox] 的 `animateToHidden` 同步）。
 *
 * 不接收点击、不占布局：调用方把它作为根 Box 的叠加层，按 `barPadding` 对齐到顶栏下沿。
 */
@Composable
private fun PullRefreshHairline(
    state: PullToRefreshState,
    syncing: Boolean,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val lineModifier = modifier.fillMaxWidth().height(PULL_LINE_HEIGHT)
    if (syncing) {
        val transition = rememberInfiniteTransition(label = "PullRefreshHairline")
        val sweep by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = PULL_LINE_SWEEP_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "PullRefreshHairlineSweep",
        )
        Canvas(lineModifier) {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(color = lineColor.copy(alpha = 0.16f), size = size, cornerRadius = radius)
            val segment = size.width * PULL_LINE_SEGMENT
            val left = -segment + sweep * (size.width + segment)
            drawRoundRect(
                color = lineColor,
                topLeft = Offset(left, 0f),
                size = Size(segment, size.height),
                cornerRadius = radius,
            )
        }
    } else {
        Canvas(lineModifier) {
            // 在绘制阶段读 state：拖动期间每帧只重绘，不触发重组。
            val fraction = state.distanceFraction.coerceIn(0f, 1f)
            if (fraction > 0f) {
                val width = size.width * fraction
                drawRoundRect(
                    color = lineColor,
                    topLeft = Offset((size.width - width) / 2f, 0f),
                    size = Size(width, size.height),
                    cornerRadius = CornerRadius(size.height / 2f),
                )
            }
        }
    }
}

/** 分组（纯逻辑在 [groupItems]；不分组时只有一项、标题为空 → UI 不画分组头）。 */
@Composable
private fun rememberGroupedItems(
    visibleItems: List<VaultItem>,
    folders: List<VaultFolder>,
    groupMode: ItemsGroupMode,
    siteMatchMode: ItemsSiteMatchMode,
): List<ItemsGroup> {
    val context = LocalContext.current
    val resources = LocalResources.current
    return remember(visibleItems, folders, groupMode, siteMatchMode) {
        groupItems(
            items = visibleItems,
            folders = folders,
            mode = groupMode,
            siteMatchMode = siteMatchMode,
            typeLabel = { resources.getString(itemTypeLabelRes(it.type)) },
            unnamedLabel = resources.getString(R.string.items_item_unnamed),
            noFolderLabel = resources.getString(R.string.items_group_no_folder),
            ungroupedLabel = resources.getString(R.string.items_group_ungrouped),
            // 应用键翻中文走 AppLabel（customFields 别名优先，装了再 PackageManager），
            // 翻不出来兜底显示包名本身 —— 与详情页「关联应用」的显示口径一致。
            siteLabel = { key, isApp ->
                if (isApp) {
                    AppLabel.installedLabel(context, key) ?: key
                } else {
                    key
                }
            },
        )
    }
}

/** 保存 / 删除事件的 Snackbar 提示（抽出来压主函数的行数）。 */
@Composable
private fun SaveEventSnackbar(
    viewModel: ItemsViewModel,
    hostState: SnackbarHostState,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    LaunchedEffect(Unit) {
        viewModel.saveEvents.collect { event ->
            val message = when (event) {
                ItemsViewModel.SaveEvent.SavedSynced ->
                    resources.getString(R.string.item_saved_synced)
                ItemsViewModel.SaveEvent.SavedQueued ->
                    resources.getString(R.string.item_saved_queued)
                is ItemsViewModel.SaveEvent.Failed ->
                    // ⚠️ 异常没带 message 时在这里兜一句话，**不在 ViewModel 里**：
                    //   "没细节时说什么"是呈现决定。见 SaveEvent.Failed 的 KDoc。
                    resources.getString(
                        R.string.item_save_failed,
                        event.message ?: resources.getString(R.string.error_unknown_no_detail),
                    )
                is ItemsViewModel.SaveEvent.Deleted ->
                    resources.getString(R.string.items_deleted_to_trash, event.title)
                is ItemsViewModel.SaveEvent.SavedToVaults ->
                    multiVaultSavedMessage(context, event.vaultNames)
                is ItemsViewModel.SaveEvent.PartiallySaved ->
                    multiVaultPartialMessage(context, event.savedVaultNames, event.failed)
                is ItemsViewModel.SaveEvent.AllFailed ->
                    resources.getString(
                        R.string.item_save_failed,
                        multiVaultFailureMessage(context, event.failed),
                    )
            }
            hostState.showSnackbar(message)
        }
    }
}

/** 显示选项弹层的宿主（`visible=false` 时什么都不渲染）。 */
@Composable
private fun DisplayOptionsHost(
    visible: Boolean,
    groupMode: ItemsGroupMode,
    siteMatchMode: ItemsSiteMatchMode,
    cardDisplayMode: ItemsCardDisplayMode,
    showIcon: Boolean,
    /** 展开筛选时是否把列表拉回顶端（默认关；见 [rememberFilterBarCollapse] 的门控）。 */
    filterJumpToTop: Boolean = false,
    onDismiss: () -> Unit,
    onGroupMode: (ItemsGroupMode) -> Unit,
    onCardDisplayMode: (ItemsCardDisplayMode) -> Unit,
    onShowIcon: (Boolean) -> Unit,
    onFilterJumpToTop: (Boolean) -> Unit = {},
    onSiteMatchMode: (ItemsSiteMatchMode) -> Unit = {},
) {
    if (!visible) return
    DisplayOptionsSheet(
        groupMode = groupMode,
        cardDisplayMode = cardDisplayMode,
        showIcon = showIcon,
        filterJumpToTop = filterJumpToTop,
        siteMatchMode = siteMatchMode,
        onDismiss = onDismiss,
        onGroupMode = onGroupMode,
        onCardDisplayMode = onCardDisplayMode,
        onShowIcon = onShowIcon,
        onFilterJumpToTop = onFilterJumpToTop,
        onSiteMatchMode = onSiteMatchMode,
    )
}

/**
 * 搜索态顶栏（固定高度，见 [VaultixSearchTopAppBar]）。
 *
 * 2026-12-23（方案 A）：
 * - 已生效的快捷筛选 / 组织以可点 chip 常显在搜索框下（此前搜索态会替换整层顶栏，
 *   筛选仍在 `visibleItems` 里生效却完全看不见，用户只觉得「搜不全」）；
 * - 固定 5 枚结构化建议（收藏 / 验证码 / 通行密钥 / SSH / 笔记），点按把 `is:favorite`
 *   之类 token 写进搜索框（封闭小集合，`FlowRow` 自动换行，不横向拉长）。
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ItemsSearchBar(
    viewModel: ItemsViewModel,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val organizations by viewModel.organizations.collectAsStateWithLifecycle()
    val quickActive = state.quickFilter.takeIf { it != ItemsQuickFilter.All }
        ?.let { stringResource(quickFilterLabelRes(it)) }
    val orgActive = state.organizationFilter?.let { id ->
        organizations.firstOrNull { it.id == id }?.name
    }
    val tagActive = state.tagFilter?.let { "#$it" }
    val activeFilters: List<Pair<String, () -> Unit>> = listOfNotNull(
        quickActive?.let { label -> label to { viewModel.setQuickFilter(ItemsQuickFilter.All) } },
        orgActive?.let { name -> name to { viewModel.setOrganizationFilter(null) } },
        tagActive?.let { label -> label to { viewModel.setTagFilter(null) } },
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        VaultixSearchTopAppBar(
            searchTerm = state.query,
            placeholder = stringResource(R.string.items_search_hint),
            onSearchTermChange = viewModel::setQuery,
            onClose = onClose,
            clearIconContentDescription = stringResource(R.string.items_search_clear),
            scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(),
        )
        if (activeFilters.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                activeFilters.forEach { (label, clear) ->
                    FilterChip(
                        selected = true,
                        onClick = clear,
                        label = { Text(label) },
                        leadingIcon = { Icon(Icons.Filled.Check, contentDescription = null) },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.items_search_filter_remove, label),
                                modifier = Modifier.size(UiSize.InlineIcon),
                            )
                        },
                    )
                }
            }
        }
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            ItemFilter.SUGGESTION_TOKENS.forEach { token ->
                val active = ItemFilter.hasToken(state.query, token)
                FilterChip(
                    selected = active,
                    onClick = { viewModel.setQuery(ItemFilter.toggleToken(state.query, token)) },
                    label = { Text(stringResource(searchTokenLabelRes(token))) },
                    leadingIcon = if (active) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/** 搜索建议 token → 文案（复用快捷筛选既有文案，避免两套词）。 */
@StringRes
private fun searchTokenLabelRes(token: String): Int = when (token) {
    "is:favorite" -> R.string.items_filter_favorite
    "has:totp" -> R.string.items_filter_totp
    "has:passkey" -> R.string.items_filter_passkey
    "type:ssh" -> R.string.items_filter_ssh
    "type:note" -> R.string.items_filter_note
    else -> R.string.items_search
}
/**
 * 顶栏层：筛选面板 + 沉浸式顶栏，以及它们需要的那一整套回调接线（2026-11-09，#256）。
 *
 * ## 为什么要单独一层
 *
 * 这 30 行本身不含任何逻辑 —— 全是「从 `state` 取几个值、把几个回调往下传」。
 * 但它把 `ItemsScreen` 顶到了 detekt `LongMethod` 的 151 行。
 * **这是同一道线的第三次**（前两次见 `ItemDisplayOptionsHost` / `NewItemDialogHost`），
 * 说明该拆的从来不是"随便一段"，而是这块**纯接线区**。
 *
 * 传 `viewModel` 而不是把 5 个回调逐个拆开：这一层的职责就是"把 ViewModel 接到顶栏上"，
 * 拆成 5 个 lambda 只是把 30 行变成 40 行，没有换来任何解耦。
 * 需要替换数据源时，替换的是这一层，不是这里。
 */
@Composable
private fun BoxScope.ItemsTopLayer(
    state: ItemsViewModel.UiState,
    organizations: List<VaultOrganization>,
    embedded: Boolean,
    collapse: Float,
    barPadding: Dp,
    vaultCard: VaultCardInfo?,
    quickFiltersExpanded: Boolean,
    onToggleFilters: () -> Unit,
    onDismissFilters: () -> Unit,
    onDisplayOptions: () -> Unit,
    onToggleSearch: () -> Unit,
    onBack: () -> Unit,
    onOpenTotp: (() -> Unit)?,
    onOpenTrash: () -> Unit,
    onOpenFolders: () -> Unit,
    onLocked: () -> Unit,
    onSwitchVault: (() -> Unit)?,
    viewModel: ItemsViewModel,
) {
    val quickFilterCounts = remember(state.items) { state.items.countsByQuickFilter() }
    val organizationCounts = remember(state.items, organizations) {
        state.items.countsByOrganization(organizations.map { it.id })
    }
    val tagOptions = remember(state.items) { state.items.tagFilterOptions() }
    var tagSheetOpen by rememberSaveable { mutableStateOf(false) }
    QuickFilterPanel(
        visible = quickFiltersExpanded,
        selected = state.quickFilter,
        topPadding = barPadding,
        onSelect = viewModel::setQuickFilter,
        onDismiss = onDismissFilters,
        organizations = organizations,
        selectedOrganizationId = state.organizationFilter,
        onSelectOrganization = viewModel::setOrganizationFilter,
        quickFilterCounts = quickFilterCounts,
        organizationCounts = organizationCounts,
        hasTags = tagOptions.isNotEmpty(),
        selectedTag = state.tagFilter,
        onPickTag = { tagSheetOpen = true },
    )
    ItemsTopBar(
        title = itemsTitle(
            // ⚠️ #285 第 6 项：KDBX 库统一显示「KDBX」而不是 valk.kdbx。
            //    判据在 VaultOriginLabel.vaultTopBarTitle（单一真源），别在这里再判一次 kind。
            vaultName = vaultTopBarTitle(state.vault),
            // 2026-12-23：快捷筛选 + 组织名一起回显（组织筛选此前无任何回显）。
            filterLabel = filterSummaryOf(state, organizations),
        ),
        collapseFraction = collapse,
        embedded = embedded,
        titleExpanded = quickFiltersExpanded,
        onTitleClick = onToggleFilters,
        onBack = onBack,
        onDisplayOptions = onDisplayOptions,
        onToggleSearch = onToggleSearch,
        onOpenTotp = onOpenTotp,
        onOpenTrash = onOpenTrash,
        onOpenFolders = onOpenFolders,
        onRetrySync = viewModel::retrySync,
        onResolveConflict = viewModel::resolveKdbxConflict,
        onLock = { viewModel.lockNow(onLocked) },
        onSwitchVault = onSwitchVault,
        vaultCard = vaultCard,
    )
    if (tagSheetOpen) {
        TagFilterSheet(
            tags = tagOptions,
            selected = state.tagFilter,
            onSelect = viewModel::setTagFilter,
            onDismiss = { tagSheetOpen = false },
        )
    }
}

/**
 * 沉浸式顶栏 + **胶囊动作组**（🔍 搜索 + ⋮ 更多）。
 *
 * 用户要求（`.ai/ISSUES.md` #60 后续批次第 2 批）：「顶栏胶囊化（🔍 搜索 + ⋮ 更多＝
 * 同步 / 锁定 / 回收站）+ 点左上角库名展开/收起分类筛选」。
 *
 * 为什么把 6 个图标收成 2 个：一排 6 个 IconButton 在小屏上把标题挤成省略号，
 * 且「验证码 / 回收站 / 同步 / 锁定」都不是高频动作（低频动作进 overflow 是 M3 的
 * 既定做法，Bastion 的 `PasswordListTopSection` 同样只留搜索 + ⋮）。
 *
 * 抽成独立 composable 是为了把主函数的行数与圈复杂度压回门禁线内
 * （detekt `LongMethod` ≤150 / `CyclomaticComplexMethod` ≤14）。
 */
@Composable
private fun BoxScope.ItemsTopBar(
    title: TopBarTitle,
    collapseFraction: Float,
    embedded: Boolean,
    titleExpanded: Boolean,
    onTitleClick: () -> Unit,
    onBack: () -> Unit,
    onDisplayOptions: () -> Unit,
    onToggleSearch: () -> Unit,
    /** null = 宿主没有验证码页可去（主界面底部已有该页签）⇒ 菜单里不出现这一项。 */
    onOpenTotp: (() -> Unit)?,
    onOpenTrash: () -> Unit,
    onOpenFolders: () -> Unit,
    onRetrySync: () -> Unit,
    /** 2026-12-20：冲突时在条目页直接弹三选项对话框并执行选择（不再赶去「密码库」页）。 */
    onResolveConflict: (KdbxConflictChoice) -> Unit,
    onLock: () -> Unit,
    onSwitchVault: (() -> Unit)?,
    /** 当前库（给 ⋮ 菜单顶部的卡片用）；null = 库未知，卡片不画。 */
    vaultCard: VaultCardInfo?,
) {
    VaultixExpressiveTopBar(
        title = title,
        collapseFraction = collapseFraction,
        modifier = Modifier.align(Alignment.TopCenter),
        navigationIcon = if (embedded) {
            null
        } else {
            {
                // 2026-12-22：返回按钮与验证码 / 通行密钥页保持一致，走玻璃珠。
                GlassIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                )
            }
        },
        onTitleClick = onTitleClick,
        titleExpanded = titleExpanded,
        titleClickHint = stringResource(R.string.items_quick_filter_hint),
        actions = {
            // 搜索按钮（2026-12-22 方案：液态玻璃开启时走玻璃珠，关闭时回退裸图标）。
            GlassIconButton(
                icon = Icons.Filled.Search,
                contentDescription = stringResource(R.string.items_search),
                onClick = onToggleSearch,
            )
            // 「显示选项」= **看的方式**（分组 / 密度 / 图标），不是对数据的动作。
            // 2026-09-14 用户要求把它从 ⋮ 里挪到胶囊上：⋮ 菜单留给「对库做的动作」。
            GlassIconButton(
                icon = Icons.Filled.ViewAgenda,
                contentDescription = stringResource(R.string.items_display_options),
                onClick = onDisplayOptions,
            )
            ItemsMoreMenu(
                vaultCard = vaultCard,
                onSwitchVault = onSwitchVault,
                onOpenTotp = onOpenTotp,
                onOpenTrash = onOpenTrash,
                onOpenFolders = onOpenFolders,
                onRetrySync = onRetrySync,
                onResolveConflict = onResolveConflict,
                onLock = onLock,
            )
        },
    )
}

/**
 * 顶栏「更多」菜单（⋮）：**身份带 + 动作区**两段式浮层（2026-11-17 #302 第 6 轮重构）。
 *
 * ## 从"三张等权白卡"到"两段主次"（#302）
 *
 * 第 5 轮把老菜单换成三块独立白卡后，用户仍觉得"堆、碎、没主次"。根因不是风格，是
 * **视觉权重**：库身份（背景信息）、导航（主操作）、状态（次操作）被画成三张一模一样的
 * 白卡，谁都不突出。第 6 轮按主次重排为两段：
 *
 * | 段 | 内容 | 回答的问题 | 视觉 |
 * |---|---|---|---|
 * | 1 身份带 | 类型徽标 / 库名 / 条目数 / 来源 / 状态灯+文案 / 待办提示 | **我在哪**（背景） | `surfaceContainerHigh` 淡底 |
 * | 2 动作区 | 验证码 · 回收站 · 文件夹管理 ── 同步 / 切换库 / 锁定 | **做什么** | `surfaceContainer` 白卡 |
 *
 * - 主次靠**底色**区分（淡底信息 vs 白卡动作），不靠卡的数量；
 * - 动作区内两个子分区用 1dp `HorizontalDivider` 分开，而不是再拆成第二张卡 ——
 *   它们都是"动作"，只是去别处 vs 对本库操作，没有主次关系；
 * - 状态灯**只画一次**（在身份带）。2026-12-15：底部两图标升级为三连一体操作条
 *   [MenuActionBar]（同步 / 切换库 / 锁定），切换库从导航组挪来居中做焦点；
 *   身份带状态行下补一条 [MenuSyncAction]（仅远端有更新 / 失败 / 冲突时出现，带动作按钮）。
 *
 * ## 不变的硬约束
 *
 * ⚠️ 宽度仍**恒定**（2026-10-04 真机对照过）：两段共用 `MENU_PANEL_WIDTH`，
 *    否则切库时浮层会随内容宽度跳变。见 [MENU_PANEL_WIDTH]。
 * ⚠️ 「切换密码库」2026-12-15 从导航组挪到 [MenuActionBar] 居中做焦点：多库并存时
 *    这是"换个库看"的唯一正确语义入口 —— 此前用户能碰到的只有「锁定」（语义恰好
 *    相反），导致 KDBX 库「添加了却找不到」。单库时该格消失（无对象可切）。
 * ⚠️ 「验证码」只在**调用方给了入口且底部导航没有该页签**时出现；
 *    autofill 的条目路由（`ItemsRoute`）没有底部导航，那里必须留着它。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ItemsMoreMenu(
    /** 当前库（null = 库未知，此时不画身份卡，菜单退化为两组）。 */
    vaultCard: VaultCardInfo?,
    onSwitchVault: (() -> Unit)?,
    onOpenTotp: (() -> Unit)?,
    onOpenTrash: () -> Unit,
    onOpenFolders: () -> Unit,
    onRetrySync: () -> Unit,
    /** 2026-12-20：冲突三选项对话框的选择结果。 */
    onResolveConflict: (KdbxConflictChoice) -> Unit,
    onLock: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var honorMenuExpanded by remember { mutableStateOf(false) }
    // 冲突三选项对话框（2026-12-20）：在条目页就地拍板，不再只能去「密码库」页。
    var conflictDialogOpen by remember { mutableStateOf(false) }
    // 三组共享一个 interactionSource：M3 分组菜单的"悬停变圆角"是按组算的，
    // 各自 remember 会让鼠标从一组划到另一组时圆角闪一下。触屏无关，平板 / DeX 有关。
    val groupInteraction = remember { MutableInteractionSource() }
    val honorMenuEnabled = LocalHonorGlassEnabled.current && isHonorGlassRuntimeSupported(LocalContext.current)
    // 荣耀档走独立 Popup 窗口（不投递 GlassOverlayHost，不留隐形副本）；App 液态档投递壳层玻璃浮层；其余原 M3。
    val glassHost = LocalGlassOverlayHost.current
    val glassMenu = !honorMenuEnabled && LocalLiquidGlassEnabled.current && glassHost != null
    var anchorBounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        modifier = Modifier.onGloballyPositioned { anchorBounds = it.boundsInRoot() },
    ) {
        MenuVaultAnchor(vaultCard = vaultCard, onClick = {
            if (honorMenuEnabled) {
                honorMenuExpanded = true
            } else if (glassMenu) {
                glassHost.let { host ->
                    host.show {
                        GlassMoreMenuOverlay(
                            anchor = anchorBounds,
                            host = host,
                            vaultCard = vaultCard,
                            onSwitchVault = onSwitchVault,
                            onOpenTotp = onOpenTotp,
                            onOpenTrash = onOpenTrash,
                            onOpenFolders = onOpenFolders,
                            onRetrySync = onRetrySync,
                            onOpenConflict = {
                                host.clear()
                                conflictDialogOpen = true
                            },
                            onLock = onLock,
                        )
                    }
                }
            } else {
                expanded = true
            }
        })
        if (honorMenuExpanded && honorMenuEnabled) {
            HonorMoreMenuPopup(
                onDismiss = { honorMenuExpanded = false },
                vaultCard = vaultCard,
                onSwitchVault = onSwitchVault,
                onOpenTotp = onOpenTotp,
                onOpenTrash = onOpenTrash,
                onOpenFolders = onOpenFolders,
                onRetrySync = onRetrySync,
                onLock = onLock,
                onOpenConflict = {
                    honorMenuExpanded = false
                    conflictDialogOpen = true
                },
            )
        }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (vaultCard != null) {
                MenuGroup(interaction = groupInteraction, tinted = true) {
                    MenuVaultHeader(
                        card = vaultCard,
                        onSyncAction = onRetrySync,
                        onConflictAction = {
                            expanded = false
                            conflictDialogOpen = true
                        },
                    )
                }
                MenuGroupGap()
            }
            MenuGroup(interaction = groupInteraction) {
                MenuNavItems(
                    onOpenTotp = onOpenTotp,
                    onOpenTrash = onOpenTrash,
                    onOpenFolders = onOpenFolders,
                    close = { expanded = false },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = Spacing.md),
                    thickness = GROUP_BORDER_WIDTH,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                MenuActionBar(
                    onSync = {
                        expanded = false
                        onRetrySync()
                    },
                    onSwitchVault = onSwitchVault?.let { switch ->
                        { expanded = false; switch() }
                    },
                    onLock = {
                        expanded = false
                        onLock()
                    },
                )
            }
        }
    }
    // 冲突对话框放在 DropdownMenuPopup 之外：先收起菜单再弹三选项，避免两层窗口叠着。
    if (conflictDialogOpen) {
        KdbxConflictDialog(
            vaultName = vaultCard?.name.orEmpty(),
            onChoose = { choice ->
                conflictDialogOpen = false
                onResolveConflict(choice)
            },
            onDismiss = {
                conflictDialogOpen = false
                onResolveConflict(KdbxConflictChoice.DecideLater)
            },
        )
    }
}

/**
 * ⋮ 更多菜单的**同窗玻璃版**（2026-12-21，液态玻璃延伸 · P0；2026-12-30 荣耀档拆到独立弹窗后恢复纯净）。
 *
 * 由 [GlassOverlayHost] 在壳层根 Box 渲染（录源子树之外）⇒ 面板表面用 [LiquidGlassSheet]
 * 做真模糊（24dp 模糊 + 玻璃装饰）。内容与 M3 菜单版同源：复用 [MenuVaultHeader] /
 * [MenuNavItems] / [MenuActionBar]，只把 [MenuGroup] 的实色分组换成玻璃分组 [GlassMenuGroup]。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GlassMoreMenuOverlay(
    anchor: Rect,
    host: GlassOverlayHost,
    vaultCard: VaultCardInfo?,
    onSwitchVault: (() -> Unit)?,
    onOpenTotp: (() -> Unit)?,
    onOpenTrash: () -> Unit,
    onOpenFolders: () -> Unit,
    onRetrySync: () -> Unit,
    onOpenConflict: () -> Unit,
    onLock: () -> Unit,
) {
    val close: () -> Unit = { host.clear() }
    BackHandler(onBack = close)
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = MENU_GLASS_SCRIM_ALPHA))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = close,
                ),
        )
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val widthPx = with(density) { MENU_PANEL_WIDTH.roundToPx() }
            val gapPx = with(density) { MENU_GLASS_ANCHOR_GAP.roundToPx() }
            val maxShift = (constraints.maxWidth - widthPx).coerceAtLeast(0)
            val x = (anchor.right.roundToInt() - widthPx).coerceIn(0, maxShift)
            val y = anchor.bottom.roundToInt() + gapPx
            LiquidGlassSheet(
                source = host.source,
                shape = RoundedCornerShape(MENU_GLASS_CORNER),
                modifier = Modifier
                    .offset { IntOffset(x, y) }
                    .width(MENU_PANEL_WIDTH),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    if (vaultCard != null) {
                        GlassMenuGroup(tinted = true) {
                            MenuVaultHeader(
                                card = vaultCard,
                                onSyncAction = onRetrySync,
                                onConflictAction = onOpenConflict,
                            )
                        }
                    }
                    GlassMenuGroup {
                        MenuNavItems(
                            onOpenTotp = onOpenTotp,
                            onOpenTrash = onOpenTrash,
                            onOpenFolders = onOpenFolders,
                            close = close,
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = Spacing.md),
                            thickness = GROUP_BORDER_WIDTH,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        )
                        MenuActionBar(
                            onSync = {
                                close()
                                onRetrySync()
                            },
                            onSwitchVault = onSwitchVault?.let { switch ->
                                {
                                    close()
                                    switch()
                                }
                            },
                            onLock = {
                                close()
                                onLock()
                            },
                            glass = true,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 玻璃菜单里的分组浮块：半透明白 + 1dp 浅描边（在玻璃面板上再叠一层薄玻璃）。
 * [tinted] = 身份带（更亮一档），沿用原 [MenuGroup] 的主次口径。
 */
@Composable
private fun GlassMenuGroup(
    tinted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 2026-12-25：跟顶栏圆钮共用同一套装饰玻璃（glassDecoPill，参数与底栏 Haze 同源口径）——
    // 不再自己写一套半透明白 + 1dp border（两套配方并排看着突兀；且 layered border 会露硬边）。
    // 分组玻璃比按钮更淡（alphaScale 0.55），保持「身份带 > 动作区」的层次。
    val alpha = if (tinted) MENU_GLASS_GROUP_TINTED else MENU_GLASS_GROUP_PLAIN
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassDecoPill(shape = VaultixCorner.Panel, alphaScale = alpha),
        content = content,
    )
}

/** 玻璃菜单面板的圆角 / 定位间隙 / 遮罩。 */
private val MENU_GLASS_CORNER = 24.dp
private val MENU_GLASS_ANCHOR_GAP = UiSize.TightGap
private const val MENU_GLASS_SCRIM_ALPHA = 0.32f

/** 玻璃菜单分组的透明度缩放（2026-12-25：底色/柔光/描边改由公共装饰玻璃 glassDecoPill 画）。 */
private const val MENU_GLASS_GROUP_TINTED = 0.14f
private const val MENU_GLASS_GROUP_PLAIN = 0.07f

/**
 * 菜单锚点：⋮ 按钮 + 状态角标。
 *
 * 角标（2026-11-08）的起因是「上传和失败总也要一点提示才对」：后台上传与失败原先
 * 只由**菜单里**的状态点表达，菜单不展开就等于没有。⇒ 用 badge 而不是横幅：
 * 不占布局、不需要用户确认，收起菜单时也看得到。
 * 颜色沿用 [syncStatusDotColor]（#302 五态五色）：琥珀=同步中、蓝=上传中、
 * 红=失败、橙=冲突；`SUCCESS` 不挂（常态不喧哗，那是 quiet default 的一半）。
 * 角标与菜单内状态灯共用同一配色函数，天然同色、不会漂移。
 */
@Composable
private fun MenuVaultAnchor(vaultCard: VaultCardInfo?, onClick: () -> Unit) {
    // 2026-12-22：⋮ 也走液态玻璃珠；BadgedBox 同步角标保留在玻璃珠上层。
    val glass = LocalLiquidGlassEnabled.current
    GlassIconButton(
        contentDescription = stringResource(R.string.items_more_actions),
        onClick = onClick,
        content = {
            BadgedBox(
                badge = {
                    val dot = vaultCard?.syncDot
                    if (dot != null && dot != SyncStatusDot.SUCCESS) {
                        Badge(containerColor = syncStatusDotColor(dot))
                    }
                },
            ) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = null,
                    tint = if (glass) glassButtonInk() else Color.Unspecified,
                )
            }
        },
    )
}

/**
 * 一个**分组容器**：两段式浮层里的圆角浮块（身份带 1 块 + 动作区 1 块）。
 *
 * ## 为什么不用 `MenuDefaults.groupShape(index, count)`
 *
 * 框架给的是"**一整块被切开**"的语义（首组上 16 / 下 8，中组全 8，尾组上 8 / 下 16），
 * 配合它自己的 `GroupSpacing = 2.dp` —— 组的边界靠**圆角半径的变化**暗示，缝只有 2dp，
 * 在低密度屏上几乎渲染成一条亚像素线，读起来仍是"一整片"。那正是用户说的"老套"。
 *
 * ⇒ 统一 `VaultixCorner.Panel`（16dp 四角全圆）+ 8dp 真实间隙：读起来是
 * **独立的圆角浮块**，而不是"一块板被线分割"。
 *
 * ## #302：主次用底色区分
 *
 * [tinted] = true 的身份带用 `surfaceContainerHigh`（淡灰），false 的动作区用默认
 * `surfaceContainer`（白卡 —— M3 的 group 标准色）。两者差一档刚好读出"信息 vs 动作"。
 * ⚠️ 不用 `primaryContainer` 做身份带底色：徽标本身就是 primaryContainer 淡蓝，
 *    同色会把徽标吃掉。
 *
 * ⚠️ 用 `groupShapes(shape, inactiveShape)` 而不是手写 `Surface`：前者仍走
 *    `DropdownMenuGroup` 的 hover / 涟漪 / 无障碍语义，只换形状。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MenuGroup(
    interaction: MutableInteractionSource,
    /** true = 身份带：用 `surfaceContainerHigh` 淡底（信息，非动作）；false = 动作区白卡。 */
    tinted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenuGroup(
        shapes = MenuDefaults.groupShapes(
            shape = VaultixCorner.Panel,
            inactiveShape = VaultixCorner.Panel,
        ),
        interactionSource = interaction,
        // #302：身份带淡底 vs 动作区白卡 —— 主次用底色区分，不靠数量和描边。
        // surfaceContainerHigh 在浅色是 #DFDCD9 一档、深色纯黑模式 #1C1C1C，
        // 与 surface 差一档足够读出"这是信息带"，又不会像 primaryContainer 那样
        // 把淡蓝徽标吃掉（徽标用的是 primaryContainer，同色就没了）。
        containerColor = if (tinted) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MenuDefaults.groupStandardContainerColor
        },
        // ⚠️ 宽度恒定：见 MENU_PANEL_WIDTH 的说明（切库不能变形）。
        modifier = Modifier.width(MENU_PANEL_WIDTH),
        // ⚠️ **1dp 描边是"能不能分出两块"的关键**（浅色模式尤其）：组色是
        //   `surfaceContainer`（#F1F0EF），屏幕底是 `surface`（#FDFCFB），
        //   两者亮度只差约 4% —— 只靠 8dp 间隙的话，浅色下信息带会重新糊进背景，
        //   等于白改。描边用的是条目卡 / 设置卡同一支 `outlineVariant`，
        //   形状语言与列表里的卡片保持一致（`EntryCard` 也是 1dp 同色描边）。
        border = BorderStroke(GROUP_BORDER_WIDTH, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}

/**
 * 段间间隙：**8dp，走 `Spacing` 标尺**，不用 `MenuDefaults.GroupSpacing`（那个是 2dp）。
 *
 * 2dp 是框架为"整块切开"那套视觉配的值；本实现要的是"独立浮块堆叠"，
 * 缝必须能被一眼看见。8dp 是项目标尺里"相关元素之间的标准间隙"那一档 ——
 * 既是设计选择，也不是随手数字。#302 两段结构只需 1 个 gap（身份带 ↔ 动作区）。
 */
@Composable
private fun MenuGroupGap() {
    Spacer(Modifier.height(Spacing.sm))
}

/**
 * 段 1 **身份带** —— 回答"我在哪、里面有多少条、云端怎么样"。
 *
 * 相比改版前多了一枚**库类型徽标**（Bitwarden / KDBX 各一张图标）：改前只有两行文本，
 * 用户得靠库名和 host 猜这是哪种库。徽标是这一段里唯一用 `primaryContainer` 的元素 ——
 * 它是**身份**，不是动作，染整个容器会把"重要"和"可以点"混为一谈。
 *
 * 三行信息的优先级（自上而下）：
 * 1. 库名 + 条目数（`titleMedium` + `labelMedium`）：最常被确认的东西；
 * 2. 来源（`bodySmall`，**中间省略**）：长路径保头保尾，见 [MiddleEllipsizedText]；
 * 3. 状态行（`labelSmall` + 色点）：**菜单里唯一的状态灯**（#302 去重）。色点看
 *    `syncDot`、文字看 `syncLine`，各自独立判断 —— 本地 KDBX 两者皆 null 时不画
 *    （没有"另一端"，写「已同步」是编造远端）；Bitwarden 只有 `syncDot`（灯在、无文案）。
 */
@Composable
internal fun MenuVaultHeader(
    card: VaultCardInfo,
    onSyncAction: (() -> Unit)?,
    onConflictAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.Top,
    ) {
        MenuVaultBadge(kind = card.kind)
        Spacer(Modifier.width(Spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = card.name,
                    style = MaterialTheme.typography.titleMedium,
                    // 显式 onSurface：脱离主窗口 Surface 渲染（如独立琉璃弹窗）时也绝不落回 LocalContentColor 默认黑。
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                card.countText?.let { count ->
                    Spacer(Modifier.width(Spacing.sm))
                    Text(
                        text = count,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            // 固定宽度后**必须中间省略**：尾部是整个路径里最需要被确认的一段（文件名），
            // 尾部省略会先把它吃掉。
            //
            // ⚠️ **必须用 InIntrinsicScope 变体**（2026-11-17 真机闪退，见 #301）：
            //    `DropdownMenuPopup` 内部是 `Column(width(IntrinsicSize.Max))`，开菜单时会向
            //    子树索取 intrinsic 宽度；`MiddleEllipsizedText` 的 `BoxWithConstraints` 是
            //    `SubcomposeLayout`，**不支持 intrinsic** ⇒ 直接抛 `IllegalStateException`。
            //    崩在首次组合 + 测量阶段 ⇒ 用户看到的是"点一下 App 就没了，菜单根本没出现"。
            //    改回朴素 `Text` 也能不崩，但那会失去中间省略（长路径尾部文件名被吃掉）。
            MiddleEllipsizedTextInIntrinsicScope(
                text = card.origin,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
            // 状态行（#302 状态去重后，菜单里**唯一**的状态灯在这里）：
            // 色点看 `syncDot`、文字看 `syncLine`，两者独立判断 —— 因为 Bitwarden 库的
            // `syncLine` 恒为 null（vaultSyncLineResOf 只给 KDBX 网盘出文案），但它的
            // `syncDot` 有值（resolveSyncDot 给 Bitwarden 出 SUCCESS/SYNCING/FAILED）。
            // 若把色点嵌在 syncLine 分支里，Bitwarden 就彻底没灯 —— 那是功能回退。
            val dot = card.syncDot
            val lineRes = card.syncLine
            if (dot != null || lineRes != null) {
                Spacer(Modifier.height(Spacing.xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (dot != null) {
                        Icon(
                            imageVector = Icons.Filled.Circle,
                            // 色点无文字时读屏仍要拿到状态 —— 用完整一句，不是状态词复述。
                            contentDescription = syncStatusDotDescription(dot),
                            tint = syncStatusDotColor(dot),
                            modifier = Modifier.size(SYNC_LINE_DOT_SIZE),
                        )
                        if (lineRes != null) Spacer(Modifier.width(Spacing.xs))
                    }
                    if (lineRes != null) {
                        Text(
                            text = stringResource(lineRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = syncLineToneOf(lineRes),
                            maxLines = 1,
                        )
                    }
                }
            }
            // 2026-12-20：最近一次与云端对齐的时间（`vaults.lastSyncedAt` 透传）。
            // 只在有远端（`syncLine != null`）且有时间戳时显示；本地库 / Bitwarden /
            // 从未同步不显示 —— 本地文件没有"另一端"，不给它编一个同步时间。
            if (lineRes != null && card.lastSyncedAt != null) {
                syncAgoOf(System.currentTimeMillis(), card.lastSyncedAt)?.let { ago ->
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        text = stringResource(
                            R.string.kdbx_sync_last_synced,
                            syncAgoLabel(ago),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            // 2026-12-15：需要用户动手的同步状态（远端有更新 / 失败 / 冲突）在这里
            // 升级成一条带动作按钮的提示。底下一行文字已说"什么状态"，这里回答"怎么办"。
            if (onSyncAction != null) {
                MenuSyncAction(
                    card = card,
                    onAction = onSyncAction,
                    onConflictAction = onConflictAction,
                )
            }
        }
    }
}

/**
 * 身份带里"需要用户动手"的同步提示（2026-12-15，2026-12-20 升级冲突动作）——
 * 回答"我该做什么"。
 *
 * 只认 [SyncBadge] 里三种要动手的状态：远端有更新（拉取）/ 上传失败（重试）/
 * 冲突（**就地打开三选项对话框拍板**）。其余（含 `PENDING` 等一会儿就好、Bitwarden 库）
 * 不画，避免菜单里出现一排永远在闪的提示。
 *
 * ⚠️ 动作分流（2026-12-20）：冲突**不走** `onAction`（= `retrySync`）——
 *    重试解不了冲突（编排器会再次拒写，只剩一句"去密码库页"）；改为
 *    `onConflictAction` 打开 [KdbxConflictDialog]，用户在本地/云端两个覆盖方向与
 *    「稍后」之间选择，由 `ItemsViewModel.resolveKdbxConflict` 执行。
 *    ⚠️ 不做成"一键覆盖"按钮：两个覆盖方向都会**永久丢弃**一边的改动，必须让用户
 *    在对话框里看清后果后选（见 `KdbxConflictDialog` 的 KDoc）。
 *    其余状态仍走 onAction：REMOTE_CHANGED 真 `pull()`、FAILED 重试。
 */
@Composable
private fun MenuSyncAction(
    card: VaultCardInfo,
    onAction: () -> Unit,
    onConflictAction: () -> Unit,
) {
    val badge = card.syncBadge
    val textRes = when (badge) {
        SyncBadge.REMOTE_CHANGED -> R.string.kdbx_remote_changed_banner
        SyncBadge.FAILED -> R.string.kdbx_upload_failed_banner
        SyncBadge.CONFLICT -> R.string.items_sync_conflict_resolve
        SyncBadge.PENDING, null -> return
    }
    val isConflict = badge == SyncBadge.CONFLICT
    val color = syncBadgeColor(badge)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.sm)
            .clip(VaultixCorner.Panel)
            .background(color.copy(alpha = MENU_SYNC_ACTION_BG_ALPHA))
            .clickable(
                role = Role.Button,
                onClick = if (isConflict) onConflictAction else onAction,
            )
            .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(textRes),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            text = stringResource(
                when {
                    isConflict -> R.string.action_resolve
                    badge == SyncBadge.REMOTE_CHANGED -> R.string.items_sync
                    else -> R.string.action_retry
                },
            ),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = color,
        )
    }
}

/**
 * 库类型徽标：40dp 圆牌 + 品牌图标。
 *
 * 与解锁页的 `VaultKindBadge` 同款视觉（`primaryContainer` 底 + `onPrimaryContainer` 图标），
 * 但**不复用**那个 composable —— 它是 `UnlockScreen` 的 private 实现，尺寸与用途都不同
 * （那一处要撑起整屏主角）。抽公共组件需要同时改两处的尺寸参数，收益不抵风险。
 */
@Composable
private fun MenuVaultBadge(kind: VaultKind) {
    val iconRes = when (kind) {
        VaultKind.BITWARDEN -> R.drawable.ic_vault_bitwarden
        VaultKind.KDBX -> R.drawable.ic_vault_kdbx
    }
    val labelRes = when (kind) {
        VaultKind.BITWARDEN -> R.string.vault_kind_bitwarden
        VaultKind.KDBX -> R.string.vault_kind_kdbx
    }
    Box(
        modifier = Modifier
            .size(MENU_VAULT_BADGE_SIZE)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            // 徽标是纯图形，读屏必须显式给出库类型名，否则这一屏对读屏用户丢失"哪种库"。
            contentDescription = stringResource(labelRes),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(MENU_VAULT_BADGE_ICON_SIZE),
        )
    }
}

/**
 * 第 2 组：**去别处**（导航）。四个动作都不改数据，只是换一个页面 / 换一个库。
 *
 * ## 为什么不再有「前往」这个小标题
 *
 * 分组之前用 `MenuGroupTitle("前往")` 补一句"下面这几项是同一类事"。改成独立圆块后
 * **这个信息已经由形态本身给出** —— 再写一遍等于用文字解释一个一眼可见的结构，
 * 而那行 11sp 灰字正是"老套"的来源之一（它占一整行却只说了"这是一组"）。
 *
 * ## 为什么用列表 + `forEachIndexed` 而不是四段 `if`
 *
 * 组内每一项的圆角由 `MenuDefaults.itemShape(index, count)` 决定（首项上圆、尾项下圆）。
 * 手写 `index++` 只要有一处 `if` 分支漏加，就会有一条边角塌成直角 —— 而这种缺陷
 * 只能靠肉眼在特定组合下（只有 2 个库 / 没有验证码入口）才看得见。用列表就没有这个自由度。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MenuNavItems(
    onOpenTotp: (() -> Unit)?,
    onOpenTrash: () -> Unit,
    onOpenFolders: () -> Unit,
    close: () -> Unit,
) {
    val items = buildList {
        // 2026-12-15：「切换密码库」已从导航组移到底部操作条（见 MenuActionBar），
        // 这里不再重复。onSwitchVault 透传给那条，单库时由它整体退化成两格。
        if (onOpenTotp != null) {
            add(MenuNavItem(Icons.Filled.QrCode2, R.string.totp_screen_title, onOpenTotp))
        }
        add(MenuNavItem(Icons.Filled.Delete, R.string.trash_title, onOpenTrash))
        // #199：文件夹是**数据**（能建/改名/删），不是"看的方式"，所以放这里
        // 而不是顶栏的"显示选项" —— 那里调的是分组/密度，都是视图状态。
        add(MenuNavItem(Icons.Filled.Folder, R.string.folders_menu_entry, onOpenFolders))
    }
    items.forEachIndexed { index, item ->
        MenuAction(
            icon = item.icon,
            labelRes = item.labelRes,
            shape = MenuDefaults.itemShape(index, items.size).shape,
            onClick = {
                close()
                item.onClick()
            },
        )
    }
}

/** [MenuNavItems] 的一项（只是一个三元组，避免在 Composable 里写四段重复的 if）。 */
private class MenuNavItem(
    val icon: ImageVector,
    @StringRes val labelRes: Int,
    val onClick: () -> Unit,
)

/**
 * 菜单底部三连动作组（2026-12-31 做法 2 · 通栏分段条）：
 * `[同步] | [切换密码库] | [锁定]` 合成一条 16dp 圆角、52dp 高的整条，1px 竖线分隔。
 *
 * ## 为什么从「三个独立胖圆饼」改成通栏分段条
 * - 旧版每格 50% 圆角 + 56dp 高，在 280dp 面板里三等宽约 82dp ⇒ 近似圆形，
 *   视觉重量压过上方身份带与导航行，且「切换密码库」五字贴边；
 * - 三个动作都是「对当前库做的操作」，合成一条即消除碎感，也更符合 M3 的动作组语义；
 * - 中间焦点改 `secondaryContainer`（错开 `MenuVaultBadge` 的 `primaryContainer`
 *   粉红），全屏只留一处粉红强调；菜单宽 280dp 与文案全部不变。
 * - 玻璃档整条复用公共材质 `glassDecoPill(shape = VaultixCorner.Panel, ...)`，
 *   与顶栏圆钮、底栏同源，不自绘灰底。
 */
@Composable
internal fun MenuActionBar(
    onSync: () -> Unit,
    onSwitchVault: (() -> Unit)?,
    onLock: () -> Unit,
    /** 玻璃菜单版：整条动作组走公共玻璃装饰材质。 */
    glass: Boolean = false,
) {
    val coat = if (glass) {
        Modifier.glassDecoPill(shape = VaultixCorner.Panel, alphaScale = MENU_ACTION_GLASS_ALPHA)
    } else {
        Modifier.background(MaterialTheme.colorScheme.surfaceContainer)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.sm, vertical = Spacing.sm)
            .height(MENU_ACTION_BAR_HEIGHT)
            .clip(VaultixCorner.Panel)
            .then(coat)
            .border(
                width = GROUP_DIVIDER_THICKNESS,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = MENU_ACTION_DIVIDER_ALPHA),
                shape = VaultixCorner.Panel,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuActionCell(
            icon = Icons.Filled.Sync,
            label = stringResource(R.string.items_sync),
            onClick = onSync,
            modifier = Modifier.weight(1f),
        )
        if (onSwitchVault != null) {
            MenuActionCell(
                icon = Icons.Filled.SwapHoriz,
                label = stringResource(R.string.items_switch_vault),
                onClick = onSwitchVault,
                highlighted = true,
                showStartDivider = true,
                modifier = Modifier.weight(1f),
            )
        }
        MenuActionCell(
            icon = Icons.Filled.Lock,
            label = stringResource(R.string.items_lock),
            onClick = onLock,
            showStartDivider = true,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 通栏分段条里的一格：无独立胶囊底，上图下文；非首格左侧画一条 1px 竖线。
 *
 * [highlighted] = true 时用 `secondaryContainer` / `onSecondaryContainer` 低饱和焦点色，
 * 把 `primaryContainer` 留给身份带徽标，避免同屏两处粉红抢焦点。
 */
@Composable
private fun MenuActionCell(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    showStartDivider: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (highlighted) scheme.onSecondaryContainer else scheme.onSurface
    val focusBackground = if (highlighted) scheme.secondaryContainer else Color.Transparent
    val dividerColor = scheme.outlineVariant.copy(alpha = MENU_ACTION_DIVIDER_ALPHA)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(focusBackground)
            .drawBehind {
                if (showStartDivider) {
                    val inset = MENU_ACTION_DIVIDER_INSET.toPx()
                    drawRect(
                        color = dividerColor,
                        topLeft = Offset(0f, inset),
                        size = Size(GROUP_DIVIDER_THICKNESS.toPx(), size.height - inset * 2f),
                    )
                }
            }
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(UiSize.SecondaryIcon),
        )
        Spacer(Modifier.height(UiSize.TightGap))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 菜单浮层的**固定**宽度 —— 两段共用，切库不变形。
 *
 * ## 为什么必须是固定值（2026-10-04 用户真机对照后发现）
 *
 * 此前只有下限（`widthIn(min = 208.dp)`），实际宽度由内容撑开。同一份代码在两种库下
 * 量出两种宽度（真机 density 3.47）：
 * - Bitwarden 库：`pwd.vv1234.cn` ⇒ 贴到下限，窄
 * - KDBX 库：`OneDrive · Keepass/valkjin.kdbx` ⇒ 被内容撑宽
 * ⇒ 同一位置的浮层在切库后**宽度会跳变**，用户视角就是"换个库界面就变形了"
 * （用户原话：「展开后与 bitwarden 那种密码库路径对比，就很不协调」）。
 *
 * 取 280.dp 的理由：能容下 KDBX 常见的 `OneDrive · Keepass/valkjin.kdbx`
 * 并给行尾状态留位；窄屏（320dp）两侧各留 20dp 边距仍然成立。
 * 长路径改由**中间省略**兜底 —— 这与本项目的取舍一致：**外框稳定 > 内容全展示**。
 */
private val MENU_PANEL_WIDTH = 280.dp

/** 分组描边宽度：与 `EntryCard` 的卡片描边同值（项目里 1dp 是"卡片边界"的统一写法）。 */
internal val GROUP_BORDER_WIDTH = 1.dp

/** 库身份徽标的直径（40dp：与正文两行字等高，不喧宾夺主）。 */
private val MENU_VAULT_BADGE_SIZE = 40.dp

/** 徽标内图标：22dp（40dp 圆牌内的常规视觉重量）。 */
private val MENU_VAULT_BADGE_ICON_SIZE = 22.dp

/** 同步状态行左侧的小圆点（比正文小一档，读起来像标点而不是图标）。 */
private val SYNC_LINE_DOT_SIZE = 8.dp

/** 通栏分段动作条总高（图标 20dp + 间隙 6dp + 文字约 16dp + 上下留白）。 */
private val MENU_ACTION_BAR_HEIGHT = 52.dp
private const val MENU_ACTION_GLASS_ALPHA = 0.55f
private const val MENU_ACTION_DIVIDER_ALPHA = 0.5f
private val MENU_ACTION_DIVIDER_INSET = 10.dp

/** 同步告警条的底色透明度（淡底承载文字，不与白卡抢视觉权重）。 */
private const val MENU_SYNC_ACTION_BG_ALPHA = 0.12f

/**
 * 菜单项（图标 + 文案），**一个 item 一个动作**。
 *
 * `shape` 由调用方按 `MenuDefaults.itemShape(index, count)` 给出：组内首项的上方圆角、
 * 尾项的下方圆角都靠它，传错就是一条直角边。
 *
 * ⚠️ 2026-11-08 清掉了 `destructive` / `trailing` 两个参数：已无调用点使用非默认值，
 *    留着只会让人以为还能标红。锁定现在是普通菜单项 —— 锁库可恢复（重新输主密码），
 *    不属破坏性动作，`error` 色留给删库/清空这类真正不可逆的入口。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MenuAction(
    icon: ImageVector,
    @StringRes labelRes: Int,
    shape: Shape,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = stringResource(labelRes),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        onClick = onClick,
        shape = shape,
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}



/**
 * 快捷筛选面板：顶栏下方的一排 chip（验证码 / 通行密钥 / SSH / 笔记 / 收藏 …）。
 *
 * **浮在内容之上**（与顶栏同层，`topPadding = rememberImmersiveBarPadding(...)`）：
 * 若把它塞进可滚动的 `Column`，列表一滚它就跟着滚走，而顶栏的箭头还指着「已展开」——
 * 用户会以为筛选条坏了（`.ai/ISSUES.md` #57 的同一类问题）。
 *
 * [visible] 为 true 时同时铺一层全屏透明遮罩：点面板以外任何地方即收起，免去找关闭按钮。
 */
@Composable
private fun BoxScope.QuickFilterPanel(
    visible: Boolean,
    selected: ItemsQuickFilter,
    topPadding: Dp,
    onSelect: (ItemsQuickFilter) -> Unit,
    onDismiss: () -> Unit,
    /**
     * 组织列表（2026-10-21）：**空则不画组织行**，面板高度与以前完全一致
     * （个人账号用户不该因为这次改动看到多出来的空白）。
     */
    organizations: List<VaultOrganization> = emptyList(),
    selectedOrganizationId: String? = null,
    onSelectOrganization: (String?) -> Unit = {},
    /** 各快捷筛选 / 组织的条目数（2026-12-23；只改 chip 文案，不改面板高度）。 */
    quickFilterCounts: Map<ItemsQuickFilter, Int> = emptyMap(),
    organizationCounts: Map<String, Int> = emptyMap(),
    /** 标签入口（2026-12-23）：并入第一排 chip（不单独占行、不改面板高度）。 */
    hasTags: Boolean = false,
    selectedTag: String? = null,
    onPickTag: () -> Unit = {},
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(GROUP_ANIM_MS)) +
            expandVertically(
                expandFrom = Alignment.Top,
                // ⚠️ 2026-10-04 用户反馈「点左上角折叠筛选按钮时遮住下方的密码条目」。
                //   根因是**两个动画不同源**：
                //     · 面板高度 = `AnimatedVisibility` 的 `expandVertically`，
                //       默认用 spring 规格（时长与 200ms 无关）；
                //     · 列表让位 = `rememberQuickFilterRowInset` 的
                //       `animateDpAsState(tween(GROUP_ANIM_MS))`（200ms）。
                //   两者曲线不同时长 ⇒ **动画进行中面板比让位高**，
                //   那多出来的一截就压在第一条条目上（动画结束才落回正确位置）。
                //   ⇒ 显式给同一个 `tween(GROUP_ANIM_MS)`，面板与让位**逐帧同步**，
                //   任何一帧都不会出现"面板高于让位"。
                //   ⚠️ 改这里必须同步改 [rememberQuickFilterRowInset]，反之亦然 ——
                //   这两处是同一份契约的两端，改一头不改另一头就会重现本bug。
                animationSpec = tween(GROUP_ANIM_MS),
            ),
        exit = fadeOut(animationSpec = tween(GROUP_ANIM_MS)) +
            shrinkVertically(
                shrinkTowards = Alignment.Top,
                animationSpec = tween(GROUP_ANIM_MS),
            ),
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 透明遮罩：点面板以外任何地方即收起，免去找关闭按钮。
            // 用 `matchParentSize` 而不是 `fillMaxSize`：它不参与父 Box 的尺寸测量，
            // 因此不会把「只剩 chip 行高度」的父布局撑成满屏。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            Column {
                QuickFilterChips(
                    selected = selected,
                    topPadding = topPadding,
                    counts = quickFilterCounts,
                    onSelect = onSelect,
                    showTagPicker = hasTags,
                    selectedTag = selectedTag,
                    onPickTag = onPickTag,
                )
                if (organizations.isNotEmpty()) {
                    OrganizationFilterChips(
                        organizations = organizations,
                        selectedId = selectedOrganizationId,
                        counts = organizationCounts,
                        onSelect = onSelectOrganization,
                    )
                }
            }
        }
    }
}

/**
 * 横向可滚的 chip 行（chip 数会随维度增加，小屏必须能横滑）。
 *
 * ## 方案 B（2026-10-04 定稿）：chip 行**融进页面**，不自带浮层底色
 *
 * ⚠️ 此前这里裹了一层 `Surface(color = surface, tonalElevation = 2.dp)`，
 * 而 `colorScheme.surface` **与页面背景同值**（真机像素取证：两者都是
 * `rgb(13,14,17)`，density 3.47）。于是 chip 行那 48dp 让位区在像素层面
 * **与间隙属于同一块颜色** ⇒ 人眼读不出「chip 行底边在哪」⇒
 * 观感就是 chip 行**坐在第一张卡片上**、卡片顶部圆角被吃掉一半。
 *
 * 几何让位本身一直是**对的**（实测间隙 72.5dp 确实存在），
 * 错的是**边界不可见**。⇒ 这类问题调 `contentPadding` 数值、
 * 改 `animationSpec` 都修不好（`.ai/conventions/8.4` 判据⑨）。
 *
 * ⇒ 方案 B 的做法是**删掉那层壳**而不是给它换个颜色：
 * 融进页面后，chip 靠**自身的底色 + 边框 + 选中态图标**表达，
 * 不再依赖一块「比背景略高」的板子撑出浮层感。
 *
 * @param topPadding 状态栏 + 顶栏高（与列表 `contentPadding` 用的是同一个
 *   `rememberImmersiveBarPadding`，**必须共用** —— 否则 chip 行会与列表让位错位）。
 */
@Composable
private fun QuickFilterChips(
    selected: ItemsQuickFilter,
    topPadding: Dp,
    counts: Map<ItemsQuickFilter, Int>,
    onSelect: (ItemsQuickFilter) -> Unit,
    showTagPicker: Boolean = false,
    selectedTag: String? = null,
    onPickTag: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topPadding)
            .horizontalScroll(rememberScrollState())
            // ⚠️ 上下内边距**必须**取自 [QUICK_FILTER_ROW_PADDING_TOP] /
            //    [QUICK_FILTER_ROW_PADDING_BOTTOM]，与 [QUICK_FILTER_ROW_HEIGHT] 同源 ——
            //    写死字面量就会重现"面板变高了、让位没变"的半截修复（2026-10-04 第 ⑦ 条）。
            .padding(
                start = Spacing.md,
                top = QUICK_FILTER_ROW_PADDING_TOP,
                end = Spacing.md,
                bottom = QUICK_FILTER_ROW_PADDING_BOTTOM,
            ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 标签选择入口（2026-12-23 方案 1）：放在第一排最前面、同款 FilterChip，不再单独占一行。
        if (showTagPicker) {
            FilterChip(
                selected = selectedTag != null,
                onClick = onPickTag,
                label = {
                    Text(selectedTag?.let { "#$it" } ?: stringResource(R.string.items_tag_filter_pick))
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (selectedTag != null) {
                            Icons.Filled.Check
                        } else {
                            Icons.AutoMirrored.Filled.Label
                        },
                        contentDescription = null,
                    )
                },
            )
        }
        ItemsQuickFilter.entries.forEachIndexed { index, filter ->
            key(filter) {
                // 2026-11-17：错位淡入——每枚 chip 比前一枚晚 30ms 出现，像"依次铺开"。
                // 只改自己的 alpha / 位移，不改面板高度 ⇒ 与 rememberQuickFilterRowInset
                // 的逐帧同步契约（见 QuickFilterPanel KDoc）毫不相干，不会重现"压住条目"。
                // key(filter) 固定组合身份，动画状态不会在重组时串到别的 chip。
                val appear by animateFloatAsState(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = QUICK_FILTER_CHIP_APPEAR_MS,
                        delayMillis = index * QUICK_FILTER_CHIP_STAGGER_MS,
                    ),
                    label = "chip_appear_${filter.storageKey}",
                )
                FilterChip(
                    selected = filter == selected,
                    onClick = { onSelect(filter) },
                    label = {
                        val label = stringResource(quickFilterLabelRes(filter))
                        val count = counts[filter]
                        Text(if (count != null) "$label $count" else label)
                    },
                    leadingIcon = if (filter == selected) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    modifier = Modifier.graphicsLayer {
                        alpha = appear
                        translationY = (1f - appear) * QUICK_FILTER_CHIP_SLIDE_PX
                    },
                )
            }
        }
    }
}

/**
 * 组织 chip 行（2026-10-21）：第一枚是「不限组织」，其后每个组织一枚。
 *
 * 2026-12-23：**不再与快捷筛选互斥**（原注释的「两套同时生效会造出组织 A 里的验证码」被
 * 用户定为有效组合）。两套叠加为 AND，顶栏副标题按 `快捷筛选 · 组织名` 同时回显
 * （[filterSummaryOf]）；chip 计数来自未筛选全集，仅作快速预判。
 *
 * ⚠️ 高度必须与 [QUICK_FILTER_ORG_ROW_HEIGHT] 一致（列表让位按它计算）。
 * 该行**不自带上内边距**：上边距由 [QuickFilterChips] 的下内边距提供，
 * 两行之间的缝因此只有一处来源（2026-10-24 起上面那行是 12dp，组织行跟着它）。
 */
@Composable
private fun OrganizationFilterChips(
    organizations: List<VaultOrganization>,
    selectedId: String?,
    counts: Map<String, Int>,
    onSelect: (String?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = selectedId == null,
            onClick = { onSelect(null) },
            label = { Text(stringResource(R.string.items_filter_organization_clear)) },
            leadingIcon = if (selectedId == null) {
                { Icon(Icons.Filled.Check, contentDescription = null) }
            } else {
                null
            },
        )
        organizations.forEach { org ->
            val isSelected = org.id == selectedId
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(if (isSelected) null else org.id) },
                label = {
                    val count = counts[org.id]
                    Text(if (count != null) "${org.name} $count" else org.name)
                },
                leadingIcon = if (isSelected) {
                    { Icon(Icons.Filled.Check, contentDescription = null) }
                } else {
                    { Icon(Icons.Filled.Business, contentDescription = null) }
                },
            )
        }
    }
}

/** 筛选维度 → 文案（[ItemsQuickFilter.All] 为「全部」）。 */
@StringRes
private fun quickFilterLabelRes(filter: ItemsQuickFilter): Int = when (filter) {
    ItemsQuickFilter.All -> R.string.items_filter_all
    ItemsQuickFilter.Totp -> R.string.items_filter_totp
    ItemsQuickFilter.Passkey -> R.string.items_filter_passkey
    ItemsQuickFilter.Ssh -> R.string.items_filter_ssh
    ItemsQuickFilter.Note -> R.string.items_filter_note
    ItemsQuickFilter.Wifi -> R.string.items_filter_wifi
    ItemsQuickFilter.Barcode -> R.string.items_filter_barcode
    ItemsQuickFilter.Favorite -> R.string.items_filter_favorite
}

/**
 * 顶栏标题：无筛选时只有库名；有筛选时**库名 26sp + 筛选名 14sp 独立第二行**。
 *
 * ## 为什么筛选名必须出现在标题里
 *
 * 筛选生效后列表条数会明显变少，标题不写清「现在在看什么」，
 * 用户第一反应是「我的条目丢了」（`.ai/ISSUES.md` 里同类误报的常见来源）。
 *
 * ## ⚠️ 2026-10-04：为什么从「拼一个串」改成「两级标题」（方案 β）
 *
 * 此前是 `itemsTitle` 拼成 `"库名 · 筛选名"` 交给顶栏折行，真机观感很差：
 * - `Bitwarden · 验证` / `码` —— **孤字行**（第二行只剩一个字），像标题坏了；
 * - `valkjin.kdbx · 验` / `证码` —— 同样折，而且被折行逼到 **20sp**（`TITLE_TWO_LINE_SP`），
 *   库名这个最重要的信息反而被降级。
 *
 * ⇒ 改为 [TopBarTitle]：库名保持 26sp **不折行**，筛选名以 14sp 小字另起一行。
 * 主次分明，且两个字号都不用缩。
 *
 * ⚠️ 顺带修正一个此前的判断：折叠并非 KDBX 特有 —— `Bitwarden · 验证`（11 个字）
 * 在同一块 26sp 区域里同样放不下，**两个库都在折**。所以这是**顶栏通用问题**，
 * 修在共享组件里而不是 ItemsScreen 局部。
 */
private fun itemsTitle(vaultName: String, filterLabel: String?): TopBarTitle =
    TopBarTitle(
        text = vaultName,
        subtitle = filterLabel,
    )

/**
 * 条目列表（分组 + 「按住后滑动删除」）。
 *
 * 抽成独立 composable 的原因：主函数加了顶栏/分组/沉浸式留白后行数越界
 * （detekt `LongMethod` ≤150 / `CyclomaticComplexMethod` ≤14，本项目门禁在 CI 之前跑）。
 */
/**
 * Inset Grouped 底板的位置圆角（包 E2）：首行上圆角 22dp、末行下圆角 22dp、
 * 中间行直角（与相邻行无缝拼接），单条组四角全圆角。
 */
private fun groupItemShape(grouped: Boolean, isFirst: Boolean, isLast: Boolean): Shape =
    if (!grouped) {
        VaultixCorner.Panel
    } else when {
        isFirst && isLast -> RoundedCornerShape(GROUP_CARD_CORNER)
        isFirst -> RoundedCornerShape(topStart = GROUP_CARD_CORNER, topEnd = GROUP_CARD_CORNER)
        isLast -> RoundedCornerShape(bottomStart = GROUP_CARD_CORNER, bottomEnd = GROUP_CARD_CORNER)
        else -> RoundedCornerShape(0.dp)
    }

@Composable
private fun ItemsList(
    groups: List<ItemsGroup>,
    listState: LazyListState,
    grouped: Boolean,
    collapsedGroups: Set<String>,
    displayMode: ItemsCardDisplayMode,
    showIcon: Boolean,
    serverOrigin: String?,
    /** 当前库的 `origin`（**判「库在不在云上」只认它**，见 [cloudSyncBadgeOrNull]）。 */
    vaultOrigin: String?,
    topInset: Dp,
    bottomInset: Dp,
    onToggleGroup: (String) -> Unit,
    /** 多选：当前勾选的条目 id 集合（非空即处于多选态）。 */
    selectedIds: Set<String>,
    /** 多选：切换某条的勾选（长按卡片也走它，见 [PressAndSwipeToDelete]）。 */
    onToggleSelect: (VaultItem) -> Unit,
    onOpenItem: (VaultItem) -> Unit,
    onDelete: (VaultItem) -> Unit,
    /** 条目 id → 是否已同步上云（行尾云图标，缺省视为已同步）。 */
    syncStates: Map<String, Boolean> = emptyMap(),
    /**
     * 当前库类型（null = 还没加载出来）。
     *
     * ⚠️ 只为了一件事：行尾那朵云画成什么（见 [cloudSyncBadgeOrNull]）。
     * 判据在那个纯函数里，本函数只负责把它传下去；而「在不在云上」要的是
     * 下面的 [vaultOrigin]，不是本参数 —— 两轮真机反馈都把这两件事混成过一件。
     */
    vaultKind: VaultKind? = null,
    /**
     * 「这个库在哪 · 有多少条」（null = 库未知，整行不画）。
     *
     * 由 [ItemsBody] 经 `vaultCardInfoOf` 组装（那里才有 [io.vaultix.model.VaultSummary]
     * 与条目总数），本函数只负责画 —— "域名/路径怎么来"的口径集中在 `ui/common/VaultOriginLabel.kt`。
     */
    vaultCard: VaultCardInfo? = null,
) {
    // 库级云只由 vaultKind + vaultOrigin 决定，与条目级 pending_ops 无关；
    // 一屏算一次交给 VaultStatusRow，不再每行重复画同一朵云。
    val vaultCloud = cloudSyncBadgeOrNull(vaultKind = vaultKind, vaultOrigin = vaultOrigin, syncedInVault = null)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        // 顶部留白 = 状态栏 + 顶栏高 + 展开中的筛选行，全部走 contentPadding
        // （**不是**外层容器 padding）。这样收起顶栏后内容能滑到半透明顶栏之下 ——
        // 沉浸感的来源；同时筛选行展开时首条条目会自动被推下去，不再被 chip 压住。
        // 底部同理：悬浮胶囊底栏是叠层浮在内容之上的，末条要留出它的高度。
        // 水平 16dp 也由列表统一留白（卡片自身不再带外边距）——
        // 对齐 Bastion `PasswordListScrollableContent` 的 contentPadding 结构。
        contentPadding = PaddingValues(
            start = Spacing.lg,
            top = topInset,
            end = Spacing.lg,
            bottom = Spacing.sm + bottomInset,
        ),
        // ⚠️ #285：统一 spacedBy 会让「组内 / 组间 / 头与首条」三段等距，
        //    分组头因此读成一条插入的分割条。改由每个 item 自己给间距，
        //    见 GROUP_SECTION_GAP / GROUP_ITEM_GAP / GROUP_HEADER_GAP 的 KDoc。
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        // 「这个库在哪 · 有多少条」放**最上面**（2026-09-30 用户要求）：它是列表的
        // "表头"（我在哪个库、里面有多少东西），先有上下文再看内容。
        // 只读提示排在它下面 —— 那是"为什么按钮少了"的解释，属于对**内容**的补充。
        if (vaultCard != null) {
            item(key = "vault-status", contentType = ItemsContentType.HEADER) {
                Box(modifier = Modifier.padding(bottom = Spacing.sm)) {
                    VaultStatusRow(card = vaultCard, cloud = vaultCloud)
                }
            }
        }
        groups.forEachIndexed { groupIndex, group ->
            // 折叠组不再只剩一条分组头：渲染为「堆叠组卡」（展开态仍用既有
            // 无背景 GroupHeader + 条目卡，见 #285；折叠态要让整组有可点实体）。
            if (grouped && group.key in collapsedGroups) {
                item(key = "collapsed:${group.key}", contentType = ItemsContentType.ITEM) {
                    CollapsedGroupStack(
                        group = group,
                        modifier = Modifier.padding(
                            top = if (groupIndex == 0) Spacing.sm else GROUP_SECTION_GAP,
                        ),
                        onExpand = { onToggleGroup(group.key) },
                    )
                }
                return@forEachIndexed
            }
            if (grouped) {
                item(key = "header:${group.key}", contentType = ItemsContentType.HEADER) {
                    GroupHeader(
                        title = group.title,
                        count = group.items.size,
                        expanded = group.key !in collapsedGroups,
                        onToggle = { onToggleGroup(group.key) },
                        // 首组只留一档小间距，后续组用 20dp 拉开「这是另一组」。
                        modifier = Modifier.padding(
                            top = if (groupIndex == 0) Spacing.sm else GROUP_SECTION_GAP,
                        ),
                    )
                }
            }
            if (group.key !in collapsedGroups) {
                val firstItemId = group.items.firstOrNull()?.id
                val lastItemId = group.items.lastOrNull()?.id
                items(group.items, key = { it.id }, contentType = { ItemsContentType.ITEM }) { item ->
                    // 2026-12-31：分组模式保持 E2 Inset Grouped（组内 0dp 拼底板）；
                    // 不分组恢复独立散卡（8dp 呼吸缝 + 独立圆角 + 描边），避免全屏连成大色板。
                    val isFirstInGroup = item.id == firstItemId
                    val isLastInGroup = item.id == lastItemId
                    val topGap = when {
                        !grouped -> UNGROUPED_ITEM_GAP
                        !isFirstInGroup -> GROUP_ITEM_GAP
                        else -> GROUP_HEADER_GAP
                    }
                    val rowShape = groupItemShape(
                        grouped = grouped,
                        isFirst = isFirstInGroup,
                        isLast = isLastInGroup,
                    )
                    Box(modifier = Modifier.padding(top = topGap)) {
                        // 「长按选中 → 左滑 → 松手过半 → 二次确认」删除
                        // （软删除进回收站，见 ItemsViewModel.deleteItem）。
                        // 长按**选中**由内部 [ItemRow]/[EntryCard] 的 `onLongClick` 独占；本容器
                        // 只负责滑动删除信号（见 [PressAndSwipeToDelete]），不再回调选中，
                        // 避免一次长按触发两次 toggle（进不了多选）。
                        // ⚠️ 2026-09-16：**必须已选中才允许左滑**（用户反馈「直接滑动就删除」
                        // 误触太多）—— 未选中时组件完全不挂手势，横向滑动彻底不存在。
                        PressAndSwipeToDelete(
                            onDelete = { onDelete(item) },
                            selectable = item.id in selectedIds,
                            shape = rowShape,
                        ) {
                            ItemRow(
                                item = item,
                                serverOrigin = serverOrigin,
                                displayMode = displayMode,
                                showIcon = showIcon,
                                isSelectionMode = selectedIds.isNotEmpty(),
                                isSelected = item.id in selectedIds,
                                // 2026-12-31 语义归位：行尾只留条目级异常 PENDING（待推送）；
                                // 库级 CLOUD_VAULT 已归顶部 VaultStatusRow，SYNCED 静默
                                // （与验证码页 `if (!synced) CloudSyncIcon(synced = false)` 对齐）。
                                // 缺省 true：新建刚可见、还没入队的那一瞬间不该闪一下「未同步」。
                                cloud = cloudSyncBadgeOrNull(
                                    vaultKind = vaultKind,
                                    // ★ 必须用**调用方传进来的 `vaultOrigin`**，不能图省事复用
                                    //   `serverOrigin`（favicon 用的那个）。
                                    vaultOrigin = vaultOrigin,
                                    syncedInVault = syncStates[item.id],
                                ).takeIf { it == ItemCloudBadge.PENDING },
                                onToggleSelect = { onToggleSelect(item) },
                                onClick = { onOpenItem(item) },
                                rowShape = rowShape,
                                showBottomDivider = grouped && !isLastInGroup,
                                grouped = grouped,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 新建条目对话框（独立函数：把主 composable 的行数压回门禁线内）。 */
@Composable
private fun CreateItemDialog(
    folders: List<VaultFolder>,
    vaultKind: VaultKind?,
    initialType: FormTypeChoice,
    saving: Boolean,
    saveTargets: List<SaveTargetVault>,
    currentVaultId: String?,
    knownTags: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (VaultItem, Set<String>) -> Unit,
    onCreateFolder: (name: String, onCreated: (String) -> Unit) -> Unit,
) {
    // 方案 C（2026-12-22）：动作面板选中的筹码交给表单。WiFi / 条码是虚拟筹码，
    // blankItemFor 给 blankItem 预置对应 marker，ItemFormDialog 从 marker 进入对应模式；
    // fallbackFormType 仍把它兜到该库支持的类型，KDBX 不会存出「字段全空」的残骸。
    val blankItem = remember(initialType) { blankItemFor(initialType) }
    ItemFormDialog(
        title = stringResource(R.string.items_new_item),
        initial = blankItem,
        folders = folders,
        saving = saving,
        // 新建可选类型（登录 / 银行卡 / 身份 / 安全笔记 / SSH）；
        // 编辑态不开，避免改类型让原类型载荷失去意义。
        typeEditable = true,
        // A3：KDBX 库只放行登录 / 安全笔记（mapper 只产这两种，写回对其余三种
        // 静默丢字段 ⇒ 放行等于让用户存一个"字段全空"的残骸）。
        selectableTypes = selectableItemTypes(vaultKind),
        // 新建时才显示「保存到库」多选（多库且未解锁的库置灰）；编辑态各库独立不联动。
        saveTargets = saveTargets,
        currentVaultId = currentVaultId,
        knownTags = knownTags,
        onCreateFolder = onCreateFolder,
        onDismiss = onDismiss,
        onSave = onSave,
    )
}

/** 顶栏动作已收敛为「胶囊里的 🔍 + ⋮」（见 [ItemsMoreMenu]）。 */

/**
 * 结果型提示条是否**自动消失**（成功 / 跳过 / 非警告的 KDBX 结果）。
 *
 * ⚠️ 抽成扩展属性而不是写在 [SyncNoteBanner] 里：本函数的分支数已贴近 detekt
 *   `CyclomaticComplexMethod ≤14`（2026-11-08 首轮 CI 实测 15 被挡），判据外移后
 *   横幅主体只留「要不要画 / 画哪种」两件事。
 */
private val ItemsViewModel.SyncNote.isTransientResult: Boolean
    get() = when (this) {
        is ItemsViewModel.SyncNote.Success,
        is ItemsViewModel.SyncNote.Skipped -> true
        is ItemsViewModel.SyncNote.Notice -> !warning
        else -> false
    }

/**
 * 同步状态提示条（无底色轻行）：进行中 / 成功 / 跳过 / 警告全部只占一行，不铺色块；
 * 成功/跳过 = 短暂提示后自动消失；警告 = 常驻到下次同步。
 *
 * 手动同步的一次性结果走 [ItemsViewModel.SyncNote.Notice]；Bitwarden 编排器走其余态。
 *
 * ★ 2026-11-08：库级**后台上传故意不进横幅** —— 那是 30~70s 的网络请求，
 *   挂一条常驻横幅会让用户把「本地已保存」误读成「删除还在卡着」。
 *   上传状态由 ⋮ 状态点与详情页角标表达，失败时角标给重试入口。
 */
/**
 * 同步提示条 + 冲突对话框宿主（2026-12-20）。
 *
 * 条目页的冲突提示条（`Notice.conflict = true`，来自 `kdbxAttentionNoteOf` 或手动同步
 * 返回 `Conflict`）动作按钮「选择」在这里打开 [KdbxConflictDialog] 三选项，选择结果交给
 * `ItemsViewModel.resolveKdbxConflict`；其它警告仍走 `retrySync`。
 *
 * 为什么把对话框宿主放在这里而不是 `ItemsScreen` 主函数：主函数贴着 detekt
 * `LongMethod` 门禁线（同 [ItemDisplayOptionsHost] / [NewItemDialogHost] 的教训）。
 */
@Composable
private fun ItemsSyncNoteHost(
    viewModel: ItemsViewModel,
    note: ItemsViewModel.SyncNote?,
    topPadding: Dp,
    vaultName: String,
) {
    var conflictDialogOpen by remember { mutableStateOf(false) }
    val isConflict = (note as? ItemsViewModel.SyncNote.Notice)?.conflict == true
    SyncNoteBanner(
        note = note,
        topPadding = topPadding,
        onDismiss = viewModel::dismissSyncNote,
        onRetry = {
            if (isConflict) {
                conflictDialogOpen = true
            } else {
                viewModel.retrySync()
            }
        },
    )
    if (conflictDialogOpen) {
        KdbxConflictDialog(
            vaultName = vaultName,
            onChoose = { choice ->
                conflictDialogOpen = false
                viewModel.resolveKdbxConflict(choice)
            },
            onDismiss = {
                conflictDialogOpen = false
                viewModel.resolveKdbxConflict(KdbxConflictChoice.DecideLater)
            },
        )
    }
}

@Composable
private fun SyncNoteBanner(
    note: ItemsViewModel.SyncNote?,
    topPadding: Dp,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
) {
    LaunchedEffect(note) {
        if (note?.isTransientResult == true) {
            kotlinx.coroutines.delay(NOTE_DISMISS_DELAY_MS)
            onDismiss()
        }
    }
    // ⚠️ note 为空时必须**直接 return**（一个节点都不渲染）：调用方不再用 `if` 包着它，
    // 若这里返回一个只剩 padding 的空容器，就会凭空留出一条空气。
    if (note == null) return

    // 2026-12-21 晚（用户先拍板顶部「无底色轻提示」，再反馈冲突/警告的 errorContainer
    // 红底大块「很大、很冲突」）：所有同步提示统一成**无底色一行** —— 不再包 Surface，
    // 没有 surfaceContainerHigh 黑带，也没有 errorContainer 红块；警告只靠 `error` 色
    // 图标 + 动作按钮传达，正文回到 onSurface（不整行染红）。文案一字未改
    // （items_sync_in_progress / items_sync_conflict_resolve / action_resolve / action_retry …）。
    val rowModifier = Modifier.padding(top = topPadding)
    when (note) {
        ItemsViewModel.SyncNote.InProgress -> SyncNoteRow(
            modifier = rowModifier,
            text = stringResource(R.string.items_sync_in_progress),
            textColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        is ItemsViewModel.SyncNote.Notice -> SyncNoticeRow(note, onRetry, rowModifier)
        is ItemsViewModel.SyncNote.Warning -> SyncNoteRow(
            modifier = rowModifier,
            leadingIcon = Icons.Filled.Warning,
            iconTint = MaterialTheme.colorScheme.error,
            text = note.message,
            textColor = MaterialTheme.colorScheme.onSurface,
            actionLabel = stringResource(R.string.action_retry),
            onAction = onRetry,
        )
        is ItemsViewModel.SyncNote.Success -> SyncNoteRow(
            modifier = rowModifier,
            leadingIcon = Icons.Filled.Check,
            iconTint = MaterialTheme.colorScheme.primary,
            text = stringResource(R.string.items_sync_done, note.cipherCount),
            textColor = MaterialTheme.colorScheme.onSurface,
        )
        ItemsViewModel.SyncNote.Skipped -> SyncNoteRow(
            modifier = rowModifier,
            leadingIcon = Icons.Filled.Check,
            iconTint = MaterialTheme.colorScheme.primary,
            text = stringResource(R.string.items_sync_skipped),
            textColor = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 顶部同步提示的统一「轻行」（2026-12-21 晚）：可选图标 + 一行正文 + 可选动作按钮。
 *
 * 无底色、无边框、无容器 —— 直接落在页面背景上（与顶部「无底色轻提示」方案一致）。
 * 进行中（[ItemsViewModel.SyncNote.InProgress]）刻意不带图标：顶栏下沿那条 2dp 细线
 * （[PullRefreshHairline]）已经负责「在动」的反馈，这里只留一句文字。
 */
@Composable
private fun SyncNoteRow(
    text: String,
    textColor: Color,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    iconTint: Color = Color.Unspecified,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = UiSize.TightGap),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(Spacing.lg),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = textColor,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (leadingIcon != null) Spacing.sm else 0.dp),
        )
        if (actionLabel != null) {
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = Spacing.sm),
            ) {
                Text(actionLabel)
            }
        }
    }
}

/** KDBX 手动同步的一次性结果（成功自动消失 / 警告常驻并给「重试」或「选择」）。 */
@Composable
private fun SyncNoticeRow(
    note: ItemsViewModel.SyncNote.Notice,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // ⚠️ fallback 无条件取一次：Elvis 右侧调 @Composable 会让组合树分支不稳定。
    val fallback = stringResource(note.resId)
    SyncNoteRow(
        modifier = modifier,
        leadingIcon = if (note.warning) Icons.Filled.Warning else Icons.Filled.Check,
        iconTint = if (note.warning) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.primary
        },
        text = note.detail ?: fallback,
        textColor = MaterialTheme.colorScheme.onSurface,
        actionLabel = if (note.warning) {
            stringResource(if (note.conflict) R.string.action_resolve else R.string.action_retry)
        } else {
            null
        },
        onAction = onRetry,
    )
}

@Composable
private fun EmptyItemsState() {
    // ★ 2026-10-19：改用统一的 [EmptyState]（审计 §2.6）。
    //   本处原本就是"标题 + 正文"的正确形态，收进组件后只变横向边距（页面给 → 24dp）。
    EmptyState(
        title = stringResource(R.string.items_empty_title),
        body = stringResource(R.string.items_empty_body),
    )
}

/** 搜索无命中时的空态（区别于「库里还没有条目」）。 */
@Composable
private fun NoSearchResultState() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.items_search_empty),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 分组标题（可点折叠/展开）。
 *
 * 观感对齐 Bastion `PasswordMenuSection`：小标题 + 数量 + 箭头，箭头随展开态旋转 0°↔180°
 * （200ms 补间）。`stickyHeader` 不用：本列表是 Collapsible section 语义（可整个收起），
 * 粘性头会与「收起后整组消失」的预期冲突。
 *
 * ## 2026-11-12 第八轮（#282 第 5 项）：分组头「成块」
 *
 * 用户反馈「按域名分组还不错，但 UI 可以稍微做得好看一点」。此前这条头是**透明 Row**：
 * 一行 `primary` 小字加一串灰色数字飘在背景上，与下面有描边的 [EntryCard] 之间没有
 * 层次，读起来像列表里混进了一行正文。本轮三处低开销调整（全在绘制阶段，无新增状态）：
 *
 * 1. 整条铺一层 `surfaceContainerLow` 低档容器底 ⇒ 头与卡片同为「面」，但它是**分节**；
 * 2. 标题占 `weight(1f)` 把计数推到行尾 ⇒ 一眼扫得到「这组几条」；
 * 3. 标题色 `primary → onSurface`、箭头保留 `primary` ⇒ 整屏不再到处是主色，
 *    唯一的强调留给「可点」的箭头（配色语义见 `CapabilityIcon` 的结论：不是颜色不够，
 *    是颜色没有语义）。
 *
 * ## ⚠️ 2026-11-12 第九轮（#283）：第 2 条的「计数胶囊」已反转作废
 *
 * 用户反馈「站点分类后面有个数字点，比如 baidu.com 有 2 条后面就是数字 2，这个
 * 数字的 UI 很不好看，给人一种要点击的感觉，强迫症受不了，不要这么显眼」。
 * #282 把计数做成了 `tertiaryContainer` + `CircleShape` + `padding` 的高对比小圆点 ——
 * 在 M3 里这套视觉语言就是 chip / badge，天然带**可点击暗示**，而分组头唯一的点击
 * 目标是整条 Row（箭头与 `stateDescription` 已表达）。等于凭空造了第二个假目标。
 *
 * ⇒ 计数退回 `onSurfaceVariant` 的纯文字：**无容器底、无形状、无内边距**；
 *    `weight(1f)` 的右对齐保留，扫读「这组几条」的能力不变，视觉噪音归零。
 *    判据同步反转：`ItemsRowStyleTest` 规则 3 现在**禁止**计数出现 `.background(` /
 *    `CircleShape` / `tertiaryContainer`。
 *
 * ## ⚠️ 2026-11-12 第十轮（#285）：第 1 条的「成块」也被反转作废
 *
 * 用户反馈「域名每条分组与所在分组里的条目感觉不太紧密，不像一个整体」「一条一条的
 * 域名分组条，感觉让页面有一种分割的割裂感」。根因不在颜色而在**形状与间距**：
 * 分组头自己是一张 `surfaceContainerLow` 底 + 完整圆角的卡片，下面的条目也是一张
 * 同形状的卡片，两张「面」并排 ⇒ 分组头读成插进列表的**分割条**，不是这一组的标题；
 * 再加上 `LazyColumn.spacedBy(8dp)` 让「组内 / 组间 / 头与首条」三段等距，
 * 接近性（Gestalt proximity）完全失效。
 *
 * ⇒ #285 两处一起改：① 分组头**去掉独立容器底与圆角**，退回 M3 的无背景 section
 *    header；② 间距改由各 item 自己给，组内 4dp / 组间 20dp / 头与首条 2dp
 *    （见 [GROUP_SECTION_GAP]）。计数低调（#283）、箭头动画、读屏态全部保留。
 *
 * ⚠️ 箭头旋转动画是**既有**的、且分组头数量远少于条目数，不构成「每行开销」，保留；
 *    新施工点一律不引入任何动画或状态。
 */
@Composable
private fun GroupHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expandedStateText = stringResource(
        if (expanded) R.string.items_group_expanded else R.string.items_group_collapsed,
    )
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        animationSpec = tween(GROUP_ANIM_MS),
        label = "group_arrow",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            // ⚠️ #285 反转 #282 的「分组头成块」：带底 + 完整圆角的头与下面同形状的
            //    条目卡并排，正是「一条一条分割条」的割裂感来源。M3 的 section header
            //    是**无背景**的小标题；整体感交给间距（组内 4dp / 组间 20dp）。
            .clickable(onClick = onToggle)
            // ★ 2026-10-19：展开态**只有箭头方向**在表达，箭头 `contentDescription = null`
            //   且只是旋转 —— 读屏完全不知道这组现在是展开还是收起。
            //   `stateDescription` 让读屏补一句「已展开 / 已收起」（TalkBack 念作 state），
            //   比把两个词塞进 `contentDescription` 更准：它**变化时**会被主动播报。
            .semantics {
                stateDescription = expandedStateText
            }
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(UiSize.InlineIcon).graphicsLayer { rotationZ = rotation },
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = UiSize.TightGap)
                .weight(1f),
        )
        // #283：计数退回「一行低调的次要文字」，不要胶囊。
        // #282 的 tertiaryContainer + CircleShape + padding 把它做成高对比彩色圆点，
        // 用户原话「给人一种要点击的感觉」—— 它长得像 chip / badge，而这里既不可点
        // 也不需要被强调；整条 Row 才是唯一点击目标。⇒ 去掉底 / 形状 / 内边距，
        // 只留 onSurfaceVariant 小字，右对齐靠标题的 weight(1f)，扫读能力不变。
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


/**
 * 折叠分组的「堆叠组卡」（自有外观，不照搬 Monica 的阴影与共享元素转场）。
 *
 * 折叠态若只留一条无背景分组头，整组没有实体、点开前看不出是什么；这里用
 * 「两层错位卡沿 + 一张 [EntryCard] 正卡」表达同一组的多条条目，点击仍走
 * [onToggleGroup] 展开。展开态保持 #285 的无背景 section header + 平铺条目卡，
 * 两态职责互不重叠（既有 `ItemsRowStyleTest` 对 GroupHeader 的约束不变）。
 */
@Composable
private fun CollapsedGroupStack(
    group: ItemsGroup,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unnamed = stringResource(R.string.items_item_unnamed)
    val preview = group.items.take(2).joinToString(" · ") { item ->
        item.title.ifBlank { unnamed }
    }
    val summary = stringResource(
        R.string.items_group_stack_summary,
        group.items.size,
        preview,
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 2026-12-30 包 E2：去掉「两层错位卡沿 + 顶部小切口」的不对称小纸壳装饰，
    // 折叠组与展开组共用同一种 22dp 圆角无描边面板语言，按压反馈走 MotionScheme 弹簧。
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) STACK_PRESS_SCALE else 1f,
        animationSpec = motionSpatialFast(),
        label = "groupStackPress",
    )
    EntryCard(
        onClick = onExpand,
        interactionSource = interaction,
        shape = RoundedCornerShape(GROUP_CARD_CORNER),
        showBorder = false,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentPadding = PaddingValues(
            horizontal = Spacing.lg,
            vertical = GROUP_ROW_VERTICAL_PADDING,
        ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        ) {
            Box(
                modifier = Modifier
                    .size(EntryCardIconSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Layers,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(UiSize.SecondaryIcon),
                )
            }
            Spacer(Modifier.width(EntryCardIconSpacing))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(EntryCardTextSpacing),
            ) {
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = EntryCardTitleLineHeight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = stringResource(R.string.items_group_stack_expand),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(UiSize.SecondaryIcon)
                    .graphicsLayer { rotationZ = COLLAPSED_ARROW_ROTATION },
            )
        }
    }
}

private const val STACK_PRESS_SCALE = 0.985f
private const val COLLAPSED_ARROW_ROTATION = -90f


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemRow(
    item: VaultItem,
    serverOrigin: String?,
    displayMode: ItemsCardDisplayMode,
    showIcon: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    /**
     * 行尾那朵云的语义（null = 不画）。由 [cloudSyncBadgeOrNull] 判定，本函数只负责画。
     *
     * ⚠️ 不要在这里加任何"KDBX 就怎样"的分支：判据只有一处（同 `vaultOriginLabel` 的纪律），
     * 多一处就会出现"条目页画了、TOTP 页没画"这种同规格不同呈现。
     */
    cloud: ItemCloudBadge?,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    /** Inset Grouped 底板中本行的圆角角色（由 [groupItemShape] 算出）。 */
    rowShape: Shape = RoundedCornerShape(GROUP_CARD_CORNER),
    /** 是否在本行底部叠一条缩进细分割线（组内非末行 = true，末行 = false）。 */
    showBottomDivider: Boolean = false,
    /** true = E2 分段底板行；false = 不分组独立散卡（8dp 缝 + 描边 + 中性低档底）。 */
    grouped: Boolean = true,
) {
    // 卡片外框规格见 [EntryCard]（对齐 Bastion PasswordEntryCard：M3 默认 Card 底色/高度 +
    // 12dp 圆角 + 16dp 内边距 + 标题 SemiBold + 6dp 行距）。
    // 多选态：整行点击 = 勾选（上游 `cardInteractionModifier` 同款分支）。
    // ⚠️ 长按选中由本卡片自己的 `onLongClick` **独占**（见 [EntryCard] 文档）。外层
    // [PressAndSwipeToDelete] 只负责「长按成立后进入拖拽删除」的信号，不再回调选中，
    // 否则一次长按会同时触发两次 toggle（净无操作）—— 正是用户反馈「长按进不了多选」的根因。
    // 分割线的起始缩进与文字首字对齐：左内边距 16dp + 图标 40dp + 图标间距 16dp = 72dp。
    val dividerStart = if (showIcon) {
        Spacing.lg + EntryCardIconSize + EntryCardIconSpacing
    } else {
        Spacing.lg
    }
    val rootView = LocalView.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                SharedViewBridge.recordItemBounds(item.id, coords.boundsInRoot(), rootView)
            },
    ) {
        EntryCard(
            onClick = if (isSelectionMode) onToggleSelect else onClick,
            onLongClick = if (isSelectionMode) null else onToggleSelect,
            selected = isSelected,
            shape = rowShape,
            showBorder = !grouped,
            containerColor = if (grouped) {
                MaterialTheme.colorScheme.surfaceContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            contentPadding = PaddingValues(
                horizontal = Spacing.lg,
                vertical = if (grouped) GROUP_ROW_VERTICAL_PADDING else Spacing.lg,
            ),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (showIcon) {
                    // 站点图标（`<服务器>/icons/<域名>/icon.png`），取不到回退首字母头像。
                    // 此前这里恒为首字母 —— 整库都是字母块，正是用户反馈的「图标是 bug」。
                    SiteIcon(item = item, serverOrigin = serverOrigin)
                    Spacer(Modifier.width(EntryCardIconSpacing))
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(EntryCardTextSpacing),
                ) {
                    Text(
                        text = item.title.ifBlank { stringResource(R.string.items_item_unnamed) },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        // ⚠️ 显式收窄行高：`titleMedium` 默认 24sp 行高对"恒为一行、
                        //    且被 maxLines=1 截断"的标题是纯浪费 —— 那一截余量会变成
                        //    标题上方看不见的空白，把文本块在卡片里往下推。
                        //    取整的来龙去脉见 [EntryCardTitleLineHeight] 的 KDoc。
                        lineHeight = EntryCardTitleLineHeight,
                        // ⚠️ 这里**新增**了 `maxLines = 1`，是一次**行为变更**（长标题原先会折行）。
                        //    理由：TOTP / 卡包 / 通行密钥三个列表用的都是同一个 [EntryCard]，
                        //    且早已是 `maxLines = 1` —— 密码页是**唯一的例外**。
                        //    留例外就是「同一规格在不同页长得不一样」（8.4 的头号廉价感来源），
                        //    所以这里不是"顺手改行为"，而是把漏掉的一处**补齐**。
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // 副标题（信息密度见 [ItemRowSubtitle]）。
                    ItemRowSubtitle(item = item, displayMode = displayMode)
                }
                ItemRowTrailing(
                    item = item,
                    isSelectionMode = isSelectionMode,
                    isSelected = isSelected,
                    cloud = cloud,
                    onToggleSelect = onToggleSelect,
                )
            }
        }
        if (showBottomDivider) {
            // 叠在行内底部：不额外增加行高，且处于左滑位移层内，左滑时随整行一起移动。
            HorizontalDivider(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = dividerStart, end = Spacing.lg),
                thickness = GROUP_DIVIDER_THICKNESS,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
        }
    }
}

/**
 * 条目行尾那朵云画成什么样 —— 纯函数，可 JVM 单测。
 *
 * ## 起因（2026-11-10 真机反馈，两轮）
 *
 * 第一轮：
 *
 * > 本地 kdbx，没有上传云端。怎么条目显示上也有小云图标。这样不对。本地和云端应该有所区别。
 *
 * 根因是一条**默认值**串起来的三段：
 *
 * 1. `ItemRepository.observeSyncStates` 对 KDBX 恒返回空 map（**这是对的**，文件即存储）；
 * 2. 读侧写的是 `syncStates[item.id] ?: true` —— 空 map 查不到任何 id ⇒ 每条都是 `true`；
 * 3. 行尾**无条件**画 `CloudSyncIcon(synced = true)` ⇒ 一朵「已同步」的实心云。
 *
 * 当时的修法是「KDBX 一律不画」。**那是过度修正** —— 第二轮：
 *
 * > onedrive 上的 kdbx 条目，居然没有小云图标，这样和本地的 kdbx 条目看起来没有区别啊。
 *
 * 两轮反馈放在一起，真正要回答的问题是**两个**，不是三个：
 *
 * | 问题 | 由谁回答 |
 * |---|---|
 * | 「这个库本身在云上吗」 | `VaultSummary.origin`（[kdbxSourceTargetOf] 解析） |
 * | 「这一条推上云了吗」 | Bitwarden 的 `pending_ops` |
 *
 * 上一轮用一个「KDBX ⇒ null」把**两个问题**一起答了，于是第二问的答案被套到第一问上。
 *
 * ## 判据
 *
 * | 库 | 行尾 | 回答的是 |
 * |---|---|---|
 * | Bitwarden | [ItemCloudBadge.SYNCED] / [PENDING] | 第二问（这一条推了吗） |
 * | KDBX·OneDrive / WebDAV | [ItemCloudBadge.CLOUD_VAULT]（带勾云，#282） | 第一问（库在云上） |
 * | KDBX·本地 SAF | `null`（不画） | 哪儿都不在，没什么可说的 |
 *
 * ⚠️ **形状相同不代表语义相同（#282）**：KDBX 云端库与 Bitwarden「已同步」现在都画
 * 带勾云（用户要求统一），但 [ItemCloudBadge.CLOUD_VAULT] 与 [ItemCloudBadge.SYNCED]
 * 仍是两个枚举值、两套读屏文案、两个数据源。KDBX 依旧**不产出**条目级同步态，
 * 本地 KDBX 依旧**不画云** —— 这三条由 `CloudSyncBadgeTest` 钉住，别因为形状统一就合并。
 *
 * ⚠️ `vaultKind` 未知（还没加载出来）按**不画**处理：宁可少一个图标，
 * 也不要在加载瞬间闪一朵错的云。
 *
 * @param vaultKind 当前库类型；`null` = 还没加载出来
 * @param vaultOrigin 当前库的 `origin`；`null` 同上。**判 KDBX 是否在云上只认它**
 *   （复用 `kdbxSourceTargetOf`，那是「这个库在哪」的唯一真源）
 * @param syncedInVault Bitwarden 的待推送表；`null` = 刚建、还没入队 ⇒ 按已同步（不闪）
 */
internal fun cloudSyncBadgeOrNull(
    vaultKind: VaultKind?,
    vaultOrigin: String?,
    syncedInVault: Boolean?,
): ItemCloudBadge? = when (vaultKind) {
    VaultKind.BITWARDEN ->
        if (syncedInVault ?: true) ItemCloudBadge.SYNCED else ItemCloudBadge.PENDING

    VaultKind.KDBX ->
        // 来源未知（origin 缺失 / 解析失败）⇒ 按 LocalFile 处理，不画。
        // `kdbxSourceTargetOf` 已经把"坏 origin"退化成本地文件，但那种库连
        // 是不是云盘都不确定 —— 不画比画错安全（同 #263 的判据）。
        if (vaultOrigin != null && kdbxSourceTargetOf(vaultOrigin) != KdbxSourceTarget.LocalFile) {
            ItemCloudBadge.CLOUD_VAULT
        } else {
            null
        }

    null -> null
}

/** 条目行尾那朵云的**语义**（渲染在 `ItemRowTrailing`，不要在这里判断"画不画"）。 */
internal enum class ItemCloudBadge {
    /** Bitwarden：这一条已推送，云端是最新的。云 + 对勾，弱化色。 */
    SYNCED,

    /** Bitwarden：本地有改动还没推上去。云 + 斜杠，error 色（要跳出来）。 */
    PENDING,

    /** KDBX 网盘库：整个库在云端。#282 起用**带勾云**（与 [SYNCED] 同形），弱化色；语义仍不同，见 [cloudSyncBadgeOrNull]。 */
    CLOUD_VAULT,
}

/**
 * 条目卡片第二行（对齐 Bastion `PasswordCardDisplayMode`）：
 * TitleOnly 不显示；All 显示用户名、没用户名则显示类型徽标；TitleUsername 只显示用户名。
 *
 * ## 2026-11-12 第八轮（#282 第 5 项）：显示效果与类型徽标
 *
 * 两处「编译过、但真机才看得出来」的问题：
 *
 * 1. **没有截断**。用户名是用户自由输入，长邮箱 / 长 URL 会把卡片撑成两行，
 *    一屏能看到的条目数跟着变 —— 与标题已有的 `maxLines = 1` 不对称。
 *    两处用户名 `Text` 全部补 `maxLines = 1` + `Ellipsis`，行高恒定。
 * 2. **类型用纯文字 `primary` 色**，与详情页 `ItemDetailScreen` 的
 *    [TypeBadge]（`BadgeTone.NEUTRAL` 胶囊）不是一套语言。列表改用同一个组件、
 *    同一个 tone，两页的类型标识从此一致 —— 正是 8.4 点名的「同一规格在不同页
 *    长得不一样」这个头号廉价感来源。
 *
 * ⚠️ 刻意**不改字号、不改字重**：[TypeBadge] 用 `labelSmall`（比原来的 `bodySmall`
 *    还轻一档），方向是「更轻」；项目 8.8 §5 明确不采纳更大的 display 字号 / 更重的字重。
 *    质感来自 tonal 容器底与统一的组件，不是把字放大。
 */
@Composable
private fun ItemRowSubtitle(item: VaultItem, displayMode: ItemsCardDisplayMode) {
    if (displayMode == ItemsCardDisplayMode.All && item.username.isNotBlank()) {
        Text(
            text = item.username,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    } else if (displayMode == ItemsCardDisplayMode.All && item.type != VaultItemType.Login) {
        TypeBadge(
            text = stringResource(itemTypeLabelRes(item.type)),
            tone = BadgeTone.NEUTRAL,
        )
    } else if (
        displayMode == ItemsCardDisplayMode.TitleUsername &&
        item.type == VaultItemType.Login &&
        item.username.isNotBlank()
    ) {
        Text(
            text = item.username,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 行尾是否**有任何**点缀（#282 第 5 项）。
 *
 * 整组图标现在装在一个 tonal 胶囊里；没有点缀时那个胶囊必须**完全不画**，
 * 否则本地 KDBX 的普通条目每行都会多一颗空灰点。抽成纯函数是为了把
 * 「什么时候画容器」与「画什么」分开，也方便门禁扫源码钉住早退。
 */
private fun hasRowTrailing(item: VaultItem, cloud: ItemCloudBadge?): Boolean =
    cloud == ItemCloudBadge.PENDING ||
        item.favorite ||
        !item.totp.isNullOrBlank() ||
        item.fido2Credentials.isNotEmpty()

/**
 * 条目卡片行尾：多选态是勾选框，常态是能力徽标。
 *
 * 对齐 Bastion：选择态 `Checkbox` 顶掉菜单/徽标位；非选择态才展示条目自身的标签。
 *
 * ## 2026-11-12 第八轮（#282 第 5 项）：点缀成组
 *
 * 用户点名「条目上的同步、验证码、通行密钥之类的小点缀上下点功夫」。此前四枚
 * 16dp 裸图标以 4dp 间距散在行尾、没有任何容器 ⇒ 既没有「一组」的读感，
 * 也与卡片里其他有 tonal 底的元素（[TypeBadge]）语言不一致。
 *
 * 做法是给**整组**一个 `surfaceContainerHigh` 胶囊底，而不是给每枚图标各包一个圆底：
 *
 * - 一个 `Modifier.background` = 一次绘制，零新增 composable 层级、零状态、零动画；
 * - 四枚圆点排成一串是视觉噪声，且会与 `CapabilityIcon` 的「刻意克制」结论打架；
 * - 图标的语义色（验证码 `primary` / 通行密钥 `tertiary` / 待同步 `error`）
 *   **一个不动**，tonal 底只负责把它们归到一组，不抢语义。
 *
 * ⚠️ `CapabilityIcon` / `CloudSyncIcon` / `VaultSourceCloudIcon` 都是**共享组件**
 *    （详情页、库列表也在用），本轮只在列表这一层包容器，不改它们本身。
 * ⚠️ 没有点缀时靠 [hasRowTrailing] 早退，绝不画空胶囊。
 *
 * ## 2026-12-31 语义归位（方案 1）
 *
 * 库级云 `CLOUD_VAULT`（KDBX 网盘库）在云库里每条都一样，重复 128 次没有信息量 ⇒
 * 移到顶部 [VaultStatusRow] 一屏只画一次；正常 `SYNCED` 静默（与验证码页
 * `if (!synced) CloudSyncIcon(synced = false)` 一致）；行尾**只留差异信息**：
 * 能力图标（TOTP → 通行密钥 → 收藏）与条目级异常 `PENDING`。
 * 胶囊底色由 `surfaceContainerHigh` 降到 `surfaceContainer`（只比散卡高一档），
 * 顺序改为「能力优先、异常最后」。胶囊宽度按实际图标数收紧、统一右对齐，
 * 不强行固定槽位（固定槽会让只有一枚星标的条目右侧多一块空底）。
 */
@Composable
private fun ItemRowTrailing(
    item: VaultItem,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    /** null = 这个库既不在云上、也没有条目级同步状态 ⇒ 不画（见 [cloudSyncBadgeOrNull]）。 */
    cloud: ItemCloudBadge?,
    onToggleSelect: () -> Unit,
) {
    if (isSelectionMode) {
        Checkbox(checked = isSelected, onCheckedChange = { onToggleSelect() })
        return
    }
    if (!hasRowTrailing(item, cloud)) return
    // 能力徽标：一眼看出这条有没有 2FA 验证码、有没有绑通行密钥。
    // 两者可**同时**存在（一条登录条目既带 TOTP 又绑了 passkey），故不是 if/else。
    // 文案复用筛选维度的短词，避免另造一串近义词。
    Row(
        modifier = Modifier
            .background(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = CircleShape,
            )
            .padding(horizontal = UiSize.TightGap, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 2026-12-31 语义归位（方案 1）：能力优先、异常最后。
        // 库级云 CLOUD_VAULT 已移到顶部 VaultStatusRow（一屏一次），
        // 正常 SYNCED 静默（与验证码页一致），这里只可能出现条目级异常 PENDING。
        if (!item.totp.isNullOrBlank()) {
            CapabilityIcon(
                icon = Icons.Filled.Timer,
                tint = capabilityTint(Capability.TOTP),
                contentDescription = stringResource(R.string.items_filter_totp),
            )
        }
        if (item.fido2Credentials.isNotEmpty()) {
            CapabilityIcon(
                icon = Icons.Filled.Key,
                tint = capabilityTint(Capability.PASSKEY),
                contentDescription = stringResource(R.string.items_filter_passkey),
            )
        }
        // 收藏星标（对齐 Bitwarden：收藏条目在行尾点一颗星，
        // 不必进详情也能一眼把常用项从整库里挑出来）。
        if (item.favorite) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = stringResource(R.string.item_favorite),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Spacing.lg),
            )
        }
        if (cloud == ItemCloudBadge.PENDING) {
            CloudSyncIcon(synced = false)
        }
    }
}

/**
 * 密码条目页的底部批量操作条（仅多选态出现）。
 *
 * 抽成独立函数是为了不让主 composable 越过 detekt `LongMethod ≤150` 门禁 ——
 * 「全选 / 清空 / 删除」三组动作在这里闭环，主函数只留一个状态流转的出口。
 */
@Composable
private fun ItemsSelectionBar(
    visibleItems: List<VaultItem>,
    selectedIds: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    onDelete: (List<VaultItem>) -> Unit,
) {
    SelectionActionBar(
        selectedCount = selectedIds.size,
        // ⚠️ 主 Tab 页底部有**悬浮 Dock**（叠层、不让位），必须把这块高度让出去，
        //    否则操作栏落在 Dock 底下 —— 用户反馈的「看不到也点不到」就是这个。
        dockInset = BottomDockOccupiedHeight,
        onClear = { onSelectionChange(emptySet()) },
        onDelete = {
            onDelete(visibleItems.filter { it.id in selectedIds })
            onSelectionChange(emptySet())
        },
    )
}
