# SESSION 2027-01-02 深夜 · 宣传片 V4「七色一库」— 章节配色 / 真实音色配乐 / 发布会级排版

> 回答什么问题：V3 被否决后 V4 的美术重构、配色系统、配乐方案、素材处理与复现方式。
> 用户原话：「太丑了，配乐也难听」「文字和图片排版不好看，整体效果明显不在第一梯度的档次」「看看 OpenAI / 苹果发布会 / 大厂发布会的那种」「色彩也太单一了，宣传片可不止一种配色搭配，要灵动活泼，视觉冲击力强」「配乐要好听，节奏感明显，不要太电子急促」。

## 1. 灵感拆解与 V4 定位

参考 OpenAI DevDay / Apple 发布会影片的可执行语法（学语法，不抄品牌资产）：

- **一镜一念**：每 5 秒一个章节、一句 ≤10 字标题、一处视觉主体；留白 ≥45%。
- **大字压场 + 紧字距**：横版 112px / 竖版 96–100px 中文标题，字距 `-0.028em`，关键词用章节色点亮；眉题 19px +6px 字距，副文 28px 低明度，只用明度而非字号堆层级。
- **产品即主角**：真机截图放进精细金属边框（`Device`：深钛金属渐变 + 灵动岛 + 柔和投影 + 单束章节色背光），**收敛 zoom ≤1.06**（V3 的 1.24–1.42 暴力放大把界面左右文字裁断，是「丑」的主因之一），靠纵向焦点与真实多机陈列表达层次，不靠满屏光效。
- **色彩不是装饰，是功能本身**：概念「七色一库 / Seven Hues, One Vault」——Vaultix 的动态取色、十二种条目形态、荣耀原生通透天然就是色彩功能，因此按章节切换色彩人格，而非全片一套暗蓝黑；同时避开「网格渐变 + 玻璃卡 + 渐变字 + 居中模糊入场 + 漂浮卡片」的 AI 模板五件套（每幕最多一个包裹层）。

## 2. 章节配色与分镜（52s / 1560 帧 / 30fps / 96BPM，全部落 5s 拍点）

| 幕 | 帧 | 底色 → 重点色 | 标题 | 素材与画面处理 |
|---|---|---|---|---|
| 0 序 | 0–150 | 曜石黑 `#0A0B0F` + 银蓝 `#C9D6FF` | 把秘密，交还给自己 | φ 折纸 V 立起 + 一道四色细光扫过，预告色彩 |
| 1 收纳 | 150–300 | 暖瓷白 `#F7F5F0` + 钴蓝 `#2A4BD7` | 一切，井然有序 | `light/01` 完整宽度展示，左文右机严格分区 |
| 2 一键 | 300–450 | 深靛蓝 `#11224F` + 电光蓝 `#84B8FF` | 轻触，即刻复制 | `dark/14` 详情 + 单次「已复制」胶囊（结果点才给反馈） |
| 3 验证 | 450–600 | 深翡翠 `#06332D` + 薄荷 `#6EE7C8` | 两步验证，一眼即读 | `dark/04` + 30s 矢量进度环 |
| 4 形态 | 600–750 | **紫 `#7A5CFF` / 橙 `#FF7847` / 青 `#13B7C6` / 绿 `#49C47D` 每 1.25s 快切** | 十二种形态，随心而建 | **四机并列陈列**（登录 / 卡包 / 验证码 / 外观），当前色主角推近提亮、其余退后；全片视觉冲击高点 |
| 5 随色 | 750–900 | 粉 `#FCE8F2` → 暖黄 → 薄荷柔光呼吸 + 玫红 `#C2377C` | 它，随你的壁纸而变 | `light/07` 与 `dark/07` 明暗双机错叠 + 四色色板圆点 |
| 6 通透 | 900–1050 | 冰川青 `#E6F5F8` + 深青 `#0E6E80` | 真通透，不是贴图 | `light/13` + `dark/12` 双机，背后橙/紫/青色圆从缝隙透出；角标「荣耀设备 · 开发预览」 |
| 7 安全 | 1050–1200 | 纯黑 `#08090C` + 冷银 `#9EE8FF` | 自检通过，返回码 0 | 350px 金属巨字「0」与 `dark/19` 返回码呼应；「开发预览」角标 |
| 8 承诺 | 1200–1350 | 暖白 `#F8F6F1` + 橙/蓝/绿三色条 | 三个承诺 | `dark/09–11` 三张陈列卡依次升起，`objectFit:cover` 不裁左右文字；「开发预览」角标 |
| 9 落版 | 1350–1560 | 深黑 + 四色收敛 | Vaultix | 四色光带汇入折纸 V 并凝成四颗小点 + 真实 QR + 四色细线，留 2s 安静尾音 |

转场：`ActWipe` 软边章节色光掠过 / 白光开门 / 黑幕连续推入，全部 18 帧（0.6s）踩在 5s 小节线，不做 V3 的折纸撕裂；底部一条随章节变色的细进度线串起全片。**抽帧审查修复**：初版色带在转场中点 `d=0` 有 left 公式跳变（出现 0.6s 整屏纯色空帧），改为 `-80% → 120%` 匀速软边光幕与 `100% → 0% → -100%` 连续黑幕推入。

## 3. 配乐（`scripts/generate-v4-music.py`，彻底弃用电子急促合成）

- **真实音色**：`fluidsynth` + `FluidR3_GM.sf2` 演奏 Acoustic Grand Piano（分解和弦 + 每幕旋律动机）、String Ensemble 1（长音铺底）、Acoustic Bass（稳健四分脉冲）、Glockenspiel（形态幕四色卡点 + 三承诺点缀），开启厅堂混响与轻 chorus。
- **干爽节拍**：Python 叠加低频 kick、木质 rim、轻 shaker，与 96BPM 拍点严格对齐；幕起点一次低频 impact + 0.55s 前 short swell，只在「结果出现」处给重音，不给每个操作塞拍点。
- **情绪弧线**：Cmaj9 → Fmaj9 → Am9 → G6/9 → Fmaj7/G（四色快切）→ Cmaj9 → Em9 → Am9 → Fmaj9 → Cmaj9；RMS 从序章 0.061 渐进升到落版 0.184，50–52s 尾音自然衰减，峰值 0.929。
- **声画同源**：MIDI tick 换算 `t * 480 / BEAT`（480 ticks = 1 quarter，BEAT=0.625s）；**踩坑记录**：初版误写 `t * 480`（按 1s=480 ticks），把 52s 乐谱压成 32.5s、153.6BPM，FluidSynth 提前在 36.8s 收尾且与画面完全错位；修正后乐器与 5s 网格零误差。
- 输出 `public/audio/bgm-v4-52s.wav`（48kHz 立体声 9.6MB，gitignore；`*.mid` 亦忽略；克隆后先跑 `python3.11 scripts/generate-v4-music.py`，需系统安装 `fluidsynth` 与 `fluid-soundfont-gm`）。

## 4. 工程入口与渲染

- 代码：`promo/src/v4/`（`timeline.json`、`ui.tsx`、`Acts.tsx`、`RootV4.tsx`）；Composition `PromoV4Vertical`(1080×1920) / `PromoV4Wide`(1920×1080) 注册于 `src/index.tsx`。竖版为独立重排，不是横版裁切。
- 渲染：`cd promo && python3.11 scripts/generate-v4-music.py && node scripts/render-v4.mjs`（env：`ONLY=vertical|wide`、`FRAMES=0-150`、`STILLS=225,650,...`、`SCALE`）。浏览器用 Remotion 自管 chrome-headless-shell。
- `npx tsc --noEmit` 全绿；关键帧样图逐幕复核并修复：竖版四色幕 `left` 公式误把 1080/2 当居中导致溢出（改 `((isVertical?1080:1920)-total)/2`）、竖版安全页手机底边被裁（w 560→480, top 960→870）、落版竖版整体上移、四色幕去除冗余底部标签、Promise 卡改用 `objectFit:cover`。

## 5. 红线遵守（对照 `.ai/PROMO-VIDEO-HANDOFF-2027-01-02.md` §4）

- 未 P 改截图原文，掩码密码/验证码保持原样；`18-vault-switch` 与 `03-more-menu` 未使用；`light/01` 焦点区只显示「KDBX」类型标题，未暴露私有库名。
- dev 专属画面（09–11、12/13、19）均带极克制「开发预览 · DEV」/「荣耀设备 · 开发预览」角标；荣耀原生玻璃未表述为全机型通用。
- 不覆盖旧素材、不改 `site/` 站图；V4 为增量工程。

## 6. 交付与回填

- 成片：`promo/out/promo-v4-wide.mp4` / `promo-v4-vertical.mp4`（h264 yuv420p + aac 256k，CRF 20）；封面 `poster-v4-wide.jpg` / `poster-v4-vertical.jpg`。
- 已上传用户云库「我的资料」：横版 https://www.workbuddy.cn/space/d/9pR9IPqNaPIWcPMPRqim7D 、竖版 https://www.workbuddy.cn/space/d/YypKytzDLLf4Bjh4T8SgRA 、横封 https://www.workbuddy.cn/space/d/G8tY9cYfBkhI0J0z2SZnHO 、竖封 https://www.workbuddy.cn/space/d/I5wGoKVzKYHdfbEgKK0UaO 。GitHub 推送状态回填于 `.ai/README.md` 最新状态。
