# SESSION 2026-12-27 · 统一门锁与钥匙坯房间（6 批实施 + 本地全绿 + 真机装机）

> **一句话**：用户拍板的「三把平行门锁包一把房钥匙 + `KV2` 钥匙坯跳 Argon2 + 单一真锁层」6 批改造已全部落码并过本地门禁；
> 荣耀真机已覆盖安装最终包（SHA-256 核证一致），首轮解锁实证「只开目标库 + 三库信封齐 + 无补封开库副作用」，现待用户手验收尾。
>
> 状态：**工作区未提交、未 push、未碰 `rele`**；基于 `main` `584edad5`；本地安全网指针 `backup/pre-doorlock-20261227`（指开工前 HEAD）。
> 索引：[`定稿`](./decisions/统一门锁与钥匙坯房间-定稿.md) · [`8.2 锁与解锁`](./conventions/8.2-锁与解锁.md) ·
> [施工工作单](../Docs/progress/unified-doorlock-keyring-rework.md) · [上一轮存档](./SESSION-2026-12-27-unlock-all-vaults-coverage.md)

---

## §1 拍板范围与 6 批落地清单

这章回答：用户拍板了什么、6 批各自变成了哪些代码文件？

- **模型拍板**：Bitwarden / KeePass / 本地库一旦入软件，后续锁与解锁统一由 App 级指纹与口令门锁管；三把门锁平权；
  PIN 弱口令「警告不硬拦」，新增复杂度更高的密码锁；锁粒度 A（锁 = 全屋锁）；「选项 1」删默认库清死 `defaultVaultId`、新库接任默认库。
- **UI 拍板**：`N1`（连体 Split Button 默认屏，有指纹默认停此屏且 PIN/密码收起）+ `N4`（六槽光标无框字盘，满 6 位自动提交）+
  `B1`（取消指纹保持当前面板、不弹键盘）+ `2A`（设置页三行独立开关）+ `3A`（内联琥珀色弱 PIN 警示卡）；彩蛋 `S0`（1Password 三档预设）本期不做。
- UI 对照稿存档：`Docs/progress/unlock-unified-keyring-ui-options-2026-12-27.html`（顶部已挂「已拍板定稿存档」横幅）。

| 批次 | 落地要点与关键文件 |
|---|---|
| 批 1 钥匙坯底座 | `KotpassKdfBridge.compositeKey`（Java 桥绕 `KeyTransform` Kotlin internal）；`KdbxKeyMaterial.kt`（`KdbxDerivedKeyBridge` + 门面 `KdbxKeyMaterial` + `KdbxKeyMaterialUnlock`）；`KdbxSession.bridge` 贯穿 `KdbxOpener` / `KdbxEncoder` / `KdbxRoundTrip` / `Kdbx.kt` 全部 `reopen`/`encode`/`verifyEncoded` 调用点；`KdbxOpener.openWithBridge` 与 `verifyKeyMaterial` |
| 批 2 `KV2` 双格式 | `KdbxRoomPayload.kt`（magic `0x4B565832`；格式 = `magic(4) + composite(32) + digestLen + digest + keyLen + key`，加速器同存同空且 32B）；`LocalUnlockEnrollment.prepareKdbx` 改封 `KV2`，新增 `refreshKeyMaterialRoom` / `upgradeLegacyRoomEnvelope` / `captureUnlockedKdbxMaterial`；`KdbxRoomUnlocker.kt` 承接 `KV2` 开房回填加速器与旧 `KDXP` 原地升级 |
| 批 3 三门锁平权 | `domain/WeakPinChecker.kt`（`isWeak` 含模 10 回绕连号如 `789012`；`isStrongPassphrase` ≥8 位含字母数字）；`PassLockStore.kt`（`house_lock_pass` / `house_pass_attempts`，独立 5 次上限，`saveWrapped` 同步非 suspend 因 `SecureBytes.useBytes` 内不可 suspend）；`HouseKeyPassLock.kt`（`PassLockDoor` 挂为 `HouseKeyStore.passLock`）；`hasAnyLock()` 含密码信封 |
| 批 4 统一开库与纯对账 | `PendingKeyMaterialStore.kt`（内存暂存 `compositeKey`，`lock()` 清空）；`RoomReconciler.kt`（单飞 `Mutex`，只依赖 `HouseKeyStore`/`LocalUnlockEnrollment`/`VaultDao`/`VaultSessionManager`，反射单测钉死无 `VaultRepository`）；`HouseDoorLockRepository(Impl)`（`domain` 接口 + `data` 实现 + `RepositoryModule` 绑定，`ensureVaultUnlocked` 按是否曾有房间区分 `NeedsMasterPassword`/`Failed`） |
| 批 5 UI 与单一真锁导航 | `DoorPane.kt` / `DoorLockDefaultPane.kt`（`N1`）/ `PinSlotPadPane.kt`（`N4`）/ `PassLockInputPane.kt`；`UnlockViewModel` 去掉 `sessionRepository`、去掉后台扇出，`completeLocalUnlock` 只开 `first`，新增 `tryOpenWithExistingHouseKey` 与 `doorLocks`（经 `UnlockViewModelModule` 注入 `UnlockViewModelSeams.doorLocks`）；`VaultixApp.kt` 四个转场参数全 `None`；`PassLockSettingsRow/ViewModel` 与 `WeakPinWarningCard`（内嵌 `PinEntryDialog`） |
| 批 6 退役与活跃库 | 删除 `AutoRestoreTrigger`、`AutoViewGate`、`AutoUnlockRepository(Impl)`、`AutoUnlockKeyStore`、`VaultSessionRepository(Impl)`、`KdbxDerivedKeyDiskCache`；`VaultLockManagerImpl` / `ItemsViewModel` / `VaultActionsController` 全走 `lockAll()`；`AutofillActivity` 去 Never 免交互恢复与后台扇出；`ActiveVaultStore` 与 `unlocked` 解耦，`MainShellViewModel` 在房钥匙在手时秒开活跃库；`VaultRepositoryImpl.removeVault` 清死 `defaultVaultId`/`activeVaultId`；`HouseLockLegacyCleanup` 在 `VaultixApplication.onCreate` 后台执行 |

## §2 施工期踩坑与字节码级硬约束（后来者别再踩）

这章回答：哪些事实不是直觉能猜到的、改错会写坏库或编译炸？

- **kotpass 0.13.0 二次哈希坑**：`Credentials.passphrase.binary` 已是 `SHA256(passwordUtf8)`，`KeyTransform.compositeKey` = `SHA256(passphrase.binary + key.binary)`。
  把已算好的 `compositeKey` 塞进 `Credentials.passphrase` 会被再哈希一次导致派生错误 ⇒ 必须由桥接 `KdfProvider.transformKey` **忽略入参 compositeKey、用真 `compositeKey` 派生**；占位 `Credentials` 只作容器非空。
- **encode 写回链**：kotpass `decode` 把 `Credentials` 存进 `KeePassDatabase.credentials` 供 `encode` 复用 ⇒ 钥匙坯会话的 `encode` 必须走 `bridge.providerForEncode()`（**永不命中缓存**，对新盐真派生并记录），产完字节 `bridge.commitEncoded(bytes)` 按新 `kdfDigest` 挂加速器供 `verifyEncoded` 命中。金牌测试「钥匙坯会话写回后用真实原密码复开内容完整」在 `KdbxKeyMaterialTest` 常驻。
- **抗换盐**：KDBX 每次保存 `regenerateVectors` 换盐 ⇒ `transformedKey` 失效、`compositeKey` 不变。外部 KeePassXC 换盐后首次开房用 `compositeKey` 补算一次（不跑密码哈希开销以外的重复流程、**无需用户重输密码**）并调 `refreshKeyMaterialRoom` 回填加速器。
- **detekt `TooManyFunctions ≤40` 零豁免**：`VaultRepositoryImpl`（原 40）、`Kdbx`（原 40）、`HouseKeyStore`（原 39）都贴线，新增能力一律放独立类/object/属性挂接对象（`KdbxKeyMaterial`、`KdbxRoomUnlocker`、`PassLockDoor`、`HouseDoorLockRepositoryImpl`），不加 `@Suppress`。
- **脚本切 Kotlin 源码的教训**：按「找下一个 `{` 配平」切表达式体函数会误吞下一个函数（曾吞 `sealRoom`），跨大段删函数会破坏花括号平衡。
  凡大改老文件，优先从 `git show HEAD` 取原文用**精确子串匹配**重打补丁；改完必须真跑 `compileDebugKotlin`（detekt 不做符号解析，坏 import 也能绿）。
- **测试陷阱**：删测试方法会留孤儿/连排 `@Test`（全仓扫描器确认为 0）；`StateFlow` 调 `distinctUntilChanged()` 是 `DEPRECATION_ERROR`；`KdbxCreator` 跨模块 internal 不可直接构造，测试用公开 `Kdbx.createVault` 或同模块 `KdbxCreator`；`fun interface` 带默认方法不用 mockk，直接 lambda。

## §3 本地门禁与出包实证（2026-12-27 真跑）

这章回答：本地哪些关真跑过、过了多少、哪一条红有干净 HEAD 对照证据？

- **三关分开单跑**：`./gradlew.bat detekt`（10 模块 BUILD SUCCESSFUL，0 findings，终态 `data:kdbx` / `data:repository` 重跑后亦绿）；
  `./gradlew.bat :app:compileFullDebugKotlin`（BUILD SUCCESSFUL）；`./gradlew.bat :app:assembleFullDebug`（BUILD SUCCESSFUL，2 分钟）。
- **分模块单元测试（每次独立 `./gradlew.bat :module:testDebugUnitTest` 调用，不加 `--tests` 过滤，跑全量）**：

| 模块 | 用例数 | 失败 / 错误 / 跳过 | 说明 |
|---|---|---|---|
| `app`（`testFullDebugUnitTest`） | 983 | 0 / 0 / 0 | 最终代码 jar 上重跑 1m06s，`EXIT=0`；含新增 `UnifiedDoorUnlockTest` |
| `data:kdbx` | 296 | 0 / 0 / 0 | 含 `KdbxKeyMaterialTest` / `KdbxTransformKeyCacheTest` |
| `data:repository` | 379 | 0 / 0 / 0 | 含 `VaultRepositoryKeyMaterialRoomTest` / `PassLockDoorTest` / `RoomReconcilerTest` / `HouseLockLegacyCleanupTest` |
| `data:bitwarden` | 139 | 0 / 0 / 0 | 未改，全量回归通过 |
| `domain` | 17 | 0 / 0 / 0 | 含 `WeakPinCheckerTest` |
| `core:crypto` | 195 | 0 / 0 / 0 | 全量回归通过 |
| `core:common` | 194 | 0 / 0 / 0 | 全量回归通过 |
| `core:model` | 26 | 0 / 0 / 0 | 全量回归通过 |
| 合计（9 个含测试模块） | **2229** | **0 / 0 / 0** | `core:database` 无单测（0 例），不计入 |

- **既有 Windows 失败（与本次无关，有干净 HEAD 对照）**：`core:datastore` 36 例中 3 例失败、1 跳过，均在 `GlassPreferencesTest`（2 例）与
  `VaultixPreferencesMaskNotesTest`（1 例），报错 `java.io.IOException: Unable to rename ...preferences_pb.tmp to ...preferences_pb`。
  取证：建临时 worktree `D:/Vaultix-head-verify` 指干净 `HEAD`（`584edad5`，复制 `local.properties` / `keystore.properties`），
  只跑这两个测试类得到**完全相同的 7 跑 3 败同因失败**，跑完已 `git worktree remove --force` 清理。
  原因属 Windows 下 DataStore 覆盖重命名语义差异（Linux CI 通过）；这两个测试文件本次零改动，**未改动无关测试凑绿**。
- **静态门禁**：`check_production_safety.py`（裸 Log 0 / `!!` 0 / 门面装配在位）、`check_orphan_strings.py --gate`（114/114 基线内）、
  `check_ui_hardcoded_text.py`、`check_orphan_state.py`、`check_state_flattening.py`、`check_import_packages.py`、`check_signature_types.py`、
  `check_topbar_contract.py`（含 `--selftest` 13/13）、`check_compile_smells.py`（全量 684 文件 0 问题）、文档三关
  （`check_issues_index.py` / `check_md_links.py` / `check_no_fix_register.py`）及编码、图标几何门禁全部通过。
  例外说明：`check_workflow_secret_env.py` 等 4 个 workflow 辅助检查因本机 Python 未装 `PyYAML` 未能启动（环境缺依赖，非代码红；CI 环境有该依赖）。
- **检查器脚本自身的两处 Windows 缺陷已修**（改的是检查器，不是放宽业务契约）：
  ① `.ai/tools/check_topbar_contract.py`：`os.path.relpath` 在 Windows 返回反斜杠导致 `rel != TOPBAR_FILE` 把定义文件误判为页面；
  已 `.replace(os.sep, "/")` 统一正斜杠，并在 `--selftest` 假顶栏 `base` 里补 `val barPadding = 72.dp` 使这类回归以后能在自检暴露（修后 13/13 全抓）。
  ② `.ai/tools/check_compile_smells.py`：规则 A 原先未剥字符串字面量，把测试断言里的 `"Icons.Filled.Warning"` 字符串误判为图标引用；
  已加 `strip_non_code` 先剥块/行注释与字符串再匹配 `Icons.*`（`import` 仍在原文匹配），全量 684 文件通过且真实漏 import 仍会被抓。
  ③ 批量测试启动器教训：Windows Python `subprocess.run(['./gradlew.bat', ...])` 经 cmd 执行不识别 `./` 前缀（日志报 `'.' 不是内部或外部命令`），
  导致 0 秒假失败；改回 Bash 直接顺序调用 `./gradlew.bat` 后正常。

## §4 真机装机与首轮实测取证

这章回答：装进用户手机的是哪个包、装机有没有丢数据、首次解锁日志证明了什么？

- **设备与连接**：荣耀 `BKQ-AN00`，Android 17（SDK 37）。无线 ADB mDNS 设备名重启 server 后会短暂 `offline`；
  改用固定 IP:端口直连 `adb connect 192.168.1.113:43247` + `-s 192.168.1.113:43247` 后全程稳定（不反复 `kill-server`）。
- **签名与覆盖安装**：本地 `assembleFullDebug` 使用项目发布密钥（`D:\vaultix-release.jks`），证书 SHA-256 `7e6c8c073d0c1a3b8fd8acf6e5d070acd73fdaf2986ca717de27183f395c1fd8`
  与手机原已装 APK 逐字节一致；仓库 `VERSION=0.15.5`（`versionCode=15005`）与手机原版本同码 ⇒ `adb install -r` 覆盖安装成功、数据全保留。
- **最终装机核证**：最终 APK（含诊断日志与双废弃别名清理）本地与设备拉回包 SHA-256 **双向一致**：
  大小 `42,546,051` B，SHA-256 `53f02c7b0e7e9e09a7c08d02d893dbae4e8c1ad0899c2f1737abaa5c60d74b4d`（装机时间 17:50:51）。
- **首轮 UI 观察**：冷启动后渲染出 `N1` 连体 Split Button（squircle 盾徽、「解锁 Vaultix / 指纹、PIN 或密码都能解锁」、左片「指纹解锁」+ 右片下拉片），
  自动弹出系统指纹验证框（截图存档在本地未入库目录 `build/device-check/launch1.png`）。
- **误触事件与纪律（重要）**：17:41:23 用户已在手机上完成一次解锁，随后 AI 在「假设还停在指纹弹窗」的前提下盲发 `input keyevent 4`，
  该返回键落到了已解锁的主界面上把 App 退回桌面。⇒ **铁律：用户在手机上操作时，禁止盲发任何按键/点击；每次发键前必须先查 `topResumedActivity` 与目标控件存在性。**
  绝不代输用户 PIN / 密码（防触发 5 次熔断，也避免接触口令）。
- **17:52:10 用户最终包上亲手解锁的日志证据（PID 7971，`FATAL EXCEPTION` = 0）**：
  - `VaultixAutofill: fanout start first=<Bitwarden 域名> rest=0` → `fanout first → Opened`（`.362 → .406`，约 **44ms**）→ `fanout done first=Opened opened=0 failed=0`：只开目标库、零后台扇出预开；
  - `VaultixReconcile: 补封对账完成 total=3 已有=3 暂存补封=0 Bitwarden补封=0 待凭据=0`：本机 3 个库房间信封全部齐备，补封器纯对账无开库；
  - `run-as ls files/`：`files/kdf_derived/` 目录**已不存在**，证明 `HouseLockLegacyCleanup` 在真机文件系统上已执行到位。
- **新增可观测日志 tag（`VaultixLog` 门面，均不含口令/密钥/vaultId 原文）**：
  - `VaultixKeyMaterial`：`钥匙坯开库成功 accelSkipped=<bool> costMs=<n> items=<n>` / 失败 `reason=<异常简单类名>`；
  - `VaultixRoomUnlock`：`KV2 开房成功 accelSkipped=<bool> refreshedEnvelope=<bool>`、`旧 KDXP 信封开库成功，已原地升级为 KV2` 及对应失败分类；
  - `VaultixReconcile`：`补封对账完成 total=… 已有=… 暂存补封=… Bitwarden补封=… 待凭据=…` / `跳过补封对账：房钥匙不在内存`。
  抓法：`adb -s <serial> logcat -d --pid=$(adb -s <serial> shell pidof io.vaultix.vaultix)` 拉到本地后过滤上述 tag（不在设备端 grep 防 `adbd` 命令回显假命中）。
- **退役清理补齐的一处细节**：核对 `git show HEAD` 确认 `house_lock_auto` 与 `house_user_locked::*` 均存于 `SecureCredentialStore`（删除介质正确），
  并补上删除 Never 免认证 KEK 的 Keystore 别名 `vaultix_auto_unlock_kek`（与 `vaultix_kdf_derived_kek` 一起放入 `RETIRED_KEYSTORE_ALIASES`）；
  指纹门锁 KEK 为 `vaultix_local_unlock_kek` 明确排除；`quick_unlock_scope` 只是 `LocalUnlockEnrollment` 维护的展示镜像、不参与判定，保留不删，
  施工单 §3.5 原多写的「范围镜像偏好」措辞已同步修正。

## §5 收尾状态与待办（交给下一棒 / 用户手验后）

这章回答：现在还剩什么没做、用户验收通过后下一步怎么做？

- **已完成**：6 批代码 + 单测 + `strings.xml` 文案（孤儿串维持 114 基线）+ 定稿/施工单/8.2 约定/README 状态块同步；
  README 从 406 行 / 52KB 瘦身为 156 行 / 18.6KB，迁出的 12-21～12-25 旧详块逐字归档到 `.ai/archive/README-状态块-2026-12-21至27-part1.md` 与 `part2.md`（链接前缀已改 `../`，链接门禁通过）。
- **待用户真机手验**：按 [施工工作单](../Docs/progress/unified-doorlock-keyring-rework.md) §4 的 10 条场景验收（重点：切 KDBX 库的 `accelSkipped` 毫秒表现、
  手动锁后取消指纹的 `B1` 行为、密码锁启停与独立 5 次计数、弱 PIN 琥珀卡、网盘 KDBX 外部换盐自动回填）。
- **提交与推送纪律**：等用户明确点头后再 `git add` / `commit`（commit message 不用反引号，`git commit -F` 用 `C:/…` Windows 路径）；
  日常只推 `main`（推前仍先问用户）；**绝不 push `rele`**；发版前必须先 bump `VERSION`（当前 `0.15.5` 与手机/线上版本同号）。
