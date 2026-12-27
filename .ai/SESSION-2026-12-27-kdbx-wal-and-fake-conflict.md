# SESSION 2026-12-27 · KDBX 本地优先 WAL 写回与假冲突根治（第一批）

> 回答的问题：KDBX（尤其 OneDrive 网盘库）「新增条目本地不立即显现、上传进度要等本地完成才亮、点重试/拉取反被报冲突二选一」是怎么修掉的，以及防杀后台丢数据的 WAL 设计。
> 前置关联：[统一门锁与竞态批次](./SESSION-2026-12-27-unified-doorlock-keyring.md)、[竞态审计与原地秒切](./SESSION-2026-12-27-race-audit-and-unlock-polish.md)、[总施工单](../Docs/progress/kdbx-local-first-sync-merge-rework.md)。

## §1 用户痛点与根因实证

- 用户原话：新增 KDBX/OneDrive 条目「本地不能第一时间反映出来，上传进度要等本地完成才能看到」；同步冲突时「显示远程和本地冲突，让我重试或者再拉取之类的」。
- 根因 R-A1（本地不显现）：底层 `Kdbx.mutateLocked` 已先提交内存会话再编码，但 `KdbxItemRepository.create/update` 在 `serialWrite` 内**同步等待 `KdbxEncoder.encode`（换盐 Argon2）+ `persist`（写脏缓存 + `verifyWrite` 全库解码深比对）**跑完才返回。UI 按钮 `saving` 转圈把用户按在表单页，看不到已更新的内存列表。
- 根因 R-A2（进度滞后）：`ItemDetailViewModel.updateItem` 的乐观上传提示 `publishSyncStatus(PENDING_UPLOAD)` 写在 `updateItem` **返回之后**——底层晚返回几秒，乐观提示就被拖到几秒后。
- 根因 R-C1（pull 误报冲突）：`KdbxSyncRepositoryImpl.pull` 入口只要 `localChangedSinceLastSync` 为真（本地有未传完改动）直接返回 `Conflict`，不看远端内容是否真分叉；`retrySyncKdbx` 把它映射成「同步冲突请选择保留哪一版」。
- 根因 R-C2（内容对账永远不等 + eTag 假阳性）：OneDrive `eTag` 因文件项元数据（权限等）变化就会变；`resolveConflictByContent` 拿「**含本地未推新改动的当前会话**」与远端比指纹——本地只要加了一条就永远不相等，永远报冲突。`assertWritable` 又在 `REMOTE_CHANGED` 时拒掉本地保存让用户「重做这次修改」。

## §2 核心方案：加密预写日志（WAL）+ 后台合并落盘 + 基线指纹比对先推

### 2.1 WAL 快路径（先落盘小日志，再秒回列表）

1. 点击条目保存 → `serialWrite`（不可取消）内做参数/类型校验与放宽后的 `assertWritable`：
   - **先把本条操作（`KdbxWalRecord`）用 Android Keystore AES-GCM 密钥（专用别名 `vaultix_kdbx_wal_kek`）加密写入 `noBackupFilesDir/kdbx_wal/<hash>/<20位序号>.enc`**（临时文件 + rename 原子落盘，几毫秒；序号按目录最大序号递增分配，重启不撞号）；
   - 再调 `Kdbx.create/update/...` 的 `encodeImmediately = false` 分支：**只更新内存会话，不触发 Argon2 全库编码**；`create` 预分配固定 UUID（`kdbx-entry:<uuid>`）写入 WAL。
   - 立即返回 `VaultSaveOutcome.Queued`（实测整体几十毫秒级）→ UI 立即关页回列表、新条目已在内存会话中当场可见；UI **原有的**「拿到 `Queued` 乐观 `PENDING_UPLOAD` 进度上屏」自动即时点亮，无需改 VM 状态流。
2. 后台合并落盘（`flushPendingWal`）：
   - 单飞循环按库处理：记录待覆盖最大 WAL 序号 `coveredSeq` → 锁外调 `KdbxSessionFlusher.encodeAndVerifyLatest`（对最新内存会话跑一次全库编码并用**同一个不可变 `session` 引用**做往返自检，不受编码期间新改动干扰）；
   - 进入 `writeGate`（与 `serialWrite` 同一把锁）内做 **CAS 指纹复核**：若 `currentFingerprint != batch.fingerprint`（编码期间又有新改动）⇒ 丢弃本轮字节重编，**绝不旧字节盖新字节**；
   - 一致则调 `persistWalBatch`（写脏缓存沿用旧令牌 + `markLocalEdited` + 条件对齐推进基线 + `autoUploader.enqueue`；本地 SAF 直接 `source.write`）→ 成功后只删 `seq <= coveredSeq` 的 WAL 文件。**连改 N 笔合并为一次全库编码落盘**。
3. 防杀后台与防覆盖（安全闭环）：
   - **点保存后哪怕 0.5 秒划掉后台**：WAL 密文已在盘上；下次任何路径解锁该库，`startWalRecoveryObserver`（订阅 `Kdbx.unlockedIds` 差集，防自触发死循环）调 `recoverWalForVault` 按序号幂等重放（`forcedUuid` 已存在即跳过；无效目标跳过记日志）并后台合并落盘；
   - `KdbxCloudSyncCoordinator.hasUnsyncedLocalEdits` 已纳入 `walStore.hasPending`：只要盘上有未落正式缓存的 WAL，任何拉取/对账都视为本地有未同步改动，**绝不拉远端旧版覆盖**；
   - 锁库**无需阻塞等慢编码**，WAL 密文留盘，下次解锁重放；删除库 `removeVault` 同步清理该库 WAL 目录与废弃 Keystore 别名之外的文件。
   - 落盘临时失败有限退避自愈（最多 3 次），失败时保留 WAL 不回滚后续编辑、不写坏缓存。

### 2.2 假冲突根治与先推后拉

- `assertWritable`：`REMOTE_CHANGED` / `CONFLICT` 标签不再拒绝本地输入、也不重对齐基线（保留基线指纹供比对），远端新鲜度统一由条件写裁决。
- `KdbxSyncRepositoryImpl.pull`：删掉入口「本地脏就直接返回 `Conflict`」短路；本地有未推改动时先走 `sync(localChangedSinceLastSync = true)`（先推/对账），`NeedsReload` 才拉取。
- `KdbxSyncOrchestrator.resolveConflictByContent`：在原有内容对账之后、报冲突之前插入 `pushLocalWhenRemoteContentUnchanged`——下载远端真字节用 `KdbxContentProbe.fingerprintOf`（复用会话 bridge 解码、不替换当前会话）算明文指纹，**若远端明文指纹 == 上次同步基线指纹（证明只是 eTag 元数据假阳性，远端内容未变）**，直接以最新 `remoteNow` 作 `expectedVersion`（`If-Match`）条件写把本地最新改动推上去，写 `IN_SYNC` 返回 `Uploaded`；仅当远端明文相对基线真变了才报冲突（留给第二批三方合并）。

### 2.3 密文 Base 快照（为第二批三方合并备祖产）

- 新 `KdbxBaseSnapshotStore`（`FileKdbxBaseSnapshotStore` 写 `noBackupFilesDir/kdbx_base/<hash>.kdbx`，`.tmp` + fsync + 原子改名，密文落盘不破明文红线）。
- 只在真对齐时更新：`KdbxCloudSyncCoordinator.sync` 返回 `Uploaded` 且缓存已无 `pendingLocalEdits` 时存当前干净缓存字节；`resolveUsingRemote` 返回 `Downloaded` 时存刚拉到的远端字节。

### 2.4 范围与取舍说明

- 第一批未改 `KdbxAutoUploader.enqueue` 的并发 Job 返回契约（多处单测 `.join()` 依赖它）；上传频率收敛由「WAL 合并落盘减少 `persist` 次数 + `persistWalBatch` 批内合并 `autoUploader.enqueue`」承担。原同步 `persist`（分组/附件）一字未动以保留源码守卫；WAL 批走独立 `persistWalBatch`。
- 防回归源码守卫 `KdbxWriteDurabilityRulesTest` 已升级为：5 个分组/附件直接走 `serialWrite` + 5 个条目写全收口到 `submitEntryWal`（且验证 `walStore.append` 先于 `applyWalInMemory`）。

## §3 本地门禁与装机实证（2026-12-27 20:27 真实结果）

- `./gradlew.bat detekt`：10 模块 **0 findings**。
- 全量单测（不加过滤）：`:app` **990 例 0 失败**（Hilt `hiltJavaCompileFullDebug` 完整通过）；`:data:repository` **392 例 0 失败**（新增 `KdbxWalWriteBackTest` 3 例、`KdbxSyncPullFakeConflictTest` 2 例、`KdbxBaseSnapshotStoreTest` 2 例，共 7 例专项）；`:data:kdbx` **296 例 0 失败**。
- 静态门禁：生产安全、孤儿串（114/114 基线）、UI 硬编码、孤儿状态、多态塌二值全过。
- 出包与装机：`:app:assembleFullDebug` 成功（42,666,749 B）；20:27:25 `adb install -r` 覆盖荣耀 `BKQ-AN00` 成功；本地包与手机拉回包 SHA-256 双向一致：`8233d198a5ba989711ab356bbd656310402691c196e0e414a8461bedb03ccda7`。
- 当前工作区状态：第一批改动未 commit、未 push（基线 main `b1714909` 已推送且 CI 双绿）。批次 3（三方合并引擎 + 3B 双卡对比 Sheet + History 后悔药）待第一批真机手验后开工。

## §5 追加：第一批真机 WAL 实证 + 保存到库目标可用性修复（20:42 装机）

- 真机实证（20:29～20:32）：`KV2` 切 KDBX 195/388ms（`accelSkipped=true`）；`20:30:54.517` WAL 批落脏缓存
  88534B（`baselineKnown=true`），+1ms 排队上传、+3ms 起跑，`20:31:01.779` OneDrive 上传成功（第 1 轮 `Uploaded`）；
  全程 0 警告/错误、0 冲突弹窗、0 FATAL；`no_backup/kdbx_wal/` 已清空、`no_backup/kdbx_base/` 密文基线快照已生成。
- 顺手修复「只开目标库」下的 UI 错位：指纹解锁后其它库会话未开（`unlocked=false`），旧「保存到库」把它们
  一律置灰标「未解锁」。现 `SaveTargetVault` 区分 `unlocked` 与 `houseUnlockable`（房钥匙在内存且有房间信封），
  以 `selectable` 作为可勾选判据；`writeItemToTargets` 写前经 `openSaveTargetIfNeeded`（`ensureVaultUnlocked`
  走 KV2 房间秒开、不切活跃库）再写；真正无信封的库仍置灰如实提示。四处表单（条目/验证码/卡包/通行密钥）同步生效。
- 门禁与装机：`detekt`、静态门禁、`app` 全量单测（含新增 `SaveTargetHouseUnlockTest` 3 例）、`data:repository`
  单测、出包全绿；APK SHA-256 `f7186c635a6a70d0542a611f99b74a0b946bcde0747328612f8400d254ca3911` 双向一致，已装机。
