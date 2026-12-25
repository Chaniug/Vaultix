# SESSION 2026-12-25 · v0.15.3 稳定版发布

> 用户：「修复好了。准备发一个 release 吧」——深色 / 纯黑玻璃观感修复后的正式稳定版。

## 发布内容

v0.15.2 之后 20 个提交（含 8 个功能/修复）：
- 深色 / 纯黑玻璃观感修复（`8adb8eda` / `c66999f8` / `3712ae0c` / `73ef10ec`）
- 顶栏透明 + 渐变色着色；OLED 纯黑不再屏蔽顶部模糊；通行密钥/详情/文件夹页顶部模糊（`1f07c35f` / `c66999f8` / `8adb8eda`）
- 装饰玻璃材质抽公共（`ad0a9ad6`）
- Passkey ES384/ES512 曲线参数化（`fb548525`）
- 生物识别不可用原因细分（`1f07c35f`）
- 底栏 Haze 样式 shape / 按压像素修正；preview 改 release 优化档（`b255d4f7`）

## 发版操作

1. `VERSION` 0.15.2 → 0.15.3；手写 `Docs/release-notes/v0.15.3.md`；提交 `fc829f17` 推 `main`。
2. `rele` 与 `main` 已分叉（上次 v0.15.2 是在网页合入，`fd194585` 不在 main 父链上）：
   在 `fd194585` 上 `--no-ff` 合并 `fc829f17` 得 `a1c8da5f`，推送 `rele`（非快进，必须带合并提交）。
3. 触发 `Android Stable Release` run `51695854140` → **success**（约 7m55s）。

## 发布结果（API 实证）

- Release：`v0.15.3` → `Vaultix v0.15.3`，非 prerelease，**Latest**（`/releases/latest` 指向它），
  tag `v0.15.3` 指向 `a1c8da5f`。
- 资产：`Vaultix-v0.15.3.apk` **7,863,078 B（7.5 MB，混淆）** + `checksums-sha256.txt`。
- APK SHA-256：`6618c2b911da5bcf22aea600a155d2c00e51a4393f43740399fd00e7c68c87f6`
- 签名：`CN=Vaultix, O=Vaultix`，指纹 `7e6c8c07…c1fd8`（与 v0.15.2 同，可覆盖安装）。
- 发布正文正确采用手写 `Docs/release-notes/v0.15.3.md`（`Using handwritten notes`），含来源证明段。
