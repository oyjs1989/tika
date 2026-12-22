package com.tika.app.ai

import com.tika.app.model.AiSettings
import com.tika.app.model.ChatSource

data class AiCompletion(
    val text: String,
    val sources: List<ChatSource> = emptyList(),
    val usedWebSearch: Boolean = false
)

enum class WebSearchBackend { NONE, NATIVE, FALLBACK }

/** 原生联网搜索失败后的首选降级方式。 */
enum class WebSearchFallback {
    /** 已配置博查 Key，优先用博查 Web Search。 */
    BOCHA,
    /** 未配置博查 Key，用免 Key 的网页搜索引擎。 */
    KEYLESS
}

data class WebSearchCapability(
    val backend: WebSearchBackend,
    val label: String,
    val hint: String
) {
    val available: Boolean get() = backend != WebSearchBackend.NONE
    val native: Boolean get() = backend == WebSearchBackend.NATIVE
}

/**
 * 某个模型服务商的原生联网搜索适配器。
 *
 * 联网优先走服务商自己的搜索能力；只有找不到适配器，或原生请求被服务商判定为不可用时，
 * 才使用外置兜底搜索。新增服务商时实现本接口并注册到 AiSearch 即可。
 */
interface NativeWebSearchAdapter {
    val label: String
    val setupHint: String
    fun supports(baseUrl: String): Boolean
    suspend fun complete(settings: AiSettings, messages: List<AiMessage>): AiCompletion
}

object AiSearch {
    private val nativeAdapters: List<NativeWebSearchAdapter> = listOf(
        ArkNativeWebSearchAdapter,
        OpenAiNativeWebSearchAdapter,
        KimiNativeWebSearchAdapter,
        AliyunNativeWebSearchAdapter,
        DeepSeekNativeWebSearchAdapter,
        ZhipuNativeWebSearchAdapter
    )

    fun nativeAdapter(baseUrl: String): NativeWebSearchAdapter? =
        nativeAdapters.firstOrNull { it.supports(baseUrl) }

    fun nativeAdapter(settings: AiSettings): NativeWebSearchAdapter? = nativeAdapter(settings.baseUrl)

    fun capability(baseUrl: String, bochaApiKey: String): WebSearchCapability {
        val native = nativeAdapter(baseUrl)
        if (native != null) {
            return WebSearchCapability(
                backend = WebSearchBackend.NATIVE,
                label = native.label,
                hint = native.setupHint
            )
        }
        if (bochaApiKey.isNotBlank()) {
            return WebSearchCapability(
                backend = WebSearchBackend.FALLBACK,
                label = "博查 Web Search（优先兜底）",
                hint = "当前模型服务商没有已接入的原生联网；将优先使用博查 Web Search，" +
                    "博查失败或未配置时自动使用免 Key 搜索（${KeylessWebSearchClient.ENGINE_SUMMARY}）。"
            )
        }
        return WebSearchCapability(
            backend = WebSearchBackend.FALLBACK,
            label = "免 Key 网页搜索（兜底）",
            hint = "当前模型服务商没有已接入的原生联网；将自动使用免 Key 搜索" +
                "（${KeylessWebSearchClient.ENGINE_SUMMARY}），无需配置 API Key。"
        )
    }

    fun capability(settings: AiSettings): WebSearchCapability =
        capability(settings.baseUrl, settings.bochaApiKey)

    /**
     * 原生搜索失败后的首选降级策略。
     *
     * 原生搜索失败不只表现为 HTTP 4xx：服务商可能在 HTTP 200 的响应体里返回
     * error / status=failed（例如方舟的 ToolNotOpen），也可能是 401/429/5xx 或网络超时。
     * 所以这里不按错误形态筛选：任何原生搜索失败都降级；有博查 Key 先用博查，
     * 否则直接用免 Key 网页搜索。博查失败时调用方仍会继续尝试免 Key 搜索。
     */
    fun fallbackAfterNativeFailure(error: AiException, settings: AiSettings): WebSearchFallback {
        // error 仅用于让调用方把失败原因一起传给用户；是否降级与错误码无关。
        return if (settings.bochaApiKey.isNotBlank()) {
            WebSearchFallback.BOCHA
        } else {
            WebSearchFallback.KEYLESS
        }
    }
}
