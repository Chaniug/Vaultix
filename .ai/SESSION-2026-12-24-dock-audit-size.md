# SESSION 2026-12-24 夜 · 底栏椭圆外观复审 + preview(dev) 包体积 42MB→7.9MB

> 用户：「其他的问题都解决了。底栏的椭圆，外观之类的参数都配置好了吗，查看一下是否有遗漏的。
> 另外 dev 版本的 app 体积涨到了 40mb，看看还有什么优化的部分能够减少 app 体积什么的」(+ 深色 OLED 底栏截图)

## 1. 底栏椭圆外观参数复审

### 1.1 已配置的参数清单（复审通过，逐项列）

| 项 | 值 |
|---|---|
| 胶囊高度 | `DockBarHeight = 60dp`；外层 Box 留白 `start/end = 16dp (Spacing.lg)`、`top = 6dp (UiSize.TightGap)`、`bottom = 20dp (UiSize.SecondaryIcon)` |
| 胶囊形状 | `VaultixCorner.Pill = RoundedCornerShape(percent = 50)`（与 Haze `shape(cornerShape)` 同源，本轮才真正传进去，见 §1.2） |
| 外层阴影 | `glassStyle.shadowElevation`：浅色 8dp / 深色 2dp（#283），`.shadow(elevation, Pill)` 在 `clip` 之前 |
| Haze 液态档 | 折射 0.62 / 高度 0.28 / 位移 38dp / 细节 0.40 / 模糊 7dp / 深度 0.80；tint 白 0.14(浅)/0.10(深)；specular 0.58/0.42；edgeShadow 0.12/0.24；ambient 0.35/0.22；chroma 0.14/0.12；`lightPosition(BiasAlignment(0, -0.6))` 顶光；按压缩放 `refractionMultiplier 1.08` / `whitePointDelta 0.04` / `lightingIntensity 1.0` |
| Haze 磨砂档 | `GlassStyle.regular` + `backgroundColor(style.fill)` 0.74/0.80；specular 0.45/0.38；edgeShadow 0.12/0.20；ambient 0.15/0.08 |
| 交互 | `interactionLightRadiusFraction 0.7`；位置动画 `spring(damping 1.0, StiffnessMedium)` |
| 选中药丸 | `SlidingGlassPill` 高 48dp、`DOCK_PILL_INSET 4dp`、宽 = slot−8dp、滑动 `spring(0.58, 420)`；填充 primary 0.26/0.18（top sheen 0.18/0.52），**无 rim 描边**（上轮去掉了双层圈） |
| 「+」玻璃珠 | 52×52dp `CircleShape`，图标 26dp；墨色 `GlassBubbleInkLight #3B5BC4` / `Dark #A9C0FF`；按压 spring 1.08 |
| Tab 按压/动效 | `DOCK_PRESS_SCALE 1.06`；图标 one-shot 1.12→1.0；选中落位 `SELECT_POP_START 0.86`；胶囊果冻 `squash X 1.014 / Y 0.962`、`DockJellySpring(0.45, 620)`；按压亮 120ms / 灭 360ms |
| 降级 | `shouldApplyBlur=false` → `Surface(surface, tonalElevation 3dp, shadowElevation 6dp)` 实色（API<31） |

### 1.2 复审发现并修掉的两处「遗漏」

1. **Haze `GlassStyle` 的 `shape` 被硬编码**（`ui/glass/LiquidGlass.kt`）：
   `rememberHazeGlassStyle` 内部写死 `shape(RoundedCornerShape(percent = 50))`，忽略 `LiquidGlassLayer(shape=…)`。
   胶囊（Pill）碰巧等价；`AddButton` 的 `CircleShape` 因 52×52 方形也等价 —— 但换形状就会不一致。
   ⇒ 改为 `rememberHazeGlassStyle(material, style, cornerShape)`，由 `LiquidGlassLayer` 把 `shape as? RoundedCornerShape ?: Pill` 传进去，`remember` key 含 shape。
2. **Haze 按压位置用了 0..1 归一化坐标**（`VaultixBottomDock.kt`）：
   `dockInteractionSource.tryEmit(PressInteraction.Press(Offset(x, y)))` 里的 x/y 是 0..1 分数；
   而 Haze `GlassInteractionController` 把 `PressInteraction.pressPosition` 当**像素**再 `clampTo(size)` ⇒
   高光会钉在节点左上角（0..1px）而非跟手（raw pointer 在场时被 `rawPosition` 盖住才不明显，是靠运气）。
   ⇒ `DockRow` 新增 `onPressPx: (Offset?) -> Unit`（`down.position` / `change.position` 原始像素；松手 null），
   Liquid 分支用它驱动 `PressInteraction.Press/Release`；自绘 `GlassPress` 仍用 0..1 归一化（不变）。

### 1.3 复审发现但**未动**的遗留（记录留待后续）

- 旧自研玻璃管线在 Haze 迁移后已成回退路径：`MainShellScreen` 仍 `rememberLiquidGlassSource()` +
  `LocalLiquidGlassSource provides` / `GlassOverlayHost`、`VaultixBottomDock(glassSource=…)`，
  但 `LiquidGlassLayer`/`LiquidGlassSheet` 的 Haze 分支不消费 `source`（仅 `blur=false` 或 `hazeState==null` 的回退用）。
  当前**不会有**实际录源（`liquidGlassSource` modifier 已无页面调用），所以零帧开销，只余代码/内存对象。
- `LiquidGlassLayer(press=…)` 在 Haze 路径不消费（按压缩放改由 `interactionSource` 驱动）。
- 少量过时注释（如 `DOCK_PRESS_SCALE` 注释写 1.04 实际 1.06、`DockSlideSpring` 注释还提「白 rim」）——仅注释，不影响行为。

## 2. dev/preview 包体积 42MB → 7.9MB

### 2.1 体积构成（本地对下载/构建产物实测）

| 包 | 总大小 | dex（压缩） | 说明 |
|---|---|---|---|
| preview（`assembleFullDebug`，`isMinifyEnabled=false`） | **41.98 MB** | 35.1 MB（原始 104.8 MB，多 dex） | 未混淆 / 未裁剪：`material-icons-extended`、debug tooling、所有库全量进 dex |
| stable v0.15.2（`assembleFullRelease`） | 7.86 MB | 5.27 MB（原始 10.7 MB，单 dex） | R8 + `shrinkResources` |

⇒ 40MB 不是「App 变大了」，是 preview 一直打的是 **未混淆 debug 包**。

### 2.2 做法：preview 改走 release 优化档 + `PREVIEW_BUILD` 保底 dev 能力

- `app/build.gradle.kts`：`defaultConfig` 新增
  `buildConfigField("boolean", "PREVIEW_BUILD", providers.gradleProperty("vaultixPreview").orNull == "true")`。
- 新增 `app/.../DevBuild.kt`：`internal val isDevBuild = BuildConfig.DEBUG || BuildConfig.PREVIEW_BUILD`（两者都是编译期常量，
  正式包折叠为 false，R8 照旧裁掉整块）。三处原 `BuildConfig.DEBUG` 改判 `isDevBuild`：
  - `VaultixApplication.onCreate`：`VaultixLog.install(enabled = isDevBuild)`
  - `SettingsScreen`：渠道标识文案（预览版/正式版）
  - `SettingsScreen`：`DeveloperRows`（日志 / 解除锁屏的开发者行）是否显示
- `.github/workflows/ci-debug.yml`：
  - `./gradlew :app:assembleFullDebug` → `:app:assembleFullRelease -PversionName=…dev-sha -PvaultixPreview=true`
  - 产物路径 `apk/*/debug` → `apk/*/release`（List / Upload / Publish 三处）+ 正文「构建」行改成
    `release（R8 混淆 + 资源收缩，与正式版同一优化档）`。
  - `:app:lintFullDebug` 与 `testFullDebugUnitTest` 等门禁仍在 debug 变体上跑（不动）。
- `.ai/tools/check_production_safety.py`：门面装配白名单原来只认 `VaultixLog.install(enabled = BuildConfig.DEBUG)`，
  新增接受 `... = isDevBuild`（注释写明两者都是编译期常量、正式包折叠为 false）；`selftest_production_safety.py` 加 ①b 场景。
- 新单测：`LiquidGlassDockRulesTest` 规则 14 —— Haze 样式必须用传入的 `cornerShape`、不得再写死 percent=50；
  按压位置必须走 `onPressPx` 像素。

### 2.3 结果

- 本地 `assembleFullRelease -PvaultixPreview=true` → **7.5 MB**（unsigned）。
- CI run **`51624058606`** success；preview 资产 **`Vaultix-b255d4f.apk` 7,877,582 字节（7.51 MiB）**
  （原 `Vaultix-8adb8ed.apk` 41,982,927 字节），target `b255d4f7`；正文「构建」行已如实写 release 优化档。
- 其它验证：`detekt`、`:app:testFullDebugUnitTest`（含新规则 14）、`check_production_safety` + 自测、
  `check_release_assets` / `check_release_naming` / `check_ui_hardcoded_text` / `check_md_links` / `check_issues_index` 全绿。

## 3. 还能继续抠的地方（本轮没做）

- release 包 7.86MB 里 dex 5.3MB：大头是 MSAL (`com/microsoft` 797 类) + Nimbus JOSE (`com/nimbusds` 544 类，OneDrive 鉴权带进来)，
  与 `androidx.camera` / `haze` / `markdown` 等；要再降只能砍功能或换库（不建议）。
- `resources.arsc` 1.3MB：aapt2 dump 看没有 locale 变体（shrinkResources 已裁）；进一步要按 density 拆分（AAB 才能做）。
- `lib/arm64-v8a` 仅 0.3MB（argon2 等），可忽略。
- 想再小可以走 `./gradlew :app:bundleFullRelease`（AAB，再省 1-2MB），但预览直装用 APK 更省事。
