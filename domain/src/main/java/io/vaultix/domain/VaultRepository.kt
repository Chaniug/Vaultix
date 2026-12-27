package io.vaultix.domain

import io.vaultix.model.VaultSummary
import kotlinx.coroutines.flow.Flow

/** 指纹门锁的解封结果。 */
sealed interface FingerprintUnlockResult {
    /** 房钥匙已载入内存。 */
    data object Opened : FingerprintUnlockResult

    /** 密钥或信封已永久不可解，可以执行既定降级。 */
    data object Unavailable : FingerprintUnlockResult

    /** 本次读取或认证失败，全部持久状态必须保留以供重试。 */
    data object TemporarilyUnavailable : FingerprintUnlockResult
}

/**
 * 库生命周期与同步入口（Docs/01 §5 状态机、Docs/10 §4 会话管理）。
 *
 * 实现位于 data:repository（Docs/11：接口在 domain，实现在 data）。
 * 纯 Kotlin，无 Android 依赖，便于 ViewModel 注入 fake 单测。
 */
interface VaultRepository {

    /** 全部库摘要（含当前锁定状态），供库列表 UI 收集。 */
    fun observeVaults(): Flow<List<VaultSummary>>

    /** 已解锁库 id 集合（供锁定徽标 / 请求密钥前判断）。 */
    fun observeUnlockedVaultIds(): Flow<Set<String>>

    /**
     * 添加并解锁一个 Bitwarden 库：
     * 登录换取 token → 解包账号对称密钥（进内存会话）→ 注册/更新本地库行。
     * 重复添加同一服务器视为「更新账号并解锁」（同一服务器仅支持一个账号，见 decisions）。
     */
    suspend fun addBitwardenVault(server: String, email: String, masterPassword: String): UnlockResult

    /** 解锁已注册的库：需要再次输入主密码（Bitwarden 云端解锁需联网做 prelogin）。 */
    suspend fun unlockVault(vaultId: String, masterPassword: String): UnlockResult

    // ---- KDBX 本地库（M2 阶段 A：只读）----

    /**
     * 添加并解锁一个 **KDBX 本地库**（`.kdbx` 文件）。
     *
     * 与 [addBitwardenVault] 的架构差异（有意为之，见 `.ai/ISSUES.md` #60 第 4 批）：
     * - 认证发生在**文件**上（主密码 + 可选 keyfile），不联网、无账号、无 2FA；
     * - 解密后的内容**只活在内存**（KDBX 引擎的会话），条目**不落 ciphers 表** ——
     *   KDBX 的保真度靠「原文件」保证，抄一份密文到 Room 只会引入两处真源
     *   （写回阶段再谈缓存）。
     *
     * @param sourceUri SAF 选中的文件 URI（作为 vault 行的 `origin`；KDBX 库的 id 即它）。
     * @param displayName 列表里显示的名字（默认取文件名）。
     * @param keyFileUri 可选的 keyfile URI（需已取得持久读权限）。
     * @return 成功时返回 [KdbxAddResult]（区分「新增」与「已存在并覆盖」，
     *   供 UI 给出**非静默**的成功反馈 —— 见 `.ai/ISSUES.md` #94）。
     */
    suspend fun addKdbxVault(
        sourceUri: String,
        displayName: String,
        masterPassword: String,
        keyFileUri: String?,
    ): KdbxAddOutcome

    /** 解锁已注册的 KDBX 库（主密码 + 可选 keyfile；keyfile URI 由仓储从偏好里读）。 */
    suspend fun unlockKdbxVault(vaultId: String, masterPassword: String): UnlockResult

    /**
     * 进入某个库时登记「它现在在用」，并**按上限驱逐最久未用的 KDBX 库**。
     *
     * ## 它不锁任何东西（除非超上限）
     *
     * 2026-11-10 定稿："**跟随锁定**"—— 切库不再锁掉其它 KDBX 库。
     * 明文份数由**解锁组上限**（`KdbxUnlockGroup.DEFAULT_MAX_UNLOCKED` = 3）兜住，
     * 而不是由"切库"这个动作兜住。
     *
     * ## 为什么可以放心在每次进库时调用（调用方不必判库类型）
     *
     * - 进的是 **Bitwarden** ⇒ 直接返回（Bitwarden 不进 KDBX 解锁组）；
     * - 进的是 **KDBX** ⇒ 只更新 LRU 顺序，**不锁任何库**；仅当同时解锁数超过上限时
     *   才锁掉最久没用的那几个，并返回它们的 id。
     *
     * ⇒ 本方法**幂等**、**无副作用**（除极端超限），切成高频调用也不会误锁。
     *
     * ## ⚠️ 与 [lockVault] / [lockAll] 的分工（这是本模型的核心）
     *
     * | 动作 | 效果 |
     * |---|---|
     * | 进入库 X（切库） | 不锁 |
     * | [lockVault] 锁 KDBX 库 X | **锁掉全部 KDBX**（见其 KDoc：内存会话是"一组"） |
     * | [lockAll] / 超时锁定 | 锁全部 |
     * | [signOut] / [removeVault] | 只把该库移出组（它是"忘记这个库"，不是"锁一下"） |
     *
     * @param vaultId 刚刚进入的库
     */
    suspend fun markKdbxActive(vaultId: String)

    /** 该库当前是否已（在内存中）解锁 —— 含 KDBX 会话，供 UI 的解锁徽标使用。 */
    fun isVaultUnlocked(vaultId: String): Boolean

    /** 两步验证：主密码已通过，提交验证码完成解锁（[UnlockResult.TwoFactorRequired] 之后调用）。 */
    suspend fun unlockVaultWithTwoFactor(
        vaultId: String,
        masterPassword: String,
        provider: Int,
        code: String,
    ): UnlockResult

    /** 添加库的两步验证形态：与 [addBitwardenVault] 相同，但带验证码完成登录。 */
    suspend fun addBitwardenVaultWithTwoFactor(
        server: String,
        email: String,
        masterPassword: String,
        provider: Int,
        code: String,
    ): UnlockResult

    /**
     * 锁定单个库：清零内存中的对称密钥（幂等）。
     *
     * ⚠️ 挂起函数（2026-09-11 起）：密钥清零需要在协程中完成，调用方在自己的
     * 作用域里挂起等待。**挂起点之后**密钥必然已不可用。
     * （此前为 `fun` + 内部 `runBlocking`，会阻塞调用线程。）
     */
    suspend fun lockVault(vaultId: String)

    /** 锁定全部库（应用退到后台 / 手动锁定时调用）。同上，挂起式。 */
    suspend fun lockAll()

    /**
     * **退出数据库**（用户可见语义，见 `.ai/ISSUES.md` #60 第 3 步）：
     * 清会话 + 清本地缓存（快速解锁凭据 / token / 待推送队列 / 密文条目与文件夹
     * / 同步基线），**保留库行、不碰远程**。
     *
     * 与 [removeVault] 的差别：后者连 `vaults` 行一起删（库从列表里消失）；
     * 本方法保留库行，用户下次点一下重新登录即可。
     *
     * ⚠️ 丢弃待推送队列是「清缓存」的必然含义（本地未上传的改动会丢），
     * 调用方必须在 UI 上给出明确确认文案。
     */
    suspend fun signOut(vaultId: String)

    /**
     * 移除库（本地删除，云端数据不受影响）：
     * 清内存会话 → 删本地快速解锁痕迹（包裹密钥/开关）→ 清待推送队列 →
     * 删 vault 行（ciphers/folders 经外键级联）。同服务器重加账号不会残留
     * 旧队列。抛异常 = 移除失败（调用方提示重试）。
     */
    suspend fun removeVault(vaultId: String)

    /** 触发一次同步（推送 dirty → revision 预检 → 全量拉取 → 安全校验 → 落库）。 */
    suspend fun syncVault(vaultId: String): VaultSyncReport

    // ---- 快速解锁（两级钥匙「房子化」，`.ai/decisions/快速解锁房子化-两级钥匙层级-定稿.md`）----
    //
    // 模型：指纹 / PIN 两把门锁各只有一个信封，包的都是**同一把**随机 256-bit
    // 房子钥匙（明文仅存内存，硬约束 #1；Never 档另有加密的自动恢复信封，
    // 见 `AutoUnlockKeyStore`）；每个库的凭据用这把钥匙**纯软件**封装
    // （房间信封，每库一份）。一次生物识别授权 = 一次 Keystore 操作（解房钥匙），
    // 其余全是软件解密。

    /**
     * 指纹门锁是否已启用（**全局**；门锁信封存在 && KEK 非永久失效）。
     *
     * 取向沿用 2026-09-12 的修正：LOADABLE 与 UNKNOWN 都给出入口，真失败留到
     * [prepareFingerprintUnlock] 那一刻如实报错 —— 否则一次瞬时 Keystore 异常
     * 就会把指纹入口整条藏掉（用户被迫重新联网登录，实测过的回归）。
     */
    fun fingerprintLockAvailable(): Flow<Boolean>

    /** PIN 门锁是否已启用（**全局**；真源 = 门锁信封存在性，取向同上）。 */
    fun pinLockAvailable(): Flow<Boolean>

    /**
     * ★ **快速解锁入口是否该给**（#243，2026-11-04 真机报障）—— 判据 = 装过**任意一把**门锁。
     *
     * ## 与 [fingerprintQuickUnlockAvailable] 的分工（两个不同的问题）
     *
     * | 问题 | 方法 |
     * |---|---|
     * | 「能不能**直接**用房间信封开」 | [fingerprintQuickUnlockAvailable]（= 在范围里） |
     * | 「**该不该把入口给用户**」 | 本方法（= 有门锁就行） |
     *
     * 用前者当后者，会让「装了门锁、但该库的房间信封还没封」的库永远看不到指纹入口 ——
     * 而那个信封**恰恰只能从那个入口补建**。用户看到的就是「该库未纳入快速解锁」
     * （`RoomOpen.NotEnrolled` 的原文），一个**没有任何出路**的死结。
     *
     * ## 为什么补建不构成越权
     *
     * 房间信封要用房钥匙封，而房钥匙只能由通过门锁的人打开；门锁是**全局**的
     * （与哪个库无关），能过门锁的人本来就是这台设备的主人。缺的只是那一下封装。
     *
     * @return Flow，`true` = 解锁页 / 自动填充应给出快速解锁入口（指纹或 PIN）。
     */
    fun quickUnlockEntryAvailable(): Flow<Boolean>

    /**
     * 该库**此刻**是否可直接用房间信封开（指纹门锁在 && 该库房间信封在）。
     *
     * ⚠️ 「能不能直接开」，**不是**「该不该给入口」—— 后者见 [quickUnlockEntryAvailable]
     * （#243 踩的正是这个坑：拿本方法当入口判据 ⇒ 未封房间的库永远没有入口）。
     */
    fun fingerprintQuickUnlockAvailable(vaultId: String): Flow<Boolean>

    // ---- 指纹门锁（Keystore KEK，auth-per-use）----

    /**
     * 开指纹门锁第一步：创建包装用 Cipher（KEK 用户认证），交给 BiometricPrompt
     * 认证后传入 [enrollFingerprintLock]。null = 设备无可用认证方式。
     */
    suspend fun prepareFingerprintEnroll(): javax.crypto.Cipher?

    /**
     * 开指纹门锁第二步（认证已过）：用授权 cipher 包裹房子钥匙 ——
     * 登记只 wrap 这一个 blob（定稿硬约束 #3，H1 结构性消失）。
     *
     * @return true = 门锁信封已落盘。false = 另一把门锁已存在但房钥匙不在内存
     *   （**先解现有门锁复得钥匙再开这把**，否则两把门锁会包不同的钥匙 ——
     *   顺序约束由 `HouseKeyStore` 守，编排层负责引导用户先走一次解锁）。
     */
    suspend fun enrollFingerprintLock(cipher: javax.crypto.Cipher): Boolean

    /**
     * 解指纹门锁第一步：读门锁信封初始化解密 Cipher（IV 来自信封）。
     * 返回的 cipher 必须立刻交给本次 BiometricPrompt；null = 门锁未启用 / KEK 失效
     * （指纹变更等）→ 回退主密码。
     */
    suspend fun prepareFingerprintUnlock(): javax.crypto.Cipher?

    /**
     * 指纹门锁「准备失败」的具体原因（2026-12-23 A3）。默认 [FingerprintUnlockFailureReason.None]
     * 以兼容拿不到原因的假实现 / 旧调用方；生产实现在 `HouseKeyStore` 里同现场判定。
     */
    suspend fun fingerprintUnlockFailureReason(): FingerprintUnlockFailureReason =
        FingerprintUnlockFailureReason.None

    /**
     * 解指纹门锁第二步（认证已过）：解出房钥匙进内存。
     *
     * 这是解锁路径上**唯一**的 Keystore 操作（定稿硬约束 #2）；此后各库走
     * [unlockVaultFromRoom] 纯软件解密 ——「rest 库现取新 cipher」（H2）结构性不存在。
     *
     * @return 永久不可解时才允许降级；暂时不可用必须保留全部信封。
     */
    suspend fun completeFingerprintUnlock(cipher: javax.crypto.Cipher): FingerprintUnlockResult

    /**
     * 关指纹门锁（删门锁信封；**全局**，定稿 §5.1：门锁开关 = 一次 wrap 的建立/删除）。
     *
     * 若删完后一把门锁都不剩，房间信封会被连带清掉 —— 否则房钥匙再无恢复途径，
     * 进程一死全部成永远解不开的孤儿信封（定稿 §5 顺序约束的推论）。
     */
    suspend fun disableFingerprintLock()

    // ---- PIN 门锁（Argon2id，全局计数）----

    /**
     * PIN 位数门槛。返回非 null 表示**应直接拒绝** —— 先验后做昂贵事：
     * 位数都不对的 PIN 没必要白跑一次 Argon2id。
     */
    fun validatePin(pin: String): PinEnrollOutcome?

    /**
     * 开 PIN 门锁：Argon2id(PIN) 包裹房子钥匙。覆盖旧信封即「修改 PIN」
     * （既有决策「修改 PIN = 关掉再开」在此自然成立）。返回值语义同 [enrollFingerprintLock]。
     */
    suspend fun enrollPinLock(pin: String): Boolean

    /**
     * 用 PIN 解门锁（全局失败计数，连续输错 [PIN_MAX_ATTEMPTS] 次熔断 ——
     * 门锁是全局的，计数也是，定稿 §6：比旧模型的每库独立 5 次更严）。
     *
     * 成功（`PinUnlockOutcome.Opened`）= 房钥匙已进内存，随后逐库 [unlockVaultFromRoom]。
     */
    suspend fun openHouseWithPin(pin: String): PinUnlockOutcome

    /** 关 PIN 门锁（删信封 + 清计数；孤儿清理逻辑同 [disableFingerprintLock]）。 */
    suspend fun disablePinLock()

    /**
     * **修改** PIN：验过 [currentPin] 之后用 [newPin] 重新包裹房钥匙。
     *
     * ## ★ 为什么是**一个**方法，而不是让调用方拆成两步
     *
     * 「改 PIN」在底层是两件有因果的事：`openWithPin(current)`（房钥匙进内存）
     * 之后才能 `enrollPinLock(new)`（重包信封）。拆成两步暴露出去，代价是
     * **每一步的中间状态都可能被漏掉或写错**：
     *
     * - 只验旧 PIN 就重包 ⇒ **任何人都能改写门锁信封**（没有门了）；
     * - 只重包不验旧 PIN ⇒ 换了个陌生人的 PIN，用户当场打不开自己的库；
     * - 验完旧 PIN、重包前被中断 ⇒ 房钥匙留在内存而信封没变，状态说不清。
     *
     * ⇒ 由本方法一次性保证「验旧的通过才重包」，调用方拿不到拆开的机会。
     *
     * ## 顺序：先校验**新** PIN 的位数，再验旧 PIN
     *
     * 位数是 O(1)，验旧 PIN 要跑 Argon2id（64MiB 级内存硬）。若顺序反过来，
     * 一个手滑打短了新 PIN 的用户会**白白消耗一次失败计数**（计数是防暴力的，
     * 不该为"新 PIN 太短"买单）。
     *
     * ## 为什么要它（#161）
     *
     * 设置页曾向用户承诺「忘记 PIN 不影响数据——用主密码解锁后在设置里重设即可」，
     * 而设置里只有「关掉」和「开启」，**重设**这件事无处可去：
     * [PinUnlockOutcome.LockedOut] 的 KDoc 也要求「UI 应引导重设 PIN」。
     * 底层能力（[PinKeyWrapper.wrap] 每次换新盐、[enrollPinLock] 覆盖即改
     * —— 见其 KDoc）早已齐备，缺的正是这一个入口。
     *
     * ⚠️ 与 [enrollPinLock] 的关系：`enrollPinLock` 在房钥匙不在内存时会失败，
     * 而本方法**先验旧 PIN**，因此走到重包时房钥匙必然已在内存 ⇒ 本方法
     * 不会退化成"需要调用方先自己把门锁打开"。
     */
    suspend fun changePinLock(
        currentPin: String,
        newPin: String,
    ): PinChangeOutcome

    // ---- 房间信封（生效范围：勾 = 该库房间信封已建，纯软件、不碰门锁）----

    /**
     * 「生效范围」登记：把备好的明文逐库**软件封装**成房间信封。
     *
     * **不收 cipher**（勾库不碰指纹，定稿 §5）：唯一前置是房钥匙在内存
     * （至少一把门锁已开）。逐库独立成败（部分成功是真实状态）；
     * **不含**备料阶段就已失败的库（那些在 `prepareForVaults` 的结果里）。
     *
     * @param prepared `LocalUnlockEnrollment.prepareForVaults` 的产物（备料仍由
     *   控制器直接注入该类调用、不经本契约 —— 维持 2026-09-16 起「备料不经
     *   repository」的函数数纪律）。
     */
    suspend fun sealRoomsForVaults(
        prepared: List<LocalUnlockPreparedEnrollment>,
    ): Map<String, LocalUnlockEnrollOutcome>

    /**
     * ★ **刚接受过认证的库**：门锁已开（房钥匙在内存）之后，补建该库的房间信封
     * （#243，2026-11-04 真机报障）。
     *
     * ## 为什么需要这个入口（它不是"锦上添花"）
     *
     * 冷启动后第一次进解锁页时，房钥匙**必然**不在内存（没有任何门锁被开过）。
     * 而用户按下的指纹，**恰恰就是**"房钥匙该进内存"的那一次认证 —— 但纳入那一步
     * 发生在**认证之前**（`autoEnrollNewVault` 见房钥匙不在 ⇒ 静默 false），
     * 于是顺序反了：
     *
     * ```
     * 主密码开库 → autoEnrollNewVault（房钥匙还没进内存 ⇒ false）
     *            → 用户按指纹 → 门锁开了、房钥匙进内存 → **但没人再来封房间了**
     * ⇒ 该库永远不在范围 ⇒ 指纹入口不渲染 ⇒ 每次都回到主密码
     * ```
     *
     * ⇒ 本方法补上"认证之后"那一次。它**不做任何认证**（对刚通过门锁的人再要一次
     * 生物识别是多余的），也不猜密码 —— KDBX 的主密码由调用方按库提供。
     *
     * ⚠️ 重复调用是幂等的（同一库重封一次，结果相同），不必在调用点做去重。
     *
     * @param vaultId 本次认证要打开的库。
     * @param masterPasswordOf KDBX 主密码来源（`null` = 没有可用密码 ⇒ 这次不纳入）。
     *   **只接受用户此刻真的输过 / 验过的值**，不得缓存、不得猜。
     *   Bitwarden 走会话密钥，传 `{ null }` 即可。
     * @return true = 本次真的建好了房间信封。
     */
    suspend fun enrollVaultAfterFingerprintUnlock(
        vaultId: String,
        masterPasswordOf: suspend (String) -> String?,
    ): Boolean

    // ⚠️ 这里曾有过 `removeVaultFromScope(vaultId)`（「取消勾选某库」=删房间信封
    //   + 范围镜像剔除），**2026-10-04 删除**：
    //   「范围勾选」向导已整段删除，范围恒等于全部库（见 `startEnrollment`），
    //   「移出范围」这个动作**已不可能由用户触发** ⇒ 留着它就是一段
    //   永远不成立的死逻辑 —— 与 QuickUnlockController 里同一件事的处理同因。
    //   库被**删除**时的房间信封清理由 `removeVault` 那条既有路径负责（不变）。

    // ---- 解锁扇出（1 次门锁 + N 次软件）----

    /**
     * 用房间信封打开一个库：软件解密取回该库凭据，按库类型开库
     * （Bitwarden 建会话 / KDBX 真开库）。
     *
     * 前置：房钥匙已在内存（先过一把门锁：指纹 [completeFingerprintUnlock]
     * 或 PIN [openHouseWithPin]）；不满足时返回 [RoomUnlockOutcome.Unavailable]。
     *
     * [RoomUnlockOutcome.StaleCredentials] = 该库主密码在别处改过（D3：门锁不动，
     * UI 引导输新密码后重包**该房间的软件信封**）。
     */
    suspend fun unlockVaultFromRoom(vaultId: String): RoomUnlockOutcome

    /**
     * 已经建好**房间信封**的库 id 集合（快速解锁的**真源**）。
     *
     * 2026-12-27「全局门锁覆盖全部库」：每库一个房间信封（房钥匙软封装该库凭据），
     * 只要至少一把门锁在，任何解锁成功的库都会被自动补封。调用方（解锁页候选库筛选等）
     * 以它为准，不再读会被写漂移的偏好镜像。
     */
    suspend fun quickUnlockEnrolledVaultIds(): Set<String>
}

/**
 * PIN 长度下限。
 *
 * 6 位是「好记」与「难猜」的平衡点。⚠️ 真正的安全**不来自**这个位数，而是
 * `SecureCredentialStore` 那层「不需用户认证但不可导出」的硬件 Keystore 密钥：
 * 破译者必须持有**这台设备**，光有落盘文件没用（详见 `PinKeyWrapper` 的 KDoc）。
 */
const val PIN_MIN_LENGTH: Int = 6

/** 连续输错上限；达到即锁定，须用主密码解锁后重设。 */
const val PIN_MAX_ATTEMPTS: Int = 5

/** [VaultRepository.enrollPinForVaults] 的逐库结果。 */
sealed interface PinEnrollOutcome {
    /** 已包裹落盘、开关已置位。 */
    data object Enrolled : PinEnrollOutcome

    /** PIN 低于 [PIN_MIN_LENGTH]。本地即可判定，故单独成一态（UI 要指着输入框说）。 */
    data class PinTooShort(val minimum: Int) : PinEnrollOutcome

    /** KDBX：主密码 / keyfile 不对 —— **校验阶段**就失败，未写任何东西。 */
    data object InvalidCredentials : PinEnrollOutcome

    /**
     * 用户**主动跳过**该库（没输主密码，或在对话框里点了「跳过」）。
     *
     * ⚠️ 与 [InvalidCredentials] 分成两态：那不是失败，是用户的选择 ——
     * 结果页要写「已跳过」而不是「密码不对」，否则用户会以为是自己打错了。
     */
    data object Skipped : PinEnrollOutcome

    /**
     * 当前没有可包裹的会话（库未解锁 / 会话已失效）。
     * ⇒ 引导用户先用主密码登录一次，而不是报「失败」让用户猜。
     */
    data object SessionUnavailable : PinEnrollOutcome

    /**
     * 会话在、房间也还没封，但**房钥匙不在内存**（顺序约束 §5）。
     *
     * ⚠️ 与 [SessionUnavailable] 分成两态：那是"会话没了"，用户重登一次即可；
     * 这里是"会话在但门锁没开成"，重登不解决问题 —— 要先把门锁（指纹 / PIN）
     * 开成、房钥匙进内存，房间才封得下去。合并成一态会让用户按错的方向去补救。
     */
    data object HouseKeyMissing : PinEnrollOutcome

    /** 库文件读不到（URI 授权失效 / 文件被删）或其它异常。 */
    data class Failed(val detail: String) : PinEnrollOutcome
}

/** [VaultRepository.completePinUnlock] / [VaultRepository.completePinUnlockKdbx] 的结果。 */
sealed interface PinUnlockOutcome {
    /** 解包成功且库可用（Bitwarden 会话已登记 / KDBX 已开库）。 */
    data object Opened : PinUnlockOutcome

    /**
     * PIN 不对。[remainingAttempts] 是**还剩几次**（UI 直接展示，不要把减法留给 UI，
     * 否则两处各算一遍必然漂移）。
     */
    data class WrongPin(val remainingAttempts: Int) : PinUnlockOutcome

    /** 连续输错达 [PIN_MAX_ATTEMPTS] ⇒ 锁定。UI 应引导走主密码并重设 PIN。 */
    data object LockedOut : PinUnlockOutcome

    /**
     * PIN 对了，但包裹的凭据打不开库（主密码已在别处改过）⇒ 引导重设。
     * **不是** PIN 错，故不计入失败次数。
     */
    data object StaleCredentials : PinUnlockOutcome

    /** 未启用 / 信封缺失或损坏 ⇒ 回退主密码解锁（**不删登记**，用户可重设自愈）。 */
    data class Unavailable(val detail: String) : PinUnlockOutcome
}

/**
 * [VaultRepository.changePinLock] 的结论：把「改 PIN」这件事的成败与原因一次性说清。
 *
 * ⚠️ **为什么不与 [PinEnrollOutcome] 复用**：那套是"逐库登记"的逐库结论（含
 * [PinEnrollOutcome.Skipped]「用户主动跳过」这种**非失败**态）——本方法**一次只改一个
 * 全局门锁**，没有"逐库"，也没有"跳过"这回事。硬塞进去只会让调用方判断时多一层
 * "这个分支在这儿出现得对吗"（同 #93「谎报状态的开关」那一族：非本场景的状态混进来，
 * 迟早被当成能走到）。
 */
sealed interface PinChangeOutcome {

    /** 旧 PIN 验证通过、新 PIN 已重新包裹落盘（计数已清零）。 */
    data object Changed : PinChangeOutcome

    /**
     * 当前 PIN 不对。[remainingAttempts] 是还剩几次（由 [PIN_MAX_ATTEMPTS] 减去本次计数），
     * UI 直接展示 —— 不要把减法留给 UI，否则两处各算一遍必然漂移（同 [PinUnlockOutcome.WrongPin]）。
     */
    data class WrongPin(val remainingAttempts: Int) : PinChangeOutcome

    /** 连续输错已达 [PIN_MAX_ATTEMPTS] ⇒ 本次改 PIN 被拒。UI 须给出路，不能只回一句"失败"。 */
    data object LockedOut : PinChangeOutcome

    /** 新 PIN 低于 [PIN_MIN_LENGTH]（先于验旧 PIN 判定，见 [changePinLock] 的顺序说明）。 */
    data class PinTooShort(val minimum: Int) : PinChangeOutcome

    /**
     * 改不了：PIN 门锁没装 / 信封损坏 / 房钥匙用不上。
     *
     * ⚠️ [detail] 是**给人看的一句话**，不是异常消息 —— 它会直接进设置页的对话框。
     * 与 [PinUnlockOutcome.Unavailable] 同理（不删登记，用户可自愈）。
     */
    data class Unavailable(val detail: String) : PinChangeOutcome
}

/**
 * [VaultRepository.unlockVaultFromRoom] 的结果：用房间信封打开一个库的统一结论。
 *
 * 形状沿用旧 `KdbxUnlockOutcome` 的三态（那套区分度已被证明必要），但**不区分
 * 库类型** —— 房子化后 Bitwarden 与 KDBX 走同一条「软件解房间信封 → 开库」路径，
 * 差别只在实现内部（建会话 vs 真开库）。
 */
sealed interface RoomUnlockOutcome {
    /** 该库已打开（Bitwarden 建好会话 / KDBX 真开库）。 */
    data object Opened : RoomUnlockOutcome

    /**
     * 房间信封解开了、但凭据开不了库（主密码在别处改过，D3）。
     * 门锁不动；UI 引导输新密码后重包**该房间的软件信封**即可自愈。
     */
    data object StaleCredentials : RoomUnlockOutcome

    /** 未纳入范围 / 房钥匙不在内存 / 信封损坏 / 库文件不可用等。 */
    data class Unavailable(val detail: String) : RoomUnlockOutcome
}

/**
 * KDBX 快解的旧结局类型（房子化前）。
 *
 * ⚠️ 房子化（2026-09-28）后快解统一走 [RoomUnlockOutcome]；本类型仍被 KDBX
 * 引擎侧的开库结论使用，快解侧不再是它的出口。
 */
sealed interface KdbxUnlockOutcome {
    /** 解封成功且**库真的打开了**（会话已登记）。 */
    data object Opened : KdbxUnlockOutcome

    /**
     * **指纹通过了，但包裹物打不开库** ⇒ 主密码很可能已被用户在别处改过。
     * UI 应提示并引导重输 → 成功后 [VaultRepository.prepareKdbxEnroll] 重新组装、
     * [VaultRepository.commitKdbxEnroll] 重包。
     */
    data object StaleCredentials : KdbxUnlockOutcome

    /** 未启用快速解锁 / 包裹物缺失 / KEK 已失效（指纹变更等）⇒ 回退主密码解锁。 */
    data class Unavailable(val detail: String) : KdbxUnlockOutcome
}

/** 解锁 / 添加库的结果分类，便于 UI 给出可执行的提示（Docs/10 §5）。 */
sealed interface UnlockResult {
    data object Success : UnlockResult

    /** 邮箱或主密码错误（401，或 OAuth invalid_grant） */
    data object InvalidCredentials : UnlockResult

    /**
     * 账号不存在：官方 Bitwarden 的 prelogin 对未注册邮箱返回 404，
     * Vaultwarden 则一律返回默认 KDF 参数（不区分账号是否存在），
     * 因此该分支只在官方端出现。
     */
    data object AccountNotFound : UnlockResult

    /**
     * 需要两步验证：密码已通过，服务端返回 two_factor_required。
     * provider 0 = Authenticator(TOTP)；1 = Email（服务端自动发码）；
     * 输入验证码后调 [VaultRepository.unlockVaultWithTwoFactor] /
     * [VaultRepository.addBitwardenVaultWithTwoFactor] 完成登录。
     */
    data class TwoFactorRequired(val providers: List<Int>) : UnlockResult

    /** 两步验证码错误或已过期。 */
    data object TwoFactorInvalid : UnlockResult

    /** 无法连接 / 超时 */
    data object Network : UnlockResult

    /** 服务端未返回受保护的账号对称密钥（自托管配置缺失等） */
    data object KeyUnavailable : UnlockResult

    /** 本地不存在该库（vaultId 无效或已删除） */
    data object VaultMissing : UnlockResult

    /** 服务端返回了不支持的 KDF 类型等未知错误 */
    data class Unknown(val detail: String?) : UnlockResult
}

/** 同步结果（映射自 data 层 SyncOutcome），供 UI 给出可执行提示而非笼统失败。 */
sealed interface VaultSyncReport {
    data class Success(val cipherCount: Int, val folderCount: Int) : VaultSyncReport

    /** 服务端无变化，跳过全量 */
    data object Skipped : VaultSyncReport

    /** 被保护机制拦截（空库保护等），需用户确认 */
    data class Blocked(val reason: String) : VaultSyncReport

    /** 可稍后重试（网络等） */
    data class Retryable(val reason: String) : VaultSyncReport

    /** 无法自动恢复（token 失效需重新登录等） */
    data class Fatal(val reason: String) : VaultSyncReport

    /** 该库类型暂不支持同步（KDBX 等后续里程碑） */
    data object Unsupported : VaultSyncReport
}

/**
 * KDBX 网盘同步的结果（映射自 data 层 `SyncOutcome`）。
 *
 * ## 为什么与 [VaultSyncReport] 分开
 *
 * Bitwarden 的同步是「服务端说了算」（revision 仲裁），KDBX 的是「条件写 + 用户拍板」。
 * 压成一个 sealed 接口会让 UI 拿到一堆永远走不到的分支，也会诱使调用方
 * 用 Bitwarden 的语义（比如"重试就能好"）去处理 KDBX 的冲突（**重试永远好不了**）。
 */
sealed interface KdbxSyncReport {

    /** 两边一致，什么都没做。 */
    data object InSync : KdbxSyncReport

    /** 本地改动已推上远端。 */
    data class Uploaded(val newVersionToken: String?) : KdbxSyncReport

    /** 远端版本已拉到本地并替换了会话。 */
    data object Downloaded : KdbxSyncReport

    /**
     * ★ 两边都改了 —— **已拒写，远端未被覆盖**，需要用户拍板（见三个 `resolveKdbx*`）。
     */
    data class Conflict(val currentRemoteVersion: String?) : KdbxSyncReport

    /**
     * 🔴 远端更新、本地未改 —— 本该拉下来，但需要重新解锁才能替换本地会话。
     *
     * 调用方应提示「远端有更新，请重新解锁以拉取」，**不要**当成已同步。
     */
    data object NeedsReload : KdbxSyncReport

    /** 该库没有配置网盘来源。 */
    data object NoCloudSource : KdbxSyncReport

    /**
     * ★ **本机内容不是远端那一版**，写回被基线拦下（#185）。
     *
     * 典型成因：远端变过而没拉，用户继续编辑并保存 —— 版本令牌那层放行了
     * （主写路径拿的是本地缓存里的旧令牌），内容那层把它拦了下来。
     *
     * ⚠️ 与 [Conflict] 分开的理由：冲突**带得出远端版本号**（用户选「用远端覆盖本地」
     * 就有东西可拉）；这里**没问过远端**，所以 UI 只能引导"先同步一次"。
     */
    data object StaleBaseline : KdbxSyncReport

    /** 同步失败（网络 / 凭据 / IO）。[reason] 可直接展示。 */
    data class Failed(val reason: String) : KdbxSyncReport
}

/**
 * 同步触发来源（编排器用；语义与 Bastion SyncTriggerReason 对齐，见 data:repository
 * 的 BitwardenSyncOrchestrator）。非 MANUAL 的自动触发默认「静默」：成功后不打断 UI，
 * 失败仍要可见。
 */
enum class SyncTrigger {
    /** 手动（按钮）：最高优先级、跳过节流 */
    MANUAL,

    /** 进入条目页 */
    PAGE_ENTER,

    /** 应用回前台 */
    APP_RESUME,

    /** WorkManager 周期后台同步 */
    PERIODIC,

    /** 失败后的自动重试 */
    RETRY,
}

/**
 * 单库同步运行时状态（Bastion VaultSyncStatus 语义子集）：UI 顶部细进度条 /
 * 库列表同步状态 / 设置页同步信息的统一数据源。
 */
data class VaultSyncStatus(
    val isRunning: Boolean = false,
    val trigger: SyncTrigger? = null,
    /** 自动触发（非 MANUAL）为静默：成功不打扰 UI，失败仍要可见。 */
    val isSilent: Boolean = false,
    val lastSuccessAt: Long? = null,
    val lastSuccessCipherCount: Int? = null,
    val lastErrorAt: Long? = null,
    val lastError: String? = null,
    val retryAttempt: Int = 0,
    val nextRetryAt: Long? = null,
)

/**
 * KDBX 添加结果（`addKdbxVault` 的返回类型）。
 *
 * 为什么不能复用 [UnlockResult]（`.ai/ISSUES.md` #94）：KDBX 库的 `id` **就是文件 URI**，
 * 重复添加同一文件会 `upsert` 覆盖同一行 ⇒ 列表零变化，而旧实现的成功分支只有
 * `popBackStack()`、**一句提示都没有** ⇒ 用户的读法是「点了一点反应都没有」
 * （既非失败也无成功）。
 *
 * ⇒ 成功必须**分二态**，让 UI 能说清发生了什么：
 * - [Added]：新库进列表；
 * - [Updated]：同文件重新添加（用户改过密码 / 想刷新）—— D5 定稿选「允许覆盖 + 成功反馈」。
 *
 * 失败路径继续用 [UnlockResult]（凭据错 / 文件读不到 / 非 KDBX…），
 * UI 侧用 `when` 分支处理两件不同的事。
 */
sealed interface KdbxAddOutcome {
    /** 新增了一个此前不在列表里的库。 */
    data object Added : KdbxAddOutcome

    /** 该文件此前已添加过：本次**覆盖**了同一行（允许覆盖 + 成功反馈，D5 定稿）。 */
    data object Updated : KdbxAddOutcome

    /** 添加失败（凭据 / 文件 / 格式等原因，见 [UnlockResult]）。 */
    data class Failed(val result: UnlockResult) : KdbxAddOutcome
}

/**
 * 一次为多个库启用快速解锁时，单个库的**认证前备料**结果。
 *
 * 「备料」= 校验凭据 + 把要包进信封的明文准备好。之所以要**分成认证前/后两段**，
 * 是因为快解的保护器 KEK 是 auth-per-use：认证之前做不了 `wrap`，只能先把料备好。
 * （与 PIN 侧的「先校验、后包裹」是同一条纪律，区别只是 PIN 不需要系统认证。）
 */
sealed interface LocalUnlockPrepareOutcome {
    /** 备料完成，等认证通过后落盘。 */
    class Ready(val prepared: LocalUnlockPreparedEnrollment) : LocalUnlockPrepareOutcome

    /** KDBX 主密码不对。UI 按「宽松」取向就地让用户重输。 */
    data object InvalidCredentials : LocalUnlockPrepareOutcome

    /**
     * 用户**主动跳过**该库（没给它输主密码）。
     *
     * ⚠️ 与 [InvalidCredentials] 分开：那不是失败，是用户的选择 —— 结果页要写
     * 「已跳过」，用户才知道是"我没配这个库"，而不是"我配错了"。
     */
    data object Skipped : LocalUnlockPrepareOutcome

    /**
     * 当前封不了、但**首次解锁成功后会永久自动纳入**（Bitwarden 库此刻锁着，
     * 会话密钥不在内存 ⇒ 没有凭据可封）。
     *
     * 与 [Failed] 分开：这不是错误，用户不需要改任何配置 —— 下次用它自己的主密码
     * 打开时（若房钥匙在内存 / 门锁已开过），`doUnlock` / 解锁成功路径会自动补封
     * 房间信封。结果页把它单列成「待首次解锁后自动纳入」，不混进失败列表。
     */
    data object Pending : LocalUnlockPrepareOutcome

    /** 库文件读不到（URI 授权失效 / 文件被移走）—— 与「密码错」必须分开报。 */
    data class SourceUnavailable(val detail: String) : LocalUnlockPrepareOutcome

    /** 其它失败（库不存在 / 类型不识别 / Bitwarden 库未解锁）。 */
    data class Failed(val detail: String) : LocalUnlockPrepareOutcome
}

/**
 * 一次为多个库启用快速解锁时，单个库的**认证后落盘**结果。
 *
 * ⚠️ 调用方必须**逐库**展示：部分成功是真实状态，不能因为有失败就整体报错，
 * 也不能只显示成功（否则用户下次解锁时才发现某个库打不开）。
 */
sealed interface LocalUnlockEnrollOutcome {
    /** 信封已落盘、开关已置位，此后指纹可开这个库。 */
    data object Enrolled : LocalUnlockEnrollOutcome

    /** 该库失败（Keystore 失效 / 会话已丢）。**只影响这一个库**。 */
    data class Failed(val detail: String) : LocalUnlockEnrollOutcome
}

/**
 * 「认证通过后要包进信封」的一份备料（域层只描述**是什么**，实现细节留给数据层）。
 *
 * 放在 domain 而不是 data：`domain` 模块**不依赖** `data`（只依赖 `core:model`），
 * 接口签名里出现 `data` 的类型会直接编译失败。这也正是它必须实现 [AutoCloseable]
 * 的原因 —— 明文用完即擦是**契约**，不能靠调用方自觉。
 */
interface LocalUnlockPreparedEnrollment : AutoCloseable {
    val vaultId: String

    /** 用于结果展示的库名。 */
    val displayName: String
}


/** 指纹门锁准备失败的原因（[VaultRepository.fingerprintUnlockFailureReason]）。 */
enum class FingerprintUnlockFailureReason {
    /** 没失败（Cipher 可备好）。 */
    None,

    /** KEK 被永久失效（指纹 / 锁屏凭据变更）→ 只能重新启用指纹解锁。 */
    Invalidated,

    /** 门锁信封不在（从未启用 / 已被降级清掉）。 */
    Missing,

    /** 其它（瞬时异常 / 未就绪），重试即可。 */
    Unavailable,
}
