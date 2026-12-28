# 2026-12-28 晚 · 写回基线收敛、预热触发根因修复与手动填充锁态修复

> 本章回答什么问题：12-28 晚间在 v0.15.7（`af3b0358`）之后本地推进了哪几刀、根因证据是什么、
> 门禁与装机验证结果如何，以及自动锁定设置 UI 方案选型放在哪等用户拍板。

## 1. 信封盐取证结论（纠正 12-27 深夜的假设）

- 用户开启 16MB logcat 缓冲与视图检查后排查发现：系统 main 缓冲被 `SurfaceFlinger` / `SDM` 刷屏冲掉，只保留几分钟；
  `VaultixLog` 仅写 `Log.d`（`isDevBuild` 开启）不落文件，因此历史日志只能靠**设备端持续录制**抓现场。
- 设备端录制姿势（可靠、不受 ADB 连接中断影响）：
  `adb shell "(nohup logcat -v time > /sdcard/vx-live.log 2>&1 &)"`，结束后 `for p in $(pidof logcat); do kill $p; done` 再 `pull`。
- **本机 WAL 链路实测（valk.kdbx，218→219 条）**：新增 `103ms` 秒回 → 约 13s 后落脏缓存 → 4.4s 上传成功 →
  划后台冷启动 → 第一次切该库 `accelSkipped=true costMs=326 items=219`（未改时首切 `269ms`）。**本机写后信封盐刷新是健康的**。
- 用户补充 KDBX 未设默认库：冷启动恢复的是默认 Bitwarden（5ms），切 KDBX 前的 5~6s 是用户手动切换时间。
- **真正撞 5.9s Argon2 的来源**：外部/他端改了库换了 KDF 盐（或信封缺加速器）→ 拉取换缓存后信封里仍是旧盐 →
  首次切库物理上必须真算一次 Argon2；算完 `KdbxRoomUnlocker` 以 `refreshedEnvelope=true` 回填信封，第二次即命中加速器。
- 顺带抓到的 `et_code` 新事实：目标页面 6 个 `android.widget.EditText` 上报的 probe 全是
  `inputType=0x0 tag=- id=- viewHint=-` —— **resource-id 根本没暴露**。原「按 `et_code` 资源 id 补规则」方案无效，
  必须先抓该 App 的 AssistStructure 看其它可用信号，不要盲目加全局硬编码规则。

## 2. 本地 5 个独立 commit（基于 `af3b0358`，均未 push）

| commit | 内容 | 核心根因与改动 |
|---|---|---|
| `56dd30f3` | 解锁页移除门禁提示文案、折纸 V 60→76dp（外层 96dp）、指纹按钮间距 48→88dp | 已真机截图量化验收：按钮中心 0.619→0.638（≈下移 18dp）。**用户已拍板**前一轮要求的三处微调 |
| `9dbd96db` | 补齐写回基线收敛（`CachedKdbxFileSource`、`KdbxCloudSyncCoordinator`、`KdbxItemRepository`） | 根因双杀：① KV2 房间开库后不登记 `KdbxBaseStore` 基线；② WAL 落盘拿「事后会话指纹==基线」当 `baselineAligned`（改后恒 false），`recordBaselineOfCurrent` 从不执行，且本地落脏缓存本就不该推远端基线。修法：远端 eTag==缓存令牌且无 `pendingLocalEdits` 时回调干净字节做 `Kdbx.adoptBaselineIfMatches` 补建基线；`sync` `Uploaded` 且缓存清脏时同样推进基线（会话中途再改则内容不符自然不动）；删掉 `persistWalBatch` 错误残留 |
| `58e9ff87` | 预热改订房钥匙解锁流 + 前台切库让位（`KdbxRoomPreWarmer`、`KdbxKeyMaterial.unlock(..., isBackground)`、`VaultixApplication`） | **根因**：`preWarmer.schedule()` 只挂在 `reconcileRooms()`（仅 `UnlockViewModel` 成功回调调），Never 后台恢复/关门禁直进主界面时预热**从不触发**（真机 5~6s 窗口零 `VaultixKdbxWarm` 日志实锤）。修法：`KdbxRoomPreWarmer.startObservingHouseKey()` 订阅 `isUnlockedFlow` 变 true → 延迟 1.5s `schedule()`（内部 `running` 原子合并防重）；预热自带 `deriveFileAccelerator + sealRoom` 先补信封盐再开会话，开会话传 `isBackground=true` 在前台开库计数（`foregroundWaiters`）非零时先让路（最长 8s，前台结束立即继续）；`VaultixApplication.onCreate` 显式启动观察 |
| `93978c01` | 手动填充锁定判断改看活跃库（`ManualFillViewModel`） | 旧 `locked` 判「所有库都锁」而候选只取活跃库 → 活跃库锁着但其它库开着时既不提示解锁又是空白列表。改为 `activeId` 非空且不在 `unlockedIds` 即 `locked=true`（首帧 null 不误判），候选流同样只在 `vaultId in unlockedIds` 时发射（仍坚持「只取活跃库、不做跨库聚合防重复候选」纪律） |
| `f64c631a` | `Docs/progress/auto-lock-ui-options-2026-12-28.html` | 自动锁定 UI 四方案交互对比（现状对照 + A 网格归一 / B BottomSheet 摘要胶囊 / C 独立二级设置页），支持点选、四机同步切状态、深浅色切换 |

## 3. 门禁与测试（全部单跑）

- `detekt`：全项目绿（多次复跑均绿）。
- `data:kdbx` 全模块单测：绿（含新 `KdbxKeyMaterialForegroundPriorityTest`：前台未结束后台不读源，前台放行后后台继续）。
- `data:repository` 全模块单测：绿（含 `KdbxRoomPreWarmerTest` 新增 Never 恢复流触发预开用例、缓存源与协调器 6 条基线新用例）。
- `app:testFullDebugUnitTest` 全模块 **1017** 条：全绿（含新 `ManualFillViewModelTest` 4 条）。

## 4. 尚未做 / 下一步入口

1. **自动锁定 UI 拍板**：等用户在 HTML 里挑 A / B / C（或指定混搭，如「B 的 BottomSheet 容器 + A 的两列卡片」），拍板后再改 `SettingsComponents.kt` / `UnlockMethodScreen.kt`。
   硬约束：非从不即选即生效（若改为统一即选即生效需用户认可）、底部按钮不横跳、自定义不弹二级弹窗、`NeverViewGateCard` 不选 Never 不占位、开关仍接 `autoViewGateOnNever` 不碰 `AppViewGate` 触发语义。
2. **`et_code` / 目标 App 验证码识别**：先要包名与 AssistStructure（那 6 个框 id/inputType/hint 全空）。已知目标页面日志在 `12-28 19:01:45` 出现 6 个相邻 `EditText`（`a11yType=1`），`a11yType` 有值说明无障碍 class 映射存在，可从 `AccessibilityNodeInfo` 额外信号（`text` 长度、兄弟节点顺序、包名）入手。
3. **批 3（3B 三方合并 + 双卡对比 + History）**：本轮已把 `baselineKnown` 修活；Base 密文快照 `KdbxBaseSnapshotStore` 已有。下一步可进 M1（纯 `KdbxMerger` 在 `data/kdbx` + ≥25 单测，不碰 UI），规则红线见 `Docs/progress/kdbx-local-first-sync-merge-batches.md` §3（禁 `meta.deletedObjects`、`historyMaxItems` 0/1 保底至少 1 条未选版、412 不 force 强推 ≤2 次重合并）。
4. 用户本轮调试时**临时关掉了「从不」里的「进入 App 时仍需验证」开关**，后续提醒用户按需开回；测试新建的 KDBX 条目可删。
