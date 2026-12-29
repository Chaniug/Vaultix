# 组合甲 / 乙 / 丙 施工前架构评估（2026-12-29）

> 方法：不在问题冒出来的那一层直接打补丁，先往上看**层间契约、数据所有权与生命周期归属**。本轮只做评估，未改业务代码。

## 〇、三组合共同的「往上层看」结论

| 组合 | 原先局部方案（在症状层改） | 往上层看到的真正根因 | 往上层改的稳定方向 |
|---|---|---|---|
| 甲 · 自动填充 | 列完 `List<ParsedField>` 后 `distinctBy` 去重 + `passwordId` 排除 `usernameId` | `AssistStructureParser` 把「视图节点」当字段产出，**同一个物理 `autofillId` 在字段表里可以有多个语义属主**；下游去重依赖 DFS 顺序（父容器总在孩子前面，留下的常是容器的宽语义） | 投影阶段就建立 **`autofillId → 唯一语义属主`** 契约：子目标有自身明确分类时容器不成为属主，且产出字段表对 `autofillId` 唯一 |
| 乙 · 上传与 KDBX 安全 | 只把 OneDrive / WebDAV 的读回核验删掉或挪后台 | 三处层间契约断层：① **自检证明断层**（WAL 已自检过的字节以裸 `ByteArray` 传给 `saveVia`，导致同一批字节做两遍全库 XML 解码比对）；② **写入原子性不分级**（OneDrive 单次原子条件 PUT 与分片会话共用同一套「下载整库读回」）；③ **锁与会话所有权分离**（锁在 `Kdbx.writeLocks` map、会话在 `KdbxSessionStore`，`lock()` 删锁对象导致双锁窗口） | ① 传递**带会话代次与自检证明的写入工件**；② 网络核验按**写入策略的原子性强弱**分级；③ 锁与会话生命周期内聚（**锁挂在 Session 实例上**，写前校验会话实例引用未变） |
| 丙 · 3B 三方合并 | 直接在打开的 `session` 上做合并、从 `VaultItem` 重建 Entry | ① 合并产物若就地改当前会话，与用户并发编辑/412 重试互相覆盖；② 从 `VaultItem` 领域模型重建 `Entry` 会**丢失插件字段与原生历史结构**；③ `Base` 快照是加密字节，需要锚定与 `remoteVersionToken` 对应的同一版本快照链 | 三方快照链对齐 + **保真锚定 kotpass 原 `Entry` 树修改**（UI 展示才映射 `VaultItem`）+ 合并候选库隔离构建、上传成功且会话未变才原子换会话 |

---

## 一、组合甲评估：自动填充防御 + 保存提示修复

### 1.1 子项甲-1：容器重定向归属（P0-1）

- **上层根因**：`AssistStructureParser.traverse` 对每个节点独立判断「要不要写进 `out`」，容器重定向把 `target.autofillId` 当自己的字段写进表，子节点又写一次。
- **方案（往上层落在投影契约）**：
  - `FillTargetNode`（`FillTargetResolver.kt`）增加带默认值的参数 `hasOwnClassification: Boolean = false`（现有 `FillTargetResolverTest.kt:173/184` 用命名参数构造，**加默认参不会破坏任何现有用例**）。
  - 投影 `project()` 计算子节点 `hasOwnClassification` 时**必须判 `classifyNode(child)?.hint != FieldHint.UNKNOWN`**，**不能判 `classifyNode(child) != null`**——因为 `HintClassifier.classify` 兜底永远返回 `UNKNOWN`（非 null）。若判错，`<form autocomplete="username">` 包无 hint 的 input（正常重定向场景）会被全部误杀。
  - `AssistStructureParser.resolveFillTarget` 返回的 `target` 若满足「`target != node` 且投影目标 `hasOwnClassification == true`」，容器不产出 `ParsedField`（容器本身 `autofillType == NONE` 不可填，丢弃无副作用）。
  - 保留兜底：`parse()` 汇总按 `autofillId` 归一（同 id 保留先出现的非重定向/高强度项）；`passwordId` 过滤 `usernameId` 保证双 id 恒不相等。
- **影响面与风险**：只改 `FillTargetResolver.kt`、`AssistStructureParser.kt` 两文件；不影响 `FillAssist` 主机规则分支；`TopBarBlurTest` 等规则测试不涉及。
- **测试**：现有 `FillTargetResolverTest` 全量回归 + 新增 5~6 条（容器抢已分类子框被拒 / 容器重定向给 UNKNOWN 子框保留 / 同 id 唯一 / `usernameId != passwordId`）。

### 1.2 子项甲-2：保存提示 `SaveInfo`（P1-3）

- **上层根因**：`AutofillSaveInfo` 只按「页面上找到了哪些 id」拼 `requiredIds`，没对齐 Android 框架对「表单提交完成事件」的触发模型（用户点登录直接跳走页面时，只有 `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE` 能通知系统补发 `onSaveRequest`）。
- **方案（确定性部分先上，高风险部分缓行）**：
  - 本期做：① 挂 flag 位 `1`（内部常量命名 `SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE = 1`，注释标明对应 API 35 `SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`，避免 `NewApi` lint）；② 没有可见密码框时不挂登录保存 `SaveInfo`（对齐 Bitwarden `SAVE_INFO_NO_PASSWORD_FIELD`，防纯账号页弹空密码保存）。
  - **本期不做 `FLAG_DELAY_SAVE`（值=4，跨屏延迟保存）**：它要求跨两个 Activity 窗口保留第一屏 username 字段并与第二屏合并，Bitwarden 自己也放在 feature flag 灰度后面；Vaultix 当前 `AutofillSaveInfo` 无跨请求字段合并支撑，贸然开启会出现「第一屏不弹、第二屏也没带账号」的漏保存，违背稳定性。
- **风险与门禁**：无 CI 源码脚本扫 `AutofillSaveInfo.kt`；现有 `AutofillSaveMatcherTest` 只测 matcher 不测 `build`，但建议为「无密码框返回 null / 有密码带 flag」补纯 JVM 单测（`SaveInfo.Builder` 在 JVM 单测需 Robolectric 或抽取「ids 与 flags 计算」纯函数单测，**推荐抽纯函数**，不引重型测试依赖）。

### 1.3 组合甲小结
- **工作量**：代码约 60~90 行（含纯函数抽取），单测 8~10 条；**风险低**，不碰同步、不碰锁库、不碰 CI 门禁锚点。
- **验收**：单测全绿 + 真机 QQ/Edge/电影猎手登录与保存各走一遍（重点观察「改密码后直接跳走能否收到保存提示」）。

---

## 二、组合乙评估：KDBX 上传提速与写入/锁库/内存安全包

### 2.1 先把「上传慢」的真实流水线时间构成摆清
本地一次新增后的真实链路（已读代码核实）：
1. 内存改 + WAL 落盘秒回（103ms）——**用户本地操作不被阻塞**（网络 IO 不在 `serialWrite` 写锁里，这点现状是对的）；
2. 后台 `drainOneWalBatch`：`KdbxSessionFlusher.encodeAndVerifyLatest` 编码 + **第 1 次全库解码比对自检** → 写入 `fileCache` 脏缓存 → 清 WAL；
3. `KdbxAutoUploader.drain` → `coordinator.sync` → `Kdbx.saveVia`：拿 `pendingLocalBytes()` 后**又做第 2 次全库解码比对自检**（`Kdbx.kt:1347` 对 `encodedBytes` 仍无条件 `verifyEncoded`）→ `PUT`；
4. `OneDriveKdbxFileSource.write` / `WebDavKdbxFileSource.write`：PUT 成功后**下载整库回来逐字节比对** → 才清脏标记、记 Base 快照、显示已同步。

⇒ 慢的主因不是编码（编码只有 1 次），而是**「2 次全库 XML 解码自检 + 1 次整库网络下载比对」串在一条流水线上**。只删最后一项，前面 2 次自检仍占大头。

### 2.2 子项乙-A：带证明的写入工件 + 按原子性分级的网络核验（#20 核心提速）
1. **消除重复自检（向上层补「工件证明」传递，不裸砍自检）**：
   - `KdbxSessionFlusher` 产出的已自检批次扩展为携带 `verifiedEpoch`（或指纹证明）；`persistWalBatch` 在写 `fileCache` 脏缓存时记录已自检字节的哈希/指纹。
   - `Kdbx.saveVia` 增加可选参数（或在 `KdbxEncodedBatch` 上判断）：当传入的 `encodedBytes` 与当前会话内容指纹一致、且属于已自检落盘批次时，**跳过重复的 `verifyEncoded`**；若不一致仍走原有「重编 + 自检」兜底——**安全防线一点没少，省掉的是同一字节同一会话的第二次全量解码**。
   - 注意：不动 `Kdbx.kt` 的 `mutateLocked` 函数体锚点（CI `check_kdbx_write_integrity.py` 用正则盯 `duplicateEntryUuids` 必须在 `KdbxSessionStore.put` 前且含「重复的条目标识」文案），`saveVia` 不在该门禁扫描范围，安全过门禁。
2. **OneDrive 按上传原子性分级核验**：
   - 事实：`OneDriveGraphClient.upload`（283 行）已按 `SIMPLE_UPLOAD_LIMIT_BYTES`（4 MiB）分流：你的库 ~88KB 走的是 `simpleUpload`（带 `If-Match` 的**单次原子 PUT**，Graph 服务端原子提交，成功响应已携带新 `eTag`/`size`/`lastModified`）；分片 `uploadSession` 才存在半截/并发干扰风险。
   - 现状 `OneDriveReadBackPolicy` 不区分两种路径，导致 88KB 的原子 PUT 每次都白下一次整库。
   - 方案：`OneDriveKdbxFileSource.write` 只让 `simpleUpload` 且 `!force`（带条件原子 PUT）且返回 `size` 一致时，**直接用 PUT 响应元数据确认版本、不再 `GET` 下载比对**；`chunkedUpload` 或 `force` 仍走原 `readBackPlan` 下载核验。同步扩展 `OneDriveReadBackPolicy` 参数与单测（保留「绝不画假成功」：无响应 size 或不匹配仍按原失败/下载分支走）。
3. **WebDAV Temp-MOVE 原子写（P0-2）**：
   - **关键落地坑先排**：WebDAV `MOVE` 响应体为空、**多数服务端响应头不带新 `ETag`**！若 MOVE 后直接返回 `versionToken = null` 或旧令牌，下次 `sync` 必报假冲突（`KdbxSyncOrchestrator` 拿持久化令牌跟远端比）。
   - 完整请求序列设计：
     - PUT 临时兄弟文件 `.vx-tmp-<uuid>.kdbx`（带 `If-None-Match: *`）；
     - `MOVE` 到正式路径（带 `If-Match: <expectedVersion>`；`Overwrite: T`）；
     - 取新令牌：优先读 MOVE 响应 `ETag` 头；没有则**补 1 次 `HEAD`**（只拿 header 0 下载流量，比旧 `GET` 整库省全部带宽），`HEAD` 不支持时才 `stat()`；
     - `finally` 用 `withContext(NonCancellable)` 在临时文件未被消费时 `DELETE` 清理，绝不在云端留半截临时垃圾文件。
   - **412 比 Keyguard 更谨慎**：Keyguard 在判非并发后做无条件 MOVE 重试；Vaultix 改为 412 时做一次轻量 `stat` 核对「远端当前令牌仍等于本次 `expectedVersion`」——相等（说明是服务端不吃 MOVE 条件）才无 `If-Match` 重试一次，不等（真并发写入）**直接抛 `KdbxFileConflictException` 拒写**，绝不覆盖他人改动。
   - 降级策略：`@Volatile` 记录 `moveUnsupported`（遇到 MOVE 501/405/412 且确认不支持后）→ 回退原 `precheck + DirectPut + verifyReadBack`（不支持原子条件写的路径不裸奔）。
- **测试回归面（必须如实说明）**：`WebDavKdbxFileSourceReadBackTest` 与 `OneDriveReadBackPolicy` 现有单测断言「成功后要读回」——需更新为「原子条件写路径免下载、弱条件/降级路径保留读回」的新契约，并新增 MockWebServer 用例覆盖 MOVE 无 ETag 头时 `HEAD` 兜底、412 真并发拒写、临时文件清理。

### 2.3 子项乙-B：锁库与会话写互斥所有权统一（P1-1）
- **往上层根因**：会话引用放在 `KdbxSessionStore`（map），互斥锁却放在 `Kdbx.writeLocks`（另一张 map），且 `lock()` 不走锁直接删锁对象——两把数据结构各自为生命周期做主。
- **为什么不直接「锁对象常驻不删」**：现有单测 `KdbxMutationTest.kt:182-187` 明确断言锁库后 `writeLockCountForTest() == 0`。
- **推荐架构解（锁随会话走 + 实例身份校验）**：
  - 把 `writeMutex: Mutex` 与 `epoch` 内聚进 `KdbxSession`（定义在 `KdbxOpener.kt` 的 `KdbxSessionStore` 同文件），废弃按 `vaultId` 外部查锁的方式：写者先取 `val session = KdbxSessionStore.get(vaultId) ?: return NotUnlocked`，然后 `session.writeMutex.withLock`；进锁后**复核 `KdbxSessionStore.get(vaultId) === session`**（同一实例才允许改，若期间锁库重开，map 里已是新实例，`===` 为 false 直接拒写旧写任务）。
  - 效果：两个不同会话实例天然各自持锁，**绝不会再有两把锁改同一个会话**；`lock()` 只需移除会话引用，不需要管任何锁 map，「双锁窗口」从结构上消失。
  - 自检语义：`KdbxSessionFlusher` 捕获异常时若 `KdbxSessionStore.get(vaultId) == null`，返回 `KdbxOpenError.NotUnlocked` 而非 `RoundTripFailed`。
  - **测试回归面**：`KdbxMutationTest` 的 `writeLockCountForTest()` 断言改为断言 `KdbxSessionStore` 内写锁生命周期（或更新 helper 实现与注释），并补「编码途中锁库/重开 → 旧写任务在写盘前被 `===` 拦截」并发测试。

### 2.4 子项乙-C：KDF 内存防爆统一收口（修正原方案防错层的部分）
- **往上层根因**：外部字节解码在 `KdbxOpener` 里**分散写了 4 处 `KeePassDatabase.decode`**（`179 / 243 / 290 / 330` 行），安全闸贴在这些调用点上必然漏新入口；KDF 派生虽然都过 `KotpassKdfBridge`，但没校验内存参数。
- **KDF 参数闸（确定有效、零风险）**：在 `KotpassKdfBridge` 统一入口校验 `KdfParameters.Argon2.memory`（**单位是字节**，kotpass `Argon2Kdf` 内部 `memory.toInt() / 1024` 才转 KB 块数）——上限用 `ULong` 直接比较（`minOf(512MB, availMem × 30%)`），**必须在 `toInt()` 之前比**，否则超大值溢出成负数绕过检查。超限抛专用异常映射解锁提示。`data:kdbx` 模块跑 JVM 单测即可覆盖。
- **输入流防爆闸（精确评估它能防什么、不能防什么）**：
  - 把 `KdbxOpener` 4 处 `decode` 收口到一个**私有 `decodeLimited(...)` 函数**，里面给 `inputStream` 套外层字节上限流。
  - **它防得住**：KDBX 外层块头虚报超大 `length` 诱导 okio `require(length)` 拉流/分配——因为外层密文流总字节数物理上不可能超过密文文件本身大小（上限设 `密文大小 × 2 + 1MB` 绰绰有余，正常块头开销极小）；
  - **它防不住**：内层 gzip 解压炸弹（几 KB 密文解出几个 GB XML）——内层解压发生在 kotpass `decode` 内部，外层 `inputStream` 计数看不到内层解压后的字节数！**原方案说「一个外层流同时防 gzip 炸弹」是不准确的**。
  - 内层解压上限若要根治需 kotpass 暴露压缩解码扩展点或升级支持 `Limits` 的版本（官方 0.13.0 无此参数）——本轮**不为防爆硬 fork kotpass**，先把 100% 有效的外层流上限与 KDF 内存闸做扎实，内层解压限制列为后续 kotpass 版本跟踪项。
- **CI 门禁安全**：`check_sensitive_cache_clear.py` 只扫 `VaultLockManagerImpl` 的 `sensitiveCache.clearAll()`（不扫 `Kdbx.lockAll`）；`check_kdbx_write_integrity` 只盯 `mutateLocked`；不碰这两个锚点即绿。

### 2.5 组合乙小结
- **工作量与风险**：涉及 `data:kdbx`、`data:repository`、`app` 三层约 8~10 个文件，代码净增/修改约 400~600 行，单测新增 15~20 条并更新 2 处既有测试契约（`KdbxMutationTest`、`WebDavKdbxFileSourceReadBackTest`）。**风险中等**（动到了上传写路径与锁，但每层都保留降级路径且测试回归点已提前摸清）。
- **预期真机收益**：消除上传前第 2 次全库 XML 解码自检 + OneDrive 88KB 小库免整库下载读回 + WebDAV 免整库下载比对，上传全链路耗时可量化对比（用 `logcat` 计时前后各测 5 次取中位数）。

---

## 三、组合丙评估：KDBX `3B` 三方合并（真分叉不赌数据）

### 3.1 往上层根因：三方合并不是「合并 XML 函数」，而是「版本链与生命周期状态机」
- **三方版本链对齐**（必须锚定同一版本链，否则 Base 错则全盘皆错）：
  - `Base`：`KdbxBaseSnapshotStore.load(vaultId)` 存的是**加密密文字节**（与上次确认远端持有版本一致），需要拿当前会话的 `credentials` + `bridge` 解码——用 `providerForDecode` 命中加速器，0 次额外 Argon2，但有一次完整 XML 解码成本（百毫秒级）；
  - `Local`：当前**内存会话最新明文状态**（含尚未落盘 WAL 的改动，**不能**只读磁盘缓存！）；
  - `Remote`：同步前刚 `readRemoteCurrent` 拉取的远端最新字节解码态。
  - 若 `Base` 为 null（冷启动后从未对齐过）→ 不猜基线，直接回退到双卡整库二选一，不强行三方合并。
- **保真约束（为什么不能从 `VaultItem` 重建 Entry）**：`VaultItem` 是映射后的领域模型，不包含全部 `CustomData` 细节与未知 XML 扩展。若从 `VaultItem` 新建 `Entry` 替换冲突项，会抹掉 KeePass 插件数据。
  - **推荐「展示与落地分离」**：冲突对比展示用映射后的 `VaultItem`（字段中文标签现成）；**真正应用合并时，在 Base 对应的 kotpass 原 `Entry` 对象上用 `withHistory { copy(...) }` 只改发生变化的字段**（复用 `KdbxItemWriter` 现有字段改写逻辑），未动字段、插件 `CustomData`、附件 `binaries` 一律原样保留。

### 3.2 三个里程碑的施工评估
1. **M1 · 纯合并引擎（建议先做，独立可验）**
   - 新建 `data/kdbx` 纯函数文件（不进 `Kdbx.kt` 避免 `TooManyFunctions`）：输入 `Base / Local / Remote` 三棵 `Group`（kotpass 不可变树）+ `historyMaxItems` 配置，输出 `KdbxMergePlan`（`autoMergedItems`、`conflicts: List<FieldOrEntryConflict>`、`deletionConflicts`）。
   - 吸收 KeePassDX 子算法时**翻译为 kotpass 不可变写法**（KeePassDX 是可变 `EntryKDBX.updateWith()`，不能照搬）：
     - History 合并：按 `lastModificationTime` 去重合并双方 `entry.history` + 败方快照，`copy(history = ...)` 后按 `historyMaxItems`（`0` 不留历史、`1` 保底、`-1` 不限制）裁剪；
     - 删除墓碑：上游 kotpass `Group` / `Meta.deletedObjects` —— ⚠️ 注意此前批次施工单记过一条红线「`meta.deletedObjects` 不存在」（指 Vaultix `Kdbx` 门面或 kotpass 特定入口不直接暴露便利属性，实际 kotpass `Meta` 字段名需先查 `sources.jar` 确认，如 `deletedObjects` / `deleted`）——施工前必须先核对 kotpass `Meta` 真实属性名，不能照抄 KeePassDX 的 `getDeletedObject()` API！
     - `CustomData`：kotpass `CustomData` 是 `Map<String, CustomDataValue>`，按 key 三方 diff 即可（比 KeePassDX 逐 item 时间戳简单且确定）。
   - 工作量：引擎 ~500~700 行 + **≥30 条 JVM 单测**，不碰 UI、不碰会话全局状态，风险**中低**。
2. **M2 · 双卡对比 Sheet（建议第一版收敛交互）**
   - 只做「冲突项整项二选一（保留本地 / 保留远端）+ 字段差异高亮列表」，**不做字段级手动编辑器**（字段级编辑会把状态与合并正确性复杂度翻倍，也违背你「操作要简单少点击」的原则）。
   - 「暂不决定」复用现有 `deferConflict` 状态机保持本地脏缓存与角标。
   - 工作量：Compose Sheet + ViewModel + 单测约 ~400~550 行，风险**中**。
3. **M3 · CAS 回写与会话原子替换闭环（全链路风险最高）**
   - 合并候选库**隔离构建**（不碰当前打开的 `session.database`）→ 编码自检 → 以合并读取时的 `remoteToken` 带 `If-Match` 上传（412 最多重拉重算 2 次，绝不 `force`）；
   - **并发编辑取舍（推荐简单正确解）**：合并应用到回写成功的窗口内，给该库挂一个短暂的「合并中写闸」（UI 提示「正在合并远端改动…」，预计 <1~2 秒）阻止用户此刻提交本地编辑——比起「后台合并 10 秒再处理期间产生的三次并发编辑重放」简单得多、也稳定得多；上传成功且确认当前会话仍是原会话（epoch / 引用未变）后，原子替换会话并保存新 Base 快照；
   - 合并途中 `lockAll()` → 立即中止合并并清零候选树明文，不遗留孤儿会话。
   - 工作量：回写闭环 + 并发取消测试约 ~300~400 行，风险**中高**（需真机多端分叉演练）。

### 3.3 组合丙小结
- **总工作量**：三个里程碑合计代码 + 测试约 **2000~2600 行**（全项目最大的一批新逻辑）。
- **必须分三次独立验收推进**：M1 绿了才做 M2，M2 装机手感满意了才做 M3；任何一个里程碑不达标都停在原地不会破坏现有同步链路（M1、M2 纯增量文件不接入主路径就是零风险）。

---

## 四、三组合的依赖关系、重叠面与推荐推进顺序

### 4.1 文件与资源重叠矩阵

| 组合 | 主要模块 | 与其他组合的文件重叠 | 与 CI 门禁的交互 | 总体风险 |
|---|---|---|---|---|
| **甲** | `app`（填充解析 / SaveInfo） | **与乙、丙零文件重叠** | 无（不碰 `.ai/tools` 锚点文件） | **低** |
| **乙** | `data:kdbx`（`Kdbx`、`KdbxOpener`/`Session`、`Flusher`）、`data:repository`（`ItemRepository`、WebDAV）、`app`（OneDrive） | **与丙在 `Kdbx` / 会话层有间接关联**（丙 M3 替换会话依赖乙-B 会话身份语义） | 已核实避开 `mutateLocked` / `sensitiveCache` 锚点 | **中** |
| **丙** | 新增 `KdbxMergeEngine.kt`（M1 纯增量）→ UI → `data:repository` 回写 | M1 **零重叠纯增量**；M3 与乙-B 会话实例替换逻辑强相关 | 不碰锚点 | M1 低 / M3 中高 |

### 4.2 推荐顺序（稳字当头，每一批都能独立装机验收）
1. **第一批：组合甲（P0 填充防覆盖 + 保存提示 flag）**——零依赖、与谁不冲突，先把「账号密码写同一个框」和「不弹保存」这两个日常体感风险收掉（1~2 小时出包验）。
2. **第二批：已拍板的密码库管理 D1 UI + 组合乙**（分开独立 commit）——乙内部的顺序建议：**先上乙-A 的「OneDrive 原子 PUT 免下载读回 + `saveVia` 已自检工件免重复自检」**（无并发风险、直接见效的提速），**再上乙-B「会话锁内聚」与乙-C「KDF 内存闸」**，最后上 **WebDAV Temp-MOVE**（跨模块验证面最大，单独一 commit 便于若个别 NAS 不兼容 MOVE 时精准回退，且其他改动不受影响）。
   - 提示：乙的提速部分做完后，丙 M3 的「合并后条件上传」也能直接受益于提速。
3. **第三批：组合丙按 M1 → M2 → M3 三步跨批次推进**——M1 纯合并引擎可以在第二批做完后立即写（纯文件不接入主流程，零线上风险），M2 UI 与 M3 回写再分批真机验收。

> 如果你希望最快看到「上传变快」，也可把**组合乙里的提速小项（OneDrive 原子 PUT 免下载读回 + `saveVia` 免重复自检）**单独提到第一批和组合甲一起做（只改 `Kdbx.saveVia` 判断与 OneDrive 两个文件，风险很小），把 WebDAV MOVE 与锁库重构放到第二批。这是比上述默认顺序更快的「先拿体感」路线。
