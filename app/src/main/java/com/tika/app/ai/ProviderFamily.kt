package com.tika.app.ai

import java.net.URI
import java.util.Locale

/**
 * 根据 Base URL 判断模型服务商家族，用于选择原生联网搜索适配器。
 *
 * 先复用 AiProviders 中已有的预设匹配，再用域名兜底，兼容用户直接粘贴完整接口地址的情况。
 */
internal object ProviderFamily {
    const val ARK = "volcengine"
    const val OPENAI = "openai"
    const val KIMI = "kimi"
    const val ALIYUN = "aliyun"
    const val DEEPSEEK = "deepseek"
    const val ZHIPU = "zhipu"

    fun of(baseUrl: String): String? {
        val raw = baseUrl.trim()
        if (raw.isEmpty()) return null
        AiProviders.forBaseUrl(raw)?.id?.let { return it }
        val host = runCatching {
            URI(raw).host?.lowercase(Locale.ROOT)
        }.getOrNull().orEmpty()
        if (host.isEmpty()) return null
        return when {
            host.startsWith("ark.") && host.endsWith(".volces.com") -> ARK
            host == "api.openai.com" -> OPENAI
            host == "api.moonshot.cn" || host == "api.moonshot.ai" -> KIMI
            host == "api.deepseek.com" -> DEEPSEEK
            host == "open.bigmodel.cn" -> ZHIPU
            host == "dashscope.aliyuncs.com" ||
                host == "dashscope-intl.aliyuncs.com" ||
                host.endsWith(".maas.aliyuncs.com") -> ALIYUN

            else -> null
        }
    }
}
