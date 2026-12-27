# 下一步任务清单

> 2026-12-25 校订 · **入口文件**：只放「当前状态 + 待办 + 归档索引」。
> 已完成的历史按时间段归档（见文末），**需要追溯时再打开，不要通读**。
> **接力第一站**是 [`.ai/README.md`](../../.ai/README.md) 顶部「🔄 最新状态」（唯一真源，倒序）；
> 本文件顶部只做速查，长期约定见 [`.ai/MEMORY.md`](../../.ai/MEMORY.md)。

---

## 当前状态（2026-12-25 · main `3164cf56` / rele `6a9685c5` · 最新正式版 **v0.15.4**）

| 项 | 值 |
|---|---|
| 分支 | `main` 已与 `origin/main` 对齐；`rele` 停在 `6a9685c5`（v0.15.4）；**日常只推 main，发版须用户点头并先 bump VERSION** |
| 版本 | 仓库 `VERSION` = `0.15.4`，已发 tag `v0.15.4` / Latest；下次发版前必须 bump（否则 `git tag -f` 覆盖已发布版） |
| 今日闭环 | 自动填充 P0 内联呈现 + Firefox TOTP 直填 + 冷启动预热/取消旧请求 + 设置页误报修复；深色玻璃 B 版定稿、默认冷净白色板、按钮三态、底栏稳定底色与按住局部放大镜（含中央「+」正圆去双弧线、状态下沉消除拖动卡顿）；16 条文案优化；演示 KDBX 库与展示截图替换；README 英文版与官网口径统一 |
| 门禁 | detekt / `compileFullDebugKotlin` / `testFullDebugUnitTest`（1001 例）三关分开单跑全绿；静态门禁（生产安全 / 孤儿字符串 / UI 硬编码 / 文档链接）全绿 |
| CI | DEV/preview 走 `assembleFullDebug`（最快出包，约 42MB）；`release.yml` 未动，正式版仍 R8 混淆（约 7.9MB） |
| 真源 | [`.ai/README.md`](../../.ai/README.md) 顶部 + `.ai/SESSION-2026-12-25-*.md` 各主题分篇 |

## 待办（按优先级）

| 项 | 说明 |
|---|---|
| KDBX 本地优先保存与智能同步合并（**第一批已实施并本地提交装机；批 3（3B）已拍板待开工**） | 第一批（加密 WAL 秒写回 + 假冲突基线根治 + Base 快照 + 切库预开）已落地于本地 commit `cc5b1906` 并装机验证（未 push）；下一步批 3 为按 UUID 三方合并 + 3B 双卡对比 Sheet + `<History>` 后悔药。UI 对比 [`kdbx-sync-merge-conflict-ui-options-2026-12-27.html`](./kdbx-sync-merge-conflict-ui-options-2026-12-27.html)，施工单 [`kdbx-local-first-sync-merge-rework.md`](./kdbx-local-first-sync-merge-rework.md) |
| 自动填充 Never/热路径与 Passkey/TOTP 修复（**已本地提交装机，待真机复验与 push 决策**） | `6924bf24`（Never 恢复信封 + 保存目标开库）与 `0e3cc8c7`（请求合并器 + TOTP 专用回调 + Passkey 修复 + fill-assist 异步非阻塞/主线程瘦身/图标 LRU）。主链已获 21:33~21:38 真机日志验证；冷启动剩余大头为荣耀 `iAwareF` 强停后重拉进程（~645ms 初始化段），后续可选 autofill 拉起时延后非必要后台子系统初始化。详档 [`.ai/SESSION-2026-12-27-autofill-never-and-hotpath.md`](../../.ai/SESSION-2026-12-27-autofill-never-and-hotpath.md) |
| 统一门锁与钥匙坯（**已实施并推送 main**） | 5 个 commit 已推送 `origin/main`（`7ec9947f`~`b1714909`），GitHub `Android CI` 与 `AI docs consistency` **双绿**；真机已验收：切库不再弹指纹、不闪解锁页、切库仅几十至几百毫秒。详档见 [`.ai/SESSION-2026-12-27-unified-doorlock-keyring.md`](../../.ai/SESSION-2026-12-27-unified-doorlock-keyring.md) 与 [`.ai/SESSION-2026-12-27-race-audit-and-unlock-polish.md`](../../.ai/SESSION-2026-12-27-race-audit-and-unlock-polish.md) |
| 发版（已完成） | v0.15.4 已发布；下次发版先 bump `VERSION` 再合入 `rele`，`git tag -f` 会覆盖同号已发布版 |
| 自动填充 P1（可选） | 字段识别补齐（Bitwarden PM-47903 `contentDescription` 信号 + 原生 WebView/GeckoView 身份裁决 + `FLAG_DELAY_SAVE`）；见 `Docs/progress/autofill-inline-p0-workorder.md` |
| 身份地址字段（可选） | `FieldHint` 补 `ADDRESS_STREET`/`CITY`/`STATE`/`COUNTRY`，守住「孤立 EMAIL 不触发」门槛 |
| 曝光漏斗第二步（已暂停） | 用户要求「先把本职项目内容完善好，再考虑推广」；IzzyOnDroid 材料 / 官网英文版 / 社区发帖暂缓 |

## 归档索引

- 2026-12-25 各主题分篇：`.ai/SESSION-2026-12-25-*.md`（按主题检索，勿通读）
- 2026-11 ~ 12-19 历史待办 / 真机验收流水：[`.ai/archive/next-steps-历史流水-2026-11至12.md`](../../.ai/archive/next-steps-历史流水-2026-11至12.md)
- 2026-12-24 及更早：`.ai/README.md` 前序状态块 + `.ai/archive/`
- 施工单与方案对照：`Docs/progress/*.md` / `Docs/progress/*.html`（**对照图保留作决策依据，结论已落代码者以代码为准**）
- 已知坑索引：[`.ai/ISSUES.md`](../../.ai/ISSUES.md) → `.ai/issues/0x-*.md`

> ⚠️ 历史待办与真机验收清单已整体归档，不再在本文件复述，避免「过去的待办被当成现在要做」。
