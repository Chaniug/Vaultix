# 统一门锁与钥匙坯房间 · 批次 1～3 施工卡

> 总览与红线：[`unified-doorlock-keyring-rework.md`](./unified-doorlock-keyring-rework.md)（开工前先读总览 §1 纪律与 §3 红线）
> **状态**：✅ 已实施（批次 1～3 已落码，门禁绿；✅ 已推送 main、已随 v0.15.6/v0.15.7 发布且真机已验收，无需续做）
> 定稿真源：`.ai/decisions/统一门锁与钥匙坯房间-定稿-part1.md`（§1～§3）与 `-part2.md`（§8 UI 定稿）
> 本篇范围：**批次 1（KDBX 钥匙坯底座）→ 批次 2（`KV2` 信封双格式）→ 批次 3（密码门锁 + 弱 PIN + 设置 `2A`）**

---

## 批次 1：KDBX 钥匙坯开库与写回底座（纯新增能力，不改现有解锁行为）

这章回答：怎样让 `data:kdbx` 只靠 `compositeKey` 就能安全开库、保存写回，而不用存主密码？

### 1.1 已字节码核证的事实（照此实现，不要自己发明）

- kotpass 0.13.0 `KeyTransform.transformedKey` 内部：`compositeKey = sha256(passphrase.hash + key)` 后调
  `kdfProvider.transformKey(header.kdfParameters, compositeKey)`；`KdfProvider` 是 `decode` 唯一 KDF 入口。
- **坑 1（二次哈希）**：`Credentials.passphrase` 存的是 `SHA256(passwordUtf8)`，`KeyTransform.compositeKey` 会对 `passphrase.hash + key` 再 `SHA256`。
  ⇒ 信封里的 `compositeKey` **绝不能**直接塞进 `Credentials.passphrase`（会被再哈希一次导致真 KDF 错钥）。
  正确做法：自定义 `KdfProvider` **忽略入参 `compositeKey`**，改用会话持有的真实 `compositeKey` 去跑底层 KDF。
- **坑 2（写回污染）**：`decode` 会把传入 `Credentials` 存进 `KeePassDatabase.credentials` 供后续 `encode` 派生密钥（字节码核实）。
  ⇒ 用 `compositeKey` 开库时，`encode` 的 provider 同样要忽略假入参、用真 `compositeKey`，且 **`KdbxRoundTrip.verifyEncoded` 也须用同一 provider**，否则自检误判不可写。
- **坑 3（encode 字节未产出）**：`encode` 先换盐跑 `transformKey` 才产文件字节，中途算不了 `kdfDigest(bytes)`。
  ⇒ 捕获型 provider 先记派生出的 `transformedKey`，拿到完整 `bytes` 后用 `KdbxTransformKeyCache.kdfDigest(bytes)` 算新摘要回填（同 `commitCaptured` 口径）。
- `KeyTransform`（`app.keemobile.kotpass.cryptography.KeyTransform`）的 `INSTANCE` 与 `compositeKey(Credentials)` 均为 `public`；
  `Credentials.Companion.from(...)` 也为 `public`。⇒ 计算 `compositeKey` **直接调 kotpass 的 public API**，不要手写 keyfile 解析（XML keyfile / 原始 32B / 普通文件 sha256 三种形态交给它解析）。

### 1.2 改动文件与新增接口

- 新增 `data/kdbx/src/main/java/io/vaultix/data/kdbx/KdbxKeySource.kt`（`internal sealed interface`）：
  - `PasswordCredentials(val credentials: Credentials)`：现有密码开库路径（行为与现状逐字一致，继续走 `KdbxTransformKeyCache` 现有逻辑）；
  - `CompositeDerived(val compositeKey: SecureBytes)`：来自 `KV2` 信封的 32B 钥匙坯（`SecureBytes` 供 `lock()` 时 `zero()`）。
- 新增同包 `EnvelopeKdfProvider.kt`（实现 `KdfProvider`）：
  - 构造参数：`realCompositeKey: ByteArray`、`cachedTransformedKey: ByteArray?`、`expectedKdfDigest: ByteArray?`、`actualFileKdfDigest: ByteArray?`、`allowCacheHit: Boolean`；
  - `transformKey(kdfParameters, ignoredComposite)`：
    - `allowCacheHit && cachedTransformedKey != null && expectedKdfDigest.contentEquals(actualFileKdfDigest)` → 返回 `cachedTransformedKey.copyOf()`（**0 次 Argon2**），记录 `usedAccelerator = true`；
    - 否则调 `KotpassKdfBridge.defaultProvider().transformKey(kdfParameters, realCompositeKey)`（真 Argon2 派生），存下本次输出 `lastDerivedTransformedKey` 供回填，返回其副本；
  - `encode` 模式（另开工厂或 `forEncode` 参数）：**恒 `allowCacheHit = false`**，只捕获派生结果。
- `KdbxSession`（`KdbxOpener.kt:34`）：保留 `credentials: Credentials` 字段兼容 kotpass 容器签名，另加 `val keySource: KdbxKeySource`（默认 `PasswordCredentials(credentials)`）。
- 统一 provider 出口（消除三处各自拼缓存）：
  - `KdbxOpener` 新增内部函数 `openWithCompositeKey(vaultId, source, compositeKey, cachedKey, expectedKdfDigest)`：
    读入 `bytes` 后算 `actualKdfDigest = KdbxTransformKeyCache.kdfDigest(bytes)`，构造 `EnvelopeKdfProvider(allowCacheHit = true, ...)`，占位 `Credentials` 传给 `KeePassDatabase.decode`，
    成功后 `KdbxSession(keySource = CompositeDerived(SecureBytes.of(compositeKey.copyOf())))` 入 `KdbxSessionStore`；
  - `KdbxEncoder.encode` 与 `KdbxRoundTrip.verifyEncoded`：增加接收会话/显式 `KdfProvider` 的重载（保留原签名委托，现有密码调用方零改动）；
    当 `session.keySource is CompositeDerived` 时，`encode` 与随后的 `verifyEncoded` 共用本次派生的新 `transformedKey`（用新 bytes 的 `kdfDigest` 校验命中后自检，不再跑第二遍 Argon2）；
  - 提供会话派生密钥清理窄方法：`Kdbx.clearDerivedKeyMemoryCache()`（只清内存不清盘，供后续 `lockAll` 调；磁盘缓存在批次 6 才删，本批不提前断旧路径）。

### 1.3 `Kdbx` 门面新增公开契约与单测

- 公开数据类（`data/kdbx`）`KdbxKeyMaterialUnlock(val transformedKey: ByteArray, val kdfDigest: ByteArray, val usedAccelerator: Boolean)`（用完调用方清零）。
- 门面方法：
  - `suspend fun unlockWithCompositeKey(vaultId: String, source: KdbxFileSource, compositeKey: ByteArray, cachedTransformedKey: ByteArray? = null, expectedKdfDigest: ByteArray? = null): Result<KdbxKeyMaterialUnlock>`；
  - `fun computeCompositeKey(password: String, keyFileBytes: ByteArray?): ByteArray`：调 `KeyTransform.compositeKey(...)` 构造凭据计算；内部临时 byte 数组用完清零（若 `computeCompositeKey` 放 `Kdbx` 门面需 `suspend`/非阻塞包装按现有 `Kdbx` 风格定）。
- 新增单测 `data/kdbx/src/test/java/io/vaultix/data/kdbx/KdbxCompositeKeyUnlockTest.kt`（Argon2 参数在测试里调小，参照现有测试夹具）：
  1. `computeCompositeKey` 结果与 kotpass `KeyTransform.compositeKey` 对同组密码+keyfile 算出的值逐字节相等（覆盖无 keyfile / XML keyfile / 原始 32B keyfile 三形态）；
  2. 带正确 `cachedTransformedKey` + 匹配摘要开库：底层 KDF 引擎调用次数 = **0**，且能读到条目；
  3. 摘要故意不匹配（模拟换盐）：自动用 `compositeKey` 派生新 `transformedKey` 开库成功，`usedAccelerator == false`，返回的新加速器与真实派生值一致；
  4. **【红线金牌测试】写回闭环**：用 `KV2`（无密码）方式开库 → 改一条目标题 → 走 `Kdbx` 保存到临时文件 → **用原始主密码 + keyfile 调旧 `Kdbx.unlock` 重新打开** → 断言新标题在、其它条目完整、往返自检通过；
  5. 错误 `compositeKey` 开库：失败归类与现有凭据错误一致，绝不进会话表、绝不写出坏缓存。

### 1.4 本批门禁

- `./gradlew.bat :data:kdbx:testDebugUnitTest`（或该模块实际单测任务名，先 `tasks` 确认 variant 名）+ `./gradlew.bat detekt` + 增量编译；
  跑现有 `data:kdbx` 全量单测确认旧路径零回归。本批不动 UI、不动 `strings.xml`，可以独立合入。

---

## 批次 2：`KV2` 信封格式与房间双格式读写（data 层双格式兼容）

这章回答：怎么让房间信封从「存主密码」换成「存钥匙坯」，同时保证所有老用户的旧信封仍然打得开？

### 2.1 线格式（与 `KdbxUnlockPayload` 同一套风格，靠 magic 一眼区分新旧）

新建 `data/repository/src/main/java/io/vaultix/data/repository/KdbxRoomPayload.kt`（`internal object`）：

```
[int magic = 0x4B565832]              // ASCII "KXV2"（旧格式 KDXP = 0x4B445850，互不混淆）
[32 bytes compositeKey]               // 定长 32，解码强校验剩余长度
[int digestLen]                       // 0 = 无加速器；>0 时须等于 32
[byte ... digest]                     // KDF 参数段 TLV 摘要
[int transformedKeyLen]               // 与 digestLen 同 0 或同 32（不允许一个 0 一个非 0）
[byte ... transformedKey]             // 32B 派生加速器
```

- 解码结果 `sealed interface Decode`：`Ok(compositeKey: ByteArray, transformedKey: ByteArray?, kdfDigest: ByteArray?)` / `Malformed(detail: String)`；
  读到 `magic == 0x4B445850` 返回明确的 `LegacyPasswordEnvelope` 分支（或直接由 `openRoom` 先读 4B magic 分流，本对象只认 `KXV2`），越界/残留多余字节一律 `Malformed` 不抛异常。
- 提供 `fun encode(compositeKey: ByteArray, transformedKey: ByteArray? = null, kdfDigest: ByteArray? = null): ByteArray`（`require` 长度合法；写完后内部临时副本清零，入参 `compositeKey` 所有权归调用方）。

### 2.2 封装侧改造（`LocalUnlockEnrollment`）

- `Prepared` 的 `plaintext` 注释更新为「Bitwarden 64B 密钥 / KDBX `KXV2` 载荷字节」，不再含 KDBX 主密码明文。
- `prepareKdbx` 流程改为：
  1. 先照旧 `Kdbx.verify(source, masterPassword, keyFileBytes)` 真验一次（**先校验后包裹**纪律不变）；
  2. 验过后调 `Kdbx.computeCompositeKey(masterPassword, keyFileBytes)` 得 `compositeKey`（纯哈希微秒级）；
  3. 加速器获取（本批允许加速器留空以省一次 KDF）：若 `KdbxTransformKeyCache` 内存里恰好已有该 `(kdfDigest, compositeKey)` 对应值则取出填入（在 `Kdbx` 门面加一个只查内存缓存的非阻塞读取函数 `peekCachedDerivedKey(compositeKey, kdfDigest)`），查不到就**留空**，绝不在备料时白跑一次 Argon2；
  4. `KdbxRoomPayload.encode(...)` 封成 `KV2` 字节；方法退出 `finally` 立即擦除临时的 `masterPassword` 派生临时 buffer 与 `keyFileBytes`（`prepareKdbx` 里 `masterPassword: String` 参数不再二次驻留，`Prepared.close()` 照旧清零载荷字节）。
- 新增便捷方法 `sealDerivedEnvelope(vaultId, compositeKey, transformedKey?, kdfDigest?)`（或直接复用 `sealRoomsForVaults` 接收预先编码好的 `Prepared`）：供「刚解锁成功手头已有 `compositeKey`」的调用点与批次 4 对账器复用，避免重复跑 `verify`。

### 2.3 开房间侧改造（`VaultRepositoryImpl.openKdbxFromRoom`）

- 保留现有「`Kdbx.isUnlocked(vaultId)` 会话在内存直接复用」短路（在 `openRoom` 解信封之后），确保切回已开库 0ms。
- `openRoom` 解出的 `payload` 先看前 4 字节 magic：
  - **`KXV2`** → `decode` 出 `compositeKey` 与可选加速器 → 调 `Kdbx.unlockWithCompositeKey(...)` →
    成功后在 `finally` 擦除解出的 `compositeKey`（注意先传给会话/函数，别让会话内的副本被误擦：门面内部须 `copyOf()` 后再交调用方擦）→
    若 `!result.usedAccelerator` 或原信封无加速器：用房钥匙 `sealRoom` 重封带新加速器的 `KXV2` **软封装回填**（毫秒级、不碰指纹）；
  - **旧 `KDXP`** → 走原有 `Kdbx.unlock(password, keyFileBytes)` 路径，成功后**顺手原地升级为 `KV2`**：
    用刚验过的主密码算 `compositeKey`（哈希微秒级），若本次 `Kdbx` 解码走了缓存/派生则取对应 `transformedKey`（门面可加返回本次派生值的内部钩子，取不到就加速器留空），重封 `KV2` 覆盖同键房间信封 → `fill(0)` 主密码。
    **迁移只覆盖原键，不新产生孤儿键，也不在打开时额外跑第二遍 Argon2。**
- `VaultRepositoryBitwardenEnrollTest` / `LocalUnlockEnrollmentAutoEnrollTest` 中针对 KDBX 明文 payload 的旧断言同步更新为 `KV2` 结构断言。

### 2.4 本批新增单测与门禁

- 新增 `KdbxRoomPayloadTest`：round-trip（有/无加速器）、错 magic、`digestLen` 与 `transformedKeyLen` 一 0 一非 0、越界截断、多余尾字节、负数长度 → 全部 `Malformed`。
- 扩展 `LocalUnlockEnrollment` / `VaultRepositoryImpl` 相关测试（mock 注意项目纪律：fun interface 带默认方法别用 mockk，补桩用转发）：
  新封 KDBX 房间信封 decode 后字节里**搜不到主密码 UTF-8 字节序列**（防退化断言）；旧 `KDXP` 信封开库成功且盘上该键已变 `KXV2`；`KV2` 加速器缺失时首次开库后盘上信封已回填加速器。
- 门禁：`detekt`、`:data:repository` 与 `:app` 相关单测、增量编译全绿。

---

## 批次 3：密码门锁 + 弱 PIN 警告 + 设置「解锁方式」`2A` 三行

这章回答：怎么加一把字母数字密码门锁而不破坏现有指纹/PIN，并把设置页改成三行？

### 3.1 数据层：`HouseKeyStore` 新增第三把门锁

- 新键（全在 `SecureCredentialStore`，与旧键并列）：
  - `house_lock_pass`：密码门锁信封（Argon2id 包裹房钥匙）；
  - `house_pass_attempts`：**密码锁独立失败计数**（与 PIN 的 `house_pin_attempts` 互不连坐；输错 PIN 不锁密码、输错密码不锁 PIN）。
- 复用 `PinKeyWrapper` 前先做一件事：读 `PinKeyWrapper.kt` 确认 `deriveKey` 是否对入参直接做 UTF-8 字节（不限制数字）：
  - 若已是纯 UTF-8：直接复用同一个 `pinKeyWrapper` 实例包/解任意密码字符串（前缀 `PV1` 无所谓，因为存于独立键 `house_lock_pass`，`openWithPin` 只读 `house_lock_pin` 键永远碰不到它）；
  - 若内部写死数字校验：抽出通用 `PassphraseKeyWrapper`（或给 `PinKeyWrapper` 加内部无校验入口）再复用，禁止复制一份 Argon2 参数。
- `HouseKeyStore` 新增方法：
  - `hasPassEnvelope()`（同样用 `keysWithPrefix` 只读键名不过 Keystore）；
  - **`hasAnyLock()` 改为 `hasFingerprintEnvelope() || hasPinEnvelope() || hasPassEnvelope()`**（🔴 不改这里会导致删掉指纹+PIN 时密码锁还在却清空所有房间信封！）；
  - `enrollPassLock(passphrase: String)`：先验 `validatePassphrase`（最少 8 位且同时含字母与数字），再遵守与 `enrollPinLock` 相同的 `obtainKeyForLockEnrollment` 顺序约束（另一把锁在但房钥匙不在内存时返回 `HouseKeyUnavailable`，先解旧锁再开新锁）；
  - `openWithPass(passphrase: String): PinOpen`（可复用 `PinOpen` 四态结果或改名通用 `SecretOpen` 别名，避免 app 层类型膨胀）：独立读 `house_pass_attempts`，成功清零，满 `PIN_MAX_ATTEMPTS`（5 次）返回 `LockedOut`；
  - `changePassLock(current, new)`：先验位数 → `openWithPass(current)` 通过 → 重包（顺序即安全边界）；
  - `disablePassLock()`：删 `house_lock_pass` 与 `house_pass_attempts`，随后调 `trimRoomsIfNoLocksRemain()`。
- 若 `HouseKeyStore` 因新增 ~8 个 public 方法触发 detekt `TooManyFunctions`：把密码门锁抽成独立 `@Singleton PassLockStore`（内部持有 `SecureCredentialStore` + `PinKeyWrapper` + 自己的 `Mutex`），由 `HouseKeyStore` 只在 `hasAnyLock()` 里问它一句或把 `PassLockStore` 与 `HouseKeyStore` 并列注入上层；**保证 `trimRoomsIfNoLocksRemain` 的判定仍查三把锁全集**（可把「还剩几把锁」抽成共享查询 `countRemainingLockEnvelopes()`）。

### 3.2 域层接口与 `HouseDoorLockRepository`（避开 `VaultRepositoryImpl` 40 函数上限）

- 新增 `domain/src/main/java/io/vaultix/domain/HouseDoorLockRepository.kt` 接口，集中放全局门锁能力：
  - 密码门锁的启停、查询、解锁（`openWithPass`）、修改（`changePass`）；
  - 统一按当前 PIN / 密码信封真源暴露开关状态流（供设置 `2A` 三行开关订阅，真源仍是信封存在性，不用易漂移偏好布尔）；
  - PIN 设置/修改入口也可一并归拢或保持现有调用点（本批只新增密码接口与必要汇聚，别大改未需要动的旧签名）。
- 新增 `data/repository/.../HouseDoorLockRepositoryImpl.kt` 实现并接 Hilt（`@Binds` / `@Provides` 跟现有 `RepositoryModule` 一致），内部委托 `HouseKeyStore` / 新增 `PassLockStore`。**不向 `VaultRepositoryImpl` 添加任何方法。**

### 3.3 弱 PIN 检测纯函数（纯 JVM 可测）

- 新增 `core/crypto/src/main/java/io/vaultix/crypto/WeakPinChecker.kt`（纯 Kotlin `object`，零 Android 依赖）：
  `fun isWeak(pin: String): Boolean`（长度非 6 也按模式判，但当前 UI 固定 6 位）命中任一项即 true：
  1. 内置常见弱口令 `Set`（至少含：`123456`、`000000`、`111111`、`222222`、`333333`、`666666`、`777777`、`888888`、`999999`、`654321`、`12345678`、`112233`、`121212`、`123123`、`520520`）；
  2. 全字符相同（`pin.toSet().size == 1`）；
  3. 严格升序或降序相邻差恒为 `+1` / `-1`（`123456`/`234567`/`654321`）；
  4. 最小周期重复（周期 1 或周期 2 或周期 3 重复铺满整串，如 `121212`、`123123`）。
- 配套单测 `WeakPinCheckerTest`：常见字典全中、随机 `482915` 不中、`a1b2...`（非纯数字由位数校验先行拦截）不误判。

### 3.4 设置页 UI（`2A` 三行 + `3A` 内联警示卡）

- 找到现有「解锁方式」页与 `QuickUnlockSettingsRows` / `QuickUnlockController`（`.ai/README.md` 指向 `解锁方式` 独立页 `UnlockMethodRoute`，`955c4ce7` 刚改过 `QuickUnlockDialogs.kt`）：
  - 三行并列：① `指纹解锁` ② `PIN 码解锁`（副标题固定写「6 位数字 · 连续输错 5 次锁定」） ③ `密码解锁`（副标题「字母与数字组合 · 至少 8 位」）。
  - 每行：**开关 = 启停，整行点击 = 修改已设密码/PIN**（保持 `QuickUnlockSettingsRows` 现有「整行与拨开关等效」的交互或按用户要的三行直觉：开关 = 启停，整行点击 = 修改（未启用时点行 = 开启设置），按定稿 §8 落实并同步改 9-30 旧「整行=开关」KDoc，写注释钉死）。
  - 三行下方放统一说明卡：`三种方式打开的是同一个应用锁。你可以只开其中一种，也可以全开；添加或更换密码库都不需要重新设置它们。`
  - 开启密码锁/修改密码弹窗：两个输入框（新密码 / 确认密码）+ 校验提示；PIN 设置/修改弹窗加入 `3A` 琥珀色警示卡（Material `AlertDialog` 内嵌圆角卡或 `Card`：背景 `tertiaryContainer` 或暖黄语义色，图标 `Icons.Filled.Warning`，标题「这个 PIN 过于常见」，正文「“%1$s” 属于常见弱口令组合，可能在 5 次重试限制前被猜到。建议换无规律数字，或改用密码解锁。」）；
    命中时主按钮改为「换一组 PIN」（点击清空重输），下方次按钮「我了解风险，仍要用这个 PIN」执行保存，底部链接「改用密码解锁」（跳到密码锁开启弹窗）。未命中时按钮保持正常单一确认流程。
- 所有新文案入 `app/src/main/res/values/strings.xml`；旧设置页若有因改三行废弃的孤儿串（如「生效范围」「本次配置将对全部 N 个密码库生效」若已无引用）一并删除或核对 `check_orphan_strings.py` 基线不增。

### 3.5 本批单测与门禁

- `HouseKeyStore` / `PassLockStore` 单测：密码开房钥匙、独立计数互不连坐、错 5 次熔断、修改密码先验旧、两锁全开只删一把房间还在、**三把锁只剩密码锁时删其它锁不清房间信封**、密码锁也删掉后才清孤儿房间。
- `QuickUnlockControllerTest` 更新为 `2A` 三行状态（不再改已验证的逻辑语义，只扩展第三种开关状态），新增弱 PIN 警告分支测试。
- 门禁三关分开跑 + `check_orphan_strings.py --gate` + `check_ui_hardcoded_text.py` + 增量 `assembleFullDebug` 通过。
