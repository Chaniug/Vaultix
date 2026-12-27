# AI 协作记忆

> 供 **AI 接力**使用。开工前必读，收工后必更新。

## 🔄 最新状态（2026-12-27 · **快速解锁「全局门锁覆盖全部库」：新库/换库自动纳入修复 + 待纳入状态** · main `a4aaaaa1`）

- **用户三问**：排查指纹/PIN 在新库入库、老库变换后能否加载；评估「PIN/指纹为最高层统管全部库」；关联 bug。
  ⇒ 方向与房子化定稿一致（全局两门锁 → 一把房钥匙 → 每库房间信封），但实现只做了一半。
- **P0 修复**：
  - 去掉 `autoEnrollUnlocked` 的「范围镜像空集 + `scope_confirmed`」闸（删最后一个库后加新库被误判成
    「用户一个都不要」而永远不纳入）；
  - `VaultRepositoryImpl.doUnlock` 两条成功路径（本地解锁 / 完整登录）在 `sessions.unlock` 后
    `enrollJustAuthenticated(server) { null }`（Bitwarden 解锁成功自动补封房间信封，旧实现完全缺失）；
  - `HouseKeyStore.roomsVersion` + `LocalUnlockEnrollment.enrolledVaultIds()/observeEnrolledVaultIds()`：
    UI / 解锁页 / 自动填充的候选库与已纳入集合全部改读**房间信封真源**（不再读会漂移的 `QUICK_UNLOCK_SCOPE` 镜像）；
  - 锁着的 Bitwarden 库备料返回 `LocalUnlockPrepareOutcome.Pending`（不是失败）：结果页单列
    「待首次解锁后自动纳入 N 个」（`Report.pendingCount`），且 `shouldRollbackLocks` 在有 pending 时不回退门锁。
- **P1 UI 清理**：删 `QuickUnlockController.enableForVault`；库列表横幅改只读提示（「快速解锁已开启 /
  此库将在解锁后自动纳入快速解锁，无需再次配置」+「知道了」）；`VaultUi` 删 `inScope`；
  `quick_unlock_summary_partial` 说明「其余待解锁后自动纳入」。
- **验证**：全量模块单测（9 个模块）通过；`detekt` 全仓绿；`check_orphan_strings --gate`（114/114）、
  硬编码文案 / 孤儿状态 / 生产安全 / 文档门禁通过；`VaultRepositoryBitwardenEnrollTest`（新，4 例）、
  `LocalUnlockEnrollmentAutoEnrollTest`（19 例）、`QuickUnlockControllerTest`（22 例）。
- **CI**：`Android CI (Debug)` run `52058734956` success、`AI docs consistency` run `52058735048` success；
  preview 发布由 Android CI 末尾自动执行（本环境抓 GitHub 页面受限流，产物名未取到实证）。
- 真源：[SESSION-2026-12-27-unlock-all-vaults-coverage.md](./SESSION-2026-12-27-unlock-all-vaults-coverage.md)

## 📦 前序状态（2026-12-25 · **v0.15.4 正式版已发布（Latest）** · rele `6a9685c5` / main `3164cf56`）

- `Android Stable Release` run `51807058807` **success**；`Vaultix v0.15.4` 已为 Latest，
  资产 `Vaultix-v0.15.4.apk`（7,885,218 B，混淆）+ `checksums-sha256.txt`；
  APK SHA-256 `a40c2ccf…e9a`，签名 `CN=Vaultix, O=Vaultix` 指纹 `7e6c8c07…c1fd8`（与 v0.15.3 同 ⇒ 可覆盖安装）。
- 本版相对 v0.15.3 含自动填充 P0 内联呈现 + Firefox TOTP 直填 + 冷启动预热、深色玻璃 B 版定稿、
  默认冷净白色板、底栏四层契约与局部放大镜、16 条文案优化、演示库与截图替换、DEV 回 debug 档。
- 宣传片成品：`build/promo-frames/vaultix-promo-0.15.4.mp4`（20.2s / 1080×1920，未入库）。
- 真源：[SESSION-2026-12-25-release-v0.15.4.md](./SESSION-2026-12-25-release-v0.15.4.md)

## 📦 前序状态（2026-12-25 · **自动填充 P0 闭环 + 底栏四层契约与局部放大镜定稿** · main `934abc12` · 最新正式版 v0.15.3）

- **自动填充**：P0 内联呈现（`androidx.autofill:autofill:1.3.0`）+ Firefox 全渠道名单对齐 +
  TOTP 随 `FillResponse` 直填（去 `MODE_COPY_TOTP` 认证回灌）+ `AutofillConfigCache` 冷路径预热与
  新请求取消旧请求。真机首笔 2.55s 取消 → 424ms，后续 33~110ms；设置页误报「未启用」/按钮点不动已修。
- **底栏 / 玻璃**：深色玻璃 B 版（薄色相 + 边缘光）定稿；顶栏温和降亮、默认冷净白色板、按钮三态；
  底栏稳定底色（Haze 官方 `containerColor` 定锚，四页均值差 18.8→4.1）；局部放大镜独立 L3 浮层，
  四层尺寸契约以 `matchParentSize` 隔离测量，消除双弧线、拖动卡顿与上下摆动。
- **文案 / 资产**：16 条文案优化 + 生成器紧凑钥匙徽记；演示库 `Docs/assets/Vaultix-Demo.kdbx`
  （密码 `VaultixDemo2026!`）；README 英文版与真机截图替换；官网 `https://vaultix.valkjin.top`。
- **CI / 清理**：DEV preview 回 `assembleFullDebug`（最快出包），`release.yml` 未动；
  已清约 680MB Gradle 缓存与临时文件；`Docs/progress/next-steps.md` 精简为 38 行入口，历史流水归档。
- **门禁 / 发版**：三关 + 静态门禁全绿（1001 例）；`VERSION=0.15.3` 与已发 `v0.15.3` 同号，
  **发版前必须 bump VERSION 并经用户点头才推 `rele`**。
- 真源：[SESSION-2026-12-25-autofill-stability.md](./SESSION-2026-12-25-autofill-stability.md)、
  [SESSION-2026-12-25-glass-dock-lens.md](./SESSION-2026-12-25-glass-dock-lens.md)、
  [SESSION-2026-12-25-copy-demo-release-prep.md](./SESSION-2026-12-25-copy-demo-release-prep.md)

## 📦 前序状态（2026-12-25 · **通行密钥 credentialId 修复已真机闭环 + 自动填充无匹配提示文案缩短** · main `231f9601`）

- **闭环**：用户把 Bitwarden 原始 credentialId（43 字符 / 32 字节 base64url）填回 KDBX 后
  Firefox 通行密钥登录成功 ⇒ 与 keepassxc#13667 诊断逐项吻合（32 字节非 UUID → `b64.` 前缀 →
  被 KeePassXC 转 null UUID）。⚠️ 上游 #13668 合入前别用 KeePassXC 重导那份 JSON。
- **自动填充文案**：`autofill_no_match_subtitle` 由约 28.5 字宽（内联面板截断成半句）缩为
  「新建条目并补全后再回来填充」（13 字宽）；标题 / 按钮不动。新增
  `AutofillNoMatchCopyRulesTest`（2 例：副标题 ≤16 字宽 + 保留语义 + 标题 ≤12 + 走 string 资源）。
- 真源：[SESSION-2026-12-25-passkey-credential-id-repair.md](./SESSION-2026-12-25-passkey-credential-id-repair.md)、
  [SESSION-2026-12-25-autofill-no-match-copy.md](./SESSION-2026-12-25-autofill-no-match-copy.md)

## 📦 前序状态（2026-12-25 · **通行密钥 credentialId 导入损坏识别 + 编辑修复（keepassxc#13667）** · main `246557d0`）

- 用户反馈「KeePassXC 把 Bitwarden JSON 转 KDBX 后，Firefox 通行密钥在 Bitwarden 正常、手机 KDBX 登录失败」
  ⇒ 根因是 KeePassXC 的 Bitwarden 导入把非 UUID 的 `credentialId`（`b64.<base64url>`，Firefox 32 字节凭证）
  静默转成 null UUID（`KPEX_PASSKEY_CREDENTIAL_ID = AAAAAAAAAAAAAAAAAAAAAA`，keepassxc#13667，PR #13668 未合入）；
  断言 rawId 与 RP 记录失配。同批核了 keepassxc#13785（PEM 不折行 / 缺 BE/BS）：对 Vaultix 无影响。
- 新增 `passkey/PasskeyCredentialIdRepair`：`isDamaged()` 识别 null-UUID 占位（含带填充 / `b64.` / UUID 文本）；
  `parseUserInput()` 把 `b64.xxx` / UUID / base64url / 标准 base64 归一为无填充 base64url。
- 通行密钥页：列表行标红「凭证 ID 损坏，点开修复」；详情框告警 + 编辑入口（**仅 KDBX 库**）；
  新增 `EditPasskeyCredentialIdDialog`（实时校验、拒绝占位/非法值）；`PasskeysViewModel.updateCredentialId`
  走 `updateFido2Credentials` 写回 + Snackbar；载入日志 `damagedCredentialIds=N`、`PasskeyGetActivity` 签名前打点。
- 测试：`PasskeyCredentialIdRepairTest` 7 例；本地 compile / 全量单测 / detekt / 硬编码与 passkey 保真门禁通过。
  真源：[SESSION-2026-12-25-passkey-credential-id-repair.md](./SESSION-2026-12-25-passkey-credential-id-repair.md)

## 📦 前序状态（2026-12-25 · **v0.15.3 稳定版已发布** · tag `v0.15.3` / rele `a1c8da5f` · main `87a8bc70`）

- `Android Stable Release` run `51695854140` **success**；`Vaultix v0.15.3` 已为 **Latest**，
  资产 `Vaultix-v0.15.3.apk`（7,863,078 B，混淆）+ `checksums-sha256.txt`；APK SHA-256 `6618c2b9…68c87f6`；
  签名 `CN=Vaultix, O=Vaultix` 指纹 `7e6c8c07…c1fd8`（与 v0.15.2 同 ⇒ 可覆盖安装）。
- 本轮包含 v0.15.2 之后的 20 个提交：深色 / 纯黑玻璃观感修复（Haze 明暗响应按 App 主题钉死、纯黑面板换
  `surfaceContainerHigh`、深色玻璃砖近白墨 + 夜景 V≤0.48、底栏/面板配色光照重做）、顶栏透明 + 渐变色着色、
  OLED 纯黑不再屏蔽顶部模糊并补齐三页顶部模糊、装饰玻璃抽公共、Passkey ES384/ES512、生物识别不可用原因细分、
  底栏 Haze shape/按压像素修正、preview 走 release 优化档（42MB→7.5MB）。
- 发版要点：`rele` 与 `main` 已分叉（v0.15.2 是网页合入的 `fd194585`，不在 main 父链）——
  必须基于 `fd194585` 做 `--no-ff` 合并 `fc829f17` 得 `a1c8da5f` 再推 `rele`，快进会被拒。
- 真源：[SESSION-2026-12-25-release-v0.15.3.md](./SESSION-2026-12-25-release-v0.15.3.md)

## 📦 前序状态（2026-12-25 · **深色玻璃发亮发灰：Haze 内置预设的明暗响应改按 App 主题钉死** · main `3712ae0c`）

- 用户截图反馈深色下 ⋮ 菜单面板 / 底栏是**亮灰白玻璃**，白字灰字几乎看不清。
  根因：Haze 2.1.0 `GlassStyle.regular` / `clear` 的 Light/Dark 响应按**系统** `Configuration.uiMode`
  选（`GlassSystemAppearance`），而本 App 主题模式只换 `MaterialTheme`、不改 uiMode ⇒
  手动深色 + 系统浅色时拿到 Light 档 `whitePoint 0.55`（Dark −0.22），把近黑底上的玻璃整体提亮。
- 修：`LiquidGlass.kt` 新增 `GlassStyleScope.pinGlassToneToAppTheme(dark, material)`，
  照抄 Haze 预设两档的 `contrast` / `whitePoint` / `chromaMultiplier` 按 App `dark` 写回；
  接进 `rememberHazeGlassStyle`（Frosted / Liquid 两分支）与 `LiquidGlassSheet`（remember 键加 `darkTheme`）。
  「跟随系统」时与 Haze 自选结果逐值相同，不改既有观感。
- 测试：`LiquidGlassDockRulesTest` 规则 15（helper 接线 + 两档常量）；`functionBody` 正则放宽任意接收者前缀。
  本地 compile / 全量单测 / detekt 绿。
- **同日续（commit `73ef10ec`）**：用户补了外观设置截图（深色 + 动态取色 + **纯黑背景** + 液态玻璃 + 顶部模糊）
  ⇒ 纯黑下 `applyPureBlack` 把 `surface` 压成 `Color.Black`，`LiquidGlassSheet` 拿它当 `fill`
  ⇒ 80% 不透明的纯黑面板、与页面无层次。修：纯黑时填充基色换 `surfaceContainerHigh`（#1C1C1C），
  非纯黑回落 `surface`；规则 16 钉住。底栏不受影响（它喂 `surfaceContainerHigh`）。
  真源：[SESSION-2026-12-25-glass-tone-app-theme.md](./SESSION-2026-12-25-glass-tone-app-theme.md)

## 📦 前序状态（2026-12-25 凌晨（四） · **装饰玻璃材质抽公共（顶栏圆钮 + ⋮ 菜单分组/按钮）+ dev 构建提速分析** · main `ad0a9ad6`）

- 用户要「顶栏 3 个圆钮 / ⋮ 菜单里的库状态与 3 颗按钮复用液态玻璃材质，并与底栏类似不突兀」：
  - 新增 `ui/glass/GlassDecoMaterial.kt`：`glassDecoDisc`（圆盘）与 `glassDecoPill(shape)`（任意形状），
    数值与 `GLASS_BUTTON_*` 逐项同值、参数口径同底栏 Haze 玻璃（中性白 tint / 顶光 / rim / edge）；
    **不叠模糊**（小面积装饰，再模糊只会加开销）⇒ 复用材质反而**不增加**开销。
  - `GlassIconButton` 的 `GlassButtonDisc` 改调 `glassDecoDisc`；`ItemsScreen` 的 `GlassMenuGroup` /
    `MenuActionCell(glass=true)` 改调 `glassDecoPill`（不再自绘 border）；清理旧 `MENU_GLASS_CELL_*` 常量。
  - 测试：`GlassIconButtonRulesTest` 断言「公共材质数值 = GLASS_BUTTON_*」「菜单走 glassDecoPill」。
  - 验证：detekt / 全量单测 / lint / 静态门禁全绿；CI run `51687765086` success；`preview` = `Vaultix-ad0a9ad.apk`。
- **dev 包构建变慢**（实测 run 51681339076）：`Build ... 349s` 其中 `minifyFullReleaseWithR8` **196s**（R8 不缓存）；
  变慢根源 = 上轮把 preview 从未混淆 debug 改成 release 优化档（为把 42MB→7.5MB）。
  **GitHub 缓存已在用**（`setup-gradle@v6` + `org.gradle.caching=true`，日志有 `Cache hit` 与 136 处 `FROM-CACHE`）——
  剩下的 R8 是缓存盲区；试过 `enableR8.fullMode=false`（本地 -50%）但不采纳（属性在 AGP8 已失效且降正式包优化）。
  可选提速（待拍板）：拆 job 并行 / lintVital 跳过（后者会让 push 链无 lint，不建议）。
  ✅ **2026-12-25 已拍板回退**：用户要求 DEV 最快出包、RELEASE 不动 ⇒ `ci-debug.yml` 改回
  `assembleFullDebug`（不跑 R8，体积回到约 42MB，签名仍与正式版一致）；`release.yml` 未动。
  真源：[SESSION-2026-12-25-deco-glass-material.md](./SESSION-2026-12-25-deco-glass-material.md)

## 📦 前序状态（2026-12-25 凌晨（三） · **Passkey 曲线参数化：ES384/ES512** · main `fb548525`）

- 借鉴 KeePassDX 4.6.3 #2850：`WebAuthn.EcAlgorithm`（ES256/ES384/ES512 六项参数）、`WebAuthnEc`
  （`encodeCose` 按曲线写 COSE 负整数、签名按曲线选 SHA-256/384/512、`inferAlgorithm` 从私钥推断）；
  `generateKeyPair`/`parseEcPrivateKey`/`signAssertion*`/`fieldToBytes` 参数化（默认 ES256 零回归）；
  `PasskeyCreateActivity` 按 RP `pubKeyCredParams` 协商（`PasskeyCreateAlgorithm.negotiate`）；
  `PasskeyGetActivity` 按凭证算法（回退 keyCurve）签名；`KdbxPasskeyCodec` 读回按私钥推断曲线。
- 测试：`WebAuthnEcCurveTest` + `PasskeyCreateAlgorithmTest`；全绿前后门禁一致；CI `51681339076` success，`preview` 更新 `Vaultix-fb54852.apk`。
  真源：[SESSION-2026-12-25-passkey-es384-es512.md](./SESSION-2026-12-25-passkey-es384-es512.md)

## 📦 前序状态（2026-12-25 凌晨（二） · **顶栏透明+渐变色着色（去深色灰板）+ 生物识别不可用原因细分** · main `1f07c35f`）

- 用户「深色下顶栏颜色和内容差别太大、不和谐」：根因是 `topBarHazeBackdrop` 用
  `backgroundColor(实色)` 在整个顶栏高度均匀铺底（progressive 只管模糊）。改为
  `backgroundColor(Color.Transparent)` + `colorEffects(listOf(HazeColorEffect.tint(verticalGradient)))`
  上浓下淡（0.92→0.55→0），与内容自然衔接；未挂模糊仍退回实色兜底。
- 借鉴 Keepass2Android #3388：新增 `BiometricUnavailableReason` 枚举 + `biometricUnavailableReason()`
  （先 STRONG 后 WEAK 判弱硬件，映射 NoHardware/NotEnrolled/WeakOnly/SecurityUpdateRequired/HW_UNavailable），
  `biometricSummary` 按原因给 5 条对症文案；`QuickUnlockSettingsRows` 默认参数保持兼容。
- 新增 `BiometricUnavailableReasonTest`；detekt / 全量单测 / lint / 静态门禁全绿；CI run `51631288167` success，`preview` 更新为 `Vaultix-1f07c35.apk`。
  真源：[SESSION-2026-12-25-topbar-gradient-biometric.md](./SESSION-2026-12-25-topbar-gradient-biometric.md)

## 📦 前序状态（2026-12-25 凌晨 · **深色玻璃块文字/色调修正 + OLED 纯黑顶栏模糊修复** · main `c66999f8`）

- 用户反馈「深色玻璃块配色不自然（像字体颜色）」「深色模式顶栏模糊看不到」：
  - **深色玻璃块**：`glassTileIconInk` 从 `onSurface.copy(0.78)` 改按深浅分档（浅 0.78 / 深 **0.92 近白**），
    `GlassCard` 的 `contentColor` 统一下发 `glassTileInk()`；夜景 `nightGlassTint` 压回 `V ≤ 0.48`、`S 0.34..0.72`；
    生成器副文案 0.72。根因是深色中亮玻璃上 0.78 的白字对比度仅 2.3~3.0:1。
  - **OLED 纯黑顶栏模糊**：`applyPureBlack` 把 `surface` 压成 `Color.Black`，而 `ExpressiveTopBar` /
    `rememberSubpageTopBlur` 用「surface 是纯黑」直接禁用模糊 ⇒ 开了「纯黑背景」就看不到。现去掉该判定，
    纯黑时遮罩基色换 `TOP_SCRIM_OLED_BASE`（#101012，`topBarBackdropColor`）。
  - 验证：detekt / 全量单测 / lint / 静态门禁全绿；新增 1 条测试（纯黑主题模糊 + 反向断言）；
    CI run `51627080798` success，`preview` = `Vaultix-c66999f.apk`（7.51MB，同签名）。
  - 同会话还回了「release 要不要加固」（现状已 R8+签名+provenance+FLAG_SECURE，不建议第三方加固壳）
    与三项目新改动排查（Keepass2Android v1.17 / Bitwarden 2026.12 / Keyguard v3.15）。
  真源：[SESSION-2026-12-25-glass-dark-oled-topbar.md](./SESSION-2026-12-25-glass-dark-oled-topbar.md)

## 📦 前序状态（2026-12-24 深夜 · **底栏复审 2 处遗漏修复 + preview 包 42MB→7.9MB** · main `b255d4f7`）

- 用户：其它问题都解决了；问底栏椭圆的参数有没有遗漏、dev 版 40MB 能不能减。
- **底栏复审**（`VaultixBottomDock.kt` / `LiquidGlass.kt`）：
  - 修 `rememberHazeGlassStyle` 硬编码 `RoundedCornerShape(percent=50)` → 用调用方 `shape`（胶囊碰巧等价，换形状不一致）；
  - 修 Haze `PressInteraction.Press(Offset)` 被喂 0..1 归一化坐标（Haze 按**像素** clamp，高光会钉左上角）→ `DockRow` 新增 `onPressPx(Offset?)`。
  - 参数清单见 SESSION（高度 60dp / Pill / 留白 16·6·20 / 阴影 8·2dp / Haze 光学全套 / 药丸 48dp / 珠 52dp / 果冻 spring 0.45·620 …）。
  - 遗留未清：旧 `LiquidGlassSource` / `GlassOverlayHost` 回退路径（Haze 路径不消费）、`GlassPress` 在 Haze 路径不用、几处过时注释。
- **preview 体积**：根因 = CI 用 `assembleFullDebug`（未混淆未裁剪，dex 原始 105MB）；改走
  `assembleFullRelease -PversionName=…dev-sha -PvaultixPreview=true`；新增 `BuildConfig.PREVIEW_BUILD` + `isDevBuild`
  保留开发者行/日志门面/预览版渠道标识（release 变体 `BuildConfig.DEBUG=false`）；`check_production_safety` 白名单 + 自测同步。
  CI run `51624058606` success：preview 资产 **7.88MB**（原 41.98MB），`Vaultix-b255d4f.apk`。
  真源：[SESSION-2026-12-24-dock-audit-size.md](./SESSION-2026-12-24-dock-audit-size.md)

## 📦 前序状态（2026-12-24 晚 · **v0.15.2 液态玻璃观感返工（底栏配色/光照 + 双层圈 + 面板配色 + 3 页顶部模糊）已推 main** · main `8adb8eda`）

- 用户真机反馈 4 条，已修：
  - **底栏脏灰**（`LiquidGlass.kt`）：Haze Glass 液态档改 `backgroundColor(Transparent)` + 中性白薄 tint（0.14/0.10，不再用主题冷灰 `style.fill`）+ 顶光 `BiasAlignment(0,-0.6)` + 深浅分档 specular/edgeShadow/ambient；折射 0.52→0.62 / 位移 34→38dp / 模糊 9→7dp；**不再叠自绘 `drawGlassOverlay`**（Haze 自带 rim，双层高光边→脏）。GlassSheet 同步去叠层。GlassStyle 构建抽 `rememberHazeGlassStyle`（复杂度过界）。
  - **底栏按压双层圈**（`VaultixBottomDock.kt`）：删按压 1.6dp rim Stroke + 选中药丸 1.1dp 白 rim Stroke + 选中常亮透镜光斑；按下只留内部径向提亮。
  - **顶部模糊没覆盖**：`PasskeysScreen` / `ItemDetailScreen` / `FoldersScreen` 各自 `rememberSubpageTopBlur()` + 内容容器 `subpageTopBlurSource` + 顶栏 `CompositionLocalProvider(LocalVaultixHazeState/LocalTopBarBlurEnabled)`（与 10 个设置二级页同套）。
  - **添加面板玻璃配色**（`AddActionSheet.kt` + `GlassTint.kt`）：9 色重排色相（Identity 改 ~32° 暖琥珀不再与 Login 撞 226°）；`nightGlassTint` 改纯 Kotlin HSV，S 带 `0.24..0.62`（不再全员 0.34）、V 上限 0.46→0.58；夜间 tone baseAlpha 0.62→0.74、bottomShade 0.16→0.06。
  - 验证：detekt / 全量单测 / lint 全绿；新增 3 条规则测试；CI run `51609383645` success，`preview` 已更新 `Vaultix-8adb8ed.apk`。真源：[SESSION-2026-12-24-glass-polish.md](./SESSION-2026-12-24-glass-polish.md)

## 📦 前序状态（2026-12-24 中午 · **密码安全中心 + 库统计可点联动 + 设置二级页顶部模糊已推 main** · main `720b2722`）

- 用户两个新需求（库统计更好看可点并接入安全中心含密码泄露/检测；设置二级页与状态栏间也要模糊）：
  - **密码安全中心（新页 `VaultSecurityRoute`）**：本地体检 `VaultPasswordHealth`（只统计登录条目：弱密码 `PasswordStrength.score<=40`、重复密码分组、未设密码，风险 id 并集去重；锁态 null 不谎报）+ **HIBP k-anonymity 泄露检测** `PasswordBreachChecker`（手动点击才联网、只发 SHA-1 前 5 位、`Add-Padding: true`、去重节流 250ms、内存 hex 结果不落盘；切库按 `forVaultId` 防串）。问题条目可点击直接跳 `ItemRoute` 详情改密码。
  - **库统计卡升级**：整卡 `Card(onClick)` 可点入安全中心；卡顶库名 +「本机良好/需关注」胶囊；卡底新增盾牌「密码安全中心」入口行（显示本地弱密码/复用速览）。顺手修「已同/步」断词：`SettingsRow` 加 `subtitleMaxLines`（默认 2 不变，`VaultActionRow` 传 1）。
  - **二级页顶部模糊**：`TopBarBlur.kt` 新增 `SubpageTopBlur` 一套 helper，10 个二级页（9 个 settings + 权限页）接入：源挂 body、顶栏 `TopAppBar` 透明色 + `topBarGlassBackdrop` 模糊背景、`padding` 移到 `verticalScroll` **之后**做随滚动让位。顶层 `LocalTopBarBlurPreference` 从 `VaultixApp` 下发，与「顶部模糊」独立开关同源（默认开启，Android 12 以下回退）。
  - 验证：`:app:lintFullDebug`、`:app:detekt`、`:app:testFullDebugUnitTest`（966 例 0 失败）与静态门禁全绿；CI run `51498032678` success，`preview` 已更新为 `Vaultix-720b272.apk`（同签名可覆盖安装）。真源：[SESSION-2026-12-24-security-center.md](./SESSION-2026-12-24-security-center.md)

## 📦 前序状态（2026-12-24 上午 · **顶部模糊第一期（独立开关默认开启）已推 main，preview 可装** · main `f09db443`）

- 用户参考他款 App「全局模糊」问能否加入 → 拍板第一期只做顶部模糊、独立开关默认开启（提交 `f09db443`，未发正式版）：
  - 录源下沉：壳层不再包顶栏录源，改由 4 个主 Tab（密码/验证码/卡包/设置）在 `Scaffold` 内容层 Box 挂 `liquidGlassContentSourceFromLocal()`（在 `.padding(padding)` 外），与底栏共用 `glassSource.contentLayer`（不重复录源）；顶栏在源外采样 ⇒ 不糊字、不重影。
  - 新增 `ui/glass/TopBarBlur.kt`：自备 `scratch` layer + `frostedRenderEffect(20dp)` + 纵向渐变遮罩（0.95→0.88→0.45→0），`drawBehind` 只画背景，标题按钮画在其后；非主壳页、API<31、OLED 纯黑全部回退原实色逻辑。`VaultixExpressiveTopBar` 一处接入覆盖 7 处调用。
  - 偏好独立成 `GlassPreferences`（键 `top_bar_blur` 默认 true，遵守 `VaultixPreferences` 40 函数上限约定）；开关在「外观设计」背景与材质组（`TopBarBlurRow`）。
  - 顺手删上游遗留孤儿字符串 `vault_stats_breakdown`（孤儿回 116，未改基线）。
  - 验证：detekt + app/datastore 995 例单测 + 静态门禁全绿；CI run `51494412401` success；`preview` prerelease 已更新（`Vaultix-f09db44.apk`，签名与正式版一致可覆盖安装）。真源：[SESSION-2026-12-24-top-bar-blur.md](./SESSION-2026-12-24-top-bar-blur.md)

## 📦 前序状态（2026-12-24 上午 · **已发布稳定版 v0.15.1 安全热修** · tag / main（发版点）/ rele = `7bdd20f5`）

- 用户「安全性的修复做完了，合入 rele 再发稳定版」：
  - `VERSION` → `0.15.1`，手写 `Docs/release-notes/v0.15.1.md`（`7bdd20f5`），推 `main` 后**快进推入 `rele`**（`bd246e88..7bdd20f5`）触发发布；未额外推 tag 防双跑。
  - **Release `v0.15.1` 已发布且为 Latest**（非 draft/prerelease）：`Android Stable Release` run `51479132887` **success**；附件 `Vaultix-v0.15.1.apk`（7.3 MB）+ `checksums-sha256.txt`。
  - 签名指纹 `7e6c8c07…c1fd8` 与 v0.15.0 / v0.14.2 一致（可覆盖安装）；APK 下载到本地实测 SHA-256 `a21b0e86…95608` 与 Release 页校验和一致；正文为手写说明。真源：[SESSION-2026-12-24-github-security.md](./SESSION-2026-12-24-github-security.md) §4。

## 📦 前序状态（2026-12-24 凌晨 · **GitHub Actions 报错核查 + 安全告警收口（Guava 运行时升级，其余工具链告警带理由 dismiss）** · main `5ca8f486`）

- 用户反馈「GitHub Actions 里有报错，安全里也有漏洞没处理」：
  - **CI**：`Android CI (Debug) #675` 的 `sandbox-tests` 失败已被上游 `1b83deb1` 修复（`#676/#677` success）。
  - **Actions 失败 job**：Dependabot 对 `org.lz4:lz4-java` / `io.opentelemetry:opentelemetry-api` / `org.bouncycastle:bcprov-jdk18on` 的安全更新反复失败 —— 它们都是**构建工具链的传递依赖**，Dependabot 改不了。
  - **真实运行时漏洞（`5ca8f486`）**：app 运行时经 `media3-common 1.9.0` + CameraX 传递解析到 Guava **33.3.1-android**（受 GHSA-xxph-c9ww-hj94 high 影响）。`libs.versions.toml` 新增 `guava = "33.7.2-android"`，`app/build.gradle.kts` constraints 顶版本；`dependencyInsight` 确认解析为 33.7.2-android，编译通过、`:app:testFullDebugUnitTest` 954 例全绿；push 后 Dependency Submission（新 SBOM 含 33.7.2-android）与 Android CI 均 success。
  - **GitHub 安全告警清零**：12 条 Dependabot 告警全部 `dismissed / not_used` + 注释（guava 运行时已修、旧版仅构建/测试工具链；bcprov/otel 运行时已修、旧版仅 AGP/Kotlin 工具链；lz4 仅 Kotlin 编译器 analysis-api 构建期且上游无修复版）；Code Scanning `#17`（`BitwardenAttachmentCrypto` 的 AES/CBC/PKCS5Padding）`dismissed / won't fix`（Bitwarden 附件协议规定 + 解密先验 HMAC，padding oracle 不成立）。复核 open：Dependabot 0 / Code Scanning 0 / Secret Scanning 0。
  - 未强改 AGP/Kotlin 插件 classpath 上的工具链依赖（不随 APK，强改风险高）。只推 `main`，不推 `rele`、未发版。真源：[SESSION-2026-12-24-github-security.md](./SESSION-2026-12-24-github-security.md)

## 📦 前序状态（2026-12-23 晚 · **条目标签 + 筛选/搜索方案 A + 同步提速 + 新建/切换/退出库卡顿修复** · 工作区未提交，基于 main `01c54984`）

- **条目标签（KDBX 原生）**：`VaultItem.tags` + `ItemTags`（`,`/`;`/`:`/全角逗号分号/制表/换行归一化、去空、去重、排序），读写 KDBX `<Entry><Tags>` 与 KeePassXC 互通；内容指纹/往返自检补 `tags`（修「新标签不显示/不上传」）；详情 `TagsSection`、表单 `TagsEditor`（全库已有标签候选/折叠/显式「+」/失焦提交/草稿进快照）、搜索命中；`VPX_FAVORITE` 不动。Bitwarden 官方 tags 上线后再接 mapper。
- **筛选/搜索方案 A**：解除快捷/组织筛选互斥，顶栏回显 `快捷筛选 · 组织 · #标签`；搜索态显示已选筛选 + 5 枚结构化建议；空态三分（锁定 / 搜索无果 / 筛选无果）；chip 计数；`ItemFilter` 支持 `is:/has:/type:/tag:`；新增 `TagFilterSheet` 标签面板（Phase 4）与「KDBX→Bitwarden 标签丢失」转换提示。
- **同步提速**：上传复用脏缓存字节 `pendingLocalBytes()`（自检失败回退重编码）；下载跳过重复 `stat()` 与重复写缓存。
- **卡顿/交互修复**：新建 Bitwarden/KDBX/网盘库、逐库动作（锁定/同步/退出/移除）、列表移除统一切 `Dispatchers.IO`（KDF/SAF/网盘/清缓存不再压主线程），`VaultActionsController.run` 拒绝并发；切库 240ms 前置态在目标消失时复位；`VaultixApp` 换库/进库三处改 `navigateToRoot` 防返回栈叠加；`AddCloudVaultScreen` 账号/文件列表卡片化；`Icons.Filled.Label` 改 `AutoMirrored`、去掉恒真条件。
- **验证**：`detekt`、`:app:testFullDebugUnitTest`、`:data:repository:testDebugUnitTest`、`:data:kdbx:testDebugUnitTest` 全绿；`assembleFullDebug` 成功并 `adb install -r` Success（HONOR BKQ-AN00）。真源：[SESSION-2026-12-23-part3.md](./SESSION-2026-12-23-part3.md)、[PLAN-条目标签-2026-12-23.md](./PLAN-条目标签-2026-12-23.md)。
- **追加同日两轮**：① Bitwarden 同步提速：下载增量落库（仅写变化项）+ 轻量计数/id 查询 + 删除集合只算一次 + Retrofit API 按 server 缓存（“跳过 revision 预检”经核对有基线竞态，未做）；② 设置首页「外观与自定义」6 行收进独立「外观设计」二级页（三段：主题/背景与材质/条目列表），首页只留入口，偏好键不变，相关规则测试同步更新。密码条目/分组借鉴 Monica 的评估已给出（建议堆叠组卡 + 智能分组键，不搬阴影/共享元素转场）。
- **继续追加**：密码页分组新增「智能分组」+ 网站归并严格/宽松（存 `items_group_mode` 的 `_strict` 后缀，避开偏好函数上限），折叠分组改为两层卡沿 + 组卡（展开态保留 #285 无背景组头），显示选项弹层接线并补单测；自有外观方案见 `.ai/proposals/密码条目与分组外观方案-2026-12-23.html`（方案 A「保险库索引卡」/ 方案 B「极简档案」），分组逻辑与堆叠组卡已落地，条目卡视觉阶段待确认。 随后参考 flyingrtx 交互库落地三批低风险反馈：折叠组卡切口+按压缩放、多选附件逐文件进度列表（合计 100MB 上限）、显示选项选中/按压反馈（不引入 WebGL/阴影/逐行动画）。 再补自动填充/通行密钥细节：注册页 email/newPassword 保存捕获与账号可编辑、无匹配引导新建并修复打开主界面被立刻关闭、移除通行密钥登录多余确认卡（直接系统生物验证/预验证直签）。 另完成密码条目详情页高级感一轮：头像光环/标题层级/能力胶囊/分区留白/标签紧凑 chip/2FA 与通行密钥图标台及 tonal 按钮。 用户选定方案 B：详情页改为「月台票券 HERO」（渐变票券 + 复制账号/密码快捷键），超长用户名默认两行省略、仅真实溢出时提供展开完整用户名/收起，复制始终取完整值。 随后按实机反馈去掉头像外环、把 HERO 装饰从不规则有机色块改为右上角**点阵防伪纹**（错位网点 + 淡出，纯静态 drawCircle；中途试过同心弧纹，用户选定点阵）；验证码页完成视觉与省电一轮：细胶囊进度条（8dp 自绘）+ 码牌 + Next 胶囊，时钟改 `State<Long>` 下传避免整页每秒重组、行内 `derivedStateOf` 按周期步长派生（HMAC 每周期一次、HOTP 不随秒重组）、进度补间断至 320ms 且仅在绘制层读值。 再按用户反馈修体验：设置二级页转场去掉 Shared Axis X 横向滑动，改为复用 Tab 的无位移 140ms 高起步 alpha 淡入淡出（浅色下不再闪/往右滑，`SettingsTransitionRulesTest` 已钉住）；库管理页「库统计」重做为「总览大数字 + 三行带色图标次级指标 + 分隔线 + 分段类型分布条 + FlowRow 图例」。

## 📦 前序状态（2026-12-23 下午 · **A1–A5 + 设置隐私组搬迁 + B1 库统计** · main `dcdf9e05`）

- 用户「下一步也可以接着做」+ 问「备注遮罩/剪贴板/防截屏是否放锁与安全」→ 两轮续做（只推 main，未发版）：
  - **第七轮设置页搬迁** `40bf79a8`：防截屏 / 备注默认遮罩 / 剪贴板自动清除三行下沉 `UnlockMethodScreen` 新增的「隐私」（`group_privacy`）组，首页「密码库与安全」只剩 4 个入口行；`ClipboardClearDialog` 随之搬走；`SettingsPrivacyGroupRulesTest` 2 例静态钉住；推翻 2026-11-10「不下沉」旧决定（KDoc 已记录）。
  - **B1 库统计** `dcdf9e05`：`VaultStatsViewModel` + 库管理页「库统计」卡片（条目 / 验证码 / 通行密钥 / 文件夹 + 类型明细），仅已解锁活跃库显示（锁态 null 整组不画）；`VaultStatsViewModelTest` 5 例。
  - 验证：detekt + `:app:testFullDebugUnitTest` 932 例 + 静态门禁全绿。真源：[SESSION-2026-12-23-part2.md](./SESSION-2026-12-23-part2.md)

## 📦 前序状态（2026-12-23 上午 · **A1–A5 竞品借鉴已落地** · main `8c05c7a2`）

- 用户「同意，按 A1 到 A5 顺序下个会话」→ 按 `EVAL-五项目近期更新借鉴-2026-12-23.md` §2 A 级全部落地（**只推 main、不推 rele、未发版**）：
  - **A1+A2** `4cc70cfd`：导出加 `BITWARDEN_COMPATIBLE` / `PLAIN_JSON` 两种格式 + 分段选择 + 明文风险警告与二次确认。
  - **A3** `d79fd989`：`FingerprintUnlockFailureReason`（Invalidated/Missing/Unavailable）+ 解锁页 / Autofill 专门文案与重新启用出路。
  - **A4** `10e3b8b6`：`VaultSessionManager` 增 `unlockedRevision` 计数（StateFlow 去重陷阱）修 KDBX 拉取后 combine 旧快照误报已锁；`KdbxReloadSessionTest` 2 例；`:data:repository` 全量 373 通过。
  - **A5** `8c05c7a2`：偏好 `mask_notes`（默认 true 遮罩）+ 设置页 `NoteMaskRow` + 详情页 `NotesSection` 眼睛按钮临时查看（`passwordMask()` 遮罩、`rememberSaveable` 不复用偏好写口）；新增单测 4+6 例。
- 验证：detekt 相关模块 + `:core:datastore:testDebugUnitTest` + `:app:testFullDebugUnitTest` 958 例 + 静态门禁全绿。真源：[SESSION-2026-12-23-part2.md](./SESSION-2026-12-23-part2.md)
- 注：push 时 GitHub 提示 1 个 high 依赖告警（dependabot #57），未处理。
- 前序状态（v0.14.2 发布）→ 见下方归档

## 📦 上一版（2026-12-22 · **已发布 v0.14.2** · tag `v0.14.2` = `85cacac9`）

- 用户「发一个 release 吧。这次修复了很多问题了」→ 按 `rele` 流程发布 **v0.14.2**：
  `VERSION` 0.14.1 → 0.14.2 + 手写 `Docs/release-notes/v0.14.2.md`（`85cacac9`），推 `main` 并快进推到
  `rele`（`eaeab0a2..85cacac9`）。
- **发布结论（GitHub API 实证）**：`Android Stable Release` run `51040171965` **success**；
  Release `v0.14.2` Latest（非 draft / 非 prerelease），附件 `Vaultix-v0.14.2.apk`（7.0MB）+
  `checksums-sha256.txt`；签名指纹 `7e6c8c07…c1fd8`（与 v0.14.1 一致，可覆盖安装）；tag / rele / main 同指 `85cacac9`。
- 本版可见变化：「+」面板三层分区 + 低饱和粉彩玻璃卡 + 自绘实心剪影图标 + 居中堆叠短标签（短标签「二维码」）；
  密码 / 验证码 / 卡包 / 通行密钥四页顶栏按钮 36dp 玻璃盘（48dp 触控）+ FAB 56dp（中性灰、细描边 + 顶部柔光）；
  身份信息表单高频优先折叠；快捷筛选补 WiFi / 二维码；修八边形按钮、双线高光、文案截断。
- 验证：本地 detekt + 全模块 **2145 单测** + 静态门禁全绿。真源：[SESSION-2026-12-22-part8.md](./SESSION-2026-12-22-part8.md)
- 12-22 白天 UI 打磨各轮：part2（面板分层/玻璃按钮初版）→ part3（粉彩+中性灰）→ part4（排版收紧+剪影）→
  part5（八边形修复+自绘剪影）→ part6（36dp 玻璃盘+横排）→ part7（顶部柔光+回居中堆叠）→ part8（发版 v0.14.2）。
- 12-23 竞品更新检索（只读，无代码改动）：见 `EVAL-五项目近期更新借鉴-2026-12-23.md`（A 级：导出 Bitwarden 兼容模式/明文 JSON、生物密钥失效提示、合并不误锁用例、备注遮罩偏好）；待拍板。
- 已发布 v0.14.1 的旧状态块 → 见下方归档

## 📦 更早版本（2026-12-21 · v0.14.1）

- **液态玻璃**（方案 A 配方：模糊 5dp / 折射 14dp / 色散 2.8dp / 饱和 1.50）+ 全项目扩展：
  「+」面板（同窗玻璃浮层 + 玻璃卡片）、多选操作条、⋮ 菜单、底栏加号（**D′ 内嵌 52dp 玻璃珠**，复用
  `LiquidGlassLayer` 七层光学 + 按压 GlassPress 光照）。新增 GlassSheet / GlassOverlayHost / GlassTint /
  LocalLiquidGlass / GlassAddActionSheet / DockInsetSnackbarHost。
- **通知**：Snackbar 改纯文字（白字暗晕）+ 三主 Tab 让位 dockInset；下拉刷新加拖动进度并改
  顶栏下沿细线 PullRefreshHairline（松手触发、threshold 96dp）；顶部同步提示条无底色；KDBX 冲突提示去红底。
- 设置开关「液态玻璃底栏」→「液态玻璃」；VERSION 0.13.19 → 0.14.1；detekt / assembleFullDebug / 相关单测全绿。
- 真源：[SESSION-2026-12-21-part2.md](./SESSION-2026-12-21-part2.md)
- 同日早：冷启动默认库修复 → [SESSION-2026-12-21.md](./SESSION-2026-12-21.md)（提交 `8c97543f`）
- **已发布 v0.14.1**（Latest，`Docs/release-notes/v0.14.1.md`；APK 7.0MB + SHA-256）；依赖：已合 #38 / #41，关 #37 / #39 / #40；远程分支只剩 `main` / `rele`。
- 更早状态块（2026-12-02 ~ 12-21 上午）→ [archive/README-状态块-2026-12-02至21.md](./archive/README-状态块-2026-12-02至21.md)

## 📦 更早一轮（2026-12-21 早 · **冷启动默认库失效修复** · main `8c97543f`）

- `RootNavViewModel`：自动查看锁只收回界面、不钉死解锁目标；`ActiveVaultStore`：进程内选择 ≠ 跨进程存档；
  `UnlockViewModel.resolveTargetVaultId` 无路由参数时按默认库解析。6 条单测新增/改写，CI 全绿。
- 真源：[SESSION-2026-12-21.md](./SESSION-2026-12-21.md)

## ⚠️ 唯一真源在这里（2026-09-13 起）

**`.ai/` 是记忆的唯一定稿处，已入库、并被代码注释直接引用。**
`.workbuddy/memory/MEMORY.md` 只是**入口指针 + 3 条保命规则**，**不再镜像正文** ——
此前约定「两边保持同步」，结果是同一主题两处各有一份、必然漂移（AI 会看错位置）。
**要改内容，只改这里。**
## 🔧 沙箱能力（2026-11-10 打通 · 别再"写错一个字赔一轮 CI"）

> 详见 [`.ai/tools/SANDBOX-CAPABILITIES.md`](./tools/SANDBOX-CAPABILITIES.md)。

- **能**：真编译 + 真跑单测（core / domain / data 六个模块 **940 条用例 ≈ 3–4 分钟**）、
  类型错误 / 未解析引用 / 混编 Java、全套 `check_*.py` 静态门禁。
- **不能**：APK、`app` 的 Compose 签名（单一 source set，没插件整包编不过）。
  detekt 于 2026-11-29 补齐 Gradle 9.8.2 wrapper 后又可本地真跑（10 模块全绿）；
  lint / APK 仍交 CI。
- **首次**：`bash .ai/tools/typecheck_kotlin.sh --fetch-compiler`（约 58MB）。
- ⚠️ 这套工具**此前在沙箱里从未真正跑起来**（它找 gradle 缓存里的编译器，而沙箱不跑 gradle）。
  本轮修了四处才通：stdlib 回退、`.java` 进闭包、`javac` 补字节码、批量模式同款。
- 已接进 CI：`ci-debug.yml` 的 `sandbox-tests` job 用**同一份脚本**，与 `android-ci` 并行
  ⇒ 本地绿 ⇒ CI 不会红在同一件事上。

## 🧪 最近一次开发预览（2026-11-29 · 复制反馈移除）

- 提交 `95018376`（已随 v0.13.13 合入 `rele`）。
- 内容：移除独立生成器复制 Toast（实机反馈被底栏遮住）+ `conventions/8.13` 规范同步 + 防退化测试补强。
- CI：Android run `46263546719` **success**（1982 例单测全通过），docs run `46263546740` **success**。
- preview：`v0.13.12-dev-9501837`，`Vaultix-9501837.apk`（36.0 MB）：
  https://github.com/Chaniug/Vaultix/releases/download/preview/Vaultix-9501837.apk
  签名指纹 `7e6c8c07…c1fd8`，与 v0.13.13 一致，可直接覆盖安装。

### 历史正式版 v0.13.13（2026-11-29 发布）

- **发布结论（真实 run）**：用户 `复制反馈被底栏遮住 → 去掉，修复后合 rele 发新版`。
  `VERSION` `0.13.12 → 0.13.13`，手写 `Docs/release-notes/v0.13.13.md`。沿用等价纯 git：
  本地 `rele-release` 合并 `origin/main`（`--no-ff`）推 `origin rele-release:rele`。
  `Android Stable Release` run `46264628033` **success**（Build & Publish 单 job 6m10s），
  tag `v0.13.13` 与 `rele` 同指 `2e7961c4`，Release **Latest**、非 prerelease / 非 draft。
- **产物**：`Vaultix-v0.13.13.apk`（6.7 MB，混淆开启）、`checksums-sha256.txt`；
  APK SHA-256 `deaa0e28…558955`，签名指纹 `7e6c8c07…c1fd8`
  （**与 v0.13.12 一致，可覆盖安装**）。
- **发布内容** = UI Moments 借鉴白名单（生成器复制改走安全剪贴板 + 附件下载 18dp 忙碌态
  + 四项防退化测试）+ **实机反馈移除生成器复制 Toast**（底栏遮挡）。
- **只推 rele 触发发布，文档回填仍只在 main**（不再推 rele ⇒ 不二次发版）。
- ⚠️ 附件新增/删除路径**尚未真机逐项验收**，release notes 已如实写明，建议升级后先小附件走通。

### 历史正式版 v0.13.12（2026-11-28 发布）

- `Android Stable Release` run `46133685466` success，tag `v0.13.12` / `rele` 同指 `954461ec`。
- 内容 = 附件 P0/P1/P2 + 附件区 UI 务实档改版 + 默认折叠 + 100MB 前置 SIZE 预检。
- APK SHA-256 `389550ff…29d77`，签名指纹 `7e6c8c07…c1fd8`（与 v0.13.13 一致）。

## 📦 历史状态块（2026-11-18 ~ 11-28，已归档）

> 15 个历史状态块（v0.13.8 ~ v0.13.12 施工/发布、#303~#308）**整段原文**移至
> [`archive/README-状态块-2026-11-18至28.md`](./archive/README-状态块-2026-11-18至28.md)。
> ⚠️ 历史留痕，非当前状态；当前只看本文件顶部。需要追溯某轮细节时再打开。

## 目录结构（索引 + 分篇，**按需只开一篇**）

| 路径 | 是什么 | 规模 |
|---|---|---|
| `README.md` | 本文件：接力入口（只承载**最新 + 上一轮**状态） | 142 行 / 20KB |
| `STATUS-ARCHIVE.md` 等 4 篇 + `archive/README-状态块-2026-11-15至17.md` | **状态归档**（倒序，新块在最上面）：`-`（11-09）· `-2`（11-06~11-08）· `-3`（11-04~11-05）· `-4`（11-01~11-03）。2026-11-09 二次拆分：单篇曾 481 行 / 37KB 越 8.9 §7.1 上限 | 各 8~11KB |
| `MEMORY.md` | 项目长期笔记（定位 / 架构 / 里程碑 / 技术栈硬约束 / 协议与来源 / 发布签名） | **23KB**（2026-11-01 从 109KB 瘦身：§9 历史状态已归档） |
| `MEMORY.md §8` | **索引**：写代码前的长期约定 → 正文在 ↓ | — |
| `conventions/` | 约定正文 13 篇：`8.1-自动填充` `8.2-锁与解锁` `8.3-M2KDBX` `8.4-UI·观感` `8.5-通行密钥` `8.6-工程质量` `8.7-环境` `8.8-M3Expressive-采纳范围与顺序` `8.9-文档分篇` **`8.10-架构与目录地图`** `8.11-七类不报错的错` `8.12-发布产物命名` **`8.13-UI-Moments-借鉴清单`** | 各 2~24KB；**8.4 / 8.6 已拆 `-partN`**（主篇保留速查清单） |
| `ISSUES.md` | **索引**：坑的「分类 → 主篇索引」（最新 **#256**；#255 自动填充篇，#249 / #254 / #256 界面篇）。⚠️ 逐条摘要**与正文重复**，已按 8.9 §7.4 移出 —— 查某条：点分类 → 主篇「章节明细」 | **8.4KB**（原 84KB） |
| `issues/` | 坑的**正文**：7 个分类 = 7 个索引 + **41 个分篇**（`-partN`）。`## NN.` 锚点原样保留，代码注释里的 `#NN` 仍能 grep 到 | 每篇 ≤22KB |
| `decisions/` | **逻辑定稿**（用户拍板的方向，非根因、非实现）：`快速解锁房子化-两级钥匙层级-定稿.md`（**快速解锁现行真源**，2026-09-28 起修订前两篇）、`库选择与快速解锁-逻辑定稿.md`、`快速解锁能力级重构-定稿.md`、`设置页信息架构-定稿.md`、`通行密钥UV豁免-定稿.md`、`条目页-M3-视觉方案.md`（**P0 已实施，P1/P2 待做**） | — |
| `SESSION-YYYY-MM-DD.md` | 逐轮工作日志（append-only）。最新 11-18 分两篇：`SESSION-2026-11-18.md`（自动填充/passkey/发版）+ `-part2.md`（主题/图标）。**2026-09 的 17 篇已按时间归档**到 `archive/sessions-2026-09/`（不拆内容 —— 历史日志没人整读，拆开只会让文件数翻倍） | 23 篇 ≈350KB |
| `archive/` | **归档区**（只挪不删，均为历史，**不要当现状读**）：`MEMORY-9-历史状态-2026-09至11.md`、`README-状态块-2026-09至10.md`、`sessions-2026-09/` | ≈1MB |
| `tools/` | **本地自检脚本**（不需 Android SDK，`python3` 直接跑）。覆盖「编译器才能发现、detekt 查不到」的缝：<br>`check_compile_smells.py` = 图标导入 / 顶层常量顺序 / `R.string` 悬空引用 / **重复声明**（第四个检查，见 #103；带 `--detekt-probe` 两级探针）；<br>`check_signature_types.py` = 签名里的类型名是否存在；<br>`check_import_packages.py` = `import` 的包路径对不对（#101 / #104）；<br>`check_experimental_optin.py` = 实验性 API 有没有 `@OptIn`（#101.2，带 `--selftest`）；<br>`check_issues_index.py` = **`ISSUES.md` 索引与分篇正文的一致**（#160：曾漂四次；查编号集合 / 题注数字 / 总表条数列三处相等，配套 `tests/selftest_issues_index.py` **6 例正反用例**）；<br>`check_orphan_strings.py` = `strings.xml` 里**零引用**的字符串（#126；⚠️ 是**报告器不是删除器** —— 「被搬走的留，被取代的删」需人判读；`--gate` 用基线做**只减不增**约束）；<br>`check_state_flattening.py` = **多态状态（sealed ≥3 分支）有没有被压成二值开关**（#124；`Switch(checked = x is S.On)` 会把 `Partial` 与 `Off` 合并 —— `is On` 是合法 Kotlin，类型检查与 detekt **双双查不出**）；<br>`check_orphan_state.py` = **Compose 状态变量是不是「只写不读」**（2026-09-30 真机实录：`var showX by remember…` + `onClick = { showX = true }` 都写了、**漏了 `if (showX) { XDialog() }`** ⇒ 点那行毫无反应；⚠️ 这一形状**五道门禁全盲**：Kotlin 对 `by` 委托的**局部**变量不报 unused、detekt 不查局部委托、孤儿串看不见。判据=「标识符只出现在声明与赋值左侧」；**零容忍**（无基线）。配套自测 `tests/selftest_orphan_state.py`）；<br>`fetch_release_asset.sh` = **分块断点续传下载 release 资产**（沙箱整文件下载不可靠，见 #105；自带 `zipfile` 完整性校验） |
| `tools/tests/` | **门禁自己的自测**（改探针前必跑）：<br>`selftest_duplicate_declarations.py` = 7 个正反用例；<br>`selftest_import_packages.py` = **端到端**（真把 import 改错、跑脚本、看退出码、还原）；<br>`selftest_cross_file_private.py` = **端到端**（真把 `internal` 改回 `private`、验证报出两个调用方、还原）；<br>`selftest_orphan_strings.py` = 7 个用例（含**前缀撞名** `a_head`/`a_header` 的经典误判，以及"零引用被误删只在运行时才炸"的各种引用形态）；<br>`selftest_state_flattening.py` = 9 个正反用例。⚠️ 含**全限定名**形态（`Outer.Cap.On`）—— 少了它，探针会在真实代码上静默失效（见该文件开头） |

> ⚠️ **各道脚本的扫描范围都是 `app/ core/ data/ domain/`**（排除 `reference/` 对照源码与 `build/`）。
> 2026-09-16 之前只扫 `app/src`，**同一个盲区造成两次 CI 红**
> （domain 的重复声明、data 的错 import 都扫不到）。**改门禁时先确认它扫的是不是全部 —— 看报的数字。** — |

> **为什么这么拆**：原先 `.ai/ISSUES.md` 139KB、`.ai/MEMORY.md` 43KB ——
> 全读会把真正需要的上下文挤掉，定位只能靠 grep。现在入口稳定、**正文按需读一篇**。
> 仓库里 115 处「见 `.ai/ISSUES.md` #NN」的引用依然有效：先查索引表，再跳分篇。

## 接力执行协议（AI 高密度；按顺序执行，跳过=必踩坑）

### STEP 0 · 锚定真源（每次必做，不读=状态漂移）
- `README.md` 顶部状态块（约前 25 行）= 版本/发布/真机欠账**唯一真源**，倒序。别从中间历史块起手。
- `MEMORY.md` §9 把「当前状态」指回上面；它正文是**历史判据累积**，不当现状读。
- `Docs/progress/next-steps.md` 顶部 = 待办唯一真源；`current-status.md` **已冻结**（止于 2026-11-01），别读。

### STEP 1 · 按意图路由（只开命中的篇，勿通读索引）
| 意图 | 先读（定稿/真源，别重新论证） | 硬约束 |
|---|---|---|
| 快速解锁 | `decisions/快速解锁房子化-两级钥匙层级-定稿.md`（现行真源）；进度 `Docs/progress/quick-unlock-house-rework.md`，下一会话从 `house-rework-batch4-handoff.md` 进；失效矩阵见定稿 §6.1 | 批次 1-4 已收工含 3.5 真机修复；「库选择/默认库」另读 `decisions/库选择与快速解锁-逻辑定稿.md`（其快解章节已被房子化定稿修订） |
| 设置页 | `decisions/设置页信息架构-定稿.md`（7组→5组 + 全量文案表，§6 开工步骤） | **别重新设计分组** |
| M3 / 观感 / 动效 | `conventions/8.8-M3Expressive-采纳范围与顺序.md`；来源若是 ui-moments/外部动效图鉴 → 加读 `conventions/8.13-UI-Moments-借鉴清单.md` | 借语义不借 Web 代码/动效；1.5.0 stable 迁移评估见 `EVAL-Material3-1.5.0-stable迁移评估-2026-12-03.md` |
| KDBX 网盘同步 | `Docs/progress/cloud-sync-plan.md` | 前置=KDBX 阶段 B 写回，勿跳过；冲突策略三方案待拍板，**别自行决定** |
| 性能 | `Docs/progress/perf-plan.md` | — |
| 原生化/Rust/Go 重写 | `Docs/progress/native-rewrite-eval.md` | 结论=**现在别动**；唯一量化热点 KDF；要引引 Rust 不引 Go；先量真机 |
| 其它模块 | 按模块开 `conventions/8.x` 对应篇（动填充→`8.1`）+ `issues/` 对应篇（动填充→`02-自动填充`） | 一篇一开，别扫全目录 |

### STEP 2 · 施工与回填（收工前逐项确认）
1. 新坑 → 写进对应 `issues/*.md` + `ISSUES.md` 索引表补一行；新约定 → 写进对应 `conventions/*.md`。**正文不堆回索引。**
2. 逐轮纪要 → 追加 `.ai/SESSION-YYYY-MM-DD.md`（精简：改了什么/为什么/怎么验/结论）。
3. 更新 `Docs/progress/next-steps.md` 顶部状态；发版后回填本文顶部（**只推 main，不推 rele ⇒ 不二次发版**）。

### 记录二分（别混）
- `.ai/SESSION-*.md`（入库，接力者看）= 纪要，精简。
- `.workbuddy/memory/*.md`（本地，未入库，只有本机 AI 看）= 工作流水，可长（命令/失败路径/逐条取证）。
- **收工单向**：流水里对接力有用的部分整理成段 → 追加进 SESSION → **删本地当天日志**（过程草稿次日不留）。
- ⚠️ 历史未回溯合并：本地流水 09-08/09/10/11/14/15/16/17 八天（~320KB）与 SESSION 同日**内容不同、各有一方独有 ≠ 副本**，**禁止盲删**。查结论以 SESSION 为准，查过程看本地流水；清理按 `Docs/progress/docs-slimming.md` §2.2 **逐份比对、一次一天**。

### 读记忆铁律
- 被推翻的旧结论**就地标注不删**：见 `~~删除线~~` / `🔴 已被推翻` 必读完整标注再决定。案例：`issues/` #35「浏览器流程回传空占位符」被 #43 推翻（会让 GitHub 注册直接失败）——只读 #35 就重新引入 bug。
- 旧结论加勘误指针（保留错误推演，但标题处标推翻+去哪）；推翻类必须写「错在哪」，否则会绕回去。
- 结论以 `.ai/SESSION-*` 为准，不从归档/历史状态块推现状（归档=只读留痕）。

### 工作纪律
- 「用户看得到、我复现不了」→ **先取实证再动代码**，先对齐复现路径（手势/入口/设备）。代价案例：手势返回缩小改三次没中（一直用按键复现手势）；填充反复解锁白改一轮（只抓自己日志 tag，漏系统侧「认证结果被丢弃」）。详见 `issues/06-界面与交互.md` #81、`issues/02-自动填充.md` #82。
- 编译/真机边界：沙箱无 Android SDK，Compose 编译交 CI，detekt 本地真跑；出包交 GH Actions，本地只做小测试。