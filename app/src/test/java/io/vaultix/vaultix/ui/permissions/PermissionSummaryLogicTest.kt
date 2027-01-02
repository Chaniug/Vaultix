/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.permissions

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 权限摘要卡计数口径的单测（2027-01-02 加入 optional 权限口径）。
 *
 * 铁律：**待办只数必选项的 Denied**，Unavailable 不进待办也不进分母；
 * `optional = true` 的项（壁纸直读取色这类只服务主动开启功能的权限）即便 Denied
 * 也不进待办 —— 否则没用动态取色的用户永远看到「有 1 项待允许」。
 */
class PermissionSummaryLogicTest {

    private fun entry(state: PermissionState, optional: Boolean = false) = PermissionEntry(
        id = "test",
        titleRes = 1,
        purposeRes = 2,
        state = state,
        optional = optional,
    )

    @Test
    fun `全部已允许时就绪等于可用总数且无待办`() {
        val s = summarizePermissions(
            listOf(entry(PermissionState.Granted), entry(PermissionState.Granted)),
        )
        assertEquals(2, s.ready)
        assertEquals(0, s.pending)
        assertEquals(0, s.unsupported)
        assertEquals(2, s.actionableTotal)
    }

    @Test
    fun `Unavailable 不计入待办也不计入分母`() {
        val s = summarizePermissions(
            listOf(
                entry(PermissionState.Denied),
                entry(PermissionState.Granted),
                entry(PermissionState.Unavailable),
                entry(PermissionState.Unavailable),
            ),
        )
        assertEquals(1, s.pending)
        assertEquals(2, s.unsupported)
        assertEquals(1, s.ready)
        assertEquals(2, s.actionableTotal)
    }

    @Test
    fun `可选权限被拒不进待办但计入分母`() {
        // 用户没开动态取色 ⇒ 壁纸直读取色 Denied 也**不该**显示「有 1 项待允许」；
        // 但它仍是本机可用权限，分母（ready + pending）要算上，条形图才不虚。
        val s = summarizePermissions(
            listOf(
                entry(PermissionState.Granted),
                entry(PermissionState.Denied, optional = true),
            ),
        )
        assertEquals(1, s.ready)
        assertEquals(0, s.pending)
        assertEquals(0, s.unsupported)
        assertEquals(2, s.actionableTotal)
    }

    @Test
    fun `有运行时权限走授权申请 没有则走系统页`() {
        val withRuntime = PermissionEntry(
            id = PermissionIds.CAMERA,
            titleRes = 1,
            purposeRes = 2,
            state = PermissionState.Denied,
            runtimePermission = "android.permission.CAMERA",
        )
        val noRuntime = withRuntime.copy(id = PermissionIds.BIOMETRICS, runtimePermission = null)
        var requested: String? = null
        var openedSettings = false
        runDeniedPermissionAction(
            withRuntime,
            onRequest = { requested = it },
            onOpenSettings = { openedSettings = true },
        )
        assertEquals("android.permission.CAMERA", requested)
        assertEquals(false, openedSettings)

        requested = null
        runDeniedPermissionAction(
            noRuntime,
            onRequest = { requested = it },
            onOpenSettings = { openedSettings = true },
        )
        assertEquals(null, requested)
        assertEquals(true, openedSettings)
    }
}
