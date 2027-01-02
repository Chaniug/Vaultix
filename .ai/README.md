# AI 协作记忆

> 供 **AI 接力**使用。开工前必读，收工后必更新。

## 🔄 最新状态（2027-01-02 深夜 · 宣传片 V4「七色一库」重制：章节配色 / 真实音色配乐 / 发布会级排版）

- **用户否决 V3 后重制 V4**（原话「太丑、配乐难听、色彩太单一、要灵动活泼、视觉冲击强，参考 OpenAI / 苹果发布会」）：`promo/src/v4/`（Composition `PromoV4Vertical` / `PromoV4Wide`），52s / 96BPM / 10 幕 ×5s + 2s 尾音，声画共用 `src/v4/timeline.json`。**章节配色系统**取代单一暗蓝：曜石黑 → 暖白钴蓝 → 深靛电光 → 翡翠薄荷 → 紫/橙/青/绿 1.25s 四色快切（四机并列陈列）→ 粉黄薄荷呼吸 → 冰川通透 → 纯黑冷银「0」→ 暖白三承诺卡 → 四色收束落版；大字 112px 紧字距、左文右机严格分区、`Device` 金属边框 + zoom ≤1.06 不再裁断界面文字，竖版独立重排。
- **配乐彻底重做**：`scripts/generate-v4-music.py` 用 FluidSynth + FluidR3_GM.sf2 演奏真实钢琴/弦乐/低音/钟琴 + 干爽 kick/rim/shaker，96BPM 渐进式情绪弧线（RMS 0.061→0.184），与 5s 切点零误差；修正 MIDI tick 换算 `t*480/BEAT` 坑（初版压成 32.5s/153.6BPM）。克隆后先装 `fluidsynth fluid-soundfont-gm` 并跑配乐脚本再渲染。
- **合规与门禁**：dev 专属画面（09–11/12/13/19）加极克制角标、荣耀玻璃标「荣耀设备 · 开发预览」，未改动截图原文；`npx tsc --noEmit` 全绿，逐幕关键帧 + 转场逐帧复核（修正色带中点跳变）。详档：[`.ai/SESSION-2027-01-02-promo-video-v4.md`](./SESSION-2027-01-02-promo-video-v4.md)。渲染：`cd promo && python3.11 scripts/generate-v4-music.py && node scripts/render-v4.mjs`。
- **V4 成片已上传用户云库「我的资料」**：横版 `promo-v4-wide.mp4`（1920×1080 / 52.0s / 9.3MB）https://www.workbuddy.cn/space/d/9pR9IPqNaPIWcPMPRqim7D 、竖版 `promo-v4-vertical.mp4`（1080×1920 / 52.0s / 9.5MB）https://www.workbuddy.cn/space/d/YypKytzDLLf4Bjh4T8SgRA ；封面 横 https://www.workbuddy.cn/space/d/G8tY9cYfBkhI0J0z2SZnHO / 竖 https://www.workbuddy.cn/space/d/I5wGoKVzKYHdfbEgKK0UaO 。

### 前序状态（2027-01-02 晚 · 宣传片 V3「折纸的光」成片：48s 竖+横双版 / 新配乐 / 折页转场）

- **V3 宣传片成片**（`promo/src/v3/`，Composition `PromoV3Vertical` / `PromoV3Wide`）：概念「折纸的光」——一条光贯穿全片，转场皆从折纸 V 生长（`FoldOutTail` 对折合拢 / `ZoomThroughTail` 穿越放大 / `FoldEnter` 冲击进入）；暗场玻璃 + rim light 悬浮真机截图 + Apple 式超大字宣言。12 段 48s 全部落 30 帧网格，声画共享 `src/v3/timeline.json`（误差 0 帧）。**新配乐** `scripts/generate-v3-music.mjs`（Am–F–C–G，签名音=纸张折叠唰声，Break 段真空 0.2s 后重落；WAV 不入库，克隆后先跑此脚本再渲染）。动画演示全用矢量浮层（TOTP 倒计时环、复制涟漪、打字机、light↔dark 分屏光刃、荣耀段真实 backdrop-filter 跨窗玻璃 + DEV 角标），红线全守（无 P 图改字、库名/更多菜单未用）。渲染 `node scripts/render-v3.mjs`（须用 Remotion 自管 headless shell，沙箱 google-chrome 已移除 old headless）。成片已上传用户云库；详档：[`.ai/SESSION-2027-01-02-promo-video-v3.md`](./SESSION-2027-01-02-promo-video-v3.md)。

### 前序状态（2027-01-02 晚 · 图标 φ 重制 / 开发者设置页 / 宣传素材包）

- **v0.21.0 已正式发布（Latest）**：PR #53（main→rele）→ merge `e635ad8e` → `Android Stable Release` run `53297165822` ✅；tag `v0.21.0`，`Vaultix-v0.21.0.apk`（8,134,969 B）+ `checksums-sha256.txt`，`releases/latest = v0.21.0`。发布说明 `Docs/release-notes/v0.21.0.md`；本地 `rele` 已同步 `e635ad8e`（release 包由 GitHub 流水线构建，未本地代装）。

- **图标与 dev 标识**：折纸 V 按 φ 重制（36° 黄金三角、质心 (54,54)、底 `#1A295E` / 背光 `#6B88D0` / 受光 `#FFFFFF`），`generate_launcher_icon.py --write/--check` 全绿；dev 包图标加琥珀 `#FFB74D` `DEV` 吊牌（`app/src/debug/res/drawable/ic_launcher_foreground.xml`，仅 debug/preview）；Splash 换回真折纸 V（`VaultixFoldedV`，明暗自适应）。提交 `88fa66d3` / `e36adadb` / `88ca31a7`。
- **玻璃与底栏**：装饰玻璃珠（52dp「+」）不再走 `hazeGlass`（`LiquidGlassLayer` Haze 分支收紧 `source != null`，`304ce31e`）；荣耀原生档「+」珠改走原生 `HnVisualEffectLayout`（`HonorNativeGlassBubble`，`d2317e04`）；已有 Haze 2.3 / 生态调研等见上方前序状态。
- **开发者设置页（仅 dev）**：设置→关于→单行「开发者设置」→ 全屏页，按 环境测试 / 实验室功能（占位）/ 待上线功能 分组（`DeveloperSettingsScreen.kt`，`isDevBuild` 双重门禁，`4696eae8`）。
- **宣传页与素材**：`site/index.html` 沉浸式改造（3D 轮播 / 速度仪表盘 / 滚动折叠 φ 舞台，`2b4ce244`）；真机宣传截图包 `Docs/assets/screenshots/promo-2027-01-02/`（light/dark 各 21 张 + 总览 + README），做片接力见 [`.ai/PROMO-VIDEO-HANDOFF-2027-01-02.md`](./PROMO-VIDEO-HANDOFF-2027-01-02.md)。

## 🔄 前序状态（2027-01-02 午后 · haze 2.3.0 适配落地（收口 #52/#49）：compose 统一 1.13.x + compileSdk 37.2）

- **Dependabot #52 构建失败已修（`ae695615`）**：根因是 AAR metadata —— haze 2.3.0 要 compileSdk 37.1、markdown-renderer 0.47.0 要 37.2，且两者都带 JetBrains compose 1.13.0（原子组约束强制 androidx 全家对齐 1.13.x，钉回 1.11.4 = symbol duplication，老 material3 alpha + 新 foundation = #239 闪退组合）。⇒ 统一升：haze 2.3.0、markdown-renderer 0.47.0、composeBom 2026.12.00、material3 **1.5.0 stable**（bom 内置；1.6.0-alpha03 会又顶 foundation 1.14-alpha 不用）、compileSdk **37.2**（`vaultixCompileSdkMinor`，AGP 9.5 DSL）。业务代码仅 3 行 import（`ExposedDropdownMenu` 由 scope 成员改顶层扩展，签名含 `expanded` 未变）。门禁：AAR check 10→0、编译 17→0、detekt+全量单测绿；本地 assemble 因沙箱 daemon OOM 未跑完，**build gate 以远端 CI 为准**。详档：[`.ai/SESSION-2027-01-02-haze-2.3-adaptation.md`](./SESSION-2027-01-02-haze-2.3-adaptation.md)。
- **真机回归重点**：material3 alpha16 → 1.5.0 stable 跨整条 alpha 线——下拉框（PasskeyCreateActivity / ItemFormDialog / TotpCodesScreen 的 ExposedDropdownMenu 调用点）、TextField、菜单锚点。

### 前序状态（2027-01-02 上午 · Dependabot `ws` 高危告警 #71 已收口；动态取色真机确认正常）

- **Dependabot #71（GHSA-8862-65x6-997w / CVE-2026-162250，High 7.5）已修并全量复核闭环**：`promo/package-lock.json` 的 `ws@8.23.0`（`@remotion/renderer@4.0.552` 精确锁）→ `promo/package.json` 加 `overrides.ws=8.23.4` + lock 最小三行更新；`npm audit` 6 项高危归零，`npm ci --dry-run` 通过。**仅影响本地 Remotion 宣传视频工具，不进 Android APK / CI**。`.github/dependabot.yml` 补 `/promo` npm 更新通道（原注释误称「无 npm 清单」，导致告警只亮红无 PR，推送后自动开出 #48–#51）。push hook 的「4 high」为依赖图快照滞后：SBOM 确认 `ws@8.23.4` 已上图，OSV 对 952 个包 0 命中，空提交 `eaf4b6c9` 推送时 hook 不再提示 ⇒ Security 告警已自动关闭。详档：[`.ai/SESSION-2027-01-02-dependabot-ws.md`](./SESSION-2027-01-02-dependabot-ws.md)。
- **动态取色真机进度**：用户确认 Android 17 已能正常取色；两件跟进已落地于 `e56b5474` —— 修开关/授权瞬间「固定色 → 壁纸色」闪烁（初值同步现读 `currentSeed`），权限入口移到权限管理页（`optional = true` 不进待办计数）。详档：[`.ai/SESSION-2027-01-02-wallpaper-color-android17.md`](./SESSION-2027-01-02-wallpaper-color-android17.md)。

### 前序状态（2027-01-02 凌晨 · 动态取色 Android 17 不跟随：用户拍板 B，已落地「所有文件访问权限」直读壁纸像素）

- **已拉取最新远端**：`main = origin/main = 68ee837f` 起步（v0.20.0 已正式发布 Latest，详见下方前序状态）；本轮提交 `7a9288fc`（取色加固与诊断）→ B 方案提交。
- **用户反馈**：动态取色设成取壁纸色后一直停在同一个颜色，换壁纸不变；**Android 12 可跟随，Android 17 不行**。
- **根因（系统边界，非取色分支写反）**：Android 官方文档明确 `WallpaperManager.getDrawable()` 自 Android 13 起对第三方只返回默认壁纸、Android 14+ 必抛 `SecurityException`，除非持有 `MANAGE_EXTERNAL_STORAGE`；`getWallpaperColors()` 颜色由系统计算并持久化，Android 17 / 荣耀主题下可被钉成固定色（Android 12 正常重算，故两机表现不同）。
- **用户拍板 B（已落地）**：Manifest 声明 `MANAGE_EXTERNAL_STORAGE`（默认不申请，外观页主动开启，仅读当前壁纸取色、不扫描/上传文件）；`SystemSettingsIntents.openAllFilesAccessSettings` 跳系统授权页；`WallpaperColorSource` 三档优先级 = 已授权像素直读（`getDrawable` → 128px 采样 → 官方 `WallpaperColors.fromBitmap`）> 回调携带色 > 双屏 `getWallpaperColors`；`rememberAllFilesAccess()` 在 `ON_RESUME` 刷新并作为 `rememberWallpaperSeed` 组合 key，授权回来即时生效。外观页新增「直读壁纸像素」行与 3 条文案；`WallpaperColorSource` debug 日志打印 `source/allFiles/sysId/lockId/两路色值`。
- **门禁**：detekt + `:app:testFullDebugUnitTest` + `:data:repository:testDebugUnitTest` 全绿，孤儿串 112/112 未超，编译异味检查通过。详档与真机验收清单：[`.ai/SESSION-2027-01-02-wallpaper-color-android17.md`](./SESSION-2027-01-02-wallpaper-color-android17.md)。
- **真机确认 Android 17 取色正常后两件跟进（已落地）**：① 修「固定色 → 壁纸色」闪烁 —— `rememberWallpaperSeed` 初值改为组合期间同步现读 `currentSeed`（开关切换 / 授权变化当帧即壁纸色，不再先回 `null` 一帧）；② 权限入口归属**权限管理页**（用户要求）—— 外观页权限行移除，权限页新增「壁纸直读取色」行（`optional = true`：Denied 不进顶部待办、不挡「一切就绪」，「去设置」跳系统授权页）；外观页副标题在 Android 13+ 开启且未授权时指引「设置 → 权限管理」。`summarizePermissions` 改按 `PermissionEntry` 计数（optional 不进待办）。
- **合规提醒**：`MANAGE_EXTERNAL_STORAGE` 属敏感权限；Google Play 上架需声明用途且可能被政策限制，届时可回退 A（手动选图）/ C（接受系统限制）。

### 前序状态（2027-01-01 晚 · **v0.20.0 已正式发布（Latest）**：KDBX/Bitwarden 同步收尾与竞态补修）

- **正式版 Latest**：`Vaultix v0.20.0`（tag `v0.20.0` → `rele` merge `9de93688`，PR #47；`main` `2104decb`；正式流水线 run `53145319215` ✅ success）。资产 `Vaultix-v0.20.0.apk`（8,084,343 B）+ `checksums-sha256.txt`，`releases/latest = v0.20.0`。**未代下/代装正式包**，由用户自行下载覆盖。
- **本轮落地（`00d5df7f`）**：KDBX 后台校验内容指纹对账（重编码同内容不误报「远程有改动」）；移除/退出库收尾（清 keyfile、释放 SAF 授权、`baseSnapshots.clear`、协调器三表 + 上传器空闲锁、WAL 空目录）；`CachedKdbxFileSource` 全写缓存路径 `isVaultAlive` 守卫；`KdbxAutoUploader.forgetVault` 不删在持锁；Bitwarden 设置页移除/退出 `clearVault` + 编排器 per-vault 代次丢弃旧结果；`onScreenOn` 到期直接锁（G2）。同步补单测 4 条（含 `clearVaultDuringInFlightSyncDropsStaleStatus`、库已移除不写缓存 ×2、在途锁不被清）。
- **仍未修（未拍板不动）**：KDBX **F6**（同步/上传在途移除并重加同文件 → 旧代次结果写新行，需 orchestrator 全链 generation）；**G1**（重加网盘库全量重下无阶段提示）；Bitwarden 409 冲突只留队无三方合并 UI；本地库→云端仍只有「放到网盘」三步说明页（无真实上传 / 云端新建 KDBX / 已有条目跨库搬迁）。
- **计划文档**：[`.ai/PLAN-KDBX移除重加与锁屏时序排查-2027-01-01.md`](./PLAN-KDBX移除重加与锁屏时序排查-2027-01-01.md)（F1–F4/F5/F7/G2 已在本轮落地）；[`EVAL-三项目近期更新借鉴`](./EVAL-三项目近期更新借鉴-2027-01-01.md) 结论「暂不借鉴」。

### 前序状态（2026-12-31 下午 · 动态取色改为壁纸直读 + WiFi 全屏分享亮度收敛，待 dev 包真机验收）

- **动态取色 B 方案落地**：系统 `dynamicXxxColorScheme(context)` 读 `ThemeOverlay` 的 `system_accent1_*`，荣耀主题会把 seed 钉成主题色（用户实测蓝壁纸仍黄）。新增 `ui/theme/WallpaperColorSource.kt`（`WallpaperManager.getWallpaperColors(FLAG_SYSTEM→FLAG_LOCK)` + `OnColorsChangedListener` 实时跟随换壁纸）与 `ui/theme/WallpaperColorScheme.kt`（`Hct` + `SchemeTonalSpot` 生成完整 M3 色板，error 家族保持品牌红）。`VaultixTheme` 新增 `wallpaperSeed: Int? = null`，动态取色开启时优先壁纸直读、取不到回退系统动态色；**三处默认值 `false` 保持不变**（#285 与单测仍有效）。三处主题入口（MainActivity / StandaloneActivityTheme / MotionPreviewTheme）均已接线。
- **依赖**：新增 `com.materialkolor:material-color-utilities:2.1.1`（**只引纯算法包**，不引 `material-kolor` 聚合包 —— 后者传递 JetBrains Compose 1.7.3，会重演 #239 硬绑定事故）。
- **外观页**：预览小样机在动态取色开启时改读真实 `MaterialTheme.colorScheme`（原固定色板导致「点开没反应」错觉）；主题色名称显示「动态取色」；副标题显示当前壁纸主色 `#RRGGBB` 或回退说明。副标题逻辑抽成 `dynamicColorSubtitle`（`DisplaySection` 圈复杂度回到 detekt 14 内，规则 3 文案断言放宽到整文件）。
- **WiFi 分享亮度**：`CodeFullscreenActivity` 对 `KIND_WIFI` 不再强制 `screenBrightness = 0.95f`（完全跟随系统亮度，仅 `FLAG_SECURE` + 常亮）；条码/二维码仍保持 0.95f。新增 `code_fullscreen_brightness_note_wifi`。
- **门禁**：全项目 `detekt` 绿；`:app:testFullDebugUnitTest` 全量绿（新增 `WallpaperColorSchemeTest` 4 条 + `ThemeDefaultRulesTest` 规则 5）；孤儿串 112/112 未超。
- **详档**：[`.ai/SESSION-2026-12-31-wallpaper-color-and-wifi-brightness.md`](./SESSION-2026-12-31-wallpaper-color-and-wifi-brightness.md)。待真机验证：换壁纸实时变色、荣耀主题下不再变黄、WiFi 页亮度不刺眼。

### 前序状态（2026-12-31 凌晨 · **v0.18.0 已正式发布（Latest）**：UI 精修方案 B / E1–E3、荣耀 SharedView 正式路径与 Risk 自检、修复版荣耀原生琉璃三档互斥材质上线）

- **正式版 Latest**：`Vaultix v0.18.0`（tag `v0.18.0` → `rele` merge `31a394d9`，`VERSION=0.18.0` / versionCode `18000`）。`main` 代码 CI（`4bf5c296` run `52794442933`）全绿后，经 GitHub **PR #45** 远端合并触发 `Android Stable Release` run `52797700606` ✅ **success**（01:11 发布）。
- **Release 核验（GitHub API）**：`gh api .../releases/latest` 确认为 `v0.18.0`（`draft=false`、`prerelease=false`）；资产 `Vaultix-v0.18.0.apk` **8,099,899 B**（API digest `sha256:76360cff…02530`）与 `checksums-sha256.txt`（86 B）齐全，URL `https://github.com/Chaniug/Vaultix/releases/tag/v0.18.0`。本地预检 `assembleFullRelease` 已过、本地包签名 `7e6c8c07…1fd8` 一致（本地包 hash `846ad956…` 因 tag 元数据与签名块与远端不同，属正常）。**未代下未代装官方正式包到手机，由用户自行下载覆盖。**
- **荣耀方案定论**：用户曾拍板 B 又改拍板「修复版荣耀方案」并真机亲测通过（「好了没问题了」）。主界面定稿：**顶栏三圆钮保持纯 Compose**；**⋮ 菜单与「+」面板走独立透明 `Popup` + `HnVisualEffectLayout`**（跨窗真模糊、`Surface(contentColor=onSurface)` 防库名变黑，`+` 通栏全宽贴屏底）；**底栏四层结构**（L4 顶层 `alpha(0)` 纯 Compose `DockRow` 独占触摸根治 `AndroidView` 隐形死区，L3 小透镜只平移 + 矢量绘制，**按住水平拖动才出透镜**）；磨砂 / App 液态 / 荣耀液态**原子互斥**。SharedView 开关默认关（开走 `ItemDetailActivity` / `CodeFullscreenActivity`，全局预测式返回仍关）；体验场与安全自检仅 `isDevBuild` 可见并带硬守卫。
- **真源与门禁入口**：[`.ai/SESSION-2026-12-31-honor-glass-fix-and-v0.18.0.md`](./SESSION-2026-12-31-honor-glass-fix-and-v0.18.0.md)（本轮返工与发版）、[`.ai/SESSION-2026-12-30-ui-polish-and-honor-kits.md`](./SESSION-2026-12-30-ui-polish-and-honor-kits.md)（方案 B / E1–E3 / 三 Kit，commit `7025c209`）、[荣耀接入定稿](./decisions/荣耀原生Kit与液态玻璃接入-定稿.md)、发版 SOP [8.14](./conventions/8.14-发版SOP与预检.md)、坑 [#310/#311](./issues/06-界面与交互-part31.md) 与 [#312/#313](./issues/01-构建与环境-part16.md)。
- **后续候选（未拍板不动工）**：架构审计 6 项长期改进（见 12-30 SESSION §1，报告在 `Docs/progress/arch-audit-*-2026-12-30.md`）、KDBX `3B` 合并与 P2.5 提速（见 `next-steps.md`）。两个 `.miora` 文件继续不动。

### 前序状态（2026-12-29 晚 · v0.17.0 已发布 Latest，已被 v0.18.0 取代）

- **正式版 Latest**：`Vaultix v0.17.0`（tag → `rele` 的 `3bf6642e`，`VERSION=0.17.0` / versionCode `17000`，APK 7,988,226 B），经 GitHub PR #44 远端合并触发 Stable Release run `52543769630` 一次全绿；签名 `7e6c8c07…1fd8` 与 v0.16.0 一致；更新说明 `Docs/release-notes/v0.17.0.md`。**用户明确「我自己去下载即可」，未代下未代装官方包。**
- **Release 内存与冷启动真机实测正常**：本地同代码同签名 Release 已覆盖装机验证——冷启动约 0.5s 直达列表（不闪解锁页与假空态），前台 PSS 约 118.4 MB（Java 堆 12.1 MB），退后台 2.2s 降至 **80.4 MB**（SwapPss 0.08 MB），90s 驻留存活。此前高占用系 Debug 包 109.6 MB 未压缩 DEX 所致。自动填充候选维持**只搜当前活跃库**（用户拍板，勿擅改）。
- **详档与下一棒入口**：[`.ai/SESSION-2026-12-29-release-v0.17.0.md`](./SESSION-2026-12-29-release-v0.17.0.md)。Wiki 已上线（Home + 6 篇正文 200）；V2 宣传片在 `promo/out/final/`（官网仍嵌 V1 横屏，可换）；Social preview 图仍需用户在 Settings 手动上传。剩余代码候选（未拍板不动工）：包 3 写锁挂 `Session` 所有权（独立 commit）与网络原子写（独立 commit）、`3B` 合并纯引擎。

### 前序状态（2026-12-29 凌晨 · v0.16.0 已发布，发版分篇 [`.ai/SESSION-2026-12-29-release-v0.16.0.md`](./SESSION-2026-12-29-release-v0.16.0.md)）

- v0.16.0（PR #43 → `e54f309e`，run `52331201451` 全绿）上线紫罗兰色板与摘要卡、原地切库抽屉、自动锁定 C1、预热/基线修复与 `et_code`；V2「棱镜白昼」40s 宣传片交付（9:16 已入手机相册 `DCIM/Camera/`）。Wiki 后续已完成初始化并同步上线。

### 前序状态（2026-12-28 深夜二更 · 批次核销与性能取证定案，均已包含在 v0.16.0 内）

- **批次核销（防接力误做）**：统一门锁批次 1～6、9 月旧「房子化」批次 3/4/5、KDBX 合并批 1/2 均已发布且标记「无需再做」；合并 `3A` 已否决不做（只做 `3B`）。已同步标记进各施工单、`next-steps.md` 与本批核销分篇 [`.ai/SESSION-2026-12-28-coldstart-truth-and-batch-audit.md`](./SESSION-2026-12-28-coldstart-truth-and-batch-audit.md)。
- **冷拉起瘦身结论反转（实测铁证）**：`fullRelease`（8MB R8 + Baseline Profile）同机实测 `fork→Application` 就绪中位 **14ms**（`init` 前仅 7ms、`onCreate` 5ms）；此前 ~645ms 系 44MB Debug 包未混淆 dex 装载开销，**`Application` 钩子仅 1ms，延后补传/WAL/预热钩子的计划已作废**。
- **`et_code` 旧结论推翻**：电影猎手（`kailinkdbt.chenplanemxd.fengshift5zr`）登录页第 3 框实测 `probe id=et_code signal=et_code` **有暴露 id**；根因是分类器缺独立 `code` 词元规则。已修 `HintClassifier`（切词判 `code` + 邮编/卡码/邀请码负面词排除）+ 正反单测全绿。
- **CI 假红修复**：12-27 把 `flushPending` 拆出 `pushSingleOperation` 导致 `check_bitwarden_revision_baseline.py` 锚点扫空；已升级为调用链可达 + 局部/一层调用方 `OP_UPDATE` 守卫分析，自测 **13/13** 通过，CI 全部 11 个 Python 源码门禁及自测本地全绿。
- **手测验证（用户真人）**：QQ（切默认库后 50ms、匹配 5 条）、电影猎手（42ms）、Edge 账号密码（58~61ms）、OTP（10ms）、Passkey（`rpId=github.com` 命中）均正常。
- **门面**：新 Banner 已替换并推送（官网已部署），Wiki 9 篇源码与 `scripts/sync-wiki.sh` 已推 `main`；**剩用户侧两个网页动作**（网页建一次 Wiki 首页 `Home` 后本地跑 `bash scripts/sync-wiki.sh`；Settings → Social preview 上传 `Docs/assets/social-preview.png`）。

### 前序状态（2026-12-28 深夜一更 · 紫罗兰摘要卡全站推广与切库抽屉，已推送 `main`）

- **本批落地（用户拍板「按推荐全做」）**：新增第 5 档色板 `VaultixAccentPalette.VIOLET`（272° 紫罗兰，原四档不动）；共享 L2 紫雾组件 `ui/common/SummaryHeroCard.kt`（`SummaryHeroCard` / `SummaryPill`）；7 个页面/流程全部落地并真机装机验收：外观（色点 1 步换色自动关动态取色、去两弹窗）、权限（卡内补授权）、网盘账号（健康摘要）、自动填充（6 组→摘要卡+匹配组）、安全中心（风险筛选胶囊+内嵌泄露检测）、锁与安全（三解锁胶囊+剪贴板内嵌时长）、密码库管理（G2 内嵌只改默认不乱切 + M1 三列来源坞外置）、主界面菜单「切换密码库」改原地底部抽屉（`VaultSwitchSheet`，不再清栈跳列表页，抽屉内可设默认/添加）。
- **门禁**：全项目 `detekt` 绿、`app` 全量单测（1025+）全绿、孤儿串基线更新至 112（`.ai/tools/orphan_strings_baseline.txt` 随代码提交）。`MatchingDeclarationName` 已加 `excludes: ['**/ui/**']`（仅豁免 Compose UI，逻辑层严格不变）。
- **详档与接力**：`.ai/SESSION-2026-12-28-purple-summary-cards.md`（含源码规则测试避让清单、真机截图自查二次精修记录、性能下一刀与门面导出工具链）。
- 上述紫罗兰 UI 与切库抽屉均已推送 `main`；Banner 已选款 D 并替换推送；「延后 Application 钩子」已被上方最新状态证伪作废。

### 前序状态（历史快照 · 2026-12-28 晚 · 其中「未 push / 待拍板 / et_code 未暴露 id」均已被后续轮推翻并完成，勿据此施工）

- **线上正式版仍是 v0.15.7**（下方前序状态块）；本地 `main` 基于 `af3b0358` 有 5 个本地 commit（**未 push、未碰 rele**）：
  `56dd30f3`（解锁页去门禁提示文案 / 折纸 V 60→76dp / 按钮下移，真机截图验收）→
  `9dbd96db`（写回基线收敛：KV2 开库基线缺失与 WAL 事后 `aligned` 恒 false 双根因修复）→
  `58e9ff87`（预热订房钥匙解锁流覆盖 Never 后台恢复 + 前台切库优先让位）→
  `93978c01`（手动填充 `locked` 看活跃库）→ `f64c631a`（自动锁定 UI 四方案 HTML）。
- **门禁全绿**：全项目 `detekt` 绿；`data:kdbx`、`data:repository`、`app`（1017 条）全模块单测全绿。
- **取证修正两条旧认知**：① 本机 WAL 写回后信封盐刷新健康（实测冷启动首切 269/326ms `accelSkipped=true`），5.9s 撞 Argon2 来自外部换盐或信封未补盐；
  ② `et_code` 目标 App 的 6 个 `EditText` 根本没暴露 resource-id（`id=- viewHint=- inputType=0`），不能按 `et_code` 字符串补规则，需抓 AssistStructure。
- **自动锁定 C1 已实施装机（2026-12-28 20:00，本地 commit 未 push）**：改为独立二级页 `AutoLockScreen.kt`（路由 `AutoLockRoute`，走 `settingsComposable` 契约）+ 纯逻辑 `AutoLockScreenLogic.kt`；全胶囊流（「从不」在时长胶囊末位）、门禁开关卡仅选中「从不」时内嵌于该组底部、自定义就地展开输入与快捷分钟（无二级弹窗）、摘要卡即选即生效实时刷新，删掉旧 `AutoLockDialog`（`SettingsComponents.kt` -363 行）。门禁：全项目 `detekt` 绿、`AutoLockScreenLogicTest` + `SettingsTransitionRulesTest` + `ThemeDefaultRulesTest` 全绿、孤儿串未超基线；真机两张截图验收并恢复用户「从不」。⚠️ 注意用户偏好「从不」位置与 11-05 旧反馈略有不同（C1 末位是用户看着 HTML 拍板的），若他要求提回首位只改 `TIMED_PILL_TIMEOUTS` 顺序与对应单测。
- **当前等用户拍板（摘要卡推广 + 紫色风格）**：用户拍板 C1 后追加要求「摘要卡通用组件推广到密码库管理上方/库统计/密码安全中心上方」+「更现代化、紫色款、参考 Apple HIG 与 Google Material 3 Expressive」。对比方案已出 HTML（未落代码）：`Docs/progress/summary-card-purple-options-2026-12-28.html`（F1 M3 Expressive / F2 Apple Inset Grouped / F3 紫晶折中，紫色 3 档色相 + 深浅色 + 安全三态演示）。拍板点：① 风格 F1/F2/F3；② 紫色调档与「新增 `VaultixAccentPalette.VIOLET` 色板 vs 设默认档 vs 覆盖动态取色」（现有四档与「只换强调色、surface 中性底不动」约束见 `VaultixAccentPalette.kt` 文件头，动默认 BLUE 需用户明确点头）；③ 摘要卡圆角用独立 `Hero` 规格不全局改 `VaultixCorner.Panel(16dp)`；④ 复用组件严禁齐刷刷数字方盒（用户曾否 2×2 方盒「呆板」），安全统计严禁把「未解锁 / 泄露未检测」画成 0 风险。
- 详档：[SESSION-2026-12-28-baseline-prewarm-manualfill.md](./SESSION-2026-12-28-baseline-prewarm-manualfill.md)。

## 📦 前序状态（2026-12-28 · **v0.15.7 已正式发布（Latest）**：WAL `fsync` + Vaultwarden 400/409 防丢 + 解锁页无底折纸 V 徽记）

- **✅ 发布与 CI 全绿**：`main` `270d6bb3` CI 双绿（`52136323818` / `52136323783`）→ `rele` `d6e139d5`（`--no-ff`）→ `Android Stable Release` `52136844899` success。
- **✅ 产物与签名**：`Vaultix-v0.15.7.apk` **7,963,570 B**，SHA-256 `18fc2b22b15174dcb96262cb6ed1ce50f792274ed15f2a8ff9c67255c854108f`（与远端 checksums 一致）；
  签名 `CN=Vaultix, O=Vaultix` 指纹 `7e6c8c07…1fd8` 与 v0.15.5 / v0.15.6 一致，可直接覆盖安装。存档：[SESSION-2026-12-28-release-v0.15.7.md](./SESSION-2026-12-28-release-v0.15.7.md)。

- **相对 v0.15.6 新增**：
  - `4dff2e61`：KDBX WAL 补 `flush + fd.sync`（物理断电也不丢最后一条已确认 Queued 的写入），补跨实例恢复与 fsync 单测（`repo` 402 全绿）；
  - `cb40ed8a`：**修 Vaultwarden 以 HTTP 400 返回 out-of-date 被当普通 400 弃单删队列丢改动的漏洞**（errorBody 脱敏缓存识别正文）；409 按 keyguard「无 Base 不盲推」原则做 ≤1s 容差内仅规范化时间戳字符串的无损重推（`bitwarden` 144 全绿）；
  - `7ff383fb` → `17352551`：解锁页顶部通用盾牌 → 品牌图标 → **定稿无底框镂空折纸 V**（`VaultixFoldedV`：V 本体 60dp 居中于 80dp 原占位、墨阱离屏 Clear 真透明、深底白+淡蓝/浅底深海军蓝+淡蓝自适应）。装机包 SHA-256 `58c9ffd2…05afe`。
- **00:00~00:01 真机实测**：开库 5~19ms、填充组装 45~170ms、新增 KDBX 75ms 秒回且自检一次过、上传 4.7s；**唯一慢点**是冷启动首次切 217 条 KDBX 库时信封盐未对齐（`accelSkipped=false`）撞 5.9s Argon2 + 预开抢单并发锁，刷新信封后第二次仅 **482ms**（已列入明日「闲时静默补齐信封盐」优化）。

## 📦 前序状态（2026-12-27 深夜 · v0.15.6 已发布 · 「从不」门禁与 WAL/填充/切库体系）

- **本地 6 个 commit（基于 `b1714909`）**：`cc5b1906` WAL/假冲突/切库预开 → `6924bf24` Never 恢复信封与保存目标 →
  `0e3cc8c7` Autofill/TOTP/Passkey 修复与热路径提速 → `d4dddadc` docs 归档 →
  `0d3cf2b3` `AppViewGate` 界面门禁回归 + 自动锁定弹窗重做 → `cfba6862` `VERSION=0.15.6`。
- **Bitwarden「从不」结论**：单一库锁态（`vaultUnlockDataStateFlow`），`Never` 不算超时；`userAutoUnlockKey`
  让进程死后后台免指纹解库，填充等 `UNLOCKING` 结束而 UI 抢跑弹指纹框。用户找回下午退役的旧开关
  `autoViewGateOnNever`（10/30 按用户原话做的「进 App 要指纹、填充不受影响」），拍板**照旧触发（熄屏 + 清后台冷启动）、默认开启继承旧偏好**，
  开关挂在「自动锁定 → 从不」正下方。
- **新门禁纪律**：`AppViewGate` 全局单态布尔态；根导航排在已解锁分支前，返回键无后门；指纹/PIN/密码/主密码过验后仅撤门禁不清房钥匙；
  自动填充与 Passkey 完全不读门禁态；手动真锁仍是真锁（焚 Never 信封，填充也要解锁）。`UnlockHouseKeyGate` 单飞等待 Never 后台恢复，
  恢复在途不抢弹指纹，门禁态绝不自动放行；锁世代校验防真锁后复活。
- **弹窗 UI 重做**：两列紧凑选择卡 + 分组标签 + 按选中项显示提示 + 严格限高（修底部按钮出屏）；「从不」下挂开关卡，去掉大红砖。
- **门禁与装机**：`detekt` 全绿；`app` **1013** / `data:repository` **400** / `data:kdbx` **298** / `data:bitwarden` **139** 及 core/domain 全 0 失败
  （`core:datastore` 3 例 Windows `renameTo` 为既有平台差异）；23:15:50 覆盖装机（只装未点），SHA-256 双向一致 `d9728151…2483`（44,025,585 B）。
- **✅ v0.15.6 已发布**：main `18edb635` CI 双绿 → rele `43ef114b` release success；`Vaultix-v0.15.6.apk` 7,947,186 B，SHA-256 `fc3a50a1…7da`，签名指纹与 v0.15.5 一致。
- **v0.15.6 之后的本地加固（未 push、未碰 rele）**：`4dff2e61` WAL `flush + fd.sync` 防物理断电 + `cb40ed8a` 防 Vaultwarden **HTTP 400 out-of-date** 弃单丢改动与 409 ≤1s 容差无损重推；`repo` 402 / `bitwarden` 144 全绿、`detekt` 绿；23:49:48 装机 SHA-256 `4f51460b…112c`。
- **明天参考源码地图已写入接力清单**：`D:\Vaultix-refs` 含 `bitwarden-android`、`keyguard-app`（三方合并 / `ModelDiffUtil` / `KeePassWriteBackBuffer` 的 Overlay+preImage）、`monica-android`、`kotpass`。
- **接力第一站**：[深夜分篇与次日优化清单](./SESSION-2026-12-27-view-gate-handoff.md)（含 KDBX 批 3、冷拉起瘦身、KDBX 上传/下载慢因实测、WAL `fsync`、Bitwarden 409、ManualFill、性能 B 的逐项入口）。
- 真源：[WAL/假冲突实施分篇](./SESSION-2026-12-27-kdbx-wal-and-fake-conflict.md) · [自动填充/Never/热路径分篇](./SESSION-2026-12-27-autofill-never-and-hotpath.md) · [施工总览](../Docs/progress/kdbx-local-first-sync-merge-rework.md)

> 前一批统一门锁+钥匙坯与竞态审计已推送 `origin/main`（`7ec9947f`~`b1714909`，GitHub CI 双绿、真机验收切库秒开不闪解锁页）：存档 [主篇](./SESSION-2026-12-27-unified-doorlock-keyring.md) 与 [竞态+UI 分篇](./SESSION-2026-12-27-race-audit-and-unlock-polish.md)。

## 📦 前序状态（2026-12-27 · 快速解锁「全局门锁覆盖全部库」修复 · main `a4aaaaa1`）

- 修复 `autoEnrollUnlocked` 空集误判与 Bitwarden 解锁成功不补封信封，UI/解锁候选改读房间信封真源 `enrolledVaultIds()`；
  全量单测与 `detekt` 绿，CI `52058734956` / `52058735048` success（本工作区改造前的基线状态）。
- 真源：[SESSION-2026-12-27-unlock-all-vaults-coverage.md](./SESSION-2026-12-27-unlock-all-vaults-coverage.md)

- 更早状态块（2026-12-21 ~ 12-25，第 1 篇）→ [archive/README-状态块-2026-12-21至27-part1.md](./archive/README-状态块-2026-12-21至27-part1.md)
- 更早状态块（2026-12-21 ~ 12-25，第 2 篇）→ [archive/README-状态块-2026-12-21至27-part2.md](./archive/README-状态块-2026-12-21至27-part2.md)

## ⚠️ 唯一真源在这里（2026-09-13 起）

**`.ai/` 是记忆的唯一定稿处，已入库、并被代码注释直接引用。**
`.workbuddy/memory/MEMORY.md` 只是**入口指针 + 3 条保命规则**，**不再镜像正文** ——
此前约定「两边保持同步」，结果是同一主题两处各有一份、必然漂移（AI 会看错位置）。
**要改内容，只改这里。**
## 🔧 沙箱能力（2026-11-10 打通 · 别再"写错一个字赔一轮 CI"）

> 详见 [`.ai/tools/SANDBOX-CAPABILITIES.md`](./tools/SANDBOX-CAPABILITIES.md)。

- **能**：真编译 + 真跑单测（core / domain / data 六个模块 **940 条用例 ≈ 3–4 分钟**）、
  类型错误 / 未解析引用 / 混编 Java、全套 `check_*.py` 静态门禁。
- **不能**：APK、`app` 的 Compose 签名（单一 source set，没插件整包编不过）。
  detekt 于 2026-11-29 补齐 Gradle 9.8.2 wrapper 后又可本地真跑（10 模块全绿）；
  lint / APK 仍交 CI。
- **首次**：`bash .ai/tools/typecheck_kotlin.sh --fetch-compiler`（约 58MB）。
- ⚠️ 这套工具**此前在沙箱里从未真正跑起来**（它找 gradle 缓存里的编译器，而沙箱不跑 gradle）。
  本轮修了四处才通：stdlib 回退、`.java` 进闭包、`javac` 补字节码、批量模式同款。
- 已接进 CI：`ci-debug.yml` 的 `sandbox-tests` job 用**同一份脚本**，与 `android-ci` 并行
  ⇒ 本地绿 ⇒ CI 不会红在同一件事上。

## 🧪 最近一次开发预览（2026-11-29 · 复制反馈移除）

- 提交 `95018376`（已随 v0.13.13 合入 `rele`）。
- 内容：移除独立生成器复制 Toast（实机反馈被底栏遮住）+ `conventions/8.13` 规范同步 + 防退化测试补强。
- CI：Android run `46263546719` **success**（1982 例单测全通过），docs run `46263546740` **success**。
- preview：`v0.13.12-dev-9501837`，`Vaultix-9501837.apk`（36.0 MB）：
  https://github.com/Chaniug/Vaultix/releases/download/preview/Vaultix-9501837.apk
  签名指纹 `7e6c8c07…c1fd8`，与 v0.13.13 一致，可直接覆盖安装。

### 历史正式版 v0.13.13（2026-11-29 发布）

- **发布结论（真实 run）**：用户 `复制反馈被底栏遮住 → 去掉，修复后合 rele 发新版`。
  `VERSION` `0.13.12 → 0.13.13`，手写 `Docs/release-notes/v0.13.13.md`。沿用等价纯 git：
  本地 `rele-release` 合并 `origin/main`（`--no-ff`）推 `origin rele-release:rele`。
  `Android Stable Release` run `46264628033` **success**（Build & Publish 单 job 6m10s），
  tag `v0.13.13` 与 `rele` 同指 `2e7961c4`，Release **Latest**、非 prerelease / 非 draft。
- **产物**：`Vaultix-v0.13.13.apk`（6.7 MB，混淆开启）、`checksums-sha256.txt`；
  APK SHA-256 `deaa0e28…558955`，签名指纹 `7e6c8c07…c1fd8`
  （**与 v0.13.12 一致，可覆盖安装**）。
- **发布内容** = UI Moments 借鉴白名单（生成器复制改走安全剪贴板 + 附件下载 18dp 忙碌态
  + 四项防退化测试）+ **实机反馈移除生成器复制 Toast**（底栏遮挡）。
- **只推 rele 触发发布，文档回填仍只在 main**（不再推 rele ⇒ 不二次发版）。
- ⚠️ 附件新增/删除路径**尚未真机逐项验收**，release notes 已如实写明，建议升级后先小附件走通。

### 历史正式版 v0.13.12（2026-11-28 发布）

- `Android Stable Release` run `46133685466` success，tag `v0.13.12` / `rele` 同指 `954461ec`。
- 内容 = 附件 P0/P1/P2 + 附件区 UI 务实档改版 + 默认折叠 + 100MB 前置 SIZE 预检。
- APK SHA-256 `389550ff…29d77`，签名指纹 `7e6c8c07…c1fd8`（与 v0.13.13 一致）。

## 📦 历史状态块（2026-11-18 ~ 11-28，已归档）

> 15 个历史状态块（v0.13.8 ~ v0.13.12 施工/发布、#303~#308）**整段原文**移至
> [`archive/README-状态块-2026-11-18至28.md`](./archive/README-状态块-2026-11-18至28.md)。
> ⚠️ 历史留痕，非当前状态；当前只看本文件顶部。需要追溯某轮细节时再打开。

## 目录结构（索引 + 分篇，**按需只开一篇**）

| 路径 | 是什么 | 规模 |
|---|---|---|
| `README.md` | 本文件：接力入口（只承载**最新 + 上一轮**状态） | 142 行 / 20KB |
| `STATUS-ARCHIVE.md` 等 4 篇 + `archive/README-状态块-2026-11-15至17.md` | **状态归档**（倒序，新块在最上面）：`-`（11-09）· `-2`（11-06~11-08）· `-3`（11-04~11-05）· `-4`（11-01~11-03）。2026-11-09 二次拆分：单篇曾 481 行 / 37KB 越 8.9 §7.1 上限 | 各 8~11KB |
| `MEMORY.md` | 项目长期笔记（定位 / 架构 / 里程碑 / 技术栈硬约束 / 协议与来源 / 发布签名） | **23KB**（2026-11-01 从 109KB 瘦身：§9 历史状态已归档） |
| `MEMORY.md §8` | **索引**：写代码前的长期约定 → 正文在 ↓ | — |
| `conventions/` | 约定正文 13 篇：`8.1-自动填充` `8.2-锁与解锁` `8.3-M2KDBX` `8.4-UI·观感` `8.5-通行密钥` `8.6-工程质量` `8.7-环境` `8.8-M3Expressive-采纳范围与顺序` `8.9-文档分篇` **`8.10-架构与目录地图`** `8.11-七类不报错的错` `8.12-发布产物命名` **`8.13-UI-Moments-借鉴清单`** | 各 2~24KB；**8.4 / 8.6 已拆 `-partN`**（主篇保留速查清单） |
| `ISSUES.md` | **索引**：坑的「分类 → 主篇索引」（最新 **#256**；#255 自动填充篇，#249 / #254 / #256 界面篇）。⚠️ 逐条摘要**与正文重复**，已按 8.9 §7.4 移出 —— 查某条：点分类 → 主篇「章节明细」 | **8.4KB**（原 84KB） |
| `issues/` | 坑的**正文**：7 个分类 = 7 个索引 + **41 个分篇**（`-partN`）。`## NN.` 锚点原样保留，代码注释里的 `#NN` 仍能 grep 到 | 每篇 ≤22KB |
| `decisions/` | **逻辑定稿**（用户拍板的方向，非根因、非实现）：`快速解锁房子化-两级钥匙层级-定稿.md`（现行已实施真源，2026-09-28 起修订前两篇）、**`统一门锁与钥匙坯房间-定稿.md`（2026-12-27 模型与 UI 已拍板、施工单已落未开工；修订房子化/多库锁/8.2 相关条款）**、`库选择与快速解锁-逻辑定稿.md`、`快速解锁能力级重构-定稿.md`、`设置页信息架构-定稿.md`、`通行密钥UV豁免-定稿.md`、`条目页-M3-视觉方案.md`（**P0 已实施，P1/P2 待做**） | — |
| `SESSION-YYYY-MM-DD.md` | 逐轮工作日志（append-only）。最新 11-18 分两篇：`SESSION-2026-11-18.md`（自动填充/passkey/发版）+ `-part2.md`（主题/图标）。**2026-09 的 17 篇已按时间归档**到 `archive/sessions-2026-09/`（不拆内容 —— 历史日志没人整读，拆开只会让文件数翻倍） | 23 篇 ≈350KB |
| `archive/` | **归档区**（只挪不删，均为历史，**不要当现状读**）：`MEMORY-9-历史状态-2026-09至11.md`、`README-状态块-2026-09至10.md`、`sessions-2026-09/` | ≈1MB |
| `tools/` | **本地自检脚本**（不需 Android SDK，`python3` 直接跑）。覆盖「编译器才能发现、detekt 查不到」的缝：<br>`check_compile_smells.py` = 图标导入 / 顶层常量顺序 / `R.string` 悬空引用 / **重复声明**（第四个检查，见 #103；带 `--detekt-probe` 两级探针）；<br>`check_signature_types.py` = 签名里的类型名是否存在；<br>`check_import_packages.py` = `import` 的包路径对不对（#101 / #104）；<br>`check_experimental_optin.py` = 实验性 API 有没有 `@OptIn`（#101.2，带 `--selftest`）；<br>`check_issues_index.py` = **`ISSUES.md` 索引与分篇正文的一致**（#160：曾漂四次；查编号集合 / 题注数字 / 总表条数列三处相等，配套 `tests/selftest_issues_index.py` **6 例正反用例**）；<br>`check_orphan_strings.py` = `strings.xml` 里**零引用**的字符串（#126；⚠️ 是**报告器不是删除器** —— 「被搬走的留，被取代的删」需人判读；`--gate` 用基线做**只减不增**约束）；<br>`check_state_flattening.py` = **多态状态（sealed ≥3 分支）有没有被压成二值开关**（#124；`Switch(checked = x is S.On)` 会把 `Partial` 与 `Off` 合并 —— `is On` 是合法 Kotlin，类型检查与 detekt **双双查不出**）；<br>`check_orphan_state.py` = **Compose 状态变量是不是「只写不读」**（2026-09-30 真机实录：`var showX by remember…` + `onClick = { showX = true }` 都写了、**漏了 `if (showX) { XDialog() }`** ⇒ 点那行毫无反应；⚠️ 这一形状**五道门禁全盲**：Kotlin 对 `by` 委托的**局部**变量不报 unused、detekt 不查局部委托、孤儿串看不见。判据=「标识符只出现在声明与赋值左侧」；**零容忍**（无基线）。配套自测 `tests/selftest_orphan_state.py`）；<br>`fetch_release_asset.sh` = **分块断点续传下载 release 资产**（沙箱整文件下载不可靠，见 #105；自带 `zipfile` 完整性校验） |
| `tools/tests/` | **门禁自己的自测**（改探针前必跑）：<br>`selftest_duplicate_declarations.py` = 7 个正反用例；<br>`selftest_import_packages.py` = **端到端**（真把 import 改错、跑脚本、看退出码、还原）；<br>`selftest_cross_file_private.py` = **端到端**（真把 `internal` 改回 `private`、验证报出两个调用方、还原）；<br>`selftest_orphan_strings.py` = 7 个用例（含**前缀撞名** `a_head`/`a_header` 的经典误判，以及"零引用被误删只在运行时才炸"的各种引用形态）；<br>`selftest_state_flattening.py` = 9 个正反用例。⚠️ 含**全限定名**形态（`Outer.Cap.On`）—— 少了它，探针会在真实代码上静默失效（见该文件开头） |

> ⚠️ **各道脚本的扫描范围都是 `app/ core/ data/ domain/`**（排除 `reference/` 对照源码与 `build/`）。
> 2026-09-16 之前只扫 `app/src`，**同一个盲区造成两次 CI 红**
> （domain 的重复声明、data 的错 import 都扫不到）。**改门禁时先确认它扫的是不是全部 —— 看报的数字。** — |

> **为什么这么拆**：原先 `.ai/ISSUES.md` 139KB、`.ai/MEMORY.md` 43KB ——
> 全读会把真正需要的上下文挤掉，定位只能靠 grep。现在入口稳定、**正文按需读一篇**。
> 仓库里 115 处「见 `.ai/ISSUES.md` #NN」的引用依然有效：先查索引表，再跳分篇。

## 接力执行协议（AI 高密度；按顺序执行，跳过=必踩坑）

### STEP 0 · 锚定真源（每次必做，不读=状态漂移）
- `README.md` 顶部状态块（约前 25 行）= 版本/发布/真机欠账**唯一真源**，倒序。别从中间历史块起手。
- `MEMORY.md` §9 把「当前状态」指回上面；它正文是**历史判据累积**，不当现状读。
- `Docs/progress/next-steps.md` 顶部 = 待办唯一真源；`current-status.md` **已冻结**（止于 2026-11-01），别读。

### STEP 1 · 按意图路由（只开命中的篇，勿通读索引）
| 意图 | 先读（定稿/真源，别重新论证） | 硬约束 |
|---|---|---|
| 快速解锁 / 统一门锁 | **下一代模型（2026-12-27 已定稿未开工）先读** `decisions/统一门锁与钥匙坯房间-定稿.md` + 施工总览 `Docs/progress/unified-doorlock-keyring-rework.md`；当前线上实施真源仍是 `decisions/快速解锁房子化-两级钥匙层级-定稿.md`；失效矩阵见房子化定稿 §6.1 | 新定稿 UI 已定为 N1 + N4 + B1 + 2A + 3A（彩蛋 S0 本期不做），开工须先经用户点头；「库选择/默认库」另读 `decisions/库选择与快速解锁-逻辑定稿.md`（其活跃库与 `unlocked` 耦合条款被新定稿 §6.1 修订） |
| 设置页 | `decisions/设置页信息架构-定稿.md`（7组→5组 + 全量文案表，§6 开工步骤） | **别重新设计分组** |
| M3 / 观感 / 动效 | `conventions/8.8-M3Expressive-采纳范围与顺序.md`；来源若是 ui-moments/外部动效图鉴 → 加读 `conventions/8.13-UI-Moments-借鉴清单.md` | 借语义不借 Web 代码/动效；1.5.0 stable 迁移评估见 `EVAL-Material3-1.5.0-stable迁移评估-2026-12-03.md` |
| KDBX 网盘同步 | `Docs/progress/cloud-sync-plan.md` | 前置=KDBX 阶段 B 写回，勿跳过；冲突策略三方案待拍板，**别自行决定** |
| 性能 | `Docs/progress/perf-plan.md` | — |
| 原生化/Rust/Go 重写 | `Docs/progress/native-rewrite-eval.md` | 结论=**现在别动**；唯一量化热点 KDF；要引引 Rust 不引 Go；先量真机 |
| 其它模块 | 按模块开 `conventions/8.x` 对应篇（动填充→`8.1`）+ `issues/` 对应篇（动填充→`02-自动填充`） | 一篇一开，别扫全目录 |

### STEP 2 · 施工与回填（收工前逐项确认）
1. 新坑 → 写进对应 `issues/*.md` + `ISSUES.md` 索引表补一行；新约定 → 写进对应 `conventions/*.md`。**正文不堆回索引。**
2. 逐轮纪要 → 追加 `.ai/SESSION-YYYY-MM-DD.md`（精简：改了什么/为什么/怎么验/结论）。
3. 更新 `Docs/progress/next-steps.md` 顶部状态；发版后回填本文顶部（**只推 main，不推 rele ⇒ 不二次发版**）。

### 记录二分（别混）
- `.ai/SESSION-*.md`（入库，接力者看）= 纪要，精简。
- `.workbuddy/memory/*.md`（本地，未入库，只有本机 AI 看）= 工作流水，可长（命令/失败路径/逐条取证）。
- **收工单向**：流水里对接力有用的部分整理成段 → 追加进 SESSION → **删本地当天日志**（过程草稿次日不留）。
- ⚠️ 历史未回溯合并：本地流水 09-08/09/10/11/14/15/16/17 八天（~320KB）与 SESSION 同日**内容不同、各有一方独有 ≠ 副本**，**禁止盲删**。查结论以 SESSION 为准，查过程看本地流水；清理按 `Docs/progress/docs-slimming.md` §2.2 **逐份比对、一次一天**。

### 读记忆铁律
- 被推翻的旧结论**就地标注不删**：见 `~~删除线~~` / `🔴 已被推翻` 必读完整标注再决定。案例：`issues/` #35「浏览器流程回传空占位符」被 #43 推翻（会让 GitHub 注册直接失败）——只读 #35 就重新引入 bug。
- 旧结论加勘误指针（保留错误推演，但标题处标推翻+去哪）；推翻类必须写「错在哪」，否则会绕回去。
- 结论以 `.ai/SESSION-*` 为准，不从归档/历史状态块推现状（归档=只读留痕）。

### 工作纪律
- 「用户看得到、我复现不了」→ **先取实证再动代码**，先对齐复现路径（手势/入口/设备）。代价案例：手势返回缩小改三次没中（一直用按键复现手势）；填充反复解锁白改一轮（只抓自己日志 tag，漏系统侧「认证结果被丢弃」）。详见 `issues/06-界面与交互.md` #81、`issues/02-自动填充.md` #82。
- 编译/真机边界：沙箱无 Android SDK，Compose 编译交 CI，detekt 本地真跑；出包交 GH Actions，本地只做小测试。