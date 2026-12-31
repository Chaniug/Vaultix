# SESSION 2026-12-30 · UI 精修（方案 B / E1–E3）、日志降噪与荣耀三 Kit 接入

> 主题：2026-12-30 一天的 UI 观感整改、动效治理、日志降噪与荣耀/金标能力接入，收口为 commit `7025c209`（72 文件，已推 `main`）。
> 下一天的主界面荣耀玻璃返工与 v0.18.0 发版见 [SESSION-2026-12-31](./SESSION-2026-12-31-honor-glass-fix-and-v0.18.0.md)，本篇不重复。

## 0. 一句话结论

本章回答：这一天最终交付了什么、落在哪里。

- 从架构与审美审计出发，按用户拍板落地方案 B（设置首页 / D1 库管理卡）与 E1+E2+E3（弹窗主次、列表 Inset Grouped、拆库前摇与详情折叠动效），并美化 ⋮ 三格菜单与切库抽屉。
- 接入三个原生能力并给出正式路径：SharedView「一镜到底」（正式 `ItemDetailActivity` / `CodeFullscreenActivity`）、荣耀 Risk Detect（安全自检）、荣耀通透控件 Kit（原生琉璃体验场）。
- 全部随 commit `7025c209` 推送 `main`；荣耀主界面悬浮玻璃试验当时未收口，留到次日返工（见 12-31 分篇）。

## 1. 现象 / 需求（可复现的最小事实）

本章回答：用户当天提出了哪些诉求，审计发现了什么硬问题。

- 用户先要求深度审计「后续方案与整体架构」和「高级感 / 动效 / 无缝过渡」，并强调出多方案前先渲染 HTML 对比图再拍板。
- 架构审计（未改业务代码）交付两篇报告：
  - [模块与边界审计](../Docs/progress/arch-audit-modules-and-boundaries-2026-12-30.md)（123 行）与[状态同步质量审计](../Docs/progress/arch-audit-state-sync-quality-2026-12-30.md)（129 行）。
  - 核心硬事实：主代码约 13.88 万行、`app` 占 70.2%（与 Bitwarden 现行 73.2% 相当，「app 大」本身不是差异）；真正差距在测试占比（Vaultix 测试/主代码约 38%、app 24.6%，Bitwarden 118%；`src/androidTest` 0 个 kt）与静态对象/规则分散。
  - 6 个结构缺陷（报告内带行号）：全局 `object` 会话/写锁与 Hilt 双轨、锁与活跃库状态散在 7 个类、`VaultKind` `when` 散布 ≥18 处且 UI 直摸 `Kdbx`、detekt 盲区（`LargeClass.allowedLines` 只算类体行数、`TooManyFunctions` 按文件 60 放过 3700 行 `ItemsScreen`）、无 WorkManager/Realtime 同步弱实时、14 个类自建孤儿 `SupervisorJob` scope。
- UI 审计交付：[审美动效审计](../Docs/progress/ui-aesthetics-and-motion-audit-2026-12-30.md)、[SharedView 评估](../Docs/progress/sharedview-kit-integration-eval-2026-12-30.md) 与两份方案 HTML（`ui-polish-options-2026-12-30.html`、`ui-aesthetics-options-2026-12-30.html`）。
  - UI 几何实锤：`SettingsRow` 单行图标比文字偏高 ~10dp；`SummaryPill` 在 `onClick=null` 时也画成假按钮；D1 行尾三按钮被 M3 顶回 48dp 共占 152dp 挤压文字；`DialogCloseButton` 用 `OutlinedButton` 导致主按钮也是描边（主次倒挂）；`EntryCard` 1.049 对比度细描边造成「200 个线框盒子」；库列表点击有 240ms 前置小剧场。
  - 无缝动画真源：金标联盟 ITGSA SharedView Kit（荣耀/OPPO/vivo/小米），Maven 内测仓是 HTTP（**禁用**），用官方 Gitee Demo 提取的本地 AAR。ROM 实现 `com.androidex.animation.sharedview.*` 已在用户荣耀 MagicOS 11 的 `framework-magic.jar` 中确认存在。

## 2. 根因 / 约束（为什么只能这样做）

本章回答：每项整改背后的约束与不能碰的红线。

- **日志刷屏根因（真机 107 条样本取证）**：64 条（60%）是 ROM 在 App 进程内打的系统框架 D 级日志（`AutofillManager` 50 条 + `AutofillClientController` 14 条），被旧 `LogScrubber` 按整行正文正则放行；`AwareLog` 借正文含包名混入白名单。修法是**只按独立 TAG 判定**，相邻重复折叠 `[xN]`。
- **详情页旧契约松绑的边界**：「详情必须在 NavHost + 纯横向位移」是 2026-09-13 治 targetSdk 36 预测式返回缩小露底的局部处方被过度泛化。正确解法是**开关隔离双通道**，不拆全局默认路径。
- **预测式返回与 SharedView 二选一**：预测式返回管手势预览、SharedView 管松手 `finish()` 形变，同开会叠播 ⇒ 全局 `enableOnBackInvokedCallback="false"` 保持不动。
- **既有测试契约避让**：
  - `#282` 单选单按钮对话框的边框是用户当年要求，不能一刀切删光 `OutlinedButton`；`DialogStyleRulesTest` 规则 1 原先按 `SingleChoiceRow(` 匹配已是 0 命中假绿，已改为 `RadioButton(` 通用特征。
  - `DialogStyleRulesTest` 禁裸按钮正则 ⇒ 新增实心/ tonal 封装走 `DialogFilledActionButton` / `DialogTonalActionButton`；设置页中文硬编码扫描 ⇒ `UpdateNotesFormatter` 放 `util` 包、日志标签用 ASCII。

## 3. 做法（改了什么，文件在哪）

本章回答：方案 B、E1–E3、日志、三个 Kit 分别落在哪些文件。

- **方案 B（设置页与 D1 库管理）**：
  - `SettingsRow` 改 M3 几何（单行 56 / 多行 72dp，`verticalAlignment` 按副标题切换，divider inset 56dp，组内 8 / 组间 24dp）；`SummaryPill` 在 `onClick==null` 时画 24dp 轻徽章。
  - 新增 `SettingsStatusHeroCard` 放设置首页顶部（删冗余 `group_appearance` 字符串，孤儿基线维持 112）；D1 拆上方选库紫雾卡 + 下方独立 `VaultStatsCard` 统计白卡，行尾只留 ★+⋮（同步进 ⋮ 第一项），锁定态补「解锁」按钮。
  - 顺手修 4 个通用隐患：开关占位点击 `placeholderToggleTarget`（防后台加载完偷改意图）、更新日志截取 `util/UpdateNotesFormatter.kt`（约束见 [8.14 §4](./conventions/8.14-发版SOP与预检.md)）、补「锁与安全 = `UnlockMethodScreen`」地图映射、D1 锁定态补去解锁入口。
- **E1（弹窗与 MotionTokens）**：全仓 `dismissButton` 消除裸 `OutlinedButton`（改 `DialogTextButton`）；更新弹窗「前往下载」实心、其余无框；新增 `ui/common/MotionTokens.kt`（`MotionScheme` 6 令牌桥）。
- **E2（密码列表 Inset Grouped）**：`EntryCard` 加可选 `shape/showBorder/containerColor/contentPadding`；`ItemRow` 组内 0 间距拼 22dp `surfaceContainer` 共享底板 + 72dp 缩进细分割线（左滑分割线跟随移动）；`ItemsRowStyleTest` 规则 6 同步反转。
- **E3（去前摇与局部动效）**：`VaultListScreen` 删 240ms 前摇与 `switching/dimmed` 点击直跳（保留 `BAR_ALPHA_IDLE` 常量过 `VaultLocalIdentityTest`）；详情页网址/密码历史/附件局部 `animateContentSize` + 箭头旋转。
- **追加观感**：⋮ 三格菜单两侧胶囊 `glassDecoPill` 保留但 `alphaScale` 降到 0.55 更清透；`VaultSwitchSheet` 重写为 22dp 共享底板 + 细线 + tonal 默认徽章。
- **SharedView 正式路径与体验场**：见定稿 [荣耀原生Kit与液态玻璃接入 §6](./decisions/荣耀原生Kit与液态玻璃接入-定稿.md)，文件为 `ui/detail/ItemDetailActivity.kt`、`ui/qr/CodeFullscreenActivity.kt`、`ui/detail/CodeLaunchSupport.kt`、`ui/motionpreview/*`、`SharedViewBridge`。
- **Risk Detect 与通透控件**：见定稿 [§5、§7](./decisions/荣耀原生Kit与液态玻璃接入-定稿.md)，文件为 `app/libs/hnvisualeffect-11.0.0.134.aar`、`app/libs/magic-android-35.40.1.200.jar`、`app/libs/sharedview-kit-1.0.0.5.aar`（`.gitignore` 逐文件 `!` 例外放行）及 `ui/honorpreview/` 下各文件。
- **荣耀商店合规备忘**：若上架荣耀商店且包含通透与风险两个 SDK，隐私声明需列出「Translucent Component Kit」「风险检测服务」（均声明不处理个人信息）。

## 4. 验证（命令 / 用例 / 真机）

本章回答：这批改动靠什么确认是对的，有什么遗留坑。

- 门禁：全仓 / `:app:detekt` 绿；`:app:testFullDebugUnitTest` 1094~1095 全绿（新增 SHA-256、禁 NEW_TASK、非导出、Manifest 关预测式返回、传递依赖防回退等测试）。
- **环境固有失败（非代码回归）**：`:core:datastore:testDebugUnitTest` 有 3 条旧测试在 Windows 本机因 `File.renameTo` 不能覆盖已有文件报 `Unable to rename`（`GlassPreferencesTest` 2 + `MaskNotesTest` 1），CI Linux 正常。
- 真机 A/B（MagicOS 11）：
  - SharedView 开关 ON：点真实密码卡 → 同 task 打开 `ItemDetailActivity`，`VaultixSharedView` 回调 `mode=0`（约 516ms）与返回 `mode=1`（约 463ms）；开关 OFF 保持原 `MainActivity` NavHost。
  - Risk Detect：设备健康返回 `0`、前序风险应用 `0`；用 `adb shell input tap` 注入触摸，`TouchDetect` 返回 **0 / 100**（识破模拟注入）。
  - 通透体验场：识别高端档 + 液态材质，`IColorChangedReceiver` 真实回调，Dock 在蓝/绿卡片上透出对应折射。
- 图标资源修复：`brand_composer.xml` 单条 `pathData` 过长触发 `STRING_TOO_LARGE`（39,584B → 拆至 31,626B）。

## 5. 未决与指针（下一篇读哪里）

本章回答：这一天结束后还有哪些没收尾的线头，去哪继续读。

- 荣耀玻璃主界面「`decorView` 试验层」在 `7025c209` 之后仍留在工作区且有严重交互 bug，次日按「修复版荣耀方案」重做（顶栏撤回纯 Compose、菜单/`+` 改独立 Popup、底栏四层结构），详读 [SESSION-2026-12-31](./SESSION-2026-12-31-honor-glass-fix-and-v0.18.0.md)。
- 启动闪退防线教训（清理脚本曾误删 `vaultEntryGraph(...)` 整行调用导致编译与单测全绿、装机才崩）已记为 [01 篇 #313](./issues/01-构建与环境-part16.md)，防线 `VaultixNavGraphRegistrationTest`。
- 架构审计提出的长期改进项（测试占比提升、去全局静态 `object`、收敛 `when(kind)`、detekt `MaxLines`、引入 WorkManager/Realtime）**均未拍板动工**，只作后续规划背景，别当成已派单任务自动施工。
