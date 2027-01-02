// 根工程只声明插件，具体配置在各模块中完成。
// 参考文档：Docs/11-工程规范与构建体系.md
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    // ⚠️ AGP 9 起内置 Kotlin，禁止声明或应用 kotlin-android
    //    （会与内置 kotlin 扩展冲突：Cannot add extension with name 'kotlin'）。
    // kotlin-jvm 仅把 KGP（版本见 libs.versions.toml 的 kotlin）带上 classpath，
    // 覆盖 AGP 内置 Kotlin 版本，实现多模块统一 Kotlin 版本；任何模块都不得 apply 它。
    alias(libs.plugins.kgp) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.ksp) apply false
    // 覆盖率：仅 core:crypto 应用（M0 只有该模块有单元测试与覆盖率门禁）
    alias(libs.plugins.kover) apply false
    // Detekt（P1 质量门禁）：由下方 subprojects 统一为所有 Android 模块开启
    alias(libs.plugins.detekt) apply false
}

// ---- Detekt 统一门禁（P1）----
// 对所有 Android 模块（app / core:* / data:* / domain）应用 detekt：
// 阈值见 config/detekt/detekt.yml（对齐 Docs/16 硬上限）。
// 2.0 插件按 source set / compilation 自动注册类型解析任务（含 AGP 内置 Kotlin）。
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import dev.detekt.gradle.extensions.DetektExtension

// Kotlin 2.5 元数据兼容：Hilt 2.60.1 传递的 kotlin-metadata-jvm 2.3.21 最高只支持 2.4.0 元数据，
// 在 Hilt 的 KSP 与 javac 注解处理 classpath 上强制对齐到当前 Kotlin 版本（不影响运行时依赖）。
val kotlinMetadataVersion: String = libs.versions.kotlin.get()

// ---- Android 模块公共编译口径（2026-12-26 复用排查 P1-3）----
// 此前 11 个 build.gradle.kts 逐字重复 compileSdk / minSdk / compileOptions / JVM 17，
// 升级 SDK 或 JDK 要改 11 处、漏一处就出现模块口径分叉。统一收编到此处单一真源；
// 各模块只保留 namespace 与自己的依赖。
val vaultixCompileSdk = 37
// 2027-01-02（#52 适配）：haze 2.3.0 要 37.1、markdown-renderer 0.47.0 要 37.2，
// AAR metadata 门禁卡 checkFullDebugAarMetadata ⇒ compileSdk 需 37.2（minor SDK）。
// targetSdk/minSdk 不动：compileSdk 只决定能看见的 API，不影响安装目标。
val vaultixCompileSdkMinor = 2
val vaultixMinSdk = 26
val vaultixTargetSdk = 37

subprojects {
    plugins.withId("com.android.application") {
        extensions.configure<ApplicationExtension> {
            compileSdk = vaultixCompileSdk
            compileSdkMinor = vaultixCompileSdkMinor
            defaultConfig {
                minSdk = vaultixMinSdk
                targetSdk = vaultixTargetSdk
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
        }
        enableVaultixDetekt()
    }
    plugins.withId("com.android.library") {
        extensions.configure<LibraryExtension> {
            compileSdk = vaultixCompileSdk
            compileSdkMinor = vaultixCompileSdkMinor
            defaultConfig { minSdk = vaultixMinSdk }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
        }
        enableVaultixDetekt()
    }
    plugins.withId("com.google.dagger.hilt.android") {
        configurations.configureEach {
            if (name.startsWith("ksp", ignoreCase = true) ||
                name.contains("annotationProcessor", ignoreCase = true)
            ) {
                resolutionStrategy.force("org.jetbrains.kotlin:kotlin-metadata-jvm:$kotlinMetadataVersion")
            }
        }
    }
}

fun Project.enableVaultixDetekt() {
    pluginManager.apply("dev.detekt")
    extensions.configure<DetektExtension>("detekt") {
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        // 在 detekt 内置默认配置之上叠加我们的阈值（未提及的规则保持默认）
        buildUponDefaultConfig.set(true)
    }
}
