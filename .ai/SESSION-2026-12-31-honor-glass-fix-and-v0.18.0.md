# SESSION 2026-12-31 · 修复版荣耀原生琉璃与 v0.18.0 正式版发布

> 主题：荣耀原生玻璃从 `decorView` 失败方案重构为用户拍板的「修复版」，用户真机亲测通过；随后 bump `v0.18.0` 并经 PR #45 发正式版。
> 前一日的 UI 精修 E1–E3 与三 Kit 初次接入见 [SESSION-2026-12-30](./SESSION-2026-12-30-ui-polish-and-honor-kits.md)；接入长期契约见 [定稿](./decisions/荣耀原生Kit与液态玻璃接入-定稿.md)。

## 0. 一句话结论

本章回答：这一轮的最终状态与两个关键 commit。

- 主界面荣耀原生琉璃按**修复版方案**落地并获用户真机亲测确认（「好了没问题了」），连同前一批 UI 精修经 `4bf5c296` 推上 `main`。
- `v0.18.0`（`versionCode 18000`）经发版提交 `9e03dd11`、GitHub **PR #45** 远端合并进 `rele`（merge `31a394d9`）触发正式版流水线（流水线结果见 §4 实时核验记录）。

## 1. 现象 / 需求（可复现的最小事实）

本章回答：为什么前一晚做的荣耀玻璃被推翻，用户到底看到了什么。

- 前一轮把荣耀原生玻璃挂到窗口根 `decorView` 做悬浮层后，用户实测连续反馈：
  - `⋮` 点不开；点「搜索」却在搜索页弹出属于 `⋮` 的菜单；菜单错位靠左、文字发灰，截图指出「库名字变黑了」。
  - 底栏有方形重影/残影；按住透镜滑动后「底栏停在某个按钮上把按钮遮住」；出现「闪退」体感。
  - 「密码 → 验证码 → 卡包，卡包就点不动了」「左一、左二按钮点击不灵敏」「好像是你调整透镜那块搞出来的」。
- 中间用户曾先拍板「选项 B」（主界面全撤荣耀玻璃只留 dev 体验场），随后追问「荣耀的那些问题你应该可以完善修复的吧」，经给出三根因对照后改拍板**「修复版荣耀方案」**。

## 2. 根因 / 约束（为什么只能这样做）

本章回答：每个现象背后的真正机制，详细坑条目索引到哪。

- **菜单串点、错位、点不开**：玻璃挂 `decorView` 靠 `onGloballyPositioned` 下一帧同步 `Margin`，与 Compose `offset` 两套坐标系各算各的；原位置还留了 `alpha(0f)` 的隐形菜单副本在抢点击。详见 [06 篇 #310](./issues/06-界面与交互-part31.md)。
- **库名变黑**：库名 `Text` 未传 `color` 吃 `LocalContentColor`，而荣耀玻璃里的孤立 `ComposeView` 只套 `MaterialTheme` 没套 `Surface`，`LocalContentColor` 默认是 `Color.Black`（同卡其它显式传 `onSurfaceVariant` 的副标题所以正常）。
- **底栏点击死区（验证码槽 0/6、其它槽 6/6 实测）**：透镜 `AndroidView` 移过某槽后即使 `alpha=0` 隐形，Compose 仍对它做命中测试，把底下 `DockRow` 该槽点击整块截走。详见 [06 篇 #311](./issues/06-界面与交互-part31.md)。
- **透镜空壳/图标叠影/切边**：① `drawWithContent` 画布里 `size` 取到了内层被测量的整行宽而非透镜宽；② 手拼三段 `translate/scale` 矩阵乘法顺序反了导致越偏越远；③ `graphicsLayer` 放大位图发虚且自带 `graphicsLayer` 的子项挖洞挖不掉。
- **「闪退」体感真相**：日志里该时段无 Java FATAL 也无 native tombstone；进程变化来自清后台 `remove task`。用户感到的「闪一下」主要是：① 拖到 `+` 槽松手触发 `onAdd` 弹出近 2/3 屏高面板抢焦点；② 测试脚本连按 Back 把主界面退回桌面（`topResumedActivity` 变桌面）。**教训：验证时不要用连按 Back 恢复现场，也不要把系统返回桌面说成 App 崩溃，先看 `am_proc_died` / `dropbox` / tombstone。**

## 3. 做法（改了什么，文件在哪）

本章回答：修复版荣耀方案的四个落地模块分别改了哪些文件。

- **顶栏三圆钮回归纯 Compose**：`ui/glass/GlassIconButton.kt` 删掉荣耀分支，恢复 `GlassButtonShell`，48dp 热区完整，永远不走 `LocalHonorGlassEnabled`。
- **荣耀琉璃弹窗基座**（`ui/glass/HonorGlassWidgets.kt` 整体重写，废弃 `decorView`）：
  - 内部 `Popup`（`FLAG_LAYOUT_NO_LIMITS` 关、`clippingEnabled` 允许屏幕内微调）+ `AndroidView` 包 `HnVisualEffectLayout`（通过官方 `createTouchThroughGlass` / 原生构造路径建立，具体见文件内 `createHonorGlassPanel`）+ 内部 `ComposeView`。
  - 子 `ComposeView` 用 `setViewTreeLifecycleOwner` 等扩展函数挂宿主 owner，外层 `Surface(contentColor = cs.onSurface)` 显式提供内容色；`MenuVaultHeader` 库名也补上显式 `color = onSurface` 双保险。
  - `HonorGlassDropdownPopup`（宽 280dp、圆角 24dp、间距 6dp，靠右对齐锚点）；`HonorGlassBottomSheetPopup`（**通栏全宽、底边贴屏底**、圆角 28dp、`rimMargin=0`，`navigationBarsPadding` 在 `GlassAddActionSheet` 面板内容内侧）。
- **⋮ 菜单三路径分流**：
  - `ui/items/HonorItemsMoreMenu.kt`（新文件，避免 `ItemsScreen` 超 `TooManyFunctions` 60 上限）承接荣耀 `HonorGlassDropdownPopup`；共用菜单子组件改 `internal`。
  - `ItemsScreen.kt` 的 `ItemsMoreMenu` 保留经典 `DropdownMenuPopup` 与 2 个 `MenuGroup` 原样内联（`ItemsMoreMenuGroupingTest` 按 `bodyOf("ItemsMoreMenu")` 检查这些锚点，抽出去会误红！）；非荣耀液态仍走 `GlassMoreMenuOverlay`（`LiquidGlassSheet`），并清理了原 `GlassMoreMenuOverlay` 里的 `honorGlass` 分支。
- **底栏四层结构**（`ui/shell/HonorGlassDockSurface.kt` 重写 + `VaultixBottomDock.kt` 开放参数）：
  - L1 静态荣耀底槽 `AndroidView`（`isInteractive=false`）→ L2 常态视觉 `DockRow`（`clearAndSetSemantics`）→ L3 小透镜 `AndroidView`（`offset` 平移、`setCornerRadiusWithClipChildren`、内部 `drawWithContent` 矢量放大行 + 高不透明琉璃底盖实）→ L4 顶层 `alpha(0)` 纯 Compose `DockRow` 独占 `pointerInput` / `clickable` / 无障碍语义。
  - `VaultixBottomDock.kt`：`DockRow` 与 `awaitDockGesture` 加 `lensShowOnHold: Boolean = true`（荣耀传 `false`，去掉 120ms 按住计时器，只在 `!dragged && dx >= slopPx && dx > dy` 首次越阈时 `lens.onShow()`）；`DockLensTabsRow` 去 `private` 供透镜内复用。
- **三档互斥与文案**：`GlassPreferences` 互斥写入、外观页文案改准（荣耀液态说明不再承诺「顶栏按钮换琉璃」），`HonorGlassDockRulesTest` 整体改写为钉住正确架构的防回归断言。

## 4. 验证（命令 / 用例 / 真机）

本章回答：本地门禁、真机测试和用户验收分别拿到了什么结果。

### 本地门禁与脚本测试证据

- **本地门禁（全绿）**：全仓 `detekt` ✅；`:app:testFullDebugUnitTest` 全量 ✅（1m15s）；CI 工作流里提取的 45 个 Python 门禁 + 孤儿字符串 `--gate`（112 基线）✅。
  - 注：12-31 发版门禁脚本曾直接解析 `.github/workflows/ci-debug.yml` 单行 `python3 "$GITHUB_WORKSPACE/...py"` 步骤执行，比手写清单可靠。
- **脚本实测有效证据**：荣耀 ⋮ 菜单窗口真实边界 `(206, 364, 1186, 1419)`（980px=280dp），右缘 `1186` 与 `⋮` 右缘 `1186` **0px 误差**，顶边 `364 = 锚点底 343 + 21px(6dp)`；库名区域亮像素占比 `0.176`（亮字非黑字）；点搜索正常打开搜索框且不再混入菜单。
- **测试工具踩坑教训（接力别重蹈）**：
  - `adb shell input motionevent` 分多次 shell 调用会被系统拆成不连续流（前一个流被 `ACTION_CANCEL`），测长按拖动不可靠；`input draganddrop` 在该 ROM 上没触发透镜。
  - 无线 ADB 每次 `screencap` 需 1~2s，`sleep 0.3s + 截图` 实际间隔 2s 多，想抓「拖动中」必须用**长时长连续 swipe（如 8s）**再抓图。
  - `uiautomator` XML 里全宽 `click=True` 节点可能是**悬浮底栏下方露出的列表卡片**（本例卡片宽 `56..1200`），不能当成底栏容器节点去点中心。
### 用户亲测验收与正式版发布核验

- **用户亲测验收（最终判据）**：00:36 装四层触摸架构包后用户拍板「这次我自己来验证，好了我会告诉你的」，随后回复「好了没问题了」。此后只把「+」面板改回全宽贴底并装机（`lastUpdateTime=00:42:29`），用户确认「可以了，没问题了」。
- **发版与预检记录**：
  - `main` 基线 `4bf5c296` 的 `Android CI (Debug)` run `52794442933` ✅ success。
  - 本地 `:app:assembleFullRelease` 首轮因荣耀裸 AAR 缺 `R$integer`/`R$styleable` R8 报错失败，补 `proguard-rules.pro` 两条 `-dontwarn` 后 **5m31s BUILD SUCCESSFUL**（详见 [01 篇 #312](./issues/01-构建与环境-part16.md)）。
  - 本地正式包核验：签名 SHA-256 `7e6c8c07…1fd8` ✅、`versionName=0.18.0`、`versionCode=18000`、体积约 8.1 MB；**未安装正式版到手机**。
  - 版本提交 `9e03dd11` 推 `main` → PR #45 远端 merge（`31a394d9`）→ `Android Stable Release` run `52797700606`。
  - **最终发布结果（已核实，01:11 发布完成）**：`Android Stable Release` run `52797700606` `completed / success`（`headSha = 31a394d90185d7dae7d0c20b204eb0b844d765a8`）。GitHub `/releases/latest` API 确认为 **`v0.18.0`**（标题 `Vaultix v0.18.0`，`draft=false`、`prerelease=false`、`target_commitish=31a394d9…`，发布时间 `2026-12-31 01:11:05 +08:00`，URL `https://github.com/Chaniug/Vaultix/releases/tag/v0.18.0`）。
  - 资产经 API 核实：`Vaultix-v0.18.0.apk` **8,099,899 B**（GitHub API 计算的 digest 为 `sha256:76360cff7b905f6be3afa6bd826214e4f74a3ab609a59fc3da1a86265d902530`）与 `checksums-sha256.txt`（86 B）齐全。远端 tag `refs/tags/v0.18.0` 精确指向 `31a394d9`（与 `origin/rele` 一致），本地 `rele` 分支引用已同步到该提交。
  - **诚实边界**：本机代理把 CDN 域名 `release-assets.githubusercontent.com` 解析到 `127.0.0.1:443` 导致资产文件下载被拒，故**未实测下载远端文件内容**（API 元数据与 Latest 身份均已核实，见 [8.7](./conventions/8.7-环境.md) 与 [8.14 §3](./conventions/8.14-发版SOP与预检.md)）。本地预检包虽同为 8,099,899 B，但 SHA-256 是 `846ad956…`（tag 元数据/签名块差异），**不能拿本地包哈希当线上包哈希**。
  - 正式版未代下未代装到用户手机；用户可自行前往 Release 页下载覆盖安装（签名指纹 `7e6c8c07…1fd8` 与 v0.17.0 一致，可直接覆盖）。

## 5. 未决与指针（下一篇读哪里）

本章回答：发完版之后还剩什么、下一棒从哪接。

- **`v0.18.0` 已发布 Latest 并完成 API 核验**，本条收口，无发版欠账。若用户下载安装正式版后反馈问题，按正式版反馈另起排查，别把 debug 行为直接外推。
- 长期架构债（架构审计 6 项）与 KDBX `3B` 合并等原待办不变，见 [next-steps.md](../Docs/progress/next-steps.md) 顶部，未拍板不动工。
- 工作区若仍留有 `.workbuddy/memory/2026-12-30.md` / `2026-12-31.md` 流水草稿，其有效事实已全部并入本篇与 [SESSION-2026-12-30](./SESSION-2026-12-30-ui-polish-and-honor-kits.md)，后续查细节优先读 `.ai/SESSION-*`。
