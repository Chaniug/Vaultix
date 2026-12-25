# SESSION 2026-12-24 晚 · v0.15.2 液态玻璃四项观感返工（底栏 / 添加面板 / 顶部模糊 / 按压双层圈）

> 用户真机装了 v0.15.2 后反馈 4 条（附 4 张截图）：
> 1. 底栏液态玻璃「脏兮兮、光照和光线强度不对、和整体不搭、发灰暗」（尤其浅色）；
> 2. 通行密钥界面顶部模糊没做出来、具体条目（详情）页上方也没做出来，没和主页效果匹配；
> 3. 加号面板玻璃块配色/质感不对：深色模式脏、不够亮；整体同色系太接近、观感疲劳；
> 4. 底栏按钮按下「感觉有两层，内层的圈圈透明按钮边框很明显」；希望外框有「透亮的折射」、按动是果冻感。

## 1. 根因（为什么 v0.15.2 之后的 Haze Glass 迁移把观感做坏了）

- **底栏脏灰**：`LiquidGlassLayer` 的 Haze Glass 分支 `backgroundColor(style.fill)` 用的是主题
  `surfaceContainerHigh`（**冷灰**：浅色 `#EBEAE9` / 深色 `#282827`）作底 + `GlassStyle.clear` 自带
  rim/ambient + 又叠了一层自绘 `drawGlassOverlay`（`drawSpecularRim` 2dp + `drawFocusSheen`）⇒
  ① 浅色整条是灰板、深色在暗底上是脏块；② Haze 的 specular rim 与自绘 2dp rim 叠成「两道光边」。
- **双层圈**：`DockTabItem` 按下时 `drawPressedGlassLens` 沿轮廓画 1.6dp 白色 `Stroke` 圈；
  `SlidingGlassPill` 选中药丸又画 1.1dp 白 rim `Stroke`；再加上 Haze Glass 整条胶囊自己的 rim
  ⇒ 透明边框叠两层；且选中态 `SELECTED_LENS_INTENSITY = 0.55` 常亮透镜光斑 + 药丸也叠成「内层又套一层」。
- **顶部模糊没覆盖**：v0.15.2 把 Haze 源放进 MainShell（4 Tab）与 10 个设置二级页；
  `PasskeysScreen` / `ItemDetailScreen` / `FoldersScreen` 走 `VaultixExpressiveTopBar`，但不在
  `MainShellScreen` 的 `LocalVaultixHazeState` Provider 作用域里（`NavHost` 中的 sibling 路由），
  `LocalVaultixHazeState` 为 null、也没有挂源 ⇒ 顶栏退回实色，看不到模糊。
- **添加页玻璃块**：`GLASS_TINT_*` 9 色里 Login/Identity 都是 ~226° 蓝紫（撞色）、整体淡粉彩
  `V 0.92~1.0 / S 0.14~0.21`；夜间 `nightGlassTint` 一律 `coerceIn(0.34, 1f)` + `V → 0.46`
  ⇒ 9 张卡全部变成同一块「0.34/0.46 灰蓝紫」+ `GLASS_TILE_NIGHT_TONE bottomShade 0.16`
  把下半截压灰 = 「脏、不够亮、同色系太接近」。

## 2. 修复（2026-12-24 晚，提交 `8adb8eda`）

### 2.1 `ui/glass/LiquidGlass.kt`（底栏 + GlassSheet 面板共用）
- 把 Haze `GlassStyle` 构建从 `LiquidGlassLayer` 抽成 `rememberHazeGlassStyle(material, style)`
  （原函数 `when + 多个 if(dark)` 圈复杂度 22 > detekt 14）。
- **液态玻璃档**：`backgroundColor(Color.Transparent)` + `tint(Color.White.copy(alpha = 0.14 light /
  0.10 dark))`（中性白薄 tint，不用主题冷灰 `style.fill`），`specularIntensity` 0.58/0.42、
  `edgeShadow` 0.12/0.24、`ambientResponse` 0.35/0.22、`chromaticAberrationStrength` 0.14/0.12；
  `lightPosition(BiasAlignment(0, -0.6))` 顶光（不再灯打在正中心）；
  折射 `refractionStrength` 0.52→0.62、`heightFraction` 0.24→0.28、`detailIntensity` 0.32→0.40、
  `displacement` 34→38dp、`depth` 0.78→0.80、`blurRadius` 9→7dp（边缘折射更可读）。
- **磨砂档**：`specularIntensity` 0.45/0.38、`edgeShadow` 0.12/0.20、`ambientResponse` 0.15/0.08（分深浅）。
- **不再叠自绘 `drawGlassOverlay`**（Haze 自带 specular rim + edge shadow 已足够），
  消除「两道光边 / 边发虚」。自研（无 HazeState 回退）链路的 `drawGlass` 原样保留（误删已恢复）。
- 新增常量：`LIQUID_TINT_ALPHA_LIGHT/DARK`、`LIQUID_SPECULAR_ALPHA_*`、`LIQUID_EDGE_SHADOW_ALPHA_*`、
  `LIQUID_AMBIENT_ALPHA_*`、`LIQUID_CHROMA_*`、`FROSTED_*`、`LIQUID_LIGHT_BIAS_*` 等。
- `ui/glass/GlassSheet.kt`（`+` 面板底板）：同样去掉自写 `drawGlassOverlay` 叠层，深浅分档加
  `edgeShadow` / `ambientResponse`。

### 2.2 `ui/shell/VaultixBottomDock.kt`（去双层圈）
- `drawPressedGlassLens`：删掉沿轮廓 1.6dp `Stroke` rim 圈（与 Haze rim / 选中药丸叠成两层），
  只留按下时按钮内部径向提亮；相关 `LENS_*_RIM_*` 常量删除。
- `drawSelectedGlassPill`：删掉 1.1dp 白 rim `Stroke`，只留柔和 tint 填充 + 顶部柔光；
  `DOCK_PILL_RIM_WIDTH` 删掉。
- `glassLensIntensity(press)`：不再给选中态常亮 0.55 的光斑（原会让选中格内又套一层圈），
  只在真正按下时亮；`SELECTED_LENS_INTENSITY` 删除。

### 2.3 顶部模糊覆盖扩到 3 个 NavHost 顶层路由页
- `ui/passkeys/PasskeysScreen.kt`、`ui/detail/ItemDetailScreen.kt`、`ui/folders/FoldersScreen.kt`：
  各自 `val subpageBlur = rememberSubpageTopBlur()`（同 10 个设置二级页同一套）：
  - 源挂内容容器 `Modifier.subpageTopBlurSource(subpageBlur)`（顶栏的兄弟层，不糊标题）；
  - 顶栏 `VaultixExpressiveTopBar` 外包 `CompositionLocalProvider(LocalVaultixHazeState provides
    subpageBlur.hazeState, LocalTopBarBlurEnabled provides subpageBlur.active)`。
- 未动 `VaultixExpressiveTopBar` 与 `topBarHazeBackdrop`（主页观感保持不动）。

### 2.4 `ui/shell/AddActionSheet.kt` + `ui/glass/GlassTint.kt`（面板玻璃配色）
- 9 个浅色粉彩重排（色相环拉开）：LOGIN/HERO 蓝 223°、NOTE 薄荷绿 133°、CARD 樱粉 347°、
  **IDENTITY 改为暖琥珀 32°**（原与 LOGIN 撞 226°）、SSH 天蓝 203°、WIFI 青绿 170°、
  BARCODE 紫 267°、GENERATOR 暖金 40°；全部保持明度高、饱和 ≤ 0.22 的粉彩口径。
- `nightGlassTint`：`S` 从 `coerceIn(0.34,1f)` 改为 `coerceIn(0.24, 0.62)`（保留各类饱和度差），
  `V` 上限 `0.46 → 0.58`（更亮）；并把实现改为**纯 Kotlin HSV**（不再走 `android.graphics.Color`），
  JVM 单测可直接验证。
- `GLASS_TILE_NIGHT_TONE` / `GLASS_HERO_NIGHT_TONE`：`baseAlpha 0.62/0.70 → 0.74/0.80`、
  `bottomShade 0.16 → 0.06`（不再把下半截压灰）、`sheen 0.18/0.20 → 0.24/0.26`、`rimTop 0.38/0.42 → 0.46/0.50`。

## 3. 验证

- 单测新增：`AddActionSheetGlassToneTest`「夜间玻璃色不再同色系且亮度提亮」（夜 S 至少 3 档、
  V ≥ 0.5、Identity 与 Login 色相 ≥ 90°）；`TopBarBlurTest`「通行密钥页与条目详情页接入局部顶部模糊
  且源挂内容层兄弟」（含 Folders）；`LiquidGlassDockRulesTest`「Haze 分支不叠自绘 overlay 且液态玻璃走中性白 tint」。
- 本地：`:app:detekt`、`:app:testFullDebugUnitTest`（1000+ 例）0 失败；`:app:lintFullDebug` **BUILD SUCCESSFUL**；
- 静态门禁 `check_ui_hardcoded_text` / `check_production_safety` / `check_md_links` / `check_orphan_state` / `check_issues_index` 全绿。
  ⚠️ `check_orphan_strings --gate`（2 条既有漂移 `items_menu_group_navigate` / `unlock_fingerprint_hint`）与
  `check_compile_smells`（4 处测试文件里的 `Icons.Filled.*` 字符串误报）在 HEAD 上就存在，本轮未引入也未改基线。
- 过程事故：恢复 `LiquidGlass.kt` 被误删的 `drawGlass` 函数（此前失败替换吞掉了它），从 `git show HEAD:` 找回。
- 提交：`8adb8eda fix(glass): 底栏/添加面板液态玻璃配色光照重做 + 去底栏按压双层圈 + 通行密钥/详情/文件夹顶部模糊`
  推 `main`（未推 `rele`、未发正式版）。CI / preview 结果见 §4。

## 4. CI 与 preview

- `Android CI (Debug)` run `51609383645` **success**（22:56–23:01 GMT+8）；`preview` prerelease 更新为
  `Vaultix-8adb8ed.apk`（`0.15.2-dev-8adb8ed`，41.9 MB，target `8adb8eda`），签名与正式版一致可覆盖安装。

## 5. 待真机确认

- 底栏浅色是否不再发灰、深色是否不再是脏块；折射/rim 是否「透亮」；按压缩放/果冻回弹仍在（胶囊
  squash + tab pressScale 1.06 + icon bounce）。
- 按一个底栏按钮看是否还有双层圈；切 Tab 看选中药丸是否仍清楚可辨。
- 通行密钥列表、条目详情、文件夹页滚动时顶栏上沿的模糊是否与主页一致（滑到顶栏背后时）。
- 添加面板深色下玻璃块是否亮起来、9 个色相是否分得清；浅色是否还「同色系」。
