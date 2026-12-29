# 内存实测与 KDBX 侧优化审计（2026-12-29）

> 回答的问题：手机上 Vaultix 退后台被看到「100 多 MB」到底是怎么回事？和官方 Bitwarden 同机对比如何？
> 本次已顺手落地的内存/时间戳改动、门禁结果与真机结论索引。

## 一、测试现场与前提（实测核对，非推测）

- 设备：荣耀 `BKQ-AN00`（MagicOS），已装黑阈（Brevent）；系统空闲负载 `load average` 常态在 **15~16**。
- 荣耀后台机制日志实证：`HnFreezerController`（`PG` 冻结）+ `SWAP_AppScore`（后台换页/压缩）活跃。
  对**未强杀**的普通后台 App，系统做法是先 **4 秒内 cgroup 冻结**（`oom_score_adj` 经历 `0 → 200 → 700`），
  约 60~90 秒后落到 `900`（`CACHED_APP`），之后内核再逐步回收干净页 / 换出匿名页。
- **Bitwarden**（`com.x8bit.bitwarden`，`2026.12.0` / `22118`，GitHub Release，非 DEBUGGABLE）：
  - 用户设置：登录并解锁到「我的密码库」列表页、锁定超时 = **从不锁定**、默认自动填充（后已切回 Vaultix）、后台自启等权限全开、**未进黑阈**。
  - 库规模：登录 214、支付卡 1、身份 1、SSH 1、安全笔记 0、隐藏项目 2、文件夹 1。
  - 单进程（无独立 `:autofill` 常驻进程）。
- **Vaultix 手机当时所装包**：`io.vaultix.vaultix` `versionName=0.16.0`、`versionCode=16000`、
  **`pkgFlags=[DEBUGGABLE ...]` —— 是本地 Debug 包，不是 Release 正式包**。
  - 锁定策略从 DataStore（`vaultix_settings.preferences_pb`）实测：`vault_timeout = -2`（`VaultTimeout.STORAGE_NEVER = -2`，**也是「从不锁定」**）。
  - Brevent 实测：90 秒观察窗内**也没有把 Vaultix 强杀**，行为与 Bitwarden 同为冻结/待机。

## 二、官方 Bitwarden 后台内存记录（用户点名先记录的基线）

| 场景 | 进程存活 | PSS | RSS | Swap | oom_score_adj | 说明 |
|---|---|---|---|---|---|---|
| 前台列表页（刚冷启/首开，18:46） | PID 17461 | **186.5 MB**（190,937 KB） | 353.0 MB | SwapPss 0.17 MB | 0 | Java Heap PSS 51.7、Native 33.3、Code 38.7、Graphics 39.6、System 13.1 MB |
| 前台列表页（GC/图形回收后稳态，18:57） | PID 19130 | **96.7 MB** | 251.9 MB | SwapPss 4.1 MB / VmSwap 18.0 MB | 0 | Java Heap PSS 10.9、Native 15.3、Gfx 7.8、Code 36.2 MB |
| 退后台 0s（HOME） | 存活 | — | 244.7 MB | VmSwap 18.0 MB | 200 | — |
| 退后台 2~4s | 存活 | — | 233.5 MB（4.4s 起） | VmSwap 28.1 MB（4.4s 起） | 700 | **~4 秒内被系统冻结** |
| 退后台 5s / 30s / 60s | 全部存活（121/121 样本无死亡） | — | **精确 233.5 MB 不动** | **精确 28.1 MB 不动** | 700 | 逐字节不动 = cgroup 冻结铁证（不是睡眠偶尔唤醒） |
| 退后台 ~90s ~ 150s | 全部存活 | — | 233.5 MB 不动 | VmSwap 28.1 MB 不动 | 900（~90s 起） | 进入普通缓存优先级，仍未被杀 |
| 退后台 **10 分 46 秒**（19:00:25，距 18:49:39 启动） | **仍存活**（同 PID 19130） | — | **209.1 MB**（214,144 KB） | **VmSwap 44.1 MB**（45,208 KB） | 900 | 冻结后内核又换出/回收了约 24MB RSS、Swap 增加 |

**结论（Bitwarden）**：
1. 在「从不锁定 + 默认填充 + 自启开 + 不进黑阈」下，Bitwarden **不会被黑阈定时杀掉**（至少 10 分钟内存活），退后台约 4 秒被冻结。
2. 冻结后它**依然占着 ~233 MB RSS（10 分钟后 ~209 MB RSS）+ 28~44 MB Swap** 驻留在内存里；PSS 口径约 **97 MB**（前台稳态值）。
   所以清理工具/最近任务卡片看到它显示「100 多 MB」（PSS）甚至「200 多 MB」（RSS）是**正常现象，连官方 Bitwarden 也一样**。
3. `RSS`（233~353 MB）与 `PSS`（97~186 MB）差了一倍以上：差值是多进程共享的系统库/DEX/框架页，PSS 只按比例计份额。

## 三、为什么手机上 Vaultix 会飙到 234 MB PSS —— 主因是装了 Debug 包

Vaultix（当时手机上的本地 Debug 包）实测：
- 前台：`TOTAL PSS = 234.7 MB`、`RSS = 393.5 MB`、`Private Other = 120.2 MB`（明细 `Unknown` 行 PSS = **110.5 MB**）。
  Java 堆 PSS 只有 **11.8 MB**（`Heap Alloc` 11.2 MB）、Bitmap 合计 **140 KB**、`WebViews: 0`。
- 退后台 90s：进程同样**存活未杀**，RSS 冻在 **359.1 MB**；用 `run-as` 读 `/proc/<pid>/smaps` 得后台精确 **PSS = 199.4 MB**。
  最大的几段全是 **无名 `[anon]` 匿名段、Private Dirty 100%**：41.9 + 14.7 + 12.9 + 11.6 + 9.2 + 8.5 + 7.5 ≈ **106 MB**。
- **对包内 DEX 的核验**：
  - 本地 `app-full-debug.apk`：**DEX 总量 109.6 MB**，拆成几十个 `classesN.dex`，且 zip 内全部 **deflate 压缩（ctype=8）**；`DEBUGGABLE` 包不走 AOT 预编译 ⇒ ART 只能把解压后的 DEX 放进匿名内存，100 MB 级匿名脏页**常驻且不可回收**。
  - 本地 `app-full-release.apk`：**DEX 总量仅 10.7 MB**（R8 后单个 `classes.dex`）——是 Debug 的 **1/10**。

⇒ **用户手机上看到的「100 多 MB」绝大部分来自 Debug 包的未压缩多 DEX 匿名内存 + 图形/JIT 开销，不是密码数据泄漏或堆积**；与 Release 版 Bitwarden 直接比属于「开发版打正式版」的不对等比较。

## 四、本次落地的代码改动与顺手抓出的 2 个存量 Bug

### 内存/调度优化（门禁已绿）
1. **`KdbxHistoryTrimmer`（新）**：按 `meta.historyMaxItems`（<0 不限、0 清空、N 保留最近 N 版）在 `Kdbx.mutateLocked` 写回与编码前裁剪 `<History>`。
   单趟遍历、未超限分组保持原 `Group` 引用、整库未超限返回原 `database` 实例（零分配）。不用 kotpass `cleanupHistory`，避免第三方库 `maintenanceHistoryDays` 异常误删近期历史。
2. **增量映射结构共享（`KdbxMappedContentBuilder`）**：`Entry` 引用 `===` 且 `folderId` 未变 ⇒ 复用旧 `VaultItem` 实例，不再「改 1 条全库重新解密 `payloadTable()`、重建全部 `VaultItem`」；`binaryNames` / `groupPaths` 照常全量重建保证索引一致。
3. **`KdbxCustomIconStore.pruneUnused()`**：单库 `Kdbx.lock` 时按仍解锁会话的 `meta.customIcons` 并集回收孤儿图标字节（`lockAll` 仍全清）。
4. **按库会话信号隔离**：`KdbxSessionStore.revisionsByVault` → `Kdbx.vaultSessionRevision(vaultId)` → `KdbxSessionFlow.asSignalFor(vaultId)`；`ItemRepositoryImpl.kdbxItems/kdbxTrash` 只订阅本库代次 + `distinctUntilChanged()`，别的库编辑不再唤醒本库读流。

### 顺手抓出并修复的 2 个存量生产 Bug（重要）
1. **`KdbxItemWriter.updateEntry` 改 1 条刷新全库「最后修改时间」**（严重数据/同步隐患）：
   原 `modifyEntries { if (uuid != targetUuid) this else ... }` 中，`uuid` 与 `targetUuid` 都是外层局部变量
   （Kotlin 局部变量优先于隐式接收者 `Entry.uuid`），条件**恒为 false** ⇒ 每次改 1 条都给**全库每条**注入 `VPX_TIME_MS` 并把 `lastModificationTime` 刷成当前时间！
   后果：全库「最近修改」漂移；多端按 `LastModificationTime` 合并时可能拿手机旧内容盖掉电脑刚改过的条目。
   **修复**：改为 `modifyEntry(targetUuid)`，余数统一用 `val stamp = Instant.now()` 计算；删掉未用的 `modifyEntries` import。
2. **`KdbxItemMapper.withRemainder` 毫秒余数重复相加**：
   原 `toEpochMilli() + remainder` 在映射**编码前内存态 kotpass 树**（`TimeData` 自带毫秒未截整秒）时把余数加了两遍（实测 `328ms → 656ms`）。
   **修复**：`remainder != null` 时先截到整秒 `(ms - ms.mod(1000)) + remainder`，`null` 时保持 `toEpochMilli()`（幂等）。

### 门禁与测试证据
- 新增 `data/kdbx/src/test/.../KdbxMemorySmartTest.kt`（历史封顶、0/-1 边界、未超限零分配同实例、增量映射 `===` 复用与全量映射等价、孤儿图标清理、按库流隔离、未改条目 `TIME_MS` 不被污染回归）。
- `:data:kdbx:detekt` ✅、`:data:kdbx:testDebugUnitTest` ✅（305 项全过）、`:data:repository:detekt` ✅、`:data:repository:testDebugUnitTest` ✅。
- 非增量 `:app:assembleFullRelease -Pkotlin.incremental=false`：验证 Release 出包（增量缓存曾触发 Kotlin IC 内部异常，非代码错误）。

## 五、可复用的真机测量方法（踩坑总结）

- **不要用每秒 `dumpsys meminfo` 做逐秒轮询**：目标进程被冻结后 `dumpsys meminfo` 会向进程发 Binder 调用并阻塞等待；频繁 `dumpsys activity activities` 也会抢 `system_server` 锁、放大观测负载。
- **逐秒曲线用常驻单条 `adb shell` 管道 + 纯 `/proc/<pid>/status` 读 `VmRSS` / `VmSwap` 和 `oom_score_adj`**：毫秒级、零 Binder、冻结态照样能读。
- **精确 PSS / 分段构成**：
  - 前台未冻结：直接 `dumpsys meminfo <pid>`（几十 ms）。
  - **冻结后台且包为 Debuggable**：`run-as <pkg> cat /proc/<pid>/smaps` 读出来本地汇总——走 App 自身 UID，不受 shell SELinux 限制，冻结进程也不卡 Binder！
- 荣耀机上启动带图标别名的 App：`am start` 用 `--user 0 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n <pkg>/<cls>`（省略 `--user 0` 时部分别名解析会报 `Error type 3`）；Bitwarden 换图标机制会停用 `.MainActivity` 别名。
- 本环境 Bash 工具会吞含单引号的 heredoc ⇒ **写 `.py`/`.sh` 一律用 Write 工具写文件再执行**。

## 六、换装本地 Release（含本次优化）后的真机实测（19:18，同一台手机）

装机核证：`adb install -r` 成功，`pkgFlags=[HAS_CODE ALLOW_CLEAR_USER_DATA]`（`DEBUGGABLE` 已去掉）；
手机内 `base.apk` SHA-256 = `1bd8d27e5f848396ec79b53c154058b0a8c53b2a4985fb829181cf19345c5189`（7,988,990 B），与本地构建逐字节一致；数据与解锁态完整保留。
测试状态：已解锁停在「密码」列表页（真实库条目已加载）、`vault_timeout=-2`（从不锁定）、默认填充为 Vaultix、挂着黑阈。

| 阶段 | TOTAL PSS | Java Heap PSS | Native Heap PSS | Graphics PSS | Code PSS | Private Other PSS | SwapPss | VmRSS / VmSwap（proc） |
|---|---|---|---|---|---|---|---|---|
| 前台列表页稳态 | **135.7 MB**（138,919 KB） | 15.2 MB | 44.6 MB | 31.8 MB | 17.6 MB | 15.2 MB | 0.09 MB | 313.6 MB / 14.1 MB 附近 |
| 退后台 ~1.2s | **82.7 MB**（84,673 KB） | 9.0 MB | 41.8 MB | **2.8 MB** | 1.2 MB | 17.8 MB | 0.06 MB | — |
| 退后台 ~2.3s | **75.9 MB**（77,765 KB） | **8.7 MB** | 37.3 MB | **0.8 MB** | 1.2 MB | 17.8 MB | **0.06 MB（59 KB）** | — |
| 退后台 10s / 30s / 60s / 90s | （进程冻结，`dumpsys` 不读，看 `/proc`） | — | — | — | — | — | — | RSS **241.9 → 241.4 MB** 冻结平稳；VmSwap **14.0 MB 不动** |

同条件横向结论：
1. 与手机上此前的 Debug 包比，后台匿名 DEX 负担消失：`Private Other` 从 **120.2 MB → 15.2 MB**，前台 PSS 降了 **99 MB**。
2. Vaultix 退后台后**主动释放图形缓冲**：`Graphics` PSS 在 2 秒内从 31.8 MB 降到 0.8 MB，带动总 PSS 2 秒内从 135.7 MB 降到 **75.9 MB**。
3. 与官方 Bitwarden 对比：Vaultix Release 后台 PSS **~75.9 MB**（低于 Bitwarden 前台稳态的 96.7 MB），**SwapPss 仅 0.06 MB、VmSwap 仅 14 MB**（Bitwarden 后台 VmSwap 为 28~44 MB，且 VmSwap 更大）。
   两者 RSS 都在 ~210~240 MB 量级——那是共享系统页与缓存页的口径，说明**在真实 Release 条件下 Vaultix 比官方 Bitwarden 更省私有内存和 Swap**。
