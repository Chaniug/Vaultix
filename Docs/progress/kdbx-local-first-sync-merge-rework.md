# KDBX 本地优先保存与智能同步合并改造 · 总览

> **状态**：✅ 第一批（批次 1 + 批次 2，实际落地采用加密 WAL + 基线指纹根治假冲突）已实施、门禁全绿并装机验证，已推送 main 并随 **v0.15.6** 正式发布、真机已验证（原 commit `cc5b1906`）；**3B 已拍板**，批次 3 待开工。
> **建立**：2026-12-27 · **基线**：`main` `b1714909`（统一门锁与竞态批次已推送，CI 双绿）。
> **配套文件**：
> - 冲突 UI 手机并排对比（可切场景 A/B 与深浅主题）：[`kdbx-sync-merge-conflict-ui-options-2026-12-27.html`](./kdbx-sync-merge-conflict-ui-options-2026-12-27.html)
> - 分批施工与测试矩阵明细：[`kdbx-local-first-sync-merge-batches.md`](./kdbx-local-first-sync-merge-batches.md)

---

## §0 用户痛点与已认同的方向

这章记录要解决的问题与已经达成共识的原则，防止施工时跑偏。

**用户原话（2026-12-27 真机反馈）**：
1. 「新加条目时，尤其是在 KDBX 上与 OneDrive 网盘连接时，增加一个条目再上传，感觉本地不能第一时间反映出来，上传进度要等本地完成才能看到，像是必须等云端反应了本地才会显现。这应该是一个一直存在、比较隐藏的小 bug。」
2. 「同步的时候远程和本地有冲突，它会显示远程和本地冲突，让我重试或者再拉取之类的，感觉这一步好像也是有一点问题的。」
3. 用户对「用 `If-Match` 412 裁决假冲突、按条目 UUID 合并而非全库二选一」明确回复「对的！！！！」，并要求博采众长（不只参考 Bastion）。

**核心心智模型（已与用户对齐）**：
- 「本地慢半拍」不是本地在等云端，而是 **UI 关页/进度发布被排在本地编码与全库自检之后**；
- 「总弹冲突逼选边」不是用户总在冲突，而是系统把「本地有改动还没传完」与「eTag 元数据假阳性」误诊成了分叉冲突；
- 解法总纲：**本地先见效（先回列表、进度立亮）→ 云端条件写先推后拉（412 裁决真假）→ 真分叉按条目 UUID 合并（永不库级二选一赌数据）**。

---

## §1 根因实证（逐条附代码坐标）

全部基于当前工作区真实源码逐行核对，不依赖猜测。

| # | 现象 | 根因与代码实证 |
|---|---|---|
| R-A1 | 本地新条目不能立即看见 | `Kdbx.mutateLocked`（`data/kdbx/.../Kdbx.kt:811`）虽已「先提交内存会话再编码」，但上层新建 `ItemsViewModel.createItem`（`ItemsViewModel.kt:831`）与编辑 `ItemDetailViewModel.updateItem`（`ItemDetailViewModel.kt:482`）均挂起等待 `create/update` 返回（含换盐 Argon2 全库 `encode` + `verifyWrite` 全库解码深比对）才发事件关页回列表。同文件 `deleteItem`（`:545`）早已改为「点下即发导航、后台 `NonCancellable` 写回」，新建/更新未对齐。 |
| R-A2 | 上传进度要等本地完成才看到 | `ItemDetailViewModel.kt:527` 的 `publishSyncStatus(PENDING_UPLOAD)` 写在 `itemRepository.updateItem(...)` **返回之后**；本地编码自检几秒没跑完，进度状态根本不发布。 |
| R-A3 | 上传前重复自检与边传边重编码 | `Kdbx.saveVia`（`Kdbx.kt:1298`）即使收到现成的 `encodedBytes` 脏缓存字节，仍再跑一次 `verifyEncoded` 全库解码比对；若期间用户又改了一笔（`:1301`），退回重新 `encode`（再跑 Argon2）+ 再自检。之后还要 `stat()` 预检 + PUT 上传，叠加 `KdbxAutoUploader.enqueue` 每次新起协程抢同一 `Mutex` 导致 `PENDING_UPLOAD` / `SYNCING` 状态来回抖动。 |
| R-C1 | 「重试/再拉取」被误导成二选一冲突 | `KdbxSyncRepositoryImpl.pull`（`KdbxSyncRepositoryImpl.kt:97-100`）只要 `localChangedSinceLastSync` 为真（含本地刚保存未传完、缓存 `pendingLocalEdits`）就直接返回 `Conflict`，不查远端内容是否真变。`retrySyncKdbx`（`ItemsViewModel.kt:591`）在 `NeedsReload` 分支调 `pull()`，把 `Conflict` 映射成 `items_sync_conflict_resolve` 提示或 `KdbxConflictDialog`（「覆盖选项会让另一边永久丢失」）。 |
| R-C2 | 假阳性 `REMOTE_CHANGED` 拦截用户输入 | OneDrive `eTag` 是「文件项元数据 + 内容」版本（`KdbxSyncOrchestrator.kt:559` 注释自述改权限/元数据也会变），假阳性标 `REMOTE_CHANGED` 后，`assertWritable`（`KdbxItemRepository.kt:326`）直接拒写抛 `StaleBaseline`，提示「请先同步，再重做这次修改」，用户敲好的密码被要求重输；去同步又撞 R-C1。 |
| R-C3 | 真分叉也只有库级覆盖二选一 | 现有 `KdbxConflictDialog` 只有「用本地覆盖云端（云端永久丢失）/ 用云端覆盖本地（本地永久丢失）/ 稍后」；无法做到只保留双方非冲突改动，迫使小冲突赌上全库。 |

> 注（查证后排除的嫌疑，防误传）：`KdbxSyncRepositoryImpl.resolveUsingRemote`（`:82`）已正确传 `discardLocalChanges = true`；拉取替换会话与内容对账（`replaceSession`、`adoptBaselineIfMatches`）已传 `bridge` 加速器且比的是明文内容指纹。这几处是健康的，改造时不要动它们的正确逻辑。

---

## §2 博采众长的设计来源与字节码核实

这一节记录方案从哪些项目借了什么，以及已在 kotpass 0.13.0 jar 上用 `javap` 核实的事实。

| 来源 | 借鉴的巧思 | 用于哪一部分 |
|---|---|---|
| **Bastion**（`reference/bastion`） | `mergeDatabasesForConflictResolution` 纯 kotpass 树操作：以 `remote` 为合并根、按 UUID 遍历 `base ∪ local`、分组路径 `groupPath` 保真、字段签名比对避开 `times` 噪音。 | 批 3 三方合并引擎 `KdbxMerger` 骨架（不经过 `VaultItem` 回转，避免丢附件与 `<History>`）。 |
| **KeePassXC**（`Merger.cpp` 与 Issue #14157） | 用条目 `<History>` 关系区分「线性演进」与「真分叉」，不盲信 `lastModificationTime` 大小（防设备时钟快几分钟把旧密码覆盖新密码）；Issue #14157 警示历史条数上限为 `0` / `1` / `-1` 时历史可能被截断丢弃。 | 线性/分叉判定规则；**History 只当后悔药，绝不当唯一留存**。 |
| **VazieKeep ADR 0023** | ① 冲突副本 UUID 由「原 UUID + 败者修改时间」**确定性派生**（不同设备各自合并也得到同一 UUID，重合并幂等，优于 Bastion 的随机 UUID）；② 修改时间打平时用内容哈希决胜保证多端收敛一致。 | 副本 UUID 生成、平局决胜与幂等性测试。 |
| **KeePassDX**（社区与官方文档） | 二进制密码库冲突绝不能向用户呈现「丢 A 还是丢 B」；本地缓存先秒开，远端后台合并。 | 冲突 UI 文案与交互红线（废除库级二选一丢数据措辞）。 |
| **Bitwarden Android**（官方架构） | 本地持久层立即更新驱动 `StateFlow` 上屏；云端同步由独立管理器与 `DataState` 状态流承载。 | 批 1 本地写回队列与上传状态机解耦。 |

**kotpass 0.13.0 `javap` 字节码核实结论**：
- 可用：`Entry.getHistory(): List<Entry>`（`copy(...)` 可写入 `history` 参数）、`TimeData.lastModificationTime`、`TimeData.locationChanged`、`Group` 树与 `recycleBinUuid`。
- **不可用（重要）**：`Meta` **没有公开 `DeletedObject` 删除墓碑集合的 getter**（其 `Set` 字段是 `MemoryProtectionFlag`）。因此**禁止**在合并里调用 `meta.deletedObjects`；删除判定改用「密文 Base 基线快照 + 条目分组归属（`recycleBinUuid` 回收站或存在与否）+ `lastModificationTime`」。

---

## §3 不可逆安全红线（违反任何一条立即停止施工）

这章回答：怎样做才保证用户数据一条不丢、明文绝不上盘？

1. **绝不丢弃或要求重输用户已敲的表单输入**：保存请求从点击那一刻进入**应用级写队列**后即视为已受理；前端转圈或报错不许吞掉表单内容，任何云端状态检查都放到本地受理之后异步处理。
2. **明文永不落盘**：本地缓存、Base 基线快照、合并临时产物只允许 `.kdbx` **密文字节**落盘在 `filesDir` 私有目录；锁库 `lockAll` 时内存会话、`bridge`、合并缓存的明文树照旧清零（密文基线快照本身不含明文，可留作下次合并祖先）。
3. **条件写 `If-Match` 不可绕过**：除用户在冲突界面明确拍板「用本地覆盖云端」（3A/3B 收敛后的保留人工覆盖兜底入口）外，所有上传必须带当前已知远端最新 ETag 做 `If-Match`；收到 HTTP 412 绝不自动 `force=true` 重传，只准重新拉取重合并（限次）。
4. **删除分歧保守偏向「不丢」**：凡不能 100% 确认是「本地已删且远端未再编辑」的条目（例如本地删除后远端又改过它），一律保留远端版本，宁可提示也不静默抹除远端的编辑。
5. **冲突界面禁止「库级赌输」措辞**：废除「永久丢失云端/本地那份改动」的主路径呈现；合并失败或中途取消时，原有本地会话与密文脏缓存原样保留，不产生半截合并状态。
6. **绝不碰发版与破坏性 Git**：改造只在 `main` 本地推进，未经用户点头不 push、不发版、不碰 `rele`。

---

## §4 批次划分与门禁

明细文件与测试矩阵见 [`kdbx-local-first-sync-merge-batches.md`](./kdbx-local-first-sync-merge-batches.md)。

| 批次 | 对应用户看到的哪一批 | 内容 | 状态 |
|---|---|---|---|
| 批次 1 | 第一批 · 体验止血 | 保存立即回列表（WAL 快路径秒回） + 后台合并落盘 CAS + 进度立亮 + 落盘前一次自洽自检收敛 | ✅ 已实施全绿装机 |
| 批次 2 | 第一批 · 假冲突根治 | `pull()` 拆清待传/冲突 + 远端明文=基线时带新 eTag `If-Match` 先推 + 保存不因 `REMOTE_CHANGED` 拒输入 + 密文 Base 快照维护 | ✅ 已实施全绿装机 |
| 批次 3 | 第二批 · 三方合并 | `KdbxMerger` 按 UUID 三方合并 + **3B（已拍板：双卡对比 + History 后悔药；3A 落选存档不施工）** | ⬜ 待第一批验收后开工 |

门禁纪律沿用项目铁律：三关（`detekt`、`compileFullDebugKotlin` / `test` 单测、`assembleFullDebug`）分开单跑；新增并发/合并代码一律补单测（含真 kotpass 读写往返）；`detekt` 禁加 `@Suppress` 豁免；完成后本地全绿再交用户验收。
