package io.vaultix.model

/**
 * 条目标签的**规范化唯一入口**（2026-12-23）。
 *
 * ## 为什么要集中规范化
 *
 * KDBX 的 `<Entry><Tags>` 是「一个用分隔符连接的字符串」：
 * - KeePassXC 写 `,`，读侧按 `[,;\t]` 拆开、逐项 `trim`、去重（大小写敏感）、按字典序排序
 *   （`Entry::tags()` / `Entry::setTags()` / `Entry::addTag()`）；
 * - kotpass（本项目 KDBX 实现）写 `;`，读侧按 `\s*[;,:]\s*` 拆开。
 *
 * 两边读侧公共分隔符是 `,` 与 `;`；而 kotpass 读侧**额外把 `:` 当分隔符**。若允许标签里含
 * `:`，Vaultix 读回时会把一个标签裂成两个 —— 正是「存了读不回来」那类静默事故，所以
 * Vaultix 侧统一把 `, ; : 、制表/换行` 都视为分隔符（含中文全角逗号/分号）。
 *
 * 规则（与 KeePassXC 语义兼容）：
 * 1. 按分隔符拆分并逐项 `trim`；
 * 2. 丢弃空项；
 * 3. 去重 —— **大小写敏感**（`Prod` 与 `prod` 是两个标签，对齐 KeePassXC `QSet` 行为）；
 * 4. 字典序排序（对齐 `taglist.sort()`，稳定支撑判脏与往返断言）。
 */
object ItemTags {

    /** 识别为标签分隔符的字符（含全角逗号/分号；`:` 见类注释）。 */
    const val SEPARATOR_CHARS: String = ",;:，；\t\n"

    /** 规范化任意来源的标签集合（幂等）。 */
    fun normalize(raw: Iterable<String>): List<String> =
        raw.flatMap { split(it) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()

    /** 按 [SEPARATOR_CHARS] 拆分一段文本（不做去重/排序）。 */
    fun split(text: String): List<String> =
        text.split(*SEPARATOR_CHARS.toCharArray())

    /**
     * 输入框草稿消费：文本中出现分隔符时，把**已完整**的片段交出去、末段留作草稿。
     *
     * 例：`"工作,财务"` → (["工作"], "财务")；`"工作,财务,"` → (["工作", "财务"], "")。
     * 返回的片段已 trim / 去空，但未去重排序（由调用方并回列表后统一 [normalize]）。
     */
    fun consumeDraft(text: String): Pair<List<String>, String> {
        if (text.none { it in SEPARATOR_CHARS }) return emptyList<String>() to text
        val endsWithSeparator = text.last() in SEPARATOR_CHARS
        val parts = split(text)
        val committed = if (endsWithSeparator) parts else parts.dropLast(1)
        val rest = if (endsWithSeparator) "" else parts.lastOrNull().orEmpty()
        return committed.map { it.trim() }.filter { it.isNotEmpty() } to rest
    }
}
