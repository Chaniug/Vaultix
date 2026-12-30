package io.vaultix.vaultix.ui.honorpreview

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import com.hihonor.uikit.transparency.api.HnGlassEffect
import com.hihonor.uikit.transparency.api.HnMaterialType
import com.hihonor.uikit.transparency.api.HnSceneType
import com.hihonor.uikit.transparency.api.HnVisualEffectLayout
import com.hihonor.uikit.transparency.api.HnWidgetSize
import com.hihonor.uikit.transparency.api.IColorChangedReceiver
import io.vaultix.common.logging.VaultixLog
import io.vaultix.vaultix.R

/**
 * 荣耀原生液态玻璃体验场（Translucent Component Kit，调用系统琉光材质引擎）。
 *
 * 官方 Skill 文档明确：**纯 Compose 同层背景不是通透容器的最佳场景**（子 View 背景不透明会遮挡材质），
 * 通透容器最适合「悬浮在内容层之上的功能层：顶部工具栏、底部 Dock、菜单、弹出框」。
 * 因此本体验场用纯原生 View 搭建：
 * 1. 底层彩色卡片 `ScrollView` 滚动，验证液态折射 / 磨砂模糊 / 色彩穿透；
 * 2. 顶部悬浮玻璃工具栏 + 底部悬浮玻璃 Dock（`HnGlassEffect` + `isInteractive` 原生按压形变/光感）；
 * 3. `IColorChangedReceiver` 实时读取背景亮度并自动反色文字，同时把回调结果写在屏幕上验证；
 * 4. **跨窗通透弹窗**测试：独立 Window `Dialog` 包裹 `HnVisualEffectLayout`（子 View 背景透明），
 *    测试官方 `WindowBlurManager` 跨窗模糊对下方 Activity 的实际表现。
 */
class HonorTranslucentPreviewActivity : FragmentActivity() {

    private lateinit var topGlass: HnVisualEffectLayout
    private lateinit var dockGlass: HnVisualEffectLayout
    private lateinit var telemetryView: TextView
    private lateinit var materialButton: Button
    private lateinit var presetButton: Button
    private lateinit var interactiveButton: Button
    private lateinit var seekLabel: TextView

    private val glassLabels = mutableListOf<TextView>()
    private val glassButtons = mutableListOf<Pair<HnVisualEffectLayout, HnSceneType>>()
    private val glassButtonLabels = mutableListOf<TextView>()
    private val glassButtonCounts = mutableMapOf<TextView, Int>()
    private var materialMode = GlassMaterialMode.FOLLOW_SYSTEM
    // 官方导航栏/工具栏选型推荐 SMALL + GENERAL（轻量模糊、更透、不遮内容），替代偏实的弹窗面板档 BIG_GENERAL
    private var scenePreset = GlassScenePreset.SMALL_GENERAL
    private var interactive = true
    private var customLevel: Float? = null

    private val colorReceiver = object : IColorChangedReceiver {
        override fun colorChanged(type: Int, fraction: Float, isDarkMode: Boolean, bundle: Bundle?) {
            val fg = if (isDarkMode) Color.WHITE else DARK_TEXT_COLOR
            runOnUiThread {
                glassLabels.forEach { it.setTextColor(fg) }
                lastBrightnessInfo = getString(R.string.honor_glass_brightness_fmt, fraction, isDarkMode)
                refreshTelemetry()
            }
        }
    }

    @Volatile
    private var lastBrightnessInfo: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!io.vaultix.vaultix.isDevBuild) {
            finish()
            return
        }
        val root = FrameLayout(this)
        root.setBackgroundColor(resolveWindowBackground())

        root.addView(buildColorfulBackdrop())
        buildTopGlassBar(root)
        buildBottomGlassDock(root)
        buildNativeGlassButtons(root)
        buildControlPanel(root)

        setContentView(root)
        applyGlass()
        refreshTelemetry()
    }

    override fun onDestroy() {
        runCatching {
            topGlass.setVisualEffect(null)
            dockGlass.setVisualEffect(null)
            glassButtons.forEach { (layout, _) -> layout.setVisualEffect(null) }
        }.getOrElse { Unit }
        super.onDestroy()
    }

    private fun buildColorfulBackdrop(): ScrollView {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(resolveWindowBackground())
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val hPad = dp(v = 20)
            setPadding(hPad, statusBarHeight() + dp(v = 76), hPad, dp(v = 340))
        }
        val colors = intArrayOf(
            Color.rgb(124, 77, 255), Color.rgb(255, 112, 67), Color.rgb(33, 150, 243),
            Color.rgb(0, 200, 83), Color.rgb(255, 179, 0), Color.rgb(236, 64, 122),
            Color.rgb(0, 188, 212), Color.rgb(92, 107, 192), Color.rgb(255, 82, 82),
            Color.rgb(105, 240, 174), Color.rgb(255, 214, 64), Color.rgb(178, 235, 242),
        )
        repeat(BACKDROP_CARD_COUNT) { index ->
            val cardColor = colors[index % colors.size]
            val card = TextView(this).apply {
                text = getString(R.string.honor_glass_demo_card_fmt, index + 1)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, CARD_TEXT_SP)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(v = 24), 0, dp(v = 24), 0)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(v = 26).toFloat()
                    setColor(cardColor)
                }
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(v = 128),
            ).apply { bottomMargin = dp(v = 18) }
            column.addView(card, lp)
        }
        scroll.addView(column)
        return scroll
    }

    private fun buildTopGlassBar(root: FrameLayout) {
        topGlass = HnVisualEffectLayout(this)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.TRANSPARENT)
        }
        val titles = listOf(
            getString(R.string.honor_glass_tab_back),
            getString(R.string.honor_glass_tab_title),
            getString(R.string.honor_glass_tab_action),
        )
        titles.forEach { t ->
            val tv = makeGlassLabel(t)
            bar.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        topGlass.addView(bar, FrameLayout.LayoutParams(MATCH, MATCH))
        val lp = FrameLayout.LayoutParams(MATCH, dp(v = 58)).apply {
            leftMargin = dp(v = 16)
            rightMargin = dp(v = 16)
            topMargin = statusBarHeight() + dp(v = 10)
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        }
        root.addView(topGlass, lp)
    }

    private fun buildBottomGlassDock(root: FrameLayout) {
        dockGlass = HnVisualEffectLayout(this)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.TRANSPARENT)
        }
        val titles = listOf(
            getString(R.string.nav_passwords),
            getString(R.string.nav_authenticator),
            getString(R.string.nav_card_wallet),
            getString(R.string.nav_settings),
        )
        titles.forEach { t ->
            val tv = makeGlassLabel(t).apply {
                setOnClickListener {
                    VaultixLog.d(TAG) { "Glass dock tapped: $t" }
                }
            }
            bar.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        dockGlass.addView(bar, FrameLayout.LayoutParams(MATCH, MATCH))
        val lp = FrameLayout.LayoutParams(MATCH, dp(v = 64)).apply {
            leftMargin = dp(v = 24)
            rightMargin = dp(v = 24)
            bottomMargin = dp(v = 272)
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        root.addView(dockGlass, lp)
    }

    private fun makeGlassLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, BAR_TEXT_SP)
        gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setBackgroundColor(Color.TRANSPARENT)
        isClickable = true
        isFocusable = true
        setPadding(dp(v = 4), dp(v = 6), dp(v = 4), dp(v = 6))
        glassLabels.add(this)
    }

    /**
     * 两个原生液态玻璃按钮（官方按钮推荐尺寸 SMALL）：直接悬浮在滚动色卡之上，
     * 展示玻璃框、isInteractive 原生按压形变与光感、点击计数自证交互可用。
     */
    private fun buildNativeGlassButtons(root: FrameLayout) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.TRANSPARENT)
        }
        val presets = listOf(
            Triple(HnSceneType.GENERAL, R.string.honor_glass_btn_sg, R.string.honor_glass_btn_sg),
            Triple(HnSceneType.IMMERSIVE, R.string.honor_glass_btn_si, R.string.honor_glass_btn_si),
        )
        presets.forEachIndexed { idx, (scene, labelRes, _) ->
            val host = HnVisualEffectLayout(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
            }
            val labelView = TextView(this).apply {
                text = getString(labelRes)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, BAR_TEXT_SP)
                gravity = Gravity.CENTER
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundColor(Color.TRANSPARENT)
            }
            host.addView(labelView, FrameLayout.LayoutParams(MATCH, MATCH))
            host.setOnClickListener {
                val next = (glassButtonCounts[labelView] ?: 0) + 1
                glassButtonCounts[labelView] = next
                labelView.text = getString(R.string.honor_glass_btn_count_fmt, getString(labelRes), next)
            }
            val itemLp = LinearLayout.LayoutParams(0, dp(v = 54), 1f).apply {
                if (idx == 0) rightMargin = dp(v = 12) else leftMargin = dp(v = 12)
            }
            row.addView(host, itemLp)
            glassButtons.add(host to scene)
            glassButtonLabels.add(labelView)
            glassLabels.add(labelView)
        }
        val lp = FrameLayout.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(v = 24)
            rightMargin = dp(v = 24)
            bottomMargin = dp(v = 346)
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        root.addView(row, lp)
        applyNativeButtonEffects()
    }

    private fun applyNativeButtonEffects() {
        glassButtons.forEach { (host, scene) ->
            runCatching {
                host.setVisualEffect(null)
                val effect = HnGlassEffect().apply {
                    setWidgetSize(HnWidgetSize.SMALL)
                    setSceneType(scene)
                    setRadius(dp(v = 27))
                    setInteractive(interactive)
                    customLevel?.let { setTransparencyLevel(it) }
                    if (materialMode == GlassMaterialMode.FORCE_LIQUID) {
                        setMaterialType(HnMaterialType.LIQUID_GLASS)
                    } else if (materialMode == GlassMaterialMode.FORCE_FROSTED) {
                        setMaterialType(HnMaterialType.FROSTED_GLASS)
                    }
                }
                host.setRadius(dp(v = 27))
                host.background = null
                host.setVisualEffect(effect)
            }.fold(onSuccess = {}, onFailure = {})
        }
    }

    private fun buildControlPanel(root: FrameLayout) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            elevation = PANEL_ELEVATION
            setPadding(dp(v = 12), dp(v = 10), dp(v = 12), dp(v = 10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(v = 20).toFloat()
                setColor(panelBackgroundColor())
            }
        }

        telemetryView = TextView(this).apply {
            setTextColor(primaryPanelTextColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TELEMETRY_TEXT_SP)
            setPadding(dp(v = 4), 0, dp(v = 4), dp(v = 6))
        }
        panel.addView(telemetryView)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        materialButton = Button(this).apply {
            setOnClickListener {
                materialMode = GlassMaterialMode.entries[(materialMode.ordinal + 1) % GlassMaterialMode.entries.size]
                applyGlass()
                refreshControlButtons()
            }
        }
        presetButton = Button(this).apply {
            setOnClickListener {
                scenePreset = GlassScenePreset.entries[(scenePreset.ordinal + 1) % GlassScenePreset.entries.size]
                applyGlass()
                refreshControlButtons()
            }
        }
        row1.addView(materialButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row1.addView(presetButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        interactiveButton = Button(this).apply {
            setOnClickListener {
                interactive = !interactive
                applyGlass()
                refreshControlButtons()
            }
        }
        val crossWindowButton = Button(this).apply {
            text = getString(R.string.honor_glass_cross_window_btn)
            setOnClickListener { showCrossWindowGlassDialog() }
        }
        row2.addView(interactiveButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(crossWindowButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        panel.addView(row2)

        buildSeekControls(panel)

        val lp = FrameLayout.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(v = 12)
            rightMargin = dp(v = 12)
            bottomMargin = dp(v = 10)
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        root.addView(panel, lp)
        refreshControlButtons()
        refreshSeekLabel()
    }

    private fun buildSeekControls(panel: LinearLayout) {
        val seekRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        seekLabel = TextView(this).apply {
            setTextColor(primaryPanelTextColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, SEEK_LABEL_SP)
        }
        val resetFollow = Button(this).apply {
            text = getString(R.string.honor_glass_follow_system)
            setOnClickListener {
                customLevel = null
                applyGlass()
                refreshSeekLabel()
            }
        }
        seekRow.addView(seekLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        seekRow.addView(resetFollow)
        panel.addView(seekRow)

        val seek = SeekBar(this).apply {
            max = LEVEL_PERCENT_INT
            progress = INITIAL_SEEK_PROGRESS
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        customLevel = progress / LEVEL_PERCENT_MAX
                        applyGlass()
                        refreshSeekLabel()
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }
        panel.addView(seek)
    }

    private fun applyGlass() {
        configureGlassLayout(topGlass, radiusDp = 29)
        configureGlassLayout(dockGlass, radiusDp = 32)
        applyNativeButtonEffects()
    }

    private fun configureGlassLayout(layout: HnVisualEffectLayout, radiusDp: Int) {
        // 官方最佳实践：切换效果先清 null 再设置新 effect；所有参数在 setVisualEffect 之前配置好。
        layout.setVisualEffect(null)
        val effect = HnGlassEffect()
        effect.setWidgetSize(widgetSizeForPreset())
        effect.setSceneType(sceneTypeForPreset())
        effect.setRadius(dp(v = radiusDp))
        layout.setRadius(dp(v = radiusDp))

        // 材质：只有用户显式强制时才 setMaterialType（否则默认跟随系统「液态/磨砂」设置）。
        when (materialMode) {
            GlassMaterialMode.FOLLOW_SYSTEM -> Unit
            GlassMaterialMode.FORCE_LIQUID -> effect.setMaterialType(HnMaterialType.LIQUID_GLASS)
            GlassMaterialMode.FORCE_FROSTED -> effect.setMaterialType(HnMaterialType.FROSTED_GLASS)
        }
        // 通透度：不设置则默认 -1 跟随系统；拖动滑块才显式 setTransparencyLevel(0.0~1.0)。
        customLevel?.let { effect.setTransparencyLevel(it) }
        effect.setInteractive(interactive)
        effect.addColorChangedReceiver(colorReceiver)
        runCatching {
            layout.background = null
            layout.setVisualEffect(effect)
            applyErrorText = ""
        }.onFailure {
            // 兜底防闪退（runCatching 同时捕 Throwable/Error）：若 ROM 或依赖异常，退化为半透明圆角底板并如实显示
            applyErrorText = getString(R.string.honor_glass_apply_fallback_note)
            VaultixLog.w(TAG) { "setVisualEffect fallback: ${it.javaClass.simpleName}" }
            layout.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(v = radiusDp).toFloat()
                setColor(Color.argb(FALLBACK_BG_ALPHA, FALLBACK_GRAY, FALLBACK_GRAY, FALLBACK_GRAY))
            }
        }
    }

    @Volatile
    private var applyErrorText: String = ""

    private fun widgetSizeForPreset(): HnWidgetSize = when (scenePreset) {
        GlassScenePreset.BIG_GENERAL, GlassScenePreset.BIG_IMMERSIVE -> HnWidgetSize.BIG
        GlassScenePreset.SMALL_GENERAL, GlassScenePreset.SMALL_IMMERSIVE -> HnWidgetSize.SMALL
    }

    private fun sceneTypeForPreset(): HnSceneType = when (scenePreset) {
        GlassScenePreset.BIG_IMMERSIVE, GlassScenePreset.SMALL_IMMERSIVE -> HnSceneType.IMMERSIVE
        GlassScenePreset.BIG_GENERAL, GlassScenePreset.SMALL_GENERAL -> HnSceneType.GENERAL
    }

    /**
     * 跨窗通透弹窗试验：独立 Window Dialog，透明窗口底色 + 关闭系统 Dim 遮罩，让 `HnGlassEffect`
     * 自己承担跨窗模糊与材质（检验 `WindowBlurManager` 跨窗口模糊在弹窗上的真实表现）。
     */
    private fun showCrossWindowGlassDialog() {
        val dialog = Dialog(this)
        val container = HnVisualEffectLayout(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
            val p = dp(v = 24)
            setPadding(p, p, p, dp(v = 16))
        }
        val titleTv = TextView(this).apply {
            text = getString(R.string.honor_glass_dialog_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, DIALOG_TITLE_SP)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundColor(Color.TRANSPARENT)
        }
        val bodyTv = TextView(this).apply {
            text = getString(R.string.honor_glass_dialog_msg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, DIALOG_BODY_SP)
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(0, dp(v = 10), 0, dp(v = 18))
        }
        content.addView(titleTv)
        content.addView(bodyTv)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setBackgroundColor(Color.TRANSPARENT)
        }
        val closeTv = TextView(this).apply {
            text = getString(R.string.action_close)
            setTextColor(DIALOG_ACCENT_COLOR)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, DIALOG_BTN_SP)
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(v = 16), dp(v = 10), dp(v = 16), dp(v = 10))
            setOnClickListener { dialog.dismiss() }
        }
        btnRow.addView(closeTv)
        content.addView(btnRow)
        container.addView(content, FrameLayout.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT))

        val effect = HnGlassEffect()
        effect.setWidgetSize(HnWidgetSize.BIG)
        effect.setSceneType(HnSceneType.GENERAL)
        effect.setRadius(dp(v = 28))
        effect.setInteractive(true)
        effect.addColorChangedReceiver(colorReceiver)
        glassLabels.add(titleTv)
        glassLabels.add(bodyTv)
        container.setRadius(dp(v = 28))
        runCatching { container.setVisualEffect(effect) }.getOrElse { Unit }

        dialog.setContentView(container)
        dialog.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.setOnDismissListener {
            container.setVisualEffect(null)
            glassLabels.remove(titleTv)
            glassLabels.remove(bodyTv)
        }
        dialog.show()
        val dialogWidth = (resources.displayMetrics.widthPixels * DIALOG_WIDTH_RATIO).toInt()
        dialog.window?.setLayout(dialogWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun refreshControlButtons() {
        val matLabel = when (materialMode) {
            GlassMaterialMode.FOLLOW_SYSTEM -> getString(R.string.honor_glass_mode_follow)
            GlassMaterialMode.FORCE_LIQUID -> getString(R.string.honor_glass_material_liquid)
            GlassMaterialMode.FORCE_FROSTED -> getString(R.string.honor_glass_material_frosted)
        }
        materialButton.text = getString(R.string.honor_glass_material_btn_fmt, matLabel)
        val presetLabel = when (scenePreset) {
            GlassScenePreset.BIG_GENERAL -> getString(R.string.honor_glass_preset_bg)
            GlassScenePreset.BIG_IMMERSIVE -> getString(R.string.honor_glass_preset_bi)
            GlassScenePreset.SMALL_GENERAL -> getString(R.string.honor_glass_preset_sg)
            GlassScenePreset.SMALL_IMMERSIVE -> getString(R.string.honor_glass_preset_si)
        }
        presetButton.text = presetLabel
        interactiveButton.text = getString(
            if (interactive) R.string.honor_glass_interactive_on else R.string.honor_glass_interactive_off,
        )
        refreshSeekLabel()
        refreshTelemetry()
    }

    private fun refreshSeekLabel() {
        seekLabel.text = if (customLevel == null) {
            getString(R.string.honor_glass_level_follow)
        } else {
            getString(R.string.honor_glass_level_custom_fmt, ((customLevel ?: 0f) * LEVEL_PERCENT_MAX).toInt())
        }
    }

    private fun refreshTelemetry() {
        if (!::telemetryView.isInitialized) return
        val base = getString(
            R.string.honor_glass_telemetry_fmt,
            getString(TranslucentBridge.levelLabelRes(TranslucentBridge.materialLevel(this))),
            getString(TranslucentBridge.materialLabelRes(TranslucentBridge.currentMaterial(this))),
        )
        val lines = mutableListOf(base)
        if (lastBrightnessInfo.isNotBlank()) lines.add(lastBrightnessInfo)
        if (applyErrorText.isNotBlank()) lines.add(applyErrorText)
        telemetryView.text = lines.joinToString("\n")
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + ROUND_HALF).toInt()

    private fun resolveWindowBackground(): Int {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.colorBackground, tv, true)
        return if (tv.resourceId != 0) androidx.core.content.ContextCompat.getColor(this, tv.resourceId) else tv.data
    }

    private fun statusBarHeight(): Int {
        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) resources.getDimensionPixelSize(resId) else dp(v = 24)
    }

    private fun primaryPanelTextColor(): Int = if (isNightMode()) Color.WHITE else PANEL_TEXT_DARK

    private fun isNightMode(): Boolean =
        resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun panelBackgroundColor(): Int {
        val night = resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        return if (night) PANEL_BG_DARK else PANEL_BG_LIGHT
    }

    companion object {
        private const val TAG = "VaultixTranslucent"
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val BACKDROP_CARD_COUNT = 16
        private const val CARD_TEXT_SP = 20f
        private const val BAR_TEXT_SP = 14f
        private const val TELEMETRY_TEXT_SP = 11f
        private const val DIALOG_TITLE_SP = 18f
        private const val DIALOG_BODY_SP = 14f
        private const val DIALOG_BTN_SP = 15f
        private const val PANEL_ELEVATION = 12f
        private const val DIALOG_WIDTH_RATIO = 0.86f
        private const val LEVEL_PERCENT_MAX = 100f
        private const val LEVEL_PERCENT_INT = 100
        private const val INITIAL_SEEK_PROGRESS = 50
        private const val SEEK_LABEL_SP = 12f
        private const val FALLBACK_BG_ALPHA = 210
        private const val FALLBACK_GRAY = 240
        private const val ROUND_HALF = 0.5f
        private val DARK_TEXT_COLOR = Color.rgb(24, 24, 32)
        private val DIALOG_ACCENT_COLOR = Color.rgb(99, 102, 241)
        private val PANEL_BG_DARK = Color.rgb(30, 30, 34)
        private val PANEL_BG_LIGHT = Color.rgb(250, 250, 252)
        private val PANEL_TEXT_DARK = Color.rgb(28, 28, 32)
    }
}
