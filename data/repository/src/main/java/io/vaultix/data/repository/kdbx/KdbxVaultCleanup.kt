/*
 * Vaultix — data:repository
 * Copyright (C) 2026-2027 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the
 * terms of the GNU General Public License as published by the Free Software Foundation,
 * either version 3 of the License.
 */
package io.vaultix.data.repository.kdbx

import android.content.Context
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 移除 / 忘记一个库时的 KDBX 收尾清理（2027-01-01 排查方案 F3/F4）。
 *
 * ## 为什么单成一类而不是塞进 [io.vaultix.data.repository.VaultRepositoryImpl]
 *
 * 1. 仓储的函数数已经贴着 detekt `TooManyFunctions` 上限（40），不能再加方法；
 * 2. 只有「移除」这一件事需要协调器 + 上传器两处 per-vault 表，写在一个明确名字的类里，
 *    以后新增表也只改这里，不会散回仓储。
 *
 * ## 清什么
 *
 * - [KdbxCloudSyncCoordinator.forgetVault]：密文基线快照（`KdbxBaseSnapshotStore`）与
 *   协调器进程内的 `freshnessHolders` / `safSources` / `remoteSources`；
 * - [KdbxAutoUploader.forgetVault]：自动上传器的 per-vault `Mutex` 表。
 *
 * 幂等：库已经删掉、表里本来就没有该键时全部是无害的空操作。
 */
@Singleton
class KdbxVaultCleanup @Inject constructor(
    private val coordinator: KdbxCloudSyncCoordinator,
    private val autoUploader: KdbxAutoUploader,
) {
    /** 清掉该库的全部 KDBX 同步收尾状态（sync 协程里调用，安全）。 */
    suspend fun forgetVault(vaultId: String) {
        coordinator.forgetVault(vaultId)
        autoUploader.forgetVault(vaultId)
    }
}

/**
 * 释放某个库占用的 SAF 持久 URI 授权（2027-01-01 排查方案 F2）。
 *
 * ## 为什么要释放
 *
 * 添加 KDBX 库与 keyfile 时会 `takePersistableUriPermission` 拿持久读权限；Android 对单应用
 * 的 persisted URI grant 有上限（128 个）。只拿不放，反复「移除 → 重选文件」会触顶，
 * 之后新授权失败 —— 表现为「今天能解锁、重启后读不到文件」。
 *
 * ## 为什么先查 `persistedUriPermissions` 再放
 *
 * `releasePersistableUriPermission` 需要传**当前持有的模式**（只读了却传 WRITE 会抛）；
 * 直接现查权限对象、按它的 read/write 位拼 mode，既不会抛，也绝不会放到别的库的授权。
 * 只有 `content://` 才可能是 SAF 授权；云盘 origin（`webdav:` / `onedrive:`）与普通文件跳过。
 */
@Singleton
class KdbxUriPermissionReleaser @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** 释放 [origin] 与 [keyFileUri] 中属于 SAF 的那部分持久授权（异常全部吞掉，不影响删库）。 */
    fun release(origin: String?, keyFileUri: String?) {
        listOfNotNull(origin, keyFileUri).forEach { raw ->
            if (raw.startsWith(SAF_SCHEME)) {
                runCatching { releaseOne(raw) }
            }
        }
    }

    private fun releaseOne(raw: String) {
        val uri = Uri.parse(raw)
        val held = context.contentResolver.persistedUriPermissions
            .firstOrNull { it.uri == uri } ?: return
        var mode = 0
        if (held.isReadPermission) mode = mode or Intent.FLAG_GRANT_READ_URI_PERMISSION
        if (held.isWritePermission) mode = mode or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        if (mode != 0) {
            context.contentResolver.releasePersistableUriPermission(uri, mode)
        }
    }

    private companion object {
        const val SAF_SCHEME = "content://"
    }
}
