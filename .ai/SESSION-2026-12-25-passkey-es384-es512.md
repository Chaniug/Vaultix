# SESSION 2026-12-25 凌晨（三） · Passkey 曲线参数化：ES384 / ES512（借鉴 KeePassDX 4.6.3 #2850）

> 用户问「ES384/512 曲线参数化这些可以做吗，顺便可以实现更多种类型的 passkey 的兼容吗？」
> 对照 KeePassDX 4.6.3 的 ES384/ES512 实现（commit `52270165b9`）做了本地化移植，并补齐 KDBX/获取链路的缺口。

## 1. 做了什么

- **`WebAuthn.EcAlgorithm` 枚举**（`WebAuthn.kt`）：ES256（P-256/SHA-256/-7/crv1/32B）、
  ES384（P-384/SHA-384/-35/crv2/48B）、ES512（P-521/SHA-512/-36/crv3/66B）——
  六项（label / coseAlg / curveName / fieldBytes / coseCrv / signAlgorithm）一起走，`fromName()` 容错
  （ES384 / P-384 / secp384r1 都认；各族名 `ECDSA` 认不出返回 null ⇒ 调用方退回 ES256）。
- **`WebAuthnEc`**（从 `WebAuthn` 抽出，因为 `WebAuthn` 函数数已顶 detekt 上限 40）：
  - `encodeCose(x, y, algorithm)`：COSE 负整数 CBOR 按算法写（ES384 -35 → `0x38 0x22`，ES512 -36 → `0x38 0x23`）；
    `WebAuthn.encodeCose` 委托它；旧 `encodeCoseP256` 删除、测试改调 `encodeCose`。
  - `hashAlgorithmOf` / `sign`：按曲线选 `SHA256withECDSA` / `SHA384withECDSA` / `SHA512withECDSA`。
  - `inferAlgorithm(keyValue)`：从私钥推断曲线（PKCS#8 field size → 曲线 OID → 标量长度兜底；失败回 ES256），供 KDBX 读回用
    （`KPEX_PASSKEY_*` 没有曲线/算法字段 ⇒ 原先把 ES384 标成 ES256、签名用错哈希 ⇒ 验签必败）。
- **`WebAuthn` 参数化**（全部默认 ES256，零回归）：`generateKeyPair(algorithm)`、`parseEcPrivateKey(keyValue, algorithm)`、
  `signAssertion(..., algorithm)`、`signAssertionHash(..., algorithm)`、`fieldToBytes(value, fieldBytes)`。
- **`PasskeyKeyAlgorithm`** 加 `ES384` / `ES512`（`core/model`）。
- **`PasskeyCreateActivity`**：按请求 `pubKeyCredParams` 协商曲线（`PasskeyCreateAlgorithm.negotiate` 纯函数：按 RP 顺序取第一个
  本实现支持的；缺失/空/不支持 → ES256）；`keyAlgorithm = ecdsa.label`、`keyCurve = curveLabel(ecdsa)`（P-256/P-384/P-521）、
  `buildCreateResponseJson(algorithm = ecdsa.coseAlg)`。
- **`PasskeyGetActivity`**：按凭证 `keyAlgorithm`（回退 `keyCurve`）解析私钥与签名 —— 覆盖 Bitwarden 旧数据
  `keyAlgorithm="ECDSA"` 但曲线是 P-384 的场景。
- **`KdbxPasskeyCodec.toCredential`**：用 `WebAuthnEc.inferAlgorithm(privateKey)` 填 `keyAlgorithm` / `keyCurve`。
- 测试：`WebAuthnEcCurveTest`（ES384/ES512 生成+验签、COSE 负整数头、ES384 存储态+浏览器哈希端到端、曲线推断 + keyCurve 名称解析）；
  `PasskeyCreateAlgorithmTest`（RP 顺序、跳过不支持、缺失退回、label 映射）。

## 2. 未做 / 边界

- **其它算法族**（EdDSA / RSA-256）不做：不是曲线参数化，需要新密钥生成/编码/签名分支。
- Passkey PRF 扩展（跨设备 `prfAlreadyHashed`）仍不在范围。
- `SavePasskeyDialog`（手工录入）仍默认 ES256（无请求上下文，不需协商）。
- 真机验证需要在声明 ES384 的 RP 上用 Chrome 跑一次真实注册+登录（JVM 单测只覆盖签名数学）。

## 3. 验证

- `:core:common:detekt` / `:app:detekt` / `:data:kdbx:detekt` 通过；
- `:core:common:testDebugUnitTest` / `:app:testFullDebugUnitTest` / `:data:kdbx:testDebugUnitTest` /
  `:core:model:testDebugUnitTest` / `:data:bitwarden:testDebugUnitTest` 全绿；
- `:app:lintFullDebug` BUILD SUCCESSFUL；静态门禁全绿（孤儿字符串 116 不变）；
- 提交 `fb548525` 推 `main`；CI 结果见 §4。

## 4. CI & preview

- `Android CI (Debug)` run `51681339076` **success**（06:50–06:59 GMT+8）；`preview` prerelease 更新为
  `Vaultix-fb54852.apk`（7.53 MB，target `fb548525`），同签名可覆盖安装。
