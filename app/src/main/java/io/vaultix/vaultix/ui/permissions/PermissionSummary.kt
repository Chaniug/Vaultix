package io.vaultix.vaultix.ui.permissions

/**
 * 权限摘要卡的计数口径（2026-12-28 摘要卡改造）。
 *
 * 与既有单测铁律完全一致：**待办只数 Denied，不数 Unavailable**；
 * 同时分母（本机可用权限数 = total - unsupported）也不把硬件不支持的项算进去，
 * 否则无相机设备永远显示「3 / 4」让人误以为还欠一项。
 */
internal data class PermissionSummary(
    val ready: Int,
    val pending: Int,
    val unsupported: Int,
    val actionableTotal: Int,
)

internal fun summarizePermissions(states: List<PermissionState>): PermissionSummary {
    val pending = states.count { it == PermissionState.Denied }
    val unsupported = states.count { it == PermissionState.Unavailable }
    val ready = states.count { it == PermissionState.Granted }
    return PermissionSummary(
        ready = ready,
        pending = pending,
        unsupported = unsupported,
        actionableTotal = states.size - unsupported,
    )
}

/** 拒绝态的统一动作：能就地弹系统授权框的申请权限，否则跳对应系统设置页。 */
internal fun runDeniedPermissionAction(
    entry: PermissionEntry,
    onRequest: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val permission = entry.runtimePermission
    if (permission != null) {
        onRequest(permission)
    } else {
        onOpenSettings()
    }
}
