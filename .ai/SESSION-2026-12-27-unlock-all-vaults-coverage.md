# SESSION 2026-12-27 · 快速解锁「全局门锁覆盖全部库」：新库/换库自动纳入修复 + 待纳入状态

> 用户三问（2026-12-27 10:07）：① 排查指纹 / PIN 在新库入库或老库变换后能否正常加载；
> ② 评估「把 PIN / 指纹提到最高层、由它们统管所有新老库」的方案；③ 现有 bug 是否与该问题相关。
> 结论：方向与既有「房子化」定稿一致，但实现只做了一半；用户随后确认「可以」按 P0 四项 + P1 清理开工。

## 1. 排查结论（修复前）

房子化模型：全局两把门锁（`house_lock_fingerprint` / `house_lock_pin`）只包**一把房钥匙**；
每个库一份用 房钥匙 软封装的**房间信封**（Bitwarden = 64B full key；KDBX = 主密码 + keyfile）。

| 场景 | 修复前 |
|---|---|
| 删除最后一个库后再加新库 | ❌ `removeRoom` 清空范围镜像，但 `QUICK_UNLOCK_SCOPE_CONFIRMED` 仍为 true ⇒ `autoEnrollUnlocked` 把空集当成「用户一个都不要」直接 return false |
| 冷启动后新增库 / 主密码解锁成功后 | ❌ `autoEnrollNewVault` 首行 `!houseKeyStore.isUnlocked` 就放弃；**Bitwarden `doUnlock` 成功路径完全没有补封房间信封的调用** |
| 开启快速解锁时接到的锁着 Bitwarden 库 | ❌ `prepareOne` 返回 `Failed("该库未解锁，请先用主密码打开它")` → 结果页列成失败 |
| 开启快速解锁时房钥匙不在内存 | ❌ 如实报「请先用指纹或 PIN 解锁一次」（保留） |

## 2. 本次改动（P0 + P1 同批）

### P0-1 去掉「范围为空 + 已确认」闸
- `LocalUnlockEnrollment.autoEnrollUnlocked`：删除 `quickUnlockScope().isEmpty() && isQuickUnlockScopeConfirmed()` 分支；
  现在只剩「已有房间短路」+「至少一把门锁存在」两道守卫，加上房钥匙/凭据可得性。
- `QuickUnlockController.startEnrollment`：不再 `confirmQuickUnlockScope(targets)`（旧写法会在房间还没封成时
  就把全部目标库预写进范围镜像 ⇒ "显示已纳入、实际没信封"）。
- `VaultixPreferences.QUICK_UNLOCK_SCOPE` 降级为纯展示镜像（真源 = 房间信封）；
  `QUICK_UNLOCK_SCOPE_CONFIRMED` 标记为已废弃（不参与任何判定，仅留键名认旧数据）。

### P0-2 Bitwarden 主密码解锁成功后自动补封
- `VaultRepositoryImpl.doUnlock` 两条成功路径（本地解锁 `unlockWithMasterKey` 命中、完整登录
  `login`/`loginWithTwoFactor` + `unpackAccountKey` 命中）在 `sessions.unlock(server, key)` 之后调用：
  `runCatching { localUnlockEnrollment.enrollJustAuthenticated(server) { null } }`。
  - 房钥匙在内存 ⇒ 立即封房间信封（`autoEnrollUnlocked` → `prepareOne` Bitwarden 用会话密钥）；
  - 房钥匙不在内存 ⇒ 如实跳过（`enrollJustAuthenticated` 自带守卫）；下次用主密码/指纹/PIN 解锁时再走。

### P0-3 房间信封真源 + 观察流
- `HouseKeyStore` 新增 `roomsVersion: StateFlow<Long>`（封/删/批量清房间都 `+= 1`），
  `roomVaultIds()` 已有。
- `LocalUnlockEnrollment.enrolledVaultIds()` / `observeEnrolledVaultIds()`：读 `houseKeyStore.roomVaultIds()`。
- `VaultRepository.quickUnlockCandidateVaultIds()`（死接口）移除，替换为
  `quickUnlockEnrolledVaultIds(): Set<String>`。
- 所有读镜像的判定改读房间真源：
  - `UnlockViewModel.candidateVaultIds`（顺带开其余库）
  - `AutofillActivity.prepareBiometricUnlock`（自动填充候选库筛选）
  - `QuickUnlockController.composeState` → `assemble(vaults, enrolledIds, …)`
  - `VaultListViewModel.quickUnlockSuggest`
- `VaultUi` 删除 `inScope` 字段（全库覆盖，不再有每库范围；`roomReady == false` 且门锁在 =
  待首次解锁后自动纳入）。

### P0-4 锁着的 Bitwarden 库记为「待纳入」而非失败
- `LocalUnlockPrepareOutcome` 新增 `Pending`：`prepareOne` 的 Bitwarden 分支 `sessions.keyOf(vaultId) == null`
  时返回 `Pending`（不是 `Failed`）。
- `QuickUnlockController`：`prepareFailureReason(Pending) -> null`；`pinFailureReason(SessionUnavailable) -> null`；
  `Dialog.Report` 新增 `pendingCount`（`pendingIds()` 去重收集 `prepareOutcomes Pending` + `pinOutcomes SessionUnavailable`）；
  结果页新增一行「待首次解锁后自动纳入 %1$d 个」（`quick_unlock_report_pending`）；
  `silent` 判据加 `pendingCount == 0`。
- `shouldRollbackLocks(..., anyPending)`：有库待纳入时不回退新开的门锁（否则用户「开了开关什么都没发生」）。
- `RoomResealRepositoryImpl`：`Pending` → `Failed("该库未解锁，请先用主密码打开它")`（重包路径没有可用会话密钥）。

### P1 移除每库 UI 语义
- `QuickUnlockController.enableForVault` 删除（原来只在库列表横幅使用）。
- `VaultListScreen` 的 `QuickUnlockBanner` 改为**只读**提示：标题「快速解锁已开启」、
  正文「此库将在解锁后自动纳入快速解锁，无需再次配置」、单按钮「知道了」（`action_dismiss`）；
  不再有「启用」按钮。`VaultListViewModel.quickUnlockSuggest` 改依 `localUnlockEnrollment.observeEnrolledVaultIds()`。
- `QuickUnlockDialogs.readyCount` 去掉 `inScope`；`quick_unlock_summary_partial` 改为
  「已对 %1$d/%2$d 个库生效，其余待解锁后自动纳入」。
- 删除不再使用的字符串：`quick_unlock_banner_text`、`action_enable`、`action_later`、`quick_unlock_vault_locked`。

## 3. 测试与验证

- `LocalUnlockEnrollmentAutoEnrollTest`（19 例）：旧「范围空 + 已确认 ⇒ 拒绝」改写为
  「范围镜像为空集且曾标记已确认 ⇒ 仍自动纳入」（mock 未打桩 `isQuickUnlockScopeConfirmed` ⇒ 读到即抛）；
  新增 `锁着的Bitwarden库_备料如实记为待首次解锁后自动纳入`、`已纳入集合读房间信封真源_不读偏好镜像`、
  `观察已纳入集合_房间版本变化时重查真源`；删掉已不存在的 confirmed 守卫桩。
- `QuickUnlockControllerTest`（22 例）：`assemble` 新签名；范围语义用例改为房间真源；
  新增 `有库待首次解锁时_不回退新开的门锁`（`shouldRollbackLocks` 改 `internal` 直测）。
- `VaultRepositoryBitwardenEnrollTest`（新文件，4 例）：本地主密码解锁成功 / 完整登录成功
  两条路径都 verify `enrollJustAuthenticated(vaultId, force=false, masterPasswordOf=…)`；
  关最后一把门锁清空范围镜像；另一把门锁还在不动镜像。
- `UnlockViewModelTest` / `VaultListViewModelQuickUnlockSuggestTest`：桩由 `quickUnlockScope` 改为
  `quickUnlockEnrolledVaultIds()` / `observeEnrolledVaultIds()`。
- 本地：全量模块单测（core:crypto / core:common / core:model / core:datastore / app / data:repository /
  data:bitwarden / data:kdbx / domain）**BUILD SUCCESSFUL**；`detekt` 全仓绿；
  `check_orphan_strings --gate`（114/114 未超基线）、`check_ui_hardcoded_text`、
  `check_orphan_state`、`check_production_safety`、`check_md_links` / `check_issues_index` /
  `check_no_fix_register` 均通过（`check_compile_smells` 仍是既有 4 处他文件误报）。

## 4. 已知边界 / 后续可做

- **不会凭空解库**：从未解锁过（如冷启动新增的 Bitwarden 库）时房钥匙不在内存，无法封房间信封；
  它在首次主密码解锁成功后自动补封。最坏情况下：指纹尝试失败 → 输一次主密码 → 当时房钥匙已在内存
  → 当场封好，此后永久自动。UI 用「待首次解锁后自动纳入」如实呈现，不报失败。
- 没有新增「待纳入」持久化标记：它由「有门锁 & 房间信封缺失」实时推导，不会与事实漂移。
- KDBX 的 `enrollPendingRooms` 式「其余库一次性补封」未单独抽出（`LocalUnlockFanout` / `openRoomWithEnrollFallback`
  已覆盖目标库；主密码解锁路径已覆盖 KDBX + Bitwarden 两型）。
- 旧的 `QUICK_UNLOCK_SCOPE_CONFIRMED` 偏好键仍可能留在旧设备上，但已无读取点；`QUICK_UNLOCK_SCOPE`
  仍会被写入作展示镜像（`syncScopeMirror` / `removeRoom` / 禁用最后门锁的清理）。

## 5. 提交与 CI

- 代码 + 测试：`955c4ce7`（main）；文档：`a4aaaaa1`（main，推送时两提交一起推，触发对 head `a4aaaaa1` 的 CI）。
- `Android CI (Debug)` run `52058734956` **completed / success**（作业页完成标签）；
  `AI docs consistency` run `52058735048` **completed / success**。
- preview Release 由 `Android CI (Debug)` 在单测通过后自动发布（`Publish Debug APK to preview Release`，
  `files: app/build/outputs/apk/*/debug/*.apk`，`fail_on_unmatched_files: true`）。
  本次收尾时本环境访问 GitHub 页面被限流 / 返回旧缓存（`releases/tag/preview` 仍显示上上版 `b2a9acf`），
  未能取到新 APK 文件名实证；以 GitHub Releases 页面为准（按约定为 `Vaultix-<7位短SHA>.apk`，
  标题 `v0.15.5-dev-a4aaaaa · Preview`）。
