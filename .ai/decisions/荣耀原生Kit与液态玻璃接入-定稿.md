# 荣耀原生 Kit 与液态玻璃接入 · 定稿

> 回答：Vaultix 接了哪些荣耀 / 金标联盟原生能力，主界面玻璃各组件归谁画、开关怎么互斥、哪些做法已被用户拍板否决不再重提。
> 拍板与验收时间：2026-12-30 接入与首轮拍板，2026-12-31 用户真机亲测确认「好了没问题了」，随 **v0.18.0** 发布。

## 1. 一句话结论与总边界

本章回答：原生能力在主界面和 dev 体验场各自的边界是什么。

- **主界面正式功能**只接四块：① 底栏/菜单/`+` 面板的「荣耀液态玻璃」材质档（原生 `HnVisualEffectLayout`）；② 条目详情 / WiFi·条码出示全屏的 SharedView「一镜到底」（开关控制，默认关）；③ 外观页三档玻璃材质互斥切换；④ 设置 →「荣耀原生能力」（仅 dev 可见的体验场与自检工具）。
- **荣耀玻璃的主场是「独立窗口（Popup）+ 原生 View 容器」，不是「贴在 Compose 旁边的 `decorView` 悬浮补丁层」**。
  踩坑过程与根因见 [06 篇 #310](../issues/06-界面与交互-part31.md)；底栏死区与透镜坑见 [06 篇 #311](../issues/06-界面与交互-part31.md)。
- 所有荣耀 SDK 调用必须 `runCatching` 兜底，失败降级为 App 自研玻璃 / 不启用，**绝不能让 SDK 异常杀主进程**。

## 2. 三档底栏玻璃材质（互斥真源）

本章回答：磨砂、App 液态玻璃、荣耀液态玻璃三者是什么关系，开关存在哪里。

- **「磨砂玻璃」是基础底衬**，不是需要单独关闭的开关（外观页只显示状态小胶囊，无假开关）。
- 真正互斥的两个布尔键在 `core/datastore/.../GlassPreferences.kt`：
  - `LIQUID_GLASS_DOCK`（App 自研液态玻璃，带原 L3 光学放大镜 `DockLens`）；
  - `HONOR_GLASS_DOCK`（荣耀液态玻璃，正式属性 `honorGlassDock`，由 `MainActivity` 读取后一路传进 `MainShellScreen`）。
- **原子互斥规则（防半开半关）**：开启任意一方时，在同一次 DataStore `edit` 里把另一方写 `false`；已有源码门禁断言（`HonorGlassDockRulesTest`）。
- 不要新增第二个独立的荣耀玻璃偏好键或乱接 `LocalLiquidGlassEnabled` 混读：
  - 荣耀材质分发用专门的 `LocalHonorGlassEnabled`（`ui/glass/LocalLiquidGlass.kt` 内定义，由壳层 Provide）。
  - 底栏 / `+` 面板判断荣耀玻璃时要同时满足 `LocalHonorGlassEnabled.current`（或 `honorGlassDock`）**且** `isHonorGlassRuntimeSupported(context)`。

## 3. 主界面各组件归属矩阵（已拍板，勿擅自换边）

本章回答：顶栏按钮、菜单、加号面板、底栏各自该用什么实现，为什么这样分。

| 组件 | 磨砂档 | App 液态玻璃档 | 荣耀液态玻璃档 | 为什么这样定 |
|---|---|---|---|---|
| 顶栏三圆钮（搜索 / 条目显示 / ⋮） | 纯 Compose `GlassIconButton` | 同左 | **仍是纯 Compose `GlassIconButton`**（不挂荣耀 View） | 48dp 热区完整、最高频点击零风险；荣耀玻璃挂小圆钮收益小风险大 |
| ⋮ 菜单 | `DropdownMenuPopup`（M3 两段分组） | `GlassMoreMenuOverlay`（同窗 `LiquidGlassSheet`） | `HonorItemsMoreMenu.kt` 的 `HonorGlassDropdownPopup` | 独立透明 `Popup` 窗口享**跨窗真模糊**，右缘与 ⋮ 锚点对齐，不留隐形菜单副本 |
| 「+」弹出面板 | 原 `AddActionSheet` 体系 | `GlassAddActionSheet` 琉璃面板（彩色琉璃卡保留） | `HonorGlassBottomSheetPopup` + `AddSheetPanelBody` | 用户要保留彩色琉璃卡亮点；面板必须**通栏全宽、底边贴屏底**，`navigationBarsPadding` 放内容内侧 |
| 底栏底槽与图标 | 磨砂底衬 + `DockRow` | App 原 `VaultixBottomDock`（含 `DockLens`） | `HonorGlassDockSurface` 四层结构 | 原生底槽只平移不缩放；触摸由最顶层纯 Compose 层接收，永不产生死区 |

「+」面板尺寸备忘：曾给荣耀弹窗外加左右 `12.dp`、底部 `8.dp` 间距并把 `navigationBarsPadding` 放在玻璃外层，用户一眼看出「位置和大小比之前小了一点」，已改回原版通栏贴底（`rimMargin=0`、外侧无额外 margin）。

## 4. 底栏荣耀小透镜交互规则（用户亲定）

本章回答：荣耀底栏的小透镜什么时候出现、怎么画、松手后干什么。

- **触发规则**：**只有「按住 + 水平拖动越过 slop」才浮出透镜**；单纯按住不动、快速轻点**都不弹透镜**。
  - 实现参数：`DockRow` / `awaitDockGesture` 的 `lensShowOnHold`（默认 `true` 保持 App 液态底栏原行为不变；荣耀底栏传 `false`）。
  - 原「按住 120ms 计时器自动弹透镜」会在用户手指停顿还没滑时把透镜盖在按钮脸上，荣耀档已关闭该计时器。
- **透镜绘制规则**：
  - 玻璃容器本身 `scale` 恒为 1，只做 `offset` 平移（绝不用荣耀 `isInteractive` 的 `scaleX/Y` 缩放容器，否则露方形离屏缓冲块）。
  - 透镜内容用 `drawWithContent` + `scale(s, s, pivot = 画布中心)` **矢量绘制**，禁止 `Modifier.graphicsLayer` 位图拉伸放大（会发虚）。
  - 胶囊内铺高不透明度主题琉璃底（深色 `0.90` / 浅色 `0.92` 级别）盖实底层原图标与列表文字，不靠半残 `clipPath` 挖洞（自带 `graphicsLayer` 的子项挖不掉）。
- **触摸规则**：四层 z-order 从上到下为 L4 透明纯 Compose `DockRow`（独占手势 / `clickable` / 语义）→ L3 小透镜 `AndroidView` → L2 常态视觉 `DockRow`（`clearAndSetSemantics`）→ L1 荣耀底槽 `AndroidView`。
- **松手吸附**：松手按原手势控制器 `lens.onEnd` 逻辑吸附切 Tab；拖到中心 `+` 槽松手会触发 `onAdd` 打开面板（既有设计保留，靠面板稳定不闪不再是 bug）。

## 5. 荣耀通透控件 Kit 工程契约

本章回答：接 `HnVisualEffectLayout` 时必须遵守哪些字节码级与依赖级硬约束。

- 本地依赖：`app/libs/hnvisualeffect-11.0.0.134.aar`（SHA-256 钉在 `HonorKitsIntegrityTest`，官网标注哈希滞后不可信，以实测入库值为准；**不引 HTTP 动态仓**）。
- **必须显式加 `androidx.dynamicanimation:dynamicanimation:1.1.0`**：裸 AAR 不含传递依赖，`isInteractive=true` 内部引用 `FloatPropertyCompat` 会 `NoClassDefFoundError`。
- **调用顺序（字节码实证，反序圆角不生效变方形）**：
  1. `background = null`；
  2. `setVisualEffect(effect)`（内部 `applyTo` 不读 layout 上的旧 radius）；
  3. `setRadius(radiusPx)`；
  4. `setCornerRadiusWithClipChildren(radiusPx, true)`（`dispatchDraw` 里 `canvas.clipPath` 裁切子 View）。
- 弹窗内 Compose 内容挂载：子 `ComposeView` 必须用扩展函数 `setViewTreeLifecycleOwner` / `setViewTreeViewModelStoreOwner` / `setViewTreeSavedStateRegistryOwner`（新 lifecycle 的 `ViewTree*.set` 静态写法在 Kotlin 侧不可调用）。
  外层套 `Surface(color = 半透明主题色, contentColor = colorScheme.onSurface)`，防止 `LocalContentColor` 默认黑（#310）。
- 移除时通过 `AndroidView` 的 `onRelease` 调 `setVisualEffect(null)` 释放材质离屏层；`isInteractive` 在主界面容器上保持关闭（`setInteractive(false)`）。
- 官方能力边界（改不了，别硬刚）：**同窗口模糊不到 Compose 列表文字**，只模糊窗口外图层；SDK **没有光学放大镜（loupe）参数**，`HnScalingEffect` 只是容器 View 缩放。

## 6. SharedView「一镜到底」与预测式返回

本章回答：无缝过渡开关开了走哪条路、关了走哪条路，为什么预测式返回全局关着。

- 开关：`sharedViewTransition`（默认 `false`，`VaultixPreferences`）。**关** → 原 NavHost `ItemRoute`；**开**且 `SharedViewBridge.isSupported()` → 独立 Activity：
  - 条目详情：`ui/detail/ItemDetailActivity.kt`（复用 `ItemDetailScreen` + `hiltViewModel()`，参数 `vaultId`/`itemId` 对齐 `ItemDetailViewModel.ARG_*`）。
  - WiFi / 条码全屏亮码：`ui/qr/CodeFullscreenActivity.kt`（Intent 只传 id 与 kind **不传明文**，屏幕亮度 0.95 + `KEEP_SCREEN_ON`，窗口自持 `FLAG_SECURE`）。
- 硬约束（单测 `HonorKitsIntegrityTest` 钉住）：**不加 `FLAG_ACTIVITY_NEW_TASK`**（同 task 才能一镜到底）、`exported=false`、订阅 `observeUnlockedVaultIds()` 锁库即 `finish()`、重写 `finish()` 在 `super.finish()` 前调 `overrideViewAnimationTransition`。
  源缩略图由 `SharedViewBridge` 单槽强引用持有，**绝不手动 `recycle()`**（Kit 动画期间还在用）。
- **预测式返回保持全局关闭**（Manifest `enableOnBackInvokedCallback="false"`，不加假开关）：预测式返回管手势拖动预览，SharedView 管松手后 `finish()` 形变，两者同开会在返回时叠播打架。`ItemDetailActivity` 的 `<activity>` 也显式关闭。
- 本地依赖 `app/libs/sharedview-kit-1.0.0.5.aar`（金标联盟 ITGSA，非荣耀独占），SHA-256 见 `SharedViewAarIntegrityTest`。

## 7. Risk Detect Kit、体验场隔离与「不接」清单

本章回答：安全自检用了哪些接口、dev 隔离怎么做、哪些荣耀 Kit 明确不接。

- Risk Detect 依赖 `app/libs/magic-android-35.40.1.200.jar`（SHA-256 与官网版本页一致）。权限 `com.hihonor.security.permission.ACCESS_THREAT_DETECTION` 在 MagicOS 11 实测 **`prot=normal`**（声明即得）。
- 只用**免 AppId / 免 `AuthRequest`** 的本地接口：`DeviceHealthDetect`（0 健康）、`RiskAppDetect` 前序风险应用（0 无）、`TouchDetect` 触控真伪采样（0~100，ADB 注入实测 0 分，真人手指高分），以及 `AccessibilityControl` **只读状态**。
  - 触控采样离开页面必须在独立 IO scope 调 `stop()`；`enableControl`（限制无障碍）**绝不调用**。
  - 纯判定逻辑在 `HonorRiskEvaluator.kt`（JVM 单测），IO 在 `HonorRiskBridge.kt`，页面 `HonorSecuritySelfCheckActivity.kt`。
- **dev 隔离**：外观页「预览无缝过渡效果」行与整个「荣耀原生能力」组只在 `isDevBuild`（`BuildConfig.DEBUG || BuildConfig.PREVIEW_BUILD`）显示；4 个预览/体验场 Activity 的 `onCreate` 首行都有 `if (!isDevBuild) { finish(); return }` 硬守卫（`DebugOnlyToolsGuardTest` 钉住）。
- 上架荣耀商店合规提示：若发布包带通透与风险 SDK，隐私声明需按荣耀合规模板列出「Translucent Component Kit」「风险检测服务」（两者官方声明不处理个人信息）。

**明确不接 / 不做清单（避免新会话重复提议）**：

| 项 | 结论与依据 |
|---|---|
| 荣耀玻璃挂 `decorView` 覆盖 Compose 主界面 | ❌ 已 5+ 轮真机证伪：坐标/触摸双轨、透字重影、方形残影、死区（#310 / #311） |
| 顶栏三小圆钮换荣耀原生玻璃 | ❌ 用户拍板保持纯 Compose 自绘（§3） |
| 荣耀 Identity Kit（2D/3D 人脸）替代解锁 | ❌ 2D 是弱人脸不安全，且无 `CryptoObject` 硬件密钥绑定；现有 `BiometricPrompt(BIOMETRIC_STRONG)` 已支持 3D 人脸门控密钥 |
| Scheduling Kit（11024）/ Vision 码识别（11019）/ HTEE（11012） | ❌ 分别卡企业审批 / 后台审批+签名指纹+`mcs-services.json`（现有 CameraX+ZXing 零 GMS 够用）/ 金融级协议+native TA |
| 「开发者身份验证 ADV」写进代码 | ❌ 它是包名+签名的侧载备案动作，由用户自行去荣耀官网备案，不属于代码接入 |
