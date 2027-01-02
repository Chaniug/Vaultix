# SESSION 2027-01-02 · Dependabot `ws` 告警（#71 / GHSA-8862-65x6-997w）收口

> 本篇主题：**npm 传递依赖 `ws` 高危 DoS 告警的定位与最小化修复**，以及 Dependabot 自动 PR 通道补齐。
> 结论：告警属实但与 Android App / APK 出包无关；已用 `overrides` 升到 `ws@8.23.4`，`npm audit` 6 项高危归零。

## 1. 告警与影响面

| 项 | 值 |
| --- | --- |
| 告警 | Dependabot #71 · `ws: DoS via unaborted decompression after payload limit exceeded` |
| 公告 | [GHSA-8862-65x6-997w](https://github.com/advisories/GHSA-8862-65x6-997w) / CVE-2026-162250，High 7.5（CWE-409） |
| 受影响 | `ws (npm)` `>= 8.0.0, < 8.23.4`（另含 5.2.10 / 6.2.9 / 7.5.16 之前的旧主线） |
| 修复版 | `ws@8.23.4`（同批修复 GHSA-25qv-j4h4-x525、GHSA-rx28-c24h-x234、GHSA-w7p6-25gg-jppr） |
| 命中位置 | `promo/package-lock.json` → `node_modules/ws@8.23.0` |
| 上游 | `@remotion/renderer@4.0.552` 精确锁 `"ws": "8.23.0"`；最新稳定 `4.0.553` 仍锁 `8.23.0` |
| 实际风险 | **不进 Android APK、不进 GitHub Actions**：`promo/` 是本地 Remotion 宣传视频生成工具，仅渲染本机视频时启动本地服务 |

## 2. 修复方式（最小 diff）

1. `promo/package.json` 增加 `"overrides": { "ws": "8.23.4" }`：上游精确锁 `8.23.0`，只改 lock 会在下次 `npm install` 被打回，override 才是稳定真源。
2. `promo/package-lock.json` 仅更新 `node_modules/ws` 的 `version` / `resolved` / `integrity` 三行；刻意**不用** `npm install --package-lock-only` 全量重算（本机 npm 11.9 会顺手删掉 33 行 `libc` 字段并把镜像改成 `http://mirrors.tencent.com`，造成无关噪音）。
3. `.github/dependabot.yml`：修正文件头「本仓库没有 npm 清单」的过期注释，补 `package-ecosystem: "npm"` / `directory: "/promo"`（只自动 minor/patch、ignore major），让后续 npm 告警有自动 PR，不再只亮红不给出路。

## 3. 门禁与验证

| 检查 | 结果 |
| --- | --- |
| `cd promo && npm audit --json` | `high=6 → 0`，`total=0`（6 项高危全部来自 `ws`，无其他漏洞） |
| `cd promo && npm ci --ignore-scripts --dry-run` | 通过，overrides 与 lockfile 一致 |
| `npm view ws@8.23.4 dist.integrity --registry=https://registry.npmmirror.com` | 与 lock 中 sha512 一致 |
| `.ai/tools/check_md_links.py` / `check_no_fix_register.py` 等文档门禁 | 全绿 |

## 4. 远端联动与复核结论（已闭环）

- 推送 `b16e1071` 后 Dependabot 立即识别 `/promo` npm 通道并自动开出 4 个版本升级 PR（#48–#51，字体与 TypeScript 等；**未合并**，不影响 `main`）；`.github/dependabot.yml` 校验通过。
- `main` 全部门禁绿：Android CI（Debug）、Sandbox unit tests、Docs consistency、Dependabot config validation。
- push hook 曾提示「4 high vulnerabilities」——与 `ws@8.23.0` 名下的 4 条 GHSA（GHSA-8862-65x6-997w / GHSA-25qv-j4h4-x525 / GHSA-rx28-c24h-x234 / GHSA-w7p6-25gg-jppr，全 high）数量吻合，判定为依赖图快照滞后。
- **复核结论（2027-01-02 09:45）**：`dependency-graph/sbom`（公开 API）确认 `ws@8.23.4` 已上图；OSV 对 SBOM 全部 952 个可扫包（Maven 665 + npm 287）**0 命中**；空提交 `eaf4b6c9` 推送时 hook **不再出现任何漏洞提示** ⇒ Security 页告警已随依赖图刷新自动关闭。本机 `gh` 无 token，无法逐条读 `/dependabot/alerts` 关闭状态，以 hook 与 OSV 双重复核为准。

## 5. 接力备注

- 后续若升级 Remotion，保留 `overrides` 直到上游把 `ws` 提到 `>=8.23.4` 再移除。
- 若 GitHub Security 页仍有其他 `ws` 或 npm 告警且无 PR：先确认 `dependabot.yml` 的 npm 通道是否已生效，再按本篇最小 diff 方式处理，**不要全量重写 `promo/package-lock.json`**。
- Dependabot 自动 PR 盘点（2027-01-02 09:50，均**未合并**，等用户拍板）：
  - **#52 `other` 组**：haze `2.1.0 → 2.3.0`（跨两个 minor）+ markdown-renderer `0.45.0 → 0.47.0`，**Android CI debug build 失败** —— haze 2.2/2.3 引入 Glass API 变更（`continuousShape`、`fallbackColor`、`ContinuousRoundedCornerShape` 等），需人工适配后再升；与主工程玻璃模糊链路（`topBarHazeBackdrop` 等）强相关，不可盲合。
  - **#49 `compose` 组**：compose-bom `2026.06.01 → 2026.12.00`、material3 `1.5.0-alpha16 → 1.6.0-alpha03`，**alpha 跨半年**，合并前需跑门禁 + 真机 UI 回归。
  - **#48 / #50 / #51（promo 字体 / TypeScript）**：仅影响宣传视频工具，CI 绿；要合随时可合。
