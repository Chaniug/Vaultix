package io.vaultix.vaultix.ui.honorpreview

import android.os.Build
import com.hihonor.android.security.riskdetect.AccessibilityControl
import com.hihonor.android.security.riskdetect.DeviceHealthDetect
import com.hihonor.android.security.riskdetect.RiskAppDetect
import com.hihonor.android.security.riskdetect.TouchDetect
import io.vaultix.common.logging.VaultixLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class HealthOutcome(
    val verdict: HealthVerdict,
    val errorCode: Int?,
    val apiTag: Int?,
    val detail: String,
)

data class LaunchSourceOutcome(
    val verdict: LaunchSourceVerdict,
    val errorCode: Int?,
    val detail: String,
)

data class TouchOutcome(
    val verdict: TouchVerdict,
    val detail: String,
)

data class AccessibilityStatus(
    val available: Boolean,
    val version: Int,
    val controlling: Boolean,
)

/**
 * 荣耀风险检测服务（Risk Detect Kit）本地接口桥接层。
 *
 * 安全与兼容纪律：
 * - 只使用**纯本地、无需 `AppId` / `AuthRequest` 云端业务签名**的接口：
 *   `DeviceHealthDetect`、`RiskAppDetect`、`TouchDetect`、`AccessibilityControl`（只读状态）；
 * - **绝不启用** `AccessibilityControl.enableControl()`（会限制非白名单无障碍服务，避免误伤视障与辅助工具）；
 * - 所有系统服务 IPC 都在 `Dispatchers.IO` 执行，并 `runCatching` 兜住 `Throwable`（含 ROM 缺类 / 版本低无此方法），
 *   任何异常只进非敏感 `VaultixLog`，绝不使 App 崩溃。
 */
internal object HonorRiskBridge {
    private const val TAG = "VaultixHonorRisk"
    private const val MIN_ANDROID_SDK = 31

    /** 官方指南基础门槛：荣耀设备 + Android 12（API 31）及以上；具体接口再各自兜异常。 */
    fun isBaseDeviceSupported(): Boolean =
        Build.MANUFACTURER.equals("HONOR", ignoreCase = true) && Build.VERSION.SDK_INT >= MIN_ANDROID_SDK

    suspend fun readDeviceHealth(): HealthOutcome = withContext(Dispatchers.IO) {
        if (!isBaseDeviceSupported()) {
            return@withContext HealthOutcome(HealthVerdict.UNSUPPORTED, null, null, "")
        }
        runCatching {
            val detect = DeviceHealthDetect()
            val apiTag = runCatching { detect.getDeviceHealthDetectApiTag() }.getOrNull()
            val res = detect.getDetectResult()
            val verdict = HonorRiskEvaluator.interpretHealth(true, res.errorCode, res.result)
            HealthOutcome(verdict, res.errorCode, apiTag, res.resultInfo.orEmpty())
        }.getOrElse {
            VaultixLog.w(TAG) { "DeviceHealthDetect failed: ${it.javaClass.simpleName}" }
            HealthOutcome(HealthVerdict.UNSUPPORTED, null, null, it.javaClass.simpleName.orEmpty())
        }
    }

    suspend fun readLaunchSource(): LaunchSourceOutcome = withContext(Dispatchers.IO) {
        if (!isBaseDeviceSupported()) {
            return@withContext LaunchSourceOutcome(LaunchSourceVerdict.UNSUPPORTED, null, "")
        }
        runCatching {
            val detect = RiskAppDetect()
            val res = detect.getDetectResult()
            val verdict = HonorRiskEvaluator.interpretLaunchSource(true, res.errorCode, res.result)
            LaunchSourceOutcome(verdict, res.errorCode, res.resultInfo.orEmpty())
        }.getOrElse {
            VaultixLog.w(TAG) { "RiskAppDetect failed: ${it.javaClass.simpleName}" }
            LaunchSourceOutcome(LaunchSourceVerdict.UNSUPPORTED, null, it.javaClass.simpleName.orEmpty())
        }
    }

    suspend fun readAccessibilityStatus(): AccessibilityStatus = withContext(Dispatchers.IO) {
        if (!isBaseDeviceSupported()) return@withContext AccessibilityStatus(false, 0, false)
        runCatching {
            val version = AccessibilityControl.getVersion()
            val controlling = runCatching { AccessibilityControl().getControlStatus() }.getOrDefault(false)
            AccessibilityStatus(available = version > 0, version = version, controlling = controlling)
        }.getOrElse {
            VaultixLog.w(TAG) { "AccessibilityControl status failed: ${it.javaClass.simpleName}" }
            AccessibilityStatus(false, 0, false)
        }
    }
}

/**
 * 一次模拟触屏采样的生命周期句柄：必须 `start()` → 用户触摸 → `readAndStop()`（或离开页面 `stop()`）。
 */
internal class TouchSamplingSession {
    private var detector: TouchDetect? = null

    suspend fun start(): Boolean = withContext(Dispatchers.IO) {
        if (!HonorRiskBridge.isBaseDeviceSupported()) return@withContext false
        stop()
        runCatching {
            val t = TouchDetect()
            val startCode = t.startDetect()
            if (startCode == -1) {
                runCatching { t.stopDetect() }
                false
            } else {
                detector = t
                true
            }
        }.getOrDefault(false)
    }

    suspend fun readAndStop(): TouchOutcome {
        val outcome = withContext(Dispatchers.IO) {
            val t = detector
            if (t == null) {
                TouchOutcome(TouchVerdict(null, null, TouchVerdict.ErrorKind.NOT_STARTED), "")
            } else {
                runCatching {
                    val res = t.getDetectResult()
                    TouchOutcome(
                        HonorRiskEvaluator.interpretTouch(true, res.errorCode, res.result),
                        res.resultInfo.orEmpty(),
                    )
                }.getOrElse {
                    TouchOutcome(
                        TouchVerdict(null, null, TouchVerdict.ErrorKind.FAILED),
                        it.javaClass.simpleName.orEmpty(),
                    )
                }
            }
        }
        stop()
        return outcome
    }

    suspend fun stop() = withContext(Dispatchers.IO) {
        val t = detector
        detector = null
        if (t != null) runCatching { t.stopDetect() }
    }
}
