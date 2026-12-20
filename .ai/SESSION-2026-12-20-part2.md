# SESSION 2026-12-20（part2）—— 流畅度诊断 + autofill 卡顿修复 + 本机构建

> **一句话**：真机 gfxinfo + 静态审查诊断 HONOR BKQ-AN00 流畅度 ⇒ 中等卡顿、瓶颈在 **UI/主线程**
> （autofill 解锁回填在主线程做图标磁盘 I/O + DB 读取的不对称 bug）；只改 2 个文件把回填 IO 段
> 挪离主线程，编译与单测全绿；本机 APK 构建成功并以 AS 调试模式安装到手机。签名一致性核对已完成（结论：一致 ✅，见 §4）。

## §0 背景与范围

- 设备 **HONOR BKQ-AN00**；方法 = 真机 `adb shell dumpsys gfxinfo` + 静态代码审查。
- 本次为工作记录；代码改动已完成并被用户接受，本文只追记「做了什么 / 为什么 / 结果如何」。
- 与同日 `SESSION-2026-12-20.md`（新建条目表单观感三修 / 库菜单）主题不同，故另起 part2。

## §1 流畅度诊断（已完成）

### §1.1 结论

- **中等卡顿**；瓶颈在 **UI / 主线程**（Slow UI thread = 200 帧），**GPU 非瓶颈**（99 分位 8ms）。

### §1.2 gfxinfo 数据

- 总帧 **3111** / Janky **216**（**6.94%**）
- 分位 50 / 90 / 95 / 99 = **6 / 13 / 29 / 69 ms**
- Missed Vsync = **149**
- 长尾：**150ms×3、200ms×4、300ms×2**

### §1.3 根因（按优先级）

- **P0-1**：autofill 解锁回填在**主线程**做图标磁盘 I/O + 位图解码
  （`AutofillActivity.kt:654/701/846/920` → `AutofillDatasets.kt:186` → `AutofillItemIcon.kt:129`）。
  Service 主线已有 `prepareIcon` 预生成（`VaultixAutofillService.kt:360`），**回填路径漏了** ⇒ 不对称 bug。
- **P0-2**：同路径**主线程 DB / DataStore 读取**
  （`AutofillActivity.kt:899/903/914` → `AutofillCandidateSource.kt:80`）。
- **P1-3**：`cryptoDispatcher` 仅 **2 槽**与 KDF 争用（`ItemRepositoryImpl.kt:695`）—— **未修**。
- **已排除**：Compose 列表（`ItemsScreen.kt:2352` 正确使用 `key` + `contentType` + 预取）。

## §2 卡顿修复（已完成，用户已接受改动）

### §2.1 改动清单（仅 2 文件）

| 文件 | 改动 |
|---|---|
| `app/src/main/java/io/vaultix/vaultix/autofill/AutofillActivity.kt` | `deliverPendingFill()` 从 Main 挪到 **IO**；`buildPendingResponse` 拆为 **IO 段**（DB/DataStore 读取 + 候选匹配 + `prepareIcon` 预生成图标）和 **Main 段**（`FillResponse.Builder` / `datasetFor` 纯对象组装）。 |
| `app/src/main/java/io/vaultix/vaultix/autofill/engine/AutofillDatasetFactory.kt` | `datasetFor` 的 icon 改为**必传非 null**（L89）；`plainDatasetFor`（L175）补传 icon。 |

### §2.2 功能不变性

- 结果集**顺序 / 数量未变**；图标**逐像素一致**；异常语义未变；生命周期未变；CP 流程未变。

### §2.3 验证

- 通过 AS 自带 JBR 编译，`compileFullDebugKotlin` **通过**。
- autofill 单测 **full / offline 各 205 passed, 0 failed**。

### §2.4 环境注

- 命令行 `JAVA_HOME` = JDK17，但 `gradle-daemon-jvm.properties` 要求 toolchain **25** ⇒ 必须用 **AS Gradle/JBR** 编译。

## §3 本机 APK 构建与安装（已完成）

- 本机构建成功，并用 **AS 调试模式**安装到手机（HONOR BKQ-AN00）。

## §4 签名一致性核对（已完成 · 结论：一致 ✅）

- **结论**：本机 APK 与 GitHub 上的 Release APK（稳定版 + 预览版）使用**同一张证书**，
  可互相覆盖安装，不会签名冲突。

### §4.1 本机 APK 签名

- 产物：`app/build/outputs/apk/full/debug/app-full-debug.apk`（38.2 MB，2026-12-20 12:08）。
- 签名：**仅 v2**；证书 DN `CN=Vaultix, O=Vaultix`；SHA-256
  `7e6c8c073d0c1a3b8fd8acf6e5d070acd73fdaf2986ca717de27183f395c1fd8`；**RSA 2048**。
- **不是 Android 默认 debug 签名**（默认 DN 是 `CN=Android Debug`），而是项目自有发布密钥：
  `keystore.properties` 被 gitignore，指向 `D:/vaultix-release.jks`，别名 `vaultix`，
  keytool 指纹与 APK 一致。
- 设计意图：自 2026-09-17 起本项目故意用发布密钥签 debug 包
  （[app/build.gradle.kts:156-167](file:///D:/Vaultix/app/build.gradle.kts#L156-L167)），
  让 debug / release / CI 产物可互相覆盖安装。

### §4.2 仓库配置（取证）

- 密钥取用链：`app/build.gradle.kts:97-180`（环境变量 → keystore.properties → 默认 jks）。
- `.gitignore:45,63-65` 排除 keystore / 证书 / 私钥，**仓库未提交任何密钥**。
- 本地 `main` 与 `origin/main` 同步（0 0）。

### §4.3 CI 与 Release 配置

- CI（`.github/workflows/ci-debug.yml:532-743`、`release.yml:114-310`）从 GitHub Secrets
  `SIGNING_KEYSTORE_BASE64` 解码**同一把固定密钥**；仅 Secret 缺失时才回退一次性密钥，
  Release 页公布指纹供核对。

### §4.4 发布 APK 对比

- 稳定版 v0.13.19 的 `Vaultix-v0.13.19.apk`（7.16 MB）已下载并 apksigner 验证，
  SHA-256 `7e6c8c07...c1fd8` 与本机**逐字节相同**。
- 预览版 `Vaultix-169be40.apk` Release 页公布指纹同为 `7e6c8c07...c1fd8`
  （下载未完成，但指纹已足够判定）。

### §4.5 注意（签名相同 ≠ 代码相同）

- 本机有两个 autofill 源文件 + `gradle.properties` 未提交改动，故本机 APK 与 GitHub 预览包
  **代码内容可能不同**（38,158,474 vs 38,157,058 字节），但**签名证书相同**，覆盖安装没问题。
- 全程只读，未修改项目文件，仅向临时目录下载了用于核验的 APK。

## §5 未决与指针

- **P1-3** `cryptoDispatcher` 槽位争用（复核见 §6；**尚未修**）。
- §4 签名一致性核对**已完成**（结论：一致 ✅，见 §4）。
- 记录约定见 `conventions/8.9-文档分篇.md`（会话日志按天一篇、超长分 `-part2`）。

## §6 P1-3 复核（2026-12-20 下午 · 仅排查，未改代码）

> 一句话：原判断「KDF 与条目解密争 2 槽」**归因不准**——生产 KDF 根本不经过
> `@CryptoDispatcher`；但 2 槽争用**真实存在**，重活是导入/导出/格式转换，
> 且读侧多路全量解密自身也在抢这 2 槽，并存在「导出占槽反等读解密」的饥饿隐患。

### §6.1 原判断的偏差（KDF 不在这个调度器上）

- `BitwardenAuthRepository.deriveMasterKey` / 导出侧 `deriveExportKey` 都是**同步**调用
  （`BitwardenAuthRepository.kt:180/211/426`、`BitwardenEncryptedExporter.kt:128/138`、
  `BitwardenEncryptedImporter.kt:190/200`），运行在调用方上下文：`UnlockViewModel` 显式
  `withContext(ioContext = Dispatchers.IO)`（`UnlockViewModel.kt:510/651/731`）；PIN/房钥匙
  Argon2（`PinKeyWrapper.deriveKey`）同样在 IO。
- KDBX 解锁/写回的 Argon2 走 kotpass `KdfProvider`，在 `KdbxItemRepository.serialWrite`
  的 `Dispatchers.IO`（`KdbxItemRepository.kt:116`）或 `UnlockViewModel` 的 IO 上，不经过它。
- `VaultixCrypto.deriveMasterKeyArgon2Suspending / deriveMasterKeyPbkdf2Suspending`
  （真正 `withContext(@CryptoDispatcher)` 的两个封装，`VaultixCrypto.kt:311-330`）**全仓仅单测调用**，
  生产零引用。`CryptoModule.kt:32-49` 的 `limitedParallelism(2)` 仍是为 Argon2 防 OOM，但目前
  只为上述死代码与共享它的仓储服务。

### §6.2 真正占槽的（秒级重活）

- `VaultExportRepositoryImpl.exportEncryptedJson`（`VaultExportRepositoryImpl.kt:69`）：
  `withContext(cryptoDispatcher)` 内做导出密码 KDF（Argon2id/PBKDF2）+ 全库字段加密。
- `VaultConverterRepositoryImpl` 三个方法（`.kt:66/83/100`）：`previewJsonImport`、
  `convertJsonToKdbx`、`convertKdbxToJson` 整段都在 `withContext(cryptoDispatcher)`，
  每次都含 KDF 派生 + 全量加解密，CPU 阻塞数秒，**独占 1 槽**。

### §6.3 读侧也在这 2 槽上（全量重解密、无共享）

- `ItemRepositoryImpl.observeState`（`.kt:695`，`flowOn(cryptoDispatcher)`）：每次 Room
  invalidation（写入/同步/软删/恢复）把整个库所有条目重跑 JSON 解析 + 逐字段 AES-GCM 解密
  （`CipherMapper.toDomain`），非增量。
- `ItemRepositoryImpl.observeTrash`（`.kt:242`）、`FolderRepositoryImpl.observeFolders`
  （`.kt:98`）、`OrganizationRepositoryImpl.observeOrganizations / observeCollections`
  （`.kt:67/80`）同样 `flowOn(cryptoDispatcher)`；这四路**没有** `shareIn`，每个收集器各算一遍
  （`ItemsViewModel` / `FoldersViewModel` / `ItemDetailViewModel` 并存时重复解密同一份 folders）。
- 解锁瞬间 `sessions.unlockedIds` 变化会同时触发 items / trash / folders / organizations /
  collections 五路全量解密，一起在 2 槽排队。

### §6.4 额外隐患：占槽后反向等槽（饥饿）

- `exportEncryptedJson` 在 `withContext(cryptoDispatcher)`（已占 1 槽）内部又调用
  `folderRepository.observeFolders(vaultId).first()`（冷流，解密要再占同一个 2 槽池）。
  若此刻第 2 槽被另一个长任务（转换/另一次导出/长 items 全量解密）占着 ⇒ 导出等 folders 解密、
  folders 解密等槽释放；两路导出并发时互相等 = 直到取消才解开，一路导出 + 一路转换时则卡住数秒。

### §6.5 对流畅度的影响（判断）

- P1-3 不是上次真机 6.94% janky 的主因（主因 P0-1/P0-2 已修）。
- 仍会在两类场景造成可感知读延迟：① 正在加密导出 / 导入 / 格式转换时，回列表、自动填充
  （`observeItems` 缓存未命中时）或删除后刷新要排队等秒级任务释放槽；
  ② 解锁 / 同步写入后五路全量解密在 2 槽上互相排队。
- P0 修复后 autofill 候选读取已挪 IO，但 `observeItems` 首次/失效后的解密仍在 `cryptoDispatcher`。

### §6.6 修复方向（待用户确认，本次未改）

- **方案 A（推荐，最小改动）**：读侧解码脱离 2 槽限流——`observeState` / `observeTrash` /
  `observeFolders` / `observeOrganizations` / `observeCollections` 改用并发的
  `Dispatchers.Default`（与 2026-11-08 对 `kdbxItems` / `kdbxTrash` 的处理同款），
  `@CryptoDispatcher` 留给 KDF/批量加解密。AES 解密切片无 64MiB 内存峰值，不需要限 2 槽。
- **方案 B**：`VaultExportRepositoryImpl` / `VaultConverterRepositoryImpl` 的 `withContext` 改用
  独立调度器（如 `Dispatchers.Default.limitedParallelism(1)` 或 IO），不再与读解密共用池。
- **方案 C（消除 §6.4）**：导出先在 `cryptoDispatcher` 外层取好快照（items + folders），
  再进 `withContext(cryptoDispatcher)`；避免持槽期间反向调用读解密。
- 次要：folders / organizations / collections 读流可考虑共享（`shareIn`）避免重复解密。

### §6.7 涉及文件与行号（复核基准 = 当前工作树，main `93b58237` + 未提交 P0 改动）

- `core/crypto/src/main/java/io/vaultix/crypto/di/CryptoModule.kt:32-49`
- `core/crypto/src/main/java/io/vaultix/crypto/VaultixCrypto.kt:75,311-330`
- `data/repository/src/main/java/io/vaultix/data/repository/ItemRepositoryImpl.kt:204-209,242,695`
- `data/repository/src/main/java/io/vaultix/data/repository/FolderRepositoryImpl.kt:98`
- `data/repository/src/main/java/io/vaultix/data/repository/OrganizationRepositoryImpl.kt:67,80`
- `data/repository/src/main/java/io/vaultix/data/repository/VaultExportRepositoryImpl.kt:69-74`
- `data/repository/src/main/java/io/vaultix/data/repository/VaultConverterRepositoryImpl.kt:66,83,100`
- `data/bitwarden/src/main/java/io/vaultix/data/bitwarden/auth/BitwardenAuthRepository.kt:180,211,426-427`
- `data/repository/src/main/java/io/vaultix/data/repository/KdbxItemRepository.kt:116`

## §7 P1-3 修复实施（2026-12-20 下午 · 方案 A + C，用户确认「可以」）

> 一句话：读侧五路解密从 `@CryptoDispatcher`（2 槽）挪到不限并发的 `Dispatchers.Default`；
> 导出改为先取快照再进 `cryptoDispatcher`；仓储单测 + app 编译 + detekt 全绿。

### §7.1 方案 A：读侧解码脱离 2 槽

- `ItemRepositoryImpl.kt`：`observeState`（`flowOn` → `Dispatchers.Default`）、
  `observeTrash`（Bitwarden 分支 `flowOn` → `Dispatchers.Default`）；构造函数移除
  `@CryptoDispatcher cryptoDispatcher`（不再需要注入）。
- `FolderRepositoryImpl.kt`：`observeFolders` 的 `flowOn` → `Dispatchers.Default`；构造函数移除该参数。
- `OrganizationRepositoryImpl.kt`：`observeOrganizations` / `observeCollections` 的 `flowOn` →
  `Dispatchers.Default`；构造函数移除该参数。
- `VaultExportRepositoryImpl` / `VaultConverterRepositoryImpl` / `VaultixCrypto` 保留
  `@CryptoDispatcher`（真正的批量加解密 / KDF 语义不变）。
- 测试同步：`ItemRepositoryImplTest`（3 处）、`FolderRepositoryImplTest`、
  `OrganizationRepositoryImplTest` 移除 `cryptoDispatcher = Dispatchers.Default` 传参
  （`VaultExportRepositoryImplTest` 的注入保留）；相关 KDoc 更新为「读侧默认调度器」。

### §7.2 方案 C：导出不再持槽等读解密

- `VaultExportRepositoryImpl.exportEncryptedJson`：把 `observeItems().first()` /
  `observeFolders().first()` 快照读取移到 `withContext(cryptoDispatcher)` **之前**，
  槽内只做 `facade.export(...)`；消除 §6.4 的饥饿隐患。

### §7.3 验证（命令均以 AS JBR JDK 25 运行：`JAVA_HOME="D:/Program Files/Android/Android Studio/jbr"`）

- `./gradlew :data:repository:testDebugUnitTest :app:compileFullDebugKotlin` ⇒ **BUILD SUCCESSFUL**
  （仅既有警告，无新增错误；`:app:compileFullDebugKotlin` 含 Hilt 图重建通过）。
- `./gradlew :data:repository:testDebugUnitTest` 复跑 ⇒ **BUILD SUCCESSFUL**
  （仓库模块 XML 汇总：**363 tests, 0 failures, 0 errors, 0 skipped**）。
- `./gradlew :data:repository:detekt` ⇒ **BUILD SUCCESSFUL**（0 issue）。

### §7.5 未做的事/边界

- 未改 `VaultConverterRepositoryImpl` 的调度器（仍走 `@CryptoDispatcher`，属方案 B 范畴，本次未做）。
- folders / organizations / collections 读流仍未共享（`shareIn`）——重复解密仍存在，但已不占 2 槽。

### §7.4 本机构建与真机安装（2026-12-20 13:46–13:50）

- `./gradlew :app:assembleFullDebug` ⇒ **BUILD SUCCESSFUL**（AS JBR JDK 25），
  产物 `app/build/outputs/apk/full/debug/app-full-debug.apk`（38,157,042 B，13:46）。
- `adb install -r app-full-debug.apk` ⇒ **Success**（HONOR BKQ-AN00，`lastUpdateTime=2026-12-20 13:49:52`）。
- `am start -W -n io.vaultix.vaultix/.MainActivity` ⇒ `topResumedActivity=MainActivity`，
  crash buffer 无 `io.vaultix.vaultix` 记录。
- 真机流畅度/功能复测留给用户在手机上操作验证（P1-3 主要是排队延迟，无显式回归入口）。

## §8 占用 / 流畅度进一步优化（2026-12-20 下午 · 用户问「占用还能优化吗」）

> 一句话：真机基线是 **debug + 调试器连接态**（`mDebugging=true`），内存 PSS ~288–320MB、
> 存储仅 ~2.2MB、后台空闲 CPU 0%；落地 3 项低风险优化（增量解码缓存、列表过滤下主线程、
> 站点分组标签去重），单测 / detekt / 出包 / 装机全绿。

### §8.1 真机基线（HONOR BKQ-AN00，install 后 pid 19449）

- `dumpsys meminfo`（刚装完冷启后）：**TOTAL PSS 288,009KB**（RSS 459,440KB）；
  其中 Java Heap 76.8MB、Native Heap 36.1MB、Graphics 31.7MB、EGL mtrack 27.9MB、
  **Unknown 103.5MB**（未归类私有脏页，debug/调试器态下占大头）；此前后台态快照 312,356KB
  （Dalvik Heap 73.7MB / Unknown 103.4MB）。⚠️ 进程带 `mDebugging=true`，不能当作 release 数值。
- 线程 53 个（多数为系统/框架线程：DefaultDispatch×8、arch_disk_io×4、OkHttp TaskRunner×2、
  Okio Watchdog / ProtoLog / profiler 等），无异常膨胀线程池。
- 存储（`run-as du`）：cache 619K、files 219K、databases 980K、code_cache 3.5K、shared_prefs 40K —— 很小。
- 后台 GC 日志：约 135s 一轮（释放 82MB/区间），无持续泄漏迹象；`dumpsys cpuinfo` 应用 0%。
- 发现的代码侧浪费：① `observeState` 每次 Room 失效整库重解密 + 每次新实例（GC 压力、
  Compose 不稳定参数逐行重组）；② `ItemsViewModel.visibleItems` 的过滤/排序跑在 `viewModelScope`（主线程）；
  ③ `groupBySite` 对同站点多条重复调 `siteLabel`（应用名要查 PackageManager，同键每条一次 IPC）。

### §8.2 本次落地（3 项，低风险，不改功能语义）

1. **增量解码缓存**（`ItemRepositoryImpl.kt`）：`observeState` 增加 `DecodedRowsCache`（行 id → 密文快照 + 解密结果/null）。
   - 行密文没变 ⇒ 复用同一个 `VaultItem` 实例，仅重解变化的行；同步/编辑/软删不再整库重解。
   - 复用实例让 Compose 跳过未变行（强跳过按实例比较）。
   - 安全边界：`!isUnlocked` / 空库 / `keyOf==null` / 密钥引用变化（换密钥）都清空缓存；每次按 live 行 id `retainAll` 裁剪，删除行不留明文。
   - 「全部解不出 ⇒ `sessions.lock(vaultId)`」副作用保留（`decoded.isEmpty()` 判据不变）。
   - 新增单测 `observeItems_incrementalDecode_reusesUnchangedRow_andClearsOnLock`：
     未变行 `assertSame`、变更行新实例、锁后重新解锁 `assertNotSame`（注意 `VaultSessionManager.lock` 会 `clear()` 密钥，测试用 `key.duplicate()` 预先复制）。
2. **列表过滤/排序离开主线程**（`ItemsViewModel.kt`）：`visibleItems` 流加 `.flowOn(Dispatchers.Default)`。
3. **分组标签去重**（`ItemsGrouping.kt`）：`groupBySite` 对同 key 只调一次 `siteLabel`（避免重复 PackageManager IPC）。

### §8.3 验证与真机安装

- `./gradlew :data:repository:testDebugUnitTest` ⇒ **364 tests, 0 failures**。
- `./gradlew :app:testFullDebugUnitTest --tests "io.vaultix.vaultix.ui.items.*"` ⇒ **68 tests, 0 failures**。
- `:app:compileFullDebugKotlin`、`:data:repository:detekt`、`:app:detekt` ⇒ **BUILD SUCCESSFUL**（0 issue）。
- `./gradlew :app:assembleFullDebug` ⇒ BUILD SUCCESSFUL；`adb install -r` ⇒ Success
  （`lastUpdateTime=2026-12-20 14:09:06`）；`am start -W` 后 `topResumedActivity=MainActivity`，crash buffer 空。

### §8.4 未做 / 后续可选项（按收益）

- **用 release/profileable 包复测**内存与帧率（当前 debug + JDWP 数值偏高，`Unknown` 103MB 需在非调试态复核）。
- **Baseline Profile + Macrobenchmark**（`Docs/17 §8` 仍未配置）⇒ 启动与首滚。
- **方案 B**：`VaultConverterRepositoryImpl`（及导出）改用独立调度器，避免导出/转换彼此争 2 槽（读侧已不再受影响）。
- folders / organizations / collections 读流 `shareIn` 共享（多收集器重复解密）。
- 把 `observeTrash` / folders / orgs 也接入增量缓存；`groupItems`（站点分组会查 PackageManager）真正移到后台线程/VM 派生流。
- `ItemsScreen.kt` 3145 行（超 `Docs/16` 建议值），可按区块拆分改善可维护性与 JIT 热点。

## §9 编译提速 + 全仓警告清理（2026-12-20 下午 · 用户报「编译慢、好多文件有警告」）

> 一句话：配置缓存落地（空转构建 10s→2s，改单文件编译 34.9s 里配置阶段归零）；
> 修掉 IDE 里失败的 `:app:testOfflineDebugUnitTest`（CRLF 误报）；清空全部 Kotlin 编译警告；
> Android Lint 50 个 error 全部归零（含 11 个真 API 兼容 crash 隐患 + 35 个 Compose 资源查询）。

### §9.1 编译速度诊断（实测）

- 基线（warm）`./gradlew :app:compileFullDebugKotlin --profile`：总 10.1s——
  Startup 2.35s + Configuring Projects 2.39s + Dependency Resolution 4.31s + Task Execution 9.67s（106 up-to-date）；
  根因：`gradle.properties` 未开启配置缓存，每次构建都要重跑配置 + 依赖解析。
- 机器：8 逻辑核 / 15.8GB RAM，构建期间仅 ~1.9GB 空闲（commit 25.4/27.8GB）；
  Android Studio `studio64` 约 3.6GB、Gradle daemon 约 1.4GB WS / 3.1GB commit、另一 JVM 3.2GB commit。
- 单文件改动 profile（配置缓存复用后）：总 34.9s = `:app:compileFullDebugKotlin` 19.5s +
  `:app:kspFullDebugKotlin` 12.6s（Hilt KSP）+ 其它；配置阶段 0s。
- 环境坑：`gradle/gradle-daemon-jvm.properties`（未跟踪，本地文件）把 daemon toolchain 钉在
  JDK 25 + foojay 下载 URL；命令行若 `JAVA_HOME` 是 JDK17 会尝试联网拉 JDK；
  AS 工程 JDK 是 `jbr-25`。CLI 需 `JAVA_HOME="D:/Program Files/Android/Android Studio/jbr"`。

### §9.2 编译提速落地

- `gradle.properties`：新增 `org.gradle.configuration-cache=true`。
- `app/build.gradle.kts`：`VERSION` 与 `keystore.properties` 改为
  `providers.fileContents(...).asText.orNull`（配置缓存可跟踪输入；避免直接读文件导致改了版本/签名配置还复用旧缓存）。
- 验证：临时把 `VERSION` 改成 `0.13.190` ⇒ 输出
  `cannot be reused because file 'VERSION' has changed` 且 BuildConfig 随之更新；已恢复 `0.13.19`。
- 实测：空转构建 10s → 2s（profile 3.7s，Configuring/DependencyResolution 0s）。

### §9.3 IDE 单测失败根因（非本次改动引入）

- `:app:testOfflineDebugUnitTest` 在 Windows 失败：`SettingsTransitionRulesTest`「settingsGraph 没有结束括号」。
- 根因：`git config core.autocrlf=true` ⇒ 工作区 CRLF，而测试用 `source.indexOf("\n}\n")` 只认 LF。
- 修法：`SettingsTransitionRulesTest` 增加 `normalizedText()`（`replace("\r\n", "\n")`）后再扫描。
- 结果：离线 Debug 单测 **881 tests, 0 failures, 0 errors**。

### §9.4 Kotlin 编译警告清零（93+23 条 → 0）

- 22 个文件：`androidx.hilt.navigation.compose.hiltViewModel` → `androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel`。
- 4 个文件废弃图标 → `Icons.AutoMirrored.Filled.Notes / OpenInNew / Backspace`。
- 8 处 `Modifier.menuAnchor()` → `menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable / PrimaryEditable)`
  （`ItemFormDialog` 4、`PasskeyCreateActivity` 2（含 1 个可编辑搜索框）、`TotpCodesScreen` 2）。
- `PasskeysScreen`：`LocalClipboardManager.setText` → `LocalClipboard` + `ClipEntry(ClipData.newPlainText(...))` + `rememberCoroutineScope`。
- `AutofillIntents`：`Intent.getParcelableArrayListExtra<T>` → `IntentCompat.getParcelableArrayListExtra(intent, key, Class)`。
- `AutofillDatasets`：API 37 弃用的 `setValue(id,value)` 局部 `@Suppress("DEPRECATION")`（新 Field API 仅 API 37+，minSdk 26 仍需旧重载）。
- `QrScannerContent`：CameraX `setTargetResolution` → `ResolutionSelector + ResolutionStrategy(FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)`。
- `OneDriveAuthManager`：旧三参 `acquireTokenSilent(Array,IAccount,String)` → `AcquireTokenSilentParameters.Builder().withScopes(SCOPES).forAccount(account).fromAuthority(account.authority).build()`；
  去掉多余 `?: COMMON_AUTHORITY` / `?.`。
- 其它：`OneDriveGraphClient` 删除未用 `Unit` 分支；`OneDriveUploadResumePolicy` / `KdbxItemMapper` / `FillAssistRepository` / `ItemRepositoryImpl(row.origin)` 去掉多余安全调用；
  `KdbxTransformKeyCache` 重写参数名对齐 `KdfProvider.kdfParameters`；`FileKdbxFileCache` 删除尾部无用 `Unit`；
  `AssistStructureParser` 去掉 `hint?.toString()` 冗余转换，`NodePath` 未检查泛型转换改逐元素安全转换；
  `FolderNameDialog` 去冗余 cast；`UnlockScreen` 用 K2 布尔变量收窄去掉 `?.let`；
  `TrashCleanupPolicy`（+ 测试）`kotlinx.datetime.Instant` → `kotlin.time.Instant`；
  补 `@OptIn`：`ItemRepositoryImpl` / `FolderRepositoryImpl` / `CardWalletViewModel`（`ExperimentalCoroutinesApi`）、
  `AutofillItemIcon`（`ExperimentalCoilApi`）、`HouseKeyStoreTest`（`DelicateCoroutinesApi`）、
  `CachedKdbxFileSourceTest` / `KdbxCloudSyncCoordinatorTest` / `KdbxSyncOrchestratorTest`（`ExperimentalCoroutinesApi`）；
  测试 mock answers 的 `; Unit` 改为 `-=`（`HouseKeyStoreTest` / `LegacyQuickUnlockCleanupTest` / `WebDavCredentialStoreTest`）；
  bitwarden / kdbx 测试去掉 21 处冗余 `!!`。
- 验证：`compileFullDebugKotlin / compileFullDebugUnitTestKotlin / compileDebugKotlin / compileDebugUnitTestKotlin`
  与各模块 `testDebugUnitTest` 均 **0 warnings / 0 errors**。

### §9.5 Android Lint：50 error → 0（剩 282 warning / 4 hint）

- 首次 `:app:lintFullDebug`：**50 errors, 282 warnings, 4 hints**（失败）。
- 修复的 error：
  - `LocalContextGetResourceValueCall` ×35：`context.getString` → `LocalResources.current.getString`
    （`ConversionScreen` 6、`ImportExportScreen` 5、`ItemDetailScreen` 2、`ItemsScreen` 10、`TotpCodesScreen` 4、`TrashScreen` 5、`VaultListScreen` 3）。
  - `NewApi` ×11（真实低版本 crash 面）：
    - `Theme.kt` 动态取色增加显式 `SDK_INT >= S` 条件；
    - `LiquidGlassOptics.saturatedBlur` 增加 `< S return blur` 门控；
    - `AssistStructureParser.webScheme` 增加 `>= P` 门控；
    - `AutofillActivity` `CredentialProviderRequestManager.markUserPreVerified()` 增加 `>= UPSIDE_DOWN_CAKE` 门控；
    - `AutofillSaveInfo`：`< O_MR1 (27)` 直接返回 null（原先 API 26 调 `SaveInfo.Builder` 会崩）；
    - `CallingAppOrigin.signerDigestOrNull` 增加 `>= P` 门控（`SigningInfo` API 28）；
    - `VaultixAutofillService` `FillResponse.Builder.setHeader` 抽 `attachBrandHeader()` 并 `>= P` 门控
      （顺带解决 detekt `CyclomaticComplexMethod`：buildResponse 15 > 14）。
  - `ContextCastToActivity` ×2：`BiometricPrompter` / `ScreenSecurityEffect` 改用 `LocalActivity.current`。
  - `MissingPermission` ×1：`SmartCopyNotifier.copyPasswordThenOfferUsername` 局部 `@SuppressLint("MissingPermission")`
    （`canNotify()` 已显式检查 `POST_NOTIFICATIONS` + 系统通知开关）。
  - `StartActivityAndCollapseDeprecated` ×1：`AutofillTileService.onClick` 局部 `@SuppressLint`（API<34 只能用旧 Intent 重载）。
- 复跑 `:app:lintFullDebug` ⇒ **BUILD SUCCESSFUL**（errors 0；XML 统计 Warning 282 / Hint 4）。
- 剩余 warning 分类（未批量动，避免误删/行为漂移）：UnusedResources 117、UnusedAttribute 81、VectorPath 27、
  NewerVersionAvailable 18、UseKtx 12、ObsoleteSdkInt 6、ModifierParameter 5、其余零星 16。

### §9.6 验证汇总

- `:app:testOfflineDebugUnitTest`：**881 tests, 0 failures**；`:data:repository:testDebugUnitTest`：**364 tests, 0 failures**；
  `:core:common` / `:data:bitwarden` / `:data:kdbx` 单测通过。
- `detekt` 全模块通过；`compile*Kotlin` 全绿 0 warning；`:app:lintFullDebug` 通过（0 error）。

### §9.7 收尾复验与装机

- 首轮全量离线测试暴露静态门禁 `ThemeDefaultRulesTest`：要求保留 `dynamicColor && supportsDynamicColor()` 原文；
  调整为 `dynamicColor && supportsDynamicColor() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S`
  （原串保留 + 显式门控满足 lint NewApi）。
- 最终 `:app:testOfflineDebugUnitTest :app:lintFullDebug` ⇒ **BUILD SUCCESSFUL**（399 tasks）；离线单测 **881 / 0 failures**，lint **0 error**（282 warning / 4 hint 未批量动）。
- `assembleFullDebug` 重新出包（38,895,786 B，15:18）→ `adb install -r` Success（`lastUpdateTime=2026-12-20 15:19:35`）；
  `am start -W` 后 MainActivity 前台、crash buffer 空。
