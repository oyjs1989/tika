package com.tika.app

import com.tika.app.ai.AiException
import com.tika.app.ai.AiMessage
import com.tika.app.ai.OpenAiClient
import com.tika.app.model.AiSettings
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.ServerSocket
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class OpenAiClientTest {
    private lateinit var server: TinyHttpServer

    private val responseCode = AtomicInteger(200)
    private val responseBody = AtomicReference("")
    private val capturedPath = AtomicReference<String?>()
    private val capturedAuth = AtomicReference<String?>()
    private val capturedBody = AtomicReference<String?>()

    @Before
    fun startServer() {
        responseCode.set(200)
        responseBody.set("")
        capturedPath.set(null)
        capturedAuth.set(null)
        capturedBody.set(null)

        server = TinyHttpServer { requestLine, headers, body ->
            capturedPath.set(requestLine.split(" ").getOrNull(1))
            capturedAuth.set(headers["authorization"])
            capturedBody.set(body)
            responseCode.get() to responseBody.get()
        }
    }

    @After
    fun stopServer() {
        server.close()
    }

    private fun settings(
        baseUrl: String = "http://127.0.0.1:${server.port}/v1",
        apiKey: String = "sk-test",
        model: String = "mock"
    ) = AiSettings(baseUrl = baseUrl, apiKey = apiKey, model = model)

    @Test
    fun postsOpenAiCompatibleRequestAndParsesReply() {
        responseBody.set(
            """{"choices":[{"message":{"role":"assistant","content":"连接成功"}}]}"""
        )
        val reply = runBlocking {
            OpenAiClient.chat(settings(), listOf(AiMessage("user", "请回复连接成功")))
        }
        assertEquals("连接成功", reply)
        assertEquals("/v1/chat/completions", capturedPath.get())
        assertEquals("Bearer sk-test", capturedAuth.get())

        val request = JSONObject(capturedBody.get()!!)
        assertEquals("mock", request.getString("model"))
        assertEquals(false, request.getBoolean("stream"))
        val messages = request.getJSONArray("messages")
        assertEquals(1, messages.length())
        assertEquals("user", messages.getJSONObject(0).getString("role"))
        assertEquals("请回复连接成功", messages.getJSONObject(0).getString("content"))
    }

    @Test
    fun omitsAuthorizationHeaderWhenApiKeyIsBlank() {
        responseBody.set(
            """{"choices":[{"message":{"role":"assistant","content":"ok"}}]}"""
        )
        val reply = runBlocking {
            OpenAiClient.chat(settings(apiKey = ""), listOf(AiMessage("user", "hi")))
        }
        assertEquals("ok", reply)
        assertNull(capturedAuth.get())
    }

    @Test
    fun surfacesHttpErrorDetail() {
        responseCode.set(429)
        responseBody.set("""{"error":{"message":"rate limited"}}""")
        var thrown: AiException? = null
        try {
            runBlocking {
                OpenAiClient.chat(settings(), listOf(AiMessage("user", "hi")))
            }
        } catch (e: AiException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertTrue(thrown!!.message!!.contains("429"))
        assertTrue("actual message: ${thrown.message}", thrown.message!!.contains("rate limited"))
    }

    @Test
    fun reportsEmptyModelContent() {
        responseBody.set("""{"choices":[{"message":{"role":"assistant","content":""}}]}""")
        var thrown: AiException? = null
        try {
            runBlocking {
                OpenAiClient.chat(settings(), listOf(AiMessage("user", "hi")))
            }
        } catch (e: AiException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertTrue(thrown!!.message!!.contains("没有返回文本内容"))
    }

    @Test
    fun validatesSettingsAndNormalizesEndpoint() {
        assertNotNull(OpenAiClient.validate(AiSettings()))
        assertNotNull(OpenAiClient.validate(AiSettings(baseUrl = "ftp://localhost", model = "m")))
        assertNotNull(OpenAiClient.validate(AiSettings(baseUrl = "https://localhost/v1", model = "")))
        assertNull(OpenAiClient.validate(AiSettings(baseUrl = "http://localhost:11434/v1", model = "m")))

        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            OpenAiClient.endpoint("https://api.openai.com/v1/")
        )
        assertEquals(
            "https://example.com/v1/chat/completions",
            OpenAiClient.endpoint("https://example.com/v1/chat/completions")
        )
    }
}

/**
 * 极简 HTTP/1.1 测试服务，仅用于验证 OpenAiClient 的请求与响应处理。
 * 不依赖 Android 环境以外的第三方库，也不使用 Android 单测 classpath 中缺失的 com.sun.* API。
 */
private class TinyHttpServer(
    private val handler: (requestLine: String, headers: Map<String, String>, body: String) -> Pair<Int, String>
) : AutoCloseable {
    private val serverSocket = ServerSocket(0)

    val port: Int get() = serverSocket.localPort

    private val worker = Thread {
        try {
            serverSocket.accept().use { client ->
                client.soTimeout = 5_000
                val input = client.getInputStream()
                val requestLine = readHttpLine(input) ?: return@use
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readHttpLine(input) ?: break
                    if (line.isEmpty()) break
                    val separator = line.indexOf(':')
                    if (separator > 0) {
                        headers[line.substring(0, separator).trim().lowercase(Locale.ROOT)] =
                            line.substring(separator + 1).trim()
                    }
                }
                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val bodyBytes = ByteArray(contentLength)
                var offset = 0
                while (offset < contentLength) {
                    val read = input.read(bodyBytes, offset, contentLength - offset)
                    if (read < 0) break
                    offset += read
                }
                val body = String(bodyBytes, 0, offset, Charsets.UTF_8)

                val (status, responseText) = handler(requestLine, headers, body)
                val responseBytes = responseText.toByteArray(Charsets.UTF_8)
                val reason = if (status in 200..299) "OK" else "Error"
                val output = client.getOutputStream()
                output.write("HTTP/1.1 $status $reason\r\n".toByteArray(Charsets.US_ASCII))
                output.write("Content-Type: application/json; charset=utf-8\r\n".toByteArray(Charsets.US_ASCII))
                output.write("Content-Length: ${responseBytes.size}\r\n".toByteArray(Charsets.US_ASCII))
                output.write("Connection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                output.write(responseBytes)
                output.flush()
            }
        } catch (_: Exception) {
            // 测试关闭服务器时会中断 accept，这里忽略即可。
        }
    }.apply {
        isDaemon = true
        start()
    }

    override fun close() {
        runCatching { serverSocket.close() }
        worker.join(1_000)
    }

    private fun readHttpLine(input: InputStream): String? {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val byte = input.read()
            if (byte == -1) {
                return if (buffer.size() == 0) null else buffer.toString(Charsets.UTF_8.name())
            }
            if (byte == '\n'.code) break
            if (byte != '\r'.code) buffer.write(byte)
        }
        return buffer.toString(Charsets.UTF_8.name())
    }
}
