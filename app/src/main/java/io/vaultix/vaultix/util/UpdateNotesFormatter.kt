package io.vaultix.vaultix.util

/**
 * 把 GitHub Release 正文压缩成适合窄对话框阅读的**纯文本摘要**（2026-12-30 方案 B 拍板）。
 *
 * 放在 `util` 而非 `ui/settings`：它处理的是远端 Release 正文的**数据格式解析**（与 [UpdateChecker]
 * 同职责域），不产出 Compose 界面文案；其中的小节锚点（如「## 更新内容」「## 校验和」）是发布流水线
 * 模板的数据标记，不走 UI 文案资源表。
 *
 * 规则：
 * 1. 选段：有「## 更新内容」段（`release.yml` 固定注入的标题）只取该段，直到固定的尾部小节
 *    （「## 校验和」「## 来源证明」）为止——**不会把人工说明里紧跟的「## 💜 …」二级小标题误当结尾**；
 * 2. 无「## 更新内容」段（如 preview 自动 changelog）则取全文，但滤掉 GFM 表格行与代码围栏块；
 * 3. 纯文本化：列表 `- ` 转成 `• `，去掉标题 `#`、粗体 `**`、反引号与链接括号，最多保留 [maxLines] 行。
 */
internal fun extractConciseReleaseNotes(raw: String?, maxLines: Int = DEFAULT_UPDATE_NOTES_LINES): String? {
    if (raw.isNullOrBlank() || maxLines < 1) return null

    val rawLines = raw.replace("\r\n", "\n").split("\n")
    val scoped = selectNotesSection(rawLines)
    val out = outsideFences(scoped)
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("|") }
        .map(::cleanInlineMarkdown)
        .filter { it.isNotEmpty() }
        .take(maxLines)
    return out.takeIf { it.isNotEmpty() }?.joinToString("\n")
}

/** 若有「## 更新内容」小节，取它到小节后固定尾段（校验和 / 来源证明）之间的内容。 */
private fun selectNotesSection(lines: List<String>): List<String> {
    val start = lines.indexOfFirst {
        val t = it.trim()
        t.startsWith("## ") && (t.contains("更新内容") || t.contains("What's New", ignoreCase = true))
    }
    if (start < 0) return lines
    val end = ((start + 1) until lines.size).firstOrNull { isFixedTailHeading(lines[it].trim()) } ?: lines.size
    return lines.subList(start + 1, end)
}

private fun isFixedTailHeading(trimmed: String): Boolean =
    trimmed.startsWith("## 校验和") ||
        trimmed.startsWith("## 来源证明") ||
        trimmed.startsWith("## SHA-256", ignoreCase = true) ||
        trimmed.startsWith("## Checksums", ignoreCase = true) ||
        trimmed.startsWith("## Attestation", ignoreCase = true)

/** 用累加器剔除 ``` / ~~~ 代码围栏标记本身与块内行（无循环 break/continue）。 */
private fun outsideFences(lines: List<String>): List<String> =
    lines.fold(Pair(false, emptyList<String>())) { (inFence, acc), line ->
        val t = line.trim()
        when {
            t.startsWith("```") || t.startsWith("~~~") -> Pair(!inFence, acc)
            inFence -> Pair(true, acc)
            else -> Pair(false, acc + line)
        }
    }.second

private fun cleanInlineMarkdown(line: String): String {
    var s = line
    when {
        s.startsWith("### ") -> s = s.removePrefix("### ").trim()
        s.startsWith("## ") -> s = s.removePrefix("## ").trim()
        s.startsWith("# ") -> s = s.removePrefix("# ").trim()
        s.startsWith("- ") -> s = "• " + s.removePrefix("- ").trim()
        s.startsWith("* ") -> s = "• " + s.removePrefix("* ").trim()
    }
    s = LINK_REGEX.replace(s) { m -> m.groupValues[1] }
    s = s.replace("**", "").replace("__", "").replace("`", "")
    return s.trim()
}

private val LINK_REGEX = Regex("\\[([^]]+)]\\([^)]+\\)")
private const val DEFAULT_UPDATE_NOTES_LINES = 10
