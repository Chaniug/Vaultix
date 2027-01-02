# SESSION 2027-01-02 · 动态取色 Android 12 可跟随 / Android 17 不跟随排查与加固

## 1. 用户反馈

- 拉取远端最新改动到本地：`68ee837f`（v0.20.0 已发布 Latest）。
- 反馈：外观页「动态取色」当前取壁纸颜色，但**一直取同一个颜色**，每天换壁纸也不变。
- 补充：**Android 12 可以跟随取色，Android 17 好像不行**。

## 2. 官方 API 事实（决定可行边界）

来源：[Android Developers · WallpaperManager](https://developer.android.com/reference/kotlin/android/app/WallpaperManager.html)、[AOSP frameworks/base javadoc 修订](https://android.googlesource.com/platform/frameworks/base/+/77a1d0820da6c23b66fb9270d868d79da118f425%5E1..77a1d0820da6c23b66fb9270d868d79da118f425/)。

| API | Android 12 (API 31/32) | Android 13 (33) | Android 14+（含 17） | 所需权限 |
| --- | --- | --- | --- | --- |
| `getDrawable()` / `peekDrawable()` | 可读真实壁纸（需 `READ_EXTERNAL_STORAGE`） | 只返回**默认系统壁纸**，个别版本抛 `SecurityException` | **必抛 `SecurityException`** | `MANAGE_EXTERNAL_STORAGE` 或 `READ_WALLPAPER_INTERNAL` |
| `getDrawable(int which)` / `getWallpaperFile(int)` | 不存在 / 受限 | 受限 | 仅特权应用可用 | 同上 |
| `getWallpaperColors(int which)` | 可用，系统从壁纸计算 | 可用（公开无权限要求） | 可用，但**颜色由系统计算并缓存**，ROM 可覆盖 | 无 |
| `getWallpaperId(int which)` | 每次设壁纸分配新 ID | 同 | 同（不受颜色缓存影响） | 无 |
| `addOnColorsChangedListener` | 换壁纸回调 | 同 | 同（回调是否触发取决于 ROM） | 无 |

**本 App `AndroidManifest.xml` 没有任何存储 / 壁纸读权限** ⇒ 任何版本都不能靠 `getDrawable()` 直读壁纸像素。Android 12 能跟随，靠的是当时系统 `WallpaperColors` 正常从新壁纸重算；Android 17 上荣耀 MagicOS 的 `WallpaperColors` 被主题/缓存钉成固定色时，第三方 App 没有公开途径拿到真实壁纸像素（荣耀 Android 侧也无对应开放 SDK；检索到的 `wallpaper.getColors` 属 HarmonyOS API，不适用于 Android 应用）。

> 结论：这不是 Vaultix 的取色分支写反，也不是漏接线；是 **Android 13+ 的壁纸像素隐私封锁 + 高版本 ROM 颜色缓存/主题覆盖** 共同造成的系统边界。此前曾考虑「`getDrawable()` 像素直读为主」，按官方 API 文档已**否决**（Android 14+ 必抛 `SecurityException`，反而引入无效路径）。

## 3. 本轮加固（已落代码，不改架构）

只做能排除 App 侧漏读、且能把真机根因暴露出来的加固：

1. `WallpaperColorSource.observeSeed`：`OnColorsChangedListener` 回调**优先使用回调携带的 `WallpaperColors`**，不再重新 IPC 查可能过期的缓存。
2. `readSnapshot`：主屏 `FLAG_SYSTEM` 与锁屏 `FLAG_LOCK` **两路都读**，主屏为空回退锁屏（纯函数 `pickPrimary` 单测钉住优先级）；覆盖「用户每天换的是锁屏壁纸」的场景。
3. 诊断日志：`VaultixLog.d("WallpaperColorSource")` 每次取色打印 `source`、主屏/锁屏 `getWallpaperId`、两路 `#RRGGBB` 与最终 seed。
4. 新增 `WallpaperColorSourceTest`（3 条）；`detekt` 与全量单测门禁绿。

## 4. 真机定位方法（先用加固包跑一次）

1. 装 preview dev 包，打开「设置 → 外观」，确认「动态取色」开启，记录副标题 `#RRGGBB`。
2. 换一张明显不同色的壁纸（主屏 + 锁屏都换），回到外观页看副标题是否变化。
3. 抓日志：`adb logcat -d -s WallpaperColorSource:D | tail -40`
4. 判据：
   - 若 `sysId` / `lockId` **变了**、但 `sys=` / `lock=` 仍是同一个 `#RRGGBB` ⇒ **系统 `WallpaperColors` 被钉死**，App 侧无法自动拿到新壁纸色，需拍板 §5；
   - 若 `sysId` 变了且 `sys=` 也变了、但界面没变色 ⇒ 仍是 App 侧链路问题，继续查 `VaultixTheme` / 组合重组；
   - 若 `sysId` 没变 ⇒ 换壁纸途径未更新系统壁纸（如仅换了主题锁屏杂志），需先确认系统壁纸确实已换。

## 5. 用户拍板 B：申请 `MANAGE_EXTERNAL_STORAGE` 直读真实壁纸像素（已落地）

用户在 A/B/C 中明确选择 **B**。落地要点：

1. **`AndroidManifest.xml`** 声明 `android.permission.MANAGE_EXTERNAL_STORAGE`，注释写明「仅读取当前壁纸取色，不扫描/上传/修改任何用户文件；默认不申请，由用户在外观页主动开启；敏感权限，Google Play 上架需声明用途并可能受政策限制」。
2. **`SystemSettingsIntents.openAllFilesAccessSettings`**：跳 `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`（带 `package:`），ROM 不支持时退 `ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION` / 应用信息页。
3. **`WallpaperColorSource`** 三档优先级：
   - 已授权 → `getDrawable(FLAG_SYSTEM → FLAG_LOCK)` 采样为最长边 128px 小 Bitmap → 官方 `WallpaperColors.fromBitmap` 提取主色（`sampleSize` 纯函数可单测）；
   - 未授权 + 回调 → 优先用回调携带的 `WallpaperColors`；
   - 其余 → 查询 `getWallpaperColors(FLAG_SYSTEM → FLAG_LOCK)`，仍无则 `null` 回退系统动态色。
   - `rememberAllFilesAccess()` 用 `LifecycleEventEffect(ON_RESUME)` 观察授权变化，作为 `rememberWallpaperSeed` 的组合 key：从系统设置页返回即重建取色流并重读，无需重启 App。
4. **外观页**动态取色行下新增「直读壁纸像素」行（仅动态取色开启且 Android 11+ 可见）：已授权显示勾选与真实取色说明，未授权显示权限用途说明并点击跳系统授权页。
5. **诊断日志** `WallpaperColorSource`：`source=pixel(...)` / `listener(...)` / `query`、`allFiles=true/false`、`sysId/lockId`、两路 `#RRGGBB`。

> 合规提醒：这是敏感权限。荣耀应用市场 / 自发布可走；若后续上 Google Play，需在 Data Safety 与权限声明中说明用途，且可能因政策被要求下放该权限（届时可切回 §5 原 A / C 方案）。

## 6. 真机验收清单（preview dev 包）

1. 装最新 preview 包 → 设置 → 外观 → 打开「动态取色」。
2. 点「直读壁纸像素」→ 系统「所有文件访问权限」页开启本应用授权 → 返回外观页。
3. 确认副标题主色立即变为真实壁纸色；日志出现 `source=pixel(FLAG_SYSTEM) allFiles=true`。
4. 换一张明显不同色的壁纸（主屏 + 锁屏各试一次）→ 回外观页，主色与界面强调色应立即跟随变化，**无需重启**。
5. `adb logcat -d -s WallpaperColorSource:D | tail -40` 核对 `sysId/lockId` 与 `source=pixel(...)`。
6. 撤销授权 → 回外观页应回退 `query`/`listener` 与系统主题色，不崩、不残留错误权限态。

## 6.1 真机反馈跟进（2027-01-02 上午，B 方案生效后）

真机确认 **Android 17 取色正常**。两件跟进，均已落地：

1. **「固定色 → 新取色」闪烁**：旧 `rememberWallpaperSeed` 用 `collectAsStateWithLifecycle(initialValue = null)`，flow 重建（开关切换 / 授权变化）后 State 先回 `null` ⇒ `VaultixTheme` 落到系统动态色一帧，下一协程帧才收到壁纸色。改为 `remember(key)` 初值**在组合期间同步现读** `currentSeed`（128px 采样 + `WallpaperColors.fromBitmap`，毫秒级），后续变化仍走 flow；开关切换与授权变化的**当帧**即为壁纸色，无中间帧。
2. **权限入口归属权限设置页（用户要求）**：外观页「直读壁纸像素」行移除；权限管理页新增「壁纸直读取色」行（`PermissionIds.WALLPAPER_PIXEL`，`optional = true`，Denied 不进顶部待办计数、不挡「一切就绪」，行尾「去设置」跳 `openAllFilesAccessSettings`）。外观页动态取色副标题在 Android 13+ 开启且未授权时显示 `setting_dynamic_color_need_grant`（指引「设置 → 权限管理」），此时系统色值可能被主题钉死不可信，故优先于色值显示；Android 12 未授权不受影响，正常显示色值。
   - `summarizePermissions` 签名改为按 `PermissionEntry` 计数（`optional` 的 Denied 不进 pending）；顶部待办药丸列表同步过滤 optional。
   - `PermissionStatusChecker` 新增函数式依赖 `hasAllFilesAccess`（生产实现 = `WallpaperColorSource.hasAllFilesAccess`）。

## 7. 门禁与涉及文件

- 门禁：全项目 `detekt` 绿；`:app:testFullDebugUnitTest` 全绿；孤儿串 112/112 未超；编译异味检查通过。
- `app/src/main/AndroidManifest.xml`：声明 `MANAGE_EXTERNAL_STORAGE`。
- `app/src/main/java/io/vaultix/vaultix/util/SystemSettingsIntents.kt`：新增 `openAllFilesAccessSettings`。
- `app/src/main/java/io/vaultix/vaultix/ui/theme/WallpaperColorSource.kt`：像素直读 + 三档优先级 + `rememberAllFilesAccess` + 权限态 key + **首值同步现读（修闪烁）**。
- `app/src/main/java/io/vaultix/vaultix/ui/permissions/PermissionEntry.kt`：`optional` 字段 + `WALLPAPER_PIXEL` id。
- `app/src/main/java/io/vaultix/vaultix/ui/permissions/PermissionStatusChecker.kt`：`hasAllFilesAccess` 依赖 + `wallpaperPixel()` 条目。
- `app/src/main/java/io/vaultix/vaultix/ui/permissions/PermissionSummary.kt`：`summarizePermissions(entries)`，optional 不进待办。
- `app/src/main/java/io/vaultix/vaultix/ui/permissions/PermissionsScreen.kt`：壁纸直读取色行（图标 / 跳转 / 待办过滤）。
- `app/src/main/java/io/vaultix/vaultix/ui/settings/AppearanceScreen.kt`：移除权限行；副标题四态（未授权指引去权限管理）。
- `app/src/main/res/values/strings.xml`：+3/-3 文案。
- 单测：`WallpaperColorSourceTest`（4 条）、`PermissionStatusCheckerTest`（+壁纸取色条目）、`PermissionSummaryLogicTest`（optional 口径）。
