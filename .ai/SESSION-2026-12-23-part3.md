# SESSION 2026-12-23 · 条目标签（KDBX 原生）+ 筛选/搜索方案 A

## 1. 需求与决策

- 用户：在 KeePassXC 上标签用着舒服，希望 Vaultix 也支持；未来 Bitwarden 官方支持后可迁移；
  认可可视化预览里的推荐路径「先 A（修补 + 搜索超集）、目标态 B」并落成代码 + dev 包真机查看。
- 标签格式口径（实码核对 keepexc 源码 / kotpass 0.13.0）：
  - KDBX 原生 `<Entry><Tags>`（kotpass `Entry.tags: List<String>`），**不是** `<String>` 自定义字段；
  - KeePassXC 写 `,`、读 `[,;\t]`；Kotpass 写 `;`、读 `\s*[;,:]\s*`；
  - `ItemTags.normalize` 统一按 `, ; : ，； \t \n` 拆分 → trim → 去空 → 大小写敏感去重 → 字典序
    （`:` 必须拆：kotpass 读侧会按它拆，不拆会造成「存 1 个读回 2 个」）；
  - `VPX_FAVORITE` 收藏字段完全不动，不写进 `<Tags>`。
- Bitwarden 侧：官方 Roadmap「Use tags to organize vault items」In Progress（2026-08 立项，11 月仍在
  next batch），API/字段未公开 ⇒ 本期领域模型预留 `VaultItem.tags`，**不**用自定义字段/备注伪造。

## 2. 改动

### 标签（P1–P3）
- `core/model/.../ItemTags.kt`（新）：规范化 + 输入框草稿消费 `consumeDraft`。
- `core/model/.../VaultItem.kt`：新增 `tags: List<String> = emptyList()`。
- `data/kdbx/.../KdbxItemMapper.kt`：`Entry.toVaultItem` 读 `ItemTags.normalize(this.tags)`。
- `data/kdbx/.../KdbxItemWriter.kt`：`createEntry` 写 `tags`；`updateEntry` 未变更保留原 `tags`。
- `app/.../ui/common/ItemFilter.kt`：自由文本新增标签匹配；新增 `is:favorite` / `has:totp` /
  `has:passkey` / `type:…` / `tag:…` 结构化谓词（AND、忽略大小写、未知冒号词回落文本）+ `toggleToken`。
- `app/.../ui/common/FormValues.kt`：`ItemMeta.tags` + `buildSnapshot` 规范化。
- `app/.../ui/common/ItemFormDialog.kt`：`knownTags` 参数；`TagsEditor`（chip 删除、分隔符/回车提交、
  已有标签候选 ≤5）接入「附加内容」卡。
- `app/.../ui/detail/ItemDetailScreen.kt`：`TagsSection`（FlowRow 换行、空不渲染）放在 Header 后。
- `app/.../ui/items/ItemsScreen.kt`：`NewItemDialogHost` 汇总 `state.items` 的已有标签传表单。

### 筛选/搜索方案 A
- `app/.../ui/items/ItemsViewModel.kt`：解除组织 / 快捷筛选互斥；新增 `clearFilters()`。
- `app/.../ui/items/ItemsScreen.kt`：
  - `filterSummaryOf` 统一回显（快捷筛选 · 组织名）→ 顶栏副标题 + 空态共用（修组织无回显）；
  - `ItemsSearchBar` 改为接 `viewModel`：搜索态显示已选筛选 chip（可清除）+ 5 枚固定建议 chip
    （`FlowRow` 换行，不横滚）；
  - 空态三分：锁定 / 搜索无果 / **当前筛选下没有条目**（带清除按钮），不再误报「还没有保存的密码」；
  - `QuickFilterChips` / `OrganizationFilterChips` 显示条目计数（与筛选谓词同源）；
  - `itemsTitle(vaultName, filterLabel)` 简化，保留 `vaultName = vaultTopBarTitle(state.vault)` 契约。
- `app/.../ui/items/ItemsQuickFilter.kt`：抽出 `matchesQuickFilter`、新增 `countsByQuickFilter` /
  `countsByOrganization`。
- `app/src/main/res/values/strings.xml`：新增 8 条标签/筛选空态/搜索筛选文案；搜索提示补备注与标签。

### 测试
- `ItemTagsTest`（新，7 例）
- `KdbxItemWriterTest`：标签新建/编辑未改/改/清空/与自定义字段 `Tags` 共存（+4 例）
- `ItemFilterTest`：标签文本、`is:`/`has:`/`type:`/`tag:`、AND、未知冒号、toggle（+7 例）
- `FormValuesTest`：tags 规范化 / 切类型保留（+2 例）
- `ItemsQuickFilterTest`：计数与筛选同口径（+2 例）

### 文档
- `Docs/02-统一领域模型.md`、`Docs/05-KDBX存储引擎.md` 映射表补 `tags`；`favorite` 行勘正为 `VPX_FAVORITE`。
- `.ai/PLAN-条目标签-2026-12-23.md`：状态改「阶段 1 已实施」，追加 §11 实施结果与后续（P4/P5/B 目标态）。
- `Docs/progress/next-steps.md`：顶部加本轮状态；B6 Tags 从「不采纳」改为「已重新评估并落地」。
- `.ai/proposals/筛选与搜索合并-多方案预览-2026-12-23.html`：方案预览页（可点场景 + 倾向标记）。

## 3. 验证

| 检查 | 结果 |
|---|---|
| `:core:model:testDebugUnitTest` + `:data:kdbx:testDebugUnitTest` | ✅ 通过（首个用例 `ItemTags` 断言排序写错已改正） |
| `:app:testFullDebugUnitTest` | ✅ 通过 |
| `detekt` | ✅ 无告警 |
| `check_orphan_strings.py` | ✅ 新增字符串无孤儿 |
| `check_compile_smells.py` | ⚠️ 唯一报错为既有误报：`ItemFormLayoutRulesTest.kt` 断言字符串含 `Icons.Filled.Check` |
| `:app:assembleFullDebug` | ✅ `app/build/outputs/apk/full/debug/app-full-debug.apk`（42.8 MB） |
| 真机 | HONOR BKQ-AN00（ADB TLS 设备）`adb install -r` Success；`am start -W` 冷启动 643ms；logcat 无 FATAL |

## 4. 待办 / 风险

- 未提交、未发版：工作区同时含 2026-12-23 早些时候的依赖升级改动（gradle/okhttp/retrofit 等），
  提交时按主题分开。
- 真机未逐项人工点验：待用户确认——KDBX 条目打标签后 KeePassXC 读回；表单补全/删除；搜索建议；
  筛选 + 搜索叠加与空态。
- P4 标签筛选面板（顶栏面板内「已选 chips + 选择标签…」→ `ModalBottomSheet` 内 `FlowRow` 换行选择）
  未做；`tag:` 建议暂未入搜索建议行。
- KDBX→Bitwarden 转换的标签丢失尚未在 `ConversionStats`/预览文案登记（计划 §4.3，待补）。
- Bitwarden 官方 tags 上线后接 `CipherMapper`（P5）；下一阶段目标态 B（统一 `ItemQuery`）待拍板。


## 5. 合并 GitHub 上游 + 真机反馈修复（同日 20:05–20:12）

- `git fetch` 后核对：本地 `main` 落后 `origin/main` 35 个提交、本地 `rele` 落后 `origin/rele` 33 个（均 0 领先）。
  上游包含 v0.14.2、设置页隐私三行下沉「锁与安全」、导出选择器/表单组件统一、库统计卡片、A1–A5、
  快捷筛选补齐 WiFi/条码、加号面板/身份表单折叠、顶栏玻璃化等。
- 处理：stash 本地未提交改动（含依赖升级 + 本会话标签/筛选）→ `merge --ff-only origin/main` →
  `git branch -f rele origin/rele` → `stash pop`。冲突 3 个文件（`Docs/progress/next-steps.md`、
  `ItemsQuickFilter.kt`、`ItemsScreen.kt`）全部按「保留上游新增 + 保留本地改动」解决；
  `ItemsQuickFilter` 补 Wifi/Barcode 分支进 `matchesQuickFilter`。其余 4 个重叠文件自动合并成功。
- 当天纪要重命名 `.ai/SESSION-2026-12-23-part3.md`（上游已有 part1/part2）。
- 合并后 `:core:model` / `:data:kdbx` / `:app` 单测 + detekt 通过。
- 真机反馈（截图：「标签」输入框有占位文案、无候选、逗号/回车无效）：
  ① 根因一：详情页编辑只传 `knownTags = item.tags`，无标签条目永远没候选；
  ② 根因二：部分中文键盘逗号先消耗候选、↵ 不触发 `ImeAction.Done`，且无显式添加按钮。
  修复：
  - `ItemDetailViewModel.knownTags`（`observeItems` 汇总全库标签）→ `ItemDetailScreen` 传表单；
  - `TagsEditor` 已有标签**常显**（空输入也给前 8 条，可点选添加；有草稿按包含过滤）；
  - `OutlinedTextField` 右侧加显式 `+` 添加按钮（`item_tag_add`）+ 「已有标签，点选添加」提示（`item_tag_existing_hint`）。
- 回归：`:app:testFullDebugUnitTest` + `detekt` 通过；`assembleFullDebug`（41.1 MB）→ ADB `install -r` Success；
  `am start -W` 冷启动 929ms、无 FATAL。

## 6. 真机第二轮反馈（20:20–20:35）：新标签不显示 / 没上传 + KDBX 保存慢

### 6.1 根因（上传端）
- **`KdbxEncoder.contentFingerprint` 漏了 `item.tags`**（#190 字段覆盖表也没这项）：
  同步冲突对账 `adoptBaselineIfMatches` 只比指纹 ⇒ 「远端原版」与「本机只改了标签」指纹相同
  ⇒ 判成内容一致、标 `IN_SYNC`、**跳过上传** → 手机添加的标签永远到不了云端 / KeePassXC，
  而界面提示已同步。（KDBX 编码本身没问题：真实 encode→decode 测试可读回标签。）
- `KdbxRoundTrip.verifyEncoded` 的 `diffFields` 只比 `<String>` 字段与 CustomData，不比 `Entry.tags`；
  标签在往返中丢了也会被判「安全可写」。
- 顺带确认设计：下载端正常、上传端更敏感 —— 上传一次性指纹误判即静默丢改动，下载有重试与内容对账兜底。

### 6.2 修复
- `KdbxEncoder.contentFingerprint` 增加 `fingerprintTags`（数量 + 逐项 `update` 域分隔，无拼接碰撞）；
  覆盖表 `KdbxFingerprintCoverageTest` 增 `"tags"` 变异用例。
- `KdbxRoundTrip.diffFields` 增加标签归一化集合比对（不一致即 `RoundTripFailed` 拒落盘）。
- `KdbxItemWriterTest` 新增「标签经真实 `KdbxEncoder.encode` → `KeePassDatabase.decode` 落盘后仍保留 +
  往返自检通过」用例（此前只测内存库，未验 encode/decode）。
- 修复后 `:data:kdbx:testDebugUnitTest`、`:app:testFullDebugUnitTest`、`detekt` 全绿。

### 6.3 表单标签输入 / 候选（第一轮修复的补强）
- 输入框 **不再在 `onValueChange` 里改写 value**（中文 IME 组合态会被吞候选/分隔符）；原始草稿原样保留，
  点右侧「+」/ 键盘完成 / 失焦 / 保存时统一用 `ItemTags.normalize` 拆分。
- 草稿提升到 `ItemFormDialog`（`TagEditorState`，独立 helper 守住 `LongMethod ≤150`）：
  **未提交草稿也进保存快照** ⇒ 打完字直接点保存不丢；`itemMetaOf` 将 `tags + tagDraft` 一起规范化。
- 失焦（`onFocusChanged`）自动提交草稿；右侧显式「+」按钮保留。
- 已有标签**多了可折叠**：默认最多 8 枚，标题「已有标签（N），点选添加」，超出显示「展开全部 / 收起」；
  拆 `TagSuggestions` 组件并压回 `CyclomaticComplexMethod ≤14`。
- 详情页编辑的 `knownTags` 已改为 `ItemDetailViewModel.knownTags`（全库汇总），新建来自 `state.items`。

### 6.4 KDBX 保存慢的现状说明（未改安全网）
- 一次保存链路：`mutateLocked` 提交会话（UI 读流随即刷新）→ 整库重编码（KDF 级）→
  `persist` 落脏缓存 → `verifyWrite` 解码往返自检 → 入列自动上传；上传阶段 `Kdbx.saveVia`
  还会再编码一次（当前未复用已编码字节）+ 网络写入。低配机上体感数秒属该链路成本。
- 本轮未移除往返自检/条件写等安全闸；**后续优化方向**：上传复用 `persist` 产出的字节
  （避免上传阶段第二次整库编码）、在不削弱安全网前提下把保存反馈再提前。

### 6.5 验证
- `:data:kdbx:testDebugUnitTest` / `:app:testFullDebugUnitTest` / `detekt` 全绿。
- `assembleFullDebug` 成功（APK 42.9 MB）→ HONOR BKQ-AN00 `adb install -r` Success（20:33 更新）。

### 6.6 真机验收（用户回传）
- 用户确认：**标签能够正常同步了，电脑端和手机端都可以了** ⇒ 指纹 + 往返自检 + 输入草稿修复闭环通过。

## 7. 三项优化（同日 20:35–20:48）

1. **上传复用已编码字节（提速）**：`KdbxFileSource.pendingLocalBytes()`（默认 null；`CachedKdbxFileSource` 仅当
   `pendingLocalEdits=true` 返回脏缓存字节）→ `KdbxSyncOrchestrator` 上传分支把
   `encodedBytes = source.pendingLocalBytes()` 传给 `Kdbx.saveVia`，免掉上传前第二次整库编码（KDF 级）。
   若缓存字节已落后当前会话，`saveVia` 自检失败时**回退现编码**（不会推旧内容也不会误报损坏）。
   新增 `CachedKdbxFileSourceTest` 2 例（脏才返回 / 无缓存 null）。
2. **标签筛选面板（Phase 4）**：`UiState.tagFilter` + `setTagFilter`（并入 clearFilters / visibleItems AND）；
   `applyTagFilter` / `tagFilterOptions` 纯函数（按次数降序→名称）；顶栏筛选面板多一行入口 chip
   （`TagFilterChips`，已选显示 `#标签`）；点开 `TagFilterSheet`（ModalBottomSheet + 搜索框 + `FlowRow` 换行
   FilterChip + 不限标签）；`rememberQuickFilterRowInset` 增加 `tagRow`（高度契约同步）；顶栏副标题 / 空态 /
   搜索态摘要都回显 `#标签`；新增 `Renderer` 需要的 6 条文案与 3 条测试。
3. **KDBX→Bitwarden 标签丢失登记**：`ConversionStats.tagLossCount`（默认 0，EMPTY 同步）；
   `VaultConverterRepositoryImpl` KDBX→JSON 统计带标签条目数；`ConversionScreen` 预览卡红色提示
   `conversion_preview_tags_lost`。

验证：`detekt`、`:app:testFullDebugUnitTest`、`:data:repository:testDebugUnitTest`、`:data:kdbx:testDebugUnitTest`
全绿；`assembleFullDebug` 成功（42.9 MB）→ 20:47 `adb install -r` Success（HONOR BKQ-AN00）。

## 8. 下载侧提速 + 上传/下载协同（同日 21:00）

- **下载去重 stat**：`CachedKdbxFileSource.readRemoteCurrentWithToken(knownVersion)`（内部入口，**不改
  `KdbxFileSource` 公共签名**，避免破坏 mock/外部实现）。`KdbxCloudSyncCoordinator.resolveUsingRemote`
  把刚取的 `remoteToken` 传入；`KdbxSyncOrchestrator.adoptRemoteIfSameContent` 把 `remoteNow` 传入；
  干净缓存且令牌一致时直接短路返回（0 次 stat、0 次重新下载）。
- **下载去重写盘**：协调器最后写缓存前检查 `isCacheAlreadyRemote`（无脏标记 + 令牌一致 + 字节一致）
  ⇒ 跳过整库二次 `fileCache.save`。
- 新增 `CachedKdbxFileSourceTest` 2 例（已知令牌跳过 stat；无缓存已知令牌直接下载）。
- 修复既有竞态导致的 `CloudAccountsCrashGuardTest` 失败：`AddCloudVaultViewModel.launchGuarded`
  把 `loadingAccounts=false` 与 `error` 合并为一次 `_state.update`（不再暴露中间态）。
- 全量 `detekt` + `:app:testFullDebugUnitTest` + `:data:repository` + `:data:kdbx` 通过；
  `assembleFullDebug` 成功（21:09，42.9 MB）。⚠️ 真机无线 ADB 掉线（`adb devices` 空），本轮 APK 暂未安装。
- 调研对照：Keepass2Android（v1.15-pre0 起内部缓存副本读写 + 后台同步/冲突合并）、KeePassXC（无内置云同步、
  整库 KDBX 加密，靠保存延迟/文件系统同步）、Strongbox（CloudKit 低层 API 立即确认 + 缩小库体积/压缩）、
  Bitwarden/1Password（条目级加密同步）。OneDrive 主因是每次元数据/整库往返延迟；后续候选：
  上传用条件写省 pre-stat、写后校验用服务端内容哈希（需确认 Graph 返回 `file.hashes` 与 quickXor 合规性）、
  保存防抖合并编辑、进一步减小库体积。

- 21:1x ADB 恢复后已安装 21:09 包（42.9 MB）Success；冷启动 TotalTime=675ms，无 FATAL。

## 9. 新建库 / 切换库 / 退出库排查修复（同日 22:00–22:20）

用户要求检查项目 UI/交互中「切换库、退出库、新建库」的观感与卡顿/不动问题。排查结论与修复：

- **主线程耗时（卡顿/像点了没反应）**
  - `AddVaultViewModel.submit` / `submitCode`：Bitwarden `addBitwardenVault` 内含 KDF（PBKDF2/Argon2）与网络登录，原先在 `viewModelScope`（Main）执行 ⇒ 包 `withContext(Dispatchers.IO)`。
  - `AddKdbxViewModel.createVault` / `submit`：`KdbxCreateRepository.createVault` 含 `Kdbx.createVault`（KDF + SAF 写文件）+ 行登记，原在 Main ⇒ 切 IO；`addKdbxVault` 同切 IO。
  - `AddCloudVaultViewModel.submit` / `listInto`：入库与 `listChildren()` 切 IO（对齐 #289 的统一入口不改 dispatcher、调用点自己下 IO）。
  - `VaultActionsController.run`：锁定/同步/退出/移除整体切 IO，并加 `_busyVaultId != null` 拒绝并发（原先单字段忙碌态会被连点覆盖）。
  - `VaultListViewModel.removeVault`：`removeVault` 切 IO。
  - 注：`UnlockViewModel` 与 `KdbxSyncRepositoryImpl` 原本已自带 `withContext(IO)`，无需改动。
- **切库状态机**：`rememberSwitchingVault` 原先 `LaunchedEffect` 捕获旧 `vaults`，若 240ms 前置动画期间目标库消失，`onOpen` 不调用而 `switching` 永远非空 ⇒ 之后所有卡片点击被 `startVaultSwitch` 忽略。改用 `rememberUpdatedState` 取最新 `vaults`/`onOpen`，目标不存在时复位为 `null`。
- **导航返回栈叠加**：`VaultixApp` 中主壳「切换密码库」、解锁入口「换一个库」、库列表点击已解锁库进主壳三处均用 `navigate` 压栈（会在返回栈叠出多份主壳/库列表）⇒ 统一改 `navigateToRoot(...)`，与既有注释「切库清栈」语义一致。
- **观感**：`AddCloudVaultScreen` 账号列表与网盘文件列表原为裸 `ListItem`，包进 `surfaceContainerLow` + `VaultixCorner.Panel` 卡片，行间加内缩 `ListRowDivider()`；`ListItem` 容器色显式 `Transparent`。
- **验证**：`detekt`、`:app:testFullDebugUnitTest`、`:data:repository:testDebugUnitTest`、`:data:kdbx:testDebugUnitTest` 全绿；`assembleFullDebug` 成功后真机 HONOR BKQ-AN00 `adb install -r` Success。

## 10. 编译器告警排查与清理（同日收尾）

- **结论**：当前改动与全仓均无编译错误；IDE 诊断（`ReadLints`）对改动文件与 `ui` 目录 0 条；`detekt` 0 违规。
- **必须修（已修）**
  - `Icons.Filled.Label` 在 Compose 新版本弃用（建议 AutoMirrored）：`ItemFormDialog.kt` 2 处、`ItemDetailScreen.kt` 1 处、`ItemsScreen.kt` 1 处 → 改 `Icons.AutoMirrored.Filled.Label` + 对应 import。
  - `ItemsScreen.kt:1634`「Condition is always true」：`glassMenu` 已包含 `glassHost != null`，条件里的 `&& host != null` 冗余 → 简化为 `if (glassMenu)`。
- **不属于必须修（既有风格告警，未动）**
  - 大量 `Unused return value of 'runCatching'` / `getOrElse` / `getOrThrow`：多为刻意吞掉结果的清理/兜底调用；只是 Kotlin 2.5 告警，不影响编译产物与运行。
  - `ResponseBody` 非空类型上的多余 `?.`、`getOrPut` 返回值未用等：同上，属历史代码噪声，逐个改动风险大于收益。
- **编译速度观察**：`gradle.properties` 已有 `org.gradle.configuration-cache=true`、`caching=true`、`parallel=true`、`org.gradle.tooling.parallel=true`、Gradle/Kotlin daemon 各 4g；未发现拖慢编译的配置错误。本轮 `--rerun-tasks` 强制重编（core→data→app）约 163s；增量 `compileFullDebugKotlin` 约 41s、`assembleFullDebug` 约 38s。主要成本来自超大 Compose 文件（`ItemsScreen.kt` ~3620 行、`ItemDetailScreen.kt` ~2616 行、`ItemFormDialog.kt` ~2538 行），如需进一步降编译时间应做拆分重构，而非改构建参数。

## 11. 依赖升级与本机环境记录（整合自 `.workbuddy/memory/2026-12-23.md`）

- 本机已具备完整编译能力（Android Studio + Gradle wrapper 9.8.2 + JDK），`./gradlew.bat detekt` / `:app:testFullDebugUnitTest` / `:app:assembleFullDebug` 均可本地执行并验证。
- 当日依赖升级（工作区未提交）：AGP 9.5.3、lifecycle 2.11.1、activity-compose 1.13.1、kotlinx-datetime 0.9.0、okio 3.19.0、MSAL 8.7.1、opentelemetry 1.69.1、CameraX 1.7.0、ZXing 3.6.0、bcprov 1.87、mockk 1.14.13、org.json 20261313、androidx.test.ext:junit 1.3.0、espresso-core 3.7.0、Hilt 2.61。
- 刻意不升：Compose BOM 2026.06.01 / material3 1.5.0-alpha16 / markdownRenderer 0.45.0（三方绑定，跨 minor 会触发 #239）、OkHttp 4→5、Retrofit 2→3（major）、各预览版。
- 升级后三关（`detekt` / 测试 / `assembleFullDebug`）与后续标签/筛选/卡顿修复验证均通过。


## 12. Bitwarden 同步提速第一批（2026-12-23 晚）

- **下载增量落库**：`BitwardenSyncService.persistCiphers` 改为按 id 比对本地现有行（全字段含 `encryptedPayload`），只对新增/变化条目 `upsertAll`，未变条目不写库、不触发 Room Flow 全量失效；`pendingIds` 保护（#91）保持不变。
- **轻量 DAO 查询**：`CipherDao.countAllByVault` / `listIdsByVault`、`PendingOpDao.listCipherIdsByVault`；`checkProtection` 不再读整库密文只取计数，`computeRemovableCipherIds` 只取 id 且每轮同步只算一次并复用给删除确认与 prune；`pendingOpDao.listByVault` 调用减少。
- **API 实例缓存**：`BitwardenApiFactory.identity/vault` 按 server 缓存 Retrofit API 实例（原来一次同步会重复 build 多次）。
- **未做的项**：原计划“推送成功后跳过 revision 预检”经核对不可安全落地——`/sync` 响应不携带 vault revision，跳过 `accounts/revision-date` 会导致写回旧基线（下次重复拉整库）或写回新基线却缺并发变更；保留现有先 revision 预检再 `/sync` 的正确顺序。
- 新增 `BitwardenSyncIncrementalPersistTest`（未变不重写 / 变化只写变化项 / 待推送条目整条跳过）；`:data:bitwarden:testDebugUnitTest`、`detekt` 全绿。

## 13. 设置页外观项收口为「外观设计」二级页（2026-12-23 晚）

- 用户反馈首页「外观与自定义」6 行平铺冗余、希望归纳为同一个外观设计。
- 新增 `AppearanceScreen` + `AppearanceRoute`：三段「主题（主题模式/主题色/动态取色）· 背景与材质（纯黑背景/液态玻璃）· 条目列表（条目显示）」；对话框与显示选项宿主随之迁入（`DisplayOptionsSheet` 与密码页仍是同一偏好/同一弹层）。
- `SettingsScreen` 首页该组只留一行「外观设计」入口（动态能力门控成对保留在 AppearanceScreen）；`VaultixApp` 两个设置入口 + `MainShellScreen` 接线均显式传入 `onOpenAppearance`。
- 同步更新 `SettingsCapabilityGateTest`（扫描两个文件）与 `ThemeDefaultRulesTest`（DisplaySection 改扫 AppearanceScreen）；设置/主题相关单测与 `detekt` 通过。
- 密码条目/分组借鉴 Monica 的评估见 `.ai/EVAL`/答复：当前条目卡片已具备图标、标题、副标题、能力胶囊；可借鉴的是 Monica 的「同站点/同首行备注堆叠成组卡（折叠层叠 + 展开）」与智能分组键，不照搬其阴影/elevation 与共享元素转场。


## 14. 密码条目分组增强 + 折叠堆叠组卡 + 外观方案（2026-12-23 晚）

- **智能分组** `ItemsGroupMode.Smart("smart")`：站点 / 应用键优先，无站点键时按标题（trim 后不区分大小写）归组；与 Site 同阈值（≥2 条才开组，其余并入尾部「未分组」）。不采用「按备注首行」归组（备注受遮罩偏好保护，直接当组头会绕过遮罩）。
- **网站归并口径** `ItemsSiteMatchMode`：宽松（默认，eTLD+1 基域，沿用 #278）与严格（仅同域名，去协议/大小写/`www.`）；口径随 `items_group_mode` 键以 `_strict` 后缀持久化（`site_strict` / `smart_strict`），不新增 `VaultixPreferences` 函数，避免撞 `TooManyFunctions ≤40`。
- **折叠堆叠组卡**：`ItemsScreen.CollapsedGroupStack` —— 折叠分组改为两层错位卡沿 + 一张 `EntryCard`（组标题 / `N 条 · 前两条标题` / 展开），展开态仍保持 #285 无背景 `GroupHeader` + 平铺条目；`ItemsRowStyleTest`、`ItemsGroupingSiteTest` 全部通过。
- **显示选项弹层**：分组方式下新增智能分组；选中 Site/Smart 时显示「网站归并方式」两档；`ItemsViewModel` / `SettingsViewModel` / `AppearanceScreen` 接线完成。
- **外观优化方案**：`.ai/proposals/密码条目与分组外观方案-2026-12-23.html`（浅色/深色/纯黑可切换预览）——主推「保险库索引卡」：类型色脊线 + 统一图标台 + 纸叠组卡 + 展开组细导轨；备选极简档案；明确不照搬 Monica 阴影/共享元素转场，逐阶段落地。
- 验证：`:app:testFullDebugUnitTest --tests ui.items.* / ui.settings.*`、`detekt` 通过；`assembleFullDebug` 成功并真机覆盖安装 Success。


## 15. flyingrtx 借鉴落地：组卡切口/按压、多选附件进度、显示选项反馈（2026-12-23 晚）

- 参考 flyingrtx 组件目录（34 个），选定低风险三批落地，不引入 WebGL/逐行动画/阴影：
  1. **折叠组卡** `CollapsedGroupStack`：顶部左侧文件夹切口标签 + 两层错位卡沿；按压经 `EntryCard` 可选 `interactionSource` 驱动 120ms 缩放到 0.985（只对组卡，非列表行）。
  2. **多选附件进度列表**：附件选择改 `OpenMultipleDocuments`，`ItemDetailViewModel.addAttachments` 逐文件串行上传并在 `attachmentUploads` 暴露 Pending/Running/Done/Failed（一次多选合计上限 100MB，与单文件上限一致，读取在 IO 且按 SIZE 前置拦截）；`AttachmentUploadTaskRow` 逐行显示状态，下拉/删除仍用既有布尔门禁。
  3. **显示选项反馈**：`DisplayOptionsSheet.OptionRow` 选中行 `secondaryContainer` 淡底、按压 `surfaceContainerHigh` 底、选中对勾 140ms 缩放淡入；无障碍 Role/selected 保留。
- 验证：`:app:compileFullDebugKotlin`、`ui.items.*` / `ui.settings.*` / `UiMomentsBorrowRulesTest`、`detekt` 全绿；`assembleFullDebug` 成功并真机覆盖安装 Success。


## 16. 自动填充注册保存补齐 + 无匹配新建提示 + 通行密钥登录精简（2026-12-23 晚）

- **注册页保存漏字段修复**：
  - `AutofillSaveMatcher` 增加 `SAVE_USERNAME_HINTS`（USERNAME > EMAIL_ADDRESS > PHONE_NUMBER）与 `SAVE_PASSWORD_HINTS`（NEW_PASSWORD > PASSWORD）及纯函数 `pickSaveValue`；
  - `VaultixAutofillService.handleSaveRequest` 用同一优先级取值（原只认 USERNAME/PASSWORD，注册页 emailAddress/newPassword 会被存成空）；
  - `AutofillSaveInfo.build` 的 requiredIds 改为按同一优先级取可见账号/密码字段，邮箱场景附带 `SAVE_DATA_TYPE_EMAIL_ADDRESS`；
  - 保存界面账号栏解除只读，可补全/修改；空白时显示补全提示；`saveNew`/`updateExisting` 使用编辑后的账号。
- **无匹配提示**：文案改为「没有匹配的登录条目」+ 引导先去 Vaultix 新建；`AutofillActivity` 区分 MODE_SEARCH 按钮文案「打开 Vaultix 新建 / 搜索」，且 MODE_SEARCH 打开 MainActivity 时不再带 `EXTRA_MAIN_UNLOCK_EXIT`（修复已解锁时点击立刻 finish 的闪退式无效），正常打开主界面。
- **通行密钥登录精简**：移除 `PasskeyGetActivity` 自绘的 `PasskeyAuthSheet` 全屏确认卡，系统凭据面板选中条目即授权：
  - 未预验证 → 直接弹系统 `BiometricPrompt`（标题/副标题已说明「使用通行密钥登录 / 验证以使用 X 的通行密钥登录」）→ 签名；
  - 已预验证（解锁流程刚完成 UV）→ 直接签名，不再多一次确认卡/生物识别。
  - `passkey_auth_subtitle` 补「登录」；移除不再使用的 `passkey_auth_message/confirm` 文案。
- **未改的对齐说明**：不挂 Android 15 `BiometricPromptData`（HyperOS/MagicOS 风险 + 无 Keystore cipher，见 `CredentialProviderEntryBuilder` 注释）；Passkey 创建仍保留库/条目选择卡（多库与绑定条目必需）；保存仍只写登录核心字段（账号/密码/来源 URL / App URI / 标题），不抓 TOTP/自定义字段。
- 验证：`AutofillSaveMatcherTest` 新增账号/新密码优先级用例；`:app:testFullDebugUnitTest --tests io.vaultix.vaultix.autofill.* / passkey.*`、`detekt` 通过；`assembleFullDebug` 成功并真机安装。


## 17. 密码条目详情页高级感优化（2026-12-23 深夜）

- 依据用户真机截图（登录条目 / 多网址+标签+2FA+通行密钥条目）做一轮纯视觉升级，不改数据与交互语义：
  - **头部**：头像 56dp→64dp 并加 4dp tonal 光环；用户名升为 `titleLarge` SemiBold 作为唯一焦点；摘要移到用户名下方；能力图标（TOTP/通行密钥）收进一枚 tonal 胶囊，与类型徽标/同步指示器同一行。
  - **分区节奏**：`SectionTitle` 增加顶部 4dp 呼吸位 + Medium 字重；`DetailSections` 分区间距 12dp→16dp；卡片描边 0.5dp→0.75dp 提升 OLED 下轮廓。
  - **标签区**：卡片内边距收紧，chip 改 `secondaryContainer` 轻量圆角标记（不再大灰胶囊撑高整张卡）。
  - **2FA / 通行密钥提示卡**：统一 40dp tonal 图标台（`DetailIconPlate`）；2FA 行标题改「动态验证码」，眼睛改 `FilledTonalIconButton`，显示的验证码放进 tonal 圆角容器。
- 验证：`:app:compileFullDebugKotlin`、`ui.detail.*` / `UiMomentsBorrowRulesTest` / `ItemsRowStyleTest`、`detekt` 通过；`assembleFullDebug` 成功并真机覆盖安装。


## 18. 详情页切换方案 B「月台票券 HERO」+ 长用户名完整性（2026-12-23）

- 用户选定方案 B 并追问超长用户名展示；实现：
  - `DetailHeader` 改为 hero 卡：`surfaceContainerLow` + 主色容器 55% 透明渐变 + 静态装饰圆（`drawBehind`，无模糊/动画）；头像 64dp + 4dp 外环；类型徽标/能力胶囊/同步指示器保留在 hero 内；底部 `复制账号`（OutlinedButton）/`复制密码`（Button）复用既有 copy 语义。
  - 长用户名：默认 `HERO_USERNAME_MAX_LINES = 2` 两行 Ellipsis，`onTextLayout.hasVisualOverflow` 实测溢出后才显示 `展开完整用户名 / 收起用户名`（展开不限行数），折叠态按 `rememberSaveable(item.id, item.username)` 重置；登录信息字段行用户名也允许 2 行。快捷复制始终作用于完整值，视觉截断不丢信息。
  - 拆分 `HeroAvatar / HeroUsername / HeroMetaRow / HeroQuickActions / HeroActionLabel` 控制 detekt 复杂度与行数；渐变/圆参数均提常量。
  - 新增文案：`detail_action_copy_username` / `detail_action_copy_password` / `detail_username_expand` / `detail_username_collapse`。
- 验证：`ui.detail.*` / `UiMomentsBorrowRulesTest`、`detekt` 通过；`assembleFullDebug` 成功并真机安装。

## 19. 详情 HERO 纹样替换：不规则有机色块 → 票根防伪弧纹（2026-12-23）

- 用户先反馈头像黑边（已移除 4dp 外环）并把半圆改为不规则有机色块 + 波浪，随后反馈「不规则有机形状不好看」。
- 最终方案：删除 blob / wave 路径与全部控制点常量，新增 `DrawScope.drawHeroTicketGuilloche` —— 以卡片右上角为圆心的三道同心 1dp 圆弧（半径 0.30 / 0.46 / 0.62 × 宽，90° 起扫 90°），`drawArc` 纯静态直绘；浅/深色只切换透明度数组（light 0.14 / 0.09 / 0.05，dark 0.20 / 0.12 / 0.07），不换资源、不做动画 / 模糊 / 位图，不增加显存或帧耗。

## 20. 验证码页「码牌」视觉 + 逐秒开销优化（2026-12-23）

- **视觉**：
  - 统一进度条改自绘 8dp 细胶囊（`drawBehind` 轨道 + 填充，去掉 M3 厚条与末端圆点），秒数 `labelLarge` + `tnum` 等宽数字；尾部「通行密钥」按钮改 `FilledTonalIconButton`（与详情页 2FA 眼睛一致）；
  - 大码加「码牌」：`Surface(surfaceContainerHigh, RoundedCornerShape(Spacing.md))` + 34sp 等宽 ExtraBold，临期换 `errorContainer@0.22` 底 + `error` 字；Next 预览改小 tonal 胶囊块（labelSmall + labelMedium SemiBold）。
- **省电 / 降开销**：
  - `TotpCodesScreen` 不再 `by` 拆箱读取 `nowSeconds`，改持有 `MutableLongState` 以 `State<Long>` 下传（`TotpBody` / `TotpRow` / `TotpPageProgress`）；秒针只重组读 `.value` 的 `TotpPageProgress`，不再每秒重组 Scaffold / 顶栏 / 弹层 / 列表定义；
  - `TotpRow` 改 `derivedStateOf` 派生 `step`（按 `totpStepSeconds`：mOTP 10s / 其它 period 兜底 30s）与 `isExpiring`，`remember(config, step)` 每周期只算一次当前码 + 一次下一码（原每秒 2 次 HMAC），HOTP 恒 step=0 不再随秒重组；
  - 进度补间 `SMOOTH_ANIM_MS` 1000→320ms，且 `rememberSmoothProgress` 返回 `State<Float>` 在 `drawBehind` 读值 → 补间帧只重绘小条、不重组；每秒逐帧重绘时长降至约 1/3；
  - 保留既有 `repeatOnLifecycle(STARTED)` 后台停表。
- 验证：`detekt`、`:app:compileFullDebugKotlin`、`ui.totp.*` / `ui.detail.*` / `UiMomentsBorrowRulesTest` / `ItemsRowStyleTest` 通过；`assembleFullDebug` 成功并真机安装（HONOR BKQ-AN00），冷启动无崩溃。

## 21. 三项体验修正：HERO 点阵防伪纹 / 设置转场去横滑 / 库统计卡重做（2026-12-23）

- **HERO 纹样（四改，用户选点阵）**：`drawHeroTicketGuilloche`（三道同心弧）→ `drawHeroTicketDotMatrix`：
  - 从右上角向左下铺开的错位网点（奇数行左移半格），透明度与点径按「距右上角越近越实」用 `fadeX * fadeY` 淡出；
  - 覆盖宽 50% / 高 86%，点距 13dp、最大半径 1.35dp，淡出系数 ≤0.06 不画；浅/深最高 alpha 0.18 / 0.28；
  - 纯静态 `drawCircle` 直绘，无动画/模糊/位图；删除弧纹常量与 `Size`/`Stroke` import。
- **设置二级页转场（v4：去掉横向滑动）**：用户反馈点设置项「闪一下然后像往右边滑，浅色下尤其难受」。
  - `SettingsTransitions.kt` 不再用 `slideIntoContainer/slideOutOfContainer`（v3 Shared Axis X 的整屏横向位移在浅色底上暴露成错位闪烁）；四个入口全部改为复用 `tabSwitchEnter()` / `tabSwitchExit()`（140ms、进出等长、起步 alpha 0.95、零位移，抗闪烁参数单点维护在 `TabTransitions.kt`）；
  - `SettingsTransitionRulesTest` 规则 4 改成防回归：必须复用 `tabSwitchEnter/tabSwitchExit`，禁止出现任何 `slide*` 或本文件自写 `fadeIn/fadeOut` 字面量。
- **库统计卡片二版（总览 + 类型分布）**：用户反馈 2×2 指标块「很呆板、不够高级」。
  - 上半：左侧 `headlineLarge` 条目总数锚点 + 「条目」小标签；右侧三行次级指标 `VaultStatLine`（Timer=验证码 primary / Key=通行密钥 tertiary / Folder=文件夹 onSurfaceVariant，定宽 52dp 标签 + 右对齐数字），不再用四个等大方盒；
  - 中部 `HorizontalDivider`；下半 `VaultStatsDistribution`：类型分布标题 + 10dp 分段胶囊条（段色取 `paletteFor(FormTypeChoice.Real(type)).content`，`Row` 权重比例 + 2dp 段间隔 + 轨道 `surfaceContainerHighest`）+ `FlowRow` 图例（色点 + 类型 数量）；
  - 新增字符串 `vault_stats_breakdown_title`（类型分布）；旧 `vault_stats_breakdown` 保留未删。
- 验证：`detekt`、`:app:compileFullDebugKotlin`、`SettingsTransitionRulesTest` / `ui.detail.*` / `ui.settings.*` / `UiMomentsBorrowRulesTest` 通过；`assembleFullDebug` 成功并真机覆盖安装（HONOR BKQ-AN00），冷启动无崩溃。
