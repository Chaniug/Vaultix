# 2026-12-25 · 自动填充稳定性与跨浏览器灵敏度闭环

> 本章回答什么问题：为什么 Firefox 上「首次点选复制验证码却不填充」「冷启动第一次不灵敏」，
> 以及最终怎么修到真机稳定。以当前代码为准；历史中间方案只在必要处留痕。

## 1. 对标结论（这章回答：Vaultix 与 Bitwarden 差在哪）

参考库 `D:\Vaultix-refs` 已同步：`bitwarden-android` +91 提交 → `5065b15`、`keyguard-app` +378 → `4f5274d9`、
`kotpass` 无更新；`monica-android` 有 staged 删除，只取远端引用未动工作区。

- 用户确认「不开 Bitwarden 无障碍也能跨浏览器正常用」⇒ 差距全在 **Autofill Framework 主链路**，与无障碍无关。
- 四处代码级差异：① Bitwarden 每个 dataset 都设 `InlinePresentation`，Vaultix 只声明 `supportsInlineSuggestions="true"` 未实现；② Bitwarden 恒挂「打开库」dataset，Vaultix 走整表认证 + 引导卡片两步；③ PM-47903（`contentDescription` 信号 + `isUsernameOnly` + `FLAG_DELAY_SAVE`）；④ Fill Assist 服务端规则。
- Bitwarden 12 月官方 `docs/AUTOFILL.md`：Firefox 160 (Android 17) 部分页面只发空根节点（单聚焦 View、空 `webDomain`、无子节点），提高 compat 上限也无效 ⇒ Framework 层平台上限，非代码缺陷。

## 2. P0 施工（这章回答：补齐了哪些 Framework 能力）

施工单：`Docs/progress/autofill-inline-p0-workorder.md`；提交 `9da9d3a0` 之前的 P0 批。

| 改动 | 落点 |
|---|---|
| `InlinePresentation` | `AutofillDatasets.inlinePresentationOf` 走 `androidx.autofill:autofill:1.3.0` 的 `InlineSuggestionUi`/`UiVersions`；API 33+ `Presentations.setInlinePresentation`，30–32 走 `Dataset.Builder`；失败回退菜单，不影响填充 |
| 内联响应延迟 | 仅键盘内联请求补 500ms 最小耗时，按实际耗时抵扣（协程 `delay`，不持唤醒锁） |
| Firefox 名单对齐 | `URL_BARS` 中 Firefox 全渠道 + `org.chromium.chrome` 同步进 `KNOWN_BROWSER_PACKAGES` |
| 早退诊断 | `buildResponse` 异常与 `SaveInfo` 返回 null 打原因日志；`AutofillPromptScreen` 卡片点击误收起修复 |

## 3. Firefox 首次点选「复制验证码却不填充」（这章回答：真因与修法）

真机取证（`build/adb-capture/vx-live-1800.log`，Firefox 国际版 / github.com）：

- `fillRequest ... webDomain=github.com targets=2` → `fillResponse ... datasets=1`（条目正常返回）；
- `V/AutofillManager onAuthenticationResult(): authId=...` 紧跟 `W/AutofillManager: sessionId=2147483647 not active`；Edge / Via 同路径无此 warning。
- 根因：条目带 TOTP 且 `autoCopyTotp` 开时，`AutofillDatasetFactory.datasetFor` 挂 `MODE_COPY_TOTP` 认证意图，不直填而靠 `AutofillActivity` 复制验证码后 `setResult` 回灌 Dataset；Firefox/GeckoView 同期出现两个 AutofillSession 并快速切换，认证结果回来时原 session 已失效 ⇒ 复制副作用已执行、Dataset 被系统丢弃。

**修法（对齐 Bitwarden `AutofillCompletionManagerImpl`）**：`AutofillDatasetFactory.datasetFor` 去掉 `MODE_COPY_TOTP` / `copyTotpIntent`，只保留 `MODE_REPROMPT`；新增 `copyTotpIfEnabled` 在构造 FillResponse 时按匹配条目直接经 `VaultixClipboard` 安全复制（IS_SENSITIVE + 自动清除、安静复制无 Toast）；`VaultixAutofillService` 与 `AutofillActivity.buildPendingResponse` 同步；`AutofillInlineP0RulesTest` 加「验证码复制不得依赖认证回灌」回归。

效果：全部走框架直填，摆脱 session 回灌依赖、少一次 Activity 启动。复测日志 `vx-live-1815.log` 中 `onAuthenticationResult` **0 命中**。

## 4. 冷启动首次不灵敏（这章回答：A+B 怎么压进系统超时窗口）

三库对照：Bastion `AutofillConfigCache.preload()` 在 `onCreate()` 一次性预加载（`withTimeout(200)` 降级默认）+ `@Volatile` 热路径；Bitwarden `GET_CIPHERS_TIMEOUT_MS=2000` + 新请求先 `job.cancel()`；Keyguard `AnalysisContext` 缓存 + 凭据内存缓存 10s。

- 修前真机：`18:14:31` 首笔 `fillRequest` 后 `18:14:33` `buildResponse failed: JobCancellationException`（2.55s 被取消），第二笔 54ms 返回。
- **A**：新增 `AutofillConfigCache.kt`，`onCreate()` 并行预加载 6 项热路径偏好（200ms 上限、失败降级默认），服务 scope 观测流持续刷新，热路径读 `@Volatile` 零 DataStore 挂起；`onFillRequest` 新请求先 `activeJob?.cancel()`。
- **B**：`collectCandidatesOrEmpty` 加 2s 硬超时降级空候选；`AutofillCandidateSource` 删 `VaultixPreferences` 注入改读缓存，`matchConfigFor` 不再 suspend。
- 验证（`vx-live-1829.log`）：首笔 **424ms**（原 2.55s 取消），后续 110/52/59/33/44ms；`JobCancellationException` / `onAuthenticationResult` / `collectCandidates timeout` 全 0。用户确认「没有问题，都可以了」。

## 5. 自动填充设置页误报「未启用」且按钮点不动（这章回答：两症状同源）

真机取证：`settings get secure autofill_service` 与 `dumpsys autofill` 均指向 Vaultix，但：

1. `AutofillStatusChecker.isSystemEnabled()` 先被 `hasEnabledAutofillServices()` 一票否决（荣耀 ROM 返回 false）⇒ 误报「未启用」；
2. 因误报，按钮发 `REQUEST_SET_AUTOFILL_SERVICE`，解析到的 `AutofillPickerTrampolineActivity` 在 Vaultix 已是默认服务时直接 finish ⇒ 「点击不动」。
3. 本机 `AUTOFILL_SERVICE_SETTINGS` / `AUTOFILL_SETTINGS` 均 `No activity found`，只有 `SECURITY_SETTINGS` 可解析。

**修法**：`AutofillStatusChecker` 以 `Settings.Secure:autofill_service` 为主判据；`openSystemAutofillSettings(context, enabled)` 已启用时退到 `Settings.ACTION_SECURITY_SETTINGS`，并加逐级安全降级。

## 6. 仍未做的 P1（这章回答：后续可选补齐）

- Bitwarden PM-47903 `contentDescription` 账号信号（排除密码类型与密码词）；原生 WebView / GeckoView 身份裁决（`GeckoView` 识别 + 非浏览器宿主包名精确匹配）；`isUsernameOnly` + `FLAG_DELAY_SAVE`。
- 身份地址字段（`ADDRESS_STREET`/`CITY`/`STATE`/`COUNTRY`），守住「孤立 EMAIL 不触发」门槛。
- Fill Assist 服务端规则下发（依赖后端，单独立项）。
- 平台上限：Firefox 偶发空根节点 `fields=0 webDomain=null`，与 Bitwarden 官方记录同型，Framework 无解。
