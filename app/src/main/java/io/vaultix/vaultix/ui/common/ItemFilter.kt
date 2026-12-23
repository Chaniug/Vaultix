package io.vaultix.vaultix.ui.common

import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType

/**
 * 条目搜索过滤（纯函数，便于单测）。
 *
 * ## 自由文本匹配范围
 *
 * **标题 / 用户名 / 任一网址 / 备注 / 标签 / 自定义字段名与值**，忽略大小写；
 * 空词或纯空白 = 全部命中。
 *
 * ## 结构化条件（2026-12-23，方案 A）
 *
 * 搜索框里可以混写「谓词 token」——`is:favorite`、`has:totp`、`has:passkey`、
 * `type:ssh`、`type:note`、`tag:工作`（不区分大小写），多个条件与自由文本按 **AND** 组合。
 * 不认识的 `xxx:yyy` 不当作 token，原样留给文本匹配（避免把网址等误吃成条件）。
 * 这层覆盖当前快捷筛选里的**存在性 / 类型 / 收藏**谓词，也是未来 Bitwarden 原生标签的接入位；
 * 组织筛选（数据范围）与标签一键浏览**不**塞进文本语法，仍走可见的筛选 UI。
 *
 * ⚠️ 仍**不搜密码**，也不要加：搜密码会让"输错一个字母就多出一条结果"，
 * 也会让搜索结果的可分享截图泄露密码。
 *
 * ## 为什么把「备注」与「自定义字段」加进来（#191，2026-10-26）
 *
 * 原来只搜标题/用户名/网址。而用户的真实用法是**把识别信息记在备注里**：
 * 「建行 工资卡」「XX 小区的门禁」「公司 VPN，账号找 IT 要」……
 * 对齐 Bitwarden / KeePassXC：它们的搜索都覆盖 notes 与自定义字段。
 */
object ItemFilter {

    /** 有界谓词语法：仅认这四个前缀，其余带冒号的词一律当普通文本。 */
    private val TOKEN_REGEX = Regex("""^(is|has|type|tag):(.+)$""", RegexOption.IGNORE_CASE)

    private val SPACES = Regex("""\s+""")

    /**
     * 搜索框下的可点建议 token（**封闭小集合** → 不会像标签那样越排越长）。
     *
     * UI 只负责把点击结果用 [toggleToken] 写回搜索框；标签的浏览走标签筛选面板（Phase 4）。
     */
    val SUGGESTION_TOKENS: List<String> = listOf(
        "is:favorite",
        "has:totp",
        "has:passkey",
        "type:ssh",
        "type:note",
    )

    /** 单个条目是否命中搜索词（含可选的结构化谓词）。 */
    fun matches(item: VaultItem, query: String): Boolean {
        if (query.isBlank()) return true
        return matchesParsed(item, parse(query))
    }

    /** 按搜索词过滤；空词直接返回原列表（不复制）。词法解析只做一次。 */
    fun filter(items: List<VaultItem>, query: String): List<VaultItem> {
        if (query.isBlank()) return items
        val parsed = parse(query)
        return items.filter { matchesParsed(it, parsed) }
    }

    /** 搜索框是否已含该谓词 token（忽略大小写）。 */
    fun hasToken(query: String, token: String): Boolean =
        query.trim().split(SPACES).any { it.equals(token, ignoreCase = true) }

    /**
     * 点选建议 chip：已存在则移除，不存在则追加到末尾并留一个空格（方便继续输入文本）。
     */
    fun toggleToken(query: String, token: String): String {
        val parts = query.trim().split(SPACES).filter { it.isNotEmpty() }
        val without = parts.filterNot { it.equals(token, ignoreCase = true) }
        if (without.size != parts.size) return without.joinToString(" ")
        val joined = (parts + token).joinToString(" ")
        return "$joined "
    }

    // ------------------------------------------------------------ 内部解析

    private data class Predicate(val kind: String, val value: String)

    private data class ParsedQuery(val text: String, val predicates: List<Predicate>)

    private fun parse(query: String): ParsedQuery {
        val remaining = mutableListOf<String>()
        val predicates = mutableListOf<Predicate>()
        query.trim().split(SPACES).filter { it.isNotEmpty() }.forEach { part ->
            val match = TOKEN_REGEX.matchEntire(part)
            val predicate = match?.let {
                Predicate(it.groupValues[1].lowercase(), it.groupValues[2])
            }
            if (predicate != null && isKnownPredicate(predicate)) {
                predicates += predicate
            } else {
                remaining += part
            }
        }
        return ParsedQuery(remaining.joinToString(" "), predicates)
    }

    private fun matchesParsed(item: VaultItem, parsed: ParsedQuery): Boolean {
        if (parsed.predicates.any { !matchesPredicate(item, it) }) return false
        if (parsed.text.isBlank()) return true
        return matchesText(item, parsed.text)
    }

    private fun matchesText(item: VaultItem, q: String): Boolean =
        item.title.contains(q, ignoreCase = true) ||
            item.username.contains(q, ignoreCase = true) ||
            item.uris.any { it.uri.contains(q, ignoreCase = true) } ||
            item.notes.contains(q, ignoreCase = true) ||
            item.tags.any { it.contains(q, ignoreCase = true) } ||
            item.customFields.any { field ->
                field.name.contains(q, ignoreCase = true) ||
                    field.value.contains(q, ignoreCase = true)
            }

    private fun isKnownPredicate(predicate: Predicate): Boolean = when (predicate.kind) {
        "is" -> predicate.value.equals("favorite", ignoreCase = true)
        "has" -> predicate.value.equals("totp", ignoreCase = true) ||
            predicate.value.equals("passkey", ignoreCase = true)
        "type" -> typeOf(predicate.value) != null
        "tag" -> predicate.value.isNotBlank()
        else -> false
    }

    private fun matchesPredicate(item: VaultItem, predicate: Predicate): Boolean = when (predicate.kind) {
        "is" -> item.favorite
        "has" -> if (predicate.value.equals("totp", ignoreCase = true)) {
            !item.totp.isNullOrBlank()
        } else {
            item.fido2Credentials.isNotEmpty()
        }
        "type" -> typeOf(predicate.value) == item.type
        // 结构化 tag 用**精确等于**（忽略大小写）：与自由文本搜标签词区分，避免命中「工作日」
        "tag" -> item.tags.any { it.equals(predicate.value, ignoreCase = true) }
        else -> false
    }

    private fun typeOf(value: String): VaultItemType? = when (value.lowercase()) {
        "login" -> VaultItemType.Login
        "note", "securenote", "secure_note" -> VaultItemType.SecureNote
        "card" -> VaultItemType.Card
        "identity" -> VaultItemType.Identity
        "ssh", "sshkey", "ssh_key" -> VaultItemType.SshKey
        else -> null
    }
}
