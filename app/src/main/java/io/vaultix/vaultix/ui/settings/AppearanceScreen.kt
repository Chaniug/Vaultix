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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import io.vaultix.vaultix.isDevBuild
import io.vaultix.vaultix.ui.glass.isLiquidGlassBlurSupported
import io.vaultix.vaultix.ui.items.DisplayOptionsSheet
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.ThemeMode
import io.vaultix.vaultix.ui.theme.VaultixCorner
import io.vaultix.vaultix.ui.theme.VaultixAccentPalette
import io.vaultix.vaultix.ui.theme.rememberWallpaperSeed
import io.vaultix.vaultix.ui.theme.supportsDynamicColor
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.ui.platform.LocalContext
import android.os.Build
import androidx.compose.material.icons.filled.Shield
import io.vaultix.vaultix.ui.theme.rememberAllFilesAccess
import io.vaultix.vaultix.util.SystemSettingsIntents
import io.vaultix.vaultix.ui.motionpreview.SharedViewBridge
import io.vaultix.vaultix.ui.motionpreview.SharedViewPreviewActivity
import io.vaultix.vaultix.ui.honorpreview.HonorSecuritySelfCheckActivity
import io.vaultix.vaultix.ui.honorpreview.HonorTranslucentPreviewActivity
import io.vaultix.vaultix.ui.honorpreview.TranslucentBridge

private const val ARGB_RGB_MASK = 0x00FFFFFF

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
    val context = LocalContext.current
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val accentPaletteRaw by viewModel.accentPalette.collectAsStateWithLifecycle()
    val oledPureBlack by viewModel.oledPureBlack.collectAsStateWithLifecycle()
    val liquidGlassOverlay by viewModel.liquidGlassOverlay.collectAsStateWithLifecycle()
    val honorGlassOverlay by viewModel.honorGlassOverlay.collectAsStateWithLifecycle()
    val topBarBlur by viewModel.topBarBlur.collectAsStateWithLifecycle()
    val honorGlassSupported = remember { TranslucentBridge.isSupported(context) }
    // 系统能不能做真模糊（API 31+）。设置页要说清楚 —— 打开了却看不到模糊，
    // 用户会以为开关坏了（静默降级是最难排查的一类"功能不存在"）。
    val blurSupported = remember { isLiquidGlassBlurSupported() }
    // ⚠️ #285：动态取色同样是 S+ 能力。低版本把这个开关**禁用 + 说明**，而不是让它
    //   点了没反应（Theme.kt 的门控会让偏好写进去却完全没有视觉效果）。版本判据与
    //   取色分支共用 [supportsDynamicColor] 单一真源，别在这里另写一遍 SDK_INT 比较。
    val dynamicColorSupported = remember { supportsDynamicColor() }
    // 动态取色开启时显示当前生效的壁纸主色，便于区分「App 没生效」与「系统给的就是这个色」。
    val wallpaperSeed by rememberWallpaperSeed(enabled = dynamicColor == true)
    val seed = wallpaperSeed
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
            subtitle = dynamicColorSubtitle(
                supported = dynamicColorSupported,
                enabled = dynamicColor == true,
                seed = seed,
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
        WallpaperPixelAccessRow(enabled = dynamicColor == true)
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
        TopBarBlurRow(viewModel = viewModel, blurSupported = blurSupported, topBarBlur = topBarBlur)
    }

    // 底栏液态玻璃属性（2026-12-30 用户拍板）：磨砂玻璃是底栏默认底衬（两个液态玻璃都关时生效）；
    // 开启 App 液态或荣耀液态任一属性即替代磨砂，二者互斥替换（开后一个自动关前一个，绝不叠加打架）。
    SettingsGroupTitle(stringResource(R.string.appearance_dock_material_title))
    SettingsGroupCard {
        val frostedActive = liquidGlassOverlay != true && honorGlassOverlay != true
        SettingsRow(
            icon = { Icon(Icons.Filled.BlurLinear, contentDescription = null) },
            title = stringResource(R.string.dock_material_frosted_title),
            subtitle = stringResource(R.string.dock_material_frosted_desc),
            trailing = {
                DockMaterialBadge(
                    text = stringResource(
                        if (frostedActive) {
                            R.string.dock_material_frosted_active_badge
                        } else {
                            R.string.dock_material_frosted_idle_badge
                        },
                    ),
                    active = frostedActive,
                )
            },
        )
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.BlurOn, contentDescription = null) },
            title = stringResource(R.string.setting_liquid_glass),
            subtitle = when {
                !blurSupported -> stringResource(R.string.setting_liquid_glass_unsupported)
                liquidGlassOverlay == null -> null
                liquidGlassOverlay == true -> stringResource(R.string.setting_liquid_glass_desc)
                else -> stringResource(R.string.dock_material_liquid_off_desc)
            },
            enabled = blurSupported,
            trailing = {
                SettingsSwitch(
                    value = liquidGlassOverlay,
                    onCheckedChange = viewModel::setLiquidGlassOverlay,
                    enabled = blurSupported,
                )
            },
        )
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.Contrast, contentDescription = null) },
            title = stringResource(R.string.dock_material_honor_title),
            subtitle = when {
                !honorGlassSupported -> stringResource(R.string.dock_material_honor_unsupported)
                honorGlassOverlay == null -> null
                honorGlassOverlay == true -> stringResource(R.string.dock_material_honor_desc)
                else -> stringResource(R.string.dock_material_honor_off_desc)
            },
            enabled = honorGlassSupported,
            trailing = {
                SettingsSwitch(
                    value = honorGlassOverlay,
                    onCheckedChange = viewModel::setHonorGlassOverlay,
                    enabled = honorGlassSupported,
                )
            },
        )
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
    // 荣耀原生能力体验/自检工具组：纯 dev 调试控制内容，正式 Release 包整组（含标题）不渲染。
    if (isDevBuild) {
        HonorCapabilitySection()
    }
}

/**
 * 动态取色行副标题（2026-12-31 抽出：`DisplaySection` 圈复杂度触顶 detekt 14）。
 *
 * 三态语义：
 * - 低版本不支持 → 禁用说明（不静默降级）；
 * - 已开启且读到壁纸主色 → 显示当前生效的壁纸主色值（区分「App 没生效」与「系统给的就是这个色」）；
 * - 已开启但壁纸色不可用 → 说明已回退系统主题色。
 */
@Composable
private fun dynamicColorSubtitle(
    supported: Boolean,
    enabled: Boolean,
    seed: Int?,
): String = when {
    !supported -> stringResource(R.string.setting_dynamic_color_unsupported)
    enabled && seed != null -> stringResource(
        R.string.setting_dynamic_color_wallpaper_fmt,
        "#%06X".format(java.util.Locale.US, seed and ARGB_RGB_MASK),
    )
    enabled -> stringResource(R.string.setting_dynamic_color_fallback)
    else -> stringResource(R.string.setting_dynamic_color_desc)
}

/**
 * 「直读壁纸像素」授权行（2027-01-02，用户拍板 B）。
 *
 * Android 13+ 封锁普通应用读取当前壁纸，只有 `MANAGE_EXTERNAL_STORAGE` 能让
 * [io.vaultix.vaultix.ui.theme.WallpaperColorSource] 按真实壁纸像素取主色 —— 否则高版本
 * 荣耀主题下 `getWallpaperColors()` 被钉成固定色，换壁纸不变色。
 * 默认不申请；仅动态取色开启且 Android 11+ 时显示，点击跳系统授权页，
 * `ON_RESUME` 回来即刷新授权与取色，无需重启 App。
 */
@Composable
private fun WallpaperPixelAccessRow(enabled: Boolean) {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val context = LocalContext.current
    val granted = rememberAllFilesAccess()
    SettingsDivider()
    SettingsRow(
        icon = { Icon(Icons.Filled.Wallpaper, contentDescription = null) },
        title = stringResource(R.string.setting_wallpaper_pixel_read),
        subtitle = stringResource(
            if (granted) R.string.setting_wallpaper_pixel_granted
            else R.string.setting_wallpaper_pixel_denied,
        ),
        trailing = {
            Icon(
                if (granted) Icons.Filled.CheckCircle else Icons.Filled.ChevronRight,
                contentDescription = null,
            )
        },
        onClick = { SystemSettingsIntents.openAllFilesAccessSettings(context) },
    )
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
        // 「预览无缝过渡效果」纯调试试验田入口：只在 dev/preview 包显示，正式 Release 包隐藏（2026-12-30 用户拍板）。
        if (isDevBuild && supported && sharedViewEnabled == true) {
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

/** 磨砂基础底衬的状态小胶囊（无开关，避免「关磨砂」的假开关概念；与 D1「默认」胶囊同源视觉）。 */
@Composable
private fun DockMaterialBadge(text: String, active: Boolean) {
    Surface(
        shape = VaultixCorner.Pill,
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        )
    }
}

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
