# 国产厂商联合「无缝过渡动画」SharedView Kit 定义与接入评估（2026-12-30）

> 本篇回答：你在别的 App 里看到的「无缝过渡动画是否开启（从卡片进入全屏时用厂商无缝动画）」到底是什么 API？
> 荣耀 / 小米 / OPPO / vivo 是怎么联合定义的？你这台荣耀手机支持吗？对 Vaultix（Compose 单 Activity NavHost）怎么接、有什么坑？
> 资料来源：官方发布说明（金标联盟 ITGSA）、OPPO 开放平台接入文档、Gitee 官方 Demo `itgsa_sharedviewkit/SharedViewDemo` 源码与 `.aar` 反编译（`javap`）以及你这台荣耀真机的系统框架只读探测。

---

## 一、它叫什么名字、谁联合做的、原理是什么

> 本章回答什么问题：这个能力的正式名称、发布方和运行原理是什么？

- **官方名称**：**金标联盟（ITGSA）`SharedView Kit`**，中文官方名「**一镜到底 / 无缝动画**」（业界也叫「一镜到底无缝动画」）。
- **联合方与时间线**：由**荣耀（HONOR）、OPPO、vivo、小米**四家头部手机厂商联合制定与落地：
  - **2026-07-16** 金标联盟开发者沙龙公布统一标准，**四家于 2026-07-30 同步上线系统侧能力**；
  - **2026-10** 金标联盟正式对外发布 `SharedView Kit`（IT之家等媒体 2026-11-01 报道），提供统一 SDK 与官方 Demo（Gitee：`itgsa_sharedviewkit/SharedViewDemo`）。
- **它解决的正是你当年反感「横滑翻页」的痛点**：它的效果不是两页左右滑，而是——**点击列表里的某张卡片，这张卡片从它所在的位置直接连续放大展开成详情页；按返回时，再沿着原路径缩回那张卡片（返回时实时位置）**。支持中途打断、弹簧回弹、返回前更新落点坐标。
- **为什么比 App 自己做共享元素动画高级、省事**（官方原话三层架构）：
  1. **应用**：只负责「选哪个源 View（或 Bitmap）→ 调统一 API → 带 `ActivityOptions` 启动目标页」；
  2. **SDK**（`ViewAnimationManager` 统一入口 + 内部品牌路由/Adapter）：屏蔽四家接口差异，未来还预留 Google Adapter（接 Google `SharedSurface` 窗口级能力）；
  3. **系统（ROM）**：**真正的弹簧物理曲线、缩放插值、模糊、回弹全部由厂商系统窗口层执行**，而不是在你的 App 主线程里跑 `ValueAnimator` 逐帧改布局——所以不会触发 App 内 Compose 重测量卡顿，也不怕中途手指打断不跟手。

### 实测确认：你这台荣耀手机已经内置了执行引擎

- 只读查询你的手机属性：`ro.build.version.release = 17`、`ro.build.version.magic = MagicOS_11.0.0`；
- 在系统框架只读检索：`grep` 在 **`/system/framework/framework-magic.jar`** 里**命中了 `com/androidex/animation/sharedview` 类路径**（这正是 `proguard.txt` 里注明由 ROM 提供的运行时实现包名）；
- **含义**：你这台荣耀手机的系统侧已经带了 SharedView 执行器。最终应用层支持程度以运行时 `ViewAnimationManager.isViewAnimationSupported()` 返回协议版本号为准，但**硬件与 ROM 前置条件已具备**。

---

## 二、SDK 形态、真实 API 签名与扩展参数（已从 `.aar` 与官方 Demo 核实）

> 本章回答什么问题：要引什么依赖、调哪些类和方法、参数什么单位与坑？

### 2.1 产物与体积（实测）

- 官方 Demo `app/libs/` 附带 **`sharedview-kit-1.0.0.5.aar`**，大小仅 **12,330 字节（12 KB）**，SHA-256 = `7c0937ecde545a262619e5fa19d56a21b0ad3fd8013cbc4fe058c497808702bd`；
- 解包看 `AndroidManifest.xml` 与 `proguard.txt`：`minSdkVersion=26`，SDK 声明 `<meta-data android:name="itgsa.sharedview.kit.version" android:value="1.0.0.5"/>`；`classes.jar` 里只有公开 API 类和 `internal.stub.CommonStubProtocolDelegate` 占位实现，**运行时真实实现由 ROM 的 `com.androidex.animation.sharedview.**` 提供**。
- **对包体积与内存影响极小**（12KB 壳），且 R8 规则由 `.aar` 自带的 `proguard.txt` 自动合并，关键 keep 规则包括：
  - keep `com.itgsa.animation.sharedview.*` 全部公开类与方法；
  - **keep `com.androidex.animation.sharedview.**` 全部类不混淆、不内联**（`proguard.txt` 原注释：`ROM supplies the runtime implementation. Do not optimize calls using the placeholder method bodies`）。

### 2.2 供应链安全红线（接入前必须注意）

官方 README 写的 Maven 仓库是 **`http://nexus.itgsa.com:5566/repository/sharedViewKit/`（明文 HTTP，且坐标写 `gsai.sdk:sharedview-kit:+` 动态最新版）**，README 自己注明「当前属内测阶段部署，正式对外发布前将升级为 HTTPS」。
- **Vaultix 是密码管理器，绝不能把明文 HTTP Maven 仓库 + `+` 动态版本加进构建**：传输链路上任何中间人都能替换 `.aar` 字节码注入密码库读取逻辑，且 `+` 会让每次构建拉到未经审核的新版本，破坏可重现构建与 CI 锁定检查。
- **安全做法**：只使用从官方 Gitee Demo 仓固定 commit 拿到的本地固定版本 `.aar`（放 `app/libs/sharedview-kit-1.0.0.5.aar`，记录上面那个 SHA-256 并在依赖声明或校验脚本里钉死哈希），或者等金标联盟正式上线 HTTPS Maven 仓后钉固定版本号（绝不用 `+`）。接入前用 `javap` 核对该 AAR 哈希未变。

### 2.3 核心类与方法（`javap` 实测签名）

统一包名：`com.itgsa.animation.sharedview`，核心入口 `ViewAnimationManager`（静态方法）：

| 方法签名（Java 签名） | 作用与返回 |
|---|---|
| `int isViewAnimationSupported()` | **唯一权威能力检测**：返回 `>0` 表示支持（返回值为协议版本号）；`0` 表示不支持，应直接回退普通 `startActivity`。**不要按手机品牌或系统版本硬编码判断** |
| `ActivityOptions makeViewAnimationOptions(View view, Bundle config, ViewAnimationListener listener)` | **View 源启动**：基于源 View 构造跨 Activity 动画的 `ActivityOptions`，传给 `startActivity(intent, options.toBundle())`；返回 `null` 时回退普通启动 |
| `ActivityOptions makeViewAnimationOptions(Bitmap bitmap, Rect bounds, float radiusPx, Bundle config, ViewAnimationListener listener)` | **Bitmap 源启动**：显式传缩略图 + 屏幕区域 `Rect` + 圆角（**单位 px**），适合 Compose 自绘卡片（不需要真的拿到子 Android View）；Bitmap 不可 `recycle` |
| `void overrideViewAnimationTransition(Activity activity, Bundle bundle)` | **返回前刷新返回落点或返回方式**：在即将关闭的 Activity（传 `this`）`onCreate` 之后、`finish()` **之前**调用 |
| `boolean cancelCurrentViewAnimation()` | 强制打断当前正在播的无缝动画 |
| `Map<String, String> getViewAnimationExtras()` | 查询当前 ROM 支持哪些扩展参数及类型/坐标系元数据（格式如 `boolean`、 `float`、 `rect\|WINDOW\|...`，详见下方规则） |

- `ViewAnimationListener` 回调：`onAnimationStart(int animMode)` / `onAnimationEnd(int animMode)` / `onAnimationCancel(int animMode)`（如被新点击打断会走 cancel）；`animMode` 取值 `ViewAnimationManager.ANIM_MODE_OPEN`（0，打开）/ `ANIM_MODE_BACK`（1，返回）。注意：**公开回调只给方向（打开/返回）和生命周期，不给具体动画类型**。

### 2.4 `ViewAnimationConfig` 与返回动画枚举（`ViewAnimationType`）

`ViewAnimationConfig` 链式 setter → `.toBundle()`：
- `setRadius(float)`：圆角**单位 px**（不是 dp！需 `dp * density`；不传或传 0 时框架优先从 View 的 `Outline` 自动读取圆角）；
- `setBounds(Rect)`：显式屏幕/窗口矩形（显式传之前先查坐标系，见下）；
- `setColor(int)`：动画外扩 mask 的 ARGB 背景色——**坑点提醒**：它只在返回收尾回弹段露出，**必须等于返回落点列表页的背景色**（例如列表底 `#F7F6FA`），不能传详情页底色或卡片色，否则返回末段会出现一圈色差（色圈）；没有稳定底色就不传让系统取色；
- `setBackAnimType(int)`：返回动画类型，常量值（`ViewAnimationType`）：
  - `VIEW_ANIM_DEFAULT = 0`：默认一镜到底（缩回原卡片位置）；
  - `VIEW_ANIM_NONE = 1`：无动画；
  - `VIEW_ANIM_FOLLOW_SYSTEM = 2`：**跟随系统 / 应用原有返回动画，Kit 不接管**（卡片位置滚动出屏时的好退路）；
  - `VIEW_ANIM_FADE_OUT = 3`：Alpha 淡出（比硬切柔和）；
  - `VIEW_ANIM_EXPLODE_OUT = 4`：中心收缩退出（官方推荐作 `EXTRA_FALLBACK_ANIM_TYPE` 异常兜底值）。

### 2.5 扩展参数（比 README 多的隐藏能力）与读取规则

`javap` 还看到一批可配扩展 key（是否可用必须先查 `getViewAnimationExtras()` 有没有返回该 key，**未返回的 key 不要写进去**）：
- `EXTRA_BLUR`（转场背景模糊，Demo 默认开关之一）、`EXTRA_EDGE_FILL_MODE`（边缘像素填充/缩放填充模式：0 默认、1 边缘像素填充）；
- `EXTRA_BACKGROUND_SCALE`（背景页缩放，可用来配合做景深后退）、`EXTRA_PRESS_EFFECT`（按压效果）、`EXTRA_SHADOW`、`EXTRA_DEPTH`、`EXTRA_COVER_RATIO`、`EXTRA_VIEW_VISIBLE`（原 View 在动画期间是否保持可见）等。
- 写扩展参数要用 `ExtrasHelper` 那套按 `getViewAnimationExtras()` 返回的类型名（`boolean` / `int` / `float` / `float[2]` / `Rect` / `Bitmap`）放入对应类型，类型写错不会生效。
- **坐标系坑（Q7 官方踩坑指南）**：`bounds` 用屏幕坐标还是窗口坐标不能靠猜，先读 `extras.get(ViewAnimationExtras.EXTRA_BOUNDS)` 字符串按 `|` 分割的**第 2 段 token**：是 `WINDOW` 就用 `View.getLocationInWindow`，否则用 `getLocationOnScreen`。启动与返回 `override` 必须用同一套坐标系。

### 2.6 规格限制（什么时候厂商动画不会生效）

- **跨 Activity 窗口模型**：从源页 `startActivity` 拉起目标 Activity，目标页 `finish()` 返回（不是 Fragment 或同 Activity 内切 Composable）；
- **系统与硬件规格**：OPPO 侧文档明确 ColorOS 16.1+ 且动效等级 B+ 及以上（`persist.sys.oplus.anim_level <= 3`）；荣耀/小米/vivo 以各自 ROM 内置的 SharedView 版本为准（你的荣耀 MagicOS 11 已含实现类，运行时以 `isViewAnimationSupported()` 返回值为准）；
- **窗口模式限制**：应用进入**浮窗模式、兼容模式、平行视窗（折叠屏/平板）不支持**；卡片返回落点滚动位置变化过大或已被遮挡/移出屏幕时，官方建议改用 `VIEW_ANIM_FADE_OUT` 或 `VIEW_ANIM_FOLLOW_SYSTEM` 兜底；
- **调用时序红线**：`overrideViewAnimationTransition` 若晚于关闭动画启动，会被 KIT 的 `position_changed` 守卫直接取消整场动画（表现为返回动画一帧消失）；调用 SDK 时仍需 `try/catch` 防 `RuntimeException` / `NoSuchMethodError` 并回退普通转场。

---

## 三、接到 Vaultix 身上的现实障碍：为什么不是加个开关那么简单

> 本章回答什么问题：别人 App 能放「从卡片进入全屏用厂商动画」按钮，为什么我们直接照搬会踩空？

### 障碍 1（最关键）：Vaultix 的详情页不是独立 Activity，点卡片根本不发 `startActivity`

- 查 `AndroidManifest.xml`：主 App **只有 `MainActivity`**（`launchMode="singleTop"`）承接主界面、条目列表、条目详情和所有设置二级页——它们全是 `MainActivity` 内部 **`NavHost` 的 Compose 路由**（`ItemRoute`、`ItemsRoute` 等）。
- 而 SharedView Kit 的触发点在 **`startActivity(intent, options.toBundle())`** 与目标 `Activity.finish()`：如果目标详情只是 `NavHost` 内部 `navController.navigate(ItemRoute)`，**不发生跨 Activity 启动，厂商窗口动画完全不会被触发**。
- 这正跟 Vaultix 的安全红线直接相关：密码 App 把明文详情放在单 Activity `NavHost` 里，是为了**锁库时能一口气 `popUpTo` 清掉所有明文页面栈**（当年「查看锁绕过」「返回看到明文」翻车后才收敛的纪律），贸然拆出独立 `ItemDetailActivity` 去换厂商动画，会重新引入多 Activity 栈清理与后台残留风险。

### 障碍 2：Compose 里没有现成的 `android.view.View` 子节点，但有官方解（Bitmap 源接口）

- `makeViewAnimationOptions(View, ...)` 要的是传统 Android `View`，而 Compose 列表项是自绘 Canvas 节点（虽然底层同属一个 `AndroidComposeView`）；
- **官方预留了完美通道**：`makeViewAnimationOptions(Bitmap, Rect, radiusPx, ...)` —— 我们只需要在点击那一刻从 Compose 拿到该卡片的屏幕 `Rect`（`boundsInWindow` 或屏幕坐标换算）+ 用卡片外框/图标与标题生成一张小尺寸圆角 `Bitmap`（圆角转 px），就能启动，无需拆 Compose 节点。密码明文本身不要截进 Bitmap（卡片只画外框、图标和非明文标题即可，安全性更好）。

### 障碍 3：旧「零位移转场」纪律与用户本次新授权的衔接

- 用户本次已明确表态「当初受参考库与旧条件影响，老旧动效和约束该更新」。为稳妥与尊重肌肉记忆，**厂商无缝动画和新容器变换都不要做成偷偷全局默认开启**，而是像别的 App 那样在设置里放一个**默认关闭的可选开关**（你想体验就开，不开仍是现在稳定的无位移转场），并且开关必须接真实能力检测，不做「开了却没反应」的假开关。

---

## 四、开关设计与三条落地路线（供你拍板）

> 本章回答什么问题：设置页那个「无缝过渡动画是否开启」开关该怎么写？三条技术路线选哪条？

### 开关 UI 标准设计（复用刚落地的 `SettingsSwitch` 三态与说明行）

- 位置建议：**设置 → 外观设计**（新增「过渡动效」组）或「应用设置」，行标题「**系统无缝动画**」（副标题按状态动态变化）：
  - 开关**默认关闭**（`value` 走 DataStore 布尔值，`SettingsSwitch` 读写）；
  - 开启时先实时调 `ViewAnimationManager.isViewAnimationSupported()`：
    - 返回 `> 0`：允许开启，副标题显示「厂商原生无缝过渡已开启（协议 v%1$d）· 从卡片进入详情时使用」；
    - 返回 `0`：**不允许开启（开关 `enabled = false` 置灰）**，副标题明确写「当前设备/系统版本未声明支持厂商无缝动画，已使用标准过渡」（或者提供「仅预览」子入口走普通淡入）——绝不显示一个开了没反应的开关。
  - 再加一行兜底说明（`bodySmall` 说明文案）：「分屏、浮窗或目标已滚动出屏时自动回退为普通过渡」。

### 三条技术路线对比

| 路线 | 怎么做 | 能否用上厂商 ROM 原生动画 | 改动量与风险 | 适用场景 |
|---|---|---|---|---|
| **路线 S1 · 安全试验田验证（默认关开关 + 独立预览 Activity）** | 接入本地固定版 `.aar`；开启开关后，在「密码库管理 → 库卡片/入口」或独立演示卡片点按时不走 `navController`，而是用官方 Bitmap 源接口 `startActivity` 拉起一个专用的透明/普通详情 Activity（`ItemPreviewActivity`），返回前 `overrideViewAnimationTransition` + `finish()`；**只在这一两个低风险只读入口生效** | **能**（100% 真 ROM 动画） | **改动小、风险最低**（不碰主 `NavHost` 条目详情栈；专用 Activity 数据只读、监听锁库事件立即 `finish()`） | **第一步先验证你荣耀手机上厂商执行器的真实手感、返回落点与降级行为**（半天~1 天可装机体验） |
| **路线 S2 · Compose 原生容器变换（`SharedTransitionLayout` 全 ROM 通用）** | 不拆 Activity；在主 `NavHost` 外层包 `SharedTransitionLayout`，条目卡片与 `ItemRoute` 详情绑定 `Modifier.sharedBounds`（纯位置/尺寸插值或 GPU 变换，**禁用改测量的 `SizeTransform`**，背景列表做 scale 0.96 景深后退）；由开关控制启用与否 | **否**（走 AndroidX Compose 动画，不吃 ROM 执行器，但各品牌效果一致） | **改动中、不动任务栈与锁库清栈**（所有详情仍在同一 Activity 的 `NavHost` 里，锁库照旧清栈）；需注意 Compose 版本对 `sharedBounds` 稳定性的支持 | 想要全机型一致「iOS 卡片展开」观感、又不愿拆 Activity 碰锁栈时的主方案 |
| **路线 S3 · 独立 `ItemDetailActivity` 全量接厂商一镜到底** | 把密码条目详情从 `NavHost` 拆成独立 `ItemDetailActivity`，点击密码卡片时用 `ViewAnimationManager` 构造 `ActivityOptions` 启动，关闭时 `override` + `finish` | **能**（完整原生覆盖详情页） | **改动大、风险高**：必须重守 `AutofillActivity` 那套全部安全纪律（不加 `NEW_TASK`、不设独立 `taskAffinity`、监听全局锁库广播立即关闭清栈、后台恢复返回栈处理），回归测试量大 | 仅当路线 S1 实测厂商效果远超预期、且你愿意接受任务栈改造时再评估 |

### 我的推荐顺序

**先走 S1（一两天内你就能在荣耀手机上亲手摸到厂商一镜到底的手感，风险隔离在只读试验页）**，同时在界面基础层先做姊妹篇里的 **包 E1（弹窗主次 + `MotionScheme` 动效令牌统一）**（无风险、所有路线都受益）。
如果 S1 摸完你觉得厂商这个回弹质感确实惊艳，再决定是扩大 S1 的安全场景、还是上 S2（全机型统一）或 S3（全量厂商原生）——不要在没摸到真机效果前直接拆主详情任务栈。
