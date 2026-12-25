/*
 * Vaultix — app:util
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 移植来源：Bastion（GPL-3.0）—— app/src/main/java/com/bastion/app/autofill_ng/core/
 * AutofillServiceChecker.kt
 *
 * 只取 Bastion 中与 Vaultix 能力对得上的两项检查（系统启用 / 凭据提供商），未搬运其
 * 「服务声明检查 / 权限检查 / ROM 兼容性清单 / 修复建议列表」：服务声明由 manifest 在
 * 编译期保证（漏了整个功能都不存在，运行期检测只会误报），Vaultix 的自动填充不依赖
 * 无障碍服务，权限项恒为通过——搬过来只是噪音。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.util

import android.content.Context
import android.provider.Settings
import android.view.autofill.AutofillManager

/**
 * 自动填充服务状态（设置页顶部状态卡的数据源）。
 *
 * @param systemEnabled 系统「自动填充服务」里选中的是 Vaultix（密码填充的开关）
 * @param credentialProviderEnabled Android 14+ 凭据提供商已启用（Chromium 通行密钥必需）。
 *   ⚠️ Android 16+ 起 `Settings.Secure` 对第三方 App 受限、**无法可靠读出**，此时
 *   [CredentialProviderStatus] 按「已启用」处理，避免误报「未启用」（见该对象 KDoc）。
 */
data class AutofillStatus(
    val systemEnabled: Boolean,
    val credentialProviderEnabled: Boolean,
) {
    /** 是否「密码能填、但通行密钥还差一步」——状态卡切到告警配色的依据。 */
    val needsAttention: Boolean get() = systemEnabled && !credentialProviderEnabled
}

/**
 * 自动填充服务状态只读检测。
 *
 * 与 [CredentialProviderStatus] 对称：读的是**受保护的系统安全设置**
 * （`autofill_service`），App 只有读权限，写必须由用户在系统设置里完成，所以这里
 * 不存在「一键开启」，只能检测结果并引导跳转。
 */
object AutofillStatusChecker {

    /** Settings.Secure 中记录已选自动填充服务的键（AOSP AutofillManagerService）。 */
    private const val SETTING_AUTOFILL_SERVICE = "autofill_service"

    /** 自身自动填充服务类名（manifest 中即此名）。 */
    private const val SERVICE_NAME = "VaultixAutofillService"

    fun check(context: Context): AutofillStatus = AutofillStatus(
        systemEnabled = isSystemEnabled(context),
        credentialProviderEnabled = CredentialProviderStatus.isEnabled(context),
    )

    /**
     * 系统是否把 Vaultix 选为当前自动填充服务。
     *
     * **权威判据是 `Settings.Secure:autofill_service`**（2026-12-25 真机修正）：
     * 荣耀 MagicOS / Android 16 实测 `autofill_service` 已明确等于
     * `io.vaultix.vaultix/io.vaultix.vaultix.autofill.VaultixAutofillService`，
     * 但 `hasEnabledAutofillServices()` 仍返回 false —— 让它一票否决会误报「未启用」，
     * 并进一步导致「前往系统设置」跳到已是默认的 trampoline 后静默无反应。
     *
     * 故：raw 非空时只按自身服务类名匹配；raw 读不到（部分 ROM 隐藏该设置项）时，
     * 才退回 `hasEnabledAutofillServices()` 兜底（连 manager 都拿不到则按已启用处理，
     * 避免把用户挡在红卡外反复确认）。
     */
    private fun isSystemEnabled(context: Context): Boolean {
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, SETTING_AUTOFILL_SERVICE)
        }.getOrNull()
        if (!raw.isNullOrBlank()) return raw.contains(SERVICE_NAME)
        val manager = context.getSystemService(AutofillManager::class.java) ?: return true
        return manager.hasEnabledAutofillServices()
    }
}
