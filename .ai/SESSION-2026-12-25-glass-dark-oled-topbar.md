# SESSION 2026-12-25 凌晨 · 深色玻璃块不自然 + 深色（OLED 纯黑）顶栏模糊看不到

> 用户反馈：「深色模式下的玻璃色块的配色和浅色的配色感觉差点火候，不知道是字体颜色还是什么的」
> 「深色模式下，好像顶栏模糊的效果都看不到的」。顺带问「release 版本要加固吗」、
> 「排查 keepassDX / bitwarden / keyguard 的新改动值得借鉴的」。

## 1. 深色玻璃块（`+` 面板）为什么读着不自然

量化发现两条叠加问题（不是玻璃底色，是**文字墨色 + 夜景亮度**）：

- `glassTileIconInk()` 用 `onSurface.copy(alpha = 0.78)`：深色 onSurface `#E4E3E2`、
  叠到中亮玻璃（夜景 V 0.58）后文字对比度只有 **2.3~3.0:1**（小字偏闷、灰蒙蒙）。
- 夜景 `nightGlassTint` V 上限 0.58 ⇒ 玻璃偏亮、白字压不住。

修（提交 `c66999f8`）：
- `GlassTint`：`NIGHT_GLASS_VALUE_MAX 0.58 → 0.48`、`GAIN 0.60 → 0.52`；`S 0.24..0.62 → 0.34..0.72`（更「彩玻璃」）。
- `AddActionSheet`：新增 `glassTileInk()` —— 浅色 `0.78` 深墨、深色 `0.92` 近白；`GlassCard` 的
  `contentColor` 统一下发它（标题/标签/图标/剪影跟着走）；生成器副文案 `glassGeneratorDescInk()` 0.72；
  主卡「+」圆钮内图标保持 onSurface（暗圆钮上白字可读）。
- 测试 `AddActionSheetGlassToneTest`：夜景亮度断言改为 0.42~0.52 区间 + 饱和度上限 ≥0.30。

## 2. 深色（OLED 纯黑）顶栏模糊看不到

根因：`applyPureBlack` 把 `surface` 压成 `Color.Black`；`ExpressiveTopBar` / `rememberSubpageTopBlur`
用「`surface == 纯黑` ⇒ 模糊没意义」直接**禁用**了顶部模糊。用户开了「纯黑背景」后完全看不到
（普通深色 #111110 反而有 —— 所以是「深色模式下看不到」）。

修：去掉 `oledBlack` 判定；新增 `TOP_SCRIM_OLED_BASE = #101012` 与 `topBarBackdropColor(surface)`
（纯黑时换近黑，渐变遮罩才有层次）。`rememberSubpageTopBlur` 同步去掉纯黑排除；
`ExpressiveTopBar` 的 `useTopBlur` 不再判 `!oledBlack`；`subpageTopBarBackground` 滤镜色也走 `topBarBackdropColor`。
测试 `TopBarBlurTest` 新增「纯黑主题也给顶部模糊且遮罩基色换近黑」（含反向断言：不得再出现 `!oledBlack`）。

## 3. 验证与产物

- `:app:compileFullDebugKotlin` / `:app:detekt` / `:app:testFullDebugUnitTest` 全绿；`:app:lintFullDebug` BUILD SUCCESSFUL；
  静态门禁 `check_ui_hardcoded_text` / `check_production_safety` / `check_md_links` / `check_orphan_state` / `check_issues_index` 通过。
- 提交 `c66999f8` 推 `main`；CI `Android CI (Debug)` run `51627080798` **success**；
  `preview` prerelease 更新为 `Vaultix-c66999f.apk`（7.51 MB，同签名可覆盖安装）。

## 4. release 加固（回答「要不要加固」）

现状已具备（已做，不需要再加）：
- R8 混淆 + 资源收缩（`isMinifyEnabled = true` / `isShrinkResources = true`）；release 无 debug 开关；
- 发布密钥签名 + `attest-build-provenance` 来源证明 + `checksums-sha256.txt` + `apksigner` 校验；
- `allowBackup=false` + `dataExtractionRules` / `fullBackupContent`；`FLAG_SECURE`（`ScreenSecurityGuard`）；
- 本地安全架构：KDF（argon2/PBKDF2）、加密存库、生物识别、自动锁定。

不建议做：
- 第三方商业加固壳/整体 DexGuard 加密（Vaultix 是 GPL 开源密码管理器，公开构建、社区可复现；
  加固壳对开源项目既挡不住也伤调试与可复现性；且会破坏「从 GitHub 源码构建」的信任链）。
- 反调试/反 Root/完整性证明：可加但收益低、误伤大（Root 用户本身就很多）。

可做但非必须（若要做优先级）：
- `res/xml/network_security_config.xml` 显式禁明文（当前只在 WebView 链接层做白名单，网络层没显式禁）；
- Play Integrity / 签名校验属服务端侧事，本项目无服务端，跳过。

## 5. 三个项目近 30 天可借鉴点

**Keepass2Android v1.17-pre0（2026-12-14）**
- 生物识别**弱硬件提示**（#3388）+ 密钥失效明确提示（#3387）→ 我们 `BiometricPrompter` 只分成功/取消/错误，可补「你的设备生物识别硬件较弱，建议使用主密码」；
- `Mask notes field` 偏好（#3383）→ 详情页备注可见开关已有（`notesVisible`），但没有「备注区默认遮罩 / 长按显示」的偏好，可加；
- PluginQR 加 `FLAG_SECURE`（#3321）→ 我们已有 `ScreenSecurityGuard`，可确认覆盖到所有二维码/Autofill 页面；
- Passkey 支持 ES384/ES512、RSA 3072 默认（#3390）→ 我们 Passkey 目前只有 ES256（`PasskeyCreateActivity`），可扩算法；
- Material You（#3409）→ 我们 `dynamicColor` 已有（设置项），无差距；
- 「共享文件 ACTION_SEND 选择对话框」「快滚」等小打磨，可参考。

**Bitwarden android v2026.12.0（2026-12-11）**
- Passkey P-384 / ML-DSA（后量子）特性开关 → 同 Keepass2Android，属 Passkey 算法扩展；
- 新 SDK 4.0（`PM-45796` 等附件/集合走 SDK）→ 我们无远端 SDK，跳过；
- 「密码字段不按 contentDescription 当用户名」（#7734）→ Autofill 解析准确性，可对照我们 `FillPlanner`；
- 安全相关：`kdf upgrade refactor`（#7565）→ 我们 KDF 选型已有，可确认升级路径；
- `filter out Desktop AutoType` / `Send` 策略等面向企业版，不适用。

**Keyguard v3.15.0（2026-12-17）**
- 密码健康/Watchtower 的「可忽略 PIN 密码」（#1736 附近）→ 我们刚做「密码安全中心 + 忽略」已对应；
- TOTP 倒计时 Live Updates（#1706）→ 我们验证码页无通知倒计时条，可参考；
- 中文标题按拼音首字母分组 + 快速滚动气泡（#1707）→ 我们密码列表快滚/分组，可参考「首字母分组」；
- 「不支持的生物识别后需要重新启用」（#1730）→ 我们 `BiometricPrompter` 的 `invalidated` 分支已处理；
- 自动填充端口匹配（#1752）→ 我们 `FillPlanner`/匹配器可对照 host+port 匹配；
- Passkey 自定义 FIDO hybrid 中继（#1736）、P-384/ML-DSA 同上；
- 「内容滚到底栏下方被挡」（#1759）→ 我们刚做完底部 insets 适配，可回归确认。

**建议优先**：① 生物识别弱硬件提示；② 备注默认遮罩偏好；③ Passkey 扩 ES384；
④ 列表中文按拼音首字母分组 + 快滚气泡；⑤ `network_security_config` 显式禁明文。
