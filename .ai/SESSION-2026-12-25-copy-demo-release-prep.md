# 2026-12-25 · 文案、演示资产、CI 提速、清理与发版准备

> 本章回答什么问题：全项目文案怎么优化、演示库/截图怎么准备、DEV 构建为什么提速、
> 项目垃圾怎么清、发版前必须核对什么。以当前代码为准，不追述已撤回的中间判断。

## 1. 文案审计与优化（这章回答：改了哪些、为什么）

审计基数：1366 条字符串，203 条 >20 字宽、102 组完全同值、31 条失败/错误提示无下一步动作；
对照页 `Docs/progress/copy-audit-and-generator-options-2026-12-25.html`。

- **生成器**：`GlyphGenerator` 12 柱 + 横线像密码掩码，改为 44×20dp 自适应底槽 + Canvas 钥匙 + 单星芒
  （候选 A 紧凑版，用户反馈「横条有一点长」后收紧）；`glass_gen_title`「生成强密码」→「密码生成器」、
  `glass_gen_desc`「随机高强度 · 一键保存」→「自定义长度与字符规则」（与同排名词卡口径一致）。
- **16 条文案优化**（commit `dd0c0f4d`）：拆 4 组语义冲突（浏览文件/选择此版本、同步上传失败/附件上传失败、
  移除密码库/删除验证码、确认移除账号）；4 条模糊失败提示补明场景；`quick_unlock_report_failed` 按实际使用点
  改为「以下库未纳入快速解锁」；6 条过长空态/确认文案拆句精简；`action_unavailable` 是通用禁用按钮文案，保持原样。
- **孤儿字符串**：删除 `items_menu_group_navigate`、`unlock_fingerprint_hint` 两条零引用资源，
  `check_orphan_strings.py --gate` 回到基线 114 条全绿。

## 2. 锁 / 解锁 / 切换库 / 生物验证审计（这章回答：有没有真缺陷）

底账：`.ai/conventions/8.2-锁与解锁.md`（141 行）+ `04-锁与解锁` 36 条 issue / 13 分篇；
对照 Bitwarden `VaultLockManagerImpl` / `BiometricsEncryptionManagerImpl`、Keyguard、Bastion。

- 五条链路核心健全：指纹完整性 Vaultix 用 `setInvalidatedByBiometricEnrollment(true)` + KEK 三态（#305），
  与 Bitwarden 双层完整性等价；切库 #268「跟随锁定」、解锁页 cipher 预热 + 一次认证开多库、
  绑定生物 `QuickUnlockController` 单一控制器均到位。
- **已补缺陷**：`VaultListViewModel.quickUnlockSuggest` 旧实现给每个已解锁库各订一次
  `fingerprintQuickUnlockAvailable`（N 次 Keystore 往返且只认指纹门锁）⇒ 改为一次全局
  `quickUnlockEntryAvailable()` + 内存 `quickUnlockScope()` 求差（N→1、兼容 PIN）；
  `VaultListViewModelQuickUnlockSuggestTest` 重写 6 例。
- **订正误判**：首库自动设默认库**早已接线**在仓储层（`VaultRepositoryImpl:332/1090`、
  `KdbxCreateRepositoryImpl:225` 调 `preferences.trySetDefaultVaultIfAbsent`），
  `ActiveVaultStore.setDefaultIfAbsent` 只是未使用封装，无需补重复接线。
- 未做（安全策略变更，待拍板）：主密码连续失败冷却（Bitwarden 5 次登出，KDBX 无登出语义）。

## 3. DEV 构建提速与 CI（这章回答：快和小怎么取舍）

- `ci-debug.yml` 4 处：`assembleFullRelease` → `assembleFullDebug`；两处产物 glob `*/release/*.apk` →
  `*/debug/*.apk`；Release 正文「构建」栏改 debug。**`release.yml` 一个字未动**。
- 保障：debug 的 `signingConfig` 在有发布密钥时指向 release 密钥，签名与正式版一致可覆盖安装；
  detekt / lint / 单测门禁不动。代价：preview 包体积从 7.5MB 回到约 42MB（未混淆）。
- 体积实测：debug 39.91MB 中 `classes*.dex` 37.15MB（93.1%）；release 7.86MB（R8）。
  加英文语言包净增约 30~80KB；**配 `resConfigs("zh-rCN","en")` 才能防依赖库自带 locale 膨胀**。

## 4. 演示资产与曝光准备（这章回答：演示库密码、截图、README）

- **演示库** `Docs/assets/Vaultix-Demo.kdbx`，密码 **`VaultixDemo2026!`**，9 条演示条目 / 3 分组，
  KDBX 4.0。已推手机 `/sdcard/Download/Vaultix-Demo.kdbx` 并替换 App 内库。
  ⚠️ 银行卡/身份必须用 KeePassXC 标准 `card_*` / `identity_*` 字段前缀、安全笔记需
  `VPX_SECURE_NOTE=true`，否则 Vaultix 的 `KdbxItemMapper` 会判成安全笔记（第一版自造 `CardNumber` 踩过）。
- **展示截图**：9 张原图曾抓自真机（已清理未跟踪原图，避免仓库涨 5MB），转为 440×966 WebP
  覆盖 `Docs/assets/screenshots/*.webp` 与 `site/assets/screenshots/*.webp`，新增 `add-sheet.webp`；
  README 首屏 3→4 张突出新建玻璃面板；官网 04/06 文案改「新建面板 / 薄色相液态玻璃」「条目详情」。
- **README 英文版**：新增 `README.en.md`；中文版加 English 切换、构建/参与命令改三关分开单跑、
  成熟度措辞改「当前已可用于日常凭据管理；1.0 之前 API 与数据格式仍可能调整」。
  GitHub homepage 统一为 `https://vaultix.valkjin.top`。
- 推广线已按用户要求暂停（「先把本职项目内容完善好」），IzzyOnDroid / 官网英文版 / 社区发帖暂缓。

## 5. 清理与发版准备（这章回答：清了什么、发版前查什么）

- **已清理**：全部 Gradle 可再生成 `build/` 目录（约 680MB）、未跟踪 `demo-*.png` 原图、
  `.miora` 临时索引。**保留**：`.git`、`.workbuddy`、`.ai`（含 archive）、`reference/bastion`、
  `Docs/progress/*.html` 方案对照、签名配置 `local.properties` / `keystore.properties`。
- **过时文档整改**：`Docs/progress/next-steps.md` 原 510 行 / 90KB 流水整体归档到
  `.ai/archive/next-steps-历史流水-2026-11至12.md`（相对链接已重映射），入口精简为 38 行最新状态 + 待办 + 归档索引；
  `dark-glass-color-options-2026-12-25.html` 末尾补「最终定稿：顶栏 A + 面板 B」。
- **CI 修复（2026-12-25 晚）**：精简 `next-steps.md` 后 `check_no_fix_register.py` 的 C09/C10 锚点消失
  ⇒ 锚点改指 `.ai/archive/next-steps-历史流水-2026-11至12.md`（原话仍在），不往精简入口塞回过期短语；
  `ConversionViewModelTest > 转换失败_写自检不过单独归因` 在 CI 复发 `UncaughtExceptionsBeforeTest`
  （本地三次全绿，CI #604 同型复发）⇒ `tearDown` 统一取消 helper 创建的每个 `viewModelScope`
  （ViewModel 的 scope 不属于 `runTest` 的 TestScope），提交 `934abc12`，两条 CI 全绿。
- **发版铁律**：`VERSION` 当前 `0.15.3`，与已发布 tag `v0.15.3` 同号。
  **push `rele` = 直接发正式版**（读 VERSION → `git tag -f` → 混淆构建 → 发 Latest）⇒
  发版前必须先 bump VERSION，否则覆盖已发布版；只许用户点头后推 `rele`，日常只推 `main`。
  发版前本地三关分开单跑 + `assembleFullRelease` 验证产物与签名指纹。
