/*
 * Vaultix — app:autofill · engine
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 为什么需要本文件（2026-09-13）
 * 用户反馈「填充时候的密码条目框……没有独立的 logo 个性展示」。此前面板里用的是
 * **按类别固定的单色矢量**（登录 = 地球 / 卡片 = 卡片 / 身份 = 人像）：十条 GitHub 条目
 * 长得一模一样，扫一眼分不出谁是谁。
 *
 * 对齐 Bitwarden：其填充面板展示的是**站点图标**（`icon.png`），取不到才回退首字母方块。
 * 但 RemoteViews 由**系统进程**渲染，既拿不到 Compose、也不能发起网络请求，
 * 因此这里走「本地可得优先」的次序：
 *   1. Coil **磁盘缓存**里已有该站点图标（用户在 Vaultix 里翻过列表就命中）→ 用它；
 *   2. 否则**本地绘制**字母头像（按标题哈希取底色 + 首字母）→ 每条都有自己的颜色与字。
 * 全程同步、零网络、零阻塞 —— 填充响应有系统超时，任何 await 都是在赌用户体验。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.autofill.engine

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import io.vaultix.vaultix.autofill.model.FillCategory
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 面板里的图标直径（dp）——与 `autofill_dataset_item.xml` 的 ImageView 尺寸对齐。
 *
 * ⚠️ **两处必须同步改**：位图小于显示尺寸会上采样发虚（站点图标尤其明显）。
 *
 * 2026-09-13：随布局由 24dp 提到 34dp（当时为对齐 M3 list item）。
 * 2026-09-16：随布局回落至 **26dp** —— 系统填充面板只有约 240dp 宽，
 *   40dp 的 icon container 是为 360dp+ 全宽列表设计的，在窄面板里占掉近四成宽度，
 *   用户反馈"密码条目偏大"。容器 → 32dp，位图同步回到 26dp。
 * 2026-11-09（第一次）：容器**整个去掉**（位图自身就是完整圆，再托一层会出"脏边"），
 *   ImageView 直接按位图尺寸排版 ⇒ 位图与显示尺寸 1:1，不存在上采样发虚。
 * 2026-11-09（第二次）：随布局 26 → **24dp**。用户真机反馈"文案和图标占了一点
 *   可用空间" —— 面板宽度由系统决定、撑不开，只能把**行内横向占位**让给文字：
 *   左右内边距 10→8、图标 26→24、图标到文字间距 10→8，合计让出 **12dp**。
 */
private const val ICON_DP = 24f

/** 字母头像的字号占比（相对直径）。 */
private const val LETTER_SCALE = 0.46f

/**
 * 站点图标多为透明 PNG：垫一层中性底，避免深色面板下深色描边糊成一团
 * （同 Bitwarden）。
 *
 * ⚠️ **必须按 uiMode 分开**（2026-11-09）：原先是固定 `WHITE`。浅色面板没问题，
 * 但在深色面板（近黑底）上，一枚「白圆 + 浅色 logo」是整屏最亮的东西 ——
 * 十条一模一样地把视线全抢走，而且和旁边自己画彩圆的字母头像
 * **完全不是一套语言**。
 * 深色值取 M3 `surfaceContainerHighest` 的等效色，与图标圆底同一档，托得住又不刺眼。
 */
private const val ICON_BACKDROP_LIGHT: Int = 0xFFFFFFFF.toInt()
private const val ICON_BACKDROP_DARK: Int = 0xFF49454F.toInt()

/**
 * 字母头像的底色池（M3 tonal palette 的中低明度色，白字均能保证对比度）。
 * 按标题哈希取模 —— 同一条目在任何一次填充里颜色都稳定。
 */
private val AVATAR_COLORS = intArrayOf(
    0xFF6750A4.toInt(),
    0xFF00639B.toInt(),
    0xFF006D3B.toInt(),
    0xFF8F5000.toInt(),
    0xFFB3261E.toInt(),
    0xFF5B5B92.toInt(),
    0xFF00696E.toInt(),
    0xFF7A4A00.toInt(),
)

/** 卡片类别固定蓝绿（与「银行卡」语义一致，不参与哈希）。 */
private const val CARD_COLOR = 0xFF0E5A8A.toInt()

/** 身份类别固定砖红（与「人像」语义一致，不参与哈希）。 */
private const val IDENTITY_COLOR = 0xFF7D3C4A.toInt()

/** 最终成品圆形图标内存 LRU 容量（24dp 小图每张约几十 KB，64 张仅约 1~2MB）。 */
private const val MAX_MEMORY_ICONS = 64

private val iconMemoryCache = AutofillIconLruCache<Bitmap>(MAX_MEMORY_ICONS)

/**
 * 填充面板条目的图标位图（同步、本地）。
 *
 * 先查成品圆形 Bitmap 的内存 LRU；未命中再读 Coil 磁盘缓存并圆形化 / 画字母头像并回填。
 * 站点图标与字母头像使用不同 key，避免「首次磁盘未命中画字母头像」把后续已缓存的站点图标盖住。
 *
 * @param iconUrl 站点图标 URL（`<服务器>/icons/<域名>/icon.png`）；为 null 直接走字母头像。
 * @param title 条目标题（取首字母）。
 * @param category 类别（卡片 / 身份用固定色，登录按标题哈希）。
 */
fun createAutofillItemIcon(
    context: Context,
    iconUrl: String?,
    title: String,
    category: FillCategory,
): Bitmap {
    val size = (ICON_DP * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    val backdrop = backdropColor(context)
    val siteKey = iconUrl?.takeIf { it.isNotBlank() }?.let { "site|$size|$backdrop|$it" }
    if (siteKey != null) {
        iconMemoryCache.get(siteKey)?.let { return it }
        val cached = readCachedIcon(context, iconUrl)
        if (cached != null) {
            return circular(cached, size, backdrop).also { iconMemoryCache.put(siteKey, it) }
        }
    }
    val letterKey = "letter|$size|$category|$title"
    return iconMemoryCache.get(letterKey) ?: letterAvatar(title, category, size)
        .also { iconMemoryCache.put(letterKey, it) }
}

/**
 * 泛型化的最小访问序 LRU（纯 JVM 实现便于单测）。相同 key 复用同一个已绘制 Bitmap 实例，
 * `RemoteViews` 只做只读序列化传输，多 Dataset 共享安全。
 */
internal class AutofillIconLruCache<T>(private val maxEntries: Int) {
    private val entries = object : LinkedHashMap<String, T>(INITIAL_CAPACITY, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>?): Boolean =
            size > maxEntries
    }

    fun get(key: String): T? = synchronized(entries) { entries[key] }

    fun put(key: String, value: T) {
        synchronized(entries) { entries[key] = value }
    }

    val size: Int get() = synchronized(entries) { entries.size }

    private companion object {
        const val INITIAL_CAPACITY = 32
        const val LOAD_FACTOR = 0.75f
    }
}

/** 面板明暗由系统配置决定，不是 App 主题（见 `autofill_dataset_item.xml` 文件头）。 */
private fun backdropColor(context: Context): Int {
    val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    return if (night == Configuration.UI_MODE_NIGHT_YES) ICON_BACKDROP_DARK else ICON_BACKDROP_LIGHT
}

/**
 * 从 Coil **磁盘缓存**里同步取图标位图；未命中 / 任何异常都返回 null（走字母头像）。
 *
 * ⚠️ 只查缓存，**不发起网络请求**：填充响应卡在系统超时上，为一枚 24dp 图标去联网不值。
 */
@OptIn(ExperimentalCoilApi::class)
private fun readCachedIcon(context: Context, url: String): Bitmap? = runCatching {
    val snapshot = context.imageLoader.diskCache?.openSnapshot(url) ?: return null
    snapshot.use { BitmapFactory.decodeFile(it.data.toFile().absolutePath) }
}.getOrNull()

/** 把任意尺寸图标裁成圆形（居中裁剪，垫 [backdrop] 底）。 */
private fun circular(src: Bitmap, size: Int, backdrop: Int): Bitmap {
    val out = createBitmap(size, size)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val radius = size / 2f
    paint.color = backdrop
    canvas.drawCircle(radius, radius, radius, paint)

    val path = Path().apply { addOval(RectF(0f, 0f, size.toFloat(), size.toFloat()), Path.Direction.CW) }
    canvas.save()
    canvas.clipPath(path)
    // 居中裁剪（CENTER_CROP）：按较大边等比缩放，避免图标被拉扁。
    val scale = maxOf(size.toFloat() / src.width, size.toFloat() / src.height)
    val w = src.width * scale
    val h = src.height * scale
    val dst = RectF((size - w) / 2, (size - h) / 2, (size + w) / 2, (size + h) / 2)
    canvas.drawBitmap(src, null, dst, paint)
    canvas.restore()
    return out
}

/** 本地绘制的字母头像：圆底 + 白色首字母（RemoteViews 里最可靠的「个性 logo」）。 */
private fun letterAvatar(title: String, category: FillCategory, size: Int): Bitmap {
    val out = createBitmap(size, size)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val radius = size / 2f
    paint.color = avatarColor(title, category)
    canvas.drawCircle(radius, radius, radius, paint)

    val letter = title.trim().firstOrNull()?.uppercaseChar()?.toString()
        ?: fallbackLetter(category)
    paint.color = Color.WHITE
    paint.textAlign = Paint.Align.CENTER
    paint.textSize = size * LETTER_SCALE
    paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val baseline = radius - (paint.descent() + paint.ascent()) / 2
    canvas.drawText(letter, radius, baseline, paint)
    return out
}

private fun avatarColor(title: String, category: FillCategory): Int = when (category) {
    FillCategory.CARD -> CARD_COLOR
    FillCategory.IDENTITY -> IDENTITY_COLOR
    FillCategory.LOGIN -> AVATAR_COLORS[abs(title.hashCode()) % AVATAR_COLORS.size]
}

private fun fallbackLetter(category: FillCategory): String = when (category) {
    FillCategory.CARD -> "C"
    FillCategory.IDENTITY -> "I"
    FillCategory.LOGIN -> "?"
}
