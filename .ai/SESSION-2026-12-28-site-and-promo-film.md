# SESSION 2026-12-28 · 官网紫罗兰改版与 Remotion 宣传视频

> 本篇回答：新版宣传网页和宣传视频在哪、怎么改、怎么重渲，以及上线验收结论。
> 前置：同日紫色摘要卡 UI 落地见 `SESSION-2026-12-28-purple-summary-cards.md`。

## 一、交付物与上线状态

| 项 | 位置 | 状态 |
|---|---|---|
| 新版官网 | `site/index.html`（`https://vaultix.valkjin.top/`） | 已推送 `main` 并部署成功 |
| 竖屏成片（9:16 朋友圈版） | `promo/out/final/Vaultix-promo-9x16.mp4`（7.71MB）、`site/assets/promo-vertical.mp4` | 已上线并可下载；已推入手机 `DCIM/Camera/` 相册媒体库 |
| 横屏成片（16:9 官网版） | `promo/out/final/Vaultix-promo-16x9.mp4`（7.41MB）、`site/assets/promo-wide.mp4` | 已嵌入官网播放器，线上实测带声播放正常 |
| 海报与 OG 分享图 | `site/assets/promo-poster.jpg`、`site/assets/og.jpg`（替换旧吉祥物图） | 已上线 |
| 宣传视频工程源码 | `promo/`（Remotion 4.0.552，React 18） | 已提交 main；详见 `promo/README.md` |

## 二、视频规格与隐私处理

- **规格**：两版均 36.01s、30fps、H.264 High Profile、`yuv420p`（BT.709 `tv` 范围，`+faststart` 流式封装）、AAC 48kHz 双声道；配乐响度 -13.0 LUFS、真峰值 -1.2 dBFS。
- **配乐**：`promo/scripts/generate-music.mjs` 纯代码合成 120 BPM 电子配乐与转场 whoosh/riser 音效（输出 WAV 被 `.gitignore` 忽略，运行 `npm run music` 生成）。
- **卡点**：`src/Root.tsx` 序列帧数 `[130,200,200,200,200,250]`、转场 20 帧，使 5 个转场中点精确落在 4/10/16/22/28s 鼓点上。
- **6 个分镜**：折纸 V 品牌登场 → 双生态与原地切库抽屉 → 自动填充/TOTP/Passkey 矢量演示 → 验证码倒计时与卡包 → 安全中心与五档主题 → 收尾 CTA 与真二维码。
- **隐私红线**：
  - 自动填充与 Passkey 不用真实第三方 App 录屏，全部矢量样机 + 虚构 `demo@valkjin.top` / 演示码 `482 913`。
  - 截图中含私有库名 `valk.kdbx` 的部分绝不入库：库管理只取上半张（`violet-06-vault-mgmt.webp`），切库抽屉用矢量重绘（`Scene2Ecosystem.tsx`），原始含私有库名的 `violet-05-switch.webp` 已从 `site` 与 `promo` 资源目录删除。
  - 结尾二维码指向 `https://github.com/Chaniug/Vaultix`（H 级纠错），已用 `jsQR` 在 MP4 抽帧中实测解码成功。

## 三、重渲与工具链关键经验

1. **必须指定本机浏览器渲染**：Remotion 默认从 Google CDN 下载 `chrome-headless-shell`（~120MB），本机实测 6 分钟只下 13MB 卡死。已在 `remotion.config.ts` 与脚本设 `browserExecutable = C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe`，跳过下载后单版 1080 帧约 5 分钟渲完。
2. **npm 11 拦截 postinstall**：首次 `npm install` 后需执行 `node node_modules/esbuild/install.js`。
3. **Remotion 输出默认 `yuvj420p`**：直接发微信/iPhone 易色偏，须用 `promo/README.md` 中的 ffmpeg `scale=in_range=full:out_range=tv` 命令转标准 `yuv420p` BT.709。
4. **字体**：`@fontsource/noto-sans-sc/chinese-simplified-{400,500,700,800,900}.css` 单文件全简体字库；`src/Root.tsx` 的 `FontGate` 用 `delayRender` 等字体就绪再渲染。
5. **adb push 到手机 `/sdcard`**：git-bash 必须 `export MSYS_NO_PATHCONV=1`，并用 `am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE` 触发相册索引（`content query --projection` 多列参数在荣耀上解析有坑，省略 projection 本地过滤最稳）。

## 四、仍由用户手动完成的 GitHub 侧小事

1. **Social preview 上传**：GitHub 无公开上传 API，图在 `Docs/assets/social-preview.png`（1280×640，425KB），在 `Settings → Social preview` 上传即可。
2. **Wiki 首次初始化**：GitHub 须先在网页保存第一页 `Home`（`https://github.com/Chaniug/Vaultix/wiki/_new`），生成 `.wiki.git` 后在本地执行 `bash scripts/sync-wiki.sh` 即可一次性推送 `Docs/wiki/` 下 9 篇分篇与侧边栏。
