package io.vaultix.data.repository

import io.vaultix.crypto.SymmetricCryptoKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 会话与密钥管理（Docs/10 §4、Docs/01 §5）。
 *
 * 职责：在**内存**中按库持有已解包的账号对称密钥，锁定即清零。
 * 只持有密钥与锁定状态，不接触网络 / 数据库 / UI。
 *
 * 安全约定：
 * - 密钥不进 [kotlinx.coroutines.flow.StateFlow] 对外发布（防快照拷贝）；
 *   外部只能通过 [keyOf] 短时借用，且必须保证使用期间会话不被 [lock]；
 * - [lock] / [lockAll] 幂等；重复 unlock 同一库时先清零旧密钥再覆盖；
 * - 进程死亡密钥自然消失；自动锁定（后台超时）由后续 P2 的
 *   AppLifecycleObserver 驱动 [lockAll]，本类不感知生命周期。
 */
@Singleton
class VaultSessionManager @Inject constructor(
    /**
     * KDBX 会话的可观察桥 —— 这里只用它的 [KdbxSessionFlow.isUnlocked] 判据
     * （历史兼容保留构造参数；查看锁假标记退役后不再读取）。
     */
    kdbxSessions: KdbxSessionFlow,
) {

    private val mutex = Mutex()
    private val sessions = mutableMapOf<String, SymmetricCryptoKey>()
    private val unlockedIdsState = MutableStateFlow<Set<String>>(emptySet())

    /**
     * 集合内容不变时给 [unlockedIds] 一个"重新发射"的触发源（见 [bump]）。
     *
     * ⚠️ 不能拿 `unlockedIdsState` 本身做：`StateFlow` 对 `equals` 为真的值直接丢弃，
     *    把同一个集合作成 `HashSet` 再赋回去也一样（Kotlin `Set` 的 `equals` 按内容）。
     *    ⇒ 用一个单调递增的计数器当"戳"，集合没变但戳变了，下游 `combine` 照样重算。
     */
    private val unlockedRevision = MutableStateFlow(0)

    /**
     * 已解锁库 id 集合（StateFlow 快照），供 UI 锁定徽标使用。
     *
     * ⚠️ 对外仍是一个 `Flow<Set<String>>`：`combine` 的语义不变，只是内部在
     *    [bump] 时换一个**新实例**（见该方法的说明）。
     */
    val unlockedIds: Flow<Set<String>> =
        kotlinx.coroutines.flow.combine(unlockedIdsState, unlockedRevision) { ids, _ -> ids }

    /**
     * 让 [unlockedIds] **重新发一次当前值**（集合内容不变）。
     *
     * ## 为什么需要（2026-12-23，A4：KDBX 同步/reload 后悬挂一个"已锁"判断）
     *
     * `VaultRepositoryImpl.observeUnlockedVaultIds` / `observeVaults` 用的是
     * `combine(sessions.unlockedIds, kdbxSessions.revisionFlow) { unlocked, _ -> unlocked + Kdbx.unlockedIds() }`：
     * **只有 `sessions.unlockedIds` 自己变了或者 `kdbxSessions.revisionFlow` 变了**，下游才会重算。
     *
     * KDBX 拉取（`resolveUsingRemote` / reload）只碰 `Kdbx` 的会话集合，**不碰
     * `sessions` 里那把密钥** —— 于是 `KdbxSyncRepositoryImpl` 原来只调了 `kdbxSessions.bump()`。
     * 如果某个订阅方此刻只收 `kdbxSessions.revisionFlow` 之前那一帧，
     * `unlockedIds` 一侧的旧快照（不含该 KDBX 库）就会被 `combine` 缓存下来，
     * 直到下一次无关的 Bitwarden 会话变化才刷新 —— 用户看到的是**同步成功却闪回「已锁」**。
     *
     * ⇒ 会话集合变化（哪怕是 KDBX 一侧）必须顺手把本侧流也"触发一次"。
     *
     * ⚠️ 绝不能用 `mockk` 的 relaxed 替身顶替本类：那会让这个属性恒为不动，
     *    A4 的回归用例会直接失败（见 `KdbxReloadSessionTest`）。
     */
    fun bump() {
        unlockedRevision.value = unlockedRevision.value + 1
    }

    /** 注册会话密钥。调用方保证密钥已就绪（unlock 成功解包后）。 */
    suspend fun unlock(vaultId: String, key: SymmetricCryptoKey) {
        mutex.withLock {
            // 覆盖旧会话前先清零，避免密钥材料残留在内存
            sessions.remove(vaultId)?.clear()
            sessions[vaultId] = key
            unlockedIdsState.value = sessions.keys.toSet()
        }
    }

    /** 锁定单个库：清零密钥并移除会话。幂等。 */
    suspend fun lock(vaultId: String) {
        mutex.withLock {
            sessions.remove(vaultId)?.clear()
            // 真锁即「密钥已不在内存」→ 查看锁标记失去意义（没有会话可保护）。
            // 根导航会把界面收在「已解锁但查看锁定」的分支上，用户输入主密码解锁后
            // 又被弹回解锁页（2026-09-12 规范化时的判据，见 .ai/ISSUES.md #60 第 2 步）。
            unlockedIdsState.value = sessions.keys.toSet()
        }
    }

    /** 锁定全部库（清后台、手动锁定时调用）。幂等。 */
    suspend fun lockAll() {
        mutex.withLock {
            sessions.values.forEach { it.clear() }
            sessions.clear()
            unlockedIdsState.value = emptySet()
        }
    }

    /** 同步快照判断（供非挂起场景，如导航守卫）。 */
    fun isUnlocked(vaultId: String): Boolean = vaultId in unlockedIdsState.value

    /**
     * 是否**任一**库处于已解锁状态。
     *
     * 用途（对齐 Bitwarden `CredentialProviderProcessorImpl` 的 `isVaultUnlocked` 判定）：
     * 通行密钥链路上必须能**区分**三种情形，否则会把「库锁着」误报成「条目不存在」：
     *  1. 库锁定 → 走解锁引导（`authenticationActions` / 解锁界面）；
     *  2. 库已解锁但条目/凭证不在 → 才是真正的「找不到」；
     *  3. 库已解锁且凭证可取 → 正常签名。
     *
     * 只读快照，不涉及密钥材料。
     */
    fun isAnyUnlocked(): Boolean = unlockedIdsState.value.isNotEmpty()

    /**
     * 短时借用会话密钥（解密条目 / 加密新建条目）。
     *
     * @return 未解锁返回 null——由调用方决定降级（空列表）还是报错（保存需解锁）。
     */
    suspend fun keyOf(vaultId: String): SymmetricCryptoKey? = mutex.withLock { sessions[vaultId] }
}
