/*
 * Vaultix — app:ui · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Upgrade
import io.vaultix.vaultix.ui.common.VaultixAlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.domain.PIN_MAX_ATTEMPTS
import io.vaultix.domain.PIN_MIN_LENGTH
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.BiometricPrompter
import io.vaultix.vaultix.ui.common.BiometricUnavailableReason
import io.vaultix.vaultix.ui.common.DialogDangerButton
import io.vaultix.vaultix.ui.common.DialogPrimaryButton
import io.vaultix.vaultix.ui.common.DialogSecondaryButton
import io.vaultix.vaultix.ui.common.DialogActions
import io.vaultix.vaultix.ui.common.DialogBackButton
import io.vaultix.vaultix.ui.common.DialogCloseButton
import io.vaultix.vaultix.ui.common.DialogEmptyBody
import io.vaultix.vaultix.ui.common.DialogHeader
import io.vaultix.vaultix.ui.common.DialogSectionTitle
import io.vaultix.vaultix.ui.common.DialogSurface
import io.vaultix.vaultix.ui.common.deviceCanAuthenticate
import io.vaultix.vaultix.ui.common.rememberFragmentActivity
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.util.SystemSettingsIntents

/**
 * 「解锁方式」的设置行（**内联在密码库管理页**，不再是一个对话框）。
 *
 * ## 为什么从对话框改成内联（2026-09-17）
 *
 * 旧形态 =「二级页里一行『快速解锁』→ 点进去的对话框里两个开关 + 一张逐库勾选的范围表」。
 * 那层层级有两个毛病，而且都不是"不好看"这种主观问题：
 * 1. 组名（「解锁方式」）与组内唯一的内容（「快速解锁」一行）**语义重复**；
 * 2. 开关前面白多一次导航 —— 用户要改的正是"哪种方式"本身。
 *
 * 定稿 §11.11 的目标形态也是把开关直接画在卡片里。⇒ 本轮内联，并**只留一行汇总**
 * （「已对 N 个库生效」），不再逐库列行。
 *
 * ## ★ 2026-09-30 晚：**"拨开关 = 开始配置"**（用户要求"只需要一个打开的按钮"）
 *
 * 用户真机反馈：点开的那张**配置向导弹窗**"做的不好看、逻辑混乱、让人摸不着头脑"。
 * ⇒ 向导**整体删除**（`Dialog.Configure` / `ConfigureDialog` / `ConfigureMethodRow`
 * 一并删），现在：
 *
 * | 点哪里 | 干什么 |
 * |---|---|
 * | **整行** | 与拨开关**完全等效** —— 向导没了，"点行"不再有第二种含义 |
 * | **开关本体** | `Off` ⇒ 开始这一种方式的登记流程；`On` ⇒ 关掉这把门锁 |
 *
 * 于是"注册"这件事只剩一个入口、一个动作：**打开这个开关**。流程本身仍是后台编排的
 * （可能依次问你：PIN → 各 KDBX 库主密码 → 指纹认证 → 结果），但**不再有那张要先做选择的向导页**。
 *
 * ⚠️ 之前"先过向导挑方式"的一个副作用是"两种方式一起开时主密码只收一次"。
 *   删掉向导后这一点**没有退步**：房间信封是**每库一份、与方式无关**的，
 *   所以先开哪一种就把房间都封好了，再开另一种时 `Session.pendingRooms()` 为空
 *   ⇒ **不会再问一遍主密码**（实测口径见 `QuickUnlockController.pendingRooms`）。
 *
 * ## 开关只有**两种**呈现（批次 3，2026-09-29 删 `Partial`）
 *
 * | 状态 | 尾部控件 | 副标题 |
 * |---|---|---|
 * | `On` | 开着的开关 | 「已对 N 个库生效」 |
 * | `Off` | 关着的开关 | 未启用（或设备不支持） |
 *
 * ### 为什么曾经有第三种、现在没有了
 *
 * 旧模型是「每库各一份信封」，于是"范围内 8 个库里配好了 5 个"是一个真实存在的状态，
 * 那时要把它画成开关的哪一档都不对：画"开"是谎报（#93 同族），画"关"又会让用户
 * 以为点一下就能开全（实际是接着配剩下 3 个）⇒ 2026-09-26 把它画成了「继续」按钮。
 *
 * 房子化之后**这个状态在结构上不存在了**：开关只对应**一把全局门锁**，
 * 开门锁 = 一次 wrap，要么成功要么不变。⇒ 三态渲染成两种控件的那段设计整体作废，
 * 开关重新变回一个**普通的二值开关**。
 *
 * ⚠️ 这段历史留着不是怀旧：它解释的是"**为什么不能再按范围进度推导开关**"。
 * 哪天有人为了"显示得更精细"又把按库进度接回来，#93 会原样复发。
 *
 * ⚠️ 两行开关**互不联动**：拨一个不会顺手改另一个（各有各的信封 —— 用户明确要的
 * "可以都开或者只开一种"）。
 */
@Composable
internal fun QuickUnlockSettingsRows(
    state: QuickUnlockController.UiState,
    canAuthenticate: Boolean,
    /**
     * 生物识别不可用的细分原因（2026-12-25 借鉴 Keepass2Android「弱生物识别硬件」提示）。
     * 默认 [BiometricUnavailableReason.None] ⇒ 副标题按原「不可用」一句（保持旧调用点兼容）。
     */
    biometricUnavailableReason: BiometricUnavailableReason = BiometricUnavailableReason.None,
    /**
     * 设备上是否还残留旧「每库信封」模型的垃圾数据。
     *
     * `true` ⇒ 顶部多一行「需重新登记」的提示：老用户的旧信封**无法自动升级**
     * （定稿 §8 不写兼容层），不给这句话，用户看到的就是"升级之后快速解锁莫名不能用了"。
     */
    legacyRemains: Boolean,
    /** 拨「指纹」开关（**只有开关可点**，2026-11-05 起整行不再响应）。 */
    onToggleBiometric: () -> Unit,
    /** 拨「PIN」开关（同上，只有开关可点）。 */
    onTogglePin: () -> Unit,
    /**
     * 点「修改 PIN」（**只有 PIN 已启用时那一行为可点**）。
     *
     * ⚠️ #161：设置页曾向用户承诺「忘记它不影响数据——用主密码解锁后在设置里重设即可」，
     * 而设置里只有开关两态，拨一下是**关掉** PIN，重设无处可去。
     *
     * ⚠️ 为什么是**这一行**而不是把开关变成「改」：开关那一路的"开 / 关"语义
     * 是 2026-09-30 用户拍板过的（"只需要一个打开的按钮"），把它改掉会推翻那次约定；
     * 在它旁开一行更省事也更稳。（2026-11-05 又进一步把「点整行 = 拨开关」去掉，
     * 现在这一行是开关之外唯一能启动流程的入口。）
     */
    onStartChangePin: () -> Unit,
    /**
     * 点「忘记 PIN？」（**只有 PIN 已启用时那一行为可点**）。
     *
     * 与 [onStartChangePin] 的分工：那一行面向**知道当前 PIN** 的人（要验旧 PIN）；
     * 本入口面向**忘了 PIN** 的人 —— 他们的路只有一条：清掉信封、用主密码开门、
     * 再把开关拨回 On 设新的（B5 / #161 的落点）。
     */
    onForgetPin: () -> Unit,
) {
    // ★ 2026-12-12：生物引导按钮要用 context，必须在 Composable 作用域先取好
    //（onClick lambda 里读 LocalContext.current 编译不过）。
    val context = LocalContext.current
    if (legacyRemains) {
        SettingsRow(
            icon = { Icon(Icons.Filled.Upgrade, contentDescription = null) },
            title = stringResource(R.string.quick_unlock_legacy_title),
            subtitle = stringResource(R.string.quick_unlock_legacy_desc),
            // ⚠️ **刻意不可点**（2026-09-30 晚，向导删除后）：它的动作与下面两个开关
            //    完全重合，留着 onClick 只会暗示"这里还有一个入口"。
            //    文案已改成"打开下面的开关即可"，读起来是解释而不是入口。
        )
        SettingsDivider()
    }
    SettingsRow(
        icon = { Icon(Icons.Filled.Fingerprint, contentDescription = null) },
        title = stringResource(R.string.quick_unlock_section_biometric),
        // ⚠️ 状态没读出来时**不给副标题**（见 UiState.loaded）——写"未启用"与写"已启用"
        //    一样都是猜测，而这一行的副标题恰恰在说"开没开"。
        subtitle = if (state.loaded) biometricSummary(state, canAuthenticate, biometricUnavailableReason) else null,
        enabled = canAuthenticate,
        // ★ 2026-11-05（用户「只需要开关，不需要弹框」）：**整行不再可点**。
        //   拨开关会启动登记流程（输 PIN / KDBX 主密码 / 系统指纹认证）；
        //   让整行也响应，等于把一次误触直接变成一串对话框。
        //   与 SettingsComponents 里「改锁的开关不该点哪都生效」是同一条纪律；
        //   开关本身已有 48dp 触控目标（SwitchWithTouchTarget），热区不会变小。
        trailing = {
            CapabilityToggle(
                capability = state.biometric,
                loaded = state.loaded,
                enabled = canAuthenticate,
                // 设备不支持认证时不给点：点了也走不完流程，允许点等于给出一个必然失败的承诺。
                onToggle = onToggleBiometric,
            )
        },
    )
    SettingsDivider()
    // ★ 2026-12-12：设备录入不了生物时给一条明确出路（对齐 KeePassDX 的
    //   ACTION_BIOMETRIC_ENROLL 引导）。此前这里只有置灰 + "无法启用"，
    //   用户想开指纹却不知道去哪 —— 跳系统页是唯一能解决的路。
    if (!canAuthenticate) {
        SettingsRow(
            icon = { Icon(Icons.Filled.Fingerprint, contentDescription = null) },
            title = stringResource(R.string.biometric_enroll_goto_settings_title),
            subtitle = stringResource(R.string.biometric_enroll_goto_settings_desc),
            onClick = { SystemSettingsIntents.openBiometricEnroll(context) },
        )
        SettingsDivider()
    }
    SettingsRow(
        icon = { Icon(Icons.Filled.Password, contentDescription = null) },
        title = stringResource(R.string.pin_section_title),
        subtitle = if (state.loaded) pinSummary(state) else null,
        trailing = {
            CapabilityToggle(
                capability = state.pin,
                loaded = state.loaded,
                enabled = true,
                onToggle = onTogglePin,
            )
        },
    )
    // ★ 2026-10-04（#161）：PIN 已启用时，补一行「修改 PIN」。
    //
    // ⚠️ 用 when 分派出一个布尔，而不是直接写 `state.pin is CapabilityState.On`：
    //   后者属于把多态状态压成二值（#121 的教训），类型检查 / detekt / when 穷尽性
    //   全都查不出，只会在真机上表现为"该出现的一行没出现"。
    val pinEnabled = when (state.pin) {
        is QuickUnlockController.CapabilityState.On -> true
        is QuickUnlockController.CapabilityState.Off -> false
    }
    // ⚠️ 分隔线只画到**倒数第二行**为止：末尾那根归调用方
    //   （UnlockMethodScreen 在本函数之后紧接着画了一根，两边都画会叠成一条粗线）。
    //   [SettingsGroupCard] 的契约 = 相邻两行之间恰好一根，不多不少。
    // 两行副标题（2026-11-05）：点开之前就该知道后果，尤其「忘记 PIN？」是破坏性动作。
    if (state.loaded && pinEnabled) {
        SettingsDivider()
        SettingsRow(
            icon = { Icon(Icons.Filled.Edit, contentDescription = null) },
            title = stringResource(R.string.pin_change),
            subtitle = stringResource(R.string.pin_change_desc),
            onClick = onStartChangePin,
        )
        SettingsDivider()
        // ★ B5 / #161：「忘记 PIN？」—— 面向**忘了当前 PIN** 的人。
        //   上面那一行要验旧 PIN，忘了的人走不通；这一行不验任何东西，
        //   清掉信封后用主密码开门、再把开关拨回 On 即是"重设"。
        SettingsRow(
            icon = { Icon(Icons.Filled.LockReset, contentDescription = null) },
            title = stringResource(R.string.pin_forgot),
            subtitle = stringResource(R.string.pin_forgot_desc),
            onClick = onForgetPin,
        )
    }
}

/**
 * 一个「能力」的尾部控件：**就是一个普通开关**；状态未知时给**同尺寸占位**。
 *
 * ## ★ 为什么会有"未知"这一态（2026-09-30，用户报的闪烁）
 *
 * `UiState` 的初值是两个 `Off`，而 `Off` **是一个确定的答案**：磁盘上真实为 `On` 时，
 * 开关会先画成"关"、再跳到"开" —— 用户看到的就是「一瞬间从关闭变成打开」。
 * 这与 `.ai/ISSUES.md` #84「三种空」是同一族问题（同一个 SettingsViewModel 里
 * 已为普通布尔开关写过同样一段话）。
 *
 * ⇒ 修法与那边一致：**不认识就什么都不说**。占位**特意不可点**（而 `SettingsSwitch`
 * 的占位是可点的），因为两者的"点一下"代价不同：那个只是写一个布尔（幂等），
 * 这里的开关是 `toggle` —— 若真实值是 `On`，占位期的一下点击会**把已启用的锁关掉**，
 * 正是要避免的那个方向。2026-11-05 起整行也**不可点**，
 * 于是占位期这一下既不会误关、也不会启动流程；数据到达后开关自然可点。
 *
 * ⚠️ 门禁（2026-09-26 #121 的教训，别再犯）：`checked` 必须是 `when` 分派出来的
 * **常量**，不能写成 `capability is CapabilityState.On` —— 后者把多态状态压成二值，
 * 类型检查 / detekt / `when` 穷尽性**全都查不出**，只在真机上表现为
 * "点了没反应"。探针 `check_state_flattening.py` 就是守这一条的。
 *
 * 无障碍：[Switch] 自带 `Role.Switch` 语义，不需要额外 `semantics`。
 *
 * ⚠️ **触摸目标**（2026-10-30 勘误）：别再写"[Switch] 自带最小触摸尺寸"——它**没有**。
 * M3 `Switch` 的命中框就是它自己画出来的 52×32dp，用户按在它旁边 8dp 完全没反应
 * （同一症状在设置页的「保持不锁」上被真机复现过，见 `SettingsComponents` 的
 * `SWITCH_TOUCH_TARGET_MIN`）。这里与 `SettingsSwitch` 用同一个外壳 [SwitchWithTouchTarget]，
 * 占位分支也走同一个外壳 —— 三条分支（未知 / 开 / 关）热区必须一致，
 * 否则"数据到了之后突然变得好点了"本身就是一个 bug 级的不一致。
 */
@Composable
private fun CapabilityToggle(
    capability: QuickUnlockController.CapabilityState,
    loaded: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    if (!loaded) {
        // 同尺寸占位（尺寸见 SettingsComponents 的 SWITCH_VISUAL_*，与 SettingsSwitch 一致）
        // ⇒ 数据到达时既没有"假位置"、也不会整行跳动。
        // ★ 2026-10-30：外壳与真实开关共用（含 48dp 热区），否则占位期点击落点
        //   比加载后小一圈 —— 用户刚点上去时恰好是最容易"点了没反应"的那一瞬。
        SwitchWithTouchTarget {
            Box(modifier = Modifier.size(SWITCH_VISUAL_WIDTH, SWITCH_VISUAL_HEIGHT))
        }
        return
    }
    val checked = when (capability) {
        is QuickUnlockController.CapabilityState.On -> true
        QuickUnlockController.CapabilityState.Off -> false
    }
    SwitchWithTouchTarget {
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            enabled = enabled,
        )
    }
}

/** 向导里的说明句（约束 / 后果）。 */
@Composable
private fun ConfigureHint(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
    )
}

/**
 * 指纹行的副标题（**一行汇总**，不再逐库列行）。
 *
 * ⚠️ 顺序有意义：**设备不支持**优先于其它说明（反正点不了，先说原因）。
 */
@Composable
private fun biometricSummary(
    state: QuickUnlockController.UiState,
    canAuthenticate: Boolean,
    unavailableReason: BiometricUnavailableReason,
): String {
    if (!canAuthenticate) {
        return when (unavailableReason) {
            BiometricUnavailableReason.WeakOnly ->
                stringResource(R.string.quick_unlock_biometric_weak_only)
            BiometricUnavailableReason.SecurityUpdateRequired ->
                stringResource(R.string.quick_unlock_biometric_security_update)
            BiometricUnavailableReason.HardwareUnavailable ->
                stringResource(R.string.quick_unlock_biometric_hw_unavailable)
            BiometricUnavailableReason.NotEnrolled ->
                stringResource(R.string.quick_unlock_biometric_not_enrolled)
            BiometricUnavailableReason.NoHardware ->
                stringResource(R.string.quick_unlock_biometric_no_hardware)
            BiometricUnavailableReason.None,
            BiometricUnavailableReason.Unknown,
            -> stringResource(R.string.quick_unlock_option_biometric_unsupported)
        }
    }
    return when (state.biometric) {
        is QuickUnlockController.CapabilityState.On ->
            // ★ 批次 4（定稿 §6）：门锁开着但**信封已解不开**（用户重录过指纹）。
            //   此时谎报 `summary_on`（「已对 N 个库生效」）是 #93 那类假状态；
            //   而说成「已关闭」又会让用户以为得从头配一遍。真相是第三种：
            //   **开着、暂时用不了、下次过指纹时自动补写**。
            if (state.biometricRearmPending) {
                stringResource(R.string.quick_unlock_summary_rearm_pending)
            } else {
                coverageSummary(state, biometric = true)
            }
        QuickUnlockController.CapabilityState.Off ->
            stringResource(R.string.quick_unlock_option_biometric_summary)
    }
}

/**
 * PIN 行的副标题。
 *
 * ⚠️ 比指纹少一个分支：PIN 不依赖系统锁屏，所以没有"设备不支持"这一态。
 *
 * ⚠️ 熔断次数取自 [PIN_MAX_ATTEMPTS] 而不是写死在文案里：文案里的数字
 * 一旦与代码里的阈值分叉，用户就会被告知一个**不成立的承诺**
 * （"输错 5 次锁定"其实 3 次就锁了 —— 谎报状态那一族）。
 */
@Composable
private fun pinSummary(state: QuickUnlockController.UiState): String =
    when (state.pin) {
        is QuickUnlockController.CapabilityState.On ->
            coverageSummary(state, biometric = false)
        QuickUnlockController.CapabilityState.Off ->
            stringResource(
                R.string.quick_unlock_option_pin_summary,
                PIN_MIN_LENGTH,
                PIN_MAX_ATTEMPTS,
            )
    }

/**
 * 开关副标题里的「覆盖情况」（2026-11-10 用户反馈后改写）。
 *
 * ## 为什么不再一律写「已对 N 个库生效」
 *
 * 用户原话：「已对 x 个库生效的文案是否要移除，目前我的想法就是要对所有库都生效」。
 *
 * 范围早就固定成「全部库」（2026-09-30 拿掉了逐库勾选），所以 N 小于总数**不代表**
 * 有几个库被排除在外 —— 它只表示"那几个库还没被主密码解锁过一次"
 * （房间信封要在解锁时顺手封，见 `LocalUnlockEnrollment.enrollJustAuthenticated`）。
 * 而旧文案把这种**暂时状态**说成了**配置结果**，用户唯一能读到的是"我有库漏了"。
 *
 * ⇒ 分两句：
 * - 全覆盖 → [R.string.quick_unlock_summary_all]（确认他真正关心的事）
 * - 有缺口 → [R.string.quick_unlock_summary_partial]（**带分母**，缺口大小可判断）
 *
 * ⚠️ 分母用 `rows.size`（全部库）而不是"范围内可纳入的库"：用户数的是自己的库，
 * 不是我们的候选集。任何过滤都会让分母变小、缺口凭空消失。
 *
 * ⚠️ 2026-12-27「全库覆盖」：不再有每库的 `inScope` 勾选字段 —— 所有库都在范围内，
 * 这里直接数「门锁在 && 房间信封在」的库；未封房间的库就是「待首次解锁后自动纳入」。
 * 两处口径（本函数与 `assemble`）都以房间信封为真源，不会出现"开关说已启用 3 个、数字写着 5 个"。
 */
@Composable
private fun coverageSummary(state: QuickUnlockController.UiState, biometric: Boolean): String {
    val ready = readyCount(state, biometric)
    // 一个库都没有时不能说「已对所有密码库生效」（vacuous truth 也是一种谎）。
    // 这种情况开关本就该是关的，走不到这里；留着是为了让分支本身无懈可击。
    return if (state.rows.isNotEmpty() && ready >= state.rows.size) {
        stringResource(R.string.quick_unlock_summary_all)
    } else {
        stringResource(R.string.quick_unlock_summary_partial, ready, state.rows.size)
    }
}

/** [coverageSummary] 用的数字：**已生效**（门锁在 && 房间信封在）的库数。 */
private fun readyCount(state: QuickUnlockController.UiState, biometric: Boolean): Int =
    state.rows.count { row ->
        if (biometric) row.biometricReady else row.pinReady
    }

/**
 * 流程宿主：认证副作用 + 配置向导 + 四个步骤对话框。
 *
 * 与设置项分开：设置项是"拨开关"（内联在页面里），这里是"一次进行中的流程"
 * （输 PIN → 逐库问主密码 → 认证 → 结果），生命周期完全不同。
 *
 * ⚠️ 参数是**控制器本身**而不是某个 ViewModel：设置页与库列表页各持一个实例
 * （两者都要能发起登记），收 ViewModel 会让其中一个用不了。
 *
 * ⚠️ 2026-09-30 晚：**配置向导弹窗已删除**（用户反馈"弹出页面做的不好看、逻辑混乱"）。
 * 现在拨开关就是流程本身，这里也就不再需要 `canAuthenticate`（那本来是给向导里
 * "指纹"那一项做禁用判据的）。
 */
@Composable
internal fun QuickUnlockHost(controller: QuickUnlockController) {
    val activity = rememberFragmentActivity()
    val cipher by controller.pendingCipher.collectAsStateWithLifecycle()
    val dialog by controller.dialog.collectAsStateWithLifecycle()
    val enrollTitle = stringResource(R.string.quick_unlock_enroll_title)
    val cancelText = stringResource(R.string.action_cancel)

    // cipher 一到就弹认证。⚠️ 先 onPromptHandled 清掉待认证标记，避免重组时重复弹。
    LaunchedEffect(cipher) {
        val current = cipher ?: return@LaunchedEffect
        controller.onPromptHandled()
        val host = activity ?: return@LaunchedEffect
        BiometricPrompter(host).authenticate(
            cipher = current,
            title = enrollTitle,
            cancelText = cancelText,
            onSuccess = { authenticated -> controller.onAuthenticated(authenticated) },
            onError = { _, _, _ -> controller.onAuthenticationFailed() },
        )
    }

    when (val current = dialog) {
        QuickUnlockController.Dialog.Idle -> Unit
        QuickUnlockController.Dialog.Authenticating -> AuthenticatingDialog()
        is QuickUnlockController.Dialog.PinEntry -> PinEntryDialog(current, controller)
        is QuickUnlockController.Dialog.KdbxPassword -> KdbxPasswordDialog(current, controller)
        is QuickUnlockController.Dialog.Report -> ReportDialog(current, controller)
        QuickUnlockController.Dialog.PinChangeDone -> PinChangeDoneDialog(controller)
        QuickUnlockController.Dialog.PinForgotConfirm -> PinForgotConfirmDialog(controller)
    }
}

/**
 * 「修改 PIN 完成」的一次性确认。
 *
 * ⚠️ 为什么它值得占一个对话框：改完 PIN 之后，**开关、副标题、库列表全都没有可见变化**
 * （副标题本来就写"已启用 · 6 位"）。对话框一关等于什么都没说，用户只能猜
 * "到底换了吗、要不要重启才生效" —— 那正是 #161 的反面：设置页承诺过一件事却没兑现，
 * 比当初不承诺更伤信任。这里兑现一次。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinChangeDoneDialog(controller: QuickUnlockController) {
    VaultixAlertDialog(onDismissRequest = controller::dismiss) {
        DialogSurface {
            DialogHeader(title = stringResource(R.string.pin_change))
            DialogSectionTitle(
                title = stringResource(R.string.pin_change_done),
                // ★ 2026-11-06：结果页原先只有两行字，与前后那些"在做事"的弹窗
                //   长得一模一样，读不出「这件事已经完成了」。给一个静态成功图标
                //   （走 DialogSectionTitle 的 icon 槽，自动取 primary 色），不动效。
                icon = {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null)
                },
                // 「忘记不影响数据、用主密码解锁后可重设」：改 PIN 之后这句话依然成立，
                // 顺带把 #161 那条承诺的落点再点一遍（它现在是真的了）。
                hint = stringResource(R.string.pin_section_hint),
            )
            Spacer(Modifier.height(Spacing.sm))
            DialogActions {
                DialogCloseButton(controller::dismiss)
            }
        }
    }
}

/**
 * 「忘记 PIN？」的二次确认（B5 / #161）。
 *
 * ⚠️ 确认即清信封、**不验任何东西**：走到这里的用户恰恰证明不了自己是谁
 * （"忘记"的定义），而 PIN 从来不是根凭据（主密码才是）—— 验它只会把
 * 忘了的人永久挡在门外。清完无损数据：用主密码解锁（同时开着指纹则用指纹），
 * 再把「PIN」开关拨回 On 就是重设。
 *
 * ⚠️ 破坏性动作**排在最前 + danger 色**（同 [PinEntryDialog] 的「关闭 PIN 解锁」）：
 * 与主操作分开，用户在"想退出"与"想清除"之间不会误触。
 * 2026-11-06 起动作区是可换行的 FlowRow，放不下时它自己换到上一行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinForgotConfirmDialog(controller: QuickUnlockController) {
    VaultixAlertDialog(onDismissRequest = controller::dismiss) {
        DialogSurface {
            DialogHeader(title = stringResource(R.string.pin_forgot))
            DialogSectionTitle(title = stringResource(R.string.pin_forgot_body))
            Spacer(Modifier.height(Spacing.sm))
            DialogActions {
                DialogDangerButton(
                    text = stringResource(R.string.pin_forgot_confirm),
                    onClick = controller::onForgetPin,
                )
                DialogBackButton(controller::dismiss)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinEntryDialog(
    state: QuickUnlockController.Dialog.PinEntry,
    controller: QuickUnlockController,
) {
    // mode 是 enum（本来就是二值），直接比 == 不存在"压成二值"的问题
    // —— 那条纪律管的是 sealed 的多态状态（见 CapabilityToggle 的 KDoc）。
    val isChange = state.mode == QuickUnlockController.PinMode.Change
    val headerRes = when (state.mode) {
        QuickUnlockController.PinMode.Enroll -> R.string.pin_section_title
        QuickUnlockController.PinMode.Change -> R.string.pin_change
    }
    // ★ 2026-11-05：「修改 PIN」框里的「关闭 PIN 解锁」删的是门锁本身（不可逆），
    //   此前只靠左置防误触、没有任何确认；而同一个动作的另一个入口（忘记 PIN）
    //   却有完整的 [PinForgotConfirmDialog]。⇒ 两条入口补齐同一道闸门。
    var showDisableConfirm by remember { mutableStateOf(false) }
    if (showDisableConfirm) {
        VaultixAlertDialog(onDismissRequest = { showDisableConfirm = false }) {
            DialogSurface {
                DialogHeader(title = stringResource(R.string.pin_disable_confirm_title))
                DialogSectionTitle(title = stringResource(R.string.pin_disable_confirm_body))
                Spacer(Modifier.height(Spacing.sm))
                DialogActions {
                        DialogDangerButton(
                        text = stringResource(R.string.pin_disable),
                        onClick = {
                            showDisableConfirm = false
                            controller.disablePinFromChange()
                        },
                    )
                    DialogBackButton { showDisableConfirm = false }
                }
            }
        }
    }
    VaultixAlertDialog(onDismissRequest = controller::dismiss) {
        DialogSurface {
            DialogHeader(title = stringResource(headerRes))
            DialogSectionTitle(
                title = stringResource(R.string.pin_set_title, PIN_MIN_LENGTH),
                // 「忘记不影响数据、用主密码解锁后可重设」—— 修改模式下的 hint 依然是这句，
                // 它本来说的就是**重设**，这条承诺以前无处落地，现在落到这一行上。
                hint = stringResource(R.string.pin_section_hint),
            )
            // ⚠️ 2026-10-04 观感：三个输入框原先是**零间距**堆叠的 ——
            //   [DialogSurface] 的 Column 没有 `verticalArrangement`，[PinField] 也没带
            //   任何外边距 ⇒ 三个 `OutlinedTextField` 的描边直接贴合，
            //   看上去是"一个大框被横线切成三段"，而不是三个独立字段。
            //   ⇒ 12dp（[Spacing.md]）：与条目表单里"字段 ↔ 字段"那一档一致，
            //   全 App 表单从此只有一套字段间距。
            //
            // ★ 修改模式：第一个框是**验证当前 PIN**，不是装饰。
            //   不验就重包 = 把门锁拆下来换个别家的密码（#161 真正的病灶）。
            if (isChange) {
                PinField(
                    value = state.old,
                    labelRes = R.string.pin_field_current,
                    onValueChange = controller::onPinOldChange,
                )
                Spacer(Modifier.height(Spacing.md))
            }
            PinField(
                value = state.pin,
                labelRes = R.string.pin_field_new,
                onValueChange = controller::onPinChange,
            )
            Spacer(Modifier.height(Spacing.md))
            PinField(
                value = state.confirm,
                labelRes = R.string.pin_field_confirm,
                onValueChange = controller::onPinConfirmChange,
            )
            state.error?.let { DialogErrorText(it) }
            if (io.vaultix.domain.WeakPinChecker.isWeak(state.pin)) {
                Spacer(Modifier.height(Spacing.md))
                io.vaultix.vaultix.ui.common.WeakPinWarningCard(
                    pin = state.pin,
                    onResetPin = {
                        controller.onPinChange("")
                        controller.onPinConfirmChange("")
                    },
                    modifier = Modifier.padding(horizontal = Spacing.xl),
                )
            }
            Spacer(Modifier.height(Spacing.sm))
            DialogActions {
                // ⚠️ 破坏性动作与主操作**必须分开站位**（8.4「动作区两端对齐」）。
                //   2026-11-06：动作区已从 Row 改成可换行的 FlowRow —— 三按钮挤在
                //   单 Row 里会把主按钮裁成屏幕边一条竖条（真机截图）。`weight` 空隙
                //   随之去掉；「关闭 PIN 解锁」排在最前 + danger 色，换行时自成一行，
                //   仍与返回 / 继续分开，不误触。
                //   ⚠️ 2026-11-12 #282：FlowRow 自带 `spacedBy(Spacing.sm)`，里面手写的
                //      `Spacer(Modifier.width(Spacing.sm))` 是第二份间距 —— 不只把间隔翻倍，
                //      Spacer 还作为独立 item 参与换行，把「继续」挤得与「返回」错位。
                //      本文件 4 个 DialogActions 里的 5 处横向 Spacer 全部删掉，
                //      按钮间距只由 FlowRow 一处管（用户反馈「继续按钮和另外的按钮错位」）。
                if (isChange) {
                        DialogDangerButton(
                        text = stringResource(R.string.pin_disable),
                        onClick = { showDisableConfirm = true },
                    )
                }
                DialogBackButton(controller::dismiss)
                DialogPrimaryButton(
                    text = stringResource(
                        if (io.vaultix.domain.WeakPinChecker.isWeak(state.pin)) {
                            R.string.pin_weak_use_anyway
                        } else {
                            R.string.action_continue
                        },
                    ),
                    onClick = if (isChange) controller::submitChangePin else controller::submitPin,
                    enabled = !state.isSubmitting,
                )
            }
        }
    }
}

/**
 * 逐库问主密码。
 *
 * ⚠️ 「跳过」是必需的出口：用户可能确实不知道某个库的密码，
 * 不该被一个库卡死整批登记。跳过**不算失败**（结果页单列）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KdbxPasswordDialog(
    state: QuickUnlockController.Dialog.KdbxPassword,
    controller: QuickUnlockController,
) {
    VaultixAlertDialog(onDismissRequest = controller::dismiss) {
        DialogSurface {
            DialogHeader(title = state.vaultName)
            DialogSectionTitle(
                title = stringResource(R.string.quick_unlock_kdbx_password_title),
                hint = stringResource(R.string.quick_unlock_kdbx_password_hint, state.remaining),
            )
            OutlinedTextField(
                value = state.password,
                onValueChange = controller::onPasswordChange,
                label = {
                    // ⚠️ 2026-10-04 观感：与 [PinField] 同一规格（`bodyMedium`）。
                    //   两个弹窗都是"一个密码框+ 错误文案"，字段名却一大一小 ⇒ 观感廉价。
                    Text(
                        text = stringResource(R.string.quick_unlock_kdbx_password_label),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                // ⚠️ 2026-10-04：与 [PinField] 同一处缺失（`DialogSurface` 不给水平内边距），
                //   这个弹窗的输入框同样贴到了面板左右边缘 ⇒ 补同一档 [Spacing.xl]。
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl),
            )
            state.error?.let { DialogErrorText(it) }
            Spacer(Modifier.height(Spacing.sm))
            DialogActions {
                DialogSecondaryButton(
                    text = stringResource(R.string.quick_unlock_kdbx_skip),
                    onClick = controller::skipCurrentVault,
                )
                DialogPrimaryButton(
                    text = stringResource(R.string.action_continue),
                    onClick = controller::submitPassword,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatingDialog() {
    VaultixAlertDialog(onDismissRequest = {}) {
        DialogSurface {
            DialogHeader(title = stringResource(R.string.quick_unlock_enroll_title))
            DialogSectionTitle(
                title = stringResource(R.string.quick_unlock_authenticating),
                hint = stringResource(R.string.quick_unlock_authenticating_hint),
            )
            CircularProgressIndicator(
                modifier = Modifier.padding(start = Spacing.xl, top = Spacing.sm),
            )
            Spacer(Modifier.height(Spacing.sm))
        }
    }
}

/**
 * 结果页：**数量给结论、逐条给出路**（批次 3；定稿 §5.1）。
 *
 * - 「已纳入 N 个库」/「跳过 M 个」报**数字**（逐库列名对刚勾完 8 个库的用户是噪音）；
 * - 「未成功」**逐条列库名 + 原因** —— 失败必须可行动，只知道"有 2 个失败了"，
 *   用户唯一的出路就是全部重来一遍。
 *
 * ⚠️ 「跳过」不能并进失败：那是用户的选择，并进去会让他以为自己操作错了；
 * 也不能省略 —— 省了就是"假成功"。
 *
 * ⚠️ [QuickUnlockController.Dialog.Report.scopeOnly] / `lockOnly` 时两个数字都是 0，
 * 必须**另给一句话**说明"只更新了范围 / 只开了锁"；否则用户看到的是一个空结果页，
 * 读起来像"点坏了"。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReportDialog(
    state: QuickUnlockController.Dialog.Report,
    controller: QuickUnlockController,
) {
    VaultixAlertDialog(onDismissRequest = controller::dismiss) {
        DialogSurface {
            DialogHeader(title = stringResource(R.string.quick_unlock_report_title))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (state.scopeOnly) {
                    ConfigureHint(stringResource(R.string.quick_unlock_report_scope_only))
                }
                if (state.lockOnly) {
                    ConfigureHint(stringResource(R.string.quick_unlock_report_lock_only))
                }
                // 0 不显示：空段只会把"这次其实没动库"演成"纳入了 0 个"（噪音），
                // 那种情况已由上面的 scopeOnly / lockOnly 说明句接住。
                if (state.enrolledCount > 0) {
                    ReportCount(
                        stringResource(R.string.quick_unlock_report_enrolled, state.enrolledCount),
                    )
                }
                if (state.skippedCount > 0) {
                    ReportCount(
                        stringResource(R.string.quick_unlock_report_skipped, state.skippedCount),
                    )
                }
                // 2026-12-27：锁着的 Bitwarden 库不再进失败列表，单列「待首次解锁后自动纳入」。
                if (state.pendingCount > 0) {
                    ReportCount(
                        stringResource(R.string.quick_unlock_report_pending, state.pendingCount),
                    )
                }
                if (state.failed.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.quick_unlock_report_failed),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    state.failed.forEach { item ->
                        // 失败原因是 `QuickUnlockText`（可能是资源、也可能带参数），
                        // 统一走 `resolve()` —— 与 [DialogErrorText] 同一套解析，
                        // 别在这里再写一遍：两处解析一旦分叉，同一条原因会显示成两种话。
                        Text(
                            text = "${item.vaultName} · ${item.reason.resolve()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(Spacing.sm))
            }

            DialogActions {
                DialogBackButton(controller::dismiss)
            }
        }
    }
}

/** 结果页里的一句计数（「已纳入 N 个库」/「跳过 M 个」）。 */
@Composable
private fun ReportCount(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
    )
}

/** 数字输入框（PIN 用；掩码 + 数字键盘）。 */
@Composable
private fun PinField(value: String, labelRes: Int, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        // ⚠️ 2026-10-04 观感：显式降到 `bodyMedium`
        //   —— `OutlinedTextField` 的 label 默认走 M3 的 `bodyLarge`(16sp)，
        //   比「锁与安全」设置行副标题（`bodyMedium`）还大一号，
        //   ⇒ 一屏里字段名比它的说明文字更显眼，**层级倒挂**。
        //   不覆盖 color：M3 在聚焦/有值时会把它换成 primary / onSurfaceVariant，
        //   那是状态提示，必须保留。
        label = { Text(text = stringResource(labelRes), style = MaterialTheme.typography.bodyMedium) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        // ⚠️ 2026-10-04 用户反馈「点修改 PIN 时输入框顶到了弹窗边缘」。
        //   根因：[DialogSurface] 的 Column **只给了 `padding(vertical = …)`，没有水平 padding**
        //   —— 水平内边距是靠每个子元素**各自**带的（[DialogHeader] / [DialogSectionTitle] /
        //   [DialogActions] 都是 `start/end = Spacing.xl`）。
        //   而本函数原先是裸的 `fillMaxWidth()` ⇒ 输入框成了**唯一贴到面板左右边缘的元素**，
        //   与上方标题、下方按钮的内缘对不上，看起来就是"顶到边框了"。
        //   ⇒ 显式补上同一档 `Spacing.xl`，四类子元素的内缘从此对齐。
        //   ⚠️ 不要改成 `DialogSurface` 统一给水平 padding：那是 25 处弹窗的共用外壳，
        //   各调用点现有的内边距值并不统一（有的用 xl、有的用 lg），改外壳要重调全部调用点。
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl),
    )
}

@Composable
private fun DialogErrorText(message: QuickUnlockText) {
    Text(
        text = message.resolve(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        // ⚠️ 2026-10-04 观感：原先是 `Spacing.xs`(4dp)。
        //   错误文案是**紧跟在出错的那个输入框下面**的，4dp 贴得太近，
        //   看起来像输入框的一部分（描边外的"第四个框"）。
        //   提到 [Spacing.sm](8dp) 后：上边 8dp（脱离字段）、下边由调用方的
        //   [Spacing.sm] 收口⇒ 字段与错误文案合成一"组"，与下一个字段再分开。
        modifier = Modifier.padding(top = Spacing.sm),
    )
}

/**
 * 把 [QuickUnlockText] 解析成**可上屏的一句话**。
 *
 * ⚠️ 为什么必须走同一个入口：改前「我们自己写的」和「来源层翻译好的」都是裸 `String`，
 * 谁也分不清该不该翻译。统一在这里判一次，界面上不会出现「该翻译的没翻译」或
 * 「已翻译的又被套成资源」这两种反向 bug。
 *
 * ⚠️ 不用 `stringResource(id, *args)` 一把梭：无参时 Kotlin 传空数组，
 * 而带 `%` 的字面量（如「100% 安全」）经 `String.format` 会被当成格式符 ——
 * 无参分支必须走不带格式化的重载。
 */
@Composable
internal fun QuickUnlockText.resolve(): String = when (this) {
    is QuickUnlockText.Res ->
        if (args.isEmpty()) stringResource(id) else stringResource(id, *args.toTypedArray())
    is QuickUnlockText.Detail -> message
}
