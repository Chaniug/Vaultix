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
            // 2026-12-24：底栏与顶栏统一走 Haze 后，旧的自研全屏录源已移除
            // （每帧多录一块整屏图层却无人消费）；现在唯一源是内容层的 Haze 源。
            assertFalse(
                "$rel 不再挂已废弃的自研全屏源（底栏已改 Haze Glass）",
                text.contains(".liquidGlassContentSourceFromLocal()"),
            )
            assertTrue("$rel 内容层必须挂 Haze 源", text.contains(".vaultixHazeSourceFromLocal()"))
        }
    }

    @Test
    fun `顶栏模糊安全降级不建第二块源采样图层并保留关闭回退`() {
        val glass = readCode("io/vaultix/vaultix/ui/glass/TopBarBlur.kt")
        assertFalse(
            "顶栏不得新建 GraphicsLayer 采样 contentLayer（Android 17 HWUI 父链成环 ⇒ 冷启动栈溢出）",
            glass.contains("rememberGraphicsLayer()"),
        )
        assertFalse("不能借底栏的 effectLayer（两个消费者会互相覆盖）", glass.contains("source.effectLayer"))
        assertFalse("不得 drawLayer 引入第二处源图层引用", glass.contains("drawLayer("))
        assertTrue(glass.contains("drawRect(brush = scrim)"))
        assertTrue(glass.contains(".drawBehind"))

        val bar = readCode("io/vaultix/vaultix/ui/common/ExpressiveTopBar.kt")
        assertTrue("主壳顶栏必须走 Haze 模糊", bar.contains("topBarHazeBackdrop("))
        assertTrue(bar.contains("Modifier.background(blurSurface.copy(alpha = barBackgroundAlpha))"))
        assertTrue(bar.contains("isLiquidGlassBlurSupported()"))
        assertTrue("顶栏模糊开启时背景仍需在 statusBarsPadding 前", bar.contains(".then(barBgModifier)"))
    }

    @Test
    fun `主壳顶栏走Haze且源下沉到顶栏兄弟容器避免祖先Source嵌套`() {
        val haze = readCode("io/vaultix/vaultix/ui/glass/VaultixHaze.kt")
        assertTrue("顶栏模糊必须走 Haze 官方 blur 节点", haze.contains(".hazeBlur("))
        assertTrue("必须显式使用 Sources 输入（非更贵的 Backdrop）", haze.contains("HazeInput.Sources("))
        assertTrue("顶栏需渐进模糊渐隐", haze.contains("HazeProgressive.verticalGradient("))
        assertTrue("需指定性能档位", haze.contains("HazePerformanceMode.Balanced"))

        // Haze 2.1.0 禁止 hazeEffect 在祖先 hazeSource 录制期间绘制（IllegalArgumentException），
        // 因此源必须挂在内容容器（顶栏兄弟）而非包住顶栏的外层 Box。
        val contentSource = readCode("io/vaultix/vaultix/ui/glass/TopBarBlur.kt")
        assertFalse("外层 Box 不能再登记 Haze 源", contentSource.contains("vaultixHazeSource("))
        for (rel in listOf(
            "io/vaultix/vaultix/ui/items/ItemsScreen.kt",
            "io/vaultix/vaultix/ui/totp/TotpCodesScreen.kt",
            "io/vaultix/vaultix/ui/cardwallet/CardWalletScreen.kt",
            "io/vaultix/vaultix/ui/settings/SettingsScreen.kt",
        )) {
            val text = readCode(rel)
            assertTrue(
                "$rel 内容容器必须挂 Haze 源（顶栏与底栏共同采样）",
                text.contains(".vaultixHazeSourceFromLocal()"),
            )
        }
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

    @Test
    fun `通行密钥页与条目详情页接入局部顶部模糊且源挂内容层兄弟`() {
        // 2026-12-24 晚（用户「通行密钥界面上方的模糊感没有做出来，具体条目里也没有」）：
        // 这两页不在 MainShell 的 Haze Provider 内 ⇒ 每页自持 rememberSubpageTopBlur()，
        // 源挂在内容层（顶栏兄弟层）上，顶栏只通过 CompositionLocalProvider 拿到 hazeState。
        for (rel in listOf(
            "io/vaultix/vaultix/ui/passkeys/PasskeysScreen.kt",
            "io/vaultix/vaultix/ui/detail/ItemDetailScreen.kt",
            "io/vaultix/vaultix/ui/folders/FoldersScreen.kt",
        )) {
            val text = readCode(rel)
            assertTrue("$rel 必须自持 rememberSubpageTopBlur()", text.contains("rememberSubpageTopBlur()"))
            assertTrue("$rel 内容层必须挂 subpageTopBlurSource", text.contains("subpageTopBlurSource(subpageBlur)"))
            assertTrue(
                "$rel 顶栏必须走 LocalVaultixHazeState providers",
                text.contains("LocalVaultixHazeState provides subpageBlur.hazeState"),
            )
            assertTrue(
                "$rel 顶栏必须走 LocalTopBarBlurEnabled providers",
                text.contains("LocalTopBarBlurEnabled provides subpageBlur.active"),
            )
            val srcIdx = text.indexOf("subpageTopBlurSource(subpageBlur)")
            val topBarIdx = text.indexOf("VaultixExpressiveTopBar(")
            assertTrue("$rel 顶栏必须在源之后（兄弟层，非源内）", topBarIdx > srcIdx)
        }
    }

    @Test
    fun `纯黑主题也给顶部模糊且遮罩基色换近黑`() {
        // 2026-12-24 深夜（用户「深色模式下顶栏模糊都看不到」）：
        // 之前 `ExpressiveTopBar` / `rememberSubpageTopBlur` 把「surface 是纯黑」(OLED 省电)
        // 当作模糊没意义的信号直接禁用 ⇒ 深色 + 纯黑用户完全看不到模糊。
        // 现在：不再屏蔽；纯黑时遮罩基色换 TOP_SCRIM_OLED_BASE（近黑），渐变才有层次。
        assertTrue("纯黑遮罩基色必须是近黑而不是纯黑", topBarBackdropColor(Color.Black) == TOP_SCRIM_OLED_BASE)
        assertTrue("非纯黑 surface 原样透传", topBarBackdropColor(Color(0xFF111110)) == Color(0xFF111110))
        val bar = readCode("io/vaultix/vaultix/ui/common/ExpressiveTopBar.kt")
        assertFalse("顶栏不得再以纯黑为由禁用模糊", bar.contains("!oledBlack"))
        assertFalse("顶栏不得再判 oledBlack", bar.contains("val oledBlack"))
        assertTrue("顶栏遮罩基色必须走 topBarBackdropColor 转换", bar.contains("topBarBackdropColor("))
        val glass = readCode("io/vaultix/vaultix/ui/glass/TopBarBlur.kt")
        assertFalse("二级页不得再以纯黑为由排除模糊", glass.contains("!oledBlack"))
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
