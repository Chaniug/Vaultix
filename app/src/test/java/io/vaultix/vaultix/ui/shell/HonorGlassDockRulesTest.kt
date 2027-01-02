/*
 * Vaultix — app tests
 * Copyright (C) 2026 Vaultix contributors
 */
package io.vaultix.vaultix.ui.shell

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 修复版荣耀琉璃架构契约（2026-12-30 拍板「修复版荣耀方案」）：
 * - 顶栏三圆钮保持纯 Compose（不碰荣耀原生 View，点击热区与语义零干扰）；
 * - ⋮ 菜单与「+」面板走独立透明 Popup 窗口，绝不挂 `decorView`、绝不叠 `alpha(0f)` 隐形副本；
 * - 底栏双层大小嵌套：静态荣耀底槽 + 只平移不缩放的独立小透镜，L2 挖洞复用原 DockRow；
 * - 磨砂仅在 App 液态与荣耀液态两个开关全关时显现；两者写入原子互斥。
 */
class HonorGlassDockRulesTest {

    private fun sourceFile(rel: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, rel)
            if (candidate.isFile) return candidate
            dir = current.parentFile
        }
        error("找不到源码文件：$rel")
    }

    private fun read(rel: String): String =
        sourceFile(rel).readText()
            .replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")

    @Test
    fun `加号彩色琉璃面板三档统一且荣耀档走独立底部弹窗`() {
        val shell = read("app/src/main/java/io/vaultix/vaultix/ui/shell/MainShellScreen.kt")
        assertTrue("MainShellScreen 必须渲染亮点琉璃面板 GlassAddActionSheet", shell.contains("GlassAddActionSheet("))
        assertTrue("琉璃面板不应包在 if (liquidGlassDock) 分支里", !shell.contains("if (liquidGlassDock)"))
        val plus = read("app/src/main/java/io/vaultix/vaultix/ui/shell/GlassAddActionSheet.kt")
        assertTrue("亮点彩色卡片布局保持 glassCards = true", plus.contains("glassCards = true"))
        assertTrue("荣耀开启时 + 面板外层换独立荣耀底部弹窗", plus.contains("HonorGlassBottomSheetPopup("))
    }

    @Test
    fun `荣耀玻璃绝不挂decorView且圆角顺序与容器零缩放`() {
        val surface = read("app/src/main/java/io/vaultix/vaultix/ui/shell/HonorGlassDockSurface.kt")
        val widgets = read("app/src/main/java/io/vaultix/vaultix/ui/glass/HonorGlassWidgets.kt")
        assertTrue("荣耀底栏严禁再挂 decorView（跨树坐标同步是错位根因）", !surface.contains("decorView"))
        assertTrue("荣耀弹窗外壳严禁再挂 decorView", !widgets.contains("decorView"))
        assertTrue("荣耀玻璃容器绝不允许对 glass/compose 做 scaleX 缩放（方形离屏残影根因）",
            !surface.contains("glass.scaleX") && !surface.contains("compose.scaleX"))

        // 字节码契约：先 setVisualEffect 再 setRadius，最后开圆角裁切子 View。
        val vsIdx = widgets.indexOf("glass.setVisualEffect(effect)")
        val radiusIdx = widgets.indexOf("glass.setRadius(r)", vsIdx)
        assertTrue("必须先 setVisualEffect 再 setRadius（反序圆角不生效）", vsIdx >= 0 && radiusIdx > vsIdx)
        assertTrue("必须开启 setCornerRadiusWithClipChildren 裁切玻璃内子内容",
            widgets.contains("glass.setCornerRadiusWithClipChildren("))
        assertTrue("面板与底槽统一 isInteractive=false，容器不晃动",
            widgets.contains("setInteractive(false)"))

        // DockTabItem/AddButton 自带 graphicsLayer，旧 clipPath 挖洞裁不到独立 RenderNode ⇒
        // 透镜胶囊内铺高不透明琉璃底盖实底层 + drawWithContent 矢量缩放绘制放大行（禁位图 graphicsLayer 拉伸）。
        assertTrue("底栏必须使用原 DockRow 手势与图标，且不传半残的 clipPath 挖洞控制器",
            surface.contains("DockRow(") && surface.contains("lensController = null"))
        assertTrue("透镜放大内容必须走 drawWithContent + withTransform 矢量绘制，禁用位图 graphicsLayer 拉伸",
            surface.contains("drawWithContent") && surface.contains("withTransform"))
        assertTrue("玻璃层必须触摸穿透，把点击全部交给 DockRow",
            surface.contains("TouchThroughFrameLayout") && surface.contains("override fun dispatchTouchEvent"))

        val shell = read("app/src/main/java/io/vaultix/vaultix/ui/shell/MainShellScreen.kt")
        assertTrue("弹出 + 面板时底栏实现不得换层", !shell.contains("!showAddSheet && !showGenerator"))
    }

    @Test
    fun `荣耀透镜放大行与玻璃壳同宿主树且同帧读位置`() {
        val surface = read("app/src/main/java/io/vaultix/vaultix/ui/shell/HonorGlassDockSurface.kt")
        assertTrue("禁止再建独立 ComposeView（其重组晚于宿主 offset = 慢一槽）",
            !surface.contains("ComposeView") && !surface.contains("setContent"))
        assertTrue("玻璃壳与放大行必须在同一宿主帧读 lens.x",
            surface.contains("geometry.lensRect(lens.x.floatValue, density)"))
        assertTrue("放大行必须 clip 到透镜胶囊并以 rect.center 缩放",
            surface.contains("clipPath(lensCapsulePath(") && surface.contains("pivot = rect.center"))
    }

    @Test
    fun `磨砂只在两液态全关显现且两液态写入互斥`() {
        val prefs = read("core/datastore/src/main/java/io/vaultix/datastore/GlassPreferences.kt")
        val liquidOffHonor =
            "prefs[LIQUID_GLASS_DOCK] = enabled\n            if (enabled) prefs[HONOR_GLASS_DOCK] = false"
        val honorOffLiquid =
            "prefs[HONOR_GLASS_DOCK] = enabled\n            if (enabled) prefs[LIQUID_GLASS_DOCK] = false"
        assertTrue("开启 App 液态必须原子关掉荣耀液态", prefs.contains(liquidOffHonor))
        assertTrue("开启荣耀液态必须原子关掉 App 液态", prefs.contains(honorOffLiquid))
    }

    @Test
    fun `顶栏圆钮纯Compose且弹窗文字前景色与库名显式兜底`() {
        val btn = read("app/src/main/java/io/vaultix/vaultix/ui/glass/GlassIconButton.kt")
        assertTrue("顶栏按钮严禁挂荣耀玻璃容器", !btn.contains("HonorGlass") && !btn.contains("LocalHonorGlassEnabled"))

        val items = read("app/src/main/java/io/vaultix/vaultix/ui/items/ItemsScreen.kt")
        val honorMenu = read("app/src/main/java/io/vaultix/vaultix/ui/items/HonorItemsMoreMenu.kt")
        assertTrue("ItemsScreen 荣耀分支必须调用荣耀菜单弹窗组件", items.contains("HonorMoreMenuPopup("))
        assertTrue("荣耀菜单弹窗组件内部必须走 HonorGlassDropdownPopup", honorMenu.contains("HonorGlassDropdownPopup("))

        val widgets = read("app/src/main/java/io/vaultix/vaultix/ui/glass/HonorGlassWidgets.kt")
        assertTrue("弹窗外壳必须用 Surface(contentColor = ...) 补齐 LocalContentColor，且默认回落 onSurface",
            widgets.contains("contentColor = foreground") &&
                widgets.contains("val foreground = if (invert) cs.inverseOnSurface else cs.onSurface"))

        val rawItems = sourceFile("app/src/main/java/io/vaultix/vaultix/ui/items/ItemsScreen.kt").readText()
        val nameIdx = rawItems.indexOf("text = card.name,")
        val headerSlice = if (nameIdx >= 0) rawItems.substring(nameIdx, nameIdx + 320) else ""
        assertTrue("库名必须显式声明 onSurface 颜色，防 LocalContentColor 默认黑",
            headerSlice.contains("color = MaterialTheme.colorScheme.onSurface"))
    }

    @Test
    fun `荣耀原生档加号珠走原生HnVisualEffectLayout_其他档仍自绘`() {
        val surface = read("app/src/main/java/io/vaultix/vaultix/ui/shell/HonorGlassDockSurface.kt")
        val dock = read("app/src/main/java/io/vaultix/vaultix/ui/shell/VaultixBottomDock.kt")
        assertTrue("荣耀底栏 L2 必须给 DockRow 传 nativeBubble = true",
            surface.contains("nativeBubble = true"))
        assertTrue("必须提供原生玻璃珠组件且复用 createTouchThroughGlass（同一套材质/触摸穿透）",
            surface.contains("fun HonorNativeGlassBubble(") &&
                surface.contains("createTouchThroughGlass(ctx, radiusPx"))
        assertTrue("AddButton 必须在 nativeBubble 时改用 HonorNativeGlassBubble",
            dock.contains("if (nativeBubble)") &&
                dock.contains("HonorNativeGlassBubble(modifier = Modifier.fillMaxSize())"))
        assertTrue("非荣耀档仍必须保留自绘 LiquidGlassLayer（source = null）",
            dock.contains("source = null"))
    }
}
