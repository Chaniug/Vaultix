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

### P2 · 数据可靠性加固（都是小改动、各自独立）
1. **WAL `fsync`**：`data/repository/.../kdbx/KdbxWalStore.kt` 现在 `.tmp` + 原子改名，进程杀/重启安全，
   但物理断电极端瞬间未 `fd.sync()`；给 append 落盘补一行 `FileDescriptor.sync()` 焊死最后一条。
2. **Bitwarden 409 自愈**：`data/bitwarden/.../BitwardenSyncService` 遇 409 仅 `incrementRetry`，
   不刷新 `revisionDate`/rebase → 同条目被他端改过会 409 死循环推不上（不丢数据）；
   改成 409 后重拉基线并重推。
3. **ManualFillViewModel 边缘**：当前活跃库未开但其它库开着时可能短暂空列表
   （全仓 18 处 `observeUnlockedVaultIds` 已扫，只需修这一处）。
4. **`et_code` 验证码框识别**：21:36:40 日志中该 App 把验证码框标成 `UNKNOWN`，可按包名/资源 id 补规则。

### P3 · 性能 B 方案（讨论过、尚未实施，需先量化收益再动）
- B1 去 `observeAll` 前置 / B2 `distinctUntilChanged` / B3 日志白算 SHA-256 / B4 单条直查 / B5 轻候选投影。
- 注意与 P1② 的「轻候选投影」合并设计，别重复造两套。

### 已知非本轮引入、不要误判为回归
- `core:datastore` 3 例 `GlassPreferencesTest`/`VaultixPreferencesMaskNotesTest` Windows `renameTo` 失败（干净 HEAD 复现）。
- `lintFullDebug` 在 CI 为 `continue-on-error: true`；本地剩 `UnlockScreen.kt:120` 一条既有 Compose 提示。
