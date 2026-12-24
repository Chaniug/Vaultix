# SESSION 2026-12-24 · 库统计可点接入「密码安全中心」+ 设置二级页顶部模糊

> 用户原话：「另外，这个库统计能做的再好看一点吗，然后可以点击，相当于把库的安全中心接入进来，
> 提示密码泄露，密码检测什么的，我看到其他项目里面都有这个功能。另外这些设置里面的二级页面的顶部，
> 像是这个密码库与状态栏之间是否也要做模糊的效果，就是往下滑动的时候，那块区域有点模糊的效果」

## 1. 密码安全中心（新功能）

### 1.1 本地体检（纯本机、零网络、秒出）`security/VaultPasswordHealth.kt`
- **口径对齐 Bitwarden Vault Health / KeePassXC**：只统计 `type == Login` 的条目（银行卡 CVV / 笔记文本不算密码健康指标，防误报）。
- 三项指标：
  - **弱密码**：非空密码且复用既有 `core/common/PasswordStrength.score <= 40`（WEAK 档，与表单强度条同一评分器），按分数从低到高排（最弱在前）；
  - **重复使用密码**：非空密码精确相等的 `groupBy` 分组中 `size >= 2` 的组（组按大小降序）；
  - **未设密码**：`password.isBlank()` 的登录条目。
- `riskItemCount` 是三类条目的 **id 并集**（同一个弱密码又被复用不会重复计数）。
- 锁态 / 无活跃库 `report = null` → 页内画「引导解锁」空态，**不把"不知道"画成 0 风险**（沿用 `VaultStatsViewModel` 同一纪律）。

### 1.2 泄露密码检测（HIBP k-anonymity，手动触发）`security/PasswordBreachChecker.kt`
- 采用与 **Bitwarden「暴露密码」完全相同的匿名模型**：本机算 `SHA-1(password)`（40 位大写 hex），只把**前 5 位前缀** GET 到 `https://api.pwnedpasswords.com/range/{prefix}`，在返回桶里本机匹配完整后缀。
- 隐私与工程纪律：
  - **不自动联网**：只由页面「开始匿名泄露检测」按钮调 `viewModel.checkBreaches()`；
  - 请求头带 `User-Agent`（HIBP 要求）+ `Add-Padding: true`（官方防响应长度侧信道填充）；
  - **只查去重后的非空密码**（5 个条目共用同一密码只查 1 次），串行 + `250ms` 间隔节流，遇 `429` 立即中止提示稍后再试；
  - 结果以 `SHA-1 hex` 为 key 存于内存 `BreachState`，**不落盘、不记日志、不把密码明文列表放进公开 `UiState`**；
  - 临时密码字节数组 `finally { fill(0) }`；网络失败只捕 `IOException` 收敛成 `PasswordBreachException(httpCode = -1)`，HTTP 非 200 原样透传 code；
  - KDoc 注明 SHA-1 仅作 HIBP 协议匿名索引、不用于签名/密钥派生（防安全审计误解）。
- 切库防串：`BreachState.forVaultId` 校验，切到别的库自动回到「未检测」显示，旧协程晚到也不串结果。

### 1.3 UI 与路由
- 新增 `VaultSecurityRoute`（无参数，作用于当前活跃库），注册在 `VaultixApp` 的 `settingsGraph`（走统一 `settingsComposable` 转场）。
- 页面 `ui/security/VaultSecurityScreen.kt` + `VaultSecurityViewModel.kt`：
  - 顶部 Hero 卡：本地结论（干净绿色 / 风险琥珀红）、库名、隐私说明、弱密码 / 复用 / 泄露 三枚数字块（泄露未测显示「未测」）；
  - 泄露检测卡：k-anonymity 说明 + `PrimaryActionButton`（busy 转圈与「正在匿名比对…（done / total）」进度文案）+ 结果/失败文案；
  - 问题组：泄露风险条目、弱密码（副标题「账号 · 强度 N/100」）、重复密码（「同一密码用于 N 个条目」）、未填写密码；每组最多渲染 `30` 行防长库卡顿（超出给提示）；
  - **点击任意问题条目 → 跳 `ItemRoute(vaultId, itemId)` 详情页去改密码**；空态「去解锁」跳 `UnlockRoute`。
  - 本页顶栏自身也接入了二级页顶部模糊（与本轮其它二级页一致）。
- 新文案全部进 `strings.xml`（删掉了未用到的 2 条初稿字符串，保持零新增孤儿）。

## 2. 库统计卡升级与断行修复（`VaultManagementScreen.kt`）

- 卡片外层改 `Card(onClick = onOpenVaultSecurity, ...)`：**整卡可点击**，自带按压波纹与读屏按钮语义。
- 卡内结构变为三段：
  1. 顶部小行（当前库名「当前库：xxx」+ 右侧状态胶囊「本机良好 / 需关注」，颜色随本地风险切换）；
  2. 原 217 大数字 + 验证码/通行密钥/文件夹三行指标；
  3. 原类型分布条与图例；
  4. 分隔线下新增「密码安全中心」入口行（盾牌圆盘图标 + 标题 + 本地风险速览「弱密码 X 项 · 复用密码 Y 项，点击查看详情」或干净文案 + chevron）。
- 页面额外挂 `securityViewModel: VaultSecurityViewModel` 提供本地风险计数与库名（统计 VM `VaultStats` 纯统计不动，避免破坏既有 5 例单测）。
- **顺手修截图 bug**：`VaultActionRow` 副标题「默认库 · 已解锁 · 已同 / 步」断词 —— 根因是右侧同步 + ⋮ 两个按钮挤占宽度、`SettingsRow` 副标题默认 `maxLines = 2`。
  给 `SettingsRow` 新增可选参数 `subtitleMaxLines`（默认仍为常量 2 不影响其它页；插在 `titleColor` 后，保持 `onClick` 仍为最后参数以兼容尾随 lambda；参数共 8 个 ≤ `LongParameterList` 上限 8），`VaultActionRow` 传 `subtitleMaxLines = 1` 单行省略。

## 3. 设置二级页顶部模糊（扩展到全部 10 个二级页）

### 3.1 为什么之前没覆盖 & 难点
二级页用裸 M3 `Scaffold(topBar = { TopAppBar(...) })`（不是主壳的 `VaultixExpressiveTopBar`），
且原先 body 是 `.padding(padding).verticalScroll(...)` —— 外层先让位，内容被压在顶栏下沿、永远滑不进顶栏区域；
另外二级页在 NavHost 里、不在 `MainShellScreen` 的 `CompositionLocalProvider` 内，读不到壳层玻璃源。

### 3.2 通用方案（公共代码在 `ui/glass/TopBarBlur.kt` 下半段）
- `VaultixApp` 在 `NavHost` 外层包 `CompositionLocalProvider(LocalTopBarBlurPreference provides topBarBlur)`，让**所有路由目的地**（含设置二级页、权限页）都能读到顶层「顶部模糊」开关。
- `rememberSubpageTopBlur()`：二级页自持一个 `rememberLiquidGlassSource()`，`active = 偏好开关 && isLiquidGlassBlurSupported() && !OLED纯黑`。
- 两个修饰符 + 两个 helper：
  - body `Column` 改为 `.fillMaxSize().subpageTopBlurSource(topBlur).verticalScroll(...).padding(topBarContentPadding(padding))`：
    **核心几何原理**：`padding(top = …)` 放在 `verticalScroll` **之后** ⇒ 作用于滚动内容内部（等价 `contentPadding`），顶部让位会随内容一起向上滚走；视口仍在 `y=0` 全屏铺 ⇒ 内容滑进顶栏与状态栏背后被模糊层采样。关闭模糊时 `topBlur` 不挂源、`TopAppBar` 保持 M3 默认实色盖住滑到背后的内容，观感不回退。
  - `TopAppBar` 加 `modifier = Modifier.subpageTopBarBackground(topBlur)`（`drawBehind` 画磨砂模糊 + 渐变遮罩，标题按钮画在其后）与 `colors = subpageTopBarColors(topBlur)`（active 时 `containerColor` / `scrolledContainerColor` 全 `Transparent`，防止 M3 Surface 把模糊层盖住；不 active 时 M3 默认色）。
- 接入的 10 页（模式完全一致，机械替换）：
  `AboutAppScreen`、`AppearanceScreen`、`AutofillSettingsScreen`、`CloudAccountsScreen`、`ConversionScreen`、`ImportExportScreen`、`KdbxCloudGuideScreen`、`UnlockMethodScreen`、`VaultManagementScreen`（settings 包 9 个）+ `permissions/PermissionsScreen`。
- 开关与第一期同源：**外观设计 →「顶部模糊」**（默认开启、独立开关，Android 12 以下禁用并说明），主壳 4 Tab 与二级页共用这个开关。

## 4. 测试与验证

- 新增/扩展单测：
  - `VaultPasswordHealthTest`（3 例：登录范围与弱密码/空密码、复用分组排序与风险并集去重、干净库）；
  - `PasswordBreachCheckerTest`（3 例：SHA-1 与大小写解析、mock OkHttp 验证只发 5 位前缀且不含完整哈希/密码、Add-Padding/User-Agent 头与去重单请求、HTTP 429 透出）；
  - `TopBarBlurTest` 追加 1 例（10 个二级页 + 权限页源码静态断言：源在内容容器、`padding` 在 `verticalScroll` 后、顶栏模糊背景与透明色齐全）。
- 本地验证：
  - `:app:compileFullDebugKotlin`、`:app:detekt` **通过**；
  - `:app:testFullDebugUnitTest` **966 例，0 失败**；
  - `:app:lintFullDebug` **BUILD SUCCESSFUL**（lint 预检提前在本机跑过，避免 CI lint 翻车）；
  - 静态门禁 `check_ui_hardcoded_text` / `check_production_safety` / `check_md_links` / `check_orphan_state` / `check_issues_index` 全绿，`check_orphan_strings` 孤儿 116（与上轮一致，无新增）。
- 提交 `720b2722 feat(security): 密码安全中心与可点库统计联动、设置二级页顶部模糊接入` 推 `main`（未推 `rele`、未发正式版）。
- CI 与 preview：`Android CI (Debug)` run `51498032678` **success**（11:11–11:15 GMT+8）；`preview` prerelease 已更新指向 `720b2722`，附件 `Vaultix-720b272.apk`（`0.15.1-dev-720b272`，41.3 MB），签名 `7e6c8c07…c1fd8` 与正式版一致可直接覆盖安装。

## 5. 后续可留意

- HIBP 查询走公网 `api.pwnedpasswords.com`：若用户网络环境访问该域名受限，页内会显示网络失败提示与重试（本地三项检查不受影响）。
- CodeQL 周扫可能对 `PasswordBreachChecker` 里的 `MessageDigest.getInstance("SHA-1")` 报弱哈希告警：用途为 HIBP k-anonymity 协议规定索引，届时按误报 dismiss 并附说明。
- 二级页顶部模糊若要铺到非设置二级页（详情页、文件夹、添加/编辑页），那些页顶栏结构各异（如 `VaultixExpressiveTopBar` / 自定义搜索栏），按需逐页接入同一套 `SubpageTopBlur` 或壳层模式。
