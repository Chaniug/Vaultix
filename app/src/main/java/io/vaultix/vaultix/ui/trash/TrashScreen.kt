package io.vaultix.vaultix.ui.trash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.DialogTextButton
import io.vaultix.vaultix.ui.common.EmptyState
import io.vaultix.vaultix.ui.common.TrashAutoDeleteDialog
import io.vaultix.vaultix.ui.common.itemTypeLabelRes
import io.vaultix.vaultix.ui.theme.Spacing

/**
 * 回收站（Docs/08 S19）：行 = 标题 + 类型徽标 + 自动清理倒计时；
 * 动作 = 恢复 / 永久删除（二次确认）；顶栏 = 自动清理档位设置（即改即生效）。
 * 永久删除后服务端 30 天保留语义不存在——该操作立即不可恢复，文案如实说明。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    onBack: () -> Unit,
    viewModel: TrashViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val trashRows by viewModel.trashRows.collectAsStateWithLifecycle()
    val autoDeleteDays by viewModel.autoDeleteDays.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    var pendingForeverDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var showAutoDeleteDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is TrashViewModel.UiEvent.Restored -> resources.getString(
                    if (event.synced) R.string.trash_restore_synced else R.string.trash_restore_queued,
                )
                is TrashViewModel.UiEvent.DeletedForever -> resources.getString(
                    if (event.synced) R.string.trash_deleted_forever else R.string.trash_delete_queued,
                )
                is TrashViewModel.UiEvent.AutoCleaned ->
                    resources.getString(R.string.trash_auto_cleaned, event.count)
                is TrashViewModel.UiEvent.Failed ->
                    // 兜底理由同 ItemsScreen（见 TrashViewModel.UiEvent.Failed 的 KDoc）。
                    resources.getString(
                        R.string.item_save_failed,
                        event.message ?: resources.getString(R.string.error_unknown_no_detail),
                    )
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.trash_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(onClick = { showAutoDeleteDialog = true }) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.trash_auto_delete_title),
                        )
                    }
                },
                scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(),
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (trashRows.isEmpty()) {
                EmptyTrashState()
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(trashRows, key = { it.item.id }) { row ->
                        TrashRow(
                            row = row,
                            // 只让被操作的那一行禁用按钮，别把整页一起变灰。
                            busy = state.busy && state.activeItemId == row.item.id,
                            onRestore = { viewModel.restore(row.item.id) },
                            onDeleteForever = { pendingForeverDelete = row.item.id },
                        )
                    }
                }
            }
        }
    }

    val deletingItem = trashRows.firstOrNull { it.item.id == pendingForeverDelete }
    if (deletingItem != null) {
        AlertDialog(
            onDismissRequest = { pendingForeverDelete = null },
            title = { Text(stringResource(R.string.trash_delete_forever_title)) },
            text = {
                Text(stringResource(R.string.trash_delete_forever_message, deletingItem.item.title))
            },
            confirmButton = {
                DialogTextButton(
                    text = stringResource(R.string.trash_delete_forever_confirm),
                    contentColor = MaterialTheme.colorScheme.error,
                    enabled = !state.busy,
                    onClick = {
                        pendingForeverDelete = null
                        viewModel.deleteForever(deletingItem.item.id)
                    },
                )
            },
            dismissButton = {
                DialogTextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { pendingForeverDelete = null },
                )
            },
        )
    }

    if (showAutoDeleteDialog) {
        TrashAutoDeleteDialog(
            currentDays = autoDeleteDays,
            onSelect = viewModel::setAutoDeleteDays,
            onDismiss = { showAutoDeleteDialog = false },
        )
    }
}

@Composable
private fun EmptyTrashState() {
    // ★ 2026-10-19：改用统一的 [EmptyState]（审计 §2.6）。
    //   横向边距从 `Spacing.xxl`(32) 收到 24dp —— 与另外 5 处空态一致。
    EmptyState(
        title = stringResource(R.string.trash_empty_title),
        body = stringResource(R.string.trash_empty_body),
    )
}

@Composable
private fun TrashRow(
    row: TrashViewModel.TrashRowUi,
    busy: Boolean,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    top = Spacing.md,
                    bottom = Spacing.md,
                    end = Spacing.xs,
                ),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.item.title.ifBlank { stringResource(R.string.items_item_unnamed) },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(itemTypeLabelRes(row.item.type)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    row.remainingDays?.let { days ->
                        Text(
                            text = remainingLabel(days),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (days == 0) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                TextButton(onClick = onRestore, enabled = !busy) {
                    Text(stringResource(R.string.action_restore))
                }
                IconButton(onClick = onDeleteForever, enabled = !busy) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.trash_delete_forever_title),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(start = Spacing.lg),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )
        }
    }
}

/** 倒计时文案：剩 0 天 = 「即将自动清理」（错误色强调），否则「N 天后自动清理」。 */
@Composable
private fun remainingLabel(days: Int): String =
    if (days == 0) {
        stringResource(R.string.trash_row_expires_today)
    } else {
        stringResource(R.string.trash_row_expires_in, days)
    }
