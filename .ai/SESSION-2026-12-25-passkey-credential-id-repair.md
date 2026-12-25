# SESSION 2026-12-25 · 通行密钥 credentialId 导入损坏：识别提示 + 手机端编辑修复（keepassxc#13667）

> 用户反馈：「电脑上用 KeePassXC 把 Bitwarden 导出的 JSON 转成 KDBX，手机上用这个库，
> Bitwarden 上 Firefox 的通行密钥正常，KDBX 里那条却无法登录，提示登录失败。」

## 1. 根因（上游 KeePassXC 的已知 bug，非本应用签名链路）

- Bitwarden 导出的 `login.fido2Credentials[].credentialId` 有两种形态：
  16 字节的 **UUID 文本**，或非 16 字节凭证（Firefox 通常生成 32 字节随机 ID）的
  **`b64.<base64url>`** 前缀形态。
- KeePassXC 的 Bitwarden JSON 导入把 `credentialId` 当 UUID 解析（2.7.12 起
  `Tools::uuidToHex` 隐式转 `QUuid`；develop 改 `QByteArray::fromHex` 仍不认 `b64.`）
  ⇒ 转换失败后**静默变成 null UUID**，`KPEX_PASSKEY_CREDENTIAL_ID` 被写成
  base64url(16 个 0x00) = **`AAAAAAAAAAAAAAAAAAAAAA`**。
  上游：keepassxc#13667（open，high priority，目标 v2.8.1）；修复 PR #13668 截至 2026-12-25 未合入。
- Vaultix 断言链路按 #293「存储态原样回传」发出 `rawId = AAAAAAAAAAAAAAAAAAAAAA`
  （Firefox 登录走 discoverable，`allowCredentials` 为空 → `PasskeyResolution` 回退到 rpId-only
  仍能列候选，所以表现为「能选 → 登录失败」），与 RP 记录逐字节失配。
- 同批还核了 keepassxc#13785（导入的 PEM 不折行 + BE/BS 缺失）：**对 Vaultix 无影响**
  （`pemToDer` 去标记/空白，BE/BS 缺失按 true 兜底）。

## 2. 实现（用户拍板：两项都做）

1. **损坏识别与提示**
   - 新增 `app/.../passkey/PasskeyCredentialIdRepair.kt`：
     - `isDamaged(storedId)`：识别 `AAAAAAAAAAAAAAAAAAAAAA`（含带 `=` 填充 / `b64.` 前缀 /
       `00000000-0000-0000-0000-000000000000` UUID 文本形态）；
     - `parseUserInput(raw)`：编辑输入归一（接受的形态 → 无填充 base64url canonical 存储值；
       仍为占位 / 非 base64 / 空串分别返回 `StillNullUuid` / `NotCredentialId` / `Empty`）。
   - 列表行（`PasskeyRowItem`）显示红色「凭证 ID 损坏，点开修复」；
   - 详情框显示损坏告警 +「修复凭证 ID」按钮（仅 KDBX 库开放，见下）；
   - 日志：`PasskeysViewModel` 载入时记 `damagedCredentialIds=N`；`PasskeyGetActivity.sign()`
     签名前若命中输出「null-UUID placeholder (KeePassXC import damage) → RP will reject」。
2. **编辑 credentialId 入口**
   - 新建 `ui/passkeys/EditPasskeyCredentialIdDialog.kt`：粘贴框实时校验、拒绝占位值与非法 base64、
     保存前归一；损坏条目预填空串（避免误保存原占位）。
   - `PasskeysViewModel.updateCredentialId(row, newId)`：按 credentialId 替换该条目的 fido2 列表，
     走 `ItemRepository.updateFido2Credentials`（KDBX 由 `KdbxItemWriter.applyPasskeys` 重写
     `KPEX_PASSKEY_*`，其余字段原样保留）；重复 ID / 条目缺失 / 仓储失败走 `UiEvent` → Snackbar。
   - 入口**仅 KDBX 库**开放（`UiState.isKdbx`）：Bitwarden 库的 credentialId 由服务端 / RP 对齐，
     本地改动会被同步覆盖且可能弄坏原可用凭证。

## 3. 测试

- `PasskeyCredentialIdRepairTest`（7 例）：null-UUID 识别（4 形态 + 3 反例）、`b64.` / 裸 base64url /
  标准 base64（`+/+/ → -_-_`）/ UUID 文本 → 16 字节 base64url 的归一、占位/空/非法拒绝、
  以及源码接线扫描（列表 badge、详情告警、`state.isKdbx`、`EditPasskeyCredentialIdDialog`、
  `PasskeyEventSnackbar`、`updateFido2Credentials`、`damagedCredentialIds=`、断言前日志）。
- 本地 `:app:compileFullDebugKotlin` / `:app:testFullDebugUnitTest`（全量）/ `:app:detekt` 通过；
  `check_ui_hardcoded_text` / `check_kdbx_passkey_id` / `check_orphan_state` 通过。
  `check_compile_smells` 的 4 处为既有测试文件误报（与本轮无关）。

## 4. 用户侧修复路径

KeePassXC 条目「高级属性」把 `KPEX_PASSKEY_CREDENTIAL_ID` 改回 Bitwarden JSON 里 `credentialId`
去掉 `b64.` 前缀后的 base64url；或装新版 Vaultix 后在「通行密钥」页点该条 → 详情 → 编辑凭证 ID →
粘贴 `b64.xxxx`（自动剥前缀、归一）→ 保存。

## 5. CI 与产物

- `Android CI (Debug)` run `51726611159` **success**；`AI docs consistency` run `51726610438` success。
- `preview` 更新为 `Vaultix-10e2673.apk`（7.54 MB，`v0.15.3-dev-10e2673`，同签名可覆盖安装）。
- 代码提交 `246557d0`，文档 `10e2673f`（均 main；未动 rele / 未发新版）。

## 6. 真机闭环（用户确认 2026-12-25 13:33）

用户把 Bitwarden 导出里的原始 `credentialId` 填回 KDBX 的 `KPEX_PASSKEY_CREDENTIAL_ID`
后，Firefox 通行密钥在手机上登录成功。

该值 **43 字符、解码为 32 字节**（无填充 base64url）——正是 Firefox 生成的 32 字节随机
credentialId（非 16 字节 UUID ⇒ Bitwarden 以 `b64.` 前缀存储 ⇒ 被 KeePassXC 导入误转成
null UUID `AAAAAAAAAAAAAAAAAAAAAA` 的那一档），与诊断逐项吻合。

⚠️ 上游 keepassxc#13668 合并前，**别用 KeePassXC 重新导入那份 Bitwarden JSON**（会把这条
再次写坏）；后续遇到同类「能列候选但登录失败」可直接用本轮加的列表标红 + 编辑入口修。
