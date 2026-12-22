package com.tika.app.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * 所有 AI / 搜索接口共用的 JSON POST 能力。
 *
 * 只负责网络与 HTTP 错误映射，请求体结构、鉴权头以外的业务语义由各个客户端处理。
 */
internal object AiHttp {
    /** 搜索服务常用的手机浏览器 UA，避免被服务端按默认 Dalvik UA 拒绝。 */
    private const val SEARCH_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0.0.0 Mobile Safari/537.36"

    /** 无鉴权 GET，用于免 Key 的网页搜索与百科查询。 */
    suspend fun getText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        readTimeoutMs: Int = 30_000
    ): String = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val parsed = URL(url)
            if (parsed.protocol != "http" && parsed.protocol != "https") {
                throw AiException("仅支持 http/https 接口地址")
            }
            val conn = (parsed.openConnection() as? HttpURLConnection)
                ?: throw AiException("仅支持 http/https 接口地址")
            connection = conn
            conn.requestMethod = "GET"
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 15_000
            conn.readTimeout = readTimeoutMs
            conn.setRequestProperty(
                "Accept",
                "text/html,application/xhtml+xml,application/xml;q=0.9,application/json;q=0.8,*/*;q=0.5"
            )
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.7")
            conn.setRequestProperty("User-Agent", SEARCH_USER_AGENT)
            headers.forEach { (name, value) -> conn.setRequestProperty(name, value) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw AiException(
                    "接口返回 $code：${errorDetail(raw, conn.responseMessage)}",
                    httpCode = code
                )
            }
            raw
        } catch (e: AiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw AiException("请求超时，请检查网络或接口地址。")
        } catch (e: UnknownHostException) {
            throw AiException("无法连接服务器，请检查接口地址与网络。")
        } catch (e: SSLException) {
            throw AiException("HTTPS 连接失败：${e.message ?: "证书或网络异常"}")
        } catch (e: MalformedURLException) {
            throw AiException("接口地址格式不正确。")
        } catch (e: IOException) {
            throw AiException("网络请求失败：${e.message ?: "未知错误"}")
        } catch (e: Exception) {
            throw AiException("调用接口失败：${e.message ?: "未知错误"}")
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun postJson(
        url: String,
        apiKey: String?,
        body: JSONObject,
        readTimeoutMs: Int = 90_000
    ): String = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val parsed = URL(url)
            if (parsed.protocol != "http" && parsed.protocol != "https") {
                throw AiException("仅支持 http/https 接口地址")
            }
            connection = (parsed.openConnection() as? HttpURLConnection)
                ?: throw AiException("仅支持 http/https 接口地址")
            connection.requestMethod = "POST"
            connection.connectTimeout = 20_000
            connection.readTimeout = readTimeoutMs
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            val key = apiKey?.trim()?.replace("\r", "")?.replace("\n", "").orEmpty()
            if (key.isNotEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer $key")
            }

            val bytes = body.toString().toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw AiException(
                    "接口返回 $code：${errorDetail(raw, connection.responseMessage)}",
                    httpCode = code
                )
            }
            raw
        } catch (e: AiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw AiException("请求超时，请检查网络或接口地址。")
        } catch (e: UnknownHostException) {
            throw AiException("无法连接服务器，请检查接口地址与网络。")
        } catch (e: SSLException) {
            throw AiException("HTTPS 连接失败：${e.message ?: "证书或网络异常"}")
        } catch (e: MalformedURLException) {
            throw AiException("接口地址格式不正确。")
        } catch (e: IOException) {
            throw AiException("网络请求失败：${e.message ?: "未知错误"}")
        } catch (e: Exception) {
            throw AiException("调用接口失败：${e.message ?: "未知错误"}")
        } finally {
            connection?.disconnect()
        }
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
                val message = obj.optString("message", "").ifBlank { obj.optString("msg", "") }
                if (message.isNotBlank()) return truncate(message)
                val code = obj.optString("code", "")
                if (code.isNotBlank()) return truncate(code)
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
