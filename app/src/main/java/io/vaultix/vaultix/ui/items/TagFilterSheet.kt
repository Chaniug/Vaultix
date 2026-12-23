/*
 * Vaultix — app:ui:items
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the
 * terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 标签筛选弹层（Phase 4 · 2026-12-23）。
 *
 * 壳沿用 `DisplayOptionsSheet`（Bastion GPL-3.0 的 ModalBottomSheet 结构）：
 *   - `ModalBottomSheet(skipPartiallyExpanded = true)` + 大标题；
 *   - 选完先 `hide()` 再落盘（避免选中态在关闭动画里跳一下）；
 *   - 标签是**开放集合**：用 `FlowRow` 自动换行 + 搜索框，不做横向长 chip 行；
 *     禁用 `LazyVerticalGrid`（嵌套滚动）+ 整层 `verticalScroll` 与弹层配合。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * 按标签筛选的底部弹层。
 *
 * @param tags 标签 + 条目数，已按「次数降序 → 名称」排好（[tagFilterOptions]）。
 * @param selected 当前选中的标签（`null` = 不限）。
 * @param onSelect 选中回调；点已选中的标签 / 「不限标签」传 `null`（清除标签筛选）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TagFilterSheet(
    tags: List<Pair<String, Int>>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }

    fun pick(tag: String?) {
        scope.launch {
            if (sheetState.isVisible) sheetState.hide()
            onDismiss()
            onSelect(tag)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl)
                .padding(bottom = Spacing.xl)
                .navigationBarsPadding(),
        ) {
            Text(
                text = stringResource(R.string.items_tag_filter_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(vertical = Spacing.lg),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.items_tag_filter_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.md))
            val filtered = tags.filter { (tag, _) ->
                query.isBlank() || tag.contains(query.trim(), ignoreCase = true)
            }
            if (filtered.isEmpty()) {
                Text(
                    text = stringResource(
                        if (tags.isEmpty()) R.string.items_tag_filter_none
                        else R.string.items_tag_filter_empty,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    filtered.forEach { (tag, count) ->
                        val isSelected = tag == selected
                        FilterChip(
                            selected = isSelected,
                            onClick = { pick(if (isSelected) null else tag) },
                            label = { Text("$tag $count") },
                            leadingIcon = if (isSelected) {
                                { Icon(Icons.Filled.Check, contentDescription = null) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(Spacing.md))
            TextButton(
                onClick = { pick(null) },
                enabled = selected != null,
            ) {
                Text(stringResource(R.string.items_tag_filter_clear))
            }
        }
    }
}
