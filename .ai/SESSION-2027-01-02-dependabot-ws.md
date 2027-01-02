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

## 4. 远端联动与待核实项

- 推送 `b16e1071` 后 Dependabot 立即识别 `/promo` npm 通道并自动开出 4 个版本升级 PR（#48–#51，字体与 TypeScript 等；**未合并**，不影响 `main`）；`.github/dependabot.yml` 校验通过。
- `main` 全部门禁绿：Android CI（Debug）、Sandbox unit tests、Docs consistency、Dependabot config validation。
- ⚠️ push hook 仍提示「4 high vulnerabilities on default branch」。本地复核结果：`npm audit` 0、OSV 对 300 个实际解析后的 Gradle 依赖 0 命中（告警池里的 5 条 GHSA 全是旧传递版本或 medium，Guava 已解析到修复版 `33.7.2-android`）。因此这 4 条大概率是 GitHub 依赖图快照刷新滞后 / 其他 ecosystem 的历史告警；待 Dependabot npm 作业完成后若 Security 页仍亮红，需按页面具体条目再逐条收口（本环境 `gh` 未认证，无法直接读 `/dependabot/alerts` API）。

## 5. 接力备注

- 后续若升级 Remotion，保留 `overrides` 直到上游把 `ws` 提到 `>=8.23.4` 再移除。
- 若 GitHub Security 页仍有其他 `ws` 或 npm 告警且无 PR：先确认 `dependabot.yml` 的 npm 通道是否已生效，再按本篇最小 diff 方式处理，**不要全量重写 `promo/package-lock.json`**。
