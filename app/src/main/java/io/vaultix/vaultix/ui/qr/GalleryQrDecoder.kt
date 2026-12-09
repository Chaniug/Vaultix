package io.vaultix.vaultix.ui.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer

/**
 * 从相册 / 文件里选出的图片解码二维码 / 条形码（ZXing，本地识别，不上传）。
 *
 * 与相机预览帧解码的区别：图片是 ARGB 位图，要先取 RGB 像素再构造
 * [RGBLuminanceSource]；相机那条走 Y 平面的 [com.google.zxing.PlanarYUVLuminanceSource]。
 */
internal object GalleryQrDecoder {

    /**
     * 解码 Uri 指向的图片。
     *
     * @return 成功返回 [Result]（text + barcodeFormat），失败返回 null —— 不抛异常，
     *   由调用方统一提示「图片里没识别到码」，与相机侧的静默忽略同向。
     */
    fun decode(context: Context, uri: Uri): Result? {
        val bitmap = loadBitmap(context, uri) ?: return null
        return try {
            decodeBitmap(bitmap)
        } catch (ignored: NotFoundException) {
            null
        } catch (ignored: Exception) {
            // 损坏图片 / 超大图 OOM 边界都不该崩 App。
            null
        } finally {
            bitmap.recycle()
        }
    }

    /** 大图先按最大边降采样，避免解码时像素数组撑爆内存（截图常是 1080~4000px）。 */
    private fun loadBitmap(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val maxEdge = 2048
        val sample = maxOf(1, (maxOf(bounds.outWidth, bounds.outHeight) + maxEdge - 1) / maxEdge)
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
    }

    /** 位图 → ZXing 解码（ARGB → RGB 整数数组 → 灰度 → HybridBinarizer）。 */
    internal fun decodeBitmap(bitmap: Bitmap): Result? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val source = RGBLuminanceSource(w, h, pixels)
        return MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)))
    }
}
