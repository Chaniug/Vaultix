package io.vaultix.vaultix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.addvault.AddCloudVaultScreen
import io.vaultix.vaultix.ui.addvault.AddKdbxScreen
import io.vaultix.vaultix.ui.addvault.AddVaultScreen
import io.vaultix.vaultix.ui.detail.ItemDetailScreen
import io.vaultix.vaultix.ui.folders.FoldersScreen
import io.vaultix.vaultix.ui.glass.LocalTopBarBlurPreference
import io.vaultix.vaultix.ui.items.ItemsScreen
import io.vaultix.vaultix.ui.items.ItemsViewModel
import io.vaultix.vaultix.ui.onboarding.OnboardingScreen
import io.vaultix.vaultix.ui.passkeys.PasskeysScreen
import io.vaultix.vaultix.ui.permissions.PermissionsScreen
import io.vaultix.vaultix.ui.rootnav.RootNavState
import io.vaultix.vaultix.ui.rootnav.RootNavViewModel
import io.vaultix.vaultix.ui.settings.AboutAppScreen
import io.vaultix.vaultix.ui.settings.AutoLockScreen
import io.vaultix.vaultix.ui.settings.AppearanceScreen
import io.vaultix.vaultix.ui.settings.AutofillSettingsScreen
import io.vaultix.vaultix.ui.settings.ConversionScreen
import io.vaultix.vaultix.ui.settings.ImportExportScreen
import io.vaultix.vaultix.ui.settings.KdbxCloudGuideScreen
import io.vaultix.vaultix.ui.settings.SettingsScreen
import io.vaultix.vaultix.ui.settings.UnlockMethodScreen
import io.vaultix.vaultix.ui.settings.CloudAccountsScreen
import io.vaultix.vaultix.ui.settings.VaultManagementScreen
import io.vaultix.vaultix.ui.security.VaultSecurityScreen
import io.vaultix.vaultix.ui.shell.MainShellScreen
import io.vaultix.vaultix.ui.shell.MainShellViewModel
import io.vaultix.vaultix.ui.shell.settingsEnter
import io.vaultix.vaultix.ui.shell.settingsExit
import io.vaultix.vaultix.ui.shell.settingsPopEnter
import io.vaultix.vaultix.ui.shell.settingsPopExit
import io.vaultix.vaultix.ui.shell.tabSwitchEnter
import io.vaultix.vaultix.ui.shell.tabSwitchExit
import io.vaultix.vaultix.ui.totp.TotpCodesScreen
import io.vaultix.vaultix.ui.trash.TrashScreen
import io.vaultix.vaultix.ui.unlock.UnlockScreen
import io.vaultix.vaultix.ui.unlock.UnlockViewModel
import io.vaultix.vaultix.ui.vaultlist.VaultListScreen
import io.vaultix.vaultix.util.SystemSettingsIntents
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.toArgb
import io.vaultix.model.VaultItem
import io.vaultix.vaultix.ui.detail.launchItemDetailWithKit

/**
 * 应用导航（Docs/08 §1，M1 闭环）。
 *
 * 2026-09-11 改造：**根导航由 [RootNavViewModel] 驱动**（对齐 Bitwarden
 * `RootNavViewModel` + `RootNavScreen`）。
 *
 * 2026-09-12 修复：**起始路由改为 Splash 占位 + 状态驱动换栈**，并新增
 * `RootNavState.Onboarding`（一个库都没有）与 `RootNavState.Splash`（首帧未到）。
 *
 *   RootNavState.Splash            ─▶ Splash（占位 loading，**必定结束**）
 *   RootNavState.Onboarding        ─▶ VaultList（首次使用，引导添加库）
 *   RootNavState.VaultLocked       ─▶ UnlockEntry（**有库**时的解锁界面，不是错误页）
 *   RootNavState.VaultUnlockedGraph ─▶ MainShell（**首帧**直达；解锁动作由解锁页跳转）
 *                                        │
 *                                        ├─ Tab 密码 ─▶ Items ─▶ ItemDetail
 *                                        ├─ Tab 验证码 ─▶ 通行密钥
 *                                        ├─ Tab 卡包 ─▶ 新建卡片
 *                                        └─ Tab 设置 ─▶ 自动填充设置
 *
 * 自动锁定后库全部锁定 → 状态回到 `VaultLocked` → 清栈回解锁入口。
 * offline 分发不展示「连接 Bitwarden」入口（AppFlavor）。
 */
@Composable
fun VaultixApp(
    /**
     * 底栏液态玻璃。由 [io.vaultix.vaultix.MainActivity] 在组合顶层从偏好收一次再传下来
     * （与 `VaultixTheme` 的 themeMode / dynamicColor 同一取向：观感偏好只有一个真源）。
     */
    liquidGlassDock: Boolean = false,
    /** 荣耀液态玻璃底栏开关：开启时底栏单独用荣耀小沉浸玻璃（与 App 底栏玻璃互斥）。 */
    honorGlassDock: Boolean = false,
    /** 顶部模糊独立开关（默认开启由 MainActivity 传入；详见 ui/glass/TopBarBlur.kt）。 */
    topBarBlur: Boolean = false,
    /** 厂商无缝过渡动画开关：开启且 ROM 支持时，列表卡片进详情走独立 Activity 由系统引擎一镜到底。 */
    sharedViewTransition: Boolean = false,
    /**
     * 外部「用 Vaultix 打开 xxx.kdbx」带进来的 URI（2026-11-02）。
     *
     * `null` = 不是外部文件意图拉起的（绝大多数启动都是这样）。
     * 见 [AddKdbxRoute] 的 KDoc：它**不跳过**任何校验，只是把文件预填进添加页。
     */
    externalKdbxUri: String? = null,
    /** 这条 URI 已经被消费（导航过一次）—— 调用方据此清空它，见 [MainActivity]。 */
    onExternalKdbxConsumed: () -> Unit = {},
) {
    val navController = rememberNavController()
    val rootNavViewModel: RootNavViewModel = hiltViewModel()
    // Compose 无法直接注入进程级单例，用空壳 ViewModel 做依赖桥（活跃库真源）
    val shellBridge: MainShellViewModel = hiltViewModel()
    val rootNavState by rootNavViewModel.rootNavState.collectAsStateWithLifecycle()
    // 是否要先看引导（无库 **且** 没看过）。见 `RootNavViewModel.showOnboarding`。
    val showOnboarding by rootNavViewModel.showOnboarding.collectAsStateWithLifecycle()
    // 首帧是否已经落过路由：落过之后「已解锁」不再重复换栈（换栈会重建主界面、丢失 Tab 位置）。
    var routedOnce by rememberSaveable { mutableStateOf(false) }
    // 记录当前解锁页是不是「根导航因 VaultLocked 主动送进来的」：
    // 这样迟到恢复完成（rootLandedOnUnlock=true）时能自动放行回主界面，且不干扰用户手动点进 UnlockRoute。
    var rootLandedOnUnlock by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(rootNavState) {
        when (val state = rootNavState) {
            // 首帧或 Never 首轮恢复未落定：停在 Splash，不置 routedOnce，绝不出 UnlockScreen。
            RootNavState.Splash -> return@LaunchedEffect
            is RootNavState.VaultLocked -> {
                if (navController.currentDestination?.hasRoute<UnlockEntryRoute>() != true) {
                    navController.navigateToRoot(UnlockEntryRoute(vaultId = state.vaultId.orEmpty()))
                }
                rootLandedOnUnlock = true
            }
            RootNavState.Onboarding -> {
                if (!routedOnce && showOnboarding) {
                    navController.navigateToRoot(OnboardingRoute)
                } else if (navController.currentDestination?.hasRoute<VaultListRoute>() != true) {
                    navController.navigateToRoot(VaultListRoute)
                }
                rootLandedOnUnlock = false
            }
            RootNavState.VaultUnlockedGraph -> {
                val onMainShell = navController.currentDestination?.hasRoute<MainShellRoute>() == true
                if ((!routedOnce || rootLandedOnUnlock) && !onMainShell) {
                    navController.navigateToRoot(MainShellRoute)
                }
                rootLandedOnUnlock = false
            }
        }
        routedOnce = true
    }

    // ★ 外部「用 Vaultix 打开 xxx.kdbx」（2026-11-02）。
    //
    // ## 为什么**等** `routedOnce` 之后才导航
    //
    // 启动早期 `rootNavState` 还是 `Splash`：此时若直接 `navigate(AddKdbxRoute)`，
    // 紧接着上面那个 `LaunchedEffect(rootNavState)` 会做一次 `navigateToRoot(...)`，
    // 把添加页**弹掉**（用户点了「用 Vaultix 打开」，结果看到的是库列表 —— 又一次"点了没反应"）。
    // ⇒ 必须等根路由落定之后再追加这一跳。
    //
    // ⚠️ 键里带 `externalKdbxUri`：用户第二次从文件管理器点开另一个文件时（走 onNewIntent），
    //    URI 变了 ⇒ 这个效果重新跑 ⇒ 才会真的再跳一次添加页。
    LaunchedEffect(externalKdbxUri, routedOnce) {
        val uri = externalKdbxUri ?: return@LaunchedEffect
        if (!routedOnce) return@LaunchedEffect
        // 已经在这一页了（用户连点两次「打开」）就不叠第二份。
        navController.navigate(AddKdbxRoute(externalUri = uri)) {
            // 只保留一份添加页：否则返回键要按多次才回得到库列表。
            launchSingleTop = true
        }
        onExternalKdbxConsumed()
    }

    CompositionLocalProvider(
        LocalTopBarBlurPreference provides topBarBlur,
    ) {
        NavHost(
            navController = navController,
            startDestination = SplashRoute,
            // ⚠️ 2026-09-13 第二轮用户反馈「从密码条目 / 验证码条目页面返回时动画有点卡顿」。
            // 根因：**全屏淡入淡出**。`fadeIn`/`fadeOut` 要给整屏（1256×2760）做一次 alpha 合成，
            // 而 alpha 层的实现是离屏渲染（`saveLayer`）—— 列表页 + 详情页同时在场时，每帧都要
            // 多分配/合成一整屏的离屏缓冲，正是掉帧的来源。滑动本身只是 `translationX`，几乎免费。
            //
            // 因此这里**去掉 fade，只保留位移**：两页都不透明，新页滑入时就自然盖住让位页 ——
            // 观感与 Shared Axis X 一致（方向连续），但少了整屏合成那一笔开销。
            // ⚠️ 2026-09-13 第六轮（用户拍板）：**不要再做花哨的转场**。
            // 用户原话：「我不要这些花里花哨的动画。验证码页面返回的那种就可以了，几乎没有动效的。」
            // ⇒ 直接把二级路由的过渡换成**和 Tab 切换同一套**（`tabSwitchEnter/tabSwitchExit`
            // = `fadeIn + slideInVertically(1/16 屏高)`）：
            //   · 观感上"几乎没有动效"，且全 App 手感统一（切 Tab 与进出二级页一致）；
            //   · 双向对称（进入与返回同一套），没有方向感上的刻意设计；
            //   · 位移只有 1/16 屏高 —— 不违背"别让容器尺寸补间"（那是尺寸，不是位移），
            //     也不会再出现"整屏滑走"那种被用户读作"多余"的动效。
            // ⚠️ 历史上这里试过：1/12 轻推 + fade（被读成"缩小"）、整屏 Shared Axis X
            // （被读成"快速右滑、多余"）。**别再往上加动效**，用户明确不要。
            enterTransition = { tabSwitchEnter() },
            exitTransition = { tabSwitchExit() },
            popEnterTransition = { tabSwitchEnter() },
            popExitTransition = { tabSwitchExit() },
            // ⚠️ 2026-09-13 第三轮用户反馈：「返回时会看到详情页缩小的 1~2 帧画面，很多地方都有」。
            // 根因：导航库给目的地的转场套了一层 **`SizeTransform`** —— 它会在过渡期间**动画容器的
            // 尺寸**。两个页面的测量尺寸只要差一点点（例如详情页的内容还没填满、或键盘/insets 差一档），
            // 容器就被"补间"成中间尺寸，居中的内容看起来就是**整页缩小了一帧半帧**。
            // 我们的转场只要位移，容器尺寸**必须**恒定 ⇒ 显式关掉它（`null` = 不做尺寸补间）。
            sizeTransform = null,
        ) {
            // 导航图按链路拆分（detekt LongMethod ≤150 行）
            vaultEntryGraph(
                navController, shellBridge, liquidGlassDock, honorGlassDock, topBarBlur, sharedViewTransition,
            )
            settingsGraph(navController, shellBridge)
            itemsGraph(navController, sharedViewTransition)
        }
    }
}

/**
 * 启动占位屏：库列表首帧到达前的唯一内容。
 *
 * ## 为什么它必须存在
 *
 * `RootNavState.Splash` 期间**不能提前落路由**：首帧永远是锁定态，
 * 提前判断会让全新安装永久停在解锁页、而解锁页无库可解。所以占位屏不是 bug，
 * 问题只在于「它长什么样」。
 *
 * ## 两轮用户反馈的演化
 *
 * | 时间 | 反馈 | 当时的样子 | 改法 |
 * |---|---|---|---|
 * | 11-09 23:33 | 「闪一帧白底 + 灰转圈」 | `VaultixWavyProgress` 居中 | 白底 → `windowBackground` 分亮暗；转圈 → 品牌标记 |
 * | 11-10 00:13 | 「能看到蓝色 V，但有点显眼」 | 96dp 品牌蓝圆角方块 + 折纸 V | 去掉方块，只留**单色层的 V 剪影** |
 *
 * 为什么去掉方块有效：方块本身是一整块高饱和色，在白底上的「重量」远大于笔画。
 * 单色层的 V 与桌面「折纸 V」同形（pathData 由生成脚本保证逐字符一致），
 * 但没有硬边容器 —— 视觉重量只剩笔画本身。
 *
 * ⚠️ 用固定品牌蓝而不是 `colorScheme.primary`：动态取色下 primary 可能是绿 / 紫，
 *    V 是品牌符号，不该跟着壁纸变色（8.8 §6② 允许品牌色出现在图标类元素上）。
 * ⚠️ 动画**只播一次**（180ms 淡入 + 94%→100% 缩放），绝不循环：
 *    这块随时会被真实路由替换掉，循环动画会打断自己的退场。
 */
@Composable
private fun SplashScreen() {
    // 淡入 + 轻微放大：从「什么都没有」到「V 停稳」，180ms 一条曲线。
    // ⚠️ 只播一次、不循环 —— 这块随时会被真实路由替换掉，动起来只会打断自己的退场。
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = SPLASH_REVEAL_MS,
                easing = LinearOutSlowInEasing,
            ),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center,
    ) {
        // 只用**单色层的 V 剪影**，不加方块底。
        //
        // 2026-11-10 00:13 用户反馈「能看到蓝色 V，但标记还是有点显眼」——
        // 上一版是 96dp 的品牌蓝圆角方块 + 前景层，方块本身是一整块高饱和色，
        // 在白底上比重很大。单色层的 V 与桌面「折纸 V」同形，但**没有硬边容器**，
        // 视觉重量只剩笔画本身，观感上更「无缝」。
        Icon(
            painter = painterResource(R.drawable.ic_launcher_monochrome),
            contentDescription = null,
            tint = colorResource(R.color.ic_launcher_background),
            modifier = Modifier
                .size(SPLASH_MARK_BOX)
                .graphicsLayer {
                    alpha = reveal.value
                    val scale = SPLASH_MARK_START_SCALE +
                        (1f - SPLASH_MARK_START_SCALE) * reveal.value
                    scaleX = scale
                    scaleY = scale
                },
        )
    }
}

/**
 * 启动标记的**画布**尺寸（不是 V 的可见尺寸）。
 *
 * 单色层里 V 只占 108 画布的 31%（x 37–71 / y 40–74），所以 196dp 画布上
 * V 实际约 61dp —— 与上一版蓝方块方案里 58dp 的 V 视觉大小相当，
 * 但去掉了 96dp 的实色方块，白底上的压迫感小得多。
 */
private val SPLASH_MARK_BOX = 196.dp

/** 淡入时长：短到不觉得在等，又足够让 V「落」下来而不是硬闪。 */
private const val SPLASH_REVEAL_MS = 180

/** 起始缩放：从 94% 放大到 100%，幅度小到不会读成「弹跳」，只读成「落定」。 */
private const val SPLASH_MARK_START_SCALE = 0.94f

/**
 * 历史方案（2026-09-13，已废弃，仅留决策记录）。
 *
 * 当时试过 Material Shared Axis X 整屏滑入（300ms + emphasized 缓动），
 * 用户读作「快速右滑、多余」；随后退回「几乎没有动效」的 Tab 同款转场。
 *
 * ⚠️ 2026-11-12 起转场分两套（不要再按本段理解当前行为）：
 *   · Tab 切换 → `TabTransitions.kt`（140ms、高起步 alpha、零位移）；
 *   · 设置组二级页 → `SettingsTransitions.kt`（180ms、1/16 屏宽轻位移），
 *     由下面的 [settingsComposable] 一处收口。
 *   真机帧统计证明旧的「过渡不自然」不是掉帧，而是整屏布局突变 + 几乎无过渡。
 */

/** 把导航栈整体替换为 [route]（清掉其上层所有界面，含启动占位）。 */
private fun NavHostController.navigateToRoot(route: Any) {
    navigate(route) {
        popUpTo(0) { inclusive = true }
        launchSingleTop = true
    }
}

/**
 * 解锁链路：启动占位 → 解锁 → 库列表 → 主界面 Tab 容器。
 *
 * 拆出来是为让 [VaultixApp] 守住 detekt `LongMethod`（≤150 行）——导航图按
 * 「解锁 / 设置 / 条目」三段切，每段语义内聚。
 */
private fun NavGraphBuilder.vaultEntryGraph(
    navController: NavHostController,
    shellBridge: MainShellViewModel,
    /** 底栏液态玻璃（见 [VaultixApp] 同名参数）。 */
    liquidGlassDock: Boolean,
    /** 荣耀液态玻璃底栏（见 [VaultixApp] 同名参数）。 */
    honorGlassDock: Boolean,
    /** 顶部模糊（见 [VaultixApp] 同名参数）。 */
    topBarBlur: Boolean,
    /** 厂商无缝过渡动画开关（见 [VaultixApp] 同名参数）。 */
    sharedViewTransition: Boolean,
) {
    composable<SplashRoute> { SplashScreen() }
    // 首次启动引导（3 页）。两条出口都写 onboarding_seen，然后落品牌空态页。
    composable<OnboardingRoute> {
        val appContext = LocalContext.current
        // ⚠️ 这里取到的是**另一个** `RootNavViewModel` 实例：`hiltViewModel()` 默认按
        // `NavBackStackEntry` 建，与 `VaultixApp` 顶层那个不是同一个对象。
        // 这样安全，是因为本类**没有可变状态** —— 两个 Flow 都从 DataStore / 仓库派生，
        // `finishOnboarding` 只是写 DataStore。写完之后**顶层那个实例**的 `showOnboarding`
        // 会经由 `onboardingSeen` 变成 `false`，于是下次再落到 `Onboarding` 根状态时
        // 走的是 `VaultListRoute` 那一支。
        // （本函数是独立的 `NavGraphBuilder` 扩展，看不见外层 `VaultixApp` 的局部变量，
        //   所以不能直接把顶层的 VM 传进来。）
        val onboardingViewModel: RootNavViewModel = hiltViewModel()
        // 「去开启自动填充」点过没有 —— 读回来驱动第 3 页的确认文案。
        // 此前这个偏好**只写不读** ⇒ 用户从系统设置回来看到一模一样的界面，会反复点。
        val fillSetupPrompted by onboardingViewModel.fillSetupPrompted.collectAsStateWithLifecycle()
        OnboardingScreen(
            onFinished = {
                onboardingViewModel.finishOnboarding()
                navController.navigateToRoot(VaultListRoute)
            },
            onOpenAutofillSettings = {
                // 记下"这一步问过了"再跳系统页；**不结束引导本身** ——
                // 用户可能只是去看看，回来还应该停在第三页（他可能想再读一遍）。
                onboardingViewModel.finishOnboarding(fillSetupAsked = true)
                SystemSettingsIntents.openAutofillSettings(appContext)
            },
            fillSetupPrompted = fillSetupPrompted,
        )
    }
    // 解锁入口（根导航直达）：无参数版本，内部自动选中第一个已锁定的库。
    composable<UnlockEntryRoute>(
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
        ) { entry ->
        val viewModel: UnlockViewModel = hiltViewModel(entry)
        UnlockScreen(
            viewModel = viewModel,
            onUnlocked = {
                // 对齐 Bastion「解锁即进主界面」：不回库列表，直接进 Tab 容器
                shellBridge.activeVaultStore.select(viewModel.vaultId)
                navController.navigateToRoot(MainShellRoute)
            },
            // 兜底：确实没有可解锁的库（例如列表异步变化）时退回库列表，
            // 不把用户留在"永远转圈"的解锁页上。
            onNoVault = { navController.navigateToRoot(VaultListRoute) },
            // 换一个库：清栈进「我的密码库」页（推入式导航会让返回键在解锁页与库列表间来回循环）。
            onSwitchVault = { navController.navigateToRoot(VaultListRoute) },
        )
    }
    composable<VaultListRoute> {
        var houseKeyReady by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { houseKeyReady = shellBridge.isHouseKeyReady() }
        VaultListScreen(
            onAddVault = { navController.navigate(AddVaultRoute) },
            // ⚠️ 必须写 `AddKdbxRoute()`：它是 data class，`@Serializable` 会为它生成
            // `Companion`，写成 `navigate(AddKdbxRoute)` 时该名字在表达式位置解析成
            // **伴生对象本身**（编译通过，因为 Companion 也是 Any），运行时
            // `route::class` = `AddKdbxRoute.Companion::class` ⇒
            // `SerializationException: Serializer for class 'Companion' is not found`（#239）。
            // 与之相对，`AddVaultRoute` / `AddCloudVaultRoute` 是 `data object`，
            // 名字本身就是唯一实例，`navigate(XxxRoute)` 才是正确写法。
            onAddKdbx = { navController.navigate(AddKdbxRoute()) },
            onAddCloud = { navController.navigate(AddCloudVaultRoute) },
            onOpenVault = { vault ->
                // 已解锁或房钥匙已在腰间：直接定为活跃库回主界面（MainShellViewModel 并行秒开房间），
                // 不再绕道 UnlockRoute 解锁页闪现一次（2026-12-27 真机反馈「切库闪一下解锁页，等近 1 秒」）。
                shellBridge.switchVaultSmart(
                    vaultId = vault.id,
                    alreadyUnlocked = vault.unlocked,
                    onEnterMainShell = { navController.navigateToRoot(MainShellRoute) },
                    onNeedDoorLock = { id -> navController.navigate(UnlockRoute(id)) },
                )
            },
            onOpenSettings = { navController.navigate(SettingsRoute) },
        )
    }
    // 主界面（Tab 容器：密码 / 验证码 / 卡包 / 设置 + 中央「+」）
    composable<MainShellRoute>(
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
        ) {
        val activeVaultId by shellBridge.activeVaultStore.activeVaultId
            .collectAsStateWithLifecycle()
        // 「切换密码库」出口只在**多库并存**时有意义（issue #96）：单库时传 null，
        // 菜单项整项隐藏 —— 与「遍历所有库渲染能力开关」的坑（#93）同款纪律：
        // 能力不存在时隐藏，而不是给一个点了没意义的入口。
        val vaultCount by shellBridge.vaultCount.collectAsStateWithLifecycle()
        var showVaultSwitchSheet by remember { mutableStateOf(false) }
        val itemLaunchCtx = LocalContext.current
        val itemLaunchScheme = MaterialTheme.colorScheme
        MainShellScreen(
            liquidGlassDock = liquidGlassDock,
            honorGlassDock = honorGlassDock,
            topBarBlur = topBarBlur,
            onOpenItem = { item ->
                openItemSmart(navController, activeVaultId, item, sharedViewTransition, itemLaunchCtx, itemLaunchScheme)
            },
            onOpenTrash = {
                activeVaultId?.let { navController.navigate(TrashRoute(vaultId = it)) }
            },
            onOpenFolders = {
                activeVaultId?.let { navController.navigate(FoldersRoute(vaultId = it)) }
            },
            onOpenPasskeys = {
                activeVaultId?.let { navController.navigate(PasskeysRoute(vaultId = it)) }
            },
            onOpenAutofillSettings = { navController.navigate(AutofillSettingsRoute) },
            onOpenImportExport = { navController.navigate(ImportExportRoute) },
            // 设置 Tab 内的「权限管理」二级页（2026-09-18）：与独立 SettingsRoute 里
            // 那一行是同一个去处，两处都必须接线（SettingsScreen 的参数不给默认值）。
            onOpenPermissions = { navController.navigate(PermissionsRoute) },
            // 设置 Tab 内的「外观设计」二级页：主题 / 材质 / 条目显示统一收口。
            onOpenAppearance = { navController.navigate(AppearanceRoute) },
            // 设置 Tab 内的「关于」二级页（2026-09-28）：源码 / 反馈 / 更新日志 / 许可
            // 合并收进那一页，与独立 SettingsRoute 是同一个去处（两处都必须接线）。
            onOpenAbout = { navController.navigate(AboutAppRoute) },
            // 设置 Tab 内的「密码库管理」二级页：添加库（Bitwarden / 本地 KDBX）与
            // 「点未解锁的库去解锁」现在都是那一页内部的页内动作，主壳只负责导航过去。
            onOpenVaultManagement = { navController.navigate(VaultManagementRoute) },
            // 「解锁方式」二级页（2026-09-30 晚）：与库管理**分开** —— 门锁是全局的，
            // 而库管理管"逐个库"。此前两行入口同址（用户反馈"打开都是同一个页面"）。
            onOpenUnlockMethod = { navController.navigate(UnlockMethodRoute) },
            // 条目页空态里的兜底：活跃库锁着时去解它（与库数量无关，单库也需要）。
            onUnlockActiveVault = {
                activeVaultId?.let { id ->
                    shellBridge.switchVaultSmart(
                        vaultId = id,
                        alreadyUnlocked = false,
                        onEnterMainShell = {},
                        onNeedDoorLock = { target -> navController.navigate(UnlockRoute(target)) },
                    )
                }
            },
            // 页内主动锁定：交回根入口（若已全锁，RootNavState 会自己弹解锁页）
            onLocked = { navController.navigateToRoot(VaultListRoute) },
            // 独立生成器「使用」：复制走安全剪贴板，自动清除跟随用户偏好。
            onCopyGeneratedPassword = shellBridge::copyGeneratedPassword,
            // 切换密码库 → 「我的密码库」页（列出全部库，未解锁项可点进去输密码）。
            // 用清栈入口，避免重复进出在主壳之上叠出多层库列表。
            onSwitchVault = if (vaultCount > 1) {
                { showVaultSwitchSheet = true }
            } else {
                null
            },
        )
        if (showVaultSwitchSheet) {
            io.vaultix.vaultix.ui.common.VaultSwitchSheet(
                onDismiss = { showVaultSwitchSheet = false },
                onPickVault = { target ->
                    shellBridge.switchVaultSmart(
                        vaultId = target.id,
                        alreadyUnlocked = target.unlocked,
                        onEnterMainShell = { showVaultSwitchSheet = false },
                        onNeedDoorLock = { id ->
                            showVaultSwitchSheet = false
                            navController.navigate(UnlockRoute(id))
                        },
                    )
                },
                onAddVault = {
                    showVaultSwitchSheet = false
                    navController.navigate(VaultManagementRoute)
                },
            )
        }
    }
    composable<UnlockRoute>(
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
        ) { entry ->
        val viewModel: UnlockViewModel = hiltViewModel(entry)
        UnlockScreen(
            viewModel = viewModel,
            onUnlocked = {
                // 对齐 Bastion「解锁即进主界面」：不回库列表，直接进 Tab 容器
                shellBridge.activeVaultStore.select(viewModel.vaultId)
                navController.navigateToRoot(MainShellRoute)
            },
            // 该库在这期间被移除：退回上层（库列表），不要停在转圈页
            onNoVault = {
                if (!navController.popBackStack()) {
                    navController.navigateToRoot(VaultListRoute)
                }
            },
            // 换一个库：直达「我的密码库」页（清栈，避免解锁页在返回栈里反复出现）。
            onSwitchVault = { navController.navigateToRoot(VaultListRoute) },
        )
    }
}

/**
 * 设置组所有目的地共用一套转场：**一处收口**，避免「某几页有动画、某几页硬切」。
 *
 * ⚠️ `sizeTransform = null` 必须与 NavHost 保持一致：导航库默认会补间容器尺寸，
 *    两页测量尺寸差一档就会出现「整页缩小一帧」（见 NavHost 注释 204-209）。
 */
private inline fun <reified T : Any> NavGraphBuilder.settingsComposable(
    noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable<T>(
    enterTransition = { settingsEnter() },
    exitTransition = { settingsExit() },
    popEnterTransition = { settingsPopEnter() },
    popExitTransition = { settingsPopExit() },
    sizeTransform = null,
    content = content,
)

/**
 * 设置链路：设置首页 → 自动填充二级设置 / 密码库管理二级页 → 添加库。
 */
private fun NavGraphBuilder.settingsGraph(
    navController: NavHostController,
    shellBridge: MainShellViewModel,
) {
    settingsComposable<SettingsRoute> {
        SettingsScreen(
            onBack = { navController.popBackStack() },
            onOpenAutofillSettings = { navController.navigate(AutofillSettingsRoute) },
            onOpenImportExport = { navController.navigate(ImportExportRoute) },
            onOpenPermissions = { navController.navigate(PermissionsRoute) },
            // 设置首页「关于」组的二级页（2026-09-28）：源码 / 反馈 / 更新日志 / 许可。
            onOpenAbout = { navController.navigate(AboutAppRoute) },
            // 「密码库」组现在只有一个入口：选库 / 加库在二级页。
            onOpenVaultManagement = { navController.navigate(VaultManagementRoute) },
            // 「解锁方式」二级页（2026-09-30 晚）：门锁是全局的，与"逐个库"的库管理分开。
            onOpenUnlockMethod = { navController.navigate(UnlockMethodRoute) },
            onOpenAppearance = { navController.navigate(AppearanceRoute) },
        )
    }
    settingsComposable<AppearanceRoute> {
        AppearanceScreen(onBack = { navController.popBackStack() })
    }
    settingsComposable<UnlockMethodRoute> {
        UnlockMethodScreen(
            onBack = { navController.popBackStack() },
            onOpenAutoLock = { navController.navigate(AutoLockRoute) },
        )
    }
    settingsComposable<AutoLockRoute> {
        AutoLockScreen(onBack = { navController.popBackStack() })
    }
    settingsComposable<VaultManagementRoute> {
        VaultManagementScreen(
            onBack = { navController.popBackStack() },
            onAddBitwardenVault = { navController.navigate(AddVaultRoute) },
            onAddKdbxVault = { navController.navigate(AddKdbxRoute()) },
            onAddCloudVault = { navController.navigate(AddCloudVaultRoute) },
            onOpenCloudAccounts = { navController.navigate(CloudAccountsRoute) },
            // 本地 KDBX 的 ⋮ →「放到网盘」引导页（2026-11-10）。只给方法，不代搬文件。
            onOpenKdbxCloudGuide = { navController.navigate(KdbxCloudGuideRoute) },
            // 点未解锁的库 → 先开后切：房钥匙在手时后台开好再切活跃库（原地更新统计，不闪解锁页）；
            // 确实要主密码/门锁时才去解锁页（同样守住 2026-09-15 空白页 bug 防线）。
            onOpenLockedVault = { vaultId ->
                shellBridge.switchVaultSmart(
                    vaultId = vaultId,
                    alreadyUnlocked = false,
                    onEnterMainShell = {},
                    onNeedDoorLock = { id -> navController.navigate(UnlockRoute(id)) },
                )
            },
            onOpenVaultSecurity = { navController.navigate(VaultSecurityRoute) },
        )
    }
    settingsComposable<VaultSecurityRoute> {
        VaultSecurityScreen(
            onBack = { navController.popBackStack() },
            onOpenItem = { vaultId, itemId ->
                navController.navigate(ItemRoute(vaultId = vaultId, itemId = itemId))
            },
            onUnlockVault = { vaultId -> navController.navigate(UnlockRoute(vaultId)) },
        )
    }
    // 「把本地 KDBX 放到网盘」引导页（2026-11-10）：两步出口都复用现成路由 ——
    // 本页不自己实现登录 / 选文件，避免第三套流程。
    settingsComposable<KdbxCloudGuideRoute> {
        KdbxCloudGuideScreen(
            onBack = { navController.popBackStack() },
            onOpenCloudAccounts = { navController.navigate(CloudAccountsRoute) },
            onAddCloudVault = { navController.navigate(AddCloudVaultRoute) },
        )
    }
    settingsComposable<CloudAccountsRoute> {
        CloudAccountsScreen(onBack = { navController.popBackStack() })
    }
    settingsComposable<AutofillSettingsRoute> {
        AutofillSettingsScreen(onBack = { navController.popBackStack() })
    }
    // 权限引导页（2026-09-18）：从设置页「关于 → 权限管理」进入。
    // 无参数：内容全部来自系统实时状态，与库 / 条目无关。
    settingsComposable<PermissionsRoute> {
        PermissionsScreen(onBack = { navController.popBackStack() })
    }
    // 「关于」二级页（2026-09-28）：源码仓库 / 问题反馈 / 更新日志 / 开源许可。
    settingsComposable<AboutAppRoute> {
        AboutAppScreen(onBack = { navController.popBackStack() })
    }
    settingsComposable<ImportExportRoute> {
        ImportExportScreen(
            onBack = { navController.popBackStack() },
            // 页首「格式转换」入口（W5）：与导入 / 导出语义正交，独立二级页。
            onOpenConversion = { navController.navigate(ConversionRoute) },
        )
    }
    settingsComposable<ConversionRoute> {
        ConversionScreen(onBack = { navController.popBackStack() })
    }
    settingsComposable<AddVaultRoute> {
        AddVaultScreen(
            onBack = { navController.popBackStack() },
            onAdded = { navController.popBackStack() },
        )
    }
    // 添加本地 KDBX 库：成功后回到库列表（新库已解锁，可直接点进去）
    settingsComposable<AddKdbxRoute> { entry ->
        AddKdbxScreen(
            // ★ 外部「用 Vaultix 打开 xxx.kdbx」带进来的 URI（2026-11-02）。
            //   null = 正常从库列表点「添加」进来，让用户自己选文件。
            externalUri = entry.toRoute<AddKdbxRoute>().externalUri,
            onBack = { navController.popBackStack() },
            onAdded = { navController.popBackStack() },
        )
    }
    // 从网盘添加 KDBX 库（WebDAV / OneDrive）：成功后的返回语义与本地路径一致。
    settingsComposable<AddCloudVaultRoute> {
        AddCloudVaultScreen(
            onBack = { navController.popBackStack() },
            onAdded = { navController.popBackStack() },
            // 已配账号的管理（查看/注销）在「网盘账号」持久页，本页只给一条路过去。
            onOpenCloudAccounts = { navController.navigate(CloudAccountsRoute) },
        )
    }
}

/**
 * 条目链路：条目列表 → 验证码 → 通行密钥 → 回收站 → 条目详情。
 */
private fun NavGraphBuilder.itemsGraph(
    navController: NavHostController,
    sharedViewTransition: Boolean = false,
) {
    composable<ItemsRoute> { entry ->
        val route = entry.toRoute<ItemsRoute>()
        val viewModel: ItemsViewModel = hiltViewModel(entry)
        val itemCtx = LocalContext.current
        val itemScheme = MaterialTheme.colorScheme
        ItemsScreen(
            viewModel = viewModel,
            onBack = { navController.popBackStack() },
            onLocked = { navController.popBackStack() },
            onOpenTrash = {
                navController.navigate(TrashRoute(vaultId = route.vaultId))
            },
            onOpenFolders = {
                navController.navigate(FoldersRoute(vaultId = route.vaultId))
            },
            onOpenItem = { item ->
                openItemSmart(navController, route.vaultId, item, sharedViewTransition, itemCtx, itemScheme)
            },
            onOpenTotp = {
                navController.navigate(TotpCodesRoute(vaultId = route.vaultId))
            },
            // 库锁定的兜底出口（路由带 vaultId，直接去解锁页）。
            onUnlockVault = { navController.navigate(UnlockRoute(route.vaultId)) },
        )
    }
    composable<TotpCodesRoute> { entry ->
        val route = entry.toRoute<TotpCodesRoute>()
        TotpCodesScreen(
            onBack = { navController.popBackStack() },
            onOpenPasskeys = {
                navController.navigate(PasskeysRoute(vaultId = route.vaultId))
            },
        )
    }
    composable<PasskeysRoute> {
        // ⚠️ 这里**不传** `vaultId`：`PasskeysViewModel` 用 `hiltViewModel()` 构造，
        // 它的 `SavedStateHandle` 直接来自本导航条目 —— 也就是 `PasskeysRoute` 携带的
        // `vaultId`，`checkNotNull(savedStateHandle[ARG_VAULT_ID])` 因此拿得到值。
        // 显式再传一遍反而会多出一个无人使用的参数（detekt `UnusedParameter` 会拦）。
        PasskeysScreen(
            onBack = { navController.popBackStack() },
        )
    }
    composable<TrashRoute> {
        TrashScreen(onBack = { navController.popBackStack() })
    }
    composable<FoldersRoute> {
        // ⚠️ 与 PasskeysRoute 同理：`FoldersViewModel` 用 `hiltViewModel()` 构造，
        // 它的 `SavedStateHandle` 直接来自本导航条目，`ARG_VAULT_ID` 因此拿得到值。
        FoldersScreen(onBack = { navController.popBackStack() })
    }
    composable<ItemRoute> { entry ->
        // 详情页不再传 `onBack`：左上角返回箭头已按要求去掉（手势返回 / 返回键由导航库接管），
        // 该参数随之成为死参 —— 项目开了 detekt `UnusedParameter`，必须一并清掉。
        ItemDetailScreen(
            onDeleted = {
                navController.popBackStack()
            },
        )
    }
}


/**
 * 点卡进详情分流（2026-12-30 用户拍板「无缝动画接进真实项目」）：
 * - `useKit == true` 且 ROM 支持、源卡坐标可用、Kit 返回有效 options：打开独立
 *   [io.vaultix.vaultix.ui.detail.ItemDetailActivity] 由系统进程接管一镜到底；
 * - 开关关闭或 Kit 不可用：照旧走 NavHost [ItemRoute]（原「几乎无动效 + 禁预测式返回缩放」完整保留）。
 */
private fun openItemSmart(
    navController: NavHostController,
    vaultId: String?,
    item: VaultItem,
    useKit: Boolean,
    context: android.content.Context,
    scheme: androidx.compose.material3.ColorScheme,
) {
    val id = vaultId ?: return
    val openedKit = useKit && runCatching {
        launchItemDetailWithKit(
            context = context,
            vaultId = id,
            item = item,
            surfaceCardArgb = scheme.surfaceContainer.toArgb(),
            onSurfaceTextArgb = scheme.onSurface.toArgb(),
            listBgArgb = scheme.background.toArgb(),
        )
    }.getOrDefault(false)
    if (!openedKit) {
        navController.navigate(ItemRoute(vaultId = id, itemId = item.id))
    }
}
