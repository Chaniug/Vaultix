/*
 * Vaultix — app:ui:settings
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 界面结构对齐 Bitwarden 官方 Android 客户端「设置 → 导出密码库 / 导入数据」：
 *   - 导出：格式说明 → 文件密码 + 确认 → 「导出」按钮 → 确认框 → SAF 保存；
 *   - 导入：选文件 → 文件密码 → 「解密并预览」→ 条目 / 文件夹计数 → 「确认导入」。
 * 复用设置页既有的 `SettingsGroupTitle` / `SettingsRow` 组件，保持二级页视觉一致。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.ui.settings

import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.vaultix.domain.ExportFormat
import io.vaultix.domain.ImportPlan
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.common.DialogOutlinedActionButton
import io.vaultix.vaultix.ui.common.PRIMARY_ACTION_HEIGHT
import io.vaultix.vaultix.ui.common.readAllBytes
import io.vaultix.vaultix.ui.common.writeBytes
import io.vaultix.vaultix.ui.glass.rememberSubpageTopBlur
import io.vaultix.vaultix.ui.glass.subpageTopBarBackground
import io.vaultix.vaultix.ui.glass.subpageTopBarColors
import io.vaultix.vaultix.ui.glass.subpageTopBlurSource
import io.vaultix.vaultix.ui.glass.topBarContentPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner

/** 导出文件 MIME：JSON（SAF 保存对话框据此给默认扩展名）。 */
private const val JSON_MIME = "application/json"

/** 导出形态胶囊的轨道内边距（3 × 2 + [SEGMENT_HEIGHT] 42 = 48dp 触摸高度）。 */
private val SEGMENT_TRACK_INSET = 3.dp

/** 相邻分段之间的间隙。 */
private val SEGMENT_GAP = 2.dp

/** 单个分段的净高度。 */
private val SEGMENT_HEIGHT = 42.dp

/** 导出中禁用选择器时的整体透明度。 */
private const val SEGMENT_DISABLED_ALPHA = 0.45f

/**
 * 通配 MIME：加密导出文件不一定被系统登记为 JSON（用户改过后缀 / 下载器标记），
 * 选文件时放行任意类型，格式合法性由解密阶段判定。
 */
private const val ANY_MIME = "*/*"

/**
 * 导入与导出二级页（设置首页「数据管理 → 导入 / 导出」进入）。
 *
 * SAF 读 / 写都由本页持有（ViewModel 不碰文件系统，只收发字符串，
 * 对齐 Docs/09：data 层与业务层都不直接接触磁盘路径）。
 *
 * @param onOpenConversion 页首「格式转换」入口（JSON ⇄ KDBX 互转，施工单 W5）——
 *   与导入 / 导出**语义正交**：那两条是「本库 ⇄ Bitwarden 备份」，这一条是
 *   「Bitwarden 加密 JSON ⇄ .kdbx 文件」，后者不碰任何库的解锁状态。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportExportScreen(
    onBack: () -> Unit,
    onOpenConversion: () -> Unit = {},
    viewModel: ImportExportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showExportConfirm by rememberSaveable { mutableStateOf(false) }
    // SAF 读写需要跨 launcher 回调传递的文件内容（纯内存态；进程重建后需重导 / 重选）。
    var pendingExportContent by remember { mutableStateOf<String?>(null) }
    var importFileContent by remember { mutableStateOf<String?>(null) }

    // 导入 / 导出的 SAF 交互副作用（拆出以守住 LongMethod 门禁）。
    val saf = rememberSafHandlers(
        viewModel = viewModel,
        snackbarHostState = snackbarHostState,
        pendingExportContent = { pendingExportContent },
        onPendingExportContent = { pendingExportContent = it },
        onImportFileContent = { importFileContent = it },
    )

    val topBlur = rememberSubpageTopBlur()
    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.subpageTopBarBackground(topBlur),
                colors = subpageTopBarColors(topBlur),
                title = { Text(stringResource(R.string.import_export_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .subpageTopBlurSource(topBlur)
                .verticalScroll(rememberScrollState())
                .padding(topBarContentPadding(padding))
                .imePadding()
                .padding(bottom = Spacing.xxl),
        ) {
            // ⚠️ 2026-11-10：这一行 `Spacing.sm` 是**必需**的，不是凑数。
            //   二级页的 Scaffold 已消费掉顶栏让出的 inset，内容是贴顶栏下沿开始画的；
            //   而本页首元素要么是不带外边距的 SettingsGroupCard，要么是裸 Text
            //   ⇒ 少这一行就有 0dp 上留白，与「自动填充」「权限管理」两页的 8dp 对不齐，
            //   同一层级的页面换一页就"顶上去一截"。自动填充 / 权限两页靠
            //   AutofillStatusCard / PermissionStatusCard 自带的 vertical = md 撑出边距，
            //   本页没有那张卡，只能自己补。
            Spacer(Modifier.height(Spacing.sm))
            // 页首入口：格式转换（JSON ⇄ KDBX）。放在最前是因为它是「换格式」
            // （与任何库无关），而下面的导入 / 导出都作用于当前活跃库 ——
            // 两类操作的先验条件不同，混排会让用户拿错文件。
            SettingsGroupCard {
                SettingsRow(
                    icon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null) },
                    title = stringResource(R.string.conversion_entry),
                    subtitle = stringResource(R.string.conversion_entry_desc),
                    onClick = onOpenConversion,
                )
            }

            Spacer(Modifier.height(Spacing.sm))

            ExportSection(
                state = state,
                onPasswordChange = viewModel::onExportPasswordChange,
                onConfirmChange = viewModel::onExportPasswordConfirmChange,
                onToggleVisible = viewModel::onExportPasswordVisibleChange,
                onFormatChange = viewModel::onExportFormatChange,
                onExportClick = { showExportConfirm = true },
            )

            Spacer(Modifier.height(Spacing.sm))

            ImportSection(
                state = state,
                onPickFile = {
                    importFileContent = null
                    saf.launch(arrayOf(JSON_MIME, ANY_MIME))
                },
                onPasswordChange = viewModel::onImportPasswordChange,
                onToggleVisible = viewModel::onImportPasswordVisibleChange,
                onDecrypt = { importFileContent?.let { viewModel.decryptForPreview(it) } },
                onApply = viewModel::applyImport,
                onClearPreview = viewModel::clearPreview,
            )

            // 错误提示（分类文案）
            state.error?.let { kind ->
                ErrorCard(kind = kind, detail = state.errorDetail)
            }
        }
    }

    if (showExportConfirm) {
        // 明文导出走独立的**强警告**确认框（2026-12-23 A2）：文案点明「不含任何加密」，
        // 确认按钮写「仍要导出」而不是「导出」——故意让用户多读一眼。
        val plain = state.exportFormat.isPlain
        AlertDialog(
            onDismissRequest = { showExportConfirm = false },
            icon = { Icon(Icons.Filled.Upload, contentDescription = null) },
            title = {
                Text(
                    stringResource(
                        if (plain) R.string.export_plain_confirm_title
                        else R.string.export_confirm_title,
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        if (plain) R.string.export_plain_confirm_body
                        else R.string.export_confirm_body,
                    ),
                )
            },
            // ★ 2026-11-10：动作按钮统一走共用组件（#284 订正：规格单点真源；
            //   旧「intrinsic 缩进撑宽 / 逐字竖排」归因已被反编译证伪）。
            confirmButton = {
                DialogOutlinedActionButton(
                    text = stringResource(
                        if (plain) R.string.export_plain_confirm_action
                        else R.string.export_button,
                    ),
                    onClick = {
                        showExportConfirm = false
                        viewModel.export()
                    },
                )
            },
            dismissButton = {
                DialogOutlinedActionButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showExportConfirm = false },
                )
            },
        )
    }
}

/**
 * 装配导入 / 导出的 SAF 副作用：导出走 [ActivityResultContracts.CreateDocument] 保存，
 * 导入走 [ActivityResultContracts.OpenDocument] 读取；文件内容经回调与宿主共享。
 *
 * 拆成独立 composable 纯粹为了守住 [ImportExportScreen] 的 `LongMethod` 门禁。
 * 返回「打开文件」启动器（导出保存的启动器在内部事件流里自行 launch）。
 */
@Composable
private fun rememberSafHandlers(
    viewModel: ImportExportViewModel,
    snackbarHostState: SnackbarHostState,
    pendingExportContent: () -> String?,
    onPendingExportContent: (String?) -> Unit,
    onImportFileContent: (String?) -> Unit,
): ManagedActivityResultLauncher<Array<String>, Uri?> {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // SAF 保存（导出）：拿到目标 URI 后把内容写进去。
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(JSON_MIME),
    ) { uri ->
        val content = pendingExportContent()
        if (uri == null || content == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                writeBytes(context, uri, content.toByteArray(Charsets.UTF_8))
            }
            onPendingExportContent(null)
            if (ok) {
                viewModel.onExportFileSaved()
            } else {
                snackbarHostState.showSnackbar(resources.getString(R.string.export_failed, ""))
            }
        }
    }

    // SAF 打开（导入）：选中后由 UI 读全文交给 ViewModel 解密。
    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.onImportFilePicked(context, uri)
        scope.launch {
            val content = withContext(Dispatchers.IO) {
                readAllBytes(context, uri)?.toString(Charsets.UTF_8)
            }
            if (content != null) {
                onImportFileContent(content)
            } else {
                snackbarHostState.showSnackbar(resources.getString(R.string.import_error_malformed))
            }
        }
    }

    // 事件收集：导出落盘 / 导入完成 → Snackbar。
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ImportExportViewModel.Event.SaveExportFile -> {
                    onPendingExportContent(event.content)
                    saveLauncher.launch(event.fileName)
                }
                ImportExportViewModel.Event.ExportDone ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.export_success))
                is ImportExportViewModel.Event.ImportDone ->
                    snackbarHostState.showSnackbar(
                        if (event.result.skipped == 0) {
                            resources.getString(R.string.import_success, event.result.written)
                        } else {
                            resources.getString(
                                R.string.import_success_with_skips,
                                event.result.written,
                                event.result.skipped,
                                event.result.duplicateExisting,
                                event.result.duplicateInFile,
                                event.result.unsupported,
                                event.result.failed,
                            )
                        },
                    )
            }
        }
    }

    return openLauncher
}

// ---- 分区组件（导出 / 导入 / 预览 / 错误），全部拆出以守住 LongMethod 门禁 ----

/** 导出分区：说明 + 文件密码 + 确认 + 导出按钮。 */
@Composable
private fun ExportSection(
    state: ImportExportViewModel.UiState,
    onPasswordChange: (String) -> Unit,
    onConfirmChange: (String) -> Unit,
    onToggleVisible: (Boolean) -> Unit,
    onFormatChange: (ExportFormat) -> Unit,
    onExportClick: () -> Unit,
) {
    SettingsGroupTitle(stringResource(R.string.export_title))
    SettingsSectionDesc(stringResource(R.string.export_subtitle))
    ExportFormatPicker(
        selected = state.exportFormat,
        onSelect = onFormatChange,
        enabled = !state.exporting,
    )
    when (state.exportFormat) {
        ExportFormat.ENCRYPTED ->
            ExportFormatHint(stringResource(R.string.export_encrypted_hint))
        ExportFormat.BITWARDEN_COMPATIBLE ->
            ExportFormatHint(stringResource(R.string.export_compat_hint))
        ExportFormat.PLAIN_JSON ->
            ExportFormatHint(
                stringResource(R.string.export_format_plain_hint),
                emphasize = true,
            )
    }
    if (state.exportFormat.needsPassword) {
        ExportPasswordFields(
            state = state,
            onPasswordChange = onPasswordChange,
            onConfirmChange = onConfirmChange,
            onToggleVisible = onToggleVisible,
        )
    }
    ActionButton(
        text = stringResource(R.string.export_button),
        icon = Icons.Filled.Upload,
        enabled = state.canExport,
        busy = state.exporting,
        busyText = stringResource(R.string.export_in_progress),
        onClick = onExportClick,
    )
}

/**
 * 导出形态三选一：**等宽胶囊分段**（2026-12-23 重写）。
 *
 * ## 为什么不用 M3 `SingleChoiceSegmentedButtonRow`
 *
 * 三项里「Bitwarden 兼容模式」是长标签：在 360dp 宽的屏上三等分放不下，M3 组件
 * 会把选中项的 label 折成两行、选中块随之撑高，**溢出胶囊轨道**（真机截图里中间
 * 那格变成比轨道高一截的矩形，勾号压在字上）。M3 的修复口径是"缩短标签"，
 * 所以这里同时把文案压到 2~4 字（完整名称进下方说明），并自绘等宽分段：
 * - 每段 `weight(1f)` 等宽、`labelLarge` 单行（`softWrap = false` + 省略兜底）；
 * - 轨道高度 = 净高 42dp + 上下内边距 3dp × 2 = **48dp**（触摸目标达标）；
 * - 选中色**瞬切**（不渐变）：与底栏 pill 同一教训 —— 两个分段同时渐变会闪；
 * - 语义补 `selectableGroup` + `Role.RadioButton`，读屏归入一组单选。
 *
 * 「加密」在首位 = 默认；形态切换不改变密码输入内容（切到明文时 ViewModel 会清空
 * 两份密码，切回需重输——见 `ImportExportViewModel.onExportFormatChange`）。
 */
@Composable
private fun ExportFormatPicker(
    selected: ExportFormat,
    onSelect: (ExportFormat) -> Unit,
    enabled: Boolean,
) {
    val formats = ExportFormat.entries
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            .clip(VaultixCorner.Pill)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(SEGMENT_TRACK_INSET)
            .selectableGroup()
            .alpha(if (enabled) 1f else SEGMENT_DISABLED_ALPHA),
        horizontalArrangement = Arrangement.spacedBy(SEGMENT_GAP),
    ) {
        formats.forEach { format ->
            val isSelected = selected == format
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = SEGMENT_HEIGHT)
                    .clip(VaultixCorner.Pill)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    )
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onSelect(format) },
                    )
                    .padding(horizontal = Spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(format.labelRes()),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** 导出形态的本地化短标签。 */
private fun ExportFormat.labelRes(): Int = when (this) {
    ExportFormat.ENCRYPTED -> R.string.export_format_encrypted
    ExportFormat.BITWARDEN_COMPATIBLE -> R.string.export_format_compat
    ExportFormat.PLAIN_JSON -> R.string.export_format_plain
}

/**
 * 当前选中形态的说明。普通形态一行灰字；明文是**安全警告**，升级成
 * `errorContainer` 圆角提示卡（带警示图标）而不是仅仅把文字染红 ——
 * 提示卡和设置页的 `AutoLockHintCard` 同一语言，长文案也不会淹没在正文里。
 */
@Composable
private fun ExportFormatHint(text: String, emphasize: Boolean = false) {
    if (emphasize) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
            shape = VaultixCorner.Small,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
            ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(UiSize.InlineIcon),
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    } else {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        )
    }
}

/** 需要文件密码的两种形态共用的密码两联输入（明文形态整组隐藏）。 */
@Composable
private fun ExportPasswordFields(
    state: ImportExportViewModel.UiState,
    onPasswordChange: (String) -> Unit,
    onConfirmChange: (String) -> Unit,
    onToggleVisible: (Boolean) -> Unit,
) {
    PasswordField(
        value = state.exportPassword,
        onValueChange = onPasswordChange,
        label = stringResource(R.string.export_password_label),
        visible = state.exportPasswordVisible,
        onToggleVisible = onToggleVisible,
        imeAction = ImeAction.Next,
    )
    PasswordField(
        value = state.exportPasswordConfirm,
        onValueChange = onConfirmChange,
        label = stringResource(R.string.export_password_confirm_label),
        visible = state.exportPasswordVisible,
        onToggleVisible = onToggleVisible,
        imeAction = ImeAction.Done,
    )
    // 两次不一致时给出即时提示（非阻塞：只有点了导出才真正拦截）。
    if (state.exportPassword.isNotEmpty() &&
        state.exportPassword.length < ImportExportViewModel.UiState.MIN_PASSWORD_LENGTH
    ) {
        FieldHint(stringResource(R.string.export_password_too_weak))
    } else if (state.exportPassword.isNotEmpty() &&
        state.exportPasswordConfirm.isNotEmpty() &&
        state.exportPassword != state.exportPasswordConfirm
    ) {
        FieldHint(stringResource(R.string.export_password_mismatch))
    }
}

/** 导入分区：选文件 → 密码 → 解密预览 → 确认导入。 */
@Composable
private fun ImportSection(
    state: ImportExportViewModel.UiState,
    onPickFile: () -> Unit,
    onPasswordChange: (String) -> Unit,
    onToggleVisible: (Boolean) -> Unit,
    onDecrypt: () -> Unit,
    onApply: () -> Unit,
    onClearPreview: () -> Unit,
) {
    // ★ 2026-11-05：导入是**不可撤销的批量写**（注释自己承认了），此前却只有一张
    //   预览卡 + 一个按钮；预览滚出视口后点「确认导入」，用户看不到将发生什么。
    //   ⇒ 落锤前再弹一次，正文复述后果。导出那一侧早就有完整确认框，这里补齐对称。
    var showApplyConfirm by rememberSaveable { mutableStateOf(false) }
    if (showApplyConfirm) {
        AlertDialog(
            onDismissRequest = { showApplyConfirm = false },
            title = { Text(stringResource(R.string.import_confirm_title)) },
            text = { Text(stringResource(R.string.import_confirm_body)) },
            confirmButton = {
                DialogOutlinedActionButton(
                    text = stringResource(R.string.import_confirm),
                    onClick = {
                        showApplyConfirm = false
                        onApply()
                    },
                )
            },
            dismissButton = {
                DialogOutlinedActionButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showApplyConfirm = false },
                )
            },
        )
    }
    SettingsGroupTitle(stringResource(R.string.import_title))
    SettingsSectionDesc(stringResource(R.string.import_subtitle))

    val preview = state.importPreview
    if (preview == null) {
        // 第一步：选文件
        SettingsGroupCard {
            SettingsRow(
                icon = { Icon(Icons.Filled.FileOpen, contentDescription = null) },
                title = stringResource(R.string.import_pick_file),
                subtitle = if (state.importFileName.isNotEmpty()) {
                    stringResource(R.string.import_file_picked, state.importFileName)
                } else {
                    null
                },
                onClick = if (state.decoding) null else onPickFile,
            )
        }
        // 第二步：文件密码 + 解密预览
        PasswordField(
            value = state.importPassword,
            onValueChange = onPasswordChange,
            label = stringResource(R.string.import_password_label),
            visible = state.importPasswordVisible,
            onToggleVisible = onToggleVisible,
            imeAction = ImeAction.Done,
        )
        ActionButton(
            text = stringResource(R.string.import_decrypt),
            icon = Icons.Filled.Download,
            enabled = state.canDecrypt,
            busy = state.decoding,
            busyText = stringResource(R.string.import_in_progress),
            onClick = onDecrypt,
        )
    } else {
        // 第三步：预览 + 确认导入
        PreviewCard(
            itemCount = preview.items.size,
            folderCount = preview.folders.size,
            plan = state.importPlan,
            allDuplicated = state.allDuplicated,
        )
        ActionButton(
            text = stringResource(R.string.import_confirm),
            icon = Icons.Filled.Description,
            enabled = state.canApply,
            busy = state.importing,
            busyText = stringResource(R.string.import_in_progress),
            onClick = { showApplyConfirm = true },
        )
        OutlinedButton(
            onClick = onClearPreview,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
                .heightIn(min = PRIMARY_ACTION_HEIGHT),
        ) {
            Text(stringResource(R.string.action_cancel))
        }
    }
}

/**
 * 预览卡：文件里有多少条，以及**写进去会发生什么**（新建几条 / 已存在几条）。
 *
 * 为什么必须把"已存在"写出来：导入是不可撤销的批量写。只说"文件里 50 条"而不说
 * "其中 12 条已存在会被跳过"，用户会以为 50 条都进去了（或以为去重把数据吃了）。
 */
@Composable
private fun PreviewCard(
    itemCount: Int,
    folderCount: Int,
    plan: ImportPlan?,
    allDuplicated: Boolean,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Icon(Icons.Filled.Description, contentDescription = null)
                Text(
                    text = stringResource(R.string.import_preview_summary, itemCount, folderCount),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            when {
                // 预演算完之前什么都不说：显示"正在计算"比显示 0 更诚实。
                plan == null -> Text(
                    text = stringResource(R.string.import_plan_pending),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                plan.newItemCount == 0 -> Text(
                    text = if (allDuplicated) {
                        stringResource(R.string.import_plan_all_duplicated, plan.duplicateCount)
                    } else {
                        stringResource(
                            R.string.import_plan_nothing_importable,
                            plan.duplicateCount,
                            plan.duplicateInFileCount,
                            plan.unsupportedCount,
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                plan.duplicateCount == 0 &&
                    plan.duplicateInFileCount == 0 &&
                    plan.unsupportedCount == 0 -> Text(
                    text = stringResource(R.string.import_plan_all_new, plan.newItemCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                plan.duplicateInFileCount == 0 && plan.unsupportedCount == 0 -> Text(
                    text = stringResource(
                        R.string.import_plan_duplicates,
                        plan.newItemCount,
                        plan.duplicateCount,
                        plan.duplicateTitles.joinToString("、"),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Text(
                    text = stringResource(
                        R.string.import_plan_details,
                        plan.newItemCount,
                        plan.duplicateCount,
                        plan.duplicateInFileCount,
                        plan.unsupportedCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (plan != null && plan.newFolderCount > 0) {
                Text(
                    text = stringResource(R.string.import_plan_new_folders, plan.newFolderCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 错误卡片：把分类错误映射为可执行的中文文案。 */
@Composable
private fun ErrorCard(kind: ImportExportViewModel.ErrorKind, detail: String?) {
    val text = when (kind) {
        ImportExportViewModel.ErrorKind.MALFORMED -> stringResource(R.string.import_error_malformed)
        ImportExportViewModel.ErrorKind.WRONG_PASSWORD -> stringResource(R.string.import_error_wrong_password)
        ImportExportViewModel.ErrorKind.UNSUPPORTED_KDF -> stringResource(R.string.import_error_unsupported_kdf)
        ImportExportViewModel.ErrorKind.VAULT_LOCKED -> stringResource(R.string.vault_export_unavailable)
        ImportExportViewModel.ErrorKind.GENERIC -> stringResource(R.string.import_failed, detail.orEmpty())
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(Spacing.lg),
        )
    }
}
