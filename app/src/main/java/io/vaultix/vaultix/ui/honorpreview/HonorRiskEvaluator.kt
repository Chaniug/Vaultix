package io.vaultix.vaultix.ui.honorpreview

/**
 * 荣耀 Risk Detect Kit 返回值的纯 Kotlin 解释器（不含任何 Android 类依赖，便于 JVM 单测全覆盖）。
 *
 * 判据来源（荣耀官方参考文档 kitId=11011 的 reference 目录，2026-12-30 核对）：
 * - `DeviceHealthDetectResult`：`errorCode == 0` 成功（`-1` 失败）；`result == 0` 健康（DEVICE_SAFE），
 *   `result == 1` 不健康（DEVICE_UNSAFE：系统文件篡改 / ROOT / 内核破坏）。
 * - `RiskAppDetectResult`：`errorCode == 0` 成功；`result == 0` 前序调用链无欺诈应用， `1` 存在欺诈应用。
 * - `TouchDetectResult`：`errorCode == 0` 成功，`-2` 未初始化，`result == -6` 尚未采集到触屏数据；
 *   `result` 为 `0..100` 连续评分，**越大越接近真实触屏，越低越接近虚假/模拟触屏**（官方未设固定分界线）。
 */
enum class HealthVerdict { SAFE, UNSAFE, ERROR, UNSUPPORTED }

enum class LaunchSourceVerdict { NO_RISK, RISK_FOUND, ERROR, UNSUPPORTED }

enum class TouchScoreBand { VERY_REALISTIC, MOSTLY_REALISTIC, BORDERLINE, LIKELY_SIMULATED }

data class TouchVerdict(
    val band: TouchScoreBand?,
    val score: Int?,
    val errorKind: ErrorKind?,
) {
    enum class ErrorKind { UNSUPPORTED, NOT_STARTED, NO_DATA, FAILED }
}

object HonorRiskEvaluator {
    const val ERROR_CODE_OK = 0
    const val TOUCH_ERROR_NOT_INITIALIZED = -2
    const val TOUCH_RESULT_NO_DATA = -6f

    fun interpretHealth(supported: Boolean, errorCode: Int?, result: Float?): HealthVerdict {
        if (!supported || errorCode == null || result == null) return HealthVerdict.UNSUPPORTED
        if (errorCode != ERROR_CODE_OK) return HealthVerdict.ERROR
        return when (result.toInt()) {
            0 -> HealthVerdict.SAFE
            1 -> HealthVerdict.UNSAFE
            else -> HealthVerdict.ERROR
        }
    }

    fun interpretLaunchSource(supported: Boolean, errorCode: Int?, result: Float?): LaunchSourceVerdict {
        if (!supported || errorCode == null || result == null) return LaunchSourceVerdict.UNSUPPORTED
        if (errorCode != ERROR_CODE_OK) return LaunchSourceVerdict.ERROR
        return when (result.toInt()) {
            0 -> LaunchSourceVerdict.NO_RISK
            1 -> LaunchSourceVerdict.RISK_FOUND
            else -> LaunchSourceVerdict.ERROR
        }
    }

    fun interpretTouch(supported: Boolean, errorCode: Int?, result: Float?): TouchVerdict {
        if (!supported || errorCode == null || result == null) {
            return TouchVerdict(null, null, TouchVerdict.ErrorKind.UNSUPPORTED)
        }
        if (errorCode == TOUCH_ERROR_NOT_INITIALIZED) {
            return TouchVerdict(null, null, TouchVerdict.ErrorKind.NOT_STARTED)
        }
        if (result == TOUCH_RESULT_NO_DATA) {
            return TouchVerdict(null, null, TouchVerdict.ErrorKind.NO_DATA)
        }
        if (errorCode != ERROR_CODE_OK || result < 0f) {
            return TouchVerdict(null, null, TouchVerdict.ErrorKind.FAILED)
        }
        val score = result.toInt().coerceIn(0, 100)
        val band = when {
            score >= SCORE_VERY_REALISTIC -> TouchScoreBand.VERY_REALISTIC
            score >= SCORE_MOSTLY_REALISTIC -> TouchScoreBand.MOSTLY_REALISTIC
            score >= SCORE_BORDERLINE -> TouchScoreBand.BORDERLINE
            else -> TouchScoreBand.LIKELY_SIMULATED
        }
        return TouchVerdict(band, score, null)
    }

    private const val SCORE_VERY_REALISTIC = 80
    private const val SCORE_MOSTLY_REALISTIC = 60
    private const val SCORE_BORDERLINE = 35
}
