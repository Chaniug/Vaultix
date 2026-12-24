package io.vaultix.vaultix.ui.glass

import androidx.compose.ui.graphics.Color
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 顶部模糊（2026-12-24）的形状纯函数 + 架构约束防退化测试。
 *
 * 为什么钉源码文本：这类错「编译过、运行不崩、只看一帧截图也未必立刻发现」——
 * 例如源又包回了顶栏（标题被糊出重影）、浮层去借底栏的 `effectLayer`（和底栏互相覆盖）、
 * 下缘渐变 alpha 不是 0（顶栏底部多出一条硬边色带）。
 */
class TopBarBlurTest {

    private val mainDir = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val javaDir = File(mainDir, "java")

    private fun read(rel: String): String = File(javaDir, rel).readText()

    @Test
    fun `顶部模糊生效判据是开关与系统能力的合取`() {
        assertTrue(topBarBlurActive(requested = true, blurSupported = true))
        assertFalse(topBarBlurActive(requested = false, blurSupported = true))
        assertFalse(topBarBlurActive(requested = true, blurSupported = false))
    }

    @Test
    fun `渐变遮罩从顶部到底部透明度单调递减且下缘归零`() {
        val stops = topBarScrimColorStops(Color(0xFF112233))
        assertTrue(stops.size >= 3)
        assertEquals(0f, stops.first().first, 0.0001f)
        assertEquals(1f, stops.last().first, 0.0001f)
        var prevStop = -1f
        var prevAlpha = 1.1f
        for ((stop, color) in stops) {
            assertTrue("stop 必须严格递增", stop > prevStop)
            assertTrue("alpha 必须单调递减（上浓下淡），实际 ${color.alpha} > $prevAlpha", color.alpha <= prevAlpha)
            assertEquals("遮罩基色 RGB 应保持主题色本身", 0x112233L, rgbOf(color))
            prevStop = stop
            prevAlpha = color.alpha
        }
        assertEquals("下缘 alpha 必须为 0，否则顶栏底部多出硬边色带", 0f, stops.last().second.alpha, 0.0001f)
    }

    @Test
    fun `源由内容层登记而不在壳层包住顶栏`() {
        val shell = read("io/vaultix/vaultix/ui/shell/MainShellScreen.kt")
        assertFalse(
            "壳层 Box 不能再包整页挂 liquidGlassSource（会把顶栏标题录进源）",
            shell.contains(".liquidGlassSource(source = glassSource"),
        )
        assertTrue(shell.contains("LocalLiquidGlassSource provides glassSource"))
        assertTrue(shell.contains("LocalTopBarBlurEnabled provides"))

        val tabs = listOf(
            "io/vaultix/vaultix/ui/items/ItemsScreen.kt",
            "io/vaultix/vaultix/ui/totp/TotpCodesScreen.kt",
            "io/vaultix/vaultix/ui/cardwallet/CardWalletScreen.kt",
            "io/vaultix/vaultix/ui/settings/SettingsScreen.kt",
        )
        for (rel in tabs) {
            val text = read(rel)
            val hookIdx = text.indexOf(".liquidGlassContentSourceFromLocal()")
            assertTrue("$rel 内容层必须挂顶部模糊源", hookIdx >= 0)
            val paddingIdx = text.indexOf(".padding(padding)", hookIdx)
            assertTrue("$rel 挂源必须放在 .padding(padding) 外侧，否则源下沿被选择栏抬走", paddingIdx > hookIdx)
        }
    }

    @Test
    fun `顶栏模糊自备中转层且裁剪绘制并保留关闭回退`() {
        val glass = readCode("io/vaultix/vaultix/ui/glass/TopBarBlur.kt")
        assertTrue("顶栏必须自备 scratch 中转层", glass.contains("rememberGraphicsLayer()"))
        assertFalse("不能借底栏的 effectLayer（两个消费者会互相覆盖）", glass.contains("source.effectLayer"))
        assertTrue(glass.contains("clipRect("))
        assertTrue(glass.contains(".drawBehind"))

        val bar = readCode("io/vaultix/vaultix/ui/common/ExpressiveTopBar.kt")
        assertTrue(bar.contains("topBarGlassBackdrop("))
        assertTrue(bar.contains("Modifier.background(blurSurface.copy(alpha = barBackgroundAlpha))"))
        assertTrue(bar.contains("isLiquidGlassBlurSupported()"))
        assertTrue("顶栏模糊开启时背景仍需在 statusBarsPadding 前", bar.contains(".then(barBgModifier)"))
    }

    @Test
    fun `外观页开关走三态与能力双禁用`() {
        val appearance = read("io/vaultix/vaultix/ui/settings/AppearanceScreen.kt")
        assertTrue(appearance.contains("onCheckedChange = viewModel::setTopBarBlur"))
        assertTrue(appearance.contains("topBarBlur == null -> null"))
        assertTrue(appearance.contains("topBarBlur == true -> stringResource(R.string.setting_top_bar_blur_desc)"))
        assertTrue(appearance.contains("value = topBarBlur,"))
        assertTrue(appearance.contains("onCheckedChange = viewModel::setTopBarBlur,"))
    }

    @Test
    fun `十个设置二级页与权限页全部接入顶部模糊且让位随滚动滚走`() {
        val pages = listOf(
            "settings/AboutAppScreen.kt",
            "settings/AppearanceScreen.kt",
            "settings/AutofillSettingsScreen.kt",
            "settings/CloudAccountsScreen.kt",
            "settings/ConversionScreen.kt",
            "settings/ImportExportScreen.kt",
            "settings/KdbxCloudGuideScreen.kt",
            "settings/UnlockMethodScreen.kt",
            "settings/VaultManagementScreen.kt",
            "permissions/PermissionsScreen.kt",
        )
        for (rel in pages) {
            val text = readCode("io/vaultix/vaultix/ui/$rel")
            assertTrue("$rel 缺少 rememberSubpageTopBlur", text.contains("rememberSubpageTopBlur()"))
            assertTrue("$rel 顶栏缺模糊背景", text.contains("subpageTopBarBackground(topBlur)"))
            assertTrue("$rel 顶栏缺透明色", text.contains("subpageTopBarColors(topBlur)"))
            val sourceIdx = text.indexOf(".subpageTopBlurSource(topBlur)")
            val scrollIdx = text.indexOf(".verticalScroll(rememberScrollState())", sourceIdx)
            val padIdx = text.indexOf(".padding(topBarContentPadding(padding))", scrollIdx)
            assertTrue("$rel 源必须在内容容器上", sourceIdx >= 0)
            assertTrue("$rel 源必须在 verticalScroll 外（固定视口）", scrollIdx > sourceIdx)
            assertTrue("$rel 让位 padding 必须在 verticalScroll 内（随滚动滚走）", padIdx > scrollIdx)
        }

        val glass = read("io/vaultix/vaultix/ui/glass/TopBarBlur.kt")
        assertTrue(glass.contains("topBarContentPadding(padding: PaddingValues)"))
        val app = read("io/vaultix/vaultix/ui/VaultixApp.kt")
        assertTrue(app.contains("LocalTopBarBlurPreference provides topBarBlur"))
    }

    private fun rgbOf(color: Color): Long =
        (((color.red * 255).toInt() and 0xFF).toLong() shl 16) or
            (((color.green * 255).toInt() and 0xFF).toLong() shl 8) or
            ((color.blue * 255).toInt() and 0xFF).toLong()

    /** 剥块注释与行注释后再做源码断言（避免 KDoc 里解释「不借 effectLayer」反而被字符串命中）。 */
    private fun stripComments(text: String): String =
        text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("//[^\n]*"), "")

    private fun readCode(rel: String): String = stripComments(read(rel))
}
