# 上游第二轮深挖：层间连接块、搜索装配与共享流生命周期（2026-12-29）

> 前两份文档已审过自动填充解析、WebDAV 原子 MOVE、锁库代次/所有权、KDF 与流防爆、SaveInfo flag 与 3B 合并
> （见同目录 `upstream-benchmark-audit-2026-12-29.md`、`upstream-combo-abc-arch-eval-2026-12-29.md`）。
> 本篇继续往**上游项目的层与层之间怎么连接（状态流所有权、订阅生命周期、索引/缓存装配）**深挖。
> 原则：每条都核对双方源码行号；**先核实我方已有什么，绝不把已有的当缺口提，也不把上游的坏写法当优点盲抄**。
> 本轮只做排查与评估，除 D1 页面（已单独提交推送 `80b33d44`）外未改这些业务代码。

---

## 一、先纠偏：这几项上游「看起来高级」，查源码发现我方已经有了

> 本章回答什么问题：哪些点不能当成「上游有我们没有」来重复立项，避免做无效功？

| 能力 | 核实的我方源码证据 | 结论 |
|---|---|---|
| Bitwarden 行级增量解密缓存（改一条只解一条） | `ItemRepositoryImpl.kt:692-757` 已有 `DecodedRowsCache`：行密文串 `cached.payload == row.encryptedPayload` 不变就复用 `VaultItem`；`key !==` 换钥匙清空；`rows` 删减后 `retainAll(liveIds)` | **已对齐甚至写得清楚**，不重复造。 |
| 锁库清空解密明文列表 | `ItemRepositoryImpl.kt:703-705`（未解锁时 `cache.clear()` 并发 `emptyList()`）与 `decodeAll` 内 `key == null` / `rows.isEmpty()`（788/793 行）双清缓存 | **明文列表锁库即释放**；本轮新加的 KDBX 条目流同样映射 `Kdbx.contentOf`（锁库为 null）。真问题是**订阅链没拆**，见 R2-1。 |
| 过滤放到非主线程跑 | `ItemsViewModel.kt:559` `visibleItems` 已 `.flowOn(Dispatchers.Default)`；`ItemFilter.kt:113-122` 用 `String.contains(ignoreCase = true)`（Kotlin 逐字符区域比较，不分配小写副本） | **不占主线程、不乱分配小写串**这两点已经做对，不能当成上游优势硬抄。 |
| 结构谓词只解析一次 | `ItemFilter.kt:62-65` `filter()` 开头 `val parsed = parse(query)` 只做一次，再逐条 `matchesParsed` | 搜索词解析本身无重复开销。 |
| 自动填充图标缓存有界 | `AutofillItemIcon.kt:97-154` `AutofillIconLruCache` 容量 64 条、`LinkedHashMap` accessOrder LRU + 锁保护、key 带尺寸/明暗底色 | 已是有界缓存；全局 Coil 默认内存上限与 Bitwarden `ImageModule.kt:35-59`、Keyguard `InstallImageLoading.kt:40-50` 一样未单独改，无需为改而改。 |

---

## 二、本轮新确认的可采纳缺口（带精确行号、边界与落点）

> 本章回答什么问题：在层间连接块和共享流/搜索文档装配层，我方到底还有哪些上游处理得更干净、值得拿过来的点？

### R2-1（P1 · 共享流连接块的生命周期）`ItemRepositoryImpl.sharedItemFlows` 常驻不拆与重复订表

- **Vaultix 证据**（`data/repository/.../ItemRepositoryImpl.kt:113-123, 173-184`）：
  - `sharedItemFlows: ConcurrentHashMap<String, SharedFlow<List<VaultItem>>>` 按 `getOrPut(vaultId)` 惰性建流，`.shareIn(shareScope, SharingStarted.Eagerly, replay = 1)` 跑在进程级 `shareScope`（`SupervisorJob()` 全文件无取消）。
  - 全文 grep 只有 4 处 `sharedItemFlows`（声明 113、getOrPut 123 等），**没有任何 `remove` 或子 `Job` 取消**。
  - 每条流**各自独立订阅一次 `vaultDao.observeAll()`**（174 行）⇒ 有 N 个库看过列表/填充，就有 N 份对同一张 `vaults` 表的 Room 失效监听。
  - **移除库时的具体去向**：库行被删后，`vaults.firstOrNull { it.id == vaultId }?.kind` 为 null，`VaultKind.fromName(null)` 落回 `BITWARDEN` ⇒ `.flatMapLatest` 从 `kdbxItems` **切去订阅一个已不存在 `vaultId` 的 `cipherDao.observeByVault` Room 流**，并和 `sessions.unlockedIds` 一起永久挂在进程 `shareScope` 上。
- **上游对照与可取之处**：
  - Bitwarden `VaultSyncManagerImpl.kt:135-170`：用**单一** `MutableStateFlow` 源 + `combine` 成一份 `vaultDataStateFlow`（切库/换用户换整份源，不是每个库 id 各开一份永不销毁的收集器）。
  - Keyguard `GetVaultSearchIndexImpl.kt:76-84`：共享流绑定会话/窗口作用域 `windowCoroutineScope`，且 `SharingStarted.WhileSubscribed(stopTimeoutMillis = 5000L, replayExpirationMillis = 0L)`。
- **为什么不能直接照搬 Keyguard 的 `WhileSubscribed(5s)`**：我方 KDoc（`ItemRepositoryImpl.kt:158-164`）写明了 `Eagerly` 是为自动填充服务——填充在**没有任何 UI 订阅**时也要立刻 `observeItems(vaultId).first()` 拿到已解密列表；一旦 `WhileSubscribed(5s)` 断流，每次弹填充框都会撞冷解密。**这个理由成立，必须保留存活解锁库的 `Eagerly`**。
- **往上层推荐的改法**：
  1. 把 `vaultDao.observeAll()` 抽成**唯一一份**共享流（例如 `vaultKindById: SharedFlow<Map<String, VaultKind>>` 或共享 `vaults` Flow），所有库流共用，消灭 N 份重复订表；
  2. 用一个 reconciler 协程监听库 id 集合，按差集启动/停止各库自己的子作用域（`CoroutineScope(SupervisorJob(parentJob))`）：**新库建流（仍 `Eagerly`），移除库取消子 Job 并从 `sharedItemFlows` 移除**，被移除的库绝不再开 `cipherDao` 订阅。
- **成本与风险**：单文件约 40~60 行 + 2~3 条单测（fake DAO 计订阅次数验证「N 个库只订 1 次 `vaults`」「移除库后旧流 Job 已取消」）。风险**低**。

### R2-2（P1 · 派生状态契约）列表「查询词与结果跨帧错拍」与无关 `_state` 触发全库重过滤

- **Vaultix 证据**（`app/.../ui/items/ItemsViewModel.kt:406, 551-567`）：
  - `setQuery(q)` 立即在主线程同步改 `_state.query`（406 行）；`ItemsScreen.kt:637-638` 同时订阅 `state` 和 `visibleItems`。
  - `visibleItems` 从**整份 `_state`** `.map { ... ItemFilter.filter(...) }` 后 `.flowOn(Dispatchers.Default)` 再 `stateIn(..., Eagerly)`。
  - **症状 1（跨帧错拍）**：敲下搜索词一个字时，`state.query` 当帧已变（输入框文字已更新），而 `visibleItems` 要切到 Default 线程池过滤完再发射 ⇒ 中间 1~3 帧界面处于**「搜索框是新词、列表还是旧词结果」**；筛选 chip 高亮同理（异步 StateFlow 初值还是 `emptyList()`，冷启动订阅瞬间还可能闪一下空列表）。
  - **症状 2（过宽订阅重算）**：`_state` 里任何字段变都触发 `ItemFilter.filter`——例如单条同步角标 `syncStates` 每次上传队列变动（301 行）或提示横幅消失 `syncNote = null`（740 行），都跟筛选无关却全库重扫一遍。
- **上游对照（含上游自身的坑，不盲抄）**：
  - Bitwarden `SearchViewModel.kt:335-338, 1130-1176`：`handleSearchTermChange` 在同一主线程调用里连续 `update` 两次 ⇒ Compose 快照合到同一帧，**不错拍**；但 `filterAndOrganize` 直接在**主线程**执行（大库每次按键占主线程），而且 `SearchViewModel.kt` 的过滤在主线程做换来的是同步一致。另外 Bitwarden `VaultRepositoryImpl.kt:134-183` 多处用 `SharingStarted.Lazily`（启动后永不停止），也是不宜照抄的常驻流写法。
  - Keyguard `GetVaultSearchIndexImpl.kt:66-75`：把计算 `.mapLatest { ... }.flowOn(dispatcher)` 放在 `Dispatchers.Default`，UI 只消费算好的结果快照。
- **往上层推荐的改法（取两家之长）**：
  - 保留 Default 线程过滤，但引入不可变 `ListProjection(query, organizationFilter, quickFilter, tagFilter, items)`：先把 `_state` **投影成过滤输入切片并 `.distinctUntilChanged()`**（症状 2 根除），再在 Default 上算出过滤列表后**整包一次性发射**（同一 StateFlow 值里 `query` 与 `items` 同源 ⇒ 症状 1 根除）；
  - UI 列表与「当前列表对应的查询」都读这一个 `ListProjection`；输入框文字本身若要零延迟可保留本地 `remember` 输入态，列表消费 `projection`。
- **红线注意**：`ItemsScreen` 的主 Composable 贴着 detekt `LongMethod ≤150`，改绑定时**只能替换取值表达式、不往上加行**，取数整理逻辑抽 helper。
- **成本与风险**：`ItemsViewModel` 约 35~50 行 + 纯函数/流单测（验证改 `syncNote` 不触发重过滤、同一快照内 query 与结果一致），风险**低-中**（动列表取值来源，需回归搜索与三个筛选维度）。

### R2-3（P2 · 搜索文档装配）借 Keyguard「按版本/指纹增量的文档缓存」，**不要**照搬 BM25 重排序

- **Vaultix 现状**：`ItemFilter.kt:113-122` 每次过滤对每个条目逐字段扫 `notes`、`customFields`、`uris` 等；即便条目本身一个字没变（`VaultItem` 引用 `===`），只要触发过滤就会重新扫一遍字段文本。约 220 条规模下开销很小（每字毫秒级），但库到 **1000~5000 条 + 大备注/多自定义字段**时会放大。
- **上游优点（Keyguard `search/engine`）**：
  - `DocumentCacheUpdate.kt` `reconcileDocuments`：按 `dataRevCounter` 版本号相等直接复用已分词文档；版本号变了再用内容 `fingerprint` 判一次，没变就不重建（元数据重命名不会触发全文重分词）；
  - `DefaultVaultSearchIndexBuilder.kt:61-70`：只有 `hasCorpusChanges`（有文档重建或被删）才重建 `SearchCorpus` 语料索引，否则**复用旧语料**，只换外层元数据解析器。
- **明确不采纳的部分**：Keyguard 的 `Bm25SearchScorer` 相关性评分排序会**随着输入字符增加改变条目之间的先后次序**——我方用户已习惯「搜索只筛选、次序仍按用户选的名称/时间」，上 BM25 会破坏排序稳定性与肌肉记忆，且要引入分词器/倒排索引/编译器几百行复杂度，性价比低。
- **推荐的轻量版（若做）**：不建倒排索引、不改排序，只对每条 `VaultItem` 按 `(item.id -> CachedSearchDoc(itemRef, searchableLowercaseText))` 缓存一份预拼接检索文本（判 `cached.itemRef === item` 即复用，与 KDBX 增量映射的 `===` 和 Bitwarden `DecodedRowsCache` 的实例复用正好配合），查询时只 `contains` 一次那份文本。**只有大库/大备注用户受益，故列 P2 而非 P1**。成本约 50 行纯函数 + 5 条单测，风险低。

---

## 三、把新发现并入原有「甲乙丙」：建议的合并排期（避免开一堆平行工程）

> 本章回答什么问题：现在 D1 与内存优化已落地后，剩下的上游改进怎么合并成不冲突、风险可控的几包来施工？

| 候选包 | 包含项（已评估出处） | 规模 / 测试与风险 | 我的建议次序 |
|---|---|---|---|
| **包 1 · 自动填充与列表连接包（组合甲 + R2-2）** | 组合甲的 P0-1 容器重定向归属 + P1-3 `SaveInfo` flag（`upstream-combo-abc` §1.1–1.3），加上 R2-2 列表原子快照切片 | 全在纯 JVM 解析/流投影层，单测友好（约 18~20 条），不碰网络与同步；风险**低** | **最先做（①）**：独立性最强、1~2 小时可装机验收 |
| **包 2 · KDBX 防爆与缓存生命周期包（乙-lite + R2-1）** | KDF `Argon2.memory` 在 `toInt()` **之前**用 `ULong` 比上限 + `KdbxOpener` 4 处 `decode` 收口成单个外层字节上限流（只承诺防外层块长虚报，不吹能挡内层 gzip 炸弹）+ 预热 KDF 入队重查锁态取消；再加 **R2-1 `sharedItemFlows` 单表共享与移除库拆订阅** | 约 150~200 行，JVM 单测覆盖上限边界与缓存生命周期；风险**低-中** | **第二批（②）**：直接加固文件打开与填充缓存的内存安全 |
| **包 3 · 写锁所有权与网络上传包（组合乙剩余）** | `KdbxSession` 内聚 `writeMutex` + 进锁复核 `KdbxSessionStore.get(vaultId) === session`（P1-1 上层解，消除双锁窗口，替换全局 `writeLocks` map）→ 再单独验 WebDAV Temp-MOVE 与 OneDrive 原子条件写免整库下载（P0-2 / §2.2） | 动写回与远端协议，需 MockWebServer + 并发竞态测试（注意 MOVE 无 ETag 时补 `HEAD`、412 先 `stat` 判真并发）；风险**中** | **第三批（③）**，且**「锁所有权」与「网络 MOVE」拆成两个独立 commit 验收**，不揉一包 |
| **包 4 · 3B 三方合并 M1（组合丙）** | 纯合并引擎（kotpass 不可变树、History 合并去重按 `historyMaxItems` 裁剪、字段级三方 diff、冲突清单） | 引擎 500~700 行 + ≥30 条 JVM 单测；施工前先用 kotpass `sources.jar` 核对 `Meta` 删除墓碑的真实字段名 | **第四批（④）**：等①②稳定后再开 M1，跨屏 UI（M2）另立批次 |

**可选搭车小项（不强推）**：R2-3 的轻量「按 `item` 引用缓存检索文本」——只有当你的大 KDBX/Bitwarden 库超过千条、或备注/自定义字段很多、搜索明显卡时才值得做；否则不增加维护面。

---

## 四、顺带核实的本地/CI 事实（供后续接力）

- 第一次推送（内存优化与两个时间戳 Bug 修复 `aced8b0e` + 实测记录 `9dccc791`）在 GitHub Actions `Android CI (Debug)`（run `52509982620`）已**全绿 success**，preview Release 已指向 `9dccc791`。
- D1 已推送 `80b33d44`，本地 `:app:detekt`、`:app:compileFullDebugKotlin`、`:app:testFullDebugUnitTest` 全绿；CI push 链按 `ci-debug.yml` 定义**跳过 lint**（`if: github.event_name != 'push'`），本地 `:app:lintFullDebug` 报的 1 个 error 在 `UnlockScreen.kt:125`（`56dd30f3` 引入的 `LocalContextGetResourceValueCall` 存量问题，不在 D1 文件里），若日后恢复 lint 硬门禁可先顺手改 `stringResource`。
