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
| 统一门锁与钥匙坯（**已实施，待真机手验**） | 6 批代码已全部落盘：三门锁统一 + `KV2` 钥匙坯跳 Argon2 + 锁=全屋真锁 + `N1`/`N4`/`B1`/`2A`/`3A`；本地 `detekt`/编译/出包绿、9 模块 2229 例单测 0 失败；荣耀 `BKQ-AN00` 已覆盖安装（SHA-256 核证一致），待用户手验后决定 commit/push。见 `Docs/progress/unified-doorlock-keyring-rework.md` §5 与 `.ai/SESSION-2026-12-27-unified-doorlock-keyring.md` |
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
