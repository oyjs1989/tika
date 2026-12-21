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
 * Responses API 的服务端联网搜索请求。
 *
 * 工具定义、include 字段和 store 选项由各服务商的适配器传入；
 * 返回的文本、引用 annotations 和 web_search_call.action.sources 统一转换成 AiCompletion。
 */
internal class ResponsesWebSearchSpec(
    val tools: JSONArray,
    val include: List<String> = emptyList(),
    val store: Boolean? = false
)

internal object ResponsesWebSearchClient {
    private const val READ_TIMEOUT_MS = 120_000

    suspend fun complete(
        settings: AiSettings,
        messages: List<AiMessage>,
        spec: ResponsesWebSearchSpec
    ): AiCompletion = withContext(Dispatchers.IO) {
        OpenAiClient.validate(settings)?.let { throw AiException(it) }
        val raw = AiHttp.postJson(
            url = OpenAiClient.responsesEndpoint(settings.baseUrl),
            apiKey = settings.apiKey,
            body = buildBody(settings, messages, spec),
            readTimeoutMs = READ_TIMEOUT_MS
        )
        parseResponse(raw)
    }

    internal fun buildBody(
        settings: AiSettings,
        messages: List<AiMessage>,
        spec: ResponsesWebSearchSpec
    ): JSONObject {
        val instructions = messages
            .filter { it.role == "system" }
            .joinToString("\n\n") { it.content.trim() }
            .trim()
        val input = JSONArray().apply {
            messages.filter { it.role != "system" }.forEach { message ->
                val content = message.content.trim()
                if (content.isNotEmpty()) {
                    put(JSONObject().apply {
                        put("role", message.role)
                        put("content", content)
                    })
                }
            }
        }
        if (input.length() == 0) throw AiException("没有可发送给模型的消息")
        return JSONObject().apply {
            put("model", settings.model.trim())
            if (instructions.isNotBlank()) put("instructions", instructions)
            put("input", input)
            put("tools", spec.tools)
            if (spec.include.isNotEmpty()) {
                put("include", JSONArray(spec.include))
            }
            spec.store?.let { put("store", it) }
            put("stream", false)
        }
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
        val output = root.optJSONArray("output")
            ?: throw AiException("接口返回格式不符合 Responses 规范：缺少 output")

        val textParts = mutableListOf<String>()
        val citedSources = LinkedHashMap<String, ChatSource>()
        val searchedSources = LinkedHashMap<String, ChatSource>()
        var searchCallSeen = false

        for (index in 0 until output.length()) {
            val item = output.optJSONObject(index) ?: continue
            when (item.optString("type")) {
                "web_search_call" -> {
                    if (item.optString("status", "") != "failed") searchCallSeen = true
                    val sources = item.optJSONObject("action")?.optJSONArray("sources")
                    if (sources != null) {
                        for (sourceIndex in 0 until sources.length()) {
                            val source = sourceFromJson(sources.optJSONObject(sourceIndex)) ?: continue
                            if (source.url !in searchedSources) searchedSources[source.url] = source
                        }
                    }
                }

                "message" -> {
                    val content = item.optJSONArray("content") ?: continue
                    for (contentIndex in 0 until content.length()) {
                        val part = content.optJSONObject(contentIndex) ?: continue
                        val partText = part.optString("text", "")
                        if (partText.isNotEmpty()) textParts += partText
                        val annotations = part.optJSONArray("annotations") ?: continue
                        for (annotationIndex in 0 until annotations.length()) {
                            val annotation = annotations.optJSONObject(annotationIndex) ?: continue
                            if (annotation.optString("type") != "url_citation") continue
                            val source = sourceFromJson(annotation) ?: continue
                            if (source.url !in citedSources) citedSources[source.url] = source
                        }
                    }
                }
            }
        }

        val text = textParts.joinToString("").trim()
            .ifBlank { root.optString("output_text", "").trim() }
        if (text.isEmpty()) throw AiException("模型没有返回文本内容")

        val sources = LinkedHashMap<String, ChatSource>()
        sources.putAll(citedSources)
        searchedSources.forEach { (url, source) ->
            if (url !in sources) sources[url] = source
        }

        return AiCompletion(
            text = text,
            sources = sources.values.toList(),
            usedWebSearch = searchCallSeen || sources.isNotEmpty()
        )
    }

    private fun sourceFromJson(obj: JSONObject?): ChatSource? {
        if (obj == null) return null
        val url = obj.optString("url", "").trim()
        if (url.isEmpty()) return null
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        val title = obj.optString("title", "").trim().ifBlank { host }
        return ChatSource(title = title, url = url)
    }
}
