# 自动填充 Never 恢复、TOTP 回调、Passkey 修复与填充热路径提速 · 实施分篇（2026-12-27）

> 状态：已本地分 commit 提交（未 push、未碰 `rele`），并已装机验证。对应 commit：
> - `6924bf24`：`NeverAutoUnlockCoordinator`、`HouseKeyStore` 信封焚毁/复制/收编、`VaultixApplication` 启动接线、保存目标房钥匙开库（`SaveTargets` 等）。
> - `0e3cc8c7`：`AutofillRequestMerger`、`AutofillTotpCallbackActivity` / `Intents`、Passkey 三处修复、`FillAssistRepository` 非阻塞刷新与退避、主线程瘦身与图标 LRU。
> - 前一 commit `cc5b1906`：KDBX 加密 WAL、假冲突基线根治、KDF 单飞与房间预开（详 [.ai/SESSION-2026-12-27-kdbx-wal-and-fake-conflict.md](./SESSION-2026-12-27-kdbx-wal-and-fake-conflict.md)）。

## 1. 真机验收证据（只读 logcat，未发按键）

- 21:33:49 首次指纹解锁后，用户多次清后台（PID 从 `1070 → 6554 → 7759 → 9455` 变更）：
  - 21:35:58（PID 1070）、21:36:19（新进程 6554）、21:37:17（新进程 9455）在 QQ 均直接输出
    `fillResponse ... unlocked=1 candidates=214 matched=5 datasets=5`，不再弹指纹、不再掉 `JobCancellationException`。
- TOTP：21:38:05 GitHub 登录页直接 `matched=1 datasets=1`，点选后 `AutofillTotpCallbackActivity` 完成复制与单条 Dataset 回灌并销毁；
  21:38:07 跳到 OTP 单框页按设计 `otpOnly` 不响应（验证码已在剪贴板）。
- Passkey：21:38:14 `CP GET` 找到 GitHub 1 条凭据，UV 指纹后 `21:38:16.967 PK assertion ready` 签名成功（Passkey 每次 UV 是 FIDO 协议要求，非 Never 失效）。

## 2. 「偶尔第一次慢、第二次快」取证与根因

系统 `AutofillSession` 的 `1st UI ... shown in +Nms` 数据：

| 场景 | 代表时间 | 端到端耗时 |
| --- | --- | --- |
| 进程被强停后系统重拉冷进程 | 21:36:19 / 21:36:40 / 21:37:17 | 879ms / 917ms / 855ms |
| 进程存活复用 | 21:35:58 / 21:37:41 / 21:38:05 | 104ms / 115ms / 156ms |

- **主因（冷进程拉起）**：系统日志 `Force stopping io.vaultix.vaultix ... iAwareF[SystemManager]`（与 Edge 等同一毫秒批次强停，`last stopped by android`）。
  855ms 中：进程创建（`16.655`）到首行 `fillRequest`（`17.300`）占 **~645ms**（`Application`/Hilt 对象图/Room/Provider 初始化 + 主线程 `runBlocking` 偏好 preload + 主线程首次 `currentRules` 读 31KB JSON），
  全量解密匹配组装占 ~167ms，系统画 UI ~14ms。
- **次因（偶发串行联网）**：旧 `onFillRequest` 在 `buildResponse` 前 `await` `fillAssistRepository.refreshIfStale()`：每 6 小时过期或上次失败（失败不更新 `fetchedAtMillis`）时，
  默认 10s 超时的 OkHttp 同步拉 `github.com/bitwarden/map-the-web` manifest，成功后第二次即快。
- **排除项**：QQ 场景 `onInlineSuggestionsUnsupported()`，`INLINE_MIN_RESPONSE_MS`（500ms）未触发；图标只读 Coil 磁盘缓存，不走网络。
- **对照 Bitwarden 源码（`D:\Vaultix-refs\bitwarden-android`）**：
  - `BitwardenApplication.onCreate` 只做两项轻初始化；`FillAssistManagerImpl` 只在 `init` 订阅 `serverConfigStateFlow` 用 `ioScope.launch { sync() }` 异步刷新，填充路径从不调刷新；
  - `AutofillCipherProviderImpl` 先拿轻量列表过滤 URI，只对匹配上的少数条目 `getCipher` 解密详情；
  - Bitwarden 在国产 ROM 划后台仍快，既因电池/后台白名单减少 force-stop，也因被强停后的冷启动链路足够轻。当前手机未安装官方 Bitwarden（`pm list packages` 仅 `io.vaultix.vaultix`），无法同机对测。

## 3. 本轮已落地的热路径改动

- `FillAssistRepository`（改为 `@Singleton`）：`refreshIfStaleAsync(scope)` 非阻塞触发；OkHttp 连接 3s / 读 3s / 总调用 5s；
  失败持久化 `lastAttemptAtMs` 退避 15 分钟；时间戳独立存 `fill-assist-meta.properties`（`Properties`），不再每次反序列化 31KB `forms`；缓存写 `.tmp` + rename 原子替换；
  `warmUp()` 后台预热快照。
- `VaultixAutofillService`：`onCreate` 的 `preload` 放 `scope.launch`（Default）不再主线程 `runBlocking`；`AssistStructureParser.parse` 与 `currentRules()` 移入 `parseRequestStructure`（Default）；
  移除未再使用的 `clipboard` 注入字段；规则刷新仅调 `refreshIfStaleAsync(scope)`。
- `AutofillItemIcon`：新增纯 JVM `AutofillIconLruCache`（访问序 LRU，上限 64 张成品圆图），站点图标与字母头像分 key，防止首次未命中字母图盖住后到的站点图标。
- `AutofillTotpCallbackActivity`：先查 `autoCopyTotp` 再 `consume(ticket)`；`savedInstanceState != null` 防重建双跑。
- 顺带修复 `AutofillDatasets` 一处 lint `NewApi`（显式 `SDK_INT >= R` if 守卫）。

## 4. 门禁与装机记录

- `detekt`（含 `:app:detekt`）与 CI 自定义源码契约脚本（`check_autofill_main_thread.py`、`check_quark_autofill_compat.py`、`check_kdbx_write_integrity.py`、`check_production_safety.py` 等）全绿。
- 单测 9 模块共 2308 例：`app` 1005 / `data:repository` 398（`--rerun-tasks` 强制重跑确认）/ `data:kdbx` 298 / `core:crypto` 195 / `core:common` 194 / `data:bitwarden` 139 / `core:model` 26 / `domain` 17 全 0 失败；
  `core:datastore` 36 例中 3 例失败均为 Windows DataStore `.tmp` `renameTo` `IOException`（既有平台差异，干净 HEAD 同样复现）。
- `lintFullDebug` 在 CI 为 `continue-on-error: true`（非门禁阻断）；本地当前剩 1 条已提交代码中的 `UnlockScreen.kt:120` Compose `LocalContextGetResourceValueCall` 提示，留作后续清理。
- 装机：`2026-12-27 22:16:06` `adb install -r` 成功（未启动、未模拟点击），本地与设备 `base.apk` SHA-256 均为
  `3dd8fa232087c163ed23ce1bc35176af02693428e9ef2528a013d967ac0969fc`（44,569,965 B）。

## 5. 待办（未做，等拍板）

1. 真机复验本轮包后决定是否 push `main`（当前本地领先 `origin/main` 共 4 个 commit）。
2. autofill 冷拉起进程时延后非必要 `Application` 重后台任务（`resumePendingUploads` / WAL 全量监听 / 房间预开数秒或等前台再启），对标 Bitwarden 压缩那 ~645ms 冷启动前段。
3. 填充候选「先轻候选投影匹配、再只解匹配条目详情」与图标/房钥匙信封无锁快路径。
4. WAL 写盘 `fd.sync()`（物理断电焊死）、Bitwarden 409 自动刷新 `revisionDate` rebase 重推、`et_code` 验证码框识别、`ManualFillViewModel` 边缘空列表。
5. KDBX 批 3：三方合并引擎 + 3B 双卡对比 Sheet + `<History>` 后悔药（已拍板 UI 方案）。
