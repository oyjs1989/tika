package com.tika.app

import com.tika.app.ai.AiException
import com.tika.app.ai.AiSearch
import com.tika.app.ai.OpenAiClient
import com.tika.app.ai.WebSearchBackend
import com.tika.app.ai.WebSearchFallback
import com.tika.app.model.AiSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSearchTest {
    @Test
    fun arkProviderUsesNativeWebSearchByDefault() {
        val capability = AiSearch.capability("https://ark.cn-beijing.volces.com/api/v3", "")
        assertEquals(WebSearchBackend.NATIVE, capability.backend)
        assertTrue(capability.available)
        assertTrue(capability.native)
        assertTrue(capability.label.contains("方舟"))
        assertTrue(capability.hint.contains("豆包搜索"))

        assertNotNull(AiSearch.nativeAdapter("https://ark.cn-beijing.volces.com/api/v3"))
        assertNotNull(AiSearch.nativeAdapter("https://ark.cn-beijing.volces.com/api/v3/chat/completions"))
        assertNotNull(AiSearch.nativeAdapter("https://ARK.cn-beijing.volces.com/api/v3"))
    }

    @Test
    fun cloudProvidersHaveNativeWebSearchAdapters() {
        val providers = mapOf(
            "https://api.openai.com/v1" to "OpenAI",
            "https://api.moonshot.cn/v1" to "Kimi",
            "https://dashscope.aliyuncs.com/compatible-mode/v1" to "阿里云",
            "https://workspace.cn-beijing.maas.aliyuncs.com/compatible-mode/v1" to "阿里云",
            "https://api.deepseek.com" to "DeepSeek",
            "https://open.bigmodel.cn/api/paas/v4" to "智谱"
        )
        providers.forEach { (baseUrl, labelPart) ->
            val adapter = AiSearch.nativeAdapter(baseUrl)
            assertNotNull("missing native adapter for $baseUrl", adapter)
            assertTrue(adapter!!.label.contains(labelPart))
            val capability = AiSearch.capability(baseUrl, "")
            assertEquals(WebSearchBackend.NATIVE, capability.backend)
            assertTrue(capability.available)
        }
    }

    @Test
    fun providerWithoutNativeAdapterUsesBochaOrKeylessFallback() {
        val withKey = AiSearch.capability("https://api.siliconflow.cn/v1", "bocha-key")
        assertEquals(WebSearchBackend.FALLBACK, withKey.backend)
        assertTrue(withKey.available)
        assertFalse(withKey.native)
        assertTrue(withKey.label.contains("博查"))
        assertTrue(withKey.hint.contains("必应"))

        val withoutKey = AiSearch.capability("https://api.siliconflow.cn/v1", "")
        assertEquals(WebSearchBackend.FALLBACK, withoutKey.backend)
        assertTrue(withoutKey.available)
        assertFalse(withoutKey.native)
        assertTrue(withoutKey.label.contains("免 Key"))
        assertTrue(withoutKey.hint.contains("无需配置 API Key"))
        assertNull(AiSearch.nativeAdapter("http://localhost:11434/v1"))
    }

    @Test
    fun nativeSearchFailureFallsBackForAnyErrorShape() {
        val settings = AiSettings(
            baseUrl = "https://ark.cn-beijing.volces.com/api/v3",
            model = "deepseek-v4-1-flash-economy-261214",
            bochaApiKey = "bocha-key"
        )
        val errors = listOf(
            AiException("接口返回 403：Access denied for web search.", httpCode = 403),
            AiException("接口返回 500：server error", httpCode = 500),
            AiException("接口返回错误：ToolNotOpen"),
            AiException("请求超时，请检查网络或接口地址。")
        )
        errors.forEach { error ->
            assertEquals(WebSearchFallback.BOCHA, AiSearch.fallbackAfterNativeFailure(error, settings))
        }
        assertEquals(
            WebSearchFallback.KEYLESS,
            AiSearch.fallbackAfterNativeFailure(errors.first(), settings.copy(bochaApiKey = ""))
        )
    }

    @Test
    fun responsesEndpointNormalizesCommonBaseUrlVariants() {
        assertEquals(
            "https://ark.cn-beijing.volces.com/api/v3/responses",
            OpenAiClient.responsesEndpoint("https://ark.cn-beijing.volces.com/api/v3")
        )
        assertEquals(
            "https://ark.cn-beijing.volces.com/api/v3/responses",
            OpenAiClient.responsesEndpoint("https://ark.cn-beijing.volces.com/api/v3/chat/completions")
        )
        assertEquals(
            "https://ark.cn-beijing.volces.com/api/v3/responses",
            OpenAiClient.responsesEndpoint("https://ark.cn-beijing.volces.com/api/v3/responses")
        )
        assertEquals(
            "https://api.openai.com/v1/responses",
            OpenAiClient.responsesEndpoint("https://api.openai.com/v1/")
        )
    }
}
