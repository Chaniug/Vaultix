package io.vaultix.vaultix.ui.motionpreview

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SharedView Kit 本地 AAR 完整性与供应链红线测试（2026-12-30 拍板路线 S1）：
 * - 本地钉版 `sharedview-kit-1.0.0.5.aar` 的 SHA-256 必须与已审计哈希逐字一致（防被静默替换）；
 * - 桥接 AAR 必须保持 12KB 量级（不允许混入额外实现库或代码膨胀）；
 * - `app/build.gradle.kts` 绝不引用官方明文 HTTP 仓 `nexus.itgsa.com` 或动态 `+` 版本；
 * - R8 混淆规则 `proguard-rules.pro` 保留 ROM 反射契约类，防正式包混淆后找不到实现。
 */
class SharedViewAarIntegrityTest {

    private val appDir: File = File(".").takeIf { File(it, "build.gradle.kts").isFile } ?: File("app")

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
    fun `本地钉版AAR哈希与大小必须匹配已审计版本`() {
        val aar = File(appDir, "libs/sharedview-kit-1.0.0.5.aar")
        assertTrue("缺少本地钉版 AAR：${aar.absolutePath}", aar.isFile)
        assertEquals(
            "SharedView AAR 内容被改动（SHA-256 不符）！绝不允许换成未审计版本",
            EXPECTED_SHA256,
            sha256Hex(aar),
        )
        assertTrue("AAR 应为 12KB 桥接壳，实际 ${aar.length()} 字节", aar.length() < MAX_AAR_BYTES)
    }

    @Test
    fun `构建配置与proguard不得回退到HTTP动态仓且须保留ROM契约`() {
        val gradleText = File(appDir, "build.gradle.kts").readText()
        assertFalse("禁止引用 ITGSA 明文 HTTP Nexus 仓", gradleText.contains("nexus.itgsa.com"))
        assertTrue(
            "必须显式使用本地钉版 AAR files(\"libs/sharedview-kit-1.0.0.5.aar\")",
            gradleText.contains("files(\"libs/sharedview-kit-1.0.0.5.aar\")"),
        )

        val proguard = File(appDir, "proguard-rules.pro").readText()
        assertTrue(
            "proguard-rules.pro 必须保留 com.itgsa 与 com.androidex 契约类防 R8 混淆反射失败",
            proguard.contains("-keep class com.androidex.animation.sharedview.** { *; }") &&
                proguard.contains("com.itgsa.animation.sharedview.ViewAnimationManager"),
        )
    }

    companion object {
        private const val EXPECTED_SHA256 =
            "7c0937ecde545a262619e5fa19d56a21b0ad3fd8013cbc4fe058c497808702bd"
        private const val MAX_AAR_BYTES = 32_768L
    }
}
