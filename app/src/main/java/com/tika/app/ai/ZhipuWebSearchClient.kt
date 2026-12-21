package com.tika.app.ai

import com.tika.app.model.AiSettings
import com.tika.app.model.ChatSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale

/**
 * 智谱 GLM 的原生联网搜索。
 *
 * 智谱当前通过 Chat Completions 的 web_search 工具返回最终回答，来源放在响应顶层
 * web_search 数组中（link/title/media/refer 等），不使用 Responses API。
 */
internal object ZhipuWebSearchClient {
    private const val READ_TIMEOUT_MS = 120_000

    suspend fun complete(settings: AiSettings, messages: List<AiMessage>): AiCompletion =
        withContext(Dispatchers.IO) {
            OpenAiClient.validate(settings)?.let { throw AiException(it) }
            val body = JSONObject().apply {
                put("model", settings.model.trim())
                put("messages", JSONArray().apply {
                    messages.forEach { message ->
                        put(JSONObject().apply {
                            put("role", message.role)
                            put("content", message.content)
                        })
                    }
                })
                put("stream", false)
                put("tool_choice", "auto")
                put("tools", JSONArray().put(buildSearchTool()))
            }
            val raw = AiHttp.postJson(
                url = OpenAiClient.endpoint(settings.baseUrl),
                apiKey = settings.apiKey,
                body = body,
                readTimeoutMs = READ_TIMEOUT_MS
            )
            parseResponse(raw)
        }

    internal fun buildSearchTool(): JSONObject = JSONObject().apply {
        put("type", "web_search")
        put("web_search", JSONObject().apply {
            put("enable", true)
            put("search_engine", "search_pro")
            put("search_result", true)
            put("count", 5)
        })
    }

    internal fun parseResponse(raw: String): AiCompletion {
        val root = try {
            JSONObject(raw)
        } catch (_: Exception) {
            throw AiException("接口返回的不是有效 JSON，请检查接口地址。")
        }
        root.optJSONObject("error")?.let { error ->
            val message = error.optString("message", "").ifBlank { error.optString("code", "") }
            throw AiException("接口返回错误：${message.ifBlank { "未知错误" }}")
        }
        val choices = root.optJSONArray("choices")
            ?: throw AiException("接口返回格式不符合 Chat Completions 规范：缺少 choices")
        if (choices.length() == 0) throw AiException("接口返回的 choices 为空")
        val first = choices.optJSONObject(0) ?: throw AiException("接口返回格式不正确")
        val message = first.optJSONObject("message")
        val rawContent = message?.opt("content")
        val content = when (rawContent) {
            is String -> rawContent
            is JSONArray -> (0 until rawContent.length()).joinToString("") { index ->
                val part = rawContent.optJSONObject(index)
                if (part != null) part.optString("text", "") else rawContent.optString(index, "")
            }

            else -> ""
        }.trim().ifBlank {
            message?.optString("reasoning_content", "")?.trim().orEmpty()
        }
        if (content.isBlank()) throw AiException("模型没有返回文本内容")

        val sources = LinkedHashMap<String, ChatSource>()
        root.optJSONArray("web_search")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val url = item.optString("link", "").trim()
                if (url.isEmpty()) continue
                val uri = try {
                    URI(url)
                } catch (_: Exception) {
                    continue
                }
                val scheme = uri.scheme?.lowercase(Locale.ROOT)
                if (scheme != "http" && scheme != "https") continue
                val host = uri.host?.takeIf { it.isNotBlank() } ?: continue
                if (url !in sources) {
                    val title = item.optString("title", "").trim().ifBlank { host }
                    sources[url] = ChatSource(title = title, url = url)
                }
            }
        }

        return AiCompletion(
            text = content,
            sources = sources.values.toList(),
            usedWebSearch = sources.isNotEmpty()
        )
    }
}
