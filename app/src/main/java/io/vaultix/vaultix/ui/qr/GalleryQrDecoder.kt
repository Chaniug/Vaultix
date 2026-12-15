package io.vaultix.vaultix.ui.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer
import io.vaultix.common.logging.VaultixLog

/**
 * 从相册 / 文件里选出的图片解码二维码 / 条形码（ZXing，本地识别，不上传）。
 *
 * 与相机预览帧解码的区别：图片是 ARGB 位图，要先取 RGB 像素再构造
 * [RGBLuminanceSource]；相机那条走 Y 平面的 [com.google.zxing.PlanarYUVLuminanceSource]。
 *
 * ## 2026-12-15 诊断埋点
 *
 * 用户真机「相册选图扫 WiFi 截图失败」，但同一张图在 JVM 上用同版本 ZXing
 * 走同样解码链全部成功 ⇒ PC 无法复现。解码失败路径此前是静默的（早退分支
 * 全部 `null`，logcat 一字不留），无法判断卡在「读流 / 降采样 / getPixels / 解码 /
 * 异常」哪一环。这里给每一步加 [VaultixLog] 诊断（debug 才输出，release 零开销），
 * 下次真机复现即可凭日志定位。⚠️ 埋点是临时排查用，定位后评估保留还是删。
 */
internal object GalleryQrDecoder {

    private const val TAG = "GalleryQrDecoder"

    /**
     * 解码 Uri 指向的图片。
     *
     * @return 成功返回 [Result]（text + barcodeFormat），失败返回 null —— 不抛异常，
     *   由调用方统一提示「图片里没识别到码」，与相机侧的静默忽略同向。
     */
    fun decode(context: Context, uri: Uri): Result? {
        VaultixLog.d(TAG) { "decode 开始 uri=$uri" }
        val bounds = readBounds(context, uri) ?: return null
        val bitmap = loadBitmap(context, uri, bounds) ?: return null
        return try {
            val result = decodeBitmap(bitmap)
            VaultixLog.d(TAG) {
                if (result == null) {
                    "解码失败：两轮都 NotFound"
                } else {
                    "解码成功 format=${result.barcodeFormat}"
                }
            }
            result
        } catch (ignored: NotFoundException) {
            VaultixLog.d(TAG) { "解码失败：NotFoundException" }
            null
        } catch (ignoredError: Exception) {
            // 损坏图片 / 超大图 OOM 边界都不该崩 App。诊断日志要打出异常类型，
            // 才能区分「OOM」「IllegalArgument」还是别的——这是本次排查的重点之一。
            VaultixLog.w(TAG, ignoredError) {
                "解码异常：${ignoredError.javaClass.simpleName} ${ignoredError.message.orEmpty()}"
            }
            null
        } finally {
            VaultixLog.d(TAG) { "recycle bitmap ${bitmap.width}x${bitmap.height}" }
            bitmap.recycle()
        }
    }

    /**
     * 只读 decodeBounds：原图尺寸。
     *
     * ⚠️ **绝不能用 `BitmapFactory.decodeStream(..., bounds)` 的返回值判"打开成功"**：
     * `inJustDecodeBounds = true` 时它**按设计恒返回 null**（只把宽高填进 [bounds]）。
     * 2026-12-15 真机日志实证：相册选图每次都在这里被判「打不开图片」直接 return null，
     * 解码链一步都没走到（相册扫码从未成功过）——原 `loadBitmap` 的
     * `openInputStream(uri)?.use { decodeStream(...) } ?: return null` 是同一个坑。
     * 判据只有两条：**流能打开** + **bounds 有效（outWidth/outHeight > 0）**。
     */
    private fun readBounds(context: Context, uri: Uri): BitmapFactory.Options? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val opened = try {
            val stream = context.contentResolver.openInputStream(uri)
            if (stream == null) {
                VaultixLog.d(TAG) { "openInputStream(bounds) 返回 null —— 打不开图片" }
                false
            } else {
                stream.use { BitmapFactory.decodeStream(it, null, bounds) }
                true
            }
        } catch (ignoredError: Exception) {
            VaultixLog.w(TAG, ignoredError) {
                "openInputStream(bounds) 失败：${ignoredError.javaClass.simpleName}"
            }
            false
        }
        if (!opened) return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            VaultixLog.d(TAG) { "decodeBounds 无效：${bounds.outWidth}x${bounds.outHeight}" }
            return null
        }
        VaultixLog.d(TAG) { "decodeBounds 原图 ${bounds.outWidth}x${bounds.outHeight}" }
        return bounds
    }

    /** 大图先按最大边降采样，避免解码时像素数组撑爆内存（截图常是 1080~4000px）。 */
    private fun loadBitmap(context: Context, uri: Uri, bounds: BitmapFactory.Options): Bitmap? {
        val maxEdge = 2048
        val sample = maxOf(1, (maxOf(bounds.outWidth, bounds.outHeight) + maxEdge - 1) / maxEdge)
        // Android 的实际 inSampleSize 会向下取 2 的幂，打出「请求值」与「实际值」的差异。
        val effective = Integer.highestOneBit(sample)
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = try {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
        } catch (ignoredError: Exception) {
            VaultixLog.w(TAG, ignoredError) {
                "openInputStream(pixels) 失败：${ignoredError.javaClass.simpleName}"
            }
            null
        }
        if (bitmap == null) {
            VaultixLog.d(TAG) { "decodeStream(pixels) 返回 null —— 采样后位图为空" }
            return null
        }
        VaultixLog.d(TAG) {
            "降采样 sample=$sample(实际2的幂=$effective) -> ${bitmap.width}x${bitmap.height} config=${bitmap.config}"
        }
        return bitmap
    }

    /**
     * 位图 → ZXing 解码（ARGB → RGB 整数数组 → 灰度 → HybridBinarizer）。
     *
     * 两轮策略：先常规解（快）；失败后用 [DecodeHintType.TRY_HARDER] 再解一次。
     * 后者对「截图里的二维码」很关键——码只占整图一小块、周围全是 UI 文字/色块，
     * 常规的行采样容易漏掉定位图案，TRY_HARDER 会用更密的采样找码（仍纯本地）。
     */
    internal fun decodeBitmap(bitmap: Bitmap): Result? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        VaultixLog.d(TAG) { "getPixels 完成 ${w}x${h} 数组=${pixels.size}" }
        val binary = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, pixels)))
        val reader = MultiFormatReader()
        val t0 = System.currentTimeMillis()
        return try {
            val result = reader.decode(binary)
            VaultixLog.d(TAG) { "第 1 轮(常规) 命中，耗时 ${System.currentTimeMillis() - t0}ms" }
            result
        } catch (ignored: NotFoundException) {
            VaultixLog.d(TAG) {
                "第 1 轮(常规) NotFound，耗时 ${System.currentTimeMillis() - t0}ms，转 TRY_HARDER"
            }
            val t1 = System.currentTimeMillis()
            try {
                val result = reader.decode(binary, mapOf(DecodeHintType.TRY_HARDER to true))
                VaultixLog.d(TAG) { "第 2 轮(TRY_HARDER) 命中，耗时 ${System.currentTimeMillis() - t1}ms" }
                result
            } catch (ignored: NotFoundException) {
                VaultixLog.d(TAG) { "第 2 轮(TRY_HARDER) NotFound，耗时 ${System.currentTimeMillis() - t1}ms" }
                null
            }
        }
    }
}
