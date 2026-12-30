# 下一步任务清单

> 2026-12-25 校订 · **入口文件**：只放「当前状态 + 待办 + 归档索引」。
> 已完成的历史按时间段归档（见文末），**需要追溯时再打开，不要通读**。
> **接力第一站**是 [`.ai/README.md`](../../.ai/README.md) 顶部「🔄 最新状态」（唯一真源，倒序）；
> 本文件顶部只做速查，长期约定见 [`.ai/MEMORY.md`](../../.ai/MEMORY.md)。

---

## 当前状态（2026-12-31 凌晨 · 正式版 **v0.18.0** 已发布 Latest · UI 精修 E1–E3 / 方案 B、荣耀 SharedView 正式路径、修复版荣耀原生琉璃三档互斥上线 · 详见 `.ai/README.md` 顶部最新状态）

| 项 | 值 |
|---|---|
| 分支 | 日常开发在 `main`（`rele` 已通过 GitHub PR #45 远端合并至 `31a394d9`）；下次发版须先 bump `VERSION` 并按 `.ai/conventions/8.14-发版SOP与预检.md` 本地预检后再在 GitHub 远端合并 `main → rele` |
| 版本 | `VERSION` = `0.18.0`（严禁同号重推正式版；`main` CI 只更新 `preview` 调试预览包） |
| 真源 | [`.ai/README.md`](../../.ai/README.md) 顶部最新状态 + 本轮分篇 [`.ai/SESSION-2026-12-31-honor-glass-fix-and-v0.18.0.md`](../../.ai/SESSION-2026-12-31-honor-glass-fix-and-v0.18.0.md) |

## 一、✅ 已完成 / 已发布（无需再做，勿重复施工）

- **统一门锁与钥匙坯（批次 1～6 全含）**：已推 `main` 并随 v0.15.6 / v0.15.7 发布，真机多轮验收；对应旧「快速解锁房子化」9 月批次已归档作废。
- **KDBX WAL 本地优先、假冲突根治（合并批 1/2）、WAL `fsync`、Bitwarden 400 out-of-date 防弃单与 409 无损重推**：均已发布上线。
- **写回基线收敛（`9dbd96db`）、预热覆盖 Never 恢复 + 前台让位（`58e9ff87`）、手动填充按活跃库判锁（`93978c01`）、解锁页去提示 + 76dp 折纸 V + 按钮下移**：均已推送 `main` 并装机验证（12-28 21:50 手测日志实证预开正常、`写回基线按远端版本对齐 ok=true`）。
- **自动锁定 C1 独立二级页（`a81d4610`）与紫罗兰色板 + 7 处摘要卡推广 + 原地切库抽屉**：均已实施、真机截图验收并推送 `main`。
- **v0.18.0 批次（UI 精修方案 B / E1–E3、⋮ 菜单与切库抽屉美化、日志降噪、荣耀 SharedView 正式路径 / Risk 自检 / 通透与 Risk dev 体验场、修复版荣耀原生琉璃三档互斥材质）**：均已实施、全量门禁通过，其中修复版荣耀方案经用户真机亲测拍板；代码 `7025c209` / `4bf5c296` 与版本提交 `9e03dd11` 已推 `main` 并经 PR #45 远端合入 `rele`。定稿见 `.ai/decisions/荣耀原生Kit与液态玻璃接入-定稿.md`。

## 二、⛔ 已证伪 / 已否决 / 不需要做（明确停止施工，附证据）

| 原候选任务 | 不做原因与证据 |
|---|---|
| **冷拉起瘦身：延后 `Application.onCreate` 里的补传 / WAL 监听 / 预开钩子** | **实测证伪**。正式版 `fullRelease`（8MB、R8 + Baseline Profile）真机 5 次中位数：`fork→Application.init` **7ms**、ContentProvider **3ms**、`onCreate` **5ms**，从 `fork` 到 Application 就绪共 **14ms**；那三个钩子合计 **1ms**。此前观测到的 ~645ms 初始化是 44MB 未混淆 Debug 包 dex 装载开销，非业务代码问题，延后钩子零收益且有害。 |
| **单独的「闲时全量补盐大任务」** | **不需要单做**。本机 WAL 落盘与云同步已自动刷新信封盐（实测新增条目上传后冷启动首切 `accelSkipped=true` 269~326ms）；外部换盐导致的首次 Argon2 属物理必需的一次性计算（跑完自动 `refreshedEnvelope=true` 写回，后续 480ms 内），预热覆盖 Never 后已顺带补盐，再单独开后台 KDF 扫描只会抢 `Semaphore(1)`。 |
| **KDBX 合并 `3A`（自动静默合并）方案** | 用户已拍板 **只做 `3B`（双卡对比 + History 后悔药）**，3A 永不施工（相关段落仅存档）。 |
| **KDBX 上传「复用已知 eTag 省掉 `write` 内重复 `stat`」** | 12-27 深夜已核查：非空 `expectedVersion` 下 `Kdbx.saveVia` 与 `CachedKdbxFileSource.write` **已经不重复 `stat`**；`sync` 开头的 `stat` 是三态分流闸，不能删。 |
| **性能 B 方案（B1~B5 轻候选投影等）盲目立项** | 真机实测热进程填充组装仅 **10~61ms**，先不盲目重构投影层；若未来有明确冷态/大库瓶颈数据再单独立项。 |
| **荣耀原生玻璃挂 `decorView` 覆盖 Compose 主界面 / 替换顶栏三小圆钮** | 5+ 轮真机证伪：双坐标系错位、隐形副本抢点击、同窗口模糊不到 Compose 文字、容器缩放露方形缓冲块、`AndroidView` 隐形死区。已拍板正解：顶栏纯 Compose，菜单/`+` 走独立 `Popup`，底栏四层结构（`.ai/issues/06-界面与交互-part31.md` #310/#311）。 |
| **荣耀底栏小透镜「纯按住不动就浮出」或缩放玻璃容器本身** | 用户 2026-12-31 拍板：只有「按住 + 水平拖动越 slop」才出透镜（`lensShowOnHold=false`）；玻璃容器只平移不缩放，内容矢量绘制（`HonorGlassDockSurface` + 定稿 §4）。 |
| **荣耀 Identity Kit 替代现有 BiometricPrompt 解锁 / 全局开启预测式返回叠加 SharedView** | Identity Kit 2D 人脸弱且无 `CryptoObject` 密钥门控，现有 `BIOMETRIC_STRONG` 已支持 3D 人脸密钥；预测式返回与 SharedView 返回形变叠播，`enableOnBackInvokedCallback=false` 保持全局关闭（定稿 §5–§6）。 |

## 三、⬜ 真正剩余的待办（按优先级）

1. **KDBX 批 3：`3B` 三方合并（唯一剩余合并大项）**：
   - M1：纯 `KdbxMerger`（`data/kdbx` kotpass 对象树）+ ≥25 用例（含 `historyMaxItems` 0/1、线性 vs 分叉、附件保真），不碰 UI；
   - M2：双卡对比 Sheet + `<History>` 后悔药（保底至少 1 份可回滚）；
   - M3：CAS 回写闭环（`If-Match` 用合并所基于的 `remoteToken`，412 最多重试 2 次、绝不 `force`）+ `lockAll` 并发清零测试。
   - 施工单：[`kdbx-local-first-sync-merge-batches.md`](./kdbx-local-first-sync-merge-batches.md) §3（UI 方案已拍板 3B）。
2. **KDBX 后台合并落盘与上传提速（P2.5 中仍未做的两项）**：实测 WAL 后台合并编码落盘仍需 ~9~13s、上传 ~5~6s（`stat + PUT + GET` 串行往返）。
   - 写后读回分级/异步核验：带 `If-Match` 条件写成功后先确认入队状态、读回比对改后台异步（非条件写仍立即验），失败告警；
   - WAL 编码自检轻量化：保留必要自洽校验，去掉昂贵全量 RoundTrip 自检（注意 12-27 曾有 `RoundTripFailed` 记录，不能裸删校验）。
3. **门面收尾两件网页小操作（仓库侧已全部就绪）**：
   - GitHub Wiki：`Docs/wiki/` 9 篇分篇 + `scripts/sync-wiki.sh` 已就绪并推送；只需先在网页 `https://github.com/Chaniug/Vaultix/wiki/_new` 保存一次 `Home` 初始化 `.wiki.git`，再本地跑 `bash scripts/sync-wiki.sh` 即可全部上线；
   - Social preview：新图已存入 `Docs/assets/social-preview.png`（1280×640、426KB），在仓库 Settings → General → Social preview 上传一次即可。

## 归档索引

- 2026-12-25 各主题分篇：`.ai/SESSION-2026-12-25-*.md`（按主题检索，勿通读）
- 2026-11 ~ 12-19 历史待办 / 真机验收流水：[`.ai/archive/next-steps-历史流水-2026-11至12.md`](../../.ai/archive/next-steps-历史流水-2026-11至12.md)
- 2026-12-24 及更早：`.ai/README.md` 前序状态块 + `.ai/archive/`
- 施工单与方案对照：`Docs/progress/*.md` / `Docs/progress/*.html`（**对照图保留作决策依据，结论已落代码者以代码为准**）
- 已知坑索引：[`.ai/ISSUES.md`](../../.ai/ISSUES.md) → `.ai/issues/0x-*.md`

> ⚠️ 历史待办与真机验收清单已整体归档，不再在本文件复述，避免「过去的待办被当成现在要做」。
