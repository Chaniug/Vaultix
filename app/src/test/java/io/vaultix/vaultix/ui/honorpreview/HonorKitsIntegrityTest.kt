package io.vaultix.vaultix.ui.honorpreview

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 荣耀 Kit 本地包供应链完整性 + 安全隔离契约测试（2026-12-30）：
 * - 通透控件 AAR 固定实测 SHA-256；风险检测 JAR 匹配荣耀官网「版本信息」公布的 SHA-256；
 * - 绝不引入明文 HTTP 仓或 Maven 坐标 `com.hihonor.mcs:` 动态绑定（要求 `mcs-services.json` + 审批）；
 * - 新增的独立详情 / 亮码 Activity 非导出、显式关预测式返回（与「预测式返回默认关闭」拍板一致）；
 * - 启动独立详情 / 亮码页严禁 `FLAG_ACTIVITY_NEW_TASK`（防分叉任务栈破坏返回路径）；
 * - 全局 `<application>` 保持 `enableOnBackInvokedCallback="false"`（无缝动画与预测返回不叠播）。
 */
class HonorKitsIntegrityTest {

    private val appDir: File =
        File(".").takeIf { File(it, "src/main/AndroidManifest.xml").isFile } ?: File("app")

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun `通透控件AAR与风险检测JAR哈希必须匹配审计值`() {
        val aar = File(appDir, "libs/hnvisualeffect-11.0.0.134.aar")
        assertTrue("缺少通透控件 AAR：${aar.absolutePath}", aar.isFile)
        assertTrue(
            "通透控件 AAR SHA-256 不符，拒绝使用被替换的包",
            sha256Hex(aar) == TRANSLUCENT_AAR_SHA256,
        )

        val jar = File(appDir, "libs/magic-android-35.40.1.200.jar")
        assertTrue("缺少风险检测 JAR：${jar.absolutePath}", jar.isFile)
        assertTrue(
            "风险检测 JAR SHA-256 与官网版本信息页公布值不符",
            sha256Hex(jar) == RISK_JAR_OFFICIAL_SHA256,
        )
    }

    @Test
    fun `构建脚本只用本地钉版包_不引HTTP或需审批Maven坐标`() {
        val gradleText = File(appDir, "build.gradle.kts").readText()
        assertTrue(gradleText.contains("files(\"libs/hnvisualeffect-11.0.0.134.aar\")"))
        // 真机实测缺它会 NoClassDefFoundError(FloatPropertyCompat) 闪退，必须钉住此传递依赖
        assertTrue(gradleText.contains("androidx.dynamicanimation:dynamicanimation:1.1.0"))
        assertTrue(gradleText.contains("files(\"libs/magic-android-35.40.1.200.jar\")"))
        assertFalse("禁止引入需后台审批与 mcs-services.json 的 magic-android Maven 依赖",
            gradleText.contains("com.hihonor.mcs:magic-android:"))
        assertFalse("禁止引入通透控件远程动态依赖", gradleText.contains("hnvisualeffect:"))
        assertFalse("禁止明文 HTTP Maven 仓", gradleText.contains("maven { url = uri(\"http://"))
    }

    @Test
    fun `独立详情与亮码页非导出且关闭预测式返回且不开新任务栈`() {
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        for (name in listOf(
            ".ui.detail.ItemDetailActivity",
            ".ui.qr.CodeFullscreenActivity",
            ".ui.honorpreview.HonorTranslucentPreviewActivity",
            ".ui.honorpreview.HonorSecuritySelfCheckActivity",
        )) {
            val idx = manifest.indexOf("android:name=\"$name\"")
            assertTrue("Manifest 未注册 $name", idx >= 0)
            val tagEnd = manifest.indexOf("/>", idx).takeIf { it > 0 } ?: manifest.indexOf(">", idx)
            val tag = manifest.substring(idx, tagEnd + 1)
            assertTrue("$name 必须 exported=false：$tag", tag.contains("android:exported=\"false\""))
        }
        for (name in listOf(".ui.detail.ItemDetailActivity", ".ui.qr.CodeFullscreenActivity")) {
            val idx = manifest.indexOf("android:name=\"$name\"")
            val tagEnd = manifest.indexOf("/>", idx)
            val tag = manifest.substring(idx, tagEnd + 1)
            assertTrue("$name 必须关闭预测式返回预览：$tag", tag.contains("android:enableOnBackInvokedCallback=\"false\""))
        }

        val appTagStart = manifest.indexOf("<application")
        val appTagEnd = manifest.indexOf(">", appTagStart)
        val appTag = manifest.substring(appTagStart, appTagEnd + 1)
        assertTrue("全局预测式返回必须保持默认关闭", appTag.contains("android:enableOnBackInvokedCallback=\"false\""))

        val detailSrc = File(appDir, "src/main/java/io/vaultix/vaultix/ui/detail/ItemDetailActivity.kt").readText()
        val codeSrc = File(appDir, "src/main/java/io/vaultix/vaultix/ui/qr/CodeFullscreenActivity.kt").readText()
        assertFalse("ItemDetailActivity 启动器禁止 NEW_TASK",
            detailSrc.contains("addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)"))
        assertFalse("CodeFullscreenActivity 启动器禁止 NEW_TASK",
            codeSrc.contains("addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)"))
    }

    companion object {
        private const val TRANSLUCENT_AAR_SHA256 =
            "60fda147e308baa57168845d2e6d2ca03c77defc16ab7e73466bec2d42f4d8fc"
        private const val RISK_JAR_OFFICIAL_SHA256 =
            "eaac80cd47020d65fc06ff8cb6f0d55f57265a8d63a3b5ac040ac04b6f3ef3ef"
    }
}
