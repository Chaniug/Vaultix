# SESSION 2026-12-25 · 自动填充「无匹配登录条目」提示文案缩短

> 用户截图反馈（中午）：密码框上方系统内联填充建议行里，副标题被截断成
> 「可先去 Vaultix 新建登录条目并补全信息，…」。

## 1. 改动

- `app/src/main/res/values/strings.xml`：`autofill_no_match_subtitle`
  `可先去 Vaultix 新建登录条目并补全信息，注册完成后再回来填充`（约 28.5 字宽）
  → **`新建条目并补全后再回来填充`**（13 字宽，单行不截断）。
  - 同一份文案同时喂系统内联面板建议行（`AutofillDatasets.buildFallback` 的
    `presentation`）与点开后的 `AutofillPromptScreen`（经 `AutofillIntents` 透传），
    故只短化这一条即两处一致；标题「没有匹配的登录条目」（9 字）与按钮
    「打开 Vaultix 新建 / 搜索」均不动。
- 新增 `app/src/test/java/io/vaultix/vaultix/autofill/AutofillNoMatchCopyRulesTest.kt`（2 例）：
  副标题显示宽度 ≤ 16 字宽（CJK=1、ASCII=0.5、空格=0.25）+ 不含逗号长句 + 保留
  「新建 / 补全 / 填充」语义；标题 ≤ 12 字宽；`VaultixAutofillService` 必须仍走
  `R.string.autofill_no_match_title/subtitle`（不得硬编码）。

## 2. 验证

- `:app:assembleFullDebug` 与 `:app:testFullDebugUnitTest --tests AutofillNoMatchCopyRulesTest`（2/2）通过；
  `check_orphan_strings` 无新增孤儿。

## 3. CI 与产物

- `Android CI (Debug)` run `51733541192` **success**；`AI docs consistency` run `51733541193` success。
- `preview` 更新为 `Vaultix-eaad2cd.apk`（7.54 MB，`v0.15.3-dev-eaad2cd`）。
- 提交：`231f9601`（文案 + 测试）→ `eaad2cd9`（文档）。
