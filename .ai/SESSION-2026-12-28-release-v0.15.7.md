# 2026-12-28 · v0.15.7 正式版发布存档

> 本章回答什么问题：v0.15.7 怎么发的、产物与签名是什么、相对 v0.15.6 多了什么。

## 1. 发版结论

- 用户拍板：推送本地未推 commit 并补发一次 release。
- `VERSION` 由 `0.15.6` bump 到 `0.15.7`（commit `8a9c0bdc`，推 main；文档随 `270d6bb3` 推送）。
- `main`（`270d6bb3`）CI **双绿**：`Android CI (Debug)` run `52136323818` success、`AI docs consistency` run `52136323783` success。
- `rele` 从 `43ef114b`（v0.15.6）`--no-ff` 合入 `origin/main` 得 **`d6e139d5`** 并推 `rele`，触发
  `Android Stable Release` run **`52136844899` success**。
- **`Vaultix v0.15.7` 已为 Latest**（非 draft、非 prerelease）。
  链接：<https://github.com/Chaniug/Vaultix/releases/tag/v0.15.7>
- 产物：
  - `Vaultix-v0.15.7.apk`：**7,963,570 B**，SHA-256 `18fc2b22b15174dcb96262cb6ed1ce50f792274ed15f2a8ff9c67255c854108f`
    （与远端 `checksums-sha256.txt` 下载核对完全一致）。
  - `checksums-sha256.txt`：86 B。
- 签名：`CN=Vaultix, O=Vaultix`，SHA-256 指纹
  `7e6c8c073d0c1a3b8fd8acf6e5d070acd73fdaf2986ca717de27183f395c1fd8` —— 与 v0.15.5 / v0.15.6 **完全一致，可直接覆盖安装**。

## 2. 相对 v0.15.6 新增的改动

1. **WAL 断电级持久性**（`4dff2e61`）：`FileKdbxWalStore` 落盘改为 `write` → `flush` → `fd.sync` → 原子 `renameTo`（参考 monica-android），
   物理断电极端情况也不丢最后一条已返回 `Queued` 的写入；补真实落盘跨实例恢复测试（`data:repository` 402 全绿）。
2. **Bitwarden / Vaultwarden 同步防丢**（`cb40ed8a`）：
   - Vaultwarden `err!` 默认用 **HTTP 400** 返回 `"out of date. Resync the client..."`，此前落入普通 400 `DEFINITIVE_HTTP_CODES`
     被**弃单删队列**导致改动只留本机；现已读脱敏响应体识别并归入「保留队列」分支（`errorBodyCache` 防二次消费流），普通 400 仍照常弃单。
   - 409 / out-of-date 自动重推参考 keyguard `CipherConflictResolution`「无 Base 不盲推」：仅当服务端 `revisionDate` 与本地行基线相差 **≤1s**
     （Vaultwarden 容差内、无他端新写入）才规范化时间戳字符串重推一次，保留全部本地编辑字段；远端确已被他端改动时留队不覆盖，
     跨同步最多自动试 3 次（`data:bitwarden` 144 全绿）。
3. **解锁页品牌徽记定稿**（`7ff383fb` → `17352551`）：通用盾牌 → 品牌图标 → **无底框镂空折纸 V**（`VaultixFoldedV`）：
   60dp V 本体居中于原 80dp 占位，墨阱离屏 Clear 真透明，深底白+淡蓝 / 浅底深海军蓝+淡蓝自适应。装机调试包 SHA-256 `58c9ffd2…05afe`。
