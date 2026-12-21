# AI 协作记忆

> 供 **AI 接力**使用。开工前必读，收工后必更新。

## 🔄 最新状态（2026-12-21 · **冷启动默认库失效修复** · main `8c97543f`）

- 用户真机：设 Bitwarden 为默认库，清后台重开却总停在 `valk.kdbx` 解锁页（截图文案「离开设备后已自动锁定」= **自动**查看锁）。
- **两处根因分别修**：① `RootNavViewModel` 不再把 `AutoViewGate` 批量打的自动标记当成"用户点名"带进解锁路由 —— 手动查看锁仍钉住那一库，自动门禁只收回界面、目标库交给默认库；② `ActiveVaultStore` 用**进程内** `sessionSelectedId` 区分"本次会话选择"与上次进程残留的 `active_vault_id`，默认库优先于存档值（没设默认库时存档仍兜底）。
- `UnlockViewModel.resolveTargetVaultId` 无路由参数时也按默认库解析（默认库必须真是待解锁目标），抽 `isUnlockTargetOf()` 过 detekt 复杂度门禁。
- 验证：6 条单测新增/改写；app 全量单测、data/core 单测、detekt、`compileFullReleaseKotlin` 与全部 `check_*.py` 门禁全绿。
- **✅ CI（API conclusion 实证）**：`Android CI (Debug)` run `50728100479` **completed/success**（`8c97543f`）；`AI docs consistency` run `50728364985` **completed/success**（`aa29cdf3`）。
- 真源：[`SESSION-2026-12-21.md`](./SESSION-2026-12-21.md)。
- ⏳ 未提交：Baseline Profile 的 working tree 改动仍等用户确认后单独收尾。

## 🔄 最新状态（2026-12-20 · **流畅度诊断 + autofill 卡顿修复 + 签名核对 ✅ 三项全部完成**）

- **诊断（已完成）**：真机 gfxinfo + 静态审查 HONOR BKQ-AN00 ⇒ **中等卡顿、瓶颈在 UI/主线程**
  （Slow UI thread 200 帧，GPU 非瓶颈 99 分位 8ms）；根因 = autofill 解锁回填在**主线程**做图标磁盘 I/O
  + DB/DataStore 读取的不对称 bug（Service 主线已有 `prepareIcon`，回填路径漏了）。
- **修复（已完成，用户已接受）**：只改 2 文件（autofill/`AutofillActivity.kt` +
  `engine/AutofillDatasetFactory.kt`），把回填的 DB/DataStore 读取 + 候选匹配 + `prepareIcon` 图标预生成
  挪到 **IO 段**，`FillResponse` 组装留 Main；结果集 / 图标 / 异常 / 生命周期不变。
  `compileFullDebugKotlin` 通过；autofill 单测 full / offline **各 205 passed, 0 failed**。
- **本机构建（已完成）**：APK 构建成功，并以 AS 调试模式安装到手机。
- **签名核对（已完成 ✅ 一致）**：本机 APK 与 GitHub Release APK（稳定版 + 预览版）**同一张证书**
  （DN `CN=Vaultix, O=Vaultix`，SHA-256 `7e6c8c07...c1fd8`，RSA 2048，仅 v2），可互相覆盖安装、无冲突。
  项目自 2026-09-17 起故意用发布密钥签 debug 包（非 Android 默认 debug 签名）；CI 从 Secret 解码同一把固定密钥。
  ⚠️ 本机有未提交改动 ⇒ 与预览包代码内容可能不同，但**签名证书相同**，覆盖安装没问题；全程只读。
- **P1-3 已修复（方案 A + C）**：复核发现生产 KDF 不在 `@CryptoDispatcher` 上（走 `Dispatchers.IO`）；
  真正占 2 槽的是导出/转换的秒级 KDF，且读侧 items/trash/folders/orgs/collections 全量解密也挤在 2 槽。
  已把五路读侧解码改到不限并发的 `Dispatchers.Default`（三个仓储构造移除该注入），
  `exportEncryptedJson` 改为先取快照再进 `cryptoDispatcher`。单测 363 全过、app 编译与 detekt 通过；
  `assembleFullDebug` 已重新出包并 `adb install -r` 到 HONOR BKQ-AN00（13:49），MainActivity 正常拉起无崩溃。详见 SESSION part2 §6–§7。
- **占用 / 流畅度优化批次 1（2026-12-20 下午）**：真机 debug 态基线 PSS ~288–320MB（含 `mDebugging=true`）、
  存储 ~2.2MB、空闲 CPU 0%。落地：① `ItemRepositoryImpl.observeState` 增量解码缓存（未变行复用 `VaultItem`
  实例，锁库/空库/换密钥/删行清空裁剪，保留全部失败作废会话语义）；② `ItemsViewModel.visibleItems` 过滤排序
  `.flowOn(Dispatchers.Default)`；③ `groupBySite` 同 key 标签只查一次。仓库单测 364 + items UI 68 全过、detekt 0 issue；
  已重新出包并 `adb install -r`（14:09），MainActivity 正常。后续项见 SESSION part2 §8.4。
- **编译提速 + 警告清理（2026-12-20 下午晚些）**：启用 Gradle 配置缓存（`org.gradle.configuration-cache=true`，
  `VERSION` / `keystore.properties` 改 `providers.fileContents` 确保 CC 输入可跟踪）⇒ 空转构建 10s→2s；
  修复 Windows CRLF 导致 `SettingsTransitionRulesTest` 失败（离线单测 881 全过）；
  清空全部 Kotlin 编译警告（hiltViewModel 新包、AutoMirrored 图标、menuAnchor 新签名、LocalClipboard、
  CameraX ResolutionSelector、MSAL parameters、opt-in/`!!`/冗余安全调用等）；Android Lint 50 error→0
  （含 API 26/28/31/34 门控、`LocalResources`、`LocalActivity`）。剩余 lint warning 282（多为未用资源/清单属性）。
  详见 SESSION part2 §9。
- 真源：[`SESSION-2026-12-20-part2.md`](./SESSION-2026-12-20-part2.md) **§1~§9**（签名核对 §4、P1-3 §6–§7、占用优化 §8、编译与警告 §9）。

## 🔄 最新状态（2026-12-20 上午 · **库菜单：上次同步 + 冲突就地处理 + 切换库换样式** · main `169be40d`）

- 用户回问上轮两问：① ⋮ 菜单「库状态这里还有更多状态吗（冲突有覆盖按钮 / 最近同步时间 / 别的）」；
  ②「切换密码库的按钮有点不好看，有其他的风格或者形式吗」。
- ① **最近同步时间**：`VaultSummary.lastSyncedAt` 透传已有 Room 列 `vaults.lastSyncedAt`
  （12-15 误判「无时间戳」已纠正在 SESSION §6.3），新增 `SyncAgo.kt` 相对时间分档
  （刚刚 / N 分钟前 / N 小时前 / N 天前 / 月日），身份带状态行下显示「上次同步 2 分钟前」
  —— 仅网盘 KDBX（`syncLine != null`）；本地库 / Bitwarden 不显示。
- ① **冲突就地处理**：`MenuSyncAction` 冲突分支与顶部提示条（`Notice.conflict`）动作从
  「重试 / 去密码库页」改为「选择」→ 直接弹既有 `KdbxConflictDialog` 三选项
  （本地覆盖云端 / 云端覆盖本地 / 稍后）→ `ItemsViewModel.resolveKdbxConflict`；
  不做一键覆盖（两个方向都会永久丢一边改动）。新文案 `items_sync_conflict_resolve`。
- ② **切换库按钮新样式**：去掉三连条外层 `surfaceContainer` 灰轨道（原淡蓝椭圆浮在灰底里
  像 tab 选中态），三格独立直立：切换库 = 独立 tonal 主按钮（`primaryContainer` +
  `onPrimaryContainer`），同步 / 锁定 = 透明幽灵按钮；等宽同高、顺序、单库退化不变。
- 测试：`SyncAgoTest`（新，4 例）+ `ItemsMoreMenuGroupingTest` 更新与新增 3 例；
  `:app:testFullDebugUnitTest`、`:data:repository:testDebugUnitTest`、`:core:model:testDebugUnitTest`
  全绿；detekt 0 issue；静态门禁全绿。预览：`/workspace/vaultix-vault-menu-ui-preview.html`。
- 真源：[`SESSION-2026-12-20.md`](./SESSION-2026-12-20.md) **§6**。
- **✅ CI（API conclusion 实证）**：`Android CI (Debug)` run `50561098655` **completed/success**（`169be40d`）；`AI docs consistency` run `50561707073` **completed/success**（`0922dd3d`）。

## 🎨 最新状态（2026-12-20 早 · **新建条目表单观感三修** · main `80a16bdd`）

- 用户实机反馈新建条目页：①「名称提示字体颜色太深，像已经填写好的」；②「类型 / 保存位置 /
  文件夹三个选择框效果不好，`val…`、`无…` 被截，类型字数多也被遮住」；③「每种类型是否
  用不同颜色显示」。
- ① 名称占位 `onSurfaceVariant` → **`outline`**（浅 #75767B / 深 #8E8F94，24sp 大号文本
  实测 3.77:1 / 5.8:1）。
- ② 归属条 `AssistChip` → **自绘两行分格 `OwnerTileRow` / `OwnerTile`**：第一行「图标 +
  字段名（类型 / 保存到库 / 文件夹）+ ▾」，第二行当前值独占整格宽度（`valk.kdbx` /
  `无文件夹` / `条码/二维码` 不再截字，超长才省略）。
- ③ 新增 `ItemTypeColors.kt`：7 种类型各自语义色（`ItemTypePalette` 浅/深两套，WCAG
  实测全 ≥4.5:1，`ItemTypeColorsTest` 3 例钉住）；类型弹层卡片未选中 = 类型浅底 + 强调色
  字/图标、选中 = 强调色满底 + 反白；类型名 `maxLines = 2` + 居中 + `Ellipsis` 不再硬裁。
- 验证：`app` 单元测试全绿、detekt **0 issue**、静态门禁全绿（存量 `IntRange` 误报除外）。
  `ItemFormLayoutRulesTest` 更新 + 新增 3 例。
- **✅ CI（API conclusion 实证）**：`Android CI (Debug)` run `50558695879` **completed/success**（`80a16bdd`）；`AI docs consistency` run `50558795513` **completed/success**（`435cf95b`）。
- 真源：[`SESSION-2026-12-20.md`](./SESSION-2026-12-20.md)。
- ⏳ 未提交：Baseline Profile（方式 A）接入的 working tree 改动（`baselineprofile/` +
  三个 Gradle 文件，插件已换 `1.6.0-alpha04`）待单独提交。

## 🚀 最新发布（2026-12-19 晚 · **v0.13.19 正式发布** · rele/tag `df63a760`）

- 用户「真机检验这些没有问题。准备发一个 release 吧」⇒ 先回填归属条三修的真机验收
  （`548ba914` 通过），再发版：`VERSION` `0.13.18 → 0.13.19`（main `d242d82c`），
  手写 [`Docs/release-notes/v0.13.19.md`](../Docs/release-notes/v0.13.19.md) 覆盖 v0.13.18 以来
  36 个提交的用户可见价值：新建多库保存（条目 / 验证码 / 通行密钥）+ 通行密钥写进多库
  同一条登录 + apk-key-hash 原生流程放行 + 新建条目表单归属条（一行类型 / 库 / 文件夹筹码）
  + 卡包新建补多库保存。
- 远端 rele 真值 `e3a4c5ea`（`v0.13.18` 之后的对齐合并，`ls-remote` 实证）上
  `rele-release` `--no-ff` 合并 `origin/main` 得 `df63a760`，推 `rele-release:rele` 触发发版。
- **✅ CI（API conclusion 实证）**：`AI docs consistency` #319 run `50497267489` success；
  `Android Stable Release` run **`50497354985`** `completed/success`（约 6m30s）；
  tag `v0.13.19` → `df63a760`；Release **Latest** / 非 prerelease / 非 draft；
  资产 `Vaultix-v0.13.19.apk`（7,162,110 B）+ `checksums-sha256.txt`，
  APK SHA-256 `c037abb2…7fda6d`；发布页 https://github.com/Chaniug/Vaultix/releases/tag/v0.13.19。
- 文档回填只在 main、**不再推 rele**（避免二次发版）。本版无数据格式变更、老库可覆盖安装。
- 另记：[`EVAL-Rattle-形式化验证语言-2026-12-19.md`](./EVAL-Rattle-形式化验证语言-2026-12-19.md)（用户问 Anthropic 的 Rattle 是否有帮助 ⇒ 研究预览 / 只管 x86-64 Linux，与 Android 无直接关系，不引入；可借鉴「契约 + 门禁」）。

## 🔍 上轮（2026-12-19 晚 · **归属条实机反馈三修 + 卡包新建补多库** · main `548ba914`）

- 用户实机三点：①「选取文件夹的按钮比较靠右」②「给这条起个名字的提示有点 low」
  ③「验证码 / 卡包新建好像都没有选择库的选项」。
- ① 根因两条：归属条三枚筹码**贴合内容宽 + 横向滚动**，第三枚被挤出屏右沿 ⇒ 新增
  `OwnerChipRow` **`weight(1f)` 等宽铺满**（去掉 `horizontalScroll` / 168dp 上限）；
  文件夹弹层选中项原本在行**最右**画 `Check`，读作「一个靠右的按钮」⇒ 改**整行
  `secondaryContainer` 底**，不再画勾。
- ② `item_name_placeholder`「给这条起个名字」→ **「条目名称，例如 GitHub」**。
- ③ 查实：**验证码早已接了** `SaveTargetSection`（用户截图里正是两枚筹码）；
  **只有卡包缺** ⇒ `CardWalletViewModel` 新增 `saveTargets` / `SaveEvent` /
  `createCard(item, targetVaultIds)`（走 `writeItemToTargets` + `resolveSaveTargetIds`）；
  `CardWalletScreen` 传 `saveTargets` + `currentVaultId` 进 `ItemFormDialog`，
  加 `CardSaveEventSnackbar`；`CardWalletViewModel.currentVaultId` 只读属性。
- 测试：`ItemFormLayoutRulesTest` **+3 例 = 8 例** 真编译真跑全绿；
  新增 `CardWalletViewModelMultiVaultTest`（3 例）隔离树真编译真跑 **OK (3 tests)**；
  detekt **0 issue**；静态门禁全绿（存量 2 条孤立字符串未动）。
- 真源：[`SESSION-2026-12-19.md`](./SESSION-2026-12-19.md) **§12**；定稿补 §8
  （[`decisions/新建条目表单-归属条定稿-2026-12-19.md`](./decisions/新建条目表单-归属条定稿-2026-12-19.md)）。
- **main `548ba914`**；`Android CI (Debug)` 50493370524 **success**（约 4m30s，两 job 全绿）、
  `AI docs consistency` 50493370421 **success**；preview `v0.13.18-dev-548ba91`
  （`Vaultix-548ba91.apk`）。✅ 用户 22:08 真机验收通过；已随 **v0.13.19** 发布。

## 📦 上轮（2026-12-19 · **新建条目表单归属条（方案 B）+ C1–C5** · main `e2b42ee6`）

- 用户「按照你推荐的做吧」⇒ 名称下方一行 `[类型▾][库▾][文件夹▾]` 取代三段带标题的表单区：
  元信息 **353dp → 44dp**，用户名顶边 ≈541→**232dp**、密码底边 ≈687→**378dp**（可视 ≈684）
  ⇒ 用户名 / 密码 / 网址 / 验证码**全部进首屏**。卡 1 从此只装类型专属字段。
- 三个新文件（**独立文件是硬要求**：`ItemFormDialog` 贴 `LongMethod` 上限、同文件私有函数
  复杂度累加进调用方）：`ItemOwnerBar.kt` / `ItemOwnerSheets.kt` / `ItemTypeChoiceSheet.kt`；
  `ItemFormDialog.kt` **2594 → 2252 行**。库弹层**复用** `SaveTargetSection`，多选/置灰/逐库说明原样保留。
- C1 去文件夹重复标题｜C2 多库说明仅勾 ≥2 库时出现｜C3 删「更换类型」（两个控件一个动作）
  ｜C4 类型说明移进弹层 + **断言同步搬家不是删**｜C5 名称占位改「给这条起个名字」。
- ⚠️ 三处本来会静默出错的形状：`BarcodeOrEmpty` 的 `ColumnScope` 接收者必须去掉；
  安全笔记无字段时**整卡不出**；归属条整块不渲染时留白由它自己出。
- 本地：detekt **0 issue**；`ItemFormLayoutRulesTest` 真编译真跑 **OK (5 tests)**（新增 2 例）；
  静态门禁全绿（存量：孤立字符串 2 条、`IntRange` 误报行号 1807→1466）。
- 真源：[`decisions/新建条目表单-归属条定稿-2026-12-19.md`](./decisions/新建条目表单-归属条定稿-2026-12-19.md)
  + [`SESSION-2026-12-19.md`](./SESSION-2026-12-19.md) **§11**；评估原文与 5 形态预览见 `EVAL-…` / `proposals/`。

## 📦 上轮（2026-12-19 · **一把通行密钥写进多库的同一条登录条目** · main `2d3f7af6`）

- 用户「两个库都包含同一条目时，通行密钥要同时保存在两个库的**同一条目**里」，
  并纠正交互：「这个应该是**选择库**吧，应该要可以**多选库**」⇒ 复用「保存到库」
  **库级筹码**（不是逐库勾条目），匹配结果只作**每库一行说明 + 不可勾原因**。
- 新增 `passkey/PasskeyLoginMatch.kt`：跨库「同一条目」按内容认定，**双证据**
  （账号相同 + 站点相容；任一方缺网址时还要标题相同）。**匹配 0 条 / ≥2 条一律不写**
  ——不猜、不替用户在别库新建；主库必写、按 vaultId 去重。
- 防重复：同一 `credentialId` 已在条目里 ⇒ **不调用仓储**，记 `alreadyPresent`
  （既不算失败也不谎报刚写过）；条目快照读不到就**直接失败**（整体替换语义会抹掉旧凭据）。
- 顺手修文案 bug：第一个下拉装的是库列表却标「选择密码条目」⇒ 改「**选择库**」。
- 编辑 / 删除仍**各库独立**，不做配对表（本轮不是「编辑联动」的口子，见定稿 §7）。
- 本地：detekt 全量 **0 issue**；隔离树**真编译 + 真跑** `PasskeyLoginMatchTest`
  `OK (14 tests)`；生产红线 / UI 文案 / 同步契约等门禁全绿。
- 真源：[`decisions/新建多库写入-定稿.md`](./decisions/新建多库写入-定稿.md) **§7** + [`SESSION-2026-12-19.md`](./SESSION-2026-12-19.md) **§9**。
- **✅ 实机验收（2026-12-19 20:32）**：用户「是的，这样就对了。实机验证过了。」
  ⇒ 交互形态与主路径落库通过；歧义/缺失/重复保存等分支未逐条回报，留作回归观察项（§9.6）。
- **✅ CI（网页实证）**：`Android CI (Debug)` run **#643**（`2d3f7af6`）**success**（4m53s，
  单测 **2073 例 0 失败**）；preview → **`v0.13.18-dev-2d3f7af`**，资产 `Vaultix-2d3f7af.apk`
  （36.2 MB）。文档门禁 #308 success。**未合 rele、未发版**。

## 📦 上轮（2026-12-19 · 新建时可同时保存到多个已解锁库 · main `6976b502`）

- 三处新建入口（条目 / 验证码 / 通行密钥新建登录）多库写入；唯一真源 `ui/common/SaveTargets.kt`；
  编辑/删除各库独立、不做配对表。CI #642 success（5m3s），preview `Vaultix-6976b50.apk`。
- 真源：[`decisions/新建多库写入-定稿.md`](./decisions/新建多库写入-定稿.md) §1~§6 + [`SESSION-2026-12-19.md`](./SESSION-2026-12-19.md) §1~§8。

## 📦 上轮（2026-12-19 · Telegram 实机闭环 + 流程门控回归修复 + 上游调研 · main `45f80f26`）

- Telegram 原生 passkey 落库闭环（`apk-key-hash` origin 推导）+ 回归修复 `45f80f26`
  （兜底仅限原生流程）；CI #640 / #641 均 success，preview `Vaultix-45f80f2.apk`。
- 上游差距与借鉴调研 → [`EVAL-上游更新与差距分析-2026-12-19.md`](./EVAL-上游更新与差距分析-2026-12-19.md)。
- 细节真源：[`SESSION-2026-12-15.md`](./SESSION-2026-12-15.md) §12.1~§12.7。

## 📦 上轮（2026-12-15 · **v0.13.18 正式发布** · rele/tag `0f4297de`）

- 用户「先发一个 release」⇒ `VERSION` `0.13.17 → 0.13.18`（main `df20b21a`），
  手写 [`Docs/release-notes/v0.13.18.md`](../Docs/release-notes/v0.13.18.md) 覆盖 15 个提交的用户可见价值
  （库菜单三连条 + 同步状态 / 自定义字段折叠卡片 / 空库填充不弹面板 / 相册扫码修复 / 熄屏指纹 / 冷启动闪帧）。
- 远端 rele 真值用 SSH `ls-remote` 校正（本地 `origin/rele` 陈旧指 `63a8fdc1`，真值 `44974fda`=tag v0.13.17）；
  `rele-release` 真值上 `--no-ff` 合并 `origin/main` 得 `0f4297de`，推 `rele-release:rele` 触发发版。
- **✅ CI（API conclusion 实证）**：`Android Stable Release` run `49541939642` success
  （job `Build & Publish Stable Release` success）；`AI docs consistency` run `49541861867` success。
  tag `v0.13.18` → `0f4297de`；Release Latest / 非 prerelease / 非 draft；
  资产 `Vaultix-v0.13.18.apk`(7,139,918 B) + `checksums-sha256.txt`，
  APK SHA-256 `174d8f96aeaf22831ce26c3e0937e51097f91d48f2a20135479cd5a150b0afe6`；
  发布页 https://github.com/Chaniug/Vaultix/releases/tag/v0.13.18。
- 推完切回 `main`，文档回填**只在 main、不再推 rele**（避免二次发版）。本版无数据格式变更、老库可覆盖安装。
- **分支精简**：用户「只保留 main 和 rele」⇒ 删远端 4 个 dependabot 分支
  （androidx/compose/kotlin/other，SSH `push --delete`），本地陈旧 `origin/dependabot/*` 跟踪引用手动 `branch -rd` 清掉；
  复查远端**仅 main + rele**、开放 PR **0**（删分支连带关闭 #33~#36）。**真源 [`SESSION-2026-12-15.md`](./SESSION-2026-12-15.md) §11**。

## 📦 上轮（2026-12-15 晚 · 库菜单三连操作条 + 扫码/锁屏取证修复 · main `dd9c2231`）

- **UI（方案③定稿）**：库菜单底部 `MenuActionBar` 三连一体操作条（同步｜切换库｜锁定，
  切库居中 `primaryContainer` 高亮，单库时整格消失）；`MenuNavItems` 移除切库；
  身份带 `MenuSyncAction`（`REMOTE_CHANGED`/失败/冲突显示 + 调 `retrySync`）；
  回收站/文件夹**保持标准紧凑项**。不加同步时间字段。
  教训：分段小标题方案被否（违反 #302 判据：形态已表达分组，不要灰字解释）。
- **扫码根因（真机日志实证）**：`GalleryQrDecoder.readBounds` 拿
  `decodeStream(inJustDecodeBounds=true)` 的返回值判空，而该调用**按设计恒返回 null**
  ⇒ 相册扫码从未走进解码链。改为只认「流能打开 + bounds>0」。
- **锁屏后指纹弹不开**：`withResumed` 在熄屏瞬间抢发 BiometricPrompt，会话悬而未决
  ⇒ 改 `repeatOnLifecycle(RESUMED)` + `PowerManager.isInteractive` 门控。
- **清后台闪一帧**：`AutoViewGate.prepareForRestore()` 只读候选 + `applyPrepared()`
  恢复后内存打标，`AutoRestoreTrigger` 两段式。
- **✅ 用户真机复测**：扫码成功、锁屏后指纹解锁成功。CI run `49538960273` 两 job 全绿；
  preview 包 `Vaultix-dd9c223.apk`。未合 rele、未发版。
  遗留待拍板：Dependabot #57 Guava 告警（本轮 §11 已删 4 个依赖升级分支、关 #33~#36）。
  **真源 [`SESSION-2026-12-15.md`](./SESSION-2026-12-15.md) §10**。

## 📦 上轮（2026-12-15 · 自定义字段折叠卡片 + 空库填充不弹解锁 · CI 全绿）

- 用户「按照你推荐的来吧」⇒ 按方案 A 施工**自定义字段折叠卡片**：每字段默认一行摘要，
  点开才展开三行编辑；新增字段展开并聚焦名称框；空字段完成时丢弃。模型 / Saver / 写路径零改动。
- 用户反馈「密码库没有条目时还一直弹解锁 Vaultix，应该空着不弹、只有新建登录才弹保存」⇒
  取证 Bitwarden / Bastion 源码与 Android `SaveInfo` 官方文档后，补「**空库短路**」：
  所有库一条未删除条目都没有 ⇒ 只挂 SaveInfo、零 Dataset / 认证（不弹面板，但保存照常）；
  判据用**密文行数**（锁态可读），禁止用锁态恒空的 `observeItems`；KDBX 锁态保守 true。
- 有条目时的「解锁 Vaultix」/「没有匹配的密码」行为**完全不变**。未合 rele、未发版。
  **✅ CI（API conclusion 实证）**：`Android CI (Debug)` run `49451102782` 两 job 全绿
  （真编译 + debug APK + 硬门禁单测 + sandbox 单测）；`AI docs consistency` run `49451102772` success。
  **真源 [`SESSION-2026-12-15.md`](./SESSION-2026-12-15.md) §8 / §9**；长期判据见
  [`conventions/8.1`](./conventions/8.1-自动填充.md)。

## 📦 更早（2026-12-15 · 扫码检测层加固 · main `cabd34fb` · ⚠️ 根因已由本轮 §10.2 修正）

- **扫码识别截图里的 WiFi 二维码失败**：用户反馈扫系统 WiFi 分享页截图识别不出、纯二维码才行。
  取证确认码内容是标准 `WIFI:T:WPA;S:...;P:...;;`、ZXing 原图/各缩放都能解 ⇒ **问题在检测层，不是解析层**。
  加固 `GalleryQrDecoder` / `QrAnalyzer`（TRY_HARDER 回退 + 720p 目标分辨率 + Y 平面整行批量拷贝修帧率），
  commit `cabd34fb`，已推 `main`；本地 6 项门禁 + detekt 全绿，CI run `49334386023` 结论见 SESSION §6。
  **真源 [`SESSION-2026-12-15.md`](./SESSION-2026-12-15.md)**。未合 rele、未发版。

## 📦 上轮（2026-12-12 · v0.13.17 发版 · rele `44974fda`）

- **v0.13.17 发版（用户「好了。发一个 release 吧」）**：`VERSION` `0.13.16 → 0.13.17`
  （commit `7721fde4`，格式无换行与历史一致），手写
  [`Docs/release-notes/v0.13.17.md`](../Docs/release-notes/v0.13.17.md) 覆盖三项用户可见改动：
  ① 四项解锁体验改进（指纹设置引导 / 锁定原因文案 / 取消指纹后焦点延迟 / 密码固定长度掩码）；
  ② 引导页插画渐变玻璃；③ 解锁页脏背景整改 A（撤整屏渐变 + 字号层次）。
  远端 rele 真值用 SSH `ls-remote` 校正（`63a8fdc1`=tag v0.13.16），
  `rele-release` 重置到真值后 `--no-ff` 合并 `origin/main` 得 merge commit `44974fda`，
  推 `origin rele-release:rele` 触发 `Android Stable Release` run `48989468020`
  → **success（API conclusion 实证）**：`Build & Publish Stable Release` = success。
  tag `v0.13.17` 指向 `44974fda`，Release **Latest** / 非 prerelease / 非 draft；
  资产 `Vaultix-v0.13.17.apk`(7,122,330 B) + `checksums-sha256.txt`，
  APK SHA-256 `5e1782116ced6ab55fab3770124b5b58c9ff0ba1a83c23135ec5a9c8ba365e4e`，
  发布页 https://github.com/Chaniug/Vaultix/releases/tag/v0.13.17。
  ⚠️ 文档回填**只在 main**，不再推 rele（避免二次发版）。

## 🗂 历史（2026-12-12 · 解锁页脏背景整改 A · main `c06977a3`）

- **解锁页夜间模式整改 A（用户真机反馈「背景脏、字号难看」，拍板「先按你推荐的做一版」）**：
  用户看了上一版 UI 整改（引导页 A + 解锁页 B）后，真机指出夜间模式解锁页背景脏兮兮。
  根因取证 + 多方案预览见 [`EVAL-解锁页夜间模式整改方案-2026-12-12.md`](./EVAL-解锁页夜间模式整改方案-2026-12-12.md)
  与 [`proposals/解锁页夜间模式整改-多方案预览-2026-12-12.html`](./proposals/解锁页夜间模式整改-多方案预览-2026-12-12.html)。
  按推荐**方案 A**（纯黑克制）施工，commit `c06977a3`，已推 `main`：
  - **撤掉**上轮 `d844395f` 加的整屏 `primaryContainer→surface` 渐变（深色下带色灰蓝糊在 OLED 纯黑上 = 脏；
    违反 M3E「强调色不整屏铺色」），回退 `Scaffold` 默认 surface（深色纯黑）；
  - **字号层次**：查看层锁库名 24/400 → 28sp/SemiBold、账号 14→16sp、提示 12→14sp
    （局部 `style.copy`，不动全局字阶）；徽标/指纹裸图标/CTA/安全模型一律未动。
  - 本地门禁 + detekt 全绿；CI run `48985684900` **两 job 全绿（API conclusion=success）**，见 EVAL §7.4。
  - **未合 rele、未发版**。方案 B/C/D 与「按钮固定品牌蓝」仍待用户真机看过后拍板。

## 🗂 历史（2026-12-12 · UI 审美整改一版 + 四项解锁改进 · main `d844395f` CI 全绿）

- **UI 审美整改一版（2026-12-12 晚，用户「先按推荐做一版看效果」）**：读了 `.ai/proposals/UI审美整改-引导页与解锁页-2026-12-12.html`
  后按推荐组合施工 **引导页 A（渐变玻璃）+ 解锁页 B（氛围渐变背景）**，commit `d844395f`，已推 `main`。
  - 引导页 `OnboardingArtwork.kt`：加三页共用柔光底（径向渐变 + 装饰点），底板改半透明渐变 + 主色细描边；
    第 2 页两库同一套质感（不暗示主次）；全走具名常量 + colorScheme 派生，随主题、零素材。
  - 解锁页 `UnlockScreen.kt`：Scaffold 透明 + `primaryContainer→surface` 纵向渐变背景（固定不随滚）；
    **指纹裸图标 / 光晕强度判据未动**（方案 A 指纹 CTA 属判据回退，未选）。
  - 不动安全 / 主题色板 / 圆角字阶 / 底栏玻璃 / 顶栏契约；**未合 rele、未发版**。
  - 本地 detekt 全绿（含 `:app:detekt`）；真编译因无 SDK 交 CI。
  - **CI（API 实证）**：run `48981397499` 两 job 全绿。
  - **真源 [`SESSION-2026-12-12.md`](./SESSION-2026-12-12.md) §7** + [`EVAL-上游对比与UI整改预判`](./EVAL-上游对比与UI整改预判-2026-12-12.md)。
    这是给用户真机看效果的预览版，用户后续可能调整 / 换方案（proposals 页里另有 6 个备选）。

- **四项小改动已施工（2026-12-12，用户「按推荐的修」拍板）**：基于两篇上游评估，做低风险四项，
  **中等的「生物宽限期配置」未做待拍板**。代码 `21be2197` → 测试修复 `c3b49c8c`，
  已推 `main`；**未合 rele、未发版**。
  **✅ CI（API 实证）**：`Android CI (Debug)` run `48922855961` 两 job 全绿；
  `AI docs consistency` run `48922348216` success（首轮 `21be2197` 单测编译红已修，见 SESSION §4）。
  ① **系统指纹设置引导**：`QuickUnlockSettingsRows` 在 `canAuthenticate=false` 时插「去系统设置指纹」行，
  复用早已存在的 `SystemSettingsIntents.openBiometricEnroll`（此前只有权限页在用）。
  ② **锁定原因文案**：`ViewLockedContent` 用已有 `viewLockAuto` 区分自动门禁 / 手动锁两套文案。
  ③ **取消生物识别后延迟 200ms 聚焦密码框**：新增 `UiState.biometricCancelTick`（仅 `cancelled && !systemAbort` 自增），
  `PasswordForm` 内 `FocusRequester` + `LaunchedEffect`；单测 2 例。
  ④ **密码掩码固定 8 点**：删 `MAX_MASK_LENGTH` / `HIDDEN_MASK_*`，`passwordMask()` 统一，不再泄露真实长度。
  本地 14 项静态门禁全绿；真编译以 CI API 为准（见上）。
  **真源 [`SESSION-2026-12-12.md`](./SESSION-2026-12-12.md)**。

- **三项目近期更新 + 指纹解锁横向对比（2026-12-12，评估；结论已部分落地见上）**：用户问 Bitwarden/Keyguard/KeePassDX 近期更新有无可借鉴、其指纹解锁时机/速度/UI 是否值得参考。
  浅克隆三项目源码到 `/tmp/upstream-study/`（只读）逐项取证。结论：
  - **Vaultix 底层不输三者**：锁屏三态兜底、失效 cause 链精确识别、房钥匙模型、preVerified 一次性消费均已具备。
  - **真正缺口 3 个**：① 无系统指纹设置引导入口（小，✅ 已落地）；② 解锁页流畅细节（焦点延迟/锁定原因文案，小，✅ 已落地）；③ 无"输主密码后 N 小时免指纹"宽限期（中，需安全边界审计，⏸ 未做）。
  - 近期更新可借鉴：密码掩码固定长度（✅ 已落地）、KDF 参数可配+测耗时（待立项）、内联填充延迟（待真机）；账号加密 v2 / PRF / KMP 多平台不适配。
  - **真源**：[`EVAL-指纹解锁横向对比`](./EVAL-指纹解锁横向对比-2026-12-12.md) + [`EVAL-三项目近期更新借鉴`](./EVAL-三项目近期更新借鉴-2026-12-12.md)。
  - ⚠️ 四项改动开工前拉取：`main=6b6af8f7`、`rele=63a8fdc1`(v0.13.16)；发版状态以最新正式版块为准。

- **下午~晚间四批反馈 + v0.13.16 发版（2026-12-09）**：用户真机反馈驱动四批修复——
  ① 相册选图漏做→补 `GalleryQrDecoder`；② 指纹锁屏死锁→`BiometricPrompter` 加 ON_STOP 兜底；
  ③ 相册入口看不到→扫码前置选择 + 闪光灯、类型筹码 B 方案、GitHub 关 4 PR 删 8 分支（仅留 main+rele）；
  ④ B 方案页面太长→类型选择折叠（当前类型一行 + 更换弹层）。
  VERSION `0.13.15→0.13.16`（`010b26b6`），main 合入 rele 触发 `release.yml` 正式发版。
  **真源 [`SESSION-2026-12-09b.md`](./SESSION-2026-12-09b.md)**（含全部细节与纪律沉淀）。
  （上方 12-09 第一条的"未合 rele、未发版"是早上写的，以本条为准。）

- **WiFi 归属重构 + 扫码能力链（2026-12-09，已施工，待 CI / 真机验收）**：用户装了 WiFi 条目包后反馈
  「WiFi 应是新建类型筹码里的一项，不是独立卡」，并追加相册扫码 / 条码条目 / WiFi 亮码三项。
  按方案 A + A1（等宽网格）一次施工：
  - **虚拟筹码**：`ui/common/FormTypeChoice.kt` sealed `Real/Wifi/Barcode`，显示项与存储类型解耦——
    `VaultItemType` 仍 5 值不动；`selectedChoice()` 靠 `wifiEnabled`/`barcodeEnabled` 两 bool 让
    `Real(Login)` 与 `Wifi` 互斥高亮；`toSelection()` 切真实类型自动清 marker。
  - **类型行 7 枚**：`TypePicker` 改 2 列等宽（`weight(1f)` + 奇数补位），用户选 A1 不折叠；
    封闭集合（5 固定 + WiFi + 条码）不构成"无限增长"，折叠会藏 WiFi 与诉求冲突。
  - **入口收敛**：删 `AddActionSheet.AddWifiTile` / `MainShellScreen.runWifiAdd` / `ItemsScreen.initialWifi` 整链。
  - **条码条目**：`core/model/BarcodeEntry.kt` — SecureNote + marker（`vaultix_barcode_meta`），
    码内容走 `password`（遮蔽）、码制走 marker；双库零改动。
  - **相册扫码**：`QrScannerContent` 加 `onResultWithFormat` 兼容回调（旧调用点零改动），
    ZXing 回传码制名；一处改动让 TOTP/WiFi/条码三入口受益。
  - **亮码**：`WifiQrParser.encode()`（与 parse 往返，纯函数单测）+ `QrCodeImage`（MultiFormatWriter）
    + `CodeShareDialog`（FLAG_SECURE 防截图、关闭回收 bitmap）；WiFi 拼标准 `WIFI:` 串，条码按码制生成。
  - **测试**：`FormTypeChoiceTest` 7 例 / `BarcodeEntryTest` 6 例 / `WifiQrParserTest` +3 例。
    静态 5 门禁全绿；本机无 AGP 9.5.0 缓存，compile/detekt/test 交 CI。
  - 真源：[`Docs/progress/wifi-type-chip-workorder.md`](../Docs/progress/wifi-type-chip-workorder.md) §7 +
    `.ai/proposals/` 三份方案图。未合 rele、未发版。

- **WiFi 网络条目（2026-12-09，已落地，main `4687706d`，CI 通过）**：用户问「新增条目能否加 WiFi 类型，可扫分享码也可手填」。
  方案：**复用 Login 类型 + 特殊 marker**（`vaultix_wifi_meta`，JSON 载荷），**不新增 `VaultItemType`**
  ——Bitwarden 服务端只有 5 种类型码，独立类型同步必不守恒；marker 走普通 customFields ⇒ 双库 Mapper 零改动。
  字段映射：SSID→title、密码→password、企业身份→username、加密方式/隐藏网络→marker JSON。
  - `core/common/WifiQrParser` 解析 `WIFI:T:WPA;S:…;P:…;H:…;;`（转义/开放/企业/异常降级，12 例）；
    `core/model/WifiEntry` marker 读写往返（8 例）。本地 sandbox 同款 8 组全绿。
  - 新建入口 `AddActionSheet` 加 WiFi 卡；表单 WiFi 专属字段 + 扫码回填（复用 `QrScannerHost`）；
    详情 `WifiSection` + WiFi 徽标，marker 字段对用户隐藏。
  - 门禁：加 `FormDialogHosts` 拆主函数行数过 detekt `LongMethod≤150`。
  - 真源 [`SESSION-2026-12-09.md`](./SESSION-2026-12-09.md)。未合 rele、未发版。
  - 待办：真机验证各厂商分享码；快捷筛选维度 / 列表图标 / 取消 WiFi 模式暂缓。

- **AI 口令威胁评估（2026-12-05，只评估未施工）**：用户见「AI 攻破密码」消息担忧项目。
  新闻核实：AI 没破 AES/RSA-2048/SHA-256（RSA-896 用 2048 卡/30 显卡年且不影响 2048；
  AES 仅 7 轮缩减版+2^105 选择明文）；被放大的是**猜测人类口令**的效率，对随机串无效
  （LLM Hit@10<1.5%，H200 破解不如 RTX5090）。真源 [`EVAL-AI口令威胁与防护面-2026-12-05.md`](./EVAL-AI口令威胁与防护面-2026-12-05.md)。
  防护面：随机生成器(SecureRandom/16位四类) / 剪贴板30s+sensitive+锁库清 / PIN 6位+5次熔断 /
  明文清零 **全部已做对**。唯一命中威胁的缺口：**本地库主密码零强度门槛**
  （`AddKdbxViewModel.kt:301-306` 仅查非空+一致，`AddKdbxScreen` 无生成器入口）。
  ⚠️ **陷阱**：禁止复用 `PasswordStrength.score()` 做门槛——它是字符多样性评分卡，
  `P@ssw0rd1!` 高分却是 AI 首猜目标。建议 P1＝新建库页加「生成强主密码」(复用生成器/默认24位)
  + 轻量弱口令提示(字典/键盘序列/纯数字/年份，只提示不拒绝)；P2＝补 NSC；HIBP/抗量子均不引入。
  **均待拍板，合成 rele 前不加门禁**。过程见 [`SESSION-2026-12-05.md`](./SESSION-2026-12-05.md) §6。

- **密码学栈审计（2026-12-05）**：用户给出通用加密风险标准，要求核对是否需要优化 / 增加加密方法。
  结论写在 [`EVAL-密码学栈审计-2026-12-05.md`](./EVAL-密码学栈审计-2026-12-05.md)：
  **7 类风险一类未命中，不增加任何新算法**（现已有 AES-256-CBC+HMAC / AES-256-GCM / ChaCha20 /
  Argon2id+PBKDF2 / HMAC-SHA256 / ECDSA-P256，再加只扩大攻击面）。
  真实发现只有 3 项，**均待用户拍板、本轮未施工**：P1 `network_security_config.xml` 缺失
  （minSdk 26 的 8.0/8.1 仍允许明文，文档要求的代码不存在）；P2 `allowLegacyWithoutMac=true`
  与文档"type 0 必须拒绝"冲突（源码有真机兼容理由，**要改文档不是改代码**）；
  P2 KDBX Argon2 变体未进测试钉死（文档"仅 Argon2id" vs kotpass `Argon2.default()`）。
  v0.13.15 已发布，本评估与其无关。过程见 [`SESSION-2026-12-05.md`](./SESSION-2026-12-05.md)。

- 用户问「M3 有没有更好看的新 UI / 升级方案」→ 选「先评估版本迁移」。
  结论写在 [`EVAL-Material3-1.5.0-stable迁移评估-2026-12-03.md`](./EVAL-Material3-1.5.0-stable迁移评估-2026-12-03.md)：
  **能升但属中等工程量**，真会炸的只有 7 处无参 `menuAnchor()`，高风险在跨 minor 的 foundation 依赖（#239 同款）；
  P1-2 ButtonGroup 已排除（筛选行 6 项塞不进等宽分段），P1-3 tonal elevation 暂缓；
  迁移与 AppBar DSL 替换解耦单独立项。
- **接力提速（用户要求「AI 接力更快更准，语言人类看不懂无所谓」）**：
  ① 本文件 37.8KB→19KB：15 个历史状态块（11-18~11-28）整段原文移至
  [`archive/README-状态块-2026-11-18至28.md`](./archive/README-状态块-2026-11-18至28.md)，原位留指针；
  ② `MEMORY.md` 67KB→29KB：文件头 379 行逐轮叙事移至
  [`archive/MEMORY-文件头历史叙事-2026-09至11.md`](./archive/MEMORY-文件头历史叙事-2026-09至11.md)；
  ③ 接力流程改写为 STEP 0→1→2 + 意图路由表（见下方「接力执行协议」）。
  **两处归档均逐字核对无丢失**，仅归档内 20 处相对链接 `./`→`../` 适配新目录。
- **顶栏工程化（A 档 + ②⑤⑥，已落地）**：手写顶栏 640 行 / 11 文件引用，升级价值在降维护成本而非"更好看"。
  `ExpressiveTopBar.kt` 新增 `TopBarMetrics`（8 个不可动值）、`TopBarState`（统一 7 页 collapse 编排，
  页面改解构一行、正文引用不动）、可点标题补 `stateDescription`（复用现有展开/收起文案）；
  `check_topbar_contract.py` 把 #62/#67/#76 契约 + 布局预算算式（66≤72）+ 无障碍状态变成机器可校验，
  接 CI 两步（13 组变异自测全抓）。详见 [`.ai/SESSION-2026-12-03.md`](./SESSION-2026-12-03.md) §3 / §6。
  **零视觉变化；未换设计系统 / 未升依赖 / 未碰 `rele`**。③④等 stable 迁移仍未动。
- **① 动作按钮主次 —— 已否决并回滚（2026-12-04）**：真机反馈「淡底色不好看，还不如之前透明的」，
  三页搜索按钮恢复裸 `IconButton`（透明），删三处 import。**纪律再确认：顶栏动作按钮不加底色、不套容器**
  （与 09-21「深色胶囊」同一条）。`Vaultix-57ffa6a.apk` 仅作否决依据，不是推荐版本。
  详见 [SESSION §7.1](./SESSION-2026-12-03.md)。
  另有候选布局方案的网页预览，均在 `/workspace/vaultix-topbar-layout-preview.html`
  （基线 / **B 搜索态统一 · 暂缓** / **C 卡片 tonal 分层 · 暂缓** / 样式图例 +
  **ButtonGroup 已排除**：筛选行真实 6 项塞不进等宽分段，见 8.8 §P1-2），
  **一律未落地、不合 rele**。
- **上游更新借鉴（2026-12-04）**：[`EVAL-上游更新借鉴-2026-12-04.md`](./EVAL-上游更新借鉴-2026-12-04.md)
  结论：建议先做 **A1 KDBX passkey BE/BS 写 `0/1`** + **B7 重复 UUID 写回门禁**（低风险 / 已登记）；
  完整身份地址自动填充与分组折叠持久化待拍板；Inter 字体 / 底栏图标 / 归档 / CXP / PRF 等一律不引入。
  过程见 [`SESSION-2026-12-04.md`](./SESSION-2026-12-04.md)。
- **A1 + B7 已落地（2026-12-04 · 用户「按推荐做」）**：
  - A1：`KdbxPasskeyCodec.fromCredential` 的 BE/BS 从 `true/false` 改 **`1/0`**（KeePass 生态约定），
    读侧 `parseBooleanCompat` 本来就兼容 `true/false/1/0/yes/no` ⇒ 老库不退化。
  - B7：新增 `KdbxItemWriter.duplicateEntryUuids()`（**只扫当前 `entries`、不扫 history** ——
    历史快照与当前条目同 UUID 是 KeePass 正常语义），在统一入口 `Kdbx.mutateLocked` 的
    **会话提交之前**拦下重复 UUID，失败即一个字没动（避免三份真相）。
  - 静态门禁 `check_kdbx_write_integrity.py`（7 组变异全抓）接 CI；新增 4 条单测。
  - 本地 detekt 10 模块 + typecheck 单测 6 模块全绿（data/kdbx 24 文件 / 290 例）。
  - Android CI `47351000272` **success**、docs CI `47351000259` **success**；
    preview 包 `Vaultix-5ca5f05.apk`（CI 自动产出，本地未出包）。
  - 此后按用户要求发版：`main` 提交 `f0899446`，`rele-release` `--no-ff` 合并得 `99e862ce`，
    推 `origin rele-release:rele` 触发 `v0.13.15`（run `47370474353` success）。详见上方发布块。

## 🎉 最新正式版 v0.13.15（2026-12-04 发布）

- **发布结论（真实 run）**：用户「发一个 release 吧」。`VERSION` `0.13.14 → 0.13.15`，
  手写 [`Docs/release-notes/v0.13.15.md`](../Docs/release-notes/v0.13.15.md)；
  在 `main` 提交 `f0899446 release: 0.13.15`，切 `rele-release`（远端真值 `7a950a39`，
  用 `ls-remote` 校正被 CDN 污染的 `origin/rele`）`--no-ff` 合并 `origin/main`
  得 `99e862ce`，推 `origin rele-release:rele`。
  `Android Stable Release` run `47370474353` **success**（耗时约 5 分钟）；
  tag `v0.13.15` 与 `rele` 同指 `99e862ce`，Release **Latest**、非 prerelease / 非 draft。
- **产物**：`Vaultix-v0.13.15.apk`（7,038,082 B）、`checksums-sha256.txt`；
  APK SHA-256 `6fae3eec6c88c670ad1db89559f7f9a0ee6758afbb93c952b2087daf8266ef40`，
  签名指纹 `7e6c8c073d0c1a3b8fd8acf6e5d070acd73fdaf2986ca717de27183f395c1fd8`
  （**与 v0.13.14 一致，可覆盖安装**）。Release body 已带上人工更新说明 + 校验和 + 来源证明。
- **发布内容** = A1 passkey BE/BS 写 `1/0` + B7 重复 UUID 写回门禁 + 顶栏工程化（零视觉变化）
  + flaky 测试修复；**无 UI 可见变化、无数据格式变更**。详见 release notes。
- **只推 `rele` 触发发布，文档回填仍只在 `main`**（不再推 `rele` ⇒ 不二次发版）。

## 📦 上一正式版 v0.13.14（2026-12-02 发布，只读留痕）

- **发布结论（真实 run）**：用户「设置中还有 bug / UI 需优化，排查修好后发一个 release，版本看着办」。
  `VERSION` `0.13.13 → 0.13.14`，手写 `Docs/release-notes/v0.13.14.md`，沿用等价纯 git：
  本地 `rele-release` 合并 `origin/main`（`--no-ff`）推 `origin rele-release:rele`。
  `Android Stable Release` run `46698538839` **success**；tag `v0.13.14` 与 `rele` 同指
  `7a950a39`，Release **Latest**、非 prerelease / 非 draft。
- **产物**：`Vaultix-v0.13.14.apk`（7,038,078 B）、`checksums-sha256.txt`；
  APK SHA-256 `cc3b3b6d…ef724`，签名指纹 `7e6c8c07…c1fd8`
  （**与 v0.13.13 一致，可覆盖安装**）。
- **发布内容** = 设置页液态玻璃开关两处修正 + 新建条目表单打磨 + 两组静态防退化测试（详见下方本轮收工）。
- **只推 `rele` 触发发布，文档回填仍只在 `main`**（不再推 `rele` ⇒ 不二次发版）。

## 📝 本轮收工（2026-12-02 · 设置页开关修正 + 表单打磨）

- **设置页两处 bug**（详见 [`.ai/SESSION-2026-12-02.md`](./SESSION-2026-12-02.md) §6）：
  液态玻璃开关在偏好未读出时冒充「已开启」（首帧假开）、在系统不支持模糊时仍可拨动
  （静默降级）⇒ 副标题改四分支、行与开关各补 `enabled = blurSupported`。
  新增 `SettingsCapabilityGateTest` 三条防退化；动态取色（#285 正确样例）未动。
- 表单打磨：身份 18 字段切 4 个语义组（姓名 / 地址 / 联系方式 / 证件与账号），**只加小标题**，
  字段清单 / 顺序 / 索引 / 12dp 间距 / 写路径一概未动（详见 [`.ai/SESSION-2026-12-02.md`](./SESSION-2026-12-02.md)）。
- 银行卡字段微调：有效期月/年并排、CVV 独立行 + Key 图标；类型筹码下方补「创建后不可更改」。
- 新增 `ItemFormLayoutRulesTest` 静态防退化（分组按字段定位 / 12dp 未变 / 提示存在）。
- **未动**：类型枚举（仍 5 种、对齐 Bitwarden `CipherType`）；`VERSION` / `rele` / release notes
  已在发版环节处理（见上方 v0.13.14）。
- 本地 detekt 10 模块全绿；推送后 Android run `46690098307` **success**
  （detekt / 单测硬门禁 / sandbox typecheck / debug APK / preview 全过），docs run `46690098227` **success**。
  CI 曾两轮红（编译 `46693879425` → 修 `liquidGlassDock == true`；flaky `46695364194` → 复跑
  `46696951746` success），详见 SESSION §6 / §7。

## 📝 上轮收工（2026-11-29 · 项目文档清理）

- 根 `README.md`：门禁数 `25 → 31`，补齐附件（新增 / 下载 / 删除、默认折叠、100 MB 预检）、
  安全剪贴板、反馈克制（安静复制 / 附件忙碌态）功能条目。
- `Docs/progress/next-steps.md`：顶部状态推进到 **v0.13.13**、门禁数 31；
  历史真机验收整段标注「只读留痕、非待办真源」；`current-status.md` 归档条目收敛为已完成。
- `.ai/MEMORY.md`：接力顺序校正（补 `8.13` 指针 + 正文导航），正文长期判据不动。
- `Docs/README.md`：§3 速查表补 `8.13` 指针。
- **只改文档**，未动生产代码 / `VERSION` / `rele`；当前状态真源仍是下方「🎉 最新正式版 v0.13.13」。
- 本地门禁：md links / issues index / no-fix register 及三条自测全绿；
  推送后 `AI docs consistency` run `46400308791` **success**（13s，6 步全过）。

> 🗺 **找"东西在哪 / 该信哪份文档"** → [`conventions/8.10-架构与目录地图.md`](./conventions/8.10-架构与目录地图.md)
> （模块依赖图 · 三层钥匙图 · 模块/目录/包地图 · **`Docs/` 是设计期蓝图、已滞后于实现**）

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
| `README.md` | 本文件：接力入口（只承载**最新 + 上一轮**状态） | 172 行 / 15.3KB |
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
- `README.md` 顶部（本文件 1~57 行）= 版本/发布/真机欠账**唯一真源**，倒序。别从中间历史块起手。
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