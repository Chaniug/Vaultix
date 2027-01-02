package io.vaultix.vaultix.ui.unlock

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.colorResource
import io.vaultix.vaultix.R

/**
 * Vaultix 品牌「折纸 V」徽记（无底框版，几何与 `ic_launcher_foreground` 完全一致）。
 *
 * - 受光左半 / 背光右半双色折叠，内角墨阱用 [BlendMode.Clear] 擦成**真透明镂空**（离屏合成，不依赖背景色覆盖）；
 * - 自动按折纸 V 自身几何包围盒居中放大，外圈不留自适应图标的 18dp 遮罩空白；
 * - 配色随当前页面背景明度自适应：深色背景 = 白受光面 + 淡蓝背光面；浅色背景 = 深海军蓝受光面 + 淡蓝背光面。
 */
@Composable
internal fun VaultixFoldedV(modifier: Modifier = Modifier) {
    val lightColor = if (MaterialTheme.colorScheme.background.luminance() < DARK_BG_LUMINANCE) {
        Color.White
    } else {
        colorResource(R.color.ic_launcher_background)
    }
    val shadeColor = colorResource(R.color.ic_launcher_foreground_shade)
    Canvas(
        modifier = modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
    ) {
        val boxSize = minOf(size.width, size.height)
        val scale = boxSize / V_BBOX_SIDE
        val originX = (size.width - boxSize) / 2f - V_BBOX_LEFT * scale
        val originY = (size.height - boxSize) / 2f - V_BBOX_TOP * scale
        translate(left = originX, top = originY) {
            scale(scale, Offset.Zero) {
                drawPath(path = LEFT_V_PATH, color = lightColor)
                drawPath(path = RIGHT_V_PATH, color = shadeColor)
                drawPath(path = INK_TRAP_PATH, color = Color.Black, blendMode = BlendMode.Clear)
            }
        }
    }
}

private fun buildPath(vararg points: Float): Path = Path().apply {
    moveTo(points[0], points[1])
    var i = 2
    while (i + 1 < points.size) {
        lineTo(points[i], points[i + 1])
        i += 2
    }
    close()
}

// 与 tools/icon 生成的 ic_launcher_foreground 路径逐点一致（仅外层容器坐标，未改几何）。
// 2027-01-02 φ 版：整组上移 0.875 使面积质心对齐中心，墨阱为 36° 黄金三角。
private val LEFT_V_PATH = buildPath(37f, 39.125f, 47.5f, 39.125f, 55f, 60.125f, 55f, 73.125f, 51.5f, 73.125f)
private val RIGHT_V_PATH = buildPath(56.5f, 73.125f, 53f, 73.125f, 53f, 60.125f, 60.5f, 39.125f, 71f, 39.125f)
private val INK_TRAP_PATH = buildPath(49.78f, 52.125f, 58.22f, 52.125f, 54f, 65.125f)

// V 外接正方形（V 在 108 容器中 x∈[37,71], y∈[39.125,73.125]，边长 34）。
private const val V_BBOX_LEFT = 37f
private const val V_BBOX_TOP = 39.125f
private const val V_BBOX_SIDE = 34f
private const val DARK_BG_LUMINANCE = 0.5f
