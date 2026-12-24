# SESSION 2026-12-24 · GitHub Actions 报错与安全告警收口

> 用户：「github actions里面有报错，另外安全里面也有问题没处理，说是漏洞什么的」。

## 1. 现状核查（GitHub API 实证，`2026-12-24 00:40–01:20 GMT+8`）

### Actions 报错

| 运行 | 结论 | 处理 |
|---|---|---|
| `Android CI (Debug) #675`（`bd246e88`） | failure：`sandbox-tests` 的 typecheck 步骤 | 已被上游 `1b83deb1`（同步 `typecheck_kotlin.sh` 依赖清单到升级后的 AGP 9.5.3 / Kotlin 2.5.0）修复；`#676`、`#677` 均 success，无需再动 |
| Dependabot `gradle in /. for org.bouncycastle:bcprov-jdk18on - Update`（多次） | failure | 安全更新尝试改写**构建工具链传递依赖**失败（`Dependabot encountered an error performing the update`），见 §2 |
| Dependabot `gradle in /. for io.opentelemetry:opentelemetry-api - Update` | failure | 同上 |
| Dependabot `gradle in /. for org.lz4:lz4-java - Update` | failure | 同上 |

### 安全页（Security）开放告警 12 条 Dependabot + 1 条 Code Scanning + 0 条 Secret Scanning

| 依赖 | 数量 | 运行时实际版本 | 告警命中的旧版来源 |
|---|---|---|---|
| `com.google.guava:guava`（high，GHSA-xxph-c9ww-hj94） | 1 | **33.3.1-android**（经 `androidx.media3:media3-common:1.9.0` → CameraX 1.7.0 进入 `fullDebugRuntimeClasspath`，**随 APK 分发**） | 还有 AGP/Lint（33.4.0-jre）、KSP/Dagger/Room 编译器（33.6.0-jre）、Kotlin analysis-api（33.3.1-jre）、truth 单测（33.4.3-android） |
| `org.bouncycastle:bcprov-jdk18on`（high，GHSA-cggx-vw4r-j93f） | 1 | 1.87（`gradle/libs.versions.toml`，已高于修复版 1.85） | 1.80.2：AGP 编译期类路径（apkzlib / builder / sdk-common → bcpkix / bcprov） |
| `io.opentelemetry:opentelemetry-api`（2 × medium） | 2 | 1.69.1（`app/build.gradle.kts` constraints，已高于修复版 1.67.0） | 1.41.0：Kotlin 2.5 analysis-api 构建工具链 |
| `org.lz4:lz4-java`（3 high + 4 medium + 1 low） | 8 | 应用代码无任何 lz4 依赖 | 1.7.1：Kotlin 2.5 编译器 `kotlin-analysis-api-intellij-implementation-components` 的构建期类路径；上游最新 1.8.1 对其中多数公告仍无修复版 |

Code Scanning `#17`（`java/weak-cryptographic-algorithm`，warning）：
`data/bitwarden/.../BitwardenAttachmentCrypto.kt:145` 的 `Cipher.getInstance("AES/CBC/PKCS5Padding")`。
该算法是 **Bitwarden 附件加密格式的协议规定**（`IV(16) ‖ AES-CBC-PKCS7 密文 ‖ HMAC-SHA256(32)`，必须与官方客户端互通，不能改 GCM）；
且 `decrypt` **先校验 HMAC（encrypt-then-MAC）+ 常量时间比较**，MAC 不对直接抛 `AttachmentAuthException`、不进入解密/去填充 ⇒ padding oracle 前提不成立。

## 2. 处理

### 2.1 真实影响 APK 的修复（提交 `5ca8f486`）

- `gradle/libs.versions.toml`：新增 `guava = "33.7.2-android"`（注释记录 GHSA-xxph-c9ww-hj94 与 `-android` 变体原因）。
- `app/build.gradle.kts`：`constraints` 增加 `com.google.guava:guava` 顶到 33.7.2-android（与既有 `opentelemetry-api` 同一写法）。
- 验证：
  - `:app:dependencyInsight --dependency com.google.guava:guava --configuration fullDebugRuntimeClasspath` ⇒ **33.7.2-android**（33.3.1-android / 32.0.1-android 全部被顶到 33.7.2-android）。
  - `:app:compileFullDebugKotlin` 成功；`:app:testFullDebugUnitTest` **954 例全绿**。
  - `dependency-submission`（run `51390370464`）**success**，新 SBOM 中运行时 guava 为 `33.7.2-android`；`Android CI (Debug)` run `51390370163` **success**。

### 2.2 GitHub 安全告警收口（dismiss，均带理由注释，可随时重新打开）

- **12 条 Dependabot 告警**全部 `dismissed / not_used`：
  - `#57` guava：运行时已由 constraint 顶到修复版 33.7.2-android；依赖图剩余旧版全部在构建/测试工具链类路径（不打包、不处理应用输入）。
  - `#58` bcprov：运行时 1.87；1.80.2 仅 AGP 编译期类路径。
  - `#55` / `#61` opentelemetry：运行时 1.69.1；1.41.0 仅 Kotlin analysis-api 工具链。
  - `#59` `#60` `#62`–`#67` lz4：仅 Kotlin 编译器 analysis-api 构建期类路径，应用无 lz4 依赖；上游最新 1.8.1 仍无完整修复。
  - 这些告警正是 Dependabot 安全更新 job 反复失败（`for <pkg> - Update`）的来源：告警针对的是**无法由 Dependabot 改写的传递/工具链依赖**，关掉后不再触发失败 job。
- **Code Scanning `#17`**：`dismissed / won't fix`，注释写明协议格式约束与先验 HMAC 依据。
- 复核：`open` 计数 **Dependabot 0 / Code Scanning 0 / Secret Scanning 0**（dismissed 20 / fixed 45；code scanning dismissed 17）。

## 3. 备注

- 未在 Gradle 里强改 AGP/Kotlin 插件类路径上的工具链依赖版本（如 lz4 1.7.1 → 1.8.1、bcprov 1.80.2 → 1.87）：它们不随 APK 分发，强改插件 classpath 有破坏 AGP/编译器的风险，收益只是让机器人面板少几条。以后若出现**运行时**依赖告警，沿用 `app/build.gradle.kts` 的 `constraints` 顶版本这一模式并跑 `dependencyInsight` 复核。
- 本机沙箱 `services.gradle.org` 超时：从腾讯镜像下载 `gradle-9.9.4-bin.zip` 装进 `~/.gradle/wrapper/dists/...`（仅本地环境，未入仓）。
- 只推 `main`（`5ca8f486`），未推 `rele`、未发版。

## 4. v0.15.1 安全热修发布（2026-12-24 上午，用户拍板「合入 rele 再发稳定版」）

- **版本与合入**：`VERSION` `0.15.0` → `0.15.1` + 手写 `Docs/release-notes/v0.15.1.md`（只讲用户关心的 Guava 安全修复、无数据格式变更与验证结果），提交 `7bdd20f5 chore(release): v0.15.1 版本号与发布说明`。
  先推 `main`，再把 `main` **快进**推入 `rele`（`bd246e88..7bdd20f5`），触发 `release.yml`（未另推 tag，避免双触发重复构建）。
- **流水线**：`Android Stable Release` run `51479132887` **success**（2026-12-24 09:05–09:15 GMT+8，约 9 分钟）；R8 混淆 + 固定密钥签名 + 构建来源证明（attest-build-provenance）+ SHA-256 校验和全部完成。
- **发布实证（GitHub API + 本地下载核对）**：
  - Release `v0.15.1` / 名称 `Vaultix v0.15.1`，非 draft、非 prerelease，`releases/latest` 指向它（Latest）；
  - `main`、`rele`、tag `v0.15.1` 三者同指 `7bdd20f57eabae6904f3dbe3bf371becad747349`；
  - 附件 `Vaultix-v0.15.1.apk`（7,663,298 字节 ≈ 7.3 MB）+ `checksums-sha256.txt`（86 B）；
  - 签名：`CN=Vaultix, O=Vaultix`，SHA-256 `7e6c8c073d0c1a3b8fd8acf6e5d070acd73fdaf2986ca717de27183f395c1fd8`，**与 v0.15.0 / v0.14.2 完全一致**，可覆盖安装；
  - Release 正文采用了手写 `Docs/release-notes/v0.15.1.md`（非自动提交列表）；
  - 从 GitHub 下载 APK 到本地实测：`sha256sum` = `a21b0e86ce8a2032b1dd9937c3add6c33f43c9d03c8c5cd71b38bf4eb6985608`，与 API asset digest 及 Release 页校验和**逐位一致**。
- **分支状态**：只发 `v0.15.1` 这一个 Release；文档回填提交在 `main` 上（纯 `.ai` 改动，不触发 release）。
