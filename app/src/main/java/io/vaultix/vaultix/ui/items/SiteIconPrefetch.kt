/*
 * Vaultix — app:ui:items
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.
 *
 * ---------------------------------------------------------------------------
 * 条目列表的**远程站点图标前方预取**（2026-12-19）。
 *
 * ## 要修的现象
 *
 * `SiteIcon` 的三级兜底（离线品牌包 → 服务器图标 `<origin>/icons/<host>/icon.png` → 首字母）
 * 里，**品牌包之外**的站点每次首次进入视野都要走网络：`RemoteSiteIcon` 在 Coil 内存缓存
 * 未命中时先画首字母，等异步下载完再换成图标 —— 用户看到的是「先字母、后图标」闪一下。
 * 滚回已看过的条目其实没问题（缓存命中 → 第一帧直接是图，见 `SiteIcon.kt` 的组合期同步查缓存），
 * 问题只在**第一次**：用户滑得快，卡片进入视野的那一刻图还没下载完。
 *
 * ## 做法：在「可见窗口之后一屏」提前把图 `enqueue` 进 Coil 内存缓存
 *
 * - 触发点在列表 `LazyListState` 可见项变化时（`snapshotFlow { visibleItemsInfo }`）；
 * - 预取范围 = **可见窗口之后**的一段（见 [prefetchUrlsAhead]），约一屏，带上限；
 * - 预取走和 `RemoteSiteIcon` **完全相同的** `ImageRequest` 约定（同一 URL、同一像素尺寸、
 *   同一 `memoryCacheKey`）—— 键是「尺寸 + URL」（见 `siteIconCacheKey` 的 KDoc），
 *   差一项都不会命中，预取就白做了；
 * - 只在 `https` 库（服务器图标可拼）时才预取；离线品牌包命中的站点、`http` / `content://`
 *   库、无域名 / 非法域名条目一律跳过（它们本来就不发网络请求，或请求必然失败）。
 *
 * ## 可见窗口怎么算（为什么不能直接用 item 下标）
 *
 * `LazyListState.layoutInfo.visibleItemsInfo[i].index` 是 **`LazyColumn` item 下标**，
 * 而 item 里除了条目还有**分组头**与**库状态行**（`ItemsList` 里的 `item(key = "header:…")`
 * 等）。用 item 下标当「条目下标」会在有分组时整体偏移（组头越多偏得越多），折叠分组
 * 还会让偏移忽大忽小 —— 预取范围一错位，要么漏（白做）要么重复（白构造请求）。
 *
 * ⇒ 从 `visibleItemsInfo` 的 `key` 反查：LazyColumn 里**条目**的 key 就是 `VaultItem.id`
 * （`items(group.items, key = { it.id })`），`Header` 的 key 是字符串（`"header:…"` /
 * `"vault-status"`）。把可见的 `key` 里能对上 `VaultItem.id` 的那几个收集起来，
 * 再用它们在全量条目里的位置切「之后一屏」—— 不依赖任何下标换算，折叠分组天然正确
 * （折叠组里的条目不在全量可见序列里，见 [visibleItemsInOrder]）。
 *
 * ## 纯逻辑与 Android 依赖的分界
 *
 * - [visibleItemsInOrder] / [prefetchTargets] / [prefetchUrlsAhead]：纯 Kotlin → JVM 单测
 *   （见 `SiteIconPrefetchTest`）；
 * - [enqueueSiteIconPrefetch]：只把参数装进 Coil 请求（`ImageLoader.enqueue`）；
 * - [SiteIconPrefetchEffect]：把上面两段挂在 `LazyListState` 的可见窗口变化上。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.items

import android.content.Context
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import io.vaultix.common.SiteIconUrl
import io.vaultix.model.VaultItem
import io.vaultix.vaultix.ui.common.EntryCardIconSize
import io.vaultix.vaultix.ui.common.brandSlugForHost
import io.vaultix.vaultix.ui.common.siteIconCacheKey
import io.vaultix.vaultix.ui.common.siteIconUrlFor
import kotlinx.coroutines.flow.distinctUntilChanged

/** 预取最多往后看几条（防极端情况下一屏几百条的列表一次性打出去）。 */
internal const val PREFETCH_MAX_ITEMS = 24

/** 可见窗口之后再往后看几屏（1 = 一屏）。 */
internal const val PREFETCH_AHEAD_SCREENS = 1

/**
 * 当前列表**可见区**的条目 id 里，能对应上 [allItems] 的那些（按列表顺序）。
 *
 * @param allItems 全量可见条目（已按分组顺序展平、折叠组已剔除，见 [visibleItemsInOrder]）。
 * @param visibleKeys `LazyListState.layoutInfo.visibleItemsInfo` 的 `key`（条目 id / 组头
 *   字符串 / 库状态行字符串混在一起）。**只认能对上 `VaultItem.id` 的**：组头与状态行
 *   的 key 不在 [allItems] 里，自然被过滤掉。
 * @return 可见条目 id 列表（保序、去重）。
 */
internal fun visibleItemIds(allItems: List<VaultItem>, visibleKeys: List<Any>): List<String> {
    if (allItems.isEmpty() || visibleKeys.isEmpty()) return emptyList()
    val byId = allItems.associateBy { it.id }
    val out = ArrayList<String>(visibleKeys.size)
    val seen = HashSet<String>()
    visibleKeys.forEach { key ->
        val id = key as? String ?: return@forEach
        if (id in byId && seen.add(id)) out += id
    }
    return out
}

/**
 * 预取目标：可见条目**之后**的一段全量条目。
 *
 * @param allItems 全量可见条目（展平顺序 = 列表渲染顺序）。
 * @param visibleIds 当前可见的条目 id（[visibleItemIds] 的产物）。
 * @param screenSize 一屏大约能放几条（由可见条目数 × [PREFETCH_AHEAD_SCREENS] 得出）。
 * @return 目标条目（保序；不含可见条目本身 —— 它们已经在 `SiteIcon` 自己加载了）。
 */
internal fun prefetchTargets(
    allItems: List<VaultItem>,
    visibleIds: List<String>,
    screenSize: Int,
): List<VaultItem> {
    if (allItems.isEmpty() || visibleIds.isEmpty() || screenSize <= 0) return emptyList()
    val visibleSet = visibleIds.toSet()
    // 可见窗口的**最后一条**在全量顺序里的位置：它之后才是"还没进视野的"。
    val lastVisiblePos = allItems.indexOfLast { it.id in visibleSet }
    if (lastVisiblePos < 0) return emptyList()
    val start = lastVisiblePos + 1
    if (start >= allItems.size) return emptyList()
    val count = (screenSize * PREFETCH_AHEAD_SCREENS).coerceAtMost(PREFETCH_MAX_ITEMS)
    val end = (start + count).coerceAtMost(allItems.size)
    return allItems.subList(start, end)
}

/**
 * 把分组列表展平成**实际渲染**的条目顺序（与 `ItemsList` 的 `LazyColumn` 遍历一致）。
 *
 * ⚠️ [collapsedGroups] 里的分组整组不渲染，展平时跳过 —— 否则可见 id 与全量顺序错位。
 */
internal fun visibleItemsInOrder(groups: List<ItemsGroup>, collapsedGroups: Set<String>): List<VaultItem> {
    val out = ArrayList<VaultItem>()
    groups.forEach { group ->
        if (group.key !in collapsedGroups) out += group.items
    }
    return out
}

/**
 * 计算要预取的图标 URL + 对应的 Coil 内存缓存键。
 *
 * 过滤规则（与 `SiteIcon` 的渲染优先级逐条对齐 —— 否则会预取根本不会显示的图）：
 * 1. **离线品牌包命中的站点跳过**：`SiteIcon` 走 `BrandIconAvatar`，不发服务器请求；
 * 2. **`https` 服务器图标拼不出 URL 的跳过**（`http` / `content://` 库、无网址、
 *    域名非法 —— [siteIconUrlFor] 返回 null）；
 * 3. 其余全部预取；同一 URL 出现多次（同站点的多条登录）只留一条（缓存键相同）。
 *
 * @return 去重后的 `(url, memoryCacheKey)` 列表（保序）。
 */
internal fun prefetchUrlsAhead(
    items: List<VaultItem>,
    serverOrigin: String?,
    targetPx: Int,
): List<Pair<String, String>> {
    if (items.isEmpty() || targetPx <= 0) return emptyList()
    val seen = HashSet<String>()
    val out = ArrayList<Pair<String, String>>(items.size)
    for (item in items) {
        val url = prefetchUrlFor(item, serverOrigin) ?: continue
        if (seen.add(url)) out += url to siteIconCacheKey(url, targetPx)
    }
    return out
}

/**
 * 单条目的预取 URL（null = 这条不该预取）。
 *
 * 过滤规则与 [prefetchUrlsAhead] 的 KDoc 一一对应 —— 单独成函数是为了把循环里
 * 的多个 `continue` 收成一个（detekt `LoopWithTooManyJumpStatements`）。
 */
private fun prefetchUrlFor(item: VaultItem, serverOrigin: String?): String? {
    val host = SiteIconUrl.hostOfItemUris(item.uris.map { it.uri }) ?: return null
    // 离线品牌包命中：SiteIcon 走 BrandIconAvatar，不发服务器请求。
    if (brandSlugForHost(host) != null) return null
    // 非 https origin / 非法域名 / 无网址：forHost 会返回 null。
    return siteIconUrlFor(serverOrigin, item)
}

/**
 * 把一条预取请求丢给 Coil 的后台加载（结果进内存/磁盘缓存，不参与任何 UI 状态）。
 *
 * ## 为什么 `enqueue` 完立刻 `dispose`
 *
 * `Disposable` 只是请求的取消句柄；预取的语义就是「我不管结果、只要它进缓存」。
 * 不 `dispose` 会让 `ImageLoader` 的 `activeRequests` 一直挂着这条请求直到完成
 * （实际上会被 Coil 自己的引用计数清掉，但显式释放更稳）。
 *
 * ⚠️ 请求参数必须与 `RemoteSiteIcon` 里那份**逐项一致**（尺寸、`memoryCacheKey`、
 * 缓存策略、无 crossfade）—— 差一项就可能是另一条缓存键，等于白预取。
 * 两处都调 `siteIconCacheKey` / `SiteIconUrl.forHost`，除尺寸外不应有任何各自拼的字符串。
 */
internal fun enqueueSiteIconPrefetch(
    context: Context,
    iconUrl: String,
    cacheKey: String,
    targetPx: Int,
) {
    val request = ImageRequest.Builder(context)
        .data(iconUrl)
        .size(targetPx)
        .memoryCacheKey(cacheKey)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .crossfade(false)
        .build()
    context.imageLoader.enqueue(request).dispose()
}

/**
 * 在 `ItemsList` 旁挂的预取副作用：可见窗口变化 → 往后一屏的图标提前进 Coil 内存缓存。
 *
 * 必须是**同一个** `LazyListState`（与 `LazyColumn(state = …)` 是同一实例），
 * 否则读到的可见窗口属于另一个列表。
 *
 * @param listState 列表滚动状态。
 * @param allItems 全量可见条目（按列表顺序；调用方已把折叠组剔掉，见 [visibleItemsInOrder]）。
 * @param serverOrigin 当前库的服务器 origin（`SiteIcon` 渲染用的是同一个）。
 * @param showIcon 是否开启图标显示：关掉时 `ItemRow` 不画 `SiteIcon`，预取也就没意义。
 */
@Composable
internal fun SiteIconPrefetchEffect(
    listState: LazyListState,
    allItems: List<VaultItem>,
    serverOrigin: String?,
    showIcon: Boolean,
) {
    if (!showIcon || serverOrigin == null) return
    val context = LocalContext.current
    // 尺寸与 `SiteIcon` 的默认 `EntryCardIconSize`（40dp）一致：列表里的图标用的是它。
    // ⚠️ 换算方式也必须一模一样：`SiteIcon` 里是 `with(density) { size.roundToPx() }`
    //    再 `coerceAtLeast(1)` —— 这里差一个像素，`memoryCacheKey` 就对不上，预取全白做。
    val density = LocalDensity.current
    val targetPx = with(density) { EntryCardIconSize.roundToPx() }.coerceAtLeast(1)
    val itemsById = androidx.compose.runtime.remember(allItems) { allItems.associateBy { it.id } }

    LaunchedEffect(listState, allItems, serverOrigin, showIcon, targetPx) {
        snapshotFlow {
            // 只读 LazyListState 的可见窗口：`visibleItemsInfo` 变化即触发。
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) {
                emptyList()
            } else {
                // key 由 LazyColumn 的 `item(key = …)` / `items(key = { it.id })` 给出。
                visible.mapNotNull { it.key }
            }
        }
            .distinctUntilChanged()
            .collect { visibleKeys ->
                // 任一 key 在 itemsById 里 → 那才是条目；组头/状态行自然被过滤。
                val visibleIds = visibleKeys.mapNotNull { k -> (k as? String)?.takeIf { it in itemsById } }
                    .distinct()
                if (visibleIds.isEmpty()) return@collect
                // 一屏 ≈ 当前可见条目数（至少 1）。
                val targets = prefetchTargets(allItems, visibleIds, visibleIds.size)
                if (targets.isEmpty()) return@collect
                prefetchUrlsAhead(targets, serverOrigin, targetPx).forEach { (url, key) ->
                    enqueueSiteIconPrefetch(context, url, key, targetPx)
                }
            }
    }
}
