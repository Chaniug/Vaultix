# 架构审计（上篇）：模块边界、跨层契约与巨石结构（2026-12-30）

> 本报告基于 v0.17.0 正式版发布后的工作区源码实测（静态脚本扫描 + 逐文件人工核实，并纠正了 4 处正则误报后才落笔）。
> 对照仓库：`bitwarden-android`（2026 现行版，KMP 布局，11 个顶层模块）、`keyguard-app`、`KeePassDX`。
> 分篇：上篇讲模块边界与静态结构；下篇（`arch-audit-state-sync-quality-2026-12-30.md`）讲锁/会话状态机、写路径同步、协程生命周期、测试体系与落地路线图。

---

## 一、先立事实：真实代码体量与模块分布（纠正常规直觉）

> 本章回答什么问题：Vaultix 的代码到底堆在哪里？跟 Bitwarden「app 模块占大头」是不是同一个问题？

全仓主代码 **468 个 `.kt` 文件、138,843 行**，另有单测约 5.3 万行。`app` 模块占 70%（97,393 行），乍看像「模块没拆好」，但核对上游真实数据后必须先纠偏：

| 项目 | 顶层模块数 | `app` 模块主代码占比 | 测试代码 : 主代码（行数比） | `app` 内测试 : 主代码 | 仪器测试 `androidTest` |
|---|---|---|---|---|---|
| **Bitwarden**（现行） | **11 个**（`core`/`data`/`network`/`ui`/`app` 等） | **73.2%**（160,425 / 219,122 行） | **118.0%**（25.8 万 : 21.9 万） | **141.4%**（22.7 万 : 16.0 万） | 有完整套件 |
| **Vaultix**（当前） | 10 个（`app` + `domain` + `core/*` + `data/*`） | **70.2%**（97,393 / 138,843 行） | **约 38%**（约 5.3 万 : 13.9 万） | **24.6%**（2.39 万 : 9.74 万） | **0 个 `.kt` 文件** |
| **Keyguard** | 多平台 KMP 分层（`common` / `androidApp` 等） | 按平台入口薄封装 | KMP `commonTest` 为主 | 业务在 `common` 可纯测 | 有专门 `androidTest` 模块 |
| **KeePassDX** | 6 个（`app`/`crypto`/`database`/`icon-pack` 等） | `app` 为主 | 核心算法模块独立测试 | — | 有仪器测试 |

结论一（纠偏）：**`app` 占 70% 不是缺陷，也不是我们和 Bitwarden 拉开差距的地方**——Bitwarden 现行版 `app` 同样占 73.2%，它的 11 个模块与我们的 10 个模块数量相当。真正的差距不在「Gradle 模块切多少块」，而在下面两件事：
1. **同样都在 `app` 模块里，Bitwarden 的 `app` 有 141% 的测试代码覆盖，而我们只有 24.6%**（原因见下篇第四章：逻辑放在了 Composable 巨石与全局 object 里，纯 JVM 测不到）；
2. **`domain` 层过薄、`app` 内混装了非 UI 领域与网络层**：`domain` 只有 **16 个文件、2,340 行（非空非注释仅 839 行）**，几乎全是 Repository 接口；而 `app` 里除了 `ui/`（67,521 行），还装着自动填充领域逻辑 `autofill/`（18,920 行，其中 `autofill/match` 一个包就 11,108 行）、通行密钥 `passkey/`（4,238 行）、OneDrive 网络客户端 `remote/onedrive`（2,500 行，含 1,302 行的 `OneDriveGraphClient.kt`）和锁策略 `security/`（1,802 行）。

各模块测试行比（`src/test` 行数 / `src/main` 行数）对比鲜明：

| 模块 | 主代码行数 | 测试行数 | 测试比 | >800 行文件数 |
|---|---|---|---|---|
| `app` | 97,393 | 23,925 | **24.6%** | **20**（全仓 32 个中的 20 个） |
| `data/repository` | 13,725 | 12,371 | 90.1% | 3 |
| `data/kdbx` | 9,096 | 7,739 | 85.1% | 3 |
| `data/bitwarden` | 5,985 | 4,321 | 72.2% | 2 |
| `core/crypto` | 1,981 | 2,406 | 121.5% | 0 |
| `core/database` | 809 | **0** | **0%** | 0 |
| `domain` | 2,340 | 219 | 9.4% | 1（`VaultRepository.kt` 805 行接口） |

---

## 二、我们的真实优点（这些在同类开源项目里属于上游水平，不要改丢）

> 本章回答什么问题：排查不能只看毛病，哪些地基已经比 Bitwarden/Keyguard 或多数个人项目更严谨？

1. **跨层 import 纪律近乎零违规**：全量扫描 `src/main` 的 import——`domain` 与 `core/model` **零**引用 `data` 实现、零 `app` 引用；`ui` 包**零**直接引用 Room `entity`/`dao`；`data` **零**反向引用 `ui`。`app` 也没有依赖 `core:database`（只依赖 `data:*` 和 `domain`）。多数同体量个人 Android 项目做不到这一点。
2. **数据层纯逻辑测试覆盖扎实**：`data/kdbx`（85%）、`data/repository`（90%）、`core/crypto`（121%）配合 Turbine/MockK/`runTest` 虚拟时钟，全仓已有 **1,052 个 `app` 单测 + 数百个 data 层单测**全绿，还有 33 个 CI 源码锚点/安全脚本门禁。
3. **明确的设计纪律已文化成注释与门禁**：「空有三态（加载/真空/查询无结果）」不猜默认值（`SettingsSwitch` 占位逻辑）、「每个早退分支留状态或日志」、`GlobalScope` **0 处**、公开 `MutableStateFlow` **0 处**（全部 `.asStateFlow()` 收口）、`runBlocking` 主代码仅 3 处真实调用且都在注释明确论证过的同步边界（OkHttp Authenticator 同步回调桥接、Autofill 后台配置 preload）。
4. **KDBX 本地写回咽喉收口得好**：`KdbxItemRepository.serialWrite` 把 8 个写动作统一收口到 `withContext(Dispatchers.IO + NonCancellable)` + `writeGate` 互斥，防止「会话已换、写盘协程被 ViewModel 销毁取消」的三份真相不一致——这个取舍是对的，注释也把代价（点保存后立刻锁库仍会跑完写盘）写清楚了。
5. **正确使用了平台生命周期设施**（这几处曾被怀疑是坑，源码核实后确认作者写对了）：`SmartCopyReceiver` 用 `goAsync()` + `pendingResult.finish()` + `scope.cancel()`；`VaultixAutofillService.onDestroy()` 正确 `scope.cancel()`；`VaultixPreferences.writeScope` 只给唯一一个非 suspend 写口用，其余全部 `suspend` 可等待。
6. **后台策略选择正确**：不设常驻前台服务硬扛 `removeTask`，靠加密信封无感恢复——与 Bitwarden（0 个 `startForeground` 保活）、Keyguard、KeePassDX 完全一致，也跟荣耀 MagicOS `HSM_BG ProcessTrimer` 实测结论自洽。

---

## 三、结构性缺点与缺陷（按严重度排序，每条带源码证据）

> 本章回答什么问题：静态结构里真正不合理、会在演进中持续制造 Bug 的地方在哪里？

### S1（高 · 状态所有权双轨制）核心会话活在 `object` 全局静态对象，与 Hilt 依赖注入并行

- **证据**：`Kdbx` 本身是 `object`（1,545 行），底下还挂着一串 `object` 全局单例存可变状态：
  - `KdbxSessionStore`（`internal object`，`KdbxOpener.kt:60`）：`sessions = ConcurrentHashMap`（61 行）+ `rollbackSnapshots`（91 行）；
  - `KdbxBaseStore`（`internal object`，`KdbxBaseStore.kt:57`）：`fingerprints` map（69 行）；
  - `KdbxTransformKeyCache`（`object`）：`inFlight = ConcurrentHashMap<String, CompletableFuture>`（169 行）；
  - `Kdbx.kt:235`：`private val writeLocks = ConcurrentHashMap<String, Mutex>()` 挂在 `object Kdbx` 上；
  - 另有 `KdbxWalStore`（6 处 map 引用）、`KdbxCustomIconStore`、`AutofillConfigCache`（6 个可变字段）等。
- **为什么这是架构缺陷而不只是风格问题**：这些资源的生命周期本应是「一个解锁会话」，现在却寄生在**与进程同寿、绕开 Hilt 容器**的全局静态对象里。后果已经在仓库里真实发生过三次：
  1. 新增图标存储后 `lock(vaultId)` 不知道该不该清（作者最初注释写「宁可多留一点内存也不要反向索引表」，导致锁单库图标字节残留），后来再补引用计数；
  2. 昨天新增测试直接调 `KdbxSessionStore.closeAll()` 清理会话，绕过了 `Kdbx.lock` 里的 `writeLocks.remove(vaultId)`，**把孤儿写锁留给后跑的 `KdbxMutationTest`** 导致 `writeLockCountForTest() == 0` 断言失败；
  3. 写锁所有权双锁窗口（昨天已评估未修）：`writeLocks` 按 `vaultId` 索引锁，而不是绑定在 `KdbxSession` 实例上校验 `===`——当旧会话被替换关闭、新会话开库时，旧写协程与新写协程仍各拿各的锁。
- **上游对照**：Bitwarden 的会话与缓存（`VaultSdkSource`、token/钥匙存取）全部由 Hilt `@Singleton` 类承载、通过接口注入，`VaultLockManager` 实现也是 `internal class ...Impl` 靠构造器注入。测试每用例 `new` 一个实例即可天然隔离，**不需要在 `tearDown` 里手工背诵一串 `object.clearAll()`**（漏背一个就串状态）。

### S2（高 · 抽象泄漏）类型与接口放错层，跨层规则靠 `when (kind)` 散弹式分支

- **接口位置与实现位置错位**：`KdbxFileSource` 接口定义在 `data/kdbx`，但 OneDrive 实现 `OneDriveKdbxFileSource` 放在 **`app/src/main/.../remote/onedrive/`**（`OneDriveGraphClient` 1,302 行也在 `app`），DI 组装靠 `app/di/KdbxCloudSyncAppModule.kt`。结果是：
  - UI 层被迫直接 import `data.kdbx`：`ui/addvault/AddCloudVaultViewModel.kt:58-59` 直接注入/引用 `KdbxFileSource` 与 `KdbxFileEntry`，`AddCloudVaultScreen.kt:101` 也直接 import `KdbxFileEntry`（绕过了 ViewModel/领域模型边界）；
  - UI 组件直接调用 KDBX 全局单例：`ui/common/SiteIcon.kt:65` `import io.vaultix.data.kdbx.Kdbx`——图标渲染组件跨过 Repository/Domain 直接摸数据库门面。
- **`VaultKind` 类型开关散布（Shotgun Surgery）**：全仓 **23 个 `src/main` 文件**直接引用 `VaultKind.KDBX`（19 个）或 `VaultKind.BITWARDEN`（13 个），**`when (kind)` 类型分派点至少 18 处**，不仅散落在 data 层，还直接写进了 UI 组件：
  - `ui/common/ItemFilter.kt:119,128`（搜索匹配按库类型分支）；
  - `ui/common/ItemTypePolicy.kt:46`、`VaultOriginLabel.kt:57,267`；
  - `ui/items/ItemsScreen.kt:2204,2208`（菜单按库类型分支）、`ui/vaultlist/VaultListScreen.kt:962,1057`、`ImportExportScreen.kt:752`、`ConversionScreen.kt:632`。
- **与 Keyguard 对照**：Keyguard 把后端差异收敛在 `AutofillVault` / profile 多态模型（`AutofillVault.Open` 聚合 `visibleProfiles` 的条目），业务代码处理统一条目模型；Vaultix 的 UI 组件（图标标签、搜索、类型策略、菜单）自己知道「这库是 KDBX 还是 Bitwarden」——将来加第三种库（或改同步行为）要在 23 个文件里找分支改，漏一处就是隐蔽 Bug。

### S3（中-高 · 贫血 domain 与门面膨胀）跨仓储编排在 ViewModel 和巨型 `Impl` 里，`domain` 只有接口壳

- **`domain` 现状**：16 个文件里 14 个是 `*Repository.kt` 接口（`VaultRepository.kt` 一个接口文件 **805 行、约 34 个函数**——所有能力堆在一个接口里：解锁、锁定、同步、导入导出、恢复、保活全在一个契约上）+ 少量小策略类，**没有一个跨仓储的 UseCase/Interactor**，业务用例方法（增删改查库）下沉在接口实现里自己编排。
- **巨型门面/实现**：
  - `object Kdbx`：**1,545 行、35+ 个函数、79 处属性引用**，开锁/锁库/读写/回收站/附件/Passkey/TOTP/基线/合并守卫全在一个单例；
  - `VaultRepositoryImpl`：**1,299 行、19 个构造器依赖**（远高于 detekt `allowedConstructorParameters: 8`——它加了 `@Suppress("LongParameterList")` 放行，detekt 形同虚设），同时管 Bitwarden 云账号和 KDBX 库两条生命线路径（`when(kind)` 在 860、1219 行）；
  - `ItemRepositoryImpl`：943 行、13 个构造依赖，按 `kind` 分流 `kdbxItems` 与 `cipherDao` 两条数据通道（`ItemRepositoryImpl.kt:188` 附近）。
- **后果**：「一个能力全貌」要在接口文件、Impl、domain policy、`object Kdbx`、ViewModel 五个地方来回跳才能看懂（典型如昨天排查「冷启动为什么只开一个库」，答案分散在 `NeverAutoUnlockCoordinator`、`HouseDoorLockRepositoryImpl`、`KdbxRoomPreWarmer`、`ActiveVaultStore` 四处，最后靠改 4 个文件才根治）。

### S4（中 · detekt 门禁盲区）注释以为有「单文件 ≤1200 行」硬门禁，实际根本没生效

- **配置铁证**（`config/detekt/detekt.yml:12-15`）：
  ```yaml
  LargeClass:
    active: true
    # Docs/16：单文件 ≤1200（硬）；类行数取同值
    allowedLines: 1200
  ```
  detekt 的 `LargeClass` **只统计单个 `class`/`object` 的类体行数，不统计文件总行数**；真正能管文件行数的 `MaxLines` 规则**未启用**。注释作者以为设了「单文件 ≤1200」，实际上文件行数没有任何上限！
- `TooManyFunctions`（`config/detekt/detekt.yml:28`）`allowedFunctionsPerFile: 60`——单文件只要 ≤60 个函数就放行，不管文件多少行。
- **直接产物**：
  - `ItemsScreen.kt`：**3,779 行、57 个顶层函数**（57 < 60 放行），一个入口 Composable 之外包含 57 个内部组件、分组函数 `rememberGroupedItems`（1245 行）、筛选摘要文本 `filterSummaryText`（1072 行）与大量菜单/导航组装代码；
  - `ItemDetailScreen.kt`：**3,025 行**；`ItemFormDialog.kt`：**2,529 行**，把 `formValuesOf`（表单初始值映射）、`itemMetaOf`（条目元数据转换）、`customFieldOf`（字段编解码）、`fallbackFormType`（类型回退规则）、`matchingTags` 等**纯数据映射/业务规则函数**写在了 UI 对话框文件里——**这些函数本来就是纯 Kotlin 可在 JVM 单测里 100% 覆盖的，但因为放在 Screen/Dialog 文件里且多为 `private`，单测测不到或极难直接调**；
  - 其它 >1,400 行非生成类文件：`TotpCodesScreen.kt`（2,199）、`AddActionSheet.kt`（1,744）、`QuickUnlockController.kt`（1,664，位于 `ui/settings` 下的 Controller）、`VaultixBottomDock.kt`（1,506）、`LiquidGlass.kt`（1,465）。

### S5（中）命名与结构注释多处漂移，增加接力与定位成本

- **同一页三个名字**：设置里的「锁与安全」页，字符串值是 `lock_and_security_title` = `"锁与安全"`（`strings.xml:349`），但 `strings.xml:343` 注释写「『解锁方式』独立成页」，类名叫 `UnlockMethodScreen`（`UnlockMethodScreen.kt:94`），配套摘要卡叫 `UnlockSummaryHeroCard.kt`，域资源 key 叫 `unlock_method_scope_note` / `settings_unlock_method_summary_fmt`——「解锁方式 = 锁与安全 = UnlockMethodScreen」的映射只存在于脑子里。
- **KDoc 停留在已推翻的旧版**：`SettingsScreen.kt:93-100` 头注释还写着「设置页 4 组：外观与自定义 = 主题模式·动态取色·纯黑背景·液态玻璃底栏·条目显示选项（5 行）」，但正文第 259~268 行早已改成「外观与自定义组下只有一行『外观设计』入口，5 项收进独立 `AppearanceScreen`」。`VaultManagementSummaryCard` / `ItemsViewModel` 里也有数段解释已改行为的旧段落。
- **测试调度器后门字段扩散**：为了让 MockK 后置打桩生效，`VaultLockManagerImpl.kt:138-145` 与 `AutoLockController.kt:72-82` 各自实现了同一套「`var testingIoDispatcher` 构造后赋值 + `@Suppress("InjectDispatcher")` + 每次读取新建包装 `CoroutineScope` 的 getter」，两个文件里一字不差地复制了 10 行「为什么不能用自定义 CoroutineDispatcher」的故事。
  - **上游正解**：Bitwarden 所有 Manager 通过 `dispatcherManager: DispatcherManager` 接口注入调度器（见 Bitwarden `VaultLockManagerImpl` 构造器参数），测试传 fake `DispatcherManager` 即可，生产代码里**零测试专用字段**。

---

## 四、上篇结论小结

> 本章回答什么问题：静态结构上最值得记住的一句话判断是什么？

Vaultix 的**接口方向意识（零跨层 import、domain 不碰 Android）和纯数据层测试底子是好的**；真正的结构性病灶是三个「失衡」：
1. **状态容器双轨**：核心业务会话在 `object` 全局静态对象，外围服务在 Hilt 单例——清理与取消靠人工背诵清单，已经实锤造成测试串扰与锁残留。
2. **逻辑位置失衡**：跨仓储编排与纯映射规则住在了 ViewModel 和 Screen/Dialog 顶层函数里（`ItemsScreen` 3,779 行、`ItemFormDialog` 2,529 行），`domain` 只有接口壳——结果是 UI 层 24.6% 的测试比和 0 个仪器测试文件（详见下篇）。
3. **门禁认知落差**：注释写着「单文件 ≤1200」实际只限制了类体行数，`@Suppress` 绕过参数上限、3,779 行单文件贴着 60 函数上限放行——门禁在纸上比代码里严。
