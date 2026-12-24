# SESSION 2026-12-25 凌晨（四） · 装饰玻璃材质抽公共 + dev 包 CI 构建提速分析

> 用户（附 2 张截图）：「右上方按钮的材质能够复用项目中引用的液态玻璃材质和效果吗；
> 3 个点展开后的库状态部分的材质和按钮都可以复用已有的液态玻璃的效果吗。能够实现开销下降吗？
> release 版本的安装包需要进行加固吗？」→ 后续：「可以，不过玻璃的材质和效果需要和底栏的液态玻璃类似，
> 避免产生突兀感。另外 dev 包构建的速度也变慢了。」→「构建的时候能否使用 github 上已经有的缓存增量更新呢？
> 我这里指的构建是通过 github 上的构建，本地构建我有电脑…」

## 1. 现状（代码核对）

| 位置 | 现状 |
|---|---|
| 右上方 3 个圆钮（搜索 / 显示选项 / ⋮） | 已是 `GlassIconButton`，但其 `GlassButtonDisc` 是**纯自绘装饰**（淡填充 + 顶部柔光 + 0.8dp 描边），不走 `LiquidGlassLayer` / Haze（Kdoc 明写「不再经过 `LiquidGlassLayer`」） |
| ⋮ 展开后的库状态 + 3 颗按钮 | 面板本体走 `LiquidGlassSheet`（Haze Glass 真模糊）；内部分组 `GlassMenuGroup` 与按钮 `MenuActionCell(glass=true)` 是**另一套自绘**（半透明白 + 1dp 白 border） |
| ⇒ 问题 | 同一屏里三套玻璃配方并存（Haze 真玻璃 / 圆钮配方 A / 菜单配方 B），看着「不是一种材质」 |

## 2. 改动（提交 `ad0a9ad6`）

- 新增 `ui/glass/GlassDecoMaterial.kt`：
  - `Modifier.glassDecoDisc(discSize, sheenScale)`：圆盘 = 中性白 tint（浅 0.24 / 深 0.26）→ 顶部柔光（`verticalGradient` 到 72% 高度透明）→ 0.8dp 抗锯齿 rim。全部 `drawBehind` + `drawCircle`（避免 `border`/`shadow` 的八边形）。
  - `Modifier.glassDecoPill(shape, alphaScale)`：任意 `Shape` 版（`createOutline` + `drawOutline`），供菜单分组（`VaultixCorner.Panel`）与药丸按钮（`VaultixCorner.Pill`）。
  - 数值与 `GlassIconButton` 的 `GLASS_BUTTON_*` **逐项同值**（测试钉住）；参数口径与底栏 Haze 玻璃同源（中性白 tint、顶光、specular/edge），只是**不模糊**（小面积装饰，那只会多一次离屏模糊、没有视觉收益）。
- `GlassIconButton.kt`：`GlassButtonDisc` 改调 `glassDecoDisc`（删掉旧自绘 3 个颜色函数，保留被测试引用的常量）。
- `ItemsScreen.kt`：`GlassMenuGroup` → `glassDecoPill(shape = VaultixCorner.Panel, alphaScale = 分组透明度)`；`MenuActionCell(glass=true)` → `glassDecoPill(shape = VaultixCorner.Pill, alphaScale = 0.85)`（不再自 `border`）；清理不再用的 `MENU_GLASS_GROUP_BORDER` / `MENU_GLASS_CELL_*` 常量。
- 测试 `GlassIconButtonRulesTest`：断言改为「按钮委托 `glassDecoDisc`」+「公共材质的数值与 `GLASS_BUTTON_*` 同值」+「菜单必须用 `glassDecoPill`」。
- 验证：`:app:detekt`、`:app:testFullDebugUnitTest`、`:app:lintFullDebug`、静态门禁全绿。

## 3. dev/preview 包 CI 构建变慢的原因（实测数据，run 51681339076）

- 上一个 job `android-ci` 各步耗时：**Build Debug APK 349s（其中 `minifyFullReleaseWithR8` 196s）**、Run unit tests 101s、detekt 22s、lint（push 时被跳过）。
- ⇒ 变慢的根源 = 上一轮为把 preview 从 42MB 压到 7.5MB，把 dev 包从 `assembleFullDebug`（不混淆）改成了 `assembleFullRelease`（R8 + 资源收缩）；R8 全量类分析约 3 分钟，且 AGP 的 R8 任务**不进 build cache**。
- **GitHub 缓存已经在用**：`gradle/actions/setup-gradle@v6`（`cache-read-only: ${{ github.event_name == 'pull_request' }}`，push 时可读可写）+ `org.gradle.caching=true`。日志实证：
  - `Cache hit for: gradle-home-v2|…`、`gradle-build-cache-v2-…`、`gradle-dependencies-v2-…`；
  - build 日志里 136 处 `> Task … FROM-CACHE`（绝大多数非 R8 任务已命中）；
  - ⇒ 「用 GitHub 已有缓存做增量」是**现状已生效**；剩 196s 的 R8 是缓存盲区。
- 尝试过 `-Pandroid.enableR8.fullMode=false`（本地 537s → 272s，约 -50%），但该属性在 AGP 8 已不生效、且会降低正式包优化质量 ⇒ **不采纳**（全局开关会影响正式 release）。
- 可选低成本优化（未做，待用户拍板）：① `lint { checkReleaseBuilds = false }` 只对 preview 构建跳过 `lintVitalFullRelease`（注意：CI 的 lint 步骤只在 PR 跑、push 时跳过，关它会让 push 链彻底无 lint；不建议）；② 单测与 release build 是两套编译（debug 变体 vs release 变体），可拆成两个并行 job（需拆 job 与 artifact 依赖，改动面较大）。
EOF
echo ok

## 4. CI 实证

- `Android CI (Debug)` run `51687765086` **success**（07:38–07:46 GMT+8）；
- `preview` prerelease 更新为 `Vaultix-ad0a9ad.apk`（7.53 MB，target `ad0a9ad6`），同签名可覆盖安装。
