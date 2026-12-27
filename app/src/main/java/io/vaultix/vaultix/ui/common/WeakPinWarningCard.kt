package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * `3A` 内联琥珀色弱 PIN 警示卡（定稿 §8）：就地讲清「前几次重试就可能被猜到」，给「换一组」入口。
 */
@Composable
fun WeakPinWarningCard(
    pin: String,
    onResetPin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val warnBg = MaterialTheme.colorScheme.tertiaryContainer
    val warnFg = MaterialTheme.colorScheme.onTertiaryContainer
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = warnBg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = warnFg,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(Spacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.pin_weak_warn_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = warnFg,
                )
                Text(
                    text = stringResource(R.string.pin_weak_warn_body, pin),
                    style = MaterialTheme.typography.bodySmall,
                    color = warnFg,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
                TextButton(
                    onClick = onResetPin,
                    modifier = Modifier.padding(top = Spacing.xs),
                ) {
                    Text(stringResource(R.string.pin_weak_reset), color = warnFg)
                }
            }
        }
    }
}
