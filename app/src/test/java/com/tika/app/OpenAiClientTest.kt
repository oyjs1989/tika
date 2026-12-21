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
