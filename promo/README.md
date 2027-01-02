# Vaultix 宣传视频工程（Remotion）

## 当前版本：V4「七色一库」（2027-01-02）

- `PromoV4Vertical`：1080×1920（9:16，30fps，52 秒），竖版独立重排。
- `PromoV4Wide`：1920×1080（16:9，30fps，52 秒），发布会级章节配色 + 真机陈列排版。
- 配乐：真实音色（FluidSynth + `FluidR3_GM.sf2`）钢琴/弦乐/低音/钟琴 + 96BPM 干爽节拍。

```bash
sudo apt-get install fluidsynth fluid-soundfont-gm   # 首次准备真实音色库
cd promo
npm ci
python3.11 scripts/generate-v4-music.py             # 生成 public/audio/bgm-v4-52s.wav
node scripts/render-v4.mjs                          # 输出 out/promo-v4-{wide,vertical}.mp4
# 快速预览：STILLS=225,650,975 node scripts/render-v4.mjs  或  ONLY=wide FRAMES=0-150 ...
```

概念、分镜、配色与合规说明见 [`.ai/SESSION-2027-01-02-promo-video-v4.md`](../.ai/SESSION-2027-01-02-promo-video-v4.md)。以下是历史版本（V1）留存说明。

---

用 React + Remotion 代码驱动帧级动画，一次渲染两种画幅：

- `PromoVertical`：1080×1920（9:16，30fps，36 秒），用于朋友圈、视频号、小红书等。
- `PromoWide`：1920×1080（16:9，30fps，36 秒），嵌入官网 `site/index.html`。

## 内容与安全边界

- 素材来自演示库截图（`public/shots/violet-*.webp`）。含私有库文件名的原图不入库：多库切换抽屉用代码重绘为矢量样机，库管理页仅取不含私有库名的上半部分。
- 自动填充与 Passkey 演示全部使用矢量动画样机与虚构演示数据（`demo@valkjin.top`、掩码密码、演示验证码 `482 913`），无真实账号或密钥上屏。
- 结尾二维码由 `qrcode` 生成，指向 `https://github.com/Chaniug/Vaultix`（H 级纠错，中心嵌折纸 V 徽标）。

## 配乐

`scripts/generate-music.mjs` 纯代码合成 120 BPM、36 秒立体声 WAV（含底鼓侧链、锯齿和弦、FM 琶音、riser 与 whoosh，以及分镜切点音效）。输出到 `public/audio/bgm-36s.wav`（默认被 `.gitignore` 忽略，首次克隆后先运行生成）。

分镜切点帧数 `[130, 200, 200, 200, 200, 250]`、转场 20 帧（`src/Root.tsx`），使 5 个转场中点精确落在 `4 / 10 / 16 / 22 / 28` 秒的 120 BPM 小节线上。

## 本地复现

```bash
cd promo
npm install
node node_modules/esbuild/install.js   # 若 npm 拦截了 esbuild 的 postinstall
npm run music                          # 生成配乐 WAV
npm run stills                         # 渲染关键帧样图用于预览检查
node scripts/render-all.mjs            # 渲染两版 MP4 到 out/
```

默认使用本机 Microsoft Edge（`remotion.config.ts` 中 `Config.setBrowserExecutable`），避免 Remotion 从境外 CDN 下载内置浏览器过慢。如需改用 Chrome，替换为 `chrome.exe` 路径即可。

渲染后建议做一次 BT.709 标准色域与 `yuv420p` 封装，确保 iPhone / 微信播放不发灰：

```bash
ffmpeg -i out/promo-vertical.mp4 -vf "scale=in_range=full:out_range=tv:out_color_matrix=bt709,format=yuv420p" \
  -c:v libx264 -preset slow -crf 20 -profile:v high -level:v 4.1 \
  -color_primaries bt709 -color_trc bt709 -colorspace bt709 -color_range tv \
  -c:a copy -movflags +faststart out/final/Vaultix-promo-9x16.mp4
```
