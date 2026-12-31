import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    // 注意：AGP 9 起内置 Kotlin，不再 apply kotlin-android（会与内置扩展冲突）
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

/**
 * 版本名的**单一来源**（versionName 与 versionCode 都由它派生，杜绝两处各写一遍）：
 * ① CI 注入的 `-PversionName`（如 `0.3.0-dev-abc1234`）；② 否则读仓库根 `VERSION` 文件。
 */
// ⚠️ 用 providers.fileContents 而不是 file.readText()：Gradle 配置缓存要能跟踪
//    VERSION 文件内容为输入（直接 File 读不会被记录 ⇒ 改了版本号还复用旧缓存）。
val vaultixVersionName: String = providers.gradleProperty("versionName").getOrElse(
    providers.fileContents(rootProject.layout.projectDirectory.file("VERSION"))
        .asText.orNull
        ?.trim()?.ifEmpty { null }
        ?: "0.1.0",
)

/**
 * 由版本名推导 `versionCode`：`X.Y.Z[-任意后缀]` → `X*1_000_000 + Y*1_000 + Z`。
 *
 * ⚠️ 此前是硬编码 `1`，带来两个问题（2026-09-14 用户报告「版本显示里有个 (1)」）：
 *   ① 设置页在版本号后拼 `($versionCode)`，于是**永远显示「(1)」** —— 它长得像浏览器
 *      给重复下载加的后缀，用户很自然地以为两者有关，其实毫无关系（那个后缀是下载器加的）；
 *   ② `versionCode` 是 Android 判断新旧、决定能否覆盖安装的**硬性依据**（同码可覆盖、
 *      低码被拒），恒为 1 等于这层信息完全失效，也是将来上架的前提条件。
 *
 * `X*1_000_000` 给 minor / patch 各留三位，<1000 都不会串位。
 * 解析不出 `X.Y` 时**回退 1 而不抛异常**：版本号写法出错不该让整个构建起不来。
 */
fun versionCodeOf(name: String): Int {
    val parts = name.substringBefore('-').trim().split('.')
    val major = parts.getOrNull(0)?.toIntOrNull() ?: return 1
    val minor = parts.getOrNull(1)?.toIntOrNull() ?: return 1
    val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
    if (major < 0 || minor < 0 || patch < 0) return 1
    return major * 1_000_000 + minor * 1_000 + patch
}

android {
    namespace = "io.vaultix.vaultix"
    // 本机 SDK 已安装 android-37（无 android-36），且与 Bastion 对齐

    defaultConfig {
        applicationId = "io.vaultix.vaultix"
        versionCode = versionCodeOf(vaultixVersionName)
        // 版本号来源优先级：
        //   ① CI 注入的 -PversionName（如 0.3.0-dev-abc1234），用于发布产物；
        //   ② 否则读仓库根的 VERSION 文件（真源），保证「本地构建 / 设置页显示 / VERSION
        //      文件」三处同源——此前本地默认硬编码 0.1.0，与 VERSION 的 0.3.0 长期不一致，
        //      本地装机后设置页会显示过期版本号，排查问题时极易误判手上装的是哪一版。
        //      ⚠️ 2026-09-14：CI 的 debug 包也曾硬编码 0.1.0-dev-<sha>，等于在这条路上
        //      又破了一次同源（见 ci-debug.yml，已改为读 VERSION）。
        versionName = vaultixVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }

        // 2026-12-24 夜：CI 的 dev/preview 包改走 **release 优化档**（R8 + 资源收缩，约 8MB；
        // 原先后者的 debug 包 42MB —— dex 原始 105MB 未混淆未裁剪）。
        // 预览包与正式版同优化档也顺便能提前暴露 R8 问题；但「开发者行 / 预览版渠道标识
        // / 日志门面」按 `BuildConfig.DEBUG` 判，release 变体会全没了 ⇒ 用本标志把
        // dev 专属能力补回来（`BuildConfig.DEBUG || BuildConfig.PREVIEW_BUILD`）。
        // 仅 CI 通过 `-PvaultixPreview=true` 打开；本地构建默认 false。
        buildConfigField(
            "boolean",
            "PREVIEW_BUILD",
            (providers.gradleProperty("vaultixPreview").orNull == "true").toString(),
        )

        // 仅构建 arm64-v8a 安装包：Vaultix 只面向现代 64 位设备（Android 17 / API 36 为主），
        // 不再产出 armeabi-v7a / x86 / x86_64，既缩小体积又缩短构建时间。
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    /**
     * ---- 签名（2026-09-17）----
     *
     * ## 要解决的问题
     *
     * 此前：`assembleFullDebug` 产出的是 **Android debug 签名**，而设备上装的是
     * **项目自有发布密钥**（`CN=Vaultix`）⇒ 每次装机都得手动 `apksigner sign` 重签一遍。
     * 更麻烦的是 CI 产物与本地产物**互不兼容**（下载下来盖不上）。
     *
     * 现在：只要拿得到发布密钥，**debug 与 release 都用它签** ⇒
     * 「CI 产物 == 本地产物 == 设备上已装的包」三者签名一致，下载即可原地覆盖安装。
     *
     * ## 密钥从哪来（按优先级，两处都拿不到就退回旧行为）
     *
     * 1. **环境变量** —— CI 用 GitHub Secrets 注入（`VAULTIX_KEYSTORE_PATH` /
     *    `VAULTIX_STORE_PASSWORD` / `VAULTIX_KEY_ALIAS`）；
     * 2. **仓库根的 `keystore.properties`** —— 本地开发用，**已 gitignore**；
     * 3. 默认路径 `D:/vaultix-release.jks`（见 `.ai/conventions/8.7-环境.md`）存在就用它。
     *
     * ⚠️ **密钥永不入库**（仓库是公开的）：三种来源都在仓库之外。
     * ⚠️ **key 密码 == store 密码**：密码文件里那个 `KEY_PASSWORD` 是错的，别照抄（8.7 有记录）。
     * ⚠️ 日志里会打印**用了哪种来源**（不打印密码），否则"这次到底签没签"只能靠猜。
     *
     * ⚠️ 这里必须 `import java.util.Properties`（见文件头）：在 Gradle Kotlin 脚本里
     * 写 `java.util.Properties()` 会被 `java`（JavaPluginExtension）**遮蔽**，
     * 报 `Unresolved reference 'util'` —— 与"属性名写错"长得一模一样的假象。
     */
    // 同样走 providers.fileContents：keystore.properties 是配置缓存输入，
    // 否则缓存复用期间换了密钥/密码，签名配置仍是旧的（静默用错签名）。
    val keystoreText = providers.fileContents(
        rootProject.layout.projectDirectory.file("keystore.properties"),
    ).asText.orNull
    val keystoreProps = Properties().apply {
        if (keystoreText != null) keystoreText.reader().use { load(it) }
    }

    fun signingValue(envKey: String, propKey: String): String? =
        System.getenv(envKey)?.takeIf { it.isNotBlank() }
            ?: keystoreProps.getProperty(propKey)?.takeIf { it.isNotBlank() }

    fun firstEnv(vararg keys: String): Pair<String, String>? {
        for (k in keys) {
            val v = System.getenv(k)?.takeIf { it.isNotBlank() }
            if (v != null) return v to k
        }
        return null
    }

    // ★ 2026-11-01（#218.8）：两套命名通道**都认**。
    //
    // 事故：workflow 用 `-Pandroid.injected.signing.*` + `SIGNING_*`，而这里**只**读
    // `VAULTIX_*` ⇒ CI 上 hasReleaseSigning 恒为 false ⇒ debug 包用一次性 debug key 签
    // ⇒ 与本机 dev 包证书不同、盖不上。**三句日志全都是对的**（密钥校验通过、构建成功、
    // 「解码并校验通过」也是真的），缺的那一步在日志里不留任何痕迹。
    // 门禁：.ai/tools/check_signing_var_names.py（跨文件比对两端的变量名）。
    val storeEnv = firstEnv("VAULTIX_KEYSTORE_PATH", "SIGNING_KEYSTORE_PATH")
    val storePwEnv = firstEnv("VAULTIX_STORE_PASSWORD", "SIGNING_STORE_PASSWORD")
    val aliasEnv = firstEnv("VAULTIX_KEY_ALIAS", "SIGNING_KEY_ALIAS")

    val releaseStore = (storeEnv?.first
        ?: signingValue("VAULTIX_KEYSTORE_PATH", "storeFile"))
        // ⚠️ **必须把反斜杠归一化成正斜杠**：`.properties` 里 `\` 是**转义字符**，
        //    `D:\vaultix-release.jks` 会被 `Properties` 解析成 `D:vaultix-release.jks`
        //    （`\v` → `v`），于是 file 解析失败、签名悄悄退回 debug。
        //    这是"配置看着没错、效果却是没签"的典型来源，所以在代码里兜住，
        //    而不是只在文档里写"请用正斜杠"。
        ?.replace('\\', '/')
        ?.let { rootProject.file(it) }
        ?: rootProject.file("D:/vaultix-release.jks").takeIf { it.exists() }

    val releaseStorePassword = storePwEnv?.first
        ?: signingValue("VAULTIX_STORE_PASSWORD", "storePassword")
    val releaseKeyAlias = aliasEnv?.first
        ?: signingValue("VAULTIX_KEY_ALIAS", "keyAlias")
        ?: "vaultix"

    val hasReleaseSigning = releaseStore != null && releaseStorePassword != null

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStore
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                // ⚠️ 与 store 密码相同（见 8.7 的坑），**不要**去读那个错的 KEY_PASSWORD。
                keyPassword = releaseStorePassword
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            // 注意：不要加 applicationIdSuffix，保证 debug 与 release 可互相覆盖安装。
            // ⚠️ 有发布密钥时**刻意用它签 debug**（见上）：否则 CI 的 debug 包与设备上
            //    已装的包签名不符，下载下来根本装不上，等于白出包。
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 有发布密钥就用它；没有则保持"由 CI 通过 -Pandroid.injected.signing.* 注入"的旧路径。
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    logger.lifecycle(
        "[Vaultix 签名] " + if (hasReleaseSigning) {
            // 打印**命中的环境变量名**（不是密码）：「这次走的是哪条通道」必须能从日志读出来，
            // 否则下一次改 workflow 时，没人知道 gradle 到底认不认新名字。
            val via = listOfNotNull(
                storeEnv?.let { "keystore←${it.second}" },
                storePwEnv?.let { "store 密码←${it.second}" },
                aliasEnv?.let { "别名←${it.second}" },
            ).ifEmpty { listOf("keystore.properties") }.joinToString("、")
            "使用项目发布密钥签名（别名 $releaseKeyAlias，来源 ${releaseStore?.path}；$via）" +
                " ⇒ debug/release 产物与设备上已装的包**签名一致**，可直接覆盖安装。"
        } else {
            // ⚠️ 分两种情况说清楚 —— 否则"签没签"这件事只能靠猜：
            //    有密钥库但没给密码时，笼统地说"找不到密钥库"会把人引到错误的方向。
            val why = if (releaseStore == null) {
                "找不到 keystore（env VAULTIX_KEYSTORE_PATH / SIGNING_KEYSTORE_PATH / " +
                    "keystore.properties / D:/vaultix-release.jks 都没有）"
            } else {
                "找到了 keystore（${releaseStore.path}）但**没有密码**" +
                    "（env VAULTIX_STORE_PASSWORD 或 SIGNING_STORE_PASSWORD，或 " +
                    "keystore.properties 的 storePassword）"
            }
            // ★ 2026-11-01（#218.8）：把「只有 -Pandroid.injected.signing.*」这一种情况单独指出来。
            //   实测（本机 Gradle 9.5.1）：只传那四个属性时，走的就是这个分支、且**构建完全成功** ——
            //   AGP 的注入属性**不会**让这里的 hasReleaseSigning 变成 true。
            //   不点破的话，读者会以为是"密钥不对"，而其实是"密钥没送到"。
            val injectedOnly = project.hasProperty("android.injected.signing.store.file")
            val hint = if (injectedOnly) {
                "⚠️ 检测到 `-Pandroid.injected.signing.*` 属性，但**本脚本不读它们** —— " +
                    "请改用环境变量 SIGNING_KEYSTORE_PATH / SIGNING_STORE_PASSWORD" +
                    "（或 VAULTIX_*）下发密钥。"
            } else {
                ""
            }
            "未启用发布签名：$why ⇒ 退回旧行为：debug 用 Android debug 密钥签、release 不签。" +
                "⚠️ 这样的产物装不上已有发布签名的设备（需手动重签，见 .ai/conventions/8.7-环境.md）。" +
                hint
        },
    )

    // 分发维度：full（含 Bitwarden 网络同步）/ offline（仅 KDBX 本地）
    flavorDimensions += "distribution"
    productFlavors {
        create("full") {
            dimension = "distribution"
            // 默认即带 INTERNET 权限（见 src/full/AndroidManifest.xml）
        }
        create("offline") {
            dimension = "distribution"
            // 仅 KDBX 本地库：不申请 INTERNET 权限（见构建体系文档）
            manifestPlaceholders["internetPermission"] = ""
        }
    }


    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true

        // ★ 给 JVM 单测补一份**真实可用的 `org.json`**（2026-10-26，.ai/ISSUES.md #197）。
        //
        // 现象：单测里 `JSONObject("{...}")` 构造出来是空的 —— `has()` 恒 false、
        // `optString()` 返回 null、`toString()` 返回 null，任何解析 JSON 的逻辑
        // 在单测里都只会走"解析失败"分支，**看起来像被测代码有 bug**。
        //
        // 根因：AGP 的 mockable android.jar 把 `org.json.JSONObject` 的**所有方法**
        // 替换成"返回默认值"（`has` → `ireturn 0`、`getJSONObject` → `aconst_null`），
        // 连 `JSONObject(String)` 构造器也是空实现（`aload_0; invokespecial Object.<init>; return`）。
        // 于是"读 JSON"的代码在 JVM 单测里**根本跑不到真实逻辑**，而在真机上却是好的。
        //
        // 修法：把 `org.json:json` 加进单测 classpath（见 dependencies 里的
        // `testRuntimeOnly(libs.org.json)`）。Gradle 的测试 fork 把**测试运行时依赖**
        // 排在 `mockable-android.jar` 之前，于是真实实现优先被加载。
        // 这**不影响** app 编译与运行时 —— 那边用的是系统自带的 org.json。
        //
        // 守卫：`UnitTestEnvironmentTest` 会断言"单测里的 org.json 是真实实现"，
        // 依赖被误删或 AGP 改策略时会立刻红，而不是变成某个业务断言莫名失败。
    }
}

// ⚠️ 2026-12-24（#239 回归）：haze-glass 2.1.0 传递 `org.jetbrains.compose.foundation:1.12.2`
// 会把 AndroidX foundation 从 BOM 的 1.11.4 顶到 1.12.1；material3 1.5.0-alpha16 按
// 1.11.x 编译，运行到 OutlinedTextField 时抛
//   AbstractMethodError: CustomStyle.applyStyle(CustomStyleScope)
// （新建条目页必崩）。haze-glass 只用 foundation 的基础 API（Shape / Interaction / ScrollableState），
// 允许固定回 BOM 版本；升级 material3 时再一起解除这条 pin。
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "androidx.compose.foundation") {
            useVersion("1.11.4")
        }
    }
}

dependencies {
    // 金标联盟 ITGSA SharedView Kit（一镜到底 / 无缝过渡动画）：仅 12KB 桥接壳，实现全在 ROM。
    // ⚠️ 安全红线（2026-12-30 拍板路线 S1）：官方 Nexus 是 HTTP 明文 + 动态 `+` 版本，绝不引入；
    //    只使用本地钉版 AAR 并由 `SharedViewAarIntegrityTest` 固定校验 SHA-256。
    implementation(files("libs/sharedview-kit-1.0.0.5.aar"))

    // 荣耀通透控件 Kit（Translucent Component Kit）：官方本地钉版 AAR，走系统琉光材质引擎。
    // 官方 HTTPS CDN 下载实测 SHA-256 由 `HonorKitsIntegrityTest` 固定校验；不引远程动态仓。
    implementation(files("libs/hnvisualeffect-11.0.0.134.aar"))
    // 通透控件容器交互动画（isInteractive=true）内部引用 androidx.dynamicanimation 的 FloatPropertyCompat，
    // 官方裸 AAR 不声明传递依赖——真机实测缺它会抛 NoClassDefFoundError，故显式钉版 Google 官方 HTTPS 依赖。
    implementation("androidx.dynamicanimation:dynamicanimation:1.1.0")

    // 荣耀风险检测 Kit（Risk Detect Kit）：官方 HTTPS Maven 固定版本 JAR（官网公布 SHA-256 钉死），
    // 仅用纯本地只读/短采样接口（设备健康、前序应用、触控真伪），不引 mcs-services.json 云端服务。
    implementation(files("libs/magic-android-35.40.1.200.jar"))

    // Compose（版本由 Compose BOM 统一管理）
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    // ★ 2026-10-19：`ui-tooling` 只进 debug —— 它是 Android Studio 预览面板的渲染后端，
    //   正式包里用不到。之前项目里 0 条 @Preview，所以这条一直缺；补上它 + `@Preview`
    //   之后，改观感不用再"装包到真机看"（见 .ai/conventions/8.4 新纪律 4）。
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    // 壁纸直接取色：纯 HCT 调色板算法，不传递任何 Compose 依赖（见 libs.versions.toml）
    implementation(libs.material.color.utilities)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // 依赖注入
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // 存储 / 加密 / 异步
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.security.crypto)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.kotlinx.serialization.json)
    // 填充辅助规则表的拉取（公开 GitHub 资产，与 Bitwarden 同源）。
    implementation(libs.okhttp)
    implementation(libs.kotlinx.datetime)

    // OneDrive / Microsoft Graph —— KDBX 网盘同步的鉴权层（MSAL public client + PKCE）。
    implementation(libs.msal)
    // ⚠️ **只顶版本、不加新依赖**：MSAL → com.microsoft.identity:common:25.0.0 的 POM
    // 仍写 `opentelemetry-api 1.62.0`，而 1.62.0 落在 GHSA-ccrj-gw8r-854m 的受影响区间
    // （<= 1.66.0）。它只被 MSAL 的遥测链使用，1.x 内向后兼容 ⇒ 用 constraint 顶到修复版。
    // 不改成 `exclude` + 手写依赖树：那等于接管上游的依赖决议，下次升 MSAL 必炸。
    constraints {
        implementation("io.opentelemetry:opentelemetry-api:${libs.versions.opentelemetry.get()}")
        // Guava：运行时由 CameraX / Media3 传递带入 33.3.1-android，受
        // GHSA-xxph-c9ww-hj94（反序列化触发无界内存分配）影响 ⇒ 顶到修复版 33.7.2-android。
        implementation("com.google.guava:guava:${libs.versions.guava.get()}")
    }

    // 平台能力
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.autofill)
    implementation(libs.androidx.credentials)
    implementation(libs.coil.compose)

    // 扫码（TOTP 相机扫码）：CameraX 取流 + ZXing 解 QR
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)

    // 玻璃模糊（Haze）：顶栏 / 底栏共用同一 HazeState，各效果节点由库管理临时图层。
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.haze.glass)

    // Markdown 渲染（**唯一用途**：设置 →「版本」→ 检查更新对话框展示 Release notes）。
    // core 与 -m3 必须同版本（见 libs.versions.toml 的 markdownRenderer 说明）。
    implementation(libs.markdown.renderer)
    implementation(libs.markdown.renderer.m3)

    // ---- 项目模块：UI 只依赖 domain 接口 + data:repository 实现 ----
    implementation(projects.core.model)
    implementation(projects.core.common)
    // 2026-10-05 移除 `implementation(projects.core.ui)`：该模块只有一个零引用的
    // `VaultixTheme`（蓝色系），与本模块 `ui.theme.VaultixTheme` 同名不同色。
    // ⚠️ 类型安全项目访问器（`projects.core.ui`）**不会被纯文本搜到** ——
    // 删模块时必须同时清掉：①目录 ②settings.gradle.kts 的 include ③本行。
    // 漏掉第 ③ 处的表现是 detekt 阶段直接报
    // `Unresolved reference 'ui'`（2026-10-05 CI run 37732572340 实测）。
    implementation(projects.core.datastore)
    implementation(projects.domain)
    implementation(projects.data.repository)
    // ⚠️ `data:kdbx` **必须显式声明**（2026-09-17 踩）：
    // `data:repository` 是用 `implementation(projects.data.kdbx)` 引它的，
    // 而 `implementation` **不传递给上层消费者** ⇒ app 侧拿不到
    // `io.vaultix.data.kdbx.KdbxFileSource` 等类型，且报错极具误导性：
    //     e: KdbxCloudSyncAppModule.kt:151 Cannot access class
    //        'io.vaultix.data.kdbx.KdbxFileSource'.
    //        Check your module classpath for missing or conflicting dependencies.
    //     e: OneDriveKdbxFileSource.kt:35 Unresolved reference 'kdbx'.
    // 读起来像"依赖冲突"，实际只是少了这一行。
    // 不改成 `data:repository` 用 `api(...)`：那会把 KDBX 的全部实现
    // （含 kotpass）泄给每一个消费者的编译期 classpath，
    // 而 app 需要它只是因为 OneDrive 来源实现落在这里（见 KdbxCloudSyncAppModule）。
    implementation(projects.data.kdbx)

    // 测试
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
    // ViewModel / Flow 单测：Main 调度器替换（runTest + UnconfinedTestDispatcher）
    testImplementation(libs.kotlinx.coroutines.test)
    // ⚠️ **必须排在测试 classpath 最前面**：AGP 的 mockable android.jar 里的
    // `org.json.JSONObject` 全是"返回默认值"的空壳（`has()` 恒 false、
    // `JSONObject(String)` 构造器什么都不做），见 testOptions 里的长注释。
    // 用 `testRuntimeOnly` 而不是 `testImplementation`：单测源码**不直接** import
    // org.json，只是运行时需要真实实现替掉空壳。
    testRuntimeOnly(libs.org.json)
    // Compose BOM 必须同时声明给 androidTest 配置：ui-test-junit4 等依赖本身不带版本号
    // （在 catalog 中无 version），仅 implementation(platform(bom)) 不会传递给 androidTest，
    // 否则解析时版本为空（表现为 "Could not find androidx.compose.ui:ui-test-junit4:."）。
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
}

// AGP 9 内置 Kotlin：编译器选项改在顶层 kotlin {} 块配置（kotlinOptions 已废弃）。
// Kotlin 2.2+ 起 jvmTarget 必须用 JvmTarget 枚举，不再接受 Gradle 的 JavaVersion。
kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}
