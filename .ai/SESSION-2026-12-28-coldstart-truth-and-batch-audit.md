# SESSION 2026-12-28 · 冷启动真凶实证、手测三场景复核与批次核销

> 本篇回答三个问题：① 昨天清单里说的「冷拉起 ~645ms 初始化段」到底是什么，还要不要瘦身？② 用户在 QQ / 小软件 / Edge 三组手测结果怎样，`et_code` 真相是什么？③ 批次 3、4、5 及后续哪些已做、哪些已作废、哪些才真的没做？

## 1. 冷启动 ~645ms 真相：Debug 包未混淆 dex 装载开销，非业务初始化问题

> 结论：`Application.onCreate` 里的后台钩子合计仅 1ms；正式版 Release 从 Zygote fork 到 Application 就绪总共只有 **14ms**。「延后补传 / WAL 监听 / 预开钩子」的冷拉起瘦身计划**正式作废**。

### 1.1 同机对测数据（HONOR BKQ-AN00，`am force-stop` 后冷启动 5 次取中位数）

| 阶段（均用 `SystemClock.elapsedRealtime` / `Process.getStartElapsedRealtime()` 精确计时） | Debug 包（44MB 未混淆） | Release 包（~8MB R8 + Baseline Profile） |
|---|---|---|
| `fork` → `Application.init`（Zygote 返回、dex 装载、类加载） | 388ms（手测填充冷进程为 476ms） | **7ms**（区间 5~14ms） |
| `init` → `onCreateStart`（`attachBaseContext` + ContentProviders） | 12ms | **3ms** |
| Hilt 字段注入（`super.onCreate()` 内） | 26ms（手测填充冷进程 35ms） | **4ms** |
| `Application.onCreate` 总耗时 | 28ms | **5ms** |
| **`fork` → `Application` 就绪总耗时** | **428ms**（手测填充冷进程 529ms） | **14ms**（区间 14~26ms） |
| `am start -W` `TotalTime` | 622ms | **105ms**（区间 95~163ms） |

- 合并后 Manifest 里的启动 Provider 只有 `FileProvider` 与 `androidx.startup.InitializationProvider`（`EmojiCompatInitializer`、`ProcessLifecycleInitializer`、`okhttp PlatformInitializer`、`ProfileInstallerInitializer`），实测共 3~12ms，无需裁剪。
- `androidx.work` 在代码中引用数为 0，Merged Manifest 中也无 `WorkManagerInitializer`。
- 冷填充端到端（手测 QQ 首拉 PID 26719）：`fork` 到首个响应组装完成 755ms（`Start proc` 到组装完成 802ms），其中 `fork→init` 占 476ms；`fillRequest` 业务组装首次 208ms（含 Never 恢复约 150ms 并行完成），热进程仅 10~61ms。

### 1.2 计时埋点保留说明

- `VaultixApplication` 保留一行 `Log.i("VaultixStartup", "appPhases ...")`（`Application` 属生产安全门禁允许裸 Log 的日志安装文件，且 release 也输出，便于未来复核）。
- `VaultixAutofillService` 的 `fillServiceOnCreate` / `fillRequestEnter` / `fillResponseReady` 计时走 `VaultixLog.d("VaultixStartup")`，仅 debug 输出，release 经 R8 裁剪零开销。

## 2. 用户三组手测日志复核（2026-12-28 21:50:31 ~ 21:51:58）

- **开头切默认库全过程可见**：`21:50:31.418` QQ 绑定冷拉起进程并自动恢复演示库（`accelSkipped=true costMs=35`）；`21:50:34.75` 用户从桌面打开 MainActivity（首帧 `+176ms`）；`21:50:38.544` 切库 `Opened totalMs=176ms`；`21:50:41.063` 回到 QQ 后 `active=https://bit.valkjin.top matched=5 datasets=5`（50ms）。第一次 QQ `matched=0` 仅因当时默认库还是 9 条数据的演示库。
- **三组填充与 Passkey 均正常**（用户也确认验证码、弹出条目、通行密钥均没问题）：

| 场景 | 字段与识别 | 结果与组装耗时 |
|---|---|---|
| QQ（切默认库后） | `USERNAME,PASSWORD` | `matched=5 datasets=5` / 50ms |
| 电影猎手（`kailinkdbt.chenplanemxd.fengshift5zr`） | 账号密码识别正常，第 3 框 `UNKNOWN` | `matched=1 datasets=1` / 42ms |
| Edge 账号密码（`github.com`） | `USERNAME,PASSWORD` | `matched=1 datasets=1` / 58~61ms |
| Edge OTP（`github.com`） | `OTP` / `targets=1` | 10ms，填充正常 |
| Edge Passkey | `CP GET resolve rpId=github.com matched=1` | `pk=1` 命中正常 |

- 后台预热与基线也在本次手测中自证健康：`21:50:33.990` 预开 219 条库 `accelSkipped=true costMs=388`；`21:50:35.783` `写回基线按远端版本对齐 ok=true`。

## 3. `et_code` 悬案定案与修复

- **推翻旧结论**：早前「目标 App 不暴露 resource-id（`id=-`）」只对应另一个页面；本次电影猎手登录页第 3 框探针明确为 `inputType=0x2(2) id=et_code signal=et_code`，无 `autofillHints`。
- **根因**：`HintClassifier.mapTextHeuristic` 把 `et_code` 归一化为 `etcode` 后不含 `OTP_TERMS` 里的 `"otp"`/`"verify"` 等子串，而裸加 `"code"` 会误伤邮编（`zip_code`/`postalCode`）和卡安全码（`security_code`）。
- **修法**：新增 `isStandaloneOtpCodeId`——按驼峰边界与分隔符切词，要求存在独立 `code` 词元，且不含 `postal/zip/card/cc/cvc/cvv/security/pin/invite/invitation/referral/promo/coupon/discount/redeem/area` 负面词元。
- **测试**：`HintClassifierTest` 补 2 组正反用例（`et_code`/`sms_code`/`authCode` 判 OTP；`zip_code`/`postalCode`/`security_code`/`cvvCode`/`area_code`/`invite_code`/`promo_code` 判 `UNKNOWN`），`parser.*` 测试与 `:app:detekt` 通过，装机包已装回手机（SHA-256 `a705667b…3c42`）。真机点验留给用户下次进电影猎手时顺手确认。

## 4. CI 源码门禁假红修复（`check_bitwarden_revision_baseline.py`）

- **根因**：12-27 为过 detekt 把 `flushPending` 抽出 `pushSingleOperation`，UPDATE 回写 `advanceLocalRevision` 随之移入子函数，CI 静态门禁只扫 `flushPending` 函数体导致远程两连红（运行期语义本身正确，`BitwardenSyncRevisionBaselineTest` 也一直通过）。
- **门禁升级**：改为同文件函数调用图 BFS（验证从 `flushPending` 可达主推送体）+ 主推送体直接 `OP_UPDATE` 块内含回写 + **所有** `advanceLocalRevision` 调用点的守卫判定（本函数直接守卫，或允许 1 跳的直接调用者在本层守卫；绝不越过无守卫调用者往高层乱找 `OP_UPDATE`）。
- **自测**：更新 ②③ 锚点，清理重复死函数，新增 ⑪「删掉 `flushPending` 对子函数的调度」与 ⑫「重推路径去掉 `OP_UPDATE` 守卫」两条变异。首轮自测抓出了递归爬太高导致 ⑫ 假绿的 bug，修正为最多 1 跳后 **13/13 全绿**。
- **全量自查**：CI 的 11 个 Python 源码契约门禁及各自 selftest 已在本地一次性全跑全绿；以后重构主流程函数前务必本地先跑这套脚本（CI 中它们跑在编译与单测之前）。

## 5. 批次核销清单（哪些已标「无需做 / 已作废」，哪些才真待做）

### 5.1 已标「完成，无需再做」

- 统一门锁与钥匙坯批次 1～6（含用户点名的批次 3、4、5 与后续批次 6）四篇施工卡：去掉「待真机手验 / 待 commit push」，改标已推送 main、已随 v0.15.6/v0.15.7 发布且真机验收。
- KDBX 本地优先同步合并批 1、2：更新为已随 v0.15.6 发布。
- 写回基线收敛、预热覆盖 Never、手动填充活跃库锁态、自动锁定 C1、紫罗兰色板与 7 处摘要卡、原地切库抽屉：全部完成并已推送。

### 5.2 已标「过期 / 已否决 / 已证伪，禁止或无需施工」

- 9 月旧「快速解锁房子化」总单 `quick-unlock-house-rework.md`（含批次 3、4、5 与批次 5.0 旧验收项）改为历史归档，5 篇 `house-rework-*-handoff.md` 全部加顶部禁止续作横幅——旧机制已被统一门锁取代。
- 统一门锁旧验收清单 §4：标明已完成覆盖；其中第 10 条「选从不任何情况都需过门锁」已被现行 Never 免密恢复 + 独立界面门禁取代，特别加注避免误判。
- 冷拉起瘦身里的「延后 Application 钩子」：被第 1 节 Release 实测证伪，作废。
- KDBX 合并 3A 子方案：已否决，永不施工（只留 3B）。
- 上传写路径省 `stat`：核查确认 `expectedVersion` 非空时已经不重复 `stat`，无需再做。
- 单独的全量闲时补盐大任务：写回已自刷盐、预热已覆盖 Never，不再单开抢 KDF 的后台扫描。

### 5.3 真正剩下的待办（已写入 `Docs/progress/next-steps.md`）

1. KDBX 合并批 3 的 **3B 三方合并**（唯一未做的合并大项，按 M1 引擎 → M2 双卡对比与 History → M3 CAS 回写三步走）。
2. KDBX 后台合并落盘（仍约 9~13s）与上传（仍约 5~6s）提速里的**写后读回分级异步核验**与 **WAL 自检轻量化**（保留自洽底线，不删 `sync` 三态分流 `stat`）。
3. 门面收尾两个网页动作：网页建一次 Wiki `Home` 首页后跑 `bash scripts/sync-wiki.sh`；仓库 Settings 上传 `Docs/assets/social-preview.png`。
