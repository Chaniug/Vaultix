/*
 * Vaultix — app:ui:items
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.items

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.vaultix.vaultix.ui.common.VaultCardInfo
import io.vaultix.vaultix.ui.glass.HonorGlassDropdownPopup
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * 荣耀原生琉璃 ⋮ 菜单内容（2026-12-30 从 ItemsScreen 拆出，守 TooManyFunctions ≤60 门禁）：
 * 渲染在 [HonorGlassDropdownPopup] 独立窗口的玻璃容器上层，外层已提供半透明主题底色遮罩与
 * `Surface(contentColor = onSurface)`，不叠 `GlassMenuGroup` 白团；点击任一项先关窗再执行。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HonorMoreMenuPopup(
    onDismiss: () -> Unit,
    vaultCard: VaultCardInfo?,
    onSwitchVault: (() -> Unit)?,
    onOpenTotp: (() -> Unit)?,
    onOpenTrash: () -> Unit,
    onOpenFolders: () -> Unit,
    onRetrySync: () -> Unit,
    onLock: () -> Unit,
    onOpenConflict: () -> Unit,
) {
    HonorGlassDropdownPopup(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.sm),
        ) {
            if (vaultCard != null) {
                MenuVaultHeader(
                    card = vaultCard,
                    onSyncAction = {
                        onDismiss()
                        onRetrySync()
                    },
                    onConflictAction = onOpenConflict,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = Spacing.xs),
                    thickness = GROUP_BORDER_WIDTH,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }
            MenuNavItems(
                onOpenTotp = onOpenTotp,
                onOpenTrash = onOpenTrash,
                onOpenFolders = onOpenFolders,
                close = onDismiss,
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = Spacing.sm),
                thickness = GROUP_BORDER_WIDTH,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            MenuActionBar(
                onSync = {
                    onDismiss()
                    onRetrySync()
                },
                onSwitchVault = onSwitchVault?.let { switch ->
                    { onDismiss(); switch() }
                },
                onLock = {
                    onDismiss()
                    onLock()
                },
                glass = false,
            )
        }
    }
}
