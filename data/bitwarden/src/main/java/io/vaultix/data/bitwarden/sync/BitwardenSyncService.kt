/*
 * Vaultix — data:bitwarden
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * 同步编排的分阶段思路与失败分类参考 Bastion 项目（GPL-3.0，Copyright 2025
 * JoyinJoester）的 sync/BitwardenSyncOrchestrator.kt 与其同步文档；本文件按其
 * String 型 vaultId 与 Vaultix 存储层独立编写，并规避其文档中记录的事故。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.bitwarden.sync

import io.vaultix.common.logging.VaultixLog
import io.vaultix.data.bitwarden.api.BitwardenVaultApi
import io.vaultix.data.bitwarden.auth.BitwardenAuthRepository
import io.vaultix.data.bitwarden.di.BitwardenApiFactory
import io.vaultix.data.bitwarden.model.CipherDto
import io.vaultix.data.bitwarden.model.CipherRequest
import io.vaultix.data.bitwarden.model.CipherResponse
import io.vaultix.data.bitwarden.model.FolderDto
import io.vaultix.data.bitwarden.model.OrganizationDto
import io.vaultix.data.bitwarden.model.OrganizationProfileDto
import io.vaultix.data.bitwarden.model.SyncResponse
import io.vaultix.data.bitwarden.model.toStoredCipherDto
import io.vaultix.datastore.VaultixPreferences
import io.vaultix.database.dao.CipherDao
import io.vaultix.database.dao.CollectionDao
import io.vaultix.database.dao.FolderDao
import io.vaultix.database.dao.OrganizationDao
import io.vaultix.database.dao.PendingOpDao
import io.vaultix.database.dao.VaultDao
import io.vaultix.database.entity.CipherEntity
import io.vaultix.database.entity.CollectionEntity
import io.vaultix.database.entity.FolderEntity
import io.vaultix.database.entity.OrganizationEntity
import io.vaultix.database.entity.PendingOpEntity
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 同步链路的日志 tag：`adb logcat -s VaultixSync` 可单独看一次同步的全过程。
 *
 * ⚠️ 本链路只记**数量与结果类别**，不记条目 id / 明文 / 密文（见 `VaultixLog` 的铁律）。
 */
private const val TAG = "VaultixSync"

/**
 * 推送连续失败多少次后开始报警（2026-09-16 新增加）。
 *
 * ⚠️ 只用于**报警**，不用来自动淘汰 —— 见 [BitwardenSyncService.flushPending] 末尾的说明。
 */
private const val STUCK_RETRY_THRESHOLD = 10

/** 诊断日志里错误响应体的最大字符数（@suppress MagicNumber：纯日志预算）。 */
private const val MAX_ERROR_BODY_CHARS = 512

/**
 * HTTP 错误响应体的**脱敏**预览，只进诊断日志（#296）。
 *
 * 为什么需要：Vaultwarden 的业务校验错误一律 HTTP 400；422 基本只可能来自
 * Rocket 的 `Json<CipherData>` 守卫，响应体里会写明 `missing field ...` 或
 * `invalid type: ...`，那是定位请求字段差异的唯一直接证据。
 *
 * 脱敏是硬要求：错误体可能回显请求字段值（EncString 密文、token）。
 * 这里先把 `type.iv|ct|mac` 形式的 EncString 整体抹掉，再把任何连续 24 位以上的
 * base64/JWT 片段抹掉，最后限长 512 字符、压平换行。
 */
/** Retrofit 的 errorBody 只能读一次：脱敏预览缓存于此，供日志与「out of date」分类共用（Weak 键不泄漏异常对象）。 */
private val errorBodyCache = java.util.Collections.synchronizedMap(
    java.util.WeakHashMap<HttpException, String?>(),
)

internal fun safeErrorBody(error: HttpException): String? {
    if (errorBodyCache.containsKey(error)) return errorBodyCache[error]
    val computed = runCatching { error.response()?.errorBody()?.string() }.getOrNull()
        ?.replace(Regex("""\s+"""), " ")?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.replace(Regex("""\d+\.[A-Za-z0-9+/=]{8,}\|[A-Za-z0-9+/=]*\|[A-Za-z0-9+/=]{8,}"""), "<enc>")
        ?.replace(Regex("""[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}"""), "<jwt>")
        ?.replace(Regex("""[A-Za-z0-9+/_=-]{24,}"""), "<redacted>")
        ?.take(MAX_ERROR_BODY_CHARS)
    errorBodyCache[error] = computed
    return computed
}

/**
 * Vaultwarden 的基线过期拒绝走的是 `err!("The client copy of this cipher is out of date. Resync the client and try again.")`，
 * 默认 HTTP 状态码是 **400**（官方 Bitwarden Server 才是 409）——若按普通 400 弃单会把用户改动从队列里删掉。
 */
private fun HttpException.isOutOfDateBody(): Boolean {
    val text = safeErrorBody(this)?.lowercase() ?: return false
    return "out of date" in text || "lastknownrevisiondate" in text || "resync the client" in text
}

/** 解析 ISO-8601 revisionDate 为 epochMilli；失败返回 null（保守不重推）。 */
private fun parseRevisionMillis(raw: String): Long? =
    runCatching { java.time.Instant.parse(raw).toEpochMilli() }.getOrNull()

/**
 * 服务端当前 revisionDate 与本地编辑基线相差是否在 Vaultwarden 自身的 **1 秒**容差内。
 * 只有 ≤1s 才说明「不是他端在我编辑后又改了内容」，规范化时间戳字符串重推才不会盖掉别人的字段。
 */
private fun withinRevisionTolerance(serverRevision: String, localBaseline: String): Boolean {
    if (serverRevision == localBaseline) return true
    val serverMs = parseRevisionMillis(serverRevision) ?: return false
    val localMs = parseRevisionMillis(localBaseline) ?: return false
    return kotlin.math.abs(serverMs - localMs) <= REVISION_TOLERANCE_MS
}

private const val REVISION_TOLERANCE_MS = 1_000L

/** 409 / out-of-date 跨同步最多自动刷新基线重推的次数（超出后只留队等待人工/三方合并，不无限重发）。 */
private const val MAX_CONFLICT_REBASE_ATTEMPTS = 3

/**
 * 单条推送失败的诊断日志（#296）。
 *
 * 单独成函数是为了不让 `flushPending` 的圈复杂度继续涨：这里每多一个
 * `?.let` / `?:` 都是一条分支，而 detekt 对 flushPending 的阈值是 14。
 */
private fun logFlushFailure(
    op: PendingOpEntity,
    error: Throwable,
    definitive: Boolean,
    conflict: Boolean,
) {
    VaultixLog.w(TAG) {
        val httpError = error as? HttpException
        val body = httpError?.let(::safeErrorBody)?.let { " body=$it" }.orEmpty()
        "flushPending op=${op.op} id=${op.cipherId} " +
            "code=${httpError?.code()} " +
            "definitive=$definitive " +
            "conflict=$conflict" +
            body
    }
}

/**
 * 队列里各 op 类型的条数摘要（#297）。
 *
 * 只记**类型与条数**，不记 id —— `VaultixLog` 的铁律要求这条摘要能出现在别人的
 * 错误报告里而不泄露任何内容。用途是让「同步到底推了什么」在日志里一目了然。
 */
private fun List<PendingOpEntity>.countByOp(): String =
    groupBy { it.op }
        .entries
        .joinToString(" ") { (op, list) -> "$op=${list.size}" }
        .ifEmpty { "无" }

/**
 * Bitwarden 同步执行（M1）。
 *
 * 流程：推送本地待上传 → revision 预检 → 全量拉取 → 安全校验 → 落库 →
 * 清理（收敛服务端已移除的本地行，Bastion deleteNotIn 语义）。
 *
 * 触发分类/节流/失败退避/per-vault 状态流由 data:repository 的
 * BitwardenSyncOrchestrator（Bastion 编排语义移植版）统一管理，本类只负责
 * 一次执行的原子步骤。上传单条失败不中断；HTTP 4xx（408/429 除外）视为
 * 服务端目标已不存在或不可执行 → 永久弃单（防毒丸条目卡死队列）。
 */
@Singleton
class BitwardenSyncService @Inject constructor(
    private val apiFactory: BitwardenApiFactory,
    private val vaultDao: VaultDao,
    private val cipherDao: CipherDao,
    private val folderDao: FolderDao,
    private val organizationDao: OrganizationDao,
    private val collectionDao: CollectionDao,
    private val pendingOpDao: PendingOpDao,
    private val authRepository: BitwardenAuthRepository,
    private val json: Json,
    /** 存「待确认删除」的指纹（见 [VaultixPreferences.pendingPruneFingerprint]）。 */
    private val preferences: VaultixPreferences,
) {

    suspend fun sync(vaultId: String, server: String, force: Boolean = false): SyncOutcome =
        runCatching { executeSync(vaultId, server, force) }
            .getOrElse { error -> classifyError(error, server) }

    private suspend fun executeSync(vaultId: String, server: String, force: Boolean): SyncOutcome {
        // 1) 先推送本地改动：新建/修改不应被整库下载挡住（Bastion 事故结论之一）
        //
        // ⚠️ 失败**不能忽略、也不能拦路**（2026-09-16 隐患排查 ①，第一次改就踩了半边）：
        //    - 不能忽略：若推送失败而结果仍报成功/Skipped，UI 会说「刚刚同步成功」、
        //      清零 retryAttempt、不安排重试，而用户的改动还躺在队列里（漏 + 误报）；
        //    - 也不能"失败就不拉取"：那会让**一条**持久失败的条目阻塞**整个库**的同步
        //      （而队列没有重试上限，那条毒丸永远修不掉 ⇒ 库永久卡死）。
        //    ⇒ 正确做法：拉取照常进行（本地未推送的改动由 `pendingIds` 保护），
        //      但**最终结论不算成功**，如实报成可重试。
        val flushFailure = flushPending(vaultId, server).exceptionOrNull()
        if (flushFailure != null) {
            VaultixLog.w(TAG) {
                "flushPending 部分失败：${flushFailure::class.simpleName}（拉取继续，本地改动受 pendingIds 保护）"
            }
        }

        val localRevision = vaultDao.get(vaultId)?.revisionDate
        val remoteRevision = fetchRevision(server)
        val remoteMatchesLocal = remoteRevision != null &&
            remoteRevision.toString() == localRevision

        // 2) 预检：Vaultwarden 会忽略 sinceRevisionDate 增量游标，必须显式比对
        if (!force && localRevision != null && remoteMatchesLocal) {
            // ⚠️ 推送有失败时**不能**报 `Skipped`：上层把 Skipped 当成功处理
            //    （`BitwardenSyncOrchestrator` 的 Skipped 分支会记 `lastSuccessAt`、
            //    清零 `retryAttempt`、不排重试），于是"改动没上云"被显示成"刚刚同步成功"。
            if (flushFailure != null) {
                return SyncOutcome.RetryableError(
                    "本地改动未能推送（${flushFailure::class.simpleName}），稍后将重试",
                )
            }
            VaultixLog.w(TAG) {
                "sync skipped: revision 未变（$localRevision）· 队列已空 ⇒ 本次不上传任何改动"
            }
            return SyncOutcome.Skipped
        }

        val response = apiFactory.vault(server).sync()
        VaultixLog.d(TAG) { "sync pulled: cipher ${response.ciphers.size} / folder ${response.folders.size}" }

        // 3) 安全校验：防止服务端故障返回空数据而清空本地
        //    待删除集合只算一次（同一份结果供删除确认与 prune 使用）：
        //    此前两处各自 `listByVault` 完整加载密文行，大库同步白读两三遍。
        val removableCiphers = computeRemovableCipherIds(vaultId, response)
        val protection = checkProtection(vaultId, localRevision, response, removableCiphers)
        if (protection != null) {
            // ★ 阻断是**保护性事件**，必须留痕：用户报"同步没动静"时，
            //   这条能立刻分辨「被空库保护挡了」还是「网络问题」。
            VaultixLog.w(TAG) { "sync BLOCKED: $protection" }
            return protection
        }

        // 4) 落库 + 清理服务端已移除的本地行
        persistCiphers(vaultId, response.ciphers)
        persistFolders(vaultId, response.folders)
        persistOrganizations(vaultId, response)
        pruneRemovedRows(vaultId, response, removableCiphers)
        vaultDao.updateRevision(vaultId, remoteRevision?.toString() ?: localRevision)

        // 拉取本身成功；但若推送仍有失败，**不能报 Success** —— 那等于告诉用户「已同步」，
        // 而他的改动还没上云（这正是隐患排查 ① 要消灭的那句谎话）。
        if (flushFailure != null) {
            return SyncOutcome.RetryableError(
                "已拉取服务端变更，但有改动未能推送（${flushFailure::class.simpleName}），稍后将重试",
            )
        }
        VaultixLog.d(TAG) { "sync ok: cipher ${response.ciphers.size} / folder ${response.folders.size}" }
        return SyncOutcome.Success(response.ciphers.size, response.folders.size)
    }

    /**
     * 推送该库全部待上传操作（新建走轻量 `POST /ciphers`，不等整库下载）。
     *
     * - 单条失败**不中断**：条目保留在队列并累计重试次数，供下次 flush / sync 再试；
     * - 新建条目推送成功后服务端会分配新 id（请求体不含 id 字段），若与本地临时 id
     *   不一致，本地行按服务端 id 重建（密文来自请求体，服务端不会二次加密，
     *   无需额外拉取），避免下次全量同步后出现同内容双行。
     *
     * @return 全部推送成功为 Success；有失败条目时为 failure（队列中仍保留）。
     */
    suspend fun flushPending(vaultId: String, server: String): Result<Unit> {
        val ops = pendingOpDao.listByVault(vaultId)
        if (ops.isEmpty()) {
            // ★ #297（2026-11-16 真机）：队列为空**必须留痕**。
            //
            //   此前这里是静默 `return Result.success(Unit)`，于是用户日志里只剩一行
            //   `sync skipped: revision 未变` —— 无从判断"改动没进队列"还是"队列被清了"。
            //   这两种情况的修法完全不同（写路径 vs 推送路径），没有这条日志只能靠猜。
            VaultixLog.w(TAG) {
                "flushPending 队列为空（无待推送 op）⇒ 本次同步只做拉取，不会上传任何改动"
            }
            return Result.success(Unit)
        }
        VaultixLog.w(TAG) { "flushPending 开始：待推送 ${ops.size} 条（${ops.countByOp()}）" }

        val api = apiFactory.vault(server)
        var firstError: Throwable? = null
        // 409 冲突计数（#190）：单独统计，用于把「用户改动没上去」说清楚，
        // 而不是笼统地报"服务端返回 409"。
        var conflicts = 0
        // ★「临时 id → 服务端 id」的改指表（2026-10-02 审计修复）。
        //
        //   为什么必须：**离线新建一条 → 顺手改一笔 → 联网** 是最日常的一条路径，
        //   而此前它会静默丢数据 —— `ops` 是**一次性读出来**的列表，每个 op 对象里
        //   记的还是离线时那个临时 UUID；CREATE 推送成功后 `remapCreatedLocalRow`
        //   把行迁到了服务端 id，**队伍里后续那条 UPDATE 却毫不知情**，
        //   仍拿废弃的临时 id 去 `PUT /ciphers/{oldId}` ⇒ 404 ⇒ 记为自定义失败被弃单
        //   ⇒ 用户那笔编辑从此消失，界面还得意地显示"已同步"。
        //
        //   ⚠️ 只改内存里的 op 对象是不够的：下一次 `flushPending` 会从库中重读，
        //      所以 `remapCreatedLocalRow` 里还要把库中的行一并改指（见该函数）。
        val createdIdRemap = mutableMapOf<String, String>()
        for (op in ops) {
            val effective = createdIdRemap[op.cipherId]?.let { op.copy(cipherId = it) } ?: op
            val outcome = pushSingleOperation(api, op, effective, server, createdIdRemap)
            if (outcome.remainingConflict) conflicts++
            if (firstError == null) firstError = outcome.firstError
        }

        // ⚠️ 隐患 ③（2026-09-16 排查）：`retryCount` 此前**只写不读** —— 一条持续失败的
        //    条目会永远留在队列里，让 `flushPending` 永远返回 failure，用户只看到
        //    「永远有待推送」却不知卡在哪条、卡了多久。
        //
        // ⚠️ 这里**只报警、不改行为**，是刻意的：自动淘汰该 op 会连带影响本地行
        //    （op 一旦离开队列，该行就不在 `pendingIds` 里 ⇒ 会被 `pruneRemovedRows`
        //    删掉、或被服务端旧版覆盖），那比"卡住"更坏。
        //    真要淘汰，得先加 `failed` 标记位（需数据库迁移）并明确 UI 怎么呈现，另行评估。
        if (conflicts > 0) {
            VaultixLog.w(TAG) {
                "有 $conflicts 条改动在服务端存在更新版本（409），已保留在队列等待合并"
            }
        }
        val stuck = pendingOpDao.listByVault(vaultId).count { it.retryCount >= STUCK_RETRY_THRESHOLD }
        if (stuck > 0) {
            VaultixLog.w(TAG) {
                "有 $stuck 条改动连续失败 $STUCK_RETRY_THRESHOLD 次以上仍未推送成功（保留在队列，未丢弃）"
            }
        }
        logFlushSummary(vaultId, ops.size, firstError != null)
        return firstError?.let { Result.failure(it) } ?: Result.success(Unit)
    }

    private class OpPushOutcome(val remainingConflict: Boolean, val firstError: Throwable?)

    /** 单条待推送 op 的发送与成败落盘（从 `flushPending` 抽出以压低圈复杂度）。 */
    private suspend fun pushSingleOperation(
        api: BitwardenVaultApi,
        originalOp: PendingOpEntity,
        effective: PendingOpEntity,
        server: String,
        createdIdRemap: MutableMap<String, String>,
    ): OpPushOutcome {
        val response = runCatching { executeOperation(api, effective, server) }.getOrElse { error ->
            val isConflict = error.isConflictHttpFailure() || error.isOutOfDateConflictHttpFailure()
            logFlushFailure(originalOp, error, error.isDefinitiveHttpFailure(), isConflict)
            if (isConflict) {
                val remainingConflict = recordConflictFailure(api, originalOp, effective, error, server)
                // 基线规范化重推成功 ⇒ 该条已清队列，不再把最初的 409 计入失败。
                val effectiveError = if (remainingConflict) error else null
                return OpPushOutcome(remainingConflict = remainingConflict, firstError = effectiveError)
            }
            val remainingConflict = handleOperationFailure(effective, error)
            return OpPushOutcome(remainingConflict = remainingConflict, firstError = error)
        }
        if (effective.op == OP_CREATE) {
            remapCreatedLocalRow(effective, response)?.let { serverId ->
                createdIdRemap[effective.cipherId] = serverId
            }
        }
        if (effective.op == OP_UPDATE) {
            // #294：UPDATE 成功后必须把服务端新 revisionDate 写回本地行（列 + 载荷）；
            // 回写失败不影响「队列已推成功」结论，绝不重复推同一条 UPDATE。
            runCatching { advanceLocalRevision(effective.cipherId, response) }
                .onFailure { error ->
                    VaultixLog.w(TAG) {
                        "advanceLocalRevision 失败：${error::class.simpleName}（queue 已清，基线落后下次同步自愈）"
                    }
                }
        }
        pendingOpDao.remove(originalOp.localId)
        return OpPushOutcome(remainingConflict = false, firstError = null)
    }

    /**
     * 一次 `flushPending` 的收尾统计（#297）。
     *
     * 与开头的「待推送 N 条」配对，日志里就能直接算出成功/失败条数，
     * 不必再靠 422 / 409 那几行是否存在来反推。抽成独立函数是为了不抬高
     * `flushPending` 的圈复杂度（detekt 阈值 14）。
     */
    private suspend fun logFlushSummary(vaultId: String, attempted: Int, hasFailure: Boolean) {
        if (!hasFailure) {
            VaultixLog.w(TAG) { "flushPending 完成：$attempted 条全部推送成功，队列已清空" }
            return
        }
        val remaining = pendingOpDao.listByVault(vaultId).size
        VaultixLog.w(TAG) {
            "flushPending 完成：推送 ${attempted - remaining} 条成功，剩 $remaining 条留在队列"
        }
    }

    /**
     * 单条 op 推送失败后的处置（`flushPending` 的失败分支，拆出来压圈复杂度）。
     *
     * 三种处置，**判据与后果完全不对称** —— 改错任何一条都不会编译失败，只有测试抓得住
     * （见 `BitwardenSyncPendingOpFailureTest`）：
     *
     * | 情形 | 处置 | 为什么 |
     * |---|---|---|
     * | 409 冲突（#190） | 保留在队列 + 累计重试 | 服务端有更新版本，拉一次再合并就能成功；弃单 = 用户改动静默消失 |
     * | 其它 4xx（408/409/429 除外） | **弃单**，并按需处理本地行 | 再试也不会成功；留着毒丸会卡死整条队列 |
     * | 5xx / 网络 / 其它 | 保留在队列 + 累计重试 | 一次抖动不该丢用户刚写的东西 |
     *
     * 弃单时**必须立刻**处理本地行，否则会静默丢数据：队列一旦移除这条 op，紧接着的
     * 全量同步里它既不在服务端集合、也不在 `pendingIds` 中 ⇒ `pruneRemovedRows` 判定为
     * 「服务端已删除」⇒ 直接删掉本地行，用户看到的是「新建的条目凭空消失且无任何提示」。
     *   - OP_CREATE：服务端从未接受它（4xx 即拒绝），本地这行注定无法同步，立即删除并记日志，
     *     行为由「静默消失」变为「即刻、可追溯」；
     *   - 其余 op（UPDATE/DELETE 等）：本地行本身是用户数据，**不能删**，保留它会由
     *     正常全量同步按服务端版本覆盖收敛（此时服务端版本更权威）。
     *
     * @return 本次失败是否属于 409 冲突（供调用方计数并区分提示文案）。
     */
    private suspend fun handleOperationFailure(op: PendingOpEntity, error: Throwable): Boolean {
        if (error.isConflictHttpFailure() || error.isOutOfDateConflictHttpFailure()) {
            pendingOpDao.incrementRetry(op.localId)
            return true
        }
        if (error.isDefinitiveHttpFailure()) {
            if (op.op == OP_CREATE) cipherDao.deleteByIds(listOf(op.cipherId))
            pendingOpDao.remove(op.localId)
            return false
        }
        pendingOpDao.incrementRetry(op.localId)
        return false
    }

    /**
     * 冲突（409 / Vaultwarden 400 out-of-date）失败处置：
     * 先尝试一次**零覆盖风险**的基线规范化重推；不成则照旧留队 + incrementRetry，绝不弃单。
     */
    private suspend fun recordConflictFailure(
        api: BitwardenVaultApi,
        originalOp: PendingOpEntity,
        effective: PendingOpEntity,
        originalError: Throwable,
        server: String,
    ): Boolean {
        val canTryRebase = effective.op == OP_UPDATE && effective.retryCount < MAX_CONFLICT_REBASE_ATTEMPTS
        if (canTryRebase) {
            val pushed = runCatching {
                rebaseSameVersionUpdate(api, originalOp, effective, server)
            }.getOrElse { failure ->
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                false
            }
            if (pushed) return false
        }
        return handleOperationFailure(effective, originalError)
    }

    /**
     * **零覆盖风险**的基线规范化重推（参考 keyguard `CipherConflictResolution`「无 Base 绝不盲推」原则）：
     * 只拉服务端当前 revisionDate，**只有它还在本地行基线的 1 秒容差内**（即服务端并未在本地编辑后新写入内容）
     * 才把时间戳字符串换成服务端精确格式重发本地未改动字段；否则直接返回 false 留队，不覆盖远端他端修改。
     *
     * @return true = 已重推成功并移出队列；false = 未重推或失败（由调用方走保留队列路径）。
     */
    private suspend fun rebaseSameVersionUpdate(
        api: BitwardenVaultApi,
        originalOp: PendingOpEntity,
        effective: PendingOpEntity,
        server: String,
    ): Boolean {
        val serverCipher = api.cipher(effective.cipherId)
        val serverRevision = serverCipher.revisionDate.takeIf { it.isNotBlank() } ?: return false
        val localRow = cipherDao.get(effective.cipherId) ?: return false
        if (!withinRevisionTolerance(serverRevision, localRow.revisionDate)) {
            VaultixLog.w(TAG) { "409 远端确有更新版本（超出 1s 容差），不盲推覆盖，保留队列等待合并" }
            return false
        }
        val body = effective.payload
            ?.let { runCatching { json.decodeFromString<CipherRequest>(it) }.getOrNull() }
            ?: return false
        val rebased = withEncryptedFor(body.copy(lastKnownRevisionDate = serverRevision), server)
        val response = api.updateCipher(effective.cipherId, rebased)
        advanceLocalRevision(effective.cipherId, response)
        pendingOpDao.remove(originalOp.localId)
        VaultixLog.w(TAG) { "409 基线时间戳规范化后重推成功（服务端版本未超出本地基线 1s 容差）" }
        return true
    }

    /**
     * 新建条目被服务端分配新 id 后，把本地临时行迁移到服务端 id：
     * 删除临时行 → 用请求密文（已加密字段与服务端一致）重建正式行。
     *
     * ★ 同时把**队列里其余还指着临时 id 的操作**改成新 id（否则它们会 404 被弃单，
     *   详见 `flushPending` 里 `createdIdRemap` 的注释）。
     *
     * @return 实际采用的服务端 id；无需迁移时返回 null。
     */
    private suspend fun remapCreatedLocalRow(op: PendingOpEntity, response: CipherResponse?): String? {
        val serverId = response?.id?.takeIf { it.isNotBlank() } ?: return null
        if (serverId == op.cipherId) return null // 服务端保留了客户端 id（少见），无需处理
        val temp = cipherDao.get(op.cipherId) ?: return null
        val request = op.payload?.let { payload ->
            runCatching { json.decodeFromString<CipherRequest>(payload) }.getOrNull()
        } ?: return null

        // `previous` 传的是迁移前那一行：请求体承载不了的字段（creationDate 等）
        // 在 id 迁移这种"纯粹换个主键"的操作里当然要原样带过去。
        val previous = runCatching {
            json.decodeFromString<CipherDto>(temp.encryptedPayload)
        }.getOrNull()
        val dto = request.toStoredCipherDto(serverId, response.revisionDate, previous)
        cipherDao.deleteByIds(listOf(op.cipherId))
        cipherDao.upsertAll(listOf(dto.toEntity(temp.vaultId)))
        // 库里的行改指：**下一次** flushPending 直接从库重读，若这里不改，那次仍会 404。
        pendingOpDao.repointCipherId(oldId = op.cipherId, newId = serverId)
        return serverId
    }

    /**
     * UPDATE 推送成功后，把服务端回的 `revisionDate` 写回本地行（#294）。
     *
     * ## 为什么两处都要写
     *
     * - `CipherEntity.revisionDate`：列值，排查与 UI 用；
     * - `encryptedPayload` 里那份 [CipherDto] 的 `revisionDate`：**下一次编辑真正读的那个**
     *   —— `ItemRepositoryImpl.updateItem` 先 `decodeFromString<CipherDto>(encryptedPayload)`
     *   再交给 `toUpdateRequest`，它取的 `stored.revisionDate` 就是载荷里这份。
     *   只改列不改载荷 ⇒ 看起来修了，实际下一次编辑照样发过期基线。
     *
     * ## 两个"不写"的判据
     *
     * - 服务端没回 revision（空串）：**保留本地原值**。写成空会让
     *   `takeIf { it.isNotBlank() }` 把它变成"不带 lastKnownRevisionDate"，
     *   服务端于是**放弃并发检测**，多设备并发编辑静默互相覆盖 —— 比旧基线更坏。
     * - 本地行已不在（别处删了 / 从未落库）：静默跳过。这里失败不该让整条队列卡住。
     */
    private suspend fun advanceLocalRevision(cipherId: String, response: CipherResponse?) {
        val fresh = response?.revisionDate?.takeIf { it.isNotBlank() } ?: return
        val row = cipherDao.get(cipherId) ?: return
        val payload = runCatching {
            json.decodeFromString<CipherDto>(row.encryptedPayload)
        }.getOrNull()
        val updatedPayload = payload?.let { dto ->
            runCatching {
                json.encodeToString(
                    CipherDto.serializer(),
                    dto.copy(
                        revisionDate = fresh,
                        // ★ #296：这个字段只是「导入后、首次同步前」的本地展示时间。
                        //   `CipherMapper.toDomain()` 读的是 `vaultixLocalRevisionDate ?: revisionDate`，
                        //   不清掉它，详情页的「修改于」就永远停在导入那一刻 —— 用户正是拿这个
                        //   时间判断"同步成功没有"，会持续得到错误结论。
                        vaultixLocalRevisionDate = null,
                    ),
                )
            }.getOrNull()
        }
        if (row.revisionDate == fresh && updatedPayload == null) return
        cipherDao.upsertAll(
            listOf(row.copy(revisionDate = fresh, encryptedPayload = updatedPayload ?: row.encryptedPayload)),
        )
    }

    private suspend fun executeOperation(
        api: BitwardenVaultApi,
        op: PendingOpEntity,
        server: String,
    ): CipherResponse? {
        val body = op.payload?.let { json.decodeFromString<CipherRequest>(it) }
        // ★ #298（2026-11-16 真机 422）：在**发送前**统一注入 encryptedFor。
        //   放在这里而不是写路径 mapper，是为了救活存量 op —— 老队列的 payload 里
        //   没有这个字段，但只要发送前填上就能通过 Vaultwarden 1.37+ 的守卫。
        //   CREATE / UPDATE 都要（同一协议要求）；其余 op 无请求体，不受影响。
        val ready = body?.let { withEncryptedFor(it, server) }
        return when (op.op) {
            OP_CREATE -> if (ready != null) api.createCipher(ready) else null
            OP_UPDATE -> if (ready != null) api.updateCipher(op.cipherId, ready) else null
            OP_SOFT_DELETE -> {
                api.softDeleteCipher(op.cipherId)
                null
            }
            OP_DELETE -> {
                api.permanentDeleteCipher(op.cipherId)
                null
            }
            OP_RESTORE -> api.restoreCipher(op.cipherId)
            else -> null // 未知 op 类型：按成功移除（防毒丸条目卡死整条队列）
        }
    }

    /**
     * 发送前给 CREATE / UPDATE 请求体补上 `encryptedFor`（#298）。
     *
     * 值 = 当前账号 user id = access token 的 `sub` claim（与 keyguard / 官方客户端一致）。
     * 从已注入的 [authRepository] 取 token，**零网络往返、不依赖 sync 是否跑过**。
     *
     * 取不到（token 缺失 / JWT 畸形 / sub 非 UUID）时**原样返回 body 并留 WARN**：
     * 绝不为了一个元数据字段阻断用户的同步（旧版 Vaultwarden 本就忽略它，
     * 跳过注入在旧版上仍能成功；新版会 422，但那属于 token 异常，日志可诊断）。
     */
    private fun withEncryptedFor(body: CipherRequest, server: String): CipherRequest {
        val userId = userIdFromToken(server)
        if (userId == null) {
            VaultixLog.w(TAG) {
                "encryptedFor 未注入（无法从 access token 解析 user id）⇒ 旧版服务端兼容，新版可能 422"
            }
            return body
        }
        return body.copy(encryptedFor = userId)
    }

    /**
     * JWT payload 的 `sub` = user id（对齐 keyguard `VaultwardenAccounts.userId()`）。
     * 任一步失败（token 缺失 / 非三段式 / base64 畸形 / 无 sub / 非 UUID）返回 null，
     * 交由 [withEncryptedFor] 降级——绝不因元数据取值失败阻断同步。
     */
    private fun userIdFromToken(server: String): String? {
        // ⚠️ accessTokenForHost 的 key 是 **host**（`serverByHost[URL(server).host]`），
        //    这里传进来的 server 是完整 baseUrl（row.origin，如 https://pwd.example.com）。
        //    直接传 server 会查不到而返回 null —— 首次真机验收正是栽在这里（422 依旧）。
        //    与 BitwardenAuthInterceptor 用 `url.host` 取值是同一口径。
        val host = runCatching { java.net.URL(server).host }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: return null
        val token = authRepository.accessTokenForHost(host) ?: return null
        return runCatching {
            val segment = token.split('.').getOrNull(1) ?: return@runCatching null
            val payload = String(java.util.Base64.getUrlDecoder().decode(segment), Charsets.UTF_8)
            val obj = json.parseToJsonElement(payload) as? kotlinx.serialization.json.JsonObject
                ?: return@runCatching null
            (obj["sub"] as? kotlinx.serialization.json.JsonPrimitive)?.content
        }.getOrNull()?.takeIf(USER_ID_PATTERN::matches)
    }

    /** 取服务端 revision；失败返回 null（交由上层决定是否继续）。 */
    private suspend fun fetchRevision(server: String): Long? =
        runCatching { apiFactory.vault(server).revisionDate() }.getOrNull()

    private suspend fun checkProtection(
        vaultId: String,
        localRevision: String?,
        response: SyncResponse,
        removableCiphers: List<String>,
    ): SyncOutcome? {
        val isFirstSync = localRevision == null
        // 只取 COUNT(*)：原先 listByVault(...).size 会把整库密文载荷读进内存。
        val localCount = cipherDao.countAllByVault(vaultId)

        val result = EmptyVaultProtection.checkSyncAllowed(
            localCipherCount = localCount,
            serverCipherCount = response.ciphers.size,
            isFirstSync = isFirstSync,
        )
        if (result is EmptyVaultProtection.CheckResult.Blocked) {
            return SyncOutcome.Blocked(result.reason)
        }

        if (!isFirstSync && EmptyVaultProtection.hasSignificantDataLoss(localCount, response.ciphers.size)) {
            return SyncOutcome.Blocked(
                "服务端条目数（${response.ciphers.size}）远少于本地（$localCount），" +
                    "为保护数据已暂停同步，请确认后重试。",
            )
        }

        return checkDeleteConfirmation(vaultId, localCount, removableCiphers)
    }

    /**
     * 删除前确认（2026-09-16 新增）：补上 [EmptyVaultProtection.hasSignificantDataLoss]
     * 与 [pruneRemovedRows] 之间那条缝。
     *
     * ## 缝在哪
     *
     * 骤减检查比的是「服务端总数 vs 本地总数」，阈值 50%。**服务端若只返回 60%，
     * 检查放行，而那 40% 的本地行会被 prune 直接删掉**；`pendingIds` 在这里帮不上忙
     * —— 它只保护「有本地未推送改动」的条目，保护不了「已同步过、用户从未删过」的。
     *
     * ## 做法：两次一致才删
     *
     * 先算「本次要删多少」，可疑就**不删**，只把这一批的指纹存下来并阻断；
     * 下次同步若仍是**同一批**，才认为服务端确实如此、放行。
     *
     * 这能把服务端侧**表现完全相同**的两种情况分开：
     * - 用户在官方网页端真的删了 ⇒ 下次同步仍是同一批 ⇒ 放行；
     * - 服务端瞬时故障返回不完整数据 ⇒ 下次就恢复了 ⇒ 不会两次相同。
     *
     * ⚠️ 指纹**必须持久化**：只放内存的话，进程重启后会重新判为"首次发现"，
     * 用户怎么同步都删不掉那批行（卡死）。
     */
    private suspend fun checkDeleteConfirmation(
        vaultId: String,
        localCount: Int,
        removable: List<String>,
    ): SyncOutcome? {
        if (!EmptyVaultProtection.requiresDeleteConfirmation(removable.size, localCount)) {
            // 没有可疑删除 ⇒ 清掉可能残留的旧指纹，否则下次会被误判成"已确认过"。
            if (preferences.pendingPruneFingerprint(vaultId).first() != null) {
                preferences.setPendingPruneFingerprint(vaultId, null)
            }
            return null
        }
        val fingerprint = removable.sorted().hashCode()
        if (preferences.pendingPruneFingerprint(vaultId).first() == fingerprint) {
            VaultixLog.w(TAG) {
                "delete-confirm 通过：${removable.size} 条（连续两次一致，判定为真实删除）"
            }
            return null
        }
        preferences.setPendingPruneFingerprint(vaultId, fingerprint)
        VaultixLog.w(TAG) {
            "sync BLOCKED(delete-confirm): 将删除 ${removable.size} / 本地 $localCount 条，需再同步一次确认"
        }
        return SyncOutcome.Blocked(
            "本次同步将删除 ${removable.size} 条本地记录（本地共 $localCount 条）。" +
                "为排除服务器故障，已暂停删除；请再同步一次以确认。",
        )
    }

    /**
     * 本次同步**将要删除**的本地 cipher id（已排除有待推送改动的）。
     *
     * ⚠️ 抽出来是为了让 [checkDeleteConfirmation]（删除**前**判定）与
     * [pruneRemovedRows]（真正执行）用**同一份**计算 —— 两处各算一遍迟早漂移，
     * 而漂移的后果是「判定放行了一批、实际删的却是另一批」，正是要防的事。
     */
    private suspend fun computeRemovableCipherIds(
        vaultId: String,
        response: SyncResponse,
    ): List<String> {
        // 只需要 id 集合：不读 payload，也不把 pending_ops 整行读出来。
        val pendingIds = pendingOpDao.listCipherIdsByVault(vaultId).toSet()
        val serverIds = response.ciphers.map { it.id }.toSet()
        return cipherDao.listIdsByVault(vaultId)
            .filter { id -> id !in serverIds && id !in pendingIds }
    }

    /**
     * 落库服务端条目。
     *
     * ⚠️ **必须跳过仍在推送队列里的条目**（`.ai/ISSUES.md` #91）：
     * 队列里意味着这条有**尚未成功推送的本地改动**（上一轮 `flushPending` 失败留在队列）。
     * 若无条件 `upsertAll`，服务端版本会**覆盖掉本地改动** ⇒ 用户改了密码/备注，
     * 一次同步后变回旧值，且无任何提示。
     *
     * 与 [pruneRemovedRows] 的 `pendingIds` 是同一保护思路的两面：
     * 那里防「被误删」，这里防「被覆盖」。
     *
     * 代价：队列条目在推送成功前拿到的是本地版本（正确——本地才是用户最新意图）；
     * 推送成功后队列清空，下一次同步即取服务端版本收敛。
     */
    private suspend fun persistCiphers(vaultId: String, ciphers: List<CipherDto>) {
        if (ciphers.isEmpty()) return
        val pendingIds = pendingOpDao.listCipherIdsByVault(vaultId).toSet()
        val existingById = cipherDao.listByVault(vaultId).associateBy { it.id }
        val changed = ArrayList<CipherEntity>(ciphers.size)
        var unchanged = 0
        for (dto in ciphers) {
            // 队列里的条目有未推送本地改动：整行跳过，服务端版本不能覆盖它（#91）。
            if (dto.id in pendingIds) continue
            val entity = dto.toEntity(vaultId)
            val old = existingById[entity.id]
            // 全字段一致（含 encryptedPayload）⇒ 不再 upsert：避免整库重写与
            // Room Flow 无谓失效导致列表全部重新解密/重组。
            if (old == entity) {
                unchanged += 1
            } else {
                changed += entity
            }
        }
        if (changed.isNotEmpty()) cipherDao.upsertAll(changed)
        // 「跳过几条」比「落库几条」更能说明问题：跳过 > 0 意味着本地有未推送改动
        // 被 #91 的保护挡住了覆盖 —— 这正是用户改了东西又"变回去"的反面证据。
        VaultixLog.d(TAG) {
            "persist cipher: 落库 ${changed.size} 条，未变 $unchanged 条，" +
                "跳过 ${ciphers.size - changed.size - unchanged} 条（本地待推送，受 #91 保护）"
        }
    }

    /**
     * 落库组织与集合（2026-10-21，P1 组织视图）。
     *
     * ## 为什么名字与密钥分开来源
     *
     * - **名字**在顶层 `organizations` / `collections`（EncString）；
     * - **密钥**在 `profile.organizations[i].key`（被账号密钥包裹的组织密钥）。
     * 两者按 **id** 合并；任何一侧缺失都不让另一侧失效 ——
     * 名字缺了显示占位名，密钥缺了这个组织的条目名会解不出来（但不删数据）。
     *
     * ## ⚠️ 为什么"没有组织"时**不清空**
     *
     * 旧版客户端 / 部分 Vaultwarden 版本 sync 不带 `organizations` 字段。
     * 若照 folders 的做法"服务端没有 ⇒ 全删"，一次这样的响应就会把上次存下的
     * 组织密钥抹掉 ⇒ 组织条目名从此解不开，且要等下次完整 sync 才恢复。
     * ⇒ 判据：**响应里两处都是空数组才算"服务端确实没有"**，才清空本地。
     */
    private suspend fun persistOrganizations(vaultId: String, response: SyncResponse) {
        val profileKeys = response.profile?.organizations.orEmpty()
            .associateBy { it.id }
        val orgs = response.organizations
        // null = 响应里没有 collections 字段（旧服务器）；empty = 明确一个都没有。
        // 落库侧两者都不写，区别只在 prune（见 pruneRemovedRows）。
        val collections = response.collections.orEmpty()

        if (orgs.isEmpty() && collections.isEmpty() && profileKeys.isEmpty()) {
            // 整段缺失（老服务器）：**不动**本地，见上方 KDoc。
            VaultixLog.d(TAG) { "sync 响应不含组织信息（旧服务器/旧版 API），保留本地组织缓存" }
            return
        }

        // 组织行：顶层名字 + profile 密钥按 id 合并（见函数 KDoc）。
        val merged = mergeOrganizations(
            vaultId = vaultId,
            orgs = orgs,
            profileKeys = profileKeys,
            existing = organizationDao.listByVault(vaultId).associateBy { it.id },
        )
        if (merged.isNotEmpty()) organizationDao.upsertAll(merged)

        if (collections.isNotEmpty()) {
            collectionDao.upsertAll(
                collections.map { dto ->
                    CollectionEntity(
                        id = dto.id,
                        vaultId = vaultId,
                        organizationId = dto.organizationId,
                        encryptedName = dto.name,
                    )
                },
            )
        }
    }

    /**
     * 把「顶层 organizations（名字）」与「profile.organizations（密钥）」按 id 合并成行。
     *
     * 三条来源各可能缺：
     * - 顶层有、profile 没有 ⇒ 名字在、密钥沿用本地旧值（旧版本 sync 不给密钥）；
     * - profile 有、顶层没有 ⇒ 密钥在、名字沿用本地旧值（管理端未下发 name）；
     * - 两边都有 ⇒ 取新值；`status == 0`（未填）时也沿用旧值，别把已知状态抹成 0。
     *
     * 抽成独立函数：[persistOrganizations] 的圈复杂度已到 16（门禁 ≤14），
     * 合并逻辑本身是一个完整判断单元，拆出来两边都更清楚。
     */
    private fun mergeOrganizations(
        vaultId: String,
        orgs: List<OrganizationDto>,
        profileKeys: Map<String, OrganizationProfileDto>,
        existing: Map<String, OrganizationEntity>,
    ): List<OrganizationEntity> {
        val merged = LinkedHashMap<String, OrganizationEntity>()
        orgs.forEach { dto ->
            val prev = existing[dto.id]
            merged[dto.id] = OrganizationEntity(
                id = dto.id,
                vaultId = vaultId,
                encryptedName = dto.name ?: prev?.encryptedName,
                wrappedKey = profileKeys[dto.id]?.key ?: prev?.wrappedKey,
                status = dto.status.takeIf { it != 0 } ?: prev?.status ?: dto.status,
            )
        }
        profileKeys.values.forEach { prof ->
            if (prof.id in merged) return@forEach
            val prev = existing[prof.id]
            merged[prof.id] = OrganizationEntity(
                id = prof.id,
                vaultId = vaultId,
                encryptedName = prev?.encryptedName,
                wrappedKey = prof.key ?: prev?.wrappedKey,
                status = prof.status.takeIf { it != 0 } ?: prev?.status ?: prof.status,
            )
        }
        return merged.values.toList()
    }

    /**
     * 落库分组。
     *
     * ⚠️ **空列表时不能早退**（#192，2026-10-26）。
     *
     * 原写法 `if (folders.isEmpty()) return` 的后果是：当用户删掉**最后一个**分组后，
     * 服务端返回 `folders = []`，这里直接返回 ⇒ 本地那行旧分组**永远留着**。
     * 而 [pruneRemovedRows] 的分组段只在 `serverReportedOrgs` 为真时才执行 ——
     * 两处条件各挡一半，合起来就是：**删掉的分组会"复活"**，并且是永久性的
     * （下次同步依旧空列表、依旧早退）。
     *
     * 现在：空列表照常往下走（`upsertAll(emptyList())` 是 no-op），
     * 由 [pruneRemovedRows] 负责把本地多余的行收敛掉。
     */
    private suspend fun persistFolders(vaultId: String, folders: List<FolderDto>) {
        if (folders.isEmpty()) return
        folderDao.upsertAll(folders.map { dto -> dto.toEntity(vaultId) })
    }

    /**
     * 全量拉取成功后，收敛服务端已移除（永久删除 / 回收站 30 天到期清除等）的本地行：
     * - cipher：排除仍带 pending ops 的 id——离线新建/编辑尚未推送成功，服务端
     *   全量列表里没有它们是正常状态，删除会丢本地数据；
     * - folder：Vaultix 尚无本地文件夹待推送操作，直接按服务端集合收敛
     *   （Bastion deleteNotIn 同款语义）。
     */
    private suspend fun pruneRemovedRows(
        vaultId: String,
        response: SyncResponse,
        removedCiphers: List<String>,
    ) {
        if (removedCiphers.isNotEmpty()) {
            // ★ 删除本地行是**不可逆**动作，必须留痕（在此之前这里一条日志都没有）。
            //   排查「条目凭空消失」（#92）时，第一个要回答的问题就是
            //   **「到底删了几条」** —— 只记数量，不记 id。
            VaultixLog.w(TAG) {
                "prune cipher: 删除本地 ${removedCiphers.size} 条（服务端 ${response.ciphers.size} 条）"
            }
            cipherDao.deleteByIds(removedCiphers)
        }

        // 组织：只有服务端**明确给了** organizations / profile.organizations 时才收敛
        //（见 persistOrganizations 的说明——否则一次不带 organizations 的响应就会抹掉密钥缓存）。
        val serverReportedOrgs = response.organizations.isNotEmpty() ||
            !response.profile?.organizations.isNullOrEmpty()
        if (serverReportedOrgs) {
            val serverOrgIds = response.organizations.map { it.id }.toSet()
            val removedOrgs = organizationDao.listByVault(vaultId)
                .map { it.id }
                .filter { it !in serverOrgIds }
            if (removedOrgs.isNotEmpty()) {
                VaultixLog.w(TAG) { "prune organization: 删除本地 ${removedOrgs.size} 条" }
                organizationDao.deleteByIds(removedOrgs)
            }
        }

        // 集合**单独判**（2026-10-28）：null = 字段缺失，保留本地；emptyList = 明确为空。
        // 混用会让"只回组织不回集合"的旧服务器/代理清空本地集合名与归属（#192 同族）。
        response.collections?.let { reportedCollections ->
            val serverCollectionIds = reportedCollections.map { it.id }.toSet()
            val removedCollections = collectionDao.listByVault(vaultId)
                .map { it.id }
                .filter { it !in serverCollectionIds }
            if (removedCollections.isNotEmpty()) {
                VaultixLog.w(TAG) { "prune collection: 删除本地 ${removedCollections.size} 条" }
                collectionDao.deleteByIds(removedCollections)
            }
        }

        val serverFolderIds = response.folders.map { it.id }.toSet()
        val removedFolders = folderDao.listByVault(vaultId)
            .map { row -> row.id }
            .filter { id -> id !in serverFolderIds }
        if (removedFolders.isNotEmpty()) {
            // ⚠️ 保护：**服务端一个分组都没有、本地却有一堆**时先别删（#192）。
            //   正常情况（用户真在网页端删了分组）本地最多两三个，删了就删了；
            //   而"服务端返回空分组数组"还有一种成因是**服务端/代理异常**，
            //   与条目的 `EmptyVaultProtection` 是同一类风险 —— 条目的空库有保护，
            //   分组却没有任何保护，属于同一张网上漏掉的洞。
            //   判据取「本地 ≥ 阈值 且 服务端为 0」：此时只报警不删，等下一次同步确认
            //   （与 `checkDeleteConfirmation` 的"再同步一次确认"同一思路）。
            val looksLikeServerFault = serverFolderIds.isEmpty() &&
                removedFolders.size >= FOLDER_PRUNE_SUSPECT_THRESHOLD
            if (looksLikeServerFault) {
                VaultixLog.w(TAG) {
                    "prune folder BLOCKED: 服务端 0 个分组但本地有 ${removedFolders.size} 个，" +
                        "疑似服务端异常，跳过本次删除（下次同步再确认）"
                }
                return
            }
            VaultixLog.w(TAG) {
                "prune folder: 删除本地 ${removedFolders.size} 条（服务端 ${serverFolderIds.size} 条）"
            }
            folderDao.deleteByIds(removedFolders)
        }
    }

    /**
     * 服务端确定性失败（目标不存在/不可执行）；408/429/409 及 Vaultwarden 400 out-of-date 属可重试不在此列。
     * （必须先看 body 识别 Vaultwarden 的 400 out-of-date：普通 400 才是 400 弃单，漏识会静默删队列丢改动。）
     */
    private fun Throwable.isDefinitiveHttpFailure(): Boolean = this is HttpException &&
        this.code() in DEFINITIVE_HTTP_CODES && !this.isOutOfDateBody()

    /**
     * 409 Conflict（或 Vaultwarden 返回 400 的 out-of-date 正文）：服务端存在更新版本。
     * 保留在队列、不计入 `DEFINITIVE_HTTP_CODES`（#190）。
     */
    private fun Throwable.isConflictHttpFailure(): Boolean = this is HttpException &&
        this.code() == HTTP_CONFLICT

    /** 仅判断 Vaultwarden 以 HTTP 400 形式返回的「基线过期」（普通 400 仍走弃单）。 */
    private fun Throwable.isOutOfDateConflictHttpFailure(): Boolean = this is HttpException &&
        this.code() == HTTP_BAD_REQUEST && this.isOutOfDateBody()

    private fun CipherDto.toEntity(vaultId: String) = CipherEntity(
        id = id,
        vaultId = vaultId,
        type = type,
        encryptedPayload = json.encodeToString(this),
        revisionDate = revisionDate,
        deletedDate = deletedDate,
        folderId = folderId,
        favorite = favorite,
    )

    private fun FolderDto.toEntity(vaultId: String) = FolderEntity(
        id = id,
        vaultId = vaultId,
        encryptedName = name,
        revisionDate = revisionDate,
    )

    /**
     * 把异常映射成可执行的同步结果，避免上层只能笼统提示"同步失败"。
     *
     * 401 需结合最近一次刷新结果归类（对齐 Bastion：只有 400/401 拒绝 refresh
     * 才认定凭据失效；403/429/5xx/网络瞬断是 Transient，绝不误报「登录失效」）：
     * - 刷新为 [BitwardenAuthRepository.RefreshFailure.Invalid] 或未知 → 登录已失效；
     * - 刷新为 [BitwardenAuthRepository.RefreshFailure.Transient] → 可稍后重试。
     */
    private fun classifyError(error: Throwable, server: String): SyncOutcome {
        if (error is HttpException && error.code() == HTTP_UNAUTHORIZED) {
            val failure = authRepository.refreshFailureOf(server)
            return if (failure == BitwardenAuthRepository.RefreshFailure.Transient) {
                SyncOutcome.RetryableError("登录状态校验暂时失败，请稍后重试")
            } else {
                SyncOutcome.FatalError("登录已失效，请重新登录")
            }
        }
        return when (error) {
            is HttpException -> SyncOutcome.RetryableError("服务端返回 ${error.code()}")
            is IOException -> SyncOutcome.RetryableError(error.message ?: "网络不可用")
            else -> SyncOutcome.FatalError(error.message ?: "未知错误")
        }
    }

    private companion object {
        /** Bitwarden user id 是标准 UUID；防止畸形 sub 被打进请求体（#298）。 */
        val USER_ID_PATTERN =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        const val OP_CREATE = "CREATE"
        const val OP_UPDATE = "UPDATE"
        const val OP_SOFT_DELETE = "SOFT_DELETE"
        const val OP_DELETE = "DELETE"
        const val OP_RESTORE = "RESTORE"
        const val HTTP_UNAUTHORIZED = 401

        /** 409 Conflict（#190）：可重试，不得弃单。 */
        const val HTTP_CONFLICT = 409
        const val HTTP_BAD_REQUEST = 400

        /**
         * 422 Unprocessable Entity（#296）：**不得**当确定性失败弃单。
         *
         * 它是"服务端没看懂这次请求体"，而不是"目标不存在"。把它归进确定性失败
         * 会把用户刚改的内容从队列里删掉；下一次同步没有 pending op → revision 未变
         * → 直接 Skipped → 界面像同步成功，云端却什么都没有（用户 2026-11-16 实测）。
         * 留队重试至少保住数据，并让每次失败都带上响应体日志。
         */
        const val HTTP_UNPROCESSABLE_ENTITY = 422

        /**
         * 分组 prune 的"疑似服务端故障"阈值（#192）。
         *
         * 取 3 的依据：正常用户在网页端删分组是一次一个，本地"待收敛"的不会成批出现；
         * 一次要删 3 个以上而服务端**一个都没返回**，更像是响应被截断/代理出错。
         * 阈值取小了会把正常的批量清理也挡住（那会让用户反复看到"分组删不掉"），
         * 取大了就失去保护意义 —— 3 是"一次清理动作的上限"这个量级。
         */
        const val FOLDER_PRUNE_SUSPECT_THRESHOLD = 3

        // 4xx 中 401（登录失效，须重新登录后重推）/408/409/422/429（可重试）除外，
        // 其余视为确定性失败（@suppress MagicNumber：HTTP 状态码区间）
        @Suppress("MagicNumber")
        private val DEFINITIVE_HTTP_CODES =
            (400..499).filter {
                it !in setOf(401, HTTP_CONFLICT, HTTP_UNPROCESSABLE_ENTITY, 408, 429)
            }
    }
}
