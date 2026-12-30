# 架构审计（下篇）：锁/会话状态机、同步链路、协程与质量保障（2026-12-30）

> 上篇见 `arch-audit-modules-and-boundaries-2026-12-30.md`（模块边界、跨层契约、巨石与门禁盲区）。
> 本篇回答：运行期的锁/会话/同步状态机、协程作用域、测试体系有哪些缺陷？下一步（含昨天没做完的事）按什么顺序改最划算？

---

## 一、锁与会话状态：四层概念清晰，但代码里「六个管家各管一段」

> 本章回答什么问题：为什么锁库/切库/启动恢复反复出时序问题？是缺状态机，还是状态机没真正收拢？

设计上你们已经把模型想得比多数项目清楚（`.ai/decisions/统一门锁与钥匙坯房间-定稿.md`）：**房钥匙（HouseKey）→ 房门（全局门锁 PIN/指纹）→ 房间（各 KDBX/Bitwarden 会话）+ 界面查看门禁**。问题出在**代码没有把这套模型收敛成一个单一真源状态机**，而是分散在至少 7 个持有各自锁/解锁状态的类里：

| 组件 | 位置与形态 | 持有的状态/职责 | 与其它组件的重叠或错位 |
|---|---|---|---|
| `HouseKeyStore`（778 行） | Hilt 类 | 房钥匙内存态 `isUnlocked`、`currentLockEpoch`、各房间信封表 `roomVaultIds()` | 只管「房钥匙在不在」，不知道 KDBX 会话开没开完 |
| `VaultLockManagerImpl`（826 行） | Hilt 类（在 `app/security`） | 自动锁定定时器（按单调时钟 `elapsedRealtime` 重算）、`supervisorJob` + `testingIoDispatcher` | 定时器状态与 `AutoLockController` 生命周期收集分离 |
| `AutoLockController` | Hilt `DefaultLifecycleObserver` | `supervisorJob` 收集前后台流、再喂给 `VaultLockManager` | 与 `VaultLockManagerImpl` 各有一套 Job 容器和同一段虚拟时钟 workaround |
| `AppViewGate`（132 行） | Hilt 类 | `isViewLocked`（熄屏/后台查看门禁） | 又是独立的一把「锁」；昨天用户反馈「闪解锁页」时第一怀疑对象就是它（核实后才排除） |
| `object Kdbx` + `KdbxSessionStore` | **全局 `object`** | `Kdbx.isUnlocked(vaultId)`、内存会话 `sessions`、写锁 `writeLocks` | 与房钥匙 `isUnlocked` 是**两个独立真相**：昨天「房钥匙已解锁、KDBX 还没解完」那 0.5s 窗口就是两者时差造成的 |
| `NeverAutoUnlockCoordinator` | Hilt 类 | `isRestoring`、`startupRestorePending`（本次新增）、恢复目标挑选 | 在 `data` 层自己读 `defaultVaultId` 决定开哪个库，跟 `app` 层 `ActiveVaultStore` 规则重复推导 |
| `ActiveVaultStore` | Hilt 类（在 **`app/session`**） | `sessionSelectedId`（内存）+ `preferences.activeVaultId` + `defaultVaultId` 三路 `pick` | 「当前活跃库是谁」的规则写在 `app` 层，`data` 层看不到它，只能各自推断 |

**两条结构性病灶（这是最近一连串 Bug 的总根）**：
1. **状态同步靠「命令式手动连调清单」与「响应式状态流」两套机制混用**：
   - 理想形态（单一真源 + 状态流）：锁状态只有一个地方改，其它模块订阅流自动清理/刷新；
   - 实际形态：`lock()` 执行时靠开发者记得「顺手调 `writeLocks.remove`、`iconStore.prune`、`KdbxBaseStore` 清、`_isRestoring` 复位……」。只要新开一个缓存单例（如 `KdbxCustomIconStore`）或一条清理捷径（如测试直接调 `KdbxSessionStore.closeAll()` 绕过 `Kdbx.lock`），状态就漏清。**昨天加的 `startupRestorePending` 有效，但它是在用「补丁旗标」弥合「会话真源不同步」的症状，没有从结构上消除两个真源。**
2. **「当前活跃库 / 默认恢复库」的解析规则存在两处实现**：`app/session/ActiveVaultStore.kt:48-55` 的 `pick(sessionSelectedId ?: selected, saved, orderedIds, ...)` 是一套优先级；`data` 层 `NeverAutoUnlockCoordinator` 自己又写了一套 `defaultId?.takeIf { hasRoom } ?: roomIds.firstOrNull()`。当进程被系统回收、由 Edge 自动填充冷启动拉起时，两套规则算出的目标语义不一致（昨天表现为「当前活跃库落回默认 KDBX，自动填充只搜当前库于是搜不到 Bitwarden 条目」，最后由你拍板保持只搜当前库——**保持当前库的决定合理，但「当前库」解析权应当下沉到 `domain`/`data` 一处，让 `app` 只做读取和转发，而不是两边各算各的**）。

**上游对照（Bitwarden）**：Bitwarden `VaultLockManagerImpl`（807 行，位于 `data/vault/manager`）用**唯一 `userIdTimerJobMap`** 管理超时定时器，密钥状态由 `AuthSdkSource`/`VaultSdkSource`（SDK 会话）销毁表达，前后台状态走单一 `AppStateManager.appForegroundState` 流注入——不靠上层手工逐个擦缓存表，也没有 `AutoLockController` 与 Impl 双 Job 容器互喂状态。

---

## 二、写路径、同步与多端冲突：本地安全强，跨端收敛弱

> 本章回答什么问题：昨天留下的「包 3 / 包 4 / P2.5」为什么重要？多端同步到底卡在哪一环？

### 做得好的本地安全底线（先肯定）
- WAL 本地优先落盘 + `serialWrite`（`NonCancellable` 护住写盘咽喉，全仓 `NonCancellable` 有效行仅 10 处且都集中在落盘/预热边界，不是滥用）；
- CAS 条件写（`If-Match` / expectedVersion）与冲突不 `force` 硬覆盖原则明确；
- `BitwardenSyncOrchestrator`（`data/repository`）有同步状态机雏形：`SyncTrigger` 优先级（手动 > 重试 > 回前台 > 进页 > 周期）、合并排队、节流窗（`PAGE_ENTER` / `APP_RESUME` 各有节流）和失败退避重试。

### 四个真实的架构缺口（带证据）
1. **「周期后台同步」只接了半边，`PERIODIC` 是死枚举**：
   - 证据：全仓搜 `WorkManager` / `androidx.work`，**只在 `gradle/libs.versions.toml:316` 声明了依赖坐标，没有任何模块 `implementation` 它，没有任何 `CoroutineWorker` 类**（全仓 0 个）；`domain` 注释里写的「WorkManager 周期后台同步」没有实现。
   - `BitwardenSyncOrchestrator` 定义了 `SyncTrigger.PERIODIC` 与 `PRIORITY_PERIODIC`（第 330 行），但 `src/main` 里**没有任何调用方发送它**——`ItemsViewModel.kt:353` 注释直接写明「编排器 PERIODIC/解锁门卫保留备用」。
2. **没有实时推送通道（与 Bitwarden 的关键能力差）**：
   - 证据：Vaultix 代码里 `SignalR` / `WebSocket` / `Realtime` **0 处**；而 Bitwarden 的 `VaultLockManagerImpl` 直接注入 `com.bitwarden.core.data.manager.realtime.RealtimeManager`（SignalR 实时同步通知）。
   - 后果（与昨天锁定/后台讨论连起来看）：Vaultix 的远端变更感知**只有三条路**——手动下拉刷新、进页（`PAGE_ENTER`）、回前台（`APP_RESUME`）。如果电脑端刚改了某条密码，而手机一直停在前台列表页不动、或者后台被系统冻结几小时后再被填充冷拉起（填充服务走 `ItemRepositoryImpl.observeItems` 读本地 Room/会话缓存，不会为一次填充同步拉全库），两端版本就会短暂分叉。
   - **代价权衡（不盲抄 SignalR）**：Bitwarden 的 SignalR 长连接在国产 ROM 上同样要面临后台断连与耗电问题。Vaultix 不值得为了「实时」上常驻长连接；**性价比最高的路线是接真正的 `WorkManager` 周期同步（如每 6~12 小时一次，受系统电池策略调度、不常驻进程）+ 进入自动填充认证界面时做一次节流增量同步**，配合下面第 4 点的合并兜底。
3. **写锁与网络原子写（昨天的「包 3」未做）**：
   - 写锁所有权：`Kdbx.kt:235` `writeLocks: ConcurrentHashMap<String, Mutex>` 按 vaultId 全局索引，替换会话时旧写协程和新写协程各持一把锁 → 需改为写锁挂在 `KdbxSession` 实例内并进锁复核 `KdbxSessionStore.get(vaultId) === session`（昨天组合乙 P1-1 方案仍有效，未实施）。
   - 网络原子写与慢上传（`Docs/progress/next-steps.md` 第 3 节实测数据）：WAL 后台合并编码落盘仍需 **~9~13 秒**、上传 **~5~6 秒**（`stat + PUT + GET` 串行往返）；WebDAV 临时文件原子 MOVE 与 OneDrive 条件写免整库下载（昨天 P0-2）仍未做。
4. **`3B` 三方合并引擎未做，而它正是上述弱实时同步的「安全网」**：
   - 因为多端变更感知是「拉取式 + 节流」，两端基于不同基线各自修改的概率比 SignalR 实时拉取更高——所以**你们当初拍板「只做 `3B`（双卡对比 + History 后悔药），否决 3A 静默合并」是逻辑自洽的**。
   - 目前 `next-steps.md` 把它列为「唯一剩余合并大项」，M1（纯 `KdbxMerger` + ≥25 用例）、M2（双卡对比 Sheet）、M3（CAS 回写闭环）三段都未动工。在 `3B` 落地前，弱实时同步 + 本地优先写回的安全余量是靠「冲突时不覆盖 + 提示」撑着的。

---

## 三、协程与后台执行模型：安全用得谨慎，但应用级作用域过于分散

> 本章回答什么问题：没有 `GlobalScope`，为什么还总是出现协程生命周期/虚拟时钟难测的问题？

- **数字**：`GlobalScope` 0 个；但 `SupervisorJob(` 在 `src/main` 出现 **22 处**，其中约 **14 个类各自构造了无父 Job 的进程级 `CoroutineScope`**（`BitwardenSyncOrchestrator`、`ItemRepositoryImpl.shareScope`、`KdbxItemRepository.walScope`、`KdbxRoomPreWarmer`、`NeverAutoUnlockCoordinator`、`KdbxAutoUploader`、`VaultixPreferences`、`VaultTimeoutPreferences`、`AppViewGate`、`ScreenSecurityGuard`、`ActiveVaultStore`、`VaultixClipboard`、`UnlockViewModel.reconcileScope` 等）。每个 scope 独立运行、不共享统一的 `CoroutineExceptionHandler` 或应用级生命周期父 Job。
- **典型案例 `UnlockViewModel.reconcileScope`**（`UnlockViewModel.kt:263, 801-805`）：
  - 注释写「进程级 scope 活过导航」——**意图完全合理**（放行后的对账补封不该随页面跳转被取消）；
  - 但实现放在 ViewModel 里 `CoroutineScope(SupervisorJob() + Dispatchers.Default)`，且 `reconcileInBackground()` 在文件里有 **5 处调用点**（324、366、544、777、971 行）+ 自身 = 6 处引用；`onCleared` 不取消它（有意），于是它的生命周期与 ViewModel 实际无关，纯粹借住在 ViewModel 里——既让 `UnlockViewModel` 涨到 1,093 行，又让「什么时候触发对账」散落在 5 个 UI 回调分支里，而不是挂在「门锁/房钥匙状态变为已解锁」这一条状态流上（监听 `isHouseKeyInMemory` 边沿触发一次、加 `Mutex` 去重，比 5 处手动调用可靠得多）。
- **上游对照**：Bitwarden 通过 `dispatcherManager`（`unconfined`/`io`/`main` 统一封装）注入调度器，避免散落硬编码 `Dispatchers.*`（我们全仓硬编码 `Dispatchers.IO/Default` 众多，data 层硬编码 `Dispatchers.Main` 倒是 0 处，这点不错）。建议设一个 Hilt `@ApplicationScope` 统一注入进程级协程作用域（非全局 `GlobalScope`，仍是受 DI 管理的显式依赖，测试时可换 `TestScope`），业务类需要跨页面存活协程时一律注入它，不再各写 `CoroutineScope(SupervisorJob() + ...)`。

---

## 四、测试与质量保障体系：核心数据层很硬，UI 与存储层裸奔

> 本章回答什么问题：为什么 UI 小毛病要反复靠人眼真机才发现，而不是 CI 自动拦下？

1. **测试资源「声明了、却一行没写」**：`app/build.gradle.kts:416-420` 配了 `ui-test-junit4`、`androidx.junit`、`espresso.core`、`hilt.android.testing` 依赖，`testInstrumentationRunner` 也设了——但 `app/src/androidTest` 下 **0 个 `.kt` 文件**，`core` 下 `androidTest` 也是 **0 个**，`app/build.gradle.kts:266` 只开了 `unitTests.isReturnDefaultValues = true`（连 `unitTests.isIncludeAndroidResources` / Robolectric 都没启用）。
2. **Room 数据库层测试为 0**：`core/database` 5 个文件（809 行 DAO/Entity/Database）`src/test` **0 行**。密码管理器最不能出错的「Room Schema 迁移、损坏回退、WAL/触发器行为」没有任何自动化迁移测试（MigrationTestHelper）——每次升级数据库 schema 都在赌手工测试没漏旧版本升级路径。
3. **UI 业务逻辑测不到的真正原因**（不是「Compose 没法测」）：
   - `ItemFormDialog.kt`（2,529 行）里 `formValuesOf`、`itemMetaOf`、`customFieldOf`、`fallbackFormType`、`matchingTags` 是**纯 Kotlin 转换函数**，抽去 `ui/form/` 独立文件去掉 `private`（或设 `internal`）后**立刻就能写 JVM 单测**，一行新框架都不用引；
   - `ItemsScreen.kt`（3,779 行）的 `filterSummaryText`（1072 行）、分组与空态分支判断同理——纯函数，因为住在 Screen 文件里与 Composable 混杂，测试成本和可读性都变差；
   - Bitwarden 能在 `app` 模块做到 **141% 的测试代码比**，不是因为它工具多神奇，而是它把**交互决策放进 ViewModel / 纯类、把映射规则放进纯 Kotlin mapper/policy 类**，JVM 单测直接断言输出 `UiState` 与事件流；Compose Screen 只负责把 `UiState` 摆上去。
4. **CI push 链跳过 lint + 全局 `object` 测试隔离成本**：`ci-debug.yml` 的 `lintFullDebug` 在 `push` 事件不跑，且本地跑一次有 `UnlockScreen.kt:125` 存量 lint error（`LocalContextGetResourceValueCall`）；`object` 单例让单测依赖执行顺序（昨天 `KdbxMutationTest` 已被串过一次）。

---

## 五、优点 / 缺点 / 缺陷总表与后续优化路线图

> 本章回答什么问题：跟其它项目比，我们的综合坐标在哪？接下来先做什么、后做什么、哪些别碰？

### 5.1 一句话坐标
在**安全与本地数据完整性设计（WAL、NonCancellable 写盘咽喉、信封层级、防 KDF 炸弹、空三态纪律、跨层 import 方向）**上，Vaultix 的设计意识接近甚至在某些细节上严于同类开源实现；真正的短板集中在**「状态真源未完全收拢、UI 层逻辑巨石与低测试覆盖、多端变更感知偏弱且 `3B` 合并未落地」**这三块。

### 5.2 分层结论速查表

| 维度 | 优点（保留） | 缺点 / 不足 | 明确缺陷（需排期修） |
|---|---|---|---|
| 模块与分层 | 跨层 import 零违规；domain 不碰 Android | `app` 混装 OneDrive 网络客户端与填充领域引擎；接口放 `data` 实现在 `app` | UI 直摸 `Kdbx` 单例（`SiteIcon.kt:65`）与 `KdbxFileSource`（`AddCloudVault*`）；`VaultKind` 分支散布 23 文件 |
| 会话与锁 | 房/门/房间概念清晰；KV2 免 Argon2 冷开 <0.5s | 锁状态散在 7 个类；`ActiveVaultStore` 规则在 `app` 而 `data` 重算一份 | `object Kdbx`/`KdbxSessionStore`/`writeLocks` 全局静态状态，手动清缓存清单已引发串扰与残留 |
| 写与同步 | WAL 本地优先 + NonCancellable 落盘咽喉；CAS 不 `force` | `PERIODIC` 死枚举未接调度器；无实时推送，仅靠下拉/进页/回前台 | `writeLocks` 按 vaultId 锁存在换会话双锁窗口；上传 `stat+PUT+GET` 串行慢（5~6s） |
| 协程 | `GlobalScope` 0；Receiver `goAsync` 正确 | 14 个类自建孤儿 `SupervisorJob` scope | `UnlockViewModel.reconcileScope` 借住 VM 且 5 处手动触发；`testingIoDispatcher` 后门扩散 |
| 代码规模与门禁 | `LongMethod ≤150` 执行有效 | `ItemsScreen` 3,779 行等 20 个 app 巨石文件 | `LargeClass` 只查类不查文件（注释误以为管文件 ≤1200）；`@Suppress` 绕过构造器参数上限 |
| 测试与质量 | `data/kdbx` 85%、`data/repository` 90% 覆盖 | `app` 测试比 24.6% vs Bitwarden 141%；`domain` 9.4% | `androidTest` **0 文件**（依赖却配了）；`core/database` Room 迁移测试 **0 行**；CI push 不跑 lint |

### 5.3 推荐路线图（按「风险递增、每步可独立验收」排 4 批）

- **第 1 批 · UI 网格与细节精修包（纯 UI，半天内装机可见）**
  修 `SettingsRow` 单行图标偏上 ~10dp 与行高（单行 56dp/多行 72dp）、统一三条左缘线、调对组内 6dp / 组间 20dp 间距、首页外观单卡组去重标题、`SummaryPill` 纯状态展示与可点胶囊分样式、D1 库行去重标记与行尾按钮挤压（页面结构是否加首页横幅、统计区拆不拆卡，在配套 HTML 方案稿里挑 A/B/C 后定）。顺手清理 `SettingsScreen.kt` 过时 KDoc、`VaultManagementScreen.kt:202-207` 重复注释头与存量 lint（`UnlockScreen.kt:125`）。

- **第 2 批 · 同步提速与数据安全底线包（昨天遗留 P2.5 + 包 3a + Room 测试）**
  ① **写锁挂 `KdbxSession` 实例并校验 `===`**（包 3a，独立 commit，消除换会话双锁窗口）；
  ② **P2.5 两项提速**：WAL 自检轻量化（保留自洽闸，不裸删）与条件写成功后异步读回核验（压下 9~13s 落盘 / 5~6s 上传，前后计时对比）；
  ③ **补 `core/database` Room Migration 测试**（至少覆盖最低受支持旧版本 → 现版本，接 Robolectric 或本机 MigrationTestHelper）；
  ④ `reconcileScope` 与 5 处手动调用改为监听房钥匙解锁流 + DI 应用作用域去重执行。
  本批收口写锁安全、上传慢、迁移裸奔三大隐患，仍不碰复杂合并算法。

- **第 3 批 · UI 纯逻辑抽离与大文件瘦身包（治本测试盲区，零风险搬运）**
  把 `ItemFormDialog.kt` 的 `formValuesOf`/`itemMetaOf`/`customFieldOf`/`fallbackFormType` 抽到独立 `ItemFormMapper.kt` 并补 15+ 条 JVM 单测；把 `ItemsScreen.kt` 的菜单弹层（`ItemsMoreMenu`/`GlassMoreMenuOverlay`/`MenuVaultAnchor` 等约 1,000 行）与分组/摘要函数拆成独立文件。开启 detekt `MaxLines`（如 1,200 配基线只拦新增），去掉巨型 `Impl` 的 `@Suppress("LongParameterList")` 改聚合参数对象。顺带把 `OneDriveGraphClient`/`KdbxFileSource` 归位到 `data` 侧，`SiteIcon` 改走图标接口而非直调 `Kdbx`。
  （不按 Bitwarden 拆几十个新 Gradle 模块——上游自己也只 11 个模块，包与纯类边界收益更大。）

- **第 4 批 · 多端一致性能力包（`3B` 三方合并 + 周期同步接线）**
  前置条件：第 2 批（写锁 + 上传提速）稳定。
  - **4a**：接 `WorkManager` 低频周期同步（6~12h 增量 sync，系统调度不常驻）+ 进填充认证页节流拉取，点亮 `SyncTrigger.PERIODIC` 并更新 `domain` 注释；**不上常驻 SignalR 长连接**（国产 ROM 上同样断连且费电）。
  - **4b（`3B` M1）**：纯 `KdbxMerger`（kotpass 不可变树、`<History>` 合并去重且受 `historyMaxItems` 裁剪、字段级三方 diff、冲突清单）+ ≥25 条 JVM 单测，动工前先核对 kotpass 墓碑字段名。
  - **4c（`3B` M2 + M3）**：双卡对比 UI + `<History>` 后悔药 → CAS 条件写回闭环（412 重试 ≤2 次，绝不 `force`）。

### 5.4 明确不建议现在做的三件事
1. 不建议盲目拆几十个新 Gradle 模块或重写 Clean Architecture 模板（投入大、收益不如纯类边界与测试补齐）；
2. 不建议为了「后台不被杀」加常驻前台服务（昨天已论证，与内存目标冲突）；
3. 不建议做 `3A` 静默自动合并（你已拍板否决），也不建议在写锁所有权修复前直接做 `3B` M3 回写（地基没打牢容易写坏数据）。
