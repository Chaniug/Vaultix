package io.vaultix.vaultix.ui.detail

import android.graphics.Rect
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.common.WifiAuthType
import io.vaultix.common.WifiQrCredentials
import io.vaultix.common.WifiQrParser
import io.vaultix.model.VaultItem
import io.vaultix.model.WifiEntry
import io.vaultix.vaultix.ui.motionpreview.SharedViewBridge
import io.vaultix.vaultix.ui.qr.CodeFullscreenActivity

internal fun wifiShareTextOf(item: VaultItem): String? {
    val meta = WifiEntry.metaOf(item)
    val credentials = WifiQrCredentials(
        ssid = item.title,
        password = item.password,
        authType = runCatching { WifiAuthType.valueOf(meta?.auth.orEmpty()) }
            .getOrDefault(WifiAuthType.NONE),
        authTypeRaw = meta?.raw.orEmpty(),
        hidden = meta?.hidden == true,
    )
    return WifiQrParser.encode(credentials)
}

/** 「出示二维码 / 条码」状态与点击动作（WiFi 与条码分区共用，避免两份跳转/回退逻辑漂移）。 */
internal data class CodeLaunchState(
    val cardModifier: Modifier,
    val dialogOpen: Boolean,
    val onShow: () -> Unit,
    val closeDialog: () -> Unit,
)

/**
 * 组装亮码入口：
 * - 无缝过渡动画开关开启、ROM 支持且 Kit 返回 options → 拉起 [CodeFullscreenActivity] 做卡片→全屏亮码一镜到底；
 * - 否则回退原居中 [CodeShareDialog]（回退弹窗的 `FLAG_SECURE` 一并在这里用 Activity 窗口正确加持与恢复）。
 */
@Composable
internal fun rememberCodeLaunch(
    itemId: String,
    codeKind: String,
    content: String?,
    format: String,
): CodeLaunchState {
    val detailVm: ItemDetailViewModel = hiltViewModel()
    val enabled by detailVm.sharedViewTransitionEnabled.collectAsStateWithLifecycle(initialValue = false)
    val rootView = LocalView.current
    val listBgArgb = MaterialTheme.colorScheme.background.toArgb()
    var bounds by remember { mutableStateOf<Rect?>(null) }
    var dialogOpen by remember { mutableStateOf(false) }

    val cardModifier = Modifier.onGloballyPositioned { coords ->
        bounds = SharedViewBridge.screenRectOf(coords.boundsInRoot(), rootView)
    }
    return CodeLaunchState(
        cardModifier = cardModifier,
        dialogOpen = dialogOpen,
        onShow = {
            if (content.isNullOrBlank()) return@CodeLaunchState
            val openedKit = enabled && CodeFullscreenActivity.launchWithKit(
                context = rootView.context,
                vaultId = detailVm.vaultId,
                itemId = itemId,
                codeKind = codeKind,
                payloadContent = content,
                format = format,
                sourceBounds = bounds,
                listBgArgb = listBgArgb,
            )
            if (!openedKit) dialogOpen = true
        },
        closeDialog = { dialogOpen = false },
    )
}
