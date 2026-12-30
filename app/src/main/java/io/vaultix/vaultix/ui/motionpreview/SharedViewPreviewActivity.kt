package io.vaultix.vaultix.ui.motionpreview

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.SubpageShell
import io.vaultix.vaultix.ui.theme.Spacing
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 路线 S1 隔离只读试验田 · 演示卡片列表页（2026-12-30）。
 *
 * 源卡使用纯图形色卡（[buildDemoCardVisual]，无文字进截图，形变不变形、首尾不跳变），
 * 文字标签放在 AndroidView 外部（不参与 ROM 截图放大）。
 */
@AndroidEntryPoint
class SharedViewPreviewActivity : ComponentActivity() {

    @Inject
    lateinit var preferences: VaultixPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!io.vaultix.vaultix.isDevBuild) {
            finish()
            return
        }
        setContent {
            MotionPreviewTheme(preferences = preferences) {
                PreviewListScreen(
                    onBack = { finish() },
                    onOpenCard = { card, view, listBgArgb -> openDetail(card, view, listBgArgb) },
                )
            }
        }
    }

    private fun openDetail(card: MotionDemoCard, sourceView: View, listBgArgb: Int) {
        val context = this
        lifecycleScope.launch {
            val enabled = runCatching {
                preferences.sharedViewTransitionEnabled.first()
            }.getOrDefault(false)
            val radiusPx = CARD_CORNER_DP * resources.displayMetrics.density
            val intent = Intent(context, SharedViewDetailPreviewActivity::class.java).apply {
                putExtra(EXTRA_CARD_INDEX, card.index)
                putExtra(EXTRA_RADIUS_PX, radiusPx)
                putExtra(EXTRA_LIST_BG_ARGB, listBgArgb)
            }
            var usedKit = false
            if (enabled && SharedViewBridge.isSupported()) {
                val w = sourceView.width
                val h = sourceView.height
                if (w > 0 && h > 0) {
                    val loc = IntArray(2)
                    sourceView.getLocationOnScreen(loc)
                    val bounds = android.graphics.Rect(loc[0], loc[1], loc[0] + w, loc[1] + h)
                    val density = resources.displayMetrics.density
                    val bitmap = renderDemoCardBitmap(card, w, h, radiusPx, density)
                    val options = SharedViewBridge.makeOpenOptions(bitmap, bounds, radiusPx, listBgArgb)
                    if (options != null) {
                        context.startActivity(intent, options.toBundle())
                        usedKit = true
                    }
                }
            }
            if (!usedKit) {
                context.startActivity(intent)
            }
        }
    }

    companion object {
        internal const val EXTRA_CARD_INDEX = "extra_demo_card_index"
        internal const val EXTRA_RADIUS_PX = "extra_demo_radius_px"
        internal const val EXTRA_LIST_BG_ARGB = "extra_demo_list_bg_argb"
        private const val CARD_CORNER_DP = 22f
    }
}

@Composable
private fun PreviewListScreen(
    onBack: () -> Unit,
    onOpenCard: (MotionDemoCard, View, Int) -> Unit,
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { CARD_PREVIEW_CORNER.toPx() }
    val listBgArgb = MaterialTheme.colorScheme.surface.toArgb()
    SubpageShell(
        title = stringResource(R.string.shared_view_preview_title),
        onBack = onBack,
    ) {
        // SubpageShell 内部 Column 已自带 verticalScroll，直接放普通子项，不套 LazyColumn。
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            Text(
                text = stringResource(R.string.shared_view_preview_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(Spacing.lg),
            )
        }
        MOTION_DEMO_CARDS.forEach { card ->
            DemoCardAndroidItem(
                card = card,
                radiusPx = radiusPx,
                listBgArgb = listBgArgb,
                onOpenCard = onOpenCard,
            )
        }
    }
}

@Composable
private fun DemoCardAndroidItem(
    card: MotionDemoCard,
    radiusPx: Float,
    listBgArgb: Int,
    onOpenCard: (MotionDemoCard, View, Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(CARD_PREVIEW_HEIGHT),
            factory = { ctx ->
                buildDemoCardVisual(ctx, card, radiusPx).apply {
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { v -> onOpenCard(card, v, listBgArgb) }
                }
            },
        )
        Text(
            text = stringResource(R.string.shared_view_card_subtitle_fmt, card.index),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Spacing.sm, top = Spacing.xs),
        )
    }
}

private val CARD_PREVIEW_CORNER = 22.dp
private val CARD_PREVIEW_HEIGHT = 124.dp
