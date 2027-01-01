package io.vaultix.data.repository

import android.os.Build
import io.vaultix.crypto.SymmetricCryptoKey
import io.vaultix.data.bitwarden.auth.BitwardenAuthRepository
import io.vaultix.data.bitwarden.auth.TwoFactorInvalidException
import io.vaultix.data.bitwarden.auth.TwoFactorRequiredException
import io.vaultix.data.bitwarden.sync.BitwardenSyncService
import io.vaultix.data.bitwarden.sync.SyncOutcome
import io.vaultix.data.kdbx.Kdbx
import io.vaultix.data.kdbx.KdbxFailure
import io.vaultix.data.kdbx.KdbxOpenError
import io.vaultix.data.repository.kdbx.AdoptBaselineOutcome
import io.vaultix.data.repository.kdbx.KdbxFileCache
import io.vaultix.data.repository.kdbx.KdbxFileSourceResolver
import io.vaultix.data.repository.kdbx.KdbxUnlockGroup
import io.vaultix.data.repository.kdbx.KdbxUriPermissionReleaser
import io.vaultix.data.repository.kdbx.KdbxVaultCleanup
import io.vaultix.data.repository.kdbx.KdbxSyncTransitions
import io.vaultix.data.repository.kdbx.adoptRemoteBaseline
import io.vaultix.database.dao.CipherDao
import io.vaultix.database.dao.FolderDao
import io.vaultix.database.dao.PendingOpDao
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.VaultEntity
import io.vaultix.datastore.LocalUnlockKeyStore
import io.vaultix.datastore.SecureCredentialStore
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.domain.FingerprintUnlockFailureReason
import io.vaultix.domain.FingerprintUnlockResult
import io.vaultix.domain.KdbxAddOutcome
import io.vaultix.domain.LocalUnlockEnrollOutcome
import io.vaultix.domain.LocalUnlockPreparedEnrollment
import io.vaultix.domain.PinChangeOutcome
import io.vaultix.domain.PinEnrollOutcome
import io.vaultix.domain.PinUnlockOutcome
import io.vaultix.domain.RoomUnlockOutcome
import io.vaultix.domain.UnlockResult
import io.vaultix.domain.VaultRepository
import io.vaultix.domain.VaultSyncReport
import io.vaultix.model.VaultKind
import io.vaultix.model.VaultSummary
import io.vaultix.model.KdbxCloudSyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID
import javax.crypto.Cipher
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 库生命周期实现（Docs/01 §5 状态机）。
 *
 * 设计要点：
 * - **vaultId = 规范化服务器 URL**（trimEnd('/')）：与认证层 / 401 刷新器按
 *   server 存 token 的语义一致（M1 限制：同一服务器仅支持一个账号，见 decisions）；
 * - 「解锁」默认 = 联网重新登录（prelogin → 派生 → token）→ 解包对称密钥进内存会话；
 * - 「本地快速解锁」= 首次登录成功后把对称密钥用 Keystore 用户认证 KEK 包裹落盘，
 *   此后锁库只清内存；再次解锁经生物识别 / 设备 PIN 认证后本地解封，离线可用、
 *   不重输主密码、不触发 2FA（模型与官方客户端 / Bastion 一致，见 decisions）。
 */
@Singleton
class VaultRepositoryImpl @Inject constructor(
    private val vaultDao: VaultDao,
    private val cipherDao: CipherDao,
    private val folderDao: FolderDao,
    private val organizationDao: io.vaultix.database.dao.OrganizationDao,
    private val collectionDao: io.vaultix.database.dao.CollectionDao,
    private val pendingOpDao: PendingOpDao,
    private val authRepository: BitwardenAuthRepository,
    private val sessions: VaultSessionManager,
    private val syncService: BitwardenSyncService,
    private val credentials: SecureCredentialStore,
    private val localUnlockKeyStore: LocalUnlockKeyStore,
    /**
     * 房子钥匙层（两级钥匙层级的唯一协调者，2026-09-28 定稿）：
     * 门锁信封（指纹 KEK / PIN Argon2id 各一）+ 房钥匙（仅内存）+ 房间信封（每库）。
     *
     * ⚠️ 本类只做**薄转发 + 范围镜像同步**；钥匙学一律在 [HouseKeyStore]
     * （旧 `PinUnlockStore` / `PinEnrollment` / `PinEnrollmentCoordinator`
     * 的职责已全部并入它与 [LocalUnlockEnrollment]）。
     */
    private val houseKeyStore: HouseKeyStore,
    /**
     * 「本地快速解锁（生物识别）」的**多库备料与落盘**。
     *
     * ⚠️ 注入而不是把逻辑写在本类里：本类函数数已**正好卡在 40**（detekt
     * `TooManyFunctions` 上限），任何新增都会爆。见 [LocalUnlockEnrollment] 的 KDoc。
     */
    private val localUnlockEnrollment: LocalUnlockEnrollment,
    private val walStore: io.vaultix.data.repository.kdbx.KdbxWalStore =
        io.vaultix.data.repository.kdbx.InMemoryKdbxWalStore(),
    private val preferences: VaultixPreferences,
    /** KDBX 会话变化的可观察桥（见 [KdbxSessionFlow] 的说明）。 */
    private val kdbxSessions: KdbxSessionFlow,
    /**
     * 「origin ⇒ 文件来源」的解析（**读路径**的唯一入口）。
     *
     * ## 为什么必须是它，而不是"一个读 URI 的 lambda"（2026-09-17 迁移）
     *
     * 这里原本是一个 `KdbxSource { uri -> contentResolver.openInputStream(Uri.parse(uri)) }`
     * —— **只认 SAF `content://`**。于是把 `"webdav:…"` / `"onedrive:…"` 交给
     * `Uri.parse` 必然读不到，网盘库**即使配好了也加不进来、解锁不了**（方案 §16.1）。
     *
     * ⚠️ **判据**：读路径分流了，写路径就必须同时分流。写回早就走
     * `KdbxFileSource`（支持网盘），读路径却还留在旧接口上 —— 两条路一分叉，
     * 必然在某个新来源上悄悄失效，而且**不报错**。
     *
     * 现在两边共用 [KdbxCloudSyncCoordinator.fileSourceFor] 这一张判别表
     * （见 [KdbxFileSourceResolver] 的 KDoc：那张表**只能有一份**）。
     */
    private val kdbxFileSources: KdbxFileSourceResolver,
    /**
     * 远端 kdbx 的**本地缓存**（批次 B1，2026-09-30）：解锁提速用，
     * 见 [io.vaultix.data.repository.kdbx.CachedKdbxFileSource]。
     *
     * ⚠️ 本类只**清**它（`signOut` / `removeVault` 时按 origin 删条目）——
     * 读写都在 `fileSourceFor` 里由装饰器完成，本类不参与。
     * 放在本文件是因为「删库 ⇒ 清它那份本地副本」是仓储的职责边界。
     */
    private val kdbxFileCache: KdbxFileCache,
    /**
     * 2027-01-01（F3/F4）：移除 / 忘记一个库时清 KDBX 同步器的 per-vault 状态
     * （密文基线快照 + 新鲜度表 / SAF 来源表 / 远端来源表 + 自动上传器串行锁）。
     * 单成一类是因为本类函数数已贴 detekt 上限（见 [localUnlockEnrollment] 的说明）。
     */
    private val kdbxVaultCleanup: KdbxVaultCleanup,
    /** 2027-01-01（F2）：移除 / 忘记一个库时释放它占用的 SAF 持久 URI 授权。 */
    private val kdbxUriPermissionReleaser: KdbxUriPermissionReleaser,
) : VaultRepository {

    /**
     * KDBX **解锁组**（2026-11-10 定稿）：切库不再锁，只有锁定动作才锁。
     *
     * 同一刻早些时候这里是一个「60 秒宽限期」的计时器；用户当天追问
     * 「最有效的其实是不锁」并选了「跟随锁定」，理由与取舍见
     * [KdbxUnlockGroup] 的文件头。判据从**时间维度**（60 秒内允许两份）
     * 换成**生命周期维度**（份数上限仍是常数 3，但由"你锁它"来兑现）。
     *
     * ⚠️ 本类只记**顺序与名额**，不持有会话、不执行锁定 —— 真正的 `Kdbx.lock`
     *   由本类的三个调用点（见 [markKdbxActive] / [lockVault] / [lockAll]）做。
     *   把它做成"自己会锁"的对象会让"谁负责锁"变成两个来源。
     */
    private val kdbxGroup = KdbxUnlockGroup()

    override fun observeVaults(): Flow<List<VaultSummary>> =
        combine(vaultDao.observeAll(), sessions.unlockedIds, kdbxSessions.revisionFlow) { rows, unlocked, _ ->
            rows.map { row ->
                // 解锁口径必须与 [isVaultUnlocked] 一致：KDBX 的会话不在
                // [VaultSessionManager] 里（它持有的是整库明文，不是一把密钥），
                // 只看 `unlocked` 会让 KDBX 库永远显示成锁定状态。
                val isUnlocked = row.id in unlocked || Kdbx.isUnlocked(row.id)
                VaultSummary(
                    id = row.id,
                    kind = VaultKind.fromName(row.kind) ?: VaultKind.KDBX,
                    name = row.displayName,
                    account = row.account,
                    origin = row.origin,
                    unlocked = isUnlocked,
                    // null 原样传下去（= 该库不适用网盘同步），**不要**兜底成 LOCAL_ONLY：
                    // 那会让 Bitwarden 库在 UI 上凭空长出一个「仅本地」角标。
                    syncStatus = KdbxCloudSyncStatus.fromName(row.syncStatus),
                    // 最近一次对齐时间（vaults.lastSyncedAt，早已存在的列）：
                    // 本地 SAF / Bitwarden 行为 null，UI 据此不显示「上次同步」。
                    lastSyncedAt = row.lastSyncedAt,
                )
            }
        }

    override fun observeUnlockedVaultIds(): Flow<Set<String>> =
        combine(sessions.unlockedIds, kdbxSessions.revisionFlow) { unlocked, _ -> unlocked + Kdbx.unlockedIds() }

    override suspend fun addBitwardenVault(
        server: String,
        email: String,
        masterPassword: String,
    ): UnlockResult {
        val normalized = normalizeServer(server)
        val outcome = doUnlock(email = email.trim(), server = normalized, password = masterPassword)
        if (outcome == UnlockResult.Success) {
            registerVaultRow(normalized, email.trim())
        }
        return outcome
    }

    override suspend fun unlockVault(vaultId: String, masterPassword: String): UnlockResult {
        val row = vaultDao.get(vaultId) ?: return UnlockResult.VaultMissing
        if (VaultKind.fromName(row.kind) != VaultKind.BITWARDEN) {
            return UnlockResult.Unknown("仅支持 Bitwarden 库解锁（当前类型：${row.kind}）")
        }
        val email = row.account ?: return UnlockResult.Unknown("该库缺少账号信息，请移除后重新添加")
        return doUnlock(
            email = email,
            server = row.origin,
            password = masterPassword,
            // ★ 已添加过的库：主密码默认走**本地解锁**（见 doUnlock 的长注释）
            preferLocalUnlock = true,
        )
    }

    // ---- KDBX 本地库（M2 阶段 A：只读）----
    //
    // KDBX 与 Bitwarden 在**会话模型**上完全不同：Bitwarden 的内存会话是一把对称密钥
    // （`VaultSessionManager`），KDBX 的会话是**整库明文**（`data:kdbx` 的会话持有者）。
    // 因此 KDBX 不写 `ciphers` 表、不进 `VaultSessionManager` —— 条目直接从会话里取
    // （见 [io.vaultix.data.repository.ItemRepositoryImpl] 的读路径分流）。

    override suspend fun addKdbxVault(
        sourceUri: String,
        displayName: String,
        masterPassword: String,
        keyFileUri: String?,
    ): KdbxAddOutcome {
        if (sourceUri.isBlank()) {
            return KdbxAddOutcome.Failed(UnlockResult.Unknown("未选择数据库文件"))
        }
        val result = unlockKdbxInternal(
            vaultId = sourceUri,
            sourceUri = sourceUri,
            password = masterPassword,
            keyFileUri = keyFileUri,
        )
        if (result != UnlockResult.Success) return KdbxAddOutcome.Failed(result)

        val now = System.currentTimeMillis()
        // ⚠️ KDBX 库的 id **就是** sourceUri（文件路径即主键）⇒ 重复添加同一文件会
        // 覆盖同一行。用「添加前是否已有该 id」区分「新增 / 已存在」，让 UI 能给出
        // 不同的成功文案 —— 否则用户重复添加时列表零变化、又无任何提示，
        // 读起来就是「点了一点反应都没有」（`.ai/ISSUES.md` #94）。
        val existing = vaultDao.get(sourceUri)
        val outcome = if (existing == null) KdbxAddOutcome.Added else KdbxAddOutcome.Updated
        // ★★ 2026-11-10 深夜：这三行**不是**可选的"顺手带一下"，漏掉就是一次数据丢失。
        //
        // `vaultDao.upsert` 是 Room 的 `@Upsert`：**先 INSERT，冲突则 UPDATE 全列**
        // （生成代码见 `VaultDao_Impl` 里的
        //  `UPDATE vaults SET id=?,kind=?,displayName=?,origin=?,account=?,revisionDate=?,
        //   createdAt=?,syncStatus=?,remoteVersionToken=?,lastSyncedAt=?`）。
        // ⇒ 构造实体时没写的字段，会被**覆盖成默认值 null**，而不是"保持原值"。
        //
        // 此前的后果（真机：OneDrive 库「不能同步」+ 绿灯消失）：
        //   用户第二次打开同一个库（走本方法）⇒ `syncStatus` / `remoteVersionToken` /
        //   `lastSyncedAt` 全被抹成 null ⇒ 绿灯与「已同步」那一行同时消失；
        //   而下面补初始值那段判的是 `existing?.syncStatus == null`（**覆盖前**的快照）
        //   ⇒ 覆盖前有值时不补 ⇒ **这一行永久停在 null**，只有再编辑一次才可能活过来。
        //
        // ⚠️ 补字段时别只看这三列：将来 `VaultEntity` 再加列，这里同样要带回来。
        //    更稳的写法是"只 UPDATE 该改的列"，但那要新增 DAO 方法且失去 upsert 的
        //    "不存在则插入"语义 —— 现阶段把列补齐 + 这条注释比那种改法风险小。
        vaultDao.upsert(
            VaultEntity(
                id = sourceUri,
                kind = VaultKind.KDBX.name,
                displayName = displayName.ifBlank { DEFAULT_DISPLAY_NAME_KDBX },
                origin = sourceUri,
                account = null,
                revisionDate = existing?.revisionDate,
                createdAt = existing?.createdAt ?: now,
                syncStatus = existing?.syncStatus,
                remoteVersionToken = existing?.remoteVersionToken,
                lastSyncedAt = existing?.lastSyncedAt,
            ),
        )
        // 2027-01-01（F1）：无条件写 —— 本次添加没选 keyfile 时也要清掉旧记录
        // （`setKdbxKeyFileUri(null)` = remove）。否则「曾带 keyfile 的库 → 移除 → 不带 keyfile
        // 重加同一文件」时仍会拿旧 keyfile 解密，表现为主密码错。
        runCatching { preferences.setKdbxKeyFileUri(sourceUri, keyFileUri?.takeIf { it.isNotBlank() }) }
        // ★ 只为**从未有过同步状态**的库补一个初始值（2026-11-02 补）。
        //
        // ## 为什么需要（这一列原本一直是 null）
        //
        // `vaults.syncStatus` 的 null 语义是「该库**不适用**网盘同步」。可「加入一个
        // 网盘库」恰恰有云端待办：本机还没跟远端对过一次、也没有基线令牌。
        // 写 null 的两个后果都不报错：① `VaultListScreen` 的
        // `onSyncNow = if (vault.syncStatus != null)` 让「立即同步」入口消失；
        // ② 用户真的在首次同步前改了东西时，`impliesLocalChanges` 判成 false ⇒ 漏推。
        //
        // ## 为什么**只补空白**、绝不覆盖
        //
        // ⚠️ 与 `KdbxCreateRepositoryImpl`（新建库）不同：那里可以重置状态，
        //    因为这次确实又写了一遍文件。这里只是"再解锁一次并登记行"——
        //    用户手上的库可能正处在 CONFLICT / PENDING_UPLOAD_WITH_LOCAL_CHANGES，
        //    把它重置成 PENDING_UPLOAD 会**盖掉一个要用户拍板的结论**。
        //    唯一的例外是 null：那本来就不是状态，补一个比留着空白更安全。
        if (existing?.syncStatus == null) {
            val hasCloud = runCatching { kdbxFileSources.isCloudOrigin(sourceUri) }.getOrDefault(false)
            val initial = KdbxSyncTransitions.forNewlyRegisteredVault(hasCloudSource = hasCloud)
            // ★ #242：网盘库**必须**连基线令牌一起补，否则首次同步必定误报冲突。
            //
            //   旧行为：写 `PENDING_UPLOAD`（impliesLocalChanges = true）但令牌留空
            //   ⇒ 编排器 `remoteChanged = (远端令牌 != null)` 恒为真
            //   ⇒ `isConflict(true, true)` 恒为真 ⇒ **用户一个字节没改也报冲突**。
            //
            //   用户刚刚用主密码解开这个文件、确认了这就是他想要的那一版 ⇒
            //   「远端当前内容」本来就是他认可的基线。stat 一次拿到令牌写进去，
            //   状态一并落成 IN_SYNC（"与远端一致"才是事实，而不是"待上传"）。
            //
            //   ⚠️ 但**不能只信 stat**：拿不到令牌时（OneDrive 的部分响应、离线、
            //   凭据过期）必须退回内容对账，而不是一律"保守地写 PENDING_UPLOAD"——
            //   PENDING_UPLOAD 会触发自动上传，而本机此刻的字节可能根本不是这个库的
            //   那一版（从网盘添加时本机连缓存都还没有）⇒ **静默覆盖远端**。
            //   三种结局见 `adoptRemoteBaseline` 的 KDoc。
            val adopted = if (initial != null) {
                runCatching {
                    kdbxFileSources.fileSourceFor(sourceUri)?.let { src ->
                        KdbxSyncTransitions.adoptRemoteBaseline(
                            vaultId = sourceUri,
                            source = src,
                            vaultDao = vaultDao,
                            // ⚠️ 这里**不传** localBytes：本次"打开"不保证落了本地缓存
                            //    （从网盘添加时引擎可能只开了远端那一份），拿缓存顶替
                            //    等于用一个可能属于旧版本的字节去比"是否同源"。
                            //    只剩 stat 一条路 ⇒ 拿不到令牌就落 Unknown，保持保守默认值。
                        )
                    }
                }.getOrNull()
            } else {
                null
            }
            if (adopted == null || adopted == AdoptBaselineOutcome.Unknown) {
                initial?.let { status ->
                    vaultDao.updateSyncState(
                        id = sourceUri,
                        status = status.name,
                        // 这两列必须原样带回来（DAO 是 `SET col = :v`，传 null 就是清空）。
                        versionToken = existing?.remoteVersionToken,
                        syncedAt = existing?.lastSyncedAt,
                    )
                }
            }
        }
        // 首次接入顺手设为默认库（**仅当默认库为空**，用户 2026-09-14 拍板）。
        // ⚠️ 只在 Added 时做：Updated 是「重复添加同一文件」，不是接入新库，
        //   不该有设默认的副作用。
        if (outcome is KdbxAddOutcome.Added) {
            preferences.trySetDefaultVaultIfAbsent(sourceUri)
        }
        // ★ 新增即静默纳入快速解锁（#241，2026-11-03 用户拍板）。
        //
        // ## 为什么必须在这里补（这是 KDBX 的**主路径**：本地 SAF 选文件 / 网盘 KDBX）
        //
        // 2026-11-01 的 #222 只给 Bitwarden 的 `registerVaultRow` 挂了自动纳入，
        // KDBX 两条添加路径**都没有**挂 ⇒ 新加的 KDBX 库永远不在 `quickUnlockScope` 里，
        // 而解锁侧 `UnlockViewModel.candidateVaultIds` 的判据正是 `id in scope`
        // ⇒ **加了几个库就得输几次主密码**，快速解锁对它形同不存在。
        //
        // ## 为什么 `masterPassword` 可以直接用
        //
        // 它就在本次调用的参数里（刚刚用它解开了库）。KDBX 的房间信封包的是
        // 「主密码 + keyfile 字节」，没有它就没法封 —— 这也是旧签名
        // `autoEnrollNewVault(id)` 内写死 `{ _ -> null }` 时 KDBX 必然失败的原因。
        //
        // ## 什么情况下什么也不做（都是**正常**的，不是bug）
        //
        // 房钥匙不在内存（冷启动后还没解锁过任何库）/ 一把门锁都没装（快速解锁从未启用）
        // / 范围为空集（用户明确"一个都不要"）—— 三道守卫在 autoEnrollNewVault 里。
        // `runCatching`：纳入是**增强**，失败不该把"库已经加成功"变成失败。
        //
        // ⚠️ 只在 `Added` 时做：`Updated` 是「重复添加同一文件」，
        //   那时若已有信封，`syncScopeMirror` 会重封一遍（幂等无害但白算一次 KDF）；
        //   若当初被用户跳过，也不该借"再添加一次"强行纳入。
        if (outcome is KdbxAddOutcome.Added) {
            runCatching {
                localUnlockEnrollment.autoEnrollNewVault(sourceUri) { masterPassword }
            }
        }
        return outcome
    }

    override suspend fun unlockKdbxVault(vaultId: String, masterPassword: String): UnlockResult {
        val row = vaultDao.get(vaultId) ?: return UnlockResult.VaultMissing
        if (VaultKind.fromName(row.kind) != VaultKind.KDBX) {
            return UnlockResult.Unknown("仅支持 KDBX 库解锁（当前类型：${row.kind}）")
        }
        val keyFileUri = runCatching { preferences.kdbxKeyFileUri(vaultId).first() }.getOrNull()
        return unlockKdbxInternal(
            vaultId = vaultId,
            sourceUri = row.origin,
            password = masterPassword,
            keyFileUri = keyFileUri,
        )
    }

    /**
     * 进入库时登记「它在用」，并按上限驱逐最久未用的 KDBX（2026-11-10 定稿）。
     *
     * ## 语义从"锁"变成了"记账"
     *
     * 2026-11-10 上午这里是"给其它 KDBX 排一个 60 秒倒计时"，下午改成**不锁**
     * （用户原话：「最有效的其实是不锁，怎么解决，有何优点」，并选了「跟随锁定」）。
     *
     * 现在本方法**不锁任何库**，只做两件事：
     * 1. 记下 [keepVaultId] 是最近使用的（LRU 顺序）；
     * 2. 若同时解锁的 KDBX 超过 [KdbxUnlockGroup.DEFAULT_MAX_UNLOCKED]，锁掉最久没用的。
     *
     * ## 为什么"进 Bitwarden 库"仍然直接返回
     *
     * 这条判据（`shouldLockOtherKdbx`）从 2026-11-04 起就没变，也仍然成立：
     * Bitwarden 不进 KDBX 解锁组 —— 它不占名额，也不需要被驱逐。
     * 用户当时的观察「A 库不受影响」正是这条判据在起作用。
     *
     * ⚠️ 取不到该行（库已被删）时**什么都不做**：没有"当前库"就谈不上记账，
     *   而误驱逐的代价（重跑一次完整 `Kdbx.unlock`）远大于少记一次。
     *
     * ## 驱逐为什么在这里执行（而不是让 `KdbxUnlockGroup` 自己锁）
     *
     * `Kdbx.lock` 之后要连带清查看锁、自增代次 —— 那是**仓储**的知识。
     * 让 group 自己做会形成"谁负责锁"两个来源，且 `group` 就再也不是纯逻辑、
     * 也就没法用普通 JVM 单测钉住 LRU 顺序了。
     */
    override suspend fun markKdbxActive(vaultId: String) {
        val kind = VaultKind.fromName(vaultDao.get(vaultId)?.kind)
        if (!shouldLockOtherKdbx(kind)) return
        kdbxGroup.note(vaultId, Kdbx.unlockedIds()).forEach { evicted ->
            Kdbx.lock(evicted)
            //   （含 Bitwarden）的标记，表现是「刚锁上的库，切个库回来自己变成未锁了」。
        }
        kdbxSessions.bump()
    }

    override fun isVaultUnlocked(vaultId: String): Boolean =
        sessions.isUnlocked(vaultId) || Kdbx.isUnlocked(vaultId)

    /**
     * KDBX 解锁的公共尾部：**解析来源** → 读文件 → 尝试凭据 → 登记内存会话；
     * 失败分类成用户可执行提示。
     *
     * ⚠️ 第一步"解析来源"是 2026-09-17 补上的关键一步（方案 §16.2 R1）：
     * 少了它，`webdav:` / `onedrive:` 的 origin 会被当成 SAF URI 去 `Uri.parse`，
     * **静默读不到** ⇒ 添加与解锁双双失败，而错误提示还是"密码错误"那种误导人的话。
     */
    private suspend fun unlockKdbxInternal(
        vaultId: String,
        sourceUri: String,
        password: String,
        keyFileUri: String?,
    ): UnlockResult = withContext(Dispatchers.IO) {
        val source = kdbxFileSources.fileSourceFor(sourceUri)
            ?: return@withContext UnlockResult.Unknown("这个库还没有可用的文件来源，请重新选择文件")
        // keyfile 与库文件走**同一套解析**（SAF 场景下它也是一个 content://）。
        // 读不到时会是 null ⇒ 引擎按"只有主密码"去试 ⇒ 验不过 ⇒ 报凭据错。
        // 那不是降级，而是**如实**：keyfile 开不了的库拿掉 keyfile 确实开不了。
        val keyFileBytes = kdbxFileSources.readBytes(keyFileUri)
        val opened = Kdbx.unlock(
            vaultId = vaultId,
            source = source,
            password = password,
            keyFileBytes = keyFileBytes,
        )
        opened.fold(
            onSuccess = {
                // 会话建立成功即清查看锁（与 doUnlock 同一判据：有密钥了，标记失去意义），
                // 并自增代次让 `observeUnlockedVaultIds` / `observeVaults` 重发。
                kdbxSessions.bump()
                // ★ #243：主密码解锁成功后**顺手**把这个库纳入快速解锁。
                //
                // ## 为什么用 `enrollJustAuthenticated`（带房钥匙守卫）而不是裸的
                //    `autoEnrollUnlocked`
                //
                // 两种时序都要覆盖，而它们的差别只有一个：**房钥匙在不在内存**。
                //
                // - 冷启动后第一次输这个库的主密码：房钥匙**必然不在**（这一页之前
                //   没有任何门锁被开过）。此时封房间物理上不可能（`sealRoom` 会抛），
                //   而 KDBX 备料要先烧一次完整 KDF（64 MiB / 46 轮）—— 白等。
                //   ⇒ 如实跳过。**这不是放弃**：用户接下来按指纹时，`LocalUnlockFanout`
                //   会用本次记下的主密码补建（见 `UnlockViewModel.rememberPassword`）。
                // - 本轮已经按过指纹 / 输过 PIN（房钥匙在内存），这时才真正落信封。
                //
                // ⚠️ 必须 `runCatching`：纳入是**增强**，它的任何异常都不许把
                //   「库已经解开」变成失败（那会让用户在主密码正确的情况下被拦住）。
                //
                // ★ `force = false`（2026-11-04，#246）：这条路径是**每次**主密码解锁
                //   都会走的，而信封绝大多数时候本来就在。`force = true` 会跳过
                //   `hasRoom` 短路 ⇒ 每次都要 `Kdbx.verify` 再烧一遍完整 Argon2
                //   （真机 64 MiB / 46 轮）—— 用户报的「输入了密码依然很慢很慢」就是它。
                //   信封真的坏了的那条路走 `LocalUnlockFanout` 的补建（那边才是 force=true）。
                runCatching {
                    localUnlockEnrollment.enrollJustAuthenticated(vaultId, force = false) { password }
                }
                UnlockResult.Success
            },
            onFailure = { error -> classifyKdbxError(error) },
        )
    }

    // 注：`classifyKdbxError` 与 `buildFullKey` 是两个纯函数，已移到文件末尾
    //（见文件级函数说明：类函数数受 detekt `TooManyFunctions` 40 上限约束）。

    override suspend fun unlockVaultWithTwoFactor(
        vaultId: String,
        masterPassword: String,
        provider: Int,
        code: String,
    ): UnlockResult {
        val row = vaultDao.get(vaultId) ?: return UnlockResult.VaultMissing
        if (VaultKind.fromName(row.kind) != VaultKind.BITWARDEN) {
            return UnlockResult.Unknown("仅支持 Bitwarden 库解锁（当前类型：${row.kind}）")
        }
        val email = row.account ?: return UnlockResult.Unknown("该库缺少账号信息，请移除后重新添加")
        return doUnlock(
            email = email,
            server = row.origin,
            password = masterPassword,
            twoFactor = TwoFactorAttempt(provider, code),
        )
    }

    override suspend fun addBitwardenVaultWithTwoFactor(
        server: String,
        email: String,
        masterPassword: String,
        provider: Int,
        code: String,
    ): UnlockResult {
        val normalized = normalizeServer(server)
        val outcome = doUnlock(
            email = email.trim(),
            server = normalized,
            password = masterPassword,
            twoFactor = TwoFactorAttempt(provider, code),
        )
        if (outcome == UnlockResult.Success) {
            registerVaultRow(normalized, email.trim())
        }
        return outcome
    }

    override suspend fun lockVault(vaultId: String) {
        // 2026-12-27 统一门锁：锁就是全屋真锁（单库锁 / KDBX 跟随连坐 / userLocked 标记全部退役）。
        lockAll()
    }

    /** 库会话锁世代号：全锁第一步递增，使在途房间开库在提交时识别「锁后迟到」并回滚会话。 */
    private val vaultLockEpoch = java.util.concurrent.atomic.AtomicLong(0L)

    override suspend fun lockAll() {
        vaultLockEpoch.incrementAndGet()
        // 房钥匙先清零（房子化硬约束 #4：锁 = 密钥清零）—— 顺序刻意在会话清理之前：
        // 之后任何「再想用快解开库」的路径都必须重新过一次门锁。
        houseKeyStore.lock()
        sessions.lockAll()
        // 全锁 ⇒ 解锁组清空（组内成员此刻都已锁上，留着只会占名额）。
        kdbxGroup.clear()
        Kdbx.lockAll()
        kdbxSessions.bump()
        // 同 lockVault：主动全锁 ⇒ 自动恢复信封删除（真锁定）。
    }

    /**
     * 退出数据库（用户语义，见 `.ai/ISSUES.md` #60 第 3 步）。
     *
     * 用户原话：「设置里的『立即锁定』应该改成**退出数据库**（清本地缓存，不动远程）」。
     * 与 [removeVault] 的唯一差别是**保留 vault 行**（保留库与账号信息，
     * 下次点一下重新登录即可）；与 [lockVault] 的差别是**连本地缓存一起清**
     * （密文条目 / 文件夹 / 待推送队列 / 快速解锁凭据 / token）。
     *
     * ⚠️ 只清本地，**不碰远程**：不调用任何服务端删除接口，条目在服务端原样保留。
     * 排除待推送队列是「丢弃本地未上传的改动」，这是「清缓存」语义的必然含义，
     * UI 必须就此给出明确确认文案（设置页对话框已写明）。
     */
    override suspend fun signOut(vaultId: String) {
        // 1) 内存会话清零（此后 keyOf 为 null，条目列表立刻变空）
        sessions.lock(vaultId)
        // 退出/删库是「忘记这个库」，不是「锁一下」⇒ 只把它移出组，不连坐其它库。
        kdbxGroup.forget(vaultId)
        Kdbx.lock(vaultId)
        // 退出数据库是「彻底忘记」的时机：派生密钥缓存也一并清（#246 第五批）。
        kdbxSessions.bump()
        // 1b) KDBX 的 keyfile 授权记录：属本地凭据，一并清（下次重新选文件）
        // 2027-01-01（F2–F4）：清之前先收尾 —— 释放该库占用的 SAF 持久授权、
        // 清密文基线与同步器 per-vault 状态（signOut 也应「忘记这个库」）。
        val rowBeforeSignOut = runCatching { vaultDao.get(vaultId) }.getOrNull()
        val keyFileBeforeSignOut = runCatching { preferences.kdbxKeyFileUri(vaultId).first() }.getOrNull()
        runCatching { kdbxUriPermissionReleaser.release(rowBeforeSignOut?.origin, keyFileBeforeSignOut) }
        runCatching { kdbxVaultCleanup.forgetVault(vaultId) }
        runCatching { preferences.setKdbxKeyFileUri(vaultId, null) }
        // 2) 该库的房间信封与范围镜像（先清暂存钥匙坯再删房，防补封器在窗口期重封）
        houseKeyStore.pendingMaterials.removeAndWipe(vaultId)
        runCatching { localUnlockEnrollment.removeRoom(vaultId) }
        // 3) 认证凭据与 host→server 登记清除（远端会话不受影响；重登即重新换 token）
        authRepository.logout(vaultId)
        // 4) 待推送队列：属「本地缓存」的一部分，必须清 —— 否则下次登录同一服务器时
        //    旧账号的离线改动会被推到新会话（与 removeVault 第 4 步同因）
        pendingOpDao.clearVault(vaultId)
        // 5) 缓存条目与文件夹（vault 行保留）
        cipherDao.clearVault(vaultId)
        folderDao.clearVault(vaultId)
        // 组织 / 集合（v4，2026-10-21）：同属本地缓存，退出登录一并清
        // （不清的话，换一个账号登同一台服务器会看到上一个账号的组织名）。
        organizationDao.clearVault(vaultId)
        collectionDao.clearVault(vaultId)
        // 6) 同步基线归零：revisionDate 留着会让下次同步误判「服务端无变化」而跳过全量，
        //    结果是一个「退出了数据库却什么都没拉回来」的空库
        vaultDao.updateRevision(vaultId, null)
        // 7) 远端库文件的本地缓存（批次 B1，2026-09-30）：「退出登录」的用户语义
        //    包含**清掉本地那份副本** —— 留一份 kdbx 在那与预期相反（虽然它只是密文）。
        evictKdbxFileCache(vaultDao, kdbxFileCache, vaultId)
        localUnlockEnrollment.removeRoom(vaultId)
    }

    override suspend fun removeVault(vaultId: String) {
        // 0) 2027-01-01（F1–F4/F7）移除收尾：先把删除前才拿得到的归属 / keyfile 读出来，
        //    再释放 SAF 授权、清密文基线与同步器 per-vault 状态，最后清本地 keyfile 记录。
        //    全部 runCatching 兜底 —— 收尾失败不能阻断「删库」本身。
        val removedRow = runCatching { vaultDao.get(vaultId) }.getOrNull()
        val removedKeyFile = runCatching { preferences.kdbxKeyFileUri(vaultId).first() }.getOrNull()
        runCatching { kdbxUriPermissionReleaser.release(removedRow?.origin, removedKeyFile) }
        runCatching { kdbxVaultCleanup.forgetVault(vaultId) }
        runCatching { preferences.setKdbxKeyFileUri(vaultId, null) }
        // 1) 内存会话清零（幂等；随后 keyOf 即 null，UI 观察的 unlocked 状态随之消失）
        runCatching { walStore.clearVault(vaultId) }
        sessions.lock(vaultId)
        kdbxGroup.forget(vaultId)
        Kdbx.lock(vaultId)
        kdbxSessions.bump()
        // 2) 先清该库暂存钥匙坯再删房间（防补封器在删行前的窗口期把幽灵信封重封回去）
        houseKeyStore.pendingMaterials.removeAndWipe(vaultId)
        runCatching { localUnlockEnrollment.removeRoom(vaultId) }
        // 3) 认证凭据与 host→server 登记清除（服务端会话保留，属正常）
        authRepository.logout(vaultId)
        // 4) 待推送队列显式清空（该表无外键，须先清，防止同服务器重加账号后
        //    把旧账号的离线改动推到新账号）
        pendingOpDao.clearVault(vaultId)
        // 5) vault 行删除：ciphers / folders 经外键 CASCADE 一并移除
        // ⚠️ 先清远端库文件的本地缓存（批次 B1）—— **必须在删行之前**：
        //    缓存键是 `origin`，删行之后就再也读不到它，条目会变成**永久孤儿**。
        evictKdbxFileCache(vaultDao, kdbxFileCache, vaultId)
        vaultDao.delete(vaultId)
        // 删行后幂等再删一次房间：兜住在长删除窗口里任何并发尝试刚补写的信封。
        localUnlockEnrollment.removeRoom(vaultId)
        // 统一门锁定稿（选项 1）：删掉默认库 / 活跃库时同步清死指针 ⇒ 默认库为空 ⇒ 新库按 setDefaultIfAbsent 自动顶上。
        if (preferences.defaultVaultId.first() == vaultId) preferences.setDefaultVaultId(null)
        if (preferences.activeVaultId.first() == vaultId) preferences.setActiveVaultId(null)
    }

    // ---- 快速解锁（两级钥匙「房子化」，钥匙学在 HouseKeyStore）----

    /**
     * 指纹门锁入口是否可用（**全局**）。
     *
     * 取向沿用 2026-09-12 的修正：**入口照常给出**（LOADABLE 与 UNKNOWN 都算可用），
     * 真失败留到 [prepareFingerprintUnlock] 那一刻如实报错 —— 订阅时现探可解性
     * 会被瞬时 Keystore 异常骗成「入口消失」（实测回归）。
     */
    override fun fingerprintLockAvailable(): Flow<Boolean> =
        preferences.fingerprintLockEnrolled
            .map { enrolled -> enrolled && localUnlockKeyStore.keyAvailable }
            // `keyAvailable` 要一次 Keystore 往返（冷启动可达数百毫秒）；
            // 搬 IO，首帧与探测并行（实测「指纹不能第一时间弹出」的修法）。
            .flowOn(Dispatchers.IO)

    /** PIN 门锁入口是否可用（**全局**；镜像键 = 门锁信封存在性）。 */
    override fun pinLockAvailable(): Flow<Boolean> = preferences.pinLockEnrolled

    /**
     * 该库是否可用指纹快解（指纹门锁在 && 该库在生效范围）。
     * 范围真源是房间信封（`house_room::`），偏好键只是响应式镜像。
     *
     * ⚠️ **入口可见性请用 [quickUnlockEntryAvailable]，不要用本方法**（#243）：
     * 本方法的答案决定「能不能**直接**开」，而"能不能**补建后再开**"是另一件事。
     * 用它当入口判据，会让「有门锁、但该库还没封房间」的库永远看不到指纹入口。
     */
    override fun fingerprintQuickUnlockAvailable(vaultId: String): Flow<Boolean> =
        combine(fingerprintLockAvailable(), preferences.quickUnlockScope()) { lockAvailable, scope ->
            lockAvailable && vaultId in scope
        }

    /**
     * ★ **快速解锁入口是否该给**（#243，2026-11-04）。判据 = 装过**任意一把**门锁。
     *
     * ## 为什么不再要求「该库已在范围里」
     *
     * 旧判据是 [fingerprintQuickUnlockAvailable]（= 在范围里）。而房间信封是唯一
     * 可能被缺失的一环，且它**能在认证那一刻补建**（`RoomEnroller`）：
     *
     * ```
     * 用户装着指纹、库也解过 —— 只是"封房间"那一步还没轮到它
     *   ⇒ 旧判据：入口不显示、自动弹出也不触发
     *   ⇒ 用户只能一直输主密码，而且**永远**看不到那个能修好它的按钮
     * ```
     *
     * 这就是用户报的「该库未纳入快速解锁」：不是结论，而是**入口根本没给**。
     *
     * ## 为什么补建天生安全
     *
     * 补建信封必须用房钥匙，而房钥匙只能由**刚刚通过门的这个人**用指纹/PIN 打开；
     * 而他能通过门锁，就说明他就是这台设备的主人（门锁本来就是全局的、与库无关）。
     * ⇒ 不存在"替别人开库"的问题，缺的只是那一下封装。
     *
     * ⚠️ 与 `pinLockAvailable` 取**或**：PIN 也是门锁（房子化后门锁统一包同一把
     * 房钥匙），有 PIN 同样能补建。只看指纹会让「只用 PIN」的用户彻底没有入口。
     * ⚠️ 这里**不**判断页面是否找得到密码源（KDBX 需要主密码）：那是可补齐的
     * 次要项，缺了它只会「这次开不成」，而不是「永远没入口」。
     */
    override fun quickUnlockEntryAvailable(): Flow<Boolean> =
        combine(preferences.fingerprintLockEnrolled, preferences.pinLockEnrolled) { fp, pin ->
            // ⚠️ 指纹那条还要乘上 KEK 可用性（与 `fingerprintLockAvailable` 同式）：
            //   否则「指纹信封在、但 KEK 永久失效」会给一个按了也开不了的入口。
            (fp && localUnlockKeyStore.keyAvailable) || pin
        }.flowOn(Dispatchers.IO)

    /** 开指纹门锁第一步：备授权 cipher（KEK 门禁的既有入口，行为不变）。 */
    override suspend fun prepareFingerprintEnroll(): Cipher? =
        localUnlockKeyStore.newEncryptCipher()

    /**
     * 开指纹门锁第二步（认证已过）：包房钥匙 + 同步镜像键。
     *
     * @return false = 房钥匙不可得（另一把门锁已存在但未解 —— 先解它再开这把，
     *   否则两把门锁会包不同的钥匙；顺序约束由 HouseKeyStore 守）。
     */
    override suspend fun enrollFingerprintLock(cipher: Cipher): Boolean {
        val result = houseKeyStore.enrollFingerprintLock(cipher)
        val enrolled = result == LockEnrollResult.Enrolled
        if (enrolled) {
            preferences.setFingerprintLockEnrolled(true)
        }
        return enrolled
    }

    /** 解指纹门锁第一步：备认证 cipher。null = 门锁未启用 / KEK 失效 → 回主密码。 */
    override suspend fun prepareFingerprintUnlock(): Cipher? =
        houseKeyStore.prepareFingerprintUnlock()

    override suspend fun fingerprintUnlockFailureReason(): FingerprintUnlockFailureReason =
        fingerprintUnlockFailureReason(credentials, localUnlockKeyStore)

    /**
     * 解指纹门锁第二步（认证已过）：房钥匙进内存。
     * 解锁路径上**唯一**的 Keystore 操作；此后各库 [unlockVaultFromRoom] 纯软件。
     */
    override suspend fun completeFingerprintUnlock(cipher: Cipher): FingerprintUnlockResult =
        houseKeyStore.completeFingerprintUnlock(cipher)

    /**
     * ★ **刚接受过认证的库**：门锁已开（房钥匙在内存）之后补建该库的房间信封（#243）。
     *
     * ## 为什么需要它（真机 2026-11-04 报障）
     *
     * 冷启动后第一次解锁的完整时序是**三段**，而旧实现只在第 1 段之后尝试纳入：
     *
     * ```
     * ① 主密码解开库      → autoEnrollNewVault（房钥匙还没进内存 ⇒ 静默 false）
     * ② 用户按指纹开锁    → 房钥匙进内存，但**没人再来封房间**
     * ③ 解锁页：该库不在范围 ⇒ 指纹入口不渲染
     * ⇒ 每次都回到主密码
     * ```
     *
     * 本方法补上第 ② 段之后那一次。它**不做任何认证**（对"刚通过认证的人"再要一次
     * 生物识别是多余的），也不猜密码 —— KDBX 主密码由调用方按库提供。
     *
     * ⚠️ 纯转发：守卫与落盘都在 `LocalUnlockEnrollment.enrollJustAuthenticated`
     *   （本类函数数卡在 detekt 上限 40，且那边本来就有全部所需依赖）。
     *
     * ★ `force = true`（2026-11-04 明确化）：本方法是**补建**路径，调用方
     *   （`LocalUnlockFanout`）只在开库结论是 `Unavailable` 时才叫它 ——
     *   那时"有信封"不代表"能用"（`NotEnrolled` / `Damaged`），重封才是自愈。
     *   ⚠️ 这与 `unlockKdbxInternal` 那条"刚成功解锁"的路径**必须**不同，
     *   两者共用 [LocalUnlockEnrollment.enrollJustAuthenticated] 的同一份实现，
     *   差别只在这个参数（见那边的 KDoc 表）。
     *
     * @param masterPasswordOf 见 [VaultRepository.enrollVaultAfterFingerprintUnlock]。
     */
    override suspend fun enrollVaultAfterFingerprintUnlock(
        vaultId: String,
        masterPasswordOf: suspend (String) -> String?,
    ): Boolean = localUnlockEnrollment.enrollJustAuthenticated(
        vaultId = vaultId,
        force = true,
        masterPasswordOf = masterPasswordOf,
    )

    /**
     * 关指纹门锁（全局；信封删除 + 镜像同步，孤儿房间由 HouseKeyStore 连带清理）。
     *
     * ⚠️ 最后一把门锁也没了 ⇒ 房间已被连带清空，范围镜像必须同批归零
     *   （放这里而不是只靠控制器：回退门锁 `rollbackLocks` 直接调本方法，
     *   不经过控制器，旧写法会留下"房间没了、镜像还在"的漂移）。
     */
    override suspend fun disableFingerprintLock() {
        houseKeyStore.disableFingerprintLock()
        preferences.setFingerprintLockEnrolled(false)
        if (!houseKeyStore.hasAnyLock()) {
            runCatching { preferences.setQuickUnlockScope(emptySet()) }
        }
    }

    // ---- 应用内 PIN 门锁（Argon2id，全局计数）----

    /** 位数门槛（先验后做昂贵事）。 */
    override fun validatePin(pin: String): PinEnrollOutcome? = houseKeyStore.validatePin(pin)

    /** 开 PIN 门锁：包房钥匙 + 镜像同步（覆盖旧信封即「修改 PIN」）。 */
    override suspend fun enrollPinLock(pin: String): Boolean {
        val result = houseKeyStore.enrollPinLock(pin)
        val enrolled = result == LockEnrollResult.Enrolled
        if (enrolled) {
            preferences.setPinLockEnrolled(true)
        }
        return enrolled
    }

    /** 用 PIN 解门锁（全局计数）。成功 = 房钥匙已在内存，随后逐库 [unlockVaultFromRoom]。 */
    override suspend fun openHouseWithPin(pin: String): PinUnlockOutcome =
        when (val open = houseKeyStore.openWithPin(pin)) {
            PinOpen.Opened -> PinUnlockOutcome.Opened
            else -> open.toFailureOutcome()
        }

    /** 关 PIN 门锁（信封 + 计数 + 镜像；孤儿清理与范围镜像归零同 [disableFingerprintLock]）。 */
    override suspend fun disablePinLock() {
        houseKeyStore.disablePinLock()
        preferences.setPinLockEnrolled(false)
        if (!houseKeyStore.hasAnyLock()) {
            runCatching { preferences.setQuickUnlockScope(emptySet()) }
        }
    }

    /**
     * 修改 PIN：验旧 → 重包，**一次调用**完成。
     *
     * ⚠️ 刻意不拆成 `openHouseWithPin` + `enrollPinLock` 两步交给上层：那两条路各自
     * 都有"看着能过"的组合，但拼起来正是漏洞所在（只验旧 PIN 就重包 = 门锁形同虚设）。
     * 原子性由 [HouseKeyStore.changePinLock] 保证，这里只做转发 + 镜像。
     *
     * ⚠️ 镜像只在**成功**时补写 `true`，失败时一个字节都不动 —— 改 PIN 不改变"开关是不是
     * 开着"这个事实（它本来就开着），但失败会让它保持原样，绝不能把"没换成"写成"换成了"。
     */
    override suspend fun changePinLock(
        currentPin: String,
        newPin: String,
    ): PinChangeOutcome {
        val outcome = houseKeyStore.changePinLock(currentPin, newPin)
        if (outcome == PinChangeOutcome.Changed) {
            preferences.setPinLockEnrolled(true)
        }
        return outcome
    }

    // ---- 房间信封（生效范围）----

    /**
     * 逐库软封装落盘（纯转发：备料在 `LocalUnlockEnrollment.prepareForVaults`，
     * 落盘与范围镜像同步在同处 —— 本类不展开任何逻辑，函数数纪律）。
     */
    override suspend fun sealRoomsForVaults(
        prepared: List<LocalUnlockPreparedEnrollment>,
    ): Map<String, LocalUnlockEnrollOutcome> =
        localUnlockEnrollment.sealRoomsForVaults(prepared)



    /**
     * 已建房间信封的库 id 集合（**真源** = `house_room::`，不是偏好镜像）。
     *
     * 2026-12-27 起解锁页候选库筛选与设置页覆盖统计都读它。
     */
    override suspend fun quickUnlockEnrolledVaultIds(): Set<String> =
        localUnlockEnrollment.enrolledVaultIds()

    // ---- 解锁扇出（1 次门锁 + N 次软件）----

    /**
     * 用房间信封打开一个库：软件解密取凭据 → 按库类型开库。
     *
     * 前置：房钥匙已在内存（先过一把门锁）。房间的 AEAD 自带完整性校验，
     * 损坏如实报 [RoomUnlockOutcome.Unavailable]（只影响该库，可删可重建）。
     */
    override suspend fun unlockVaultFromRoom(vaultId: String): RoomUnlockOutcome =
        withContext(Dispatchers.IO) {
            val epoch = vaultLockEpoch.get()
            val row = vaultDao.get(vaultId)
                ?: return@withContext RoomUnlockOutcome.Unavailable("本地不存在该库")
            val kind = VaultKind.fromName(row.kind)
            val outcome = try {
                when (kind) {
                    VaultKind.BITWARDEN -> openBitwardenFromRoom(vaultId)
                    VaultKind.KDBX -> openKdbxFromRoom(vaultId, row.origin)
                    // 未知类型（数据损坏 / 未来新增）：不猜，如实报错。
                    null -> RoomUnlockOutcome.Unavailable("无法识别该库类型")
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                Kdbx.lock(vaultId)
                sessions.lock(vaultId)
                kdbxSessions.bump()
                throw cancelled
            }
            val stillValid = epoch == vaultLockEpoch.get() &&
                houseKeyStore.isUnlocked &&
                vaultDao.get(vaultId) != null
            if (outcome is RoomUnlockOutcome.Opened && !stillValid) {
                Kdbx.lock(vaultId)
                sessions.lock(vaultId)
                kdbxSessions.bump()
                io.vaultix.common.logging.VaultixLog.d("VaultixRoomUnlock") {
                    "开房完成时已发生全锁或删库，已回滚会话"
                }
                return@withContext RoomUnlockOutcome.Unavailable("库已锁定或移除，本次解锁已取消")
            }
            outcome
        }

    /** Bitwarden 房间：64B full key → 建会话（完全离线，不触发 2FA）。 */
    private suspend fun openBitwardenFromRoom(vaultId: String): RoomUnlockOutcome {
        val opened = houseKeyStore.openRoom(vaultId)
        if (opened !is RoomOpen.Opened) {
            return opened.toRoomFailure()
        }
        val outcome = runCatching {
            val fullKey = opened.payload
            try {
                sessions.unlock(vaultId, SymmetricCryptoKey.fromFullKey(fullKey))
            } finally {
                fullKey.fill(0)
            }
            // 进程重启后走快解（不重登）：token 持久化仍在，登记 host→server
            // 使请求拦截器能预挂 Bearer / 401 时可刷新。
            authRepository.registerServer(vaultId)
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
        }
        return if (outcome.isSuccess) {
            RoomUnlockOutcome.Opened
        } else {
            RoomUnlockOutcome.Unavailable(outcome.exceptionOrNull()?.message ?: "无法建立会话")
        }
    }

    /**
     * KDBX 房间：主密码 + keyfile → **真的开库**。
     *
     * `StaleCredentials` = 凭据开不了库（主密码在别处改过，D3）：门锁不动，
     * 引导输新密码后重包该房间的**软件信封**即可自愈 —— 房子化后重包不再碰指纹。
     *
     * ## ★ 会话还在内存时**直接复用**，不重跑 KDF（2026-11-04，#246 第四批）
     *
     * 这是「查看锁 / 界面门禁」场景的必付开销：`AutoViewGate` 熄屏时只打
     * `viewLock` 标记、**不动会话**（`VaultSessionManager` 的 KDoc 写明这是
     * "挡住屏幕而非销毁会话"的语义）。但解锁侧此前**无条件**走到 `Kdbx.unlock`，
     * 于是每次熄屏回来都要把整库重新 Argon2 一遍 —— 明明明文就在内存里。
     *
     * 用户对照 KeePass2Android 说的"它解锁是瞬时的"，差的就是这一步。
     *
     * ⚠️ **短路点在 [houseKeyStore.openRoom] 之后，不能提前**：
     *    那一步才是"认证已通过"的证明（门锁解开了房间信封）。
     *    提到前面等于让任何调用方不认证就能拿到已解锁状态。
     *
     * ⚠️ 复用期间内容可能是旧的（熄屏时缓存被后台校验换过）：这与
     *    `CachedKdbxFileSource` 的既有语义一致 —— 会话反映的是"打开那一刻的那一版"，
     *    同步/保存会走 `KdbxBaseStore` 的基线判定，不会把旧内容直接盖到远端。
     */
    private suspend fun openKdbxFromRoom(vaultId: String, originUri: String): RoomUnlockOutcome {
        val opened = houseKeyStore.openRoom(vaultId)
        if (opened !is RoomOpen.Opened) {
            io.vaultix.common.logging.VaultixLog.d("VaultixRoomUnlock") {
                "KDBX 房间解封未通过 result=${opened::class.simpleName}"
            }
            return opened.toRoomFailure()
        }
        try {
            if (Kdbx.isUnlocked(vaultId)) {
                kdbxSessions.bump()
                return RoomUnlockOutcome.Opened
            }
            val onOpened: suspend (String) -> Unit = {
                kdbxSessions.bump()
            }
            if (KdbxRoomPayload.isKeyMaterialPayload(opened.payload)) {
                return KdbxRoomUnlocker.openKeyMaterialRoom(
                    vaultId, originUri, opened.payload, kdbxFileSources, localUnlockEnrollment, onOpened,
                )
            }
            return KdbxRoomUnlocker.openLegacyRoom(
                vaultId, originUri, opened.payload, kdbxFileSources, localUnlockEnrollment, onOpened,
            )
        } finally {
            // 明文载荷（KV2 钥匙坯或 KDXP 主密码）用完必擦，覆盖成功、失败与提前 return 全部路径。
            opened.payload.fill(0)
        }
    }

    override suspend fun syncVault(vaultId: String): VaultSyncReport {
        val row = vaultDao.get(vaultId)
            ?: return VaultSyncReport.Fatal("本地不存在该库")
        if (VaultKind.fromName(row.kind) != VaultKind.BITWARDEN) {
            return VaultSyncReport.Unsupported
        }
        return when (val outcome = syncService.sync(vaultId = row.id, server = row.origin)) {
            is SyncOutcome.Success -> VaultSyncReport.Success(outcome.cipherCount, outcome.folderCount)
            SyncOutcome.Skipped -> VaultSyncReport.Skipped
            is SyncOutcome.Blocked -> VaultSyncReport.Blocked(outcome.reason)
            is SyncOutcome.RetryableError -> VaultSyncReport.Retryable(outcome.message)
            is SyncOutcome.FatalError -> VaultSyncReport.Fatal(outcome.message)
        }
    }

    // ---- 内部 ----

    /**
     * 解锁 / 添加库的编排：优先本地解锁 → 失败才完整登录 → 解包账号对称密钥 → 注册内存会话。
     *
     * ## 为什么主密码解锁不能再走一次「登录」（2026-09-16 修正）
     *
     * 旧实现无论什么场景都调用 `authRepository.login(...)`，即一次全新的
     * `connect/token`（grant_type=password）。服务端只要开了两步验证，密码校验通过后
     * 必然回 `two_factor_required` ⇒ UI 弹出验证码框。表现是：**用户明明已经登录过，
     * 只是杀掉后台重开、输主密码解开密码库，却被要求再向服务器要一次验证码**。
     *
     * 正确的语义（对齐 Bitwarden 官方客户端）：主密码的作用是**解开密码库**，
     * 不是**重新登录**。登录只发生在两种场合 —— 添加新库、会话被服务端吊销。
     *
     * @param preferLocalUnlock 已有库的主密码解锁置 true：先用主密码解开本地持久化的
     *        账号对称密钥，**全程不触网、不要 2FA**（断网也能开库）。
     *        本地解不开（主密码在别处改过 / 本地无密钥）才退回完整登录自愈。
     */
    private suspend fun doUnlock(
        email: String,
        server: String,
        password: String,
        twoFactor: TwoFactorAttempt? = null,
        preferLocalUnlock: Boolean = false,
    ): UnlockResult {
        if (twoFactor == null && preferLocalUnlock) {
            val key = authRepository.unlockWithMasterKey(server, email, password)
            if (key != null) {
                // 本地解锁不经过登录 ⇒ 必须自己登记 host⇄server：进程重启后
                // `serverByHost` 是空的，401 刷新拦截器查不到 server 会让后续同步裸奔
                // （不带 Authorization），表现为「解锁成功但永远同步不了」。
                authRepository.registerServer(server)
                sessions.unlock(server, key)
                // ★ 2026-12-27：主密码解锁成功 ⇒ 房钥匙若在内存，顺手补封该库的房间信封。
                //   旧实现 Bitwarden 只在新增库（`registerVaultRow`）试过一次，解锁路径完全
                //   没有 → 冷启动/首次登录后锁着的库永远"待纳入"。房钥匙不在内存时这里
                //   如实跳过（`enrollJustAuthenticated` 自带守卫）；下次再过门锁 / 再输主密码
                //   时会再走到这里，自动补上。
                runCatching { localUnlockEnrollment.enrollJustAuthenticated(server) { null } }
                return UnlockResult.Success
            }
            // 落到这里 = 本地解不开，退回下面的完整登录（会刷新本地账号密钥，自愈）。
            // 密码输错时服务端只会回 invalid_grant（2FA 是在**密码校验通过之后**才拦的），
            // 因此打字错误不会被误判成「需要验证码」。
        }
        val deviceId = obtainDeviceId()
        val deviceName = deviceName()
        val login = if (twoFactor == null) {
            authRepository.login(server, email, password, deviceId, deviceName)
        } else {
            authRepository.loginWithTwoFactor(
                server = server,
                email = email,
                password = password,
                provider = twoFactor.provider,
                code = twoFactor.code,
                deviceId = deviceId,
                deviceName = deviceName,
            )
        }
        val session = login.getOrElse { return classifyLoginError(it) }

        val unpack = authRepository.unpackAccountKey(server, session.masterKey)
        // MasterKey 用毕即清（含失败路径）
        session.dispose()
        val key = unpack.getOrElse { return UnlockResult.KeyUnavailable }

        sessions.unlock(server, key)
        // 同本地解锁分支：登录成功 = 会话密钥进内存，房钥匙在内存就补封房间信封。
        runCatching { localUnlockEnrollment.enrollJustAuthenticated(server) { null } }
        return UnlockResult.Success
    }

    /**
     * 新增库的**统一收尾**：写库表 → 设默认库 → 自动纳入快速解锁 → 重开引导横幅。
     *
     * ⚠️ 为什么把后两件事挂在这里，而不是各自的 add 方法里：
     * - 本类函数数已卡在 detekt `TooManyFunctions`（≤40）上限，再加一个私有函数就爆；
     *   而本方法本来就是两条添加路径（普通 / 两步验证）**唯一**的共同收尾，
     *   天然就是「新库已就位」这个时刻的落点；
     * - 挂在唯一收尾处，后加第 N 条添加路径也不会漏。
     *
     * 两件附加动作都 `runCatching`：它们是**增强**，失败不该把"库已经加成功"变成失败
     * （库行与会话都已就位，用户确实能用了）。
     */
    private suspend fun registerVaultRow(server: String, email: String) {
        val now = System.currentTimeMillis()
        val existing = vaultDao.get(server)
        vaultDao.upsert(
            VaultEntity(
                id = server,
                kind = VaultKind.BITWARDEN.name,
                displayName = DISPLAY_NAME_BITWARDEN,
                origin = server,
                account = email,
                revisionDate = existing?.revisionDate,
                createdAt = existing?.createdAt ?: now,
            ),
        )
        // 首次接入顺手设为默认库（**仅当默认库为空**）。
        // 放在这里而不是 UI 层：库 id 是 `normalizeServer(server)` 的结果，
        // 只有仓储知道它 —— 让 ViewModel 自己再算一遍会引入「两处口径漂移」
        // （一处改了、另一处没改 ⇒ 默认库写成了一个不存在的 id）。
        if (existing == null) preferences.trySetDefaultVaultIfAbsent(server)

        // ★ 新库自动纳入快速解锁（#222 P0）：房钥匙在内存时无需任何认证即可封房间信封。
        //   冷启动未开门锁时静默跳过，由库列表横幅兜底（见 autoEnrollNewVault 的 KDoc）。
        runCatching { localUnlockEnrollment.autoEnrollNewVault(server) }
        // ★ 「以后再说」不该对**未来新增**的库永久生效（#222 P2）：清掉标记，
        //   让横幅能为这个新库重新出现一次。重复添加同一个库不清（用户已表达过意愿）。
        if (existing == null) runCatching { preferences.setQuickUnlockPromptDismissed(false) }
    }

    @Synchronized
    private fun obtainDeviceId(): String {
        credentials.getString(KEY_DEVICE_ID)?.let { return it }
        val id = UUID.randomUUID().toString()
        credentials.putString(KEY_DEVICE_ID, id)
        return id
    }

    private companion object {
        const val DISPLAY_NAME_BITWARDEN = "Bitwarden"
        const val DEFAULT_DISPLAY_NAME_KDBX = "KeePass 数据库"
        const val KEY_DEVICE_ID = "device_id"
    }
}

/** 2FA 提交参数（provider + 验证码）。 */
private data class TwoFactorAttempt(val provider: Int, val code: String)

/**
 * 服务器地址规范化（trim + 去尾部 `/` + 校验 http(s) 前缀）。
 *
 * ⚠️ 文件级纯函数（原类内 private，2026-09-29 房子化时移出）：类内函数数卡在
 * detekt `TooManyFunctions` 40 上限，纯函数放文件作用域语义更诚实（同
 * [classifyKdbxError] / [buildFullKey] 的先例）。同类 `deviceName` 仍留在类内
 * （读 `Build` 常量，与类语境耦合更深，暂不动）。
 */
/**
 * 设备名（登录 Bitwarden 时上报用）。
 *
 * ⚠️ 放在**文件级**而不是类里：`VaultRepositoryImpl` 的函数数顶在 detekt
 * `TooManyFunctions` 的 40 上限上（每加一个 override 就要挪走一个私有函数）。
 * 本函数是纯的（只读 [Build]），没有理由占类里的名额。
 */
private fun deviceName(): String =
    "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Vaultix Device" }

private fun normalizeServer(server: String): String {
    val trimmed = server.trim().trimEnd('/')
    require(trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
        "服务器地址需以 http(s):// 开头"
    }
    return trimmed
}

/*
 * ── 下面两个是**文件级**纯函数 ─────────────────────────────────────────────
 *
 * 放在类外不是为了省事，而是因为 [VaultRepositoryImpl] 的函数数已卡在 detekt
 * `TooManyFunctions` 的 40 上限（同类问题见 `.ai/ISSUES.md` #93 时代提取
 * `PinUnlockStore` 的先例）。这两个函数**不依赖任何实例状态**，本来就是静态工具，
 * 移到文件作用域语义上更诚实；后续要再加 KDBX 相关方法时，也请优先考虑提取类，
 * 而不是继续往这个类里堆。
 */

/**
 * 会话密钥 → 64B full key（enc ‖ mac）。
 *
 * ⚠️ `internal` 而**不是** `private`：本文件的 `VaultRepositoryImpl` 与
 * `PinEnrollment`、`LocalUnlockEnrollment`（各自独立文件）都要用它。
 * 文件级 `private` 只在**本文件内**可见，跨文件调用会编译失败：
 *
 *     e: PinEnrollment.kt:91:32 Cannot access 'fun buildFullKey(...)': it is private in file.
 *     e: LocalUnlockEnrollment.kt:339:40 同上
 *
 * 同类"文件级私有被跨文件调用"的隐患：本仓库另有 `classifyKdbxError`（同一取向）。
 * **新增跨文件的工具函数时，用 `internal`，不要用 `private`。**
 * （`classifyKdbxError` 目前只被本文件调用，`private` 尚可；一旦有第二个文件要用，
 *  必须同样改成 `internal` —— 否则就是本条踩过的坑。）
 */
internal fun buildFullKey(key: SymmetricCryptoKey): ByteArray {
    val enc = key.encKey.useBytes { it.copyOf() }
    val mac = key.macKey.useBytes { it.copyOf() }
    return enc + mac
}

/**
 * 登录失败 → [UnlockResult] 分类。
 *
 * ⚠️ 文件级纯函数（2026-11-10 从类内移出）：`VaultRepositoryImpl` 的函数数**顶死在**
 * detekt `TooManyFunctions` 的 40 上限上，而这一轮必须新增
 * `flushPendingKdbxLocks()`（接口强制），于是挪走一个**不读任何实例状态**的纯函数。
 * 挑中它的理由：只对入参做 `when`，搬出来语义完全不变。
 *
 * ⇒ **下次再要加方法**，别改阈值、也别把逻辑塞进别的类，优先在这里找纯函数挪出去。
 */
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_NOT_FOUND = 404

private fun classifyLoginError(error: Throwable): UnlockResult = when (error) {
    is TwoFactorRequiredException -> UnlockResult.TwoFactorRequired(error.providers)
    is TwoFactorInvalidException -> UnlockResult.TwoFactorInvalid
    is HttpException -> when {
        error.code() == HTTP_UNAUTHORIZED -> UnlockResult.InvalidCredentials
        // 官方 Bitwarden：prelogin 对未注册邮箱返回 404（Vaultwarden 不区分账号）
        error.code() == HTTP_NOT_FOUND -> UnlockResult.AccountNotFound
        // 400 invalid_grant（主密码错误）与其它 4xx 一律按凭据错误提示
        else -> UnlockResult.InvalidCredentials
    }
    is IOException -> UnlockResult.Network
    else -> UnlockResult.Unknown(error.message)
}

/**
 * KDBX 失败 → [UnlockResult] 分类。
 *
 * ⚠️ 必须**分类**而不是一律「未知错误」：用户看到「密码错误」与
 * 「文件读不到了（请重新选择）」时要做的事完全不同（前者重输、后者重选文件并重新授权）。
 *
 * ⚠️ ★ **[KdbxOpenError] 是 `sealed`，加分支时这里必须同步** ——
 * 2026-09-17 踩过：`Kdbx.save` 写回路径新增了 `KdbxOpenError.NotUnlocked`，
 * 但本 `when` 没加对应分支 ⇒ `'when' expression must be exhaustive`。
 * **更麻烦的是它不一定会暴露**：`when` 作为**表达式**才要求穷尽，
 * 而 CI 上这颗错误被前一步的 detekt 红牌 skip 掉了两轮（`build` 步骤都没跑到），
 * 直到 detekt 修绿才浮出来。⇒ 给 sealed 加分支后，**主动全局搜 `when (` 的消费点**，
 * 别等编译器告诉你。
 *
 * 映射取舍：`NotUnlocked` 归到 [UnlockResult.Unknown] 而不是新增一个 `UnlockResult` 分支 ——
 * 这个函数只服务**解锁/添加库**路径，那条路径上"未解锁"本来就是不该出现的状态
 * （你正在解锁它）；真出现了也只需要一句可读的提示。为它撑开 domain 层的
 * `UnlockResult` 会让 UI 多一个永远走不到的分支。
 */
private fun classifyKdbxError(error: Throwable): UnlockResult {
    val kind = (error as? KdbxFailure)?.error
        ?: return UnlockResult.Unknown(error.message)
    return when (kind) {
        // 密码 / keyfile 不对 → 与 Bitwarden 的「凭据错误」同一语义（UI 文案通用）
        is KdbxOpenError.InvalidCredentials -> UnlockResult.InvalidCredentials
        // 文件读不到：不是凭据问题，提示重新选择文件
        is KdbxOpenError.SourceUnavailable -> UnlockResult.Unknown(kind.detail)
        is KdbxOpenError.NotKdbxFile -> UnlockResult.Unknown("该文件不是 KDBX 数据库")
        // 空文件（0 字节）：与「选错文件」分开说 —— 它的下一步是「重建」，不是「重选」。
        // 文案取错误类型上的唯一一份（`EmptyFile.guidance`），别在这里另写一句。
        is KdbxOpenError.EmptyFile -> UnlockResult.Unknown(kind.guidance)
        is KdbxOpenError.ResourceLimitExceeded -> UnlockResult.Unknown(kind.guidance)
        is KdbxOpenError.UnsupportedVersion ->
            // ⚠️ 用错误类型上的**唯一一份**文案（`guidance`），别在这里另写一句 ——
            //    此前这里写的是"请用 KeePass 另存为 3.1 / 4.x"，而 3.1 自 2026-09-30 起
            //    已被本应用拒绝，那句提示会把用户引向一个打不开的格式。
            UnlockResult.Unknown(kind.guidance)

        // 写回路径才有「未解锁」；解锁/添加路径走到这里说明会话已失效，提示重新解锁即可。
        KdbxOpenError.NotUnlocked -> UnlockResult.Unknown("请先解锁该密码库")

        // ★ 拉取远端时才发现远端换了密码。解锁/添加路径**不可能**走到这里
        //   （那条路径是用户当场输密码），列出来只为让 when 保持穷尽 ——
        //   真出现了也只需把错误自带的「下一步」原样转述。
        KdbxOpenError.RemoteCredentialsMismatch -> UnlockResult.Unknown(error.message)

        is KdbxOpenError.Unknown -> UnlockResult.Unknown(kind.detail)
    }
}

/**
 * 「进入 [keepKind] 这个库」是否**需要**锁掉其它 KDBX 库（#246，2026-11-04）。
 *
 * ## 为什么这是一个有名字的判据，而不是内联在调用点
 *
 * 旧实现的判据是隐含的 —— 它根本不存在，只有一句 `filter { it != keepVaultId }`。
 * 于是"进 Bitwarden 库"被读成了"要锁掉所有 KDBX"。这个错误**不报错、不崩溃**，
 * 只在用户每次切回来时多付一次完整 Argon2（真机 64 MiB / 46 轮），
 * 表现成「切换密码库后 kdbx 就锁定，每次解锁都很慢」——
 * 一条要用户忍受很久、而代码上完全静默的缺陷。
 *
 * 给它一个名字，就让"什么情况下该锁"变成可以**问**、可以**测**的一件事
 * （与 `KdbxCloudSyncCoordinator.isExtraFactoryOrigin` 同一取向）。
 *
 * ## 判据为什么是「进的是 KDBX 库」
 *
 * 锁 KDBX 的理由只有一个：KDBX 会话握着**整库明文**，两个 KDBX 同时解锁会让
 * 「同一时刻只进一个库」的约束在内存层面失效。
 * 进 Bitwarden 库时并没有多出任何一份 KDBX 明文 ⇒ 锁它换不来安全收益，
 * 只换来一次 KDF。
 *
 * ⚠️ `null`（库行取不到 / 库类型未知）判 **false**：没有"当前库"就无从判断
 * 是否多库常驻，而误锁的代价远大于少锁一次。真正的清理由
 * `removeVault` / `signOut` 负责。
 *
 * @param keepKind 即将进入的那个库的类型。
 */
internal fun shouldLockOtherKdbx(keepKind: VaultKind?): Boolean = keepKind == VaultKind.KDBX

/**
 * 清某库**远端 kdbx 的本地缓存**（批次 B1，2026-09-30）。
 *
 * ## 为什么是**文件级**函数（不是类成员）
 *
 * `VaultRepositoryImpl` 的函数数**正好卡在 detekt `TooManyFunctions` 的 40 上限**，
 * 任何新增成员都会爆门禁 —— 与 [classifyKdbxError] / [buildFullKey] 同一处置
 * （见文件末尾的函数说明）。
 *
 * ## 两条纪律
 *
 * 1. ⚠️ 调用点必须在**删 vault 行之前**：缓存键是 `origin`，行没了就取不到键，
 *    条目会变成永久孤儿（占空间、且用户以为"删干净了"）。
 * 2. **取不到 origin / 删除失败一律静默跳过**：缓存是**优化**不是资产，
 *    清不掉最多占点空间；让"退出登录 / 移除密码库"因此失败，代价远大于收益。
 */
private suspend fun evictKdbxFileCache(
    vaultDao: VaultDao,
    cache: KdbxFileCache,
    vaultId: String,
) {
    val origin = runCatching { vaultDao.get(vaultId)?.origin }.getOrNull() ?: return
    runCatching { cache.remove(origin) }
}
