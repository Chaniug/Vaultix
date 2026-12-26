# 施工单 · 底栏透镜透明化（A′：挖洞 + 互补双行 + 折射 alpha，2026-12-26）

> 依据：`Docs/progress/dock-lens-transparency-options-2026-12-26.html`（用户 12-26 拍板「按建议做一份」）
> + 2026-12 三个最新项目源码实读（`jk_bottom_navigation 1.1.0` / `LiquidGlassBar` / `shayann07/liquidglass`）。
> 范围：**仅 L3 透镜绘制链路 + 配套的单测断言**；不动手势控制器、四层尺寸契约、glass 材质档位、Haze 链路、不碰 `rele`。

## 1. 目标与真因

真机基线（BKQ-AN00，Vaultix 0.15.4，`.workbuddy/live-2.png` / `live-3.png` / `live-5.png`）证实：滑动途经槽间时，透镜全程是**不透明白底圆片**，把底层文字与「+」玻璃珠盖住，图标文字按槽号整块硬切。

| 真因 | 位置 | 优秀项目怎么解 |
|---|---|---|
| `drawRect(color = baseColor)` 铺不透明 `surfaceContainerHigh` | `VaultixBottomDock.kt:1264` | 透镜区从底栏底色/边线中**挖洞**，只留随 hold 淡出的低 alpha tint（`LensTabBar.kt:478-490`）；或绘制层只画 `0.1→0.03 alpha`（`GlassBottomBar.kt` `onDrawSurface`） |
| 实底当初是为盖住中央「+」72dp 透镜叠 52dp 玻璃珠的双弧线 | `6e1ec278` + `LiquidGlassDockRulesTest:691` | 挖洞后底栏 rim 在透镜下不存在；再用 `bentBarEdge()` 画向内弯折的连续轮廓（`LensTabBar.kt:601-624`） |
| 按 `slot` 派生单个 tab 重绘 1.35× 图标文字 | `VaultixBottomDock.kt:1235-1238,1287-1315` | 同一行图标画两遍 + `ClipOp.Difference` 互补裁切，透镜内主色放大、透镜外常态色（`LensTabBar.kt:494-556`） |

## 2. 架构约束（动手前必读）

- 四层尺寸契约不变：L0 `BoxWithConstraints` / L1 `glassModifier + LiquidGlassLayer` / L2 `DockRow`（含中央 52dp 玻璃珠）/ L3 `DockLensOverlay(matchParentSize)`。**L3 绝不参与 L0/L1/L2 测量**。
- 主路径是 Haze 2.1 的 `.hazeGlass(...)`（`LiquidGlass.kt:767-779`），**不是**自研 `drawGlass`。`hazeGlass` 不支持对玻璃内部任意区域做 `clipPath(Difference)`，因此「挖洞」以底层 rim 抑制 + L3 透明光学层等价实现，详见 §3 Step 2。
- 零重组铁则不变：`state.x` 只在 `Modifier.offset { … }` placement lambda 与 `drawBehind` / `drawWithContent` 中读；拖动期间不写宿主 `focus`、不 emit Haze `Press`。
- `LiquidGlassDockRulesTest` 钉住「玻璃装饰沿 Outline（`drawOutline` + `shape.createOutline`）、不得 `drawRect`」——L3 新 rim 仍走 `drawOutline`；该门禁检索的是 `drawGlass` / `drawInsetShadow` / `drawOpticalBody` / `drawSurfaceSweep` 函数体，不含 `DockLens`，但沿用 `drawOutline` 口径保持一致。

## 3. 施工步骤

### Step 1 · L3 去实底，改透明光学层（`VaultixBottomDock.kt:1244-1284`）

1. 删除 `drawRect(color = baseColor)` 与当前 42%→30% 白渐变；新增 `hold` 强度（由 `alpha` 或 `visible` 派生的绘制期值，不引入新重组）。
2. 透镜填充改为随 hold 淡出的低 alpha tint（对齐 jk `pillColor = accent.copy(alpha = 0.22f)` 与 LiquidGlassBar `alpha = 1f - progress`）：
   - 常态：`scheme.primary.copy(alpha = 0.14f * alpha)` + `Color.White.copy(alpha = (if (dark) 0.06f else 0.10f) * alpha)`，沿 `shape.createOutline` 用 `drawOutline` 的填充形式或 `drawPath` 沿轮廓绘制（**不铺满不透明矩形**）；
   - 按住：填充整体随 `alpha` 淡出，透镜内容靠背景磨砂 + 折射 rim 立住。
3. 阴影 `8.dp` 在 `blurAvailable` 时降为 `0.dp`（jk 注释：「A shadow would show through the translucent fill」；半透明透镜下投影会穿帮），仅降级档保留轻阴影。
4. rim 改为细高光 + 橙/青棱镜 glint（对齐 jk `lensRim`，`LensTabBar.kt:627-660`）：1dp 垂直白渐变（上 0.85 / 中 0.12 / 下 0.45）+ 1.5dp sweep 渐变微光；全部沿用 `drawOutline` 沿轮廓绘制。
5. 背景透出由 Haze 已磨砂的 L1 提供：L3 不铺实底后，页面内容自然以「已模糊」形态透出，**不会**在底栏上挖出一块清晰洞（对齐 jk `lens_backdrop.dart:198-207`「先模糊再折射」的观感）。

### Step 2 · 中央「+」双弧线根治（替代实底遮蔽）

- 在 `AddButton`（`VaultixBottomDock.kt:790-887`）增加绘制期可读的 `lensCoveringAdd: State<Float>`（或 `rimSuppressed: Boolean`），由 `DockLensController` 在透镜覆盖中央槽时置位；当透镜处于加号槽时，把 52dp 玻璃珠的 `LiquidGlassLayer` 高光 / rim 强度淡到 0（只淡装饰，不改尺寸与测量）。
- L3 中央槽继续保持 `DOCK_LENS_ADD_SIZE = 72.dp` 正圆，与玻璃珠同心；此时底层不再有第二道 rim，L3 的细 rim 即唯一轮廓。
- 精修（可选，Step 1+2 真机通过后做）：参照 `bentBarEdge()` 在透镜上下沿画一条向内弯折的连续高光，让底栏轮廓在透镜处「被折射」而不是被切断。

### Step 3 · 互补双行裁切（图标跨透镜边缘不硬切）

1. 把 `DockLens` 内单槽图标文字抽成可复用 Composable `DockLensTabContent(tab, tint, scale)`；保留 `dockSlotTabIndex(slot)` 纯函数与 `dockLensOffsetX(...)` 坐标口径不变。
2. 将透镜矩形（以 `State<Rect>` 或绘制期 lambda，禁止组合期逐帧读）下传到 `DockRow`：常态图标行在绘制时用 `clipPath(lensCapsule, ClipOp.Difference)` 减掉透镜覆盖区。
3. L3 内绘一份覆盖全部 5 槽的完整图标行，位置与 `DockRow` 逐像素对齐，颜色用 `scheme.primary`，用 `clipPath(lensCapsule)` 裁切并按 `DOCK_LENS_CONTENT_SCALE` 以透镜中心为锚点放大；中央「+」槽同样处理。
4. 可选：两端加橙 / 青色散副本（alpha = `hold * 0.75`）与 `LensPhysics` 同口径；先不加，真机确认主体观感后再决定。

> 若 Step 3 在真机上出现图标对不齐或重组抖动，允许**先合入 Step 1+2 验透明感**，Step 3 单独跟进；但不得回退到 `drawRect(color = baseColor)` 实底。

## 4. 单测与门禁

| 文件 | 改动 |
|---|---|
| `app/src/test/.../LiquidGlassDockRulesTest.kt:691` | 断言 `放大镜中央加号槽正圆且不透明底遮蔽底层玻璃珠` 改名为「正圆且无实底、中央槽底层 rim 抑制」；删 `dock.contains("drawRect(color = baseColor)")`，改为断言「无 `drawRect(color = baseColor)`」+「底层玻璃珠 rim 抑制钩子存在」+ 保留 `DOCK_LENS_ADD_SIZE = 72.dp` / `isAddSlot` / 纯函数 / placement lambda / `matchParentSize` / 拖动期不写 focus 全部原断言 |
| `app/src/test/.../LiquidGlassTest.kt` | 如新增纯函数（如透镜 tint alpha）补 1~2 例边界单测；无新函数则不改 |

- 三关**分开单跑**：`./gradlew.bat detekt` → `:app:compileFullDebugKotlin` → `:app:testFullDebugUnitTest`（含改后断言，应 ≥1001 例）。
- 静态门禁（生产安全 / 孤儿字符串 / UI 硬编码 / 文档链接）。
- `./gradlew.bat assembleFullDebug` 出包，装机后**比 SHA-256 核证**再验收。
- 注意：`ItemsScreen` 贴着 `LongMethod ≤150`，本单不改它；`VaultixBottomDock.kt` 若新增函数过多，注意 detekt `LongMethod` / `LongParameterList ≤8`。

## 5. 真机验收（与基线逐帧对照）

- 设备：`BKQ-AN00`，无线调试 `192.168.1.113:46673`（端口会轮换，先用 `adb mdns services` 取当前值，每条 bash 自带 `kill-server; start-server`）。
- 固定复现路径（与 17:21 基线完全一致）：`uiautomator dump` → `pull` 到本地（两边都加 `MSYS_NO_PATHCONV=1`）解析坐标；设备端并发 `input swipe 182 2585 851 2585 3000` + 连续 `screencap -p`，拉回本地比对 `live-2/3/5.png`。
- 验收点：
  1. 透镜内背景（深色面板 / 卡片文字 / 日期）**透出**且为磨砂态，不再是实白圆片；
  2. 中央「+」槽与过渡区**无双弧线、无上下亮点**；
  3. 透镜扫过两槽之间时图标按透镜边缘裁切（半主色半常态），不再整块跳变；
  4. 浅色 / 深色 / 磨砂档各走一遍；快速单点不闪透镜、斜滑列表不误触、拖动不卡顿（拖动期间零重组）。

## 6. 交付边界

- 不改 `VERSION`、不推 `rele`、不合并 `main`；施工完成附真机前后对照帧与三关结果，由用户确认后再决定是否提交。
