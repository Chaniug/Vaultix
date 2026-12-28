# 统一门锁与钥匙坯房间 · 施工工作单（总览与索引）

> **状态**：📦 **全部完成并已发布（2026-12-28 核销标记）** —— 批次 1～6 全部实施完毕，已推送 `origin/main`（CI 双绿），并随 **v0.15.6 / v0.15.7** 正式发布；真机已多轮验收（切库秒切、不弹额外指纹、不闪解锁页、Never 恢复）。
> ⛔ **后续接力注意：本单（含批次 3、4、5、6 及下方 §4 真机验收清单）已无需再施工或重跑旧验收清单**，仅留作架构原理查阅。
> **上游定稿（必读）**：[`.ai/decisions/统一门锁与钥匙坯房间-定稿.md`](../../.ai/decisions/统一门锁与钥匙坯房间-定稿.md)（part1 / part2）
> **UI 参照稿**：[unlock-unified-keyring-ui-options-2026-12-27.html](./unlock-unified-keyring-ui-options-2026-12-27.html)（N1 默认屏、N4 六槽盘、2A 三行、3A 警示卡）
> 拆篇规则：按 `8.9` §4「跨多批大改造 → 一页总览 + 批次分篇」，施工者只读总览 + 当前批次所在的那一篇。

---

## §0 一句话目标与四条不变式

这章回答：做完之后，用户眼里和代码里的世界长什么样？

> 指纹、PIN、密码三把平行门锁只包一把房钥匙；过任意一门 = 拿到腰间钥匙串，当场只开目标库；
> 其余库凭 `KV2` 钥匙坯信封按需几十毫秒秒开（零 Argon2、零密码、零二次认证）；锁库 = 全屋真清零。

1. **门锁属于 App 全局**：Bitwarden、KeePass、本地库同一套门锁；仅首次绑定或凭据轮换时验一次库主密码。
2. **可预测优先**：解锁后只开目标库，其余库保持真实锁定图标、后台绝不预开变绿；补封对账器无开库权限。
3. **锁 = 真锁**：锁库后房钥匙、Bitwarden 会话、KDBX 会话、内存派生缓存、暂存 `compositeKey` 全部清零；盘上无免认证恢复房钥匙或 KDBX 的旁路。
4. **最快路径不碰慢 KDF**：KDBX 稳态开库走信封内 `transformedKey` 加速器（跳过 Argon2）；外部换盐时自动用 `compositeKey` 补算一次并回填，无需重输密码。

---

## §1 施工纪律与避坑硬约束（全批次适用）

这章回答：动手前必须记住哪些项目门禁与代码上限？（三关命令细则见 `8.6`，此处不重复展开）

- **门禁与编译**：本机用 `./gradlew.bat`（flavor 任务名 `compileFullDebugKotlin` / `testFullDebugUnitTest` / `assembleFullDebug`）；
  发版前或里程碑收口三关**分开单跑**（detekt → 编译+全量单测 → 出包），串跑会崩 daemon。
  CI 里 detekt 跑在编译前，红一个后面全不跑；本地 detekt 明细看 `build/reports/detekt/detekt.xml`。
- **每批独立可合**：六批严格按「先造新件（并行可用）→ 再切主路径 → 最后删旧迁移」排序。
  每批合入 `main` 时都必须编译绿、相关单测绿、旧信封可读；**禁止**出现「上一批删了旧解锁、下一批才写新解锁」的断层。
- **detekt 函数数与行数上限（本项目反复踩坑处）**：
  - `VaultRepositoryImpl` 函数数**顶死 `TooManyFunctions = 40`** ⇒ 新门锁方法**一律不进 `VaultRepositoryImpl`**，新建独立接口
    `domain` 侧 `HouseDoorLockRepository` + `data:repository` 侧 `HouseDoorLockRepositoryImpl`（含密码门锁、PIN/密码各自计数、统一 `unlockHouse` 所需仓库能力）。
  - `ItemsScreen` 贴 `LongMethod ≤150`、`UnlockScreen.kt` 已 1099 行且多处卡圈复杂度 ≤14 ⇒ **UI 拆新子文件**（`DoorLockDefaultPane.kt` / `PinSlotPadPane.kt` / `PassLockInputPane.kt`），不在旧函数里叠 `if`。
  - `HouseKeyStore` 函数已较多（~25+）⇒ 加密码锁方法后若超 `TooManyFunctions`，同步拆 `PassLockStore` 辅助类或上调白名单前先查配置，优先抽离不放宽规则。
- **文案与门禁**：所有新文案进 `app/src/main/res/values/strings.xml`（项目当前仅此一份 `strings.xml`，**没有 `values-en` 目录，别新建**）；
  写完跑 `python .ai/tools/check_orphan_strings.py --gate` 与 `check_ui_hardcoded_text.py`（新文案删旧时要同步清孤儿，不能超基线）。
- **Git 纪律**：日常只推 `main`（推前问用户）；**绝不 push `rele`**（等于直接发正式版）；发版须用户点头且先 bump `VERSION`。

---

## §2 批次总览与施工卡索引

这章回答：先做哪批、后做哪批、每批的验收门槛是什么？

| 批次 | 主题（施工卡位置） | 前置 | 本批独立交付判据 | 状态 |
|---|---|---|---|---|
| 1 | KDBX 钥匙坯开库与写回底座（[`batches-a` 批次 1](./unified-doorlock-keyring-batches-a.md)） | 无 | `Kdbx` 支持 `compositeKey` 开库与写回，写回文件用**真实原密码**复开校验通过；现有密码路径行为零变化 | ✅ |
| 2 | `KV2` 信封格式与房间双格式读写（[`batches-a` 批次 2](./unified-doorlock-keyring-batches-a.md)） | 批 1 | 新封 KDBX 房间信封不再含主密码；旧 `KDXP` 信封可读并自动无 Argon2 升级为 `KV2` | ✅ |
| 3 | 密码门锁 + 弱 PIN 警告 + 设置页 `2A` 三行（[`batches-a` 批次 3](./unified-doorlock-keyring-batches-a.md)） | 无（与批 1/2 不同文件，可并行但按序合） | 三门锁各自独立信封/计数、任一把可开房钥匙；最后一把锁删除仍不丢房间；`hasAnyLock` 含密码锁 | ✅ |
| 4 | 统一 `unlockHouse` + 按需开库 + 纯对账 `RoomReconciler`（[`batches-b` 批次 4](./unified-doorlock-keyring-batches-b.md)） | 批 1、2、3 | 指纹/PIN/密码行为 100% 一致（只开目标库）；对账器无 `unlock` 能力；冷启动加库补封不漏 | ✅ |
| 5 | 解锁页 UI（`N1` / `N4` / 密码框）+ 单一真锁导航（[`batches-b` 批次 5](./unified-doorlock-keyring-batches-b.md)） | 批 4 | 有指纹默认 `N1`、无指纹直接进口令输入态且无「收起」；取消指纹 `B1` 不弹键盘；锁库先遮屏后清零 | ✅ |
| 6 | 活跃库解耦 + 五套旧机制退役与盘上清理迁移（[`batches-c` 批次 6](./unified-doorlock-keyring-batches-c.md)） | 批 5 | `activeVaultId` 不随解锁集合跳变；选项 1 生效；`kdf_derived/` 与免密旧键清干净；全门禁绿 | ✅ |

---

## §3 不可逆红线（任何批次违反即回滚）

这章回答：什么错误会造成用户数据打不开或丢库，必须死守？

1. **绝不动 `.kdbx` 文件头的 KDF 参数**：加速器只负责跳过重复计算，不改盐、不改轮数、不改内存参数。
2. **写回必须过「原密码复开」测试**：`KV2` 会话保存 `.kdbx` 后，必须用真实密码 + keyfile 重新打开验证内容一致；过不了宁可禁止本次写入，绝不落一个错密钥加密的文件。
3. **不删库主密码逃生门**：库主密码解锁路径（Bitwarden 密码解锁/登录、KDBX 密码开库）永久保留且独立可用；PIN/密码熔断、KEK 失效时都必须能靠它进库。
4. **不动孤儿守卫语义**：`trimRoomsIfNoLocksRemain` 必须等 `hasAnyLock()`（**含指纹、PIN、密码三把信封**）全为 false 才清房间；删单个库只 `removeRoom(vaultId)`。
5. **迁移只覆盖不删库**：`HouseLockLegacyCleanup`（`SecureCredentialStore`）只删 `house_lock_auto`、`house_user_locked::*`、`files/kdf_derived/` 目录及两把废弃 Keystore 别名（`vaultix_auto_unlock_kek`、`vaultix_kdf_derived_kek`）；`quick_unlock_scope` 只是不参与判定的展示镜像、**保留不删**；**绝不**删 `house_lock_fingerprint`、`house_lock_pin`、`house_lock_pass`、`house_room::*`、指纹 KEK（`vaultix_local_unlock_kek`）和 `vaults` 行。

---

> ✅ **验收状态（2026-12-28 核销）**：批次 6 已收口推送并发布进 v0.15.6 / v0.15.7。下表为**当时的历史验收清单（已完成覆盖）**，新会话请勿再把未打勾的旧表项当成待办重测。
> ⚠️ 特别注意 **第 10 条「选从不任何情况都需过门锁」已被后续产品拍板推翻**：现行 `Never` 语义为**房钥匙后台免密恢复**（`NeverAutoUnlockCoordinator`），是否需验指纹由「进入 App 时仍需验证」界面门禁（`AppViewGate`）独立控制，自动填充始终直接可用。同理第 2/3 条现支持「切库抽屉原地按需开库」，与现行实现一致。

## §4 真机总验收清单（批次 6 收口执行 · ✅ 已完成，历史存档）

这章回答：全部合完后，拿真机怎么一次验完所有用户关心的场景？

| # | 场景（前置操作） | 预期结果 |
|---|---|---|
| 1 | 开指纹 + PIN，添加一个 Bitwarden 库、一个本地 KDBX 库、一个网盘 KeePass 库（各输一次库主密码） | 添加后**无需去设置页配置**，三库信封自动建好（或待下次门锁开启对账封好） |
| 2 | 锁 App → 指纹进 → 立刻切到另一个未预开的 KDBX 库 | **秒切无等待、不弹指纹、不要密码**；首次进列表其它未点库保持锁定图标，不后台变绿 |
| 3 | 锁 App → 用 PIN 进（与指纹比） | 与指纹**完全一样**：只开目标库进主界面；不是「只开当前一个库的其他逻辑」，而是同一套代码路径 |
| 4 | 冷启动杀后台 → 不开门锁直接新建/绑定一个 KDBX 库 → 再按指纹 | 建房那一刻房钥匙不在内存 → 稍后按指纹进 App 后，后台对账静默补封；下次锁 App 按指纹直接秒开它 |
| 5 | 删掉默认库 A → 新加库 C（选项 1） | 删 A 后默认库指针清空 → 新加 C 自动成为新默认库；全局指纹/PIN/密码不用重设 |
| 6 | 退出库 A（`signOut`）后切到库 B 再锁 App 解锁 | B 的 `KV2` 加速器仍在，**不再因 A 退出被连坐清缓存而触发 30 秒 KDF** |
| 7 | App 内改一个 KDBX 条目并保存 → 手动锁 App → 指纹秒解重开 | 保存瞬间已刷新信封加速器（新盐种子），重开仍几十毫秒秒开，新改动不丢 |
| 8 | 电脑 KeePassXC 改条目保存（换盐）同步到网盘 → 手机锁 App → 指纹开该库 | 首次自动用 `compositeKey` 补算一次 KDF 并回填信封（**不要求输密码**），之后再开恢复毫秒级 |
| 9 | 设置页新设 PIN 为 `123456` | 出现 `3A` 琥珀色警示卡；可点「换一组 PIN」也可点「仍要用」保存成功；`123456` 连试 5 次触发 PIN 锁死但指纹/密码仍可开 |
| 10 | `VaultTimeout` 选「从不」→ 杀进程重开 / 手动锁 | 任何情况都需过门锁（无后台免密恢复弹已解锁库）；`kdf_derived/` 目录升级后为空/不存在 |

---

## §5 本地实施与验证实证（2026-12-27 回填）

这章回答：代码落完后，本地与真机已经验到了哪一步？（详细叙事见 `.ai/SESSION-2026-12-27-unified-doorlock-keyring.md`）

- **门禁**：全仓 `./gradlew.bat detekt`（10 模块 0 findings）、`:app:compileFullDebugKotlin`、`:app:assembleFullDebug` 各自独立单跑通过；
  `check_production_safety` / 孤儿串（114/114 基线）/ UI 硬编码 / 顶栏契约（含 13/13 自测）/ `compile_smells`（684 文件）/ 文档三关全绿。
- **单测（全量、不加过滤）**：9 个含测试模块共 **2229 例，0 失败、0 错误**（app 983、data:repository 379、data:kdbx 296、core:crypto 195、
  core:common 194、data:bitwarden 139、core:model 26、domain 17）。`core:datastore` 的 3 例 Windows `DataStore` renameTo 失败已在干净 `HEAD` 临时 worktree
  复现完全相同的 7 跑 3 败，确认是既有平台差异而非本次改动引入。
- **真机装机**：荣耀 `BKQ-AN00`（Android 17）`adb install -r` 覆盖安装成功（同签名证书 `7e6c8c07…c1fd8`，保留全部库数据）；
  最终 APK SHA-256 本地与设备拉回包双向一致：`53f02c7b0e7e9e09a7c08d02d893dbae4e8c1ad0899c2f1737abaa5c60d74b4d`（42,546,051 B）。
- **首轮真机日志（2026-12-27 17:52:10，用户亲手解锁）**：`fanout ... rest=0`、`opened=0 failed=0`（只开目标库约 44ms，无后台预开）；
  `VaultixReconcile: total=3 已有=3 暂存补封=0 Bitwarden补封=0 待凭据=0`（三库信封齐、补封零开库）；`files/kdf_derived/` 已被清理；`FATAL EXCEPTION = 0`。
- **待办**：上表 §4 十条真机手验由用户执行；未 commit、未 push，等用户验收点头后再提交。
