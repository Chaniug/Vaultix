# 上游优秀项目对照评估报告（2026-12-29 · 供下一轮拍板）

> 对照对象：`D:\Vaultix-refs` 已更新至当日的 `bitwarden-android`（`f4bef55`）、`keyguard-app`（`04285ae53`）、`KeePassDX`（浅克隆 `e050077`）、`kotpass`（`4e0bd6b`）。
> 原则：每一项均核对过 **Vaultix 当前代码** 与 **上游具体实现**，标明谁更好、谁更差、优点与缺点分别是什么。本轮只出评估，未改业务代码。

## 一、按优先级排列的可借鉴改动（Vaultix 存在缺口 / 短板）

### P0-1 · 自动填充：容器重定向抢子框 id 与字段表未去重
- **Vaultix 缺点（现状证据）**：
  - `app/.../autofill/parser/AssistStructureParser.kt:216-237`：容器自身不可填但 `classified != null` 时，下钻第一个可填子节点 `target` 并写入 `ParsedField(id=target.autofillId, hint=容器分类)`；紧接着 `240-245` 行继续递归子节点，子节点自己认出语义后会**用同一 `autofillId` 再写一条**。
  - 准入闸 `EditableNodePolicy.kt:66` 规定「含标准 `autofillHints` 即放行」，容器可过闸（如 `<form autocomplete="username">`、带 hint 的 ViewGroup）。
  - 下游无去重、无互斥：`AutofillDatasets.targetIdsFor`（`AutofillDatasets.kt:312`）直接 `.map { it.id }`；`usernameId` / `passwordId`（`AssistStructureParser.kt:91-92`）各自取第一个匹配项——极端情形下 `usernameId == passwordId`，一次填充互相覆盖。
- **上游优点**：Bitwarden `45b356f` 与 `AutofillParserImpl.kt:556-626` 双层防护——下钻子节点若 `hasOwnHint`（自己能分类）容器直接返回 `null` 不抢；遍历时用 `claimedAutofillIds` 保证一个 `autofillId` 只被非 Unused 视图认领一次。
- **落地方案与成本**：① 下钻目标自身能 `classifyNode != null` 时容器不产出字段；② `parse()` 汇总按 `id` 去重；③ `passwordId` 过滤掉 `usernameId` 保证双 id 恒互异。约 25~40 行改动 + 5 条 JVM 单测，纯解析层、零网络/锁态风险。

### P0-2 · WebDAV 上传：改「临时兄弟文件 PUT + 原子 MOVE」，去掉整库下载读回
- **Vaultix 缺点（现状证据）**（`WebDavKdbxFileSource.kt:201-269`）：
  - 直接 `PUT` 覆盖正式 `.kdbx` 文件：若服务端不支持 `If-Match` 或上传中途断网，正式库文件可能已被撕成半截，事后 `verifyReadBack` 只能「发现坏了」而无法挽回。
  - 每次 `expectedVersion != null` 都先 `precheckVersion` 发一次 `stat`（多 1 RTT），PUT 后再 `GET` 下载整库逐字节比对——WebDAV 三次往返，大库流量翻倍（#20 上传慢主因之一）。
- **上游优点**：Keyguard `KtorWebDavClient.kt:545-720` 的 `publishViaTempMove`——
  - 先 PUT 到同目录临时兄弟文件 → 核对临时文件 size（不下载内容）→ 写前复查目标 ETag → `MOVE` 原子替换正式文件（元数据操作瞬间完成，永不撕裂正式库）；
  - 对 MOVE 返回的 412 做歧义消解（区分真并发冲突 vs 服务端不支持条件 MOVE，缓存 `conditionalMoveUnsupported` 标志）；
  - `finally` 中用 `NonCancellable` 清理未消费的临时文件，不留云端垃圾；不支持 MOVE 才降级 `DirectPut` 并记忆 `moveUnsupported`。
- **Vaultix 落地方案（结合我方「绝不误覆盖」原则微调）**：
  - 实现 `TempMove` 写策略：PUT 临时文件（`If-None-Match: *`）→ 轻量 `stat` 核对临时 size → 带 `If-Match` 条件 `MOVE` 到正式路径 → MOVE 成功即返回新版本令牌，**删除主路径的整库下载 `verifyReadBack`**。
  - MOVE 收到 412 时**比 Keyguard 更谨慎**：Keyguard 在判非并发后会做无条件 MOVE 重试；Vaultix 只在轻量 `stat` 确认「远端版本仍等于本地基线」时才允许去条件重试一次，真并发直接抛 `KdbxFileConflictException` 拒写，绝不强盖。
  - 保留 `finally` 非取消清理临时文件与 `moveUnsupported` 降级缓存；用 MockWebServer 补 4 类单测（MOVE 成功无 GET 读回 / 412 真并发拒写 / MOVE 不支持降级 DirectPut / 失败清理临时文件）。
- **收益**：WebDAV 上传从「3 次大请求 + 整库下载」变成「PUT 临时 + 瞬时 MOVE」，既快又不撕正式文件。

### P1-1 · 锁库与进行中写/编码的并发边界
- **Vaultix 缺点（现状证据）**：
  - 锁对象双身份窗口：`Kdbx.kt:771` `mutate` 用 `lockOf(vaultId).withLock`；而 `Kdbx.lock(vaultId)`（1225-1228 行）**不拿该写锁**，直接关会话并 `writeLocks.remove(vaultId)`。线程 A 持 M1 改会话途中 B 锁库移除 M1，线程 C 再进来 `getOrPut` 建 M2——A 持 M1、C 持 M2 两把不同锁并发进入临界区。
  - 语义误报：后台 `KdbxSessionFlusher` 编码中用户锁库，`bridge.wipe()` 使自检解码抛「钥匙坯会话已锁定清零」，被 `KdbxRoundTrip.kt:152` 归入 `mismatches`（报成「编码结果无法解码」/ `RoundTripFailed`）——用户主动锁库被记成库损坏。
- **上游优点**：Keyguard `c25e0f1f2` 的 `CloseActions`（owner 关闭后新增 close 动作立即执行、全部执行不中断、`addSuppressed` 汇总异常）+ `VaultSessionScope` 关闭时取消会话作用域内全部挂起任务。
- **落地方案**：引入**会话代次 `sessionEpoch`**（每次开库递增）——`mutate` 与 `drainOneWalBatch` 在编码前记录 epoch、写盘 CAS 时同时核对 epoch 未变，变则按「已锁库」丢弃旧结果；`writeLocks` 锁对象不在 `lock()` 中立即移除（改为只清会话，锁对象常驻或仅空闲时回收），消除 M1/M2 双锁窗口。自检异常时先判 `!Kdbx.isUnlocked(vaultId)`，锁库返回 `KdbxOpenError.NotUnlocked` 而非 `RoundTripFailed`。补锁库与写并发竞态单测。

### P1-2 · 外部 KDBX 文件的内存防爆闸（KDF 内存 + 块/解压上限）
- **Vaultix 缺点（现状证据）**：
  - 使用官方 `app.keemobile:kotpass:0.13.0`（已读其 `sources.jar` 的 `ContentBlocks.kt`）：读块只判 `length > 0` 就 `readByteArray(length)`（okio `require(length)` 先按声明长度把字节拉进 Buffer 再分配数组），**没有 `maximumBlockSize` 上限**；gzip 解压也无输出字节上限。
  - `KotpassKdfBridge.java:79-92` `runKdfGated` 直接按文件头 `KdfParameters.Argon2.memory` 分配派生工作区，**无内存参数上限**；且 `KDF_GATE.acquireUninterruptibly()` 不支持取消，锁库后已排队的后台预热 KDF 仍会排队算完。
- **上游优点**：Keyguard 专门 fork kotpass 加入 `limits.maximumBlockSize`（`ContentBlocks.kt:242`）；KeePassDX 有 `Limits.kt` 按可用内存限制 KDF（其 `591993f` 把比例调到 98% 过激，**不建议抄比例**）。
- **Vaultix 落地方案（零 fork、零改 kotpass）**：
  - 在 `KdbxOpener` 给 `decode` 的 `inputStream` 外套一个**累计读取字节上限 `FilterInputStream`**（如 `min(512MB, maxOf(128MB, 密文大小 × 64))`，超限立即抛 `IOException`）——上游 `require(length)` 拉流立刻被中断，同时挡住超大块虚报与 gzip 解压炸弹；
  - `KotpassKdfBridge.runKdfGated` 执行前校验 Argon2 `memory` 参数 ≤ `min(512MB, 可用内存 × 0.30)`（上限函数可注入便于纯 JVM 单测），超限抛专门异常并映射为解锁页明确提示，替代 `OutOfMemoryError` 闪退；
  - 后台预热在 `deriveShared` 入队前复核取消/锁库标记。

### P1-3 · 保存提示 `SaveInfo` 补 flag，修「App 跳转后从不弹保存」
- **Vaultix 缺点（现状证据）**：`app/.../autofill/save/AutofillSaveInfo.kt:31-50` `SaveInfo.Builder` 未设任何 `flags`；`ids` 只含 username 也会构建 `SAVE_DATA_TYPE_PASSWORD` 的 SaveInfo。在原生 App 输入完直接 `finish` 登录页跳首页的场景，系统不会触发 `onSaveRequest`，导致改密码/注册后 Vaultix 不弹保存提示。
- **上游优点**：Bitwarden `SaveInfoBuilderImpl`（`45b356f`）对所有登录 SaveInfo 开启 `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`（常量值 = `1`，API 35 公开常量名，flag 位早期系统已识别，Bitwarden 不判 SDK 直接 `setFlags`）；分步登录首屏（仅账号无密码）默认不建 SaveInfo，只有显式延迟保存（`FLAG_DELAY_SAVE` = `4`）时才建，避免弹出空密码保存。
- **Vaultix 落地方案**：用内部数值常量 `SAVE_FLAG_ON_ALL_VIEWS_INVISIBLE = 1`（注释写明与 `SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE` 同源，避免 `NewApi` lint 告警），`SDK_INT >= O_MR1` 设置该 flag；无可见密码框时不挂登录 `SaveInfo`（与 Bitwarden `isUsernameOnlyLogin` 判据一致）。`FLAG_DELAY_SAVE` 跨屏延迟保存留二期真机灰度验证。

### P2-1 · KDBX `3B` 三方合并直接吸收 KeePassDX 的三个子算法
- **Vaultix 现状与路线对比**：Vaultix 规划的是「Base 三方比对 + 双卡人工拍板 + CAS 回写」，比 KeePassDX 纯 `lastModificationTime` LWW 自动合并**更稳、不赌数据**（见第二节）；但合并内部子算法尚未实现，KeePassDX 的 `DatabaseKDBXMerger.kt` 可直接提供经过大量用户验证的子逻辑：
  1. **`<History>` 历史合并去重 `addHistoryFrom`**（第 530-556 行）：按 `lastModificationTime` 去重合并两边历史，败方当前版本也追加一份历史（`copyHistory = false` 防历史套历史），合并后在 KeePassXC 中完整可回溯；
  2. **删除墓碑与修改时间判定**（第 320、361、502 行）：比较 `deletedObject.deletionTime` 与 `entry.lastModificationTime`——区分「两边都没改、被另一端删除」（可直接执行删除）与「本端在远端删除后又修改过」（必须弹双卡让用户选保留修改还是接受删除），防「已删条目复活」和「误删新修改」；
  3. **`CustomData` 按子项时间戳合并与附件流式复制**（第 415、475 行）：扩展插件数据按各 item 时间戳合并而非整条覆盖；附件复制按块流式读写并做内存余量检查。
- **配套红线保持**：`historyMaxItems`（0/1/-1）裁剪、`If-Match` CAS 基于合并读取的 `remoteToken`、412 不 `force` 强推。

### P2-2 · 原生非 WebView 输入框的 `contentDescription` 弱信号召回（可选）
- **对比现状**：Vaultix `formSignalOf` 刻意不含 `contentDescription`，避免了 Bitwarden `b7c1dd1` 的误判坑，但对「原生 App 无 id 无 hint、只有无障碍提示如 `手机号/邮箱`」的独立输入框召回为 UNKNOWN。Bitwarden `hasUsernameContentDescription`（限 `isInputField`、非密码 inputType、描述不含密码词）正好补缺。
- **建议**：如做，仅限 `htmlInfo == null` 且 `isEditableNode == true` 的原生输入控件、不含密码词，`SignalStrength.LOW` 兜底；优先级放最后，单测须覆盖「带密码词的描述不误判」。

---

## 二、Vaultix 比上游做得更好的地方（优点明确，不建议降级对齐）

| 领域 | Vaultix 优点（代码证据） | 上游对照与不足 |
|---|---|---|
| **KDBX 写入即时性（WAL 本地优先）** | 编辑内存即时生效 → 加密 WAL `fsync` 落盘即返回（实测 **103ms** 级），UI 列表立即反映新增/修改；后台合并编码落脏缓存再上传；信封盐写后刷新，冷启动首切实测 **326ms** | KeePassDX / kotpass 传统写入每次走全库序列化编码（含 KDF）写文件流，用户写操作阻塞在整库编码上；Keyguard 标准 KDBX 写入同样全量重写。方向绝不能回退，只需优化 #20 的后台核验与网络段 |
| **Bitwarden 并发同步触发处理** | `BitwardenSyncOrchestrator.process`（145-160 行）在 `mutex.withLock` 原子区内判 `rt.isRunning`；并发触发**不丢弃**，而是按 `higherPriority` 合并理由并在当前轮跑完后回放（保住手动 `force` 等语义） | Bitwarden 官方旧版 `if (!syncJob.isCompleted) return` 非原子竞态；11-11 修复 `48a8ae6` 改为 `syncMutex + syncDeferred`，但策略仍是**后来的并发 sync 直接丢弃**（可能丢 force 触发）。Vaultix 更优 |
| **空库 / 数据骤减保护** | `EmptyVaultProtection.kt`：本地有数据而服务端返回 0 条**阻止同步交用户确认**；数据量骤减 >50% 同样拦截警告 | 官方 Bitwarden `VaultSyncManagerImpl` 未见对应比例防清库拦截，服务端异常返回空即按真同步处理（Vaultix 此设计源自 Keyguard/Bastion 安全策略） |
| **界面门禁与填充解锁解耦** | `AppViewGate` 只立冷启动/熄屏后的界面门禁，填充与 Passkey 走 Never 房钥匙恢复，不受界面门禁阻断；12-28 手测 QQ/电影猎手/Edge 热态组装 **10~61ms** | 用户曾实测 Bitwarden Never 档体验反复要求解锁；KeePassDX 的键盘填充路径最近还在修 AppId 检测与任意数据填充问题（`0c1ef3f` / `c02e342`） |
| **Passkey 安全与算法覆盖** | `PasskeyOriginPolicy.check` 含 `rpId` 后缀从属 + 公共后缀宽度两层校验；ES256 / ES384 / ES512 已在 12-25 支持（`PasskeyCreateAlgorithm`） | KeePassDX `5227016` 在 12-16 才加 ES384/ES512（Vaultix 已提前落地）；其 #2857/#2858 手动 Passkey 签名 origin 丢失问题在 Vaultix 链路结构下不存在 |
| **KDBX 历史与重复 UUID 防护** | `KdbxItemWriter` 已用 kotpass `withHistory` 留原生历史、`KdbxEncoder` 直接改原对象树编码（不丢未知字段/历史）、`Kdbx.kt:811` 写前拦截重复条目 UUID（已对齐 KeePassDX #2716） | 不需要再去上游「补」这些——早已做过。仅上游 `<History>` 合并子算法值得 3B 吸收 |

---

## 三、明确不建议借鉴的（缺点或不适用）

1. **Keyguard P2P 账号 / relay 中继 / 便携模式 / 原生库设备详情与活动日志**：核心前提是「有后端中继与多设备账号配对」，与 Vaultix「无服务器、无账号」的隐私定位直接冲突。
2. **KeePassDX 纯时间戳 LWW 自动合并替代人工双卡**：优点是全自动无需用户介入；缺点是**依赖设备时钟准确**——手机时间被改快几分钟就会把另一端刚改的密码静默盖掉，违背 Vaultix「绝不赌数据」。只借其子算法，路线坚持我方双卡 + CAS。
3. **KeePassDX KDF 内存 98% 动态上限**：多任务手机后台极易触发 LMK 杀进程；保持保守安全上限。
4. **Bitwarden `10d7633` 拼 assetLinkUrl 的 rpID 修复**：修的是 `passkey-rs` SDK `Origin.Android` 路径，Vaultix 自签 `clientDataJSON` 不经过该代码路径。
5. **Bitwarden 订阅 / reverse Premium trial / Desktop AutoType / Send 权限策略**：业务模型不同，无对应物。

---

## 四、下一轮评估可选组合（供用户圈选）

> 另注：已拍板的「密码库管理 D1 合并 UI」代码尚未动工（仅 HTML 定稿），可与下列任一组并行或随后落，建议 UI 与数据安全逻辑分 commit 验收。

- **组合甲 · 自动填充防御与保存修复包（P0-1 + P1-3，可选加 P2-2）**：改动全在解析/填充层，单测友好，1~2 小时可装机验收。
- **组合乙 · KDBX 写入安全与 WebDAV 上传提速包（P0-2 + P1-1 + P1-2）**：把 WebDAV 临时 MOVE、锁库代次闸、内存防爆闸一起收掉，直接兑现 #20 提速与数据安全。改动面在 `data:kdbx` 与 WebDAV 来源层，配 MockWebServer + 并发单测。
- **组合丙 · P0 批 3 `3B` 三方合并开工（P2-1 落地）**：按 M1（纯 `KdbxMerger` 引擎 + ≥25 单测）→ M2（双卡对比 Sheet + History 后悔药）→ M3（CAS 回写闭环）三个独立里程碑推进，不中途跨步。
