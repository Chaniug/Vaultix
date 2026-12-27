package io.vaultix.vaultix.ui.unlock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * `P2` 静态十六进制密钥暗纹（2026-12-27 用户拍板）：铺在解锁页上下留白的密码本暗纹。
 *
 * - 纯静态 `Text` 矩阵：零动画循环、不读本地帧时钟、不拦截任何点击；
 * - 颜色取主题 `primary`：深色底峰值 18%，浅色底乘 0.85 系数 ≈ 15%，黑白底浓淡观感一致；
 * - 每行独立透明度权重做柔边渐隐（中央两行最清晰、外圈淡），不用离屏 BlendMode 图层，GPU 开销可忽略。
 */
@Composable
internal fun UnlockHexPatternOverlay(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val isDark = MaterialTheme.colorScheme.surface.luminance() < DARK_LUMINANCE_THRESHOLD
    val peakAlpha = if (isDark) DARK_PEAK_ALPHA else LIGHT_PEAK_ALPHA
    // 中央行权重最高，往上下边缘递减 ⇒ 视觉上呈中间实、外圈虚的椭圆水印感。
    val rowWeights = listOf(0.45f, 0.85f, 1.0f, 0.6f)
    val bottomWeights = listOf(0.75f, 1.0f, 0.5f)

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(top = 44.dp)
                .graphicsLayer { rotationZ = ROTATION_DEG },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HEX_ROWS_TOP.forEachIndexed { index, line ->
                Text(
                    text = line,
                    color = primary.copy(alpha = peakAlpha * rowWeights[index]),
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 2.5.sp,
                    maxLines = 1,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 48.dp)
                .graphicsLayer { rotationZ = ROTATION_DEG },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HEX_ROWS_BOTTOM.forEachIndexed { index, line ->
                Text(
                    text = line,
                    color = primary.copy(alpha = peakAlpha * bottomWeights[index]),
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 2.5.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

private const val ROTATION_DEG = -5f
private const val DARK_LUMINANCE_THRESHOLD = 0.5f
private const val DARK_PEAK_ALPHA = 0.18f
private const val LIGHT_PEAK_ALPHA = 0.15f

private val HEX_ROWS_TOP = listOf(
    "9F 3A C7 12 8B 04 E5 D9 6C 71",
    "04 D8 6E B1 53 9C 27 E8 14 AB",
    "C2 5E 81 4D F7 09 3B 6A D1 48",
    "7A 1C E4 38 90 5D B2 46 0E C9",
)

private val HEX_ROWS_BOTTOM = listOf(
    "2D 91 E7 05 6B C4 38 A0 7F 1E",
    "B8 42 F1 9C 03 7D E6 5A 28 91",
    "56 AE 09 D4 83 2B F6 1C E9 47",
)
