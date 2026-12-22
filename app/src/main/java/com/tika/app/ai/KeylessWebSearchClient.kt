package com.tika.app.ai

import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/**
 * 不需要 API Key 的网页搜索兜底。
 *
 * 依次尝试必应 RSS、DuckDuckGo HTML、维基百科 API，返回第一个有结果的引擎。
 * 这些接口都是公开页面/接口，不需要用户在 App 里配置任何密钥；服务端改版或网络不可达时
 * 自动尝试下一个引擎，全部失败再由上层决定改用普通对话。
 */
object KeylessWebSearchClient {
    const val ENGINE_SUMMARY: String = "必应 / DuckDuckGo / 维基百科"

    internal const val BING_ENDPOINT = "https://cn.bing.com/search"
    internal const val DUCKDUCKGO_ENDPOINT = "https://html.duckduckgo.com/html/"
    internal const val WIKIPEDIA_ENDPOINT = "https://zh.wikipedia.org/w/api.php"
    private const val READ_TIMEOUT_MS = 15_000

    suspend fun search(query: String, count: Int = 5): List<WebSearchResult> {
        val normalizedQuery = query.trim()
        if (normalizedQuery.isEmpty()) throw AiException("联网搜索失败：缺少搜索查询词。")
        val limit = count.coerceIn(1, 10)
        val errors = mutableListOf<String>()
        val engines: List<Pair<String, suspend (String, Int) -> List<WebSearchResult>>> = listOf(
            "必应" to { q, n -> searchBing(q, n) },
            "DuckDuckGo" to { q, n -> searchDuckDuckGo(q, n) },
            "维基百科" to { q, n -> searchWikipedia(q, n) }
        )
        for ((name, engine) in engines) {
            try {
                val results = engine(normalizedQuery, limit)
                if (results.isNotEmpty()) return results
                errors += "$name 没有返回结果"
            } catch (e: AiException) {
                errors += "$name：${e.message?.take(120).orEmpty().ifBlank { "请求失败" }}"
            } catch (e: Exception) {
                errors += "$name：${e.message?.take(120).orEmpty().ifBlank { "未知错误" }}"
            }
        }
        throw AiException("联网搜索失败：免 Key 搜索引擎均不可用（${errors.joinToString("；")}）")
    }

    internal suspend fun searchBing(query: String, count: Int): List<WebSearchResult> {
        val url = "$BING_ENDPOINT?format=rss&q=${encode(query)}"
        val raw = AiHttp.getText(url, readTimeoutMs = READ_TIMEOUT_MS)
        return parseBingRss(raw).take(count)
    }

    internal suspend fun searchDuckDuckGo(query: String, count: Int): List<WebSearchResult> {
        val url = "$DUCKDUCKGO_ENDPOINT?q=${encode(query)}"
        val raw = AiHttp.getText(url, readTimeoutMs = READ_TIMEOUT_MS)
        return parseDuckDuckGoHtml(raw, count)
    }

    internal suspend fun searchWikipedia(query: String, count: Int): List<WebSearchResult> {
        val url = "$WIKIPEDIA_ENDPOINT?action=query&list=search&srsearch=${encode(query)}" +
            "&format=json&utf8=1&srlimit=${count.coerceIn(1, 10)}"
        val raw = AiHttp.getText(url, readTimeoutMs = READ_TIMEOUT_MS)
        return parseWikipediaJson(raw).take(count)
    }

    internal fun parseBingRss(raw: String): List<WebSearchResult> {
        if (raw.isBlank()) return emptyList()
        val results = LinkedHashMap<String, WebSearchResult>()
        for (item in xmlItemRegex.findAll(raw)) {
            val block = item.groupValues[1]
            val url = xmlTag(block, "link")?.let(::decodeEntities)?.trim().orEmpty()
            if (!isHttpUrl(url)) continue
            val title = xmlTag(block, "title")
                ?.let(::unwrapCdata)
                ?.let(::cleanHtml)
                ?.ifBlank { hostOf(url) }
                .orEmpty()
            val summary = xmlTag(block, "description")
                ?.let(::unwrapCdata)
                ?.let(::cleanHtml)
                .orEmpty()
            val date = xmlTag(block, "pubDate")
                ?.let(::unwrapCdata)
                ?.trim()
                .orEmpty()
            if (url !in results) {
                results[url] = WebSearchResult(
                    title = title,
                    url = url,
                    summary = summary,
                    siteName = hostOf(url),
                    datePublished = date
                )
            }
        }
        return results.values.toList()
    }

    internal fun parseDuckDuckGoHtml(raw: String, limit: Int = 5): List<WebSearchResult> {
        if (raw.isBlank()) return emptyList()
        val results = LinkedHashMap<String, WebSearchResult>()
        for (match in ddgAnchorRegex.findAll(raw)) {
            val attrs = match.groupValues[1]
            if (!attrs.contains("result__a")) continue
            val href = attrValue(attrs, "href") ?: continue
            val url = unwrapDuckDuckGoUrl(decodeEntities(href))
            if (!isHttpUrl(url)) continue
            val windowStart = match.range.last + 1
            val windowEnd = minOf(raw.length, windowStart + 4000)
            val summary = ddgSnippetRegex.find(raw.substring(windowStart, windowEnd))
                ?.groupValues?.get(1)
                ?.let(::cleanHtml)
                .orEmpty()
            val title = cleanHtml(match.groupValues[2]).ifBlank { hostOf(url) }
            if (url !in results) {
                results[url] = WebSearchResult(
                    title = title,
                    url = url,
                    summary = summary,
                    siteName = hostOf(url)
                )
            }
            if (results.size >= limit) break
        }
        return results.values.toList()
    }

    internal fun parseWikipediaJson(raw: String): List<WebSearchResult> {
        if (raw.isBlank()) return emptyList()
        val root = try {
            JSONObject(raw)
        } catch (_: Exception) {
            throw AiException("维基百科返回的不是有效 JSON。")
        }
        val search = root.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
        val results = LinkedHashMap<String, WebSearchResult>()
        for (index in 0 until search.length()) {
            val item = search.optJSONObject(index) ?: continue
            val title = item.optString("title", "").trim()
            if (title.isEmpty()) continue
            val url = "https://zh.wikipedia.org/wiki/${encodePath(title.replace(' ', '_'))}"
            if (url !in results) {
                results[url] = WebSearchResult(
                    title = title,
                    url = url,
                    summary = cleanHtml(item.optString("snippet", "")),
                    siteName = "维基百科"
                )
            }
        }
        return results.values.toList()
    }

    private val xmlItemRegex = Regex(
        "<item>(.*?)</item>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val ddgAnchorRegex = Regex(
        """<a\b([^>]*)>(.*?)</a>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val ddgSnippetRegex = Regex(
        """<(?:a|div)\b[^>]*class\s*=\s*["'][^"']*result__snippet[^"']*["'][^>]*>(.*?)</(?:a|div)>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val tagRegex = Regex("<[^>]+>")
    private val numericEntityRegex = Regex("&#(x?)([0-9a-fA-F]+);")

    private fun xmlTag(block: String, tag: String): String? =
        Regex("<$tag\\b[^>]*>(.*?)</$tag>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(block)?.groupValues?.get(1)

    private fun unwrapCdata(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("<![CDATA[") && trimmed.endsWith("]]>")) {
            return trimmed.removePrefix("<![CDATA[").removeSuffix("]]>")
        }
        return trimmed
    }

    private fun attrValue(attrs: String, name: String): String? =
        Regex(
            """\b${Regex.escape(name)}\s*=\s*(?:"([^"]*)"|'([^']*)')""",
            RegexOption.IGNORE_CASE
        ).find(attrs)?.let { match ->
            match.groupValues[1].ifEmpty { match.groupValues[2] }
        }

    private fun unwrapDuckDuckGoUrl(href: String): String {
        val raw = href.trim()
        val absolute = when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("/") -> "https://duckduckgo.com$raw"
            else -> raw
        }
        val marker = "uddg="
        val start = absolute.indexOf(marker)
        if (start < 0) return absolute
        val encoded = absolute.substring(start + marker.length).substringBefore('&')
        val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
        return decoded?.takeIf { it.isNotBlank() } ?: absolute
    }

    private fun cleanHtml(raw: String): String =
        decodeEntities(raw.replace(tagRegex, ""))
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun decodeEntities(raw: String): String {
        val numeric = numericEntityRegex.replace(raw) { match ->
            val hex = match.groupValues[1].isNotEmpty()
            val code = match.groupValues[2].toIntOrNull(if (hex) 16 else 10)
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else match.value
        }
        return numeric
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun encodePath(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun isHttpUrl(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        return (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url).host }.getOrNull().orEmpty().removePrefix("www.")
}
