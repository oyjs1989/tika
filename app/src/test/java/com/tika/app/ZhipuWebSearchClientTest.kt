package com.tika.app

import com.tika.app.ai.AiMessage
import com.tika.app.ai.ZhipuWebSearchClient
import com.tika.app.model.AiSettings
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class ZhipuWebSearchClientTest {
    private lateinit var server: TinyHttpServer

    private val responseBody = AtomicReference("")
    private val capturedPath = AtomicReference<String?>()
    private val capturedAuth = AtomicReference<String?>()
    private val capturedBody = AtomicReference<String?>()

    @Before
    fun startServer() {
        responseBody.set("")
        capturedPath.set(null)
        capturedAuth.set(null)
        capturedBody.set(null)
        server = TinyHttpServer { requestLine, headers, body ->
            capturedPath.set(requestLine.split(" ").getOrNull(1))
            capturedAuth.set(headers["authorization"])
            capturedBody.set(body)
            200 to responseBody.get()
        }
    }

    @After
    fun stopServer() {
        server.close()
    }

    @Test
    fun requestsZhipuWebSearchAndReadsTopLevelSources() {
        responseBody.set(
            """
            {
              "choices": [
                {
                  "message": {
                    "role": "assistant",
                    "content": "回答 [来源：ref_1]"
                  },
                  "finish_reason": "stop"
                }
              ],
              "web_search": [
                {
                  "title": "来源一",
                  "link": "https://example.com/a",
                  "media": "Example",
                  "refer": "ref_1"
                },
                {
                  "title": "重复来源",
                  "link": "https://example.com/a",
                  "media": "Example",
                  "refer": "ref_1"
                },
                {
                  "title": "非法链接",
                  "link": "ftp://bad.example.com/x"
                }
              ]
            }
            """.trimIndent()
        )
        val reply = runBlocking {
            ZhipuWebSearchClient.complete(
                AiSettings(
                    baseUrl = "http://127.0.0.1:${server.port}/api/paas/v4",
                    apiKey = "zhipu-test",
                    model = "glm-5.2"
                ),
                listOf(
                    AiMessage("system", "你是老师"),
                    AiMessage("user", "今天有什么新闻")
                )
            )
        }

        assertEquals("/api/paas/v4/chat/completions", capturedPath.get())
        assertEquals("Bearer zhipu-test", capturedAuth.get())
        val request = JSONObject(capturedBody.get()!!)
        assertEquals("glm-5.2", request.getString("model"))
        assertEquals("auto", request.getString("tool_choice"))
        assertFalse(request.getBoolean("stream"))
        val tool = request.getJSONArray("tools").getJSONObject(0)
        assertEquals("web_search", tool.getString("type"))
        val webSearch = tool.getJSONObject("web_search")
        assertEquals(true, webSearch.getBoolean("enable"))
        assertEquals("search_pro", webSearch.getString("search_engine"))
        assertEquals(true, webSearch.getBoolean("search_result"))
        assertEquals(5, webSearch.getInt("count"))

        assertEquals("回答 [来源：ref_1]", reply.text)
        assertTrue(reply.usedWebSearch)
        assertEquals(1, reply.sources.size)
        assertEquals("来源一", reply.sources[0].title)
        assertEquals("https://example.com/a", reply.sources[0].url)
    }

    @Test
    fun parsesResponseWithoutWebSearch() {
        val reply = ZhipuWebSearchClient.parseResponse(
            """
            {
              "choices": [
                {"message": {"role": "assistant", "content": "普通回答"}}
              ]
            }
            """.trimIndent()
        )
        assertEquals("普通回答", reply.text)
        assertFalse(reply.usedWebSearch)
        assertTrue(reply.sources.isEmpty())
    }
}
