# 宣传视频素材与制作接力 — 2027-01-02

> 回答什么问题：**后续 AI 要做 Vaultix 宣传视频 / 宣传动画时，素材在哪、每张图能演什么、哪些不能乱用、现有工程怎么接。**
> 素材真源：`Docs/assets/screenshots/promo-2027-01-02/`（索引 + 逐张说明见该目录 `README.md`）。
> 已有视频工程：`promo/`（Remotion，9:16 与 16:9 双画幅）；官网：`site/index.html`。

## 1. 素材清单（本次新截，浅 + 深两套）

- `light/` 21 张 PNG、`dark/` 20 张 PNG（1256×2760，真机实拍，未压缩；深色缺 `03-more-menu`，因荣耀原生玻璃 ⋮ 菜单在深色下兼容问题未完善，用户要求不保留该图）。
- `preview-light.jpg` / `preview-dark.jpg`：6 列缩略拼图（总览挑图用）。
- 文件名一一对应，**浅色 ↔ 深色可同帧交叉淡化**（同一设备、同一布局、仅主题不同）。
- 设备 HONOR BKQ-AN00（MagicOS）、dev 预览版 `0.20.0`（19000→20000 级别，versionCode 20000）、
  动态取色开启（壁纸主色 `#4162C9`）、演示库 `Vaultix-Demo.kdbx`（虚构数据；密码已掩码）。
- 截取时间 2027-01-02 19:43–19:56。状态栏时间/电量是真实的，做片请裁掉顶部 ~130px 或叠自定义状态栏。

| 文件 | 一句话 | 视频用法 | dev 专属 |
|---|---|---|---|
| `01-items-list` | 主列表（KDBX 库、散卡、彩色站点图标、玻璃底栏） | 开场主画面 / 列表滚动 | |
| `02-display-options` | 条目显示面板（分组/卡片/图标） | 自定义能力特写 | |
| `03-more-menu` | ⋮ 菜单（库身份、回收站、文件夹、同步/切库/锁定三连条） | 管理/安全段落；**仅浅色** | |
| `04-totp-codes` | 验证码页（TOTP 倒计时条 + 下一组） | 2FA 镜头 | |
| `05-card-wallet` | 卡包（银行卡 + 身份卡） | 卡包/身份段 | |
| `06-settings` | 设置首页（库状态卡 + 密码库与安全 + 外观 + 数据） | 功能总览 | |
| `07-appearance` | 外观设计（主题/主题色/动态取色/材质） | 主题与材质核心；浅深交叉淡化 | |
| `08-developer-settings` | 开发者设置·环境测试（荣耀玻璃/自检/过渡/保持不锁/日志） | 工程匠心/彩蛋 | ✅ |
| `08b-developer-settings-bottom` | 开发者设置下半（实验室占位 / 待上线：引导预览） | 同上 | ✅ |
| `09-onboarding-1` | 引导第 1 页：只有你打得开 | 开场品牌故事 | ✅ 预览 |
| `10-onboarding-2` | 引导第 2 页：云端+本地 双库 | 双引擎理念 | ✅ 预览 |
| `11-onboarding-3` | 引导第 3 页：浏览器自动填充 | 自动填充/收尾 | ✅ 预览 |
| `12-honor-glass-preview` | 荣耀原生液态玻璃体验场（琉璃色板/控件） | 荣耀合作/通透材质 | ✅ |
| `13-honor-cross-window-dialog` | 跨窗通透弹窗（独立 Window 真通透） | 视觉锤/技术亮点 | ✅ |
| `14-detail` | 详情首屏（月台票券 HERO + 复制按钮） | 详情/票券设计 | |
| `15-detail-lower` | 详情下半（网址/2FA/备注） | 长页滚动 | |
| `16-add-sheet` | 「+」新建面板（彩色琉璃卡） | 转场爆发点 | |
| `17-item-form` | 新建条目表单 | 录入流程 | |
| `18-vault-switch` | 切换密码库（3 库已解锁） | 多库/双引擎；⚠️ 含库名 | |
| `19-security-self-check` | 设备与触控安全自检（返回码 0） | 安全背书 | ✅ |
| `20-shared-view-preview` | 无缝动画预览（3 张模拟卡） | 转场能力 | ✅ |

## 2. 品牌与现有工程事实（做片先对齐）

- **图标**：折纸 V 按黄金比例重制（2027-01-02）：108 画布、包围盒 34×34、面积质心 (54,54)、
  墨阱 = 36° 黄金三角（顶 52.125 / 尖 65.125 / 底 8.45）。色阶 φ：受光 `#FFFFFF`、背光 `#6B88D0`、
  底 `#1A295E`。矢量源 `site/assets/vaultix-icon.svg`、`app/src/main/res/drawable/ic_launcher_*.xml`；
  公式生成脚本 `tools/icon/generate_launcher_icon.py`；官网 06 章有「滚动折叠」演示可直接借用思路。
- **dev 标识**：debug/preview 包图标 = V 下方琥珀 `#FFB74D` 胶囊 + 深蓝描边 `D E V`
  （`app/src/debug/res/drawable/ic_launcher_foreground.xml`）。截图里的 DEV 是在 launcher 图标上，
  截屏不包含桌面图标；若片头要展示 DEV 包，可另行用 SVG 渲染或告诉用户补拍桌面。
- **App 内品牌色**：动态取色开启时 primary 跟随壁纸（本次演示主色 `#4162C9`）；
  字体沿用系统 Sans（官网/Remotion 侧用 Inter + Noto Sans SC）。
- **官网 `site/index.html`**：已有 3D 环形轮播、速度仪表盘、滚动折叠 φ 图标舞台、暗色工艺段；
  做视频可参考其配色（暖白/墨黑/印紫）与动效语言，**不要把网页整段录屏当实机**。
- **Remotion 工程 `promo/`**：`src/Root.tsx` 里 `PromoVertical`(1080×1920) 与 `PromoWide`(1920×1080)，
  36s、30fps、分镜切点 `[130,200,200,200,200,250]`、转场 20 帧（落 120BPM 小节线）；
  素材原有 `public/shots/{violet,white}-*.webp`（紫罗兰/白色主题）；配乐 `npm run music` 合成。
  新素材可复制到 `promo/public/shots/` 后按同结构做 `fpv-*` 场景。

## 3. 建议分镜（把新截图用起来）

> 9:16 竖版优先；16:9 横版可保留同顺序、左右分栏（左信息右手机）。

1. **0–4s 品牌开场**：折纸 V 折叠成形（参考官网 06 章 / VaultixFoldedV 动画）→ 标题 + 一句话。
   可用 `09-onboarding-1` 淡入做氛围底。
2. **4–10s 主界面**：`01-items-list` 从列表滚动到停住；叠 `03-more-menu` 弹出演示「锁定/切换」。
3. **10–16s 条目体验**：`14-detail` →（向下滚到 `15-detail-lower`）→ 回弹到 `04-totp-codes`（倒计时条
   动起来）→ `05-card-wallet` 卡片浮起。
4. **16–21s 录入与整理**：`01` 点中央 `+`（配 `16-add-sheet` 爆发转场）→ `17-item-form` 输入 →
   回弹 `02-display-options` 展示分组。
5. **21–27s 外观与材质**：`07-appearance` 做 **light ↔ dark 同帧交叉淡化**；`06-settings` 轻推。
6. **27–32s 荣耀原生玻璃（技术亮点）**：`12-honor-glass-preview` 色板横移 + `13-honor-cross-window-dialog`
   叠化；可加「开发预览」角标。
7. **32–36s 工程/安全收束**：`19-security-self-check`（返回码 0 高亮）→ `20-shared-view-preview` 卡片 →
   折纸 V + 下载信息 / 仓库二维码（沿用 `promo/src` 的 QR 方案，指向 `https://github.com/Chaniug/Vaultix`）。

若做「开发版彩蛋」独立短片：`08` → `08b` → `09/10/11` → `12/13` → `19/20`，配文强调「仅预览版可见」。

## 4. 使用红线（务必遵守）

- **不得伪造真实数据**：演示条目密码保持掩码，TOTP 不许补全成看起来真实的码；需要动效时在素材外加
  矢量遮罩/进度条，不要 P 改原文。
- **`18-vault-switch` 含库名**（Bitwarden / Vaultix-Demo.kdbx / valk.kdbx）：对外公开前若用户未确认，
  给库名打码或替换为演示名；`01/03/06` 里的 `Vaultix-Demo.kdbx` 也按同一原则处理。
- **dev 专属画面**（`08*`、`09–13`、`19`、`20`）：正式发布向的视频请打「开发预览」标注；不要把
  「开发者设置」描述成正式版功能。
- **荣耀原生玻璃**只在配备荣耀通透材质的设备上出现；不要把 `12/13/20` 说成全机型通用能力。
- **不覆盖旧素材**：原有 `promo/public/shots/*.webp` 与 `site/` 站图不要动；新素材是增量。

## 5. 还缺什么（建议补拍 / 告诉用户）

- 动态素材（本次只有静帧）：底栏透镜拖动（含从验证码滑过 `+` 到设置的同帧同步）、`+` 面板弹出动画、
  条目卡片 → 详情一镜到底、主题切换瞬间、荣耀原生玻璃色板滑动。
- 桌面图标特写（φ 图标 + dev 吊牌）需在手机桌面截屏/录屏。
- 采集方式：dev 预览包 + `adb exec-out screencap -p`（静帧）/ `adb shell screenrecord`（录屏）；
  用户已确认截图期间可以代操作手机，但发布前需再请用户核对敏感信息。

## 6. 交接状态

- 本批截图与 `README.md`、`preview-*.jpg` 已随本次 commit 推送到 GitHub `main`。
- 未改动 `promo/`、`site/` 与 App 源码；仅新增素材与文档。
- 后续若素材有更新：改 `Docs/assets/screenshots/promo-YYYY-MM-DD/` 并在本文件追加一节，不要删旧目录。
