package io.vaultix.vaultix.ui.detail

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.vaultix.datastore.GlassPreferences
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.vaultix.ui.glass.LocalTopBarBlurPreference
import io.vaultix.vaultix.ui.glass.isLiquidGlassBlurSupported
import io.vaultix.vaultix.ui.motionpreview.SharedViewBridge
import io.vaultix.vaultix.ui.motionpreview.findActivityOrNull
import io.vaultix.vaultix.ui.theme.VaultixStandaloneActivityTheme
import javax.inject.Inject

/**
 * 由荣耀 / 厂商系统引擎（ITGSA SharedView）接管的独立条目详情 Activity。
 *
 * ## 为什么存在（2026-12-30 用户拍板「无缝动画接进真实项目」）
 * SharedView 是**跨窗口（Activity）**系统动画：NavHost 内部路由切换不开新窗口，ROM 引擎无法接管。
 * 把「详情页必须在 MainActivity NavHost 内 + 纯横向位移」这条当年治预测式返回闪屏的旧处方松开一道口：
 * 仅在「无缝过渡动画」开关开启且 ROM 真实支持时，列表卡片点按改走本 Activity；
 * 开关关闭或不支持时仍走原 NavHost [ItemRoute]，原契约完整保留、随时可回退。
 *
 * ## 安全红线（不可动摇）
 * 1. **不加 `NEW_TASK`、不改 `taskAffinity`**：默认压在 MainActivity 同一任务栈之上，返回栈为 `[Main, Detail]`；
 * 2. **明文绝不进 Intent extras**：只传 `vaultId` / `itemId`（键名与 [ItemDetailViewModel] 的
 *    `SavedStateHandle` 键一致），条目内容由本 Activity 内部从已解锁库流中读取；
 * 3. **锁库即销毁**：订阅 `observeUnlockedVaultIds()`，一旦对应库不在已解锁集合中立即 `finish()`，
 *    退后台触发自动锁定后也不会在栈里留下可回看明文的详情页；
 * 4. **关闭预测式返回预览**：Manifest 中本 `<activity>` 显式 `enableOnBackInvokedCallback="false"`，
 *    避免手势拖动先缩小露底、松手后再缩回卡片的双段动画；返回统一走 `finish()` 前的 SharedView 配置刷新。
 */
@AndroidEntryPoint
class ItemDetailActivity : FragmentActivity() {

    @Inject
    lateinit var preferences: VaultixPreferences

    @Inject
    lateinit var vaultRepository: VaultRepository

    @Inject
    lateinit var glassPreferences: GlassPreferences

    private var skipKitExit = false
    private var kitActive = false
    private var cornerRadiusPx = 0f
    private var listBgArgb = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val vaultId = intent.getStringExtra(ItemDetailViewModel.ARG_VAULT_ID)
        val itemId = intent.getStringExtra(ItemDetailViewModel.ARG_ITEM_ID)
        if (vaultId.isNullOrBlank() || itemId.isNullOrBlank()) {
            super.finish()
            return
        }
        kitActive = intent.getBooleanExtra(EXTRA_KIT_ACTIVE, false)
        cornerRadiusPx = intent.getFloatExtra(EXTRA_RADIUS_PX, 0f)
        listBgArgb = intent.getIntExtra(EXTRA_LIST_BG_ARGB, 0)

        enableEdgeToEdge()
        setContent {
            // 2026-12-31：独立详情 Activity 也要下发顶部模糊偏好 ——
            // 此前只在 VaultixApp（MainActivity 树）里 provide，独立 Activity 拿到默认 false，
            // 于是 `rememberSubpageTopBlur().active=false` ⇒ 顶栏实色、下滑时没有顶部模糊。
            val topBarBlur by glassPreferences.topBarBlur
                .collectAsStateWithLifecycle(initialValue = isLiquidGlassBlurSupported())
            VaultixStandaloneActivityTheme(preferences = preferences) {
                CompositionLocalProvider(LocalTopBarBlurPreference provides topBarBlur) {
                    ItemDetailStandaloneContent(
                        vaultId = vaultId,
                        vaultRepository = vaultRepository,
                        onVaultLockedOrUnavailable = { finishImmediately() },
                        onDeleted = { finish() },
                    )
                }
            }
        }
    }

    private fun finishImmediately() {
        skipKitExit = true
        finish()
    }

    override fun finish() {
        if (!skipKitExit && kitActive) {
            SharedViewBridge.applyExitTransition(
                this,
                cornerRadiusPx,
                listBgArgb.takeIf { it != 0 },
            )
        }
        super.finish()
    }

    companion object {
        internal const val EXTRA_KIT_ACTIVE = "item_detail_kit_active"
        internal const val EXTRA_RADIUS_PX = "item_detail_radius_px"
        internal const val EXTRA_LIST_BG_ARGB = "item_detail_list_bg_argb"

        /** 源卡默认圆角（与列表分组底板 `GROUP_CARD_CORNER` 一致，单位 dp）。 */
        const val SOURCE_CARD_CORNER_DP = 22f
    }
}

/**
 * 独立详情页内容：订阅已解锁库集合做锁库守卫（首帧 `null` 未就绪不误杀，首次发射后再判定）。
 */
@Composable
private fun ItemDetailStandaloneContent(
    vaultId: String,
    vaultRepository: VaultRepository,
    onVaultLockedOrUnavailable: () -> Unit,
    onDeleted: () -> Unit,
) {
    val unlockedIds by vaultRepository.observeUnlockedVaultIds()
        .collectAsStateWithLifecycle(initialValue = null as Set<String>?)

    LaunchedEffect(unlockedIds) {
        val ids = unlockedIds ?: return@LaunchedEffect
        if (vaultId !in ids) onVaultLockedOrUnavailable()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        ItemDetailScreen(onDeleted = onDeleted)
    }
}

/**
 * 若满足「用户开启无缝开关 + ROM 支持 + 源卡坐标可用 + Kit 返回有效 options」，以 SharedView
 * 一镜到底方式打开 [ItemDetailActivity] 并返回 true；任何一步不满足/异常返回 false，由调用方回退 NavHost。
 */
internal fun launchItemDetailWithKit(
    context: Context,
    vaultId: String,
    item: io.vaultix.model.VaultItem,
    surfaceCardArgb: Int,
    onSurfaceTextArgb: Int,
    listBgArgb: Int,
): Boolean {
    val activity = context.findActivityOrNull() ?: return false
    if (!SharedViewBridge.isSupported()) return false
    val bounds = SharedViewBridge.itemBounds(item.id) ?: return false
    if (bounds.width() <= 0 || bounds.height() <= 0) return false

    val density = activity.resources.displayMetrics.density
    val radiusPx = ItemDetailActivity.SOURCE_CARD_CORNER_DP * density
    val bitmap = drawItemSourceCardBitmap(
        width = bounds.width(),
        height = bounds.height(),
        cornerRadiusPx = radiusPx,
        density = density,
        bgArgb = surfaceCardArgb,
        textArgb = onSurfaceTextArgb,
        title = item.title,
        subtitle = item.username,
    ) ?: return false

    val options = SharedViewBridge.makeOpenOptions(bitmap, bounds, radiusPx, listBgArgb)
        ?: return false

    // Kit 持有缩略图期间绝不 recycle；存入桥接单槽强引用由下一次替换释放给 GC。
    SharedViewBridge.retainThumbnail(bitmap)

    val intent = Intent(activity, ItemDetailActivity::class.java).apply {
        // ⚠️ 严禁 FLAG_ACTIVITY_NEW_TASK：必须留在 MainActivity 当前任务栈内，返回才能落回原列表。
        putExtra(ItemDetailViewModel.ARG_VAULT_ID, vaultId)
        putExtra(ItemDetailViewModel.ARG_ITEM_ID, item.id)
        putExtra(ItemDetailActivity.EXTRA_KIT_ACTIVE, true)
        putExtra(ItemDetailActivity.EXTRA_RADIUS_PX, radiusPx)
        putExtra(ItemDetailActivity.EXTRA_LIST_BG_ARGB, listBgArgb)
    }
    return runCatching {
        activity.startActivity(intent, options.toBundle())
        true
    }.getOrDefault(false)
}

/** 在内存中按源卡精确像素尺寸绘制圆角卡片缩略图（纯内存 Canvas，不落盘、不写日志）。 */
private fun drawItemSourceCardBitmap(
    width: Int,
    height: Int,
    cornerRadiusPx: Float,
    density: Float,
    bgArgb: Int,
    textArgb: Int,
    title: String,
    subtitle: String,
): Bitmap? {
    if (width <= 0 || height <= 0) return null
    return runCatching {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = bgArgb
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), cornerRadiusPx, cornerRadiusPx, paint)

        // 与列表行排版一致的文字起始缩进（左 16dp + 图标 40dp + 间距 16dp = 72dp），避免首帧文字跳位。
        val textLeft = TEXT_LEFT_DP * density
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textArgb
            textSize = TITLE_SP * density
            isFakeBoldText = true
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textArgb
            alpha = SUBTITLE_ALPHA
            textSize = SUBTITLE_SP * density
        }
        val maxTextWidth = (width - textLeft - CARD_HORIZONTAL_PADDING_DP * density).toInt()
        if (maxTextWidth > 0 && title.isNotBlank()) {
            val shownTitle = ellipsizeToWidth(title, titlePaint, maxTextWidth)
            canvas.drawText(shownTitle, textLeft, height * TITLE_BASELINE_RATIO, titlePaint)
            if (subtitle.isNotBlank()) {
                val shownSub = ellipsizeToWidth(subtitle, subPaint, maxTextWidth)
                canvas.drawText(shownSub, textLeft, height * SUB_BASELINE_RATIO, subPaint)
            }
        }
        bmp
    }.getOrNull()
}

private fun ellipsizeToWidth(text: String, paint: Paint, maxWidthPx: Int): String {
    if (paint.measureText(text) <= maxWidthPx) return text
    var end = text.length
    while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidthPx) {
        end--
    }
    return text.substring(0, end) + "…"
}

private const val TEXT_LEFT_DP = 72f
private const val CARD_HORIZONTAL_PADDING_DP = 16f
private const val TITLE_SP = 16f
private const val SUBTITLE_SP = 12f
private const val SUBTITLE_ALPHA = 180
private const val TITLE_BASELINE_RATIO = 0.46f
private const val SUB_BASELINE_RATIO = 0.76f
