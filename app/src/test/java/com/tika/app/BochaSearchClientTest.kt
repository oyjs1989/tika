package com.tika.app

import com.tika.app.ai.AiException
import com.tika.app.ai.BochaSearchClient
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class BochaSearchClientTest {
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
    fun postsBochaWebSearchRequestAndParsesStructuredResults() {
        responseBody.set(
            """
            {
              "code": 200,
              "msg": null,
              "data": {
                "webPages": {
                  "value": [
                    {
                      "name": "标题一",
                      "url": "https://example.com/a",
                      "snippet": "片段一",
                      "summary": "摘要一",
                      "siteName": "Example",
                      "datePublished": "2026-12-20T00:00:00+08:00"
                    },
                    {
                      "name": "标题二",
                      "url": "https://example.com/b",
                      "snippet": "片段二",
                      "summary": "",
                      "siteName": "Example2",
                      "datePublished": ""
                    },
                    {
                      "name": "非网页",
                      "url": "ftp://bad.example.com/x",
                      "snippet": "忽略"
                    },
                    {
                      "name": "重复",
                      "url": "https://example.com/a",
                      "snippet": "重复"
                    }
                  ]
                }
              }
            }
            """.trimIndent()
        )
        val results = runBlocking {
            BochaSearchClient.searchAt(
                endpoint = "http://127.0.0.1:${server.port}/v1/web-search",
                apiKey = "bocha-secret",
                query = "测试 查询",
                count = 5
            )
        }

        assertEquals("/v1/web-search", capturedPath.get())
        assertEquals("Bearer bocha-secret", capturedAuth.get())
        val request = JSONObject(capturedBody.get()!!)
        assertEquals("测试 查询", request.getString("query"))
        assertEquals(5, request.getInt("count"))
        assertEquals(true, request.getBoolean("summary"))
        assertEquals("noLimit", request.getString("freshness"))

        assertEquals(2, results.size)
        assertEquals("标题一", results[0].title)
        assertEquals("https://example.com/a", results[0].url)
        assertEquals("摘要一", results[0].summary)
        assertEquals("Example", results[0].siteName)
        assertEquals("2026-12-20T00:00:00+08:00", results[0].datePublished)
        assertEquals("标题二", results[1].title)
        assertEquals("片段二", results[1].summary)
        assertEquals("标题一", results[0].toSource().title)
        assertEquals("https://example.com/a", results[0].toSource().url)
    }

    @Test
    fun reportsBochaBusinessError() {
        var thrown: AiException? = null
        try {
            BochaSearchClient.parse(
                """{"code":403,"message":"You do not have enough money","msg":null}"""
            )
        } catch (e: AiException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertTrue(thrown!!.message!!.contains("403"))
        assertTrue(thrown.message!!.contains("enough money"))
    }
}
