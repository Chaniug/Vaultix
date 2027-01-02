<div align="center">

<h1 align="center">
  <img src="./Docs/assets/vaultix-banner.webp" alt="Vaultix —— Android 开源密码管理器，同时支持 Bitwarden 云端库与 KeePass KDBX 本地库" width="640" />
</h1>

**Android 开源密码管理器 —— 同时支持 Bitwarden 云端库与 KeePass KDBX 本地库**

[![CI](https://github.com/Chaniug/Vaultix/actions/workflows/ci-debug.yml/badge.svg)](https://github.com/Chaniug/Vaultix/actions/workflows/ci-debug.yml)
[![Release](https://img.shields.io/github/v/release/Chaniug/Vaultix?include_prereleases&label=release)](https://github.com/Chaniug/Vaultix/releases)
[![License](https://img.shields.io/badge/License-GPL--3.0--or--later-blue.svg)](./LICENSE)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)

[**官网**](https://vaultix.valkjin.top) · [**下载 APK**](https://github.com/Chaniug/Vaultix/releases/latest) · [**预览版**](https://github.com/Chaniug/Vaultix/releases/tag/preview) · [**使用 Wiki**](https://github.com/Chaniug/Vaultix/wiki) · [English](./README.en.md)

</div>

---

## 📖 这是什么

Vaultix 是一个 Android 密码管理器。与多数同类不同的是，它**同时**把两套生态当作一等公民：

| | 说明 |
|---|---|
| ☁️ **Bitwarden / Vaultwarden** | 在线同步，走官方新版 API（prelogin → token → sync）。支持自建 Vaultwarden |
| 🔒 **KeePass KDBX** | 本地文件，KDBX 4.x（写入恒 4.1）。不联网、无账号、无 2FA |

两套库共用同一套界面、同一个自动填充引擎、同一份条目模型 —— 你可以在一个 App 里同时放着云端库和一个本地 .kdbx 文件。

**KDBX 还能放在网盘上**：OneDrive 与 WebDAV 都是原生支持的文件源，带冲突检测与条件写。
网盘账号在**设置 → 网盘账号**里统一管理，与"添加库"解耦（详见 [Docs/18](./Docs/18-Bastion参考地图.md) 与设置页信息架构定稿）。

> 名字来自 **Vault**（保险库）+ **-ix**（技术感后缀）。

## 📱 界面

<p align="center">
  <img src="./Docs/assets/screenshots/vaults.webp" width="180" alt="密码条目：独立散卡、站点图标与玻璃底栏" />
  &nbsp;
  <img src="./Docs/assets/screenshots/totp.webp" width="180" alt="验证码：倒计时进度条与下一组验证码" />
  &nbsp;
  <img src="./Docs/assets/screenshots/wallet.webp" width="180" alt="卡包：支付卡与身份信息" />
  &nbsp;
  <img src="./Docs/assets/screenshots/add-sheet.webp" width="180" alt="新建面板：彩色琉璃卡片" />
</p>

<p align="center"><sub>密码条目 · 验证码 · 卡包 · 新建面板 —— 更多界面见 <a href="https://vaultix.valkjin.top/#screens">官网</a>（演示库为虚构数据）</sub></p>

## ✨ 功能

<details open>
<summary><b>凭据管理</b></summary>

- 条目类型：登录 / 安全笔记 / 支付卡 / 身份（身份按 Bitwarden `CipherIdentityData` **全 18 字段**建模）/ SSH 密钥
- 分组文件夹、收藏、回收站、批量多选删除
- 自定义字段（文本 / 隐藏 / 布尔）、附加选项（主密码二次验证）
- **条目标签**：KDBX 原生 `<Entry><Tags>`，与 KeePassXC 互通（`,` / `;` 分隔自动归一）；详情展示、表单自动补全、标签面板筛选，搜索支持 `tag:` / `is:` / `has:` / `type:` 结构化谓词
- **附件**：Bitwarden 与 KDBX 双库均可新增 / 下载 / 删除；条目页**默认折叠**展示，按需展开；单附件上限 **100 MB**（对齐 Bitwarden 移动端硬限），选择文件前先查大小、超限不读字节
- 站点图标**四级优先级**：KDBX 自定义图标 → **离线品牌矢量包**（229 个，本地命中零联网）→ 服务器图标（仅 https origin 的 Bitwarden/Vaultwarden 库）→ 按标题哈希上色的首字母头像
- 密码生成器、SSH 密钥对生成

</details>

<details open>
<summary><b>自动填充与通行密钥</b></summary>

- **AutofillService**：登录框下拉直填，支持用户名/密码/验证码
- **Credential Provider**（Android 14+）：通行密钥（passkey）创建与断言
- **解锁即回填**：库锁定时点填充 → 生物识别解锁 → 条目列表直接出现，无需返回重进
- **单次生物识别**：通行密钥登录的"库解锁 + 用户验证"合并为一次指纹（UV 豁免）
- **保存新凭据**：登录页保存提示三段式（SaveInfo → onSaveRequest → 确认页）
- 填充后自动复制 TOTP（受开关门控）

</details>

<details open>
<summary><b>验证码</b></summary>

- 覆盖 5 种类型：**TOTP**（含 **Steam Guard**、**Yandex** 变体）/ **HOTP** / **mOTP**
- 倒计时进度环；**剩余 ≤ 5 秒时自动复制下一个验证码**
- 列表行内直接显示**下一个验证码**（小字），不用等到跳变
- 绑定到条目与独立管理两种用法

</details>

<details open>
<summary><b>多库与网盘</b></summary>

- 一个 App 内并存多个库：Bitwarden 云端库 + 任意多个本地/网盘 KDBX
- **网盘文件源**：OneDrive（MSAL 登录）、WebDAV（含自建/局域网，明文 HTTP 会提示风险）
- 网盘账号页支持【测试连接】、重新填写凭据、注销；注销**只删凭据不删库**
- KDBX 写回带走**条件写 + 冲突检测**，避免多端覆盖

</details>

<details open>
<summary><b>安全</b></summary>

- 两套 KDF 全支持：**PBKDF2**（SHA-256/512）与 **Argon2id**
- 本地快速解锁：账号密钥由 **Android Keystore + AES-256-GCM** 包裹，逐次生物认证
- 两层锁语义：**真锁**（密钥清零 + 主密码 + 联网）与**查看锁**（密钥留在内存 + 一次生物识别 + 离线）
- 防截屏开关、敏感字段内存清零、TOTP 不落盘
- **安全剪贴板**：复制走统一出口，API 33+ 标记敏感内容，按用户设定的时限自动清空（清空前校验内容未被改写）；复制动作**全程安静**，不弹 Toast / Snackbar 遮挡底栏
- **密码安全中心**：本地弱密码 / 重复 / 未填写体检 + 手动 HIBP k-anonymity 匿名泄露检测；支持按库「忽略检查」——忽略后总览转绿、隐藏风险与泄露提示，可随时恢复并持久化保存

</details>

<details open>
<summary><b>界面</b></summary>

- Material Design 3 + Material You 动态取色 + OLED 纯黑
- **Haze Glass 液态玻璃体系**：基于 Haze 2.1.0（`haze` / `haze-blur` / `haze-glass`）—— 顶栏与二级页顶部渐进模糊、悬浮底栏、加号面板共享同一 Haze 源
  - 底栏：透明滑动选中玻璃药丸（滑动带光晕与折射 rim）+ 按压透镜高光，胶囊按压果冻形变 + 低阻尼弹簧回弹
  - 加号面板：中性冷雾磨砂面板 + P1 冷调雾彩玻璃砖（剪影浮雕水印 + 斜向玻璃光带 + 左上镜面光斑 + 单色线性图标）
  - 顶栏玻璃钮 / 主操作按钮统一果冻按压反馈；玻璃按浅色 / 深色主题自适应
- **底栏快捷手势**：快速双击当前 Tab 回到列表顶部（密码 / 验证码 / 卡包 / 设置）
- 沉浸式顶栏、跟随滚动的收起/淡出动画；全屏编辑页（长表单不再蜷在弹窗里）
- 卡包卡面按银行配色 + 名片式四层版式
- 设置二级页走 Material 3 **Shared Axis X** 层级转场；Tab 切换保持轻量淡入
- **权限管理页**：逐项说明"开这个权限是为了做什么"，可就地申请，失败回退系统设置
- 平板 / 大屏自适应（宽度 ≥ 840dp 切 `NavigationRail`）
- **反馈克制**：附件下载中用 18dp 忙碌指示器替代花哨动效；复制不弹短提示；借鉴纪律见 [8.13 UI Moments 借鉴清单](./.ai/conventions/8.13-UI-Moments-借鉴清单.md)

</details>

## 🧱 技术栈

| 层 | 选型 |
|---|---|
| 语言 | Kotlin 2.5.0（以 `gradle/libs.versions.toml` 为准） |
| UI | Jetpack Compose + Material 3 |
| 异步 | Coroutines / Flow |
| 本地存储 | Room（条目缓存）+ DataStore（偏好）+ Android Keystore（密钥） |
| 网络 | Retrofit / OkHttp + MSAL（OneDrive） |
| DI | Hilt |
| KDBX | [`app.keemobile:kotpass`](https://github.com/keemobile/kotpass)（MIT） |
| 构建 | Gradle 9.8.2 + AGP 9.5.3 · compileSdk 37 · minSdk 26 · 只出 `arm64-v8a`（版本以 wrapper 与 version catalog 为准） |
| 玻璃材质 | [Haze 2.1.0](https://github.com/chrisbanes/haze)（Apache-2.0，`haze` / `haze-blur` / `haze-glass`） |
| 质量门 | detekt（含复杂度/规模阈值，见 [`config/detekt`](./config/detekt/detekt.yml)） |

## 🚀 构建

前置：**JDK 17**、**Android SDK（需 platforms;android-37）**、`local.properties` 指向 SDK。

```bash
git clone git@github.com:Chaniug/Vaultix.git
cd Vaultix

# 质量门与编译分开关跑（详见下方「质量门」；Windows 用 ./gradlew.bat）
./gradlew detekt
./gradlew :app:compileFullDebugKotlin
./gradlew :app:testFullDebugUnitTest
./gradlew :app:assembleFullDebug

# 产物
# app/build/outputs/apk/full/debug/app-full-debug.apk
```

> **只用命令行也行**：本项目不依赖 Android Studio，`sdkmanager` 装齐 SDK 后
> 用 Gradle Wrapper 即可出包。环境配置细节见
> [Docs/progress/environment.md](./Docs/progress/environment.md)。

## 🏗 架构一览

```
app/                 # UI 层：Compose 界面、导航、ViewModel、自动填充/通行密钥宿主
 ├ core/             # 跨领域基础设施（datastore: 偏好与 Keystore 封装 / ui: 设计系统 …）
 ├ data/             # 数据层：repository 实现（Bitwarden 同步、KDBX 会话、网盘文件源）
 └ domain/           # 领域层：纯 Kotlin 接口与模型，不依赖 Android
```

三条硬约束：

1. **`domain` 不依赖 Android** —— 两套库的差异在 `data` 层收敛成统一模型；
2. **锁态只有一个真源**（活跃库是否解锁），四类消费点（CP 候选 / passkey 断言 / 密码回灌 / 自动填充）读同一处；
3. **KDBX 会话是整库明文（仅内存）**，不进数据库、不落盘、不进日志。

详见 [Docs/01-系统架构设计.md](./Docs/01-系统架构设计.md)（⚠️ 那是 **2026-09-07 设计期蓝图**，
里面的 `feature:*` 模块与 `VaultSource` 策略模式**在实现里并不存在**）；
**当前实现的模块 / 依赖 / 目录地图**（模块依赖图 · 三层钥匙图 · 模块·目录·包清单）见
[`.ai/conventions/8.10-架构与目录地图.md`](./.ai/conventions/8.10-架构与目录地图.md)。

## 📚 文档

> ⚠️ **`Docs/00`~`18` 是 2026-09-07 的设计期蓝图**，写的是「当初打算怎么做」和验收目标，
> **不能拿来描述当前实现**（逐条已知偏差见 [`Docs/README.md`](./Docs/README.md)）。
> 当前模块 / 依赖 / 目录真源：[`.ai/conventions/8.10-架构与目录地图.md`](./.ai/conventions/8.10-架构与目录地图.md)；
> 当前状态与下一批：[`.ai/README.md`](./.ai/README.md) 顶部「🕐 最新状态」。

<details>
<summary><b>19 篇技术文档（点开）</b></summary>

| 编号 | 文档 | 内容 |
|---|---|---|
| 00 | [项目总览](./Docs/00-项目总览.md) | 产品定位、功能范围、术语表、非目标 |
| 01 | [系统架构设计](./Docs/01-系统架构设计.md) | 分层架构、模块划分、依赖规则、关键时序 |
| 02 | [统一领域模型](./Docs/02-统一领域模型.md) | Bitwarden 与 KDBX 的抽象与字段映射 |
| 03 | [密码学与密钥管理](./Docs/03-密码学与密钥管理.md) | 两套 KDF、EncString、KDBX 派生链、本地密钥存储 |
| 04 | [Bitwarden 同步引擎](./Docs/04-Bitwarden同步引擎.md) | prelogin/token/sync、增量策略、冲突与离线 |
| 05 | [KDBX 存储引擎](./Docs/05-KDBX存储引擎.md) | KDBX 4.x 读写流程、保存策略、附件 |
| 06 | [Android 平台集成](./Docs/06-Android平台集成.md) | Autofill、Credential Manager、生物识别、Keystore |
| 07 | [Material 3 设计系统](./Docs/07-Material3设计系统.md) | 色彩 / 字体 / 形状 / 动效 / 组件规范 |
| 08 | [界面设计规格](./Docs/08-界面设计规格.md) | 逐屏布局、状态、空态、大屏适配 |
| 09 | [安全与隐私设计](./Docs/09-安全与隐私设计.md) | 威胁模型、内存与剪贴板、防截屏、日志 |
| 10 | [状态管理与数据流](./Docs/10-状态管理与数据流.md) | MVI、UseCase、仓库边界、错误模型 |
| 11 | [工程规范与构建体系](./Docs/11-工程规范与构建体系.md) | 模块化、DI、命名、依赖清单、License |
| 12 | [测试与发布](./Docs/12-测试与发布.md) | 测试金字塔、合规用例、CI、上架 |
| 13 | [路线图与里程碑](./Docs/13-路线图与里程碑.md) | 分期目标与验收标准 |
| 14 | [附录：代码骨架](./Docs/14-附录代码骨架.md) | 关键接口与类的代码框架 |
| 15 | [竞品界面参考](./Docs/15-竞品界面参考与差异化.md) | 对 Keyguard / Monica / Bastion 的参考点 |
| 16 | [性能与交互规范](./Docs/16-性能与交互规范.md) | 代码规模上限、列表/解密性能、沉浸交互 |
| 17 | [稳定性与防错规范](./Docs/17-稳定性与防错规范.md) | 序列化容错、协程取消、崩溃兜底 |
| 18 | [Bastion 参考地图](./Docs/18-Bastion参考地图.md) | Bastion 代码/文档 → Vaultix 行为的参考索引 |

进度与决策记录见 [Docs/progress/](./Docs/progress/README.md)（**待办唯一真源**是
[`next-steps.md`](./Docs/progress/next-steps.md)；`current-status.md` 已于 2026-11 冻结，只作过程留痕）。
设计取舍的"为什么"多在 `.ai/`（决策定稿、长期约定、坑位清单），那是本项目对齐上下文的主要入口。

</details>

## ✅ 质量门

每次提交在 CI 上跑完以下四关，全绿才算过：

```bash
./gradlew detekt                      # 静态检查（复杂度/规模/命名阈值）
./gradlew :app:compileFullDebugKotlin # full flavor 编译
./gradlew :app:testFullDebugUnitTest  # 单元测试
./gradlew :app:assembleFullDebug      # debug 出包（CI 上产出 preview APK）
```

除 `android-ci` 外还有两个并行 job：`sandbox-tests`（纯逻辑模块真编译 + 真单测）与
`AI docs consistency`（`.ai/` 索引与全仓 markdown 相对链接）。

`.ai/tools/` 下另有 **33 个 `check_*.py` 门禁脚本 + 20 个自测**，专门抓
**detekt 查不出、本地单模块编译也不报、只有 CI 跨模块编译才炸**，以及**连编译都不报**的
那几类问题（跨文件 `private` 调用、`R.string` 引用、实验性 API 的 `@OptIn` 覆盖、
签名里的类型名可解析、多态状态被压成二值、零引用字符串、**状态变量只写不读**），
再加上发布产物形状与 release 日志安全这类跨文件契约。下面是常用的几条，完整清单见 `.ai/tools/`：

```bash
python3 .ai/tools/check_compile_smells.py       # 跨文件 private / 重复声明 / 图标导入
python3 .ai/tools/check_signature_types.py      # 签名里的类型名能否解析
python3 .ai/tools/check_import_packages.py      # import 包路径
python3 .ai/tools/check_experimental_optin.py   # 实验性 API 的 @OptIn 作用域
python3 .ai/tools/check_state_flattening.py     # 多态状态有没有被压成二值开关
python3 .ai/tools/check_orphan_strings.py       # strings.xml 里零引用的字符串（报告器）
python3 .ai/tools/check_orphan_state.py         # Compose 状态变量「只写不读」（漏渲染对话框）
python3 .ai/tools/check_production_safety.py .  # #291：生产源码禁裸 Log / !!（release 行为红线）
python3 .ai/tools/check_release_naming.py .     # #292：产物命名形状 + #218 身份不退化
python3 .ai/tools/check_kdbx_passkey_id.py .    # #293：KDBX passkey credentialId 逐字符保真
python3 .ai/tools/check_bitwarden_revision_baseline.py .  # #294：推送后 revisionDate 基线必须推进
python3 .ai/tools/check_item_key_write.py .     # #295：编辑条目必须用条目自己的钥匙加密字段
python3 .ai/tools/check_http422_policy.py .     # #296：422 不得弃单，失败须留脱敏响应体
python3 .ai/tools/check_sync_observability.py .  # #297：同步必须自证（空队列留痕 + 写路径留痕）
python3 .ai/tools/verify_sync_fields.py         # 同步字段核对（用法见脚本头）
```

> ⚠️ **门禁必须包含 `test`**。本项目踩过这个坑：曾有提交只跑 `:app:` 编译，
> 而 `compileDebugUnitTestKotlin` 一直 UP-TO-DATE 从未重编，
> 直到某轮跑了 `test` 才炸出别的模块里的单测编译断链。

## 🌿 分支策略与自动构建

| 分支 | 角色 | 自动构建 |
|---|---|---|
| `main` | **默认开发分支**（受保护，需 CI 通过） | push / PR → **debug APK** → 发到 `preview` Release（预发布，供真机快速验证） |
| `rele` | **稳定发布分支** | push / 打 `v*` tag → **签名 release APK**（混淆 + 压缩）→ GitHub Release + SHA-256 |

> 约定：`main` 上开发验证 → 合入 `rele` → 自动产出稳定包。也可直接推 `vX.Y.Z` 标签。
> 版本号见仓库根 [`VERSION`](./VERSION)；**每次快进 `rele` 都需用户明确点头**。
> 产物的命名形状是长期约定（preview APK = `Vaultix-<7位SHA>.apk`，完整身份写在 Release 页），
> 见 [`.ai/conventions/8.12-发布产物命名.md`](./.ai/conventions/8.12-发布产物命名.md)。

**覆盖安装（debug ↔ release 互换）的前提**：`applicationId` 相同 + 签名证书相同。
本仓库的 `ci-debug.yml` 与 `release.yml` 已共用同一套 `SIGNING_*` Secret，因此两个渠道的包可以互相覆盖安装、数据不丢。

<details>
<summary><b>Secret 配置与本地生成密钥库（点开）</b></summary>

仓库 `Settings → Secrets and variables → Actions`：

| Secret | 含义 |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | 发布密钥库（`.jks`）的 Base64 单行文本 |
| `SIGNING_STORE_PASSWORD` | 密钥库口令 |
| `SIGNING_KEY_ALIAS` | 密钥别名 |
| `SIGNING_KEY_PASSWORD` | 密钥口令 |

```bash
# 1) 生成发布密钥库（⚠️ Java 默认 PKCS12 要求 store 密码与 key 密码【相同】）
keytool -genkeypair -v -keystore vaultix-release.jks \
  -keyalg RSA -keysize 2048 -validity 10000 -alias vaultix \
  -storepass '同一个密码' -keypass '同一个密码' \
  -dname "CN=Vaultix, O=Vaultix, C=CN"

# 2) 导出单行 Base64（macOS 去掉 -w0）
base64 -w0 vaultix-release.jks
```

未配置 `SIGNING_KEYSTORE_BASE64` 时流水线会生成**一次性**密钥（仅用于验证，不可正式分发）。

</details>

## 🗺 状态

当前稳定版与版本号以仓库根 [`VERSION`](./VERSION) 和
[GitHub Releases](https://github.com/Chaniug/Vaultix/releases/latest) 为准；
本文件不写死稳定版号（历史多次因多处硬编码而漂移）。当前版本已可用于日常凭据管理；1.0 之前 API 与数据格式仍可能调整。

| 里程碑 | 状态 |
|---|---|
| M0 基础骨架 + `core:crypto` | ✅ DONE |
| M1 Bitwarden 同步 | ✅ 功能与回归收官 |
| M2 KDBX 引擎 + 集成 | ✅ 只读 + 写回已验收（服务端条件写 + 冲突检测，#185 / #190 / #286 / #287） |
| M2-a 自动填充服务 | ✅ 主链路已通（含"解锁即回填"、保存提示三段式） |
| M2-b 网盘同步（OneDrive / WebDAV） | ✅ 文件源与账号管理已落地 |
| M3 平台集成 / 安全中心 | ✅ autofill 已并入 M2-a；密码安全中心（本地体检 / HIBP 泄露检测 / 按库忽略）已上线 |
| M4 / M5 发布准备 / 1.0 | ⬜ TODO |

- ✅ 多库并存、通行密钥、验证码（含自动复制下一个）、卡包、权限管理页、网盘账号页
- 🚧 计划 / 进行中：性能专项优化（见 [`perf-plan.md`](./Docs/progress/perf-plan.md)）、KDBX 库内 SSH 字段映射；以 [`next-steps.md`](./Docs/progress/next-steps.md) 顶部为准
- ✅ JSON⇄KDBX 互转：W1–W5 已落地（端到端往返比对，当时 CI 1142 例零失败）
- ⏭ **W6 真机互操作**（KeePassXC / KeePassDX 打开**转换产物**）：按 2026-11-12 决定不单独执行。属互转验收链，**不是 M2 引擎的遗留项**；清单见 [json-kdbx-lossless-conversion.md](./Docs/progress/json-kdbx-lossless-conversion.md)
- 📋 计划：性能优化见 [Docs/progress/perf-plan.md](./Docs/progress/perf-plan.md)

里程碑与验收标准见 [Docs/13-路线图与里程碑.md](./Docs/13-路线图与里程碑.md)。

## 🤝 参与

Issue / PR 都欢迎。提 PR 前请**分开单跑**以下三关（串进同一条 Gradle 调用可能触发 daemon 崩溃）：

```bash
./gradlew detekt                      # 静态检查（Windows 用 ./gradlew.bat）
./gradlew :app:compileFullDebugKotlin # full flavor 编译
./gradlew :app:testFullDebugUnitTest  # 全量单元测试
```

代码风格、复杂度阈值、模块依赖规则见 [Docs/11-工程规范与构建体系.md](./Docs/11-工程规范与构建体系.md)
与 [`config/detekt/detekt.yml`](./config/detekt/detekt.yml)。安全问题请按 [SECURITY.md](./SECURITY.md) 私密报告。

## 📄 许可与溯源

**GPL-3.0-or-later**，与 Bitwarden 客户端保持一致（2026-09 由 MIT 切换），
以便合规参考/复用同为 GPL-3.0 的实现。依赖清单与 License 详见
[Docs/11-工程规范与构建体系.md](./Docs/11-工程规范与构建体系.md)。

**溯源声明**

- 行为与部分不变量参考 **[Bastion](https://github.com/JoyinJoester/Bastion)**（GPL-3.0）实现，
  已按 GPL-3.0 要求保留来源与协议；参考地图见 [Docs/18](./Docs/18-Bastion参考地图.md)。
- **[Keyguard](https://github.com/aczid/keyguard)** 为 **All Rights Reserved**，
  本项目**不参考、不复用其任何代码**，仅在交互层面做过独立观察。
- KDBX 读写使用 [`app.keemobile:kotpass`](https://github.com/keemobile/kotpass)（MIT）。
