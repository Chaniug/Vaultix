/*
 * Vaultix — app:ui · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import io.vaultix.vaultix.ui.common.SubpageShell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultSummary
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.Capability
import io.vaultix.vaultix.ui.common.FormTypeChoice
import io.vaultix.vaultix.ui.common.capabilityTint
import io.vaultix.vaultix.ui.common.paletteFor
import io.vaultix.vaultix.ui.common.DialogOutlinedActionButton
import io.vaultix.vaultix.ui.common.DialogTextButton
import io.vaultix.vaultix.ui.vaultlist.SyncNotice
import io.vaultix.vaultix.ui.security.VaultSecurityViewModel
import io.vaultix.vaultix.ui.common.KdbxConflictChoice
import io.vaultix.vaultix.ui.common.KdbxConflictDialog
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner

/**
 * 「密码库管理」二级页（设置首页「密码库管理」一行进入）。
 *
 * ## 为什么要单独一页
 *
 * 2026-09-15 用户反馈：「设置页面的密码库、添加密码库、快速解锁设置，这几个好像都属于
 * 密码库管理的内容，我在想这些能不能放到一起管理。」
 *
 * 这条观察是对的，且可以量化：改之前这三件事**散在两个组**——
 * - 「密码库」组：当前密码库 · 添加密码库；
 * - 「解锁与隐私」组：快速解锁（夹在自动锁定与防截屏之间）。
 *
 * 「快速解锁」在语义上属于**库**（它为每个库单独登记一条解锁凭据，`quickUnlockVaults`
 * 就是"每库一行"的形态），把它放在隐私组里，用户要改"某个库怎么解锁"得先想到去隐私组找。
 *
 * ## 与 `.ai/decisions/设置页信息架构-定稿.md` 的关系
 *
 * 那份定稿 §3 把「快速解锁」放在「解锁与隐私」，并写了「**别重新设计分组**」。
 * 本页是**对该定稿的一次修订**（用户明确要求），差异与理由记在定稿的 §10。
 * 定稿的其余结论（破坏性动作置底、消灭单行组、文案三规则）**继续有效**，本页照办。
 *
 * ## 边界
 *
 * - 本页承载的是**库相关**的设置：有哪些库 / 正在浏览哪个 / 默认哪个 / 库从哪来。
 * - ★ **2026-09-30 晚：「解锁方式」已搬走**（独立页 [UnlockMethodScreen]）。
 *   此前它在**本页页首**（批次 C 的取舍），后果是设置首页的「密码库管理」与
 *   「解锁方式」两行**导航到同一页** —— 用户真机反馈：「打开好像都是同一个页面，这不对吧」。
 *   分开的依据是**作用域**：本页管"有哪些库、正在看哪个"（**逐个库**），
 *   那一页管"**怎么开锁**"（**全局**，所有库都遵从 —— 与系统 Keyguard 同构）。
 *   **流程宿主 [QuickUnlockHost] 一并搬走**：流程由哪一页发起，就由哪一页渲染对话框。
 * - ★ **「全部密码库」组（2026-09-18）取代了设置首页的全局「退出数据库」**：
 *   后者是**全局**动作、**范围不可见** ⇒ 误点一次就以为数据丢了（定稿 §11.10）。
 *   现在锁定 / 同步 / 退出 / 移除都在**每个库自己的 ⋮** 里，范围写在被点的那一行上。
 * - ★ **2026-09-30 批次 C（多库锁模型定稿 §8）**：选库从「当前库」行的弹窗改为
 *   **列表行内直选**（点行切浏览目标 / 去解锁；**默认库写进副标题**；行尾同步 + ⋮）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultManagementScreen(
    onBack: () -> Unit,
    /** 「添加 Bitwarden 云端库」（导航到登录 / 添加流程）。 */
    onAddBitwardenVault: () -> Unit = {},
    /** 「打开本地 KDBX 文件」（导航到文件选择流程）。 */
    onAddKdbxVault: () -> Unit = {},
    /** 「从网盘添加」（导航到 WebDAV / OneDrive 配置流程）。 */
    onAddCloudVault: () -> Unit = {},
    /** 「网盘账号」（导航到 OneDrive / WebDAV 的账号与凭据管理，定稿 §11.7）。 */
    onOpenCloudAccounts: () -> Unit = {},
    /** 本地 KDBX 的 ⋮ →「放到网盘」引导页（2026-11-10；只给方法，不代搬文件）。 */
    onOpenKdbxCloudGuide: () -> Unit = {},
    /** 点一个**未解锁**的库时，去它的解锁页输主密码。 */
    onOpenLockedVault: (String) -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    /** ★ 2026-12-23（B1）：「库统计」卡片的数据源（只读；未解锁时为 null ⇒ 整组不画）。 */
    statsViewModel: VaultStatsViewModel = hiltViewModel(),
    /** 「密码安全中心」入口（2026-12-24）：库统计卡整卡点击跳入。 */
    onOpenVaultSecurity: () -> Unit = {},
    securityViewModel: VaultSecurityViewModel = hiltViewModel(),
) {
    val active by viewModel.activeVault.collectAsStateWithLifecycle()
    val default by viewModel.defaultVault.collectAsStateWithLifecycle()
    val switchable by viewModel.switchableVaults.collectAsStateWithLifecycle()
    val vaultActions = viewModel.vaultActions
    val actionDialog by vaultActions.dialog.collectAsStateWithLifecycle()
    val busyVaultId by vaultActions.busyVaultId.collectAsStateWithLifecycle()
    val vaultStats by statsViewModel.stats.collectAsStateWithLifecycle()
    val securityState by securityViewModel.state.collectAsStateWithLifecycle()

    val dockViewModel: VaultSourceDockViewModel = hiltViewModel()
    val dockAccounts by dockViewModel.accounts.collectAsStateWithLifecycle()

    SubpageShell(
        title = stringResource(R.string.group_vaults),
        onBack = onBack,
        contentModifier = Modifier
            .padding(bottom = Spacing.xxl),
    ) {
            // ⚠️ 2026-11-10：这一行 `Spacing.sm` 是**必需**的，不是凑数。
            //   二级页的 Scaffold 已消费掉顶栏让出的 inset，内容是贴顶栏下沿开始画的；
            //   而本页首元素要么是不带外边距的 SettingsGroupCard，要么是裸 Text
            //   ⇒ 少这一行就有 0dp 上留白，与「自动填充」「权限管理」两页的 8dp 对不齐，
            //   同一层级的页面换一页就"顶上去一截"。自动填充 / 权限两页靠
            //   AutofillStatusCard / PermissionStatusCard 自带的 vertical = md 撑出边距，
            //   本页没有那张卡，只能自己补。
            Spacer(Modifier.height(Spacing.sm))
            // 2026-12-30 方案 B：上方紫雾卡只负责「选库」，下方独立白卡负责「当前浏览库统计 + 安全中心入口」，
            // 两类点击热区物理分开；D1 行尾只留 ★ + ⋮（同步收进 ⋮ 第一项）。
            VaultManagementSummaryCard(
                vaults = switchable,
                activeVaultId = active?.id,
                defaultVaultId = default?.id,
                busyVaultId = busyVaultId,
                actions = VaultHeroActions(
                    // §8 点按语义不变：已解锁 → 只切浏览目标；未解锁 → 先开后切（走 onOpenLockedVault 同一入口）。
                    onSelect = { vault ->
                        if (vault.unlocked) {
                            viewModel.selectVault(vault.id)
                        } else {
                            onOpenLockedVault(vault.id)
                        }
                    },
                    onSetDefaultOnly = viewModel::setDefaultOnly,
                    onLock = { vaultActions.lock(it) },
                    onSync = { vaultActions.sync(it) },
                    onMoveToCloud = onOpenKdbxCloudGuide,
                    onSignOut = { vaultActions.requestSignOut(it) },
                    onRemove = { vaultActions.requestRemove(it) },
                ),
            )
            VaultStatsCard(
                browsingVault = switchable.firstOrNull { it.id == active?.id },
                vaultsCount = switchable.size,
                vaultStats = vaultStats,
                security = securityState,
                onOpenSecurity = onOpenVaultSecurity,
                onUnlockVault = onOpenLockedVault,
            )
            VaultSourceDockCard(
                accounts = dockAccounts,
                onAddBitwarden = onAddBitwardenVault,
                onAddLocalKdbx = onAddKdbxVault,
                onAddCloudKdbx = onAddCloudVault,
                onOpenCloudAccounts = onOpenCloudAccounts,
            )
    }

    // ⚠️ 2026-09-30 晚：**每库「自动锁定」入口已按用户要求移除**（原话：「感觉冗余了」）。
    //    档位统一由「锁与安全 → 自动锁定」页掌管（对所有库生效）。
    //    逐库覆盖的数据层仍然保留（见 `VaultTimeoutPreferences.vaultTimeoutOverride` 的 KDoc）；
    //    逐库「解锁方式 / 快速解锁」流程宿主也已搬到 [UnlockMethodScreen]（[QuickUnlockHost] 随它走）。

    // ---- 对话框 ----
    // ⚠️ 本页只有"添加库"一个对话框了：「库选择」早已上提到行内（§8）、
    //    「解锁方式」也已搬到独立页（[UnlockMethodScreen]，2026-09-30 晚）——
    //    **连同流程宿主 [QuickUnlockHost] 一起搬走**（拨开关会启动多步流程，
    //    那些对话框该由发起它的那一页渲染）。
    //    ⚠️ 别因为"这里以前有"而把它加回来：两页各挂一个宿主，
    //    同一个流程会在两处同时弹（或弹出在用户已经离开的那一页）。

    // ---- 逐库动作：确认 / 冲突拍板 / 结果 ----
    VaultActionDialogs(dialog = actionDialog, controller = vaultActions)
}

/**
 * D1 横幅底部统计区（空三态守卫）：状态分流全部交给纯函数 [vaultHeroStatsState]，这里只负责画文案/数字。
 * - 无库 / 未解锁 / 加载中各自说清状态，绝不把「不知道」画成「0 条」。
 */
@Composable
private fun VaultStatsCard(
    browsingVault: VaultSummary?,
    vaultsCount: Int,
    vaultStats: VaultStatsViewModel.VaultStats?,
    security: VaultSecurityViewModel.UiState,
    onOpenSecurity: () -> Unit,
    onUnlockVault: (String) -> Unit,
) {
    if (vaultsCount == 0) return
    val mode = vaultHeroStatsState(vaultsCount, browsingVault?.unlocked == true, vaultStats != null)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        shape = VaultixCorner.Panel,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
        ) {
            when (mode) {
                VaultHeroStatsState.EMPTY_VAULTS -> Unit
                VaultHeroStatsState.LOCKED_OR_NONE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            HeroStatsHint(
                                text = stringResource(
                                    if (browsingVault == null) {
                                        R.string.vault_stats_no_browsing_hint
                                    } else {
                                        R.string.vault_stats_locked_hint
                                    },
                                ),
                            )
                        }
                        if (browsingVault != null) {
                            TextButton(onClick = { onUnlockVault(browsingVault.id) }) {
                                Text(stringResource(R.string.unlock_submit))
                            }
                        }
                    }
                }
                VaultHeroStatsState.LOADING -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        HeroStatsHint(
                            text = stringResource(R.string.vault_stats_loading_fmt, browsingVault?.name.orEmpty()),
                            showLockIcon = false,
                        )
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(STATS_LOADING_BAR_HEIGHT),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                VaultHeroStatsState.READY -> {
                    val stats = vaultStats ?: return@Column
                    VaultStatsContent(
                        stats = stats,
                        security = security,
                        scopeName = security.vaultName.ifBlank { browsingVault?.name.orEmpty() },
                        onOpenSecurity = onOpenSecurity,
                    )
                }
            }
        }
    }
}

private val STATS_LOADING_BAR_HEIGHT = 2.dp

@Composable
private fun HeroStatsHint(text: String, showLockIcon: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xs, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (showLockIcon) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(UiSize.InlineIcon),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 「库统计」内容块（二版：总览锚点 + 右侧三小指标 + 分段分布条 + 安全中心入口）。
 *
 * 2026-12-30 方案 B 起位于下方独立白底统计卡内（不再嵌在紫雾选库横幅底部）；
 * 整块可点击（自带波纹）进入「密码安全中心」。「绝不拿 null 画 0」由 [VaultStatsCard] 保证。
 */
@Composable
private fun VaultStatsContent(
    stats: VaultStatsViewModel.VaultStats,
    security: VaultSecurityViewModel.UiState,
    scopeName: String,
    onOpenSecurity: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(VaultixCorner.Small)
            .clickable(onClick = onOpenSecurity, role = Role.Button)
            .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (scopeName.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(R.string.vault_stats_scope_fmt, scopeName),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SecurityPill(clean = !security.hasLocalIssues)
            }
        }
        VaultStatsOverview(stats = stats)
        VaultStatsDistribution(stats = stats)
        StatsDivider()
        SecurityEntryRow(security = security)
    }
}

@Composable
private fun StatsDivider() {
    Spacer(Modifier.height(Spacing.md))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Spacer(Modifier.height(Spacing.md))
}

@Composable
private fun SecurityPill(clean: Boolean) {
    val bg = if (clean) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val fg = if (clean) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
    SurfaceBadge(text = stringResource(
        if (clean) R.string.vault_stats_pill_clean else R.string.vault_stats_pill_attention,
    ), bg = bg, fg = fg)
}

@Composable
private fun SurfaceBadge(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = BADGE_RADIUS_PERCENT))
            .background(bg)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
    }
}

/** 卡底「密码安全中心」入口行（承接上方统计，展示本地体检速览，提示可点进泄露检测）。 */
@Composable
private fun SecurityEntryRow(security: VaultSecurityViewModel.UiState) {
    val report = security.report
    val clean = !security.hasLocalIssues
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Box(
            modifier = Modifier
                .size(SECURITY_BADGE_SIZE)
                .clip(CircleShape)
                .background(
                    if (clean) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = null,
                tint = if (clean) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                },
                modifier = Modifier.size(UiSize.InlineIcon),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.security_center_entry_title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = when {
                    report == null -> stringResource(R.string.security_center_entry_subtitle_clean)
                    clean -> stringResource(R.string.security_center_entry_subtitle_clean)
                    else -> stringResource(
                        R.string.security_center_entry_subtitle_issues_fmt,
                        report.weakItems.size,
                        report.reusedItemCount,
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val BADGE_RADIUS_PERCENT = 50
private val SECURITY_BADGE_SIZE = 36.dp

/** 统计卡片上半：左侧条目总数锚点 + 右侧三行次级指标。 */
@Composable
private fun VaultStatsOverview(stats: VaultStatsViewModel.VaultStats) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stats.total.toString(),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.vault_stats_entries),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            VaultStatLine(
                icon = Icons.Filled.Timer,
                iconTint = capabilityTint(Capability.TOTP),
                label = stringResource(R.string.vault_stats_totp),
                value = stats.withTotp,
            )
            VaultStatLine(
                icon = Icons.Filled.Key,
                iconTint = capabilityTint(Capability.PASSKEY),
                label = stringResource(R.string.vault_stats_passkeys),
                value = stats.passkeys,
            )
            VaultStatLine(
                icon = Icons.Filled.Folder,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                label = stringResource(R.string.vault_stats_folders),
                value = stats.folders,
            )
        }
    }
}

/** 次级指标一行：着色小图标 + 定宽标签 + 数值（三行数值左对齐成列）。 */
@Composable
private fun VaultStatLine(icon: ImageVector, iconTint: Color, label: String, value: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(UiSize.InlineIcon),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(VAULT_STAT_LINE_LABEL_WIDTH),
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** 类型分布：标题 + 分段比例条 + 网点图例。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VaultStatsDistribution(stats: VaultStatsViewModel.VaultStats) {
    val segments = vaultStatSegments(stats)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(
            text = stringResource(R.string.vault_stats_breakdown_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(VAULT_STATS_BAR_HEIGHT)
                .clip(VaultixCorner.Pill)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            horizontalArrangement = Arrangement.spacedBy(VAULT_STATS_BAR_GAP),
        ) {
            segments.forEach { segment ->
                if (segment.count > 0) {
                    Box(
                        modifier = Modifier
                            .weight(segment.count.toFloat())
                            .fillMaxHeight()
                            .background(segment.color),
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            segments.forEach { segment -> VaultStatsLegend(segment = segment) }
        }
    }
}

/** 图例项：类型色圆点 + 「类型 数量」。 */
@Composable
private fun VaultStatsLegend(segment: VaultStatSegment) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Box(
            modifier = Modifier
                .size(VAULT_STATS_LEGEND_DOT)
                .clip(CircleShape)
                .background(segment.color),
        )
        Text(
            text = "${segment.label} ${segment.count}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 类型分布的一段：显示名、数量、段色（与条目类型语义色同源）。 */
private class VaultStatSegment(val label: String, val count: Int, val color: Color)

@Composable
private fun vaultStatSegments(stats: VaultStatsViewModel.VaultStats): List<VaultStatSegment> {
    return listOf(
        VaultStatSegment(
            stringResource(R.string.item_type_login),
            stats.logins,
            paletteFor(FormTypeChoice.Real(VaultItemType.Login)).content,
        ),
        VaultStatSegment(
            stringResource(R.string.item_type_card),
            stats.cards,
            paletteFor(FormTypeChoice.Real(VaultItemType.Card)).content,
        ),
        VaultStatSegment(
            stringResource(R.string.item_type_identity),
            stats.identities,
            paletteFor(FormTypeChoice.Real(VaultItemType.Identity)).content,
        ),
        VaultStatSegment(
            stringResource(R.string.item_type_secure_note),
            stats.notes,
            paletteFor(FormTypeChoice.Real(VaultItemType.SecureNote)).content,
        ),
        VaultStatSegment(
            stringResource(R.string.item_type_ssh_key),
            stats.sshKeys,
            paletteFor(FormTypeChoice.Real(VaultItemType.SshKey)).content,
        ),
    )
}

private val VAULT_STATS_BAR_HEIGHT = 10.dp
private val VAULT_STATS_BAR_GAP = 2.dp
private val VAULT_STATS_LEGEND_DOT = 8.dp
private val VAULT_STAT_LINE_LABEL_WIDTH = 52.dp

/** 逐库动作的三种对话框：确认（退出 / 移除）· 冲突拍板 · 结果。 */
@Composable
private fun VaultActionDialogs(
    dialog: VaultActionsController.Dialog?,
    controller: VaultActionsController,
) {
    when (dialog) {
        is VaultActionsController.Dialog.SignOut -> VaultSignOutDialog(
            vaultName = dialog.vault.name,
            onConfirm = { controller.confirmSignOut(dialog.vault) },
            onDismiss = controller::dismiss,
        )
        is VaultActionsController.Dialog.Remove -> VaultRemoveDialog(
            vaultName = dialog.vault.name,
            onConfirm = { controller.confirmRemove(dialog.vault) },
            onDismiss = controller::dismiss,
        )
        // 冲突拍板**复用**条目页那套三选项对话框（`KdbxConflictDialog`）：
        // 三个选项的后果说明是方案 §8 逐字定过的，再写一份必然漂移。
        is VaultActionsController.Dialog.Conflict -> KdbxConflictDialog(
            vaultName = dialog.vault.name,
            onChoose = { choice ->
                when (choice) {
                    KdbxConflictChoice.KeepLocalUpload -> controller.resolveUsingLocal(dialog.vault)
                    KdbxConflictChoice.KeepRemoteDownload -> controller.resolveUsingRemote(dialog.vault)
                    // ⚠️ 「稍后再决定」也要回调：关对话框这个动作本身要落成
                    //    "状态停在冲突"，否则会卡在一个永远转不完的「同步中…」。
                    KdbxConflictChoice.DecideLater -> controller.deferConflict(dialog.vault.id)
                }
            },
            // 按返回 / 点外面关掉 **等同于**「稍后再决定」（该对话框自己的约定）。
            onDismiss = { controller.deferConflict(dialog.vault.id) },
        )
        is VaultActionsController.Dialog.Result -> VaultActionResultDialog(
            text = actionResultText(dialog.outcome, dialog.vaultName),
            isSuccess = isSuccessOutcome(dialog.outcome),
            onDismiss = controller::dismiss,
        )
        null -> Unit
    }
}

@Composable
private fun VaultSignOutDialog(
    vaultName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_action_signout)) },
        text = { Text(stringResource(R.string.vault_signout_confirm, vaultName)) },
        // ★ 2026-11-10：动作按钮统一走共用组件（#284 订正：规格单点真源；
        //   旧「intrinsic 缩进撑宽 / 逐字竖排」归因已被反编译证伪）。
        confirmButton = {
            DialogOutlinedActionButton(
                text = stringResource(R.string.vault_signout_action),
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

@Composable
private fun VaultRemoveDialog(
    vaultName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_remove_title)) },
        text = { Text(stringResource(R.string.vault_remove_message, vaultName)) },
        confirmButton = {
            // 破坏性确认用 error 色：它与"确定"這種中性动作不是同一类。
            DialogOutlinedActionButton(
                text = stringResource(R.string.vault_remove_confirm),
                onClick = onConfirm,
                contentColor = MaterialTheme.colorScheme.error,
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

@Composable
private fun VaultActionResultDialog(text: String, isSuccess: Boolean, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        // 结果已经发生，没有可确认或可放弃的动作 ⇒ 低强调 TextButton + 「完成 / 关闭」。
        confirmButton = {
            DialogTextButton(
                text = stringResource(if (isSuccess) R.string.action_done else R.string.action_close),
                onClick = onDismiss,
            )
        },
    )
}

/**
 * 结果对话框按钮文案的分流：成功类用「完成」，失败类一律「关闭」。
 *
 * ⚠️ 这个对话框只**报告结果**（动作已经跑完、没有可取消的东西），按 `DialogShell.kt`
 * 的纪律：失败结果写「完成」会误导成"事情做成了"。分类以 `VaultActionsController.Outcome`
 * 实际枚举为准 —— 失败类 = `Failed` / `SyncFailed` / `SyncUnsupported` /
 * `SyncNeedsUnlock` / `SyncLocked` / `SyncStaleBaseline`（正文都是「失败 / 不支持 /
 * 需先解锁 / 已暂停」这类），其余为成功或中性的「已… / 一致」。
 */
private fun isSuccessOutcome(outcome: VaultActionsController.Outcome): Boolean = when (outcome) {
    // 全用 `is` 分支：sealed interface 的穷尽性检查在「is 与等值条件混写」时
    // 偶尔判不出来，本机又跑不了编译 ⇒ 统一写法最稳。data object 也支持 is。
    is VaultActionsController.Outcome.SyncFailed,
    is VaultActionsController.Outcome.Failed,
    is VaultActionsController.Outcome.SyncUnsupported,
    is VaultActionsController.Outcome.SyncNeedsUnlock,
    is VaultActionsController.Outcome.SyncLocked,
    is VaultActionsController.Outcome.SyncStaleBaseline -> false
    is VaultActionsController.Outcome.Locked,
    is VaultActionsController.Outcome.SignedOut,
    is VaultActionsController.Outcome.Removed,
    is VaultActionsController.Outcome.SyncUnchanged,
    is VaultActionsController.Outcome.Synced -> true
}

/** 结果 → 文案（成功与失败都给得出一句话，见 `VaultActionsController.Outcome`）。 */
@Composable
private fun actionResultText(
    outcome: VaultActionsController.Outcome,
    vaultName: String,
): String = when (outcome) {
    VaultActionsController.Outcome.Locked ->
        stringResource(R.string.vault_result_locked, vaultName)
    VaultActionsController.Outcome.SignedOut ->
        stringResource(R.string.vault_result_signed_out, vaultName)
    VaultActionsController.Outcome.Removed -> stringResource(R.string.vault_removed)
    is VaultActionsController.Outcome.Synced -> outcome.count?.let {
        stringResource(R.string.vault_result_sync_done_with_count, vaultName, it)
    } ?: stringResource(R.string.vault_result_sync_done, vaultName)
    VaultActionsController.Outcome.SyncUnchanged ->
        stringResource(R.string.vault_result_sync_unchanged, vaultName)
    is VaultActionsController.Outcome.SyncFailed ->
        stringResource(
            R.string.vault_result_sync_failed,
            vaultName,
            syncNoticeText(outcome.reason),
        )
    VaultActionsController.Outcome.SyncUnsupported ->
        stringResource(R.string.vault_result_sync_unsupported, vaultName)
    VaultActionsController.Outcome.SyncNeedsUnlock ->
        stringResource(R.string.vault_result_sync_needs_unlock, vaultName)
    VaultActionsController.Outcome.SyncLocked ->
        stringResource(R.string.vault_result_sync_locked, vaultName)
    VaultActionsController.Outcome.SyncStaleBaseline ->
        stringResource(R.string.vault_result_sync_stale_baseline, vaultName)
    is VaultActionsController.Outcome.Failed ->
        stringResource(R.string.vault_result_failed, vaultName, outcome.detail)
}


// ⚠️ 档位对话框与档位文案**不在这里**：`AutoLockDialog` / `vaultTimeoutLabel` 已提升为
// `SettingsComponents.kt` 的 internal（设置页的全局档位 + 本页的每库覆盖共用一个弹窗，
// 复制一份必然漂移）。本页只负责"给哪个库开对话框"与结果落库。

/**
 * [SyncNotice] → 一句话。
 *
 * ⚠️ 抽成独立函数是**为 detekt 的复杂度服务**，不是为了好看：[actionResultText]
 * 已经是个 11 分支的 `when`，把这里的 2 分支内联进去会把圈复杂度顶到 15
 * （上限 14，2026-10-21 实测报红）。⇒ 以后往 `SyncNotice` 加分支，加在这里，
 * **不要**往 `actionResultText` 里塞。
 */
@Composable
private fun syncNoticeText(notice: SyncNotice): String = when (notice) {
    is SyncNotice.Res -> stringResource(notice.id)
    is SyncNotice.Detail -> notice.message
}
