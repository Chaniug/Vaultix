# SESSION 2026-12-29 · v0.16.0 正式版发布与 V2 宣传片交付

> 回答什么问题：v0.16.0 发了什么、怎么发的、宣传片 V2 在哪、还剩哪些用户侧网页动作与代码待办。

## 一、v0.16.0 发布事实（已核验）

- **正式版 Latest**：`Vaultix v0.16.0`，tag `v0.16.0` → 提交 `e54f309e`（`rele` 分支），非草稿、非预发布。
- **发布方式**：`VERSION` bump 到 `0.16.0`（commit `1553730b`）推 `main` 后，在 GitHub 远端创建并合并 PR #43（`main → rele`），触发 `Android Stable Release`（run `52331201451`）一次全绿。
- **本地产物**：`Vaultix-v0.16.0.apk` **7,988,990 B**（约 7.62 MB）+ `checksums-sha256.txt`；下载页 `https://github.com/Chaniug/Vaultix/releases/tag/v0.16.0`。
- **签名一致性**：本地 R8 包签名指纹 `7e6c8c07…1fd8`，与 v0.15.7 完全一致（可无缝覆盖安装）。
- **发版前三关（本地分开单跑全绿）**：`./gradlew.bat detekt` → `:app:testFullDebugUnitTest`（全量）→ `:app:assembleFullRelease`（含 R8 + `lintVital`）。
- **更新说明**：人工撰写 `Docs/release-notes/v0.16.0.md`（发版流水线优先采用它，未贴内部流水账）。
- **装机说明**：用户明确「我自己去下载」，未代装机；下一棒不要主动 `adb install` 覆盖用户环境。

## 二、本版相对 v0.15.7 的用户可感知内容

1. 新增第 5 档 `VIOLET` 紫罗兰色板；外观页改摘要卡色点直选（自动关动态取色），去掉主题/色板两个弹窗。
2. 权限、网盘账号、自动填充、安全中心、锁与安全（含剪贴板内嵌时长）、密码库管理共 7 处落地 L2 紫雾摘要卡与卡内快捷动作。
3. 主界面「切换密码库」改为原地底部抽屉 `VaultSwitchSheet`（不再清栈跳列表页），支持抽屉内设默认（只改默认、不切当前浏览库）。
4. 自动锁定改为 C1 独立二级页（全胶囊流、内嵌门禁开关卡与内嵌自定义分钟，删旧弹窗）。
5. KDBX：写回基线在干净缓存与上传成功时收敛；预热改订房钥匙解锁流覆盖 Never 后台恢复并让位前台切库；手动填充按活跃库判锁。
6. 自动填充：`et_code` 等独立 `code` 词元识别为 OTP（带邮编/卡码/邀请码负面词排除）。

## 三、宣传片与官网现状

- **V1「深空紫晶」36s**：已上线官网 `site/assets/promo-wide.mp4` 与 `promo-vertical.mp4`。
- **V2「棱镜白昼」40s（最新交付）**：
  - 竖屏 9:16（发朋友圈）：`promo/out/final/Vaultix-promo-v2-9x16.mp4`（6.1MB），并已推入手机相册 `DCIM/Camera/Vaultix-promo-v2-9x16.mp4`。
  - 横屏 16:9：`promo/out/final/Vaultix-promo-v2-16x9.mp4`（5.3MB）。
  - 源码在 `promo/src/v2/`，共享时间表 `promo/src/v2/timeline.json`（画面与配乐音效读同一份帧表）。
  - 白色实机素材在 `promo/public/shots/white-*.webp`；⚠️ 重抓素材时**禁止拍含 `valk.kdbx` 的切库抽屉**，库管理页须裁切掉「全部密码库」列表区。
- **官网**：`https://vaultix.valkjin.top/` 已改版上线（`site/index.html`）。⚠️ 官网当前嵌入的是 **V1 横屏视频**；若用户后续要把官网播放器也换成 V2 横屏，只需替换 `site/assets/promo-wide.mp4`（以及可选 `promo-vertical.mp4`、海报 `promo-poster.jpg`）并推 `main`。

## 四、剩余事项（接力防误做）

1. **用户侧网页动作（AI 无权限直接完成）**：
   - GitHub Settings → Social preview 上传 `Docs/assets/social-preview.png`（用户表示手动处理；若用户改主意且 Edge 开着已登录 GitHub，可用浏览器工具代传）。
   - 打开 `https://github.com/Chaniug/Vaultix/wiki/_new` 直接 Save 一次 `Home` 初始化 `.wiki.git`，随后本地运行 `bash scripts/sync-wiki.sh` 推送 `Docs/wiki/` 下 9 篇分篇（源码已在 `main`，`bd5bf2c5`）。
2. **代码真待办（见 `Docs/progress/next-steps.md`）**：
   - P0：KDBX 批 3 的 **`3B` 三方合并**（只做 3B，3A 已否决）：M1 纯 `KdbxMerger` + ≥25 用例 → M2 双卡对比 + `<History>` → M3 CAS 回写（绝不 `force`）。
   - P2.5：WAL 后台落盘编码自检轻量化 + 写后读回分级异步核验（`sync` 开头 `stat` 分流闸保留，不删）。
   - 真机复验 `et_code`：用户去电影猎手第 3 个框点一下看是否按验证码识别（规则与单测已随 v0.16.0 发布）。

## 五、本轮踩坑备忘

- **CI Python 门禁必须按 YAML 原文全量跑**：12-27 拆出 `pushSingleOperation` 后，`check_bitwarden_revision_baseline.py` 与 `check_http422_policy.py` 因只在 `flushPending` 里找锚点而假红；两个脚本均已改为认 `flushPending` 或 `pushSingleOperation` 并补齐变异自测（基线自测 13/13、422 全过）。**本地手抄脚本清单曾被 `head -30` 截断漏掉 422 脚本**——以后改 `BitwardenSyncService` 必须按工作流 YAML 原文逐条执行所有 `python3` 门禁。
- **Remotion 渲染**：必须设 `browserExecutable` 指向本机 Edge（默认下载 Google headless-shell 极慢）；成片需 ffmpeg 转 `yuv420p` + BT.709 + `+faststart` 再发微信。
