# 统一门锁与钥匙坯房间 · 批次 4～5 施工卡

> 总览与红线：[`unified-doorlock-keyring-rework.md`](./unified-doorlock-keyring-rework.md)
> **状态**：✅ 已实施（批次 4～5 已落码，门禁绿；✅ 已推送 main、已随 v0.15.6/v0.15.7 发布且真机已验收，无需续做）
> 前半程（批次 1～3）：[`unified-doorlock-keyring-batches-a.md`](./unified-doorlock-keyring-batches-a.md)
> 定稿真源：`.ai/decisions/统一门锁与钥匙坯房间-定稿-part2.md`（§4～§8）
> 下一篇（批次 6）：[`unified-doorlock-keyring-batches-c.md`](./unified-doorlock-keyring-batches-c.md)
> 本篇范围：**批次 4（统一开锁 + 按需开库 + 纯对账）→ 批次 5（N1/N4 UI + 单一真锁）**

---

## 批次 4：统一 `unlockHouse` + 按需开库 + 纯对账 `RoomReconciler`

这章回答：怎么让指纹/PIN/密码走同一条路（只开目标库），同时让所有新库/换库不漏信封且永不因对账误开库？

### 4.1 新的统一门锁仓库入口（落在批次 3 的 `HouseDoorLockRepository`）

- 在 `HouseDoorLockRepository` 补齐统一开门锁接口（实现类委托现有 `VaultRepository` 的指纹/PIN 解房钥匙能力与 `HouseKeyStore.openWithPass`）：
  - 指纹仍复用现有 `prepareFingerprintUnlock` / `completeFingerprintUnlock(cipher)`（保留失效矩阵 rearm / degrade 逻辑，把现有 `LocalUnlockFanout.handleLockFailure` 那段「房钥匙在不在内存」判断提炼到共用处）；
  - PIN 仍走 `openHouseWithPin(pin)`（全局 5 次计数）；
  - 密码走 `openWithPass`（新增于 `HouseDoorLockRepository`）。
- **删除「指纹扇出开 `rest` / PIN 只开单库」的差异**：
  在 `UnlockViewModel` 收敛为一条私有方法 `completeDoorLockAndOpenTarget(targetId: String, source: DoorLockSource)`：
  1. 开对应门锁 → 若 `houseKeyStore.isUnlocked` 为 false 则按失效矩阵处理返回（不进入开房）；
  2. 开目标房间：`openTargetRoom(targetId)` —— 先 `vaultRepository.unlockVaultFromRoom(targetId)`；
     若返回 `Unavailable`（`NotEnrolled` 或信封坏）且手头有刚验过的凭据（Bitwarden 会话在内存 / 本次刚输入且验证通过的 KDBX 主密码或内存暂存 `compositeKey`）→ **当场封 `KV2` 并重试一次**（沿用 `openRoomWithEnrollFallback` 的成功经验，泛化到三种门锁）；
  3. 目标库开成功 → 清掉临时密码/暂存（`forgetPassword()`）→ 发 `Event.Unlocked` **立即放行**；
  4. 放行后由进程级作用域异步启动 `RoomReconciler.reconcileOnce()`（不占解锁等待时间，且**严禁**再调 `openRemainingInBackground`）。
- `AutofillActivity` 的自动填充解锁（`prepareBiometricUnlock` / fanout）同步改走同一套「开房钥匙 → 只开本次填充候选/目标库」逻辑（不再 `openRemainingInBackground` 开其它库）；自动填充没匹配到已开库但匹配到锁着的已绑库时，按需调 `ensureVaultUnlocked`（§4.3）。

### 4.2 纯对账补封器 `RoomReconciler`（结构上不可能开库）

- 新建 `data/repository/src/main/java/io/vaultix/data/repository/RoomReconciler.kt`（`@Singleton`）：
  **构造注入白名单只有**：`HouseKeyStore`、`LocalUnlockEnrollment`、`VaultDao`、`VaultSessionManager`（只读 `keyOf`）、`KdbxFileSourceResolver`、`PendingKeyMaterialStore`、
  以及一个只读「已开 KDBX 凭据供应器」接口（仅暴露已验证的 `compositeKey` / 派生结果，**绝不暴露密码字符串给对账器长期持有**）。
  **明确不注入 `VaultRepository` 或 `unlockVaultFromRoom`。**（加 KDoc 铁律说明，Code Review 与测试共同把关。）
- 单飞合并：用 `Mutex` 保护 `reconcileOnce()`（并发触发合并成一次，不排队连跑 N 遍）；每个库独立 try/catch，单库失败不影响其它库。
- 对账动作（严格按定稿 §5.2 表）：
  1. 已有 `KV2` 房间信封 → 跳过（`KV2` 加速器允许为空，首次开库自动回填）；
  2. 旧 `KDXP` 信封 → 若该库当前在内存已解锁，直接读内存会话/缓存完成升级；若未解锁，**不在对账时**为升级去跑一次额外 Argon2，留待它下次自然打开时由批次 2 的 `openKdbxFromRoom` 顺手升级；
  3. 无信封 + Bitwarden `sessions.keyOf(vaultId) != null` → `LocalUnlockEnrollment` 用会话密钥封 64B full key；
  4. 无信封 + `PendingKeyMaterialStore` 里有该库的暂存 `compositeKey`（及可选加速器）→ 封 `KV2` 后立刻从暂存表移除并清零字节；
  5. 无信封且无凭据 → 什么也不写（真源是「信封不在」，UI 的「待首次解锁自动纳入」只读提示直接按「房间信封是否存在」推导，不存假的 `Pending` 偏好状态）。

### 4.3 进程暂存凭据表与 `ensureVaultUnlocked`（供批次 5/6 与自动填充共用）

- 新建 `PendingKeyMaterialStore`（进程内单例，`ConcurrentHashMap<String, PendingMaterial>`）：
  - 存 `compositeKey`（及可选 `transformedKey` / `kdfDigest`）字节副本（**不存主密码字符串**）；`consume(vaultId)` 取出后擦除槽内引用，`clearAll()` 清零全部，`lockAll` 必调 `clearAll()`；
  - 写入点：`Kdbx` 主密码开库成功、`autoEnrollNewVault` 因房钥匙不在内存未能封 `KV2` 时（算好 `compositeKey` 顺手暂存），以及任何刚用主密码验证通过但未能当场封信封的路径。
- 在 `HouseDoorLockRepository`（或已有仓库层新协调类，**不加在 `VaultRepositoryImpl`**）实现 `ensureVaultUnlocked(vaultId: String): EnsureUnlockResult`：
  - 库已解锁（`!it.unlocked` 为 false / 会话在内存）→ `AlreadyUnlocked`；
  - 房钥匙不在内存（`!houseKeyStore.isUnlocked`）→ 返回 `NeedsDoorLock`（UI 据此导航到统一解锁页并带 `targetVaultId`，不在这里自己弹 UI）；
  - 房钥匙在内存 + 有房间信封 → 直接调 `vaultRepository.unlockVaultFromRoom(vaultId)`（用 `KV2` 钥匙坯几十毫秒开库）→ 成功返回 `Opened`，遇 `StaleCredentials` 返回 `NeedsMasterPassword`；
  - 房钥匙在内存 + 无信封 → 先看内存会话是否开着（开着则顺手补封返回 `Opened`）；否则返回 `NeedsMasterPassword`（首次绑定一次库主密码，验过后立即封 `KV2` 并打开，此后永久秒开）。

### 4.4 本批单测与门禁

- 新增 `RoomReconcilerTest`：① 构造签名反射断言不依赖 `VaultRepository`；② 运行后对 mock/fake 验证**任何库都没有被打开/创建会话**；③ Bitwarden 会话在内存自动封上信封；④ 暂存 `compositeKey` 被封成合法 `KV2` 且暂存槽字节已清零；⑤ 无凭据锁着的 KDBX 保持无信封且不报错。
- 新增统一 `unlockHouse` 测试（三来源参数化测试）：同一目标库 A、库 B 也有信封且锁定 → 指纹/PIN/密码三者解锁后 **A 开、B 仍锁**，后台对账后 **B 依然锁**。
- `PendingKeyMaterialStore` 测试：并发写入/消费、`clearAll` 后字节数组为全 0。
- 门禁：`detekt`、相关模块单测全量、增量编译通过。

---

## 批次 5：解锁页 UI（`N1` 默认屏 + `N4` 六槽盘 + 密码框）+ 单一真锁导航

这章回答：怎么把定稿 `N1 + N4 + B1` 界面准确落地，同时消除「假锁 viewLock」和切屏闪明文？

### 5.1 解锁页新子文件（避免 `UnlockScreen.kt` 继续膨胀破 detekt 上限）

- 新增 `app/src/main/java/io/vaultix/vaultix/ui/unlock/DoorLockDefaultPane.kt`（`N1` 默认屏）：
  - 上方：单层 squircle 品牌徽标（`Modifier.size(80.dp).clip(RoundedCornerShape(24.dp))`，`primaryContainer` 底 + 盾/锁矢量图标，**不用两个圆盘**）+ 标题 `解锁 Vaultix` + 副标题「指纹、PIN 或密码都能解锁」；
  - 下方拇指区：连体 Split Button（用普通 `Surface`/`Button` 自绘形状，**不依赖** alpha 实验 `SplitButton` API）：
    - 左片：`Modifier.weight(1f).height(56.dp)`，实心主色 `primary`，`RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 6.dp, bottomEnd = 6.dp)`，指纹图标 + 「指纹解锁」；
    - 右片：`Modifier.size(56.dp)`，`primaryContainer` 底，圆角 `(topStart = 6, bottomStart = 6, topEnd = 28, bottomEnd = 28).dp`，下拉箭头 `Icons.Filled.ArrowDropDown`；
    - 两片之间间距 `3.dp`；不做按压形变动画（只保留默认按压色变）；
  - **右片点击恒弹同一个 `DropdownMenu`**（绝不因配置不同有时弹菜单有时直接进键盘）：
    菜单项按已启用状态列出：`PIN 码解锁`（有 PIN 信封才显示）、`密码解锁`（有密码信封才显示）、分割线、`库主密码解锁`（恒显示，作为兜底与首次绑定）；若用户一个门锁都没开，不渲染连体钮、直接进「库主密码解锁」兜底页；
  - 底部居中一枚轻文字链「换一个库」（仅多库且非 2FA 时显示，条件沿用原 `switchVisible`）。
  - 保留进页自动弹一次指纹 `AutoPromptQuickUnlock` 的既有触发语义（仅当指纹门锁存在且可用、非 2FA、当前是 `N1` 默认屏时自动弹；用户手动切到 PIN/密码页后不再自动弹指纹打断输入）。
- 新增同目录 `PinSlotPadPane.kt`（`N4` 六槽光标 + 无框字盘，**同时给解锁页和设置页 PIN 输入复用**）：
  - 固定 **6 个槽位**（与 `PIN_MIN_LENGTH = 6` 现状一致）：槽 28×42dp、圆角 10dp、1dp 描边；已填槽内画 9dp 实心圆点，当前待填槽描边 `primary` 1.5dp + 底部 2dp 短光标条；输错态槽描边改 `error` 色；
  - 下方无边框数字键盘：`Column` + `Row` 均分，每个键高 `48.dp` 无背景边框、数字字号 24sp，左下空格位若「密码锁也已启用」则放文字小键「密码」（点了切去密码输入态；若未启用密码锁则留空），右下退格；
  - **满 6 位自动提交**（沿用 `onPinDigit` 满位自动提交，不加独立解锁大按钮）；顶行右侧（仅当有指纹锁可回退时）放「收起」返回 `N1`；提供 `Modifier.semantics` 描述读屏进度；**严禁 shake 抖动或红色闪烁**。
- 新增同目录 `PassLockInputPane.kt`（密码锁输入态）：圆角 `OutlinedTextField`（标签「解锁密码」，眼睛显隐 `KeyboardType.Password`、回车 `ImeAction.Done` 提交）+ 满宽主色「解锁」按钮（带 `busy` 态，全页唯一忙碌圈）；有指纹时顶行「收起」回 `N1`；若同时开了 PIN，底部轻文字链「改用数字 PIN」切 `PinSlotPadPane`。
- `UnlockScreen.kt` 原有 `VaultHeader` 与 `PasswordForm`（库主密码框 + 解锁按钮）**保留**，仅在 `paneState == MasterPassword` 时渲染（标签保持「库主密码」，页面标题下加一行说明「输入该密码库的库主密码（首次绑定新库或门锁不可用时的兜底）」）：
  原 `PasswordForm` 里内嵌的指纹小图标和 PIN 文字链接在 `MasterPassword` 分支下**不再重复显示**（给一个参数 `showQuickLinks: Boolean = false` 或拆出纯表单，`MasterPassword` 页底部只留「返回指纹/口令解锁」（有门锁时）和「换一个库」）。

### 5.2 页面状态机与 `B1` 取消行为（`UnlockViewModel`）

- `UiState` 用单一字段 `doorPane: DoorPane`（`enum`：`DefaultSplit`、`PinSlots`、`Passphrase`、`MasterPassword`）替代原先 `pinMode` 布尔（给 `sealed`/`enum` 分支改完**主动全局搜消费点**，项目踩过加分支漏消费点的坑）：
  - 初始解析：有指纹门锁信封 → `DefaultSplit`；无指纹但有 PIN/密码 → 有 PIN 默认 `PinSlots`（若只开密码则 `Passphrase`）；三把锁全无 → `MasterPassword`。
  - **只有 `hasFingerprintLock == true` 且当前不在 `MasterPassword` 逃生兜底时，`N4`/密码页才显示「收起」回 `DefaultSplit`**；无指纹时绝不给「收起」按钮（收起会无处可解）。
- 移除 `pinMode` 死字段与孤儿状态（跑 `check_orphan_state.py`）；`biometricCancelTick` 自动聚焦逻辑按 `B1` **删除**：用户取消指纹弹窗后**不改变 `doorPane`、不弹键盘、不清已输入内容**，只复位 `submitting = false`（8.2 铁律①：三路都复位，防整页死锁）；错误/临时故障文案按现有提示通道显示。
- PIN 提交统一改走批次 4 的 `completeDoorLockAndOpenTarget`（不再 `openHouseWithPin` 后各写各的）；密码提交走同一方法；库主密码提交仍走现有 `submit()` 主密码路径（成功后若房钥匙在内存顺手封 `KV2`）。

### 5.3 单一真锁与根导航收敛（消除「假锁 viewLock」与闪屏）

- 本批先把「锁」的行为统一收敛到 `VaultRepositoryImpl.lockAll()`（或 `HouseDoorLockRepository.lockEverything()` 委托它）：
  - 主页锁按钮（`ItemsScreen` 锁按钮、`MainShell` 的 `onLocked`、查看锁入口）一律改调 `lockAll()`，不再调 `lockVault` 单独锁或打 `viewLock` 标记；`lockAll` 内增补 `PendingKeyMaterialStore.clearAll()` 与批次 1 的 `Kdbx.clearDerivedKeyMemoryCache()`；
  - 调整 `lockAll` 内部顺序注释：**调用方（UI/控制器）先同步导航/上遮罩，再调挂起 `lockAll`**。在 `VaultLockManagerImpl` 与主页锁按钮的协程里，先触发 `RootNavState` 需要的锁定信号（或先 `navigateToRoot(UnlockEntryRoute)`）再执行密钥清零挂起任务，避免「密钥已清但旧页面还在播淡出」。
- `RootNavViewModel`：`RootNavState` 去掉「查看锁特判」分支（`viewLock` 不再存在，只按 `unlockedVaultIds` 与库表判 `VaultLocked` / `VaultUnlockedGraph`）；`VaultixApp.kt` 中 `RootNavState.VaultLocked` 仍走 `navigateToRoot(UnlockEntryRoute)`。
- **锁/解锁这一跳去 fade**（治残影关键）：在 `VaultixApp.kt` 的 `NavHost` 给 `UnlockEntryRoute`、`UnlockRoute`、`MainShellRoute` 这几个根入口显式覆写 `enterTransition = { EnterTransition.None }` 与 `exitTransition = { ExitTransition.None }`（其它普通二级路由继续沿用现有 `tabSwitch` 不动，遵守用户「转场要简单」的原意），保证锁定页直接不透明盖住旧页、旧页不播淡出残影。
- `UnlockScreen` 里的 `ViewLockedContent` / `ViewLockedEmblem` / `state.viewLocked` 分支本批从 UI 移除（`AutoViewGate` 文件本体在批次 6 确认零引用后删净）。

### 5.4 文案、门禁与单测

- 新增文案入 `strings.xml`（默认屏标题/副标题、菜单项、PIN 盘提示、密码框标签、库主密码说明、返回按钮等）；清理因删 `ViewLockedContent` 产生的孤儿串（`unlock_view_locked_hint*` 若别处不引用就删或核基线）。
- 更新 `UnlockViewModelTest` 与相关 UI 测试：
  有指纹默认 `DefaultSplit`；只开 PIN 默认 `PinSlots` 且无收起；取消指纹后 `doorPane` 不变、`submitting == false`、`biometricCancelTick` 不再触发弹键盘；`PinSlots` 满 6 位只提交一次且与指纹走同一个统一开目标库方法；密码锁满位数不自动提交（回车/按钮提交）。
- 跑 `check_orphan_state.py`、`check_state_flattening.py`、`check_ui_hardcoded_text.py`、`check_orphan_strings.py --gate`、`detekt`、全量单测、`:app:assembleFullDebug`。
