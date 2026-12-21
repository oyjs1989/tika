package com.tika.app.ai

/**
 * 一个可以直接选择的 AI 服务商预设。
 *
 * 预设只解决「常用接口地址 + 常用模型 + 说明」的填写问题，不改变
 * OpenAI 兼容协议的调用方式。模型列表是一个常见的起点，找不到时可
 * 在设置页切到「自定义模型 ID」。
 */
data class AiProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val models: List<String>,
    val note: String,
    val altBaseUrls: List<String> = emptyList()
) {
    val isCustom: Boolean get() = id == AiProviders.CUSTOM_ID
    val defaultModel: String get() = models.firstOrNull().orEmpty()
}

object AiProviders {
    const val CUSTOM_ID = "custom"

    /** 常用服务商预设。这里只放 OpenAI 兼容的对话接口，按名称排序展示。 */
    val presets: List<AiProvider> = listOf(
        AiProvider(
            id = "deepseek",
            name = "DeepSeek",
            baseUrl = "https://api.deepseek.com",
            altBaseUrls = listOf("https://api.deepseek.com/v1"),
            models = listOf("deepseek-flash", "deepseek-v4-pro"),
            note = "使用 DeepSeek 开放平台的 API Key，接口地址与模型会自动填好。"
        ),
        AiProvider(
            id = "aliyun",
            name = "阿里云百炼（通义千问）",
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            models = listOf(
                "qwen-plus",
                "qwen-max",
                "qwen4-max",
                "qwen3.8-max",
                "qwen3.7-plus",
                "qwen3.6-plus",
                "qwen3.5-plus",
                "qwen-flash",
                "qwen-long"
            ),
            note = "使用阿里云百炼控制台创建的 API Key（不是 RAM AccessKey）。"
        ),
        AiProvider(
            id = "volcengine",
            name = "火山方舟（豆包）",
            baseUrl = "https://ark.cn-beijing.volces.com/api/v3",
            models = listOf(
                "doubao-seed-2-2-turbo-261215",
                "doubao-seed-2-1-pro-260915",
                "doubao-seed-2-1-lite-260915",
                "doubao-seed-2-1-turbo-260628"
            ),
            note = "使用方舟 API Key；需先在方舟控制台开通对应模型。DeepSeek 等模型可在「自定义模型 ID…」填写。"
        ),
        AiProvider(
            id = "zhipu",
            name = "智谱 AI（GLM）",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            models = listOf("glm-5.4", "glm-5.3", "glm-5.3-flash", "glm-5.2"),
            note = "使用智谱开放平台的 API Key。"
        ),
        AiProvider(
            id = "kimi",
            name = "Kimi（月之暗面）",
            baseUrl = "https://api.moonshot.cn/v1",
            models = listOf(
                "kimi-k3.1-pro",
                "kimi-k3.1-pro-highspeed",
                "kimi-k3",
                "kimi-k2.7-code-highspeed"
            ),
            note = "使用 Kimi 开放平台的 API Key。"
        ),
        AiProvider(
            id = "siliconflow",
            name = "硅基流动",
            baseUrl = "https://api.siliconflow.cn/v1",
            models = listOf(
                "deepseek-ai/DeepSeek-V3.1-Terminus",
                "deepseek-ai/DeepSeek-V3",
                "Qwen/Qwen3.6-35B-A3B",
                "zai-org/GLM-4.6"
            ),
            note = "使用硅基流动的 API Key。"
        ),
        AiProvider(
            id = "openai",
            name = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            models = listOf("gpt-4o-mini", "gpt-4o"),
            note = "使用 OpenAI API Key。"
        )
    )

    /** 自定义入口：只有这个入口需要自己粘贴 Base URL 和模型 ID。 */
    val custom = AiProvider(
        id = CUSTOM_ID,
        name = "自定义（自己填 Base URL）",
        baseUrl = "",
        models = emptyList(),
        note = "任意 OpenAI 兼容接口，例如 Ollama、自建服务或未列出的服务商。Ollama 等本地服务可留空 API Key。"
    )

    val all: List<AiProvider> = presets + custom

    fun byId(id: String): AiProvider = all.firstOrNull { it.id == id } ?: custom

    /**
     * 根据已保存的 Base URL 反推服务商，用于再次打开设置页时恢复选择。
     * 兼容末尾斜杠、未带 /v1 的旧地址以及完整的 /chat/completions 地址。
     */
    fun forBaseUrl(raw: String): AiProvider? {
        val normalized = normalizeBaseUrl(raw)
        if (normalized.isEmpty()) return null
        return presets.firstOrNull { provider ->
            (listOf(provider.baseUrl) + provider.altBaseUrls).any { candidate ->
                normalizeBaseUrl(candidate) == normalized
            }
        }
    }

    private fun normalizeBaseUrl(raw: String): String {
        return raw.trim()
            .trimEnd('/')
            .removeSuffix("/chat/completions")
            .trimEnd('/')
    }
}
