/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.data.repository

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 按库常驻的热读列表流注册表（R2-1）：负责**共享热流的生命周期**，不碰任何库数据本身。
 *
 * ## 解决什么问题（旧 `sharedItemFlows` map 的两个连接块缺陷）
 * 旧实现把每条库流 `.shareIn(进程级 scope, Eagerly, replay=1)` 放进 `ConcurrentHashMap` 后永不摘除：
 * 1. 库被移除 / 退出后，它的内层流与协程订阅链仍然常驻进程，map 项永不释放；
 * 2. 为每个库新建独立流，若流工厂内部订阅同一张表就会重复挂订阅。
 *
 * 本类把生命周期收在独立对象里：
 * - 每个缓存项用**独立的子 `Job`**（父 Job 为 [parentScope] 的 Job）运行热流；
 * - 一个对账协程监听外部传入的 [liveIds]（存活库 id 集合），**只摘除「上次还在、这次消失」的库**，
 *   取消其 Job 并从缓存移除；从未在上次快照里出现过的新建项绝不被误杀（消除冷启动时序竞态）。
 * - 对仍存活的库保持 `Eagerly` 热流策略（由调用方在 `flowFactory` 内决定），自动填充无 UI 订阅时照样秒读缓存。
 */
internal class SharedItemFlowCache<T>(
    private val parentScope: CoroutineScope,
    liveIds: Flow<Set<String>>,
    private val flowFactory: (vaultId: String, entryScope: CoroutineScope) -> SharedFlow<T>,
) {
    private class Entry<T>(
        val job: Job,
        val flow: SharedFlow<T>,
    )

    private val lock = Any()
    private val entries = mutableMapOf<String, Entry<T>>()

    init {
        parentScope.launch {
            var previousIds: Set<String>? = null
            liveIds.distinctUntilChanged().collect { currentIds ->
                synchronized(lock) {
                    val cachedIds = entries.keys.toSet()
                    val stale = staleIds(previousIds, currentIds, cachedIds)
                    stale.forEach { id ->
                        entries.remove(id)?.job?.cancel()
                    }
                }
                previousIds = currentIds
            }
        }
    }

    /** 取某库的共享热流：没有则创建（受锁保护，并发首调只建一份）。 */
    fun observe(vaultId: String): Flow<T> = synchronized(lock) {
        entries[vaultId]?.flow ?: createLocked(vaultId)
    }

    private fun createLocked(vaultId: String): Flow<T> {
        val parentJob = parentScope.coroutineContext[Job]
        val job = SupervisorJob(parentJob)
        val entryScope = CoroutineScope(parentScope.coroutineContext + job)
        val flow = flowFactory(vaultId, entryScope)
        entries[vaultId] = Entry(job = job, flow = flow)
        return flow
    }

    companion object {
        /**
         * 纯对账判据（单测直接验证）：
         * - 首份快照（`previousIds == null`）不摘任何项（避免把首快照发出前已创建的未列出库误杀）；
         * - 只摘「上次存在、这次消失、且当前有缓存」的 id；从未在上次出现的缓存项（新建竞态窗口）不动。
         */
        internal fun staleIds(
            previousIds: Set<String>?,
            currentIds: Set<String>,
            cachedIds: Set<String>,
        ): Set<String> {
            if (previousIds == null) return emptySet()
            return (previousIds - currentIds).intersect(cachedIds)
        }
    }
}
