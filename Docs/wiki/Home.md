# Vaultix 使用 Wiki

**一个 App，管好两套密码生态** —— 同时把 **Bitwarden / Vaultwarden 云端库**与 **KeePass KDBX 本地库**作为一等公民，共用同一套界面、同一个自动填充引擎和同一份条目模型。

<p align="center">
  <a href="https://vaultix.valkjin.top">官网</a> ·
  <a href="https://github.com/Chaniug/Vaultix/releases/latest">下载正式版 APK</a> ·
  <a href="https://github.com/Chaniug/Vaultix/releases/tag/preview">预览版（最新 main 调试包）</a> ·
  <a href="https://github.com/Chaniug/Vaultix/issues">问题反馈</a>
</p>

---

## 📚 目录导航

| 篇章 | 解决什么问题 |
|---|---|
| [🚀 快速上手](https://github.com/Chaniug/Vaultix/wiki/Quick-Start) | 安装渠道选择、添加第一个密码库（Bitwarden / 本地 KDBX / 网盘 KDBX）、设默认库与快速解锁 |
| [🔄 密码库与多端同步](https://github.com/Chaniug/Vaultix/wiki/Vaults-and-Sync) | 多库切换与默认库、Bitwarden/Vaultwarden 同步、KDBX 本地优先与 WAL、OneDrive / WebDAV 条件写与防丢冲突保护、网盘账号管理 |
| [⌨️ 自动填充与通行密钥](https://github.com/Chaniug/Vaultix/wiki/Autofill-and-Passkeys) | 开启系统填充、手动填充与桌面磁贴、验证码自动复制与临期新码、通行密钥（Passkey）、匹配规则与保存提示 |
| [🛡️ 安全与自动锁定](https://github.com/Chaniug/Vaultix/wiki/Security-and-Locking) | 自动锁定各档位、「从不」与「进入 App 时仍需验证」、指纹 / PIN / 密码解锁、剪贴板自动清除、防截屏、密码安全中心与泄露检测 |
| [🎨 外观、数据与权限](https://github.com/Chaniug/Vaultix/wiki/Personalization-and-Settings) | 5 款强调色（含紫罗兰）、Material You 动态取色、深浅色与液态玻璃、导入导出与格式转换、4 项权限用途说明 |
| [❓ 常见问题与故障排查](https://github.com/Chaniug/Vaultix/wiki/FAQ-and-Troubleshooting) | 填充不弹或首次偏慢、OneDrive 掉线重登、后台被系统清理、如何导出日志并提交高质量 Issue |

---

## ✨ 核心特点速览

- **双生态一等公民**：Bitwarden / Vaultwarden 云端同步与 KeePass KDBX 4.x 本地文件并排存放、随时切换。
- **网盘原生文件源**：KDBX 可以直接存放在 **OneDrive** 或 **WebDAV**（如坚果云、Nextcloud、自建 NAS）上，带版本条件写与冲突保护。
- **本地优先写回（KDBX）**：编辑条目先写加密预写日志（WAL）秒回列表，后台合并落盘再上传；进程被杀也能恢复未落盘输入。
- **现代 Android 体验**：Jetpack Compose + Material 3、液态玻璃质感、离线 229 个品牌站点图标包、折纸 V 品牌视觉。
- **开源透明**：GPL-3.0-or-later，支持 Android 8.0（API 26）及以上。

## 📦 版本渠道说明

| 渠道 | 来源 | 适合谁 |
|---|---|---|
| **正式版（Latest）** | `rele` 分支构建、带正式签名与代码混淆 | 日常使用首选，稳定性优先 |
| **预览版（preview）** | `main` 分支每次 CI 通过的 Debug 包（持续覆盖更新） | 想第一时间体验新功能、愿意反馈问题的用户 |

> ⚠️ 正式版与预览版的签名不同。切换渠道前请先确认已备份密码库（云端库确认已同步，本地 KDBX 文件请妥善保管原文件与主密码）。**KDBX 主密码丢失无法找回**，请牢记。
