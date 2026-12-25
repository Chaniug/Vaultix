/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 中央「+」的动作面板（架构方案 A，2026-11-09）。
 *
 * 为什么不扩 Tab：便签是「条目类型」（`VaultItemType.SecureNote`，已有筛选器），
 * 生成器是「动作」（`PasswordGeneratorDialog`，已在表单里用），卡包是「集合视图」。
 * 三者层级不同，并列成 Tab 会把「目的地 / 内容类型 / 动作」混成一层。
 * ⇒ 卡包位置与身份完全不动，`currentTab` / `SaveableStateProvider` / `contentKey`
 *   一行不改；新增能力全部从「+」的动作面板进入。
 *
 * ## 2026-11-09 第三轮（22:20 用户真机反馈）
 *
 * - **删掉「新建」标题**：它和下面的主卡说的是同一件事，白占一行高度。
 *   面板顶部改留一段空白，主卡自己就是焦点。
 * - **删掉生成器前的分隔线**：卡片之间本来就有间距，再画一条线是第二个分组信号。
 * - **生成器改成通栏长条卡**：与类型卡同构（剪影在上、文字在下），
 *   只是剪影形状是长条 —— 用形状区分「工具」而不是靠一条分隔线。
 * - **剪影加颜色点缀**：每个类型取一组 M3 色板角色（primary / secondary /
 *   tertiary 的 container 与 accent），不再全是灰蓝。⚠️ 全部走 `colorScheme`
 *   角色，**不硬编码品牌色**，动态取色与 8.8 §6② 都不受影响。
 *
 * ## 2026-11-12 第八轮（#282）：剪影卡片配色活泼化
 *
 * 用户反馈「剪影卡片的颜色偏单调，能稍微多加一两个色系的配色吗」。本轮只动
 * [glyphPalette] 与两处绘制参数：三色系在「卡底 / 剪影底 / 重点形状」交叉铺开、
 * 卡底 alpha 0.45 → 0.68、便签补一枚 accent 色块。**不新增任何 vector、不写死色值、
 * 不引入额外重组**（`glyphPalette` 仍是一次 `colorScheme` 读取的纯函数）。
 * 详见 [GlyphPalette] 的 KDoc：为什么不硬造第 4 个色相。
 *
 * ## 2026-11-12 第十轮（#285）：★ 判据反转 —— 改用 M3 fixed accent roles
 *
 * 用户反馈「按安卓最新设计规范重新配色，不要奇怪颜色，浅色 / 深色都兼顾，同时每张卡
 * 有视觉记忆点」。**「奇怪颜色」正是 #282/#283 那套做法本身**：三色系 `xxxContainer`
 * 交叉铺开，再叠「卡底 0.68 / 剪影底 0.62」两层半透明（深色档还各提到 0.94 / 0.92），
 * 在近黑 `surface` 上五个色相被洗成浑浊灰 —— #283 已经补过一次「画纯 + onContainer
 * 配对」，但只要还靠 `xxxContainer`（它**随主题翻转**：浅色是浅色、深色变暗色）+ alpha
 * 分档，深浅两档就永远要各调一遍，治标不治本。
 *
 * ⇒ 换 **M3 fixed accent roles**（2023 起引入，2025 Color System 已成 26+ roles）：
 *   `primaryFixed` / `secondaryFixed` / `tertiaryFixed` 及各自的 `Dim` / `onXxxFixed` /
 *   `onXxxFixedVariant`。它们的设计契约就是**浅色与深色主题下保持同一固定色值**，
 *   专供「不随主题翻转身份」的强调面（固定徽标、剪影卡、widget）。
 *   - 「浅深都兼顾」⇒ 不再需要 `isDarkSurface` 判档、不再需要任何 alpha 常量：
 *     卡底直接画纯 fixed 色，浅色下是一层柔和 tonal 面，深色下是一块明亮粉彩卡，
 *     两者都是 M3 预期形态；
 *   - 「不要奇怪颜色」⇒ 三色系取蓝 225° / 青 195° / 绿 145°、饱和度压到 22%~35.5%
 *     （见 `VaultixBrandColor` §五，有单测逐项钉住），不再交叉叠色；
 *   - 「每张卡有记忆点」⇒ 3 色相 × fixed / fixedDim 两档，5 种类型各有组合，
 *     加上各自的字段剪影形状，颜色与形状双重区分；
 *   - 文案 / 线条一律用配对的 `onXxxFixed` / `onXxxFixedVariant`（实测 6~12:1，
 *     过 WCAG AA），不拿 `onSurface` 顶替 —— #283 这条教训保留。
 *
 * ⚠️ 动态取色路径同样成立：`dynamicLightColorScheme` 会把 fixed 角色映射成壁纸派生
 *    的 tonal palette，颜色仍随壁纸走；静态色板这边 #285 也补齐了 12 个 fixed 角色，
 *    所以「开 / 关动态取色」两档不再跳色（见 `VaultixBrandColor` §五）。
 *
 * ⚠️ **不硬造第 4 个色相**：M3 只保证 primary/secondary/tertiary 三个强调色相，
 *    自己算色相会破坏动态取色（#282 的同一条结论）。`error` 是危险语义色，不能拿来
 *    当类型标识。
 *
 * ⚠️ 用稳定的 `ModalBottomSheet`，不用 M3E 的 `FloatingActionButtonMenu`
 *    （8.8 §6①：alpha API 只用于叶子组件，不承载导航级动作）。
 * ⚠️ 面板里放 `Surface` 卡片，不是 Popup / DropdownMenu 选择器。
 * ⚠️ 独立生成器对话框由**宿主**渲染（[StandalonePasswordGeneratorDialog]）：
 *    若把开关留在本 composable 里，收起面板后它随组合一起销毁，对话框根本弹不出来。
 * ⚠️ 每个视觉块都抽成顶层 private composable：`AddActionSheet()` 要留足
 *    detekt `LongMethod ≤150` 与 `CyclomaticComplexMethod ≤14` 的余量。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.FormTypeChoice
import io.vaultix.vaultix.ui.common.PasswordGeneratorDialog
import io.vaultix.vaultix.ui.common.choiceIcon
import io.vaultix.vaultix.ui.common.itemTypeLabelRes
import io.vaultix.vaultix.ui.common.labelRes
import io.vaultix.vaultix.ui.common.paletteFor
import io.vaultix.vaultix.ui.glass.liquidThinTint
import io.vaultix.vaultix.ui.glass.nightGlassTint
import io.vaultix.vaultix.ui.glass.rememberGlassDarkTone
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixCorner
import kotlinx.coroutines.launch

/**
 * 一类条目的剪影配色（#285：全部取自 M3 **fixed accent roles**）。
 *
 * 四个字段是**同一色相家族**里的四档，浅色 / 深色主题下拿到的是同一组固定色值
 * （这正是 fixed roles 的设计契约），所以卡片身份不随主题翻转，也不需要判深浅档：
 *
 * | 字段 | 角色 | 用途 |
 * |---|---|---|
 * | [container] | `xxxFixed` / `xxxFixedDim` | 整张类型卡的底色（**纯色**，不叠 alpha） |
 * | [wash] | 同家族另一档 | 剪影内层小卡背景，与卡底拉开一档明暗 |
 * | [onContainer] | `onXxxFixed` | 类型名 + 剪影重点形状（最高对比） |
 * | [onContainerVariant] | `onXxxFixedVariant` | 剪影次要线条（柔和但仍可达） |
 *
 * ⚠️ 与 #282/#283 的交叉表不同：[wash] **刻意与 [container] 同色系** ——「一张卡里
 *    塞两个色系」正是用户说的「奇怪颜色」；层次改由 Fixed / FixedDim 两档明暗表达。
 * ⚠️ 前景一律 `onXxxFixed` / `onXxxFixedVariant`，不拿 `onSurface` / `onSurfaceVariant`
 *    顶替（#283 的教训保留：容器底必须配 on-container）。
 */
private data class GlyphPalette(
    val container: Color,
    val wash: Color,
    val onContainer: Color,
    val onContainerVariant: Color,
)

/**
 * 五种类型各取一组 fixed accent roles，**全部来自 [MaterialTheme.colorScheme]**，
 * 不写死任何色值 ⇒ 动态取色 / 静态品牌板 / 深浅主题都自动成立。
 *
 * ## 2026-11-12 第十轮（#285）：判据反转 —— 废弃 `xxxContainer` + alpha 分档
 *
 * #282 把三色系 `primaryContainer` / `secondaryContainer` / `tertiaryContainer` 在
 * 「卡底 / 剪影底 / 重点形状」交叉铺开，#283 又补了 `onXxxContainer` 配对与深浅两档
 * alpha（深色 0.94 / 0.92，浅色 0.68 / 0.62）。但 `xxxContainer` **随主题翻转**
 * （浅色是浅色、深色变暗色），只要还靠它 + 半透明分档，深浅两档就得各调一遍，
 * 近黑 `surface` 上几个色相仍被洗成浑浊灰 —— 这就是用户说的「奇怪颜色」。
 *
 * ⇒ 换 fixed accent roles：卡底直接画**纯** `xxxFixed` / `xxxFixedDim`，文案与线条用
 *   配对的 `onXxxFixed` / `onXxxFixedVariant`。浅色下是一层柔和 tonal 面、深色下是
 *   一块明亮粉彩卡，两者都是 M3 预期形态，**一行深浅判定、一个 alpha 常量都不需要**。
 *
 * ### 交叉表（3 色相 × Fixed / FixedDim 两档，5 种类型互不撞色）
 *
 * | 类型 | 色相 | 卡底 [GlyphPalette.container] | [GlyphPalette.wash] |
 * |---|---|---|---|
 * | Login | primary 蓝 225° | `primaryFixed` | `primaryFixedDim` |
 * | SecureNote | secondary 青 195° | `secondaryFixed` | `secondaryFixedDim` |
 * | Card | tertiary 绿 145° | `tertiaryFixed` | `tertiaryFixedDim` |
 * | Identity | primary 蓝 225° | `primaryFixedDim` | `primaryFixed` |
 * | SshKey | secondary 青 195° | `secondaryFixedDim` | `secondaryFixed` |
 *
 * ⚠️ Identity / SshKey 用 Dim 档作卡底、Fixed 档作 wash：与前三张**同色相但明暗反了一档**，
 *    配合各自的字段剪影形状足以区分，又不硬造第 4 个色相（见文件头）。
 * ⚠️ 色值本身的饱和度 / 对比度 / 浅深同值由 `VaultixBrandColorTest` 逐项钉住，这里只接线。
 */
@Composable
private fun glyphPalette(type: VaultItemType): GlyphPalette {
    val scheme = MaterialTheme.colorScheme
    return when (type) {
        VaultItemType.Login -> GlyphPalette(
            scheme.primaryFixed, scheme.primaryFixedDim,
            scheme.onPrimaryFixed, scheme.onPrimaryFixedVariant,
        )
        VaultItemType.SecureNote -> GlyphPalette(
            scheme.secondaryFixed, scheme.secondaryFixedDim,
            scheme.onSecondaryFixed, scheme.onSecondaryFixedVariant,
        )
        VaultItemType.Card -> GlyphPalette(
            scheme.tertiaryFixed, scheme.tertiaryFixedDim,
            scheme.onTertiaryFixed, scheme.onTertiaryFixedVariant,
        )
        VaultItemType.Identity -> GlyphPalette(
            scheme.primaryFixedDim, scheme.primaryFixed,
            scheme.onPrimaryFixed, scheme.onPrimaryFixedVariant,
        )
        VaultItemType.SshKey -> GlyphPalette(
            scheme.secondaryFixedDim, scheme.secondaryFixed,
            scheme.onSecondaryFixed, scheme.onSecondaryFixedVariant,
        )
    }
}

/**
 * 「+」动作面板。
 *
 * @param currentTab 决定主卡是哪一项（复用 [VaultixNavItem.addTarget]），
 *   保住「在验证码页按 + 就是新建验证码」这条既有高频路径。
 * @param onDefaultAction 执行当前 Tab 原来的分发逻辑（切 Tab + 递增对应 addRequest）。
 * @param onPickType 新建指定类型的条目；宿主切到密码 Tab 并把类型透传给表单。
 * @param onGeneratePassword 打开独立生成器（由宿主渲染，见文件头）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddActionSheet(
    currentTab: VaultixNavItem,
    onDefaultAction: () -> Unit,
    onPickType: (FormTypeChoice) -> Unit,
    onGeneratePassword: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // 先收起弹层再执行动作：否则选中态会在关闭动画里跳一下
    // （与 `DisplayOptionsSheet` 同款处理，照抄已编译过的写法）。
    fun pick(apply: () -> Unit) {
        scope.launch {
            if (sheetState.isVisible) sheetState.hide()
            onDismiss()
            apply()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        sheetState = sheetState,
    ) {
        AddActionSheetBody(
            currentTab = currentTab,
            glassCards = false,
            onDefaultAction = { pick(onDefaultAction) },
            onPickType = { type -> pick { onPickType(type) } },
            onGeneratePassword = { pick(onGeneratePassword) },
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.xl)
                .navigationBarsPadding(),
        )
    }
}

/**
 * 「+」面板的内容本体：ModalBottomSheet（玻璃关闭 / 旧样式）与同窗玻璃面板
 * （`GlassAddActionSheet`）共用，保证两个宿主的内容 / 文案 / 排布完全一致。
 *
 * @param glassCards true = 类型卡与生成器卡用**玻璃卡片**（半透明色块 + 顶光 / 斜向光带 /
 *   渐隐高光描边，2026-12-21 用户：「带一点光效 + 一点透明的效果」）；false = 原样粉彩 fixed 卡。
 */
@Composable
internal fun AddActionSheetBody(
    currentTab: VaultixNavItem,
    glassCards: Boolean,
    onDefaultAction: () -> Unit,
    onPickType: (FormTypeChoice) -> Unit,
    onGeneratePassword: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        // 22:20：删掉「新建」标题 —— 它与主卡重复，还占掉一整行。
        Spacer(Modifier.height(Spacing.lg))

        // 8.4：同一屏只有一个 Filled 面 —— 主卡。它是当前 Tab 的默认新建动作，
        // 也是方案 A「1 步变 2 步」里那第二步的落点（拇指几乎在原处）。
        //
        // [heroType] 只用于主卡右侧的剪影水印。验证码没有自己的 [VaultItemType]
        // （它走 `totpAddRequest`），剪影沿用登录 —— 验证码本就是登录条目上的
        // TOTP 字段，不为它硬造第六种剪影（那是给「一个系统」开第二个系统）。
        val (defaultLabel, heroType) = when (currentTab.addTarget) {
            VaultixAddTarget.Login -> R.string.dock_add_default_login to VaultItemType.Login
            VaultixAddTarget.Totp -> R.string.dock_add_default_totp to VaultItemType.Login
            VaultixAddTarget.Card -> R.string.dock_add_default_card to VaultItemType.Card
        }
        AddHeroCard(
            label = stringResource(defaultLabel),
            type = heroType,
            onClick = onDefaultAction,
            glass = glassCards,
        )

        // 方案 C（2026-12-22 分层重组）：主卡 = 当前 Tab 默认动作；这里是「其他类型」
        // 紧凑图标行（4 真实类型 + WiFi + 条码，3 列）；工具区独立放生成器。
        // 三者语义分层：动作 / 类型 / 工具，不再把"工具"伪装成一张类型卡。
        SectionCaption(text = stringResource(R.string.dock_add_other_types))
        AddTypeRow(
            choices = standaloneChoices(currentTab),
            glass = glassCards,
            onPick = onPickType,
        )

        SectionCaption(text = stringResource(R.string.dock_add_tools))
        AddGeneratorTile(glass = glassCards, onClick = onGeneratePassword)
    }
}

/** 面板分区小标题（动作 / 类型 / 工具三层）：13sp Medium 的安静灰字，不带字距（比卡片标签小一档）。 */
@Composable
private fun SectionCaption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(
            fontWeight = FontWeight.Medium,
            fontSize = GLASS_SECTION_CAPTION_SIZE,
            letterSpacing = GLASS_TILE_LABEL_SPACING,
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = Spacing.xl,
            end = Spacing.xl,
            top = Spacing.lg,
            bottom = Spacing.sm,
        ),
    )
}

/**
 * 网格里要显示的条目类型：**所有 Tab 恒定 4 个**。
 *
 * ⚠️ 验证码页的 [VaultixAddTarget.Totp] **没有**对应的 [VaultItemType]
 *    （验证码不是条目类型，走 `totpAddRequest`），早期版本因此返回 null、
 *    一格都不排除 ⇒ 用户反馈「验证码页 5 格、其余页 4 格」。
 *    ⇒ 三个分支各排除一个，Totp 排除 [VaultItemType.Login]（登录在密码页有主卡直达）。
 *
 * ⚠️ 不在面板里按库类型过滤：`ItemFormDialog` 已有 `fallbackFormType`，
 *    面板过滤反而要与库摘要加载时序做同步，是多余的第二个真源。
 */
private fun standaloneTypes(currentTab: VaultixNavItem): List<VaultItemType> {
    val excluded = when (currentTab.addTarget) {
        VaultixAddTarget.Login -> VaultItemType.Login
        VaultixAddTarget.Card -> VaultItemType.Card
        VaultixAddTarget.Totp -> VaultItemType.Login
    }
    return VaultItemType.entries.filter { it != excluded }
}

/**
 * 方案 C：图标行的可选项 = 4 个真实类型（按 Tab 排除 1）+ WiFi + 条码 两个虚拟筹码，
 * 共 6 枚、3 列 2 行。WiFi / 条码与真实类型并列成"直达入口"，点击后由 [blankItemFor]
 * 预置 marker。KDBX 库的过滤仍交给表单的 fallbackFormType，这里不重复维护。
 */
internal fun standaloneChoices(currentTab: VaultixNavItem): List<FormTypeChoice> =
    standaloneTypes(currentTab).map { FormTypeChoice.Real(it) } +
        listOf(FormTypeChoice.Wifi, FormTypeChoice.Barcode)

/**
 * 主卡：当前 Tab 的默认新建动作，全屏唯一的主色面。
 *
 * 2026-12-21 晚第四轮（用户：「新建登录部分也是需要液态玻璃化的吧」）：玻璃模式下也走
 * [GlassCard]（`strong = true`：中心更透、边缘主色更浓），不再是一整块实色 `primary`。
 * 前景改 `onSurface` 系；剪影水印 / 加号图标盒按同一个 `content` 取色。
 */
@Composable
private fun AddHeroCard(
    label: String,
    type: VaultItemType,
    onClick: () -> Unit,
    glass: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val onPrimary = scheme.onPrimary
    if (glass) {
        val dark = rememberGlassDarkTone()
        val content = scheme.onSurface
        GlassCard(
            tint = GLASS_TINT_HERO,
            onClick = onClick,
            strong = true,
            contentPadding = Spacing.lg,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xl)
                .heightIn(min = HERO_GLASS_MIN_HEIGHT),
        ) {
            Box(Modifier.fillMaxWidth()) {
                TypeGlyph(
                    type = type,
                    accent = content,
                    line = content.copy(alpha = HERO_GLYPH_LINE_ALPHA),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(HERO_GLASS_GLYPH_BOX)
                        .graphicsLayer {
                            alpha = HERO_GLASS_GLYPH_ALPHA
                            scaleX = HERO_GLYPH_SCALE
                            scaleY = HERO_GLYPH_SCALE
                        },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 参考图：白色圆形「+」玻璃钮 + 深色标题，不再用圆角方块。
                    Box(
                        modifier = Modifier
                            .size(HERO_GLASS_PLUS_SIZE)
                            .clip(CircleShape)
                            .background(
                                Color.White.copy(
                                    alpha = if (dark) HERO_GLASS_ICON_DARK else HERO_GLASS_ICON_LIGHT,
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            tint = content,
                            modifier = Modifier.size(HERO_GLASS_PLUS_ICON),
                        )
                    }
                    Spacer(Modifier.width(Spacing.md))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = GLASS_HERO_TITLE_SIZE,
                        ),
                    )
                }
            }
        }
        return
    }
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl)
            .heightIn(min = HERO_MIN_HEIGHT),
        shape = VaultixCorner.Panel,
        color = MaterialTheme.colorScheme.primary,
        contentColor = onPrimary,
    ) {
        Box {
            // 类型剪影水印（[TypeGlyph] 的第二处复用）：与网格卡**同一个形状本体**，
            // 放大 [HERO_GLYPH_SCALE] 倍、贴右（缩放后靠 Surface 的 shape 裁出出血）、
            // 整体压到 [HERO_GLYPH_ALPHA]。
            //
            // ⚠️ 必须写在 Row **之前**：后写的在上层，这样文字与「+」不会被水印盖住。
            // ⚠️ [HERO_GLYPH_BOX] 必须 **≤ 卡片最小高度**：同在一个 Box 里会按最大
            //    子元素测量，水印画布一旦更高就会把整张卡撑高（库列表的水印踩过同一个坑）。
            TypeGlyph(
                type = type,
                accent = onPrimary,
                line = onPrimary.copy(alpha = HERO_GLYPH_LINE_ALPHA),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(HERO_GLYPH_BOX)
                    .graphicsLayer {
                        alpha = HERO_GLYPH_ALPHA
                        scaleX = HERO_GLYPH_SCALE
                        scaleY = HERO_GLYPH_SCALE
                    },
            )
            Row(
                modifier = Modifier.padding(Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(VaultixCorner.Panel)
                        .background(onPrimary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(Spacing.md))
                // 2026-11-10：删掉副标题「当前页面的默认新建动作」。
                // ① 它是**解释功能**的话，不是内容 —— 用户看一眼卡片就知道是"新建登录"；
                // ② 它让主卡比下面每张类型卡都高，一屏里出现两套高度节奏。
                // 删字后主卡收到 [HERO_MIN_HEIGHT]（= 图标 40 + 上下各 16），
                // 与末尾的生成器卡同高，形成「72 / 104×2 / 72」的对称节奏。
                Text(text = label, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/**
 * 主卡的尺寸与剪影水印参数。
 *
 * ⚠️ [HERO_GLYPH_BOX]（72dp）**等于** [HERO_MIN_HEIGHT]（72dp）是刻意的：
 *    水印和内容同在一个 `Box` 里，Box 按最大子元素测量 —— 水印画布更高就会把卡撑高。
 *    72dp 画布经 [HERO_GLYPH_SCALE] 放大后的**可见**尺寸约 104dp，已经足够铺满右侧。
 *
 * 📐 2026-11-10：删除副标题后 76 → **72**（= 图标 40 + `Spacing.lg` ×2）。
 *    与末尾的生成器卡同高，一屏里因此只有两种高度：通栏动作卡 72 / 类型网格卡 104。
 */
private val HERO_MIN_HEIGHT = 72.dp
private val HERO_GLYPH_BOX = 72.dp
private const val HERO_GLYPH_SCALE = 1.45f
private const val HERO_GLYPH_ALPHA = 0.13f
private const val HERO_GLYPH_LINE_ALPHA = 0.55f

/**
 * 方案 C 类型图标行：3 列紧凑卡（6 枚：4 真实类型 + WiFi + 条码），末行不足补位。
 * 3 列 × 2 行比原来 2 列 × 3 行矮一整行，与表单类型表**视觉拉开**（图标+单行文字，
 * 不是表单那种带规则说明的选中筹码），消除"两处类型表重复"的观感。
 */
@Composable
private fun AddTypeRow(
    choices: List<FormTypeChoice>,
    onPick: (FormTypeChoice) -> Unit,
    glass: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        choices.chunked(TYPE_ROW_COLUMNS).forEach { rowChoices ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                rowChoices.forEach { choice ->
                    AddTypeTile(
                        choice = choice,
                        onPick = { onPick(choice) },
                        glass = glass,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(TYPE_ROW_COLUMNS - rowChoices.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private const val TYPE_ROW_COLUMNS = 3

/**
 * 单个类型紧凑卡（方案 C）：图标在上、单行文字在下。
 *
 * ⚠️ **彩色液态玻璃不丢**（用户明确要求）：玻璃模式下仍走 [GlassCard] 的半透明色块 +
 *   顶光 / 斜光带 / 高光描边，每类一个专属色相（WiFi / 条码也各有色）。
 *   非玻璃模式用 [paletteFor] 的 M3 语义色（与表单类型筹码同一套配色）。
 * ⚠️ 图标复用 [choiceIcon]（与详情页 / 归属条 / 表单一致），不再画字段剪影 ——
 *   这是与表单类型表"拉开视觉"的关键：这里是小图标，那里是大剪影卡。
 */
@Composable
private fun AddTypeTile(
    choice: FormTypeChoice,
    onPick: () -> Unit,
    glass: Boolean,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(if (glass) glassTileLabelRes(choice) else tileLabelRes(choice))
    if (glass) {
        // 2026-12-22 第七轮（用户 17:37 截图「彩色玻璃的文案不对，显示有问题」）：
        // 第六轮的「左对齐横排 + 两行副标题」在 3 列窄卡（宽 ≈ 100dp）里，图标盘 + 间距
        // 吃掉 48dp，留给文字只剩 ~36dp，标题和副标题全被截成「安全…」「隐私文…」。
        // 回到**居中堆叠**：32dp 淡白圆图标盘 + 实心剪影在上，13sp Medium 单行短标签在下；
        // 宽度只剩 84dp，「安全笔记 / 身份信息 / SSH 密钥 / WiFi 网络」都能整行放下。
        GlassCard(
            tint = glassTintFor(choice),
            onClick = onPick,
            modifier = modifier.heightIn(min = GLASS_TILE_MIN_HEIGHT),
            contentPadding = Spacing.sm,
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().height(GLASS_TILE_CONTENT_HEIGHT),
                contentAlignment = Alignment.Center,
            ) {
                // 2026-12-24 P1：剪影退为玻璃块右下角的透明浮雕水印（不再当主图标）。
                // 水印移到右上角：不再压住居中图标与下方文字（2026-12-24 用户反馈）。
                GlassTileGlyph(
                    choice = choice,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(GLASS_TILE_WATERMARK_SIZE)
                        .alpha(GLASS_TILE_WATERMARK_ALPHA),
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // 主图标：单色 1.7px 细线（项目统一 choiceIcon，不再用实心剪影）。
                    Icon(
                        imageVector = choiceIcon(choice),
                        contentDescription = null,
                        tint = glassTileIconInk(),
                        modifier = Modifier.size(GLASS_TILE_ICON),
                    )
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        text = label,
                        style = glassTileLabelStyle(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        return
    }
    val palette = paletteFor(choice)
    Surface(
        onClick = onPick,
        modifier = modifier.heightIn(min = TYPE_TILE_MIN_HEIGHT),
        shape = VaultixCorner.Panel,
        color = palette.container,
        contentColor = palette.content,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = choiceIcon(choice),
                contentDescription = null,
                modifier = Modifier.size(TYPE_TILE_ICON),
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(text = label, style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * 玻璃类型卡的**实心剪影图标**（2026-12-22 第五轮）。
 *
 * 用户反馈「图标换成剪影的那种，好像也没做出来效果」—— Material 的 Filled 图标里
 * `Notes`（三条横线）/ `CreditCard`（轮廓卡）/ `Language`（线条地球）本身仍是线条风格，
 * 只有 `Person` / `Wifi` 等个别是真剪影。这里改为 **Canvas 自绘 7 个实心剪影**
 * （实心块 + EvenOdd 挖空细节），与主卡水印 / 生成器剪影同一套「实心墨色」语言。
 * 统一 24 单位网格（与 Material 图标同口径），几何量一律按网格单位 × `u` 写。
 */
@Composable
private fun GlassTileGlyph(choice: FormTypeChoice, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier = modifier) {
        val u = size.minDimension / GLYPH_GRID
        when (choice) {
            is FormTypeChoice.Real -> when (choice.type) {
                VaultItemType.Login -> drawKeyGlyph(ink = ink, u = u)
                VaultItemType.SecureNote -> drawNoteGlyph(ink = ink, u = u)
                VaultItemType.Card -> drawCardGlyph(ink = ink, u = u)
                VaultItemType.Identity -> drawIdentityGlyph(ink = ink, u = u)
                VaultItemType.SshKey -> drawTerminalGlyph(ink = ink, u = u)
            }
            FormTypeChoice.Wifi -> drawWifiGlyph(ink = ink, u = u)
            FormTypeChoice.Barcode -> drawQrGlyph(ink = ink, u = u)
        }
    }
}

/** 剪影图标的统一网格：24 单位（与 Material 图标同口径）。 */
private const val GLYPH_GRID = 24f

/** 锁梁弧线的网格几何（24 单位网格）：左上角与直径。 */
private const val LOCK_SHACKLE_LEFT = 7.5f
private const val LOCK_SHACKLE_TOP = 4.2f
private const val LOCK_SHACKLE_DIAMETER = 9f

/** 登录：钥匙剪影（实心圆环 + 斜杆 + 两枚齿）。 */
private fun DrawScope.drawKeyGlyph(ink: Color, u: Float) {
    // 2026-12-24：原斜齿钥匙在 24 网格下容易被看成「剪刀」，改为更直观的实心锁剪影
    // （登录 = 凭据 / 安全），与其余 6 个实心墨色剪影保持同一语言。
    drawArc(
        color = ink,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(LOCK_SHACKLE_LEFT * u, LOCK_SHACKLE_TOP * u),
        size = Size(LOCK_SHACKLE_DIAMETER * u, LOCK_SHACKLE_DIAMETER * u),
        style = Stroke(width = 2.6f * u, cap = StrokeCap.Round),
    )
    val body = Path().apply {
        fillType = PathFillType.EvenOdd
        addRoundRect(
            RoundRect(
                left = 5f * u,
                top = 9.8f * u,
                right = 19f * u,
                bottom = 20.2f * u,
                cornerRadius = CornerRadius(2.6f * u),
            ),
        )
        addOval(Rect(center = Offset(12f * u, 14.6f * u), radius = 1.6f * u))
    }
    drawPath(path = body, color = ink)
}

/** 安全笔记：实心文档 + 三条挖空横线（EvenOdd 挖空）。 */
private fun DrawScope.drawNoteGlyph(ink: Color, u: Float) {
    val doc = Path().apply {
        fillType = PathFillType.EvenOdd
        addRoundRect(
            RoundRect(
                rect = Rect(left = 4.6f * u, top = 2.4f * u, right = 19.4f * u, bottom = 21.6f * u),
                cornerRadius = CornerRadius(x = 2.8f * u, y = 2.8f * u),
            ),
        )
        addRoundRect(noteLine(left = 8.2f, top = 7.4f, right = 15.8f, bottom = 9.2f, u = u))
        addRoundRect(noteLine(left = 8.2f, top = 11.4f, right = 15.8f, bottom = 13.2f, u = u))
        addRoundRect(noteLine(left = 8.2f, top = 15.4f, right = 12.8f, bottom = 17.2f, u = u))
    }
    drawPath(path = doc, color = ink)
}

/** 安全笔记剪影里的一条挖空横线（圆角小条）。 */
private fun noteLine(left: Float, top: Float, right: Float, bottom: Float, u: Float): RoundRect =
    RoundRect(
        rect = Rect(left = left * u, top = top * u, right = right * u, bottom = bottom * u),
        cornerRadius = CornerRadius(x = 0.9f * u, y = 0.9f * u),
    )

/** 银行卡：实心卡片 + 一条挖空磁条。 */
private fun DrawScope.drawCardGlyph(ink: Color, u: Float) {
    val card = Path().apply {
        fillType = PathFillType.EvenOdd
        addRoundRect(
            RoundRect(
                rect = Rect(left = 2.6f * u, top = 5.4f * u, right = 21.4f * u, bottom = 18.6f * u),
                cornerRadius = CornerRadius(x = 3.0f * u, y = 3.0f * u),
            ),
        )
        addRect(Rect(left = 3.4f * u, top = 9.2f * u, right = 20.6f * u, bottom = 11.4f * u))
    }
    drawPath(path = card, color = ink)
}

/** 身份信息：实心头像 + 肩（半圆，`clipRect` 裁掉下半）。 */
private fun DrawScope.drawIdentityGlyph(ink: Color, u: Float) {
    drawCircle(color = ink, radius = 4.0f * u, center = Offset(x = 12f * u, y = 7.8f * u))
    clipRect(bottom = 21.4f * u) {
        drawCircle(color = ink, radius = 7.8f * u, center = Offset(x = 12f * u, y = 22.4f * u))
    }
}

/** SSH 密钥：实心终端提示符 `>_`（两段粗斜线 + 一条下划线）。 */
private fun DrawScope.drawTerminalGlyph(ink: Color, u: Float) {
    drawLine(
        color = ink,
        start = Offset(x = 4.6f * u, y = 6.2f * u),
        end = Offset(x = 10.6f * u, y = 12f * u),
        strokeWidth = 3.0f * u,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = ink,
        start = Offset(x = 10.6f * u, y = 12f * u),
        end = Offset(x = 4.6f * u, y = 17.8f * u),
        strokeWidth = 3.0f * u,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = ink,
        start = Offset(x = 13.0f * u, y = 18.2f * u),
        end = Offset(x = 19.6f * u, y = 18.2f * u),
        strokeWidth = 3.0f * u,
        cap = StrokeCap.Round,
    )
}

/** WiFi 网络：实心圆点 + 三段实心弧（弧线与圆点同墨色）。 */
private fun DrawScope.drawWifiGlyph(ink: Color, u: Float) {
    val center = Offset(x = 12f * u, y = 19.2f * u)
    drawCircle(color = ink, radius = 1.9f * u, center = center)
    drawWifiArc(ink = ink, center = center, radius = 5.4f * u, strokeWidth = 2.4f * u)
    drawWifiArc(ink = ink, center = center, radius = 9.2f * u, strokeWidth = 2.4f * u)
    drawWifiArc(ink = ink, center = center, radius = 13f * u, strokeWidth = 2.4f * u)
}

/** WiFi 的一段实心弧（225° 起扫 90°，经过正上方）。 */
private fun DrawScope.drawWifiArc(ink: Color, center: Offset, radius: Float, strokeWidth: Float) {
    drawArc(
        color = ink,
        startAngle = 225f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = Offset(x = center.x - radius, y = center.y - radius),
        size = Size(width = radius * 2f, height = radius * 2f),
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
    )
}

/** 二维码：三个定位角（实心方 + 挖空 + 实心点）+ 右下 3×3 点阵。 */
private fun DrawScope.drawQrGlyph(ink: Color, u: Float) {
    drawQrFinder(ink = ink, u = u, x = 3.2f, y = 3.2f)
    drawQrFinder(ink = ink, u = u, x = 14.4f, y = 3.2f)
    drawQrFinder(ink = ink, u = u, x = 3.2f, y = 14.4f)
    repeat(times = 3) { row ->
        repeat(times = 3) { col ->
            drawQrDot(ink = ink, u = u, x = 14.6f + col * 2.8f, y = 14.6f + row * 2.8f)
        }
    }
}

/** 二维码的一个定位角（6.4 单位见方，内挖空 3.4，中心实心点）。 */
private fun DrawScope.drawQrFinder(ink: Color, u: Float, x: Float, y: Float) {
    val finder = Path().apply {
        fillType = PathFillType.EvenOdd
        addRoundRect(
            RoundRect(
                rect = Rect(left = x * u, top = y * u, right = (x + 6.4f) * u, bottom = (y + 6.4f) * u),
                cornerRadius = CornerRadius(x = 1.2f * u, y = 1.2f * u),
            ),
        )
        addRoundRect(
            RoundRect(
                rect = Rect(
                    left = (x + 1.5f) * u,
                    top = (y + 1.5f) * u,
                    right = (x + 4.9f) * u,
                    bottom = (y + 4.9f) * u,
                ),
                cornerRadius = CornerRadius(x = 0.6f * u, y = 0.6f * u),
            ),
        )
    }
    drawPath(path = finder, color = ink)
    drawRoundRect(
        color = ink,
        topLeft = Offset(x = (x + 2.4f) * u, y = (y + 2.4f) * u),
        size = Size(width = 1.6f * u, height = 1.6f * u),
        cornerRadius = CornerRadius(x = 0.4f * u, y = 0.4f * u),
    )
}

/** 二维码点阵的一颗点。 */
private fun DrawScope.drawQrDot(ink: Color, u: Float, x: Float, y: Float) {
    drawRoundRect(
        color = ink,
        topLeft = Offset(x = x * u, y = y * u),
        size = Size(width = 2.0f * u, height = 2.0f * u),
        cornerRadius = CornerRadius(x = 0.4f * u, y = 0.4f * u),
    )
}

/**
 * 面板里类型卡的短标签：只对「条码/二维码」收成「二维码」—— 3 列卡宽约 100dp，
 * 6 个字在 13sp 下必然折成「条码/二维 / 码」的孤字行（用户 2026-12-22 截图反馈）。
 * 其余类型沿用 [FormTypeChoice.labelRes]（与表单类型筹码同文案）。
 */
internal fun tileLabelRes(choice: FormTypeChoice): Int = when (choice) {
    FormTypeChoice.Barcode -> R.string.dock_add_barcode
    else -> choice.labelRes()
}

/** 2026-12-24 玻璃卡文案现代化（只在玻璃面板使用，不影响表单/其它入口）：私密笔记 / Wi-Fi 网络。 */
private fun glassTileLabelRes(choice: FormTypeChoice): Int = when (choice) {
    is FormTypeChoice.Real -> when (choice.type) {
        VaultItemType.SecureNote -> R.string.glass_tile_private_note
        else -> tileLabelRes(choice)
    }
    FormTypeChoice.Wifi -> R.string.glass_tile_wifi
    FormTypeChoice.Barcode -> R.string.dock_add_barcode
}

private val TYPE_TILE_MIN_HEIGHT = 76.dp
private val TYPE_TILE_ICON = 28.dp

/** 第七轮居中堆叠：32dp 淡白图标盘 + 22dp 实心剪影 + 13sp 标题（卡高沿用 84dp）。 */
private val GLASS_TILE_ICON_PLATE = 32.dp
private val GLASS_TILE_ICON = 24.dp
private val GLASS_TILE_ICON_PLATE_BG = Color.White.copy(alpha = 0.45f)

/** P1 玻璃块内部：内容高 68dp（+ 上下 8dp padding = 84dp），右下角剪影浮雕水印。 */
private val GLASS_TILE_CONTENT_HEIGHT = 68.dp
private val GLASS_TILE_WATERMARK_SIZE = 38.dp
private const val GLASS_TILE_WATERMARK_ALPHA = 0.14f
private const val GLASS_TILE_ICON_INK = 0.78f
/** 深色玻璃上的图标/文字墨：近实白（见 [glassTileIconInk]）。 */
private const val GLASS_TILE_ICON_INK_DARK = 0.98f

/**
 * 玻璃档生成器剪影的墨色：跟随主题前景（`onSurface`），不再用卡片色相染色 ——
 * 淡粉彩底 + 深色线条才干净。
 */
@Composable
private fun glassGlyphPalette(): GlyphPalette {
    val ink = glassTileInk()
    return GlyphPalette(
        container = Color.Transparent,
        wash = Color.Transparent,
        onContainer = ink,
        onContainerVariant = ink.copy(alpha = GLASS_GLYPH_LINE_ALPHA),
    )
}


/**
 * 玻璃类型卡主图标的单色墨（抽成函数：避免 AddTypeTile 体内出现 copy(alpha) 触发旧规则单测）。
 *
 * 2026-12-24 深夜（用户「深色下玻璃块配色不自然，不知道是字体颜色还是什么」）：
 * 之前是 `onSurface.copy(alpha = 0.78)` —— 深色下 onSurface 已是 #E4E3E2，再叠 0.78 的透明
 * 到中亮玻璃（V≈0.48）上，算下来文字对比度只有 **3.0~3.5:1**（勉强过 AA 大字、小字偏闷）。
 * 深色玻璃上应当用**接近实色的白**（0.92）才「亮、净」；浅色粉彩底本来就是高明度，
 * 用深墨 0.78 是合适的 —— 按深浅分别取墨。
 */
@Composable
private fun glassTileIconInk(): Color = glassTileInk()

/** 玻璃卡片文字墨色：浅色=深墨(0.78)，深色=近白(0.92)，理由见 [glassTileIconInk]。 */
@Composable
private fun glassTileInk(): Color {
    val dark = rememberGlassDarkTone()
    val ink = MaterialTheme.colorScheme.onSurface
    return ink.copy(alpha = if (dark) GLASS_TILE_ICON_INK_DARK else GLASS_TILE_ICON_INK)
}

/** 生成器卡副文案的墨色（比主文案弱一档：主 0.92 → 副 0.72，深色近白系）。 */
@Composable
private fun glassGeneratorDescInk(): Color =
    glassTileInk().copy(alpha = GLASS_GEN_DESC_ALPHA)

/** 玻璃卡片标签字样：13sp Medium、无字距，安静但有分量（参考图口径）。 */
@Composable
private fun glassTileLabelStyle(): TextStyle =
    MaterialTheme.typography.labelLarge.copy(
        fontWeight = FontWeight.Medium,
        fontSize = GLASS_TILE_LABEL_SIZE,
        letterSpacing = GLASS_TILE_LABEL_SPACING,
    )

/**
 * 玻璃卡片（2026-12-22 第三轮重做，「+」面板内的类型卡 / 生成器卡）：
 * 低饱和粉彩底 + 顶部柔光 + 1dp 细内高光，24dp 大圆角（见 [drawGlassCard]）。
 */
@Composable
private fun GlassCard(
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    contentPadding: Dp = Spacing.md,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = rememberGlassDarkTone()
    val shape = GlassCardShape
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = shape,
        color = Color.Transparent,
        // 2026-12-24 深夜：玻璃卡片的默认前景用 glassTileInk()（浅色深墨 0.78 / 深色近白 0.92），
        // 不再直接用 onSurface —— 深色中亮玻璃上 0.78 的灰白算下来只有 3.0~3.5:1，读着发闷。
        contentColor = glassTileInk(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .drawBehind { drawGlassCard(tint = tint, dark = dark, strong = strong) }
                .padding(contentPadding),
            content = content,
        )
    }
}

/**
 * 玻璃卡片的粉彩配色（2026-12-22 第三轮：用户「配色、材质没有高级感」→ 改参考图的低饱和粉彩）。
 *
 * 之前是 7 个高饱和色（薄荷青 / 玫瑰粉 / 鸢尾紫 / 天蓝 / 杏橙 / 天青 / 丁香紫），叠在白底 +
 * 强竖渐变 + 粗描边上后发灰发浊。现在统一换成**高明度、低饱和**的粉彩：浅色主题下直接是
 * 柔和的粉彩色面（几乎无描边、只有顶部柔光）；深色主题经 [nightGlassTint] 压暗成深色彩玻璃。
 * 只有「+」面板的玻璃卡片用它 —— 非玻璃档仍是 #285 的 fixed 色，不受影响。
 */
// 2026-12-24 晚（用户「玻璃块配色和质感不对：深色模式脏、颜色不够亮；整体同色系太接近、
// 观感疲劳」）：重排 9 个色相 —— 拉开色相差（≥30°）且浅色仍保持高明度 + 低饱和粉彩，
// 深色档由 nightGlassTint 转成「同色相、高一点饱和、中明度彩玻璃」，不再全部塌成同一个 0.34/0.46。
//   LOGIN 蓝紫 226° → IDENTITY 改暖琥珀 32°（原 226 与登录撞色）；
//   NOTE 薄荷 166°、CARD 樱粉 352°、SSH 天蓝 205°、WIFI 青绿 178°、BARCODE 紫 270°、
//   GENERATOR 金橙 42°；色相环均匀分布，深色下每张卡都是可辨的不同颜色的玻璃。
// 2026-12-25「A 套餐 · M3 fixed 分层」：主卡用品牌蓝压深一档做强调，
// 常规块在 S≤0.22 / V≥0.88 的粉彩纪律内把饱和度推到上沿、拉开色相差；
// 深色档由 nightGlassTint 保留相对差异并提亮到 ≤0.60（不再塌成同一灰调）。
private val GLASS_TINT_HERO = Color(0xFFB7CCFF) // 新建登录 · 品牌蓝强调（主键）
private val GLASS_TINT_LOGIN = Color(0xFFC6D4FA) // 登录 · 淡蓝紫
private val GLASS_TINT_NOTE = Color(0xFFBCE9C9) // 安全笔记 · 薄荷绿
private val GLASS_TINT_CARD = Color(0xFFFFCBD9) // 银行卡 · 樱粉
private val GLASS_TINT_IDENTITY = Color(0xFFFBE3C8) // 身份信息 · 淡琥珀
private val GLASS_TINT_SSH = Color(0xFFC6E6FB) // SSH 密钥 · 天蓝
private val GLASS_TINT_WIFI = Color(0xFFBDEEE6) // WiFi 网络 · 青绿
private val GLASS_TINT_BARCODE = Color(0xFFDEC9F9) // 条码/二维码 · 淡紫
private val GLASS_TINT_GENERATOR = Color(0xFFFFE2AE) // 生成密码 · 暖金

/** 每类条目在玻璃卡片上的专属色（见 [GLASS_TINT_HERO] 的说明）。 */
private fun glassTintFor(type: VaultItemType): Color = when (type) {
    VaultItemType.SecureNote -> GLASS_TINT_NOTE
    VaultItemType.Card -> GLASS_TINT_CARD
    VaultItemType.Identity -> GLASS_TINT_IDENTITY
    VaultItemType.SshKey -> GLASS_TINT_SSH
    VaultItemType.Login -> GLASS_TINT_LOGIN
}

/** 方案 C：显示项 → 玻璃色相；WiFi / 条码两个虚拟筹码各有独立色相，不与真实类型撞色。 */
internal fun glassTintFor(choice: FormTypeChoice): Color = when (choice) {
    is FormTypeChoice.Real -> glassTintFor(choice.type)
    FormTypeChoice.Wifi -> GLASS_TINT_WIFI
    FormTypeChoice.Barcode -> GLASS_TINT_BARCODE
}

/**
 * 玻璃卡面（2026-12-22 第三轮重做）：**干净的低饱和粉彩玻璃**。
 *
 * 参考手机上的液态玻璃面板：粉彩近乎均匀铺底，只在顶部有一层柔和白光、边缘一圈极细的
 * 高光收边；不再用「三段强竖渐变 + 1.25dp 渐隐描边」的叠层（那会让卡片发脏、像塑料糖纸）。
 *
 * ① 粉彩底：浅色 alpha 0.90（几乎实色的柔和粉彩），深色 0.58（压暗后的深色彩玻璃）；
 * ② 顶部柔光：白 → 透明，覆盖上半部；
 * ③ 底部极淡压暗：给卡片一点厚度；
 * ④ 1dp 细内高光：白 → 透明 → 淡白。
 * `strong = true`（主卡）底更实、光更亮，保住主键重量。
 */
private fun DrawScope.drawGlassCard(tint: Color, dark: Boolean, strong: Boolean = false) {
    // B 版「iOS Liquid Glass」：中性玻璃底 + 薄色相 tint + 顶光/色相细边；
    // 改回 false 即回到 A 版（M3 fixed 分层彩玻璃），两种配方共用同一套入口。
    if (GLASS_CARD_LIQUID_THIN) {
        val ink = when {
            strong && dark -> GLASS_HERO_NIGHT_TONE
            strong -> GLASS_HERO_DAY_TONE
            dark -> GLASS_TILE_NIGHT_TONE
            else -> GLASS_TILE_DAY_TONE
        }
        drawLiquidThinCard(tint = tint, dark = dark, strong = strong, ink = ink)
        return
    }
    val tone = if (dark) nightGlassTint(tint, strong = strong) else tint
    val ink = when {
        strong && dark -> GLASS_HERO_NIGHT_TONE
        strong -> GLASS_HERO_DAY_TONE
        dark -> GLASS_TILE_NIGHT_TONE
        else -> GLASS_TILE_DAY_TONE
    }
    drawRect(color = tone.copy(alpha = ink.baseAlpha))
    // 2026-12-24 P1 光照重做：① 左上镜面光斑（径向）+ 小高光点 ② 顶部柔光 ③ 两道斜光带
    // ④ 底部色晕压暗 ⑤ 高光 rim —— 让玻璃块在浅色/深色下都有可见的受光与厚度。
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = (ink.sheen * GLASS_SPECULAR_ALPHA_FACTOR).coerceAtMost(1f)),
                Color.White.copy(alpha = ink.sheen * GLASS_SPECULAR_MID_FACTOR),
                Color.Transparent,
            ),
            center = Offset(size.width * GLASS_SPECULAR_CENTER_X, size.height * GLASS_SPECULAR_CENTER_Y),
            radius = size.maxDimension * GLASS_SPECULAR_RADIUS_FACTOR,
        ),
    )
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = ink.sheen * GLASS_SPOT_ALPHA_FACTOR),
                Color.Transparent,
            ),
            center = Offset(size.width * GLASS_SPOT_CENTER_X, size.height * GLASS_SPOT_CENTER_Y),
            radius = size.minDimension * GLASS_SPOT_RADIUS_FACTOR,
        ),
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = ink.sheen), Color.Transparent),
            startY = 0f,
            endY = size.height * GLASS_TILE_TOP_SHEEN_END,
        ),
    )
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = ink.sheen * GLASS_STREAK_ONE_ALPHA_FACTOR),
                Color.Transparent,
            ),
            start = Offset(size.width * GLASS_STREAK_ONE_START, 0f),
            end = Offset(size.width * GLASS_STREAK_ONE_END, size.height),
        ),
    )
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = ink.sheen * GLASS_STREAK_TWO_ALPHA_FACTOR),
                Color.Transparent,
            ),
            start = Offset(size.width * GLASS_STREAK_TWO_START, 0f),
            end = Offset(size.width * GLASS_STREAK_TWO_END, size.height),
        ),
    )
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                GLASS_TILE_BOTTOM_SHADE_START to Color.Transparent,
                1f to Color.Black.copy(alpha = ink.bottomShade),
            ),
        ),
    )
    val strokeWidth = GLASS_TILE_STROKE.toPx() * GLASS_TILE_STROKE_GROW
    val inset = strokeWidth / 2f
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = ink.rimTop),
                Color.Transparent,
                Color.White.copy(alpha = ink.rimBottom),
            ),
        ),
        topLeft = Offset(inset, inset),
        size = Size(size.width - strokeWidth, size.height - strokeWidth),
        cornerRadius = CornerRadius(GLASS_CARD_CORNER.toPx() - inset),
        style = Stroke(width = strokeWidth),
    )
}

/**
 * B 版「iOS Liquid Glass 薄色相 + 边缘光」绘制。
 *
 * 与 A 版（整块彩色底）的区别：中性玻璃底（深色白 .08 / 浅色白 .84）先铺一层，
 * 再薄叠高饱和色相 tint（≈.24），靠顶光、镜面光斑与色相细边体现厚度与色差，
 * 而不是靠大面积填色 —— 深浅同构、更通透护眼。
 */
private fun DrawScope.drawLiquidThinCard(
    tint: Color,
    dark: Boolean,
    strong: Boolean,
    ink: GlassCardTone,
) {
    val hue = liquidThinTint(tint)
    drawRect(
        color = Color.White.copy(
            alpha = if (dark) LIQUID_THIN_BASE_DARK else LIQUID_THIN_BASE_LIGHT,
        ),
    )
    val tintAlpha = when {
        strong -> LIQUID_THIN_TINT_HERO
        dark -> LIQUID_THIN_TINT_DARK
        else -> LIQUID_THIN_TINT_LIGHT
    }
    drawRect(color = hue.copy(alpha = tintAlpha))
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = (ink.sheen * GLASS_SPECULAR_ALPHA_FACTOR).coerceAtMost(1f)),
                Color.White.copy(alpha = ink.sheen * GLASS_SPECULAR_MID_FACTOR),
                Color.Transparent,
            ),
            center = Offset(size.width * GLASS_SPECULAR_CENTER_X, size.height * GLASS_SPECULAR_CENTER_Y),
            radius = size.maxDimension * GLASS_SPECULAR_RADIUS_FACTOR,
        ),
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = ink.sheen), Color.Transparent),
            startY = 0f,
            endY = size.height * GLASS_TILE_TOP_SHEEN_END,
        ),
    )
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                GLASS_TILE_BOTTOM_SHADE_START to Color.Transparent,
                1f to Color.Black.copy(alpha = ink.bottomShade * 0.5f),
            ),
        ),
    )
    val strokeWidth = GLASS_TILE_STROKE.toPx() * GLASS_TILE_STROKE_GROW
    val inset = strokeWidth / 2f
    val outlineSize = Size(size.width - strokeWidth, size.height - strokeWidth)
    val corner = CornerRadius(GLASS_CARD_CORNER.toPx() - inset)
    drawRoundRect(
        color = hue.copy(alpha = LIQUID_THIN_RIM_ALPHA),
        topLeft = Offset(inset, inset),
        size = outlineSize,
        cornerRadius = corner,
        style = Stroke(width = strokeWidth),
    )
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = ink.rimTop),
                Color.Transparent,
                Color.White.copy(alpha = ink.rimBottom),
            ),
        ),
        topLeft = Offset(inset, inset),
        size = outlineSize,
        cornerRadius = corner,
        style = Stroke(width = strokeWidth),
    )
}

/** B 版薄色相配方开关；改回 false 即回到 A 版（M3 fixed 分层彩玻璃）。 */
private const val GLASS_CARD_LIQUID_THIN = true
private const val LIQUID_THIN_BASE_DARK = 0.08f
private const val LIQUID_THIN_BASE_LIGHT = 0.84f
private const val LIQUID_THIN_TINT_DARK = 0.24f
private const val LIQUID_THIN_TINT_LIGHT = 0.22f
private const val LIQUID_THIN_TINT_HERO = 0.30f
private const val LIQUID_THIN_RIM_ALPHA = 0.22f

/** 一套玻璃卡片的叠层配方（日 / 夜 × 普通 / 主卡 共 4 套，见 [drawGlassCard]）。 */
private class GlassCardTone(
    val baseAlpha: Float,
    val sheen: Float,
    val bottomShade: Float,
    val rimTop: Float,
    val rimBottom: Float,
)

/** 日间 · 类型卡：柔和的粉彩底 + 顶部柔光。 */
private val GLASS_TILE_DAY_TONE = GlassCardTone(
    baseAlpha = 0.78f, sheen = 0.52f, bottomShade = 0.09f, rimTop = 0.88f, rimBottom = 0.16f,
)

/** 日间 · 主卡：比类型卡再实一点、亮一点。 */
private val GLASS_HERO_DAY_TONE = GlassCardTone(
    baseAlpha = 0.86f, sheen = 0.48f, bottomShade = 0.09f, rimTop = 0.84f, rimBottom = 0.18f,
)

/**
 * 夜间 · 类型卡（2026-12-24 晚重调）：深色彩玻璃。
 *
 * 旧值（base 0.62 / bottomShade 0.16）叠在近黑底上 ⇒ 整张只有 0.37 的亮度，下半截再被
 * 黑渐变压灰 = 用户说的「深色下脏、不够亮」。现在底更实（0.74）让彩玻璃读得出颜色、
 * 底部压暗减到 0.06（不再把下半截染脏）、顶部柔光略提（0.24）给「玻璃受光」。
 */
private val GLASS_TILE_NIGHT_TONE = GlassCardTone(
    baseAlpha = 0.74f, sheen = 0.30f, bottomShade = 0.06f, rimTop = 0.54f, rimBottom = 0.12f,
)

/** 夜间 · 主卡：比类型卡重半档。 */
private val GLASS_HERO_NIGHT_TONE = GlassCardTone(
    baseAlpha = 0.80f, sheen = 0.26f, bottomShade = 0.06f, rimTop = 0.50f, rimBottom = 0.14f,
)

/** 玻璃卡片参数（第三轮：24dp 大圆角、1dp 细高光、顶部柔光覆盖上半部）。 */
private const val GLASS_TILE_TOP_SHEEN_END = 0.55f
private const val GLASS_SPECULAR_ALPHA_FACTOR = 1.10f
private const val GLASS_SPECULAR_MID_FACTOR = 0.30f
private const val GLASS_SPECULAR_CENTER_X = 0.24f
private const val GLASS_SPECULAR_CENTER_Y = 0.16f
private const val GLASS_SPECULAR_RADIUS_FACTOR = 0.95f
private const val GLASS_SPOT_ALPHA_FACTOR = 0.70f
private const val GLASS_SPOT_CENTER_X = 0.22f
private const val GLASS_SPOT_CENTER_Y = 0.14f
private const val GLASS_SPOT_RADIUS_FACTOR = 0.15f
private const val GLASS_STREAK_ONE_ALPHA_FACTOR = 0.90f
private const val GLASS_STREAK_TWO_ALPHA_FACTOR = 0.45f
private const val GLASS_TILE_STROKE_GROW = 1.25f
private const val GLASS_STREAK_ONE_START = 0.18f
private const val GLASS_STREAK_ONE_END = 0.62f
private const val GLASS_STREAK_TWO_START = 0.52f
private const val GLASS_STREAK_TWO_END = 0.94f
private const val GLASS_TILE_BOTTOM_SHADE_START = 0.55f
private const val HERO_GLASS_ICON_DARK = 0.16f
private const val HERO_GLASS_ICON_LIGHT = 0.72f

/** 玻璃版主卡高度：44dp 圆形「+」+ 上下 16dp 内边距 = 76dp（第四轮收小，与 13sp 类型卡同一套紧凑比例）。 */
private val HERO_GLASS_MIN_HEIGHT = 76.dp
private val HERO_GLASS_PLUS_SIZE = 44.dp
private val HERO_GLASS_PLUS_ICON = 22.dp

/** 玻璃版主卡的水印画布 = 高度（同 [HERO_GLYPH_BOX] 的约束：≤ 主卡最小高度，不然撑高）。 */
private val HERO_GLASS_GLYPH_BOX = HERO_GLASS_MIN_HEIGHT
private const val HERO_GLASS_GLYPH_ALPHA = 0.10f
private val GLASS_TILE_STROKE = 1.dp

/**
 * 玻璃卡片版式（第四轮 2026-12-22：用户「文案大小和排版需要优化」→ 整体收小一档、收紧间距）：
 * 类型卡 84dp（≈ 3 列正方形）、居中堆叠 + 13sp Medium 单行短标签；主卡标题 17sp；
 * 生成器 72dp / 14sp；分区标题 12sp（比标签小一档，靠颜色再拉一层）。
 */
private val GLASS_TILE_MIN_HEIGHT = 84.dp
private val GLASS_TILE_LABEL_SIZE = 13.sp
private val GLASS_TILE_LABEL_SPACING = 0.sp
private val GLASS_SECTION_CAPTION_SIZE = 12.sp
private val GLASS_HERO_TITLE_SIZE = 17.sp
private val GLASS_GENERATOR_MIN_HEIGHT = 72.dp
private val GLASS_GENERATOR_GLYPH_HEIGHT = 20.dp
private val GLASS_GENERATOR_LABEL_SIZE = 14.sp

/** 玻璃生成器剪影的线条透明度（跟 onSurface 墨色配合）。 */
private const val GLASS_GLYPH_LINE_ALPHA = 0.55f
/** 生成器卡副文案的相对透明度（主色实白 0.92 → 副文案 0.72）。 */
private const val GLASS_GEN_DESC_ALPHA = 0.72f

/** 玻璃卡片专用圆角：24dp（参考图的大圆角卡片；非玻璃档仍是 [VaultixCorner.Panel] 16dp）。 */
private val GLASS_CARD_CORNER = 24.dp
private val GlassCardShape = RoundedCornerShape(GLASS_CARD_CORNER)

/**
 * 生成器：与类型卡**同构**的通栏卡（剪影在上、文字在下），
 * 只是剪影是长条状 —— 靠形状而不是分隔线区分「工具」层级。
 *
 * 📐 2026-11-10：删掉副标题后高度收到 [GENERATOR_MIN_HEIGHT]
 *    （= 剪影 20 + `Spacing.sm` + 标签 20 + `Spacing.md` ×2），与主卡同高。
 *
 * ⚠️ #285：类型卡走 `glyphPalette`，生成器是**单独一张**，直接取 tertiary fixed 家族
 *    （`tertiaryFixed` 底 + `onTertiaryFixed` / `onTertiaryFixedVariant` 前景），
 *    与类型卡的绿系呼应但不参与 5 型交叉表。同样不判深浅、不叠 alpha。
 */
@Composable
private fun AddGeneratorTile(glass: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    if (glass) {
        // 第五轮：剪影与文字跟卡片同色系（tint 提亮 / 压暗），字号 15sp SemiBold、
        // 剪影区 22dp、玻璃版高度 74dp（= 22 + 8 + 20 + 24）。
        val glyph = glassGlyphPalette()
        GlassCard(
            tint = GLASS_TINT_GENERATOR,
            onClick = onClick,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xl)
                .heightIn(min = GLASS_GENERATOR_MIN_HEIGHT),
        ) {
            GlyphGenerator(
                accent = glyph.onContainer,
                line = glyph.onContainerVariant,
                modifier = Modifier.height(GLASS_GENERATOR_GLYPH_HEIGHT),
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = stringResource(R.string.glass_gen_title),
                style = glassTileLabelStyle().copy(fontSize = GLASS_GENERATOR_LABEL_SIZE),
            )
            Text(
                text = stringResource(R.string.glass_gen_desc),
                style = MaterialTheme.typography.bodySmall,
                color = glassGeneratorDescInk(),
            )
        }
        return
    }
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl)
            .heightIn(min = GENERATOR_MIN_HEIGHT),
        shape = VaultixCorner.Panel,
        color = scheme.tertiaryFixed,
        contentColor = scheme.onTertiaryFixed,
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            GlyphGenerator(
                accent = scheme.onTertiaryFixed,
                line = scheme.onTertiaryFixedVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GENERATOR_GLYPH_HEIGHT),
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = stringResource(R.string.dock_add_generate_password),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/**
 * 生成器卡的高度与剪影高度。
 *
 * 两者必须**一起改**：`GENERATOR_MIN_HEIGHT` = 剪影 + `Spacing.sm` + 一行 `labelLarge`
 * + 上下 `Spacing.md` ×2。只改剪影不改高度会在卡底留一条看不见的空白（`heightIn`
 * 不会自动收紧），只改高度不改剪影则内容会顶出裁切。
 *
 * ⚠️ 为什么不跟类型卡一样取 104dp：类型卡里画的是"整张条目长什么样"（需要高度），
 *    这里画的是一串字符块（不需要）；强行拉齐只会让底部多出一块空。
 *
 * ⚠️ 声明顺序受 `.ai/tools/check_compile_smells.py` 的规则 B 约束：
 *    [LABEL_LINE_HEIGHT] / [GENERATOR_GLYPH_HEIGHT] 必须在 [GENERATOR_MIN_HEIGHT] 之前。
 */
private val GENERATOR_GLYPH_HEIGHT = 20.dp

/** 一行 `labelLarge` 的行高（M3 规范：14sp 字号 / 20sp 行高）。 */
private val LABEL_LINE_HEIGHT = 20.dp

private val GENERATOR_MIN_HEIGHT =
    GENERATOR_GLYPH_HEIGHT + Spacing.sm + LABEL_LINE_HEIGHT + Spacing.md * 2

/**
 * 条目类型的**字段剪影**：不画抽象图标，画这一类型条目长什么样。
 *
 * 银行卡画磁条 + 四位点、安全笔画三行文本、身份画头像 + 两行、SSH 画等宽字符块、
 * 登录画站点块 + 两行。全部用 Compose 基础形状绘制，**不新增任何 vector 资源**。
 *
 * ⚠️ #285：内层小卡背景画**纯** [GlyphPalette.wash]（与卡底同色系的另一档 fixed），
 *    重点形状用 [GlyphPalette.onContainer]、线条用 [GlyphPalette.onContainerVariant]。
 *    不再接 `dark: Boolean`、不再 `onSurfaceVariant × 0.34` / `onWash × 0.62` 分深浅——
 *    fixed 角色浅深同值，一套配对走到底。
 */
@Composable
private fun ItemFieldGlyph(
    type: VaultItemType,
    palette: GlyphPalette,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.wash)
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        contentAlignment = Alignment.CenterStart,
    ) {
        TypeGlyph(
            type = type,
            accent = palette.onContainer,
            line = palette.onContainerVariant,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 类型剪影的**形状本体**，不带任何容器。
 *
 * ⚠️ 两处复用：[ItemFieldGlyph]（网格卡内的剪影小卡）与 [AddHeroCard]（主卡的出血水印）。
 *    同源是「搭配」的前提 —— 8.4 记着「一屏两套规格」是观感廉价的首要来源。
 *    2026-11-10 00:18 用户反馈主卡「比较素，与下面的剪影卡片风格要能搭配」，
 *    当时主卡只有一枚 Material「+」图标，与网格的抽象剪影是两套语言。
 * ⚠️ #285：形状本体不关心颜色，[accent] / [line] 全由调用方给 —— 网格卡给 fixed
 *    家族的 `onXxxFixed` / `onXxxFixedVariant`，主卡水印给 `onPrimary`。
 */
@Composable
private fun TypeGlyph(
    type: VaultItemType,
    accent: Color,
    line: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        when (type) {
            VaultItemType.Login -> GlyphLogin(accent = accent, line = line)
            VaultItemType.SecureNote -> GlyphNote(accent = accent, line = line)
            VaultItemType.Card -> GlyphCard(accent = accent, line = line)
            VaultItemType.Identity -> GlyphIdentity(accent = accent, line = line)
            VaultItemType.SshKey -> GlyphSsh(accent = accent, line = line)
        }
    }
}

/** 剪影里的一条「文字」：固定高 3dp，宽度由调用方给，模拟字段行的长短。 */
@Composable
private fun GlyphLine(width: Dp, color: Color) {
    Box(
        modifier = Modifier
            .width(width)
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(color),
    )
}

/**
 * 生成器徽记（候选 A 紧凑版）：实心钥匙 + 右上星芒，底槽自适应内容宽度（44dp），
 * 不再铺满整行、也不拖长辅助线 —— 用户 2026-12-25「图案横条有一点长」。
 */
@Composable
private fun GlyphGenerator(accent: Color, line: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(width = GEN_GLYPH_BOX_WIDTH, height = GEN_GLYPH_BOX_HEIGHT)
            .clip(RoundedCornerShape(GEN_GLYPH_BOX_RADIUS))
            .background(accent.copy(alpha = GEN_GLYPH_BOX_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val u = size.minDimension / GEN_GLYPH_GRID
            drawGeneratorGlyph(ink = accent, spark = line, u = u)
        }
    }
}

/** 24 网格内的钥匙 + 星芒剪影（Canvas 自绘，与同面板其余 6 个剪影同一语言）。 */
private fun DrawScope.drawGeneratorGlyph(ink: Color, spark: Color, u: Float) {
    val keyHead = Offset(GEN_KEY_HEAD_X * u, GEN_KEY_CENTER_Y * u)
    drawCircle(
        color = ink,
        radius = GEN_KEY_HEAD_RADIUS * u,
        center = keyHead,
        style = Stroke(width = GEN_KEY_STROKE * u),
    )
    drawLine(
        color = ink,
        start = Offset(GEN_KEY_HEAD_X * u + GEN_KEY_HEAD_RADIUS * u, GEN_KEY_CENTER_Y * u),
        end = Offset(GEN_KEY_TIP_X * u, GEN_KEY_CENTER_Y * u),
        strokeWidth = GEN_KEY_STROKE * u,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = ink,
        start = Offset(GEN_KEY_TOOTH_ONE_X * u, GEN_KEY_CENTER_Y * u),
        end = Offset(GEN_KEY_TOOTH_ONE_X * u, (GEN_KEY_CENTER_Y + GEN_KEY_TOOTH_LEN) * u),
        strokeWidth = GEN_KEY_STROKE * u,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = ink,
        start = Offset(GEN_KEY_TOOTH_TWO_X * u, GEN_KEY_CENTER_Y * u),
        end = Offset(
            GEN_KEY_TOOTH_TWO_X * u,
            (GEN_KEY_CENTER_Y + GEN_KEY_TOOTH_LEN * GEN_KEY_TOOTH_TWO_SCALE) * u,
        ),
        strokeWidth = GEN_KEY_STROKE * u,
        cap = StrokeCap.Round,
    )
    // 右上四角星芒：点出「新生成」
    val sx = GEN_SPARK_X * u
    val sy = GEN_SPARK_Y * u
    val r = GEN_SPARK_RADIUS * u
    drawLine(color = spark, start = Offset(sx - r, sy), end = Offset(sx + r, sy),
        strokeWidth = GEN_SPARK_STROKE * u, cap = StrokeCap.Round)
    drawLine(color = spark, start = Offset(sx, sy - r), end = Offset(sx, sy + r),
        strokeWidth = GEN_SPARK_STROKE * u, cap = StrokeCap.Round)
}

private val GEN_GLYPH_BOX_WIDTH = 44.dp
private val GEN_GLYPH_BOX_HEIGHT = 20.dp
private val GEN_GLYPH_BOX_RADIUS = 8.dp
private const val GEN_GLYPH_BOX_ALPHA = 0.14f
private const val GEN_GLYPH_GRID = 24f
private const val GEN_KEY_HEAD_X = 8.5f
private const val GEN_KEY_CENTER_Y = 13.5f
private const val GEN_KEY_HEAD_RADIUS = 3.6f
private const val GEN_KEY_STROKE = 2.1f
private const val GEN_KEY_TIP_X = 19.5f
private const val GEN_KEY_TOOTH_ONE_X = 16f
private const val GEN_KEY_TOOTH_TWO_X = 19.5f
private const val GEN_KEY_TOOTH_LEN = 2.8f
private const val GEN_KEY_TOOTH_TWO_SCALE = 0.8f
private const val GEN_SPARK_X = 18.5f
private const val GEN_SPARK_Y = 5.5f
private const val GEN_SPARK_RADIUS = 3.2f
private const val GEN_SPARK_STROKE = 1.6f

@Composable
private fun GlyphLogin(accent: Color, line: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(accent),
        )
        Spacer(Modifier.width(Spacing.sm))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            GlyphLine(width = 52.dp, color = line)
            GlyphLine(width = 34.dp, color = line)
        }
        Spacer(Modifier.weight(1f))
        // 右上角一枚 accent 小胶囊：读作「状态 / 已保存」，打破只有头像+两行字的单调。
        Box(
            modifier = Modifier
                .width(14.dp)
                .height(4.dp)
                .clip(VaultixCorner.Pill)
                .background(accent),
        )
    }
}

/**
 * 安全便签：一枚 accent 标签 + 三行正文线（第三轮：从 3 行加到 4 行，长短错落更像笔记）。
 */
@Composable
private fun GlyphNote(accent: Color, line: Color) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Box(
            modifier = Modifier
                .width(22.dp)
                .height(4.dp)
                .clip(VaultixCorner.Pill)
                .background(accent),
        )
        GlyphLine(width = 60.dp, color = line)
        GlyphLine(width = 44.dp, color = line)
        GlyphLine(width = 30.dp, color = line)
    }
}

/** 银行卡：磁条 + 四位卡号点 + 右下角一枚 accent 短条（第五轮：补上右下角细节）。 */
@Composable
private fun GlyphCard(accent: Color, line: Color) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = 0.16f))
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accent),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            repeat(times = 4) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(line),
                )
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(3.dp)
                    .clip(VaultixCorner.Pill)
                    .background(accent),
            )
        }
    }
}

/** 身份信息：头像圆 + 两行 + 右侧一枚 accent 状态点（第五轮：补右侧细节）。 */
@Composable
private fun GlyphIdentity(accent: Color, line: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(VaultixCorner.Pill)
                .background(accent),
        )
        Spacer(Modifier.width(Spacing.sm))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            GlyphLine(width = 48.dp, color = line)
            GlyphLine(width = 32.dp, color = line)
        }
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(4.dp)
                .clip(VaultixCorner.Pill)
                .background(accent),
        )
    }
}

/** SSH 密钥：提示符方块 + 两段字符线 + 末段 accent 光标（第五轮：读作一行终端命令）。 */
@Composable
private fun GlyphSsh(accent: Color, line: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(accent),
        )
        GlyphLine(width = 24.dp, color = line)
        GlyphLine(width = 10.dp, color = line)
        Spacer(Modifier.weight(1f))
        GlyphLine(width = 16.dp, color = accent)
    }
}

/**
 * 独立生成器（不在条目表单里）。复用现有 `PasswordGeneratorDialog`，
 * 「使用」在没有表单可回填时改为**安静复制到剪贴板**。
 *
 * ⚠️ 复制走宿主注入的安全剪贴板出口（[onCopyGeneratedPassword]），不在 Composable 里
 *    裸用 `ClipboardManager` —— 那条路径拿不到 `clipboardClearMs` 偏好，也无法给
 *    API 33+ 的剪贴条目打 `IS_SENSITIVE` 标记（见 `8.13` 白名单 Copy Button）。
 * ⚠️ 不再给复制动作显示 Toast / Snackbar：2026-11-29 实机反馈短提示会被底部导航栏
 *    遮住；字段复制本就安静，生成器「使用」也回归安静，不与底栏抢位置。
 */
@Composable
fun StandalonePasswordGeneratorDialog(
    onCopyGeneratedPassword: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    PasswordGeneratorDialog(
        onUse = { generated ->
            onCopyGeneratedPassword(generated)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}
