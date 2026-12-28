package io.vaultix.vaultix.ui.permissions

import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionSummaryLogicTest {

    @Test
    fun `全部已允许时就绪等于可用总数且无待办`() {
        val s = summarizePermissions(listOf(PermissionState.Granted, PermissionState.Granted))
        assertEquals(2, s.ready)
        assertEquals(0, s.pending)
        assertEquals(0, s.unsupported)
        assertEquals(2, s.actionableTotal)
    }

    @Test
    fun `Unavailable 不计入待办也不计入分母`() {
        val s = summarizePermissions(
            listOf(
                PermissionState.Denied,
                PermissionState.Granted,
                PermissionState.Unavailable,
                PermissionState.Unavailable,
            ),
        )
        assertEquals(1, s.pending)
        assertEquals(2, s.unsupported)
        assertEquals(1, s.ready)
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
