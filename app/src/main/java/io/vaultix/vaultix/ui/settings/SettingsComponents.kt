/*
 * Vaultix — app:ui · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 设置页的**分组标题 / 设置项卡片**规格移植自 Bastion（GPL-3.0，Copyright 2025 JoyinJoester）
 * 的 `ui/screens/SettingsComponents.kt`：
 *   - 分组标题 `SettingsSection`：`titleSmall` + **primary** 色 + 内边距 (16, 16, 16, 8)，
 *     分组之间留 8dp；可点（角色 Button）；
 *   - 设置项 `SettingsItem`：`Card` + **20dp 圆角** + `surfaceContainerHigh` 55% 透明底、
 *     行内 `heightIn(min = 72.dp)` + (20, 16) 内边距、图标 28dp 直出（**不套圆形底衬**）、
 *     图标与文字间距 18dp、标题 `bodyLarge` + Medium、副标题 `bodyMedium` + onSurfaceVariant、
 *     可点行右侧给 `ChevronRight`；
 *   - 关态（`enabled = false`）：容器 25% 透明、图标/文字 38% 透明（同上游 `SettingsItemWithSwitch`）。
 * 本文件为独立实现（图标仍以 composable 槽位传入，便于各调用点自定义）。
 *
 * ⚠️ 2026-09-16 **修正上游的两处观感缺陷**（上游规格本身有问题，不该照抄）：
 *   1. 底色 `surfaceContainerHigh.copy(alpha = 0.55f)` —— **同色加透明**。
 *      这在浅色下泛灰、深色下泛脏，且"卡片与背景的关系"全靠一个手调的 alpha 值，
 *      换主题 / 开动态取色就失准（`.ai/conventions/8.4-UI·观感.md`：
 *      容器必须走 Lowest < Low < Base < High 的**色阶**，不能用同色 + alpha 伪装一层）。
 *      ⇒ 改为 `surfaceContainerLow`。
 *   2. **每一行各自是一张卡片**。18 行 = 18 张漂浮的小"药丸"，页面被切成一堆碎片，
 *      读不出"这几行是一组" ⇒ 改为**一组一张卡片**，行间用 [SettingsDivider] 分隔
 *      （M3 设置页的标准形态）。
 *
 * ⚠️ 2026-10-30 **上游还漏了一处，本文件补上**：开关的**触摸目标**。
 *   上游 `SettingsItemWithSwitch` 直接把 `Switch` 放进行尾 —— M3 `Switch` 的命中框
 *   就是它自己画的 52×32dp（`Switch` 不读 `LocalMinimumInteractiveComponentSize`，
 *   包一层 `minimumInteractiveComponentSize()` 也放大不了），而 Material 要求 ≥48dp。
 *   结果是"按在开关上却像按在开关边上"，真机上表现为**按钮点了没反应**。
 *   ⇒ [SwitchWithTouchTarget] 让开关占一个 52×48dp 的格子（视觉仍是 52×32dp 居中）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.settings

import io.vaultix.common.logging.VaultixLog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vaultix.datastore.VaultTimeout
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.DialogOutlinedActionButton
import io.vaultix.vaultix.ui.common.DialogTextButton
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner

/** 设置项最小高度（上游 72dp）。 */
private val SETTINGS_ROW_MIN_HEIGHT = 72.dp

/**
 * 图标（28dp 槽位）与文字之间的间距（上游 18dp）。
 *
 * ⚠️ 写成字面量而不是 `Spacing.*`：18 不在 8dp 标尺上，但它是**上游定稿的视觉重量**，
 *    强行对齐到 16 会让图标贴字、对齐到 20 会让图标离家 —— 两种都是版式变更。
 *    `Spacing` 纪律第 2 条「不在标尺上的值保持字面量」正是为这种情况写的。
 *
 * ⚠️ 更不要写成 `UiSize.InlineIcon`：那是**元件有多大**（18dp 的行内图标），
 *    这里是**两个元素之间留多少**。值相同、语义不同，借用会让下一次调图标尺寸
 *    的人无意间把行内间距一起改掉。
 */
private val SETTINGS_ICON_GAP = 18.dp

/** 行内的水平内边距（上游 20dp）。 */
private val SETTINGS_ROW_PADDING_H = 20.dp

/** 图标槽位尺寸：图标本身多为 24dp，这里给 28dp 的容器（视觉重量对齐上游）。 */
private val SETTINGS_ICON_BOX = 28.dp

/** 组内分隔线的起始缩进：对齐到文字左边缘（行内边距 + 图标槽 + 图标间距）。 */
private val SETTINGS_DIVIDER_INSET =
    SETTINGS_ROW_PADDING_H + SETTINGS_ICON_BOX + SETTINGS_ICON_GAP

/** 关态内容透明度（上游 0.38）。 */
private const val DISABLED_CONTENT_ALPHA = 0.38f

/**
 * 副标题最大行数。
 *
 * 取 2 而不是 1：副标题的价值就在于「说清后果」（见 `.ai/issues/06-界面与交互.md` #128
 * 那批"缺代价说明"的文案），砍到 1 行会把刚补上的信息又截掉。
 * 但也不能不限 —— 不限时长副标题（如 `setting_manual_fill_tile_desc` 有 60+ 字）
 * 在窄屏会撑高整行，让同组卡片里各行高度参差不齐，"一组一行"的分组感被破坏。
 */
private const val SETTINGS_SUBTITLE_MAX_LINES = 2

/**
 * 设置页共用的行 / 分组标题组件。
 *
 * 抽出来是为了让**设置首页**与**二级设置页**（自动填充页）渲染完全一致——
 * 对齐 Bastion「设置 → 自动填充」的嵌套结构，避免两层页面各写一套样式后逐渐漂移。
 */

/** 分组标题（小号主色，左侧缩进；可点）。 */
@Composable
internal fun SettingsGroupTitle(title: String, onClick: (() -> Unit)? = null) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .then(
                    if (onClick != null) {
                        Modifier.clickable(onClick = onClick, role = Role.Button)
                    } else {
                        Modifier
                    },
                )
                .padding(start = Spacing.lg, top = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm),
        )
    }
}

/**
 * 分组标题下的**说明段**（导入导出 / 格式转换等表单型页面共用）。
 *
 * 2026-12-23 统一：此前这几页各自写裸 `Text`，上下边距是 4dp、
 * 紧跟输入控件显得顶得慌。统一成「标题下 8dp、控件前 8dp」的呼吸感，
 * 文案色 / 字号也只在这里维护一处。
 */
@Composable
internal fun SettingsSectionDesc(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = Spacing.lg,
            end = Spacing.lg,
            top = Spacing.xs,
            bottom = Spacing.sm,
        ),
    )
}

/**
 * 单行设置项（Bastion `SettingsItem` 规格）。
 *
 * @param trailing 右侧控件（Switch / 值文本等）；为空且 [onClick] 非空时右侧给箭头。
 * @param enabled false = 关态（文字与图标变淡，且不响应点击）。
 *
 * ⚠️ 本组件**只是行**，不再自带卡片外壳：请把它放进 [SettingsGroupCard]，
 * 相邻两行之间插 [SettingsDivider]（见 [SettingsGroupCard] 的取舍说明）。
 *
 * ⚠️ 2026-09-26 删除了 `showSubtitle` 参数：它自引入起**全项目无任何调用点传值**
 * （默认 `true`，各行都走这条默认路径），属冗余 API。删掉后本函数参数由 8 降到 7，
 * 顺带消掉一处既存的 `LongParameterList` 违例（detekt 阈值 8 是「参数个数 ≥ 8 即报」，
 * 即**实际上限是 7 个**，不是 8 个 —— 详见 `.ai/ISSUES.md` #130 的勘误）。
 * 真要"整行不显示副标题"时，传 `subtitle = null` 即可，语义比布尔开关更直接。
 */
@Composable
internal fun SettingsRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    titleColor: Color? = null,
    /** 副标题最大行数（默认 2；库列表这类右槽挤的行可传 1 防「已同 / 步」断词）。 */
    subtitleMaxLines: Int = SETTINGS_SUBTITLE_MAX_LINES,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SETTINGS_ROW_MIN_HEIGHT)
            // ⚠️ `clickable` 必须排在 `padding` **之前**：否则水波纹只覆盖内边距以内的
            // 那一小块，整行看上去"只有中间能点"（改成分组卡片后这一点尤其明显——
            // 点击热区小了，会让相邻行的边界变得可疑）。
            .then(
                if (onClick != null && enabled) {
                    Modifier.clickable(onClick = onClick, role = Role.Button)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = SETTINGS_ROW_PADDING_H, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 图标直出（不套圆形底衬）：主色由 LocalContentColor 供给，
        // 调用点传 `Icon(vector, contentDescription = null)` 即自动上主色。
        //
        // ★ 2026-11-08：图标**顶对齐到标题行**，不再随整行居中。
        //   真机对比：副标题一行的行（密码库管理）与副标题两行的行（防截屏）
        //   并排时，居中会让图标在两行之间上下跳 —— 同一列图标看起来"没对齐"。
        //   M3 的多行 list item 也是让 leading 元素对齐 primary text，而不是整行居中。
        //   ⚠️ `CompositionLocalProvider` 不是 RowScope，必须把 Box 放在它**外面**
        //   才能用 `Modifier.align`；反过来会编译不过。
        Box(
            modifier = Modifier
                .size(SETTINGS_ICON_BOX)
                .align(Alignment.Top),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.primary.copy(
                    alpha = if (enabled) 1f else DISABLED_CONTENT_ALPHA,
                ),
            ) {
                icon()
            }
        }

        Spacer(Modifier.width(SETTINGS_ICON_GAP))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = titleColor ?: LocalContentColor.current.copy(
                    alpha = if (enabled) 1f else DISABLED_CONTENT_ALPHA,
                ),
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = subtitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                        alpha = if (enabled) 1f else DISABLED_CONTENT_ALPHA,
                    ),
                )
            }
        }

        if (trailing != null) {
            trailing()
        } else if (onClick != null) {
            Spacer(Modifier.width(Spacing.sm))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 一组的**整张卡片**：组内各行同处一张 `surfaceContainerLow` 卡片，行间用 [SettingsDivider] 分隔。
 *
 * 这是本轮（2026-09-16）观感改造的核心，理由见文件头的「修正上游的两处观感缺陷」。
 * 简言之：一组一张卡 = 分组边界一眼可见；一行一张卡 = 满屏碎片。
 */
@Composable
internal fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        shape = VaultixCorner.Panel,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Spacing.xs),
            content = content,
        )
    }
}

/** 组内相邻两行之间的分隔线（起点缩进到文字左边缘，与文字列对齐）。 */
@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = SETTINGS_DIVIDER_INSET),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
}

/**
 * 设置页的布尔开关：**数据未到达时不猜状态**。
 *
 * ## 为什么不能写 `value ?: false`
 *
 * `null` 的语义是「偏好还没从磁盘读出来」（`.ai/ISSUES.md` #84「三种空」），
 * 而 `false` 是一个**确定的答案**。把前者渲染成后者，就是拿假答案冒充事实 ——
 * 2026-09-16 真机报告：冷启动后**快速**进设置页，「动态取色」开关先从「关」
 * 跳到「开」，看上去像在闪烁。
 *
 * ⚠️ 反过来的写法（`?: true`）同样错，只是把方向倒过来 —— 那正是 2026-09-14
 * 「防截屏先开后关」的成因。**两个方向都试过了，都错**：问题不在于默认值该取什么，
 * 而在于**不该在不知道的时候给答案**。
 *
 * ⇒ **不认识就什么都不说**：用同尺寸占位撑住布局，开关等数据到了再出现。
 *   「短暂没有」比「短暂错」诚实。
 *
 * ## 占位为什么也要可点（2026-09-26 修正）
 *
 * 原实现占位是一个纯 [Spacer]，**不可点**。这造成一个讨厌的交互断层：数据没到的那
 * 几百毫秒里，用户手指已经落在开关位置上，点击却被吞掉 —— 于是在用户看来，
 * 「这个开关按了没反应（有时）」。这比"开关晚出现一会儿"更难理解。
 *
 * 修正为：占位期依然接收点击，语义是**「打开」**（`onCheckedChange(true)`）。
 *
 * ### 为什么是「打开」而不是「取反」
 *
 * 因为 `value == null` 时**根本没有"当前值"可以取反** —— 取反需要先知道现在是开还是关，
 * 而那正是此刻不知道的东西。硬要"取反"，只能拿上一次会话的旧值来猜，等于把
 * 一个未定状态偷偷替换成一个可能过期的确定值，又回到了本篇开头反对的老路。
 *
 * 而「打开」在**所有**情形下都是安全的：
 * - 若该偏好本来就是开 → 点一下传 `true`，是幂等的，最终仍是开；
 * - 若本来就是关 → 点一下传 `true`，正是用户"我要打开它"的意图。
 *
 * 反方向的「关闭」则不安全：对本来就是开的偏好，用户看到空占位、点一下，结果偏好被
 * 关掉了，而他从头到尾没见过"开"的样子 —— 这是"我什么时候关的？"的来源。
 *
 * ⚠️ 已知代价：用户想关掉一个"本来是开"的开关，且恰好在 `null` 窗口内点击 ——
 * 那一下会变成"确认打开"而非关闭，他需要再点一次。这个窗口是**订阅建立的那一瞬**
 * （DataStore 首次 emit 极快），比"点击石沉大海"罕见得多，且用户再点一次即可纠正。
 *
 * ### 触摸目标（2026-10-30）
 *
 * [Switch] 自带 `Role.Switch` 语义，但**不带** Material 的 48dp 最小触摸尺寸 ——
 * 它的命中框就是自己画的 52×32dp。所以本函数统一套 [SwitchWithTouchTarget]，
 * 调用点（含 [io.vaultix.vaultix.ui.items.DisplayOptionsSheet]）不需要各自处理。
 */
@Composable
internal fun SettingsSwitch(
    value: Boolean?,
    onCheckedChange: (Boolean) -> Unit,
    /**
     * 能力不可用时的**关态**（#285：动态取色在 Android 12 以下无效）。
     *
     * ⚠️ 与 [SettingsRow.enabled] 是两件事：那只让图标 / 文字变淡，管不到 `trailing`
     *    槽里的开关 —— 不给本参数传 `false`，低版本用户照样能拨动那个开关，
     *    却什么都不会发生（静默降级，见 DisplaySection 的 #285 段）。
     * ⚠️ 关态下**占位也不接收点击**：否则「数据未到达 + 能力不可用」时点一下仍会
     *    写偏好，等于绕过禁用。`enabled = true` 时三态行为与 #84 定稿完全一致。
     */
    enabled: Boolean = true,
) {
    // ★ 2026-10-30：热区 48dp 外壳内置在这里（三态共用），调用点无需关心。
    SwitchWithTouchTarget {
        if (value != null) {
            Switch(checked = value, onCheckedChange = onCheckedChange, enabled = enabled)
        } else {
            // 占位：尺寸对齐 M3 Switch 的视觉（track 52×32dp），避免数据到达时整行跳动。
            // 刻意**不用禁用态开关** —— 那个会被读成「关」，正是要避免的那个假答案。
            // 点击仍然接收（见上方 KDoc）：语义固定为「打开」，避免"按了没反应"。
            Box(
                modifier = Modifier
                    .size(SWITCH_VISUAL_WIDTH, SWITCH_VISUAL_HEIGHT)
                    .then(if (enabled) Modifier.clickable { onCheckedChange(true) } else Modifier),
            )
        }
    }
}

/**
 * M3 `Switch` 的视觉尺寸（track 大小）。占位用它撑住布局，避免数据到达时跳动。
 *
 * ⚠️ `internal` 而不是 private：`QuickUnlockDialogs.CapabilityToggle` 也要用同尺寸占位
 * （两处尺寸一旦分叉，同一页上"数据没到时"与"数据到了"的行高就不再一致）。
 */
internal val SWITCH_VISUAL_WIDTH = 52.dp
internal val SWITCH_VISUAL_HEIGHT = 32.dp

/**
 * 开关的**触摸目标下限**（2026-10-30，修「保持不锁的按钮无法点击」）。
 *
 * ## 症状与根因
 *
 * 真机（1256px 宽 ≈ 393dp，xhdpi 系）上拇指按在开关**区域**里，开关纹丝不动。
 * M3 `Switch` 画出来只有 **52×32dp**、thumb 更小（≈20dp），而它的 `toggleable`
 * **命中框就是这 52×32dp 本身** —— Material 要求触摸目标 ≥48dp，M3 `Switch`
 * **自己不补**这层：`minimumInteractiveComponentSize` 只有 `Checkbox` /
 * `RadioButton` / `Slider` 这类在**自己的实现里**读 `LocalMinimumInteractiveComponentSize`
 * 的组件才吃得到；`Switch` 没读，所以把它包一层 `minimumInteractiveComponentSize()`
 * **不会有任何效果**（第一版曾这么写，属于"看着对、实际没生效"，别再犯）。
 * 32dp 高意味着拇指上下各差 8dp 就落空，"按在开关上"变成"按在开关边上"。
 *
 * ## 做法：命中框只扩**纵向**，扩出去的部分由父级让出来
 *
 * 设置行内可用高度 = `SETTINGS_ROW_MIN_HEIGHT`(72) − 2×`Spacing.md`(12) = **48dp**，
 * 正好等于触摸目标下限。于是外壳**按 52×48dp 布局**、`Switch` 照旧 52×32dp
 * 居中画在里面 ⇒ 视觉零变化，命中框从 52×32 变成 52×48（上下各多 8dp，全落在行内边距里，
 * 不会顶到相邻行）。
 *
 * ## 唯一安全的上限是 `LocalMinimumInteractiveComponentSize`（＝48dp）
 *
 * 这不是拍脑袋定的：M3 的 `Checkbox` / `RadioButton` / `Slider` 都用
 * "`toggleable` + 0 尺寸子节点 + `minimumInteractiveComponentSize`" 这一手，
 * 理由写在 Compose 的 `InteractiveComponentSize.kt` 里 —— **比这更大的可点区域会
 * 抢到相邻组件本该收到的手势**。于是这里把高度**封顶在 48dp**、宽度沿用 track 的 52dp：
 * 大得能稳稳按中，又不至于顶到上一行/下一行。
 *
 * ## 为什么不做成"整行可点"
 *
 * 会点的用户有一半是想读那行字，整行可点意味着"点哪都改设置"—— 对
 * 「保持不锁」这种改的是锁行为的开关，误触代价太高。行内只留开关一处热区，
 * 但把它做大到拇指能稳稳命中。
 */
private val SWITCH_TOUCH_TARGET_MIN = 48.dp

/**
 * 把任意开关内容包进 **52×48dp** 的触摸外壳（见 [SWITCH_TOUCH_TARGET_MIN]）。
 *
 * `SettingsSwitch`、`QuickUnlockDialogs.CapabilityToggle` 的"未知 / 开 / 关"三条分支
 * 都走这一层 ⇒ 同一页上所有开关的热区、行高、垂直居中完全一致
 * （数据到达前后不会出现"忽然变得好点了"）。
 *
 * ## 高度：行高够就给 48dp，不够就退到「当前行高」并打出告警
 *
 * 设置行（[SettingsRow]）高 72dp、垂直内边距 12dp，装下 48dp 绰绰有余。
 * 但同一组件也被 [io.vaultix.vaultix.ui.items.DisplayOptionsSheet] 那种矮行
 * （`Spacing.sm` 内边距，内容高约 34dp）复用 —— 在那里强行要 48dp 会把行撑高、观感变形。
 * 所以用 `BoxWithConstraints` 量一次：够就 48dp（合规），不够就按行高封顶 + `Log.w`。
 * 这条告警是**给下一个人看的**：他会知道那一处不是漏改，而是受行高制约。
 *
 * ⚠️ 也别把外壳做成"可点的放大区"（`Box.clickable { 再调一次 onCheckedChange }`）：
 * 一次点击会依次落到内层 `Switch` 和外层 `Box` 上，**切换两次** ⇒ 状态弹回原样，
 * 用户看到的同样是"点了没反应"（正是本 bug 的伪装形态）。要放大热区，只能让
 * `Switch` 自己占更大的布局格子 —— 也就是这里 48dp 高的外壳。
 */
@Composable
internal fun SwitchWithTouchTarget(content: @Composable () -> Unit) {
    BoxWithConstraints(
        modifier = Modifier.width(SWITCH_VISUAL_WIDTH),
        contentAlignment = Alignment.Center,
    ) {
        // `maxHeight` 来自父级给的约束：
        //   - 设置行里是 `heightIn(min = 72dp)` 的 Row，行内高度 48dp ⇒ 拿到 48dp；
        //   - 矮行里是 WrapContent ⇒ 拿到该行的实际内容高度（Switch 自身的 32dp）。
        val constrainedByParent = maxHeight < SWITCH_TOUCH_TARGET_MIN
        if (constrainedByParent) {
            // ⚠️ 这条是**开发期路标**，不是运行期报错：只在"调用点行高确实不够"时出现，
            //   而且只该出现在上面 KDoc 点名的矮行里。自己新加开关时看到它，
            //   意味着那行的上下 padding 给少了（而不是这个组件写错了）。
            //
            // ⚠️ 只在该行的**第一次**组合时报，不能每帧报：`BoxWithConstraints`
            //   在尺寸变化时会重组，一次滚动就能刷出几百行同样的话，日志反而不可读。
            //   这里借 `remember` 记住"这棵子树报过了"——主线程组合阶段串行执行，
            //   不需要额外同步。
            val reported = remember { mutableStateOf(false) }
            if (!reported.value) {
                reported.value = true
                VaultixLog.w(TAG) {
                    "开关热区只有 $maxHeight，低于 Material 的 $SWITCH_TOUCH_TARGET_MIN：" +
                        "行内边距太小，装不下 48dp。请检查该行的上下 padding。"
                }
            }
        }
        val targetHeight = if (constrainedByParent) maxHeight else SWITCH_TOUCH_TARGET_MIN
        Box(
            modifier = Modifier
                .width(SWITCH_VISUAL_WIDTH)
                .height(targetHeight),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/** 开关热区告警的日志 tag（见 [SwitchWithTouchTarget]）。 */
private const val TAG = "SettingsSwitch"

/**
 * 对话框里的单选列表行（自动锁定档位 / 剪贴板清除时长 / 主题模式共用）。
 *
 * ★ 2026-09-30 批次 C 从 `SettingsScreen.kt` 的 private 提升到这里：
 * 「自动锁定」随 D3 迁入库管理页（`VaultManagementScreen`）后，它有了**两个**消费方，
 * private 只能复制粘贴 —— 复制 UI 行是观感漂移的起点。
 */
@Composable
internal fun SingleChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            // ★ 2026-10-19：整行可点，但语义得自己补。
            //   ① `Role.RadioButton`：读屏才会把它归入「一组单选」，而不是普通按钮。
            //   ② `mergeDescendants = true`：把行内 `RadioButton` 与 `Text` 合并成**一个**
            //      焦点。不合并时焦点会落在两个节点上 —— 先读到"未选中，单选按钮"，
            //      再滑一下才读到"15 分钟"，一行要划两次，且两处状态可能不同步。
            .semantics(mergeDescendants = true) { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(vertical = UiSize.HairGap),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = Spacing.xs),
        )
    }
}

/**
 * 自动锁定档位表与文案换算常量。
 *
 * 档位对齐 Bitwarden `VaultTimeout`：立即 / 1 / 5 / 15 / 30 / 60 / 240 分钟 /
 * 重启时 / 从不（+ 自定义）。旧的 10 / 300 / 1440 三个非标准档位已从候选中移除——
 * 存量用户设置若落在这些值上，迁移时保留为 [VaultTimeout.Custom]，**不会丢失**
 * （见 `VaultTimeout.fromLegacyMinutes`）。
 *
 * ★ 2026-09-30 批次 C 从 `SettingsScreen.kt` 的 private 提升到这里：
 * `vaultTimeoutLabel` 随自动锁定迁入库管理页，但 `MS_PER_SECOND` 仍被
 * 设置首页的剪贴板文案用到 —— 两边都要用，就不是任何一页的私产。
 */
@Suppress("MagicNumber")
internal object AutoLockPresets {
    /**
     * 单选候选（顺序即 UI 顺序）。
     *
     * ★ 2026-11-05 用户反馈「从不怎么放到最下面了」：**「从不」提到第一位**。
     *   它回答的是「要不要自动锁定」这个第一层决策，不是"空闲多久"序列的末端；
     *   放在十个档位之后，还得先滚到底才看得见，而它恰恰是唯一有安全后果的选项。
     *   ⇒ 提到最前，用一张 errorContainer 风险卡与下面的时长档位在视觉上分开。
     *   其余档位仍按「从严到松」排列（照 Bitwarden 菜单）。
     */
    val VALUES: List<VaultTimeout> = listOf(
        VaultTimeout.Never,
        VaultTimeout.Immediately,
        VaultTimeout.OneMinute,
        VaultTimeout.FiveMinutes,
        VaultTimeout.FifteenMinutes,
        VaultTimeout.ThirtyMinutes,
        VaultTimeout.OneHour,
        VaultTimeout.FourHours,
        VaultTimeout.OnSystemLock,
        VaultTimeout.OnAppRestart,
    )

    const val MINUTES_PER_HOUR = 60
    const val MINUTES_PER_DAY = 1440
    const val MS_PER_SECOND = 1000

    /** 自定义分钟数输入上限。 */
    const val MAX_CUSTOM_MINUTES = 100_000

    /** 自定义输入框位数上限。 */
    const val CUSTOM_MINUTES_DIGITS = 6
}

/**
 * 自动锁定档位 → 文案。
 *
 * `when` 作用于 sealed class（穷尽分支，漏档编译器会报错），取代旧的裸 Int `when`
 * （后者漏一个档位只会在运行时静默落到 else）。
 *
 * ★ 2026-09-30 起两页共用（设置页的**全局**档位行 + 库管理页的**每库**档位），
 * 故从 `VaultManagementScreen`/`SettingsScreen` 的 private 提升到这里。
 */
@Composable
internal fun vaultTimeoutLabel(timeout: VaultTimeout): String = when (timeout) {
    VaultTimeout.Never -> stringResource(R.string.auto_lock_never)
    VaultTimeout.Immediately -> stringResource(R.string.auto_lock_immediately)
    VaultTimeout.OnAppRestart -> stringResource(R.string.auto_lock_on_restart)
    VaultTimeout.OnSystemLock -> stringResource(R.string.auto_lock_on_system_lock)
    VaultTimeout.OneMinute,
    VaultTimeout.FiveMinutes,
    VaultTimeout.FifteenMinutes,
    VaultTimeout.ThirtyMinutes ->
        // 这几个预设档位的 minutes 恒非空（各自 override 为非空 Int）；
        // 组合分支不做智能转换，故显式 requireNotNull 断言该不变量。
        stringResource(
            R.string.auto_lock_minutes_fmt,
            requireNotNull(timeout.vaultTimeoutInMinutes),
        )
    VaultTimeout.OneHour,
    VaultTimeout.FourHours ->
        stringResource(
            R.string.auto_lock_hour_fmt,
            requireNotNull(timeout.vaultTimeoutInMinutes) / AutoLockPresets.MINUTES_PER_HOUR,
        )
    is VaultTimeout.Custom -> when (customTimeoutUnit(timeout.vaultTimeoutInMinutes)) {
        AutoLockUnit.DAY ->
            stringResource(
                R.string.auto_lock_day_fmt,
                timeout.vaultTimeoutInMinutes / AutoLockPresets.MINUTES_PER_DAY,
            )
        AutoLockUnit.HOUR ->
            stringResource(
                R.string.auto_lock_hour_fmt,
                timeout.vaultTimeoutInMinutes / AutoLockPresets.MINUTES_PER_HOUR,
            )
        AutoLockUnit.MINUTE ->
            stringResource(R.string.auto_lock_minutes_fmt, timeout.vaultTimeoutInMinutes)
    }
}

/**
 * 自定义自动锁定分钟数该显示的**单位**（抽成纯函数供 JVM 单测钉住分支顺序）。
 *
 * 为什么值得抽：`vaultTimeoutLabel` 是 Composable，真机之外跑不了；而「该显示天还是小时」
 * 是一个**纯整数判定**，把判定权交给它，测试就能在不起 Compose 的情况下穷举边界。
 */
internal enum class AutoLockUnit { MINUTE, HOUR, DAY }

/**
 * 分钟数 → 显示单位。判据顺序是本体（见 [AutoLockUnit] 调用点）。
 *
 * ★ #300（2026-11-17）：**「天」必须在「小时」之前判**。
 *   1440 = 24 × 60，任何整天的分钟数必然也是整小时 —— 若先判小时，
 *   [AutoLockPresets.MINUTES_PER_DAY] 那一档永远不可达：`auto_lock_day_fmt` 是死资源，
 *   用户自定义 1440 分钟（1 天）会显示「24 小时」、2880 显示「48 小时」。
 *   这与 #297「成功不含证据」同族：写法看着覆盖到了，运行期却走不到。
 *
 * @param minutes 自定义分钟数，须为正（[VaultTimeout.Custom] 的 init 已保证）。
 */
internal fun customTimeoutUnit(minutes: Int): AutoLockUnit = when {
    minutes % AutoLockPresets.MINUTES_PER_DAY == 0 -> AutoLockUnit.DAY
    minutes % AutoLockPresets.MINUTES_PER_HOUR == 0 -> AutoLockUnit.HOUR
    else -> AutoLockUnit.MINUTE
}

/**
 * 自动锁定档位对话框（设置首页「自动锁定」行）。
 *
 * 档位集合对齐 Bitwarden `VaultTimeout`（立即 / 1 / 5 / 15 / 30 / 60 / 240 分钟 /
 * **系统锁屏时** / 重启 App 时 / 从不 / 自定义）。
 *
 * ⚠️ 「系统锁屏时」是 2026-10-30 补的（上游 2025.11.0 新增）。它与「重启 App 时」
 * 是**两个不同的触发点**，不可互相替代：锁屏但没被杀进程 → 只有前者会锁；
 * 被杀进程但没锁过屏 → 只有后者会锁。用户上一轮那句「清掉后台**或者**锁屏后
 * 要指纹」，在 Bitwarden 里就是这两档的组合。
 *
 * ⚠️ 2026-09-30 晚：**「跟随全局设置（X）」那一项已删**。它原本是给"每库覆盖"用的
 * （选它 = 删掉该库的覆盖键），而用户把逐库入口整个拿掉了（⋮ 里的「自动锁定」）
 * —— 没有第二个调用点需要它，留着就是一条**永不执行的死分支**。
 * 现在这个对话框只有一个语义：**设置所有库共用的那一档**。
 */
private val AUTO_LOCK_DIALOG_MAX_HEIGHT = 420.dp
private val CHOICE_CARD_MIN_HEIGHT = 44.dp
private val CHOICE_CHECK_ICON_SIZE = 16.dp

private val TIMED_TIMEOUT_OPTIONS: List<VaultTimeout> = listOf(
    VaultTimeout.Immediately,
    VaultTimeout.OneMinute,
    VaultTimeout.FiveMinutes,
    VaultTimeout.FifteenMinutes,
    VaultTimeout.ThirtyMinutes,
    VaultTimeout.OneHour,
    VaultTimeout.FourHours,
)

private val CONDITION_TIMEOUT_OPTIONS: List<VaultTimeout> = listOf(
    VaultTimeout.OnSystemLock,
    VaultTimeout.OnAppRestart,
)

/**
 * 「自动锁定」选择对话框（2026-12-27 重做布局）。
 *
 * 观感与可用性改进（针对用户真机截图反馈「显得很多、很简陋、底部按钮被挤出屏幕」）：
 * - 时长档改为**两列紧凑选择卡**（7 档只占 4 行而非 7 行长单选），特殊时机与自定义放下方独立分组；
 * - 「从不」下的「进入 App 时仍需验证」开关卡直接挂在 Never 选项下方，未选 Never 时置灰不藏位置；
 * - 提示卡只针对当前选中项显示，且不再用整块刺眼红底；列表 `heightIn(max)` 排在 `verticalScroll` 前，
 *   保证小屏或系统字号放大时底部动作按钮始终完整可见。
 */
@Composable
internal fun AutoLockDialog(
    current: VaultTimeout,
    onSelect: (VaultTimeout) -> Unit,
    onDismiss: () -> Unit,
    viewGateEnabled: Boolean? = null,
    onViewGateChange: (Boolean) -> Unit = {},
) {
    var customOpen by rememberSaveable { mutableStateOf(false) }
    var customText by rememberSaveable { mutableStateOf("") }
    var customInvalid by rememberSaveable { mutableStateOf(false) }

    if (customOpen) {
        AlertDialog(
            onDismissRequest = {
                customOpen = false
                customInvalid = false
            },
            title = { Text(stringResource(R.string.auto_lock_custom_title)) },
            text = {
                OutlinedTextField(
                    value = customText,
                    onValueChange = {
                        customText = it.filter { c -> c.isDigit() }
                            .take(AutoLockPresets.CUSTOM_MINUTES_DIGITS)
                        customInvalid = false
                    },
                    isError = customInvalid,
                    supportingText = if (customInvalid) {
                        { Text(stringResource(R.string.auto_lock_custom_invalid)) }
                    } else {
                        null
                    },
                )
            },
            confirmButton = {
                DialogOutlinedActionButton(
                    text = stringResource(R.string.action_save),
                    onClick = {
                        val value = customText.toIntOrNull()
                        if (value == null || value < 1 ||
                            value > AutoLockPresets.MAX_CUSTOM_MINUTES
                        ) {
                            customInvalid = true
                        } else {
                            customOpen = false
                            onSelect(VaultTimeout.Custom(value))
                        }
                    },
                )
            },
            dismissButton = {
                DialogOutlinedActionButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { customOpen = false; customInvalid = false },
                )
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.setting_auto_lock)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = AUTO_LOCK_DIALOG_MAX_HEIGHT)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                SingleChoiceRow(
                    label = vaultTimeoutLabel(VaultTimeout.Never),
                    selected = current == VaultTimeout.Never,
                    onClick = { onSelect(VaultTimeout.Never) },
                )
                NeverViewGateCard(
                    currentIsNever = current == VaultTimeout.Never,
                    viewGateEnabled = viewGateEnabled,
                    onViewGateChange = onViewGateChange,
                )
                if (current == VaultTimeout.Never) {
                    AutoLockHintCard(
                        text = stringResource(R.string.auto_lock_never_warning),
                        warning = false,
                    )
                }

                TimeoutGroupLabel(text = stringResource(R.string.auto_lock_group_timed))
                TimeoutChoiceGrid(
                    items = TIMED_TIMEOUT_OPTIONS.map { timeout ->
                        TimeoutChoiceItem(
                            label = timeoutCardLabel(timeout),
                            selected = timeout == current,
                            onClick = { onSelect(timeout) },
                        )
                    },
                )

                TimeoutGroupLabel(text = stringResource(R.string.auto_lock_group_condition))
                TimeoutChoiceGrid(
                    items = CONDITION_TIMEOUT_OPTIONS.map { timeout ->
                        TimeoutChoiceItem(
                            label = timeoutCardLabel(timeout),
                            selected = timeout == current,
                            onClick = { onSelect(timeout) },
                        )
                    } + TimeoutChoiceItem(
                        label = if (current is VaultTimeout.Custom) {
                            vaultTimeoutLabel(current)
                        } else {
                            stringResource(R.string.auto_lock_custom)
                        },
                        selected = current is VaultTimeout.Custom,
                        onClick = { customOpen = true },
                    ),
                )
                if (current == VaultTimeout.OnSystemLock) {
                    Text(
                        text = stringResource(R.string.auto_lock_on_system_lock_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        // 「从不」保持弹窗方便操作开关，底部按钮随之显示「完成」；其余档位即选即关，退出按钮保持有边框（#282）。
        confirmButton = {
            DialogOutlinedActionButton(
                text = stringResource(
                    if (current == VaultTimeout.Never) R.string.action_done else R.string.action_cancel,
                ),
                onClick = onDismiss,
            )
        },
    )
}

/** 选择卡格子的纯展示描述。 */
private class TimeoutChoiceItem(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

@Composable
private fun TimeoutGroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = Spacing.xs),
    )
}

@Composable
private fun NeverViewGateCard(
    currentIsNever: Boolean,
    viewGateEnabled: Boolean?,
    onViewGateChange: (Boolean) -> Unit,
) {
    val enabled = currentIsNever && viewGateEnabled != null
    Surface(
        shape = VaultixCorner.Small,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = CHOICE_CARD_MIN_HEIGHT)
                .clickable(enabled = enabled) { onViewGateChange(viewGateEnabled != true) }
                .padding(start = Spacing.md, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.xs),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.auto_view_gate_title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Text(
                    text = stringResource(R.string.auto_view_gate_desc_short),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SettingsSwitch(
                value = viewGateEnabled,
                onCheckedChange = onViewGateChange,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun TimeoutChoiceGrid(items: List<TimeoutChoiceItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        items.chunked(2).forEach { pair ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier = Modifier.fillMaxWidth(),
            ) {
                pair.forEach { item ->
                    TimeoutChoiceCard(
                        label = item.label,
                        selected = item.selected,
                        onClick = item.onClick,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun timeoutCardLabel(timeout: VaultTimeout): String = if (timeout == VaultTimeout.Immediately) {
    stringResource(R.string.auto_lock_immediately_compact)
} else {
    vaultTimeoutLabel(timeout)
}

@Composable
private fun TimeoutChoiceCard(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = VaultixCorner.Small,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = modifier
            .heightIn(min = CHOICE_CARD_MIN_HEIGHT)
            .semantics(mergeDescendants = true) { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(CHOICE_CHECK_ICON_SIZE),
                )
            }
        }
    }
}

/**
 * 档位说明卡：风险提示用 `errorContainer`，普通说明用 `surfaceContainerLow`。
 *
 * 两种底都是 M3 的容器色阶，相对对话框面板（surfaceContainerHigh）**换档**而不是
 * 同色叠 alpha（8.4）；圆角取 [VaultixCorner.Panel]，与设置页分组卡同一规格。
 * 左缩进 24dp 加上 text 槽自带的 24dp，卡片左缘正好对齐单选行的文字。
 */
@Composable
private fun AutoLockHintCard(text: String, warning: Boolean) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.xl, bottom = Spacing.sm),
        shape = VaultixCorner.Panel,
        colors = CardDefaults.cardColors(
            containerColor = if (warning) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (warning) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
        )
    }
}

/**
 * 「点了一下设置、弹出来一整段说明」的统一外壳（2026-11-06 归纳）。
 *
 * 此前「关于 → 开源许可」与「自动填充 → 手动填充磁贴」各写了一个
 * `AlertDialog(text = { Text(长文案) })`：M3 的 `AlertDialog.text` 槽**自身不滚动**
 * （本仓已踩过两次，见 `AutoLockDialog` 与 `UpdateNotesBox` 的注释），小屏或 2.0x
 * 字号下尾部会被直接裁掉；两处的字号、行色、按钮文案也各自为政。
 *
 * 统一口径：限高 + 自带滚动、正文 `bodyMedium` / `onSurfaceVariant`、
 * 单一「关闭」动作（这里没有可取消的操作，见 `UpdateCheckDialog` 的定稿说明）。
 *
 * ⚠️ `heightIn(max)` 必须排在 `verticalScroll` **之前**：反过来滚动容器会拿到
 *    无界高度约束，measure 阶段直接抛异常（`UpdateNotesBox` 的同一条教训）。
 */
@Composable
internal fun LongTextInfoDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = INFO_DIALOG_MAX_HEIGHT)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        // 纯展示：没有可确认的操作 ⇒ 低强调 TextButton + 「关闭」（见 DialogShell 口径）。
        confirmButton = {
            DialogTextButton(
                text = stringResource(R.string.action_close),
                onClick = onDismiss,
            )
        },
    )
}

/** 长说明弹框的正文上界：与开发者日志弹框的 320.dp 同档。 */
private val INFO_DIALOG_MAX_HEIGHT = 320.dp
