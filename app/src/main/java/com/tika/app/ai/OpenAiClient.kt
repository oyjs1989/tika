package com.tika.app.ai

import com.tika.app.model.AiSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AiMessage(val role: String, val content: String)

class AiException(message: String, val httpCode: Int? = null) : Exception(message)

/**
 * 不依赖第三方 SDK 的 OpenAI 兼容 Chat Completions 客户端。
 * Base URL 推荐填写到 /v1，也可直接粘贴完整的 /chat/completions 地址。
 */
object OpenAiClient {
    fun validate(settings: AiSettings): String? {
        val base = settings.baseUrl.trim()
        if (base.isEmpty()) return "请填写 Base URL"
        if (!base.startsWith("http://") && !base.startsWith("https://")) {
            return "Base URL 需以 http:// 或 https:// 开头"
        }
        if (settings.model.isBlank()) return "请填写模型名称"
        return null
    }

    fun endpoint(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/')
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    /** Responses API 地址。兼容只填 Base URL、完整 /chat/completions 地址或完整 /responses 地址。 */
    fun responsesEndpoint(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/')
        val withoutSuffix = base
            .removeSuffix("/chat/completions")
            .removeSuffix("/responses")
            .trimEnd('/')
        return "$withoutSuffix/responses"
    }

    suspend fun chat(settings: AiSettings, messages: List<AiMessage>): String =
        chatCompletion(settings, messages).text

    suspend fun chatCompletion(settings: AiSettings, messages: List<AiMessage>): AiCompletion =
        withContext(Dispatchers.IO) {
            validate(settings)?.let { throw AiException(it) }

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
            }
            val raw = AiHttp.postJson(endpoint(settings.baseUrl), settings.apiKey, body)
            AiCompletion(text = parseContent(raw))
        }

    private fun parseContent(raw: String): String {
        val root = try {
            JSONObject(raw)
        } catch (e: Exception) {
            throw AiException("接口返回的不是有效 JSON，请检查接口地址。")
        }
        val choices = root.optJSONArray("choices")
            ?: throw AiException("接口返回格式不符合 OpenAI 兼容规范：缺少 choices")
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
        }.trim()

        if (content.isNotEmpty()) return content
        val reasoning = message?.optString("reasoning_content", "")?.trim().orEmpty()
        if (reasoning.isNotEmpty()) return reasoning
        val text = first.optString("text", "").trim()
        if (text.isNotEmpty()) return text
        throw AiException("模型没有返回文本内容")
    }
}
