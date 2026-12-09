package io.vaultix.vaultix.ui.qr

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.MultiFormatWriter
import com.google.zxing.WriterException
import com.google.zxing.common.BitMatrix

/**
 * 把文本编码成二维码 / 条形码 bitmap（ZXing，本地生成，不联网、不落盘）。
 *
 * - 二维码标准纠错级别 M，边距 1，白底黑块；
 * - 码制来自 [BarcodeFormat.name]（与扫码侧一致）；
 * - 生成失败（内容过长 / 码制不支持）返回 null，由调用方提示，不抛异常。
 */
internal fun encodeBarcode(
    content: String,
    formatName: String,
    width: Int = 768,
    height: Int = 768,
): Bitmap? {
    if (content.isBlank()) return null
    val format = runCatching { BarcodeFormat.valueOf(formatName) }
        .getOrDefault(BarcodeFormat.QR_CODE)
    return try {
        val hints = mapOf<EncodeHintType, Any>(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        )
        val matrix: BitMatrix = MultiFormatWriter().encode(content, format, width, height, hints)
        matrix.toBitmap()
    } catch (ignored: WriterException) {
        null
    } catch (ignored: IllegalArgumentException) {
        null
    }
}

private fun BitMatrix.toBitmap(): Bitmap {
    val w = width
    val h = height
    val pixels = IntArray(w * h)
    for (y in 0 until h) {
        val offset = y * w
        for (x in 0 until w) {
            pixels[offset + x] = if (get(x, y)) Color.BLACK else Color.WHITE
        }
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

/** 把已编码的 bitmap 作为 Compose Image 显示。 */
@Composable
internal fun BarcodeImage(bitmap: Bitmap, modifier: Modifier = Modifier) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Image(bitmap = image, contentDescription = null, modifier = modifier)
}
