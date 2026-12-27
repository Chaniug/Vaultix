# 统一门锁与钥匙坯房间定稿 · 第 2 篇（开库语义、库生命周期与迁移退役）

> 主篇索引：[`统一门锁与钥匙坯房间-定稿.md`](./统一门锁与钥匙坯房间-定稿.md)
> 上一篇（信封格式与三分叉开库）：[`统一门锁与钥匙坯房间-定稿-part1.md`](./统一门锁与钥匙坯房间-定稿-part1.md)
> 本篇 5 章 · 起于「§4 解锁与锁库语义」

## §4 解锁与锁库语义：开门拿钥匙串，按需拧房间，锁库清全兜

这章回答：解锁一次到底开几个库、锁库清什么、`viewLock` 和 Never 档怎么收口？

### §4.1 解锁（开门锁）只做一件事：拿房钥匙 + 开目标库

- 指纹、PIN、密码任意一种通过 `unlockHouse()` → 房钥匙进内存 → **只打开本次目标库 `targetVaultId`** 后即放行进入主界面。
- **不再做**「后台 `openRemainingInBackground` 把其余已封信封库全部预开」——其余库保持真实锁定态，列表锁图标**稳稳不变绿**。
- 解锁主路径严格最小化：房钥匙落内存 → 开目标房间 → 发 `Unlocked` 事件放行；
  纯对账补封（§5，只封信封不开库）在放行后于后台 IO 协程异步跑，**不占解锁等待时间**。
  目标库自身若无信封但手头有本次凭据，直接在开库当场顺手封好（同 `955c4ce7` 的 `doUnlock` 补封思路）。

### §4.2 按需开房间（房钥匙在内存 = 随时可秒开）

- 当房钥匙在内存（App 处于解锁态）时，以下场景若发现目标库尚未解锁，统一走 **`ensureVaultUnlocked(vaultId)`**：
  切库（`select`）、跨库搜索命中未开库、自动填充 / 通行密钥命中未开库、库列表点开已绑库。
- `ensureVaultUnlocked` 行为：有信封 → `openRoom`（钥匙坯加速，几十毫秒）打开；没信封但会话已在内存 → 直接视为可用；
  没信封且库锁着（典型：待首次纳入库）→ 只需一次该库主密码（指纹/PIN 不能凭空造密码），验完立即封 `KV2` 信封并打开，此后永久免密秒开。
- **自动填充与活跃库边界**：`ActiveVaultStore` 的「单一活跃库」产品定义不变（避免多库候选重复与保存回写错位，见 `ActiveVaultStore.kt:41–43`）；
  自动填充跨库检索是否开放到「全部有信封的库」沿用现有产品口径，**本定稿不改变保存回写目标规则**，只保证被检索到的锁定库能被 `ensureVaultUnlocked` 免认证秒开。

### §4.3 锁库（全锁）只有一个动作、一套语义

- 统一 `lockAll()`：先同步上锁定遮罩/切换根路由到解锁页（UI 先挡住），后台立刻执行：
  ① `houseKeyStore.lock()`（房钥匙清零）→ ② `sessions.lockAll()`（Bitwarden 密钥清零）→ ③ `Kdbx.lockAll()` + `kdbxGroup.clear()`（KDBX 会话清零）
  → ④ 清 `KdbxTransformKeyCache` **纯内存**缓存（不碰盘，盘上已无派生密钥裸缓存）→ ⑤ 清 `UserSession` 内存暂存的待封 `compositeKey`。
- **`viewLock`（查看锁）与「假锁」退役**：废除 8.2 里「密钥原样留着、只遮屏幕」的 `viewLock` 层与 `AutoViewGate`。
  既然钥匙坯开库已是几十毫秒级，「为了回来快而留密钥在内存」失去存在理由；主页锁按钮与超时到期统一走上面的真锁 `lockAll()`。
  ⇒ 同步修订 `8.2-锁与解锁.md` 顶部「两层语义」为**单一真锁层**（8.2 其余生物识别错误码四铁律与失效矩阵纪律保留）。
- **「从不锁定（Never）」档收口**：`VaultTimeout.Never` 的含义收窄为**「切后台不触发超时锁，直到手动锁或杀进程」**；
  **废除** `house_lock_auto` 免认证恢复信封与 `AutoRestoreTrigger` 的进程冷启动免认证恢复。
  杀进程后重新打开 = 房钥匙不在内存 = 必须过一次指纹/PIN/密码（与用户对「锁库就是锁库」的预期一致）。
- **PIN 熔断与逃生门**：`LockedOut`（5 次输错）只锁 PIN 门锁，不清指纹锁与房间信封；主密码解锁路径（Bitwarden 主密码登录/解锁、KDBX 主密码开库）
  始终可用、不依赖房钥匙；主密码解锁成功后若房钥匙可得（如指纹再过一次）即可重设 PIN/重装门锁。

---

## §5 纯对账补封（`reconcileRooms`）与保存后加速器刷新

这章回答：怎么做到「加了库以后永远自动纳入」，又绝不会影响解锁时看到的库状态？

### §5.1 权限隔离的结构保证

- 对账器（概念名 `RoomReconciler`）**只注入 `HouseKeyStore`、`VaultDao`、会话只读接口与文件读取器，不注入 `unlockVaultFromRoom` / `VaultRepository`**。
  它在结构上**没有打开任何库会话的能力**，因此绝不会把某个锁着的库变成「已解锁」。
- 触发时机：每次 `unlockHouse()` 放行后在后台 IO 协程跑一次（不挡解锁放行）；另在「添加库成功」「KDBX 保存成功」后做增量单库对账。

### §5.2 对账规则（逐库独立、幂等、不碰门锁）

| 该库现状 | 对账动作 |
|---|---|
| 已有 `KV2` 信封且加速器新鲜（或加速器为空也可，首次开自动补） | 跳过（只读 `hasRoom` / 信封头版本，毫秒级） |
| 已有旧版主密码信封 | 就地按 §7 无感升级为 `KV2`（只算哈希，不跑 Argon2） |
| 无信封，Bitwarden 会话在内存（`sessions.keyOf` 非空） | 直接封 64B full key（纯软件 AES-GCM） |
| 无信封，KDBX 本次刚验证过凭据（内存暂存有 `compositeKey` + 刚算出的加速器） | 直接封 `KV2`（不重复跑 `Kdbx.verify`，凭据刚验过且盐种子同本次读取） |
| 无信封，库锁着且手头无凭据 | 标记为「待首次解锁自动纳入」（UI 只读横幅文案，不给开关、不弹错）；等 §4.2 首次凭据开库成功后自动封 |

### §5.3 冷启动「先加库、后按指纹」不漏封的关键

- 痛点：添加 KDBX 库成功时若房钥匙不在内存（冷启动未开门锁），过去直接放弃封信封，后续扇出只补目标库导致漏封。
- 新机制：添加 / 主密码验证成功那一刻，`compositeKey`（32B）与本次 KDF 的 `transformedKey`（32B）本来就算出来了。
  若此刻房钥匙不在内存，把这 **64 字节二进制凭据**（不是主密码字符串）放进进程级内存暂存槽（按 `vaultId` 索引，用完 `fill(0)`）并落一个轻量 `pending_seal::<vaultId>` 标记键；
  下一次 `unlockHouse()` 对账时优先消费这些暂存凭据封信封，封成即擦内存、删标记键。进程死亡则标记仍在但暂存为空 → 该库保持「待首次解锁自动纳入」，下次开它时补封，绝不造假信封。
- `QUICK_UNLOCK_SCOPE` 偏好键彻底退出所有判定（与 2026-12-27 `955c4ce7` 方向一致并收尾删净）；「范围已确认」键删除。

### §5.4 KDBX App 内保存后的加速器同步

- App 内保存会换 KDF 盐种子（`regenerateVectors`），使信封里旧 `transformedKey` 摘要过期。
- `KdbxEncoder` 已有 `CapturedKdf` 捕获本次新 `transformedKey`：保存成功且房钥匙在内存时，立即用房钥匙重封该库 `KV2` 信封的加速器部分（保留 `compositeKey` 不变，纯软件毫秒级）。
- 若保存时房钥匙不在内存（极少见：手动密码开的库、App 未开快解），下次 `openRoom` 走 §3.5 分叉 C 自动补算更新，正确性无损。

---

## §6 切换库、换库与退出再新增（库生命周期闭环）

这章回答：切库/换库/退出再加库会不会受影响？答案：解耦活跃库与解锁集合后全部受益，且消除三处历史暗伤。

### §6.1 必要前提：`ActiveVaultStore` 与 `unlocked` 集合解耦

- 现状根因（`ActiveVaultStore.kt:94–102, 140–152`）：`pick` 要求目标库 `in unlocked`，否则回退到默认库或 `unlocked.minOrNull()`（UUID 字典序≈随机）。
  `select(锁定库)` 会被下一轮 `combine` 弹回其它库；后台陆续开库时 `activeVaultId` 还会中途跳变（这是「解锁瞬间看到别的已解开库」的来源之一）。
- 新规则：`activeVaultId` **只按用户选择意图取值**：`sessionSelectedId` → `defaultVaultId`（须在库表中存在）→ 持久化 `active_vault_id`（须存在）→ 库表按稳定顺序的第一个；**不再判断 `in unlocked`**。
- 所有消费方（主界面 Tab、`ItemsViewModel` 等）改为订阅 `activeVaultId` 后调用 `ensureVaultUnlocked`（§4.2）：
  房钥匙在内存 → 几十毫秒静默开库（界面显示该库自身加载态，不切走、不闪空错误态）；房钥匙不在内存 → 根导航统一收敛到解锁页（目标 = `activeVaultId`）。

### §6.2 各场景行为对照

| 场景 | 行为定稿 | 相对现状的收益 |
|---|---|---|
| 切到另一个已绑库 B | `select(B)` 立即切到 B；`ensureVaultUnlocked(B)` 用钥匙坯毫秒级开 B；会话还在则 0ms 瞬时 | 不再跳解锁页、不被 `pick` 弹回、不跳台 |
| 改默认库（不删库） | 只写 `default_vault_id`（沿用 `SettingsViewModel.setDefaultVault`） | 与信封、门锁完全解耦 |
| 退出库 A（`signOut`）再新加 C | A 走现有 `signOut` 清理（保留 vault 卡片、删 A 房间信封与 keyfile 记录/token/缓存）；**不再调全局 `Kdbx.forgetDerivedKeys()`**，只清 A 在内存缓存里的条目 | 修掉现状 A 退出连坐删除 B 的 30 秒 KDF 磁盘缓存（`VaultRepositoryImpl.kt:602`）导致 B 变慢的问题 |
| 删除库 A（`removeVault`） | 删 A 的房间信封、库行及现有缓存清理；**新增**：若 `default_vault_id == A` 则置 `null`，若持久化 `active_vault_id == A` 则置 `null`（`sessionSelectedId` 同步清） | 修掉现状 `removeVault` 不清死 `default_vault_id` 只靠 `pick` 过滤掩盖的隐患 |
| 删掉默认库 A → 新加 C（用户拍板**选项 1**） | A 删除时 `default_vault_id` 已清空（视同默认库为空）→ C 添加成功走现有 `setDefaultIfAbsent` **自动成为新默认库**；若 C 只是退出重登同一库（id 未删）则 `default_vault_id` 不动 | 默认库自动落到新主力库，无需手动再去设置 |
| 新增库 C 时房钥匙在内存 | 当场静默封 `KV2` 信封（KDBX 用本次 `compositeKey`，不二次验证不跑多余 KDF；Bitwarden 封会话密钥） | 添加时输一次密码，之后永久快解 |
| 新增库 C 时房钥匙不在内存 | 按 §5.3 暂存 `compositeKey` 待 `unlockHouse` 时补封；C 立即可用 | 冷启动先加库也零漏封 |

- **KDBX「跟随锁定」连坐取消**：废除 `lockVault` 里「锁一个开着的 KDBX 就 `kdbxGroup.clear()` 连带锁其它开着的 KDBX」（`VaultRepositoryImpl.kt` 2026-11-10 注释处）。
  按需开房间后，用户主动锁 App 就是 `lockAll` 全锁；不单独锁某一个已开房间（`lockVault` 对外 UI 入口收敛为全局锁）。

---

## §7 退役清单与无感迁移

这章回答：删哪些旧机制、旧键和旧信封，怎么保证老用户升级后无感且不留孤儿数据？

### §7.1 退役清单（做减法，删掉以下历史叠加机制）

| 退役对象 | 文件/键位置 | 退役原因 |
|---|---|---|
| `AutoRestoreTrigger` 与 `AutoUnlockRepositoryImpl.restore` | `app/.../security/AutoRestoreTrigger.kt`、`data/.../AutoUnlockRepositoryImpl.kt` | 免认证先开库进内存，与「锁库即真锁」冲突 |
| `AutoViewGate` 与 `viewLock` / `ViewLockedContent` | `app/.../security/AutoViewGate.kt`、`VaultSessionManager.viewLockedIds`、`UnlockScreen` | 「假锁」遮屏；真锁毫秒级可达后无存在必要 |
| `house_lock_auto` 免认证恢复信封（Never 档专用） | `HouseKeyStore` auto envelope 一组方法、`AutoUnlockKeyStore` | 绕过门锁恢复房钥匙；退役后升级时一次性删键 |
| `AndroidDerivedKeyDiskCache`（`kdf_derived/` 目录） | `KdbxDerivedKeyDiskCache.kt`、`VaultixApplication.kt:142` 安装调用 | 免认证 Keystore 包裹、锁库不删的派生密钥残留；加速改由房钥匙信封承担，升级时删目录 |
| `KdbxDerivedKeyDiskCache` 配套免认证 Keystore 别名 | 该类内 Keystore alias | 删完文件后不再创建 |
| `house_user_locked::<vaultId>` 标记与 `kdbxGroup` 跟随锁定 | `HouseKeyStore` userLocked 一组方法、`VaultRepositoryImpl.lockVault` | 单库锁退役（选 A 全屋锁），升级时清理旧键 |
| `QUICK_UNLOCK_SCOPE` / `scope_confirmed` 判定 | `VaultixPreferences` 及相关消费点（`955c4ce7` 后仅剩展示镜像） | 全库覆盖无范围概念，真源恒为房间信封本身 |

### §7.2 老信封 → `KV2` 的无感迁移（零 Argon2 瞬时升级）

- 旧 KDBX 信封里是 `KdbxUnlockPayload(masterPassword, keyFileBytes)`。升级发生在 `unlockHouse()` 后的对账或首次读该信封时：
  1. 用房钥匙解旧信封 → 内存里得到 `masterPassword` 与 `keyFileBytes`；
  2. **只做 SHA-256 拼哈希算出 `compositeKey`**（纯 CPU 微秒级，**不跑 Argon2**）；
  3. 若内存缓存恰好有该 `compositeKey` 对应的 `transformedKey` 且 `kdfDigest` 与当前文件头一致，一并填入加速器；否则加速器留空；
  4. 用内存里的房钥匙软封装写成 `KV2` 覆盖旧键（同键覆盖，无新孤儿），立刻 `fill(0)` 清掉解出的主密码字节。
- 加速器为空的 `KV2` 信封第一次真正 `openRoom` 时走 §3.5 分叉 C（拿 `compositeKey` 算一次 KDF 回填加速器），**首次开库后永久免 KDF**。
  ⇒ 迁移过程用户**不用重输任何密码**，解锁页**不会因为批量迁移多烧几十秒 KDF**。
- Bitwarden 旧信封本来就是 64B full key，无需改动格式。

### §7.3 安全不变式（施工中不可妥协）

1. 任何时刻盘上不得存在「不经指纹/PIN/密码门锁就能恢复房钥匙」的 `house_lock_*` 信封。
2. 任何时刻盘上不得存在「不经房钥匙就能解开 KDBX」的落盘派生密钥（`kdf_derived/` 清空）。
3. 房钥匙明文只活内存，`lockAll` 后连同所有会话、内存派生缓存、暂存 `compositeKey` 一并清零。
4. 房间信封里不再出现 KDBX 主密码明文字符串（迁移完成后旧格式字节被同键覆盖消除）。

---

## §8 UI 定稿（N1 + N4 + B1 + 2A + 3A，2026-12-27 拍板）

这章回答：最终选中的界面方案是什么、各状态与文案怎么定？

用户原话拍板：「按照你推荐的来吧」（确认 2026-12-27 趋势对比组推荐的组合）。参照图真源：
[unlock-unified-keyring-ui-options-2026-12-27.html](../../Docs/progress/unlock-unified-keyring-ui-options-2026-12-27.html)。

| 部位 | 选中编号 | 定稿细则（施工按此，不再重新投票） |
|---|---|---|
| 默认解锁屏（有指纹锁时） | **`N1` 连体 Split Button** | 上方单层 squircle 徽标（圆角 24dp，无圆饼叠放）+ `解锁 Vaultix` + 副标题「指纹、PIN 或密码都能解锁」；拇指区连体钮：左片实心主色 `指纹解锁`（圆角 `28,6,6,28`dp、高 56dp）、右片浅蓝 tonal 下拉箭头片（圆角 `6,28,28,6`dp、56×56dp），间距 3dp，用普通 `Surface`/`Button` 自绘形状（**不依赖** alpha 实验 `SplitButton` API、无按压形变）。右片**恒弹同一个菜单**（不因配置不同变脸），只列已启用的「PIN 码解锁」「密码解锁」+ 恒有的「库主密码解锁」；底部仅一枚轻字链「换一个库」（多库时显示）。保留进页自动弹一次指纹 |
| 展开 PIN 态 | **`N4` 六槽光标盘** | 固定 **6 槽**（与现状 `onPinDigit` 上限 6 位一致）：已填格内圆点、当前格蓝色描边 + 底部小光标；下方**无边框大数字键盘**（24sp、48dp 触控区）；**满 6 位自动提交**（不加独立解锁大按钮）；错时只变红字提示**不 shake**；有指纹时右上角显示「收起」回 `N1` |
| 展开密码态 | 简洁密码输入框（参考 `N1` 区块统一展开态的密码版） | 圆角输入框（标签「解锁密码」，眼睛显隐、`KeyboardType.Password`）+ 主色「解锁」按钮（带唯一忙碌圈），回车/按钮提交（不自动提交）；若同时开了 PIN，底部轻文字链「改用数字 PIN」切六槽盘；有指纹时右上角「收起」回 `N1` |
| 库主密码兜底 / 首次绑定 | 复用现有 `PasswordForm` + `VaultHeader` | **不新造**库主密码表单；标签保持「库主密码」与 App 口令区分，附一句说明「首次绑定新库或门锁不可用时的兜底」；该兜底态不显示指纹小图标与 PIN 文字链（避免与全局门锁入口重复），只保留「返回指纹/口令解锁」（有门锁时）与「换一个库」 |
| 无指纹锁时的默认态 | 直接进口令输入态 | 只开 PIN → `PinSlots`；只开密码 → `Passphrase`；两者都开 → 默认 `PinSlots`（密码框底部可切）；**不显示「收起」按钮**（收起后无门可入）；三把锁全没开 → 直接进库主密码兜底态 |
| 取消指纹弹窗后 | **`B1` 保持当前态** | 不切换 `doorPane`、不自动弹键盘、不清已输入内容；仅复位 `submitting = false` 防死锁（8.2 铁律①）；删除旧的 `biometricCancelTick` 取消后自动聚焦弹键盘行为 |
| 设置「解锁方式」页 | **`2A` 三行独立开关** | 三行：指纹解锁 / PIN 码解锁（副标题「6 位数字 · 连续输错 5 次锁定」）/ 密码解锁（副标题「字母与数字组合 · 至少 8 位」）；**开关 = 启停，点行 = 修改（未启用时点行 = 开启设置）**（同步改 9-30 旧「整行=开关」KDoc，定稿以此为准）；下方说明卡「三种方式打开的是同一个应用锁。你可以只开其中一种，也可以全开；添加、更换或删除密码库都不需要重新设置它们。」 |
| 弱 PIN 提醒 | **`3A` 内联琥珀色警示卡** | 设 PIN 命中弱口令（字典 / 全同 / 升降序 / 短周期重复，纯函数 `WeakPinChecker` 判定）时，在 PIN 输入下方显示警示卡：标题「这个 PIN 过于常见」+ 正文「“%1$s” 属于常见弱口令组合，可能在 5 次重试限制前被猜到。建议换无规律数字，或改用密码解锁。」；主按钮「换一组 PIN」（清空重输），次级白底按钮「我了解风险，仍要用这个 PIN」，底部链接「改用密码解锁」。**提醒不硬拦**，文案全入 `strings.xml` |
| 锁定三档预设彩蛋 | **`S0` 本期不做** | 1Password 式「方便 / 平衡 / 严格」三档预设卡留作**后续可选迭代**，本期不扩大范围；保留现有锁定时长下拉设置，但其到期统一触发真锁 `lockAll`（`Never` 仅表示切后台不计时锁，手动锁/杀进程重启仍须过门锁） |

补充 UI 原则：「默认屏好不好看」与「输口令好不好输」分成两个状态；转场不用花哨动效，锁/解锁根跳转使用不透明硬切（`EnterTransition.None` / `ExitTransition.None`）。
