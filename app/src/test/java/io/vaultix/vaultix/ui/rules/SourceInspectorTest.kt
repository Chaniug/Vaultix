/*
 * Vaultix — app:test
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.rules

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 复用收编的防回归门禁：解析工具单一真源 + 密码可见性变换单一真源。 */
class SourceInspectorTest {

    @Test
    fun `stripComments 统一 CRLF 且不误伤字符串字面量里的注释符`() {
        val lf = "val a = 1 // note\nval b = \"// keep\"\n"
        val crlf = lf.replace("\n", "\r\n")
        assertEquals(stripComments(lf), stripComments(crlf))
        assertTrue(stripComments(crlf).contains("\"// keep\""))
        assertFalse(stripComments(crlf).contains("note"))
    }

    @Test
    fun `规则测试不得再私自定义 stripComments`() {
        val root = File("src/test/java/io/vaultix/vaultix/ui")
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" &&
                it.name != "SourceInspector.kt" && it.name != "SourceInspectorTest.kt" }
            .filter { "private fun stripComments" in it.readText() }
            .map { it.name }
            .toList()
        assertTrue("仍有规则测试私自定义 stripComments：$offenders", offenders.isEmpty())
    }

    @Test
    fun `可切换密码框统一走 passwordTransformation 而非内联 if else`() {
        val root = File("src/main/java/io/vaultix/vaultix")
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "PasswordInput.kt" }
            .filter { s ->
                val code = stripComments(s.readText())
                code.contains("else") && code.contains("PasswordVisualTransformation()") &&
                    code.contains("VisualTransformation.None")
            }
            .map { it.name }
            .toList()
        assertTrue("仍有密码框手写可见性变换：$offenders", offenders.isEmpty())
    }
}
