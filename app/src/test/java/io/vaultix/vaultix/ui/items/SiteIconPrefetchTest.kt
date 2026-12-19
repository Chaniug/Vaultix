/*
 * Vaultix — app:ui:items
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.
 */
package io.vaultix.vaultix.ui.items

import com.google.common.truth.Truth.assertThat
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultUri
import io.vaultix.vaultix.ui.common.siteIconCacheKey
import org.junit.Test

/**
 * [SiteIconPrefetch] 的纯逻辑单测（2026-12-19）。
 *
 * 钉住三件事：
 * 1. 可见窗口 → 预取目标：**只取可见之后一屏**，不重复取可见项、不越界、带上限；
 * 2. 分组 + 折叠时展平顺序正确（折叠组整组跳过）；
 * 3. 过滤规则与 `SiteIcon` 的渲染优先级一致：品牌包命中的 ⛔ 不发请求，
 *    拼不出 `https` 图标 URL 的（无网址 / `http` 库）⛔ 跳过，同 URL 去重。
 *
 * 这些规则判错的代价不是崩溃：预取错位置 → "闪一下"照旧（用户白等）；预取错了图
 * （比如给品牌站点发服务器请求）→ 多打一轮必然 404 的请求，白耗电。
 */
class SiteIconPrefetchTest {

    private fun item(id: String, uri: String? = null): VaultItem = VaultItem(
        id = id,
        title = id,
        type = VaultItemType.Login,
        uris = if (uri != null) listOf(VaultUri(uri)) else emptyList(),
    )

    private fun group(key: String, items: List<VaultItem>) = ItemsGroup(key = key, title = key, items = items)

    @Test
    fun `可见窗口之后一屏就是预取目标`() {
        val items = (1..30).map { item("i$it", "https://site$it.example.com") }
        // 可见 i1..i5 → 之后一屏（5 条）= i6..i10。
        val targets = prefetchTargets(items, visibleIds = listOf("i1", "i2", "i3", "i4", "i5"), screenSize = 5)
        assertThat(targets.map { it.id }).containsExactly("i6", "i7", "i8", "i9", "i10").inOrder()
    }

    @Test
    fun `可见项不在结果里_不重复请求`() {
        val items = (1..10).map { item("i$it", "https://site$it.example.com") }
        val targets = prefetchTargets(items, visibleIds = listOf("i4", "i5"), screenSize = 2)
        assertThat(targets.map { it.id }).isEqualTo(listOf("i6", "i7"))
    }

    @Test
    fun `末尾不足一屏时只取到尾部`() {
        val items = (1..5).map { item("i$it", "https://site$it.example.com") }
        val targets = prefetchTargets(items, visibleIds = listOf("i3", "i4", "i5"), screenSize = 3)
        assertThat(targets).isEmpty()
    }

    @Test
    fun `预取条数有上限_防止一次性打出去太多`() {
        val items = (1..200).map { item("i$it", "https://site$it.example.com") }
        val targets = prefetchTargets(items, visibleIds = listOf("i1"), screenSize = 100)
        assertThat(targets).hasSize(PREFETCH_MAX_ITEMS)
    }

    @Test
    fun `空输入一律返回空`() {
        assertThat(prefetchTargets(emptyList(), listOf("x"), 5)).isEmpty()
        assertThat(prefetchTargets(listOf(item("a")), emptyList(), 5)).isEmpty()
        assertThat(prefetchTargets(listOf(item("a"), item("b")), listOf("a"), 0)).isEmpty()
        // 可见 id 对不上任何条目：宁可什么都不做，也不要从 0 开始预取。
        assertThat(prefetchTargets(listOf(item("a"), item("b")), listOf("nope"), 5)).isEmpty()
    }

    @Test
    fun `折叠分组整组不参与展平_可见索引不错位`() {
        val g1 = group("g1", listOf(item("a"), item("b")))
        val g2 = group("g2", listOf(item("c"), item("d")))
        val g3 = group("g3", listOf(item("e")))
        assertThat(visibleItemsInOrder(listOf(g1, g2, g3), collapsedGroups = emptySet()).map { it.id })
            .isEqualTo(listOf("a", "b", "c", "d", "e"))
        // 折叠 g2：c/d 不再渲染 → 展平顺序里没有它们，e 紧跟 b。
        assertThat(visibleItemsInOrder(listOf(g1, g2, g3), collapsedGroups = setOf("g2")).map { it.id })
            .isEqualTo(listOf("a", "b", "e"))
    }

    @Test
    fun `LazyColumn 可见 key 里只认条目 id_组头与状态行被过滤`() {
        val items = listOf(item("a"), item("b"), item("c"))
        val visibleKeys = listOf<Any>("vault-status", "header:g1", "a", "b", "header:g2")
        assertThat(visibleItemIds(items, visibleKeys)).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `品牌包命中的站点不发预取请求`() {
        // github.com 在离线品牌包里 → SiteIcon 走 BrandIconAvatar，不发网络请求。
        val items = listOf(item("brand", "https://github.com/login"))
        val out = prefetchUrlsAhead(items, serverOrigin = "https://vault.example.com", targetPx = 120)
        assertThat(out).isEmpty()
    }

    @Test
    fun `非品牌站点生成与 SiteIcon 完全一致的 URL 与缓存键`() {
        val items = listOf(item("site", "https://unknown-site.example.com/login"))
        val out = prefetchUrlsAhead(items, serverOrigin = "https://vault.example.com", targetPx = 120)
        assertThat(out).hasSize(1)
        val (url, key) = out.single()
        assertThat(url).isEqualTo("https://vault.example.com/icons/unknown-site.example.com/icon.png")
        // ★ 键必须和 RemoteSiteIcon 的 memoryCacheKey 逐字符相同（键 = 尺寸 + URL），
        //   否则预取写进去的缓存 RemoteSiteIcon 读不到 —— 闪动照旧。
        assertThat(key).isEqualTo(siteIconCacheKey(url, 120))
    }

    @Test
    fun `同 URL 多条登录只预取一次`() {
        val items = listOf(
            item("1", "https://unknown-site.example.com/a"),
            item("2", "https://unknown-site.example.com/b"),
            item("3", "https://www.unknown-site.example.com/"),
        )
        val out = prefetchUrlsAhead(items, "https://vault.example.com", 120)
        // 前两条同一 host（去重成 1 条），第三条带 www. 是另一个 host（图标服务按原样查）。
        assertThat(out.map { it.first }).containsExactly(
            "https://vault.example.com/icons/unknown-site.example.com/icon.png",
            "https://vault.example.com/icons/www.unknown-site.example.com/icon.png",
        ).inOrder()
    }

    @Test
    fun `没有可用 origin 或无网址或非法域名_跳过`() {
        val noUri = item("no-uri")
        val bad = item("bad", "not a url")
        val good = item("good", "https://unknown-site.example.com")
        // KDBX 库：origin 是 content:// → forHost 返回 null → 一条也不预取。
        assertThat(prefetchUrlsAhead(listOf(noUri, bad, good), "content://document/1", 120)).isEmpty()
        // http origin：SiteIconUrl 只认 https。
        assertThat(prefetchUrlsAhead(listOf(good), "http://vault.example.com", 120)).isEmpty()
        // 只有无网址条目：跳过。
        assertThat(prefetchUrlsAhead(listOf(noUri, bad), "https://vault.example.com", 120)).isEmpty()
        // px 非法：跳过（不能除以 0 或产出负尺寸）。
        assertThat(prefetchUrlsAhead(listOf(good), "https://vault.example.com", 0)).isEmpty()
    }

    @Test
    fun `预取计划是可见窗口之后的非品牌站点`() {
        val items = (1..8).map { i ->
            val host = if (i == 1) "github.com" else "site$i.example.com"
            item("i$i", "https://$host/login")
        }
        val visible = visibleItemIds(items, listOf<Any>("i1", "i2", "i3"))
        assertThat(visible).containsExactly("i1", "i2", "i3").inOrder()
        val targets = prefetchTargets(items, visible, screenSize = visible.size)
        assertThat(targets.map { it.id }).containsExactly("i4", "i5", "i6").inOrder()
        val urls = prefetchUrlsAhead(targets, "https://vault.example.com", 120)
        assertThat(urls.map { it.first }).containsExactly(
            "https://vault.example.com/icons/site4.example.com/icon.png",
            "https://vault.example.com/icons/site5.example.com/icon.png",
            "https://vault.example.com/icons/site6.example.com/icon.png",
        ).inOrder()
    }
}
