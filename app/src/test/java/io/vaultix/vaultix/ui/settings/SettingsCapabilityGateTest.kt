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
 * 设置页「能力不可用时的开关行为」防退化测试（2026-12-02）。
 *
 * 为什么静态扫描：这两类问题编译过、运行不崩，但用户看到的是「开关能拨却没效果」
 * 或「首帧假装已开启」。detekt 与纯函数单测都抓不到形状漂移，只能钉源码。
 *
 * 真源：`SettingsSwitch` 的 KDoc（行 enabled 管不到 trailing 槽）、#84 三态契约。
 */
class SettingsCapabilityGateTest {

    private val repoRoot: File = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val screen: String = listOf("SettingsScreen.kt", "AppearanceScreen.kt")
        .joinToString(separator = "\n") { name ->
            stripComments(
                File(repoRoot, "java/io/vaultix/vaultix/ui/settings/$name").readText(),
            )
        }

    @Test
    fun `液态玻璃不支持时整行与开关都要禁用`() {
        val count = Regex("enabled = blurSupported").findAll(screen).count()
        assertTrue(
            "液态玻璃行与行内开关必须各自传 enabled = blurSupported（缺一个就会静默降级：写了偏好却无模糊）。实际 $count 处",
            count >= 2,
        )
    }

    @Test
    fun `偏好未读出时不许冒充已开启`() {
        assertTrue(
            "液态玻璃副标题必须在 null 时返回 null（#84 三态契约），否则首帧显示「已开启」是假答案",
            screen.contains("liquidGlassDock == null -> null"),
        )
        // ⚠️ 必须显式 `== true`：liquidGlassDock 是 collectAsStateWithLifecycle() 委托属性，
        // Kotlin 不会因前面的 null 判断就把它智能转换为非空（CI 编译实证，run 46693879425）。
        assertTrue(
            "「已开启」文案必须由非空 true 分支独占，不能落在 else 兜底里",
            screen.contains("liquidGlassDock == true -> stringResource(R.string.setting_liquid_glass_desc)"),
        )
    }

    @Test
    fun `动态取色的双禁用仍是正确样例`() {
        val count = Regex("enabled = dynamicColorSupported").findAll(screen).count()
        assertTrue(
            "动态取色是同页正确样例（#285），双禁用不得被后续改动退化。实际 $count 处",
            count >= 2,
        )
    }

    /** 只剥整行 `//` 注释：断言全是代码原文。 */
    private fun stripComments(text: String): String = text
        .lines()
        .filterNot { it.trim().startsWith("//") }
        .joinToString("\n")
}
