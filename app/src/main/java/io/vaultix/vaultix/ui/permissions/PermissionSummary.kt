package io.vaultix.vaultix.ui.permissions

/**
 * 权限摘要卡的计数口径（2026-12-28 摘要卡改造；2027-01-02 支持 optional 权限）。
 *
 * 与既有单测铁律完全一致：**待办只数 Denied，不数 Unavailable**；
 * 同时分母（本机可用权限数 = total - unsupported）也不把硬件不支持的项算进去，
 * 否则无相机设备永远显示「3 / 4」让人误以为还欠一项。
 * 2027-01-02 起改为按 [PermissionEntry] 计数：`optional = true` 的项（壁纸直读取色这类
 * 只服务主动开启功能的权限）即便 `Denied` 也**不进待办** —— 否则没用动态取色的用户
 * 会永远看到「有 1 项待允许」，页面永远到不了「一切就绪」。
 */
internal data class PermissionSummary(
    val ready: Int,
    val pending: Int,
    val unsupported: Int,
    val actionableTotal: Int,
)

internal fun summarizePermissions(entries: List<PermissionEntry>): PermissionSummary {
    val pending = entries.count { !it.optional && it.state == PermissionState.Denied }
    val unsupported = entries.count { it.state == PermissionState.Unavailable }
    val ready = entries.count { it.state == PermissionState.Granted }
    return PermissionSummary(
        ready = ready,
        pending = pending,
        unsupported = unsupported,
        actionableTotal = entries.size - unsupported,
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
