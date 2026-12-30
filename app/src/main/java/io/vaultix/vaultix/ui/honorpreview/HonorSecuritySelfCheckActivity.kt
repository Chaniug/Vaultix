package io.vaultix.vaultix.ui.honorpreview

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.SubpageShell
import io.vaultix.vaultix.ui.settings.SettingsGroupCard
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixStandaloneActivityTheme
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 荣耀设备与触控安全自检页（Risk Detect Kit 纯本地能力体验 + 真实安全参考）。
 *
 * - 设备健康（系统文件篡改 / ROOT / 内核破坏）与前序风险应用：进入页面自动只读检测一次；
 * - 触控真伪测试：用户主动开启采样、在测试框内点击后读取评分，**离开页面必定 `stopDetect()` 释放系统资源**；
 * - 无障碍管控仅展示版本与运行状态，**绝不代用户开启管控**。
 */
@AndroidEntryPoint
class HonorSecuritySelfCheckActivity : ComponentActivity() {

    @Inject
    lateinit var preferences: VaultixPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!io.vaultix.vaultix.isDevBuild) {
            finish()
            return
        }
        enableEdgeToEdge()
        setContent {
            VaultixStandaloneActivityTheme(preferences = preferences) {
                SubpageShell(
                    title = stringResource(R.string.honor_self_check_title),
                    onBack = { finish() },
                    contentModifier = Modifier.padding(vertical = Spacing.md),
                ) {
                    Text(
                        text = stringResource(R.string.honor_self_check_intro),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    )
                    SecurityStatusSection()
                    Spacer(Modifier.height(Spacing.sm))
                    TouchAuthenticitySection()
                    Spacer(Modifier.height(Spacing.sm))
                    AccessibilityStatusSection()
                    Spacer(Modifier.height(Spacing.xxl))
                }
            }
        }
    }
}

@Composable
private fun SecurityStatusSection() {
    var health by remember { mutableStateOf<HealthOutcome?>(null) }
    var launchSource by remember { mutableStateOf<LaunchSourceOutcome?>(null) }
    val scope = rememberCoroutineScope()

    fun reload() {
        scope.launch {
            health = HonorRiskBridge.readDeviceHealth()
            launchSource = HonorRiskBridge.readLaunchSource()
        }
    }
    LaunchedEffect(Unit) { reload() }

    SettingsGroupCard {
        Column(modifier = Modifier.fillMaxWidth().padding(Spacing.lg)) {
            Text(text = stringResource(R.string.honor_health_card_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = stringResource(R.string.honor_health_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.md))
            val h = health
            if (h == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                Text(
                    text = stringResource(healthLabelRes(h.verdict)),
                    style = MaterialTheme.typography.titleSmall,
                    color = healthColor(h.verdict),
                )
                Text(
                    text = stringResource(
                        R.string.honor_health_detail_fmt,
                        h.errorCode ?: -1,
                        h.apiTag ?: 0,
                        h.detail,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }

            Spacer(Modifier.height(Spacing.lg))
            Text(text = stringResource(R.string.honor_launch_card_title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.honor_launch_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.xs))
            val ls = launchSource
            if (ls == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                Text(
                    text = stringResource(launchLabelRes(ls.verdict)),
                    style = MaterialTheme.typography.titleSmall,
                    color = launchColor(ls.verdict),
                    modifier = Modifier.padding(top = Spacing.xs),
                )
                Text(
                    text = stringResource(R.string.honor_launch_detail_fmt, ls.errorCode ?: -1, ls.detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { reload() }) {
                    Text(stringResource(R.string.honor_action_recheck))
                }
            }
        }
    }
}

@Composable
private fun TouchAuthenticitySection() {
    val session = remember { TouchSamplingSession() }
    val scope = rememberCoroutineScope()
    var sampling by remember { mutableStateOf(false) }
    var tapCount by remember { mutableIntStateOf(0) }
    var outcome by remember { mutableStateOf<TouchOutcome?>(null) }

    // 离开页面 / 组合销毁时必定停止采样（用独立 IO scope，避免 rememberCoroutineScope 已随组合取消而不执行）。
    DisposableEffect(Unit) {
        onDispose {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                session.stop()
            }
        }
    }

    SettingsGroupCard {
        Column(modifier = Modifier.fillMaxWidth().padding(Spacing.lg)) {
            Text(text = stringResource(R.string.honor_touch_card_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = stringResource(R.string.honor_touch_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.md))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TOUCH_PAD_HEIGHT)
                    .background(
                        color = if (sampling) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        shape = RoundedCornerShape(Spacing.md),
                    )
                    .clickable(enabled = sampling) { tapCount++ },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (sampling) {
                        stringResource(R.string.honor_touch_pad_sampling_fmt, tapCount)
                    } else {
                        stringResource(R.string.honor_touch_pad_idle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Button(
                    onClick = {
                        outcome = null
                        tapCount = 0
                        scope.launch {
                            sampling = session.start()
                            if (!sampling) {
                                outcome = TouchOutcome(
                                    TouchVerdict(null, null, TouchVerdict.ErrorKind.UNSUPPORTED),
                                    "",
                                )
                            }
                        }
                    },
                    enabled = !sampling,
                ) {
                    Text(stringResource(R.string.honor_touch_step_start))
                }
                TextButton(
                    onClick = {
                        scope.launch {
                            outcome = session.readAndStop()
                            sampling = false
                        }
                    },
                    enabled = sampling,
                ) {
                    Text(stringResource(R.string.honor_touch_step_read))
                }
            }

            val result = outcome
            if (result != null) {
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = touchResultHeadline(result.verdict),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                val score = result.verdict.score
                if (score != null) {
                    Spacer(Modifier.height(Spacing.xs))
                    LinearProgressIndicator(
                        progress = { score / SCORE_MAX_FLOAT },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Text(
                text = stringResource(R.string.honor_touch_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }
    }
}

@Composable
private fun AccessibilityStatusSection() {
    var status by remember { mutableStateOf<AccessibilityStatus?>(null) }
    LaunchedEffect(Unit) { status = HonorRiskBridge.readAccessibilityStatus() }

    SettingsGroupCard {
        Column(modifier = Modifier.fillMaxWidth().padding(Spacing.lg)) {
            Text(text = stringResource(R.string.honor_a11y_card_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Spacing.xs))
            val s = status
            Text(
                text = if (s != null && s.available) {
                    stringResource(
                        R.string.honor_a11y_desc_fmt,
                        s.version,
                        stringResource(if (s.controlling) R.string.honor_a11y_on else R.string.honor_a11y_off),
                    )
                } else {
                    stringResource(R.string.honor_a11y_unavailable)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.honor_a11y_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
    }
}

private val TOUCH_PAD_HEIGHT = 112.dp
private const val SCORE_MAX_FLOAT = 100f

private fun healthLabelRes(v: HealthVerdict): Int = when (v) {
    HealthVerdict.SAFE -> R.string.honor_health_safe
    HealthVerdict.UNSAFE -> R.string.honor_health_unsafe
    HealthVerdict.ERROR -> R.string.honor_health_error
    HealthVerdict.UNSUPPORTED -> R.string.honor_health_unsupported
}

@Composable
private fun healthColor(v: HealthVerdict): androidx.compose.ui.graphics.Color = when (v) {
    HealthVerdict.SAFE -> MaterialTheme.colorScheme.primary
    HealthVerdict.UNSAFE -> MaterialTheme.colorScheme.error
    HealthVerdict.ERROR, HealthVerdict.UNSUPPORTED -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun launchLabelRes(v: LaunchSourceVerdict): Int = when (v) {
    LaunchSourceVerdict.NO_RISK -> R.string.honor_launch_no_risk
    LaunchSourceVerdict.RISK_FOUND -> R.string.honor_launch_risk
    LaunchSourceVerdict.ERROR -> R.string.honor_launch_error
    LaunchSourceVerdict.UNSUPPORTED -> R.string.honor_launch_unsupported
}

@Composable
private fun launchColor(v: LaunchSourceVerdict): androidx.compose.ui.graphics.Color = when (v) {
    LaunchSourceVerdict.NO_RISK -> MaterialTheme.colorScheme.primary
    LaunchSourceVerdict.RISK_FOUND -> MaterialTheme.colorScheme.error
    LaunchSourceVerdict.ERROR, LaunchSourceVerdict.UNSUPPORTED -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun touchResultHeadline(v: TouchVerdict): String = when (v.errorKind) {
    null -> {
        val band = v.band ?: TouchScoreBand.BORDERLINE
        val labelRes = when (band) {
            TouchScoreBand.VERY_REALISTIC -> R.string.honor_touch_verdict_very_real
            TouchScoreBand.MOSTLY_REALISTIC -> R.string.honor_touch_verdict_mostly_real
            TouchScoreBand.BORDERLINE -> R.string.honor_touch_verdict_borderline
            TouchScoreBand.LIKELY_SIMULATED -> R.string.honor_touch_verdict_simulated
        }
        stringResource(R.string.honor_touch_result_fmt, v.score ?: 0) + " · " + stringResource(labelRes)
    }
    TouchVerdict.ErrorKind.NO_DATA -> stringResource(R.string.honor_touch_no_data)
    TouchVerdict.ErrorKind.NOT_STARTED -> stringResource(R.string.honor_touch_not_started)
    TouchVerdict.ErrorKind.FAILED -> stringResource(R.string.honor_touch_error)
    TouchVerdict.ErrorKind.UNSUPPORTED -> stringResource(R.string.honor_touch_unsupported)
}
