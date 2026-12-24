/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 主界面 Tab 容器，按 Bastion 主界面范式（「解锁即进主界面」，多库不占导航层）
 * 在 Vaultix 架构下重写，依据 Docs/progress/main-shell-migration.md 方案 A4：
 *   - **不带 `vaultId` 参数**：库是**筛选状态**（[ActiveVaultStore]），不是导航参数
 *     （Bastion `grep vaultId ui/main/` 零命中，已实证）；
 *   - Tab 集合 = 密码 / 验证码 / 卡包 / 设置 + 中央「+」（用户 2026-09-10 定稿）；
 *   - 二级页（条目详情 / 回收站 / 通行密钥 / 自动填充设置）仍走路由 push。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.ui.cardwallet.CardWalletScreen
import io.vaultix.vaultix.ui.common.FormTypeChoice
import io.vaultix.vaultix.ui.common.FormTypeChoiceSaver
import io.vaultix.vaultix.ui.glass.GlassOverlayHost
import io.vaultix.vaultix.ui.glass.GlassOverlayHostRender
import io.vaultix.vaultix.ui.glass.LocalGlassOverlayHost
import io.vaultix.vaultix.ui.glass.LocalLiquidGlassEnabled
import io.vaultix.vaultix.ui.glass.isLiquidGlassBlurSupported
import io.vaultix.vaultix.ui.glass.rememberLiquidGlassSource
import io.vaultix.vaultix.ui.glass.LocalLiquidGlassSource
import io.vaultix.vaultix.ui.glass.LocalTopBarBlurEnabled
import io.vaultix.vaultix.ui.glass.topBarBlurActive
import io.vaultix.vaultix.ui.items.ItemsScreen
import io.vaultix.vaultix.ui.settings.SettingsScreen
import io.vaultix.vaultix.ui.totp.TotpCodesScreen

/** 宽屏阈值（dp）：≥ 该宽度走 NavigationRail，否则走悬浮胶囊底栏。 */
private const val WIDE_SCREEN_MIN_WIDTH_DP = 600

/**
 * 主界面（解锁后的落点，对齐 Bastion「解锁即进 `Screen.Main`」）。
 *
 * 各 Tab 的库来源统一为 `ActiveVaultStore`（**单一活跃库**），本容器不持 `vaultId`。
 *
 * @param onOpenItem 打开条目详情（二级页，仍带 `vaultId` 路由参数）。
 * @param onOpenTrash 打开回收站。
 * @param onOpenFolders 打开「文件夹管理」（#199，⋮ 菜单「前往」组）。
 * @param onOpenPasskeys 打开通行密钥列表（验证码 Tab 内的入口，对齐 Bastion）。
 * @param onOpenAutofillSettings 打开自动填充设置（设置 Tab 二级页）。
 * @param onOpenImportExport 打开导入 / 导出二级页（设置 Tab 二级页）。
 * @param onLocked 该库被锁定：交由根导航收回到解锁页（本容器不再自持锁态判定）。
 * @param onSwitchVault 「切换密码库」出口（issue #96）：**只在存在多个库时**由宿主传入，
 *   单库时传 null 即整项隐藏（没有可切换的对象）。
 */
@Composable
fun MainShellScreen(
    onOpenItem: (VaultItem) -> Unit,
    onOpenTrash: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenPasskeys: () -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenImportExport: () -> Unit,
    /**
     * 设置 Tab 内的「密码库管理」二级页。
     *
     * 合并了原先三个回调（添加 Bitwarden 库 / 打开本地 KDBX 文件 / 点未解锁库去解锁）——
     * 它们现在都是那一页内部的**页内动作**，主壳只需要知道"怎么进那一页"。
     */
    onOpenVaultManagement: () -> Unit,
    /**
     * 设置 Tab 内的「解锁方式」二级页（2026-09-30 晚新增）。
     *
     * 与 [onOpenVaultManagement] 分开：**门锁是全局的**（管所有库），
     * 而库管理页管的是"逐个库"。此前两者同址（两行入口打开同一页），用户真机反馈
     * 「打开好像都是同一个页面，这不对吧」⇒ 各自成页。
     *
     * ⚠️ 同理不给默认值：漏接线要**编译不过**，而不是点了没反应。
     */
    onOpenUnlockMethod: () -> Unit,
    /**
     * 设置 Tab 内的「权限管理」二级页（2026-09-18 新增）。
     *
     * ⚠️ 必须由宿主接线 —— `SettingsScreen` 的 [onOpenPermissions][onOpenPermissions] 参数
     * **刻意不给默认值**，就是为了让这里漏接线时**编译不过**，而不是点了没反应。
     */
    onOpenPermissions: () -> Unit,
    /**
     * 设置 Tab 内的「关于」二级页（2026-09-28 新增）。
     *
     * ⚠️ 与 [onOpenPermissions] 同理必须由宿主接线 —— `SettingsScreen` 的
     * [onOpenAbout][onOpenAbout] 参数**刻意不给默认值**，漏接线时编译不过。
     */
    onOpenAbout: () -> Unit,
    /** 设置 Tab 内的「外观设计」二级页（主题 / 材质 / 条目显示）。 */
    onOpenAppearance: () -> Unit,
    /**
     * 去解锁**当前活跃库**（条目页空态里的兜底出口）。
     *
     * 与 [onSwitchVault] 分开：那个是「从多个库里挑一个」，单库时为 null（按纪律隐藏）；
     * 这个是「把这个锁着的库解开」，**与库数量无关**，单库用户同样需要。
     */
    onUnlockActiveVault: () -> Unit = {},
    onLocked: () -> Unit,
    /**
     * 独立密码生成器「使用」动作的复制出口。
     *
     * ⚠️ 不给默认值：漏接线应编译不过，避免复制路径退回裸 `ClipboardManager`
     * （见 [`8.13`](../../../../../../../.ai/conventions/8.13-UI-Moments-借鉴清单.md)）。
     */
    onCopyGeneratedPassword: (String) -> Unit,
    onSwitchVault: (() -> Unit)? = null,
    /**
     * 底栏液态玻璃（设置页「主题模式 → 液态玻璃底栏」）。
     *
     * 由 [io.vaultix.vaultix.MainActivity] 从偏好收集后逐层传下来 —— 不在这里
     * `hiltViewModel()` 取，原因见 `VaultixTheme` 的同一取向：**主题类观感偏好只有一个
     * 真源（DataStore），在组合顶层收一次、往下传**，避免"同一个开关两个 ViewModel 各读一份"。
     */
    liquidGlassDock: Boolean = false,
    /** 顶部模糊独立开关（默认开启由顶层传入；API < 31 时本壳自动回退实色顶栏）。 */
    topBarBlur: Boolean = false,
) {
    val configuration = LocalConfiguration.current
    val isCompactWidth = configuration.screenWidthDp < WIDE_SCREEN_MIN_WIDTH_DP

    var currentTab by rememberSaveable { mutableStateOf(VaultixNavItem.Passwords) }
    // 三个「+」请求计数：非零即触发对应 Tab 的新建表单，弹出后由宿主清零
    var passwordsAddRequest by rememberSaveable { mutableIntStateOf(0) }
    var totpAddRequest by rememberSaveable { mutableIntStateOf(0) }
    var cardAddRequest by rememberSaveable { mutableIntStateOf(0) }
    // 架构方案 A（2026-11-09）：「+」先开动作面板，选中后再分发。
    // ⚠️ 三个计数器、Tab 枚举、currentTab / SaveableStateProvider / contentKey 全部不变 ——
    //    这正是「不扩 Tab」方案的核心收益：导航状态契约一行没动。
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var showGenerator by rememberSaveable { mutableStateOf(false) }
    // 方案 C（2026-12-22）：加号面板选中的类型扩成 FormTypeChoice —— WiFi / 条码
    // 不再是表单里二次切换的隐藏选项，而是和 5 种真实类型并列的直达入口。用 Saver 保存。
    var pendingNewType by rememberSaveable(stateSaver = FormTypeChoiceSaver) {
        mutableStateOf<FormTypeChoice>(FormTypeChoice.Real(VaultItemType.Login))
    }
    // 2026-12-09 WiFi：新建 WiFi 条目的意图（复用 Login + marker，见 WifiEntry）。
    // Tab 离开组合时保存其 rememberSaveable 状态（滚动位置 / 搜索词…），切回来原样恢复。
    val tabStateHolder = rememberSaveableStateHolder()

    val tabs = VaultixNavItem.entries.toList()

    // 底栏是**叠层悬浮**的（见 AdaptiveMainScaffold），内容一直铺到屏幕底 ——
    // 所以各页的滚动内容必须自己留出胶囊的高度，否则最后一条永远被压住。
    val bottomInset = rememberBottomDockInset()

    // ★ 液态玻璃的**背景源**（2026-10-27 第二轮）。
    //
    // 底栏的模糊不能再靠"给自己的图层挂 renderEffect" —— 那会把图标一起糊掉
    // （用户真机截图：整条胶囊连同按钮糊成灰雾）。改成"源 → 效果层 → 消费"：
    // 下面那个内容 Box 把自己的内容录进 [glassSource]，底栏再采样它。
    // 详细约束见 ui/glass/LiquidGlassSource.kt 的 KDoc。
    val glassSource = rememberLiquidGlassSource()
    // 壳层级玻璃浮层宿主（2026-12-21）：页面里的浮层（⋮ 更多菜单等）投递到这里渲染 ——
    // 这里在录源子树之外，才能采样 glassSource 做真模糊（见 GlassOverlayHost）。
    val glassOverlayHost = remember { GlassOverlayHost(glassSource) }
    //
    // ⚠️ 源**只在真的会挂模糊时**才登记：录一帧源 = 一次整屏离屏拷贝，
    //   而 API < 31 根本没有 RenderEffect（底栏走实色分支，见 VaultixBottomDock）。
    //   不在这一层挡掉的话，老设备上每帧白拷一次全屏。
    //
    // #281：两档材质（常态磨砂 / 液态玻璃）都要模糊 ⇒ 门槛只剩**系统能力**，
    //   不再乘 `liquidGlassDock`。开关下放到底栏决定材质，不再决定「要不要录源」。
    //   ⚠️ 性能口径：静止时 Compose 不重绘 ⇒ 无离屏拷贝；滚动时每帧一次。
    //      这是「默认态也磨砂」的代价，真机帧率验收见 Docs/progress/next-steps.md。
    val glassSourceActive = isLiquidGlassBlurSupported()

    // 默认动作执行器：保住「在验证码页按 + 就是新建验证码」这条既有高频路径。
    // 面板的 Filled 主按钮调它，其余类型走 runTypedAdd。（挤成单行：主函数贴着 LongMethod≤150）
    val runDefaultAdd: (VaultixNavItem) -> Unit = { tab ->
        when (tab.addTarget) {
            VaultixAddTarget.Login -> { currentTab = VaultixNavItem.Passwords; passwordsAddRequest++ }
            VaultixAddTarget.Totp -> { currentTab = VaultixNavItem.Authenticator; totpAddRequest++ }
            VaultixAddTarget.Card -> { currentTab = VaultixNavItem.CardWallet; cardAddRequest++ }
        }
    }

    // 用户从面板选了具体类型：切到密码 Tab，把类型透传给新建表单。
    // `ItemFormDialog` 的 `fallbackFormType` 会按库类型兜底（KDBX 只收 Login/SecureNote），
    // 所以这里不需要、也不该再维护一份库类型过滤。
    fun runTypedAdd(choice: FormTypeChoice) {
        pendingNewType = choice
        currentTab = VaultixNavItem.Passwords
        passwordsAddRequest++
    }

    // 「+」的新语义：先打开动作面板，不再直接分发。
    val openAddSheet: (VaultixNavItem) -> Unit = { _ -> showAddSheet = true }

    // 2026-12-21 晚：把壳层包进 Box —— 液态玻璃「+」面板是**同窗叠加层**，必须（1）在录源子树之外、
    // （2）晚于底栏绘制，才能复用玻璃源做真模糊（见 GlassAddActionSheet / LiquidGlassSheet）。
    // CompositionLocal 把「液态玻璃开关」下发给页面内的浮件（多选操作条 / 菜单 / FAB）。
    CompositionLocalProvider(
        LocalLiquidGlassEnabled provides liquidGlassDock,
        LocalGlassOverlayHost provides glassOverlayHost,
        // 顶部模糊：顶栏与各 Tab 内容层共用同一个 glassSource（不重复录源）。
        // 源由各 Tab「内容层容器」（顶栏的兄弟节点、不含顶栏）登记 ⇒ 采样不到顶栏文字。
        LocalLiquidGlassSource provides glassSource,
        LocalTopBarBlurEnabled provides topBarBlurActive(topBarBlur, glassSourceActive),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AdaptiveMainScaffold(
                isCompactWidth = isCompactWidth,
                tabs = tabs,
                current = currentTab,
                onSelect = { currentTab = it },
                onAdd = openAddSheet,
                bottomBar = {
                    VaultixBottomDock(
                        tabs = tabs,
                        selected = currentTab,
                        onSelect = { currentTab = it },
                        onAdd = openAddSheet,
                        liquidGlass = liquidGlassDock,
                        glassSource = glassSource,
                    )
                },
            ) { padding ->
                // propagateMinConstraints：把整块可用区域「压」给 Tab 内容，否则各页的
                // Scaffold 会按内容尺寸收缩（Box 默认给子项的是松约束）。
                //
                // ★ 这个 Box 同时是液态玻璃的**背景源**：它录下整块 Tab 内容（含滚动中的列表），
                //   底栏再采样并模糊它。放在这里（而不是各页各自登记）是因为：
                //   ① 四个 Tab 共用同一处，不必改 4 个页面；② 页面切换过渡动画也在录制范围内
                //   ⇒ 切 Tab 时底栏的糊影会跟着内容一起动，不会出现"背景已经换了、底栏还是旧的"。
                // 2026-12-24：液态玻璃录源从本壳层 Box 下沉到各 Tab 的「内容层容器」
                // （见 liquidGlassContentSourceFromLocal）。原因：顶栏（在本 Box 内的各 Tab 页面里）
                // 若要采样玻璃源，自己就不能被录进源（否则不透明底色盖列表 + 文字被糊出重影）。
                // 各 Tab 内容容器从 y=0 铺到屏幕底，源 bounds 与原先一致，底栏采样不受影响。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    propagateMinConstraints = true,
                ) {
                    // ⚠️ 「跳过首次过渡」旗标 —— 详见下面 `transitionSpec` 里的说明。
                    // MainShell 每次**重新进入组合**（例如从详情页 / 设置子页返回）都会重建这个
                    // AnimatedContent，而 `currentTab` 是 `rememberSaveable` 恢复的、会在首帧之后
                    // 再"变化"一次 ⇒ 触发一次**本不该出现**的 Tab 过渡（与 NavHost 的返回转场叠加成双影）。
                    var skipFirstTransition by remember { mutableStateOf(true) }
                    LaunchedEffect(Unit) { skipFirstTransition = false }

                    // ★ 阶段 3 观感：Tab 切换过渡 + **Tab 状态保留**
                    //
                    // - `AnimatedContent` + [tabSwitchEnter]/[tabSwitchExit]：对齐 Bastion
                    //   `AuthenticatorPasskeyAnimatedContent`（淡入 + 轻微上移 / 纯淡出）。
                    //   `contentKey` 用 Tab 名，保证「A→B→A」不会因为 targetState 相等而跳过动画。
                    // - `SaveableStateHolder`：每个 Tab 的 `rememberSaveable` 状态（滚动位置、
                    //   搜索框内容、展开态）在离开组合时存入 holder，切回来原样恢复 ——
                    //   否则「翻到卡包看个卡号，再切回密码页就回到列表顶部」。
                    //   对齐 Bastion 的 `cardWalletSaveableStateHolder` 用法。
                    // - ⚠️ `SizeTransform(clip = false) { _, _ -> null }` —— **尺寸补间被关成"瞬时"**。
                    //   这是 2026-09-13 第 N 轮靠**录屏逐帧**才钉死的根因：
                    //   返回（pop）时 MainShell 会**重新进入组合**，它的 Tab `AnimatedContent` 会把自己的
                    //   容器尺寸补间一遍 ⇒ 外层容器随之变矮 ⇒ **满屏的旧页面（详情页）被裁成"小一号"、
                    //   还往上偏**，用户看到的就是"返回时详情页缩小 1~2 帧"，且**每次返回都有**。
                    //   传 `sizeAnimationSpec = { _, _ -> null }` = 尺寸变化**不做动画**（直接取目标值），
                    //   同时保留 `clip = false`（不裁剪内容）。
                    //   ⚠️ 别改成 `AnimatedContent(sizeTransform = null)` —— 本版本 Compose 里那个写法
                    //   匹配不到重载（只会匹到 `Transition<S>.AnimatedContent` 扩展，报 receiver 不匹配）。
                    AnimatedContent(
                        targetState = currentTab,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            // ⚠️ 2026-09-13 第五轮（**录屏逐帧**得到的证据）：返回时 MainShell 会
                            // **重新进入组合**，这套 Tab 过渡就被**重放了一遍** —— 表现是
                            // 「详情页横向滑走的同时，列表带着纵向偏移淡入」，两页叠影，
                            // 用户读到的就是"返回时页面缩小 1~2 帧"，而且**每次返回都有**。
                            // Tab 过渡的语义只属于"切换 Tab"；重新进入组合时**不该播**
                            // （此时 NavHost 自己的转场正在放，两者叠加才是双影）。
                            // 用「跳过首次」把重放挡掉：切 Tab 的动画完全不受影响。
                            if (skipFirstTransition) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                (tabSwitchEnter() togetherWith tabSwitchExit())
                                    .using(SizeTransform(clip = false) { _, _ -> tween(durationMillis = 0) })
                            }
                        },
                        contentKey = { it.name },
                        label = "vaultix_tab_switch",
                    ) { tab ->
                        tabStateHolder.SaveableStateProvider(tab.name) {
                            when (tab) {
                                VaultixNavItem.Passwords -> ItemsScreen(
                                    embedded = true,
                                    addRequest = passwordsAddRequest,
                                    onAddConsumed = { passwordsAddRequest = 0 },
                                    // 动作面板选中的类型；默认 Login。表单侧已有 fallbackFormType 按库兜底。
                                    initialNewItemType = pendingNewType,
                                    onBack = {},
                                    onLocked = onLocked,
                                    onOpenTrash = onOpenTrash,
                                    onOpenFolders = onOpenFolders,
                                    onOpenItem = onOpenItem,
                                    // 不传 onOpenTotp：底部导航已有「验证码」页签，
                                    // 再在 ⋮ 里放一个重复入口只会让菜单多一项（用户 2026-09-14 要求）。
                                    bottomInset = bottomInset,
                                    onSwitchVault = onSwitchVault,
                                    // 兜底：活跃库若是锁定的，空态给一条自救路径。
                                    // 不能只显示「还没有保存的密码」——那是假话（2026-09-15）。
                                    // 用无参的 `onUnlockActiveVault` 而不是 `onSwitchVault`：
                                    // 后者单库时为 null（该项按纪律隐藏），会让这个按钮变成死键。
                                    onUnlockVault = onUnlockActiveVault,
                                )

                                VaultixNavItem.Authenticator -> TotpCodesScreen(
                                    embedded = true,
                                    addRequest = totpAddRequest,
                                    onAddConsumed = { totpAddRequest = 0 },
                                    onBack = {},
                                    onOpenPasskeys = onOpenPasskeys,
                                    bottomInset = bottomInset,
                                )

                                VaultixNavItem.CardWallet -> CardWalletScreen(
                                    embedded = true,
                                    addRequest = cardAddRequest,
                                    onAddConsumed = { cardAddRequest = 0 },
                                    onOpenItem = onOpenItem,
                                    bottomInset = bottomInset,
                                )

                                VaultixNavItem.Settings -> SettingsScreen(
                                    embedded = true,
                                    onBack = {},
                                    onOpenAutofillSettings = onOpenAutofillSettings,
                                    onOpenImportExport = onOpenImportExport,
                                    bottomInset = bottomInset,
                                    onOpenVaultManagement = onOpenVaultManagement,
                                    onOpenUnlockMethod = onOpenUnlockMethod,
                                    onOpenPermissions = onOpenPermissions,
                                    onOpenAbout = onOpenAbout,
                                    onOpenAppearance = onOpenAppearance,
                                )
                            }
                        }
                    }
                }
            }

        // 液态玻璃开启时，「+」面板走同窗玻璃浮层（真模糊 + 玻璃卡片）；
        // 关闭时仍在下方走原来的 ModalBottomSheet（原样）。
        if (liquidGlassDock) {
            GlassAddActionSheet(
                visible = showAddSheet,
                currentTab = currentTab,
                source = glassSource,
                onDefaultAction = { runDefaultAdd(currentTab) },
                onPickType = { type -> runTypedAdd(type) },
                onGeneratePassword = { showGenerator = true },
                onDismiss = { showAddSheet = false },
            )
        }
        // 壳层级玻璃浮层（⋮ 更多菜单等页面内浮层投递到这里渲染；见 GlassOverlayHost）。
        GlassOverlayHostRender(host = glassOverlayHost)
        }
    }

    // 动作面板与独立生成器放在 Scaffold **之外**、与 Tab 内容同级：
    // 二者都是窗口级浮层，不参与 AnimatedContent 的 Tab 转场（8.4 #87 纪律）。
    // ⚠️ 生成器必须由宿主渲染：面板收起后自己就退出组合，状态留不住（见 AddActionSheet 文件头）。
    if (showAddSheet && !liquidGlassDock) {
        AddActionSheet(
            currentTab = currentTab,
            onDefaultAction = { runDefaultAdd(currentTab) },
            onPickType = { type -> runTypedAdd(type) },
            onGeneratePassword = { showGenerator = true },
            onDismiss = { showAddSheet = false },
        )
    }
    if (showGenerator) {
        StandalonePasswordGeneratorDialog(
            onCopyGeneratedPassword = onCopyGeneratedPassword,
            onDismiss = { showGenerator = false },
        )
    }
}
