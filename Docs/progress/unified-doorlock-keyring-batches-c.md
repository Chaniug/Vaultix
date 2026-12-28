# 统一门锁与钥匙坯房间 · 批次 6 施工卡

> 总览与红线：[`unified-doorlock-keyring-rework.md`](./unified-doorlock-keyring-rework.md)
> **状态**：✅ 已实施（批次 6 已落码，门禁绿；✅ 已推送 main、已随 v0.15.6/v0.15.7 发布且真机已验收，无需续做）
> 上一篇（批次 4～5）：[`unified-doorlock-keyring-batches-b.md`](./unified-doorlock-keyring-batches-b.md)
> 前半程（批次 1～3）：[`unified-doorlock-keyring-batches-a.md`](./unified-doorlock-keyring-batches-a.md)
> 定稿真源：`.ai/decisions/统一门锁与钥匙坯房间-定稿-part2.md`（§6～§8）
> 本篇范围：**批次 6（活跃库解耦 + 五套旧机制退役 + 盘上清理迁移 + 文档与门禁总收口）**

---

## 批次 6：活跃库解耦 + 五套旧机制退役与盘上清理迁移 + 总收口

这章回答：怎么安全拆掉所有旧包袱、清干净盘上免密残留，并让切库/换库/退出新增零暗伤？

### 6.1 `ActiveVaultStore` 与解锁集合解耦（定稿 §6.1）

- `ActiveVaultStore`（`app/.../session/ActiveVaultStore.kt`）：
  - 注入流改为 `combine(preferences.activeVaultId, preferences.defaultVaultId, vaultRepository.observeVaults(), ...)`（不再拿 `observeUnlockedVaultIds()` 当 `pick` 的准入门槛）；
  - `pick` 新优先级（只看**存在性**不看 `unlocked`）：① `sessionSelectedId`（库表存在）→ ② `defaultVaultId`（库表存在）→ ③ 持久化 `active_vault_id`（库表存在）→ ④ 库表**稳定顺序第一个**（按 `vaultDao.observeAll()` 的稳定主键/插入顺序或 `displayName` 字典序，**绝不按随机 UUID `minOrNull()`**）→ ⑤ 无库 `null`；
  - `pick` 函数签名与 `resolve()` 同步改；新增单测验证：选中锁定库 B 时 `activeVaultId == B` 不弹回 A；后解锁的库不抢占当前 `activeVaultId`；`default_vault_id` 指向已删库时自动回退而不是死锁。
- 消费侧接 `ensureVaultUnlocked`（批次 4 已备好）：
  - `MainShell` / `ItemsViewModel` / `TotpCodesViewModel` / `CardWalletViewModel` 观察到 `activeVaultId` 变化且该库锁定时：若 `houseKeyStore.isUnlocked`（经仓库接口查询，UI 不直碰 data 单例）→ 协程调 `ensureVaultUnlocked(id)`（几十毫秒开库，期间显示该库加载态，不闪空列表报错）；若房钥匙不在内存 → 交给 `RootNavState` 统一收敛去解锁页；
  - `VaultListScreen.onOpenVault`（`VaultixApp.kt:406`）：已解锁照旧进；**未解锁但房钥匙在内存** → 直接 `select(id)` + 后台 `ensureVaultUnlocked` + 进主界面（不绕去解锁页输密码）；房钥匙不在内存 → `UnlockRoute(id)`。
- `removeVault` / `signOut` 死指针与连坐清理（改在 `HouseDoorLockRepository` 包装入口或仓库事件后处理，若 `VaultRepositoryImpl` 函数数已满则在其现有 `removeVault` 内只改几行现有函数体、**不加新函数**）：
  - `removeVault(vaultId)`：清掉 `preferences.setDefaultVaultId(null)`（当 `defaultVaultId == vaultId`）与 `preferences.setActiveVaultId(null)`（当 `active_vault_id == vaultId`）；`ActiveVaultStore` 若 `sessionSelectedId == vaultId` 同步清 `sessionSelectedId = null`；
  - `signOut`（只退出重登，库行还在）：若该库是默认库且行仍保留则 `default_vault_id` 保留不动（符合「退出重登同一库 id 不变」）；
  - 退出/删单库**不再调全局 `Kdbx.forgetDerivedKeys()`**：本批磁盘派生缓存已删，只需新增按库清理内存派生缓存条目的窄接口（或在 `lockAll` 清内存、单库退出只清该库会话——由于 `KV2` 加速器在各自房间信封里，单库退出根本不影响 B 库的信封加速器！确保删掉 `forgetDerivedKeys` 全局连带调用后 B 库重开仍走信封加速器 0 Argon2）。

### 6.2 五套旧机制与无用代码删净（确认引用清零后再删文件）

按定稿 §7.1 表逐项删（先用 Grep 查引用为 0 再删，detekt/编译验证）：

| 删除项 | 清理范围 |
|---|---|
| `AutoRestoreTrigger` | 删类文件 + `VaultixApplication` 注入字段 + 对应 `AutoRestoreTriggerTest`（或改写为断言 Never 档不自动恢复的新测试） |
| `AutoUnlockRepository` / `AutoUnlockRepositoryImpl` | 确认 `enrollEnvelope/removeEnvelope` 等无其它存活调用方后整体删除接口与实现、Hilt 绑定和对应测试 |
| `AutoViewGate` 与 `viewLock` 标记体系 | 删 `AutoViewGate.kt`、`VaultSessionManager.viewLockedIds` / `clearViewLock` / `viewLock` 方法、`VaultRepositoryImpl` 内 `viewLock` 残留、`AutoViewGateTest`；`VaultLockManagerImpl.onScreenOff` 改走统一超时真锁（若产品要求熄屏即锁则按现有超时档，别私自改熄屏默认行为） |
| `AutoUnlockKeyStore` 与 `house_lock_auto` 方法组 | 删 `HouseKeyStore` auto envelope 一组（`enrollAutoEnvelope` / `openAutoEnvelope` / `removeAutoEnvelope` / `hasAutoEnvelope`）、`AutoUnlockKeyStore` 文件、对应单测，以及 `lockAll` 里的 `removeAutoEnvelope()` 调用 |
| `kdf_derived/` 磁盘派生缓存 | 删 `AndroidDerivedKeyDiskCache`、`installKdbxDerivedKeyDiskCache` 函数与 `VaultixApplication.kt:142` 调用、`DerivedKeyDiskCache` 接口（把 `KdbxTransformKeyCache` 简化为纯内存 LRU 单飞缓存）；`Kdbx.lockAll()` 同步调内存缓存 `clear()`，保证「锁库后内存派生缓存也清零」 |
| `house_user_locked` 与 `kdbxGroup` 跟随锁定 | 删 `HouseKeyStore` `markUserLocked` / `clearUserLocked` / `isUserLocked` / `userLockedVaultIds` 一组方法；`lockVault` 若已无生产调用方则一并删除（接口、实现、测试同步清）；`KdbxGroup` 只保留新建写入/跨库必需的部分，移除「锁一个连坐清 `kdbxGroup` 再 `Kdbx.lockAll()`」逻辑 |
| `QUICK_UNLOCK_SCOPE` 与 `scope_confirmed` 残留 | 删 `VaultixPreferences` 中退出判定后仅剩写入的 `quickUnlockScope` / `setQuickUnlockScope` / `confirmQuickUnlockScope` / `isQuickUnlockScopeConfirmed`（先全局搜确认 UI 零引用；若 `QuickUnlockController` 不再消费则连镜像写入一起删，`syncScopeMirror` 整段删） |

### 6.3 一次性升级清理迁移（只清残留，绝不动有效信封和库行）

- 新增小型迁移执行器（放 `data:repository`，如 `HouseLockLegacyCleanup`），用 `SecureCredentialStore` 里一个持久标记键 `house_lock_v2_cleanup_done`（值 `"1"`）保证幂等：
  首次运行（标记不存在）在 IO 线程执行（每步 `runCatching` 记录日志，单步失败不阻塞用户进 App，下次启动重试）：
  1. 删 `SecureCredentialStore` 里的 `house_lock_auto` 键；
  2. 枚举并删除所有 `house_user_locked::` 前缀键；
  3. 清理 `kdf_derived/` 目录下所有缓存文件并删目录；用 `KeyStore.getInstance("AndroidKeyStore")` `deleteEntry` 删除 `AndroidDerivedKeyDiskCache` 用到的免认证 Keystore 别名（去类里读确切 alias 字符串，**别猜错别名删了主指纹 KEK**！删前核对 alias 与 `LocalUnlockKeyStore` 指纹 KEK alias 不同）；
  4. 清除 DataStore 中 `quick_unlock_scope` / `scope_confirmed` 旧偏好键（用 `VaultixPreferences` 的清理方法）；
  5. 全部成功后写入 `house_lock_v2_cleanup_done = "1"`。
- **注意**：旧 `KDXP` 房间信封**不在这批强删**，继续由批次 2 的双格式读取在用户开库时自然升级覆盖——保证任何升级中断用户都能正常进库。

### 6.4 文档同步收口（项目纪律：索引 = 题注 = 正文）

- 更新 `.ai/conventions/8.2-锁与解锁.md` 顶部：把「两层语义（真锁 / 查看锁）」改写为「单一真锁层（内存密钥清零）+ 超时计时档」，删掉 `viewLocked` 三不变量与查看锁取消六铁律中已失效的段落，保留 KEK 三态与生物错误码四铁律；更新 8.2 里 `local_unlock_key::<vaultId>`、`LocalUnlockKeyStore` 直包 64B 信封等房子化前的过时描述（顺带修正双源漂移）。
- 更新 `.ai/README.md` 顶部状态块（按 8.9 §6：最新轮详块 ≤20 行 + 上一轮 3 行指针，被挤掉的旧详块先确认 `.ai/SESSION` 有档再归档）、`.ai/MEMORY.md` 对应多库锁摘要、写当日 `.ai/SESSION-2026-12-27-*.md`（或实施完成日日期），将本定稿与总览工作单状态改为「已实施 ✅」并附 CI run 实证。

### 6.5 最终门禁与装机验收

- 三关**分开单跑**（本机 `./gradlew.bat`）：
  1. `./gradlew.bat detekt`（看 `build/reports/detekt/detekt.xml` 确认 0 findings，不跑假绿 CLI）
  2. `./gradlew.bat :app:compileFullDebugKotlin :app:testFullDebugUnitTest`（并跑受影响的 `:data:repository` / `:data:kdbx` / `:core:crypto` 模块全量单测）
  3. `./gradlew.bat :app:assembleFullDebug`
- 静态门禁全跑：`check_orphan_strings.py --gate`、`check_ui_hardcoded_text.py`、`check_orphan_state.py`、`check_state_flattening.py`、`check_production_safety.py`、`check_md_links.py`、`check_issues_index.py`、`check_no_fix_register.py`（含 `.ai` 门禁自测）。
- 装 debug 包到真机，对照总览 [`unified-doorlock-keyring-rework.md`](./unified-doorlock-keyring-rework.md) §4 的 **10 条真机验收表**逐条打勾（必要时抓 logcat，过滤用脚本变量避开 `adbd` 命令回显假阳性，项目记忆已有此坑）。验收全绿后向用户汇报，由用户决定是否提交/推送 `main`。
