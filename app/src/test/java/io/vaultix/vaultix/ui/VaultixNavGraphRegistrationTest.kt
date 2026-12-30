/*
 * Vaultix — app（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui

import io.vaultix.vaultix.ui.rules.stripComments
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 导航图注册完整性防呆门禁（2026-12-30 真机闪退教训沉淀）。
 *
 * 背景：`NavGraphBuilder` 的 `build()` 是延迟执行的 lambda。若外部脚本误把
 * `vaultEntryGraph(...)` 调用整行删掉，Kotlin 编译、detekt、其余单测**全部照常通过**，
 * 只有真机启动 `NavHost` 构建图时才抛
 * `IllegalStateException: Cannot find startDestination SplashRoute` 闪退。
 *
 * 因此钉死 [VaultixApp] 的 NavHost 构建块里三段图注册调用缺一不可。
 */
class VaultixNavGraphRegistrationTest {

    @Test
    fun `VaultixApp 的 NavHost 必须同时注册 vault settings items 三段导航图`() {
        val file = listOf(
            File("src/main/java/io/vaultix/vaultix/ui/VaultixApp.kt"),
            File("app/src/main/java/io/vaultix/vaultix/ui/VaultixApp.kt"),
        ).firstOrNull { it.isFile } ?: error("找不到 VaultixApp.kt")

        val source = stripComments(file.readText())
        val fnStart = source.indexOf("fun VaultixApp(")
        assertTrue("VaultixApp 函数签名必须存在", fnStart >= 0)
        val fnEnd = source.indexOf("private fun ", fnStart).let { if (it > fnStart) it else source.length }
        val body = source.substring(fnStart, fnEnd)

        val missing = listOf("vaultEntryGraph(", "settingsGraph(", "itemsGraph(")
            .filterNot { body.contains(it) }
        assertTrue("NavHost 中缺少导航图注册调用（删掉会导致启动 Crash）：$missing", missing.isEmpty())
    }
}
