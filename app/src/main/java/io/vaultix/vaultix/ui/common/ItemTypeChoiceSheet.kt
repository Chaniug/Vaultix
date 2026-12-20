/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.vaultix.model.VaultItemType
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize

/**
 * 类型选择弹层（2026-12-19 方案 B：归属条上的类型筹码是**唯一**入口）。
 *
 * ## 为什么从表单里搬出来
 *
 * 此前表单里是「当前类型卡片 + 『更换类型』按钮」两个控件干同一件事（都打开本弹层），
 * 横向多占 ~120dp；下方还常驻两行灰字说明（`item_type_locked_hint` /
 * `item_type_kdbx_hint`），首屏最多被它们吃掉 32dp。
 * 说明搬进弹层后，**要看规则的人点进来才看**，不填类型的人不必每次都读一遍。
 *
 * ⚠️ 「创建后不可更改」这句必须留在**用户选择类型的那一刻**能看到的地方（C4）。
 *    它不是装饰：编辑态找不到类型选择器时，这句话是唯一的解释。
 *    `ItemFormLayoutRulesTest` 已同步改成扫描本文件，断言没有被删掉。
 *
 * ⚠️ 独立文件：`ItemFormDialog` 已贴 detekt `LongMethod` 上限，且同文件私有函数的
 *    圈复杂度会累加进调用方 —— 弹层与卡片留在那个文件里会把 `ItemFormBody` 顶红。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TypeChoiceSheet(
    choices: List<FormTypeChoice>,
    selected: FormTypeChoice,
    onSelect: (FormTypeChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
        ) {
            SectionLabel(text = stringResource(R.string.item_field_type), icon = Icons.Filled.Category)
            Spacer(Modifier.height(Spacing.xs))
            TypeSheetHints(choices)
            Spacer(Modifier.height(Spacing.md))
            choices.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    row.forEach { choice ->
                        TypeChoiceCard(
                            choice = choice,
                            selected = choice == selected,
                            onSelect = { onSelect(choice) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(Spacing.sm))
            }
        }
    }
}

/**
 * 弹层顶部的两句规则说明。
 *
 * KDBX 那句只在**筹码被裁剪过**时出现：否则用户看到只有两枚会以为「功能没做完」，
 * 而不是「这个库只支持这两种」。
 */
@Composable
private fun TypeSheetHints(choices: List<FormTypeChoice>) {
    Text(
        text = stringResource(R.string.item_type_locked_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (choices.size < VaultItemType.entries.size + 2) {
        Text(
            text = stringResource(R.string.item_type_kdbx_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 类型筹码卡片（方案 B，2026-12-09 用户拍板）：图标在上、文字在下，56dp 高大卡片。
 *
 * 按下反馈：手指按下 → 卡片缩小到 0.94 + 底色变主色浅调 + 边框变主色；抬起即选中。
 * 用 [detectTapGestures] 的 onPress + tryAwaitRelease 实现「按下立刻有反馈」，
 * 而不是等抬起才变色——后者在系统里手感是"迟钝"。
 */
@Composable
private fun TypeChoiceCard(
    choice: FormTypeChoice,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pressed by remember { mutableStateOf(false) }
    // 2026-12-20：每类自己的语义色（未选中 = 浅底 + 强调色字/图标；选中 = 强调色满底 +
    // onContent 反白）。选中的那枚不再统一吃 primary，一眼能看出"我选的是哪种"。
    val palette = paletteFor(choice)
    val container = if (selected) palette.content else palette.container
    val content = if (selected) palette.onContent else palette.content
    Card(
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        shape = RoundedCornerShape(TYPE_CARD_CORNER),
        border = if (pressed && !selected) BorderStroke(PRESSED_BORDER, palette.content) else null,
        modifier = modifier
            .heightIn(min = TYPE_CARD_MIN_HEIGHT)
            .graphicsLayer {
                val scale = if (pressed) PRESS_SCALE else 1f
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        val released = tryAwaitRelease()
                        pressed = false
                        if (released) onSelect()
                    },
                )
            },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm, horizontal = Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = choiceIcon(choice),
                contentDescription = null,
                modifier = Modifier.size(UiSize.InlineIcon),
            )
            Spacer(Modifier.height(2.dp))
            // 2026-12-20 实机反馈「类型如果字数多了的话，也没有完整显示，字都被遮住了」：
            // 原 `maxLines = 1` 没写 overflow，默认是 Clip ⇒ 大字重/大字号下直接切字。
            // 现在允许两行居中换行，极端情况走省略号，绝不再硬裁。
            Text(
                text = stringResource(choice.labelRes()),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 类型卡片的圆角与最小高度（与 2026-12-09 真机验收过的手感一致，不动）。 */
private val TYPE_CARD_CORNER = 14.dp
private val TYPE_CARD_MIN_HEIGHT = 56.dp

/** 按下时的缩放比（原值 0.94f，命名后便于 grep 与复用）。 */
private const val PRESS_SCALE = 0.94f

/** 未选中按下时的描边粗细：只提示"按到了"，不改底色（底色是类型身份，不能闪）。 */
private val PRESSED_BORDER = 1.5.dp

/** 类型筹码 → 图标（与详情页 / 归属条保持同一套语义）。 */
internal fun choiceIcon(choice: FormTypeChoice): ImageVector = when (choice) {
    is FormTypeChoice.Real -> when (choice.type) {
        VaultItemType.Login -> Icons.Filled.Key
        VaultItemType.SecureNote -> Icons.AutoMirrored.Filled.Notes
        VaultItemType.Card -> Icons.Filled.CreditCard
        VaultItemType.Identity -> Icons.Filled.Person
        VaultItemType.SshKey -> Icons.Filled.Language
    }
    FormTypeChoice.Wifi -> Icons.Filled.Wifi
    FormTypeChoice.Barcode -> Icons.Filled.QrCode2
}
