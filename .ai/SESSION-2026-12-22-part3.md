# SESSION 2026-12-22（part3）—— 加号面板玻璃卡改粉彩高级感 + 玻璃按钮改中性灰玻璃珠

> **一句话**：用户对 part2 的「+」面板彩色液态玻璃卡给了负面反馈（「彩色的玻璃，文案，图标，配色，
> 材质都不好看，没有高级感；按钮颜色也不好看」），并附手机相册的液态玻璃圆钮参考图。本轮按参考图
> 重做「+」面板玻璃卡的配色 / 材质 / 图标 / 文案，并把 `GlassIconButton` / `GlassFab` 从品牌蓝墨色
> 改为中性深灰玻璃圆钮。detekt + 909 单测 + 静态门禁全绿。

## §0 基线

- 起点 = `main` `b043100b`（part2 文档回填后）。只推 `main`，未推 `rele`。

## §1 参考图设计语言（用户手机相册）

- 面板卡片：**高明度低饱和粉彩**近乎均匀铺底，24dp 大圆角，只有顶部一层柔光 + 边缘极细内高光；
  不再有强竖渐变 / 粗描边 / 同色系染色剪影。
- 图标：线性 Outlined，比 Filled 轻。
- 主卡「+」：**白色圆形**钮 + 深色标题。
- 按钮：**中性灰白玻璃珠** + 中性深灰图标（不是品牌蓝）。

## §2 改动

| 文件 | 改了什么 |
|---|---|
| `ui/shell/AddActionSheet.kt` | ① 粉彩配色常量换成 9 个高明度低饱和色（淡紫蓝 / 薄荷 / 樱粉 / 淡紫 / 淡蓝 / 淡青 / 淡丁香 / 淡琥珀，`GLASS_TINT_HERO` 新增）；② `drawGlassCard` 重写：粉彩底（日 0.90 / 夜 0.58）+ 顶部白柔光 + 底部极淡压暗 + 1dp 细内高光（白→透明→淡白），`GlassCardTone` 由 9 字段精简为 5 字段；③ `GlassCard` 圆角 16dp → **24dp**（`GlassCardShape`）；④ 类型卡玻璃档图标换 `glassTileIcon()` Outlined 线性图标；⑤ 标签 15sp **Medium 无字距**（原 SemiBold + 0.15 字距）；⑥ 主卡「+」改 48dp 白色圆形钮（`CircleShape`）、标题 18sp、`contentPadding = Spacing.lg`；⑦ `glassGlyphPalette()` 去掉 `tint` 参数，剪影墨色跟随 `onSurface`；⑧ `SectionCaption` 改 `titleSmall Medium` 安静灰字、去字距 |
| `ui/glass/GlassTint.kt` | 新增 `GlassButtonInkLight = #222226` / `GlassButtonInkDark = #ECECEF`（中性灰按钮墨色；`GlassBubbleInk*` 底栏 AddButton 保留不动）；`nightGlassTint` 刻度调为 SAT_GAIN 1.6 / SAT_MIN 0.34 / VALUE_GAIN 0.50 / VALUE_MAX 0.46（适配低饱和粉彩） |
| `ui/glass/GlassIconButton.kt` | `glassButtonInk()` 改读 `GlassButtonInk*`；`glassButtonStyle()` 在 `liquidGlassStyle` 基础上把 fill alpha 调到 日 0.58 / 夜 0.46（浅色更实，才读得出是玻璃珠） |
| `res/values/strings.xml` | `dock_add_generate_password` 文案「生成密码（工具）」→「生成密码」 |
| `ui/shell/AddActionSheetGlassToneTest.kt`（新） | 2 条单测：7 个 `FormTypeChoice` 粉彩 V ≥ 0.88 且 S ≤ 0.22；按钮墨色 RGB 通道差 ≤ 0.06 |

- `AddActionSheetStyleTest` 三条规则未改、仍满足（非玻璃分支仍走 `ItemTypeColors`；玻璃档避开 `dark` 变量名与 `.copy(alpha)`）。
- `GlassIconButtonRulesTest` 未改、仍满足（48/56dp、`source = null`、回退裸按钮）。

## §3 验证

- 本地 `./gradlew detekt :app:testFullDebugUnitTest --no-configuration-cache --no-daemon` **BUILD SUCCESSFUL**：
  **909 tests / 0 failures / 0 errors**（原 907 + 新增 2）。
- 静态门禁：`check_ui_hardcoded_text` OK、`check_production_safety` 通过、`check_md_links` 343 文件有效、
  `check_orphan_state` 0 问题。
- 提交 `cfde06a9` 代码、`512de67e` 文档回填（均已推 `origin main`）。
- CI（GitHub API `conclusion` 实证）：`Android CI (Debug)` run `50983513899` **success**
  （Sandbox unit tests + Lint/test diagnostics/debug build 两 job 均 success）、
  `AI docs consistency` run `50983588968` **success**。

## §4 备注

- 观感只能由用户真机确认：本轮配色/材质是按参考图量化（HSV 阈值钉进单测），实机效果若仍偏
  「不够高级」或某张卡颜色想换，只改 `AddActionSheet.kt` 的 `GLASS_TINT_*` 常量与 `GLASS_*_TONE` 即可。
- 非玻璃档（设置里关掉液态玻璃）完全不变。
