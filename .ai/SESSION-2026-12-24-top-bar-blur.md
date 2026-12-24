# SESSION 2026-12-24 · 顶部模糊（状态栏 + 顶栏磨砂渐隐）第一期

> 用户带来一张带「全局模糊」开关的 App 截图（状态栏下方滚上来的文字被模糊渐隐、底部玻璃胶囊浮层），
> 问「和目前的液态玻璃效果很搭调，能否给项目加上？你认为可以吗」。
> 用户拍板选项：**第一期先只做顶部模糊**；开关策略 **独立开关、默认开启**。

## 1. 可行性判断（回答用户的依据）

- **不引第三方库**：项目已有自研、与 Haze 同架构的玻璃管线（`ui/glass/LiquidGlassSource.kt` 的 `contentLayer` +
  `GlassSheet.kt` 的 `frostedRenderEffect` 磨砂层 + `LiquidGlassSheet` 自备 scratch 中转层模式）。
- **版本门槛与截图天然一致**：`isLiquidGlassBlurSupported()` 判 `SDK_INT >= S`（Android 12），`minSdk = 26`；
  API < 31 直接回退原实色顶栏，不造假模糊。
- **列表穿透条件已具备**：主 Tab 列表让位走 `LazyColumn.contentPadding.top` / 顶部 `Spacer`（非外层容器 padding），
  内容容器从屏幕 `y=0` 铺到屏幕底，滚动内容本来就能画到顶栏背后。

## 2. 关键架构决策（避开两个鬼影坑）

1. **源里不能有顶栏**（否则顶栏不透明底色盖住列表、标题文字被录进源后被模糊层糊出重影）：
   - 移除 `MainShellScreen` 壳层 Box 上的 `.liquidGlassSource(...)`（原先它包住整页含顶栏）；
   - 新增 `LocalLiquidGlassSource`（壳层下发同一个 `glassSource`，与底栏共享 `contentLayer`，**不重复录源**）
     与 `LocalTopBarBlurEnabled`（`topBarBlurActive(requested, blurSupported)` 纯函数，避免壳层加 `&&` 超圈复杂度 14）；
   - 4 个主 Tab（密码 / 验证码 / 卡包 / 设置）在各自 `Scaffold` content lambda 的**内容层 Box** 上挂
     `liquidGlassContentSourceFromLocal()`（顶栏是这个 Box 之外的兄弟层、后画），且修饰符放在 `.padding(padding)` **之前**
     （保证多选底部选择栏出现时，源下沿仍铺到屏幕底，底栏采样不空）。
   - Tab 切换 AnimatedContent 过渡约 200ms 内两页短暂共享同一源：后画覆盖先画，bounds 相同，底栏高模糊下无感。
2. **顶栏模糊层自备中转层 + 不糊字**（`ui/glass/TopBarBlur.kt`）：
   - 自备 `rememberGraphicsLayer()` scratch 采样 `source.contentLayer` + `frostedRenderEffect(20dp)`；
   - 只画在 `drawBehind`（背景），标题与玻璃按钮照旧在其后画，永远清晰；
   - 先铺不透明主题色 `surface` 托底（透明空隙不发黑）→ 画模糊层（`clipRect` 严格裁在本层尺寸内，防止糊到下方列表）
     → 叠 `topBarScrimColorStops` 纵向渐变（alpha 0.95 / 0.88 / 0.45 / 0.0，下缘全透明无硬边）；
   - `VaultixExpressiveTopBar` 统一一处接入（7 处调用），开启条件 `LocalTopBarBlurEnabled && isLiquidGlassBlurSupported() && source != null && !OLED纯黑`；
     OLED 纯黑下直接走原实色逻辑（模糊纯黑仍是纯黑，避免黑带）；关闭 / 非主壳页面完全走原 `barBackgroundAlpha` 实色背景。
3. **非主壳页面 / 搜索态不受影响**：CompositionLocal 默认 `source = null` / `enabled = false`，详情页、二级设置页、
   搜索态（固定搜索栏顶栏）维持原状，留作后续铺开的观察基线。

## 3. 偏好与设置项（遵守门面函数上限）

- 新建 `GlassPreferences`（独立类注入同一 `DataStore<Preferences>`，键 `top_bar_blur`，默认 **true**）——
  `VaultixPreferences` 类 KDoc 明文要求「下一个再加时同样要提取，别堆回来」。
- `SettingsViewModel` 注入 `GlassPreferences`：`topBarBlur: StateFlow<Boolean?>`（初值 null 三态）+ `setTopBarBlur`。
- `MainActivity` 顶层收集 `topBarBlur`（`initialValue = isLiquidGlassBlurSupported()`，与 `liquidGlassDock` 同口径）
  → `VaultixApp` → `vaultEntryGraph` → `MainShellScreen` 显式参数传递。
- `AppearanceScreen`「背景与材质」组液态玻璃行下新增 `TopBarBlurRow`（图标 `BlurLinear`）：
  双 `enabled = blurSupported`、null 副标题不猜状态、不支持时复用 `setting_liquid_glass_unsupported`；
  新增 3 条文案（`setting_top_bar_blur` / `_desc` / `_off`）。

## 4. 验证与 CI 实证

- 新增单测：`GlassPreferencesTest`（3 例，真 DataStore 默认/读写/键名稳定）；
  `TopBarBlurTest`（5 例：scrim alpha 单调递减末位 0、源只在内容层且挂源在 padding 外、自备 scratch 且 clip、
  顶栏开关关闭保留实色回退、外观页三态与双 enabled）。
- 本地验证：`:core:datastore:detekt` + test、`:app:detekt`、`:app:compileFullDebugKotlin`、
  `:app:testFullDebugUnitTest` + `:core:datastore:testDebugUnitTest`（app + datastore 共 995 例）**0 失败**；
  静态门禁 `check_ui_hardcoded_text` / `check_production_safety` / `check_md_links` / `check_orphan_state` / `check_issues_index` 全绿。
- **顺手清上游孤儿字符串**：上游重做「库统计」后遗留零引用的 `vault_stats_breakdown`，已删（孤儿数回到 116，与既有基线漂移一致，未改基线）。
- 提交 `f09db443 feat(settings): 顶部模糊（状态栏+顶栏磨砂渐隐）独立开关默认开启（第一期）` 推 `main`（未推 `rele`、未发正式版）。
- `Android CI (Debug)` run `51494412401` **success**；`preview` prerelease 更新到 `f09db443`，
  附件 `Vaultix-f09db44.apk`（versionName `0.15.1-dev-f09db44`，41.2 MB），签名 `7e6c8c07…c1fd8` 与正式版一致可直接覆盖安装。

## 5. 待真机观察与后续候选

- 真机看：① 密码/验证码/卡包/设置四页滚动到顶时，状态栏与顶栏衔接处的模糊强度与下缘渐隐是否自然；
  ② 大标题展开态（未滚动）下顶栏是否透出均匀底色、状态栏图标可读性；③ 底栏模糊与玻璃菜单是否照常；
  ④ 低端 GPU 滚动掉帧情况。
- 若用户喜欢，第二期再议：真「渐进模糊半径」（AGSL 或分段模糊，而非模糊+渐变遮罩近似）、非主壳页面铺开、
  弹窗接 Android 12+ `Window.blurBehindRadius` 与浮层统一磨砂（截图里「全局模糊」的完整形态）。
