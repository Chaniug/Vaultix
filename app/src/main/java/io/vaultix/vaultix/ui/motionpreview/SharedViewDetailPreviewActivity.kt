package io.vaultix.vaultix.ui.motionpreview

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing
import javax.inject.Inject

/**
 * 路线 S1 隔离只读试验田 · 全屏演示详情页（2026-12-30 全屏同色方案）。
 *
 * ## 为什么整页背景直接用卡片色
 * 「一镜到底」最核心的心理模型是：**那张卡片长大了，变成了整个屏幕**。
 * 若源卡是淡紫色、详情页底色却是深黑、只有中间一小块紫 Hero，ROM 的窗口形变之外
 * 人眼看到的全是「黑底 vs 紫色块」的对比，看起来像切了一个新窗口；
 * 现在源卡与全屏详情页**同色同源**，展开就是卡片铺满全屏、返回就是整屏缩回那张卡。
 * 文字统一用高对比深灰（6 种浅 pastel 底色上对比度均 > 8:1）。
 */
@AndroidEntryPoint
class SharedViewDetailPreviewActivity : ComponentActivity() {

    @Inject
    lateinit var preferences: VaultixPreferences

    private var radiusPx: Float = DEFAULT_RADIUS_PX
    private var listBgArgb: Int = 0
    private var exitOverrideDone: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!io.vaultix.vaultix.isDevBuild) {
            finish()
            return
        }
        radiusPx = intent.getFloatExtra(
            SharedViewPreviewActivity.EXTRA_RADIUS_PX,
            resources.displayMetrics.density * DEFAULT_CORNER_DP,
        )
        listBgArgb = intent.getIntExtra(SharedViewPreviewActivity.EXTRA_LIST_BG_ARGB, 0)
        val card = motionDemoCardOf(
            intent.getIntExtra(SharedViewPreviewActivity.EXTRA_CARD_INDEX, 1),
        )
        // 卡片色作为全屏详情页背景，纯静态只读页面，直接用 Compose 画，不含任何敏感数据。
        setContent {
            DetailPreviewContent(card = card, onBack = { finish() })
        }
    }

    override fun finish() {
        if (!exitOverrideDone) {
            exitOverrideDone = true
            SharedViewBridge.applyExitTransition(this, radiusPx, listBgArgb.takeIf { it != 0 })
        }
        super.finish()
    }

    companion object {
        private const val DEFAULT_CORNER_DP = 22f
        private const val DEFAULT_RADIUS_PX = 56f
    }
}

@Composable
private fun DetailPreviewContent(
    card: MotionDemoCard,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(card.backgroundColor))
            .verticalScroll(rememberScrollState()),
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = Spacing.sm, top = Spacing.xs),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = DETAIL_TEXT_PRIMARY,
            )
        }
        Spacer(Modifier.height(HERO_SPACER_HEIGHT))
        Text(
            text = motionCardTitle(card),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = DETAIL_TEXT_PRIMARY,
            modifier = Modifier.padding(horizontal = Spacing.xl),
        )
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = stringResource(R.string.shared_view_detail_body),
            style = MaterialTheme.typography.bodyLarge,
            color = DETAIL_TEXT_SECONDARY,
            modifier = Modifier.padding(horizontal = Spacing.xl),
        )
    }
}

private val HERO_SPACER_HEIGHT = 56.dp
private val DETAIL_TEXT_PRIMARY = Color(0xFF1F2937)
private val DETAIL_TEXT_SECONDARY = Color(0xFF374151)
