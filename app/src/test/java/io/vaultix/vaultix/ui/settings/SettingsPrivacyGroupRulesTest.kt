/*
 * Vaultix — app:test · ui:settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.settings

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置页信息架构第七轮（2026-12-23，用户拍板）：
 * **「防截屏」「备注默认遮罩」「剪贴板自动清除」三行下沉进「锁与安全」页的「隐私」组**。
 *
 * 为什么钉成静态断言：这是**布局归属**的约定，不是编译期能发现的 ——
 * 日后有人把三行之一挪回首页（或只在首页留一份重复行），编译、单测、detekt 都不会报，
 * 只有真机上才看得出"同一开关出现两次 / 归属又乱了"。这里直接读两份源码钉死：
 *
 * 1. 首页「密码库与安全」组**不再**直接画这三个开关（只留入口行）；
 * 2. 「锁与安全」页（`UnlockMethodScreen`）同时持有三行，且挂在 `group_privacy` 组下；
 * 3. 剪贴板对话框的宿主与 `setClipboardClearMs` 接线跟着行一起搬（不能只搬行、忘搬弹窗）。
 */
class SettingsPrivacyGroupRulesTest {

    private val repoRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")

    private fun source(name: String): String =
        File(repoRoot, "java/io/vaultix/vaultix/ui/settings/$name").readText()

    @Test
    fun `首页不再直接持有隐私三行与剪贴板弹窗`() {
        val home = source("SettingsScreen.kt")
        assertTrue(
            "首页不应再有防截屏开关行（已下沉锁与安全页）",
            !home.contains("R.string.setting_screen_security") &&
                !home.contains("viewModel::setScreenSecurity"),
        )
        assertTrue(
            "首页不应再有剪贴板自动清除行/对话框",
            !home.contains("R.string.setting_clipboard_clear") &&
                !home.contains("ClipboardClearDialog"),
        )
        assertTrue(
            "首页不应再有备注默认遮罩行（NoteMaskRow 已随隐私组搬走）",
            !home.contains("NoteMaskRow"),
        )
    }

    @Test
    fun `锁与安全页的隐私组持有三行且接线完整`() {
        val lock = source("UnlockMethodScreen.kt")
        assertTrue(
            "隐私组必须有分组标题（group_privacy）",
            lock.contains("SettingsGroupTitle(stringResource(R.string.group_privacy))"),
        )
        assertTrue(
            "防截屏行必须在锁与安全页，且开关接到 viewModel::setScreenSecurity",
            lock.contains("R.string.setting_screen_security") &&
                lock.contains("onCheckedChange = viewModel::setScreenSecurity"),
        )
        assertTrue(
            "备注默认遮罩行必须在锁与安全页且走专用写口",
            lock.contains("NoteMaskRow(viewModel = viewModel)") &&
                lock.contains("onCheckedChange = viewModel::setMaskNotes"),
        )
        // 2026-12-28 用户拍板「按推荐全做」：剪贴板时长改为本组卡内就地展开胶囊，去 AlertDialog；
        // 测试守护的不变量不变（仍在锁与安全页隐私组、仍写 setClipboardClearMs），仅把载体从弹窗更新为内嵌胶囊。
        assertTrue(
            "剪贴板自动清除行必须在锁与安全页，且点击就地展开档位",
            lock.contains("R.string.setting_clipboard_clear") &&
                lock.contains("onClick = { clipExpanded = !clipExpanded }"),
        )
        assertTrue(
            "剪贴板时长胶囊组及其写口必须在锁与安全页",
            lock.contains("SettingsViewModel.CLIPBOARD_PRESETS_MS") &&
                lock.contains("viewModel.setClipboardClearMs(ms)") &&
                !lock.contains("ClipboardClearDialog("),
        )
    }
}
