# 施工单 · 自动填充 P0：内联呈现 + 入口与诊断补齐（2026-12-25）

> 依据：`.workbuddy/memory/2026-12-25.md`（Bitwarden 12 月提交对照）+ 用户拍板「按施工单改、顺手排错、保证性能」。
> 范围：**仅 Autofill Framework 主链路**；不动无障碍权限、不重构 Parser/Matcher、不碰 `rele`。

## 1. 目标

对齐 Bitwarden「不开无障碍也能在 Chromium / Firefox / Via 稳定弹出」的体感，补齐三处已确认差距：

1. **兑现 `supportsInlineSuggestions="true"`**：`autofill_service.xml:18` 已声明支持，但 `AutofillDatasets.kt:202` 只设 `MenuPresentation`。补 `InlinePresentation`（API 30+），复用现有 `presentation()` RemoteViews，零新增 I/O。
2. **无匹配/锁态入口内联化**：`buildFallback` 的 presentation 同样补内联呈现，让用户不进下拉菜单即可在键盘候选区看到「打开 Vaultix」入口。
3. **Firefox 名单对齐 + 早退原因日志**：`KNOWN_BROWSER_PACKAGES` 补齐 `URL_BARS` 已有的 Firefox 全渠道；`buildResponse` 的 `runCatching` 与 `AutofillSaveInfo.build` 返回 null 补可区分原因日志。

## 2. 文件清单与改动点

| 文件 | 改动 |
|---|---|
| `autofill/engine/AutofillDatasets.kt` | 新增 `inlinePresentationOf(context, spec, title, subtitle, iconRes, tintIcon)`（API 30+）；`datasetBuilder` 与 `buildFallback` 按 `inlineSpec` 参数走 `Presentations.Builder`（API 33+）或 `Dataset.Builder.setInlinePresentation`（API 30-32）；`build`/`buildFallback` 增可选 `inlineSpec: InlinePresentationSpec? = null` |
| `autofill/VaultixAutofillService.kt` | 取 `request.inlineSuggestionsRequest?.inlinePresentationSpecs?.firstOrNull()`（API 30+）；传给 `AutofillDatasetFactory`/`AutofillDatasets`；`onFillRequest` 对内联请求加 500ms 最小响应延迟（按实际耗时抵扣，仅内联、不持唤醒锁）；`buildResponse` 异常与 SaveInfo 原因日志 |
| `autofill/engine/AutofillDatasetFactory.kt` | `datasetFor` 增 `inlineSpec` 透传（默认 null，不影响 `AutofillActivity` 回灌路径） |
| `autofill/match/AutofillRequestContextPolicy.kt` | `KNOWN_BROWSER_PACKAGES` 补齐 `org.mozilla.focus`/`klar`/`rocket`/`fennec_aurora`/`reference.browser` 等与 `URL_BARS` 对齐 |
| `autofill/save/AutofillSaveInfo.kt` | `build` 返回 null 时由调用方打原因日志（不改返回值语义） |
| `autofill/AutofillActivity.kt` | 顺手修 `AutofillPromptScreen` 的 `Card` 自身 `clickable(onClick = onDismiss)`（点卡片空白误收起） |
| `app/src/test/.../autofill/` | 新增纯 JVM 单测：浏览器名单与 `URL_BARS` 一致性、内联判据（API 门控/无 spec 回退） |

## 3. 真值表

| 条件 | 行为 |
|---|---|
| `SDK_INT < 30` 或 `inlineSuggestionsRequest == null` 或 `specs` 为空 | 仅 `MenuPresentation`，与现行为逐字节一致 |
| `SDK_INT >= 33` 且有 spec | `Presentations.Builder().setMenuPresentation(...).setInlinePresentation(...)` |
| `30 <= SDK_INT <= 32` 且有 spec | `Dataset.Builder(menuPresentation).setInlinePresentation(...)`（抑制弃用） |
| 内联请求且总耗时 < 500ms | 协程 `delay(500ms - elapsed)` 后回 `callback.onSuccess`；取消信号触发即退出 |
| 非内联请求 | **零额外延迟**，响应时长与改动前一致 |

## 4. 性能与省电约束

- 内联视图复用 `presentation()` 生成的同一个 `RemoteViews`，**不新增**图标磁盘 I/O、网络请求或定时器。
- 500ms 延迟仅在键盘明确请求内联建议时启用，使用协程 `delay`（不持 wake lock、不阻塞线程），并以实际耗时抵扣。
- 所有 Dataset / FillResponse 组装仍在主线程（#308 契约），图标预生成仍在 Default 线程。

## 5. 顺手排错

- `AutofillPromptScreen` 卡片点击误收起。
- 基线 `./gradlew.bat detekt` 已为 0 findings；施工后如有新报错一并修复。

## 6. 门禁与真机观察

- 三关**分开单跑**：`./gradlew.bat detekt` → `:app:compileFullDebugKotlin` → `:app:testFullDebugUnitTest`。
- 出 `assembleFullDebug` 装真机，用户操作 Chrome / Firefox / Via，观察 `AutofillLogger` 的 `fillRequest ... targets=` 与 `fillResponse ... datasets=`，以及是否出现内联建议、是否有误弹/重复弹。
