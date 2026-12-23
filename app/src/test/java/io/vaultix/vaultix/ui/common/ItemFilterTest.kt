package io.vaultix.vaultix.ui.common

import com.google.common.truth.Truth.assertThat
import io.vaultix.model.CustomFieldType
import io.vaultix.model.VaultCustomField
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultUri
import org.junit.Test

/**
 * 条目搜索过滤（[ItemFilter]）单测。
 *
 * 抽成纯函数的原因：条目列表 / 验证码列表 / 通行密钥列表三处都要搜索，
 * 共用同一套匹配语义可避免行为漂移。
 */
class ItemFilterTest {

    private val items = listOf(
        VaultItem(
            id = "1",
            title = "GitHub",
            username = "alice",
            uris = listOf(VaultUri("https://github.com")),
        ),
        VaultItem(id = "2", title = "Gmail", username = "bob@example.com"),
        VaultItem(
            id = "3",
            title = "招商银行",
            uris = listOf(VaultUri("https://bank.example.cn")),
        ),
    )

    @Test
    fun emptyQueryReturnsAll() {
        assertThat(ItemFilter.filter(items, "")).containsExactlyElementsIn(items).inOrder()
        assertThat(ItemFilter.filter(items, "   ")).containsExactlyElementsIn(items).inOrder()
    }

    @Test
    fun matchesTitleIgnoringCase() {
        assertThat(ItemFilter.filter(items, "git").map { it.id }).containsExactly("1")
        assertThat(ItemFilter.filter(items, "GIT").map { it.id }).containsExactly("1")
    }

    @Test
    fun matchesUsername() {
        assertThat(ItemFilter.filter(items, "bob").map { it.id }).containsExactly("2")
        assertThat(ItemFilter.filter(items, "example.com").map { it.id }).containsExactly("2")
    }

    @Test
    fun matchesUri() {
        assertThat(ItemFilter.filter(items, "bank.example.cn").map { it.id }).containsExactly("3")
    }

    @Test
    fun matchesChineseTitle() {
        assertThat(ItemFilter.filter(items, "招商").map { it.id }).containsExactly("3")
    }

    @Test
    fun noMatchReturnsEmpty() {
        assertThat(ItemFilter.filter(items, "不存在的关键词")).isEmpty()
    }

    @Test
    fun matchesNotes() {
        // #191：识别信息常写在备注里（「建行 工资卡」），搜不到等于搜索坏了。
        val card = VaultItem(id = "n", title = "银行卡", notes = "建行 工资卡，柜台办的")
        assertThat(ItemFilter.matches(card, "工资")).isTrue()
        assertThat(ItemFilter.matches(card, "工资卡")).isTrue()
        assertThat(ItemFilter.matches(card, "中行")).isFalse()
    }

    @Test
    fun matchesCustomFieldNameAndValue() {
        val item = VaultItem(
            id = "cf",
            title = "公司 VPN",
            customFields = listOf(
                VaultCustomField(name = "工号", value = "A10293", type = CustomFieldType.Text),
            ),
        )
        assertThat(ItemFilter.matches(item, "工号")).isTrue()
        assertThat(ItemFilter.matches(item, "a10293")).isTrue()
        assertThat(ItemFilter.matches(item, "A102")).isTrue()
    }

    @Test
    fun passwordIsNotSearchable() {
        // 有意为之：搜密码会让"输错一个字母"也命中，且结果截图会泄露密码。
        val item = VaultItem(id = "p", title = "站点", password = "Tr0ub4dor")
        assertThat(ItemFilter.matches(item, "Tr0ub4dor")).isFalse()
    }

    @Test
    fun nonLoginItemIsSearchableByTitle() {
        // 银行卡 / 身份等条目没有 username，仍应能按标题搜到
        val card = VaultItem(id = "c", title = "白金卡", type = VaultItemType.Card)
        assertThat(ItemFilter.matches(card, "白金")).isTrue()
        assertThat(ItemFilter.matches(card, "xxx")).isFalse()
    }

    // ------------------------------------------------------ 标签文本（2026-12-23）

    @Test
    fun matchesTagsByFreeText() {
        val item = VaultItem(id = "t", title = "公司 VPN", tags = listOf("工作", "待改密码"))
        assertThat(ItemFilter.matches(item, "工作")).isTrue()
        assertThat(ItemFilter.matches(item, "待改")).isTrue()
        // 大小写不敏感：与其它字段一致
        val eng = VaultItem(id = "e", title = "x", tags = listOf("Work"))
        assertThat(ItemFilter.matches(eng, "work")).isTrue()
    }

    // ---------------------------------------------- 结构化谓词（方案 A，2026-12-23）

    @Test
    fun structuredFavoriteTotpAndPasskeyPredicates() {
        val plain = VaultItem(id = "p", title = "plain")
        val fav = plain.copy(id = "f", favorite = true)
        val totp = plain.copy(id = "t", totp = "JBSWY3DPEHPK3PXP")
        val passkey = plain.copy(
            id = "k",
            fido2Credentials = listOf(io.vaultix.model.VaultFido2Credential(credentialId = "c")),
        )
        val all = listOf(plain, fav, totp, passkey)

        assertThat(ItemFilter.filter(all, "is:favorite").map { it.id }).containsExactly("f")
        assertThat(ItemFilter.filter(all, "HAS:TOTP").map { it.id }).containsExactly("t")
        assertThat(ItemFilter.filter(all, "has:passkey").map { it.id }).containsExactly("k")
        // blank TOTP 不算（口径与验证码页一致）
        assertThat(ItemFilter.filter(listOf(plain.copy(id = "b", totp = "")), "has:totp")).isEmpty()
    }

    @Test
    fun structuredTypePredicates() {
        val ssh = VaultItem(id = "s", title = "服务器", type = VaultItemType.SshKey)
        val note = VaultItem(id = "n", title = "备忘", type = VaultItemType.SecureNote)
        val all = listOf(ssh, note, VaultItem(id = "l", title = "登录"))

        assertThat(ItemFilter.filter(all, "type:ssh").map { it.id }).containsExactly("s")
        assertThat(ItemFilter.filter(all, "TYPE:NOTE").map { it.id }).containsExactly("n")
        assertThat(ItemFilter.filter(all, "type:securenote").map { it.id }).containsExactly("n")
    }

    @Test
    fun structuredTagPredicateIsExactNotSubstring() {
        val item = VaultItem(id = "t", title = "银行", tags = listOf("工作", "工作日"))
        // 结构化 tag 精确等于（忽略大小写）：tag:工作 不命中只有「工作日」的条目
        assertThat(ItemFilter.matches(item, "tag:工作")).isTrue()
        assertThat(ItemFilter.matches(item, "tag:工作日")).isTrue()
        assertThat(ItemFilter.matches(VaultItem(id = "x", title = "x", tags = listOf("工作日")), "tag:工作"))
            .isFalse()
        // 而自由文本仍按包含命中
        assertThat(ItemFilter.matches(item, "工作")).isTrue()
    }

    @Test
    fun predicatesAndTextCombineAsAnd() {
        val a = VaultItem(id = "a", title = "GitHub", favorite = true, tags = listOf("工作"))
        val b = VaultItem(id = "b", title = "GitHub")
        val all = listOf(a, b)

        assertThat(ItemFilter.filter(all, "git is:favorite").map { it.id }).containsExactly("a")
        assertThat(ItemFilter.filter(all, "git is:favorite tag:工作").map { it.id }).containsExactly("a")
        assertThat(ItemFilter.filter(all, "git is:favorite tag:家庭")).isEmpty()
        // 只有谓词、没有文本也能筛
        assertThat(ItemFilter.filter(all, "is:favorite").map { it.id }).containsExactly("a")
    }

    @Test
    fun unknownColonTokenStaysPlainText() {
        // 不认识的 xxx:yyy 不能当谓词吃掉（网址 / 标题里含冒号很常见）
        val item = VaultItem(id = "u", title = "https://example.com", notes = "env:prod")
        assertThat(ItemFilter.matches(item, "https://example.com")).isTrue()
        assertThat(ItemFilter.matches(item, "env:prod")).isTrue()
        assertThat(ItemFilter.matches(VaultItem(id = "x", title = "other"), "env:prod")).isFalse()
    }

    @Test
    fun toggleTokenAddsAndRemovesPredicate() {
        assertThat(ItemFilter.toggleToken("", "is:favorite")).isEqualTo("is:favorite ")
        assertThat(ItemFilter.toggleToken("git", "is:favorite")).isEqualTo("git is:favorite ")
        assertThat(ItemFilter.toggleToken("git is:favorite ", "IS:FAVORITE")).isEqualTo("git")
        assertThat(ItemFilter.hasToken("git is:favorite", "is:favorite")).isTrue()
        assertThat(ItemFilter.hasToken("git", "is:favorite")).isFalse()
    }
}
