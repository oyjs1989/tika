package com.tika.app

import com.tika.app.ai.AiException
import com.tika.app.ai.AiMessage
import com.tika.app.ai.ArkNativeWebSearchAdapter
import com.tika.app.ai.OpenAiNativeWebSearchAdapter
import com.tika.app.ai.ResponsesWebSearchClient
import com.tika.app.model.AiSettings
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class ResponsesWebSearchClientTest {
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
    fun postsArkResponsesRequestAndParsesCitations() {
        responseBody.set(
            """
            {
              "output": [
                {
                  "type": "web_search_call",
                  "status": "completed",
                  "action": {
                    "type": "search",
                    "sources": [
                      {"type": "url", "url": "https://example.com/extra", "title": "Extra"},
                      {"type": "url", "url": "https://example.com/a", "title": "A from search"}
                    ]
                  }
                },
                {
                  "type": "message",
                  "role": "assistant",
                  "content": [
                    {
                      "type": "output_text",
                      "text": "答案 [1]",
                      "annotations": [
                        {"type": "url_citation", "url": "https://example.com/a", "title": "A"},
                        {"type": "url_citation", "url": "https://example.com/a", "title": "A duplicate"},
                        {"type": "url_citation", "url": "ftp://bad.example.com/x", "title": "Bad"},
                        {"type": "url_citation", "url": "https://example.com/b", "title": "B"}
                      ]
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )
        val reply = runBlocking {
            ResponsesWebSearchClient.complete(
                settings(),
                listOf(
                    AiMessage("system", "你是严谨的老师"),
                    AiMessage("user", "第一问"),
                    AiMessage("assistant", "第一答"),
                    AiMessage("user", "第二问")
                ),
                ArkNativeWebSearchAdapter.searchSpec()
            )
        }

        assertEquals("/v1/responses", capturedPath.get())
        assertEquals("Bearer sk-test", capturedAuth.get())

        val request = JSONObject(capturedBody.get()!!)
        assertEquals("mock", request.getString("model"))
        assertEquals("你是严谨的老师", request.getString("instructions"))
        assertFalse(request.has("messages"))
        assertFalse(request.has("include"))
        assertFalse(request.getBoolean("store"))
        assertFalse(request.getBoolean("stream"))
        val input = request.getJSONArray("input")
        assertEquals(3, input.length())
        assertEquals("user", input.getJSONObject(0).getString("role"))
        assertEquals("第一问", input.getJSONObject(0).getString("content"))
        assertEquals("assistant", input.getJSONObject(1).getString("role"))
        assertEquals("第二问", input.getJSONObject(2).getString("content"))
        val tool = request.getJSONArray("tools").getJSONObject(0)
        assertEquals("web_search", tool.getString("type"))
        assertEquals("doubao", tool.getJSONArray("sources").getString(0))
        assertEquals(1, tool.getJSONObject("filters").getInt("auth_info_level"))

        assertEquals("答案 [1]", reply.text)
        assertTrue(reply.usedWebSearch)
        assertEquals(
            listOf("https://example.com/a", "https://example.com/b", "https://example.com/extra"),
            reply.sources.map { it.url }
        )
        assertEquals(listOf("A", "B", "Extra"), reply.sources.map { it.title })
    }

    @Test
    fun openAiSpecRequestsSourcesAndUsesPlainWebSearchTool() {
        responseBody.set(
            """
            {
              "output": [
                {
                  "type": "web_search_call",
                  "status": "completed",
                  "action": {
                    "type": "search",
                    "sources": [{"type": "url", "url": "https://example.com/news", "title": "News"}]
                  }
                },
                {
                  "type": "message",
                  "content": [
                    {"type": "output_text", "text": "新闻回答"}
                  ]
                }
              ]
            }
            """.trimIndent()
        )
        val reply = runBlocking {
            ResponsesWebSearchClient.complete(
                settings(),
                listOf(AiMessage("user", "今天有什么新闻")),
                OpenAiNativeWebSearchAdapter.searchSpec()
            )
        }
        val request = JSONObject(capturedBody.get()!!)
        val tool = request.getJSONArray("tools").getJSONObject(0)
        assertEquals("web_search", tool.getString("type"))
        assertFalse(tool.has("sources"))
        assertEquals(
            "web_search_call.action.sources",
            request.getJSONArray("include").getString(0)
        )
        assertFalse(request.getBoolean("store"))
        assertEquals("新闻回答", reply.text)
        assertEquals(listOf("https://example.com/news"), reply.sources.map { it.url })
        assertTrue(reply.usedWebSearch)
    }

    @Test
    fun parsesResponseWithoutWebSearch() {
        val reply = ResponsesWebSearchClient.parseResponse(
            """
            {
              "output": [
                {
                  "type": "message",
                  "role": "assistant",
                  "content": [
                    {"type": "output_text", "text": "普通回答"}
                  ]
                }
              ]
            }
            """.trimIndent()
        )
        assertEquals("普通回答", reply.text)
        assertTrue(reply.sources.isEmpty())
        assertFalse(reply.usedWebSearch)
    }

    @Test
    fun surfacesResponsesHttpErrorWithStatusCode() {
        responseCode.set(400)
        responseBody.set("""{"error":{"message":"web_search tool is not enabled"}}""")
        var thrown: AiException? = null
        try {
            runBlocking {
                ResponsesWebSearchClient.complete(
                    settings(),
                    listOf(AiMessage("user", "你好")),
                    ArkNativeWebSearchAdapter.searchSpec()
                )
            }
        } catch (e: AiException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertEquals(400, thrown!!.httpCode)
        assertTrue(thrown.message!!.contains("400"))
        assertTrue(thrown.message!!.contains("not enabled"))
    }

    @Test
    fun responseBodyErrorIsSurfacedWithoutHttpCode() {
        var thrown: AiException? = null
        try {
            ResponsesWebSearchClient.parseResponse(
                """
                {
                  "status": "failed",
                  "error": {
                    "code": "ToolNotOpen",
                    "message": "Your account has not activated web search."
                  }
                }
                """.trimIndent()
            )
        } catch (e: AiException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertNull(thrown!!.httpCode)
        assertTrue(thrown.message!!.contains("not activated"))
    }

    @Test
    fun rejectsResponseWithoutText() {
        var thrown: AiException? = null
        try {
            ResponsesWebSearchClient.parseResponse("""{"output":[]}""")
        } catch (e: AiException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertTrue(thrown!!.message!!.contains("没有返回文本内容"))
    }
}
