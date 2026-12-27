/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.ui.common

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * 新建表单里的「保存到库」多选区（条目 / 验证码 / 通行密钥三处共用）。
 *
 * - 只有**一个库**时不显示（没有可选意义，也不给现有布局添任何变化）；
 * - 有多个库时列出全部库：未解锁的库置灰并标「（未解锁）」，让用户知道为什么不能选
 *   （而不是只显示一个孤零零的当前库，让人以为其它库不存在）；
 * - 已解锁的库是多选筹码（FilterChip），默认只勾当前库；至少保留一个勾选；
 * - 勾了 **≥2 个库**时才在下方说明语义（各库独立副本，之后修改/删除互不影响）——
 *   只勾一个库时那句话没有指代对象（2026-12-19 C2）。
 *
 * 抽到独立文件：ItemFormDialog / TotpCodesScreen / PasskeyCreateActivity 三处都要用，
 * 且它们各自已被 detekt 门禁盯得很紧，不能再复制三份。
 * 2026-12-19 方案 B 起，条目表单不再平铺本区，而是把它放进 [VaultTargetSheet]；
 * 验证码与通行密钥两处仍平铺 —— 它们的表单短，没有首屏被顶掉的问题。
 */
@Composable
fun SaveTargetSection(
    targets: List<SaveTargetVault>,
    selectedIds: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 已解锁但**本次不能作为目标**的库（例如通行密钥要写「同一条目」，而该库里
     * 匹配不到或匹配到多条）。置灰不可勾，原因由 [notes] 说明 —— 不能让用户勾了却没写。
     */
    blockedIds: Set<String> = emptySet(),
    /** 逐库补充说明（调用方组装好的整句，组件只负责显示）。 */
    notes: List<String> = emptyList(),
    /** 底部语义说明；默认「各库独立副本」，通行密钥写同一条目时由调用方换一句。 */
    hintRes: Int = R.string.save_target_hint,
) {
    if (targets.size <= 1) return
    Column(modifier = modifier.fillMaxWidth()) {
        SectionLabel(text = stringResource(R.string.save_target_label), icon = Icons.Filled.Save)
        Spacer(Modifier.height(Spacing.sm))
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            targets.forEach { vault ->
                val pickable = vault.selectable && vault.id !in blockedIds
                FilterChip(
                    selected = pickable && vault.id in selectedIds,
                    enabled = pickable,
                    onClick = { onSelectionChange(toggleSaveTarget(selectedIds, vault.id, targets)) },
                    label = {
                        Text(
                            text = if (vault.selectable) {
                                vault.name
                            } else {
                                stringResource(R.string.save_target_vault_locked, vault.name)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        // C2（2026-12-19）：语义说明**只在真的勾了 ≥2 个库时**出现。
        // 只勾一个库时「各库各存一份独立副本」这句话没有指代对象，纯属每次都占 32dp；
        // 而勾第二个库的那一刻，正是用户需要知道"这是两份独立副本"的时刻。
        if (selectedIds.size > 1) {
            Text(
                text = stringResource(hintRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        notes.forEach { note ->
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Spacing.md))
    }
}

/**
 * 记住「保存到库」的勾选（条目表单 / 验证码表单共用同一份实现）。
 *
 * - 空列表 = 用户还没手动改过 ⇒ 跟随默认（只勾当前库）；一旦勾选就持久成本次选择，
 *   旋转屏幕 / 进程重建后不丢（`rememberSaveable` 存 `List<String>`，不用泛型 Set 的自动 saver）；
 * - [resetKey] 传表单的 `initial`（或验证码的 `entry`）：换一份数据重新打开时选择重置。
 *
 * 抽成助手而不是在两个表单里各写一遍：两处都贴着 detekt `LongMethod` 上限，
 * 且「默认只勾当前库」这条口径必须只有一个真源。
 */
@Composable
fun rememberSaveTargetSelection(
    targets: List<SaveTargetVault>,
    currentVaultId: String?,
    resetKey: Any? = Unit,
): SaveTargetSelectionState {
    var chosenIds by rememberSaveable(resetKey) { mutableStateOf(emptyList<String>()) }
    val selectedIds = chosenIds.takeIf { it.isNotEmpty() }?.toSet()
        ?: defaultSaveTargetIds(targets, currentVaultId)
    return remember(targets, selectedIds) {
        SaveTargetSelectionState(targets, selectedIds) { chosenIds = it.toList() }
    }
}

/** 多库保存全部成功时的提示文案（「已保存到「A、B」」）。 */
fun multiVaultSavedMessage(context: Context, vaultNames: List<String>): String =
    context.getString(R.string.save_target_saved, joinVaultNames(context, vaultNames))

/** 多库保存部分成功时的提示文案（必须把失败的库与原因说出来，不静默）。 */
fun multiVaultPartialMessage(
    context: Context,
    savedVaultNames: List<String>,
    failed: List<VaultWriteFailure>,
): String = context.getString(
    R.string.save_target_partial,
    joinVaultNames(context, savedVaultNames),
    multiVaultFailureMessage(context, failed),
)

/** 逐库列出「「库名」保存失败：原因」，各条之间用顿号/分号分隔。 */
fun multiVaultFailureMessage(context: Context, failed: List<VaultWriteFailure>): String {
    val unknown = context.getString(R.string.error_unknown_no_detail)
    val separator = context.getString(R.string.save_target_name_separator)
    return failed.joinToString(separator) { failure ->
        context.getString(
            R.string.save_target_vault_failed,
            failure.vaultName,
            failure.reasonRes?.let { context.getString(it) }
                ?: failure.reason?.takeIf { it.isNotBlank() } ?: unknown,
        )
    }
}

private fun joinVaultNames(context: Context, names: List<String>): String =
    names.joinToString(context.getString(R.string.save_target_name_separator))
