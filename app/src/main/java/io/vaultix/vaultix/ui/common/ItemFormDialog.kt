package io.vaultix.vaultix.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.vaultix.common.PasswordStrength
import io.vaultix.common.SshFingerprint
import io.vaultix.common.UriFormat
import io.vaultix.common.WifiAuthType
import io.vaultix.common.WifiQrCredentials
import io.vaultix.common.WifiQrParser
import io.vaultix.model.BarcodeEntry
import io.vaultix.model.CustomFieldType
import io.vaultix.model.VaultBarcodeMeta
import io.vaultix.model.VaultCustomField
import io.vaultix.model.VaultFolder
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultLinkedId
import io.vaultix.model.VaultReprompt
import io.vaultix.model.VaultWifiMeta
import io.vaultix.model.WifiEntry
import io.vaultix.vaultix.R
import io.vaultix.vaultix.ui.qr.QrScannerContent
import io.vaultix.vaultix.ui.theme.Spacing
import io.vaultix.vaultix.ui.theme.UiSize
import io.vaultix.vaultix.ui.theme.VaultixCorner
import io.vaultix.vaultix.ui.folders.FolderNameDialog

/**
 * 条目表单对话框（新建 / 编辑共用，Docs/08 S10）。
 *
 * 按条目类型决定可编辑字段，**除安全笔记外都可编辑**：
 * - Login：用户名 / 密码（含实时强度条）/ 网址（多值）/ TOTP 密钥；
 * - Card：持卡人 / 发卡行 / 卡号 / 有效期月·年 / 安全码（对齐 Bitwarden card 载荷）；
 * - Identity：全量 18 字段（对齐 Bitwarden identity 载荷，覆盖 Bastion 兼容缺陷）；
 * - SshKey：私钥 / 公钥 / 指纹（指纹由公钥自动推导、可手改，见 [applyPublicKeyChange]）；
 * - SecureNote：仅名称 + 备注（该类型本就没有专属字段）。
 *
 * [typeEditable]：仅**新建**时开放类型选择。编辑态不允许改类型——改类型会让
 * 原类型载荷失去意义，且写路径有类型守恒守卫。
 *
 * [selectableTypes]：该库**可选**的条目类型（A3 · 2026-10-13，见 [selectableItemTypes]）。
 * KDBX 的 mapper 只产 Login / SecureNote、写回对 Card / Identity / SshKey 静默丢字段
 * ⇒ 不放行那三种，否则用户存进去的是"类型是卡、字段全空"的残骸。
 *
 * 密码等敏感值只在对话框存续期间存在于内存；关闭/保存后由调用方保证不再持有副本。
 * 编辑场景用 [initial] 预填；切换目标条目时（key 变化）状态自动重置。
 * 保存回传的是 [initial] 的 copy，未在本表单暴露的段（自定义字段 / 通行密钥等）原样保留。
 *
 * 纯逻辑（快照组装 / 字段列表）见 [FormValues]，本文件只负责 UI。
 */
@Composable
fun ItemFormDialog(
    title: String,
    initial: VaultItem,
    folders: List<VaultFolder> = emptyList(),
    saving: Boolean = false,
    typeEditable: Boolean = false,
    selectableTypes: List<VaultItemType> = VaultItemType.entries.toList(),
    /**
     * 新建时可选的「保存到库」目标（全部库 + 解锁态）。
     *
     * ⚠️ 编辑态由调用方传 emptyList() —— 修改永远只作用于当前库，不跨库联动
     *    （2026-12-19 约定：多库只在**新建**时做，修改/删除各库独立）。
     */
    saveTargets: List<SaveTargetVault> = emptyList(),
    /** 表单所属当前库 id：默认勾选与文件夹归属判断的基准。 */
    currentVaultId: String? = null,
    /**
     * 下拉里的「新建文件夹」（2026-11-09）。null = 本场景没有写能力，不显示该入口。
     *
     * 签名是 `(name, onCreated) -> Unit` 而不是 `suspend`：建库名要走仓储的挂起写，
     * 但 Compose 的菜单回调不是挂起上下文。把 `onCreated(新id)` 交给调用方，
     * 由它在协程里建完再回调 —— 这样本组件完全不碰协程与仓储。
     */
    onCreateFolder: ((name: String, onCreated: (String) -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit,
    /** 回传（表单快照, 本次新建要写入的目标库 id 集合）；编辑态目标集合可忽略。 */
    onSave: (VaultItem, Set<String>) -> Unit,
) {
    // A3：初始类型不在该库可选集里时（KDBX 库收到 Card 初始值 —— 正常路径不会，
    // 但库摘要加载中 / 状态复现时可能出现），兜到可选集的第一个，
    // 避免"一个筹码都没选中、用户还不知道存的是什么类型"。
    var type by rememberSaveable(initial, selectableTypes) {
        mutableStateOf(fallbackFormType(initial, selectableTypes))
    }
    var name by rememberSaveable(initial) { mutableStateOf(initial.title) }
    var username by rememberSaveable(initial) { mutableStateOf(initial.username) }
    var password by rememberSaveable(initial) { mutableStateOf(initial.password) }
    var notes by rememberSaveable(initial) { mutableStateOf(initial.notes) }
    var totp by rememberSaveable(initial) { mutableStateOf(initial.totp.orEmpty()) }
    val uris = rememberFormStrings(initial) { item -> item.uris.map { it.uri } }
    val cardValues = rememberFormStrings(initial) { cardValuesOf(it.card) }
    val identityValues = rememberFormStrings(initial) { identityValuesOf(it.identity) }
    // SSH 三项（私钥 / 公钥 / 指纹）。指纹原本为空而公钥可解析时，**初始化即补上**：
    // 导入来的条目常缺指纹，补它是纯收益。而已存有指纹时绝不覆盖，避免静默重写数据。
    val sshValues = rememberSaveable(initial, saver = STRING_LIST_SAVER) {
        mutableStateListOf<String>().apply {
            addAll(sshValuesOf(initial.sshKey))
            if (get(SSH_FINGERPRINT_INDEX).isBlank()) {
                this[SSH_FINGERPRINT_INDEX] = SshFingerprint.of(get(SSH_PUBLIC_KEY_INDEX)).orEmpty()
            }
        }
    }
    // marker 由 wifiMeta / barcodeMeta 单独承载，过滤掉避免显示成一坨 JSON。
    val customFields = rememberSaveable(initial, saver = CUSTOM_FIELD_LIST_SAVER) {
        mutableStateListOf<VaultCustomField>().apply {
            addAll(BarcodeEntry.withoutMarker(WifiEntry.withoutMarker(initial.customFields)))
        }
    }
    // 2026-12-09 WiFi：模式由 initial 的 marker 决定；stringResource 不能写进扫码回调 lambda，先缓存。
    var wifiEnabled by rememberSaveable(initial) { mutableStateOf(WifiEntry.isWifi(initial)) }
    var wifiMeta by rememberSaveable(initial, saver = WIFI_META_SAVER) {
        mutableStateOf(WifiEntry.metaOf(initial) ?: VaultWifiMeta())
    }
    // 2026-12-09 条码：与 WiFi 同构，走 SecureNote + marker。
    var barcodeEnabled by rememberSaveable(initial) { mutableStateOf(BarcodeEntry.isBarcode(initial)) }
    var barcodeMeta by rememberSaveable(initial, saver = BARCODE_META_SAVER) {
        mutableStateOf(BarcodeEntry.metaOf(initial) ?: VaultBarcodeMeta())
    }
    val invalidWifiQrText = stringResource(R.string.wifi_invalid_qr)
    var wifiScanError by rememberSaveable { mutableStateOf<String?>(null) }
    var favorite by rememberSaveable(initial) { mutableStateOf(initial.favorite) }
    var reprompt by rememberSaveable(initial) { mutableStateOf(initial.reprompt) }
    var folderId by rememberSaveable(initial) { mutableStateOf(initial.folderId) }
    var showNameError by rememberSaveable { mutableStateOf(false) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var showAppPicker by rememberSaveable { mutableStateOf(false) }
    // 保存到库：勾选与规范化都收在共用助手里（本函数贴着 detekt LongMethod 上限）。
    val targetSelection = rememberSaveTargetSelection(saveTargets, currentVaultId, resetKey = initial)

    // ★ 2026-11-05：判脏与保存**共用同一个快照构造**。
    //   分开写两套判据必然漂移 —— 会出现「明明没改却拦着不让走」或「改了却不拦」。
    //   buildSnapshot 会做字段 trim / 过滤，用它比较等价于问「保存后会变成什么样」。
    val snapshot: () -> VaultItem = {
        buildSnapshot(
            initial = initial,
            type = type,
            // 用 helper 打包，避免本函数越过 detekt LongMethod 上限。
            values = formValuesOf(name, username, password, notes, totp, uris, cardValues, identityValues),
            meta = itemMetaOf(folderId, favorite, reprompt, customFields),
            ssh = sshValues.toList(),
            wifiMeta = wifiMeta.takeIf { wifiEnabled },
            barcodeMeta = barcodeMeta.takeIf { barcodeEnabled },
        )
    }
    // ★ 2026-11-10：判脏的基线是「**打开这一份表单时**的快照」，不是 `initial` 本身。
    //
    // ## 为什么不能直接比 `initial`（这是用户报的「新建银行卡返回必弹放弃」的根因）
    //
    // 表单在初始化时会做一些**补全**，补全结果**不在 initial 里**。于是用户什么都没动、
    // 一按返回就被判成「有未保存修改」：
    //
    // | 补全 | 表现 |
    // |---|---|
    // | Card / Identity / SshKey 段由 `null` 变成**空对象**（`buildSnapshot` 无条件构造） | **新建**这三类条目时必定弹确认 |
    // | SSH 指纹由公钥推导补上（见上方 `sshValues` 的初始化） | 编辑一个缺指纹的条目，一开一关就弹 |
    //
    // 基线取「首帧快照」后，上述补全自动被算进基线 ⇒ 只有**用户真的动过**才算脏。
    // 这比"逐个字段去和 initial 对齐"可靠：任何将来新增的初始化推导都自动免疫。
    //
    // ⚠️ 必须 `remember(initial)`，不能在每次重组时重算 —— 后者会把用户每一次输入
    //    都吸收进基线，判脏就永远为 false（比误报更糟：真丢数据且没有任何提示）。
    // ⚠️ 顺序：本行在全部字段 state 之后，首帧读到的就是"刚打开时的值"。
    val baseline = remember(initial) { snapshot() }

    val requestClose = rememberDiscardGate(
        saving = saving,
        // 新建（没有 id）= 本来就没有"已保存的内容"可保护 ⇒ 返回即丢弃，不二次确认
        // （用户 2026-11-10 明确要求：「返回就取消保存即可，无需二次确认询问」）。
        // 编辑态仍保留闸门：那里一旦误关，丢掉的是**库中已有的数据**。
        isDirty = { initial.id.isNotBlank() && snapshot() != baseline },
        onDismiss = onDismiss,
    )

    // ⚠️ 2026-09-13 第二轮用户反馈：「编辑条目不是全屏显示，看起来不舒服。」
    // ⇒ 由 `AlertDialog`（居中卡片、宽度被平台限制在 ~280dp）改成**整页编辑**
    // （[FullScreenDialogShell]：顶部标题行 + 可滚动正文 + 底部固定操作条）。
    // 原 `text` 槽里的那段滚动 Column 也一并收进壳里，正文因此少了一层缩进。
    FullScreenDialogShell(
        title = title,
        onDismiss = requestClose,
        confirmEnabled = !saving,
        confirmLabel = stringResource(R.string.action_save),
        onConfirm = {
            if (name.isBlank()) {
                showNameError = true
            } else {
                // 目标库在点保存时再规范化一次（去重 / 过滤未解锁 / 至少一个）。
                onSave(snapshot(), targetSelection.resolvedIds(currentVaultId))
            }
        },
    ) {
        ItemFormBody(
            fields = FormBodyFields(
                name = name,
                onNameChange = { name = it; showNameError = false },
                showNameError = showNameError,
                favorite = favorite,
                onFavoriteChange = { favorite = it },
                type = type,
                // 虚拟筹码点击拆成「存储类型 + 两个模式开关」，切走时自动清 marker。
                onTypeChange = { choice ->
                    val selection = choice.toSelection()
                    type = selection.type
                    wifiEnabled = selection.wifiEnabled
                    barcodeEnabled = selection.barcodeEnabled
                },
                username = username,
                onUsernameChange = { username = it },
                password = password,
                onPasswordChange = { password = it },
                uris = uris,
                totp = totp,
                onTotpChange = { totp = it },
                notes = notes,
                onNotesChange = { notes = it },
                reprompt = reprompt,
                onRepromptChange = { reprompt = it },
            ),
            lists = FormBodyLists(
                cardValues = cardValues,
                identityValues = identityValues,
                sshValues = sshValues,
                customFields = customFields,
            ),
            folders = folders,
            folderId = folderId,
            onFolderSelect = { folderId = it },
            onCreateFolder = onCreateFolder,
            typeEditable = typeEditable,
            selectableTypes = selectableTypes,
            saveTargets = targetSelection,
            onScanTotp = { scanning = true },
            onPickApp = { showAppPicker = true },
            wifi = WifiFormState(
                enabled = wifiEnabled,
                meta = wifiMeta,
                onMetaChange = { wifiMeta = it },
                onScan = { wifiScanError = null; scanning = true },
                scanError = wifiScanError,
            ),
            barcode = BarcodeFormState(barcodeEnabled, barcodeMeta, { barcodeMeta = it }) { scanning = true },
        )
    }

    FormDialogHosts(
        scanning = scanning,
        scanMode = scanModeOf(wifiEnabled, barcodeEnabled),
        invalidWifiQrText = invalidWifiQrText,
        onWifiFill = { fill ->
            name = fill.ssid
            password = fill.password
            wifiMeta = fill.meta
            wifiScanError = null
        },
        onWifiScanError = { wifiScanError = it },
        onBarcodeScan = { code, format ->
            password = code
            barcodeMeta = VaultBarcodeMeta(format = format)
        },
        onTotpScan = { totp = it },
        onScanDone = { scanning = false },
        showAppPicker = showAppPicker,
        uris = uris,
        onAppPickerDismiss = { showAppPicker = false },
    )
}

/** 扫码结果的路由目标（TOTP / WiFi / 条码三选一）。 */
private enum class ScanMode { Totp, Wifi, Barcode }

/** 由两个模式开关推出扫码路由（WiFi 优先，避免双真态歧义）。 */
private fun scanModeOf(wifiEnabled: Boolean, barcodeEnabled: Boolean): ScanMode = when {
    wifiEnabled -> ScanMode.Wifi
    barcodeEnabled -> ScanMode.Barcode
    else -> ScanMode.Totp
}

/** 浮层宿主：扫码（TOTP / WiFi / 条码共用）与应用选择，独立于表单主体以压主函数行数。 */
@Composable
private fun FormDialogHosts(
    scanning: Boolean,
    scanMode: ScanMode,
    invalidWifiQrText: String,
    onWifiFill: (WifiScanFill) -> Unit,
    onWifiScanError: (String) -> Unit,
    onBarcodeScan: (String, String) -> Unit,
    onTotpScan: (String) -> Unit,
    onScanDone: () -> Unit,
    showAppPicker: Boolean,
    uris: SnapshotStateList<String>,
    onAppPickerDismiss: () -> Unit,
) {
    QrScannerHost(
        scanning = scanning,
        onResult = { text ->
            // onResult 是兼容回调：TOTP / WiFi 只认文本，条码不走这里。
            when (scanMode) {
                ScanMode.Wifi -> {
                    val fill = wifiFillOf(text)
                    if (fill != null) onWifiFill(fill) else onWifiScanError(invalidWifiQrText)
                }
                ScanMode.Totp -> onTotpScan(text)
                ScanMode.Barcode -> Unit // 条码走 onResultWithFormat，避免重复回填。
            }
            onScanDone()
        },
        onBack = onScanDone,
        // 条码模式拿到的就是码内容本身，连同 ZXing 识别到的码制一起回填。
        onResultWithFormat = { text, format ->
            if (scanMode == ScanMode.Barcode) onBarcodeScan(text, format)
        },
    )
    AppPickerHost(show = showAppPicker, uris = uris, onDismiss = onAppPickerDismiss)
}

/**
 * 表单正文的三个区块：**身份区 → 卡 1（归属 + 类型专属字段）→ 尾段（附加内容 / 安全选项）**。
 *
 * ## 为什么抽出来（2026-11-09，第三次撞 `LongMethod`）
 *
 * 给 [ItemFormDialog] 加身份区后它到 151/150。抽法不是"随便挪一段短代码"：
 * 这三个区块**本来就是正文的全部**，抽走后主函数只剩"状态定义 → 快照 → 套壳"，
 * 职责边界反而更清楚。此前的抽法都是把某一段从中间挖走，主函数依旧是
 * "一堆状态 + 半截 UI"，所以每加一个字段就再撞一次线。
 *
 * ## 为什么用两个参数容器而不是平铺 25 个参数
 *
 * 平铺 25 个参数时，调用点会出现 25 行等长的 `xxx = xxx`，
 * 读的人无法判断"哪些是值、哪些是回写、哪些是列表"。
 * [FormBodyFields]（可编辑的值）与 [FormBodyLists]（快照列表）分开后，
 * 前者一眼看出"每个值都配了一个 onXxxChange"，后者一眼看出"这些是原地修改的列表"。
 */
@Composable
private fun ItemFormBody(
    fields: FormBodyFields,
    lists: FormBodyLists,
    folders: List<VaultFolder>,
    folderId: String?,
    onFolderSelect: (String?) -> Unit,
    onCreateFolder: ((name: String, onCreated: (String) -> Unit) -> Unit)?,
    typeEditable: Boolean,
    selectableTypes: List<VaultItemType>,
    saveTargets: SaveTargetSelectionState,
    onScanTotp: () -> Unit,
    onPickApp: () -> Unit,
    wifi: WifiFormState,
    barcode: BarcodeFormState,
) {
    // 身份区（P1 第 5 条，2026-11-09）：名称 + 收藏星标**移出卡片**，直接铺在面板上。
    // ⚠️ 此前名称排在卡 1 最下面，和「文件夹」「类型」同级同字号 —— 而它是主标识，
    //    用户打开表单第一眼看的是"这条叫什么"，却要先扫过两个下拉框才找到它。
    //    Bitwarden / 1Password 的编辑页都是同一结构：身份在上、不进表单分组。
    ItemIdentityHeader(
        name = fields.name,
        onNameChange = fields.onNameChange,
        favorite = fields.favorite,
        onFavoriteChange = fields.onFavoriteChange,
        showError = fields.showNameError,
        // WiFi 模式下名称即 SSID，字段名换成「网络名称」，避免用户以为是条目备注名。
        nameLabelRes = if (wifi.enabled) R.string.item_field_wifi_ssid else R.string.item_field_name,
    )
    Spacer(Modifier.height(Spacing.lg))
    // 卡片 1：归属（文件夹 / 类型）+ 该类型的专属字段。
    // ⚠️ 两块**合并成一张卡**：文件夹与类型都是"这条目属于哪"的元信息，
    //    分成两张会多出一次 24dp 卡间距 + 一张没有标题的卡（见 [FormHeader]）。
    FormGroupCard {
        // 保存到库（仅新建且多库时显示；单库 / 编辑态 targets 为空或 1 个 ⇒ 组件自己不渲染）
        SaveTargetSection(
            targets = saveTargets.targets,
            selectedIds = saveTargets.selectedIds,
            onSelectionChange = saveTargets.onSelectionChange,
        )
        FormHeader(
            folders = folders,
            folderId = folderId,
            onFolderSelect = onFolderSelect,
            onCreateFolder = onCreateFolder,
            // 虚拟筹码（WiFi/条码）与其它类型同处一行，切走时由 toSelection() 清 marker，
            // 故不再锁死类型选择——否则用户点 WiFi 后被困住无法切回。
            typeEditable = typeEditable,
            selected = selectedChoice(fields.type, wifi.enabled, barcode.enabled),
            choices = buildChoices(selectableTypes),
            onChoiceSelect = fields.onTypeChange,
        )
        // 类型专属字段。
        // ⚠️ 安全笔记**没有**专属字段 ⇒ 该分支不出任何内容（否则会留一段空白）。
        // ⚠️ 刻意写成 `when` 而不是「先 `if` 再 `when`」：本函数圈复杂度已顶在
        //    detekt 上限 14，多一个分支就会红 —— 用 `when` 保持分支数不变。
        when (fields.type) {
            // 安全笔记本身无专属字段；条码是它的虚拟子形态，共用这一分支（不增 when 分支数）。
            // 判断下沉到 [BarcodeOrEmpty]，避免本函数圈复杂度越过 detekt 上限。
            VaultItemType.SecureNote -> BarcodeOrEmpty(barcode, fields)
            VaultItemType.Login -> TypeFieldsDivider {
                if (wifi.enabled) {
                    WifiFields(
                        meta = wifi.meta,
                        onMetaChange = wifi.onMetaChange,
                        username = fields.username,
                        onUsernameChange = fields.onUsernameChange,
                        password = fields.password,
                        onPasswordChange = fields.onPasswordChange,
                        onScan = wifi.onScan,
                        scanError = wifi.scanError,
                    )
                } else {
                    LoginFields(
                        username = fields.username,
                        onUsernameChange = fields.onUsernameChange,
                        password = fields.password,
                        onPasswordChange = fields.onPasswordChange,
                        uris = fields.uris,
                        totp = fields.totp,
                        onTotpChange = fields.onTotpChange,
                        onScanTotp = onScanTotp,
                        onPickApp = onPickApp,
                    )
                }
            }
            VaultItemType.Card -> TypeFieldsDivider { CardFields(lists.cardValues) }
            VaultItemType.Identity -> TypeFieldsDivider { IdentityFields(lists.identityValues) }
            VaultItemType.SshKey -> TypeFieldsDivider { SshKeyFields(lists.sshValues) }
        }
    }
    ItemFormTail(
        customFields = lists.customFields,
        notes = fields.notes,
        onNotesChange = fields.onNotesChange,
        reprompt = fields.reprompt,
        onRepromptChange = fields.onRepromptChange,
    )
}

/** 打包表单可编辑值为 [FormValues]（从主函数抽出，压 LongMethod 行数）。 */
private fun formValuesOf(
    name: String,
    username: String,
    password: String,
    notes: String,
    totp: String,
    uris: SnapshotStateList<String>,
    cardValues: SnapshotStateList<String>,
    identityValues: SnapshotStateList<String>,
): FormValues = FormValues(
    name = name,
    username = username,
    password = password,
    notes = notes,
    totp = totp,
    uris = uris.toList(),
    cardValues = cardValues.toList(),
    identityValues = identityValues.toList(),
)

/** 打包表单元信息为 [ItemMeta]（同上）。 */
private fun itemMetaOf(
    folderId: String?,
    favorite: Boolean,
    reprompt: VaultReprompt,
    customFields: SnapshotStateList<VaultCustomField>,
): ItemMeta = ItemMeta(
    folderId = folderId,
    favorite = favorite,
    reprompt = reprompt,
    customFields = customFields.toList(),
)

/**
 * 表单里**可编辑的值**（每个都配一个 `onXxxChange`）。
 *
 * 刻意用普通类而不是 `data class`：它只在组合期被构造一次、不参与相等比较，
 * 用 `data class` 会白白生成 `equals` / `copy`，还会诱导人拿它做状态比较
 * （真正的比较基准是 [ItemFormDialog] 里那个 `snapshot()`）。
 */
private class FormBodyFields(
    val name: String,
    val onNameChange: (String) -> Unit,
    val showNameError: Boolean,
    val favorite: Boolean,
    val onFavoriteChange: (Boolean) -> Unit,
    val type: VaultItemType,
    val onTypeChange: (FormTypeChoice) -> Unit,
    val username: String,
    val onUsernameChange: (String) -> Unit,
    val password: String,
    val onPasswordChange: (String) -> Unit,
    val uris: SnapshotStateList<String>,
    val totp: String,
    val onTotpChange: (String) -> Unit,
    val notes: String,
    val onNotesChange: (String) -> Unit,
    val reprompt: VaultReprompt,
    val onRepromptChange: (VaultReprompt) -> Unit,
)

/** 表单里**原地修改的列表**（卡片 / 身份 / SSH / 自定义字段）—— 没有 onChange，只有引用。 */
private class FormBodyLists(
    val cardValues: SnapshotStateList<String>,
    val identityValues: SnapshotStateList<String>,
    val sshValues: SnapshotStateList<String>,
    val customFields: SnapshotStateList<VaultCustomField>,
)

/**
 * 表单尾段：自定义字段 → 备注 → 附加选项（主密码二次验证）。
 *
 * 抽成独立 composable 是为了不让 [ItemFormDialog] 越过 detekt `LongMethod ≤150` 门禁；
 * 这三段在新建与编辑两种场景下完全一致，本来就该是一个可复用单元。
 */
@Composable
private fun ItemFormTail(
    customFields: SnapshotStateList<VaultCustomField>,
    notes: String,
    onNotesChange: (String) -> Unit,
    reprompt: VaultReprompt,
    onRepromptChange: (VaultReprompt) -> Unit,
) {
    // 2026-10-04 观感：卡片↔卡片 12dp → 24dp（理由见 [FormGroupCard] 的间距阶梯）。
    Spacer(Modifier.height(Spacing.xl))
    // 卡片 2：附加内容（自定义字段 + 备注）
    FormGroupCard {
        SectionLabel(
            text = stringResource(R.string.section_custom_fields),
            icon = Icons.Filled.Tune,
        )
        Spacer(Modifier.height(Spacing.sm))
        CustomFieldsEditor(fields = customFields)
        Spacer(Modifier.height(Spacing.lg))
        SectionLabel(text = stringResource(R.string.section_notes), icon = Icons.Filled.Notes)
        Spacer(Modifier.height(Spacing.sm))
        OutlinedTextField(
            value = notes,
            onValueChange = onNotesChange,
            label = { FormFieldLabel(R.string.item_field_notes) },
            leadingIcon = { FieldIcon(Icons.Filled.Notes) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    // 卡片 3 之前同样提到 24dp：这张卡与上一张卡原本也是 12dp，
    // 于是「卡片 2 ↔ 卡片 3」和「卡内小节 ↔ 小节」一样紧。
    Spacer(Modifier.height(Spacing.xl))
    // 卡片 3：安全选项（主密码二次验证，对齐 Bitwarden「附加选项」）。
    // ⚠️ 单独成卡而不是并进附加内容：它回答的是「这个条目**怎么被保护**」，
    //    与上面「填了什么内容」不是一回事，混在一起会让这张卡的标题失去意义。
    FormGroupCard {
        RepromptToggle(reprompt = reprompt, onRepromptChange = onRepromptChange)
    }
}

/**
 * 扫码用**全屏 Dialog 内嵌相机**，而不是跳转到独立页面：
 * 这样结果可以直接回填 totp 字段，不会因为导航离开而丢失已填的其他内容。
 */
@Composable
private fun QrScannerHost(
    scanning: Boolean,
    onResult: (String) -> Unit,
    onBack: () -> Unit,
    onResultWithFormat: ((String, String) -> Unit)? = null,
) {
    if (!scanning) return
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        QrScannerContent(
            onResult = onResult,
            onBack = onBack,
            onResultWithFormat = onResultWithFormat,
        )
    }
}

/**
 * 关联手机 App：从已安装应用里选，写入 `androidapp://<package>`
 * （Bitwarden 官方 URI 形态，服务端与其它客户端都能识别，自动填充按包名匹配）。
 */
@Composable
private fun AppPickerHost(show: Boolean, uris: SnapshotStateList<String>, onDismiss: () -> Unit) {
    if (!show) return
    AppPickerDialog(
        onDismiss = onDismiss,
        onPick = { packageName ->
            val uri = UriFormat.androidAppUri(packageName)
            if (uri !in uris) uris.add(uri)
            onDismiss()
        },
    )
}

/**
 * 分区小标题。
 *
 * 2026-09-13 观感：给每个分区配一枚 **16dp 主色图标**，标题字色也从
 * `onSurfaceVariant` 提到 `primary`。此前所有分区都是同一句灰字，二十来个输入框
 * 连成一片，眼睛没有落点；有了图标后「文件夹 / 类型 / 登录信息 / 自定义字段 / 备注」
 * 各自成块，扫视即可定位（对齐 Bastion「编辑页分区带头图」的做法，但只在
 * 分区标题一级加，不把每个输入框都包进卡片 —— 那样会把表单撑得更长）。
 */
@Composable
internal fun SectionLabel(text: String, icon: ImageVector) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UiSize.TightGap),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(Spacing.lg),
            // ⚠️ 2026-11-09：**从 tertiary 改成 primary**。此前图标是第三色、文字是主色，
            //    两者相距 4dp 却属于两个不同色相 —— 同一行出现了两个"重点"，
            //    互相削弱（8.4「一个元素只该说一件事」）。整行统一到 primary 后，
            //    分区标题才是一个整体，而不是"一个图标 + 一句标题"。
            //    ⚠️ 别再改回 tertiary「加点活力」：活力该由内容承担，标题只负责分层。
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** 表单分组卡片的圆角：大面 ⇒ [VaultixCorner.Panel]（与 `SettingsGroupCard` / `EntryCard` 同档）。 */

/**
 * 表单里**所有**输入框的字段名（`OutlinedTextField` 的 `label` 槽）。
 *
 * ## 为什么不各写各的
 *
 * 2026-10-04 观感问题：字段名走 `OutlinedTextField` 的默认样式 = M3 `bodyLarge`(16sp)，
 * 于是**二十来个字段名全都比卡片里的分区标题（`labelLarge` 14sp）更显眼**——
 * 层级完全倒挂：用户扫视时先看到一排「用户名 / 密码 / 网址」，却看不到
 * 「登录信息」这个分组标题。全表统一降到 `bodyMedium`(14sp) 后，
 * 分区标题与字段名同档，标题靠**图标 + 主色**赢，而不是靠字号。
 *
 * ⚠️ **只设 `style`，不设 `color`**：M3 会根据状态把 label 染成
 *    primary（有焦点）/ `onSurfaceVariant`（常态）/ error（出错）。
 *    在这里写死颜色会把这套状态提示全部弄丢 —— 那是可访问性的一部分。
 *
 * @param labelRes 字段名文案资源。
 * @param required 是否必填。为 `true` 时在文案后加一枚 `*`（见 `item_field_name`）。
 */
/**
 * 表单字段名的**共用落点**（11-07）：条目表单与验证码表单都要 14sp。
 *
 * ⚠️ 只设 `style` 不设 `color`：M3 会按状态把 label 染成 primary（有焦点）/
 *    onSurfaceVariant（常态）/ error（出错），写死颜色会把这套提示全弄丢。
 * 收 [String] 而不是资源 id，是因为 TOTP 页的 label 有 `secretLabel(type)`
 * 这类动态来源；`FormFieldLabel(labelRes)` 走资源 id 的那条路仍保留。
 */
@Composable
internal fun FormFieldText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun FormFieldLabel(labelRes: Int, required: Boolean = false) {
    if (required) {
        // 必填项常态就带星号：等到保存失败才红字提示，用户已经白填了一遍。
        // 常态强调 + 出错变红 = 两层，前者是"提前告知规则"，后者是"你违反了它"。
        Text(text = stringResource(labelRes) + "*", style = MaterialTheme.typography.bodyMedium)
    } else {
        Text(text = stringResource(labelRes), style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * 输入框前置的**语义徽章**（11-07 第六批）。
 *
 * 背景：全表单 16 个输入框原本都是同一种 `OutlinedTextField` + 一行灰字 label，
 * 除了密码有一层淡底，二十来个参数在视觉上完全同类 —— 用户反馈「表现形式单调」。
 * 给每个框配一枚主色容器小徽章后，扫视时能按图标定位字段，且不同类型有不同落点。
 *
 * ⚠️ 刻意不改输入框本身的 `shape` / `colors` / 字号：`Docs/07` §5 与 8.4 §74
 *    已把「4dp 顶角」「字段名 14sp」「四级间距阶梯」定稿，动它们会推翻真机验证过的结论。
 *    徽章只占 `leadingIcon` 槽，是**增量**，不重排任何已有结构。
 *
 * ⚠️ 用 `primaryContainer`（具名色档）而不是 `surface` 叠 alpha：
 *    8.4 明令禁止「同色叠 alpha」，那种写法在 `surfaceContainerHighest` 卡片上会糊掉边界。
 */
@Composable
internal fun FieldIcon(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(FIELD_ICON_BOX)
            .clip(VaultixCorner.Small)
            .background(MaterialTheme.colorScheme.tertiaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(UiSize.InlineIcon),
        )
    }
}

/** 输入框徽章外框：比 M3 `leadingIcon` 默认的 24dp 略大，但仍在 56dp 输入框内。 */
private val FIELD_ICON_BOX = 28.dp

/**
 * 关键字段的强调块：一层极淡的主色底 + 小圆角，把该字段圈出来。
 *
 * ## 为什么是"淡底"而不是"加粗字号"
 *
 * 8.4 的一条判据：**一个元素只该说一件事**。密码是这个表单里唯一
 * "填错了会出事"的字段，但它跟用户名、网址在**结构上完全同类**（都是文本框），
 * 所以不能靠改结构来区分—— 那会让表单长出一节专用布局。
 * 淡底是唯一能做到"一眼看见、但不改变结构"的手段。
 *
 * ⚠️ **必须换色档，不能同色叠 alpha**：卡片底是 `surfaceContainerHighest`，
 *    这里用 `tertiaryContainer`（M3 里与 surface 系列不同色相的具名档）。
 *    若用 `surfaceContainerHighest.copy(alpha = …)`，那正是 8.4 明令禁止的
 *    「同色叠 alpha」—— 边界会糊掉，等于没做。
 * ⚠️ 2026-11-07 两轮修正：原先 `primaryContainer.copy(alpha = 0.30f)` 半透明叠在
 *    卡片上，深色 / 动态取色下形成发闷硬边界（用户：「深色一点的边框，很生硬」）。
 *    第一次改成**不透明** `tertiaryContainer` 更糟：动态取色的 tertiaryContainer
 *    在深色主题下可能是亮粉紫，整块高亮直接糊成一坨刺眼色块（真机截图「灾难」）。
 *    ⇒ 最终用 `tertiaryContainer.copy(alpha = 0.10f)`：仍是**不同色相**（不是 8.4 禁止的
 *    同色叠 alpha），但压到与卡片几乎同明度，只留一层可辨的暖调，不再抢输入框。
 *    大面积表面色与 primary 主色一律不动 —— 10-05 那轮降饱和有 WCAG 实测撑着。
 */
@Composable
private fun EmphasisBlock(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(VaultixCorner.Small)
            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.10f))
            .padding(Spacing.md),
        content = content,
    )
}

/** 强调块的小圆角（它是卡的**内**部件，不是第四张卡）⇒ [VaultixCorner.Small]。 */

/**
 * 表单的**分组卡片**（2026-09-16 新增，取代此前的 `SectionLabel` + 淡分隔线）。
 *
 * ## 为什么从"分隔线"升级为"卡片"
 *
 * 旧方案是一条极淡的 `HorizontalDivider`，它的注释里写着当时的取舍：
 * 「不像卡片那样需要猜底色」—— 那是**保守**的选择。用户在看过实际效果后明确表示
 * 「想好看一点，不用那么理性和克制」，于是把当初主动排除的卡片方案捡回来。
 *
 * 卡片比分隔线多给了三样东西：**边界**（哪里是一个组）、**底色**（组的范围可见）、
 * **呼吸**（组内紧凑、组间留白，于是"结构"能一眼读出来）。
 *
 * ⚠️ 底色必须比宿主面板**低一档**：对话框面板是 `surfaceContainerHigh`，
 *    这里用 `surfaceContainerLow` —— 同色相叠会让卡片边界消失
 *    （这是 `VaultUnlockCard` 已经踩过的坑，别再犯）。
 *
 * ⚠️ **2026-09-20 用户反馈「不透明，上边标题部分遮住了显示内容」** —— 除了让位不足，
 *    这里还有一半责任：`surfaceContainerLow` 与壳顶部/底部条的 `surface` 亮度只差
 *    **1.049**（实测，见下），肉眼等同同色。于是内容滑到栏下面时，卡片与栏糊成一片，
 *    用户看到的就是"被遮住"而不是"从下面穿过"。
 *
 *    M3 亮色基线实测对比度（vs `surface`）：
 *    `surfaceContainerLow` 1.049 · `High` 1.164 · `Highest` 1.232。
 *
 *    ⇒ 改用 `surfaceContainerHighest`（1.232）：标题栏走的是 [VaultixExpressiveTopBar]
 *    的"收起即透明"逻辑，收起后卡片本该**可见地**从栏下滑过；明显一档的底色让
 *    「穿过」成立，同时给卡片一个真实的边界。
 *
 * ⚠️ **别指望卡片自己带边框来救** —— 那只会让"穿越"变成"一堵墙从标题下钻出来"。
 *    边界感来自**底色差**，不是描边。
 *
 * ⚠️ 横向**不加** padding：宿主 [FullScreenDialogShell] 已给正文 24dp 侧边距，
 *    再加会让卡片变得又窄又臃肿。
 */
@Composable
internal fun FormGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = VaultixCorner.Panel,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                // ⚠️ 2026-11-09：20.dp → Spacing.lg(16)。20 是 `Spacing` 标尺上**没有**的档，
                //    属于"手写值"：审查时看不出它和 16 / 24 谁该更大，也没法被 grep 统计。
                //    16dp 同时也是 `EntryCard` 的内边距 —— 表单卡与内容卡从此同一个值。
                .padding(Spacing.lg),
            content = content,
        )
    }
}

/**
 * 卡 1 内部「归属 → 类型专属字段」之间的**分界**。
 *
 * 2026-11-09（P1 第 5 条）之前，这两块是**两张独立的卡**，中间隔 24dp。
 * 合并成一张后需要一条视觉分界，否则「文件夹下拉框」和它下面的「用户名输入框」
 * 会贴在一起、被当成一件事（8.4：卡内小节之间 16dp，但这里语义跨度更大）。
 *
 * ⚠️ 用分隔线而不是再加 24dp 留白：留白在**同一张卡里**表达不了层级，
 *    只会让人以为排版错了（卡内没有"这是另一张卡"的意思）。
 *    折线 + 上下各 16dp，正好是"卡内换了一个话题"的量级。
 *
 * ⚠️ 必须是 `ColumnScope` 的**扩展函数**：`content: @Composable ColumnScope.() -> Unit`
 *    是带接收者的 lambda，只有处在 `ColumnScope` 里才能调用，也才能把该作用域
 *    继续传给内部（否则 Compose 编译器会把它当成多出一个 `p1` 参数的普通 lambda）。
 */
@Composable
private fun ColumnScope.TypeFieldsDivider(content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(Spacing.lg))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Spacer(Modifier.height(Spacing.lg))
    content()
}

/**
 * 表单头部：文件夹（库里有文件夹才显示）+ 类型选择（仅新建显示）。
 * 抽出的目的：控制主函数长度与圈复杂度；顺序对齐 Bitwarden 官方
 * （文件夹在最上，其次类型、名称）。
 *
 * ⚠️ 2026-10-04 观感：**字段↔字段 12dp，字段↔分区标题 8dp**。
 *    此前两处都是 8dp ⇒ 「文件夹 → 类型 → 名称」这三个控件
 *    加上各自的分区标题后，是一片等距的 8dp —— 眼睛分不出
 *    "这里换了一个控件"和"这里换了一个话题"。
 */
@Composable
private fun FormHeader(
    folders: List<VaultFolder>,
    folderId: String?,
    onFolderSelect: (String?) -> Unit,
    onCreateFolder: ((name: String, onCreated: (String) -> Unit) -> Unit)?,
    typeEditable: Boolean,
    selected: FormTypeChoice,
    choices: List<FormTypeChoice>,
    onChoiceSelect: (FormTypeChoice) -> Unit,
) {
    if (folders.isNotEmpty()) {
        SectionLabel(text = stringResource(R.string.item_folder), icon = Icons.Filled.Folder)
        Spacer(Modifier.height(Spacing.sm))
        FolderPicker(
            folders = folders,
            selectedId = folderId,
            onSelect = onFolderSelect,
            onCreateFolder = onCreateFolder,
        )
        Spacer(Modifier.height(Spacing.md))
    }
    if (typeEditable) {
        SectionLabel(text = stringResource(R.string.item_field_type), icon = Icons.Filled.Category)
        Spacer(Modifier.height(Spacing.sm))
        TypePicker(choices = choices, selected = selected, onSelect = onChoiceSelect)
        // 类型只在新建时可选：说清"为什么编辑页找不到类型选择器"，
        // 比让用户对着守恒守卫猜要省事。bodySmall + 次级色，不跟分区标题抢层级。
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = stringResource(R.string.item_type_locked_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // A3：被裁剪过的库（KDBX）补一行说明 —— 否则用户只看到两个筹码，
        // 会以为"功能没做完"而不是"这个库只支持这两种"。
        if (choices.size < VaultItemType.entries.size + 2) {
            Text(
                text = stringResource(R.string.item_type_kdbx_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Spacing.md))
    }
}

/**
 * 表单的**身份区**：条目名称（大字号、无外框）+ 收藏星标。
 *
 * ## 为什么移出卡片、为什么不用 `OutlinedTextField`
 *
 * 2026-11-09（P1 第 5 条）。名称是**这条目是什么**，其余字段是**它装了什么**。
 * 此前名称排在「文件夹」「类型」两个下拉框下面，三者同字号同类外观 ——
 * 用户打开表单要找"这条叫什么"，得先扫过两个不属于它的控件。
 *
 * M3 的判据：**页面级的主标识不该画成表单字段的样式**。一旦套上
 * `OutlinedTextField`，它在视觉上就与"用户名""密码"完全同类，读者只能靠
 * 位置和 label 判断谁是主标识 —— 那是让用户读结构，而不是让结构自己说话。
 *
 * ## 2026-11-09 第二轮：从「无框 TextField」再退一步到 `BasicTextField`
 *
 * 上一版用了 M3 的无框 `TextField`（带下划线）。用户看到后反馈：
 * 「这个填写名称是否太简陋啊」。确实简陋 —— 而且原因不是"不够花哨"，是**矛盾**：
 *
 * - 下划线在 M3 里确实表示"可编辑"，但它同时也是**未完成的表单字段**的外观
 *   （Material 的下划线输入框就是"待填"的标准像）；
 * - 而这里已经给了 `headlineSmall` 字号，是想表达"这是标题"。
 *
 * 一个元素同时说"我是标题"和"我是待填字段"，两种语义互相拆台，读起来就是"简陋"
 * ——不是少画了装饰，是**没有一个明确的主张**。
 *
 * ⇒ 明确主张：**它是标题，不是表单字段**。于是：
 * - 去掉下划线（那是表单字段的语法，标题不需要）；
 * - 字段名独立成一行 `labelLarge` + `primary`，与表单里其它字段名同一档字号，
 *   但用主色标记"这是主标识"；
 * - 空值时用 `item_name_placeholder` 占位（"未命名条目"），而不是让用户面对一条空白下划线
 *   —— **空标题也有话说**，这是"简陋"的另一半来源；
 * - 光标用 `SolidColor(primary)`，即使没有下划线和框，聚焦时仍有明确的视觉反馈。
 *
 * ⚠️ 收藏星标留在同一行右侧、且 `Top` 对齐：它与名称是**同一件事**（我怎么称呼/标记这条），
 *    分开会让它变成一行孤零零的图标；而居中对齐会在长标题换行时让它"飘"到中间。
 * ⚠️ 出错提示改为字段名下的一行红字（原来走 `supportingText`，那只属于 TextField）。
 *    校验时机没变：仍在点「保存」时检查，不是边打字边报错。
 */
@Composable
private fun ItemIdentityHeader(
    name: String,
    onNameChange: (String) -> Unit,
    favorite: Boolean,
    onFavoriteChange: (Boolean) -> Unit,
    showError: Boolean,
    /** 名称框的字段名（WiFi 模式下换成「网络名称 (SSID)」）。 */
    nameLabelRes: Int = R.string.item_field_name,
) {
    Row(
        // `Top` 而不是 `CenterVertically`：名称一旦换成两行（长标题）或出现错误提示，
        // 星标若跟着居中就会在视觉上"飘"到中间，脱离它所属的那一行文字。
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            // 字段名走 labelLarge + primary，与表单里其余字段名的 14sp 同一档 ——
            // 但**颜色**不同：这是本页的主标识，label 也该是 primary 而不是灰字。
            Text(
                text = stringResource(nameLabelRes) + "*",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = Spacing.xs),
            )
            // 名称输入：**不用 `TextField` 的下划线，也不套输入框**。
            // 下划线在 M3 里确实表示"可编辑"，但它同时也是"未完成的表单字段"的外观；
            // 页面级主标识不该长成"待填的表单"，而应该是一个**已经写着内容的大标题**。
            // 空的名称因此显示占位文案（"未命名条目"），而不是让用户面对一条空白下划线。
            BasicTextField(
                value = name,
                onValueChange = onNameChange,
                textStyle = MaterialTheme.typography.headlineSmall.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                singleLine = true,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { inner ->
                    Box {
                        // 占位：只在真的为空时出现，且颜色只用 onSurfaceVariant（不用 alpha 叠色）。
                        if (name.isEmpty()) {
                            Text(
                                text = stringResource(R.string.item_name_placeholder),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (showError) {
                Text(
                    text = stringResource(R.string.item_name_required),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
        }
        IconButton(onClick = { onFavoriteChange(!favorite) }) {
            Icon(
                imageVector = if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                contentDescription = stringResource(R.string.item_favorite),
                tint = if (favorite) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

/** 主密码二次验证开关（对齐 Bitwarden「附加选项」）。 */
@Composable
private fun RepromptToggle(
    reprompt: VaultReprompt,
    onRepromptChange: (VaultReprompt) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.item_reprompt),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.item_reprompt_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = reprompt == VaultReprompt.Password,
            onCheckedChange = {
                onRepromptChange(if (it) VaultReprompt.Password else VaultReprompt.None)
            },
        )
    }
}

/**
 * 文件夹选择（对齐 Bitwarden：名称上方）。
 *
 * 只在 [folders] 非空时由调用方渲染——未解锁 / 库还没有文件夹时隐藏，
 * 不显示一个「永远无选项」的下拉。
 *
 * ## 2026-11-09：补「新建文件夹」入口（用户反馈第 1 条）
 *
 * 此前这里**只能从既有文件夹里挑**，用户想在新建条目的同时建一个新分类，
 * 只能先退出表单 → 去文件夹页建 → 再回来重填。而文件夹创建能力早就有了
 * （`FolderRepository.createFolder` + [io.vaultix.vaultix.ui.folders.FolderNameDialog]），
 * 纯粹是这个下拉没接上 —— 与 #255「资源存在但没接线」同一种失败。
 *
 * ⚠️ 新建成功后**自动选中**新文件夹：用户点「新建文件夹」的意图就是"我想把这条
 *    放进那个还不存在的分类里"，建完停在"无文件夹"等于让他再点一次。
 *
 * @param onCreateFolder 非空才显示「新建文件夹」那一项；为 null 表示调用方
 *   没有写能力（读-only 场景），此时下拉退化成纯选择器。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderPicker(
    folders: List<VaultFolder>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onCreateFolder: ((name: String, onCreated: (String) -> Unit) -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val selected = folders.firstOrNull { it.id == selectedId }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected?.name ?: stringResource(R.string.item_folder_none),
            onValueChange = {},
            readOnly = true,
            label = { FormFieldLabel(R.string.item_folder) },
            leadingIcon = { FieldIcon(Icons.Filled.Folder) },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.item_folder_none)) },
                onClick = {
                    onSelect(null)
                    expanded = false
                },
            )
            folders.forEach { folder ->
                DropdownMenuItem(
                    text = { Text(folder.name) },
                    onClick = {
                        onSelect(folder.id)
                        expanded = false
                    },
                )
            }
            if (onCreateFolder != null) {
                // 与上面几项用一条分隔线隔开：它是**动作**，不是**选项**。
                // 混成一排的话，用户扫列表时会把"新建文件夹"当成一个叫这名字的文件夹。
                HorizontalDivider()
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.folder_create_new),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.CreateNewFolder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = {
                        expanded = false
                        creating = true
                    },
                )
            }
        }
    }
    if (creating && onCreateFolder != null) {
        FolderNameDialog(
            title = stringResource(R.string.folder_create_new),
            initialName = "",
            busy = false,
            onDismiss = { creating = false },
            onConfirm = { name ->
                creating = false
                onCreateFolder(name) { newId -> onSelect(newId) }
            },
        )
    }
}

/**
 * 新建条目的类型选择：一行可选筹码，选中态即当前类型。
 *
 * 2026-12-09：筹码含 WiFi / 条码两枚虚拟项（底层仍是 Login / SecureNote + marker）。
 * ★ 用等宽网格而非 FlowRow：6~7 枚时字数不同的筹码参差难看（用户真机反馈），
 *   等宽 2 列对齐且每枚都是完整点击热区。
 *
 * @param choices 真实类型 + 两个虚拟筹码（见 [buildChoices]）。
 */
/**
 * 类型选择器（折叠式，2026-12-09 用户拍板）。
 *
 * 默认只显示**当前类型一行**（≈50dp）+「更换类型」按钮；点更换才弹底部面板展示全部 7 枚。
 * 起因：7 枚 56dp 大卡片常驻占约 248dp，把密码字段顶到屏幕外，而新建密码时根本不需要动类型。
 * 折叠后 WiFi / 条码仍在弹层里、且保留 B 方案大卡片与按下手感，入口没被藏掉。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypePicker(
    choices: List<FormTypeChoice>,
    selected: FormTypeChoice,
    onSelect: (FormTypeChoice) -> Unit,
) {
    var sheetOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 当前类型：复用同一张卡片样式，但不可点（点它等于点「更换」，统一入口）。
        TypeChoiceCard(
            choice = selected,
            selected = true,
            onSelect = { sheetOpen = true },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Spacing.sm))
        OutlinedButton(onClick = { sheetOpen = true }) {
            Text(stringResource(R.string.item_type_change))
        }
    }
    if (sheetOpen) {
        TypeChoiceSheet(
            choices = choices,
            selected = selected,
            onSelect = { choice ->
                sheetOpen = false
                onSelect(choice)
            },
            onDismiss = { sheetOpen = false },
        )
    }
}

/** 类型选择弹层：全部筹码仍用 B 方案大卡片网格，选中即关闭。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypeChoiceSheet(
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
    val scheme = MaterialTheme.colorScheme
    val container = when {
        selected -> scheme.primary
        pressed -> scheme.primaryContainer
        else -> scheme.surfaceVariant
    }
    val content = if (selected) scheme.onPrimary else scheme.onSurface
    Card(
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .heightIn(min = 56.dp)
            .graphicsLayer {
                val scale = if (pressed) 0.94f else 1f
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
            Text(
                text = stringResource(choice.labelRes()),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

/** 类型筹码 → 图标（与详情页 / 表单分区保持同一套语义）。 */
private fun choiceIcon(choice: FormTypeChoice): ImageVector = when (choice) {
    is FormTypeChoice.Real -> when (choice.type) {
        VaultItemType.Login -> Icons.Filled.Key
        VaultItemType.SecureNote -> Icons.Filled.Notes
        VaultItemType.Card -> Icons.Filled.CreditCard
        VaultItemType.Identity -> Icons.Filled.Person
        VaultItemType.SshKey -> Icons.Filled.Language
    }
    FormTypeChoice.Wifi -> Icons.Filled.Wifi
    FormTypeChoice.Barcode -> Icons.Filled.QrCode2
}

/**
 * WiFi 表单的接线容器（值 + 回调打包成单一参数传入 [ItemFormBody]）。
 * 用普通类而非 data class：只在组合期构造，不参与相等比较。
 */
private class WifiFormState(
    val enabled: Boolean,
    val meta: VaultWifiMeta,
    val onMetaChange: (VaultWifiMeta) -> Unit,
    val onScan: () -> Unit,
    val scanError: String?,
)

/** 条码表单的接线容器（值 + 回调打包成单一参数传入 [ItemFormBody]）。 */
private class BarcodeFormState(
    val enabled: Boolean,
    val meta: VaultBarcodeMeta,
    val onMetaChange: (VaultBarcodeMeta) -> Unit,
    val onScan: () -> Unit,
)

/** 扫码结果 → WiFi 元数据（纯函数，便于单测钉死映射）。 */
internal fun wifiMetaOf(creds: WifiQrCredentials): VaultWifiMeta = VaultWifiMeta(
    auth = creds.authType.name,
    hidden = creds.hidden,
    raw = if (creds.authType == WifiAuthType.UNKNOWN) creds.authTypeRaw else "",
)

/** WiFi 扫码回填的三项内容（SSID/密码 回填主状态，meta 回填 marker）。 */
private data class WifiScanFill(
    val ssid: String,
    val password: String,
    val meta: VaultWifiMeta,
)

/** 解析 WiFi 分享码为回填内容；非 WiFi 码 / 损坏返回 null。 */
private fun wifiFillOf(text: String): WifiScanFill? =
    WifiQrParser.parse(text)?.let { WifiScanFill(it.ssid, it.password, wifiMetaOf(it)) }

/** 认证类型枚举名 → UI 文案。 */
private fun wifiAuthLabel(auth: String): Int {
    val type = runCatching { WifiAuthType.valueOf(auth) }
        .getOrDefault(WifiAuthType.UNKNOWN)
    return when (type) {
        WifiAuthType.NONE -> R.string.wifi_auth_none
        WifiAuthType.WEP -> R.string.wifi_auth_wep
        WifiAuthType.WPA -> R.string.wifi_auth_wpa
        WifiAuthType.ENTERPRISE -> R.string.wifi_auth_enterprise
        WifiAuthType.UNKNOWN -> R.string.wifi_auth_unknown
    }
}

/** 条码模式的字段区；非条码的普通安全笔记不显示任何专属字段。 */
@Composable
private fun ColumnScope.BarcodeOrEmpty(barcode: BarcodeFormState, fields: FormBodyFields) {
    if (!barcode.enabled) return
    TypeFieldsDivider {
        BarcodeFields(
            meta = barcode.meta,
            onMetaChange = barcode.onMetaChange,
            password = fields.password,
            onPasswordChange = fields.onPasswordChange,
            onScan = barcode.onScan,
        )
    }
}

/**
 * 条码 / 二维码条目专属字段（SecureNote + marker）。
 *
 * 码内容放在 [password]（密码框，默认遮蔽）——条码值常是会员号 / 票据，不该明文示人；
 * 码制存 marker。扫码回填复用与 TOTP 相同的 [QrScannerHost]，由 scanMode=Barcode 路由。
 *
 * @param onScan 打开扫码（条码模式）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BarcodeFields(
    meta: VaultBarcodeMeta,
    onMetaChange: (VaultBarcodeMeta) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    onScan: () -> Unit,
) {
    SectionLabel(text = stringResource(R.string.section_barcode), icon = Icons.Filled.QrCode2)
    Spacer(Modifier.height(Spacing.sm))
    Text(
        text = stringResource(R.string.barcode_scan_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Spacing.sm))
    TextButton(onClick = onScan) {
        Icon(
            Icons.Filled.QrCodeScanner,
            contentDescription = null,
            modifier = Modifier.size(UiSize.InlineIcon),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(stringResource(R.string.barcode_scan_action))
    }
    Spacer(Modifier.height(Spacing.md))

    var reveal by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = password,
        onValueChange = onPasswordChange,
        label = { FormFieldLabel(R.string.item_field_barcode_content) },
        leadingIcon = { FieldIcon(Icons.Filled.QrCode2) },
        singleLine = true,
        visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { reveal = !reveal }) {
                Icon(
                    imageVector = if (reveal) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = stringResource(R.string.item_reveal_value),
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(Spacing.md))

    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = barcodeFormatLabelRes(meta.format)
                ?.let { stringResource(it) } ?: meta.format,
            onValueChange = {},
            readOnly = true,
            label = { FormFieldLabel(R.string.item_field_barcode_format) },
            leadingIcon = { FieldIcon(Icons.Filled.QrCode2) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            BARCODE_FORMATS.forEach { format ->
                DropdownMenuItem(
                    text = { Text(barcodeFormatLabelRes(format)?.let { stringResource(it) } ?: format) },
                    onClick = { onMetaChange(meta.copy(format = format)); expanded = false },
                )
            }
        }
    }
}

/** 常用码制（ZXing BarcodeFormat.name）——覆盖扫码能识别的主流一维码 / 二维码。 */
private val BARCODE_FORMATS = listOf(
    "QR_CODE", "CODE_128", "CODE_39", "EAN_13", "EAN_8", "UPC_A", "ITF", "PDF_417",
)

/** 码制名 → 展示文案（ZXing 名保留在括号里，便于核对）。 */
@androidx.annotation.StringRes
private fun barcodeFormatLabelRes(format: String): Int? = when (format) {
    "QR_CODE" -> R.string.barcode_format_qr
    else -> null
}

/**
 * WiFi 条目专属字段（复用 Login 的 username=企业身份 / password=WiFi 密码，
 * SSID 走顶部的名称框）。含扫码回填，复用与 TOTP 相同的 [QrScannerHost]。
 *
 * @param username 企业身份（EAP Identity），普通家庭网络留空即可。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WifiFields(
    meta: VaultWifiMeta,
    onMetaChange: (VaultWifiMeta) -> Unit,
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    onScan: () -> Unit,
    scanError: String?,
) {
    SectionLabel(text = stringResource(R.string.section_wifi), icon = Icons.Filled.Wifi)
    Spacer(Modifier.height(Spacing.sm))
    // 扫码回填入口：说明文案 + 按钮。扫到 WIFI: 码会同时填 SSID（名称框）/ 密码 / 加密方式 / 隐藏网络。
    Text(
        text = stringResource(R.string.wifi_scan_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Spacing.sm))
    TextButton(onClick = onScan) {
        Icon(
            Icons.Filled.QrCodeScanner,
            contentDescription = null,
            modifier = Modifier.size(UiSize.InlineIcon),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(stringResource(R.string.wifi_scan_qr))
    }
    if (scanError != null) {
        Text(
            text = scanError,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    Spacer(Modifier.height(Spacing.md))

    var revealPassword by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = password,
        onValueChange = onPasswordChange,
        label = { FormFieldLabel(R.string.item_field_wifi_password) },
        leadingIcon = { FieldIcon(Icons.Filled.Key) },
        singleLine = true,
        visualTransformation = if (revealPassword) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { revealPassword = !revealPassword }) {
                Icon(
                    imageVector = if (revealPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = stringResource(R.string.item_reveal_value),
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(Spacing.md))

    // 加密方式下拉（只读选择的枚举，避免自由输入导致值漂移）。
    var authExpanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = authExpanded,
        onExpandedChange = { authExpanded = it },
    ) {
        OutlinedTextField(
            value = stringResource(wifiAuthLabel(meta.auth)),
            onValueChange = {},
            readOnly = true,
            label = { FormFieldLabel(R.string.item_field_wifi_auth) },
            leadingIcon = { FieldIcon(Icons.Filled.Wifi) },
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = authExpanded)
            },
            modifier = Modifier.fillMaxWidth().menuAnchor(),
        )
        ExposedDropdownMenu(
            expanded = authExpanded,
            onDismissRequest = { authExpanded = false },
        ) {
            WifiAuthType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(stringResource(wifiAuthLabel(type.name))) },
                    onClick = {
                        onMetaChange(meta.copy(auth = type.name, raw = ""))
                        authExpanded = false
                    },
                )
            }
        }
    }
    Spacer(Modifier.height(Spacing.md))

    // 隐藏网络开关。
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.item_field_wifi_hidden),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(if (meta.hidden) R.string.wifi_hidden_yes else R.string.wifi_hidden_no),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = meta.hidden,
            onCheckedChange = { onMetaChange(meta.copy(hidden = it)) },
        )
    }
    Spacer(Modifier.height(Spacing.md))

    // 企业身份（EAP）：仅企业级网络需要，普通网络留空。
    OutlinedTextField(
        value = username,
        onValueChange = onUsernameChange,
        label = { FormFieldLabel(R.string.item_field_wifi_identity) },
        leadingIcon = { FieldIcon(Icons.Filled.Person) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    // 未知认证类型提示：扫码扫到认不出的 T 值时，提示用户手动核对加密方式。
    if (meta.auth == WifiAuthType.UNKNOWN.name && meta.raw.isNotBlank()) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = stringResource(R.string.wifi_auth_unknown) + ": " + meta.raw,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** 登录条目专属字段：用户名 / 密码（含强度条）/ 网址 / TOTP 密钥。 */
@Composable
private fun LoginFields(
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    uris: SnapshotStateList<String>,
    totp: String,
    onTotpChange: (String) -> Unit,
    onScanTotp: () -> Unit,
    onPickApp: () -> Unit,
) {
    SectionLabel(text = stringResource(R.string.section_login), icon = Icons.Filled.Person)
    Spacer(Modifier.height(Spacing.sm))
    OutlinedTextField(
        value = username,
        onValueChange = onUsernameChange,
        label = { FormFieldLabel(R.string.item_field_username) },
        leadingIcon = { FieldIcon(Icons.Filled.Person) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    // 字段 ↔ 字段 = 12dp（阶梯第2 档）。原先这里是 8dp，与「分区标题↔首字段」
    // 同值 ⇒ 分组标题反而没跟自己的字段连成一组。
    Spacer(Modifier.height(Spacing.md))
    var showGenerator by remember { mutableStateOf(false) }
    // 明文查看开关：编辑已有条目时必须能确认原密码（否则只见掩码圆点，
    // 唯一能明文看到的反而是骰子生成的随机密码——Bitwarden 编辑页同款眼睛按钮）
    var revealPassword by remember { mutableStateOf(false) }
    // ⚠️ 2026-10-04 观感：密码 + 强度条裹进 [EmphasisBlock]。
    //    此前它与用户名、网址、TOTP **排成一列同规格文本框**，
    //    而它是全表单唯一"填错会出事"的字段—— 视觉上没有任何区别。
    EmphasisBlock {
        OutlinedTextField(
            value = password,
            onValueChange = onPasswordChange,
            label = { FormFieldLabel(R.string.item_field_password) },
            leadingIcon = { FieldIcon(Icons.Filled.Key) },
            singleLine = true,
            visualTransformation = if (revealPassword) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                Row {
                    IconButton(onClick = { revealPassword = !revealPassword }) {
                        Icon(
                            imageVector = if (revealPassword) {
                                Icons.Filled.VisibilityOff
                            } else {
                                Icons.Filled.Visibility
                            },
                            contentDescription = stringResource(R.string.item_reveal_value),
                        )
                    }
                    // 随机密码生成（Bastion 同款能力）：弹出选项对话框后回填
                    IconButton(onClick = { showGenerator = true }) {
                        Icon(
                            Icons.Filled.Casino,
                            contentDescription = stringResource(R.string.item_generate_password),
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        // 强度条与输入框描边之间原先是 0 距离，视觉上像"长在框底"。
        // 进入带内边距的强调块后必须给 8dp，否则贴边更明显。
        Spacer(Modifier.height(Spacing.sm))
        PasswordStrengthHint(password = password)
    }
    if (showGenerator) {
        PasswordGeneratorDialog(
            onUse = {
                onPasswordChange(it)
                showGenerator = false
            },
            onDismiss = { showGenerator = false },
        )
    }
    // 卡内小节 ↔ 小节 = 16dp（阶梯第 3 档）。原先是 12dp，
    // 与上面的字段间距同值 ⇒ 「网址」「TOTP」两个分区标题
    // 看起来只是又一个字段，而不是换了一个话题。
    Spacer(Modifier.height(Spacing.lg))
    SectionLabel(text = stringResource(R.string.section_uris), icon = Icons.Filled.Language)
    Spacer(Modifier.height(Spacing.sm))
    UriListEditor(
        uris = uris,
        onAdd = { uris.add("") },
        onRemove = { uris.removeAt(it) },
        onPickApp = onPickApp,
    )
    Spacer(Modifier.height(Spacing.lg))
    SectionLabel(text = stringResource(R.string.section_totp), icon = Icons.Filled.Timer)
    Spacer(Modifier.height(Spacing.sm))
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = totp,
            onValueChange = onTotpChange,
            label = { FormFieldLabel(R.string.section_totp) },
            leadingIcon = { FieldIcon(Icons.Filled.Timer) },
            placeholder = { Text(stringResource(R.string.item_totp_hint)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onScanTotp) {
            Icon(
                Icons.Filled.QrCodeScanner,
                contentDescription = stringResource(R.string.item_scan_totp),
            )
        }
    }
}

/**
 * 按 [labels] 顺序渲染一组单行输入框，值就地写入 [values]（索引一一对应）。
 * 银行卡与身份字段共用：避免为 18 个字段各声明一个状态变量。
 *
 * [range] 用来渲染一个连续子集，索引仍指向 [values] 的原始位置（身份分组用）。
 * 字段名与顺序的真源始终是 [labels] / [values]，这里只切视窗、不重排。
 */
@Composable
private fun LabeledFields(
    labels: List<Int>,
    values: SnapshotStateList<String>,
    range: IntRange = labels.indices,
) {
    // 12dp 是阶梯里的「字段 ↔ 字段」第 2 档，与「小节↔小节 16」「卡片↔卡片 24」
    // 拉开后才成立。身份字段现在还有 4 个小节标题承担语义分组，但**字段之间
    // 仍是 12dp** —— 别因为加了标题就去改这个值（8.4-part1 已论证过）。
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        range.forEach { index ->
            OutlinedTextField(
                value = values[index],
                onValueChange = { values[index] = it },
                label = { FormFieldLabel(labels[index]) },
                leadingIcon = { FieldIcon(Icons.Filled.Tune) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 银行卡专属字段。
 *
 * 前三项各占整行（卡号是最长的一串，不该被挤窄）；有效期月/年**并排**——
 * 它们本来就是一个值（MM/YY），拆成两行会被读成两次独立任务。
 * CVV 单独一行并用 Key 图标，表达"这是安全码"而不是又一个文本字段。
 */
@Composable
private fun CardFields(values: SnapshotStateList<String>) {
    SectionLabel(text = stringResource(R.string.section_card), icon = Icons.Filled.CreditCard)
    Spacer(Modifier.height(Spacing.sm))
    LabeledFields(CARD_LABELS, values, 0..CARD_LAST_SINGLE_LINE_INDEX)
    Spacer(Modifier.height(Spacing.md))
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        OutlinedTextField(
            value = values[CARD_EXP_MONTH_INDEX],
            onValueChange = { values[CARD_EXP_MONTH_INDEX] = it },
            label = { FormFieldLabel(R.string.card_exp_month) },
            leadingIcon = { FieldIcon(Icons.Filled.Timer) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = values[CARD_EXP_YEAR_INDEX],
            onValueChange = { values[CARD_EXP_YEAR_INDEX] = it },
            label = { FormFieldLabel(R.string.card_exp_year) },
            leadingIcon = { FieldIcon(Icons.Filled.Timer) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(Spacing.md))
    OutlinedTextField(
        value = values[CARD_CVV_INDEX],
        onValueChange = { values[CARD_CVV_INDEX] = it },
        label = { FormFieldLabel(R.string.card_cvv) },
        leadingIcon = { FieldIcon(Icons.Filled.Key) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * 身份字段语义分组：18 个字段按现有顺序切成 4 组，只加小标题。
 *
 * 字段清单 [IDENTITY_LABELS]、顺序、索引、写路径**一概不动** —— 分组标题只是
 * 让读者知道"现在在填哪一类"，不引入 #284 那种"存了读不回来"的新字段。
 * 组间 16dp 用的是「小节↔小节」那一档；组内仍是 12dp，没有新间距值。
 */
@Composable
private fun IdentityFields(values: SnapshotStateList<String>) {
    SectionLabel(text = stringResource(R.string.section_identity), icon = Icons.Filled.Badge)
    Spacer(Modifier.height(Spacing.sm))
    IDENTITY_GROUPS.forEachIndexed { index, (labelRes, range) ->
        if (index > 0) Spacer(Modifier.height(Spacing.lg))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.sm))
        LabeledFields(IDENTITY_LABELS, values, range)
    }
}

/**
 * SSH 密钥输入（S22）：私钥 / 公钥多行，指纹单行 + 「生成密钥对」入口。
 *
 * 三项都用**等宽**：密钥是机器文本，等宽便于逐字符核对（与详情页一致）。
 * 用 `LocalTextStyle.current.copy(...)` 而非自建 `TextStyle` —— 前者恰好等于
 * 输入框的默认样式只换字体，因此不可能把主题文字色弄丢。
 *
 * 私钥**不遮蔽**，与详情页 `SshKeySection`（明文 + 复制）保持一致；表单里遮蔽
 * 反而让用户没法确认自己粘对了没有 —— 而「确认贴对了」正是本表单要解决的问题。
 *
 * 指纹由公钥驱动：公钥的 onValueChange 走 [applyPublicKeyChange]，
 * 「自动 / 手动」的判定逻辑都在那边（纯函数，已单测）。
 *
 * 「生成密钥对」放在**最上面**（施工单 §3）：它回答的是"我还没有钥匙"，
 * 排在三个输入框之前才符合先来后到；生成完私钥不可再生，故先问覆盖、再留备份提示。
 */
@Composable
private fun SshKeyFields(values: SnapshotStateList<String>) {
    SectionLabel(text = stringResource(R.string.section_ssh_key), icon = Icons.Filled.Key)
    Spacer(Modifier.height(Spacing.sm))
    // 生成态放在本函数内：它是"这个表单刚生成过一对"的事实，跟着表单走即可。
    var showOverwriteConfirm by rememberSaveable { mutableStateOf(false) }
    var showGenerator by rememberSaveable { mutableStateOf(false) }
    var showBackupNotice by rememberSaveable { mutableStateOf(false) }
    SshGenerateButton(onClick = {
        if (values[SSH_PRIVATE_KEY_INDEX].isBlank() && values[SSH_PUBLIC_KEY_INDEX].isBlank()) {
            showGenerator = true
        } else {
            showOverwriteConfirm = true
        }
    })
    if (showBackupNotice) {
        SshBackupNotice(onDismiss = { showBackupNotice = false })
        Spacer(Modifier.height(Spacing.sm))
    }
    if (showOverwriteConfirm) {
        SshOverwriteConfirmDialog(
            onConfirm = {
                showOverwriteConfirm = false
                showGenerator = true
            },
            onDismiss = { showOverwriteConfirm = false },
        )
    }
    if (showGenerator) {
        SshKeyGenerateDialog(
            onGenerated = { pair ->
                values[SSH_PRIVATE_KEY_INDEX] = pair.privateKeyPem
                // 走 applyPublicKeyChange 而不是直接赋值：指纹的"跟随公钥"判定在那里，
                // 手改过的指纹不该被静默改写。
                applyPublicKeyChange(values, pair.publicKey)
                showGenerator = false
                showBackupNotice = true
            },
            onDismiss = { showGenerator = false },
        )
    }
    // 2026-10-04 观感：私钥/公钥/指纹是三个**并列字段**，属阶梯第 2 档 = 12dp。
    // 原先全是 8dp，与表单其它字段（12dp）不一致 —— 同一档留白出现两个值。
    Spacer(Modifier.height(Spacing.md))
    val monospace = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)
    OutlinedTextField(
        value = values[SSH_PRIVATE_KEY_INDEX],
        onValueChange = { values[SSH_PRIVATE_KEY_INDEX] = it },
        label = { FormFieldLabel(R.string.ssh_private_key) },
        leadingIcon = { FieldIcon(Icons.Filled.Key) },
        minLines = SSH_KEY_MIN_LINES,
        maxLines = SSH_KEY_MAX_LINES,
        textStyle = monospace,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(Spacing.md))
    OutlinedTextField(
        value = values[SSH_PUBLIC_KEY_INDEX],
        onValueChange = { applyPublicKeyChange(values, it) },
        label = { FormFieldLabel(R.string.ssh_public_key) },
        leadingIcon = { FieldIcon(Icons.Filled.Key) },
        minLines = SSH_KEY_MIN_LINES,
        maxLines = SSH_KEY_MAX_LINES,
        textStyle = monospace,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(Spacing.md))
    OutlinedTextField(
        value = values[SSH_FINGERPRINT_INDEX],
        onValueChange = { values[SSH_FINGERPRINT_INDEX] = it },
        label = { FormFieldLabel(R.string.ssh_fingerprint) },
        leadingIcon = { FieldIcon(Icons.Filled.Badge) },
        supportingText = { Text(stringResource(R.string.ssh_fingerprint_hint)) },
        singleLine = true,
        textStyle = monospace,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** SSH 密钥输入框的行数区间：私钥可能很长，给足可视空间又不至于撑爆整页。 */
private const val SSH_KEY_MIN_LINES = 3
private const val SSH_KEY_MAX_LINES = 8

/**
 * 密码强度条（Docs/08 S10）：分值 0–100 → 五档（弱/一般/良好/强/非常强），
 * 仅做提示不做门槛；空密码不渲染（保持编辑空表单轻量）。
 * 颜色递进：弱=error，一般=tertiary，良好及以上=primary。
 */
@Composable
private fun PasswordStrengthHint(password: String) {
    if (password.isEmpty()) return
    val score = PasswordStrength.score(password)
    val level = PasswordStrength.levelOf(score)
    val color = when (level) {
        PasswordStrength.Level.WEAK -> MaterialTheme.colorScheme.error
        PasswordStrength.Level.FAIR -> MaterialTheme.colorScheme.tertiary
        PasswordStrength.Level.GOOD,
        PasswordStrength.Level.STRONG,
        PasswordStrength.Level.VERY_STRONG,
        -> MaterialTheme.colorScheme.primary
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(
            progress = { score / 100f },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            text = stringResource(strengthLabelRes(level)),
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

private fun strengthLabelRes(level: PasswordStrength.Level): Int = when (level) {
    PasswordStrength.Level.WEAK -> R.string.password_strength_weak
    PasswordStrength.Level.FAIR -> R.string.password_strength_fair
    PasswordStrength.Level.GOOD -> R.string.password_strength_good
    PasswordStrength.Level.STRONG -> R.string.password_strength_strong
    PasswordStrength.Level.VERY_STRONG -> R.string.password_strength_very_strong
}

/**
 * 多网址编辑（对齐 Bitwarden login.uris 可多值）：逐条输入，可增删。
 * [uris] 为就地可变列表，编辑直接回写索引以保持 UI 同步。
 */
@Composable
private fun UriListEditor(
    uris: SnapshotStateList<String>,
    onAdd: () -> Unit,
    onRemove: (Int) -> Unit,
    onPickApp: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        uris.forEachIndexed { index, uri ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = uri,
                    onValueChange = { uris[index] = it },
                    label = {
                        // 11-07：原先直接 Text(...) 走默认 16sp，是 8.4 §74
                        // 「全表字段名 14sp」漏掉的一处层级倒挂，一并补齐。
                        FormFieldLabel(
                            if (uri.startsWith(UriFormat.ANDROID_APP_SCHEME, ignoreCase = true)) {
                                R.string.item_field_app_package
                            } else {
                                R.string.item_field_uri
                            },
                        )
                    },
                    leadingIcon = { FieldIcon(Icons.Filled.Language) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = Spacing.xs),
                )
                IconButton(onClick = { onRemove(index) }) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.item_remove_uri),
                        modifier = Modifier.size(UiSize.InlineIcon),
                    )
                }
            }
            Spacer(Modifier.height(Spacing.sm))
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onAdd, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(UiSize.InlineIcon))
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.item_add_uri))
            }
            // 关联手机 App：等价于 Bitwarden 在网址里填 androidapp://包名，
            // 但用户不该手敲包名——这里给一个应用列表直接选。
            TextButton(onClick = onPickApp, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Android, contentDescription = null, modifier = Modifier.size(UiSize.InlineIcon))
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.item_add_app))
            }
        }
    }
}

/**
 * 自定义字段编辑器（对齐 Bitwarden 官方「添加自定义字段」）。
 *
 * 2026-12-15 折叠卡片（方案 A）：已填字段默认折叠成**一行摘要**，点一下展开成
 * 名称 / 值 / 类型三行编辑态，点「完成」收起。连续添加多个字段不再把表单撑爆。
 *
 * ⚠️ 展开索引只存在 [remember]（不进 saver）：进程重建后全部折叠是可接受的，
 * 字段内容本身仍由 `CUSTOM_FIELD_LIST_SAVER` 完整恢复。
 * 值的形态随 [CustomFieldType] 变化（Boolean 开关 / Hidden 可揭示 / Linked 选标准字段）。
 */
@Composable
private fun CustomFieldsEditor(fields: SnapshotStateList<VaultCustomField>) {
    var expandedIndex by remember { mutableStateOf<Int?>(null) }
    var pendingFocusIndex by remember { mutableStateOf<Int?>(null) }
    val nameFocus = remember { FocusRequester() }

    /** 删除时同步修正两个索引，避免它们指向「后一个字段」造成误展开 / 误聚焦。 */
    fun shiftAfterRemoval(removed: Int) {
        val expanded = expandedIndex
        expandedIndex = when {
            expanded == removed -> null
            expanded != null && expanded > removed -> expanded - 1
            else -> expanded
        }
        val pending = pendingFocusIndex
        pendingFocusIndex = when {
            pending == removed -> null
            pending != null && pending > removed -> pending - 1
            else -> pending
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        fields.forEachIndexed { index, field ->
            if (expandedIndex == index) {
                CustomFieldEditor(
                    field = field,
                    nameFocus = nameFocus,
                    onFieldChange = { fields[index] = it },
                    onDone = {
                        if (customFieldEmpty(field)) {
                            fields.removeAt(index)
                            shiftAfterRemoval(index)
                        } else {
                            expandedIndex = null
                        }
                        pendingFocusIndex = null
                    },
                    onRemove = {
                        fields.removeAt(index)
                        shiftAfterRemoval(index)
                    },
                )
            } else {
                CustomFieldSummary(
                    field = field,
                    onExpand = { expandedIndex = index },
                    onRemove = {
                        fields.removeAt(index)
                        shiftAfterRemoval(index)
                    },
                )
            }
            Spacer(Modifier.height(Spacing.sm))
        }
        TextButton(
            onClick = {
                fields.add(VaultCustomField())
                expandedIndex = fields.lastIndex
                pendingFocusIndex = expandedIndex
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(UiSize.InlineIcon))
            Spacer(Modifier.width(Spacing.sm))
            Text(stringResource(R.string.item_add_field))
        }
    }
    // 只对「新增」抢焦点；点摘要展开已有字段不弹软键盘。
    LaunchedEffect(pendingFocusIndex) {
        if (pendingFocusIndex != null) {
            runCatching { nameFocus.requestFocus() }
            pendingFocusIndex = null
        }
    }
}

/** 摘要行的值：隐藏型一律固定 8 点，不泄露真实长度（对齐口令侧信息判据）。 */
@Composable
private fun customFieldSummaryValue(field: VaultCustomField): String = when (field.type) {
    CustomFieldType.Hidden -> HIDDEN_SUMMARY_MASK.takeIf { field.value.isNotEmpty() }.orEmpty()
    CustomFieldType.Boolean -> field.value
    CustomFieldType.Linked -> {
        val label = VaultLinkedId.fromCode(field.linkedId)?.let { LINKED_FIELD_LABELS[it] }
        if (label != null) stringResource(label) else stringResource(R.string.item_field_value)
    }
    CustomFieldType.Text -> field.value
}

/** 折叠态的单字段摘要：类型图标 + 名称 + 值预览 + 类型小标 + 展开 / 删除。 */
@Composable
private fun CustomFieldSummary(
    field: VaultCustomField,
    onExpand: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        ),
        onClick = onExpand,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = CUSTOM_FIELD_TYPE_ICONS.getValue(field.type),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(UiSize.InlineIcon),
            )
            Spacer(Modifier.width(Spacing.xs))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (field.name.isBlank()) {
                        stringResource(R.string.item_field_unnamed)
                    } else {
                        field.name
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = customFieldSummaryValue(field),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = stringResource(CUSTOM_FIELD_TYPE_LABELS.getValue(field.type)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.item_remove_field),
                    modifier = Modifier.size(UiSize.InlineIcon),
                )
            }
            IconButton(onClick = onExpand) {
                Icon(
                    Icons.Filled.ExpandMore,
                    contentDescription = stringResource(R.string.item_edit_field),
                    modifier = Modifier.size(UiSize.InlineIcon),
                )
            }
        }
    }
}

/** 展开态的三行编辑器：原有输入形态一字未动，只把删除旁的「完成」用于收起。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomFieldEditor(
    field: VaultCustomField,
    nameFocus: FocusRequester,
    onFieldChange: (VaultCustomField) -> Unit,
    onDone: () -> Unit,
    onRemove: () -> Unit,
) {
    var typeExpanded by remember { mutableStateOf(false) }
    var revealHidden by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = field.name,
                onValueChange = { onFieldChange(field.copy(name = it)) },
                label = { FormFieldLabel(R.string.item_field_name) },
                leadingIcon = { FieldIcon(Icons.Filled.Badge) },
                singleLine = true,
                modifier = Modifier.weight(1f).focusRequester(nameFocus),
            )
            IconButton(onClick = onDone) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = stringResource(R.string.item_field_done),
                    modifier = Modifier.size(UiSize.InlineIcon),
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.item_remove_field),
                    modifier = Modifier.size(UiSize.InlineIcon),
                )
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        FieldValueInput(
            field = field,
            revealHidden = revealHidden,
            onRevealChange = { revealHidden = it },
            onFieldChange = onFieldChange,
        )
        Spacer(Modifier.height(Spacing.xs))
        ExposedDropdownMenuBox(expanded = typeExpanded, onExpandedChange = { typeExpanded = it }) {
            OutlinedTextField(
                value = stringResource(CUSTOM_FIELD_TYPE_LABELS.getValue(field.type)),
                onValueChange = {},
                readOnly = true,
                label = { FormFieldLabel(R.string.item_field_type) },
                leadingIcon = { FieldIcon(Icons.Filled.Category) },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = typeExpanded, onDismissRequest = { typeExpanded = false }) {
                CustomFieldType.entries.forEach { type ->
                    DropdownMenuItem(
                        text = { Text(stringResource(CUSTOM_FIELD_TYPE_LABELS.getValue(type))) },
                        onClick = {
                            onFieldChange(field.copy(type = type))
                            typeExpanded = false
                        },
                    )
                }
            }
        }
    }
}

/** 名称、值、指向全空 ⇒ 用户没填任何东西，收起时丢弃，不留空壳。 */
private fun customFieldEmpty(field: VaultCustomField): Boolean =
    field.name.isBlank() && field.value.isBlank() && field.linkedId == null

/** 单个自定义字段的「值」输入：形态由字段类型决定。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldValueInput(
    field: VaultCustomField,
    revealHidden: Boolean,
    onRevealChange: (Boolean) -> Unit,
    onFieldChange: (VaultCustomField) -> Unit,
) {
    when (field.type) {
        CustomFieldType.Boolean -> Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.item_field_value), modifier = Modifier.weight(1f))
            Switch(
                checked = field.value.equals("true", ignoreCase = true),
                onCheckedChange = { onFieldChange(field.copy(value = it.toString())) },
            )
        }

        CustomFieldType.Linked -> LinkedValueInput(field = field, onFieldChange = onFieldChange)

        CustomFieldType.Hidden -> Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = field.value,
                onValueChange = { onFieldChange(field.copy(value = it)) },
                label = { FormFieldLabel(R.string.item_field_value) },
                leadingIcon = { FieldIcon(Icons.Filled.Tune) },
                singleLine = true,
                visualTransformation = if (revealHidden) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onRevealChange(!revealHidden) }) {
                Icon(
                    imageVector = if (revealHidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = stringResource(R.string.item_reveal_value),
                    modifier = Modifier.size(UiSize.InlineIcon),
                )
            }
        }

        CustomFieldType.Text -> OutlinedTextField(
            value = field.value,
            onValueChange = { onFieldChange(field.copy(value = it)) },
            label = { FormFieldLabel(R.string.item_field_value) },
            leadingIcon = { FieldIcon(Icons.Filled.Tune) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 链接型字段：选择指向的标准字段（编号用官方分段编码）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkedValueInput(
    field: VaultCustomField,
    onFieldChange: (VaultCustomField) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = VaultLinkedId.fromCode(field.linkedId)
    val fallback = R.string.item_field_value
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = stringResource(selected?.let { LINKED_FIELD_LABELS[it] } ?: fallback),
            onValueChange = {},
            readOnly = true,
            label = { FormFieldLabel(R.string.item_field_value) },
            leadingIcon = { FieldIcon(Icons.Filled.Category) },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            VaultLinkedId.entries.forEach { id ->
                DropdownMenuItem(
                    text = { Text(stringResource(LINKED_FIELD_LABELS[id] ?: fallback)) },
                    onClick = {
                        // 链接型字段本身不存值，只存指向（value 清空）
                        onFieldChange(field.copy(linkedId = id.code, value = ""))
                        expanded = false
                    },
                )
            }
        }
    }
}

/** 字符串可变列表的保存器（进程重建后恢复表单输入）。 */
private val STRING_LIST_SAVER = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { mutableStateListOf<String>().apply { addAll(it) } },
)

/**
 * 表单里「一组字符串字段」的可保存状态（URI / 银行卡 / 身份三处同构）。
 *
 * 抽出来是为把 [ItemFormDialog] 留在 detekt `LongMethod` 上限内：三处各 3 行的
 * `rememberSaveable + saver + apply` 是同一手法，写三遍只是把主函数撑长。
 * 语义完全不变：key 仍是 `initial`，恢复仍走 [STRING_LIST_SAVER]。
 */
@Composable
private fun rememberFormStrings(
    initial: VaultItem,
    of: (VaultItem) -> List<String>,
): SnapshotStateList<String> = rememberSaveable(initial, saver = STRING_LIST_SAVER) {
    mutableStateListOf<String>().apply { addAll(of(initial)) }
}

/** 银行卡可编辑字段标签（顺序 = [cardValuesOf] / [buildCard]，必须与之一一对应）。 */
private val CARD_LABELS = listOf(
    R.string.card_cardholder,
    R.string.card_brand,
    R.string.card_number,
    R.string.card_exp_month,
    R.string.card_exp_year,
    R.string.card_cvv,
)

/** [CARD_LABELS] 的索引：前三项整行，月/年并排，CVV 独立成行。顺序与写路径真源一致。 */
private const val CARD_LAST_SINGLE_LINE_INDEX = 2
private const val CARD_EXP_MONTH_INDEX = 3
private const val CARD_EXP_YEAR_INDEX = 4
private const val CARD_CVV_INDEX = 5

/** 身份可编辑字段标签（顺序 = [identityValuesOf] / [buildIdentity]，Bitwarden canonical）。 */
private val IDENTITY_LABELS = listOf(
    R.string.identity_title,
    R.string.identity_first_name,
    R.string.identity_middle_name,
    R.string.identity_last_name,
    R.string.identity_address1,
    R.string.identity_address2,
    R.string.identity_address3,
    R.string.identity_city,
    R.string.identity_state,
    R.string.identity_postal_code,
    R.string.identity_country,
    R.string.identity_company,
    R.string.identity_email,
    R.string.identity_phone,
    R.string.identity_ssn,
    R.string.identity_username,
    R.string.identity_passport,
    R.string.identity_license,
)

/**
 * 身份字段的语义分组边界，用**字段本身**定位而不是硬编码下标：
 * 将来若调了 [IDENTITY_LABELS] 的顺序，分组视窗会跟着走，不会错位到别的字段上。
 */
private fun identityRange(first: Int, last: Int): IntRange =
    IDENTITY_LABELS.indexOf(first)..IDENTITY_LABELS.indexOf(last)

private val IDENTITY_GROUPS = listOf(
    R.string.section_identity_name to
        identityRange(R.string.identity_title, R.string.identity_last_name),
    R.string.section_identity_address to
        identityRange(R.string.identity_address1, R.string.identity_country),
    R.string.section_identity_contact to
        identityRange(R.string.identity_company, R.string.identity_phone),
    R.string.section_identity_documents to
        identityRange(R.string.identity_ssn, R.string.identity_license),
)

/**
 * 每个自定义字段序列化为 4 个字符串：name / value / type 序号 / linkedId（-1 = 无）。
 * 用字符串扁平表而非自定义 Saver：与 [STRING_LIST_SAVER] 保持同一手法，避免
 * 为 data class 逐一写 Bundle 读写。
 */
private const val CUSTOM_FIELD_VALUE_COUNT = 4

/** 折叠摘要里隐藏型值的固定掩码：长度恒定，不泄露真实口令长度。 */
private const val HIDDEN_SUMMARY_MASK = "••••••••"

/** 折叠摘要的类型图标：复用表单里已有的图标语义，零新增素材。 */
private val CUSTOM_FIELD_TYPE_ICONS: Map<CustomFieldType, ImageVector> = mapOf(
    CustomFieldType.Text to Icons.Filled.Tune,
    CustomFieldType.Hidden to Icons.Filled.VisibilityOff,
    CustomFieldType.Boolean to Icons.Filled.Check,
    CustomFieldType.Linked to Icons.Filled.Language,
)

/** 自定义字段列表的保存器（进程重建后恢复用户已编辑的字段）。 */
private val CUSTOM_FIELD_LIST_SAVER = listSaver<SnapshotStateList<VaultCustomField>, String>(
    save = { list ->
        list.flatMap { f ->
            listOf(f.name, f.value, f.type.ordinal.toString(), (f.linkedId ?: -1).toString())
        }
    },
    restore = { values ->
        mutableStateListOf<VaultCustomField>().apply {
            addAll(values.chunked(CUSTOM_FIELD_VALUE_COUNT).map(::customFieldOf))
        }
    },
)

/** WiFi 元数据的保存器（3 个字符串：auth / hidden / raw），进程重建后恢复。
 *  ⚠️ 泛型首参必须是 [MutableState]：与 `rememberSaveable { mutableStateOf(...) }` 的
 *  值类型一致，否则 `by` 委托解包失败（CI #613 的连锁编译错误根因）。 */
private val WIFI_META_SAVER = listSaver<MutableState<VaultWifiMeta>, String>(
    save = { state -> listOf(state.value.auth, state.value.hidden.toString(), state.value.raw) },
    restore = { parts ->
        mutableStateOf(
            VaultWifiMeta(
                auth = parts.getOrElse(0) { "NONE" },
                hidden = parts.getOrElse(1) { "false" }.toBoolean(),
                raw = parts.getOrElse(2) { "" },
            ),
        )
    },
)

private val BARCODE_META_SAVER = listSaver<MutableState<VaultBarcodeMeta>, String>(
    save = { state -> listOf(state.value.format) },
    restore = { parts ->
        mutableStateOf(
            VaultBarcodeMeta(format = parts.getOrElse(0) { BarcodeEntry.DEFAULT_FORMAT }),
        )
    },
)

private fun customFieldOf(parts: List<String>): VaultCustomField {
    val it = parts.iterator()
    return VaultCustomField(
        name = it.nextOrEmpty(),
        value = it.nextOrEmpty(),
        type = CustomFieldType.entries.getOrNull(it.nextOrEmpty().toIntOrNull() ?: 0)
            ?: CustomFieldType.Text,
        linkedId = it.nextOrEmpty().toIntOrNull()?.takeIf { v -> v >= 0 },
    )
}

/**
 * 表单**初始类型**的兜底（A3）：初始值不在该库可选集里时，落到可选集的第一个。
 *
 * 正常路径走不到（新建表单的初始类型本就来自可选集），但库摘要还没读出来、
 * 或状态复现时初始值可能是 Card —— 不兜底就会渲染出"一枚筹码都没选中"的表单，
 * 用户看不清自己即将存的是什么类型。
 *
 * 抽成文件级纯函数：主 composable 已贴着 detekt `CyclomaticComplexMethod` 上限，
 * 这三个 `?:` 不能再算进它（同 [strengthLabelRes] 的处境）。
 */
private fun fallbackFormType(initial: VaultItem, selectableTypes: List<VaultItemType>): VaultItemType =
    initial.type.takeIf { it in selectableTypes }
        ?: selectableTypes.firstOrNull()
        ?: VaultItemType.Login

private fun Iterator<String>.nextOrEmpty(): String = if (hasNext()) next() else ""
