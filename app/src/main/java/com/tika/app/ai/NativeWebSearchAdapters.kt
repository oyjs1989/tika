package com.tika.app.ai

import com.tika.app.model.AiSettings
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private fun searchTool(type: String): JSONObject = JSONObject().apply {
    put("type", type)
}

private fun responseIncludeSources(): List<String> =
    listOf("web_search_call.action.sources")

object ArkNativeWebSearchAdapter : NativeWebSearchAdapter {
    override val label: String = "火山方舟原生联网"
    override val setupHint: String = "需在方舟控制台开通「豆包搜索 Custom 版」；搜索按次计费。"

    override fun supports(baseUrl: String): Boolean =
        ProviderFamily.of(baseUrl) == ProviderFamily.ARK

    internal fun searchSpec(): ResponsesWebSearchSpec = ResponsesWebSearchSpec(
        tools = JSONArray().put(
            searchTool("web_search").apply {
                put("sources", JSONArray().put("doubao"))
                put("filters", JSONObject().put("auth_info_level", 1))
            }
        )
    )

    override suspend fun complete(settings: AiSettings, messages: List<AiMessage>): AiCompletion =
        ResponsesWebSearchClient.complete(settings, messages, searchSpec())
}

object OpenAiNativeWebSearchAdapter : NativeWebSearchAdapter {
    override val label: String = "OpenAI 原生联网"
    override val setupHint: String = "使用 Responses API 的 web_search 工具；搜索按 OpenAI 规则计费。"

    override fun supports(baseUrl: String): Boolean =
        ProviderFamily.of(baseUrl) == ProviderFamily.OPENAI

    internal fun searchSpec(): ResponsesWebSearchSpec = ResponsesWebSearchSpec(
        tools = JSONArray().put(searchTool("web_search")),
        include = responseIncludeSources()
    )

    override suspend fun complete(settings: AiSettings, messages: List<AiMessage>): AiCompletion =
        ResponsesWebSearchClient.complete(settings, messages, searchSpec())
}

object KimiNativeWebSearchAdapter : NativeWebSearchAdapter {
    override val label: String = "Kimi 原生联网"
    override val setupHint: String = "使用 Responses API 的 web_search 工具；当前支持 kimi-k3 系列，搜索按次计费。"

    override fun supports(baseUrl: String): Boolean =
        ProviderFamily.of(baseUrl) == ProviderFamily.KIMI

    internal fun searchSpec(): ResponsesWebSearchSpec = ResponsesWebSearchSpec(
        tools = JSONArray().put(searchTool("web_search")),
        include = responseIncludeSources(),
        store = null
    )

    override suspend fun complete(settings: AiSettings, messages: List<AiMessage>): AiCompletion =
        ResponsesWebSearchClient.complete(settings, messages, searchSpec())
}

object AliyunNativeWebSearchAdapter : NativeWebSearchAdapter {
    override val label: String = "阿里云百炼原生联网"
    override val setupHint: String = "使用 Responses API 的 web_search 工具；部分模型（如 Qwen-Max、qwen-long）不支持时自动走兜底。"

    override fun supports(baseUrl: String): Boolean =
        ProviderFamily.of(baseUrl) == ProviderFamily.ALIYUN

    internal fun searchSpec(): ResponsesWebSearchSpec = ResponsesWebSearchSpec(
        tools = JSONArray().put(searchTool("web_search"))
    )

    override suspend fun complete(settings: AiSettings, messages: List<AiMessage>): AiCompletion =
        ResponsesWebSearchClient.complete(settings, messages, searchSpec())
}

object DeepSeekNativeWebSearchAdapter : NativeWebSearchAdapter {
    override val label: String = "DeepSeek 原生联网"
    override val setupHint: String = "使用 Responses API 的联网工具；不同模型使用的工具不同，按 DeepSeek 规则计费。"

    override fun supports(baseUrl: String): Boolean =
        ProviderFamily.of(baseUrl) == ProviderFamily.DEEPSEEK

    internal fun toolTypeFor(model: String): String =
        if ("v4-pro" in model.lowercase(Locale.ROOT)) "web_search" else "deepseek_web_search"

    internal fun searchSpec(model: String): ResponsesWebSearchSpec = ResponsesWebSearchSpec(
        tools = JSONArray().put(searchTool(toolTypeFor(model))),
        store = null
    )

    override suspend fun complete(settings: AiSettings, messages: List<AiMessage>): AiCompletion =
        ResponsesWebSearchClient.complete(settings, messages, searchSpec(settings.model))
}

object ZhipuNativeWebSearchAdapter : NativeWebSearchAdapter {
    override val label: String = "智谱原生联网"
    override val setupHint: String = "使用 Chat Completions 的 web_search 工具，并返回来源信息。"

    override fun supports(baseUrl: String): Boolean =
        ProviderFamily.of(baseUrl) == ProviderFamily.ZHIPU

    override suspend fun complete(settings: AiSettings, messages: List<AiMessage>): AiCompletion =
        ZhipuWebSearchClient.complete(settings, messages)
}
