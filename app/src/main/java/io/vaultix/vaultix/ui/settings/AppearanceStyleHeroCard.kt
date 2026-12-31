package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.SummaryHeroCard
import io.vaultix.vaultix.ui.common.SummaryPill
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.ThemeMode
import io.vaultix.vaultix.ui.theme.VaultixAccentPalette
import io.vaultix.vaultix.ui.theme.VaultixCorner
import io.vaultix.vaultix.ui.theme.colorSchemeOf

private val SwatchSize = 36.dp
private val InnerCorner = 16.dp
private val PreviewIconSize = 32.dp
private val BarHeight = 8.dp
private val ShortBarWidth = 72.dp
private val PreviewButtonWidth = 48.dp
private val PreviewButtonHeight = 18.dp
private val SelectedRingWidth = 2.dp
private val RingOuterPadding = 3.dp

/** 外观「界面风格」摘要卡：主题模式直选胶囊 + 实时预览小样机 + 5 档色点直选（零弹窗）。 */
@Composable
internal fun AppearanceStyleHeroCard(
    themeModeRaw: String?,
    accentPaletteRaw: String?,
    dynamicColor: Boolean?,
    onSelectMode: (ThemeMode) -> Unit,
    onSelectPalette: (VaultixAccentPalette) -> Unit,
) {
    val mode = ThemeMode.from(themeModeRaw)
    val palette = VaultixAccentPalette.from(accentPaletteRaw)
    val systemDark = isSystemInDarkTheme()
    val previewDark = AppearanceStyleLogic.isPreviewDark(mode, systemDark)

    SummaryHeroCard {
        Text(
            text = stringResource(R.string.setting_theme_mode),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK).forEach { item ->
                SummaryPill(
                    text = stringResource(
                        when (item) {
                            ThemeMode.SYSTEM -> R.string.theme_mode_system
                            ThemeMode.LIGHT -> R.string.theme_mode_light
                            ThemeMode.DARK -> R.string.theme_mode_dark
                        },
                    ),
                    selected = item == mode,
                    onClick = { onSelectMode(item) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        AppearancePreviewSample(
            palette = palette,
            dark = previewDark,
            dynamic = dynamicColor == true,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.setting_accent_palette),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(
                    if (dynamicColor == true) {
                        R.string.setting_dynamic_color
                    } else {
                        AppearanceStyleLogic.paletteNameRes(palette)
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VaultixAccentPalette.entries.forEach { item ->
                PaletteSwatch(
                    palette = item,
                    selected = item == palette && dynamicColor != true,
                    onClick = { onSelectPalette(item) },
                )
            }
        }
        Text(
            text = stringResource(
                if (dynamicColor == true) R.string.accent_palette_dynamic_note else R.string.accent_palette_tap_hint,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PaletteSwatch(
    palette: VaultixAccentPalette,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val swatch = colorSchemeOf(palette, dark = false).primary
    val ringColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val label = stringResource(AppearanceStyleLogic.paletteNameRes(palette))
    Box(
        modifier = Modifier
            .size(SwatchSize + RingOuterPadding * 2)
            .semantics { contentDescription = label }
            .clip(CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(RingOuterPadding)
            .border(BorderStroke(SelectedRingWidth, ringColor), CircleShape)
            .padding(SelectedRingWidth)
            .clip(CircleShape)
            .background(swatch),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = colorSchemeOf(palette, dark = false).onPrimary,
                modifier = Modifier.size(Spacing.md),
            )
        }
    }
}

@Composable
private fun AppearancePreviewSample(
    palette: VaultixAccentPalette,
    dark: Boolean,
    /** 动态取色开启时直接预览真实生效主题，避免拨动开关小样机纹丝不动的误导。 */
    dynamic: Boolean = false,
) {
    val cs = if (dynamic) MaterialTheme.colorScheme else colorSchemeOf(palette, dark = dark)
    Surface(
        shape = RoundedCornerShape(InnerCorner),
        color = cs.background,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(PreviewIconSize)
                    .clip(VaultixCorner.Small)
                    .background(cs.primary),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Box(
                    modifier = Modifier
                        .width(ShortBarWidth)
                        .height(BarHeight)
                        .clip(VaultixCorner.Pill)
                        .background(cs.onSurface.copy(alpha = PREVIEW_TITLE_ALPHA)),
                )
                Box(
                    modifier = Modifier
                        .width(ShortBarWidth)
                        .height(BarHeight)
                        .clip(VaultixCorner.Pill)
                        .background(cs.outlineVariant),
                )
            }
            Box(
                modifier = Modifier
                    .width(PreviewButtonWidth)
                    .height(PreviewButtonHeight)
                    .clip(VaultixCorner.Pill)
                    .background(cs.primary),
            )
        }
    }
}

private const val PREVIEW_TITLE_ALPHA = 0.8f
