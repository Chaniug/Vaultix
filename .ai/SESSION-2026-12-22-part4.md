# SESSION 2026-12-22（part4）—— 加号面板玻璃卡排版收紧 + 实心剪影图标；顶栏玻璃按钮更细更透

> **一句话**：用户看完 part3 真机截图，反馈「彩色玻璃块文案大小和排版要优化、图标做成剪影」，
> 且「上方按钮和界面格格不入、参考真机 Bitwarden 的按钮应该更细更透」。本轮收紧「+」面板
> 玻璃卡的字号 / 间距 / 折行，类型图标改 Filled 实心剪影；顶栏玻璃按钮填充压到 0.24/0.26、
> 加 0.8dp 细轮廓线与 2dp/1dp 淡投影。detekt + 912 单测 + 静态门禁全绿。

## §0 基线

- 起点 = `main` `b7c8b765`（part3 CI 回填后）。只推 `main`，未推 `rele`。

## §1 用户反馈（附 3 张真机截图）

1. 「彩色的玻璃块，文案大小和排版需要优化」——截图里类型卡标签 15sp 偏大，
   「条码/二维码」在 3 列卡里折成「条码/二维 / 码」的孤字行；主卡 / 分区标题层级也不够干净。
2. 「图标做成剪影效果呗」——part3 换的 Outlined 线条图标被否，要**实心剪影**。
3. 「上方的按钮虽然做出了效果 但是和界面格格不入，显得很突兀，参考我真机上的那种按钮，
   应该更细一些，更透一点」——附 Bitwarden 顶栏搜索 / 列表 / ⋮ 按钮截图：
   几乎透出底色的淡玻璃圆 + 极细轮廓线 + 很淡的投影 + 深灰图标。

## §2 改动

| 文件 | 改了什么 |
|---|---|
| `ui/shell/AddActionSheet.kt` | ① 类型图标 `glassTileIcon` 全部换 **Filled 实心剪影**（Key / Notes / CreditCard / Person / Language / Wifi / QrCode2，导入改 `filled.*` / `automirrored.filled.Notes`）；② 新增 `tileLabelRes(choice)`：面板里 `Barcode` 用短标签「二维码」（`dock_add_barcode`），其余沿用 `labelRes()`；③ 类型卡标签 15 → **13sp Medium**、`maxLines = 1`、图标 28 → **26dp**（玻璃专用 `GLASS_TILE_ICON`）、间距 8 → 4dp、卡高 96 → **84dp**；④ 主卡：圆形「+」48 → **44dp**（图标 22dp）、标题 18 → **17sp**、主卡 80 → **76dp**；⑤ 分区标题 `titleSmall` 15sp → **12sp** Medium（`GLASS_SECTION_CAPTION_SIZE`）、上边距 12 → 16dp；⑥ 生成器卡 74 → **72dp**、剪影 22 → **20dp**、文字 **14sp**（`GLASS_GENERATOR_LABEL_SIZE`） |
| `ui/glass/GlassIconButton.kt` | ① 填充 alpha 日 0.58 / 夜 0.46 → **0.24 / 0.26**；② `sheenScale` 再乘 日 0.45 / 夜 0.70、`shadeScale` 再乘 日 0.50 / 夜 0.60；③ 新增 `glassButtonEdge()` 细轮廓线（`onSurface` 10% / 白 16%，**0.8dp** `border`）与 `glassButtonShadow()` 淡投影（**2dp / 1dp**，`Modifier.shadow`）；④ `shadowElevation` 随 style 一致 |
| `res/values/strings.xml` | 新增 `dock_add_barcode` = 「二维码」（面板短标签） |
| `test/.../AddActionSheetGlassToneTest.kt` | +2 条：`面板条码短标签为二维码其余沿用原标签`、`面板类型图标为实心剪影而非线条`（源码不得含 `Icons.Outlined` / `automirrored.outlined`） |
| `test/.../GlassIconButtonRulesTest.kt` | +1 条：`玻璃按钮更透更细`（填充 ≤ 0.30、轮廓线 ≤ 1dp、有 `border(` 与 `shadow(`） |

- `AddActionSheetStyleTest` 三条规则未改、仍满足（`AddTypeTile` 体内无 `dark` / 无 `.copy(alpha`；
  `glyphPalette` 的 5 分支与 fixed 角色未动；`AddGeneratorTile` 的 `.copy(fontSize = ...)` 不触发 `.copy(alpha` 规则）。
- `GlassIconButtonRulesTest` 原有 5 条未改、仍满足（48/56dp、`source = null`、回退裸按钮、接线）。

## §3 验证

- 本地 `./gradlew detekt :app:testFullDebugUnitTest --no-configuration-cache --no-daemon` **BUILD SUCCESSFUL**：
  **912 tests / 0 failures / 0 errors**（909 + 3 新增）。
- 静态门禁：`check_ui_hardcoded_text` OK、`check_production_safety` 通过、`check_md_links` 344 文件有效、
  `check_orphan_state` 0 问题；`check_orphan_strings` 仅既有 `passkey_*`。
- 提交 `471490fa` 代码、`71c4bd4c` 文档回填（均已推 `origin main`）。
- CI（GitHub API `conclusion` 实证）：`Android CI (Debug)` run `50987993121` **success**
  （Lint/test diagnostics/debug build + Sandbox unit tests 两 job 均 success）、
  `AI docs consistency` run `50988054687` **success**。

## §4 备注

- 按钮「更透」的数值是按参考图口径压的（几乎只剩一层底色 + 细线）；若真机仍觉太实 / 太淡，
  只调 `GlassIconButton.kt` 底部 9 个 `GLASS_BUTTON_*` 常量即可（填充 / 高光 / 暗部 / 阴影 / 线宽 / 线色）。
- 面板字号若想再调：`AddActionSheet.kt` 的 `GLASS_TILE_LABEL_SIZE` / `GLASS_HERO_TITLE_SIZE` /
  `GLASS_SECTION_CAPTION_SIZE` / `GLASS_GENERATOR_LABEL_SIZE` 四个常量。
- 非玻璃档（关掉液态玻璃）的卡片与图标不受影响（仅标签文案跟随 `tileLabelRes`，Barcode 也变「二维码」）。
