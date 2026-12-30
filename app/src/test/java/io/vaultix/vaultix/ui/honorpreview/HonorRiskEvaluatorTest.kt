package io.vaultix.vaultix.ui.honorpreview

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 荣耀 Risk Detect 返回值纯逻辑解释器边界测试（判据以官方参考文档为准）。
 */
class HonorRiskEvaluatorTest {

    @Test
    fun `设备健康_官方0安全1不健康_异常码与非0或1都判为错误或不支持`() {
        assertThat(HonorRiskEvaluator.interpretHealth(false, 0, 0f)).isEqualTo(HealthVerdict.UNSUPPORTED)
        assertThat(HonorRiskEvaluator.interpretHealth(true, null, 0f)).isEqualTo(HealthVerdict.UNSUPPORTED)
        assertThat(HonorRiskEvaluator.interpretHealth(true, -1, 0f)).isEqualTo(HealthVerdict.ERROR)
        assertThat(HonorRiskEvaluator.interpretHealth(true, 0, 0f)).isEqualTo(HealthVerdict.SAFE)
        assertThat(HonorRiskEvaluator.interpretHealth(true, 0, 1f)).isEqualTo(HealthVerdict.UNSAFE)
        assertThat(HonorRiskEvaluator.interpretHealth(true, 0, 9f)).isEqualTo(HealthVerdict.ERROR)
    }

    @Test
    fun `前序欺诈应用_官方0无风险1有风险_异常码判错`() {
        assertThat(HonorRiskEvaluator.interpretLaunchSource(false, 0, 0f)).isEqualTo(LaunchSourceVerdict.UNSUPPORTED)
        assertThat(HonorRiskEvaluator.interpretLaunchSource(true, -1, 0f)).isEqualTo(LaunchSourceVerdict.ERROR)
        assertThat(HonorRiskEvaluator.interpretLaunchSource(true, 0, 0f)).isEqualTo(LaunchSourceVerdict.NO_RISK)
        assertThat(HonorRiskEvaluator.interpretLaunchSource(true, 0, 1f)).isEqualTo(LaunchSourceVerdict.RISK_FOUND)
    }

    @Test
    fun `触控评分_未开始与无数据与失败分开处理`() {
        assertThat(HonorRiskEvaluator.interpretTouch(false, 0, 90f).errorKind)
            .isEqualTo(TouchVerdict.ErrorKind.UNSUPPORTED)
        assertThat(HonorRiskEvaluator.interpretTouch(true, -2, 0f).errorKind)
            .isEqualTo(TouchVerdict.ErrorKind.NOT_STARTED)
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, -6f).errorKind)
            .isEqualTo(TouchVerdict.ErrorKind.NO_DATA)
        assertThat(HonorRiskEvaluator.interpretTouch(true, -1, 50f).errorKind)
            .isEqualTo(TouchVerdict.ErrorKind.FAILED)
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, -3f).errorKind)
            .isEqualTo(TouchVerdict.ErrorKind.FAILED)
    }

    @Test
    fun `触控评分_分值区间分档且越界收敛到0至100`() {
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, 0f).band).isEqualTo(TouchScoreBand.LIKELY_SIMULATED)
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, 34.9f).band).isEqualTo(TouchScoreBand.LIKELY_SIMULATED)
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, 35f).band).isEqualTo(TouchScoreBand.BORDERLINE)
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, 59f).band).isEqualTo(TouchScoreBand.BORDERLINE)
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, 60f).band).isEqualTo(TouchScoreBand.MOSTLY_REALISTIC)
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, 79f).band).isEqualTo(TouchScoreBand.MOSTLY_REALISTIC)
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, 80f).band).isEqualTo(TouchScoreBand.VERY_REALISTIC)
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, 100f).band).isEqualTo(TouchScoreBand.VERY_REALISTIC)
        assertThat(HonorRiskEvaluator.interpretTouch(true, 0, 130f).score).isEqualTo(100)
    }
}
