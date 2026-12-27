# 统一门锁与钥匙坯房间定稿 · 第 1 篇（模型、门锁与信封载荷）

> 主篇索引：[`统一门锁与钥匙坯房间-定稿.md`](./统一门锁与钥匙坯房间-定稿.md)
> 本篇 4 章 · 起于「§0 一句话结论」
> 状态：模型、规则与 UI 均已拍板（2026-12-27，UI 见第 2 篇 §8）· **已实施落码，待真机手验**

## §0 一句话结论

> 指纹、PIN、密码三把平行门锁只包同一把「房钥匙」；开门锁只代表拿到腰间钥匙串，
> **当场只拧开目标那一间，其余房间凭「钥匙坯信封」按需毫秒级拧开（零 Argon2、零二次认证）**；
> 锁库只有唯一动作 `lockAll`：房钥匙、全部会话、内存密钥缓存一次清零。

---

## §1 拍板记录（本定稿的用户依据）

这章回答：哪些是用户已经拍死的规则，后续会话不得重新论证？

| 时间（2026-12-27） | 用户拍板要点 | 落地含义 |
|---|---|---|
| 13:05 左右 | 「不论 bitwarden、keepass、本地，只要在这个软件里，指纹和 PIN 就可以打开；第一步添加库输密码；后续锁库解锁由 APP 这一套管理」 | 门锁属于 App 全局，不属于单个库；首次绑定库必须验一次库主密码（密码学必要） |
| 13:12 | 「1. 平权吧……PIN 过于简单警告提醒……2. 倾向 A（锁=全屋锁）」 | 指纹与 PIN 行为完全一致；放弃单库锁（`userLocked` 退役）；设置 PIN 时做弱口令警告（提醒不硬拦） |
| 13:12 | 「复杂一点的密码锁管理」 | 在数字 PIN 之外新增字母数字「密码门锁」（第三把平行门锁），包同一把房钥匙 |
| 13:28 | 「选项 1」 | 删除默认库时清掉死的 `default_vault_id`，视同默认库为空，新加库由 `setDefaultIfAbsent` 自动顶上 |

补充澄清（用户已知悉）：代码里 `VaultKind` 只有 `BITWARDEN` 与 `KDBX` 两种；
「KeePass 库」「本地新建库」「网盘库」底层都是 `.kdbx`（`KdbxCreateRepositoryImpl` 本地新建的也是 KDBX 文件），
在信封与解锁链路上同属 `VaultKind.KDBX`，不因文件来源分两套解锁逻辑。

---

## §2 钥匙层级与三把平行门锁

这章回答：门锁有几把、各包什么、新密码锁怎么做、弱 PIN 警告怎么判？

层级保持「房子化」定稿（2026-09-28）的两级骨架，只扩展门锁数量并去掉旁路：

```
门锁层（全部包同一把随机 32B 房钥匙；可只开一种，也可任意组合）
  house_lock_fingerprint   指纹：Keystore KEK（auth-per-use，一次授权一次使用）
  house_lock_pin           PIN：纯数字，Argon2id(64MiB, t=3, p=4) 包裹，全局 5 次熔断
  house_lock_pass（新增）  密码：字母+数字，复用 PinKeyWrapper 的 Argon2id 参数包裹
                          ▼ 任意一把解开即 adoptHouseKey
                 房子钥匙（32B，明文只在内存，lock() 清零）
                          ▼ 纯软件 AES-GCM（AAD 绑 vaultId）
                 房间信封 house_room::<vaultId>（每库一份）
```

- **统一开门入口**：新增唯一领域入口（概念名 `unlockHouse`），三种门锁殊途同归到
  `HouseKeyStore.adoptHouseKey` → 拿到房钥匙 → 同一套后续流程。
  **禁止**再保留「指纹走扇出、PIN 只开单库」（现状 `UnlockViewModel.kt:512–526` 不开 `rest` 的分叉）这类平行路径。
- **密码锁参数**：最少 8 位，须同时含字母与数字（大小写不敏感限制，符号可选）；
  密码锁信封格式复用 `PV1` 结构或新增独立版本前缀（建议新前缀区分「PIN 字符集」与「密码字符集」，防把旧 PIN 误判为弱密码）。
- **PIN 规则不变项**：现有 PIN 实为**固定恰好 6 位数字**（`UnlockViewModel.onPinDigit` 上限即 `PIN_MIN_LENGTH = 6` 且满 6 自动提交），`PIN_MIN_LENGTH = 6` 与 `PIN_MAX_ATTEMPTS = 5` 全局熔断均保留；可变长度 PIN 不在本期范围。密码锁最少 8 位且须含字母与数字，独立 5 次计数与 PIN 互不连坐。
- **弱 PIN 警告（提醒，绝不硬拦）**：命中下列任一模式时在设置 PIN 页给出黄色警示文案：
  1. 常见弱口令字典（如 `123456`、`12345678`、`000000`、`111111`、`888888`、`666666`、`654321`、`112233`、`121212`、`123123` 等内置表）；
  2. 全部位相同（`dddddd`）；
  3. 连续升/降序（`123456`/`234567`/`654321`）；
  4. 短周期重复（`121212`、`123123`）。
- **为什么专打这几类**：5 次熔断防的是盲猜百万空间，防不住 `123456` 在第 1 次就命中；
  警告文案要点明「可能在 5 次重试限制前就被猜到」，并给出路「换一组无规律数字 / 改用密码解锁」。
- **保留的硬约束**：房子化硬约束 #2（一次生物识别授权 = 一次 Keystore 操作）、#3（开一把门锁只 wrap 房钥匙一次）、
  #6（先校验后包裹 / 明文用完即擦）以及 §6 失效矩阵（暂时故障与永久不可解分开、`isUnlocked` 内存态不谎报）继续有效。

---

## §3 房间信封新载荷：钥匙坯（KDBX 跳过 Argon2 的核心）

这章回答：KDBX 信封改存什么、为什么能解决 30 秒 KDF 又不会因外部改文件失效、老信封怎么迁？

### §3.1 实测背景（纠正「KDF 只要几百毫秒」的旧假设）

- `KdbxDerivedKeyDiskCache.kt:16–21` 记录真机实测：某用户库 Argon2 单次 **约 30 秒**（`open=32000ms`），
  参数写在 `.kdbx` 文件头里，Vaultix 不能擅改（擅改等于降抗爆破强度）。
- 若解锁时扇出硬开 3 个同量级 KDBX，无缓存成本约 **90 秒级**——这就是「一解锁就要同时开 N 份」开销问题的真凶。

### §3.2 kotpass 现成接缝（已用字节码核实，不 fork 不改格式）

- kotpass 0.13.0 `DecoderKt.decode(...)` 第 6 个参数就是 `KdfProvider`；
  字节码核实 `KeyTransform.transformedKey` 只做两件事：`compositeKey = SHA256(passphrase ‖ keyfile)`，
  再调 `kdfProvider.transformKey(header.kdfParameters, compositeKey)`，随后用 `masterSeed` 合成 master key 并验文件头 HMAC。
- Vaultix 的 `KdbxOpener.kt:168` **现在就已经传入自定义 `KdfProvider`**（`KdbxTransformKeyCache.providerFor`）。
  ⇒ 只需新增一种「静态回放 `transformedKey`」的 `KdfProvider` 分支即可跳过 Argon2，密钥对不对由文件头 HMAC 与密文完整性兜底。

### §3.3 为什么不能只存 `transformedKey`（关键巧思）

- KDBX 每次保存（含 App 内编辑保存与外部 KeePassXC 保存）都会 `regenerateVectors` **更换 KDF 盐种子**
  （见 `KdbxTransformKeyCache.kt:45`）；盐种子一变，`transformedKey` 立刻失效。
- 若信封只存 `transformedKey`，跨设备一次普通编辑同步就会让信封作废。
- 解法：信封同时存 **`compositeKey`（恒定根基）** 与 **`transformedKey + KDF 参数段摘要`（加速器）**。
  `compositeKey` 只由主密码 + keyfile 决定，与盐种子、条目内容无关。

### §3.4 新房间信封载荷格式

| 库类型 | 信封明文载荷（`KdbxUnlockPayload` 长度前缀编码，外层房钥匙 AES-GCM） | 不再包含 |
|---|---|---|
| Bitwarden | 不变：`64B full key`（`enc‖mac`） | 主密码、token |
| KDBX | 新 magic `0x4B565832`（ASCII `KXV2`，与旧 `KDXP` 区分）+ 定长 32B `compositeKey` + 可选加速器段（`int digestLen`=0或32 + `digest` + `int transformedKeyLen` 与 digest 同 0 或同 32 + `transformedKey`）；加速器允许为空、首次开库自动回填 | **主密码明文字符串、keyfile 原始字节** |

### §3.5 开房间三分叉（`openRoom` 之后）

| 局面 | 判据 | 动作 | 预期耗时 |
|---|---|---|---|
| A. 会话还在内存（切回开过库） | Bitwarden `keyOf != null` / KDBX `Kdbx.isUnlocked` | 直接复用会话，清零读出的信封字节 | **0 ms**（仅软件解信封） |
| B. 日常开库（盐种子未变） | 文件头 KDF 参数 TLV 摘要 == 信封内 `kdfParamsDigest` | 静态 `KdfProvider` 返回信封 `transformedKey` → 正常 decode（验 HMAC、解 XML） | **几十毫秒（0 次 Argon2）** |
| C. 盐种子变了（外部改条目/保存同步） | 摘要不匹配，但凭据（密码未改）未变 | 用信封内 `compositeKey` 走真实 `KdfProvider` 算新 `transformedKey` → decode → 顺手重封信封更新加速器 | 补算一次 KDF，**无需用户重输密码** |

- 若连 `compositeKey` 也解不开（用户在外部改了主密码/keyfile）→ 文件头 HMAC 不过 → 报现有
  `RoomUnlockOutcome.StaleCredentials`，引导输一次新主密码并用 `RoomReseal` 重封该房间信封（纯软件，不碰指纹）。
- **安全收益**：盘上房间信封不再含人类主密码明文与 keyfile 字节，只剩 32B 哈希与派生结果，且必须用房钥匙解开。

### §3.6 二次哈希与写回安全约束（2026-12-27 字节码核证，施工必读）

这小节回答：直接拿 `compositeKey` 喂 kotpass 会在哪里翻车，怎么从结构上杜绝？

1. **`compositeKey` 计算走 `KotpassKdfBridge.compositeKey` 不手写**：kotpass `Credentials.passphrase.binary` 已是 `SHA256(passwordUtf8)`，`key.binary` 来自内部 `parseKeyfile`（兼容 XML keyfile / 原始 32B / 普通文件 sha256 三形态），`KeyTransform.compositeKey` 再对拼接结果做一次 `SHA256`。
   ⚠️ `KeyTransform` 与 `BaseKdfProvider` 同为 Kotlin `internal`（JVM public，Kotlin 直引报 `INVISIBLE_REFERENCE`）⇒ 已在 `KotpassKdfBridge.java` 暴露 `compositeKey(Credentials)`，统一调桥，不自行实现 keyfile 解析。
2. **禁止把 `compositeKey` 塞进 `Credentials.passphrase` 开库**：kotpass 会对其再拼一次 SHA-256（二次哈希）导致真 KDF 算错。
   正确路径：自定义 `KdfProvider` 忽略入参 composite，直接用桥内的真实 `compositeKey` 调 `KotpassKdfBridge.defaultProvider().transformKey`。
3. **写回绝不用假凭据**：`DecoderKt.decode` 会把传入的 `Credentials` 存进 `KeePassDatabase.credentials` 供后续 `encode` 派生写盘密钥。
   ⇒ `KdbxSession` 携带会话级 `bridge: KdbxDerivedKeyBridge?`（实现于 `KdbxKeyMaterial.kt`），`KdbxOpener`（openWithBridge / reopen）、`KdbxEncoder`、`KdbxRoundTrip.verifyEncoded` 统一从会话 `bridge` 取 provider；
   `bridge.providerForEncode` **永不命中缓存**（保存换盐必须真派生），`commitEncoded` 按新字节 `kdfDigest` 挂上加速器供自检与后续开库复用；锁库 `close`/`closeAll` 调用 `bridge.wipe()` 清零。
4. **每次写回必过原密码复开自检**：改密或换 keyfile 成功后，用新密码+keyfile 重算 `compositeKey` 并原地重封 `KV2` 信封；普通内容保存成功后若房钥匙在内存立即软封刷新加速器。
5. **新增门锁接口不进 `VaultRepositoryImpl`**（其函数数已顶 detekt `TooManyFunctions = 40`）：新建 `HouseDoorLockRepository` 集中管密码门锁、统一解锁与按需开库。
