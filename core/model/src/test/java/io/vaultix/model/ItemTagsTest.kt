package io.vaultix.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 标签规范化（[ItemTags]）单测：拆分 / trim / 大小写敏感去重 / 排序 / 草稿消费。 */
class ItemTagsTest {

    @Test
    fun normalize_trimsDeduplicatesAndSorts() {
        val result = ItemTags.normalize(listOf(" 财务 ", "工作", "工作", "", "  "))
        assertThat(result).containsExactly("工作", "财务").inOrder()
    }

    @Test
    fun normalize_isCaseSensitiveLikeKeePassXc() {
        // Prod 与 prod 是两个标签（KeePassXC QSet 大小写敏感），不得静默合并
        assertThat(ItemTags.normalize(listOf("prod", "Prod", "PROD"))).hasSize(3)
        assertThat(ItemTags.normalize(listOf("Prod", "prod"))).containsExactly("Prod", "prod").inOrder()
    }

    @Test
    fun normalize_splitsAllSeparatorsIncludingColonAndFullWidth() {
        // ':' 必须拆掉：kotpass 读侧把 ':' 当分隔符，拆了才不会「存 1 读 2」
        val result = ItemTags.normalize(listOf("工作,财务;家庭:税\t旧\n新，中；文"))
        assertThat(result).containsExactly("中", "家庭", "工作", "文", "新", "旧", "税", "财务").inOrder()
        // 输出里任一标签不得残留分隔符
        result.forEach { tag ->
            assertThat(tag.any { it in ItemTags.SEPARATOR_CHARS }).isFalse()
        }
    }

    @Test
    fun normalize_preservesInnerSpaces() {
        assertThat(ItemTags.normalize(listOf("待改 密码"))).containsExactly("待改 密码")
    }

    @Test
    fun normalize_isIdempotent() {
        val once = ItemTags.normalize(listOf("b", "a", "a", "c,d"))
        assertThat(ItemTags.normalize(once)).isEqualTo(once)
    }

    @Test
    fun normalize_emptyInputYieldsEmptyList() {
        assertThat(ItemTags.normalize(emptyList())).isEmpty()
        assertThat(ItemTags.normalize(listOf("", " , ", "\t"))).isEmpty()
    }

    @Test
    fun consumeDraft_commitsCompletedPartsAndKeepsLastFragment() {
        assertThat(ItemTags.consumeDraft("工作,财务")).isEqualTo(
            listOf("工作") to "财务",
        )
        assertThat(ItemTags.consumeDraft("工作,财务,")).isEqualTo(
            listOf("工作", "财务") to "",
        )
        assertThat(ItemTags.consumeDraft("工作")).isEqualTo(emptyList<String>() to "工作")
        assertThat(ItemTags.consumeDraft("")).isEqualTo(emptyList<String>() to "")
    }
}
