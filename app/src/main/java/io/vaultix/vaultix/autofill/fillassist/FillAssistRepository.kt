/*
 * Vaultix — app:autofill · fillassist
 * Copyright (C) 2026 Vaultix contributors
 *
 * 「填充辅助」规则表的获取与缓存。机制对齐 Bitwarden `FillAssistManagerImpl`
 * （GPL-3.0，© Bitwarden Inc.）：拉 manifest → 比对 `cid` 决定是否需要新文件 →
 * 拉 forms → 落盘；刷新间隔 6 小时（与浏览器端一致）。
 *
 * 与上游的差异：上游把规则 URL 放在服务端 config（`environment.fillAssistRules`），
 * 并受 feature flag + 设置开关双重门控。Vaultix 的服务器配置链路尚未打通，
 * 故这里**直接使用同一份公开地址**（Bitwarden 官方 release 资产），
 * 保证后续规则更新能自动吃到；门控简化为设置开关控制。
 */
package io.vaultix.vaultix.autofill.fillassist

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Properties
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 规则表的拉取与本地缓存（线程安全：内存快照 + 互斥刷新）。
 *
 * ## 铁律（2026-12-27 对齐 Bitwarden `FillAssistManagerImpl` 定稿）
 * Bitwarden 只在 `init` 的后台订阅里 `ioScope.launch { sync() }` 异步刷新，**填充热路径从不调刷新、
 * 更从不等网络**。本类同样遵守：
 * - 填充路径只读内存 [snapshot]（或首次经 [warmUp] / [currentRules] 在后台线程从本地恢复）；
 * - [refreshIfStaleAsync] 是**非阻塞发射**：立刻返回，后台过期才拉 GitHub，绝不卡住 `FillResponse`；
 * - 网络设明确短超时；**失败也记录尝试时间戳并退避**，防止 GitHub 抽风时每次填充都重试联网；
 * - 时间戳元数据独立存极小的 `Properties` 文件，检查新鲜度不再反序列化 31KB 的 `forms` 大文本。
 */
@Singleton
class FillAssistRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(HTTP_CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
        .readTimeout(HTTP_READ_TIMEOUT_SEC, TimeUnit.SECONDS)
        .callTimeout(HTTP_CALL_TIMEOUT_SEC, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val refreshMutex = Mutex()
    private val cacheFile: File get() = File(context.filesDir, CACHE_FILE_NAME)
    private val metaFile: File get() = File(context.filesDir, META_FILE_NAME)

    /** 单测替换点（默认 null 走 OkHttp 网络）。声明在类体而非构造函数参数，避免影响 Hilt 绑定。 */
    internal var httpGetOverride: ((String) -> String?)? = null

    /** 单测时钟替换点，默认系统时钟。 */
    internal var nowMs: () -> Long = { System.currentTimeMillis() }

    @Volatile
    private var snapshot: FillAssistRules? = null

    @Volatile
    private var metaLoaded = false
    private val metaLock = Any()

    @Volatile
    private var cachedFetchedAtMs = 0L

    @Volatile
    private var lastAttemptAtMs = 0L

    /**
     * 当前可用规则（内存快照优先；首次调用时从磁盘恢复）。
     * 读不到（从未拉过 / 解析失败）返回 [FillAssistRules.EMPTY]，行为等同没有填充辅助。
     * 首次磁盘读取请在后台线程（如 [warmUp]）执行。
     */
    fun currentRules(): FillAssistRules {
        snapshot?.let { return it }
        return synchronized(this) {
            snapshot ?: loadRulesFromDisk().also { snapshot = it }
        }
    }

    /** 在后台线程预热内存快照，避免 `onFillRequest` 首次读取时读盘 + 解析 31KB 规则。 */
    suspend fun warmUp() {
        withContext(Dispatchers.Default) { currentRules() }
    }

    /**
     * 非阻塞触发后台刷新（对齐 Bitwarden `FillAssistManagerImpl.syncIfNecessary` 的 `ioScope.launch`）。
     * 立刻返回，绝不阻塞当前填充请求；重复触发由时间戳门控与 `refreshMutex` 收敛。
     */
    fun refreshIfStaleAsync(scope: CoroutineScope) {
        scope.launch {
            runCatching { refreshIfStale() }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    /**
     * 距上次成功刷新超过 [UPDATE_INTERVAL_MS] 且距上次尝试超过 [RETRY_BACKOFF_MS] 才真正联网；
     * 并发调用只跑一次（抢不到锁立即返回）。返回 true 表示缓存新鲜或本次刷新成功。
     */
    suspend fun refreshIfStale(): Boolean {
        ensureMetaLoaded()
        return withContext(Dispatchers.IO) {
            val now = nowMs()
            when {
                !shouldRefresh(now) -> isFresh(now)
                !refreshMutex.tryLock() -> false
                else -> try {
                    runAttemptLocked()
                } finally {
                    refreshMutex.unlock()
                }
            }
        }
    }

    private fun shouldRefresh(now: Long): Boolean =
        now - cachedFetchedAtMs >= UPDATE_INTERVAL_MS && now - lastAttemptAtMs >= RETRY_BACKOFF_MS

    private fun isFresh(now: Long): Boolean = now - cachedFetchedAtMs < UPDATE_INTERVAL_MS

    /** 调用方必须已持有 [refreshMutex]。 */
    private fun runAttemptLocked(): Boolean {
        ensureMetaLoaded()
        val now = nowMs()
        if (!shouldRefresh(now)) return isFresh(now)
        lastAttemptAtMs = now
        persistMeta()
        val ok = refresh(readCache())
        if (ok) {
            cachedFetchedAtMs = nowMs()
            persistMeta()
        }
        return ok
    }

    private fun ensureMetaLoaded() {
        if (metaLoaded) return
        synchronized(metaLock) {
            if (!metaLoaded) {
                val props = Properties()
                if (metaFile.isFile) {
                    runCatching { metaFile.inputStream().use { props.load(it) } }.let { }
                }
                // 兼容升级前只有 fill-assist-cache.json 里带 fetchedAtMillis 的情况。
                cachedFetchedAtMs = props.getProperty(KEY_FETCHED_AT)?.toLongOrNull()
                    ?: readCache().fetchedAtMillis
                lastAttemptAtMs = props.getProperty(KEY_LAST_ATTEMPT)?.toLongOrNull() ?: 0L
                metaLoaded = true
            }
        }
    }

    private fun persistMeta() {
        val props = Properties().apply {
            setProperty(KEY_FETCHED_AT, cachedFetchedAtMs.toString())
            setProperty(KEY_LAST_ATTEMPT, lastAttemptAtMs.toString())
        }
        runCatching {
            metaFile.outputStream().use { props.store(it, null) }
        }.let { }
    }

    private fun loadRulesFromDisk(): FillAssistRules = readCache().forms
        .takeIf { it.isNotEmpty() }
        ?.let(FillAssistJsonParser::parseForms)
        ?: FillAssistRules.EMPTY

    private fun refresh(cache: FillAssistCacheFile): Boolean {
        val manifestRaw = httpGet("$BASE_URL/$MANIFEST_FILE") ?: return false
        val manifest = FillAssistJsonParser.parseManifest(manifestRaw) ?: return false
        // cid 未变 → 只更新刷新时间戳，省掉一次 25KB 下载。
        if (manifest.cid.isNotEmpty() && manifest.cid == cache.cid) {
            writeCache(cache.copy(fetchedAtMillis = nowMs()))
            return true
        }
        val formsRaw = httpGet("$BASE_URL/${manifest.filename}") ?: return false
        val rules = FillAssistJsonParser.parseForms(formsRaw) ?: return false
        writeCache(
            FillAssistCacheFile(
                fetchedAtMillis = nowMs(),
                cid = manifest.cid,
                forms = formsRaw,
            ),
        )
        snapshot = rules
        return true
    }

    private fun httpGet(url: String): String? {
        val overrideFn = httpGetOverride
        return if (overrideFn != null) overrideFn.invoke(url) else httpGetNetwork(url)
    }

    private fun httpGetNetwork(url: String): String? = runCatching {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.isSuccessful) response.body.string() else null
        }
    }.getOrNull()

    private fun readCache(): FillAssistCacheFile {
        val file = cacheFile
        if (!file.isFile) return FillAssistCacheFile()
        return runCatching { json.decodeFromString(FillAssistCacheFile.serializer(), file.readText()) }
            .getOrElse { FillAssistCacheFile() }
    }

    private fun writeCache(value: FillAssistCacheFile) {
        runCatching {
            val encoded = json.encodeToString(FillAssistCacheFile.serializer(), value)
            val tmp = File(context.filesDir, "$CACHE_FILE_NAME.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(encoded)
                tmp.delete()
            }
        }.let { }
    }

    private companion object {
        /** 与上游一致的公开规则地址（Bitwarden 官方 release 资产）。 */
        const val BASE_URL = "https://github.com/bitwarden/map-the-web/releases/latest/download"

        const val MANIFEST_FILE = "manifest.json"
        const val CACHE_FILE_NAME = "fill-assist-cache.json"
        const val META_FILE_NAME = "fill-assist-meta.properties"
        const val KEY_FETCHED_AT = "fetchedAt"
        const val KEY_LAST_ATTEMPT = "lastAttempt"

        /** 刷新间隔：6 小时（对齐上游与浏览器端实现）。 */
        const val UPDATE_INTERVAL_MS = 6L * 60L * 60L * 1000L

        /** 刷新失败后的退避窗口（同样持久化）：15 分钟内失败不再重试，防止每次填充都连 GitHub。 */
        const val RETRY_BACKOFF_MS = 15L * 60L * 1000L

        const val HTTP_CONNECT_TIMEOUT_SEC = 3L
        const val HTTP_READ_TIMEOUT_SEC = 3L
        const val HTTP_CALL_TIMEOUT_SEC = 5L
    }
}

/** 磁盘缓存形态：原始 forms 文本 + `cid` + 上次刷新时间（原始文本便于离线重解析）。 */
@Serializable
private data class FillAssistCacheFile(
    val fetchedAtMillis: Long = 0L,
    val cid: String = "",
    val forms: String = "",
)
