/*
 * Vaultix — app:ui:items
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.items

import com.google.common.truth.Truth.assertThat
import io.vaultix.common.UriFormat
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultUri
import org.junit.Test

/**
 * 「按站点」分组（#278）规则钉子：
 * 同基域 / 同包名 ≥2 条才成组；一条只归一组；单条站点与无 URI 归尾部「未分组」。
 */
class ItemsGroupingSiteTest {

    private val labels = mapOf(
        "com.google.android.gms" to "Google Play 服务",
        "github.com" to "github.com",
    )

    private fun item(
        id: String,
        title: String = id,
        uris: List<String> = emptyList(),
    ): VaultItem = VaultItem(
        id = id,
        title = title,
        type = VaultItemType.Login,
        uris = uris.map { VaultUri(it) },
    )

    private fun group(
        items: List<VaultItem>,
        mode: ItemsGroupMode = ItemsGroupMode.Site,
        siteMatchMode: ItemsSiteMatchMode = ItemsSiteMatchMode.Relaxed,
    ): List<ItemsGroup> = groupItems(
        items = items,
        folders = emptyList(),
        mode = mode,
        typeLabel = { it.type.name },
        unnamedLabel = "未命名",
        noFolderLabel = "无文件夹",
        ungroupedLabel = "未分组",
        siteLabel = { key, _ -> labels[key] ?: key },
        siteMatchMode = siteMatchMode,
    )

    @Test
    fun `同基域的多条条目归为一组`() {
        val groups = group(
            listOf(
                item("1", uris = listOf("https://github.com/a")),
                item("2", uris = listOf("https://gist.github.com/b")),
                item("3", uris = listOf("https://gitlab.com/c")),
                item("4", uris = listOf("https://gitlab.com/d")),
            ),
        )
        assertThat(groups.map { it.title }).containsExactly("github.com", "gitlab.com").inOrder()
        // 子域按基域合并，但组内保持传入顺序。
        assertThat(groups[0].items.map { it.id }).containsExactly("1", "2").inOrder()
    }

    @Test
    fun `公共后缀下的站点不合组`() {
        // github.io 在 PSL 里：两个不同子域基域独立，各只有一条 → 全进未分组。
        val groups = group(
            listOf(
                item("1", uris = listOf("https://a.github.io/x")),
                item("2", uris = listOf("https://b.github.io/y")),
            ),
        )
        assertThat(groups).hasSize(1)
        assertThat(groups[0].key).isEqualTo("__ungrouped__")
        assertThat(groups[0].items.map { it.id }).containsExactly("1", "2")
    }

    @Test
    fun `同一应用的账号按包名归组且标题走注入翻译`() {
        val groups = group(
            listOf(
                item("1", uris = listOf(UriFormat.androidAppUri("com.google.android.gms"))),
                item("2", uris = listOf("androidapp://com.google.android.gms")),
            ),
        )
        assertThat(groups).hasSize(1)
        assertThat(groups[0].title).isEqualTo("Google Play 服务")
        assertThat(groups[0].items).hasSize(2)
    }

    @Test
    fun `一条条目只归一组_应用优先于网站`() {
        val groups = group(
            listOf(
                item("1", uris = listOf("https://example.com", "androidapp://com.example.app")),
                item("2", uris = listOf("androidapp://com.example.app")),
            ),
        )
        assertThat(groups).hasSize(1)
        assertThat(groups[0].key).isEqualTo("app:com.example.app")
        // 主 URI 是应用，条目 1 不再出现在 web:example.com 组（它也没成组）。
        assertThat(groups[0].items.map { it.id }).containsExactly("1", "2")
    }

    @Test
    fun `单条站点与无URI条目归未分组且排在成组区之后`() {
        val groups = group(
            listOf(
                item("1", uris = listOf("https://solo.example.com")),
                item("2", uris = listOf("https://pair.com/a")),
                item("3", uris = listOf("https://pair.com/b")),
                item("4"),
                item("5", uris = listOf("ftp://weird")),
            ),
        )
        assertThat(groups.map { it.title }).containsExactly("pair.com", "未分组").inOrder()
        // 未分组里保持传入顺序：单条站点在前（"ftp://weird" 能解析出 host，也是单条站点）、
        // 完全无 URI 在后。
        assertThat(groups[1].items.map { it.id }).containsExactly("1", "5", "4").inOrder()
    }

    @Test
    fun `全部条目都不成组时只剩未分组`() {
        val groups = group(listOf(item("1"), item("2")))
        assertThat(groups).hasSize(1)
        assertThat(groups[0].title).isEqualTo("未分组")
        assertThat(groups[0].items.map { it.id }).containsExactly("1", "2")
    }

    @Test
    fun `storageKey落偏好向后兼容`() {
        assertThat(ItemsGroupMode.from("site")).isEqualTo(ItemsGroupMode.Site)
        assertThat(ItemsGroupMode.from("smart")).isEqualTo(ItemsGroupMode.Smart)
        assertThat(ItemsGroupMode.from("none")).isEqualTo(ItemsGroupMode.None)
        assertThat(ItemsGroupMode.from("bogus")).isEqualTo(ItemsGroupMode.None)
        assertThat(ItemsSiteMatchMode.from("strict")).isEqualTo(ItemsSiteMatchMode.Strict)
        assertThat(ItemsSiteMatchMode.from("bogus")).isEqualTo(ItemsSiteMatchMode.Relaxed)
        assertThat(ItemsGroupMode.from("site_strict")).isEqualTo(ItemsGroupMode.Site)
        assertThat(ItemsGroupMode.from("smart_strict")).isEqualTo(ItemsGroupMode.Smart)
        assertThat(siteMatchModeFromGroupStorage("smart_strict")).isEqualTo(ItemsSiteMatchMode.Strict)
        assertThat(siteMatchModeFromGroupStorage("site")).isEqualTo(ItemsSiteMatchMode.Relaxed)
        assertThat(encodeGroupModeStorage(ItemsGroupMode.Smart, ItemsSiteMatchMode.Strict))
            .isEqualTo("smart_strict")
        assertThat(encodeGroupModeStorage(ItemsGroupMode.Type, ItemsSiteMatchMode.Strict))
            .isEqualTo("type")
    }

    @Test
    fun `严格口径只合并相同域名_宽松口径按主域名归并`() {
        val items = listOf(
            item("1", uris = listOf("https://a.github.com/x")),
            item("2", uris = listOf("https://b.github.com/y")),
            item("3", uris = listOf("https://www.example.com/a")),
            item("4", uris = listOf("https://example.com/b")),
        )
        val relaxed = group(items, siteMatchMode = ItemsSiteMatchMode.Relaxed)
        assertThat(relaxed.map { it.title }).containsExactly("example.com", "github.com")
        assertThat(relaxed.first { it.title == "example.com" }.items.map { it.id })
            .containsExactly("3", "4")
        val strict = group(items, siteMatchMode = ItemsSiteMatchMode.Strict)
        // a/b 两个子域各自单条 ⇒ 未分组；example.com 去掉 www 后仍同站。
        assertThat(strict.map { it.title }).containsExactly("example.com", "未分组")
        assertThat(strict.first { it.title == "example.com" }.items.map { it.id })
            .containsExactly("3", "4")
        assertThat(strict.first { it.title == "未分组" }.items.map { it.id })
            .containsExactly("1", "2")
    }

    @Test
    fun `智能分组优先站点_无站点时按标题归组`() {
        val items = listOf(
            item("1", title = "GitHub 工作", uris = listOf("https://github.com/a")),
            item("2", title = "GitHub 个人", uris = listOf("https://gist.github.com/b")),
            item("3", title = "公司邮箱"),
            item("4", title = " 公司邮箱 "),
            item("5", title = "唯一标题"),
            item("6", title = "  "),
        )
        val groups = group(items, mode = ItemsGroupMode.Smart)
        assertThat(groups.map { it.title }).containsExactly("github.com", "公司邮箱", "未分组")
        assertThat(groups[0].items.map { it.id }).containsExactly("1", "2")
        assertThat(groups[1].items.map { it.id }).containsExactly("3", "4")
        assertThat(groups[2].items.map { it.id }).containsExactly("5", "6")
    }
}
