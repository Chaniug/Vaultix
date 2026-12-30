package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixCorner

/**
 * 全设置域统一的「L2 紫雾摘要卡」与配套胶囊（2026-12-28 用户拍板推广到设置各页）。
 *
 * ## 设计约束（与方案 HTML 的 L2 一一对应）
 * - 底色：`primary` 9% 叠在中性 `surfaceContainerLow` 上（[Color.compositeOver] 实色合成，
 *   不透底、不发闷），文字一律用常规 `onSurface` / `onSurfaceVariant`，紫色只点在数字与动作上；
 * - 外框 24dp（与 `AutoLockScreen` 摘要卡同源规格），列表分组卡仍走 `VaultixCorner.Panel`（16dp）；
 * - 外边距 `horizontal = Spacing.lg`、`vertical = Spacing.sm`，与 `SettingsGroupCard` 严格左右对齐。
 */

private val HeroCorner = 24.dp
private const val HERO_ALPHA = 0.09f
private const val BORDER_ALPHA = 0.16f
private val PillMinHeight = 40.dp
private val StatusBadgeMinHeight = 24.dp

private fun summaryPillBackground(
    scheme: ColorScheme,
    enabled: Boolean,
    selected: Boolean,
    tonal: Boolean,
): Color = when {
    !enabled -> scheme.surfaceContainerLow
    selected -> scheme.primary
    tonal -> scheme.primary.copy(alpha = 0.14f).compositeOver(scheme.surfaceContainerLow)
    else -> scheme.surfaceContainerHighest
}

private fun summaryPillForeground(
    scheme: ColorScheme,
    enabled: Boolean,
    selected: Boolean,
    tonal: Boolean,
): Color = when {
    !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.6f)
    selected -> scheme.onPrimary
    tonal -> scheme.primary
    else -> scheme.onSurface
}
private val DotSize = 34.dp

@Composable
fun SummaryHeroCard(
    modifier: Modifier = Modifier,
    horizontalPadding: androidx.compose.ui.unit.Dp = Spacing.lg,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = scheme.primary.copy(alpha = HERO_ALPHA).compositeOver(scheme.surfaceContainerLow)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = Spacing.sm),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(HeroCorner),
        colors = CardDefaults.cardColors(containerColor = bg, contentColor = scheme.onSurface),
        border = BorderStroke(1.dp, scheme.primary.copy(alpha = BORDER_ALPHA)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            content = content,
        )
    }
}

/**
 * 摘要卡内的胶囊动作/状态：selected 为实心主色，未选中为浮出胶囊色；action 为次要 tonal 胶囊。
 *
 * ★ 2026-12-30 方案 B：**纯状态展示（`onClick == null`）与可点胶囊分样式**。
 * 此前纯展示标签也画成 40dp 高、最小 72dp 宽的大胶囊，用户看着像按钮、点了却没反应。
 * 现在 `onClick == null` 时画成 24dp 高的轻量状态徽章（`labelMedium` 字号、8dp 水平内边距、无最小宽度）；
 * 可点胶囊保持原有 40dp 高度与 48dp 热区（由 `Modifier.heightIn(min = 40.dp)` 内部自带点击热区承担，
 * 按钮不缩小以免丢触摸目标）。
 */
@Composable
fun SummaryPill(
    text: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    tonal: Boolean = false,
    enabled: Boolean = true,
    leading: (@Composable RowScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = summaryPillBackground(scheme, enabled = enabled, selected = selected, tonal = tonal)
    val fg = summaryPillForeground(scheme, enabled = enabled, selected = selected, tonal = tonal)
    val clickable = enabled && onClick != null
    Surface(
        modifier = modifier.then(
            if (clickable) {
                Modifier.widthIn(min = 72.dp).heightIn(min = PillMinHeight)
            } else {
                Modifier.heightIn(min = StatusBadgeMinHeight)
            },
        ),
        shape = VaultixCorner.Pill,
        color = bg,
        contentColor = fg,
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (clickable) {
                        Modifier.clickable(role = Role.Button, onClick = onClick)
                    } else {
                        Modifier
                    },
                )
                .padding(
                    horizontal = if (clickable) Spacing.md else Spacing.sm,
                    vertical = Spacing.xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leading != null) {
                leading()
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(Spacing.xs))
            }
            Text(
                text = text,
                style = if (clickable) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelMedium,
                fontWeight = if (selected || !clickable) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
