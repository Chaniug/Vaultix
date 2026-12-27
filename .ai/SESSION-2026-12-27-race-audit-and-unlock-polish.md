# SESSION 2026-12-27 · 锁/解/切库/冷启动竞态审计修复 + 解锁页居中与 P2 暗纹

> **一句话**：用户真机验收暴露「冷启动指纹解锁后再切库反复弹指纹」和「标题已是 KDBX 却显示 Bitwarden 条目 + 指纹框漂在主界面上」两个竞态现场；
> 顺势按用户要求审计「解锁↔加锁、切库↔换库、关库↔再开库、后台冷启动」共实证 **9 条竞态 + 2 个截图根因 + 1 处串库明文残影**，全部修复并补并发单测；
> 同时落地方案 2 垂直居中与 `P2` 静态十六进制暗纹，已出包并覆盖装机核证一致。
>
> 状态：**未 commit、未 push、未碰 `rele`**；基于 main `584edad5`（同批 6 批统一门锁改动一起留在工作区）。
> 上一篇主存档：[`SESSION-2026-12-27-unified-doorlock-keyring.md`](./SESSION-2026-12-27-unified-doorlock-keyring.md)。

---

## §1 真机证据复盘（日志 + UI 树双证，绝不靠猜）

这章回答：用户看到的两个怪现象，日志里是怎么一环扣一环发生的？

- **前期已验证的好消息**（18:14 / 18:18 真机 PID 21498 / 23623 日志）：
  `KV2` 钥匙坯快解在真机真实命中：`钥匙坯开库成功 accelSkipped=true costMs=9 items=9`、`costMs=26`、`costMs=243 items=217`，
  说明 `KV2` 跳过 Argon2 的 26ms / 9ms 级开库已真实生效。
- **现象 A：冷启动指纹解锁后切每个库都再弹一次指纹**：
  库列表 / 切库点锁定库 → `navigate(UnlockRoute(vaultId))` → 页内 `AutoPromptQuickUnlock`（条件仅看 `fingerprintLockEnabled`）
  与 `tryOpenWithExistingHouseKey`（IO 查房钥匙 → 开房间）**并行赛跑**。指纹弹窗在房间开完前就启动
  （日志 `18:18:59.564 HwFingerprintService start config = 1`），房间开完后跳页。
- **现象 B：截图里指纹框漂在已解锁主界面之上（`topResumedActivity` 是 `MainActivity`，底下是条目列表）**：
  `BiometricPrompter.authenticate` 内部局部创建 `BiometricPrompt`，**不返回句柄、也不支持外部取消**；
  `UnlockScreen` **没有 `DisposableEffect`** 在跳页时取消它。系统弹窗挂在 Activity 窗口上，Compose 跳页不会自动关它：
  `18:18:59.720 KV2 开房成功` 跳回主界面后，弹窗一直悬在主界面上面，直到用户 `18:19:11.996` 再按一次指纹（触发 `onAuthenticated, pass`）。
- **现象 C：截图里顶栏已是 `KDBX`，列表却还是 Bitwarden 的条目/文件夹**：
  `vaultTopBarTitle` 规则对 KDBX 统一显示 `"KDBX"`；`ItemsViewModel` 中 `vault` 与 `items` 由两条独立协程分别写 `_state`：
  `vault` 先切到 KDBX，`items` 在 `flatMapLatest` 切到新库共享流并映射前仍是旧 Bitwarden 列表 ⇒ **新库标题下短暂显示旧库明文（串库残影）**。

## §2 竞态审计清单（9 条实证 + 2 项排除）

这章回答：修了什么、各自根因与实现机制是什么？

| # | 类别 | 实证根因 | 修复机制与关键落点 |
|---|---|---|---|
| R1 | 解锁↔加锁 | `HouseKeyStore.lock()` 无 epoch；指纹/PIN/密码解包在途时锁库，随后 `adoptHouseKey` 把房钥匙塞回内存（**锁后复活**） | `HouseKeyStore.lockEpoch`（AtomicLong）+ `houseLockGuard` 同步块原子「核对 epoch 再收编」；指纹、PIN（含 `changePin`）、密码（`PassLockDoor` 增 `currentEpoch`/`adoptKeyAtEpoch`）统一携启动 epoch；`lock()` 递增 epoch 再清 `houseKey` |
| R2 | 解锁↔加锁 | `lockAll()` 清完会话后，在途 `unlockVaultFromRoom` 迟到把 KDBX / Bitwarden 会话重新塞回内存（**锁后库又变已解锁**） | `VaultRepositoryImpl.vaultLockEpoch`（`lockAll` 第一步递增，不阻塞锁响应）；`unlockVaultFromRoom` 提交前核对 `epoch` + `houseKeyStore.isUnlocked` + 库行存在，否则立即 `Kdbx.lock`/`sessions.lock` 回滚并返回 `Unavailable`；取消异常回滚后重抛 |
| R3 | 切库 | 解锁页自动弹指纹与房钥匙开房间赛跑 | `UiState.houseKeyInMemory: Boolean?` **三态**（`null` 探测中 / `false` 不在 / `true` 在）+ 纯函数 `shouldAutoPromptFingerprint`（仅 `== false` 允许自动弹）；`tryOpenWithExistingHouseKey` 全结果分支处理（`NeedsMasterPassword` 直落密码表单，`Failed` 报错，`NeedsDoorLock` 交还门锁层）；`startBiometricUnlock` 房钥匙在手时手动点也走房间信封 |
| R4 | 切库 | `MainShellViewModel` 串行 `collect` 调挂起开库，快切 A→B 旧开库不取消；`runCatching` 吞 `CancellationException` | 改 `collectLatest` + `.onFailure { if (it is CancellationException) throw it }`；`HouseDoorLockRepositoryImpl.ensureVaultUnlocked`、`KdbxKeyMaterial.verify`（补 `try/catch` 重抛取消）同步透传取消 |
| R5 | 解锁重入 | PIN 失败把 `passSubmitting` 一起清；旧尝试迟到覆盖新结果；满 6 位 `pinSubmitting` 依赖 `launch` 立即执行 | `secretAttemptSeq` 序号：切面板即作废在途结果；`reduceSecretFinish` 过期结果只清**自己的** submitting 旗标；满 6 位同步置 `pinSubmitting=true` 再 launch；`openRoomWithEnrollFallback` 用文件级扩展 `rethrowCancellation()` 透传取消 |
| R6 | 关库↔再开库 | `removeVault` 先 `removeRoom`、10 步后才 `vaultDao.delete`：窗口期补封器见「无房、库行在、暂存有」→ 重封出**幽灵房间信封** | `removeVault`/`signOut` 开头即 `pendingMaterials.removeAndWipe(vaultId)`，删行/收尾后再次幂等 `removeRoom`（双清兜底）；`RoomReconciler` 封前复核 `vaultDao.get(id) != null`；`unlockVaultFromRoom` 提交后二次复核库行存在 |
| R7 | 冷启动补封↔真锁 | `RoomReconciler` 先 `take` 后 `sealRoom`；逢锁失败被吞且 `finally` 擦 `pending` → **暂存钥匙坯丢失**，且失败计入成功日志 | `PendingKeyMaterialStore` 增 `peek` / `removeIfSameAndWipe` / `removeAndWipe`；`reconcileOne` 只 `peek`，`sealRoom` 真成功才移除并计数；`PendingMaterial` 用 `synchronized` 包住 `wipe` 与 `encodeRoom` 防撕裂读；`clearAll()` 逐键原子 remove 后 wipe |
| R8 | 后台多线程计时器 | `VaultLockManagerImpl.timerJobMap` 普通 `mutableMapOf`（原注释自认非线程安全）；过期旧 job 醒后误删/误触发新 timer；`delay(0)` 先于写 map 执行完留死条目 | 新增 `timerLock` 短同步保护所有 `timerJobMap` 访问（IO/delay 外）；`CoroutineStart.LAZY` job 先入表再 `start()`；醒后用 `coroutineContext[Job]` 与 `timerJobMap[vaultId]?.job ===` 比对身份通过才触发；`cancelAllTimers()` 整表原子 clear 后逐个 `cancel()` |
| R9 / 截图漂弹窗 | 页面销毁×系统弹窗 | `BiometricPrompt` 挂 Activity 窗口，`UnlockScreen` 跳走不取消，`authenticate` 不返回取消句柄 | `BiometricPrompter.authenticate` 返回值改为 `() -> Unit` 取消闭包（旧调用方忽略返回值兼容不破，内部 `settled` CAS 幂等）；`UnlockScreen` 持 `AtomicReference` 句柄，在 `DisposableEffect.onDispose` 与收到 `Event.Unlocked` 时主动撤弹窗；收到 `PromptForUnlock` 时若房钥匙已在内存也不弹（双保险） |
| 截图串库残影 | 标题与列表原子性 | `vault` 与 `items` 两条协程分别写 `_state`，切库瞬间不同步 | `ItemsViewModel` 增 `latestItemsSnapshot: MutableStateFlow<Pair<String, List<VaultItem>>>`，两侧 `_state.update` CAS 内都按「`items` 属主 == 当前 `vault.id`」写入（不一致写空列表），数学上不可能出现 A 标题 + B 明文；`markKdbxActive` 改为跟随 `vaultIdState` 每次切库登记 |

- **核实后排除、未动的疑点**：① `PassLockStore.open` 本就有 `mutex.withLock`（读段误读已自我纠正）；② `HouseLockLegacyCleanup` 先删后写完成标记，中途被杀幂等重跑无害；③ `ItemRepositoryImpl.sharedItemFlows` 是 `ConcurrentHashMap` 非普通 HashMap。
- **顺手加固的安全小项**：`openKdbxFromRoom` 用 `try/finally` 统一 `opened.payload.fill(0)`（原先只有「库已解锁」分支擦了信封明文，正常开 `KV2`/`KDXP` 路径把含钥匙坯或主密码的 ByteArray 留在内存）；`LocalUnlockEnrollment.upgradeLegacyRoomEnvelope` 增加 `onlyIfLegacy` 参数与 `enrollJustAuthenticated` 联动：**密码开库成功且房钥匙在手时当场零 KDF 把旧 `KDXP` 升为 `KV2`**，且已是 `KV2` 的信封只读跳过绝不抹掉加速器。`KdbxRoomUnlocker` 升级日志改为输出真实 `upgradeToKv2=$upgraded`，补齐早退分支日志。

## §3 UI 拍板落地：方案 2 垂直居中 + P2 静态十六进制暗纹

这章回答：用户挑的 UI 是怎么落的、为什么这样处理滚动与键盘？

- **拍板过程**：按用户偏好先后出了两张 HTML 实比例对比稿（按真机 uiautomator 实测 `1256×2760 @ 3x = 419×920dp` 建模）：
  - `Docs/progress/unlock-vertical-placement-options-2026-12-27.html`：用户拍板「**整组垂直居中（略偏上补偿）**」（方案 2）；
  - `Docs/progress/unlock-decoration-options-2026-12-27.html` 与 `unlock-pattern-options-2026-12-27.html`：用户拍板「**P2 · 静态十六进制密钥字符暗纹**」。
- **布局实现**（`UnlockScreen.kt`）：外层改为 `BoxWithConstraints` + 内层 `Column` `heightIn(min = viewportHeight)` +
  `verticalScroll` + `Arrangement.Center`（`DoorLockDefaultPane` 去掉顶部多余 `padding(top = xxl)`、按钮前间距调为 `48.dp`）：
  内容比视口矮时整组垂直居中、重心略偏上；键盘弹起或横屏内容高于视口时从 `0` 起始正常滚动，**绝不因居中把顶部徽标裁出屏幕**。
- **P2 暗纹实现**（新文件 `app/src/main/java/io/vaultix/vaultix/ui/unlock/UnlockHexPatternBackground.kt`）：
  `UnlockHexPatternOverlay` 纯静态 Compose `Text` 矩阵（上 4 行、下 3 行 hex 字符，倾斜 `-5°`），
  颜色取 `MaterialTheme.colorScheme.primary`：深色底峰值 alpha `0.18`，浅色底 `0.15`（≈0.85 系数保证黑底白底视觉浓淡一致），
  用每行透明度权重表做中央实、边缘淡的柔边渐隐（无离屏 BlendMode 层、零动画、不拦截触摸、无新增中文硬编码）。

## §4 本地门禁、新增测试与装机核证实证

这章回答：这轮改完后各关的真实运行数字和装机指纹是多少？

- **编译与静态门禁**：全仓 `./gradlew.bat detekt` **10 模块 0 findings**（独立单跑）；`:app:compileFullDebugUnitTestKotlin`、
  `:data:repository` / `:data:kdbx` 测试编译通过；`check_production_safety`（裸 Log/`!!` 0）、`check_orphan_strings --gate`（114/114）、
  `check_ui_hardcoded_text`、`check_orphan_state`（0 只写不读）、`check_state_flattening`（三态不被压成二值）全绿。
- **全量单元测试（无 `--tests` 过滤）**：
  - `:app:testFullDebugUnitTest`：**989 例，0 失败 / 0 错误 / 0 跳过**（BUILD SUCCESSFUL，58s；含新增 `UnlockExistingHouseKeyRaceTest` 4 例、`VaultLockManagerTimerRaceTest` 2 例）；
  - `:data:repository:testDebugUnitTest`：**385 例，0 失败 / 0 错误 / 0 跳过**（含新增 `HouseLockEpochAndReconcileRaceTest` 6 例；更新 4 个旧测试桩/双清次数断言）；
  - `:data:kdbx:testDebugUnitTest`：**296 例，0 失败 / 0 错误 / 0 跳过**。
- **出包与装机**：`:app:assembleFullDebug` BUILD SUCCESSFUL → `adb install -r` 覆盖安装荣耀 `BKQ-AN00` 成功（18:57:31）。
  - APK 大小：`42,666,749` B；本地与从手机拉回安装包 **SHA-256 双向一致**：
    `e27206ab40913126c0a2e87e68a8f4b6b745dc8dce68c185118cef835e5be643`。
  - 签名证书 SHA-256 仍为 `7e6c8c073d0c1a3b8fd8acf6e5d070acd73fdaf2986ca717de27183f395c1fd8`，版本 `0.15.5`。
- **测试编写自纠记录**：首轮新测试有 1 处 `android.util.Base64` 误用（改 `java.util.Base64`）、1 处 `EnsureVaultUnlockOutcome.Failed` 漏 `is`、
  1 处测试端 `backgroundScope` 默认调度器收 `Channel` 事件未推进（改 `UnconfinedTestDispatcher` 收集后确定性通过）；
  曾因测试编译失败读到上一轮残留 XML——教训：**先看 `compileDebugUnitTestKotlin` / 任务 EXIT，再读 XML 计数**。
- **诊断日志新增 tag 汇总**：`VaultixDoorLock`（按需开库 `hadRoom` 与 `outcome` 分类）、`VaultixRoomUnlock`（开房失败与锁后回滚日志）、
  加上此前的 `VaultixKeyMaterial` / `VaultixReconcile`，后续真机若再有切库异常可直接闭环取证。

## §5 交给用户的真机复验点（本轮验收重点）

这章回答：用户装上这包后点哪几步、预期看到什么？

1. 冷启动指纹进门后**连续来回切 3 个库**：只开各目标库（KDBX 预期几十到两百多毫秒级），**不再弹任何额外指纹框**；
2. 故意在指纹框弹出时切后台/开门成功跳页：指纹框应立即消失，**绝不漂在条目列表上**；
3. 切库瞬间观察顶栏与列表：标题变为 `KDBX` 时列表同步变为该库内容，**不再出现 `KDBX` 标题下挂 Bitwarden 明文**；
4. 看新解锁页观感：徽标/标题/连体钮整组垂直居中略偏上、上下留白处有静态十六进制暗纹（黑底与浅色底切换都看一眼浓淡）；
5. 手动锁库后马上再解锁、PIN 与密码切门输错：失败提示只落在当前输入方式，不会互相清掉对方的转圈或报错。

## §5 追加：切库闪解锁页与亚秒等待根治（19:14 装机）

- 真机反馈与日志实证：房钥匙已在内存，但从 `VaultList` 点锁着的库仍走 `UnlockRoute` 解锁页，
  再 `popUpTo(0)` 重建主界面，叠上 240ms `SWITCH_PRELUDE_MS` 前摇，总耗时 0.6~1s；
  `costMs`（纯解析 23~274ms）不含前置 `source.read()`。
- 修法：新增 `MainShellViewModel.switchVaultSmart`（房钥匙在手直接 `select` 活跃库 + 回主界面，
  常驻收集器并行 `ensureVaultUnlocked`，不绕 `UnlockRoute`；同 id 时补开防 StateFlow 去重漏开）；
  `VaultListScreen` 加 `skipSwitchPrelude`；`UnlockScreen` 自动秒开途中只画进度不渲染解锁面板；
  `ItemsViewModel` 加 `autoOpening`（`flatMapLatest` 纯派生，1.5s 超时兜底）防闪锁定空态。
- 门禁与装机：detekt / 静态门禁 / `:app` 全量 989 例单测全绿；APK SHA-256 `5380cc2c…8f71` 双向一致，已覆盖装机。
