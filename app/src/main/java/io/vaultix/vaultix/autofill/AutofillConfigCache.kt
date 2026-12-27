/*
 * Vaultix — app:autofill
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License version 3 of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 设计参考 Bastion `AutofillConfigCache.kt`（GPL-3.0，Copyright 2025 JoyinJoester）：
 * 服务 onCreate 冷路径一次性预加载，热路径读 @Volatile 字段零阻塞，
 * 服务 scope 内观测流持续刷新，避免每次 onFillRequest 冷起 DataStore 读取。
 * 本文件按 Vaultix 的偏好集合独立实现。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.vaultix.autofill

import io.vaultix.datastore.VaultixPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Autofill 热路径使用的偏好缓存（进程单例）。
 *
 * ## 为什么需要
 * 2026-12-25 真机取证：Firefox 冷启动首次 `onFillRequest` 耗时约 2.55s 后被系统取消
 * （`JobCancellationException`），第二次同样请求仅 54ms 就成功。冷路径里逐项
 * `prefs.*.first()` 冷起 DataStore 读取是其中一段可消除的开销。
 *
 * ## 纪律
 * - [preload] 必须在服务 scope（`Dispatchers.Default`）里调用，**严禁在主线程 `runBlocking`**；
 *   预热完成前热路径先读默认 `@Volatile` 值，预热与 [observe] 随后立即对齐；
 * - 之后由服务 scope 内的 [observe] 持续刷新，设置变更即时生效；
 * - 超时 / 失败安全降级到与 `VaultixPreferences` 一致的默认值，绝不抛异常。
 */
internal object AutofillConfigCache {

    @Volatile
    var fillAssistEnabled: Boolean = true

    @Volatile
    var autofillSavePrompt: Boolean = true

    @Volatile
    var autoCopyTotp: Boolean = true

    @Volatile
    var clipboardClearMs: Long = DEFAULT_CLIPBOARD_CLEAR_MS

    @Volatile
    var autofillBaseDomainMatch: Boolean = true

    @Volatile
    var autofillExactDomainOnly: Boolean = false

    /**
     * 冷路径一次性并行预加载（200ms 上限，与 Bastion 同值）。
     * 内部用一次 `runBlocking`（故只能在后台协程调用）；并行 `launch` 避免串行 `.first()` 累加超时。
     */
    fun preload(prefs: VaultixPreferences) {
        runCatching {
            runBlocking {
                withTimeout(PRELOAD_TIMEOUT_MS) {
                    val fillAssist = launch { fillAssistEnabled = prefs.fillAssistEnabled.first() }
                    val savePrompt = launch { autofillSavePrompt = prefs.autofillSavePrompt.first() }
                    val copyTotp = launch { autoCopyTotp = prefs.autoCopyTotp.first() }
                    val clearMs = launch { clipboardClearMs = prefs.clipboardClearMs.first() }
                    val baseDomain = launch { autofillBaseDomainMatch = prefs.autofillBaseDomainMatch.first() }
                    val exactDomain = launch { autofillExactDomainOnly = prefs.autofillExactDomainOnly.first() }
                    fillAssist.join()
                    savePrompt.join()
                    copyTotp.join()
                    clearMs.join()
                    baseDomain.join()
                    exactDomain.join()
                }
            }
        }.let { }
    }

    /** 服务 scope 内持续观测配置变更；`collect` 立即发射当前值，之后每次变更刷新。 */
    fun observe(scope: CoroutineScope, prefs: VaultixPreferences) {
        fun <T> watch(flow: Flow<T>, assign: (T) -> Unit) {
            scope.launch { flow.collect { assign(it) } }
        }
        watch(prefs.fillAssistEnabled) { fillAssistEnabled = it }
        watch(prefs.autofillSavePrompt) { autofillSavePrompt = it }
        watch(prefs.autoCopyTotp) { autoCopyTotp = it }
        watch(prefs.clipboardClearMs) { clipboardClearMs = it }
        watch(prefs.autofillBaseDomainMatch) { autofillBaseDomainMatch = it }
        watch(prefs.autofillExactDomainOnly) { autofillExactDomainOnly = it }
    }

    private const val PRELOAD_TIMEOUT_MS = 200L
    private const val DEFAULT_CLIPBOARD_CLEAR_MS = 30 * 1000L
}
