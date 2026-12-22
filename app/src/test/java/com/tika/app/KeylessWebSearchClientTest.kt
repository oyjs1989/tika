package com.tika.app

import com.tika.app.ai.KeylessWebSearchClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeylessWebSearchClientTest {
    @Test
    fun bingRssParsesItemsAndDecodesEntities() {
        val raw = """
            <?xml version="1.0" encoding="utf-8" ?>
            <rss version="2.0"><channel>
              <item>
                <title>HTTP 概述 - MDN</title>
                <link>https://developer.mozilla.org/zh-CN/docs/Web/HTTP/Overview</link>
                <description>HTTP 是&lt;应用程序层&gt;协议 &amp; 文档。</description>
                <pubDate>周一, 21 12月 2026 22:09:00 GMT</pubDate>
              </item>
              <item>
                <title><![CDATA[OpenAI &amp; API]]></title>
                <link>https://example.com/openai?a=1&amp;b=2</link>
                <description><![CDATA[关于 OpenAI 的说明]]></description>
              </item>
            </channel></rss>
        """.trimIndent()

        val results = KeylessWebSearchClient.parseBingRss(raw)
        assertEquals(2, results.size)
        assertEquals("HTTP 概述 - MDN", results[0].title)
        assertEquals("https://developer.mozilla.org/zh-CN/docs/Web/HTTP/Overview", results[0].url)
        assertTrue(results[0].summary.contains("HTTP 是<应用程序层>协议 & 文档。"))
        assertEquals("developer.mozilla.org", results[0].siteName)
        assertEquals("https://example.com/openai?a=1&b=2", results[1].url)
        assertEquals("OpenAI & API", results[1].title)
    }

    @Test
    fun duckDuckGoHtmlParsesRedirectLinksAndSnippets() {
        val raw = """
            <div class="result results_links">
              <h2 class="result__title">
                <a rel="nofollow" class="result__a"
                   href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fpath%3Fx%3D1&amp;rut=abc">
                  Example <b>Title</b>
                </a>
              </h2>
              <a class="result__snippet" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2F">
                Snippet &amp; more
              </a>
            </div>
        """.trimIndent()

        val results = KeylessWebSearchClient.parseDuckDuckGoHtml(raw)
        assertEquals(1, results.size)
        assertEquals("https://example.com/path?x=1", results[0].url)
        assertEquals("Example Title", results[0].title)
        assertEquals("Snippet & more", results[0].summary)
    }

    @Test
    fun wikipediaJsonParsesSearchResults() {
        val raw = """
            {"query":{"search":[
              {"title":"HTTP","snippet":"<span class=\"searchmatch\">HTTP</span>（超文本传输协议）是应用层协议。"},
              {"title":"HTTP 状态码","snippet":"状态码表示服务器响应结果。"}
            ]}}
        """.trimIndent()

        val results = KeylessWebSearchClient.parseWikipediaJson(raw)
        assertEquals(2, results.size)
        assertEquals("HTTP", results[0].title)
        assertEquals("HTTP（超文本传输协议）是应用层协议。", results[0].summary)
        assertEquals("维基百科", results[0].siteName)
        assertTrue(results[0].url.startsWith("https://zh.wikipedia.org/wiki/"))
        assertTrue(results[1].url.endsWith("/HTTP_%E7%8A%B6%E6%80%81%E7%A0%81"))
    }

    @Test
    fun emptyEngineResponsesReturnNoResults() {
        assertTrue(KeylessWebSearchClient.parseBingRss("<rss><channel></channel></rss>").isEmpty())
        assertTrue(KeylessWebSearchClient.parseDuckDuckGoHtml("<html></html>").isEmpty())
        assertTrue(KeylessWebSearchClient.parseWikipediaJson("""{"query":{"search":[]}}""").isEmpty())
    }
}
