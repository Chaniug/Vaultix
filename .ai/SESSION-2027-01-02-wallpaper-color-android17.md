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

## 5. 待用户拍板（本轮未擅自动工）

| 方案 | 做法 | 代价 / 限制 |
| --- | --- | --- |
| **A（推荐）** | 保持自动取色，并加「手动从相册选壁纸图取色」兜底：SAF 选图 → 读像素 HCT 提取主色 → 存为自定义 seed 覆盖；副标题显示「手动取色」并给重选入口 | 换壁纸后需手动点一下；无需任何存储权限，SAF 即可 |
| **B** | 申请 `MANAGE_EXTERNAL_STORAGE`（所有文件访问权限）以 `getDrawable()` 直读真实壁纸 | 密码管理器拿全盘文件访问，隐私成本极高、商店政策受限，**不推荐** |
| **C** | 接受 Android 13+ 系统边界，高版本动态取色明确标注「系统未提供壁纸色，回退系统主题色」 | 零新增权限/入口，但 Android 17 上「动态取色」不再跟壁纸走 |

## 6. 涉及文件

- `app/src/main/java/io/vaultix/vaultix/ui/theme/WallpaperColorSource.kt`：双屏取色、回调色优先、诊断日志、KDoc 更正（明确否决 `getDrawable` 主路径）。
- `app/src/test/java/io/vaultix/vaultix/ui/theme/WallpaperColorSourceTest.kt`（新）：`pickPrimary` 3 条单测。
