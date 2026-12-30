package io.vaultix.vaultix.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.content.Context
import androidx.core.content.FileProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.common.logging.VaultixLog
import io.vaultix.domain.FolderRepository
import io.vaultix.domain.ItemRepository
import io.vaultix.domain.OrganizationRepository
import kotlinx.coroutines.flow.map
import io.vaultix.domain.VaultRepository
import io.vaultix.domain.VaultSaveOutcome
import io.vaultix.model.VaultAttachment
import io.vaultix.model.KdbxCloudSyncStatus
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultFolder
import io.vaultix.vaultix.ui.common.isSyncUploading
import io.vaultix.vaultix.util.SensitiveCache
import io.vaultix.vaultix.util.VaultixClipboard
import java.io.File
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * 条目详情（Docs/08 S9 最小版）。
 *
 * - 展示与复制走 Room 明文流（[ItemRepository.observeItem]），本地编辑后自动刷新；
 * - 复制经 [VaultixClipboard]（敏感标记 + 按偏好自动清空，UI 提示剩余秒数）；
 * - 编辑 = [ItemRepository.updateItem]；删除 = 软删除（回收站语义）。
 */
@HiltViewModel
class ItemDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val itemRepository: ItemRepository,
    private val vaultRepository: VaultRepository,
    private val prefs: VaultixPreferences,
    private val clipboard: VaultixClipboard,
    private val folderRepository: FolderRepository,
    /** 组织名（只读展示用，2026-10-21）：条目详情里标出"这条是共享库的"。 */
    private val organizationRepository: OrganizationRepository,
    /** 敏感落盘缓存的统一管理处（#193）：附件明文、缩略图都经它定位与清除。 */
    private val sensitiveCache: SensitiveCache,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    val vaultId: String = checkNotNull(savedStateHandle[ARG_VAULT_ID])
    val itemId: String = checkNotNull(savedStateHandle[ARG_ITEM_ID])

    /** 厂商无缝过渡动画开关（用于详情页内「出示二维码 / 条码」是否走全屏亮码 + 系统一镜到底）。 */
    val sharedViewTransitionEnabled: kotlinx.coroutines.flow.Flow<Boolean> = prefs.sharedViewTransitionEnabled

    /**
     * 组织 id → 组织名（未解锁 / 无组织时为空 map，2026-10-21）。
     *
     * ⚠️ **必须声明在 [vaultId] 之后**：Kotlin 属性按声明顺序初始化，
     * 放在前面会读到尚未赋值的 `vaultId`（null / 未初始化）。
     */
    val organizationNames: StateFlow<Map<String, String>> = organizationRepository
        .observeOrganizations(vaultId)
        .map { orgs -> orgs.associate { org -> org.id to org.name } }
        .stateIn(scope = viewModelScope, started = SharingStarted.Eagerly, initialValue = emptyMap())

    /**
     * 库内全部已有标签（去重排序；2026-12-23）：详情页编辑表单的标签自动补全来源。
     *
     * ⚠️ 不能只传 `item.tags`（当前条目的标签）—— 新条目 / 无标签条目会永远没有候选，
     * 用户就「加不了已有标签」。与 `ItemsScreen.NewItemDialogHost` 用同一口径。
     */
    val knownTags: StateFlow<List<String>> = itemRepository
        .observeItems(vaultId)
        .map { items -> items.flatMap { it.tags }.distinct().sorted() }
        .stateIn(scope = viewModelScope, started = SharingStarted.Eagerly, initialValue = emptyList())

    /** 一次性 UI 事件。 */
    sealed interface UiEvent {
        data class CopyDone(
            val isPassword: Boolean,
            val clearSeconds: Long,
            val isUri: Boolean = false,
            val isTotp: Boolean = false,
            /** 普通字段（卡号/SSH 密钥等）复制，文案走通用「已复制」。 */
            val isField: Boolean = false,
        ) : UiEvent
        data object CopyFailed : UiEvent
        data object SaveSynced : UiEvent
        data object SaveQueued : UiEvent
        /**
         * 保存 / 删除失败。
         *
         * ⚠️ `message` 可空，且**不要在 ViewModel 里填兜底文案**：异常常常没有
         * `message`（`Throwable()` 而非业务异常），而"没细节时说什么"是**呈现**决定，
         * 归 UI 层。此前这里写死 ``（审计 §3.4），后果是同一句话在
         * 三个 ViewModel 里各存一份、且都不在 strings.xml。
         * ⇒ 现在传 null，由 `ItemDetailScreen` 换成 `error_unknown_no_detail`。
         */
        data class SaveFailed(val message: String?) : UiEvent
        data object Deleted : UiEvent

        /**
         * 附件下载完成。`fileUri` 是 FileProvider 的 `content://` URI，
         * UI 用它发起 `ACTION_VIEW` 让用户选应用打开 / 另存。
         */
        data class DownloadDone(val fileName: String, val fileUri: String) : UiEvent

        /** 附件下载失败（解包失败 / MAC 不匹配 / 网络）。`message` 语义同 [SaveFailed]。 */
        data class DownloadFailed(val message: String?) : UiEvent

        /** 附件上传 / 删除成功（列表由解密流自动刷新，这里只负责提示）。 */
        data object AttachmentChanged : UiEvent

        /** 附件上传 / 删除失败。`message` 语义同 [SaveFailed]。 */
        data class AttachmentChangeFailed(val message: String?) : UiEvent

        /** 附件超过 100MB 上限（文案归 strings.xml，不在 ViewModel 里拼中文）。 */
        data object AttachmentTooLarge : UiEvent

        /** 一次多选的附件总大小超过 100MB 上限。 */
        data object AttachmentBatchTooLarge : UiEvent
    }

    /** 单个附件上传任务的状态（多选时逐文件串行上传，列表逐行展示）。 */
    enum class AttachmentUploadStatus { Pending, Running, Done, Failed }

    data class AttachmentUploadTask(
        val id: Int,
        val fileName: String,
        val status: AttachmentUploadStatus,
    )

    data class UiState(
        val item: VaultItem? = null,
        /**
         * 是否**已经收到过一次**条目流的发射（不论解出的是不是 null）。
         *
         * ⚠️ 2026-10-22（用户反馈：从条目列表点进详情时，闪过不到 1 帧的
         * 「条目不存在或已被删除」）：`item == null` 有**两种**含义 ——
         * "还没解出来"与"真的不存在"，而 [item] 的初始值就是 null ⇒ 两者在 UI 上
         * 无法区分。窗口很窄（ViewModel 的新实例、订阅尚在建立、或库类型/密钥尚未就绪），
         * 窄到只剩一两次重组 —— 但**恰恰是那一两帧**被用户看见了。
         *
         * 判据：**"未知"必须是一种显式状态，不能借用"空值"来表达**。
         */
        val itemLoaded: Boolean = false,
        val vaultName: String = "",
        /**
         * 所属库的服务器地址。
         *
         * 供详情页头部的**站点图标**用：图标端点形如 `<服务器>/icons/<域名>/icon.png`，
         * 缺了它就只能退化成首字母头像（列表页一直有，详情页此前没有 ⇒ 同一个条目
         * 在列表里有真图标、点进去变成字母，观感割裂）。
         */
        val serverOrigin: String? = null,
        val saving: Boolean = false,
        val deleting: Boolean = false,
        /**
         * 库级云同步状态（11-07）：详情页顶栏指示器的唯一数据源。
         * 与 `observeVaults()` 同源，`null` = 本地库 / 还没读到 ⇒ 不画。
         */
        val syncStatus: KdbxCloudSyncStatus? = null,
        /** 正在下载附件（同一时刻只允许一个，UI 据此禁用其它附件的下载按钮）。 */
        val downloadingAttachment: Boolean = false,
        /** 正在上传 / 删除附件（与下载分开，避免"上传中却把下载按钮也灰掉"）。 */
        val changingAttachment: Boolean = false,
        /** 多选附件上传进度列表（空 = 当前没有上传任务）。 */
        val attachmentUploads: List<AttachmentUploadTask> = emptyList(),
        /**
         * 备注是否默认遮罩（A5，2026-12-23）。
         *
         * ⚠️ 初值 `true`：偏好还没读出来时**先遮住**（防闪明文）。
         *    与 SettingsViewModel 的 `Boolean?` 三态不同 —— 这里驱动的是
         *    "正文遮住还是铺开"，猜错方向的代价是泄露，所以选保守侧。
         */
        val maskNotes: Boolean = true,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 该库的文件夹列表（未解锁 / 尚无文件夹时为空，UI 据此隐藏下拉）。 */
    val folders: StateFlow<List<VaultFolder>> = folderRepository
        .observeFolders(vaultId)
        .stateIn(scope = viewModelScope, started = SharingStarted.Eagerly, initialValue = emptyList())

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    @Volatile
    private var clipboardClearMs: Long = DEFAULT_CLIPBOARD_CLEAR_MS

    init {
        viewModelScope.launch {
            itemRepository.observeItem(vaultId, itemId).collect { item ->
                // `itemLoaded` 一旦置真就不再回落：流重发（同步刷写 / 编辑后）时若短暂
                // 解不出条目，应当继续显示上一次的内容，而不是把页面闪回"不存在"。
                _state.update { it.copy(item = item, itemLoaded = true) }
            }
        }
        viewModelScope.launch {
            vaultRepository.observeVaults().collect { vaults ->
                val vault = vaults.firstOrNull { it.id == vaultId }
                _state.update {
                    it.copy(
                        vaultName = vault?.name.orEmpty(),
                        serverOrigin = vault?.origin,
                    )
                }
                publishSyncStatus(vault?.syncStatus)
            }
        }
        viewModelScope.launch {
            prefs.clipboardClearMs.collect { ms -> clipboardClearMs = ms }
        }
        // A5（2026-12-23）：备注默认遮罩（Keepass2Android #3383 借鉴）。
        // 偏好默认 true；这里也取 true 作初值 —— 遮罩是「先挡住」的方向，
        // 与防截屏同一取向：没读出来之前宁可挡住，不要先闪一下明文。
        viewModelScope.launch {
            prefs.maskNotes.collect { masked ->
                _state.update { it.copy(maskNotes = masked) }
            }
        }
    }

    /**
     * 上传态的**最短可见窗口**（11-07 第三轮）。
     *
     * 真机：`PENDING_UPLOAD → SYNCING → IN_SYNC` 三次写库常在几十毫秒内完成，
     * Room 的失效通知会合并成一次 ⇒ 详情页一帧「转动」都收不到，用户读作
     * 「压根没上传、直接显示小云」。
     *
     * ⇒ 一旦观察到上传态就记下时间，切回非上传态时补足 [MIN_UPLOAD_VISIBLE_MS]
     *   才放行。只**延长展示**，不编造状态：数据层的真实状态没有被改写，
     *   且期间若又进入上传态，[statusJob] 会被取消、重新计时。
     */
    private var uploadingSince = 0L
    private var statusJob: kotlinx.coroutines.Job? = null

    private fun publishSyncStatus(next: KdbxCloudSyncStatus?) {
        val shownUploading = isSyncUploading(_state.value.syncStatus)
        val nextUploading = isSyncUploading(next)
        statusJob?.cancel()
        if (shownUploading && !nextUploading && uploadingSince > 0L) {
            val remaining = MIN_UPLOAD_VISIBLE_MS - (System.currentTimeMillis() - uploadingSince)
            if (remaining > 0L) {
                statusJob = viewModelScope.launch {
                    kotlinx.coroutines.delay(remaining)
                    _state.update { it.copy(syncStatus = next) }
                }
                return
            }
        }
        if (nextUploading && !shownUploading) uploadingSince = System.currentTimeMillis()
        if (!nextUploading) uploadingSince = 0L
        _state.update { it.copy(syncStatus = next) }
    }

    fun copyUsername() {
        val item = _state.value.item ?: return
        if (item.username.isBlank()) return
        doCopy(item.username, isPassword = false)
    }

    fun copyPassword() {
        val item = _state.value.item ?: return
        if (item.password.isBlank()) return
        doCopy(item.password, isPassword = true)
    }

    fun copyUri(uri: String) {
        if (uri.isBlank()) return
        doCopy(uri, isUri = true)
    }

    fun copyTotp(code: String) {
        if (code.isBlank()) return
        doCopy(code, isTotp = true)
    }

    /** 复制普通字段（卡号 / 卡面信息 / SSH 私钥·公钥·指纹等）。 */
    fun copyField(text: String) {
        if (text.isBlank()) return
        doCopy(text, isField = true)
    }

    /**
     * 复制**历史密码**（密码历史分区）。
     *
     * 按敏感密码对待（`isPassword = true`）：同样走敏感剪贴板 + 自动清除，
     * 提示文案复用"已复制密码（N 秒后清除）"——它本来就是密码，不必为历史再开一套文案。
     */
    fun copyHistoryPassword(password: String) {
        if (password.isBlank()) return
        doCopy(password, isPassword = true)
    }

    /**
     * 下载一个附件到应用缓存并解密，完成后发 [UiEvent.DownloadDone]（携带
     * FileProvider URI，UI 发起 `ACTION_VIEW`）。
     *
     * - 落点 `cacheDir/attachments/<itemId>/`：只对本应用可读的私有目录，
     *   明文**不进公共下载目录**（用户要外发走系统"打开/另存"的分享链路）；
     * - 文件名把路径分隔符替换成下划线：`fileName` 是解密出来的服务端数据，
     *   不能直接拼进路径（`../../` 穿越）。
     */
    fun downloadAttachment(attachment: VaultAttachment) {
        if (_state.value.downloadingAttachment) return
        _state.update { it.copy(downloadingAttachment = true) }
        viewModelScope.launch {
            val result = runCatching {
                val dir = sensitiveCache.dirForItem(SensitiveCache.KIND_ATTACHMENTS, itemId)
                val safeName = attachment.fileName.replace(Regex("[/\\\\]"), "_")
                val file = File(dir, "${attachment.id}_$safeName")
                file.outputStream().use { sink ->
                    itemRepository
                        .downloadAttachment(vaultId, itemId, attachment.id, sink)
                        .getOrThrow()
                }
                FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    file,
                )
            }
            _state.update { it.copy(downloadingAttachment = false) }
            result.fold(
                onSuccess = { uri ->
                    _events.trySend(UiEvent.DownloadDone(attachment.fileName, uri.toString()))
                },
                onFailure = { e ->
                    _events.trySend(UiEvent.DownloadFailed(e.message))
                },
            )
        }
    }

    /**
     * 上传一个新附件（P0 · 2026-11-28）。文件名与明文字节由 UI 从系统文件选择器读入，
     * ViewModel 不碰 Android `Uri`（那样会把 Android 框架依赖带进这一层）。
     *
     * 成功后**不手动改 UI 的 item**：本地 DTO 更新会经 observeItems 流自动重发，
     * 手改一份等于同一事实存两份（本项目的老教训）。
     */
    fun addAttachments(files: List<Pair<String, ByteArray>>) {
        if (files.isEmpty() || _state.value.changingAttachment) return
        // 兜底检查：UI 侧已按 OpenableColumns.SIZE 前置拦截，但部分 Provider 不返回
        // SIZE（虚拟文件 / 云盘），所以读到字节后仍要再判一次，别只信前面那道。
        if (files.any { it.second.size.toLong() > MAX_ATTACHMENT_BYTES }) {
            onAttachmentTooLarge()
            return
        }
        if (files.sumOf { it.second.size.toLong() } > MAX_ATTACHMENT_BYTES) {
            onAttachmentBatchTooLarge()
            return
        }
        val tasks = files.mapIndexed { index, (name, _) ->
            AttachmentUploadTask(id = index, fileName = name, status = AttachmentUploadStatus.Pending)
        }
        _state.update { it.copy(changingAttachment = true, attachmentUploads = tasks) }
        viewModelScope.launch {
            var firstFailure: Throwable? = null
            var anySuccess = false
            files.forEachIndexed { index, (fileName, plain) ->
                updateUploadTask(index, AttachmentUploadStatus.Running)
                val result = runCatching {
                    itemRepository.addAttachment(vaultId, itemId, fileName, plain).getOrThrow()
                }
                if (result.isSuccess) {
                    anySuccess = true
                    updateUploadTask(index, AttachmentUploadStatus.Done)
                } else {
                    firstFailure = firstFailure ?: result.exceptionOrNull()
                    updateUploadTask(index, AttachmentUploadStatus.Failed)
                }
            }
            _state.update { it.copy(changingAttachment = false, attachmentUploads = emptyList()) }
            if (anySuccess) _events.trySend(UiEvent.AttachmentChanged)
            firstFailure?.let { e -> _events.trySend(UiEvent.AttachmentChangeFailed(e.message)) }
        }
    }

    private fun updateUploadTask(index: Int, status: AttachmentUploadStatus) {
        _state.update { state ->
            state.copy(
                attachmentUploads = state.attachmentUploads.map { task ->
                    if (task.id == index) task.copy(status = status) else task
                },
            )
        }
    }

    /** UI 前置拦截到「多选合计超限」时调用。 */
    fun onAttachmentBatchTooLarge() {
        _events.trySend(UiEvent.AttachmentBatchTooLarge)
    }

    /**
     * UI 前置拦截到超限文件时调用（选择器回调里按 `OpenableColumns.SIZE` 判，
     * 超限就**根本不读**文件字节）。事件与 [addAttachment] 的兜底检查共用同一条，
     * 文案只有一处（[UiEvent.AttachmentTooLarge] → strings.xml）。
     */
    fun onAttachmentTooLarge() {
        _events.trySend(UiEvent.AttachmentTooLarge)
    }

    /** 删除一个附件（404 视同成功；本地列表随流刷新）。 */
    fun removeAttachment(attachment: VaultAttachment) {
        if (_state.value.changingAttachment) return
        _state.update { it.copy(changingAttachment = true) }
        viewModelScope.launch {
            val result = runCatching {
                itemRepository.removeAttachment(vaultId, itemId, attachment.id).getOrThrow()
            }
            _state.update { it.copy(changingAttachment = false) }
            result.fold(
                onSuccess = { _events.trySend(UiEvent.AttachmentChanged) },
                onFailure = { e -> _events.trySend(UiEvent.AttachmentChangeFailed(e.message)) },
            )
        }
    }

    /**
     * 复制并上报结果。
     *
     * ⚠️ **网址不算敏感内容**（#188，2026-10-26）：
     * 原来这里一律 `sensitive = true` + 自动清除，于是「复制网址」——
     * 一个用户马上要粘到微信/浏览器地址栏的东西——被 30 秒后清掉了。
     * 用户看到的现象是"提示说已复制，粘出来是空的"，而这条路径本身
     * 连提示文案都写着"（30 秒后自动清除）"，等于让用户以为网址也是秘密。
     *
     * 判据：**清除是为了防止「离开设备的人拿到密码」**。网址本来就明文显示在屏幕上、
     * 也存在于浏览器历史里，清它没有安全收益，只有"粘不上"的代价。
     * 所以网址走 `sensitive = false` + `autoClearMs = 0`（不排清除任务、不打 IS_SENSITIVE）。
     *
     * 注意 `isUri` 参数仍然保留：它决定的是**提示文案**（"已复制网址"而非"已复制密码"），
     * 两者是可正交的（网址的提示不带清除倒计时，正是因为这里不再自动清除）。
     */
    private fun doCopy(
        text: String,
        isPassword: Boolean = false,
        isUri: Boolean = false,
        isTotp: Boolean = false,
        isField: Boolean = false,
    ) {
        val sensitive = !isUri
        val clearMs = if (sensitive) clipboardClearMs else 0L
        runCatching {
            clipboard.copy(text = text, sensitive = sensitive, autoClearMs = clearMs)
        }.onSuccess {
            _events.trySend(
                UiEvent.CopyDone(
                    isPassword = isPassword,
                    clearSeconds = if (clearMs > 0) clearMs / 1000 else 0,
                    isUri = isUri,
                    isTotp = isTotp,
                    isField = isField,
                ),
            )
        }.onFailure {
            _events.trySend(UiEvent.CopyFailed)
        }
    }

    /**
     * 保存编辑结果。
     *
     * 入参是表单回传的**完整条目快照**（[VaultItem] copy），因此类型专属段
     * （card / identity / sshKey / customFields / fido2Credentials）由表单决定：
     * 已编辑的段按明文重新加密上传，未编辑的段沿用服务端原密文（data 层
     * [io.vaultix.data.bitwarden.mapper.CipherMapper.toUpdateRequest] 保证）。
     */
    fun updateItem(item: VaultItem) {
        val current = _state.value
        if (current.saving) return
        _state.update { it.copy(saving = true) }
        // ★★ #287（2026-11-12）：整笔写回必须**不可取消** —— 用户点完保存常立刻返回，
        //   `viewModelScope` 在 `onCleared()` 被取消；而 KDBX 写回里的
        //   `Kdbx.verifyWrite()` 是一次 KDF 往返自检（真机 1~5 s）。取消落在那几秒
        //   ⇒ 会话已换（本地看得到改动）但落缓存 / `markLocalEdited` / 排自动上传
        //   全没跑 ⇒ 接着点同步就被云端旧版覆盖。真机原话：「改完立刻返回就丢，
        //   停 5 秒看到『已保存到本地 · 正在同步到云端』才生效」。
        //   `deleteItem()` 早在 11-08 就用 NonCancellable 修过同一个坑，编辑没跟上。
        // ⚠️ 用 `withContext(NonCancellable)` 而不是 `launch(NonCancellable)`：
        //    后者在较新的协程版本已 deprecated（破坏结构化并发，未来会变成编译错误）。
        //    语义相同：页面返回取消的是外层 launch，块内写回与状态收口照跑完。
        // ⚠️ data 层 `KdbxItemRepository.serialWrite` 已统一兜底（八个写动作全覆盖），
        //    这里是第二层：让 `saving=false` 与成功提示也能正常收口，而非只保住数据。
        viewModelScope.launch {
            withContext(NonCancellable) {
                // ★ #297（2026-11-16）：`saving` 的复位必须在 `finally` 里。
                //
                //   此前 `_state.update { saving = false }` 是 `updateItem(...)` 的**下一句**，
                //   于是任何一条中途抛出（`withContext` 内部异常、事件通道关闭、
                //   `_state.update` 自身失败）都会让 `saving` **永久停在 true**，
                //   而本函数开头的 `if (current.saving) return` 会让**之后每一次点保存
                //   都静默返回** —— 用户看着内容改了、界面像保存了，实际一行都没落库、
                //   一条 op 都没入队。这正是「日志里连 flushPending 都没有」的候选成因之一：
                //   写路径压根没跑，而之前它连一句日志都不留。
                val outcome = try {
                    itemRepository.updateItem(vaultId = vaultId, item = item)
                } finally {
                    _state.update { it.copy(saving = false) }
                }
                VaultixLog.w(SYNC_TAG) {
                    // ⚠️ 不记条目标题（标题常是「公司 VPN」「银行」这类线索）——
                    //    id 已足够在 Room 里定位，日志不外传敏感语义。
                    "写路径收口：updateItem 已返回（${if (outcome.isSuccess) "成功" else "失败"}）· $itemId"
                }
                _events.send(
                    outcome.fold(
                        onSuccess = { saved ->
                            // ★ 11-07：保存成功即把上传态**乐观上屏**，不等 Room 失效通知。
                            //   真机：点保存到进度条出现有几秒空窗，被读作「没触发同步」。
                            //   ⚠️ 只改展示层：仅云端 KDBX 库（syncStatus 非空）且结果是 Queued 时置；
                            //      真实状态随后由 observeVaults() 接管，publishSyncStatus 的
                            //      最短可见窗口保证不会一闪而过；保存失败不置。
                            if (saved == VaultSaveOutcome.Queued && _state.value.syncStatus != null) {
                                publishSyncStatus(KdbxCloudSyncStatus.PENDING_UPLOAD)
                            }
                            when (saved) {
                                VaultSaveOutcome.Synced -> UiEvent.SaveSynced
                                VaultSaveOutcome.Queued -> UiEvent.SaveQueued
                            }
                        },
                        onFailure = { error -> UiEvent.SaveFailed(error.message) },
                    ),
                )
            }
        }
    }

    fun deleteItem() {
        val current = _state.value
        if (current.deleting) return
        _state.update { it.copy(deleting = true) }
        // ★ 2026-11-08 真机：以前把 `Deleted` 挂在 `softDeleteItem` **之后**，
        //    而 DetailBodyContent 在 deleting 期间渲染空白 ⇒ 用户看到"点了没反应"
        //    的空白页停 2~3 秒才返回。本地写回虽只有几十毫秒，但会话锁 / KDF /
        //    前台调度不可控，**UI 不该被它绑住** ⇒ 点下即发导航，页面立刻走。
        _events.trySend(UiEvent.Deleted)
        // ⚠️ 页面返回会取消 viewModelScope ⇒ 整笔写回必须 NonCancellable，
        //    否则用户"看着删了"而删除协程被取消，改动根本没落盘。
        //    失败时 persist 已回滚会话（三视图同源），条目仍会出现在列表里，
        //    不会出现"看着删了其实没删"；这里只补一次失败事件（页面已返回，可能无人收集）。
        // ⚠️ #287：与 updateItem 统一改用 `withContext(NonCancellable)` ——
        //    `launch(NonCancellable)` 已 deprecated，语义相同且少一条编译警告。
        viewModelScope.launch {
            withContext(NonCancellable) {
                val outcome = itemRepository.softDeleteItem(vaultId, itemId)
                outcome.fold(
                    onSuccess = {
                        // ★ 条目删了就把它解密出来的附件明文一起清掉（#193）。
                        //    挂在"删除成功之后"：删除可能失败，失败时缓存还得继续用。
                        //    ⚠️ 外层已在 NonCancellable 下，不必再套一层 withContext。
                        runCatching { sensitiveCache.invalidateFor(itemId) }
                    },
                    onFailure = { error -> _events.trySend(UiEvent.SaveFailed(error.message)) },
                )
            }
        }
    }

    companion object {
        const val ARG_VAULT_ID = "vaultId"
        const val ARG_ITEM_ID = "itemId"
        const val DEFAULT_CLIPBOARD_CLEAR_MS = 30_000L
    }
}

/** 上传态最短展示时长：足以被看见，又不至于让「已完成」显得卡住。 */
private const val MIN_UPLOAD_VISIBLE_MS = 1_200L

/**
 * 与 data 层 `ItemRepositoryImpl.SYNC_TAG` **同一个 tag**（#297）。
 *
 * 为什么必须一致：写路径（App 层调 `updateItem`）与推送路径（data 层 `flushPending`）
 * 原本各记各的，日志里只能看到其中一段 ⇒ 出问题时无法判断「改动压根没入队」
 * 还是「入队了但被服务端拒收」。两条路径共用 `VaultixSync` 之后，
 * 一次保存的完整链路在日志里是连续的一串，一眼能看出断在哪。
 *
 * ⚠️ 只记事件与结果类别，绝不记条目明文（项目铁律）。
 */
private const val SYNC_TAG = "VaultixSync"

/**
 * 官方移动端单附件上限 100MB（对齐 Bitwarden 帮助中心 attachments 条目的
 * 「100 MB or smaller if uploading from mobile」）。KeePass/KDBX 格式层可到 ~4GB，
 * 但其写库是整库重写，手机端 100MB 已是务实上限，故两类来源统一用这一个数。
 *
 * `internal` 而非 `private`：UI 在选择器回调里先查 `OpenableColumns.SIZE` 做**前置拦截**，
 * 超限就不读文件字节（100MB 白读一遍在低内存机型上会先 OOM）。两端共用同一常量，
 * 避免出现「UI 用 99MB、ViewModel 用 100MB」这类各写一遍的漂移。
 */
internal const val MAX_ATTACHMENT_BYTES = 100L * 1024 * 1024
