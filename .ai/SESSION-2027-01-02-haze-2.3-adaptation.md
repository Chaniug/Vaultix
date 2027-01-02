# SESSION 2027-01-02 · 适配 haze 2.3.0（收口 Dependabot #52，顺带 #49）

> 本篇主题：**haze `2.1.0 → 2.3.0` + markdown-renderer `0.45.0 → 0.47.0` 的构建失败修复**。
> 提交 `ae695615`；Dependabot #52 / #49 将随版本包含而自动关闭。

## 1. #52 构建失败的真实根因（读 CI 注解，不猜）

`Lint, test diagnostics, and debug build → Build Debug APK (build gate)` 失败于
**`checkFullDebugAarMetadata`：10 issues**，全部是 `minCompileSdk` 不达标：

| 依赖 | 要求 | 项目当时 |
| --- | --- | --- |
| haze 2.3.0 全家（haze / haze-blur / haze-glass / haze-utils） | compileSdk **37.1** | 37.0 |
| markdown-renderer 0.47.0（2 件） | compileSdk **37.2** | 37.0 |
| androidx compose ui / ui-tooling / animation **1.13.0**（4 件） | compileSdk **37.1** | 37.0 |

Kotlin 编译不查 AAR metadata（所以 `compileFullDebugKotlin` 先"过"了），本地用
`:app:checkFullDebugAarMetadata` 10 秒复现了 CI 的失败 —— 比等 CI 快。

## 2. 为什么 compose 必须统一到 1.13.x（不能钉回）

`dependencyInsight` 实测：haze 2.3.0 与 markdown-renderer 0.47.0 **都**依赖
`org.jetbrains.compose.foundation:foundation:1.13.0`（Android 上转发 androidx 1.13.0）。
JetBrains 模块的 Gradle metadata 带 **原子组约束**（`By constraint: … atomic group`、
`prevents symbols duplication`），会把 `androidx.compose.*` 全家强制对齐 1.13.x。

⇒ 两条死路：钉回 1.11.4 触发 symbol duplication；「老 material3 alpha + 新 foundation」
正是 **#239 的 AbstractMethodError 真机闪退组合**。唯一干净解 = 统一升级：

- `composeBom 2026.06.01 → 2026.12.00`（foundation/ui/animation 1.13.1）
- `material3 1.5.0-alpha16 → 1.5.0 stable`（bom 2026.12.00 内置即 stable）
- ❌ 不用 material3 1.6.0-alpha03：其 POM 声明 foundation **1.14.0-alpha03**，会又顶一格

## 3. 落地改动（5 文件，+21 −6）

| 文件 | 改动 |
| --- | --- |
| `gradle/libs.versions.toml` | haze 2.3.0、markdownRenderer 0.47.0、composeBom 2026.12.00、material3 1.5.0；#239 注释块追加本轮决策（原子组机制 + 硬绑定升级前必查传递 compose 版本） |
| `build.gradle.kts` | 新增 `vaultixCompileSdkMinor = 2`，application / library 两处 `compileSdkMinor`（AGP 9.5 DSL；`compileSdk = 37.1` 这种小数写法不存在，compileSdk 是 Int） |
| `PasskeyCreateActivity.kt` / `ItemFormDialog.kt` / `TotpCodesScreen.kt` | **各加 1 行 import**：`androidx.compose.material3.ExposedDropdownMenu` |

`ExposedDropdownMenu` 的变化只有一处：alpha16 是 `ExposedDropdownMenuBoxScope` **成员函数**，
1.5.0 stable 改为**顶层扩展函数**（`javap` 确认 receiver 第一参数 + 名字 mangle
`ExposedDropdownMenu-kbRbctU`），**签名含 `expanded` 参数完全没变** ⇒ 只需补 import，
此前一度误删 `expanded` 参数后回滚。`menuAnchor(ExposedDropdownMenuAnchorType.…)` 无变化。

本地 SDK 补装 `platforms;android-37.2`（sdkmanager，CI 镜像已自带）。

## 4. 门禁

- `:app:checkFullDebugAarMetadata` ✅（CI 失败根因消除，10 → 0）
- `:app:compileFullDebugKotlin` ✅（17 错 → 0，仅 import 一行之差）
- `detekt` + `:app:testFullDebugUnitTest` + `:data:repository:testDebugUnitTest` ✅ 全绿
- 本地 `assembleFullDebug` 未跑完：沙箱 Gradle daemon 在 dex 合并阶段反复被 OOM 杀
  （3 次，与代码无关）；按约束 6 出包交 CI。**远端 build gate 是最终判据**。

## 5. 接力备注

- PR #52 / #49 应随本提交自动关闭（若没关，手动关）。
- **换壁纸取色等 UI 无回归风险**：本轮只动依赖版本与 3 行 import；但 material3
  alpha16 → 1.5.0 stable 横跨整个 alpha 线，**真机重点回归**：下拉框（ExposedDropdownMenu
  的 5 个调用点：PasskeyCreateActivity ×2、ItemFormDialog ×4、TotpCodesScreen ×2 中受影响
  页面）、TextField 形态、菜单/锚点行为。preview 包 CI 出包后装真机过一遍。
- 后续 haze 2.3.0 新能力（`ContinuousRoundedCornerShape`、`rimHighlight`、`edgeOutline`、
  12/12L fallback 渲染等）未启用，是玻璃链路的候选增强，未拍板不动工。
- ⚠️ 沙箱 Gradle daemon 在大任务（dex merge）阶段不稳定：先 `--stop`、限 workers、必要时
  换内存更大的时段再试；**不要**为了本地出包反复硬跑，CI 是最终判据（约束 6）。
