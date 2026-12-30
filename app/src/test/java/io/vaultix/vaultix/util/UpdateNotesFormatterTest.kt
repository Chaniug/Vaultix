package io.vaultix.vaultix.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** [extractConciseReleaseNotes] 的纯函数单测（2026-12-30 方案 B）。 */
class UpdateNotesFormatterTest {

    private val officialBody = """
        **正式稳定版** · 已开启代码混淆与资源压缩。

        | 项目 | 值 |
        |---|---|
        | 版本 | `0.17.0` |

        **下载**

        - `Vaultix-v0.17.0.apk` — 7.6 MB

        ## 更新内容

        ## 💜 内存与 UI 优化（基于 v0.16.0）

        - **内存**：后台 PSS 降至 `80 MB`。
        - 修复 [时间戳问题](https://example.com) 并附 **重要** 说明。

        ## 校验和 (SHA-256)

        ```
        acd7f11a  Vaultix-v0.17.0.apk
        ```

        ## 来源证明

        ```bash
        gh attestation verify *.apk --repo Chaniug/Vaultix
        ```
    """.trimIndent()

    @Test
    fun `正式版只取更新内容段且保留紧跟的二级小标题但剔除表格与代码块`() {
        val out = extractConciseReleaseNotes(officialBody)!!
        assertThat(out).contains("内存与 UI 优化（基于 v0.16.0）")
        assertThat(out).contains("• 内存：后台 PSS 降至 80 MB。")
        assertThat(out).contains("• 修复 时间戳问题 并附 重要 说明。")
        assertThat(out).doesNotContain("|---|")
        assertThat(out).doesNotContain("Vaultix-v0.17.0.apk")
        assertThat(out).doesNotContain("acd7f11a")
        assertThat(out).doesNotContain("attestation")
        assertThat(out).doesNotContain("**")
        assertThat(out).doesNotContain("`")
    }

    @Test
    fun `没有更新内容标记时也会滤掉全文表格行与代码围栏并把横杠列表转为圆点`() {
        val preview = """
            - 修复 **A** 问题
            | col1 | col2 |
            |---|---|
            ```
            echo secret-internal-line
            ```
            - 第二项说明
        """.trimIndent()
        val out = extractConciseReleaseNotes(preview)!!
        assertThat(out).isEqualTo("• 修复 A 问题\n• 第二项说明")
    }

    @Test
    fun `空内容或全为被过滤内容时返回 null 走空态兜底`() {
        assertThat(extractConciseReleaseNotes(null)).isNull()
        assertThat(extractConciseReleaseNotes("   \n  ")).isNull()
        assertThat(extractConciseReleaseNotes("| a | b |\n|---|---|\n```\ncode\n```")).isNull()
    }

    @Test
    fun `超过最大行数时按上限截断`() {
        val many = (1..30).joinToString("\n") { "- 第 $it 条" }
        val out = extractConciseReleaseNotes(many, maxLines = 5)!!
        assertThat(out.lines()).hasSize(5)
        assertThat(out.lines().last()).isEqualTo("• 第 5 条")
    }

    @Test
    fun `三级小标题前缀与星号下划线都被清干净`() {
        val out = extractConciseReleaseNotes("### 小标题\n- __重点__ 与普通 `code`")!!
        assertThat(out).isEqualTo("小标题\n• 重点 与普通 code")
    }
}
