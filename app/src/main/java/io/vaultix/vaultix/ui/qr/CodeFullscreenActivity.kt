package io.vaultix.vaultix.ui.qr

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.vaultix.common.WifiAuthType
import io.vaultix.common.WifiQrCredentials
import io.vaultix.common.WifiQrParser
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.model.BarcodeEntry
import io.vaultix.model.WifiEntry
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.SubpageShell
import io.vaultix.vaultix.ui.detail.ItemDetailViewModel
import io.vaultix.vaultix.ui.motionpreview.SharedViewBridge
import io.vaultix.vaultix.ui.motionpreview.findActivityOrNull
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixStandaloneActivityTheme
import javax.inject.Inject

/**
 * 全屏亮码出示页（WiFi 二维码 / 商品条码二维码）。
 *
 * 与旧的居中 `CodeShareDialog` 相比的提升：
 * 1. **码更大、可整屏出示**：不再挤在 192dp 小弹窗里；一维条码按横向矩形比例渲染，不被压成正方形；
 * 2. **按场景提亮 + 防熄屏**：商品条码 / 二维码给顾客 / 闸机扫码时自动提亮；
 *    WiFi 密码分享不强制拉高亮度（暗处不刺眼），离开本页立即恢复亮度设置；
 * 3. **可接荣耀 SharedView 无缝动画**：开关开启且 ROM 支持时，从详情页码卡原位连续放大进入，
 *    返回时缩回原卡片；
 * 4. **安全**：
 *    - Intent 只传 `vaultId` / `itemId` / 类型标识，**WiFi 密码或条码明文绝不进 Intent extras**；
 *    - 本 Activity 自己窗口持有 `FLAG_SECURE`（在 `onDestroy` 只清自己的 window，绝不误清 MainActivity 的 flag）；
 *    - 库一旦锁定立即关闭，明文不残留在后台任务栈。
 */
@AndroidEntryPoint
class CodeFullscreenActivity : androidx.fragment.app.FragmentActivity() {

    @Inject
    lateinit var preferences: VaultixPreferences

    @Inject
    lateinit var vaultRepository: VaultRepository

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
        val kind = intent.getStringExtra(EXTRA_CODE_KIND) ?: KIND_BARCODE

        // 本页独占窗口级防截屏与常亮，生命周期内生效，销毁时仅清理本窗口。
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // 2026-12-31：WiFi 密码分享不强制拉高亮度（原 0.95f 在暗处过于刺眼），完全跟随系统亮度；
        // 商品条码 / 二维码仍维持高亮，保证对着扫码枪 / 闸机时的识别率。
        if (kind != KIND_WIFI) {
            window.attributes = window.attributes.apply {
                screenBrightness = CODE_BRIGHTNESS
            }
        }

        enableEdgeToEdge()
        setContent {
            VaultixStandaloneActivityTheme(preferences = preferences) {
                val unlockedIds by vaultRepository.observeUnlockedVaultIds()
                    .collectAsStateWithLifecycle(initialValue = null as Set<String>?)
                LaunchedEffect(unlockedIds) {
                    val ids = unlockedIds ?: return@LaunchedEffect
                    if (vaultId !in ids) finishImmediately()
                }
                CodeFullscreenContent(
                    codeKind = kind,
                    onBack = { finish() },
                )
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

    override fun onDestroy() {
        runCatching {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
        super.onDestroy()
    }

    companion object {
        const val KIND_WIFI = "wifi"
        const val KIND_BARCODE = "barcode"

        internal const val EXTRA_CODE_KIND = "code_fullscreen_kind"
        internal const val EXTRA_KIT_ACTIVE = "code_fullscreen_kit_active"
        internal const val EXTRA_RADIUS_PX = "code_fullscreen_radius_px"
        internal const val EXTRA_LIST_BG_ARGB = "code_fullscreen_list_bg_argb"

        private const val CODE_BRIGHTNESS = 0.95f
        private const val SOURCE_CARD_CORNER_DP = 22f

        /**
         * 若无缝开关开启、ROM 支持且拿到源卡矩形，以 SharedView 一镜到底打开本页并返回 true；
         * 否则返回 false（调用方回退原 `CodeShareDialog`）。
         */
        internal fun launchWithKit(
            context: Context,
            vaultId: String,
            itemId: String,
            codeKind: String,
            payloadContent: String,
            format: String,
            sourceBounds: Rect?,
            listBgArgb: Int,
        ): Boolean {
            val bounds = sourceBounds ?: return false
            if (bounds.width() <= 0 || bounds.height() <= 0) return false
            val activity = context.findActivityOrNull() ?: return false
            if (!SharedViewBridge.isSupported()) return false

            val density = activity.resources.displayMetrics.density
            val radiusPx = SOURCE_CARD_CORNER_DP * density
            val thumbnail = drawCodeCardThumbnail(bounds.width(), bounds.height(), radiusPx, payloadContent, format)
                ?: return false
            val options = SharedViewBridge.makeOpenOptions(thumbnail, bounds, radiusPx, listBgArgb) ?: return false
            SharedViewBridge.retainThumbnail(thumbnail)

            val intent = Intent(activity, CodeFullscreenActivity::class.java).apply {
                // 严禁 NEW_TASK：留在详情 Activity 之上，返回栈为 Main -> Detail -> CodeFullscreen。
                putExtra(ItemDetailViewModel.ARG_VAULT_ID, vaultId)
                putExtra(ItemDetailViewModel.ARG_ITEM_ID, itemId)
                putExtra(EXTRA_CODE_KIND, codeKind)
                putExtra(EXTRA_KIT_ACTIVE, true)
                putExtra(EXTRA_RADIUS_PX, radiusPx)
                putExtra(EXTRA_LIST_BG_ARGB, listBgArgb)
            }
            return runCatching {
                activity.startActivity(intent, options.toBundle())
                true
            }.getOrDefault(false)
        }

        private fun drawCodeCardThumbnail(
            width: Int,
            height: Int,
            radiusPx: Float,
            content: String,
            format: String,
        ): Bitmap? = runCatching {
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
            canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), radiusPx, radiusPx, bgPaint)
            val isSquareCode = format == "QR_CODE"
            val tw = if (isSquareCode) (minOf(width,
                height) * THUMB_CODE_RATIO).toInt() else (width * THUMB_BAR_W_RATIO).toInt()
            val th = if (isSquareCode) tw else (height * THUMB_BAR_H_RATIO).toInt()
            val codeBmp = encodeBarcode(content, format, tw.coerceAtLeast(1), th.coerceAtLeast(1))
            if (codeBmp != null) {
                val left = ((width - codeBmp.width) / 2f)
                val top = ((height - codeBmp.height) / 2f)
                canvas.drawBitmap(codeBmp, left, top, Paint(Paint.FILTER_BITMAP_FLAG))
            }
            bmp
        }.getOrNull()

        private const val THUMB_CODE_RATIO = 0.72f
        private const val THUMB_BAR_W_RATIO = 0.86f
        private const val THUMB_BAR_H_RATIO = 0.62f
    }
}

@Composable
private fun CodeFullscreenContent(codeKind: String, onBack: () -> Unit) {
    val viewModel: ItemDetailViewModel = hiltViewModel()
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val item = uiState.item

    if (item == null) {
        SubpageShell(
            title = stringResource(R.string.code_fullscreen_loading_title),
            onBack = onBack,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(Spacing.xxl),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
            }
        }
        return
    }

    val codeData = remember(item, codeKind) { buildFullscreenCodePayload(item, codeKind) }
    val isQr = codeData.format == "QR_CODE"
    val bitmap = remember(codeData.content, codeData.format) {
        if (isQr) {
            encodeBarcode(codeData.content, codeData.format, QR_ENCODE_PX, QR_ENCODE_PX)
        } else {
            encodeBarcode(codeData.content, codeData.format, BAR_ENCODE_W_PX, BAR_ENCODE_H_PX)
        }
    }
    val titleText = when {
        codeKind == CodeFullscreenActivity.KIND_WIFI -> stringResource(R.string.wifi_share_title)
        item.title.isNotBlank() -> item.title
        else -> stringResource(R.string.barcode_share_title)
    }

    SubpageShell(
        title = titleText,
        onBack = onBack,
        contentModifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.lg),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(Spacing.xl),
            color = Color.White,
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(Spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (bitmap != null) {
                    if (isQr) {
                        BarcodeImage(bitmap = bitmap, modifier = Modifier.size(QR_DISPLAY_SIZE))
                    } else {
                        BarcodeImage(
                            bitmap = bitmap,
                            modifier = Modifier.fillMaxWidth().height(BAR_1D_DISPLAY_HEIGHT),
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.barcode_encode_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = stringResource(codeData.hintRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(
                if (codeKind == CodeFullscreenActivity.KIND_WIFI) {
                    R.string.code_fullscreen_brightness_note_wifi
                } else {
                    R.string.code_fullscreen_brightness_note
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
        )
        Spacer(Modifier.height(Spacing.lg))
        TextButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(Spacing.sm),
        ) {
            Text(stringResource(R.string.action_close))
        }
    }
}

private data class FullscreenCodePayload(
    val content: String,
    val format: String,
    val hintRes: Int,
)

private fun buildFullscreenCodePayload(item: io.vaultix.model.VaultItem, codeKind: String): FullscreenCodePayload {
    if (codeKind == CodeFullscreenActivity.KIND_WIFI) {
        val meta = WifiEntry.metaOf(item)
        val credentials = WifiQrCredentials(
            ssid = item.title,
            password = item.password,
            authType = runCatching { WifiAuthType.valueOf(meta?.auth.orEmpty()) }
                .getOrDefault(WifiAuthType.NONE),
            authTypeRaw = meta?.raw.orEmpty(),
            hidden = meta?.hidden == true,
        )
        val encoded = WifiQrParser.encode(credentials).orEmpty()
        return FullscreenCodePayload(
            content = encoded,
            format = "QR_CODE",
            hintRes = R.string.wifi_share_hint,
        )
    }
    val format = BarcodeEntry.metaOf(item)?.format ?: BarcodeEntry.DEFAULT_FORMAT
    return FullscreenCodePayload(
        content = item.password,
        format = format,
        hintRes = R.string.barcode_share_hint,
    )
}

private val QR_DISPLAY_SIZE = 280.dp
private val BAR_1D_DISPLAY_HEIGHT = 150.dp
private const val QR_ENCODE_PX = 960
private const val BAR_ENCODE_W_PX = 1080
private const val BAR_ENCODE_H_PX = 540
