# SESSION 2026-12-31 · 动态取色改为壁纸直读 + WiFi 分享亮度收敛

## 1. 背景与根因

用户反馈两件事：

1. **蓝色壁纸下动态取色仍是黄色，点开动态取色「没反应」**。排查链路（`VaultixPreferences.dynamicColor` → `SettingsViewModel.setDynamicColor` → `AppearanceScreen` → `MainActivity` → `VaultixTheme`）确认源码无取反、无漏接；根因是**荣耀主题通过 `ThemeOverlay` 写 `Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES` 的 `system_palette` seed**，把系统 `system_accent1_*` 钉成主题黄。系统原生 `dynamicDarkColorScheme(context)` 只读这套 token，因此与壁纸解耦。
2. **WiFi 密码分享全屏页亮度太高**：`CodeFullscreenActivity` 对所有码类型统一 `screenBrightness = 0.95f`，WiFi 分享在暗处刺眼。

## 2. 方案（用户拍板 B）

### 2.1 壁纸直读取色

- 新增依赖 **`com.materialkolor:material-color-utilities:2.1.1`**（仅 `material-color-utilities`，**不引** `material-kolor` 聚合包 —— 后者传递 `org.jetbrains.compose.material3:1.7.3`，会重演 #239 的 Compose 版本硬绑定事故）。
- 新增 `ui/theme/WallpaperColorScheme.kt`：`wallpaperColorScheme(seedArgb, dark)` 用 `Hct.fromInt` + `SchemeTonalSpot` 按 M3 动态配色规范映射全部角色；error 家族沿用 `colorSchemeOf` 基底（不随壁纸漂移）。
- 新增 `ui/theme/WallpaperColorSource.kt`：
  - `currentSeed(context)` 读 `WallpaperManager.getWallpaperColors(FLAG_SYSTEM)`，回退 `FLAG_LOCK`，取 `primary/secondary/tertiary`；
  - `observeSeed(context)` 用 `OnColorsChangedListener` 监听换壁纸实时刷新；`distinctUntilChanged`；全程 `runCatching`，异常发射 `null`；
  - `rememberWallpaperSeed(enabled)` 统一给三处主题入口（MainActivity / StandaloneActivityTheme / MotionPreviewTheme）使用，关闭动态取色时不注册监听。
- `VaultixTheme` 新增 `wallpaperSeed: Int? = null`：动态取色开启且非空时用 `wallpaperColorScheme`，为空回退原有 `dynamicDarkColorScheme/Light`。**默认值 `false` 与三处一致保持不变**（#285 结论与单测继续有效）。
- 外观页：预览小样机在动态取色开启时读真实 `MaterialTheme.colorScheme`（原永远画固定色板，拨开关纹丝不动，造成「没反应」错觉）；主题色名称显示「动态取色」；副标题显示当前壁纸主色 `#RRGGBB` 或「已回退系统主题色」。副标题逻辑抽为 `dynamicColorSubtitle`（`DisplaySection` 圈复杂度触顶 detekt 14）。

### 2.2 WiFi 分享亮度

- `CodeFullscreenActivity`：`KIND_WIFI` 不再写 `screenBrightness = 0.95f`（完全跟随系统亮度），仅保留 `FLAG_SECURE` + `FLAG_KEEP_SCREEN_ON`；条码 / 二维码维持 0.95f。新增 `code_fullscreen_brightness_note_wifi` 文案。

## 3. 改动文件

- `gradle/libs.versions.toml`、`app/build.gradle.kts`（新增 material-color-utilities）
- `app/src/main/java/io/vaultix/vaultix/ui/theme/WallpaperColorScheme.kt`（新）
- `app/src/main/java/io/vaultix/vaultix/ui/theme/WallpaperColorSource.kt`（新）
- `app/src/main/java/io/vaultix/vaultix/ui/theme/Theme.kt`、`StandaloneActivityTheme.kt`
- `app/src/main/java/io/vaultix/vaultix/MainActivity.kt`、`ui/motionpreview/SharedViewBridge.kt`
- `app/src/main/java/io/vaultix/vaultix/ui/settings/AppearanceScreen.kt`、`AppearanceStyleHeroCard.kt`
- `app/src/main/java/io/vaultix/vaultix/ui/qr/CodeFullscreenActivity.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/io/vaultix/vaultix/ui/theme/WallpaperColorSchemeTest.kt`（新）、`ThemeDefaultRulesTest.kt`（+规则 5；规则 3 文案断言放宽到整文件）

## 4. 门禁

- 全项目 `detekt` 绿；
- `:app:testFullDebugUnitTest` 全量绿（含新增 `WallpaperColorSchemeTest` 4 条、`ThemeDefaultRulesTest` 规则 5）；
- `check_orphan_strings.py --gate`：112 / 基线 112 未超；`check_compile_smells.py --changed` OK；`check_orphan_state.py` 仅存量 `houseKeyReady`。

## 5. 待验证（真机）

- 换壁纸后动态取色立即跟随（无需重启）；关闭动态取色后恢复固定色板；
- 荣耀主题套用时，壁纸直读不再受主题黄影响；
- WiFi 全屏亮码页亮度 = 系统当前亮度（不强制拉高），条码页仍高亮。
