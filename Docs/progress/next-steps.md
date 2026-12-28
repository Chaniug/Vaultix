# 下一步任务清单

> 2026-12-25 校订 · **入口文件**：只放「当前状态 + 待办 + 归档索引」。
> 已完成的历史按时间段归档（见文末），**需要追溯时再打开，不要通读**。
> **接力第一站**是 [`.ai/README.md`](../../.ai/README.md) 顶部「🔄 最新状态」（唯一真源，倒序）；
> 本文件顶部只做速查，长期约定见 [`.ai/MEMORY.md`](../../.ai/MEMORY.md)。

---

## 当前状态（2026-12-28 晚 · 正式版 **v0.15.7** 已发布 Latest · 本地未 push 5 个修复/方案 commit · 详见 `.ai/README.md` 顶部最新状态）

| 项 | 值 |
|---|---|
| 分支 | `main` 与 `rele` 按发版流程对齐；日常开发在 `main`，发版须 `main` CI 双绿后 `--no-ff` 合入 `rele` |
| 版本 | 仓库 `VERSION` = `0.15.7`（`v0.15.6` 已发布过，严禁同号重推） |
| 最近闭环 | 在 v0.15.6（WAL 写回、假冲突根治、Never 恢复与界面门禁、弹窗重做）基础上补发 v0.15.7：WAL `fsync` 断电保护、Vaultwarden HTTP 400 out-of-date 防弃单 + 409 无损重推、解锁页无底框折纸 V 品牌徽记 |
| 真源 | [`.ai/README.md`](../../.ai/README.md) 顶部 + [深夜接力清单](../../.ai/SESSION-2026-12-27-view-gate-handoff.md)（含批 3、冷拉起瘦身、KDBX 上传慢优化、信封盐预补齐等明日入口） |

## 待办（按优先级）

| 项 | 说明 |
|---|---|
| KDBX 批 3（**P0 · 3B 已拍板待开工**） | 按 UUID 三方合并 + 双卡对比 Sheet + `<History>` 后悔药（`historyMaxItems` 0/1 保底）；Base 快照已备。UI 对比 [`kdbx-sync-merge-conflict-ui-options-2026-12-27.html`](./kdbx-sync-merge-conflict-ui-options-2026-12-27.html)，施工单 [`kdbx-local-first-sync-merge-rework.md`](./kdbx-local-first-sync-merge-rework.md)，入口与明日顺序见 [深夜接力清单](../../.ai/SESSION-2026-12-27-view-gate-handoff.md) |
| 自动锁定 UI 美化（**待用户在 HTML 拍板**） | 交互方案页 [`auto-lock-ui-options-2026-12-28.html`](./auto-lock-ui-options-2026-12-28.html)：A 弹窗网格归一 / B BottomSheet 摘要胶囊 / C 独立二级设置页（可混搭）。拍板后落代码（方案阶段不动 UI 代码） |
| 已本地完成待验收（**未 push**） | `56dd30f3` 解锁页三处微调（已截图验收）；`9dbd96db` 写回基线收敛（修 WAL 落盘 `baselineKnown` 恒 false）；`58e9ff87` 预热订房钥匙流覆盖 Never 恢复 + 前台让位；`93978c01` `ManualFillViewModel` 按活跃库判锁。详档 [SESSION 分篇](../../.ai/SESSION-2026-12-28-baseline-prewarm-manualfill.md) |
| 冷拉起瘦身与剩余小项（**P1/P2 · 待开工**） | 荣耀强停后冷拉填充 ~645ms 初始化段瘦身（非必需后台任务延后 + 轻候选投影）；`et_code` 验证码框（**新证据：目标 App 6 个 EditText 未暴露 resource-id/inputType**，须先抓 AssistStructure 再定规则，不能加 `et_code` 字符串）；WAL 自检轻量化与写后读回分级、性能 B 方案。详见 [SESSION 分篇](../../.ai/SESSION-2026-12-28-baseline-prewarm-manualfill.md) |
| 自动填充 Never/热路径与「从不」界面门禁（**已实施装机**） | `6924bf24` / `0e3cc8c7` / `0d3cf2b3`；主链已获 21:33~21:38 真机日志验证，界面门禁按用户拍板恢复（熄屏+冷启动、默认开、不影响填充）。详档 [`.ai/SESSION-2026-12-27-autofill-never-and-hotpath.md`](../../.ai/SESSION-2026-12-27-autofill-never-and-hotpath.md) 与 [深夜分篇](../../.ai/SESSION-2026-12-27-view-gate-handoff.md) |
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
