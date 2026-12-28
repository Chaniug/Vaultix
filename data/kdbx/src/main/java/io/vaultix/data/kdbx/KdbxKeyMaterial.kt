/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 * ---------------------------------------------------------------------------
 * 「钥匙坯」开库与写回桥（定稿 2026-12-27：统一门锁与钥匙坯房间 §3）。
 *
 * ## 它解决什么
 *
 * 旧 KDBX 房间信封存的是主密码明文 ⇒ 每次指纹解锁都要重跑一遍文件头的 Argon2（真机慢库达 30 秒）。
 * 新信封改存 `compositeKey`（恒定根基）+ 可选 `transformedKey` 加速器：
 * - `compositeKey` 只由主密码与 keyfile 决定，与每次保存都会换的 KDF 盐种子无关；
 * - `transformedKey` = KDF(文件头 KDF 参数, compositeKey)，命中时直接交给 kotpass 跳过 Argon2。
 *
 * ## 为什么不能把 `compositeKey` 塞进 `Credentials.passphrase`
 *
 * kotpass 的 `KeyTransform.compositeKey` 会对 `passphrase.binary + key.binary` 再算一次 SHA-256。
 * 把已哈希的 `compositeKey` 当密码塞进去会被二次哈希 ⇒ 真派生出的密钥必错。
 * 而本桥接在 `KdfProvider.transformKey` 里**忽略入参 composite**，直接拿会话真 `compositeKey` 算 KDF，
 * 或在摘要匹配时直接回放 `transformedKey`。
 *
 * ## 为什么写回（encode / reopen / 往返自检）也必须走这里
 *
 * kotpass `decode` 会把 `Credentials` 存进 `KeePassDatabase`，供后续 `encode` 复用。
 * 钥匙坯会话里那个 `Credentials` 只是占位容器 ⇒ 若 `encode` 走默认 KDF 就会用占位凭据加密写坏库。
 * 所以 `KdbxOpener` / `KdbxEncoder` / `KdbxRoundTrip` 统一从会话的 [bridge] 取 provider：
 * - `decode` / `reopen` 用 [providerForDecode]（允许命中缓存跳过 KDF）；
 * - `encode` 用 [providerForEncode]（**绝不命中缓存**，对新盐真派生并记录结果），
 *   产完字节后 [commitEncoded] 用新字节的 `kdfDigest` 更新缓存 ⇒ 紧接着的往返自检直接命中。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.kdbx

import app.keemobile.kotpass.cryptography.format.KdfProvider
import app.keemobile.kotpass.database.header.KdfParameters
import io.vaultix.common.logging.VaultixLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** `transformedKey` / `compositeKey` / 摘要的固定字节长度。 */
internal const val KEY_MATERIAL_BYTES = 32

/**
 * 钥匙坯会话当前可用于更新房间信封的密钥材料快照（明文只交内存，调用方用完清零）。
 *
 * [transformedKey] 与 [kdfDigest] 可能为 null（例如构造时加速器为空且尚未开过库）。
 */
class KdbxKeyMaterialSnapshot(
    val compositeKey: ByteArray,
    val transformedKey: ByteArray?,
    val kdfDigest: ByteArray?,
) {
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}

/** 「只验不开」得到的钥匙坯材料（供上层组装 `KV2` 信封，免再跑一次 KDF）。 */
class KdbxVerifiedKeyMaterial(
    val compositeKey: ByteArray,
    val transformedKey: ByteArray?,
    val kdfDigest: ByteArray,
) {
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}

/** `unlockWithKeyMaterial` 成功结果：内容 + 最新派生加速器（供上层刷新房间信封）。 */
class KdbxKeyMaterialUnlock(
    val content: KdbxUnlockedContent,
    val transformedKey: ByteArray?,
    val kdfDigest: ByteArray?,
    val usedAccelerator: Boolean,
) {
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}

/**
 * 会话级派生密钥桥：同一钥匙坯会话的读、拉取重开、编码与自检共用它（锁库 [wipe] 清零）。
 */
internal class KdbxDerivedKeyBridge(
    compositeKey: ByteArray,
    initialTransformedKey: ByteArray?,
    initialKdfDigest: ByteArray?,
) {
    private val lock = Any()
    private var composite: ByteArray? = compositeKey.copyOf()
    private var derivedKey: ByteArray? = initialTransformedKey?.copyOf()
    private var derivedDigest: ByteArray? = initialKdfDigest?.copyOf()

    /** 最近一次 `providerForDecode` 是否命中了已有加速器（未跑 Argon2）。 */
    var lastDecodeUsedAccelerator: Boolean = false
        private set

    fun compositeCopy(): ByteArray? = synchronized(lock) { composite?.copyOf() }

    fun snapshot(): KdbxKeyMaterialSnapshot? = synchronized(lock) {
        val c = composite ?: return@synchronized null
        KdbxKeyMaterialSnapshot(
            compositeKey = c.copyOf(),
            transformedKey = derivedKey?.copyOf(),
            kdfDigest = derivedDigest?.copyOf(),
        )
    }

    fun wipe() {
        synchronized(lock) {
            composite?.fill(0)
            composite = null
            derivedKey?.fill(0)
            derivedKey = null
            derivedDigest?.fill(0)
            derivedDigest = null
        }
    }

    /** 读路径 provider：摘要匹配且加速器在 ⇒ 0 次 Argon2；否则用真 `compositeKey` 派生并记下。 */
    fun providerForDecode(fileBytes: ByteArray): KdfProvider {
        val fileDigest = KdbxTransformKeyCache.kdfDigest(fileBytes)
        lastDecodeUsedAccelerator = false
        return object : KdfProvider {
            @Suppress("UNUSED_PARAMETER")
            override fun transformKey(kdfParameters: KdfParameters, compositeKey: ByteArray): ByteArray =
                synchronized(lock) {
                    val c = composite ?: error("KDBX 钥匙坯会话已锁定清零")
                    val cached = derivedKey
                    val cachedDigest = derivedDigest
                    if (cached != null && cachedDigest != null && cachedDigest.contentEquals(fileDigest)) {
                        lastDecodeUsedAccelerator = true
                        cached.copyOf()
                    } else {
                        val fresh = deriveReal(kdfParameters, c)
                        derivedKey?.fill(0)
                        derivedDigest?.fill(0)
                        derivedKey = fresh.copyOf()
                        derivedDigest = fileDigest.copyOf()
                        lastDecodeUsedAccelerator = false
                        fresh
                    }
                }
        }
    }

    /** 写路径 provider：**恒不命中缓存**（encode 会换新盐种子），真派生结果记入 [derivedKey]。 */
    fun providerForEncode(): KdfProvider = object : KdfProvider {
        @Suppress("UNUSED_PARAMETER")
        override fun transformKey(kdfParameters: KdfParameters, compositeKey: ByteArray): ByteArray =
            synchronized(lock) {
                val c = composite ?: error("KDBX 钥匙坯会话已锁定清零")
                val fresh = deriveReal(kdfParameters, c)
                derivedKey?.fill(0)
                derivedDigest = null
                derivedKey = fresh.copyOf()
                fresh
            }
    }

    /** encode 产完字节后调用：此刻新文件头已确定，可以按新字节算出 KDF 摘要并挂上加速器。 */
    fun commitEncoded(bytes: ByteArray) {
        val digest = KdbxTransformKeyCache.kdfDigest(bytes)
        synchronized(lock) {
            derivedDigest?.fill(0)
            derivedDigest = digest
        }
    }

    private fun deriveReal(kdfParameters: KdfParameters, realCompositeKey: ByteArray): ByteArray =
        KotpassKdfBridge.deriveShared(kdfParameters, realCompositeKey)
}


/**
 * 「钥匙坯」开库与快照的公开门面（独立于 [Kdbx] object，避免后者突破 detekt `TooManyFunctions` 40）。
 *
 * 上层（`data:repository`）只通过这里完成：只验取钥匙坯、用 `compositeKey` 开库、读当前加速器/根基。
 */
object KdbxKeyMaterial {

    private const val KEY_MATERIAL_LABEL = "key-material"
    private const val TAG = "VaultixKeyMaterial"

    /** 只验不开并取回钥匙坯材料（`compositeKey` + 刚算出的加速器）；不通过或读不到返回 null。 */
    @Suppress("TooGenericExceptionCaught") // 来源异常族无法穷举；取消单列重抛
    suspend fun verify(
        source: KdbxFileSource,
        password: String,
        keyFileBytes: ByteArray? = null,
    ): KdbxVerifiedKeyMaterial? {
        val bytes = try {
            source.read()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            VaultixLog.d(TAG) { "钥匙坯只验读取源异常，按不可用返回 type=${error::class.simpleName}" }
            return null
        }
        return KdbxOpener.verifyKeyMaterial(bytes, password, keyFileBytes)
    }

    private const val LONG_NS_PER_MS = 1_000_000L
    private const val YIELD_STEP_MS = 120L
    private const val MAX_YIELD_MS = 8_000L
    private val openLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    /** 正在进行的前台开库数量（后台预开据此让路，避免与用户手动切库抢 CPU / Argon2 并发位）。 */
    private val foregroundWaiters = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * 用 `compositeKey` 开库：加速器摘要匹配跳过 Argon2；外部换盐时自动补算一次并在快照中返回。
     * 按库 `openLocks` 单飞：并发重复点击 / 后台预开与前台切库同时到达时，后者进锁直接复用已开会话。
     *
     * [isBackground] = true（后台预热）时，若前台有正在开库的请求则先短暂让路（最长 [MAX_YIELD_MS]）；
     * 前台请求结束立即继续，不空等满超时。同库场景仍由 `openLocks` 单飞直接复用前台结果。
     */
    suspend fun unlock(
        vaultId: String,
        source: KdbxFileSource,
        compositeKey: ByteArray,
        cachedTransformedKey: ByteArray? = null,
        expectedKdfDigest: ByteArray? = null,
        isBackground: Boolean = false,
    ): Result<KdbxKeyMaterialUnlock> {
        if (!isBackground) {
            foregroundWaiters.incrementAndGet()
            try {
                return unlockWithLock(vaultId, source, compositeKey, cachedTransformedKey, expectedKdfDigest)
            } finally {
                foregroundWaiters.decrementAndGet()
            }
        }
        var waitedMs = 0L
        while (foregroundWaiters.get() > 0 && waitedMs < MAX_YIELD_MS) {
            kotlinx.coroutines.delay(YIELD_STEP_MS)
            waitedMs += YIELD_STEP_MS
        }
        return unlockWithLock(vaultId, source, compositeKey, cachedTransformedKey, expectedKdfDigest)
    }

    private suspend fun unlockWithLock(
        vaultId: String,
        source: KdbxFileSource,
        compositeKey: ByteArray,
        cachedTransformedKey: ByteArray?,
        expectedKdfDigest: ByteArray?,
    ): Result<KdbxKeyMaterialUnlock> = openLocks.getOrPut(vaultId) { Mutex() }.withLock {
        val existing = KdbxSessionStore.get(vaultId)?.takeIf { it.bridge != null }
        if (existing != null) {
            VaultixLog.d(TAG) { "同库单飞：复用已开钥匙坯会话 items=${existing.content.items.size}" }
            return@withLock Result.success(existing.toUnlockResult(usedAccel = true))
        }
        openFreshWithBridge(vaultId, source, compositeKey, cachedTransformedKey, expectedKdfDigest)
    }

    @Suppress("TooGenericExceptionCaught") // 来源异常族无法穷举；取消单列重抛
    private suspend fun openFreshWithBridge(
        vaultId: String,
        source: KdbxFileSource,
        compositeKey: ByteArray,
        cachedTransformedKey: ByteArray?,
        expectedKdfDigest: ByteArray?,
    ): Result<KdbxKeyMaterialUnlock> {
        val readStartNs = System.nanoTime()
        val bytes = try {
            source.read()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return Result.failure(
                KdbxFailure(
                    KdbxOpenError.SourceUnavailable(
                        error.message?.takeIf { it.isNotBlank() } ?: "无法读取该库文件，请重新选择",
                    ),
                    error,
                ),
            )
        }
        val readMs = (System.nanoTime() - readStartNs) / LONG_NS_PER_MS
        val startNs = System.nanoTime()
        val bridge = KdbxDerivedKeyBridge(compositeKey, cachedTransformedKey, expectedKdfDigest)
        val opened = KdbxOpener.openWithBridge(bytes, bridge, label = KEY_MATERIAL_LABEL)
        val session = opened.getOrElse { error ->
            VaultixLog.d(TAG) {
                val costMs = (System.nanoTime() - startNs) / LONG_NS_PER_MS
                "钥匙坯开库失败 accelSkipped=false costMs=$costMs readMs=$readMs reason=${error::class.simpleName}"
            }
            return Result.failure(
                error as? KdbxFailure ?: KdbxFailure(KdbxOpenError.Unknown(error.message.orEmpty())),
            )
        }
        KdbxSessionStore.put(vaultId, session)
        val snap = bridge.snapshot()
        VaultixLog.d(TAG) {
            val costMs = (System.nanoTime() - startNs) / LONG_NS_PER_MS
            val accel = bridge.lastDecodeUsedAccelerator
            "钥匙坯开库成功 accelSkipped=$accel costMs=$costMs readMs=$readMs items=${session.content.items.size}"
        }
        return Result.success(session.toUnlockResult(bridge.lastDecodeUsedAccelerator, snap))
    }

    private fun KdbxSession.toUnlockResult(
        usedAccel: Boolean,
        snap: KdbxKeyMaterialSnapshot? = bridge?.snapshot(),
    ): KdbxKeyMaterialUnlock = KdbxKeyMaterialUnlock(
        content = KdbxUnlockedContent(
            items = content.items,
            folders = content.folders,
            recycleBinCount = content.recycleBinCount,
            trashItems = content.trashItems,
            credentialLabel = this@toUnlockResult.credentialLabel,
        ),
        transformedKey = snap?.transformedKey,
        kdfDigest = snap?.kdfDigest,
        usedAccelerator = usedAccel,
    )

    /** 只解析文件头算新盐加速器（不打开会话、不占 XML 明文），供闲时预热房间信封；摘要由调用方比对。 */
    @Suppress("TooGenericExceptionCaught") // 解析与派生异常族无法穷举；取消单列重抛
    suspend fun deriveFileAccelerator(bytes: ByteArray, compositeKey: ByteArray): Pair<ByteArray, ByteArray>? =
        withContext(Dispatchers.IO) {
            val params = KotpassKdfBridge.kdfParametersOf(bytes) ?: return@withContext null
            val key = try {
                KotpassKdfBridge.deriveShared(params, compositeKey)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                VaultixLog.d(TAG) { "预派生加速器异常 type=${error::class.simpleName}" }
                return@withContext null
            }
            key to KdbxTransformKeyCache.kdfDigest(bytes)
        }

    /** 计算 `.kdbx` 文件 KDF 参数块摘要（供上层不解析库内容比对信封加速器是否新鲜）。 */
    fun kdfDigestOf(bytes: ByteArray): ByteArray = KdbxTransformKeyCache.kdfDigest(bytes)

    /** 钥匙坯会话当前的加速器快照（保存后刷新房间信封用）；非钥匙坯会话或未解锁返回 null。 */
    fun snapshot(vaultId: String): KdbxKeyMaterialSnapshot? =
        KdbxSessionStore.get(vaultId)?.bridge?.snapshot()

    /** 会话当前对应的真实 `compositeKey`（普通密码会话按 credentials 计算；钥匙坯会话取桥内值）。 */
    fun compositeKeyOf(vaultId: String): ByteArray? =
        KdbxSessionStore.get(vaultId)?.let { session ->
            session.bridge?.compositeCopy() ?: KotpassKdfBridge.compositeKey(session.credentials)
        }
}
