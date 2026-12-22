/*
 * Vaultix — app:test · settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.domain.ExportFormat
import io.vaultix.domain.VaultExportRepository
import io.vaultix.vaultix.session.ActiveVaultStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * 导出形态选择（2026-12-23 A1 兼容模式 / A2 明文 JSON）的 ViewModel 契约。
 *
 * 钉三件事：
 * 1. 默认形态仍是加密（升级后老用户行为不变）；
 * 2. 明文形态**不需要**文件密码（canExport 直接放行），且切到明文会清空已输入的两份密码；
 * 3. 导出调用携带当前选中的 [ExportFormat]，文件名带形态后缀以便用户分辨。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImportExportViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(output: String = "{}"): Pair<ImportExportViewModel, VaultExportRepository> {
        val repository = mockk<VaultExportRepository>()
        coEvery { repository.export(any(), any(), any()) } returns output
        val active = mockk<ActiveVaultStore>()
        every { active.current() } returns "vault-1"
        return ImportExportViewModel(repository, active) to repository
    }

    @Test
    fun `默认形态是加密 且需要密码`() {
        val (vm, _) = viewModel()
        assertThat(vm.state.value.exportFormat).isEqualTo(ExportFormat.ENCRYPTED)
        assertThat(vm.state.value.exportFormat.needsPassword).isTrue()
        assertThat(vm.state.value.canExport).isFalse()
    }

    @Test
    fun `明文形态不需要密码即可导出 并调用 PLAIN_JSON`() = runTest {
        val (vm, repository) = viewModel(output = "{\"encrypted\":false}")
        vm.onExportFormatChange(ExportFormat.PLAIN_JSON)
        assertThat(vm.state.value.canExport).isTrue()

        val events = mutableListOf<ImportExportViewModel.Event>()
        val job = launch { vm.events.collect { events += it } }
        vm.export()
        kotlinx.coroutines.delay(50)
        job.cancel()

        coVerify(exactly = 1) {
            repository.export("vault-1", "", ExportFormat.PLAIN_JSON)
        }
        val saved = events.filterIsInstance<ImportExportViewModel.Event.SaveExportFile>().single()
        assertThat(saved.fileName).contains("-plain")
        assertThat(saved.content).isEqualTo("{\"encrypted\":false}")
    }

    @Test
    fun `兼容模式导出走 BITWARDEN_COMPATIBLE 且文件名带 compat 后缀`() = runTest {
        val (vm, repository) = viewModel()
        vm.onExportFormatChange(ExportFormat.BITWARDEN_COMPATIBLE)
        vm.onExportPasswordChange("pw-123456")
        vm.onExportPasswordConfirmChange("pw-123456")
        assertThat(vm.state.value.canExport).isTrue()

        val events = mutableListOf<ImportExportViewModel.Event>()
        val job = launch { vm.events.collect { events += it } }
        vm.export()
        kotlinx.coroutines.delay(50)
        job.cancel()

        coVerify(exactly = 1) {
            repository.export("vault-1", "pw-123456", ExportFormat.BITWARDEN_COMPATIBLE)
        }
        val saved = events.filterIsInstance<ImportExportViewModel.Event.SaveExportFile>().single()
        assertThat(saved.fileName).contains("-bitwarden-compat")
    }

    @Test
    fun `切到明文清空已输入密码 切回加密需重输`() {
        val (vm, _) = viewModel()
        vm.onExportPasswordChange("pw-123456")
        vm.onExportPasswordConfirmChange("pw-123456")
        vm.onExportFormatChange(ExportFormat.PLAIN_JSON)

        assertThat(vm.state.value.exportPassword).isEmpty()
        assertThat(vm.state.value.exportPasswordConfirm).isEmpty()

        vm.onExportFormatChange(ExportFormat.ENCRYPTED)
        assertThat(vm.state.value.canExport).isFalse()
    }
}
