/*
 * Vaultix — app:test · ui:detail
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.detail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.FolderRepository
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.OrganizationRepository
import io.vaultix.domain.VaultRepository
import io.vaultix.vaultix.util.SensitiveCache
import io.vaultix.vaultix.util.VaultixClipboard
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 详情页「备注默认遮罩」的行为与静态钉（A5，2026-12-23，Keepass2Android #3383 借鉴）。
 *
 * ## 钉死的是什么
 *
 * 1. **首帧初值必须遮住**：`maskNotes` 初值 `true`。偏好还没读出来（首帧 / 流为空）时
 *    若默认 `false`，备注会先**闪一下明文**再被遮住 —— 和防截屏是同一类时序泄露。
 * 2. **偏好 `false` 要真的解开**：否则设置里的开关形同虚设（"关了还是遮着"）。
 * 3. **临时查看只属于本次**：详情页的眼睛按钮复位的状态必须是 `rememberSaveable`，
 *    且详情页不调用 `setMaskNotes` —— 点一次眼睛不能永久改全局偏好。
 * 4. **遮罩复用 `passwordMask()`**：圆点数不随备注长度变化，避免长度侧信道。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ItemDetailNotesMaskTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `偏好未读出前首帧必须遮罩`() = runTest {
        // 偏好流为空（永不发射）⇒ 停在初值
        val viewModel = detailViewModel(maskNotesFlow = emptyFlow())

        assertThat(viewModel.state.value.maskNotes).isTrue()
        // 防凑巧：UiState 的默认值本身也必须是 true
        assertThat(ItemDetailViewModel.UiState().maskNotes).isTrue()
    }

    @Test
    fun `偏好关闭遮罩后详情页默认展开备注`() = runTest {
        val viewModel = detailViewModel(maskNotesFlow = flowOf(false))

        assertThat(viewModel.state.value.maskNotes).isFalse()
    }

    @Test
    fun `偏好打开遮罩时详情页保持遮住`() = runTest {
        val viewModel = detailViewModel(maskNotesFlow = flowOf(true))

        assertThat(viewModel.state.value.maskNotes).isTrue()
    }

    @Test
    fun `偏好变更会实时反映到详情页状态`() = runTest {
        val prefsFlow = MutableStateFlow(true)
        val viewModel = detailViewModel(maskNotesFlow = prefsFlow)
        assertThat(viewModel.state.value.maskNotes).isTrue()

        prefsFlow.value = false
        assertThat(viewModel.state.value.maskNotes).isFalse()
        prefsFlow.value = true
        assertThat(viewModel.state.value.maskNotes).isTrue()
    }

    @Test
    fun `详情页临时查看不复用全局偏好写口`() {
        val src = File(detailDir(), "ItemDetailScreen.kt").readText()
        assertTrue(
            "详情页不应调用 setMaskNotes（眼睛只做本次临时查看）",
            !src.contains("setMaskNotes"),
        )
        assertTrue(
            "临时查看状态必须是 rememberSaveable<Boolean?>(null)（离开详情页即复位）",
            src.contains("var notesRevealed by rememberSaveable { mutableStateOf<Boolean?>(null) }"),
        )
        assertTrue(
            "备注遮罩必须复用与密码同款的 passwordMask()（圆点数不随备注长度变化）",
            src.contains("text = if (visible) notes else passwordMask()"),
        )
    }

    @Test
    fun `设置页备注遮罩开关走专用写口与三态开关`() {
        // ★ 2026-12-23 第七轮：备注遮罩行随隐私组下沉进「锁与安全」页（UnlockMethodScreen）。
        val src = File(settingsDir(), "UnlockMethodScreen.kt").readText()
        assertTrue(
            "设置页必须把开关接到 viewModel::setMaskNotes（否则拨了没反应）",
            src.contains("onCheckedChange = viewModel::setMaskNotes"),
        )
        assertTrue(
            "备注遮罩开关必须走 SettingsSwitch 的三态契约（value = maskNotes: Boolean?）",
            src.contains("value = maskNotes"),
        )
    }

    // ────────────────────────────── 夹具 ──────────────────────────────

    private fun detailViewModel(maskNotesFlow: Flow<Boolean>): ItemDetailViewModel {
        val itemRepository = mockk<ItemRepository>(relaxed = true)
        every { itemRepository.observeItem(VAULT_ID, ITEM_ID) } returns flowOf(null)
        val vaultRepository = mockk<VaultRepository>(relaxed = true)
        every { vaultRepository.observeVaults() } returns flowOf(emptyList())
        val prefs = mockk<VaultixPreferences>(relaxed = true)
        every { prefs.clipboardClearMs } returns flowOf(DEFAULT_CLEAR_MS)
        every { prefs.maskNotes } returns maskNotesFlow
        val clipboard = mockk<VaultixClipboard>(relaxed = true)
        val folderRepository = mockk<FolderRepository>(relaxed = true)
        every { folderRepository.observeFolders(VAULT_ID) } returns flowOf(emptyList())
        val organizationRepository = mockk<OrganizationRepository>(relaxed = true)
        every { organizationRepository.observeOrganizations(VAULT_ID) } returns flowOf(emptyList())
        val sensitiveCache = mockk<SensitiveCache>(relaxed = true)
        val context = mockk<Context>(relaxed = true)

        return ItemDetailViewModel(
            savedStateHandle = SavedStateHandle(
                mapOf(
                    ItemDetailViewModel.ARG_VAULT_ID to VAULT_ID,
                    ItemDetailViewModel.ARG_ITEM_ID to ITEM_ID,
                ),
            ),
            itemRepository = itemRepository,
            vaultRepository = vaultRepository,
            prefs = prefs,
            clipboard = clipboard,
            folderRepository = folderRepository,
            organizationRepository = organizationRepository,
            sensitiveCache = sensitiveCache,
            appContext = context,
        )
    }

    private fun detailDir(): File {
        val root = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
        return File(root, "java/io/vaultix/vaultix/ui/detail")
    }

    private fun settingsDir(): File {
        val root = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
        return File(root, "java/io/vaultix/vaultix/ui/settings")
    }

    private companion object {
        const val VAULT_ID = "vault-1"
        const val ITEM_ID = "item-1"
        const val DEFAULT_CLEAR_MS = 30_000L
    }
}
