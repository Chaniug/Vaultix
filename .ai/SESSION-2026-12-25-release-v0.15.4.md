# 2026-12-25 · v0.15.4 正式版发布与宣传片

> 本章回答什么问题：v0.15.4 怎么发的、产物校验和与签名是什么、宣传视频怎么做的。

## 1. 发版结论（这章回答：版本、分支、产物）

- 用户拍板版本号 `0.15.4`（而非 0.16.0）；`VERSION` 由 `0.15.3` bump 到 `0.15.4`（commit `3164cf56` 推 main）。
- `rele` 从 `a1c8da5f` 合入 `origin/main`（`--no-ff`）得 `6a9685c5` 并推 `rele`，触发
  `Android Stable Release` run `51807058807` **success**。
- 产物：`Vaultix v0.15.4` 已为 Latest；`Vaultix-v0.15.4.apk` **7,885,218 B** +
  `checksums-sha256.txt`（86 B）。
- APK SHA-256：`a40c2ccf688a1e7ffe0580a051325d72acd3e2b2ea4e2e809d93ebf453764e9a`
  （与 checksums 一致）。
- 签名：`CN=Vaultix, O=Vaultix`，SHA-256 指纹
  `7e6c8c073d0c1a3b8fd8acf6e5d070acd73fdaf2986ca717de27183f395c1fd8`
  —— 与 v0.15.3 完全一致，**可直接覆盖安装**。

## 2. 本版包含的主要改动（这章回答：相对 v0.15.3 有什么）

- 自动填充 P0：内联呈现（`androidx.autofill:autofill:1.3.0`）、Firefox 全渠道名单对齐、
  TOTP 随 `FillResponse` 直填（去 `MODE_COPY_TOTP` 认证回灌）、`AutofillConfigCache` 冷路径预热 +
  新请求取消旧请求、设置页状态误报与按钮点不动修复。
- 视觉：深色玻璃 B 版（薄色相 + 边缘光）定稿、顶栏温和降亮、默认冷净白色板、底栏按钮三态、
  底栏稳定底色、按住局部放大镜（四层尺寸契约 + 零重组 + 中央「+」正圆去双弧线 + 测量隔离）。
- 文案与资产：16 条文案优化、生成器紧凑钥匙徽记、演示 KDBX 库、README 英文版与真机截图替换、
  官网统一 `https://vaultix.valkjin.top`。
- CI：DEV preview 回 `assembleFullDebug`（最快出包），`release.yml` 未动。

## 3. 宣传片（这章回答：成品在哪、怎么做的）

- 成品：`D:/Vaultix/build/promo-frames/vaultix-promo-0.15.4.mp4`
  （1080×1920 竖屏，H.264 / yuv420p，20.2s，24fps，2,569,892 B；**未入库**，属可再生成素材）。
- 素材：DEMO 库真机高清截图 6 张（`build/promo-frames/01-vaults.png` ~ `06-settings.png`），
  全部为假数据，无真实凭据；⚠️ 抓素材前必须确认手机当前库是 `Vaultix-Demo.kdbx`，
  曾误抓到用户自己的 `valk.kdbx`（已弃用重抓）。
- 分镜：片头 2s（Vaultix / 双生态定位 / v0.15.4）→ 6 镜头各 2.6s（列表、新建玻璃面板、
  条目详情、卡包、验证码、自动填充设置）→ 片尾 2.6s（官网 + GitHub + GPL-3.0）。
  手机样机 + 深色渐变背景 + 缓慢推近 1.00→1.045 + 0.32s 淡入淡出。
- 工具链：Python PIL 逐帧 + ffmpeg `libx264`（生成脚本在临时目录
  `C:/Users/chani/AppData/Local/Temp/vx-promo.py`）；国内同类工具可选 Pixso / 墨刀 / Raylight / 剪映套壳。
- 若后续要做带动态交互的宣传片：优先真机录屏 + 剪映套壳，比纯截图套壳更能体现底栏透镜与玻璃光效。

## 4. 发版后待办

- 当前工作区在 `rele` 分支，日常开发需切回 `main`（本轮之后 `rele` 与 `main` 仅差 `--no-ff` 合并提交与 VERSION）。
- 下次发版前务必先 bump `VERSION`，否则 `git tag -f` 覆盖已发布版。
