/*
 * Vaultix — app:test
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.rules

/**
 * 源码文本门禁的**唯一解析真源**（2026-12-26 复用排查 P0-1）。
 *
 * 此前 `stripComments` / `copyStringLiteral` / `skipLineComment` / `skipBlockComment` /
 * `balancedBraceEnd` / `functionBody` 被 8~15 个 `*RulesTest` 各抄一份，且曾出现 4 种口径。
 * 2026-12-26 修 CRLF 假红时只改了 `LiquidGlassDockRulesTest` 一份，其余副本在本地
 * `core.autocrlf=true` 下仍会假红（CI 为 LF 全绿）。统一收编后：
 * - [stripComments] 入口统一 `CRLF → LF`，所有调用点无需改写法即免疫换行差异；
 * - 字符串字面量原样复制，不会把 `"//"` 之类误判为注释；
 * - 去注释保留换行，保证基于行/缩进的断言口径不变。
 *
 * 新增规则测试一律直接调用本文件的顶层函数，禁止再私自定义同名解析函数。
 */

/** 去行注释与块注释，保留换行，并统一 CRLF → LF。 */
fun stripComments(text: String): String {
    val source = text.replace("\r\n", "\n")
    val out = StringBuilder(source.length)
    var i = 0
    while (i < source.length) {
        i = when {
            source[i] == '"' -> copyStringLiteral(source, i, out)
            source.startsWith("//", i) -> skipLineComment(source, i, out)
            source.startsWith("/*", i) -> skipBlockComment(source, i, out)
            else -> {
                out.append(source[i])
                i + 1
            }
        }
    }
    return out.toString()
}

/** 原样复制字符串字面量（含转义），返回下一个待处理下标。 */
fun copyStringLiteral(text: String, start: Int, out: StringBuilder): Int {
    var i = start
    out.append(text[i])
    i++
    while (i < text.length) {
        val c = text[i]
        out.append(c)
        i++
        if (c == '\\' && i < text.length) {
            out.append(text[i])
            i++
        } else if (c == '"') {
            break
        }
    }
    return i
}

/** 跳过行注释，保留一个换行以维持行号与缩进口径。 */
fun skipLineComment(text: String, start: Int, out: StringBuilder): Int {
    var i = start
    while (i < text.length && text[i] != '\n') i++
    out.append('\n')
    return i
}

/** 跳过块注释，仅保留其中的换行。 */
fun skipBlockComment(text: String, start: Int, out: StringBuilder): Int {
    var i = start + 2
    while (i + 1 < text.length && !(text[i] == '*' && text[i + 1] == '/')) {
        if (text[i] == '\n') out.append('\n')
        i++
    }
    return i + 2
}

/** 从 `{` 起配平，返回右括号**之后**的下标。 */
fun balancedBraceEnd(text: String, start: Int): Int {
    var depth = 0
    var i = start
    var inString = false
    while (i < text.length) {
        val c = text[i]
        if (c == '"' && (i == 0 || text[i - 1] != '\\')) {
            inString = !inString
        } else if (!inString) {
            if (c == '{') depth++
            if (c == '}' && --depth == 0) return i + 1
        }
        i++
    }
    return text.length
}

/** 抽取名为 [name] 的顶层/成员函数的完整函数体（从 `{` 到配平 `}`）。 */
fun functionBody(text: String, name: String): String {
    val start = Regex("""fun\s+""" + Regex.escape(name) + """\s*\(""")
        .find(text) ?: return ""
    val brace = text.indexOf('{', start.range.last)
    if (brace < 0) return ""
    return text.substring(brace, balancedBraceEnd(text, brace))
}

/** [functionBody] 的宽松变体：允许 `DrawScope.` / `GlassStyleScope.` 等接收者前缀。 */
fun functionBodyWithReceiver(text: String, name: String): String {
    val start = Regex("""fun\s+(?:[\w.]+\.)?""" + Regex.escape(name) + """\s*\(""")
        .find(text) ?: return ""
    val brace = text.indexOf('{', start.range.last)
    if (brace < 0) return ""
    return text.substring(brace, balancedBraceEnd(text, brace))
}
