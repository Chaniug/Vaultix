# 2026-12-28 · 紫罗兰摘要卡全站推广、少点击切库抽屉与 detekt 门禁精修

## 1. 这批回答什么问题：用户拍板的 UI 方案最终落地成什么？

**答**：用户先拍板 F3（紫晶折中）摘要卡，随后拍板「按你的推荐全部做一遍」。落地组合如下：

| 域 | 最终落地方案 | 核心文件 |
|---|---|---|
| 主题色板 | 新增第 5 档 `VIOLET("violet")`（色相 272°，沿用 Indigo 的 S/L 梯度，白字 6.30:1），原四档不动，中性 surface/error 不动 | `ui/theme/VaultixAccentPalette.kt` |
| 统一摘要卡 | `SummaryHeroCard`（L2 紫雾：primary 9% `compositeOver(surfaceContainerLow)`、24dp 外圆角、primary 16% 细描边）+ `SummaryPill` | `ui/common/SummaryHeroCard.kt` |
| 外观设置 | 模式三胶囊直选（去 `ThemeModeDialog`）+ 预览小样机 + 5 色点直选（去 `AccentPaletteDialog`；点色点自动关动态取色） | `AppearanceStyleHeroCard.kt` / `AppearanceStyleLogic.kt` |
| 权限管理 | 就绪 `ready/actionableTotal`（Unavailable 不进待办也不进分母）+ 三段条 + 待允许项卡内直接「授予/去设置」（与行内共用 `runDeniedPermissionAction`） | `PermissionsScreen.kt` / `PermissionSummary.kt` |
| 网盘账号 | 顶部健康摘要卡（三态分离；异常时卡内「重新登录 / 重填凭据」直达） | `CloudAccountsSummaryCard.kt` |
| 自动填充 | 密码填充/通行密钥能力胶囊 + 去开启 + 加磁贴 + 3 个偏好开关胶囊；6 组精简为摘要卡 + 匹配规则组（删系统设置/验证器/保存行为重复组与 Passkey 重复组） | `AutofillSummaryHeroCard.kt` |
| 安全中心 | L2 摘要卡 + 风险筛选胶囊（`nextSecurityFilter` 再点一次回全部，过滤下方分组）+ 内嵌泄露检测与进度 + HIBP 隐私说明；撤掉重复的大按钮 `BreachCard` | `VaultSecurityScreen.kt` / `SecurityFilter.kt` |
| 锁与安全 | 指纹/PIN/密码状态胶囊（调原 `toggleBiometric`/`togglePin`/`onSwitchToggle` 验证流）+ 隐私组剪贴板时长改卡内就地展开（去 `ClipboardClearDialog`）；去重复修改 PIN | `UnlockSummaryHeroCard.kt` / `UnlockMethodScreen.kt` |
| 密码库管理 | G2 概况摘要卡（内嵌展开选默认，**只改默认不切当前活跃库**）+ M1 外置中性来源坞（三列图标来源直达原回调 + 网盘账号真实状态行）+ 原库统计与列表；底部「库的来源」组移除 | `VaultManagementSummaryCard.kt` / `VaultSourceDockViewModel.kt` / `VaultManagementScreen.kt` |
| 主界面切库 | 菜单「切换密码库」不再 `navigateToRoot(VaultListRoute)` 清栈跳页，改开原地 `ModalBottomSheet` 切库抽屉：点行调 `switchVaultSmart` 秒切、点右侧「设默认」调 `setDefaultOnly` 只写默认、「添加密码库」跳库管理 | `ui/common/VaultSwitchSheet.kt` / `VaultSwitchSheetViewModel.kt` / `VaultixApp.kt` |

### 默认库 vs 活跃库的新语义（用户 2026-12-28 明确拍板）

- `ActiveVaultStore.setDefault(id)` 只写 `defaultVaultId`；`select(id)` 只切当前活跃库（项目 DataStore 注释本就强调两者独立）。
- 新增 `SettingsViewModel.setDefaultOnly` 与 `VaultSwitchSheetViewModel.setDefaultOnly`，设置/抽屉设默认均走纯默认写口。
- 消除「活跃 A / 默认 B」混淆的办法是徽章明示（`当前使用 ✓` 与 `★ 默认库` 同时展示）+ 抽屉/内嵌说明文字，不再强行切走当前库。

## 2. 这批回答什么问题：哪些源码规则测试与 detekt 红线必须守住？

**答**：本仓大量规则测试用「精确字符串 / `functionBody` / 全文件 `contains`」扫源码，落地时实测通过的姿势：

1. `ThemeDefaultRulesTest`：要求 `functionBody("DisplaySection")` 内直接含动态取色行（`supportsDynamicColor()`、`enabled = dynamicColorSupported` ×2、`setting_dynamic_color_unsupported`）。做法：把动态取色 `SettingsRow` 原代码直接写在 `DisplaySection` 体内的材质组第一行，不抽子函数。
2. `SettingsPrivacyGroupRulesTest`：全文件 `contains` 检查 `group_privacy` / `setScreenSecurity` / `NoteMaskRow(viewModel = viewModel)`。故隐私组抽成同文件 `PrivacySection` 即可。剪贴板「弹对话框」两条断言因用户拍板去弹窗改为「就地展开胶囊 + `setClipboardClearMs(ms)`」断言，并在测试注释留痕。
3. `PermissionsScreen` 的两条 `substringAfter("text = stringResource(entry.titleRes)")` 测试：新摘要卡内循环变量命名用 `item`（`item.titleRes`），不抢占首次出现位置；`PermissionRow` 与 `TrailingSlot` 原样未动。
4. `ItemsScreen` 的 `ItemsList` 已贴边（物理 155 行，detekt 去空行后逼近 150）：**完全不碰 `ItemsScreen.kt`**。切库抽屉改在 `VaultixApp.kt` 的 `MainShellRoute` 改 `onSwitchVault` 回调挂抽屉，`ItemsMoreMenuGroupingTest` 与 `TopBarTitleRulesTest`（顶栏仍是 `vaultTopBarTitle`，`KDBX ▾` 是分类筛选不是切库）零修改通过。
5. 设置页禁止硬编码中文（`SettingsStyleRulesTest` 扫 `ui/settings/*.kt` 字面量）：全部文案进 `strings.xml`。孤儿串门禁跑 `--update-baseline` 清理了删组后废弃的旧串，基线文件 `.ai/tools/orphan_strings_baseline.txt` **必须随代码一并 commit**。

### detekt `MatchingDeclarationName` 调整真相（用户专门问过）

- 实测 detekt `2.0.0-alpha.8`：默认 `mustBeFirst: true` 在「文件仅 1 个类声明」时强制文件名等于该类名、不认同文件 `@Composable` 主函数（1 个 data class 报错、放 2 个 data class 反而豁免的双标）。
- 试错：`mustBeFirst: false` 实测会改查后续非首类，误报 `Theme.kt` 的 `ThemeMode` 等 8 个存量文件；且该版官方默认配置无 `ignoreAnnotated` 参数。
- 定稿：`config/detekt/detekt.yml` 保留默认 `mustBeFirst`，加 `excludes: ['**/ui/**']`——仅豁免 Compose UI 目录，data/domain/core 逻辑层仍严格执行单类同名约束。

## 3. 验证结果

- 全项目 `./gradlew.bat detekt` 绿；`:app:testFullDebugUnitTest` **全量单测全绿**（1025+ 条，含新增 6 个测试类）。
- 孤儿串基线更新至 112 条（不高于历史基线，清理了废弃描述串）。
- 调试包装机 SHA-256 双向一致；已通过真机 UI 导航设置紫罗兰色板（自动关动态取色）。
- 真机自查 9 张图并二次精修：解锁说明孤字折行、安全中心泄露按钮重复、库管理卡标题与顶栏重名、来源胶囊 2+1 折行、偏好胶囊缺开态勾与图标间距。

## 4. 下一步接力（用户今晚明确排队的事）

1. **推 GitHub 门面四件套（等用户挑 Banner 款号后执行）**：
   - Banner 4 款对比页：`Docs/progress/banner-social-preview-options-2026-12-28.html`（款 A 深空紫晶矢量、款 B 晨曦白瓷浅色、款 C 墨玉极简、款 D 深空紫晶+演示库真机截图）。SVG 原生折纸 V 路径见该 HTML 内 `foldedV()`（与 `VaultixFoldedV.kt` 逐点一致）。
   - 导出工具链：Edge 无头精确截图（`/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe` 加 `--headless=new --disable-gpu --allow-file-access-from-files --window-size=W,H --screenshot=... "file:///...html?export=<key>"`），再用 PIL 存 WebP。
   - 替换 `Docs/assets/vaultix-banner.webp`（1280×400）与 `site/assets/vaultix-banner.webp`（1600×500）；Social preview 用 1280×640 PNG（可通过浏览器打开 `github.com/Chaniug/Vaultix/settings` 上传，或 `gh` 辅助）。
   - Wiki：探活 `https://github.com/Chaniug/Vaultix.wiki.git`，编写分篇 Markdown（Home 导航、_Sidebar、快速上手、库与多端同步、填充与通行密钥、安全与门锁、设置与个性化、FAQ），基于真实功能不编造。
   - 推送纪律：日常只推 `main`（发 preview debug），**绝不擅自 push `rele`**（rele = 正式发版，须 bump VERSION 且用户点头）。
2. **性能优化下一刀（UI 之后回归性能主线）**：
   - 先冷拉起瘦身：荣耀强停后填充冷启动约 645ms 耗在进程初始化，按启动来源（AutofillService / CredentialProvider vs Activity）延后 `Application.onCreate` 非必需初始化（注意 `ManualFill`/Passkey 首帧依赖别延后）。
   - KDBX 上传/下载提速：上传当前 `stat + PUT + GET` 三 RTT，写后读回改分级异步核验（曾出现 `RoundTripFailed`，自洽校验不能裸删）；WAL `KdbxSessionFlusher` 全量 RoundTrip 自检轻量化。
