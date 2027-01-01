package io.vaultix.data.repository.kdbx

// ⚠️ `coAnswers` / `firstArg` **都不需要 import**（它们是 `MockKAnswerScope` 的成员，
//    写了 `import io.mockk.coAnswers` 反而 `Unresolved reference` —— CI 上炸过一次）。
//    参照同模块既有的 `BitwardenSyncOrchestratorTest`：它也用 `coAnswers`，同样没有 import。
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.VaultEntity
import io.vaultix.model.KdbxCloudSyncStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * `KdbxAutoUploader` 的调度纪律（施工单 S1 + S6 的验收项）。
 *
 * ## 为什么这几条值得单测
 *
 * "保存后自动上传"听起来是一行 `launch { sync() }`，但它有四个**看不见**
 * 却会咬人的性质：该不该触发（本地库不该）、会不会交叠（同一库要串行）、
 * 失败后会不会无限空转（只允许有限次后台重试）、以及不同库会不会被同一把锁堵住。
 * 这四条在真机上都要"碰巧遇到"才看得出来（离线 / 手快连点两下 / 改完立刻再改），
 * 单测把它们钉死在这里。
 *
 * ## ⚠️ 弱断言与反证（本项目付过代价的纪律）
 *
 * 「本地库不触发」与「同一库串行」都是**断言"没发生"** ——
 * 它们可能因为"整条路径根本没跑"而通过（mock 配错了、参数没匹配上，
 * 于是 `sync` 一次都没被调用，断言照样绿）。
 * ⇒ 每一条都配了它的**反证**：
 * - 「本地库不触发」的反证 = `网盘库_保存后确实触发了上传`（同一套装置下必须调到 1 次）；
 * - 「同一库串行」的反证 = `不同库_互不阻塞`（同一套装置必须观测到并发 = 2）。
 * 少了反证，这两条断言在装置失效时会**静默变绿**。
 */
class KdbxAutoUploaderTest {

    @Test
    fun `网盘库_保存后确实触发了上传`() = runTest {
        // 上传成功后状态回到 IN_SYNC（真实编排器就是这么记的）⇒ 只跑一轮就收敛。
        val status = statusOf(KdbxCloudSyncStatus.PENDING_UPLOAD)
        val dao = daoFor(CLOUD_ORIGIN, status)
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            // 11-07：drain 会问缓存脏标记；测试里没有真实缓存 ⇒ 恒 false。
            coEvery { hasCachedLocalEdits(any()) } returns false
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            coEvery { sync(VAULT_ID, true) } coAnswers {
                status.set(KdbxCloudSyncStatus.IN_SYNC.name)
                KdbxSyncResult.Uploaded("v2")
            }
        }

        KdbxAutoUploader(dao, coordinator).enqueue(VAULT_ID).join()

        coVerify(exactly = 1) { coordinator.sync(VAULT_ID, true) }
    }

    @Test
    fun `本地SAF库_不触发上传`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.PENDING_UPLOAD)
        val dao = daoFor(SAF_ORIGIN, status)
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            // 11-07：drain 会问缓存脏标记；测试里没有真实缓存 ⇒ 恒 false。
            coEvery { hasCachedLocalEdits(any()) } returns false
            every { hasCloudSource(SAF_ORIGIN) } returns false
            coEvery { sync(any(), any()) } returns KdbxSyncResult.Uploaded("v2")
        }

        KdbxAutoUploader(dao, coordinator).enqueue(VAULT_ID).join()

        // 「本地没有云端」⇒ 一次都不该调（调了就是给一个不存在远端的库假装同步）。
        coVerify(exactly = 0) { coordinator.sync(any(), any()) }
        // 顺带证明状态没被自动上传动过：本地库不该出现「待上传」这种状态迁移。
        assertEquals(KdbxCloudSyncStatus.PENDING_UPLOAD.name, status.get())
    }

    /**
     * ★ 2026-11-08 真机：一次 72s 超时后状态停在 FAILED，而 `enqueue` 只在
     * `persist` 里调用 ⇒ 用户必须再编辑一次或手动点同步才能把改动推上去。
     * 现在失败后由上传器自己后台退避重试，但**有上限**：持续离线时
     * 1 + [MAX_RETRIES_IN_TEST] 次后收工，不无限空转。
     */
    @Test
    fun `上传失败_后台有限重试后收工`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.PENDING_UPLOAD)
        val dao = daoFor(CLOUD_ORIGIN, status)
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            // 11-07：drain 会问缓存脏标记；测试里没有真实缓存 ⇒ 恒 false。
            coEvery { hasCachedLocalEdits(any()) } returns false
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            coEvery { sync(VAULT_ID, true) } returns KdbxSyncResult.Failed("离线")
        }
        val uploader = KdbxAutoUploader(dao, coordinator)

        // ⚠️ 直接调 drain 并传零延迟：enqueue 用的是应用级 Dispatchers.IO，
        //    runTest 的虚拟时间管不到它，真实退避会让这条用例跑 31 秒。
        uploader.drain(VAULT_ID, noDelayRetries())

        coVerify(exactly = 1 + MAX_RETRIES_IN_TEST) { coordinator.sync(VAULT_ID, true) }
    }

    /** 偶发网络失败（真机 20:23 那次）应当自己重试到成功，不用用户手动点同步。 */
    @Test
    fun `偶发上传失败_后台重试后自动成功`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.PENDING_UPLOAD)
        val dao = daoFor(CLOUD_ORIGIN, status)
        val attempts = AtomicInteger(0)
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            coEvery { hasCachedLocalEdits(any()) } returns false
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            coEvery { sync(VAULT_ID, true) } coAnswers {
                if (attempts.incrementAndGet() < SUCCESS_ON_ATTEMPT) {
                    KdbxSyncResult.Failed("超时")
                } else {
                    status.set(KdbxCloudSyncStatus.IN_SYNC.name)
                    KdbxSyncResult.Uploaded("v2")
                }
            }
        }

        KdbxAutoUploader(dao, coordinator).drain(VAULT_ID, noDelayRetries())

        assertEquals("失败两次后第三次应成功收敛", SUCCESS_ON_ATTEMPT, attempts.get())
        assertEquals(KdbxCloudSyncStatus.IN_SYNC.name, status.get())
    }

    @Test
    fun `同一库_两次上传串行`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.PENDING_UPLOAD)
        val dao = daoFor(CLOUD_ORIGIN, status)
        val running = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            // 11-07：drain 会问缓存脏标记；测试里没有真实缓存 ⇒ 恒 false。
            coEvery { hasCachedLocalEdits(any()) } returns false
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            // ⚠️ 刻意**不改状态**：让它跑满 MAX_ROUNDS，制造最长的交叠窗口。
            coEvery { sync(VAULT_ID, true) } coAnswers {
                val now = running.incrementAndGet()
                maxConcurrent.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                delay(SYNC_DURATION_MS)
                running.decrementAndGet()
                KdbxSyncResult.Uploaded("v")
            }
        }
        val uploader = KdbxAutoUploader(dao, coordinator)

        val a = launch { uploader.drain(VAULT_ID) }
        val b = launch { uploader.drain(VAULT_ID) }
        a.join()
        b.join()

        // 同一个库 ⇒ 任何时刻最多只有一次上传在飞（否则第二次会拿着过期令牌条件写）。
        assertEquals(1, maxConcurrent.get())
    }

    /**
     * 「同一库串行」的**反证**：证明上面那套装置**能观测到并发**。
     *
     * ⚠️ 少了这条，`同一库_两次上传串行` 的 `maxConcurrent == 1` 可能只是
     * "装置压根没制造出交叠"（比如 mock 的 delay 没生效、两次 drain 事实上顺序执行）。
     * 不同库**不受同一把锁约束** ⇒ 这里必须看到 2，否则说明装置本身是坏的。
     */
    @Test
    fun `不同库_互不阻塞`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.PENDING_UPLOAD)
        // ⚠️ stub 必须**显式带 receiver**（`dao.get(...)`），不能写成裸的 `get(...)`：
        //    `coEvery { }` 块的 receiver 是 `MockKMatcherScope`，它自己有个 `get`
        //    （返回 `DynamicCall`，用于动态调用）⇒ 裸写会被它**遮蔽**，
        //    报 `expected 'MockKMatcherScope.DynamicCall', actual 'VaultEntity'`（CI 上炸过）。
        //    既有测试（如 `BitwardenSyncOrchestratorTest`）一律写 `vaultRepository.syncVault(…)`
        //    也是同一个原因。
        // 两个库的 origin 相同、而 `id` 不参与上传器的任何判定（锁用调用方传的 vaultId，
        // 云端判断只看 row.origin）⇒ 这里不必按入参分发行，也就不必用 `firstArg()`。
        val dao = mockk<VaultDao>()
        coEvery { dao.get(any()) } coAnswers { row(CLOUD_ORIGIN, status.get(), OTHER_ID) }
        val running = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            // 11-07：drain 会问缓存脏标记；测试里没有真实缓存 ⇒ 恒 false。
            coEvery { hasCachedLocalEdits(any()) } returns false
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            coEvery { sync(any(), true) } coAnswers {
                val now = running.incrementAndGet()
                maxConcurrent.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                delay(SYNC_DURATION_MS)
                running.decrementAndGet()
                KdbxSyncResult.Uploaded("v")
            }
        }
        val uploader = KdbxAutoUploader(dao, coordinator)

        val a = launch { uploader.drain(VAULT_ID) }
        val b = launch { uploader.drain(OTHER_ID) }
        a.join()
        b.join()

        assertEquals(2, maxConcurrent.get())
    }

    // ---- 装置 ----

    /**
     * 「上传成功后状态被无条件写成 `IN_SYNC`」在**上传字节已含全部改动**时是**安全的**。
     *
     * ## 这条用例存在的意义是**把那句"安全"钉成可回归的事实**
     *
     * 排查时一度怀疑这里会丢改动（状态被 `markStatus(IN_SYNC)` 无条件覆盖，
     * 而 `persist` 的 `markLocalEdited` 在 drain 排队期间就发生了）。逐层核过之后
     * 结论是**不丢**，原因是结构性的：
     *
     * ```
     * persist → Kdbx.mutate 改的是 session.database（内存会话）
     *            ↓
     * autoUploader.enqueue → drain → saveVia → 序列化的是 session.database
     * ```
     *
     * ⇒ 上传字节 = **上传那一刻的整个会话**，天然包含期间的所有编辑。
     * 状态被写成 `IN_SYNC` 只是个标签，不承担"哪些改动传上去了"的信息。
     *
     * ## 真正会丢改动的是另一件事（已在 `KdbxMutationTest` 修掉）
     *
     * 两笔**并发**编辑互相覆盖（`get → 改 → put` 不原子）⇒ 其中一笔根本进不了会话，
     * 也就进不了上传。那才是丢数据的入口。
     *
     * ⇒ 本用例保证"上传已含改动时不要多跑一轮"（多跑一轮就是拿同样内容再传一次，
     *   白烧流量与电量），避免为了"保险"去加一轮无谓上传。
     */
    @Test
    fun `上传期间又改了一笔_该改动已被本次上传带走时收敛为已同步且不空转`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.PENDING_UPLOAD)
        val dao = daoFor(CLOUD_ORIGIN, status)
        val uploads = AtomicInteger(0)
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            // 11-07：drain 会问缓存脏标记；测试里没有真实缓存 ⇒ 恒 false。
            coEvery { hasCachedLocalEdits(any()) } returns false
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            coEvery { sync(VAULT_ID, true) } coAnswers {
                uploads.incrementAndGet()
                // 模拟"用户在上传刚开始时又改了一笔"：persist 会把状态打回 PENDING_UPLOAD。
                status.set(KdbxCloudSyncStatus.PENDING_UPLOAD.name)
                delay(SYNC_DURATION_MS)
                // saveVia 序列化的是内存会话（已含那笔改动）⇒ 编排器记 IN_SYNC。
                status.set(KdbxCloudSyncStatus.IN_SYNC.name)
                KdbxSyncResult.Uploaded("v2")
            }
        }

        KdbxAutoUploader(dao, coordinator).drain(VAULT_ID)

        // 已收敛 ⇒ 只跑一轮（否则会拿同样的内容再传一次）。
        assertEquals("上传已含那笔改动时不该再跑一轮", 1, uploads.get())
        assertEquals(KdbxCloudSyncStatus.IN_SYNC.name, status.get())
    }

    /** 会变的 `syncStatus`（模拟编排器写回状态）。 */
    /**
     * ★★ #286（2026-11-12）：**断网 / 进程被杀后冷启动，改动必须被补传**。
     *
     * `enqueue` 只在 `persist`（保存那一刻）调用；上传失败重试到上限或进程被杀后，
     * 没有人再排第二次队 ⇒ 改动以 `pendingLocalEdits` 一直躺在磁盘缓存里，
     * 本地看得到、云端永远是旧内容。真机表现就是「同步过程中返回了 / 断网了，
     * 相当于没同步」。
     *
     * ⚠️ DB 状态特意摆成 `FAILED`（`hasPendingUpload = false`）—— 模拟上传失败后
     *    的真实状态。只有缓存脏标记能证明「还有活要干」。
     */
    @Test
    fun `冷启动补传_状态失败但缓存脏_仍会重新排队上传`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.FAILED)
        val dao = mockk<VaultDao>()
        every { dao.observeAll() } returns flowOf(listOf(row(CLOUD_ORIGIN, status.get(), VAULT_ID)))
        coEvery { dao.get(VAULT_ID) } coAnswers { row(CLOUD_ORIGIN, status.get(), VAULT_ID) }
        val dirty = AtomicReference(true)
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            coEvery { hasCachedLocalEdits(VAULT_ID) } coAnswers { dirty.get() }
            coEvery { sync(VAULT_ID, true) } coAnswers {
                dirty.set(false)
                status.set(KdbxCloudSyncStatus.IN_SYNC.name)
                KdbxSyncResult.Uploaded("v2")
            }
        }

        // ⚠️ 显式注入会话判据：生产默认读 Kdbx.isUnlocked（进程里没有真实会话），
        //    不注入会让这条用例被"锁态过滤"安静地跳过，变成假绿。
        KdbxAutoUploader(dao, coordinator).resumePendingUploadsNow(sessionReady = { true })

        coVerify(exactly = 1) { coordinator.sync(VAULT_ID, true) }
    }

    /**
     * ★★ #286：**冷启动库还锁着时绝不发起同步**。
     *
     * 上传字节由 `Kdbx.saveVia` 从内存会话现编码，锁态下必然 `NotUnlocked` 失败；
     * 不加过滤地扫全表 ⇒ 每个脏库写一条假 `FAILED` + 退避重试 3 次，全是空转，
     * 而改动仍躺在脏缓存里。这类"补传等于没传"必须被单测钉死。
     *
     * ⚠️ 与上一条共用同一套装置（那条观测到 1 次），所以这里的 `exactly = 0`
     *    是「会话判据真的生效」，不是「装置压根没跑」的假绿。
     */
    @Test
    fun `冷启动补传_库仍锁着时不空转也不写失败状态`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.FAILED)
        val dao = mockk<VaultDao>()
        every { dao.observeAll() } returns flowOf(listOf(row(CLOUD_ORIGIN, status.get(), VAULT_ID)))
        coEvery { dao.get(VAULT_ID) } coAnswers { row(CLOUD_ORIGIN, status.get(), VAULT_ID) }
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            coEvery { hasCachedLocalEdits(VAULT_ID) } returns true
            coEvery { sync(any(), any()) } returns KdbxSyncResult.Failed("离线")
        }

        KdbxAutoUploader(dao, coordinator).resumePendingUploadsNow(sessionReady = { false })

        // 一次网络同步都不该发：改动由刷新闸门保住，等解锁事件来补传。
        coVerify(exactly = 0) { coordinator.sync(any(), any()) }
        assertEquals("锁态补传不许把状态洗成 FAILED", KdbxCloudSyncStatus.FAILED.name, status.get())
    }

    /** 只取"从无到有"的会话：普通编辑（集合不变）不该重扫全表。 */
    @Test
    fun `解锁观察器只补传新解锁的库`() {
        val before = setOf("vault-a")
        // 一次普通编辑：已解锁集合不变 ⇒ 差集为空。
        assertEquals(emptySet<String>(), newlyUnlockedIds(before, setOf("vault-a")))
        // 新解锁一个库 ⇒ 只补它一个。
        assertEquals(setOf("vault-b"), newlyUnlockedIds(before, before + "vault-b"))
        // 锁库再解锁会重新进差集 —— 那正是要补传的时刻。
        assertEquals(setOf("vault-a"), newlyUnlockedIds(emptySet(), setOf("vault-a")))
    }

    /**
     * **反证**：补传扫描不是「无条件给每个库发一次同步」。干净库必须由 `hasWork`
     * 直接收工，否则每次冷启动都会平白多一轮网络往返。
     *
     * 与上一条共用同一套装置（上一条必须观测到 1 次），所以这里的 `exactly = 0`
     * 不是「装置压根没跑」造成的假绿。
     */
    @Test
    fun `冷启动补传_干净库不产生网络同步`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.IN_SYNC)
        val dao = mockk<VaultDao>()
        every { dao.observeAll() } returns flowOf(listOf(row(CLOUD_ORIGIN, status.get(), VAULT_ID)))
        coEvery { dao.get(VAULT_ID) } coAnswers { row(CLOUD_ORIGIN, status.get(), VAULT_ID) }
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            coEvery { hasCachedLocalEdits(any()) } returns false
            coEvery { sync(any(), any()) } returns KdbxSyncResult.InSync
        }

        KdbxAutoUploader(dao, coordinator).resumePendingUploadsNow(sessionReady = { true })

        coVerify(exactly = 0) { coordinator.sync(any(), any()) }
    }

    private fun statusOf(initial: KdbxCloudSyncStatus): AtomicReference<String?> =
        AtomicReference(initial.name)

    private fun daoFor(origin: String, status: AtomicReference<String?>): VaultDao {
        val dao = mockk<VaultDao>()
        // ⚠️ 同上：`dao.get(...)` 的 receiver 不能省（省了会被 `MockKMatcherScope.get` 遮蔽）。
        // ⚠️ `coAnswers` 而不是 `returns`：`row` 要读 `status` 的**实时值**，
        //    否则"状态被上传消费掉"这件事测不出来（那样会跑满 MAX_ROUNDS）。
        coEvery { dao.get(VAULT_ID) } coAnswers { row(origin, status.get(), VAULT_ID) }
        return dao
    }

    /**
     * ★ 11-07 真机事故：状态被并发同步洗成 IN_SYNC，但缓存仍带脏标记
     * ⇒ 旧实现 while 条件为假、整轮上传不跑，用户的改动永远推不上云端。
     * 本例把 DB 状态设为 IN_SYNC、只让脏标记为真，必须仍触发一次上传。
     */
    @Test
    fun `状态被洗成已同步但缓存仍脏_仍要触发上传`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.IN_SYNC)
        val dao = daoFor(CLOUD_ORIGIN, status)
        // 生产里 write() 上传成功会清掉缓存脏标记 ⇒ mock 也要在首轮后变 false，
        // 否则恒 true 会跑满 MAX_ROUNDS，测的就不是"该不该起步"了。
        val dirty = AtomicReference(true)
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            coEvery { hasCachedLocalEdits(VAULT_ID) } coAnswers { dirty.get() }
            coEvery { sync(VAULT_ID, true) } coAnswers {
                dirty.set(false)
                KdbxSyncResult.Uploaded("v2")
            }
        }

        KdbxAutoUploader(dao, coordinator).enqueue(VAULT_ID).join()

        coVerify(exactly = 1) { coordinator.sync(VAULT_ID, true) }
    }

    /**
     * 2027-01-01（F4 补丁回归）：`forgetVault` 不能把**正在用**的串行锁清掉。
     *
     * 场景：上传途中移除库 → 立刻重加同一文件（id 相同）。若 `forgetVault` 直接
     * `locks.remove(vaultId)`，新 drain 会 `getOrPut` 造出第二把 Mutex ⇒ 旧代次
     * 与新代次两次上传并发（叠加 F6 串台）。
     */
    @Test
    fun `移除库时在途上传仍持有串行锁_重加后不得并发`() = runTest {
        val status = statusOf(KdbxCloudSyncStatus.PENDING_UPLOAD)
        val dao = daoFor(CLOUD_ORIGIN, status)
        val running = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val coordinator = mockk<KdbxCloudSyncCoordinator> {
            coEvery { hasCachedLocalEdits(any()) } returns false
            every { hasCloudSource(CLOUD_ORIGIN) } returns true
            coEvery { sync(VAULT_ID, true) } coAnswers {
                val now = running.incrementAndGet()
                maxConcurrent.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                delay(SYNC_DURATION_MS)
                running.decrementAndGet()
                status.set(KdbxCloudSyncStatus.IN_SYNC.name)
                KdbxSyncResult.Uploaded("v")
            }
        }
        val uploader = KdbxAutoUploader(dao, coordinator)

        val first = launch { uploader.drain(VAULT_ID) }
        runCurrent() // first 已进入 sync（持锁并卡在 delay）
        uploader.forgetVault(VAULT_ID) // 上传途中移除库
        val second = launch { uploader.drain(VAULT_ID) } // 立刻重加同一库
        first.join()
        second.join()

        assertEquals("在途上传持有的锁不能被 forgetVault 清掉", 1, maxConcurrent.get())
    }

    private fun row(origin: String, status: String?, id: String): VaultEntity = VaultEntity(
        id = id,
        kind = "KDBX",
        displayName = "库 $id",
        origin = origin,
        createdAt = 0L,
        syncStatus = status,
    )

    private companion object {
        const val VAULT_ID = "vault-1"
        const val OTHER_ID = "vault-2"
        const val CLOUD_ORIGIN = "onedrive:acc:/vault.kdbx"
        const val SAF_ORIGIN = "content://com.android.providers.downloads.documents/document/1"
        const val SYNC_DURATION_MS = 50L

        /** 与生产 `MAX_RETRIES` 对齐：1 次首试 + 3 次后台重试。 */
        const val MAX_RETRIES_IN_TEST = 3
        const val SUCCESS_ON_ATTEMPT = 3
        const val ZERO_DELAY_MS = 0L

        /** 测试里把退避压成 0，避免 enqueue 的应用级 IO scope 真的等 31 秒。 */
        fun noDelayRetries(): LongArray = longArrayOf(
            ZERO_DELAY_MS,
            ZERO_DELAY_MS,
            ZERO_DELAY_MS,
        )
    }
}
