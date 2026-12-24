/*
 * Vaultix — app:ui · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BlurLinear
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.DialogOutlinedActionButton
import io.vaultix.vaultix.ui.glass.isLiquidGlassBlurSupported
import io.vaultix.vaultix.ui.glass.rememberSubpageTopBlur
import io.vaultix.vaultix.ui.glass.subpageTopBarBackground
import io.vaultix.vaultix.ui.glass.subpageTopBarColors
import io.vaultix.vaultix.ui.glass.subpageTopBlurSource
import io.vaultix.vaultix.ui.glass.topBarContentPadding
import io.vaultix.vaultix.ui.items.DisplayOptionsSheet
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.ThemeMode
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixAccentPalette
import io.vaultix.vaultix.ui.theme.VaultixCorner
import io.vaultix.vaultix.ui.theme.colorSchemeOf
import io.vaultix.vaultix.ui.theme.supportsDynamicColor

/**
 * 外观设计二级页（2026-12-23 用户反馈「设置有点冗余」）。
 *
 * 原先设置首页「外观与自定义」组把 6 行外观项平铺出来（主题模式 / 主题色 / 动态取色 /
 * 纯黑背景 / 液态玻璃 / 条目显示），与「密码库与安全」那种「首页只放入口、细节进二级页」
 * 的信息架构不一致，也把首页拉得很长。现在首页只保留一行「外观设计」入口，
 * 本页按「主题 / 背景与材质 / 条目列表」三段收纳，偏好键与即选即生效语义完全不变。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val topBlur = rememberSubpageTopBlur()
    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.subpageTopBarBackground(topBlur),
                colors = subpageTopBarColors(topBlur),
                title = { Text(stringResource(R.string.appearance_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .subpageTopBlurSource(topBlur)
                .verticalScroll(rememberScrollState())
                .padding(topBarContentPadding(padding))
                .padding(bottom = Spacing.xxl),
        ) {
            // 与其它设置二级页对齐顶栏下沿的 8dp 呼吸位（见 UnlockMethodScreen 说明）。
            Spacer(Modifier.height(Spacing.sm))
            DisplaySection(
                viewModel = viewModel,
                dynamicColor = state.dynamicColor,
            )
        }
    }
}

/**
 * 外观项：主题（主题模式 + 主题色 + 动态取色）/ 背景与材质（纯黑背景 + 液态玻璃）/
 * 条目列表（条目显示选项）。
 *
 * 状态在 ViewModel 单独流上；切换主题立即生效（MainActivity 收集）。
 */
@Composable
private fun DisplaySection(
    viewModel: SettingsViewModel,
    /** null = 偏好尚未读出（见 [SettingsViewModel.UiState.dynamicColor]）。 */
    dynamicColor: Boolean?,
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val accentPaletteRaw by viewModel.accentPalette.collectAsStateWithLifecycle()
    val oledPureBlack by viewModel.oledPureBlack.collectAsStateWithLifecycle()
    val liquidGlassDock by viewModel.liquidGlassDock.collectAsStateWithLifecycle()
    val topBarBlur by viewModel.topBarBlur.collectAsStateWithLifecycle()
    // 系统能不能做真模糊（API 31+）。设置页要说清楚 —— 打开了却看不到模糊，
    // 用户会以为开关坏了（静默降级是最难排查的一类"功能不存在"）。
    val blurSupported = remember { isLiquidGlassBlurSupported() }
    // ⚠️ #285：动态取色同样是 S+ 能力。低版本把这个开关**禁用 + 说明**，而不是让它
    //   点了没反应（Theme.kt 的门控会让偏好写进去却完全没有视觉效果）。版本判据与
    //   取色分支共用 [supportsDynamicColor] 单一真源，别在这里另写一遍 SDK_INT 比较。
    val dynamicColorSupported = remember { supportsDynamicColor() }
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var showPaletteDialog by rememberSaveable { mutableStateOf(false) }
    var showDisplayOptions by rememberSaveable { mutableStateOf(false) }

    SettingsGroupTitle(stringResource(R.string.appearance_section_theme))
    SettingsGroupCard {
        SettingsRow(
            icon = { Icon(Icons.Filled.DarkMode, contentDescription = null) },
            title = stringResource(R.string.setting_theme_mode),
            subtitle = themeModeLabel(ThemeMode.from(themeMode)),
            onClick = { showThemeDialog = true },
        )
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.Palette, contentDescription = null) },
            title = stringResource(R.string.setting_accent_palette),
            subtitle = stringResource(
                if (dynamicColor == true) {
                    R.string.accent_palette_dynamic_note
                } else {
                    R.string.setting_accent_palette_desc
                },
            ),
            enabled = dynamicColor != true,
            onClick = { showPaletteDialog = true },
        )
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.Palette, contentDescription = null) },
            title = stringResource(R.string.setting_dynamic_color),
            // #285：低版本换成「为什么不可用」的说明，而不是照抄一句"跟随系统主题色"
            // —— 那样用户拨不动开关时只会以为开关坏了。
            subtitle = stringResource(
                if (dynamicColorSupported) {
                    R.string.setting_dynamic_color_desc
                } else {
                    R.string.setting_dynamic_color_unsupported
                },
            ),
            enabled = dynamicColorSupported,
            trailing = {
                SettingsSwitch(
                    value = dynamicColor,
                    onCheckedChange = viewModel::setDynamicColor,
                    enabled = dynamicColorSupported,
                )
            },
        )
    }

    SettingsGroupTitle(stringResource(R.string.appearance_section_material))
    SettingsGroupCard {
        SettingsRow(
            icon = { Icon(Icons.Filled.Contrast, contentDescription = null) },
            title = stringResource(R.string.setting_oled_pure_black),
            subtitle = stringResource(R.string.setting_oled_pure_black_desc),
            trailing = {
                // ⚠️ 2026-09-26 由裸 Switch 改为 SettingsSwitch：本页其它开关（动态取色 /
                // 防截屏）都走「数据未到达时不猜状态」，唯独这一处漏了 —— 而它恰恰是
                // #84「三种空」里点名过的那个开关。同一页两种行为本身就是 bug。
                SettingsSwitch(
                    value = oledPureBlack,
                    onCheckedChange = viewModel::setOledPureBlack,
                )
            },
        )
        SettingsDivider()
        // 液态玻璃（2026-10-27 用户需求；2026-12-21 从「液态玻璃底栏」统一升级为全局开关，
        // 底栏 / 面板 / 菜单 / 浮件共用）：与「主题模式」同页 —— 属于整体观感级开关。
        SettingsRow(
            icon = { Icon(Icons.Filled.BlurOn, contentDescription = null) },
            title = stringResource(R.string.setting_liquid_glass),
            // 22:37 用户反馈「看不出玻璃效果」：让状态**一眼可自证**。
            // ⚠️ 2026-12-02 两处修正（与同页动态取色 / 解锁方式行同一套纪律）：
            //  ① `null`（偏好未读出）不再落进 else 冒充「已开启」——首帧假开，
            //     与 #84 三态契约、[unlockMethodSubtitle] 的处理一致：没读到就不说。
            //     ⚠️ true 分支写 `== true` 而不能直接写 `liquidGlassDock`：它是委托属性，
            //     Kotlin 不会因前面的 null 判断就把它智能转换为非空（CI 编译实证）。
            //  ② 不支持模糊时**整行 + 开关都禁用**。此前只写了「不支持」文案却仍可拨动，
            //     写进偏好后底层 `shouldApplyBlur` 恒 false（静默降级）——正是
            //     [SettingsSwitch] KDoc 点名的那个反例。两处 enabled 缺一不可：
            //     行的 enabled 只管文字变淡，管不到 trailing 槽里的开关。
            subtitle = when {
                !blurSupported -> stringResource(R.string.setting_liquid_glass_unsupported)
                liquidGlassDock == null -> null
                liquidGlassDock == true -> stringResource(R.string.setting_liquid_glass_desc)
                else -> stringResource(R.string.setting_liquid_glass_off)
            },
            enabled = blurSupported,
            trailing = {
                SettingsSwitch(
                    value = liquidGlassDock,
                    onCheckedChange = viewModel::setLiquidGlassDock,
                    enabled = blurSupported,
                )
            },
        )
        SettingsDivider()
        TopBarBlurRow(viewModel = viewModel, blurSupported = blurSupported, topBarBlur = topBarBlur)
    }

    SettingsGroupTitle(stringResource(R.string.appearance_section_list))
    SettingsGroupCard {
        // 条目列表的显示选项（分组方式 / 卡片信息密度 / 是否显示图标）——
        // 与密码 Tab 顶栏那个按钮共用同一个弹层与同一份偏好，改哪边都实时生效。
        SettingsRow(
            icon = { Icon(Icons.Filled.ViewAgenda, contentDescription = null) },
            title = stringResource(R.string.items_display_options),
            subtitle = stringResource(R.string.setting_display_options_desc),
            onClick = { showDisplayOptions = true },
        )
    }

    if (showPaletteDialog) {
        AccentPaletteDialog(
            current = VaultixAccentPalette.from(accentPaletteRaw),
            onSelect = {
                viewModel.setAccentPalette(it.raw)
                showPaletteDialog = false
            },
            onDismiss = { showPaletteDialog = false },
        )
    }

    if (showDisplayOptions) {
        SettingsDisplayOptionsHost(
            viewModel = viewModel,
            onDismiss = { showDisplayOptions = false },
        )
    }

    if (showThemeDialog) {
        ThemeModeDialog(
            current = ThemeMode.from(themeMode),
            onSelect = {
                viewModel.setThemeMode(it.name.lowercase())
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false },
        )
    }
}

/**
 * 设置页里的「显示选项」宿主：把 `SettingsViewModel` 的偏好接进
 * [DisplayOptionsSheet]（与密码 Tab 顶栏按钮同一个弹层，改哪边都一致）。
 */
@Composable
private fun SettingsDisplayOptionsHost(
    viewModel: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    val groupMode by viewModel.itemsGroupMode.collectAsStateWithLifecycle()
    val cardDisplayMode by viewModel.itemsCardDisplayMode.collectAsStateWithLifecycle()
    val showIcon by viewModel.itemsShowIcon.collectAsStateWithLifecycle()
    val siteMatchMode by viewModel.itemsSiteMatchMode.collectAsStateWithLifecycle()
    DisplayOptionsSheet(
        groupMode = groupMode,
        cardDisplayMode = cardDisplayMode,
        showIcon = showIcon,
        siteMatchMode = siteMatchMode,
        onDismiss = onDismiss,
        onGroupMode = viewModel::setItemsGroupMode,
        onCardDisplayMode = viewModel::setItemsCardDisplayMode,
        onShowIcon = viewModel::setItemsShowIcon,
        onSiteMatchMode = viewModel::setItemsSiteMatchMode,
    )
}

/**
 * 单选对话框：主题模式三态（跟随系统 / 浅色 / 深色）。
 */
/**
 * 「顶部模糊」独立开关（2026-12-24，用户拍板默认开启）。
 *
 * 三态与「双 enabled」纪律照抄上方液态玻璃行：
 * - 系统不支持模糊（Android 12 以下）：整行与开关都禁用，副标题给不支持说明；
 * - 未读出（null）：副标题 null 不猜状态，开关画占位（与 #84 同一条契约）。
 */
@Composable
private fun TopBarBlurRow(
    viewModel: SettingsViewModel,
    blurSupported: Boolean,
    topBarBlur: Boolean?,
) {
    SettingsRow(
        icon = { Icon(Icons.Filled.BlurLinear, contentDescription = null) },
        title = stringResource(R.string.setting_top_bar_blur),
        subtitle = when {
            !blurSupported -> stringResource(R.string.setting_liquid_glass_unsupported)
            topBarBlur == null -> null
            topBarBlur == true -> stringResource(R.string.setting_top_bar_blur_desc)
            else -> stringResource(R.string.setting_top_bar_blur_off)
        },
        enabled = blurSupported,
        trailing = {
            SettingsSwitch(
                value = topBarBlur,
                onCheckedChange = viewModel::setTopBarBlur,
                enabled = blurSupported,
            )
        },
    )
}

@Composable
private fun ThemeModeDialog(
    current: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.setting_theme_mode)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                ThemeMode.entries.forEach { mode ->
                    SingleChoiceRow(
                        label = themeModeLabel(mode),
                        selected = mode == current,
                        onClick = { onSelect(mode) },
                    )
                }
            }
        },
        // ★★ 2026-11-12 #282 反转：用户反馈「剪切板自动清除设置里，取消按钮没有
        // 边框效果」。2026-11-10 曾据「主题模式关闭按钮不符合标准」把这里从 Outlined
        // 改成 TextButton，理由是 M3 dialog 动作默认低强调 —— 但三个「点档位即生效」
        // 的单选对话框（主题 / 剪贴板 / 自动锁定）共用一个无边框「取消」后，真机上
        // 既看不出是可点按钮，也和同页有边框的动作不一致。
        //
        // ⇒ 用户最新反馈优先：本页两个 + 自动锁定共三处统一改回
        //   `DialogOutlinedActionButton`；旧「退出动作一律 TextButton」规则作废，
        //   见 `DialogStyleRulesTest` 规则 1 的反转留痕。
        // ⚠️ `confirmButton` 槽位仍是 M3 `AlertDialog` 该重载的必需参数，不能用空
        //    `{}` 占位消掉；文案仍叫「取消」（点档位即生效，按钮只用于什么都没选就退出）。
        //    （项目口径见 `DialogShell`：「关闭」= 收起看过的内容；「取消」= 放弃这次操作。）
        confirmButton = {
            DialogOutlinedActionButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
            )
        },
    )
}

@Composable
private fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> stringResource(R.string.theme_mode_system)
    ThemeMode.LIGHT -> stringResource(R.string.theme_mode_light)
    ThemeMode.DARK -> stringResource(R.string.theme_mode_dark)
}

/**
 * 主题色单选对话框（2026-11-18，4 档预设）。
 *
 * 色块直接取 [colorSchemeOf] 的 `primary` —— 与 [VaultixTheme] 实际渲染同源，
 * 不另写一份「看起来差不多」的色值。未选中也能看出每档是什么颜色。
 */
@Composable
private fun AccentPaletteDialog(
    current: VaultixAccentPalette,
    onSelect: (VaultixAccentPalette) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.setting_accent_palette)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                VaultixAccentPalette.entries.forEach { palette ->
                    val primary = colorSchemeOf(palette, dark = false).primary
                    val label = when (palette) {
                        VaultixAccentPalette.BLUE -> stringResource(R.string.accent_blue)
                        VaultixAccentPalette.TEAL -> stringResource(R.string.accent_teal)
                        VaultixAccentPalette.SLATE -> stringResource(R.string.accent_slate)
                        VaultixAccentPalette.INDIGO -> stringResource(R.string.accent_indigo)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = UiSize.TouchTarget)
                            .padding(vertical = Spacing.xs),
                    ) {
                        RadioButton(selected = palette == current, onClick = { onSelect(palette) })
                        Box(
                            modifier = Modifier
                                .padding(start = Spacing.sm)
                                .size(UiSize.BadgeIcon)
                                .clip(VaultixCorner.Small)
                                .background(primary),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = Spacing.sm),
                        )
                    }
                }
            }
        },
        confirmButton = {
            DialogOutlinedActionButton(text = stringResource(R.string.action_cancel), onClick = onDismiss)
        },
    )
}
