/*
 * Vaultix — app:ui:shell
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * 主界面壳层 ViewModel：**只做依赖桥接**——把进程级单例 [ActiveVaultStore]
 * 暴露给 Compose 层（Compose 无法直接注入非 ViewModel 的 Hilt 绑定），
 * 业务状态一律由各 Tab 自己的 ViewModel 持有。
 */
package io.vaultix.vaultix.ui.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.VaultRepository
import io.vaultix.vaultix.session.ActiveVaultStore
import io.vaultix.vaultix.util.VaultixClipboard
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainShellViewModel @Inject constructor(
    val activeVaultStore: ActiveVaultStore,
    vaultRepository: VaultRepository,
    private val clipboard: VaultixClipboard,
    private val preferences: VaultixPreferences,
) : ViewModel() {

    /**
     * 库总数 —— 决定「切换密码库」入口是否出现（>1 才显示）。
     *
     * issue #96 的教训：入口挂在不可达路由后面等于没做；反过来，给单库用户
     * 显示一个「切换密码库」也是噪音。数量是这里唯一需要的信号，不暴露库内容。
     */
    val vaultCount: StateFlow<Int> = vaultRepository.observeVaults()
        .map { it.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0,
        )

    /**
     * 独立密码生成器的「使用」动作：复制走安全剪贴板，保留用户设定的自动清除。
     *
     * ⚠️ 不在 Composable 里裸用 `ClipboardManager`：那条路径拿不到 `clipboardClearMs`，
     * 也无法给敏感条目打 `IS_SENSITIVE` 标记。`8.13` 白名单的 Copy Button 语义落点。
     */
    fun copyGeneratedPassword(text: String) {
        viewModelScope.launch {
            clipboard.copy(
                text = text,
                sensitive = true,
                autoClearMs = preferences.clipboardClearMs.first(),
            )
        }
    }
}
