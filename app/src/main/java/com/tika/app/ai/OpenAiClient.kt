package com.tika.app.ai

import com.tika.app.model.AiSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

data class AiMessage(val role: String, val content: String)

class AiException(message: String) : Exception(message)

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

    suspend fun chat(settings: AiSettings, messages: List<AiMessage>): String = withContext(Dispatchers.IO) {
        validate(settings)?.let { throw AiException(it) }

        var connection: HttpURLConnection? = null
        try {
            val url = URL(endpoint(settings.baseUrl))
            if (url.protocol != "http" && url.protocol != "https") {
                throw AiException("仅支持 http/https 接口地址")
            }
            connection = (url.openConnection() as? HttpURLConnection)
                ?: throw AiException("仅支持 http/https 接口地址")
            connection.requestMethod = "POST"
            connection.connectTimeout = 20_000
            connection.readTimeout = 90_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            val key = settings.apiKey.trim().replace("\r", "").replace("\n", "")
            if (key.isNotEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer $key")
            }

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
            val bytes = body.toString().toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw AiException("接口返回 $code：${errorDetail(raw, connection.responseMessage)}")
            }
            parseContent(raw)
        } catch (e: AiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw AiException("请求超时，请检查网络或接口地址。")
        } catch (e: UnknownHostException) {
            throw AiException("无法连接服务器，请检查 Base URL 与网络。")
        } catch (e: SSLException) {
            throw AiException("HTTPS 连接失败：${e.message ?: "证书或网络异常"}")
        } catch (e: MalformedURLException) {
            throw AiException("接口地址格式不正确。")
        } catch (e: IOException) {
            throw AiException("网络请求失败：${e.message ?: "未知错误"}")
        } catch (e: Exception) {
            throw AiException("调用 AI 失败：${e.message ?: "未知错误"}")
        } finally {
            connection?.disconnect()
        }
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

    private fun errorDetail(raw: String, fallback: String?): String {
        if (raw.isNotBlank()) {
            try {
                val obj = JSONObject(raw)
                val error = obj.opt("error")
                if (error is JSONObject) {
                    val message = error.optString("message", "").ifBlank { error.optString("code", "") }
                    if (message.isNotBlank()) return truncate(message)
                } else if (error is String && error.isNotBlank()) {
                    return truncate(error)
                }
                val message = obj.optString("message", "")
                if (message.isNotBlank()) return truncate(message)
            } catch (_: Exception) {
                // 不是 JSON，直接展示文本片段
            }
            return truncate(raw.replace(Regex("\\s+"), " ").trim())
        }
        return fallback?.takeIf { it.isNotBlank() }?.let { truncate(it) } ?: "请求失败"
    }

    private fun truncate(text: String, max: Int = 300): String =
        if (text.length <= max) text else text.take(max) + "…"
}
