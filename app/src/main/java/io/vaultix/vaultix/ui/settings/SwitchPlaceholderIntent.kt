package io.vaultix.vaultix.ui.settings

/**
 * 开关偏好尚未读出（`value == null`）期间的点击意图收敛（2026-12-30 方案 B 拍板）。
 *
 * ## 为什么取代「占位点击固定传 `true`」
 *
 * 旧实现（2026-09-26 定稿）为了避免「在不知道当前值时瞎猜取反」，把占位点击硬编码为 `true`。
 * 它的代价是：当真实值本来就是「开」、用户点一下想关时，传进去的还是 `true`——开关看起来没反应。
 *
 * 本函数**从不提前猜当前值**，而是把占位期点击按**奇偶次数**累计为「反转意图」：
 * 等真实值 [value] 真正到达（此刻已知当前状态，不存在猜测）后，只有奇数次点击才产生一次 `!value`：
 * - 没点过 / 点了偶数次（反悔收回）→ 返回 `null`，一次写库都不发；
 * - 点了奇数次 → 返回 `!value`（真实值的精确反面）；
 * - 若真实值尚未到达 → 永远返回 `null`（绝不写未读状态）；
 * - 若页面在值到达前销毁 → 由调用方的 `LaunchedEffect` 随组合取消，绝不会在后台偷改设置。
 *
 * @param clickCount 当前 `null` 窗口内累计的点击次数（非负）。
 * @param value 当前已读到的真实开关值；`null` 表示偏好仍在读取中。
 * @return 应当写回的目标布尔值；返回 `null` 表示本次**不写库**。
 */
internal fun placeholderToggleTarget(clickCount: Int, value: Boolean?): Boolean? {
    if (value == null || clickCount <= 0 || clickCount % 2 == 0) return null
    return !value
}
