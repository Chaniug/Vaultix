# SESSION 2027-01-02 晚 · 宣传片 V3「折纸的光」— 全新概念 / 新配乐 / 真机素材

> 回答什么问题：V3 宣传片的概念、分镜、工程入口、渲染方式、红线遵守与后续接力。
> 需求（用户原话）：配乐好听、动画演示功能、震撼转场、「要有自己的审美，不要套老模板」。

## 1. 概念与视觉语言（为什么不重样）

- **概念「折纸的光 / Fold of Light」**：一条光贯穿 48 秒——开场是折纸 V 的折痕光，中段化作复制涟漪 / 倒计时光条 / 卡面扫光，结尾回流合拢成 V。**转场全部从品牌本体生长**：画面像纸被对折合拢（`FoldOutTail`，双半屏 rotateY + 折缝亮边）、穿越放大（`ZoomThroughTail`，配 list→detail 的「一镜到底」）、冲击进入（`FoldEnter`，缩落 + 一瞬白闪）。不复用 v1 的甩镜/景深叠化、v2 的白昼硬切。
- **视觉基调**：暗场（深空蓝黑 `#05070F→#10173A`）+ 品牌三色（底 `#1A295E` / 背光 `#6B88D0` / 受光 `#FFFFFF`）+ 真机截图以 **rim light 玻璃悬浮层**（`GlassShot`：光边 box-shadow + 微倾 perspective + 屏幕斜向流光）呈现，配 **Apple 式超大字宣言**（逐字砸落 `BigWords`）与竖排工业注脚（`SideNote`）。
- **「动画演示功能」**：全部用矢量浮层在真实截图上演示，**不改素材原文**（红线）：列表卡片落位 + 光标点卡 → 穿越大卡直达详情（一镜到底）；票券撕口亮光 + 复制涟漪「已复制」；TOTP 矢量倒计时条 + 30s 环形表盘（数字保持素材掩码语义）；表单打字机（演示账号 `demo@valkjin.top`，与素材 README 同源虚构）+ 强密码生成条；外观 **light↔dark 分屏光刃擦除** + 动态取色徽章「随你的壁纸而变」（`#4162C9`）。

## 2. 分镜（48s / 1440 帧 / 30fps / 120BPM，全部落 30 帧半小节网格）

| # | 段 | 帧 | 大字宣言 | 亮点 |
|---|---|---|---|---|
| 1 | fold 折·启 | 0–150 | 把密码，放回自己手里 | φ 黄金三角标注一闪、V 两翼 spring 合拢、双冲击环 |
| 2 | list 主界·序 | 150–300 | 一切密码，尽收眼底 | 卡片落位 + 光标点卡 + 穿越退出 |
| 3 | detail 一镜到底 | 300–450 | 一键复制，零打扰 | 撕口亮光、双复制涟漪、长图下摇 |
| 4 | totp 验证码 | 450–540 | 两步验证，一眼即读 | 矢量倒计时 + 环形表盘 |
| 5 | wallet 卡包 | 540–630 | 卡与身份，都在手边 | 3D 浮起 + 磁条扫光 |
| 6 | add 新建 | 630–720 | 十二种形态，一触即建 | 琉璃色斑径向绽放（全片最彩） |
| 7 | form 录入 | 720–810 | 录入，也可以很轻 | 打字机 + 强密码条 |
| 8 | appearance 外观 | 810–930 | 它随你的壁纸而变 | 分屏光刃擦除 light↔dark |
| 9 | honor 荣耀玻璃 | 930–1050 | 真·跨窗通透，不是贴图 | **真实 backdrop-filter 玻璃浮层** + DEV 角标 |
| 10 | security 安全 | 1050–1140 | 每一台设备，都被认真对待 | 「0」巨字 + 环形收满 |
| 11 | story 三句话 | 1140–1290 | 三个承诺 | 引导三连快切 |
| 12 | outro 收·合 | 1290–1440 | Vaultix · 开源 · 免费 | 粒子回流、V 合拢、QR 玻璃卡 |

## 3. 配乐（`scripts/generate-v3-music.mjs`，全新谱写）

- **签名音 `fold`**：带通噪声 500→2600Hz 扫频 + 末端纸咔 —— 11 个转场点各一声，与折页转场同源。
- **结构**：Intro（sub drone + 心跳 kick + riser）→ A（four-on-floor + sub bass + 五声琶音）→ B（+clap/chime）→ **Break（外观段抽 kick 留 pad，`silenceGap` 26.8–27s 真空 0.2s 后 soft impact 重落）** → C（全要素顶点 + snare roll 顶到自检）→ Outro（Am add9 收束 + sub 下坠 + 尾钟）。
- 和声 Am–F–C–G 循环；音色全部合成（saw pad 慢滤波 / 三角 pluck ping-pong / sine pitch-env kick / FM 钟）；输出 `public/audio/bgm-v3-48s.wav`（9.2MB，-1.2dBFS，实测 peak 0.83 / RMS 0.127）。声画共享 `src/v3/timeline.json`（`sfx.*` 帧表），误差 0 帧。

## 4. 工程入口与渲染

- 素材：`Docs/assets/screenshots/promo-2027-01-02/*.png`（真源）→ 预处理裁顶部状态栏 140px → 宽 820 webp q88 → `promo/public/shots/promo012/{light,dark}/`（41 张 2.2MB，只增不覆盖）。
- 代码：`src/v3/`（`timeline.json`、`ui.tsx`、`scenes/Acts1to3|Acts4to7|Acts8to11|OutroAct3.tsx`、`RootV3.tsx`）；Composition `PromoV3Vertical`(1080×1920) / `PromoV3Wide`(1920×1080) 已注册进 `src/index.tsx`。
- 渲染：`node scripts/render-v3.mjs`（env：`SCALE` 缩放、`ONLY=vertical|wide`、`FRAMES=0-300` 小样）。**浏览器必须用 Remotion 自管 chrome-headless-shell**（沙箱 google-chrome 已移除 old headless，显式传路径会启动失败）；v2 脚本里硬编码的 Windows Edge 路径在沙箱不可用。
- 产物：`promo/out/promo-v3-vertical.mp4` / `promo-v3-wide.mp4`（h264 yuv420p + aac 256k，CRF 20/21）。

## 5. 红线遵守（对照 PROMO-VIDEO-HANDOFF §4）

- 未 P 改截图原文：TOTP 数字保持 `300 ***` 掩码态，矢量条只是叠加在原进度条位置；密码掩码未动。
- `18-vault-switch`（含库名）与 `03-more-menu`（仅浅色）**未使用**；演示库信息只出现素材同源的 `demo@valkjin.top`。
- dev 专属画面（12/13/19/09–11）在荣耀段挂「开发预览」琥珀角标。
- `MANAGE_EXTERNAL_STORAGE`、真实库名等敏感内容零出现。

## 6. 门禁与状态

- `npx tsc --noEmit` 全绿（修复：SideNote frame 自取、Acts4to7 缺 EN import、FoldRing 局部帧 hack、`interpolate` 4 参误写、music `sfxWhoosh` 的 `r_` 函数误用导致 peak NaN）。
- 渲染验证与成片见 §7 回填。

## 7. 渲染结果（已回填 2027-01-02 21:50）

- 小样 `out/preview-v3-vertical.mp4`（300 帧 / scale 0.5，用于查黑屏 bug）
- **成片** `out/promo-v3-vertical.mp4`（1080×1920 / 48.0s / 8.2MB）与 `out/promo-v3-wide.mp4`（1920×1080 / 48.0s / 7.0MB），h264 + aac 256k
- 封面 `out/poster-v3-vertical.jpg`（折纸 V 落定帧 4.1s）、`out/poster-v3-wide.jpg`（琉璃绽放帧 22.6s）
- 逐帧亮度审查 + 5 帧人工复核：修复了 **FoldOutTail 尾缀误用（不透明 children 盖全场 → 全黑）**、list/appearance/security 三幕大字压截图（截图下移缩小 + 字号微降）、FoldRing 局部帧 hack、`interpolate` 4 参误写、`sfxWhoosh` peak NaN。
- 成片与封面已上传用户云库「我的资料」；`out/` 与 `public/audio/*.wav` 已 gitignore（WAV 可用 `node scripts/generate-v3-music.mjs` 确定性再生，克隆后先跑配乐再渲染）。
