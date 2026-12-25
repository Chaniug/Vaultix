# SESSION 2026-12-25 · 深色模式下玻璃发亮发灰（Haze 预设按系统外观选明暗，不认 App 主题）

> 用户反馈（附截图）：「深色模式下，这个文字，材质和配色有问题。」
> 截图：⋮ 菜单面板（库身份 + 回收站/文件夹管理 + 三连操作条）与底栏在深色下是**亮灰白**玻璃，
> 白字/灰字压不住（已同步 / OneDrive 路径 / 回收站 / 同步 / 锁定密码库 几乎看不清），
> 「切换密码库」主按钮仍是深蓝，反衬出其余玻璃偏白。

## 1. 根因（Haze 2.1.0 `haze-glass` 的 `GlassSystemAppearance`）

反编译 `haze-glass-2.1.0` + 官方文档确认：

- `GlassStyle.regular` / `GlassStyle.clear` 是**自适应预设**：解析时调
  `readPlatformGlassSystemAppearance`，读的是 **`Configuration.uiMode`（系统夜间模式）**，
  选 Light / Dark 两套响应（官方文档原话："follow the system appearance supplied by the
  Compose host … changing only MaterialTheme does not select a different built-in material
  response"；未知外观按 Light）。
- 本 App 的主题模式（设置 → 外观：跟随系统 / 浅色 / 深色 / 纯黑）只把 `darkTheme` 传给
  `VaultixTheme` 换 `MaterialTheme` 的 colorScheme，**从不改 `Configuration.uiMode`**
  （全仓 `setDefaultNightMode` / `updateConfiguration` 0 处）。
- ⇒ **App 手动选「深色」而系统还是浅色时**，Haze 拿的是 **Light 预设**：
  - `regular`：`whitePoint 0.55`（Dark 档 −0.22）、`chromaMultiplier 1.5`（Dark 1.1）、`contrast 0`（Dark 0.08）
  - `clear`：`whitePoint 0.17`（Dark −0.18）、`chromaMultiplier 1.05`（Dark 1.0）、`contrast 0.08`（Dark 0.12）
  近黑（纯黑）底上 `whitePoint 0.55` 把整块玻璃**整体提亮成灰白**，白字/图标对比度掉光。
  「跟随系统」时不会出现（两边一致），所以只在手动切深色时暴露。
- 本项目的 `rememberHazeGlassStyle` 只覆写了 `specularIntensity` / `edgeShadow` / `ambientResponse`，
  这三项没覆写 → 漂移。`LiquidGlassSheet`（菜单 /「+」面板）同样没覆写。

## 2. 修法

`LiquidGlass.kt` 新增 `internal fun GlassStyleScope.pinGlassToneToAppTheme(dark, material)`：
把 Haze 内置预设 Light / Dark 之间**有差异**的三个参数（`contrast` / `whitePoint` /
`chromaMultiplier`，数值照抄 2.1.0 `BuiltInGlassStyle` 两档 replay，常量表在文件内）
按 App 的 `dark` 写回。其余两档同值的参数（`contentNormalBlend` / `specularExponent` /
`fresnelExponent`）不动；`specularIntensity` / `edgeShadow` / `ambientResponse` 仍用本项目自己的配比。

调用点（`then { }` 最后写，后写覆盖前写 —— 官方文档确认）：
- `rememberHazeGlassStyle` 的 `Frosted`（regular）与 `Liquid`（clear）两个分支各调一次；
- `LiquidGlassSheet` 的 `hazeStyle` 调一次（`material = DockMaterial.Frosted`），
  并把 `darkTheme` 加进 `remember(style, shape, darkTheme)` 键。

「跟随系统」时结果与 Haze 自己选的那一档逐值相同（不改既有观感）；手动切深/浅色时也一致。

## 3. 测试与验证

- 新增 `LiquidGlassDockRulesTest` 规则 15「Haze玻璃明暗响应按App主题钉死_不认系统uiMode」：
  helper 三参数齐全 / 两材质都钉 / Regular 与 Clear 两档 whitePoint 常量钉死 /
  `rememberHazeGlassStyle` 两个分支各一处调用 / `LiquidGlassSheet` 也调 / remember 键带 `darkTheme`。
  同时把测试里的 `functionBody` 正则放宽到允许任意接收者前缀（`GlassStyleScope.` 等）。
- 本地：`:app:compileFullDebugKotlin` 成功；`:app:testFullDebugUnitTest`（全量）通过；`:app:detekt` 通过。
- CI：`Android CI (Debug)` run `51690551361` **success**；`preview` = `v0.15.2-dev-2636850` / `Vaultix-2636850.apk`（7.53 MB，同签名可覆盖安装）。
- 顺带修红：`check_no_fix_register.py` 的 D07 锚点仍指 `BuildConfig.DEBUG`，而 dev 包改动已把装配条件换成
  `isDevBuild`（`VaultixLog.install(enabled = isDevBuild)`）⇒ 更新登记表 D07 锚点 + 文案（release 仍为 false），
  文档门禁三项 + 自测恢复全绿（`AI docs consistency` run `51690701645` success，提交 `bcdf44a8`）。

## 4. 续（同一天）：用户补充了设置截图 —— 还开着「纯黑背景 + 动态取色 + 顶部模糊」

用户给的外观设置：主题模式=深色、动态取色=开、纯黑背景=开、液态玻璃=开、顶部模糊=开。

**第二个独立问题（纯黑背景）**：`applyPureBlack` 把 `surface` 压成 `Color.Black`
（`Theme.kt`），而 `LiquidGlassSheet`（⋮ 菜单 /「+」面板）以 `scheme.surface` 作为
`liquidGlassStyle` 的 `surface` ⇒ `fill = Black.copy(alpha = 0.80)`。纯黑页面上 80% 不透明的
纯黑玻璃 + 黑色 edgeShadow，就是「一块几乎全黑、只剩反光」的面板，与背景无层次。

修（`GlassSheet.kt`）：`val fillBase = if (scheme.surface == Color.Black) scheme.surfaceContainerHigh else scheme.surface`
—— 纯黑时换一档容器色（纯黑主题 `PureBlackContainerHigh = #1C1C1C`），非纯黑原样回落
`surface`（浅色 / 普通深色观感不变）。与顶栏 `topBarBackdropColor`（纯黑换近黑）同一思路。

底栏不受影响：它喂的是 `surfaceContainerHigh`（纯黑下 #1C1C1C），不是 `surface`。

测试：`LiquidGlassDockRulesTest` 规则 16（纯黑换容器色 + 非纯黑回落 surface）；
本地 `:app:testFullDebugUnitTest` 16/16 + 全量单测通过、`:app:detekt` 通过。

### 续的验证与产物

- 本地：`:app:compileFullDebugKotlin` / `:app:testFullDebugUnitTest`（全量）/ `:app:detekt` 通过；文档门禁 2 项通过。
- CI：`Android CI (Debug)` run `51693141943` **success**；`preview` 更新为 `Vaultix-0b21b10.apk`（7.53 MB，同签名）。
- 提交链：`73ef10ec`（纯黑面板填充）→ `0b21b106`（文档）。
