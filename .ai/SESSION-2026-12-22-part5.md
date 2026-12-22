# SESSION 2026-12-22（part5）—— 修顶栏玻璃按钮八边形阴影 + 类型卡图标改自绘实心剪影

> **一句话**：用户 14:21 真机截图报两个问题 —— ①「顶部的 3 个按钮不对」（搜索 / 列表 / ⋮
> 外圈变成八边形）；②「彩色玻璃上的图标换成剪影的那种，好像也没做出来效果」。
> 修复：去掉 `Modifier.shadow`（Android 对圆形 Outline 的 elevation 阴影走多边形近似）；
> 类型卡图标从 Material Filled 图标改为 **Canvas 自绘 7 个实心剪影**。

## §0 基线

- 起点 = `main` `91838bad`（part4 CI 回填后）。只推 `main`，未推 `rele`。

## §1 问题与根因

### ① 顶栏 3 个按钮变八边形

- part4 给 `GlassIconButton` 的 `Box` 加了 `.shadow(elevation = 2dp, shape = CircleShape)`。
- Android 的 RenderNode elevation 阴影对 `Oval` Outline 用**多边形近似**（ShadowTessellator），
  小圆半径下就是八边形 ⇒ 三个按钮外圈出现八边形灰环。
- 修复：删掉 `Modifier.shadow` 与 `glassButtonShadow()` / `GLASS_BUTTON_SHADOW_*`；
  保留 0.24/0.26 淡填充 + 0.8dp 细轮廓线（`border`，平滑圆）。
- 防回归：`GlassIconButtonRulesTest` 的 `玻璃按钮更透更细` 增加 `!s.contains(".shadow(")` 断言。

### ② 剪影图标没做出来

- part4 把类型卡图标换成 Material `Icons.Filled.*`，但 `Filled.Notes`（三条横线）/
  `Filled.CreditCard`（轮廓卡）/ `Filled.Language`（线条地球）本身就是线条风格，
  只有 `Person` / `Wifi` 等是真剪影 ⇒ 看起来「还是普通图标」。
- 修复：新增 `GlassTileGlyph`（`Canvas` 自绘，24 单位网格，`ink = onSurface`）：
  - 登录 = 钥匙（EvenOdd 圆环 + 斜杆 + 两齿）
  - 安全笔记 = 实心文档 + 3 条挖空横线
  - 银行卡 = 实心卡 + 挖空磁条
  - 身份信息 = 实心头像 + 半圆肩（`clipRect`）
  - SSH 密钥 = 实心终端提示符 `>_`
  - WiFi = 实心圆点 + 3 段实心弧（`drawArc` 225° 扫 90°）
  - 二维码 = 3 个定位角（EvenOdd 方环 + 实心点）+ 右下 3×3 点阵
- 几何量全部按「网格单位 × u」写成**命名参数**（detekt `MagicNumber` 放行 `ignoreNamedArgument`）。
- 已用 PIL 按同几何坐标离线渲染检查 7 个形状（`/tmp/glyph_sheet.png`，非入库）。
- 防回归：`AddActionSheetGlassToneTest` 的 `面板类型图标为Canvas自绘实心剪影` 断言含
  `GlassTileGlyph(`、不含 `Icons.Outlined`、不含 `Icons.Filled.CreditCard/Language`。

## §2 改动

| 文件 | 改了什么 |
|---|---|
| `ui/glass/GlassIconButton.kt` | 删 `Modifier.shadow` / `glassButtonShadow()` / `GLASS_BUTTON_SHADOW_*` / `import shadow` / `import Dp`；注释说明八边形根因 |
| `ui/shell/AddActionSheet.kt` | 删 `glassTileIcon` 与 6 个 Filled 图标 import；新增 `GlassTileGlyph` + `drawKeyGlyph` / `drawNoteGlyph` / `drawCardGlyph` / `drawIdentityGlyph` / `drawTerminalGlyph` / `drawWifiGlyph` / `drawQrGlyph` 等绘制函数（Canvas、EvenOdd 挖空）；`AddTypeTile` 玻璃分支改调 `GlassTileGlyph` |
| `test/.../GlassIconButtonRulesTest.kt` | `玻璃按钮更透更细`：`shadow(` 断言改为 `!".shadow("` |
| `test/.../AddActionSheetGlassToneTest.kt` | 剪影断言改为 `GlassTileGlyph` + 禁用 Filled 顶替 |

## §3 验证

- 本地 `./gradlew detekt :app:testFullDebugUnitTest --no-configuration-cache --no-daemon` **BUILD SUCCESSFUL**：
  **912 tests / 0 failures / 0 errors**。
- 静态门禁：`check_ui_hardcoded_text` OK、`check_production_safety` 通过、`check_md_links` 345 文件有效、
  `check_orphan_state` 0 问题；`check_orphan_strings` 仅既有 `passkey_*`。
- 提交 `b976b9e1` 代码、`90d81138` 文档回填（均已推 `origin main`）。
- CI（GitHub API `conclusion` 实证）：`Android CI (Debug)` run `50990428468` **success**
  （Lint/test diagnostics/debug build + Sandbox unit tests 两 job 均 success）、
  `AI docs consistency` run `50990475096` **success**。

## §4 备注

- 按钮现无外阴影（Android elevation 阴影必然八边形）；「细」靠 0.8dp `border` + 0.24/0.26 填充。
  若真机觉得太扁，可只调 `GLASS_BUTTON_EDGE_LIGHT/DARK`（线色）或 `GLASS_BUTTON_EDGE_WIDTH`。
- 剪影图标是 Canvas 自绘，若某个形状要改：只改对应 `drawXxxGlyph` 的坐标（网格单位 0..24）。
