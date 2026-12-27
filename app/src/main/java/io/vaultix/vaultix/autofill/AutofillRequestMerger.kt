/*
 * Vaultix — app:autofill
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.autofill

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/**
 * 自动填充「共享计算、独立交付」合并器。
 *
 * ## 治什么（2026-12-27 真机实证：QQ 登录页连发 8～10 笔 fillRequest，0 笔弹出）
 * - 旧实现一见新 `onFillRequest` 就 `activeJob?.cancel()`：焦点抖动时一笔请求还没算完就被下一笔
 *   掐死（全是 `JobCancellationException`）；且旧回调的 `CancellationSignal` 取消也会杀掉计算本身。
 * - 本类把**计算任务**放在独立的应用/服务作用域 `Deferred` 中：
 *   同 key 在途请求共享同一个 `Deferred`；每笔调用的外层交付协程被取消时**只会停止它自己的 `await()`，
 *   不会取消共享计算**。最后一个未被系统取消的交付协程必然拿到完整结果交付。
 * - 完成结果短暂缓存 [resultTtlMs] 毫秒：连发同构请求刚交完结果又来的重复请求直接复用，不重算。
 */
class AutofillRequestMerger<T>(
    private val resultTtlMs: Long,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private class CacheEntry<T>(val key: String, val value: T, val atMs: Long)

    private val lock = Any()
    private val inFlight = HashMap<String, Deferred<T>>()
    private var cache: CacheEntry<T>? = null

    suspend fun result(scope: CoroutineScope, key: String, compute: suspend () -> T): T =
        obtain(scope, key, compute).await()

    private fun obtain(scope: CoroutineScope, key: String, compute: suspend () -> T): Deferred<T> = synchronized(lock) {
        val c = cache
        if (c != null && c.key == key && nowMs() - c.atMs <= resultTtlMs) {
            return CompletableDeferred(c.value)
        }
        inFlight[key]?.takeIf { !it.isCompleted }?.let { return it }

        val deferred = scope.async {
            val value = compute()
            synchronized(lock) { cache = CacheEntry(key, value, nowMs()) }
            value
        }
        inFlight[key] = deferred
        deferred.invokeOnCompletion {
            synchronized(lock) {
                if (inFlight[key] === deferred) inFlight.remove(key)
            }
        }
        deferred
    }

    /** 供测试或特定场景判断当前是否有在途任务。 */
    val activeInFlightCount: Int get() = synchronized(lock) { inFlight.count { !it.value.isCompleted } }
}
