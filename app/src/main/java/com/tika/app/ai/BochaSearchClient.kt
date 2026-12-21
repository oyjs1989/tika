package com.tika.app.ai

import com.tika.app.model.ChatSource
import org.json.JSONObject
import java.net.URI
import java.util.Locale

data class WebSearchResult(
    val title: String,
    val url: String,
    val summary: String,
    val siteName: String = "",
    val datePublished: String = ""
) {
    fun toSource(): ChatSource {
        val host = runCatching { URI(url).host }.getOrNull().orEmpty()
        return ChatSource(
            title = title.ifBlank { host.ifBlank { url } },
            url = url
        )
    }
}

/**
 * 外置兜底搜索：博查 Web Search API。
 *
 * 只在当前模型服务商没有已接入的原生联网适配器时使用；返回原始搜索结果，
 * 再由模型基于这些结果作答，引用来源由 App 自己保存和展示。
 */
object BochaSearchClient {
    internal const val ENDPOINT = "https://api.bocha.cn/v1/web-search"
    private const val READ_TIMEOUT_MS = 30_000

    suspend fun search(
        apiKey: String,
        query: String,
        count: Int = 5
    ): List<WebSearchResult> = searchAt(
        endpoint = ENDPOINT,
        apiKey = apiKey,
        query = query,
        count = count
    )

    internal suspend fun searchAt(
        endpoint: String,
        apiKey: String,
        query: String,
        count: Int = 5
    ): List<WebSearchResult> {
        val key = apiKey.trim()
        if (key.isEmpty()) throw AiException("联网搜索失败：未配置博查搜索 API Key。")
        val normalizedQuery = query.trim()
        if (normalizedQuery.isEmpty()) throw AiException("联网搜索失败：缺少搜索查询词。")

        val body = JSONObject().apply {
            put("query", normalizedQuery)
            put("summary", true)
            put("freshness", "noLimit")
            put("count", count.coerceIn(1, 50))
        }
        val raw = AiHttp.postJson(
            url = endpoint,
            apiKey = key,
            body = body,
            readTimeoutMs = READ_TIMEOUT_MS
        )
        return parse(raw).take(count.coerceAtLeast(1))
    }

    internal fun parse(raw: String): List<WebSearchResult> {
        val root = try {
            JSONObject(raw)
        } catch (_: Exception) {
            throw AiException("联网搜索接口返回的不是有效 JSON。")
        }
        val code = root.optInt("code", 200)
        if (code != 200) {
            val message = root.optString("message", "").ifBlank { root.optString("msg", "") }
            throw AiException("联网搜索失败：接口返回 $code${if (message.isBlank()) "" else "：$message"}")
        }
        val data = root.optJSONObject("data")
            ?: throw AiException("联网搜索接口返回格式不正确：缺少 data")
        val pages = data.optJSONObject("webPages")?.optJSONArray("value") ?: return emptyList()

        val results = LinkedHashMap<String, WebSearchResult>()
        for (index in 0 until pages.length()) {
            val item = pages.optJSONObject(index) ?: continue
            val url = item.optString("url", "").trim()
            if (url.isEmpty() || !isHttpUrl(url)) continue
            val title = item.optString("name", "").trim()
            val summary = item.optString("summary", "").trim()
                .ifBlank { item.optString("snippet", "").trim() }
            if (url !in results) {
                results[url] = WebSearchResult(
                    title = title,
                    url = url,
                    summary = summary,
                    siteName = item.optString("siteName", "").trim(),
                    datePublished = item.optString("datePublished", "").trim()
                )
            }
        }
        return results.values.toList()
    }

    private fun isHttpUrl(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        return (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    }
}
