package io.vaultix.vaultix.ui.qr

import android.content.pm.PackageManager
import android.Manifest
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer
import io.vaultix.vaultix.R
import io.vaultix.vaultix.util.SystemSettingsIntents
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize

/**
 * 二维码扫描内容（用于录入 TOTP 的 `otpauth://` 二维码）。
 *
 * 选型：**CameraX**（Google 现行推荐的相机 API，生命周期感知）+ **ZXing core**（解码）。
 * 选 ZXing 而非 ML Kit：轻量（~500KB vs unbundled 2-3MB）、零 GMS 依赖
 * （ML Kit bundled 依赖 Google Play Services，国内机型不可用）。
 *
 * 隐私：只读取预览帧做本地识别，**不拍照、不落盘、不上传**；识别到第一条结果后
 * 立即停止解码并回调（[QrAnalyzer.consumed] 保证只回调一次）。
 */
@Composable
fun QrScannerContent(
    onResult: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** 2026-12-09 条码：拿到码内容 + ZXing 码制名（如 QR_CODE / CODE_128）。默认不传。 */
    onResultWithFormat: ((String, String) -> Unit)? = null,
) {
    val context = LocalContext.current
    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted -> permissionGranted = isGranted }

    // 相册 / 文件选图（GetContent 覆盖相册与文档选择器），与相机权限无关。
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val result = GalleryQrDecoder.decode(context, uri)
        if (result != null) {
            onResult(result.text)
            onResultWithFormat?.invoke(result.text, result.barcodeFormat.name)
            onBack()
        } else {
            Toast.makeText(context, R.string.qr_gallery_no_code, Toast.LENGTH_SHORT).show()
        }
    }
    val pickFromGallery = { galleryLauncher.launch("image/*") }

    // 2026-12-09：入口前置。先让用户选「相机扫 / 相册选」，避免相机页里的小图标看不见。
    // 只有选了相机才申请权限、才拉起预览；选相册与权限无关。
    var useCamera by remember { mutableStateOf(false) }
    LaunchedEffect(useCamera) {
        if (useCamera && !permissionGranted) launcher.launch(Manifest.permission.CAMERA)
    }

    // 闪光灯：camera 由预览绑定成功后回填；torchOn 切换时下发到 CameraControl。
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    LaunchedEffect(camera, torchOn) {
        runCatching { camera?.cameraControl?.enableTorch(torchOn) }
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { camera?.cameraControl?.enableTorch(false) } }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (!useCamera) {
            SourcePicker(
                onCamera = { useCamera = true },
                onGallery = pickFromGallery,
                onBack = onBack,
            )
        } else if (permissionGranted) {
            CameraPreview(
                onResult = onResult,
                onResultWithFormat = onResultWithFormat,
                onCameraReady = { camera = it },
            )
            ScannerTopBar(
                onBack = onBack,
                onPickGallery = pickFromGallery,
            )
            // 2026-12-25：手电筒从顶栏移到屏幕底部拇指可达区（56dp 触控面），
            // 单手握持扫码时不用再勉强够顶部的小按钮。
            if (camera?.cameraInfo?.hasFlashUnit() == true) {
                Surface(
                    onClick = { torchOn = !torchOn },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = Spacing.xl)
                        .size(56.dp),
                    shape = CircleShape,
                    color = if (torchOn) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)
                    },
                    shadowElevation = 6.dp,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (torchOn) Icons.Filled.FlashlightOff else Icons.Filled.FlashlightOn,
                            contentDescription = stringResource(
                                if (torchOn) R.string.qr_torch_off else R.string.qr_torch_on,
                            ),
                            tint = if (torchOn) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        } else {
            PermissionRationale(
                onRequest = { launcher.launch(Manifest.permission.CAMERA) },
                onPickGallery = pickFromGallery,
                onBack = onBack,
            )
        }
    }
}

/**
 * 扫码来源选择页：两个大卡片按钮，入口绝对可见。
 *
 * 背景（2026-12-09 真机反馈）：此前把相册入口做成扫码页顶栏的小图标，用户装包后
 「依然没看到」。改成进扫码先选来源，两个大按钮各自带图标 + 说明，不再藏入口。
 */
@Composable
private fun SourcePicker(
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier.fillMaxSize().padding(Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(R.string.qr_source_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(Spacing.xl))
            SourceCard(
                icon = Icons.Filled.QrCodeScanner,
                label = stringResource(R.string.qr_source_camera),
                hint = stringResource(R.string.qr_source_camera_hint),
                onClick = onCamera,
            )
            Spacer(Modifier.height(Spacing.md))
            SourceCard(
                icon = Icons.Filled.Image,
                label = stringResource(R.string.qr_source_gallery),
                hint = stringResource(R.string.qr_source_gallery_hint),
                onClick = onGallery,
            )
            Spacer(Modifier.height(Spacing.xl))
            TextButton(onClick = onBack) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

/** 来源选择大卡片：图标 + 主标题 + 一行说明，整卡可点。 */
@Composable
private fun SourceCard(
    icon: ImageVector,
    label: String,
    hint: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
            Spacer(Modifier.width(Spacing.lg))
            Column {
                Text(text = label, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ScannerTopBar(
    onBack: () -> Unit,
    onPickGallery: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }
            Text(
                text = stringResource(R.string.qr_scan_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(horizontal = Spacing.sm),
            )
            IconButton(onClick = onPickGallery) {
                Icon(
                    Icons.Filled.Image,
                    contentDescription = stringResource(R.string.qr_pick_gallery),
                )
            }
        }
    }
}

@Composable
private fun PermissionRationale(
    onRequest: () -> Unit,
    onPickGallery: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(Spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.qr_camera_permission_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.qr_camera_permission_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.lg),
        )
        Button(onClick = onRequest, modifier = Modifier.padding(top = Spacing.xl)) {
            Text(stringResource(R.string.qr_grant_permission))
        }
        // 无相机权限也能扫码：从相册 / 文件选图，不需要 CAMERA 权限。
        TextButton(onClick = onPickGallery, modifier = Modifier.padding(top = Spacing.sm)) {
            Icon(
                Icons.Filled.Image,
                contentDescription = null,
                modifier = Modifier.size(UiSize.InlineIcon),
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(stringResource(R.string.qr_pick_gallery))
        }
        // ⚠️ 2026-09-18 补：**权限被「拒绝且不再询问」之后，应用内再 `launch` 是不弹框的**
        // （系统直接回调 false）。此时上面那个「授予权限」按钮点了毫无反应，用户被卡死在
        // 这一屏 —— 只有系统设置能救。这条出口是**唯一**的补救路径，不能省。
        // 不用判断"是否被永久拒绝"来决定显不显示：`shouldShowRequestPermissionRationale`
        // 在"从没问过"和"勾了不再询问"两种情况下都返回 false（二义值），拿它控制显隐
        // 会让入口时有时无。索性**常驻** —— 它同时也是"我想先去系统里看看"的正当入口。
        TextButton(
            onClick = { SystemSettingsIntents.openAppDetails(context) },
            modifier = Modifier.padding(top = Spacing.sm),
        ) {
            Text(stringResource(R.string.qr_open_permission_settings))
        }
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.action_cancel))
        }
    }
}

/** CameraX 预览 + 逐帧分析；识别到结果即回调一次。 */
@Composable
private fun CameraPreview(
    onResult: (String) -> Unit,
    onResultWithFormat: ((String, String) -> Unit)?,
    onCameraReady: (Camera?) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                val provider = runCatching { future.get() }.getOrNull() ?: return@addListener
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    // 截图/远距离场景下码可能只占画面一小块，明确请求 720p 让定位图案有足够像素
                    // （setTargetResolution 已弃用 ⇒ ResolutionSelector + CLOSEST_HIGHER_THEN_LOWER）。
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(SCAN_TARGET_WIDTH, SCAN_TARGET_HEIGHT),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                ),
                            )
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { it.setAnalyzer(analyzerExecutor, QrAnalyzer(onResult, onResultWithFormat)) }
                runCatching {
                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                    onCameraReady(camera)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            onCameraReady(null)
            runCatching { future.get().unbindAll() }
            analyzerExecutor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

/**
 * 逐帧 QR 解码。
 *
 * [consumed] 保证只回调一次——否则连续多帧识别到同一个码会重复触发导航/回填。
 * 未识别到二维码是常态（几乎每帧都会抛 NotFoundException），故静默忽略。
 */
private class QrAnalyzer(
    private val onResult: (String) -> Unit,
    private val onResultWithFormat: ((String, String) -> Unit)?,
) : ImageAnalysis.Analyzer {

    private val reader = MultiFormatReader()
    private val consumed = AtomicBoolean(false)

    override fun analyze(image: ImageProxy) {
        if (consumed.get()) {
            image.close()
            return
        }
        try {
            val result = decode(image)
            if (result != null && consumed.compareAndSet(false, true)) {
                // 兼容既有调用点：onResult 永远拿文本；新回调额外带码制。
                onResult(result.text)
                onResultWithFormat?.invoke(result.text, result.barcodeFormat.name)
            }
        } catch (ignored: NotFoundException) {
            // 未识别到二维码是**常态**（几乎每一帧都会走到这里），静默忽略。
            // 变量名用 ignored：Detekt 的 allowedExceptionNameRegex 放行。
        } catch (ignored: Exception) {
            // 其余异常（如个别机型的图像格式异常）同样不应中断预览流——
            // 扫码是非关键路径，失败后用户仍可手动输入 TOTP 密钥。
        } finally {
            image.close()
        }
    }

    private fun decode(image: ImageProxy): Result? {
        val luma = image.lumaNv21()
        val source = PlanarYUVLuminanceSource(
            luma,
            image.width,
            image.height,
            0,
            0,
            image.width,
            image.height,
            false,
        )
        val binary = BinaryBitmap(HybridBinarizer(source))
        return try {
            reader.decode(binary)
        } catch (ignored: NotFoundException) {
            // 扫屏幕截图时码只占画面一小块、周围 UI 干扰多，常规采样易漏；
            // TRY_HARDER 用更密的采样再试一次（仍本地逐帧，不落盘、不上传）。
            try {
                reader.decode(binary, mapOf(DecodeHintType.TRY_HARDER to true))
            } catch (ignored: NotFoundException) {
                null
            }
        }
    }
}

/**
 * 取 Y 平面拼成 NV21 缓冲。
 *
 * ZXing 的 [PlanarYUVLuminanceSource] 只读前 `width * height` 字节（Y 平面），
 * UV 部分不参与黑白二维码识别，因此这里只填 Y、UV 留 0——既够用也省一次拷贝。
 *
 * 2026-12-15：改为按行批量拷贝。此前逐字节 `buffer.get()` 在 720p 下每帧近百万次
 * 调用，帧率被拖垮——扫屏幕截图这类"码小 + 干扰多"的场景根本来不及识别。
 */
private fun ImageProxy.lumaNv21(): ByteArray {
    val yPlane = planes[0]
    val ySize = width * height
    val out = ByteArray(ySize + ySize / 2)
    val buffer = yPlane.buffer
    if (yPlane.pixelStride == 1) {
        // 绝大多数机型的 Y 平面像素连续：整行批量读，避免逐字节调用开销。
        // duplicate() 只动副本的 position，不污染 ImageProxy 原始缓冲。
        val reader = buffer.duplicate()
        val row = ByteArray(width)
        for (r in 0 until height) {
            reader.position(r * yPlane.rowStride)
            reader.get(row)
            System.arraycopy(row, 0, out, r * width, width)
        }
    } else {
        // 少数机型 Y 平面有 padding（pixelStride > 1）：保留逐像素取值保证正确。
        var outPos = 0
        for (r in 0 until height) {
            val rowStart = r * yPlane.rowStride
            for (c in 0 until width) {
                out[outPos++] = buffer.get(rowStart + c * yPlane.pixelStride)
            }
        }
    }
    return out
}

/** 相机分析目标分辨率：截图里码只占一小块，默认 640x480 档定位图案像素不够。 */
private const val SCAN_TARGET_WIDTH = 1280
private const val SCAN_TARGET_HEIGHT = 720
