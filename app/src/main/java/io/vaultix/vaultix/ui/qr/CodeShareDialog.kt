package io.vaultix.vaultix.ui.qr

import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.VaultixCorner

/** 亮码边长：6 × xxl(32dp) = 192dp，足够扫又不占满屏。 */
private val SHARE_CODE_SIZE = Spacing.xxl.times(6)

/**
 * 亮码 Dialog：把已有条目内容生成二维码 / 条码给别人扫。
 *
 * 安全纪律（与项目「剪贴板 30s + sensitive + 锁库清」同级）：
 *  - 打开时给窗口加 [WindowManager.LayoutParams.FLAG_SECURE]，禁系统截图 / 录屏；关闭即清除；
 *  - 明文串只在内存里构造 bitmap，不写日志、不落盘、不进剪贴板；
 *  - Dialog 关闭即回收 bitmap，切后台由系统回收 Activity 窗口。
 *
 * @param title 标题（如「扫码连接 WiFi」）。
 * @param hint 一行提示。
 * @param content 要编码的明文（WIFI: 串 / 条码内容）。
 * @param formatName ZXing 码制名（QR_CODE / CODE_128 …）。
 */
@Composable
fun CodeShareDialog(
    title: String,
    hint: String,
    content: String,
    formatName: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val bitmap: Bitmap? = remember(content, formatName) { encodeBarcode(content, formatName) }

    // FLAG_SECURE：亮码期间禁止截图 / 录屏，关闭立刻恢复。
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            // 只在 flags 仍在时清除，避免误清其他模块后续加的 flag。
            window?.let { w ->
                if (w.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) {
                    w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            bitmap?.recycle()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = VaultixCorner.Panel,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.padding(horizontal = Spacing.xxl),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(text = title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Spacing.lg))
                if (bitmap != null) {
                    BarcodeImage(
                        bitmap = bitmap,
                        modifier = Modifier.size(SHARE_CODE_SIZE),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.barcode_encode_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(Spacing.lg))
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    }
}
