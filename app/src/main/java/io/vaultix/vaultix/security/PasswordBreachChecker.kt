/*
 * Vaultix — app:security
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix.security

import java.security.MessageDigest
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * **泄露密码检测**（HaveIBeenPwned Pwned Passwords API 的 **k-anonymity** 模型，与 Bitwarden
 * 官方「暴露密码」完全同一机制）。
 *
 * ## 隐私模型（为什么「只发哈希前 5 位」不泄露密码）
 *
 * 1. 本机对密码算 `SHA-1`（40 个十六进制字符）；
 * 2. 只把**前 5 位前缀**发给 `GET /range/{prefix}`（约 104 万个桶之一，桶内通常有数百~数千个不同密码的哈希后缀）；
 * 3. 服务端返回这一桶里所有匹配哈希的**后缀与出现次数**，**客户端在本机**把完整 40 位哈希去比对；
 * 4. 服务端**看不到完整哈希、更看不到密码原文**，也无法分辨你到底匹配没匹配。
 *
 * 同时带 `Add-Padding: true`（官方推荐的响应填充头，防止按响应体长度做流量侧信道分析）。
 *
 * ## 必须遵守的本机纪律
 *
 * - **只能由用户显式点击触发**（[io.vaultix.vaultix.ui.security.VaultSecurityViewModel] 只在按钮回调里调）；
 * - **只查去重后的密码**（同一密码 5 个条目用，只发 1 次请求）；
 * - 返回值以 **SHA-1 十六进制字符串为 key**（不往外回传密码明文），不落盘、不打日志；
 * - 串行 + 间隔节流（默认 [DEFAULT_INTERVAL_MS]），尊重公共 API 的速率限制（遇到 429 立即中止报告，不硬刷）；
 * - 可取消：协程取消时立刻停止剩余查询（`ensureActive`）。
 *
 * 注：`SHA-1` 在此**仅作为 HIBP API 规定的匿名索引标识符**，不用于签名、完整性校验、密钥派生或密码存储。
 */
@Singleton
class PasswordBreachChecker @Inject constructor() {

    private var http: OkHttpClient = defaultHttpClient()
    private var baseUrl: String = DEFAULT_BASE_URL
    private var intervalMs: Long = DEFAULT_INTERVAL_MS

    /** 测试专用构造器：注入自定义 OkHttpClient（mock）与地址、关闭节流间隔。 */
    internal constructor(
        http: OkHttpClient,
        baseUrl: String,
        intervalMs: Long,
    ) : this() {
        this.http = http
        this.baseUrl = baseUrl
        this.intervalMs = intervalMs
    }

    /**
     * 批量匿名查询一组（已去重）密码。
     *
     * @param passwords 非空密码集合；空串会被忽略。
     * @param onProgress 每查完一个回调 `(已完成数, 总数)`（主线程安全，由调用方切线程更新 UI）。
     * @return 映射 `大写 SHA-1 完整哈希 → 泄露出现次数`（只含次数 > 0 的命中项）。
     * @throws PasswordBreachException 网络失败或 HTTP 非 200（如 429 限流）时抛出。
     */
    suspend fun checkPasswords(
        passwords: Collection<String>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Map<String, Int> = withContext(Dispatchers.IO) {
        val targets = passwords.filter { it.isNotEmpty() }.distinct()
        val hits = HashMap<String, Int>()
        targets.forEachIndexed { index, password ->
            currentCoroutineContext().ensureActive()
            val hash = sha1HexUpper(password)
            val prefix = hash.substring(0, HASH_PREFIX_LEN)
            val count = parseCompromiseCount(fetchBucket(prefix), hash)
            if (count > 0) hits[hash] = count
            onProgress(index + 1, targets.size)
            if (index < targets.lastIndex && intervalMs > 0L) {
                delay(intervalMs)
            }
        }
        hits
    }

    private fun fetchBucket(prefix: String): String {
        val request = Request.Builder()
            .url("$baseUrl/range/$prefix")
            .header("User-Agent", USER_AGENT)
            .header("Add-Padding", "true")
            .get()
            .build()
        return try {
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw PasswordBreachException(resp.code)
                resp.body.string()
            }
        } catch (ioError: IOException) {
            // 只捕 IO 异常：协程取消（CancellationException）不在这里吞，往上抛由循环顶部 ensureActive 传导。
            throw PasswordBreachException(httpCode = -1, cause = ioError)
        }
    }

    companion object {
        internal const val DEFAULT_BASE_URL = "https://api.pwnedpasswords.com"
        internal const val HASH_PREFIX_LEN = 5
        internal const val HASH_HEX_LEN = 40
        internal const val DEFAULT_INTERVAL_MS = 250L
        internal const val HTTP_TIMEOUT_SECONDS = 15L
        private const val USER_AGENT = "Vaultix-Android-PasswordHealth"
        private const val HEX_DIGITS = "0123456789ABCDEF"
        private const val BYTE_MASK = 0xFF
        private const val LOW_NIBBLE_MASK = 0x0F
        private const val HEX_NIBBLE_BITS = 4

        private fun defaultHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()

        /** 计算密码 UTF-8 字节的 SHA-1（40 位大写 hex），临时字节数组用完清零。 */
        internal fun sha1HexUpper(password: String): String {
            val bytes = password.toByteArray(Charsets.UTF_8)
            return try {
                val digest = MessageDigest.getInstance("SHA-1").digest(bytes)
                buildString(HASH_HEX_LEN) {
                    digest.forEach { byte ->
                        val v = byte.toInt() and BYTE_MASK
                        append(HEX_DIGITS[v shr HEX_NIBBLE_BITS])
                        append(HEX_DIGITS[v and LOW_NIBBLE_MASK])
                    }
                }
            } finally {
                bytes.fill(0)
            }
        }

        /**
         * 从 `SUFFIX:COUNT` 每行一条的响应中解析给定完整哈希（40 位大写 hex）的出现次数；无命中返回 0。
         * 比较忽略大小写（服务端大写，但不同镜像/测试桩可能小写）。
         */
        internal fun parseCompromiseCount(body: String, fullHashUpper: String): Int {
            if (body.isBlank()) return 0
            val expectedSuffix = fullHashUpper.substring(HASH_PREFIX_LEN).uppercase(Locale.US)
            body.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty()) return@forEach
                val colon = line.lastIndexOf(':')
                if (colon <= 0) return@forEach
                val suffix = line.substring(0, colon).trim().uppercase(Locale.US)
                if (suffix == expectedSuffix) {
                    return line.substring(colon + 1).trim().toIntOrNull() ?: 0
                }
            }
            return 0
        }
    }
}

/** 泄露查询失败（携带 HTTP 状态码；`-1` 代表网络/IO 异常）。 */
class PasswordBreachException(
    val httpCode: Int,
    cause: Throwable? = null,
) : Exception("Pwned Passwords query failed: http=$httpCode", cause)
