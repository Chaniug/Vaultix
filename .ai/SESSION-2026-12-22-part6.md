# SESSION 2026-12-22（part6）—— 顶栏玻璃按钮改 36dp 盘面 + 抗锯齿 drawCircle；类型卡改左对齐横排 + 图标盘 + 副标题

> **一句话**：用户 17:07 真机反馈「彩色玻璃上的图标和文案之类的样式还有其他的方案吗」
> + 「顶部 3 个按钮的液态玻璃感觉显得有点大了，一般的按钮边框没有这么大，参考 GitHub 优秀
> 液态玻璃设计标准」。本轮对照 Apple HIG（26+）/liquidglassdesign/Bitwarden 的规范重做顶栏
> 玻璃按钮，并给玻璃类型卡一套新的排版方案（左对齐横排 + 图标盘 + 副标题）。

## §0 基线

- 起点 = `main` `de9f7ea6`（part5 CI 回填后）。只推 `main`，未推 `rele`。

## §1 参考标准（调研结论）

| 来源 | 关键点 |
|---|---|
| Apple HIG Buttons / iOS 26 Liquid Glass | 最小触控 44×44pt；顶栏按钮视觉 36~40pt；玻璃 = 半透明填充 + 边缘光（rim）+ 镜面高光 + 阴影；圆角 = 直径/2；**玻璃面小于触控盒**，四周留透明空气 |
| liquidglassdesign.com 拆解 | 按钮六部分：透底填充、可选染色、边缘光、镜面高光、阴影、标签；「边缘光承担大部分工作」 |
| Bitwarden Android 顶栏（用户参考图） | 三个独立圆形玻璃钮，直径约 36~40dp、极细描边、几乎透底、周围留白 |
| Compose 实践 | `Modifier.shadow` / `Modifier.border(CircleShape)` 在小圆上都走多边形近似（八边形）→ 必须 `drawCircle` / `drawArc` 自绘 |

## §2 顶栏玻璃按钮（`ui/glass/GlassIconButton.kt`）

| 项 | 改前（part5） | 改后（part6） |
|---|---|---|
| 玻璃盘直径 | 48dp（= 触控盒） | **36dp**（触控盒仍 48dp，四周 6dp 透明空气） |
| 图标 | 24dp | **22dp**（盘/图标 ≈ 0.61，同 HIG 比例）；FAB 图标 26 → 24dp |
| 绘制方式 | `LiquidGlassLayer`（DockMaterial.Liquid 四层 sheen/内阴影/rim）+ `Modifier.border` | **`drawBehind` 直绘**：`drawCircle` 淡填充（日 0.24 / 夜 0.26）+ `drawCircle(Stroke)` 0.8dp 描边 + `drawArc` 顶部 120° 白色 rim（日 0.60 / 夜 0.48） |
| 八边形根因 | `border` / `shadow` 都会被多边形近似 | **彻底删掉 `border(`**（part4/5 两次「八边形」截图根因），只保留 `drawCircle` 抗锯齿圆 |
| FAB | 56dp 盘 | 不变（`buttonSize >= FAB_SIZE` 时盘 = 56dp） |

- 规则测试 `GlassIconButtonRulesTest` 更新：断言 `drawBehind` / `drawCircle(` / `drawArc(`、`!border(`、`!shadow(`、
  `GLASS_BUTTON_DISC = 36.dp`、`ICON_SIZE = 22.dp`、`FAB_ICON_SIZE = 24.dp`、rim sweep ≤ 180°。

## §3 玻璃类型卡新排版（`ui/shell/AddActionSheet.kt`）

- part5「上下居中堆叠」→ **左对齐横排**：
  - 左：32dp 圆形图标盘（白 45% 圆底）+ 22dp 实心剪影（`GlassTileGlyph` 不变）；
  - 右：13sp Medium 标题（上行）+ 11sp `onSurfaceVariant` 副标题（下行）；
  - 卡高 84 → **88dp**，内边距 `Spacing.sm`。
- 新增 7 条副标题文案（`strings.xml`）：网站与密码 / 隐私文字 / 卡号与磁条 / 个人资料 /
  私钥连接 / 家庭与企业 / 扫码与出示；`tileSubLabelRes(choice)` 映射。
- 非玻璃档（关掉液态玻璃）完全不变。

## §4 另一套可选的视觉方案（未实施，待用户选）

- **A（本轮已实施）**：左对齐横排 + 圆形图标盘 + 副标题 —— 信息更全，接近 iOS 26 控制中心小卡。
- **B**：圆角「方形」图标块（48dp 粉彩方块 + 白/实心剪影）+ 标题，无副标题 —— 更安静，卡片更方。
- **C**：保留居中堆叠，只把图标盘做成白 45% 圆底、标题 12sp 加粗 —— 改动最小。
- 若用户想换 B/C，只改 `AddTypeTile` 玻璃分支 + `GLASS_TILE_*` 常量即可。

## §5 验证

- 本地 `./gradlew detekt :app:testFullDebugUnitTest --no-configuration-cache --no-daemon` **BUILD SUCCESSFUL**：
  **912 tests / 0 failures / 0 errors**。
- 静态门禁：`check_ui_hardcoded_text` OK、`check_production_safety` 通过、`check_orphan_state` 0 问题、
  `check_orphan_strings` 无新增孤立（7 条新副标题均已引用）。
- 提交 `7138a08c` 代码、`464eb2a9` 文档回填（均已推 `origin main`）。
- CI（GitHub API `conclusion` 实证）：`Android CI (Debug)` run `51020059296` **success**
  （Lint/test diagnostics/debug build + Sandbox unit tests 两 job 均 success）、
  `AI docs consistency` run `51020144879` **success**。
- 离线 PIL 渲染对比 48dp / 36dp 盘面（`/tmp/button_preview.png`，非入库）：36dp 盘在 48dp 触控盒里四周
  留白、比例接近参考图。

## §6 备注

- `GlassIconButton` 现在不再依赖 `LiquidGlassLayer`：`LiquidGlassLayer` 的其它调用点（底栏 / 层 A）
  未动；`GlassIconButtonRulesTest` 的 `LiquidGlassLayer(` 断言已改为 drawBehind 断言。
- 若 36dp 仍偏大/偏小：改 `GLASS_BUTTON_DISC`；若想描边更淡：改 `GLASS_BUTTON_EDGE_LIGHT/DARK`。
- 图标盘的白底 `GLASS_TILE_ICON_PLATE_BG`（白 45%）在深色模式仍白 45% —— 深色卡是深色彩玻璃，
  白圆盘读作「亮一点的小圆」，如需更暗可后续跟着 `rememberGlassDarkTone()` 调低到 0.16。
