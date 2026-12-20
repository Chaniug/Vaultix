/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.vaultix.model.VaultItemType

/**
 * 条目类型的**语义配色**（2026-12-20 用户实机反馈：「选择类型的话，每种类型是否考虑
 * 用不同颜色来显示类型的多样呢？」）。
 *
 * ## 为什么不能直接拿 `MaterialTheme.colorScheme` 的 primary/secondary/tertiary
 *
 * 那三组是**主题强调色**，会随「设置 → 强调色档位」与动态取色整体换色 ——
 * 换一次档位，7 种类型会一起变，等于没有类型编码。类型色是**类别色**：
 * 像名片分类一样固定，不跟品牌色走（动态取色开启时同样固定）。
 *
 * ## 为什么有 `onContent` 而不是直接写白色
 *
 * 选中态是「整张卡填 `content` 色 + 前景文字反白」；但深色主题的 `content` 是亮色
 * （例如登录的 `#B4C4F0`），白字压上去对比度只剩 1.6:1。所以每个色调带
 * 三个值：`container`（浅底）、`content`（图标/强调文/选中底）、`onContent`
 * （压在 `content` 上的前景）。
 *
 * ## 色值不是手挑的
 *
 * 全部按 WCAG 2.x 实测（[ItemTypeColorsTest] 逐对钉住）：
 * - 浅色：`content / container ≥ 4.85`，`onContent / content ≥ 6.04`；
 * - 深色：`content / container ≥ 7.03`，`onContent / content ≥ 8.23`。
 * 都过 AA 文本级 4.5:1，且留有余量。改色值前先看那张表的余量，不要凭"柔和"改。
 *
 * ⚠️ 深浅切换判据 = 当前 `surface` 的**亮度**（同 `FullScreenDialogShell`），
 *    不能用 `isSystemInDarkTheme()`：主题模式可被用户强制为深色/浅色，与系统相反时
 *    会挑错一套配色（浅底 + 浅字直接看不清）。
 */
internal data class ItemTypePalette(
    /** 浅色面：未选中卡片底 / 归属条类型格底。 */
    val container: Color,
    /** 强调色：图标、未选中卡片文字、归属条类型格的值文字、选中态卡片底。 */
    val content: Color,
    /** 压在 [content] 上的前景色（选中态卡片的图标与文字）。 */
    val onContent: Color,
)

/** 七种显示项各占一个固定色调（WiFi / 条码虽底层复用 Login / SecureNote，仍是独立色调）。 */
internal enum class ItemTypeTone { Login, SecureNote, Card, Identity, SshKey, Wifi, Barcode }

/** 存储类型 → 色调。 */
internal fun toneOf(type: VaultItemType): ItemTypeTone = when (type) {
    VaultItemType.Login -> ItemTypeTone.Login
    VaultItemType.SecureNote -> ItemTypeTone.SecureNote
    VaultItemType.Card -> ItemTypeTone.Card
    VaultItemType.Identity -> ItemTypeTone.Identity
    VaultItemType.SshKey -> ItemTypeTone.SshKey
}

/** 显示项 → 色调（虚拟筹码 WiFi / 条码不经过 [VaultItemType]）。 */
internal fun toneOf(choice: FormTypeChoice): ItemTypeTone = when (choice) {
    is FormTypeChoice.Real -> toneOf(choice.type)
    FormTypeChoice.Wifi -> ItemTypeTone.Wifi
    FormTypeChoice.Barcode -> ItemTypeTone.Barcode
}

// ---- 浅色（surface ≈ #FDFCFB）：低饱和浅底 + 深强调色 ----------------
private val LightLogin = ItemTypePalette(
    container = Color(0xFFE3E6F2), content = Color(0xFF3B5BC4), onContent = Color(0xFFFFFFFF),
)
private val LightSecureNote = ItemTypePalette(
    container = Color(0xFFF2E9D3), content = Color(0xFF7A5A12), onContent = Color(0xFFFFFFFF),
)
private val LightCard = ItemTypePalette(
    container = Color(0xFFF1E2E6), content = Color(0xFF8C3B54), onContent = Color(0xFFFFFFFF),
)
private val LightIdentity = ItemTypePalette(
    container = Color(0xFFDCECEA), content = Color(0xFF236C66), onContent = Color(0xFFFFFFFF),
)
private val LightSshKey = ItemTypePalette(
    container = Color(0xFFDFEBDD), content = Color(0xFF2E6B3A), onContent = Color(0xFFFFFFFF),
)
private val LightWifi = ItemTypePalette(
    container = Color(0xFFDCEAF3), content = Color(0xFF1F6384), onContent = Color(0xFFFFFFFF),
)
private val LightBarcode = ItemTypePalette(
    container = Color(0xFFE4E6EB), content = Color(0xFF3E4C63), onContent = Color(0xFFFFFFFF),
)

// ---- 深色（surface ≈ #111110）：深底 + 浅强调色 ----------------
private val DarkLogin = ItemTypePalette(
    container = Color(0xFF263257), content = Color(0xFFB4C4F0), onContent = Color(0xFF101B3D),
)
private val DarkSecureNote = ItemTypePalette(
    container = Color(0xFF3B3118), content = Color(0xFFE2C77A), onContent = Color(0xFF33270A),
)
private val DarkCard = ItemTypePalette(
    container = Color(0xFF40252D), content = Color(0xFFE7B3C2), onContent = Color(0xFF3A1620),
)
private val DarkIdentity = ItemTypePalette(
    container = Color(0xFF1E3B39), content = Color(0xFF9AD0C9), onContent = Color(0xFF12302D),
)
private val DarkSshKey = ItemTypePalette(
    container = Color(0xFF223D28), content = Color(0xFFA6D3AD), onContent = Color(0xFF123016),
)
private val DarkWifi = ItemTypePalette(
    container = Color(0xFF1C3646), content = Color(0xFF9CCBE2), onContent = Color(0xFF0F2A38),
)
private val DarkBarcode = ItemTypePalette(
    container = Color(0xFF2A3140), content = Color(0xFFB6C2D6), onContent = Color(0xFF17202E),
)

// 用表而不是双重 `when`：7 个分支 × 深浅两套会顶破 detekt `CyclomaticComplexMethod`(14)。
// 表由 `enum` + 显式 key 构造，漏映射会在类初始化时直接抛异常，不会静默落到错误颜色。
private val LightPalettes: Map<ItemTypeTone, ItemTypePalette> = mapOf(
    ItemTypeTone.Login to LightLogin,
    ItemTypeTone.SecureNote to LightSecureNote,
    ItemTypeTone.Card to LightCard,
    ItemTypeTone.Identity to LightIdentity,
    ItemTypeTone.SshKey to LightSshKey,
    ItemTypeTone.Wifi to LightWifi,
    ItemTypeTone.Barcode to LightBarcode,
)

private val DarkPalettes: Map<ItemTypeTone, ItemTypePalette> = mapOf(
    ItemTypeTone.Login to DarkLogin,
    ItemTypeTone.SecureNote to DarkSecureNote,
    ItemTypeTone.Card to DarkCard,
    ItemTypeTone.Identity to DarkIdentity,
    ItemTypeTone.SshKey to DarkSshKey,
    ItemTypeTone.Wifi to DarkWifi,
    ItemTypeTone.Barcode to DarkBarcode,
)

/** 纯函数版取色（JVM 单测直接验对比度）；`dark` 由调用方按 surface 亮度决定。 */
internal fun itemTypePalette(tone: ItemTypeTone, dark: Boolean): ItemTypePalette =
    (if (dark) DarkPalettes else LightPalettes).getValue(tone)

/** 组合内取当前主题的色调（按 surface 亮度选深浅，不用系统深色标记）。 */
@Composable
@ReadOnlyComposable
internal fun paletteFor(choice: FormTypeChoice): ItemTypePalette {
    val dark = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
    return itemTypePalette(toneOf(choice), dark)
}
