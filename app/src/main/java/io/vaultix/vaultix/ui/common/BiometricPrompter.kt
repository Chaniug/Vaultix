package io.vaultix.vaultix.ui.common

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.activity.compose.LocalActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher

/**
 * 生物识别 / 设备 PIN 认证封装（本地快速解锁专用）。
 *
 * - API 30+：强生物识别 **或** 设备凭据（PIN/图案/密码，系统凭据面板）；
 *   低版本仅强生物识别（Keystore 绑定限制，见 LocalUnlockKeyStore），
 *   需负按钮提供「取消」；
 * - cipher 必须是本次 Keystore 认证会话的加密/解封 Cipher（已 init）；
 * - 认证成功回调携带同一 cipher，调用方随即完成 wrap/unwrap。
 */
class BiometricPrompter(
    private val activity: FragmentActivity,
) {
    fun authenticate(
        cipher: Cipher,
        title: String,
        subtitle: String? = null,
        cancelText: String? = null,
        onSuccess: (Cipher) -> Unit,
        /**
         * @param cancelled 是否安静收起（用户放弃 **或** 系统终止 —— 两者都不该弹错误打扰用户）。
         * @param systemAbort 该次认证是否为**系统侧终止**（宿主被切走 / 弹窗被提前撤下 /
         *   硬件还没就绪）。⚠️ 与 `cancelled` 分开报，是因为它们**语义完全不同**：
         *   用户放弃 = 「我不想用指纹了」（调用方该记住、别再弹）；
         *   系统终止 = 「这次没弹成」（**什么都没发生过**，调用方该把机会还回来、允许再试）。
         *   见 `AutoPromptQuickUnlock` 的 `autoPromptAborts`。
         */
        onError: (message: String, cancelled: Boolean, systemAbort: Boolean) -> Unit,
    ): () -> Unit {
        val executor = ContextCompat.getMainExecutor(activity)
        // ★ 一次性收口：成功 / error / 生命周期终止三者谁先到谁生效，绝不重复回调。
        //   否则锁屏触发 ON_STOP 后系统迟到的 ERROR_CANCELED 会二次调 onError，
        //   autoPromptAborts 被多计一次，自动弹次数在几次锁屏后被耗尽。
        val settled = AtomicBoolean(false)
        // ★ 2026-12-09：锁屏兜底 observer。
        //   指纹验证弹窗显示时按电源键锁屏 → Activity 进入 STOPPED，BiometricPrompt
        //   被系统 keyguard 直接撤掉，但 **onAuthenticationError 经常不会回调**
        //   （宿主已不在 RESUMED，callback 被丢弃）⇒ 调用方 submitting 永远停在 true：
        //   指纹/主密码按钮双灰、转圈不散、自动弹的 prompted 守卫也不还机会 ⇒ 整页死锁，
        //   只能杀进程。这里在 ON_STOP 主动收口为 systemAbort，让 VM 复位并把机会还回来。
        //   ★ 必须先声明 observer 再声明 callback：成功 / error 回调里要 detach 它，
        //   否则每次认证都残留一个 observer，几次锁屏后累积。
        lateinit var stopObserver: LifecycleEventObserver
        val detach = { activity.lifecycle.removeObserver(stopObserver) }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (!settled.compareAndSet(false, true)) return
                detach()
                onSuccess(result.cryptoObject?.cipher ?: cipher)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (!settled.compareAndSet(false, true)) return
                detach()
                // 「用户/系统取消」一律安静收起：都是正常的放弃路径，弹错误反而打扰。
                // ⚠️ ERROR_CANCELED 必须算进来：它是**系统**取消（宿主被切走、弹窗被
                // 提前撤下），在进程刚冷启动/重启后的首帧发起认证时很常见；
                // 不算取消就会把调用方留在 submitting 卡死态（按钮全灰、转圈不停）。
                val userCancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                // ⚠️ 这三类是「这一次没弹成」，**不是**用户放弃 —— 必须让调用方能把
                // 「自动弹出用掉的那一次机会」还回来，否则就会表现为「有时候不弹」。
                val systemAbort = errorCode == BiometricPrompt.ERROR_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_HW_UNAVAILABLE ||
                    errorCode == BiometricPrompt.ERROR_UNABLE_TO_PROCESS
                onError(errString.toString(), userCancelled || systemAbort, systemAbort)
            }
            // onAuthenticationFailed（指纹不匹配）：保持对话框可重试，不回调
        }
        val prompt = BiometricPrompt(activity, executor, callback)

        stopObserver = object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                if (event != Lifecycle.Event.ON_STOP) return
                detach()
                if (settled.compareAndSet(false, true)) {
                    // 函数类型参数不支持命名实参，按 (message, cancelled, systemAbort) 顺序传。
                    onError("", true, true)
                }
            }
        }
        activity.lifecycle.addObserver(stopObserver)

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
        subtitle?.let { builder.setSubtitle(it) }

        if (deviceCredentialAllowed()) {
            // 含 DEVICE_CREDENTIAL 时系统凭据面板自带返回，禁止设置负按钮
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            if (cancelText != null) builder.setNegativeButtonText(cancelText)
        }

        prompt.authenticate(builder.build(), BiometricPrompt.CryptoObject(cipher))

        // 返回取消句柄：供宿主页面在离开组合（如开库成功跳主界面）时主动撤掉系统弹窗。
        // 已 settled（成功/失败已回调）时 compareAndSet 失败 ⇒ 幂等无副作用。
        return cancel@{
            if (settled.compareAndSet(false, true)) {
                detach()
                runCatching { prompt.cancelAuthentication() }
            }
        }
    }

    companion object {
        /** API 30+ 支持设备凭据绑定 Keystore 的 user-auth key。 */
        fun deviceCredentialAllowed(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    }
}

/**
 * 设备是否具备可用的认证方式（强生物识别，或 API 30+ 的设备凭据）。
 * 供「解锁页按钮 / 启用横幅」前置判断；BIOMETRIC_ERROR_NONE_ENROLLED 等
 * 返回 false（UI 不显示入口，设置页给出解释文案）。
 */
fun deviceCanAuthenticate(context: android.content.Context): Boolean {
    val manager = BiometricManager.from(context)
    val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        )
    } else {
        // API 26-29：仅有参重载不存在，用无参（即强生物识别）
        @Suppress("DEPRECATION")
        manager.canAuthenticate()
    }
    return result == BiometricManager.BIOMETRIC_SUCCESS
}

/**
 * 生物识别不可用的细分原因（2026-12-25 借鉴 Keepass2Android #3388「弱生物识别硬件」提示）。
 *
 * 此前只有一个 `deviceCanAuthenticate(): Boolean`，把「无硬件 / 未录入 / 上有弱传感器（Class 2）
 * 但没强生物识别 / 需要系统安全更新」混成同一句「本设备未设置锁屏或生物识别」——
 * 用户不知道去哪里修。现在按系统返回值细分，供副标题与权限页给出**对症**的文案。
 */
enum class BiometricUnavailableReason {
    /** 可用（不做提示）。 */
    None,

    /** 设备无生物识别硬件。 */
    NoHardware,

    /** 有硬件但没录入（可去系统设置录入）。 */
    NotEnrolled,

    /** 只有弱生物识别（Class 2：如 2D 人脸）——强生物识别不可用，需更强的方式或设备凭据。 */
    WeakOnly,

    /** 系统安全更新后才可用（BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED）。 */
    SecurityUpdateRequired,

    /** 硬件暂时不可用（繁忙 / 其它原因）。 */
    HardwareUnavailable,

    /** 其它未知原因。 */
    Unknown,
}

/**
 * 设备生物识别**不可用原因**的细分探测（与 [deviceCanAuthenticate] 同口径，逐字一致）。
 *
 * - API 30+ 先看 `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`（成功 ⇒ [None]）；
 * - 不成功时再看 `BIOMETRIC_WEAK`（成功 ⇒ [WeakOnly]：只有弱传感器，强生物识别/Keystore 绑定用不了）；
 * - 否则按 [BiometricManager] 的返回码映射到「未录入 / 无硬件 / 需安全更新 / 暂时不可用」。
 *
 * ⚠️ API < 30 只有强生物识别（无参重载），映射同口径，不做 Weak 探测。
 */
fun biometricUnavailableReason(context: android.content.Context): BiometricUnavailableReason {
    val manager = BiometricManager.from(context)
    val strong = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        )
    } else {
        @Suppress("DEPRECATION")
        manager.canAuthenticate()
    }
    if (strong == BiometricManager.BIOMETRIC_SUCCESS) return BiometricUnavailableReason.None
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val weak = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        if (weak == BiometricManager.BIOMETRIC_SUCCESS) return BiometricUnavailableReason.WeakOnly
    }
    return when (strong) {
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricUnavailableReason.NoHardware
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricUnavailableReason.NotEnrolled
        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
            BiometricUnavailableReason.SecurityUpdateRequired
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricUnavailableReason.HardwareUnavailable
        else -> BiometricUnavailableReason.Unknown
    }
}

/** 当前 Compose 宿主是否可承载 BiometricPrompt（MainActivity 已改 FragmentActivity）。 */
@Composable
fun rememberFragmentActivity(): FragmentActivity? =
    LocalActivity.current as? FragmentActivity
