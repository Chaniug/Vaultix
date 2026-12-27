# 2026-12-27 深夜 · 「从不」档界面门禁回归、自动锁定弹窗重做与次日接力清单

> 本章回答什么问题：为什么又恢复了「进 App 验证身份」、它和 Bitwarden 的真实机制是什么关系、
> 本轮代码/装机/发版做到哪一步，**以及明天接着干的具体入口和顺序**。

## 1. 本轮结论（先读这段就能接上）

- 用户实机发现：Bitwarden 设「从不」、划后台后打开 App 要按一次指纹，但去其它 App 填充不用。
  查本机官方源码 `D:\Vaultix-refs\bitwarden-android`（2026-12-24 `master` `5065b15f`）得到闭环结论：
  - **Bitwarden 只有一个库锁态**（`VaultLockManager.vaultUnlockDataStateFlow`），主界面导航与自动填充
    (`VaultRepository` by `vaultLockManager`) 读的是同一个真源，不存在「填充有特权」。
  - `Never` 存 `null`，`checkForVaultTimeout` 第一条分支直接 `return`（不算时间、不建计时 Job）。
  - 另存 `userAutoUnlockKey`（普通 Keystore AES-GCM 加密的 SharedPreferences，无需生物识别），
    仅 `Never` 且解锁时写；**手动真锁 / 超时真锁 / 切离 Never** 时写 `null` 焚毁，**划后台不焚**。
    进程死后 `handleUserAutoUnlockChanges` 后台用 `InitUserCryptoMethod.DecryptedKey` 无感解库；
    自动填充专门等 `UNLOCKING` 结束（最多 500ms，`// relevant on startup for Never lock accounts`），
    而 `VaultUnlockViewModel.init` 不等就抢弹 `BiometricPrompt` 且页面离开不 cancel ——
    所以「进 App 要指纹、填充不要」在 Bitwarden 里更像 UI 抢跑的产物，不是刻意设计的双锁。
- 用户随后指出：**今天下午统一门锁之前**，Vaultix 本来就有「进入 App 时仍需验证」开关
  （`autoViewGateOnNever` / 旧 `AutoViewGate`，10 月 30 日按用户原话专门做的）。下午把它当「假锁」退役了，
  但用户要它从来不是为了省几十毫秒，而是为了**「防别人打开 App 偷看列表」+「填充不受影响」兼得**。
- **本轮拍板**（用户选）：照旧触发（**熄屏 + 清后台冷启动**，普通切后台不触发）、
  **默认开启并继承旧偏好**；开关位置按用户要求挂在「自动锁定 → 从不」选项正下方。

## 2. 落地代码（commit `0d3cf2b3`）

| 文件 | 作用 |
|---|---|
| `app/.../security/AppViewGate.kt`（新） | 全局单态界面门禁（`@Singleton`）：`isViewLocked: StateFlow<Boolean>` 唯一真源。熄屏广播 + `VaultixApplication.onCreate` 冷启动立门；开关关/切离 Never/房钥匙真锁跳变立即释放。 |
| `app/.../ui/rootnav/RootNavViewModel.kt` | 把 `viewGateLocked` 排在「已解锁」分支**之前**，收敛到解锁页；连条目详情深链也盖住，返回键无后门。 |
| `app/.../ui/unlock/UnlockHouseKeyGate.kt`（新） | 从 `UnlockViewModel` 抽出的房钥匙/门禁协同引擎：单飞 `Deferred` 等待 Never 恢复落定；恢复在途保持探测态 `null` 不抢弹指纹；门禁态绝不自动秒开；锁世代校验防真锁后复活。 |
| `app/.../ui/unlock/UnlockViewModel.kt` / `UnlockScreen.kt` / `DoorPane.kt` / `UnlockViewModelModule.kt` | 接入门禁；`shouldAutoPromptFingerprint` 允许门禁态自动弹指纹；门禁提示文案「验证身份即可返回，无需重输主密码」；指纹/PIN/密码/主密码过验统一调 `unlockView()` 仅撤门禁、不清房钥匙。 |
| `data/repository/.../HouseKeyStore.kt` / `NeverAutoUnlockCoordinator.kt` | `adoptRecoveredHouseKeyAtEpoch(bytes, expectedEpoch)` 防锁后复活；`houseKeyUnlockedFlow` + `awaitRestoreSettled(timeout)` 单飞恢复任务（超时只放弃等待、不掐死后台恢复）。 |
| `app/.../ui/settings/SettingsComponents.kt` / `SettingsViewModel.kt` / `UnlockMethodScreen.kt` / `strings.xml` | 自动锁定弹窗重做：两列紧凑选择卡 + 分组标签 + 按选中项显示提示 + 严格 `heightIn(max)` 限高（修底部按钮被顶出屏）；「从不」下挂 `autoViewGateOnNever` 开关卡，去掉刺眼大红砖；选「从不」时底部按钮为「完成」。 |

**关键纪律**：自动填充 / Passkey / TOTP **完全不读** `AppViewGate.isViewLocked`；
手动点「锁定」仍是真锁（焚 Never 信封 + 清零房钥匙 + 清门禁），之后填充也必须先解锁。

## 3. 验证与发版状态

- **测试**：`detekt` 全绿；`app` **1013** / `data:repository` **400** / `data:kdbx` **298** /
  `data:bitwarden` **139** / `core:crypto` **195** / `core:common` **194** / `core:model` **26** /
  `domain` **17** 全 0 失败（合计 2318 例）；`core:datastore` 3 例 Windows `renameTo` 失败为干净 HEAD 可复现的既有平台差异。
- **装机**：23:15:50 覆盖安装成功（只装未点），SHA-256 双向一致 `d97281511114258122801b9f268b8fda5d1d18740997d7a80439904a75ba2483`
  （44,025,585 B，安装包 `versionName=0.15.5`，正式包版本号见 `VERSION=0.15.6`）。
- **本地 commit 序列**（基于已推的 `b1714909`，共 6 个）：
  `cc5b1906` WAL/假冲突/切库预开 → `6924bf24` Never 恢复信封/保存目标 →
  `0e3cc8c7` Autofill/TOTP/Passkey/热路径 → `d4dddadc` docs 归档 →
  `0d3cf2b3` 界面门禁 + 弹窗 UI → `cfba6862` `VERSION=0.15.6`。
- **发版规矩**（读 `release.yml` 核实）：`main` 推上去等 `Android CI` + `AI docs consistency` 双绿；
  再 `git checkout rele && git merge --no-ff main && git push origin rele` 触发 `Android Stable Release`，
  版本号读仓库根 `VERSION`，**绝不能对已发布的同号 tag 重复推**（`0.15.5` 已发布，本轮已 bump 到 `0.15.6`）。
- **✅ v0.15.6 已发布（2026-12-27 23:32）**：`origin/main` `18edb635`（Android CI `52128871936` + AI docs `52128871998` 双绿）；
  `rele` 合并提交 `43ef114b`，`Android Stable Release` run `52129796201` success；`Vaultix v0.15.6` 已为 Latest，
  产物 `Vaultix-v0.15.6.apk` **7,947,186 B**、SHA-256 `fc3a50a1284fa46e563891ea38e972562aed683abdf14d840a99a18a3445a7da`、
  签名 `CN=Vaultix, O=Vaultix` 指纹 `7e6c8c07…1fd8`（与 v0.15.5 一致，可直接覆盖安装）。

## 4. 明天接力清单（按优先级，直接可开工）

### P0 · KDBX 批 3（已拍板 **3B**，第一批手验已过）
- **目标**：真分叉按 UUID 三方合并引擎 + 双卡对比 Sheet + `<History>` 后悔药。
- **已有底座**：`KdbxBaseSnapshotStore`（`kdbx_base/` 密文 Base 快照，上传干净成功/拉取成功时维护）、
  `KdbxWalStore`、`KdbxSessionFlusher`、密文指纹探针 `KdbxContentProbe`。
- **入口**：`Docs/progress/kdbx-local-first-sync-merge-rework.md`、`...-batches.md`、
  已拍板方案 HTML `Docs/progress/kdbx-sync-merge-conflict-ui-options-2026-12-27.html`。
- **别漏**：`historyMaxItems` 为 0/1 时的保底策略（至少留 1 份可回滚，防止「后悔药」被清空）。

### P1 · 填充冷拉起瘦身（「被强停后第一次」还能更快）
- **已证实耗时**：荣耀 `iAwareF[SystemManager]` force-stop 后系统重拉进程端到端 855~917ms，
  其中 **~645ms** 在进程创建 → 进入 `onFillRequest` 前（Hilt/Room/后台子系统初始化），
  列表组装仅 167ms；进程存活时 104~156ms。
- **具体动作**：
  1. 在 `VaultixApplication.onCreate` / `KdbxCloudSyncCoordinator` 识别「本次由 AutofillService/CredentialProviderService 拉起」，
     把 `resumePendingUploads`、`KdbxRoomPreWarmer`、房间预开等非填充必需后台任务推迟数秒或等主界面打开再启动；
  2. Bitwarden 式「先轻候选过滤（标题/URL/域名投影）再解详情与图标」，避免首帧解 214 条全量；
  3. 用户侧可选引导：荣耀「应用启动管理」手动管理并勾「允许后台活动」减少 force-stop 频率。

### P2 · 数据可靠性加固（前两项 ✅ 已于 12-27 23:50 完成）
1. **WAL `fsync`**（✅ 本地 commit `4dff2e61`）：`FileKdbxWalStore` 改为 `writeFileAndSync`（`write` → `flush` → `fd.sync` 再 rename，
   参考 `D:\Vaultix-refs\monica-android` 原子写），目录 fsync best-effort；补跨实例恢复与 fsync 接线单测（repo 402 全绿）。
2. **Bitwarden 409 / Vaultwarden 400 自愈**（✅ 本地 commit `cb40ed8a`）：
   - **新抓到的丢数据洞**：Vaultwarden `err!("...out of date. Resync the client...")` 默认 HTTP **400**（官方 Server 才是 409），
     旧代码把普通 400 放进 `DEFINITIVE_HTTP_CODES` **直接删队列弃单** ⇒ 改动只留本机！现已识别脱敏 body 里的
     `out of date` / `lastknownrevisiondate` / `resync the client`，归入保留队列分支（`errorBodyCache` 防 errorBody 二次消费）。
   - **409 零覆盖重推**：参考 keyguard `CipherConflictResolution`「无 Base 绝不盲推」——只有 `api.cipher(id).revisionDate`
     与本地行 `revisionDate` 相差 **≤1s**（Vaultwarden 容差内）才替换精确时间戳字符串重推 1 次，且**不带走任何远端字段**；
     服务端确比他端新改（>1s）时不重推、留队 `incrementRetry`；跨同步最多自动试 3 次（`retryCount < 3`）。
   - `data:bitwarden` **144 例全绿** + 两模块 `detekt` 与全项目 `detekt` 全绿。
   - 装机：23:49:48 覆盖安装（只装未点），SHA-256 双向一致 `4f51460b383628706c10f801c44213197cc308f895a2ff1fe0f6ecbfadbb112c`。
   - **未 push**：`4dff2e61`、`cb40ed8a` 两个 commit 在本地 `main`（基于已发的 `2fe30fd6`），`rele` 未动；发版需再 bump VERSION。
3. **ManualFillViewModel 边缘**（待做）：当前活跃库未开但其它库开着时可能短暂空列表
   （全仓 18 处 `observeUnlockedVaultIds` 已扫，只需修这一处）。
4. **`et_code` 验证码框识别**（待做）：21:36:40 日志中该 App 把验证码框标成 `UNKNOWN`，可按包名/资源 id 补规则。

### 本机参考源码地图（`D:\Vaultix-refs`，明天批 3 / 慢优化直接读）
- `bitwarden-android`（2026-12-24 master `5065b15f`）：`Never` 超时跳过、`userAutoUnlockKey` 信封、填充等 `UNLOCKING`。
- `keyguard-app`（KMP 双生态，同步/合并做得很讲究）：
  - `common/.../provider/bitwarden/sync/v2/CipherConflictResolution.kt`：三方合并 `ModelDiffUtil`（有 base）/ 无 base `RemoteFallback`
    + displaced secret 写回 passwordHistory 原则；
  - `common/.../provider/bitwarden/usecase/CipherMerge.kt` 与 `common/.../common/service/patch/ModelDiffUtil.kt`：逐字段合并树与差分实现；
  - `common/.../provider/bitwarden/sync/v2/keepass/KeePassWriteBackBuffer.kt`（+ `KeePassSyncCoordinator.kt` / `KeePassTreeSyncExecutor.kt`）：
    **Overlay 读（staged 覆盖 committed）+ `preImage` 改前快照捕获 + 最后一次 commit** —— 对我们批 3 三方合并祖先/后悔药与 WAL 合并编码极有用；
  - `feature/p2p-sync/.../merge/EntryMerger.kt`、`EnvelopeMerger.kt`：另一套纯逻辑合并参考。
- `monica-android`：`WebDavKeePassFileSource.kt` / `MdbxSyncSidecarStore.kt`（`.tmp` + `flush` + `fd.sync` + rename）与 KDBX 服务合并。
- `kotpass`：底层 KDBX 编解码与 `<History>` 结构（注意本仓库禁反射调私有 `encodeAsBinary` 换盐纪律）。

### P2.5 · KDBX 上传/下载慢因（23:16~23:23 真机日志实测，明天可接着优化）
- **时间线实锤**：WAL 秒回内存 72ms（`23:21:08`）→ 后台合并编码落脏缓存 **9.2s**（`23:21:17`，88KB）→
  自动上传 **6.0s**（`23:21:17.515 → 23:21:23.490`，上一轮 5.36s）；远端换缓存到 `replaceSession` **16.2s / 14.6s**
  （`23:22:45 → 23:23:01`、`23:19:01 → 23:19:16`）；另有一次 `23:17:18 → 23:17:38` 后台合并编码 `RoundTripFailed` 保留 WAL 待重试。
- **根因不是 88KB 带宽，而是串行往返 + 本地编码**：
  1. `KdbxSyncOrchestrator.sync` 先 `source.stat()` 取 eTag（OneDrive Graph 单次 1–2.8s，注释已记）；
  2. `OneDriveKdbxFileSource.write` 做 `graph.upload()` PUT 后**强制整份下载读回逐字节比对**（`verifyReadBack`，
     防「以为存好了其实没写进去」），再加 `CachedKdbxFileSource.write` 刷新令牌 ⇒ 一次保存 3~4 次串行 Graph RTT；
  3. WAL 后台 `KdbxSessionFlusher` 合并编码 + 全量 RoundTrip 自检（9.2s，偶发 `RoundTripFailed` 重试），
     荣耀 `iawared` 还把 `kdbx-kdf-shared` 标为高负载（43%）；
  4. 远端变更路径 `markStalePending`（`stat + download` 换缓存）→ `onRemoteChanged`（`markRemoteChanged + preWarmRooms`）
     → `replaceSession` 解密 217 条（Argon2 KDF）串在一起。已有缓存令牌短路「跳过整份下载」生效，没重复拉整库。
- **可优化方向（别牺牲安全）**：自动上传复用已知 eTag 少一次 `stat`；写后读回改为「分级/异步后置」（分片、重试、非条件写必验，
  普通 `If-Match` 成功可延后核验）；WAL 自检由全量 RoundTrip 改为轻量校验避免 9s/RoundTripFailed；
  `preWarmRooms` 与 `replaceSession` 错峰，别同时抢 KDF/CPU。
- **核查结论（12-27 深夜）**：上传链路实测只有 `stat` + `PUT` + 读回 `GET` 三次网络往返
  （`Kdbx.saveVia` 在 `expectedVersion` 非空时已不重复 `stat`，`CachedKdbxFileSource.write` 也不再 `stat`）。
  `sync` 开头那次 `stat()` 是 `localChanged/remoteChanged` 三态分流闸，**别盲目去掉**；剩余可省空间优先做上面的
  「写后读回分级/异步」与「WAL 合并编码去全量 RoundTrip 自检（注意 23:17:38 那条 `RoundTripFailed`）」。

### P3 · 性能 B 方案（讨论过、尚未实施，需先量化收益再动）
- B1 去 `observeAll` 前置 / B2 `distinctUntilChanged` / B3 日志白算 SHA-256 / B4 单条直查 / B5 轻候选投影。
- 注意与 P1② 的「轻候选投影」合并设计，别重复造两套。

## 5. 12-28 00:00~00:18 补充轮（WAL fsync / BW 400·409 / 品牌折纸 V 定稿，发版 v0.15.7）

- **加固落地与推送（✅ v0.15.7 已发布 Latest）**：本地 commit `4dff2e61`（WAL fsync）、`cb40ed8a`（BW Vaultwarden 400 out-of-date 防弃单 + 409 无损重推）、
  `7ff383fb` + `17352551`（解锁页徽记定稿）以及 docs 一并推送 main（`270d6bb3` CI 双绿），`rele` `d6e139d5` 发布 **v0.15.7**
  （run `52136844899` success，`Vaultix-v0.15.7.apk` 7,963,570 B，SHA-256 `18fc2b22b15174dcb96262cb6ed1ce50f792274ed15f2a8ff9c67255c854108f`，签名指纹与 v0.15.6 一致）。详档 `./SESSION-2026-12-28-release-v0.15.7.md`。
- **解锁页品牌徽记定稿**：不要底框、不要通用盾牌，采用**无底框镂空折纸 V**（新组件 `app/.../ui/unlock/VaultixFoldedV.kt`）：
  - 几何逐点与 `tools/icon` 生成的 `ic_launcher_foreground` 一致；按 V 自身 bbox（34×34，左上 (37,40)）居中缩放；
  - 墨阱用 `graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)` + `BlendMode.Clear` **真透明镂空**，不带背景补丁；
  - 外层保留 **80dp** 占位（整组居中位置不动），V 本体 **60dp**（用户认可放大，后续要微调只改 `size(60.dp)` 一处）；
  - 配色按背景 `luminance() < 0.5` 自适应：深底 = 白受光 `#FFFFFF` + 淡蓝 `#7690D4`；浅底 = 深海军蓝 `#1B2B63` + 淡蓝 `#7690D4`。
- **装机包（12-28 00:13 装机，只装未点）**：SHA-256 `58c9ffd2250755ec8ba45718927af664ccaab8ed8431d2b44cc88a9531005afe`。
- **00:00~00:01 真机日志复核（速度变快获用户体感确认）**：
  - 原地按需开库 **5 / 9 / 19 ms**；填充请求组装 **45 / 170 ms**；KDBX 新增 **75 ms** 返回、`baselineKnown=true` 一次通过、上传 **4.7 s**；
  - WorkBuddy 聊天「发消息…」输入框正确 `noFillTarget → 不响应`（不误弹）；内网 IP 走 `search fallback` 正常；
  - **新发现明日优化候选（P1 补充）**：冷启动后第一次切到 217 条 KDBX 库耗时 **6.09s**，因为**信封加速器盐尚未对齐**
    （`accelSkipped=false costMs=5938`），且 `KdbxRoomPreWarmer` 同时排队预热撞单并发 `Semaphore(1)` 的 Argon2，导致 4 个请求一起等锁；
    本轮跑完自动回填了信封（`refreshedEnvelope=true`），随后 **23:59:57 再开同库 `accelSkipped=true costMs=482`**（快 12 倍）。
    → **优化思路**：`VaultixApplication` 闲时（或 Never 恢复完成后）在 KDF 空闲窗口优先为**信封盐缺失/过期的房间**静默做一次「信封盐补齐」，
    并让用户手动切库请求对 `Semaphore` 有抢占优先级（避免预热任务排在用户点击前面）。

### 已知非本轮引入、不要误判为回归
- `core:datastore` 3 例 `GlassPreferencesTest`/`VaultixPreferencesMaskNotesTest` Windows `renameTo` 失败（干净 HEAD 复现）。
- `lintFullDebug` 在 CI 为 `continue-on-error: true`；本地剩 `UnlockScreen.kt:120` 一条既有 Compose 提示。
