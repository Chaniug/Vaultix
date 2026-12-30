# SESSION 2026-12-29 · v0.17.0 正式版发布

> 回答什么问题：v0.17.0 发了什么、走哪条链路发的、真机内存实测结论如何、用户如何安装与剩余待办是什么。

## 一、v0.17.0 发布事实（已核验）

- **正式版 Latest**：`Vaultix v0.17.0`，tag `v0.17.0` → 提交 `3bf6642ed470e8da34ca1aa64024f6c0472c9ca4`（`rele` 分支合并提交），`draft=false`、`prerelease=false`。
- **发布链路（严格远端 PR，不本地合 `rele`）**：
  1. `VERSION` bump 至 `0.17.0` + 手写说明 `Docs/release-notes/v0.17.0.md`（提交 `9792900e`）推 `main`；代码基线 `f3ef4946` 的 `Android CI`（run `52539716440`）已全绿。
  2. GitHub 远端创建并合并 PR #44（`main → rele`，merge commit `3bf6642e`）。
  3. `rele` push 触发 `Android Stable Release`（run `52543769630`），**10m01s 一次全绿**（固定密钥 store/key 密码验证通过、R8 构建、attestation 来源证明、发布 Latest、旧 Release 清理全部 ✓）。
- **正式产物**：`Vaultix-v0.17.0.apk` **7,988,226 B**（约 7.62 MB）+ `checksums-sha256.txt`；流水线记录 APK SHA-256 `acd7f11ab45d1d275e3d8461066619e95f950272b5b807f4768c05b2f768f212`。
- **签名一致性**：流水线实测打印签名证书 SHA-256 为 `7e6c8c073d0c1a3b8fd8acf6e5d070acd73fdaf2986ca717de27183f395c1fd8`（`CN=Vaultix, O=Vaultix`），与 v0.16.0 完全一致；本地同代码 Release 包证书指纹亦一致，字节数同为 7,988,226 B。
- **下载与装机**：发布页 <https://github.com/Chaniug/Vaultix/releases/tag/v0.17.0>（App 内「设置 → 检查更新」亦可获取）。**用户明确「我自己去下载即可」，AI 未代下载官方包、未代装官方包。**
  - 注意：发版前为验证 Release 内存，曾把**本地同代码、同正式签名、同 versionCode 17000** 的 Release 包 `adb install -r` 装到手机上（数据保留）。用户若自行下载 GitHub 官方包直接覆盖即可（同签名、同 versionCode，数据与解锁态保留）。

## 二、真机 Release 内存与冷启动实测（同机，含全部本版优化）

- **测试条件**：默认库为 OneDrive KDBX（`valk.kdbx`），`vault_timeout=-2`（从不锁定），查看门禁关，默认填充为 Vaultix，挂着荣耀手机管家后台修剪。
- **冷启动（`force-stop` 后重开，模拟进程被回收）**：约 **0.5 秒**直达密码列表（`12315.cn` 等条目在屏），**零解锁页闪现、零「还没有保存的密码」假空态**。
- **内存**：前台列表 `TOTAL PSS` 118.4 MB（Java Heap PSS 12.1 MB、Graphics 33.8 MB、Private Other 15.2 MB）；按 Home 退后台 2.2 秒 `TOTAL PSS` 降至 **80.4 MB**（SwapPss 79 KB、Java Heap 9.6 MB、Graphics 0.96 MB）；后台 **90 秒 91/91 样本全程存活**，冻结后 RSS 约 205.4 MB、VmSwap 约 48.4 MB。
- **对照**：同机官方 Bitwarden GitHub Release 前台稳态 PSS 约 96.7 MB（首开 186.5 MB），后台 10 分钟 RSS 约 209 MB、VmSwap 约 44 MB。此前用户看到的「200 多 MB」系手机误装本地 **Debug 包**（109.6 MB 未压缩多 DEX 产生约 106 MB 匿名脏页）及 RSS 统计口径所致，正式 Release 无此问题。

## 三、本版相对 v0.16.0 的主要内容（详见 `Docs/release-notes/v0.17.0.md`）

1. **D1 密码库管理页**（`80b33d44`）：原生库行平铺进上方 `SummaryHeroCard`，行尾 `★` 只改默认不乱切浏览；横幅底部固定当前浏览库完整统计与安全中心入口；下方只留独立「添加密码库」卡；`vaultHeroStatsState` 守空三态，删除「全部密码库」重复组与 7 条孤儿字符串。
2. **内存与连接层优化**（`aced8b0e`、`b1926c7a`、`ffc022ec`）：`<History>` 按 `historyMaxItems` 封顶、改单条按 `Entry` 引用复用 `VaultItem`、图标按库回收；`listProjection` 输入切片去重 + 后台过滤 + 查询与结果同快照发出；`SharedItemFlowCache` 共享单一库表流并按库子 Job 对账摘除已移除库（保留 Eagerly 供自动填充热读）。
3. **两个存量时间戳 Bug 修复**（`aced8b0e`）：`KdbxItemWriter.updateEntry` 改单条不再因变量遮蔽刷新全库 `lastModificationTime` 并注入 `TIME_MS`；`withRemainder` 先截整秒再加余数防重复相加。
4. **安全防爆闸（包 2）**：Argon2 `ULong` 内存上限（`min(512MiB, heap/3)`）+ KDBX 解码流字节上限 + `KdbxOpenError.ResourceLimitExceeded` 专属提示（不误报密码错）。
5. **Edge 保存四道闸**（`ad79929e`）：兼容模式不挂 `SaveInfo`；`type=PASSWORD`、`requiredIds` 只放可见密码框、可见账号框进 `optionalIds`（命中 AOSP 第 4 条填充一致免打扰）；跨屏只借同 origin 账号、滤圆点掩码与空值；查全部已解锁库「同站 + 同账号 + 密码逐字相等」安静抑制；统一 `callback.onSuccess(PendingIntent.intentSender)` 且回调恰一次。
6. **启动与切库相位收敛**（`35c24c82`、`f3ef4946`）：`startupRestorePending` 期间停 Splash 不进解锁页；根导航用 `hasRoute` 防重复清栈；`switchVaultSmart` 先开后切（D1 未解锁行同走）；`itemsLoaded` 进原子投影消除假空态；Never 冷启动恢复全部有信封房间（手动真锁中途即停）。
7. **测试卫生**（`1309a52a`）：`ConversionViewModelTest` `tearDown` 切 `Unconfined` → `cancel` → `join` 后再 `resetMain`，根治 CI 偶发 `UncaughtExceptionsBeforeTest`。
8. **拍板保留不动**：自动填充候选**只搜当前活跃库**（`singleActiveVault` 维持原样，用户拍板「默认库本来就是解决这个问题的」）。后续若用户反馈冷启动后 Edge 搜错库，先提示把常用库设为默认库，不要擅自改成跨库聚合。

## 四、本机环境与后续注意事项

- 用户级 `C:/Users/chani/.gradle/gradle.properties` 已设 `org.gradle.jvmargs=-Xmx6g`（不进仓库、不影响 CI），本机全量 `app` 单测已降至约 50s~2min；本地 Release 非增量构建约 8 分钟。纯看 UI 优先增量 `assembleFullDebug`（约 1 分钟），但 **Debug 包不用于评内存**。
- 剩余代码候选（未施工，等用户拍板）：组合乙/包 3 写锁挂 `KdbxSession` 实例并校验 `===`（独立 commit）与 WebDAV 原子 MOVE / OneDrive 原子写（独立 commit）；包 4 `3B` 三方合并纯引擎；上游评估 R2-3 增量搜索文档缓存（P2，不抄 BM25 重排）。
