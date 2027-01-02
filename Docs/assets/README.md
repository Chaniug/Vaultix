# Docs/assets —— README 与仓库展示用的图片资源

> 这些**不是** App 的资源（App 图标在 `app/src/main/res/`）。本目录只服务仓库展示与官网。

| 文件 | 用途 | 规格 |
|---|---|---|
| `vaultix-banner.webp` | README 顶部横幅（折纸 V + 品牌名 + 紫罗兰演示库实拍） | 1280×400 静态 WebP · ≈37 KB |
| `social-preview.png` | GitHub **Social preview**（仓库社交分享卡片） | 1280×640 PNG · < 1 MB（GitHub 上限） |
| `vaultix-icon.png` | App 启动器图标渲染件（由 `ic_launcher_*.xml` 矢量渲出） | 512×512 PNG |
| `screenshots/` | README / 官网 / Banner 内嵌真机截图（`vaults/totp/wallet/add-sheet.webp` 已于 2027-01-02 换为浅色新界面；另有 Banner 模板用的 `home-violet.webp`；演示数据全部虚构） | WebP（628×1380，README 显示宽 180），演示数据全部虚构 |
| `screenshots/promo-2027-01-02/` | **宣传视频素材包**：浅色 + 深色各 21 张真机 PNG（含 dev 专属页）、两张总览、逐张说明 `README.md` | 1256×2760 PNG；接力文档见 `.ai/PROMO-VIDEO-HANDOFF-2027-01-02.md` |

## 品牌标识与色板（2026-12-28 定稿）

- 品牌符号统一为 App 启动器同款**折纸 V**（三片几何：受光面 / 背光面 / 墨阱），
  原生矢量函数见 `app/src/main/java/io/vaultix/vaultix/ui/unlock/VaultixFoldedV.kt`。
- App 原色：深海军蓝底 `#1B2B63`、受光面 `#FFFFFF`、背光面 `#7690D4`；墨阱用 `BlendMode.Clear` 镂空。
- 门面横幅与社交卡采用「深空紫晶」暗底（`#0a0d19 → #131933 → #251940` 渐变 + 紫光晕），
  折纸 V 受光面用纯白、背光面用浅紫 `#C2A9DA`，呼应 App 第 5 档强调色 **VIOLET（紫罗兰，272°）**。

## 重新生成横幅与 Social preview（可复现）

真源模板：`Docs/progress/banner-social-preview-options-2026-12-28.html`。
模板内嵌折纸 V 原生 SVG 路径，右侧手机框引用仓库内 `../assets/screenshots/home-violet.webp`，
所有界面文字与图标均为矢量 / 原生高清截图渲染。

```bash
EDGE="/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe"
HTML="file:///D:/Vaultix/Docs/progress/banner-social-preview-options-2026-12-28.html"

# 1) README 横幅（1280×400）：导出 PNG 后用 PIL 存 WebP（quality=92, method=6）
"$EDGE" --headless=new --disable-gpu --hide-scrollbars --no-sandbox \
  --allow-file-access-from-files --window-size=1280,400 \
  --screenshot=/tmp/banner.png "$HTML?export=p4-banner"

# 2) 官网横幅（1600×500）：同画布用 zoom=1.25 原生重栅格化，不拉伸
"$EDGE" --headless=new --disable-gpu --hide-scrollbars --no-sandbox \
  --allow-file-access-from-files --window-size=1600,500 \
  --screenshot=/tmp/banner-1600.png "$HTML?export=p4-banner&scale=1.25"
# 同步写入 site/assets/vaultix-banner.webp

# 3) Social preview（1280×640，PNG 保存后确认体积 < 1 MB）
"$EDGE" --headless=new --disable-gpu --hide-scrollbars --no-sandbox \
  --allow-file-access-from-files --window-size=1280,640 \
  --screenshot=Docs/assets/social-preview.png "$HTML?export=p4-social"
```

## ⚠️ Social preview 需要在仓库设置里上传（GitHub 无公开 API）

仓库 → **Settings → General → Social preview → Upload an image**，选择 `Docs/assets/social-preview.png`。
不上传时 GitHub 分享链接只会截取默认预览，观感较差。
