package io.vaultix.vaultix.security

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HIBP k-anonymity 泄露检测（mock OkHttp 不触网）：
 * 只发 5 位哈希前缀、带 User-Agent 与 Add-Padding、结果按完整 40 位后缀匹配、去重与 HTTP 错误收敛。
 */
class PasswordBreachCheckerTest {

    @Test
    fun `SHA1 摘要与后缀解析支持大小写与未命中`() {
        val hash = PasswordBreachChecker.sha1HexUpper("password")
        assertEquals("5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8", hash)
        val suffix = hash.substring(5).lowercase()
        val body = "ABCDEF0123456789ABCDEF0123456789ABCDE:3\r\n" +
            "$suffix:987654\r\n\nINVALID_LINE\n"
        assertEquals(987654, PasswordBreachChecker.parseCompromiseCount(body, hash))
        assertEquals(0, PasswordBreachChecker.parseCompromiseCount("", hash))
    }

    @Test
    fun `网络请求只发送五位前缀并带匿名填充头且密码去重`() = runBlocking {
        val fullHash = PasswordBreachChecker.sha1HexUpper("password")
        val prefix = fullHash.substring(0, 5)
        val suffix = fullHash.substring(5)
        val bodyText = "$suffix:4242\r\n"

        val client = mockk<OkHttpClient>()
        val call = mockk<Call>()
        val requestSlot = slot<Request>()
        every { client.newCall(capture(requestSlot)) } returns call
        every { call.execute() } answers { fakeResponse(requestSlot.captured, 200, bodyText) }

        val checker = PasswordBreachChecker(client, "https://hibp.test", 0L)
        val progress = mutableListOf<Pair<Int, Int>>()
        val result = checker.checkPasswords(listOf("password", "password")) { done, total ->
            progress.add(done to total)
        }

        // 只请求 1 次（重复密码去重）
        verify(exactly = 1) { client.newCall(any()) }
        val req = requestSlot.captured
        assertEquals(prefix, req.url.pathSegments.last())
        assertEquals(5, req.url.pathSegments.last().length)
        assertFalse("URL 里绝不能出现密码或完整哈希", req.url.toString().contains(fullHash))
        assertTrue(req.url.toString().contains(prefix))
        assertEquals("true", req.header("Add-Padding"))
        assertFalse(req.header("User-Agent").isNullOrBlank())
        assertEquals(mapOf(fullHash to 4242), result)
        assertEquals(listOf(1 to 1), progress)
    }

    @Test
    fun `HTTP 错误码原样透出给上层提示`() {
        runBlocking {
            val client = mockk<OkHttpClient>()
            val call = mockk<Call>()
            val req = slot<Request>()
            every { client.newCall(capture(req)) } returns call
            every { call.execute() } answers { fakeResponse(req.captured, 429, "rate limited") }

            val checker = PasswordBreachChecker(client, "https://hibp.test", 0L)
            try {
                checker.checkPasswords(listOf("password"))
                throw AssertionError("期望抛出 PasswordBreachException")
            } catch (e: PasswordBreachException) {
                assertEquals(429, e.httpCode)
            }
        }
    }

    private fun fakeResponse(request: Request, code: Int, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Too Many Requests")
            .body(body.toResponseBody("text/plain".toMediaType()))
            .build()
}
