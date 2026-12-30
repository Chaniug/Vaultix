/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
import android.view.ViewParent
import android.view.Window
import android.view.WindowInsetsController
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
// ⚠️ `val barAlpha by animateFloatAsState(...)` 的 `by` 需要这个扩展运算符才能解包 `State<Float>`；
// 少它 ⇒ 编译器报 `Type 'State<Float>' has no method 'getValue(...)'`（看着像类型错，其实是缺 import）。
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.common.DialogTextButton

/**
 * **全屏编辑壳**：满宽标题栏 + 可滚动正文 + 满宽操作条，两条栏都**随滚动变透明**并**叠在正文之上**。
 *
 * ⚠️ 2026-09-13 第二轮用户反馈：「编辑条目 / 验证码条目不是全屏显示，看起来不舒服。」
 *
 * 这两个编辑界面原本都是 `AlertDialog` —— 居中卡片、宽度被平台硬限制在 ~280dp，
 * 而条目编辑表单有「身份 18 字段 + 自定义字段」，塞进那个宽度里必然局促、必须蜷着滚动。
 *
 * 现在统一成**整页**：`Dialog(usePlatformDefaultWidth = false)` + 全屏 `Surface`。
 * 为什么不直接用一条路由去承载：编辑是**模态**的（它必须阻断「编辑中又被别处改掉」），
 * 走路由就要自己在导航栈上模拟模态语义；`Dialog` 天然就是模态，且不改动导航图。
 *
 * ## 布局契约（三个区域）
 *
 * - **顶部** [TitleBar]：仅标题（2026-11-08 起不再画 ✕；关闭交给系统返回 / 点外部 /
 *   底栏「取消」，三条路径都走 [onDismiss]）。满宽、常驻不隐藏。
 * - **中部**：`weight(1f)` + `verticalScroll` —— 表单再长也不会把按钮顶出屏幕，
 *   且 `imePadding()` 在壳上统一处理，键盘弹出时输入框不会被遮；
 *   **两侧让位由 [contentClearance] 按实测 insets 算出**，正文首/末元素因此不会钻到栏底下。
 * - **底部** [ActionBar]：取消 / 确认。满宽、**常驻不随滚动位移**（仅背景随滚动淡出），
 *   **不改变正文让位**（见下节「为什么不做滚动隐藏」）。
 *
 * ## ⚠️ 上下两条栏的形态演进（七轮返工，别重走）
 *
 * | 轮次 | 形态 | 用户反馈 | 结论 |
 * |---|---|---|---|
 * | 一 | 满宽不透明色带，让位只算栏高 | 「上边标题部分和下方部分遮住了显示内容」 | 让位少算了 insets，真 bug |
 * | 二 | 满宽 + 随滚动淡出 | 「页面不沉浸，上下也不是透明」 | 淡出方向不对，M3 语义是 scrolled-under |
 * | 三 | **悬浮胶囊** | 「上方下方还有黑色的…造型不好看」 | ❌ **把问题弄严重了**（见下） |
 * | 四 | 胶囊缩短 | 「上下胶囊都好长，太碍眼了」 | ❌ `RoundedCornerShape(50)` 在扁容器上失效 |
 * | 五 | **满宽薄栏 + 渐变保护层** | 第六轮「白条大、不沉浸」 | 渐变尾段落在空白区＝没画，假透明 |
 * | 六 | 尾段移到内容侧 | 第七轮「还是不透明、遮内容」 | 渐变保护层本身多余，砍掉 |
 * | 七 | **满宽薄栏 + alpha 硬切**（对齐列表页） | — | ✅ 定稿：未滚动不透明 / 滚动后 `alpha 0` |
 *
 * **第三轮为什么反而更糟**：胶囊四周留了白，恰好把 `Dialog` 窗口的**黑色背景**露出来。
 * 黑带从来不是栏的形状问题 —— 真根因在窗口层，见 [Dialog] 内容里那段说明。
 * **满宽栏反而能盖住它**，这是"改成胶囊后黑带更明显"的全部原因。
 *
 * **第四轮为什么形状不成立**：`RoundedCornerShape(Int)` 是**百分比**语义。本壳里栏是
 * 「宽满屏 × 高 48~72dp」的扁容器，50% 半径被**高度钳死** ⇒ 两端半圆、中间一大段直线
 * ⇒ 观感是**扁椭圆枕头**。M3 里没有任何组件用这种形状；它只在"宽高接近"的元素上成立
 * （FAB、Chip、列表页底栏的方形「+」按钮）。
 *
 * **第五~六轮为什么还没对**：渐变保护层是个"假保护"。不透明段恒等于 `inset + 栏体`，
 * 尾段无论放在层底还是内容侧，都只是"看起来淡出"，而用户要的是**和列表页一样——滚起来栏直接隐身**。
 * 第七轮砍掉渐变，改用 `alpha` 硬切，语义一次性对齐 [VaultixExpressiveTopBar]：
 * 未滚动不透明（盖住状态栏/手势条 + 不压正文），滚动后 `alpha 0` 整条隐身、内容从下方穿过。
 *
 * ## 定稿形态的依据（官方 edge-to-edge 指南）
 *
 * [developer.android.com/design/ui/mobile/guides/layout-and-content/edge-to-edge](https://developer.android.com/design/ui/mobile/guides/layout-and-content/edge-to-edge)
 *
 * - **Do**：系统栏保持半透明，让 UI 从下方滚过；
 * - **Do**：小顶栏不吸顶时，加**与背景匹配的**保护层 —— 本壳用 `surface` 同色实体底代替渐变；
 * - **Don't**：叠加多层保护层 ⟹ 只有一层不透明底色，**不加** scrim、不加第二层色块。
 *
 * ## 为什么不做滚动隐藏（2026-11-08 第八轮，别再加回来）
 *
 * 此前底栏借 `BottomAppBarDefaults.exitAlwaysScrollBehavior` 的 `heightOffset` 做收起，
 * 用户报「内容长、滑动时下方取消/保存两个按钮跟着滑动错位」。三条根因叠加：
 *
 * 1. **语义用反**：M3 官方 `BottomAppBarLayout` 把负值 `heightOffset` **加到布局高度**
 *    （`placeable.height + offset`）让栏从底部裁剪，`place(0, 0)` 不动；本壳却直接当
 *    `translationY` ⇒ 负值变成**整条栏向上平移**，飘进正文。
 * 2. **下界没设**：官方在 `layout` 里设 `heightOffsetLimit = -栏高`；本壳既没用组件本体、
 *    也没自己设，`rememberBottomAppBarState()` 默认 `-Float.MAX_VALUE` ⇒ 长表单滚动量
 *    无限累积，滚上千 px 栏就被拖上千 px —— 这正是「内容比较长」才复现的原因。
 * 3. **按钮与背景分离**：`backgroundAlpha` 只作用于 `.background(...)`，按钮不受影响
 *    ⇒ 滚动后底色透明、只剩两个按钮在飘，看起来就是「按钮跟着滑」。
 *
 * 决策：**砍掉整套位移隐藏，底栏常驻不动**，保留 9-21 定稿的 alpha 硬切。
 * 保存是这张表单唯一的出口，本就不该随滚动跑掉；用户 9-21 也明确「不要这些效果」。
 * 若将来确要恢复，必须同时补齐 `heightOffsetLimit`、改用**高度收缩**而非平移、
 * 并让按钮随整条栏一起收起 —— 三者缺一就会重现本 bug。
 *
 * ## 常见改动误区
 *
 * - 改 [TITLE_BAR_HEIGHT] / [ACTION_BAR_HEIGHT] 却忘了同步 [TitleBar] / [ActionBar]
 *   里 `Row` 的 `vertical = BAR_VERTICAL_PADDING` ⟹ 正文让位偏，退化成第一轮的 bug；
 * - 给两条栏重新加"渐变保护层" ⟹ 回到第五~六轮的假透明，用户已明确「不要这些效果」；
 * - 试图用 `Modifier.blur` 做保护层 ⟹ minSdk 26 上 API 31- 是 no-op、离屏渲染掉帧、OLED 下模糊纯黑仍是纯黑。
 *
 * @param title 顶栏标题。
 * @param onDismiss 关闭（系统返回 / 点外部 / 底栏「取消」）——调用方需自行处理「保存中不许关」。
 * @param onConfirm 底部主操作；[confirmEnabled] 为 `false` 时置灰（例如保存中）。
 * @param confirmLabel 底部主操作文案。
 * @param confirmEnabled 主操作是否可用。
 * @param destructive 破坏性操作（如验证码编辑里的「移除」）；为 `null` 时不画，排在「取消」左侧。
 * @param content 表单正文（[ColumnScope]，纵向排列；需要横排时内部自己套 `Row`）。
 */
/**
 * 「放弃未保存修改？」确认框（两个全屏表单共用）。
 *
 * ## 2026-11-05：为什么这道闸门要放在**调用点**而不是壳里
 *
 * [FullScreenDialogShell] 的 `onDismiss` 同时服务系统返回、点外部和底部「取消」
 * （2026-11-08 前另有顶部 ✕，共四条），这些路径此前全部直通 —— 填了一屏字段后按
 * 返回，输入立即消失。✕ 移除后闸门逻辑不变：三条路径仍共用这一个 `onDismiss`。
 * 但壳**不知道表单有没有被改过**（参数已有 7 个，正卡在 detekt `LongParameterList`
 * 的上限，不能再加一个 `dirty`）。⇒ 由两个调用点各自判脏、共用这一个确认框。
 *
 * 判据是「壳不拦、调用方拦」：不要在这里接 `BackHandler`，否则会和 `Dialog` 自己的
 * `onDismissRequest` 抢事件。
 *
 * ## ⚠️ 这道闸门只该拦「会丢掉**已保存内容**」的关闭（2026-11-10 用户拍板）
 *
 * 用户原话：「新建银行卡条目返回时会提醒是否放弃修改，其他条目创建的时候返回并不会提示，
 * 这个也不要提示，返回就取消保存即可，无需二次确认询问。」
 *
 * ⇒ **新建**（条目还没有 id）一律直通：用户点「取消」的语义本来就是"不要了"，
 *   再问一次是在质疑他自己刚做的决定。**编辑**才拦 —— 那里误关丢的是库里已有的数据。
 *   调用点用 `initial.id.isNotBlank()` 区分这两态，见 `ItemFormDialog`。
 * ⚠️ 另有一条同类误报已一并修掉：判脏基线取「打开表单时的快照」而非 `initial`。
 *   否则表单初始化时的补全（空的卡/身份/SSH 段、自动推导的 SSH 指纹）会被算成"用户改动"。
 */
@Composable
fun DiscardChangesDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.discard_changes_title)) },
        text = { Text(stringResource(R.string.discard_changes_message)) },
        // ★ 2026-11-10：动作按钮统一走共用组件（#284 订正：规格单点真源；
        //   旧「intrinsic 缩进撑宽 / 逐字竖排」归因已被反编译证伪）。
        confirmButton = {
            DialogOutlinedActionButton(
                text = stringResource(R.string.discard_changes_confirm),
                onClick = onConfirm,
                contentColor = MaterialTheme.colorScheme.error,
            )
        },
        dismissButton = {
            DialogTextButton(
                text = stringResource(R.string.action_continue_edit),
                onClick = onDismiss,
            )
        },
    )
}

/**
 * 「关闭前先判脏」的**统一闸门**，返回可直接交给 [FullScreenDialogShell.onDismiss] 的回调。
 *
 * 抽出来有两个理由：
 * ① 两个全屏表单（条目编辑 / 验证码编辑）不该各写一份，否则文案与判据必然漂移；
 * ② [ItemFormDialog] 贴着 detekt `LongMethod ≤150`，把状态与确认框放在这里，
 *    调用点只多一行 `rememberDiscardGate(...)`（命名按 Compose 惯例用 remember 前缀，
 *    因为它返回一个会随组合存活的回调）。
 *
 * @param saving 保存中一律不许关（沿用调用方原有的守卫）。
 * @param isDirty 每次点击时现算，不在组合期缓存快照 —— 表单状态每帧都可能变。
 */
@Composable
fun rememberDiscardGate(
    saving: Boolean = false,
    isDirty: () -> Boolean,
    onDismiss: () -> Unit,
): () -> Unit {
    var showConfirm by rememberSaveable { mutableStateOf(false) }
    if (showConfirm) {
        DiscardChangesDialog(
            onConfirm = {
                showConfirm = false
                onDismiss()
            },
            onDismiss = { showConfirm = false },
        )
    }
    return {
        if (!saving) {
            if (isDirty()) showConfirm = true else onDismiss()
        }
    }
}

@Composable
fun FullScreenDialogShell(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmLabel: String,
    confirmEnabled: Boolean,
    /** 破坏性操作（如验证码编辑里的「移除」）；为 `null` 时不画，排在「取消」左侧。 */
    destructive: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // ⚠️⚠️ 2026-09-21 第九轮：**这里不能取 `LocalView.current`**。
    // 本函数体运行在**外层**（Activity）的 composition 里；在 `Dialog { }` 之前取的 `LocalView`
    // 是 **Activity 的 view**，它的 parent 链里根本没有 `DialogLayout`
    // ⇒ 窗口查找恒为 `null` ⇒ 整段系统栏逻辑（窗口背景 / 对比度遮罩 / **图标深浅**）
    //    **从来没有执行过**。真机取证：编辑对话框窗口的 `mAttrs` 里连 `apr=` 这一行都没有
    //    （`apr=LIGHT_STATUS_BARS` 缺失 ⇒ 图标是浅色 ⇒ 白图标压白底 = "一层白遮住"）。
    // 取 Dialog 自己的 view 必须放到 `Dialog { }` 的内容里，见下面 [dialogView]。
    //
    // ⚠️ 判「状态栏图标该用深色还是浅色」**不能看系统深色模式**，要看**我们实际画出来的底色**。
    // 2026-09-13 第三轮用户反馈：「状态栏沉浸的时候，**浅色模式下**状态栏的显示效果才有问题」
    // ——上一版我用的是 `isSystemInDarkTheme()`，而本 App 有**自己的主题设置**（浅色/深色/跟随系统
    // + OLED 纯黑 + 动态取色）：App 设成浅色、系统是深色时，图标被判成"浅色"，白图标压在白底上
    // 就是"看不见/像被遮住"。
    // 取 `surface` 的亮度最可靠 —— 它与真正渲染出来的底色永远一致（含 OLED / 动态取色）。
    val surface = MaterialTheme.colorScheme.surface
    val surfaceArgb = surface.toArgb()
    val lightSurface = surface.luminance() > 0.5f

    // 底栏常驻不动（2026-11-08 第八轮）：滚动只让两条栏的**背景**淡出，不位移。
    // 曾经借 M3 `heightOffset` 做收起，长表单里按钮会跟着飘 —— 见文件头「为什么不做滚动隐藏」。

    Dialog(
        onDismissRequest = onDismiss,
        // ⚠️ 2026-09-13 第二轮用户反馈：「全屏的时候上下不沉浸」。
        // `Dialog` 的窗口默认会**避开系统栏**（decorFitsSystemWindows = true）⇒ 全屏 Surface
        // 铺不到状态栏与手势条，那两条露出的是弹窗遮罩的灰底 —— 看起来就是上下"缺了一块"。
        // 关掉它让内容真正 edge-to-edge，再由壳自己按 insets 留出让位（与列表页顶栏的做法一致）。
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // ⚠️ **2026-09-20 第五轮：黑带的真根因在这里，不在栏的形状。**
        // （三次返工才定位到，前两次都改错了地方，第二次还把问题弄严重了。）
        //
        // 用户连续两轮截图里都有「上下黑色的带子」。错判过两次：
        //   ① 以为是不透明色带的观感问题 ⇒ 改成随滚动淡出（第二轮）；
        //   ② 以为是形状问题 ⇒ 改成悬浮胶囊（第三轮）。**第二次把问题弄严重了** ——
        //      胶囊四周留白，恰好让窗口的黑色从留白处露出来。
        //
        // 真根因两条：
        //   A. `targetSdk ≥ 35` 起，`window.statusBarColor` / `navigationBarColor`
        //      **是 no-op**（Android 15 改为强制 edge-to-edge，旧 API 失效）。下面原本那两行
        //      赋值是**死代码** —— 而 `@Suppress("DEPRECATION")` 把"它已不生效"这个信号
        //      也一起压掉了，所以一直没被发现。
        //   B. `Dialog` 的窗口类型是 `TYPE_APPLICATION_PANEL`，**不继承 Activity 的
        //      edge-to-edge / systemUiVisibility**；它的 window background **来自主题 =
        //      黑色**。只要窗口顶/底留了白（胶囊方案正是如此），黑色就露出来。
        //      ⇒ 满宽栏反而能盖住它，这是"改成胶囊后黑带更明显"的全部原因。
        //
        // 修法两条，缺一不可：
        //   ① 把**窗口背景**换成 `surface`。⚠️ **不是 `transparent`** —— 设透明只是"不再
        //      遮挡"，而 API 35+ 在三键导航下仍会按 window background 叠一层 **80% 遮罩**，
        //      结果还是近黑。设成 `surface` 后，遮罩叠在**与页面同色**的底上，得到的是
        //      "同色的加深"，符合官方 edge-to-edge 的「保护层必须匹配背景 pane」口径。
        //      为什么用 `setBackgroundDrawable` 而不是 `setBackgroundDrawableResource`：
        //      我们的底色是**运行时动态的**（浅色/深色/OLED 纯黑/动态取色），资源 id 表达
        //      不了；而 `decorView.setBackgroundColor` 只改 DecorView 层、**改不到 Window
        //      层**，遮罩仍按旧色算。
        //   ② 关掉**导航栏对比度遮罩**（`isNavigationBarContrastEnforced`，默认 `true`）。
        //      它会在三键导航下把导航栏压暗 20%，在底部制造一条"半黑带"——正是用户截图里
        //      底部那条。关掉后底部与顶部对称。（`isStatusBarContrastEnforced` 在 API 35+
        //      已是 no-op，无须碰。）
        // ⚠️⚠️ 必须在 **Dialog 内容里**取 `LocalView`：这里才是 Dialog 自己的 composition，
        // 取到的 view 挂在 `DialogLayout` 上（`DialogLayout extends AbstractComposeView
        // implements DialogWindowProvider`）⇒ 向上找窗口一定能命中。
        // 在外面取会拿到 **Activity 的** view，窗口查找恒为 null（第九轮踩的正是这个，见函数开头说明）。
        val dialogView = LocalView.current
        // ⚠️ 用"逐级向上找"而不是 `view.parent as? DialogWindowProvider`：后者只要中间多一层
        // 包装 ViewGroup 就返回 null，同样会**静默失效**（不报错、只是图标一直浅色）。
        val dialogWindow = findDialogWindow(dialogView.parent)

        SideEffect {
            val window = dialogWindow ?: return@SideEffect
            // ⚠️ `@Suppress("DEPRECATION")` 只压**局部**（不是整个 `SideEffect`）：
            // 作用域精确等于对那个旧 API 的调用，其余代码的废弃警告仍能正常报出来
            // —— 这次的教训正是"用 suppress 把'这行已不生效'的信号一起压掉了"。
            @Suppress("DEPRECATION") // API 35 起 deprecated（edge-to-edge 语义变化），但它仍是
                                     // **唯一**能真正改 Window 层背景的 API，覆盖 minSdk 26~37 全区间。
            val backgroundDrawable = ColorDrawable(surfaceArgb)
            window.setBackgroundDrawable(backgroundDrawable)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
        }

        // ── ⚠️ 2026-09-21 第八轮：状态栏 / 导航栏的**图标深浅**要补设第二次 ──
        //
        // 用户反馈：「密码条目界面通知栏的颜色是正确的，但点开编辑后，通知栏和底部的颜色都不对，
        // 感觉有一层白色遮住了这个。」逐像素取证（`.workbuddy/memory/2026-09-21.md`）结论：
        //   - 编辑页状态栏**底色**与详情页完全一致（都是 `surface` = `#FBF7FF`）；
        //   - 但**前景图标**是"比底色更白"的浅色（归一化放大 4× 后可见）⇒ 系统栏图标被当成
        //     "深色背景"处理（`isAppearanceLightStatusBars = false`），白图标压白底，
        //     看起来就是"一层白盖住了"。
        //
        // 为什么单次设置不生效：**Dialog 窗口在 `show()` / 首帧布局时会重新应用一整套系统栏外观，
        // 把我们在 composition 阶段设的值覆盖掉**（本 App 的 Dialog 主题
        // `android:Theme.Material.Light.NoActionBar` 未写 `windowLightStatusBar` ⇒ 默认浅色图标）。
        // 佐证：Compose 官方文档与社区范例都是在 `LaunchedEffect` 里、用 `window.decorView` 设，
        // 而不是在 composition 阶段用内容 view 设（见 `2026-09-21.md` 的检索记录）。
        //
        // ⇒ 用**三处幂等补设**覆盖所有时序（设了不会错，只是重复）：
        //   ① 本效果立即设一次（key 含 window 与 lightSurface，主题切换会重设）；
        //   ② `decorView.post {}` —— 等本帧布局跑完再设（此时窗口外观已应用完）；
        //   ③ `OnAttachStateChangeListener` —— 窗口真正 attach 时再设一次。
        // ⚠️ 判据仍是"**我们实际画出来的底色**"（`surface` 的亮度），不是系统深色模式 ——
        // 本 App 有自己的主题设置，浅色 App + 深色系统时按系统判会得到相反的结论。
        DisposableEffect(dialogWindow, lightSurface) {
            val window = dialogWindow ?: return@DisposableEffect onDispose { }
            window.setSystemBarIconAppearance(lightSurface)
            val decor = window.decorView
            val listener = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) =
                    window.setSystemBarIconAppearance(lightSurface)

                override fun onViewDetachedFromWindow(v: View) = Unit
            }
            decor.addOnAttachStateChangeListener(listener)
            decor.post { window.setSystemBarIconAppearance(lightSurface) }
            onDispose { decor.removeOnAttachStateChangeListener(listener) }
        }
        Surface(modifier = Modifier.fillMaxSize()) {
            // ── 2026-09-16：从 `Column`（标题栏 / 正文 / 底部条三者平铺、互不重叠）
            // 改为 `Box` **叠加**，让正文从标题栏与底部条**下面穿过**。
            //
            // 用户的观察：「新建条目的内容里面，上边和下边不是透明的」，滚动时顶部的卡片
            // 被标题栏**硬裁断**、底部同理 —— 那次改「整页全屏」其实只做了一半：
            // **窗口**变全屏了，但内容层没做穿越效果，所以"全屏"根本体现不出来。
            //
            // ⚠️ 为什么要让位（而不是让内容真的一路顶到屏幕边）：标题栏与底部条是
            // **不透明**的（否则内容与按钮会叠在一起看不清）⇒ 内容必须预留它们的高度，
            // 否则首帧就会钻到按钮底下。
            // ⚠️ 高度用常量而不是 `onGloballyPositioned` 实测：后者的首次组合拿不到值，
            // 会先按 0 让位、再跳一次 —— 那种一跳比"数值不精确"更难看。
            Box(modifier = Modifier.fillMaxSize().imePadding()) {
                // ── 让位高度 = 系统栏内边距 + 栏的**垂直总占位**（**不是**只让栏体高）。
                //
                // ⚠️ 2026-09-20 第一轮用户反馈：「新建密码条目 / 验证码 / 卡包界面，不透明，
                // 上边标题部分和下方部分遮住了显示内容。」
                // 根因就在这里：两条栏的 modifier 链是「栏底色 → insets padding → 自身 padding」，
                // **实际占位 = 系统栏内边距 + 栏体高**；而正文此前只让了一个"纯栏高"常量
                // ⇒ 正文首/末元素正好钻到那条**不透明**色带底下。
                // 顶部少让一个状态栏（普通机型 24~48dp），底部少让一个手势条（24~48dp）。
                //
                // 让位改用**实测**而不是常量相加：状态栏/手势条高度随机型、分屏、折叠屏
                // 变化，`栏高 + 常量` 只是把误差从"少让"变成"多让"，换个机型还会偏。
                // 这里读的是与两条栏**同一份** [WindowInsets]，两者因此永远对齐。
                //
                // ⚠️ 仍保留常量作为**下限兜底**：极端情况下 insets 可能为 0（如全屏/桌面模式），
                // 那时不能退化成"零让位"，否则内容会直接压在按钮上。
                val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                // ── ⚠️ 2026-09-21 第七轮：两条栏的透明度改用**列表页那套语义** ──
                //
                // 用户原话：「编辑和新建条目页面还是和密码页面以及验证码页面的风格不一致，
                // 滑动不透明，打开上下留白的部分遮住了主要的内容。」
                //
                // 根因是**两套语义并存**：列表页 / 验证码页用的 [VaultixExpressiveTopBar] 是
                // 「未滚动不透明 → 滚动后 `alpha 0` 全透明」，而本壳此前用的是
                // 「满宽不透明栏 + **渐变保护层**」，且**不随滚动改变**。三处后果恰好对应
                // 用户的三句抱怨：
                //   ① 观感不一致 —— 列表页滚起来栏会"隐身"，这里却是一条常驻色带；
                //   ② "滑动不透明" —— 渐变的半透明尾段在滚动时一直盖在内容上；
                //   ③ "遮住内容" —— 渐变层哪怕只有不透明段，也会把正文首元素压在底下。
                //
                // ⇒ 砍掉渐变保护层，改成 alpha 硬切：语义与观感一次对齐。
                // ⚠️ 判据用 `ScrollState` 而非 `LazyListState` —— 本壳的正文是 `verticalScroll`。
                // ⚠️ 不透明段仍是 `inset + 栏高`（= [contentClearance]），所以"未滚动时卡片
                //    不会钻到栏底下"这条**没有变**；变的只是"滚动之后栏会隐身"。
                val scrollState = rememberScrollState()
                val collapseFraction = rememberScrollCollapseFraction(scrollState)
                val barAlpha by animateFloatAsState(
                    targetValue = if (collapseFraction < 0.5f) 1f else 0f,
                    animationSpec = tween(SHELL_BAR_FADE_MS),
                    label = "shell_bar_alpha",
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = Spacing.xl)
                        .padding(
                            // ⚠️ 让位只保证"不被栏遮住"，呼吸位另加；顶部与底部取值不同，
                            //    理由见 CONTENT_BAR_GAP_TOP 的 KDoc（2026-11-09 实测 40dp）。
                            top = contentClearance(statusBar, TITLE_BAR_HEIGHT) + CONTENT_BAR_GAP_TOP,
                            bottom = contentClearance(navBar, ACTION_BAR_HEIGHT) +
                                CONTENT_BAR_GAP_BOTTOM,
                        ),
                    content = content,
                )

                TitleBar(
                    title = title,
                    statusBarInset = statusBar,
                    backgroundAlpha = barAlpha,
                )
                ActionBar(
                    confirmLabel = confirmLabel,
                    confirmEnabled = confirmEnabled,
                    onDismiss = onDismiss,
                    onConfirm = onConfirm,
                    destructive = destructive,
                    navBarInset = navBar,
                )
            }
        }
    }
}

/**
 * 顶部标题栏：**满宽细栏，随滚动变透明**，常驻（不随滚动隐藏、不折叠）。
 *
 * ## 2026-09-21 第七轮：从「渐变保护层」改为「alpha 硬切」
 *
 * 此前本栏是「满宽不透明色带 + 渐变保护层」，且**不随滚动变** —— 与列表页
 * [VaultixExpressiveTopBar] 的「滚动即隐身」语义不一致，用户明确「不要这些效果」。
 *
 * 现在：栏底色就是 `surface` 实体色（覆盖状态栏区域 = 状态栏沉浸），整条按 [backgroundAlpha]
 * 在「不透明 ↔ 全透明」之间 200ms 硬切；[backgroundAlpha] 由外壳按滚动收起比例算出
 * （未滚动 = 1f，滚动过阈值 = 0f）。内容因此能从栏下方穿过 → 沉浸。
 *
 * ⚠️ 背景在 status-bar padding **之前**绘制（对齐 [VaultixExpressiveTopBar]），
 * 这样不透明态能盖住状态栏区域、且状态栏图标判据（`lightSurface`）与栏底色一致。
 *
 * @param statusBarInset 状态栏内边距（实测值，与正文让位同一份）。
 * @param backgroundAlpha 栏整体透明度：未滚动 = 1f，滚动后 = 0f。
 */
@Composable
private fun BoxScope.TitleBar(
    title: String,
    statusBarInset: Dp,
    backgroundAlpha: Float,
) {
    // ⚠️ 用 `MaterialTheme.colorScheme.surface` 而**不是** `LocalContentColor`：
    // 壳里包着一层 `Surface`，本栏是其内容，画出来的底色才是栏该匹配的东西。
    val surface = MaterialTheme.colorScheme.surface
    // 栏高 = 状态栏 inset + 栏体，**与正文让位 [contentClearance] 同源**：
    // 未滚动时栏正好盖住状态栏与栏体、不压到正文首元素；滚动后整条 `alpha 0` 隐身。
    val barHeight = contentClearance(statusBarInset, TITLE_BAR_HEIGHT)
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .height(barHeight)
            // ⚠️ 背景在 status-bar padding **之前**绘制 → 覆盖到状态栏区域（状态栏沉浸）。
            .background(surface.copy(alpha = backgroundAlpha))
            .padding(top = statusBarInset)
            .padding(vertical = BAR_VERTICAL_PADDING),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 2026-11-08 起顶部不再画 ✕（系统返回 / 点外部 / 底栏「取消」已覆盖）。
                // 标题起点对齐正文卡片与底栏按钮的 24dp 边线，避免删掉 ✕ 后标题贴屏幕边。
                .padding(horizontal = Spacing.xl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }
}

/**
 * 底部操作条：**满宽细栏，随滚动变透明**，**常驻不随滚动位移**。
 *
 * ⚠️ 11-07 只改「左右对齐 16→24dp」与「按钮分列」，**刻意保留背景淡出**：
 *    09-20 用户反馈「滑动不透明、上下栏遮住内容」后才改成滚动后 alpha 0，
 *    关掉会把那个真机验证过的修复一起推翻。
 *
 * ## 2026-11-08 第八轮：移除滚动位移隐藏
 *
 * 此前借 M3 `BottomAppBarState.heightOffset` 做收起，长表单里「取消 / 保存」会跟着
 * 内容飘（语义用反 + 未设 `heightOffsetLimit` + 按钮不随背景淡出，三条叠加）。
 * 现在底栏固定在底部：保存是本表单唯一出口，不该随滚动跑掉。完整根因与
 * 「若将来要恢复必须同时补哪三件事」见文件头「为什么不做滚动隐藏」。
 *
 * ## ⚠️ 2026-09-21 第七轮：同样把「渐变保护层」换成「alpha 硬切」
 *
 * 与 [TitleBar] 同语义：栏底色 = `surface`，按 [backgroundAlpha] 在「不透明 ↔ 全透明」间切换。
 * [backgroundAlpha] 由外壳按**内容滚动**算，**不叠加任何位移动画**；
 * 即：内容往上推（看后面的内容）时底色隐身、内容从下方穿过，与列表页 / 验证码页一致。
 * 按钮始终留在原位可点 —— 底色透明不等于整条栏消失。
 *
 * ⚠️ **不改变正文让位**：[ACTION_BAR_HEIGHT] 恒定计入 `contentPadding`。让位是静态
 * padding、无法随滚动变；少让则末元素被栏盖住（= 用户已报过的老 bug），多让最多
 * 是末尾略带留白。
 *
 * @param navBarInset 手势条内边距（实测值，与正文让位同一份）。
 * @param backgroundAlpha 栏**背景**透明度：未滚动 = 1f，滚动后 = 0f（按钮不受影响）。
 */
@Composable
private fun BoxScope.ActionBar(
    confirmLabel: String,
    confirmEnabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    destructive: (@Composable () -> Unit)?,
    navBarInset: Dp,
) {
    // 2026-12-24 UI 打磨（方案 B）：满宽纯 surface 实底（浅白/深黑硬切）改为
    // 与主界面底栏同语言的悬浮圆角半透明胶囊；常驻不随滚动淡出，保存始终在拇指区。
    // 栏高与正文让位 [contentClearance] 保持同源不变，正文不会压到胶囊。
    val barHeight = contentClearance(navBarInset, ACTION_BAR_HEIGHT)
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(barHeight)
            .padding(bottom = navBarInset)
            .padding(horizontal = Spacing.xl, vertical = BAR_VERTICAL_PADDING),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .shadow(elevation = 8.dp, shape = shape, clip = false)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f))
                .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
                .padding(horizontal = Spacing.md, vertical = Spacing.xs),
            // 11-07：改前三个按钮全挤在 Arrangement.End 右侧，左半条栏空着，
            // 且左右边距 16dp 与正文 24dp 不同 ⇒ 按钮与表单永远对不齐。
            // 现在「移除 / 取消」成组靠左、「保存」独自靠右，主次与位置都稳定。
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (destructive != null) {
                    destructive()
                    Spacer(Modifier.width(Spacing.xs))
                }
                // ⚠️ 2026-11-09：`OutlinedButton` → `TextButton`。改前「取消」与「保存」
                //    都有可见轮廓（一个描边、一个实心），并排时是**两个同强度的形状**，
                //    主次全靠颜色单挑。M3 里次要动作就是无框文字按钮 ——
                //    轮廓只留给"也需要被看见但不必强调"的那一档，不应该和主操作抢。
                //    ⚠️ 不要为了"让它更醒目"加回边框或提高字重：那正是这次要去掉的东西。
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
            Spacer(Modifier.width(Spacing.sm))
            // ⚠️ 2026-10-04 观感：主操作由 `TextButton` 改为 **filled `Button`**。
            //    此前「取消」与「保存」是**两个同规格文字按钮**，并排等重——
            //    而保存是这张表单唯一的出口，也是本页唯一"做完就走"的动作。
            //    两者同权重 = 用户每次都得重新读一遍哪个是主操作。
            //
            //    ⚠️ **不要给这里加 `heightIn(min = 48.dp)`**：
            //    M3 `Button` 的视觉高度是 40dp，但 `minimumInteractiveComponentSize`
            //    已把**触摸目标**撑到 48dp —— 栏体 [ACTION_BAR_HEIGHT] 仍是 56dp，
            //    放得下。强行再拉高只会让同栏的「取消」相对更矮、显得像次要残件。
            Button(onClick = onConfirm, enabled = confirmEnabled) {
                Text(confirmLabel)
            }
        }
    }
}

/**
 * 正文要为一条**满宽栏**让出的高度 = `系统栏内边距 + 栏体高`。
 *
 * ## ⚠️ 这个函数修的是一个真实 bug（2026-09-20 第一轮用户反馈）
 *
 * 「新建密码条目 / 验证码 / 卡包界面，不透明，上边标题部分和下方部分遮住了显示内容。」
 *
 * 两条栏的 modifier 链都是「栏底色 → insets padding → 自身 padding」
 * ⇒ 它们占据的高度是 **insets + 栏高**。
 * 而正文此前只让了**栏高**这一个常量，于是：
 *
 * | | 栏实际占位 | 正文让位 | 差额 |
 * |---|---|---|---|
 * | 顶部 | 状态栏 24 + 56 | 56 | **少让 24dp**（状态栏高的机型更多） |
 * | 底部 | 手势条 24 + 80 | 80 | **少让 24dp** |
 *
 * 正文首/末元素正好落在那条**不透明**色带底下 ⇒ 就是用户看到的"被遮住"。
 *
 * ## 为什么取实测 insets 而不是再加一个常量
 *
 * 状态栏/手势条高度随机型、分屏、折叠屏、分辨率而变（24 / 36 / 48dp 都见过）。
 * `栏高 + 常量` 只是把误差从"少让"换成"多让"，换台机型仍然偏。
 * 这里读的是与两条栏**同一份** insets，两者因此永远对齐。
 *
 * ## 为什么要 `maxOf` 兜底
 *
 * 极端情况下 insets 可能读到 0（全屏 / 桌面模式 / insets 尚未分发）。
 * 那时不能退化成"零让位"，否则内容直接压在按钮上 —— 同一个 bug 换个成因再来一次。
 * 故下限取栏自身高度。
 *
 * ## ⚠️ 入参 `barHeight` 的口径：始终是「该侧栏体总高」，**不含**系统栏内边距
 *
 * 第五轮栏回到满宽后，这个口径**又简化了**：不再有胶囊留白，`barHeight` 就是
 * "栏体自身高"（[TITLE_BAR_HEIGHT] / [ACTION_BAR_HEIGHT]）。公式与 `maxOf` 从头到尾没变过。
 *
 * ⚠️ **它与两条栏的不透明段长度必须一致**（都是 `inset + barHeight`）——
 * 这是"正文首/末元素不会钻到栏底下"的**全部依据**。
 *
 * @param systemBarInset 该侧的系统栏内边距。
 * @param barHeight 该侧**栏体**高（**不含**系统栏内边距）。
 */
internal fun contentClearance(systemBarInset: Dp, barHeight: Dp): Dp =
    maxOf(barHeight, systemBarInset + barHeight)

/**
 * 正文与两条栏之间的**呼吸间距**（在 [contentClearance] 之外另加）。
 *
 * ## 🔴 为什么必须补这一档（2026-09-28 用户反馈）
 *
 * 用户原话：「新建验证码页面和新建卡片的页面，顶部的部分和内容隔得是否太近了，
 * 内容分布感觉有点怪异」——**是真的，而且是"零间距"而不是"有点近"**。
 *
 * `contentClearance` 算出的正文让位**恰好等于两条栏占的高度**（`inset + 栏高`），
 * 它的职责只是"内容别钻到栏底下"，**从来不含任何呼吸位** ⇒ 第一张卡片精确地贴在
 * 标题栏的下边缘上。
 *
 * ⚠️ 对照本项目**同一个 App 内的既有节奏**：列表页 / 设置页的内容第一行是
 * [io.vaultix.vaultix.ui.settings.SettingsGroupTitle]，它自带 `top = Spacing.lg`（16dp）
 * ⇒ 那些页面"栏到内容"**有 16dp**，而新建/编辑页是 **0**。
 * 这就是"新建页看着和别处不一样、挤得慌"的量化来源 —— 不是审美分歧，
 * 是**漏用了一档项目自己已经在用的间距**。
 *
 * ## 为什么取 `Spacing.lg` 而不是随手 `12dp` / `20dp`
 *
 * 因为它**就是**列表页那一档（见上）。取同一个值，两类页面的纵向节奏才对得上；
 * 取别的值等于给"同一个 App 的两种页面"各定一套规格 —— 那正是 `8.4` 反复在防的漂移。
 *
 * ## 为什么底部也加
 *
 * 对称：顶部有 16dp、底部没有，会让"最后一张卡片贴死在按钮上"，
 * 与顶部的问题同源。加完之后，滚到底时末元素与底部栏之间同样有 16dp。
 * ⚠️ 加间距**只增不减**让位，故"内容不钻到栏下"这条不变式**依然成立**
 * （见 [contentClearance] 的 KDoc）。
 *
 * ## 🔴 2026-11-09 第二轮：16dp 的"呼吸位"在表单页实际是 **40dp**
 *
 * 用户反馈：「新建条目的标题与下方内容区块好像也存在了一定的空隙留白」。
 * 实物量下来确实是 40dp，不是 16dp —— 因为**两处叠加**：
 *
 * | 来源 | 高度 |
 * |---|---|
 * | 本常量（栏 → 正文） | 16dp |
 * | 名称输入自身（`TextField` 的容器留白 + 基线） | ~24dp |
 *
 * 而表单里**卡片 ↔ 卡片**只要 `Spacing.xl`(24dp)。于是标题离正文比正文自己内部还远
 * —— 间距阶梯倒挂：读者看到的是"标题与内容无关，卡片之间才是一伙的"。
 *
 * ⇒ 本常量降到 [Spacing.sm](8dp)：栏 → 身份区 ≈ 8 + 24 = **32dp**，
 *   与"页大标题 ↔ 第一段内容"该有的量级相符（远小于之前的 40，仍明显大于 24）。
 * ⚠️ 只降**顶部**：底部沿用 16dp，那里没有"自身留白"叠加，16dp 是真实值。
 */
private val CONTENT_BAR_GAP_TOP = Spacing.sm

/**
 * 正文与**底部**操作条之间的呼吸间距。
 *
 * 取 `Spacing.lg`(16dp) 的理由见 [CONTENT_BAR_GAP_TOP] 的 KDoc 上半段
 * （与列表页 / 设置页的 16dp 节奏一致）。
 * ⚠️ 底部**不收窄**：这里没有"元素自身留白"叠加，16dp 就是肉眼看到的 16dp。
 */
private val CONTENT_BAR_GAP_BOTTOM = Spacing.lg

/**
 * M3 按钮的**最小触摸目标高度**（`ButtonDefaults.MinHeight` / `IconButton` 的 48dp 规范值）。
 *
 * 提为具名常量是为了让下面两条高度公式**自解释** —— 裸写 `48.dp` 读不出"这是触摸目标下限"，
 * 而它恰恰是"栏体高不是随手定的"的全部理由。
 *
 * ⚠️ **必须声明在 [TITLE_BAR_HEIGHT] / [ACTION_BAR_HEIGHT] 之前**：Kotlin 顶层属性按
 * **声明顺序**初始化，被引用者先声明，否则编译报 `must be initialized`
 * （`.ai/tools/check_compile_smells.py` 的规则 B 专查这一类）。
 */
private val BUTTON_MIN_HEIGHT = 48.dp

/**
 * 栏体的垂直内边距。`IconButton`/`TextButton` 的 48dp 触摸目标 + 它 ×2 = 栏体高。
 *
 * ⚠️ **2026-09-21 第六轮：`Spacing.md`(12dp) → `Spacing.xs`(4dp)**，两栏由 72dp 收到 56dp。
 *
 * 用户第六轮原话：「下方保存和取消**占用的空间太大**了，一条很大很宽的白色横条，
 * 上方也是一整片的白色横条」。逐像素核对：底部白条实测约 87dp（含 inset），
 * 而里面**真正有内容的按钮只有 48dp** —— 多出来的 24dp 是纯留白
 * （上下各 `Spacing.md` = 12dp），栏体因此比内容高 **50%**。
 *
 * ⇒ 只去掉**超出的留白**，触摸目标不缩：4dp 是 `Spacing` 里最小的一档，
 * 恰好充当"按钮与栏边的呼吸位"，不再是肉眼可辨的一大块空白。
 * 与用户自己项目 Bastion 的 `NoteEditorTopBarHeight = 64.dp` 同量级
 * （见 `reference/bastion/.../AddEditNoteScreen.kt`）。
 *
 * ⚠️ **两个栏共用同一个值**（顶部与底部都是这一档）—— 一屏里两套间距规格是观感廉价的首要
 * 来源（`8.4`）。
 *
 * ⚠️ **三处联动铁三角**，改这个值时必须同步核对：① 本常量 ② [TitleBar] / [ActionBar] 里
 * `Row` 的 `padding(vertical = BAR_VERTICAL_PADDING)`（两处都直接读本常量，无需改）。
 *
 * ⚠️ 同样受"声明顺序"约束：它在下面两条高度公式里被引用，故排在它们之前。
 */
private val BAR_VERTICAL_PADDING = Spacing.xs

/**
 * 顶部栏体高（**不含**状态栏内边距）= [BUTTON_MIN_HEIGHT] 48dp + [BAR_VERTICAL_PADDING] ×2 = **56dp**。
 *
 * ⚠️ **2026-11-08 删掉顶部 ✕ 后，这个高度刻意保持不变**：原来 48dp 来自 `IconButton`
 * 的触摸目标，现在顶栏只剩一行 [Text]，但 56dp 仍要保留，理由有三：
 * ① 与底部 [ACTION_BAR_HEIGHT] 同档（一屏两套栏高 = `8.4` 说的观感廉价首要来源）；
 * ② 它是 [contentClearance] 让位公式的入参，改了就会让正文首元素钻到栏底下
 *    （第一轮那个"内容被遮住"的 bug）；
 * ③ 标题在 [TitleBar] 的 `Row` 里靠 `verticalAlignment = CenterVertically` 居中，
 *    56dp 给了它稳定的垂直节奏，不需要也不该缩到贴文字。
 *
 * ⚠️ 必须与 [TitleBar] 里 `Row` 的 `padding(vertical = BAR_VERTICAL_PADDING)` **严格对齐**：
 * 两处若不同步，正文让位就会偏，退化成第一轮那个"内容被遮住"的 bug。
 */
private val TITLE_BAR_HEIGHT = BUTTON_MIN_HEIGHT + BAR_VERTICAL_PADDING * 2

/**
 * 底部栏体高（**不含**手势条内边距）= `TextButton` 48dp + [BAR_VERTICAL_PADDING] ×2 = **56dp**。
 *
 * ⚠️ 同上，必须与 [ActionBar] 里 `Row` 的 `vertical = BAR_VERTICAL_PADDING` 严格对齐。
 *
 * ⚠️ 它还直接参与正文让位（[contentClearance]）读的是**同一个常量**，
 * 这正是"不透明段 ≡ 让位长度"恒等式成立的原因。
 */
private val ACTION_BAR_HEIGHT = BUTTON_MIN_HEIGHT + BAR_VERTICAL_PADDING * 2

/**
 * 上下两条栏「未滚动不透明 → 滚动后 `alpha 0` 全透明」的过渡时长。
 *
 * 对齐列表页 / 验证码页的 [VaultixExpressiveTopBar]（`ANIM_MS = 200`，200ms 补间），
 * 保证编辑壳与那两页观感同步：滚过阈值时栏与内容同一拍隐身。
 */
private const val SHELL_BAR_FADE_MS = 200

/**
 * 沿 view 树逐级向上找**本扇 Dialog 的窗口**。
 *
 * Compose 的 Dialog 把内容挂在 `DialogLayout` 上，而
 * `DialogLayout extends AbstractComposeView implements DialogWindowProvider`
 * （已核对 compose-ui 1.11.0-beta02 / 1.11.2 的字节码）⇒ 向上找一定能命中它。
 *
 * ⚠️ **不要**改回 `view.parent as? DialogWindowProvider`：那依赖"内容 view 的**直接**父级
 * 恰好是 DialogLayout"。一旦中间多插一层包装 ViewGroup，表达式就返回 `null`
 * ⇒ 整段系统栏逻辑**静默失效**（不崩溃、不报错，只是状态栏图标一直是浅色）。
 * 这正是第八轮"图标白到看不见"能被藏住这么久的原因。
 */
private tailrec fun findDialogWindow(node: ViewParent?): Window? = when (node) {
    is DialogWindowProvider -> node.window
    is View -> findDialogWindow(node.parent)
    else -> null
}

/**
 * 设置本窗口的状态栏 / 导航栏**图标深浅**。
 *
 * @param lightBars `true` = 系统栏背景是**浅色** ⇒ 图标要用**深色**
 *   （即 `APPEARANCE_LIGHT_STATUS_BARS` 的语义：声明"栏是亮的"）。
 *
 * ⚠️ 两条路径都走，覆盖 minSdk 26~37：
 *   - API 30+ 直接调 [WindowInsetsController.setSystemBarsAppearance]（最直接、无兼容层歧义）；
 *   - 其余版本走 [WindowCompat] 的兼容实现（内部落到 `SYSTEM_UI_FLAG_LIGHT_*`）。
 *
 * ⚠️ 控制器一律传 [Window.getDecorView]（**不是**内容 view）—— 与官方文档及社区范例
 * （Compose Unstyled 的 Dialog 文档、ProAndroidDev 的 edge-to-edge Dialog 一文）一致；
 * 传内容 view 在一些实现里会落到只影响该 view 的分支上。
 */
private fun Window.setSystemBarIconAppearance(lightBars: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        insetsController?.setSystemBarsAppearance(if (lightBars) mask else 0, mask)
    }
    WindowCompat.getInsetsController(this, decorView).apply {
        isAppearanceLightStatusBars = lightBars
        isAppearanceLightNavigationBars = lightBars
    }
}
