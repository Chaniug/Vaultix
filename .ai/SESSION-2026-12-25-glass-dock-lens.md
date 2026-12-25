# 2026-12-25 · 深色玻璃、底栏四层契约与局部放大镜

> 本章回答什么问题：深色玻璃配色怎么定稿、底栏为什么跨页变色/上下摆动、
> 局部放大镜怎么做到不裁切、不鬼畜、不卡顿、不撑高底栏。以当前代码为准。

## 1. 配色定稿（这章回答：最终选了哪套、常量在哪）

- **顶栏 3 圆钮「温和降亮」**：`GlassDecoMaterial.kt` 与 `GlassIconButton.kt` 深色常量同步
  `FILL .26→.11`、`RIM .20→.10`、`EDGE .16→.09`；浅色不动（单测要求两处逐项同值）。
- **「+」面板 B 版定稿**（iOS Liquid Glass 薄色相 + 边缘光）：`GlassTint.liquidThinTint` 保 H、
  S 提到 `0.58~0.78`、V=1.0；`AddActionSheet.kt` `GLASS_CARD_LIQUID_THIN=true` 开 `drawLiquidThinCard`
  （中性底 深 .08 / 浅 .84 + 薄色相 tint .24/.22、主卡 .30 + 顶光/镜面光斑 + 色相细边 .22 + 白色 rim）。
  改回 `false` 即切回 A 版（M3 fixed 分层，按色相锚点直定 S/V）。对照图
  `Docs/progress/dark-glass-color-options-2026-12-25.html` 末尾已标注最终定稿。
- **默认固定色板 A（冷净白 + 品牌蓝）**：关闭动态取色时 `VaultixBrandColor.kt` 浅色 surface
  从暖白 `#FDFCFB` 转冷中性 `#FAFBFD`、surface 阶梯同步调冷，primary 不动；深色同步调整。
  `VaultixBrandColorTest` 的 WCAG 与饱和度门禁保持全绿。
- **底栏按钮三态 A（三层渐进）**：未按图标 0.72 → 按动 12% 主色底 + 图标主色 → 选中 22% 主色底 + 图标主色；
  `DOCK_GLASS_PRESSED_ALPHA = 0.12f`。
- **官网地址**：`https://vaultix.valkjin.top`（GitHub homepage、中英文 README、站点 og 标签统一）。

## 2. 底栏跨页变色（这章回答：Haze 官方口径怎么修）

真机实测：密码页底栏均值 `228.5` vs 卡包页 `209.7`（差 18.8），卡包/设置页掉成灰板。

- 根因（Haze 2.1 官方文档 + 源码）：`rememberHazeGlassStyle` 的 `backgroundColor(Color.Transparent)`
  让底栏完全由捕获内容决定；官方明确内置 Glass 样式不随底下内容自适应明暗，`material3()` 用
  `containerColor` 定锚。
- 修法：`LiquidGlass.kt` 新增 `LIQUID_BASE_ALPHA_LIGHT=0.62 / DARK=0.55` + `liquidBaseColor(dark)`，
  Liquid 分支改 `backgroundColor(liquidBaseColor(dark))`；`ambientResponse` 收敛 `0.35/0.22 → 0.14/0.08`。
- 验证：四页均值变 `233.3 / 229.2 / 229.2 / 230.1`（最大差 4.1）。曾试「叠常驻采光」无效（被 Haze
  合成稀释），已撤回，**不要重试该路线**。
- 按动光圈补齐：`onPressPx` 移动期间持续 emit `Press(pos)`（Haze spring 平滑）、
  `LIQUID_INTERACTION_LIGHT_RADIUS=0.9f`、`animateGlassPress(refraction=1.28f, whitePoint=0.08f)`。

## 3. 底栏四层尺寸契约（这章回答：分层怎么划、尺寸归谁）

`VaultixBottomDock.kt` 顶部「四层尺寸契约」是唯一真源，改动前必读：

| 层 | 职责 | 尺寸归属 |
|---|---|---|
| **L0** 外层留白 `BoxWithConstraints` | 定位与留白 | 高度 = `DockBarHeight(60dp)` + 上下 padding，**恒定** |
| **L1** 胶囊本体 | `glassModifier`（squash/shadow）+ `LiquidGlassLayer`（Haze 采样/按压光晕） | 高 `DockBarHeight` |
| **L2** 行内容 | `DockRow`（5 等分槽 + 中央「+」玻璃珠） | 高 `DockBarHeight`，玻璃珠 `DOCK_BUBBLE_SIZE=52dp` |
| **L3** 独立透镜 | `DockLensOverlay` → `DockLens`，绘在 L1/L2 之后 | 78×56dp（常规槽）/ 72×72dp（中央「+」正圆），**绝不参与 L0/L1/L2 测量** |

⚠️ **踩过的坑**：L3 若直接挂 L0 `BoxWithConstraints`，72dp 正圆高于 `DockBarHeight(60dp)` 12dp，
跨槽切换尺寸会撑高整条底栏容器，真机表现为「按住左右拖动底栏上下摆动」（六帧像素实测上移 25px）。
修法：抽 `BoxScope.DockLensOverlay` 套 `Modifier.matchParentSize()` 隔离测量，六帧复测完全一致。

## 4. 局部放大镜（这章回答：怎么做到 iOS 26 held lens 的手感）

对齐 LiquidGlassBar / jk_bottom_navigation / iOS 26；Haze 2.1 无现成局部放大镜 API，自绘独立浮层。

- **出现条件**：按住 120ms 或水平位移 ≥8dp 且 `|dx| > |dy|`（水平主导）；快速单点不闪、斜向滑列表不误触。
- **位置**：只取原始指针归一化坐标，绝不走 `focusX` 的 spring（避免跨槽鬼畜与中央「+」idle 起跳）；
  在 `Modifier.offset { … }` 的 placement lambda 中读 `state.x`，配合 `derivedStateOf` 派生槽号 ⇒
  同槽内连续拖动**零重组**，只跨槽重组一次换图标/尺寸。
- **拖动期间**：不再逐帧写宿主 `focus` / emit Haze `Press`（否则每帧整条底栏重组 + Haze 重采样 ⇒ 卡顿）；
  只移动独立透镜。这是主流项目「动画值只在绘制/placement 阶段读、不触发重组」铁则的落地。
- **中央「+」双弧线**：透镜半透明叠在 52dp 正圆玻璃珠上，两层不同形状 rim 错位 ⇒ 放大后上下出现不明亮点。
  修法：中央槽改 `DOCK_LENS_ADD_SIZE=72dp` 正圆 + `drawRect(color = baseColor)` 不透明底先盖住底层玻璃珠 rim。
- **槽位映射**：`dockSlotTabIndex(slot)` 纯函数（slot 2 → null = 中央「+」）；旧实现把 slot 2 误算成
  `tabs[1]`，透镜显示验证码图标、松手误切验证码 Tab。拖到「+」松手走 `onAdd(selected)` 打开加号面板。
- **坐标口径**：`dockLensOffsetX(boxWidth, x)` 纯函数，只补一层 `Spacing.sm`（外层已扣 `Spacing.md`）；
  旧实现多补 `Spacing.md` ⇒ 靠边槽偏中心 12dp。
- **防竞态**：`pendingX` 与 `x` 分离（淡出未完再次按下不瞬移）、`settleJob` 每次开始/结束取消
  （180ms 内连续拖动不互相熄灭）、`awaitDockGesture` 按 `pointerId` 跟踪首指（多指不跳指）、
  `try/finally` 保证 `holdJob` 取消。

## 5. 相关提交与门禁

- `17f6b34d` 底栏稳定底色与按动光圈；`04522453` 冷净白色板 + 三态 + 透镜增强；
  `13b6d526` 回退整材质缩放（会在中央「+」玻璃珠旁露出错位光圈，**不要重接**）；
  `c16c6f6d` 重做独立透镜；`710d1cde` 修槽位映射/坐标/竞态；
  `6e1ec278` 正圆不透明底去双弧线 + 状态下沉零重组；`8fd6e932` 四层尺寸契约与测量隔离。
- 门禁：`LiquidGlassDockRulesTest` + `LiquidGlassTest` 钉住槽位映射、坐标、不透明底、placement lambda、
  `matchParentSize` 隔离、拖动期不写 focus；三关全绿（1001 例）。
