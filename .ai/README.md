# AI 协作记忆

> 供 **AI 接力**使用。开工前必读，收工后必更新。

## 🔄 最新状态（2026-12-22 · **顶栏玻璃按钮去双线高光改顶部柔光；类型卡回居中堆叠修文案截断** · main `4a6cf6c2`）

- 用户 17:37 真机截图报两个问题，已修：
  1. **顶栏 3 个按钮外观瑕疵**：part6 在 0.8dp 描边内侧再画 0.8dp `drawArc` 白弧（错位叠成双线：
     上半圈粗亮、下半圈细暗）；删掉弧，改盘内**顶部竖向柔光渐变**（浅 30% / 深 20%，72% 高度淡出）
     + 最上层 0.8dp `drawCircle` 均匀描边；规则测试改查 `Brush.verticalGradient(` 且禁 `drawArc(`。
  2. **彩色玻璃文案截断**：part6 左对齐横排 + 副标题在 3 列窄卡里只给文字留 ~36dp → 全成
     「安全…」「隐私文…」；回到**居中堆叠**（32dp 淡白图标盘 + 22dp 实心剪影 + 13sp 单行短标签，
     卡高 84dp），删 `tileSubLabelRes` / `glassTileSubLabelStyle` / 7 条 `dock_add_sub_*`。
- 本地 detekt + **913 单测** + 静态门禁全绿。
- ✅ CI（API conclusion 实证）：`Android CI (Debug)` run `51024939004` success（两 job 均 success）/
  `AI docs consistency` run `51025027637` success。
- 真源：[SESSION-2026-12-22-part7.md](./SESSION-2026-12-22-part7.md)

## 📦 上一轮（2026-12-22 · **顶栏玻璃按钮 36dp 盘面 + drawCircle 抗锯齿描边；类型卡左对齐横排 + 图标盘 + 副标题** · main `7138a08c`）

- 用户 17:07 真机反馈「彩色玻璃上的图标和文案还有其他的方案吗」+「顶部 3 个按钮的液态玻璃显得大了」，
  对照 Apple HIG（26+）/liquidglassdesign/Bitwarden 重做：
  1. **顶栏玻璃按钮**：玻璃盘 48 → **36dp**（触控盒仍 48dp，四周透明空气）；图标 24 → 22dp；
     不再走 `LiquidGlassLayer`，改 `drawBehind` 直绘「0.24/0.26 淡填充 + 0.8dp `drawCircle` 描边 +
     顶部 120° 白色 rim 弧」；**删掉 `Modifier.border`（八边形根因）**；FAB 保持 56dp。
  2. **类型卡新方案（A）**：上下居中堆叠 → **左对齐横排**：32dp 白色 45% 图标盘 + 22dp 实心剪影 +
     13sp 标题 + 11sp onSurfaceVariant 副标题（新增 7 条 `dock_add_sub_*` 文案）；卡高 88dp。
- 规则测试同步（drawCircle/drawArc、禁 border/shadow、36dp 盘与 22/24dp 图标）。本地 detekt +
  **912 单测** + 静态门禁全绿。
- ✅ CI（API conclusion 实证）：`Android CI (Debug)` run `51020059296` success（两 job 均 success）/
  `AI docs consistency` run `51020144879` success。
- 真源：[SESSION-2026-12-22-part6.md](./SESSION-2026-12-22-part6.md)

## 📦 上一轮（2026-12-22 · **修顶栏按钮八边形阴影 + 类型卡图标改自绘实心剪影** · main `b976b9e1`）

- 用户 14:21 真机截图报两个问题，已修：
  1. **顶栏 3 个按钮变八边形**：part4 加的 `Modifier.shadow` 在 Android 上对圆形 Outline 用多边形近似
     → 删掉 shadow（保留 0.24/0.26 淡填充 + 0.8dp 细轮廓线），规则测试禁止 `.shadow(` 回归。
  2. **剪影图标没做出来**：Material Filled 的 Notes / CreditCard / Language 本身仍是线条风格 →
     类型卡图标改 `GlassTileGlyph`（Canvas 自绘 7 个实心剪影：钥匙 / 文档 / 银行卡 / 人像 / 终端 `>_` /
     WiFi / 二维码；实心块 + EvenOdd 挖空，24 单位网格）。
- 本地 detekt + **912 单测** + 静态门禁全绿。
- ✅ CI（API conclusion 实证）：`Android CI (Debug)` run `50990428468` success（两 job 均 success）/ `AI docs consistency` run `50990475096` success。
- 真源：[SESSION-2026-12-22-part5.md](./SESSION-2026-12-22-part5.md)

## 📦 上一轮（2026-12-22 · **加号面板玻璃卡排版收紧 + 实心剪影图标；玻璃按钮更细更透** · main `471490fa`）

- 用户看完 part3 真机截图又给四点反馈，本轮全数落地：
  1. **「+」面板玻璃卡排版**：类型卡标签 15 → **13sp Medium 单行**、「条码/二维码」面板短标签改
     **「二维码」**（不再折出孤字行）、卡高 96 → 84dp、图标 28 → 26dp；主卡「+」48 → 44dp / 标题 17sp /
     主卡 76dp；分区标题 15 → 12sp；生成器 72dp / 14sp。
  2. **图标改实心剪影**：`glassTileIcon` 全部换 Filled（Key / Notes / CreditCard / Person / Language / Wifi / QrCode2）。
  3. **顶栏玻璃按钮更细更透**（参考 Bitwarden 顶栏）：填充 0.58/0.46 → **0.24/0.26**，sheen/shade 各收一半，
     加 **0.8dp 细轮廓线**（onSurface 10% / 白 16%）与 **2dp / 1dp 淡投影**。
- 新增 3 条单测（短标签映射、Filled 剪影、按钮更透更细）。本地 detekt + **912 单测** + 静态门禁全绿。
- ✅ CI（API conclusion 实证）：`Android CI (Debug)` run `50987993121` success（两 job 均 success）/ `AI docs consistency` run `50988054687` success。
- 真源：[SESSION-2026-12-22-part4.md](./SESSION-2026-12-22-part4.md)

## 📦 上一轮（2026-12-22 · **加号面板玻璃卡改粉彩 + 玻璃按钮改中性灰玻璃珠** · main `cfde06a9`）

- 用户对 part2 的彩色玻璃卡给了负面反馈（「配色/文案/图标/材质没有高级感，按钮颜色也不好看」），附手机相册液态玻璃圆钮参考图。按参考图重做：
  1. **「+」面板玻璃卡**：7 类色相统一为**高明度低饱和粉彩**（淡紫蓝/薄荷/樱粉/淡紫/淡蓝/淡青/淡丁香/淡琥珀），
     `drawGlassCard` 改为「粉彩底 + 顶部柔光 + 极淡底影 + 1dp 细内高光」，圆角 16 → **24dp**；
     类型图标换 Outlined 线性图标、标签 15sp Medium 无字距、主卡「+」改白色圆形钮、生成器文案去「（工具）」。
  2. **玻璃按钮**：`GlassIconButton` / `GlassFab` 墨色由品牌蓝改**中性深灰**（`GlassButtonInkLight/Dark`），
     玻璃珠填充加实（日 0.58 / 夜 0.46）；底栏 `AddButton` 的 `GlassBubbleInk*` 不动。
- 新增 `AddActionSheetGlassToneTest`（粉彩 HSV 阈值 + 中性墨色）。本地 detekt + **909 单测** + 静态门禁全绿。
- ✅ CI（API conclusion 实证）：`Android CI (Debug)` run `50983513899` success（两 job 均 success）/ `AI docs consistency` run `50983588968` success。
- 真源：[SESSION-2026-12-22-part3.md](./SESSION-2026-12-22-part3.md)

## 📦 上一轮（2026-12-22 · **加号面板分层重组 + 身份表单高频优先 + 按钮液态玻璃化** · main `f5afe45f`）

- 用户拍板三项 UI 改造并全数落地：
  1. **「+」面板方案 C 分层重组**：主卡直达不变；其他类型改 3 列紧凑图标行（4 真实 + WiFi + 条码 = 6 枚，
     玻璃档保留彩色玻璃 + 每类专属色相）；生成器独立「工具」区。`onPickType` 扩成 `FormTypeChoice` 贯穿 4 层，
     `blankItemFor` 预置 WiFi/条码 marker。
  2. **身份表单方案 B**：18 字段默认只铺 6 个高频项，其余 12 项收进「更多身份字段（已填 N 项）」折叠区；
     字段索引/顺序/写路径不动。
  3. **按钮液态玻璃化**：新建 `GlassIconButton` / `GlassFab`（`source=null` 装饰性玻璃、档位读
     `LocalLiquidGlassEnabled`、关闭回退裸按钮）；密码页搜索/显示选项/⋮ 与验证码/卡包/通行密钥三页顶栏 + FAB 全接线。
- 本地 detekt + 907 单测 + 静态门禁全绿。基线 GitHub `main` `4c36671a`（v0.14.1）；只推 `main`，未推 `rele`。
- ✅ CI（API conclusion 实证）：`Android CI (Debug)` run `50978492947` success（两 job 均 success）/ `AI docs consistency` run `50977860811` success。
- 真源：[SESSION-2026-12-22-part2.md](./SESSION-2026-12-22-part2.md)

## 📦 上一轮（2026-12-22 · **快捷筛选补齐 WiFi / 条码** · main `f4a24766`）

- 用户反馈「密码界面筛选小横条里面，没有 wifi 类型的筛选条目」：`ItemsQuickFilter` 的旧注释
  仍假设 Vaultix 没有 WiFi / 条码数据，而 `WifiEntry` / `BarcodeEntry`（`customFields` marker）已在
  表单、详情页、类型配色全面接线 —— 筛选维度漏接。新增 `Wifi("wifi")` / `Barcode("barcode")`、
  谓词复用 `WifiEntry.isWifi` / `BarcodeEntry.isBarcode`（不能按 `type` 筛）、chip 文案与 2 条单测。
- ✅ CI（API conclusion 实证）：`Android CI (Debug)` run `50933094547` success / `AI docs consistency` run `50933480431` success。
- 真源：[SESSION-2026-12-22.md](./SESSION-2026-12-22.md)

## 📦 再上一轮（2026-12-21 晚 · **液态玻璃扩展 + 底栏玻璃珠 + 通知/刷新/提示条改版** · ✅ 已发 v0.14.1 · main `eaeab0a2`）

- **液态玻璃**（方案 A 配方：模糊 5dp / 折射 14dp / 色散 2.8dp / 饱和 1.50）+ 全项目扩展：
  「+」面板（同窗玻璃浮层 + 玻璃卡片）、多选操作条、⋮ 菜单、底栏加号（**D′ 内嵌 52dp 玻璃珠**，复用
  `LiquidGlassLayer` 七层光学 + 按压 GlassPress 光照）。新增 GlassSheet / GlassOverlayHost / GlassTint /
  LocalLiquidGlass / GlassAddActionSheet / DockInsetSnackbarHost。
- **通知**：Snackbar 改纯文字（白字暗晕）+ 三主 Tab 让位 dockInset；下拉刷新加拖动进度并改
  顶栏下沿细线 PullRefreshHairline（松手触发、threshold 96dp）；顶部同步提示条无底色；KDBX 冲突提示去红底。
- 设置开关「液态玻璃底栏」→「液态玻璃」；VERSION 0.13.19 → 0.14.1；detekt / assembleFullDebug / 相关单测全绿。
- 真源：[SESSION-2026-12-21-part2.md](./SESSION-2026-12-21-part2.md)
- 同日早：冷启动默认库修复 → [SESSION-2026-12-21.md](./SESSION-2026-12-21.md)（提交 `8c97543f`）
- **已发布 v0.14.1**（Latest，`Docs/release-notes/v0.14.1.md`；APK 7.0MB + SHA-256）；依赖：已合 #38 / #41，关 #37 / #39 / #40；远程分支只剩 `main` / `rele`。
- 更早状态块（2026-12-02 ~ 12-21 上午）→ [archive/README-状态块-2026-12-02至21.md](./archive/README-状态块-2026-12-02至21.md)

## 📦 更早一轮（2026-12-21 早 · **冷启动默认库失效修复** · main `8c97543f`）

- `RootNavViewModel`：自动查看锁只收回界面、不钉死解锁目标；`ActiveVaultStore`：进程内选择 ≠ 跨进程存档；
  `UnlockViewModel.resolveTargetVaultId` 无路由参数时按默认库解析。6 条单测新增/改写，CI 全绿。
- 真源：[SESSION-2026-12-21.md](./SESSION-2026-12-21.md)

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
| `decisions/` | **逻辑定稿**（用户拍板的方向，非根因、非实现）：`快速解锁房子化-两级钥匙层级-定稿.md`（**快速解锁现行真源**，2026-09-28 起修订前两篇）、`库选择与快速解锁-逻辑定稿.md`、`快速解锁能力级重构-定稿.md`、`设置页信息架构-定稿.md`、`通行密钥UV豁免-定稿.md`、`条目页-M3-视觉方案.md`（**P0 已实施，P1/P2 待做**） | — |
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
| 快速解锁 | `decisions/快速解锁房子化-两级钥匙层级-定稿.md`（现行真源）；进度 `Docs/progress/quick-unlock-house-rework.md`，下一会话从 `house-rework-batch4-handoff.md` 进；失效矩阵见定稿 §6.1 | 批次 1-4 已收工含 3.5 真机修复；「库选择/默认库」另读 `decisions/库选择与快速解锁-逻辑定稿.md`（其快解章节已被房子化定稿修订） |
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