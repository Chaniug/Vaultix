/*
 * Vaultix — app:ui · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.layout.padding

import io.vaultix.vaultix.ui.common.SubpageShell

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurLinear
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.glass.isLiquidGlassBlurSupported
import io.vaultix.vaultix.ui.items.DisplayOptionsSheet
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.ThemeMode
import io.vaultix.vaultix.ui.theme.VaultixAccentPalette
import io.vaultix.vaultix.ui.theme.supportsDynamicColor
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Shield
import io.vaultix.vaultix.ui.motionpreview.SharedViewBridge
import io.vaultix.vaultix.ui.motionpreview.SharedViewPreviewActivity
import io.vaultix.vaultix.ui.honorpreview.HonorSecuritySelfCheckActivity
import io.vaultix.vaultix.ui.honorpreview.HonorTranslucentPreviewActivity
import io.vaultix.vaultix.ui.honorpreview.TranslucentBridge

/**
 * 外观设计二级页（2026-12-23 用户反馈「设置有点冗余」）。
 *
 * 原先设置首页「外观与自定义」组把 6 行外观项平铺出来（主题模式 / 主题色 / 动态取色 /
 * 纯黑背景 / 液态玻璃 / 条目显示），与「密码库与安全」那种「首页只放入口、细节进二级页」
 * 的信息架构不一致，也把首页拉得很长。现在首页只保留一行「外观设计」入口，
 * 本页按「主题 / 背景与材质 / 条目列表 / 过渡动画 / 荣耀原生能力」收纳，偏好键与即选即生效语义不变。
 * 「荣耀原生能力」组（2026-12-30）：通透控件 Kit 原生液态玻璃体验场（默认关闭，按官方 `TransparencyFeatureConfig`
 * 检测真实支持，不支持时整行禁用并说明）、Risk Detect Kit 设备与触控安全自检（只读本地计算，无需开关）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    SubpageShell(
        title = stringResource(R.string.appearance_title),
        onBack = onBack,
        contentModifier = Modifier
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
    var showDisplayOptions by rememberSaveable { mutableStateOf(false) }

    SettingsGroupTitle(stringResource(R.string.appearance_section_theme))
    AppearanceStyleHeroCard(
        themeModeRaw = themeMode,
        accentPaletteRaw = accentPaletteRaw,
        dynamicColor = dynamicColor,
        onSelectMode = { mode -> viewModel.setThemeMode(mode.name.lowercase()) },
        onSelectPalette = { palette ->
            AppearanceStyleLogic.selectPaletteEffects(
                dynamicColorOn = dynamicColor == true,
                onDisableDynamic = { viewModel.setDynamicColor(false) },
                onWritePalette = { viewModel.setAccentPalette(palette.raw) },
            )
        },
    )

    SettingsGroupTitle(stringResource(R.string.appearance_section_material))
    SettingsGroupCard {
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
        SettingsDivider()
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

    if (showDisplayOptions) {
        SettingsDisplayOptionsHost(
            viewModel = viewModel,
            onDismiss = { showDisplayOptions = false },
        )
    }

    SharedViewTransitionSection(viewModel = viewModel)
    HonorCapabilitySection()
}

/**
 * 「荣耀原生能力」组（2026-12-30）：
 * - 荣耀原生液态玻璃体验：按 `TransparencyFeatureConfig.isSupportTransparencyMaterial` 真实判定支持，
 *   不支持时整行禁用并给出原因；支持时展示官方返回的当前机器档位与系统材质；
 * - 设备与触控安全自检：Risk Detect Kit 纯本地接口（设备健康 / 前序风险来源 / 触控真伪采样），直接入口。
 */
@Composable
private fun HonorCapabilitySection() {
    val context = LocalContext.current
    val glassSupported = remember { TranslucentBridge.isSupported(context) }
    val glassSubtitle = if (glassSupported) {
        stringResource(
            R.string.honor_glass_entry_desc_fmt,
            stringResource(TranslucentBridge.levelLabelRes(TranslucentBridge.materialLevel(context))),
            stringResource(TranslucentBridge.materialLabelRes(TranslucentBridge.currentMaterial(context))),
        )
    } else {
        stringResource(R.string.honor_glass_entry_unsupported)
    }

    SettingsGroupTitle(stringResource(R.string.honor_capability_section))
    SettingsGroupCard {
        SettingsRow(
            icon = { Icon(Icons.Filled.BlurOn, contentDescription = null) },
            title = stringResource(R.string.honor_glass_entry_title),
            subtitle = glassSubtitle,
            enabled = glassSupported,
            onClick = {
                context.startActivity(
                    android.content.Intent(context, HonorTranslucentPreviewActivity::class.java),
                )
            },
        )
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.Shield, contentDescription = null) },
            title = stringResource(R.string.honor_self_check_entry_title),
            subtitle = stringResource(R.string.honor_self_check_entry_desc),
            onClick = {
                context.startActivity(
                    android.content.Intent(context, HonorSecuritySelfCheckActivity::class.java),
                )
            },
        )
    }
}

/**
 * 「过渡动画」组（2026-12-30 路线 S1，ITGSA SharedView Kit）：
 * - 「无缝过渡动画」**默认关闭**；开启判据接 `ViewAnimationManager.isViewAnimationSupported()` 真实检测，
 *   不支持时**整行 + 开关双 enabled 禁用**并显示原因（与上方液态玻璃 / 动态取色同一纪律，绝不做假开关）；
 * - 开关打开后出现「预览无缝过渡效果」入口，进入**独立 Activity 的模拟卡片只读试验田**
 *   （不碰主详情 NavHost 与锁栈、不显示任何真实密码）。
 */
@Composable
private fun SharedViewTransitionSection(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val sharedViewEnabled by viewModel.sharedViewTransition.collectAsStateWithLifecycle()
    val supported = remember { SharedViewBridge.isSupported() }
    val shownChecked: Boolean? = if (supported) sharedViewEnabled else false

    SettingsGroupTitle(stringResource(R.string.appearance_section_motion))
    SettingsGroupCard {
        SettingsRow(
            icon = { Icon(Icons.Filled.Animation, contentDescription = null) },
            title = stringResource(R.string.setting_shared_view_transition),
            subtitle = when {
                !supported -> stringResource(R.string.setting_shared_view_unsupported)
                sharedViewEnabled == null -> null
                else -> stringResource(R.string.setting_shared_view_transition_desc)
            },
            enabled = supported,
            trailing = {
                SettingsSwitch(
                    value = shownChecked,
                    onCheckedChange = viewModel::setSharedViewTransition,
                    enabled = supported,
                )
            },
        )
        if (supported && sharedViewEnabled == true) {
            SettingsDivider()
            SettingsRow(
                icon = { Icon(Icons.Filled.Slideshow, contentDescription = null) },
                title = stringResource(R.string.setting_shared_view_preview_entry),
                subtitle = stringResource(R.string.setting_shared_view_preview_entry_desc),
                onClick = {
                    context.startActivity(
                        android.content.Intent(context, SharedViewPreviewActivity::class.java),
                    )
                },
            )
        }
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
