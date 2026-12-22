# SESSION 2026-12-22（part8）—— 发布 v0.14.2（「+」面板重做 + 液态玻璃按钮四页 + 筛选/身份表单）

> **一句话**：用户「发一个 release 吧。这次修复了很多问题了」。按惯例走 `rele` 分支：
> `VERSION` 0.14.1 → 0.14.2、手写 `Docs/release-notes/v0.14.2.md`、发版 commit 推 `main` 并
> 快进推到 `rele`，触发 `Android Stable Release` 出正式包。

## §0 基线

- 起点 = `main` `7593faa7`（part7 CI 回填后）；远端 `rele` = `eaeab0a2`（v0.14.1），main 比 rele 领先 23 个提交。
- 发版 commit `85cacac9`（仅改 `VERSION` + 新增 `Docs/release-notes/v0.14.2.md`）。

## §1 发版步骤

1. 发版前完整本地验证（发版属 8.6 允许的「全量」场景）：
   `./gradlew detekt :app:testFullDebugUnitTest :domain:testDebugUnitTest :core:*:testDebugUnitTest :data:*:testDebugUnitTest`
   → **BUILD SUCCESSFUL**，全模块 **2145 条单测 / 0 失败**（app 913 + core/common 188 + core/crypto 195 +
   core/datastore 29 + core/model 19 + data/bitwarden 133 + data/kdbx 290 + data/repository 364 + domain 14）。
2. 静态门禁：`check_ui_hardcoded_text` OK、`check_production_safety` 通过、`check_md_links` 349 文件通过、
   `check_orphan_state` 0 问题、`check_issues_index` 一致。
3. `VERSION` `0.14.1` → `0.14.2`；写 `Docs/release-notes/v0.14.2.md`（覆盖 v0.14.1 以来 21 个功能/文档提交）。
4. `git push origin main`（`7593faa7..85cacac9`）→ `git push origin main:rele`（`eaeab0a2..85cacac9` 快进，非 force）
   → 触发 `Android Stable Release` run `51040171965`。
5. 发布后回填本文（只推 `main`，不推 `rele`）。

## §2 发布说明要点（`Docs/release-notes/v0.14.2.md`）

- **「+」面板三层分区**（主卡 / 其他类型 3 列 / 工具区）；WiFi 网络 + 二维码两类新建入口。
- **玻璃卡片**：低饱和粉彩、24dp 圆角、顶部柔光 + 1dp 细内高光；7 个自绘实心剪影图标；居中堆叠 +
  32dp 淡白图标盘 + 13sp Medium 单行短标签（「二维码」）；生成密码去「（工具）」。
- **液态玻璃按钮**：密码 / 验证码 / 卡包 / 通行密钥四页顶栏按钮 36dp 盘（48dp 触控）+ FAB 56dp，
  中性灰墨色、0.24/0.26 填充、0.8dp 细描边 + 顶部柔光；修八边形（去 border/shadow）与双线高光（去 drawArc）。
- **身份信息表单**高频优先（6 项 +「更多」12 项折叠）；**快捷筛选**补 WiFi / 条码两枚维度。
- 无数据格式变更，可覆盖安装。

## §3 验证与结论

- 本地：全模块 detekt + **2145 单测** + 静态门禁全绿。
- **发布结论（GitHub API 实证）**：
  - `Android Stable Release` run `51040171965` **success**（job `Build & Publish Stable Release` success；
    关键步骤 Validate signing secrets / Decode · generate keystore / Build Release APK (stable, minified) /
    Publish Stable Release 均 success）。
  - Release `v0.14.2` = `Vaultix v0.14.2`，**Latest**、非 draft / 非 prerelease，published `2026-12-22T11:05:24Z`；
    `tag v0.14.2` / `rele` / `main` 同指 `85cacac9`。
  - 附件 2 个：`Vaultix-v0.14.2.apk`（7,371,029 bytes ≈ 7.0MB）+ `checksums-sha256.txt`（86 bytes）；
    Release 正文含手写 `Docs/release-notes/v0.14.2.md`（「新建面板 / 液态玻璃按钮」段落已生效）。
  - 签名：`CN=Vaultix, O=Vaultix`，SHA-256 `7e6c8c073d0c1a3b8fd8acf6e5d070acd73fdaf2986ca717de27183f395c1fd8`
    —— **与 v0.14.1 完全一致**（固定密钥），可直接覆盖安装。
- 文档回填（本篇 + README）只推 `main`，**未再推 `rele`**（避免二次发版）。

## §4 备注

- 本轮前 part1~part7 均为 `main`-only；v0.14.2 是 12-22 全部 UI 打磨的第一次发版。
- 发版后不要推 `rele`（避免二次发版）；文档回填只推 `main`。
