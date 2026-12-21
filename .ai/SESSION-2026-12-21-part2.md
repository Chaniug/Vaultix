# SESSION 2026-12-21（part2）—— 液态玻璃扩展 + 底栏玻璃珠 + 通知 / 下拉刷新 / 同步提示改版

> **一句话**：底栏液态玻璃升级为标准光学配方（模糊 5dp / 折射 14dp / 色散 2.8dp / 饱和 1.50），
> 并按全项目选点扩到「+」面板、玻璃卡片、多选条、⋮ 菜单、底栏加号；加号最终做成 **52dp 内嵌玻璃珠**
> （直接复用 `LiquidGlassLayer` 七层光学）；同时改版纯文字通知、下拉刷新细线、无底色同步提示条；
> `VERSION` 0.13.19 → 0.14.1。提交 `4e9fe6f4` 已推 main。

## §0 背景与范围

- 同日 part1 = 冷启动默认库修复（见 `SESSION-2026-12-21.md`）；本篇是当天晚间的 UI / 材质批次。
- 设计对比页全部在 `Docs/progress/*-2026-12-21.html`（用户拍板后再施工，方案阶段不动代码）。

## §1 液态玻璃（方案 A 配方 → 全项目扩展）

### §1.1 底栏光学配方（方案 A，用户选中推荐档）

- `ui/glass/LiquidGlass.kt`：模糊 24→**5dp**、折射 5→**14dp**、色散 1.2→**2.8dp**、饱和 1.38→**1.50**、
  填充浅 0.44→**0.34** / 深 0.56→**0.46**。
- `LiquidGlassTest` 断言同步改成「模糊 3–8dp、折射 ≥2× 模糊、填充 ≥0.30」。

### §1.2 全项目选点（先选区域，再做细节）

三条硬约束：玻璃 = 同窗录源（`glassSource`）→ 浮层采样；`ModalBottomSheet` / `DropdownMenu` / `Dialog`
是独立窗口拿不到录源；**一份源只服务一个浮层**。

| 档 | 区域 | 状态 |
|---|---|---|
| P0 | 「+」动作面板（整面同窗玻璃浮层）+ 玻璃卡片 | ✅ 已做 |
| P0 | 多选操作条 `SelectionActionBar`（悬浮玻璃胶囊，静态外观无真模糊） | ✅ 已做 |
| P0 | ⋮ 更多菜单（壳层投递 `GlassMoreMenuOverlay`，非 M3 DropdownMenuPopup） | ✅ 已做 |
| P0 | 底栏加号（D′ 内嵌玻璃珠，见 §2） | ✅ 已做 |
| P1 | 其余 4 个底面板、FAB ×4、顶栏 ×11 | ⏳ 未做 |

### §1.3 新增基础设施

- `ui/glass/GlassSheet.kt`：`LiquidGlassSheet`（专属 scratch 层 + 24dp `frostedRenderEffect` + `drawGlass` 装饰；
  `drawGlass` 改 `internal`）。
- `ui/glass/GlassOverlayHost.kt`（壳层投递宿主 + `LocalGlassOverlayHost` + `GlassOverlayHostRender`）。
- `ui/glass/LocalLiquidGlass.kt`：`LocalLiquidGlassEnabled` 把开关下发给页面内浮件。
- `ui/shell/GlassAddActionSheet.kt`：同窗「+」面板（遮罩 + 滑入滑出 + 下拉 96dp 关闭 + BackHandler）。
- `ui/glass/GlassTint.kt`：`nightGlassTint`（H 不变、S×1.35 下限 .48、V×0.62 上限 .56）、
  `GlassBubbleInkLight #3B5BC4` / `GlassBubbleInkDark #A9C0FF`。
- `ui/common/DockInsetSnackbarHost.kt`：给 SnackbarHost 加 `bottomInset` 让位（见 §3）。
- `MainShellScreen`：`CompositionLocalProvider + Box` 包壳层；液态开 → `GlassAddActionSheet`，关 → 原 ModalBottomSheet。

### §1.4 玻璃卡片的真机反馈迭代（`AddActionSheet.kt`）

- 色相：5 个固定色 `GLASS_TINT_*`（薄荷青 / 玫瑰粉 / 鸢尾紫 / 天蓝 / 杏橙）+ hero 主卡玻璃化（64dp）。
- 「黑坨」修复：径向渐晕（中心全透明）→ 竖向三段渐变（上浓 / 中淡 / 下中等）+ 奶白底。
- 夜间人因：`nightGlassTint` 压暗提饱和；4 套 `GlassCardTone`（日/夜 × 普通/主卡），深色整体降一档。
- 字号 / 剪影：玻璃 hero 17sp SemiBold、卡标签 15sp SemiBold + 0.15sp 字距；六个剪影各补 accent 细节；
  玻璃模式走 `rememberGlassDarkTone()`（`AddActionSheetStyleTest` 禁 `isDarkSurface` 字样）。
- `MenuActionCell` 保留 `MaterialTheme.colorScheme.primaryContainer` / `onPrimaryContainer` 全限定写法
  （`ItemsMoreMenuGroupingTest` 逐字面试）。

## §2 底栏加号 → D′ 内嵌玻璃珠（`VaultixBottomDock.kt`）

- 演化：蓝方块 → 固定蓝（动态取色下曾灰紫：设备证实 `dynamic_color=true`，`colorScheme.primary` 是壁纸派生色）
  → 手绘玻璃珠（用户：「光照效果有点蠢」）→ **复用 `LiquidGlassLayer`**（用户确认「好看多了」）。
- 最终实现（`AddButton`，glass = 液态档）：
  `LiquidGlassLayer(shape = CircleShape, source = null, style = liquidGlassStyle(dark, surfaceContainerHigh),
  material = Liquid, press = derivedStateOf { GlassPress(pressIntensity) })`，内容 `Box(fillMaxSize)` 撑 52×52；
  七层 `drawGlass`（填充 / 上沿高光 / 内阴影 / 通透 / 按压流光 / 镜面 rim / 焦点 sheen）与底栏同源。
  - `source = null` ⇒ 不做 blur，透出的是底栏已模糊玻璃；`pressIntensity = animateFloatAsState(GlassPressInSpec)`。
  - 尺寸 52dp 圆（嵌在 60dp `DockBarHeight` 正中，上下各 4dp）；磨砂 / 实色档仍 52×48 实心 primary 方块。
  - 图标墨色 `GlassBubbleInkLight / Dark`（固定，不吃动态取色）。
- tab 按钮不另加玻璃珠：`DockTabItem` 已有 press 缩放 0.88 + pill 变色 + 图标 one-shot；dock 级
  `GlassPress` 由 `DockRow` 的 pointerInput 覆盖整条（含 tab）。
- 方案页：`dock-add-button-options` / `dock-bump-detail` / `dock-bump-inset`（均 `-2026-12-21.html`）。

## §3 通知 / 下拉刷新 / 同步提示

- **底部通知**：`DockInsetSnackbarHost` 改纯文字（无容器：白字 13sp + 两层暗晕，底栏上 8dp）；
  `ItemsScreen` / `TotpCodesScreen` / `CardWalletScreen` 的 `snackbarHost` 改传 `bottomInset`。
- **下拉刷新**：`threshold 96dp`（M3 松手才触发）保留；`indicator` 从圆底云朵 → 顶栏下沿细线
  `PullRefreshHairline`（整页叠层，`barPadding` 定位；拖动 `distanceFraction` 展开，syncing 全宽淡轨 + 35% 亮段 1200ms）。
- **顶部同步提示条**：`SyncNoteBanner` → 无底色轻行（去 `Surface` / `VaultixMorphingProgressBar` /
  `errorContainer` 红底）；Warning 改 error 图标 + `onSurface` 正文 + 紧凑 TextButton（冲突 = 「选择」）。
- **KDBX 冲突提示**：去红底，文案一字未改。
- 设置开关改名：「液态玻璃底栏」→ **液态玻璃**（开/关/不支持三句 desc 同步改口径）。

## §4 构建 / 环境 / 门禁

- 本机构建：`gradle 9.8.2` + `-Dorg.gradle.java.home='D:\Program Files\Android\Android Studio\jbr'`
  （AS 生成的 `gradle/gradle-daemon-jvm.properties` 要求 JETBRAINS 25）—— 该文件与 `settings.gradle.kts`
  的 foojay 插件**未入库**（避免 CI 的 JDK 不匹配）。
- 推送前本地跑：`detekt`（全绿，修了 6 个新文件的 license 头超长、`ItemsScreen` 151→146、`MainShellScreen` 155→145）、
  `assembleFullDebug`、相关规则单测（LiquidGlassDockRules / LiquidGlassTest / AddActionSheetStyle /
  ItemsMoreMenuGrouping / TopBarTitle / ItemsRowStyle）。
- 提交 `4e9fe6f4`（feat(ui)）已推 main；随后合并 Dependabot #38（androidx 组）/ #41（biometric 1.4.0），
  关闭 CI 红的 #37 / #39 / #40；远程分支剩 `main` / `rele`。
- adb 性能体检（当天下午，顺带）：冷启动 597ms；解锁页 PSS 241MB；滚动 jank 2.44%；切 tab p95 77ms；
  heap dump MainActivity / UnlockViewModel 各 1。

## §5 未决 / 指针

- 「新建登录」玻璃主卡 `heroTint` 仍用 `scheme.primary` / `primaryContainer`（动态取色下跟随壁纸），
  未统一为固定玻璃色（用户未点头）。
- 液态玻璃 P1 未做：4 个底面板、FAB ×4、顶栏 ×11。
- AS 2026.2.3 Profiler transport 与 Android 17（API 37）不兼容（`RST_STREAM INTERNAL_ERROR`），
  与无线/USB 无关；性能数据走 adb 命令行。

## §6 收尾：依赖 PR / 分支清理 / 清理与发布 v0.14.1

- **GitHub PR**：5 个 Dependabot PR 全部处理 —— CI 全绿的 #38（androidx 组）/ #41（biometric 1.4.0）已 squash 合并；
  CI 红的 #37（compose）/ #39（kotlin 2.5.0）/ #40（other 12 项）已关闭并附原因。远程分支只剩 `main` / `rele`。
- **清理**：临时目录本会话产物（截图 / hprof 转储 / 提取的 m3 源码等，约 139MB）已删；
  `gradle/gradle-daemon-jvm.properties`（AS 生成）已删；本地 `settings.gradle.kts` 的 foojay 插件改动已还原；
  当天草稿 `.workbuddy/memory/2026-12-21.md` 已并入本篇后删除。更早的本地草稿按 8.9 红线未盲删。
- **README**：`.ai/README.md` 591 → 142 行；顶部 469 行状态块（12-02 ~ 12-21 上午）整块迁到
  `archive/README-状态块-2026-12-02至21.md`（链接统一加一层，check_md_links 339 文件全绿）。
- **v0.14.1 发布**：`main`（`eaeab0a2`）快进推到 `rele` → `Android Stable Release` 第一次因 Maven Central
  `429 Too Many Requests` 失败（非代码），重跑成功；tag `v0.14.1`，APK 7.0MB + `checksums-sha256.txt`，
  release notes 用人工版 `Docs/release-notes/v0.14.1.md`。
