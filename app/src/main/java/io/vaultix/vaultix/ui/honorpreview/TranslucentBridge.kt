package io.vaultix.vaultix.ui.honorpreview

import android.content.Context
import androidx.annotation.StringRes
import com.hihonor.uikit.transparency.configuration.TransparencyFeatureConfig
import io.vaultix.vaultix.R

enum class GlassMaterialMode { FOLLOW_SYSTEM, FORCE_LIQUID, FORCE_FROSTED }

enum class GlassScenePreset { SMALL_GENERAL, SMALL_IMMERSIVE, BIG_GENERAL, BIG_IMMERSIVE }

/**
 * 荣耀通透控件 Kit（Translucent Component Kit）能力检测桥接层。
 *
 * 判据全部来自官方 `TransparencyFeatureConfig` 公开静态接口（AAR 反编译核验签名）：
 * - `isSupportTransparencyMaterial`：设备是否支持通透材质；
 * - `getTransparentMaterialLevel`：机器材质档位（`0` 高端 / `1` 中端 / `2` 低端）；
 * - `getCurrentTransparentMaterial`：当前生效材质（`1` 磨砂玻璃 / `2` 液态玻璃）；
 * - `isLiquidGlassEnabled`：系统是否启用液态玻璃。
 * 不按品牌或机型硬编码判断支持。
 */
internal object TranslucentBridge {
    const val MATERIAL_FROSTED = 1
    const val MATERIAL_LIQUID = 2
    const val LEVEL_HIGH = 0
    const val LEVEL_MIDDLE = 1
    const val LEVEL_LOW = 2

    fun isSupported(context: Context): Boolean =
        runCatching { TransparencyFeatureConfig.isSupportTransparencyMaterial(context) }.getOrDefault(false)

    fun materialLevel(context: Context): Int? =
        runCatching { TransparencyFeatureConfig.getTransparentMaterialLevel(context) }.getOrNull()

    fun currentMaterial(context: Context): Int? =
        runCatching { TransparencyFeatureConfig.getCurrentTransparentMaterial(context) }.getOrNull()

    fun isLiquidGlassEnabled(context: Context): Boolean? =
        runCatching { TransparencyFeatureConfig.isLiquidGlassEnabled(context) }.getOrNull()

    @StringRes
    fun materialLabelRes(material: Int?): Int = when (material) {
        MATERIAL_LIQUID -> R.string.honor_glass_material_liquid
        MATERIAL_FROSTED -> R.string.honor_glass_material_frosted
        else -> R.string.honor_glass_material_unknown
    }

    @StringRes
    fun levelLabelRes(level: Int?): Int = when (level) {
        LEVEL_HIGH -> R.string.honor_glass_level_high
        LEVEL_MIDDLE -> R.string.honor_glass_level_mid
        LEVEL_LOW -> R.string.honor_glass_level_low
        else -> R.string.honor_glass_level_unknown
    }
}
