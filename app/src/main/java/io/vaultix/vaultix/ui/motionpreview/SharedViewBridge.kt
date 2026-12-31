package io.vaultix.vaultix.ui.motionpreview

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itgsa.animation.sharedview.ViewAnimationConfig
import com.itgsa.animation.sharedview.ViewAnimationExtras
import com.itgsa.animation.sharedview.ViewAnimationListener
import com.itgsa.animation.sharedview.ViewAnimationManager
import io.vaultix.common.logging.VaultixLog
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.datastore.VaultixPreferencesDefaults
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.ThemeMode
import io.vaultix.vaultix.ui.theme.VaultixAccentPalette
import io.vaultix.vaultix.ui.theme.VaultixTheme
import io.vaultix.vaultix.ui.theme.rememberWallpaperSeed
import kotlin.math.roundToInt

/**
 * ITGSA SharedView Kit（金标联盟「一镜到底 / 无缝过渡动画」）桥接层（2026-12-30 路线 S1）。
 *
 * ## 安全与兼容边界
 * - 桥接 AAR 仅 12KB stub，真正执行器在 ROM（`com.androidex.animation.sharedview.*`）。
 *   因此所有调用一律 `runCatching` 包裹：ROM 缺失实现或接口异常时静默返回 `false` / `null`，
 *   绝不把异常抛给业务、绝不影响主详情 `NavHost` 锁栈。
 * - 能力判据**唯一真源**是 [ViewAnimationManager.isViewAnimationSupported]（> 0 即支持），
 *   **绝不按品牌名 / 机型硬编码**（OPPO / vivo / 小米 / 荣耀任意一家 ROM 实现都可能支持）。
 * - 监听回调写 `VaultixLog`（非敏感日志，TAG `VaultixSharedView`）：
 *   在「开发者日志」里能直接验证 ROM 引擎是否真实回调了开始 / 结束 / 取消。
 */
internal object SharedViewBridge {
    private const val TAG = "VaultixSharedView"
    private const val EXTRA_EDGE_FILL_MODE_VALUE = 1

    /** 当前 ROM 是否声明支持 SharedView 一镜到底（返回协议版本号 > 0）。 */
    fun isSupported(): Boolean = protocolVersion() > 0

    /** 读取 ROM 协议版本（不支持或异常返回 0）。 */
    fun protocolVersion(): Int =
        runCatching { ViewAnimationManager.isViewAnimationSupported() }.getOrDefault(0)

    /**
     * 生成「卡片 → 全屏」的一镜到底 [ActivityOptions]（**Bitmap 源接口**，官方 README 推荐的不变形路径）。
     *
     * 实测教训（2026-12-30 真机三连测取证）：Compose `AndroidView` 内源 View 若带自定义
     * `outlineProvider` / `clipToOutline`，ROM View 源自动截图会把它截成细横条；
     * 改用应用自绘 Bitmap + 显式屏幕 Rect + radiusPx，尺寸与内容完全可控，截图 100% 完整。
     *
     * @param thumbnail 源卡片完整截图（不可 recycle，动画期间由 Kit 持有）
     * @param boundsOnScreen 源卡片在**屏幕坐标系**下的矩形（与 `getViewAnimationExtras` 的 SCREEN 声明一致）
     * @param cornerRadiusPx 源卡片圆角半径（**单位 px**）
     * @param listBackgroundArgb 返回落点（列表页）实际底色 ARGB（README Q8）
     */
    fun makeOpenOptions(
        thumbnail: android.graphics.Bitmap,
        boundsOnScreen: android.graphics.Rect,
        cornerRadiusPx: Float,
        listBackgroundArgb: Int? = null,
    ): ActivityOptions? =
        runCatching {
            val config = ViewAnimationConfig().setRadius(cornerRadiusPx)
            if (listBackgroundArgb != null) {
                config.setColor(listBackgroundArgb)
            }
            val bundle = config.toBundle()
            putIntExtraIfDeclared(
                bundle,
                ViewAnimationExtras.EXTRA_EDGE_FILL_MODE,
                EXTRA_EDGE_FILL_MODE_VALUE,
            )
            putIntExtraIfDeclared(
                bundle,
                ViewAnimationExtras.EXTRA_FALLBACK_ANIM_TYPE,
                EXTRA_FALLBACK_ANIM_EXPLODE_OUT,
            )
            val listener = object : ViewAnimationListener {
                override fun onAnimationStart(animMode: Int) {
                    VaultixLog.d(TAG) { "SharedView open anim start mode=$animMode" }
                }

                override fun onAnimationCancel(animMode: Int) {
                    VaultixLog.d(TAG) { "SharedView anim cancel mode=$animMode" }
                }

                override fun onAnimationEnd(animMode: Int) {
                    VaultixLog.d(TAG) { "SharedView open anim end mode=$animMode" }
                }
            }
            ViewAnimationManager.makeViewAnimationOptions(
                thumbnail,
                boundsOnScreen,
                cornerRadiusPx,
                bundle,
                listener,
            )
        }.onFailure {
            VaultixLog.w(TAG) { "makeViewAnimationOptions(bitmap) failed: ${it.javaClass.simpleName}" }
        }.getOrNull()

    /** 返回时在 `finish()` **之前**刷新返回目标配置（必须在 `super.finish()` 前调用）。 */
    fun applyExitTransition(
        activity: Activity,
        cornerRadiusPx: Float,
        listBackgroundArgb: Int? = null,
    ) {
        runCatching {
            val config = ViewAnimationConfig().setRadius(cornerRadiusPx)
            if (listBackgroundArgb != null) config.setColor(listBackgroundArgb)
            val bundle = config.toBundle()
            ViewAnimationManager.overrideViewAnimationTransition(activity, bundle)
        }.onFailure {
            VaultixLog.w(TAG) { "overrideViewAnimationTransition failed, skip: ${it.javaClass.simpleName}" }
        }
    }

    private fun putIntExtraIfDeclared(bundle: Bundle, key: String, value: Int) {
        val extras = runCatching { ViewAnimationManager.getViewAnimationExtras() }.getOrNull()
            ?: return
        val type = extras[key]?.substringBefore('|')?.trim()
        if (type == "int") bundle.putInt(key, value)
    }

    private const val EXTRA_FALLBACK_ANIM_EXPLODE_OUT = 4

    // ---- 真实 UI 列表卡片源位置缓存（纯几何坐标，不存任何条目文本/密码） ----
    private val itemBoundsLock = Any()
    private val itemBoundsMap = object : LinkedHashMap<String, android.graphics.Rect>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, android.graphics.Rect>?): Boolean =
            size > MAX_CACHED_ITEM_BOUNDS
    }

    /** 记录列表某行卡片当前的屏幕坐标（由 Compose `onGloballyPositioned` 调用）。 */
    fun recordItemBounds(itemId: String, boundsInRoot: androidx.compose.ui.geometry.Rect, rootView: View) {
        val screenRect = screenRectOf(boundsInRoot, rootView)
        if (screenRect.width() <= 0 || screenRect.height() <= 0) return
        synchronized(itemBoundsLock) { itemBoundsMap[itemId] = screenRect }
    }

    /** 读取某条目最近一次屏幕坐标（拷贝返回，防外部修改内部缓存）。 */
    fun itemBounds(itemId: String): android.graphics.Rect? =
        synchronized(itemBoundsLock) { itemBoundsMap[itemId]?.let { android.graphics.Rect(it) } }

    /** 把 Compose 根坐标系下的矩形换算为**屏幕绝对坐标**矩形（与 `getLocationOnScreen` 同基准）。 */
    fun screenRectOf(
        boundsInRoot: androidx.compose.ui.geometry.Rect,
        rootView: View,
    ): android.graphics.Rect {
        val loc = IntArray(2)
        rootView.getLocationOnScreen(loc)
        return android.graphics.Rect(
            loc[0] + boundsInRoot.left.roundToInt(),
            loc[1] + boundsInRoot.top.roundToInt(),
            loc[0] + boundsInRoot.right.roundToInt(),
            loc[1] + boundsInRoot.bottom.roundToInt(),
        )
    }

    // Kit 动画期间会持有缩略图引用：只保留最新一张的强引用、绝不手动 recycle，防 ROM 绘制崩溃。
    @Volatile
    private var retainedThumbnail: android.graphics.Bitmap? = null

    /** 在调用 `startActivity` 之前持有源缩略图，动画结束后由下一次启动覆盖释放引用给 GC。 */
    fun retainThumbnail(bitmap: android.graphics.Bitmap) {
        retainedThumbnail = bitmap
    }

    private const val MAX_CACHED_ITEM_BOUNDS = 64
}

/** 从任意包装 Context 中安全解出宿主 [Activity]（找不到时返回 null）。 */
internal fun Context.findActivityOrNull(): Activity? {
    var ctx: Context? = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? Activity
}

/**
 * 构建**纯图形演示卡**（源卡与详情 Hero 共用同一个工厂函数！）：
 * - 只有纯色圆角底 + 居中两个半透明圆环几何装饰，**不放任何文字进截图**——
 *   一镜到底截图缩放时纯图形绝对不变形、无文字拉伸，首尾视觉同源不跳变；
 * - 显式挂圆角 [android.view.ViewOutlineProvider] + `clipToOutline`，让 ROM 精确读取 Outline 圆角。
 */
internal fun buildDemoCardVisual(
    context: android.content.Context,
    card: MotionDemoCard,
    radiusPx: Float,
): android.widget.FrameLayout {
    val density = context.resources.displayMetrics.density
    val box = android.widget.FrameLayout(context).apply {
        // 不设自定义 outlineProvider / clipToOutline：纯 GradientDrawable 圆角背景最干净。

        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(card.backgroundColor)
        }
        tag = TAG_CARD_ROOT
    }
    // 中央两个叠放的柔和圆环（纯装饰几何，缩放时同步形变非常丝滑）
    val outerSize = (DECOR_OUTER_DP * density).toInt()
    val strokePx = (DECOR_STROKE_DP * density).toInt().coerceAtLeast(1)
    val outerRing = View(context).apply {
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(DECOR_RING_FILL)
            setStroke(strokePx, DECOR_RING_STROKE)
        }
    }
    val innerSize = (DECOR_INNER_DP * density).toInt()
    val innerDot = View(context).apply {
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(DECOR_DOT_FILL)
        }
    }
    box.addView(
        outerRing,
        android.widget.FrameLayout.LayoutParams(outerSize, outerSize, android.view.Gravity.CENTER),
    )
    box.addView(
        innerDot,
        android.widget.FrameLayout.LayoutParams(innerSize, innerSize, android.view.Gravity.CENTER),
    )
    return box
}

/**
 * 用纯 Canvas 绘制与 [buildDemoCardVisual] **像素级一致**的卡片 Bitmap（供 Bitmap 源接口使用）。
 * 不依赖 View 的硬件 RenderNode 截图，保证边缘、圆角与圆环完整清晰。
 */
internal fun renderDemoCardBitmap(
    card: MotionDemoCard,
    widthPx: Int,
    heightPx: Int,
    radiusPx: Float,
    density: Float,
): android.graphics.Bitmap {
    val bmp = android.graphics.Bitmap.createBitmap(
        widthPx.coerceAtLeast(1),
        heightPx.coerceAtLeast(1),
        android.graphics.Bitmap.Config.ARGB_8888,
    )
    val canvas = android.graphics.Canvas(bmp)
    val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = card.backgroundColor
        style = android.graphics.Paint.Style.FILL
    }
    canvas.drawRoundRect(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat(), radiusPx, radiusPx, bgPaint)

    val cx = bmp.width / 2f
    val cy = bmp.height / 2f
    val ringPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        alpha = 60
        style = android.graphics.Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, (DECOR_OUTER_DP * density) / 2f, ringPaint)
    val strokePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        alpha = 140
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = DECOR_STROKE_DP * density
    }
    canvas.drawCircle(cx, cy, (DECOR_OUTER_DP * density) / 2f, strokePaint)
    val dotPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        alpha = 66
        style = android.graphics.Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, (DECOR_INNER_DP * density) / 2f, dotPaint)
    return bmp
}

private const val TAG_CARD_ROOT = "sv_demo_card_visual"
private const val DECOR_OUTER_DP = 36f
private const val DECOR_INNER_DP = 22f
private const val DECOR_STROKE_DP = 1.5f
private const val DECOR_RING_FILL = 0x3DFFFFFF
private const val DECOR_RING_STROKE = 0x8CFFFFFF.toInt()
private const val DECOR_DOT_FILL = 0x42FFFFFF

/** 演示卡片固定色板（源卡与目标详情 Hero 同色，保证一镜到底颜色连续；固定浅色底深字对比度充足）。 */
internal data class MotionDemoCard(
    val index: Int,
    val backgroundColor: Int,
)

internal val MOTION_DEMO_CARDS: List<MotionDemoCard> = listOf(
    MotionDemoCard(1, Color.rgb(233, 213, 255)),
    MotionDemoCard(2, Color.rgb(214, 228, 255)),
    MotionDemoCard(3, Color.rgb(209, 250, 229)),
    MotionDemoCard(4, Color.rgb(254, 243, 199)),
    MotionDemoCard(5, Color.rgb(255, 228, 230)),
    MotionDemoCard(6, Color.rgb(224, 231, 255)),
)

internal fun motionDemoCardOf(index: Int): MotionDemoCard =
    MOTION_DEMO_CARDS.firstOrNull { it.index == index } ?: MOTION_DEMO_CARDS.first()

/** 预览页主题：直接跟随用户在 Vaultix 设置里的主题模式 / 色板 / 动态取色 / 纯黑偏好。 */
@Composable
internal fun MotionPreviewTheme(
    preferences: VaultixPreferences,
    content: @Composable () -> Unit,
) {
    val themeMode by preferences.themeMode
        .collectAsStateWithLifecycle(initialValue = VaultixPreferencesDefaults.THEME_MODE)
    val accentPalette by preferences.accentPalette
        .collectAsStateWithLifecycle(initialValue = VaultixPreferencesDefaults.ACCENT_PALETTE)
    val dynamicColor by preferences.dynamicColor
        .collectAsStateWithLifecycle(initialValue = false)
    val wallpaperSeed by rememberWallpaperSeed(enabled = dynamicColor)
    val oledPureBlack by preferences.oledPureBlack
        .collectAsStateWithLifecycle(initialValue = false)
    VaultixTheme(
        themeMode = ThemeMode.from(themeMode),
        accentPalette = VaultixAccentPalette.from(accentPalette),
        dynamicColor = dynamicColor,
        oledPureBlack = oledPureBlack,
        wallpaperSeed = wallpaperSeed,
        content = content,
    )
}

/** 卡片标题（两页共用同一文案源）。 */
@Composable
internal fun motionCardTitle(card: MotionDemoCard): String =
    stringResource(R.string.shared_view_detail_title_fmt, card.index)

/** 源卡副标题。 */
@Composable
internal fun motionCardSubtitle(card: MotionDemoCard): String =
    stringResource(R.string.shared_view_card_subtitle_fmt, card.index)
