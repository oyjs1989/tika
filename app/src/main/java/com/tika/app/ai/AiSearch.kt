package com.tika.app.ai

import com.tika.app.model.AiSettings
import com.tika.app.model.ChatSource

data class AiCompletion(
    val text: String,
    val sources: List<ChatSource> = emptyList(),
    val usedWebSearch: Boolean = false
)

enum class WebSearchBackend { NONE, NATIVE, FALLBACK }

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
                label = "博查 Web Search（兜底）",
                hint = "当前模型服务商没有已接入的原生联网，将使用博查 Web Search 兜底。"
            )
        }
        return WebSearchCapability(
            backend = WebSearchBackend.NONE,
            label = "联网搜索未配置",
            hint = "当前模型服务商没有已接入的原生联网；在设置中填写博查搜索 API Key 后可使用兜底搜索。"
        )
    }

    fun capability(settings: AiSettings): WebSearchCapability =
        capability(settings.baseUrl, settings.bochaApiKey)
}
