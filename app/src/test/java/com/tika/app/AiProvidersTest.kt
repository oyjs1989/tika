package com.tika.app

import com.tika.app.ai.AiProviders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProvidersTest {
    @Test
    fun presetsAreUniqueAndHaveHttpsEndpointsAndModels() {
        assertTrue(AiProviders.presets.isNotEmpty())
        assertEquals(AiProviders.presets.size, AiProviders.presets.map { it.id }.toSet().size)
        assertEquals(AiProviders.presets.size, AiProviders.presets.map { it.name }.toSet().size)
        AiProviders.presets.forEach { provider ->
            assertFalse(provider.id.isBlank())
            assertFalse(provider.name.isBlank())
            assertTrue(provider.baseUrl, provider.baseUrl.startsWith("https://"))
            assertTrue(provider.models.isNotEmpty())
            assertTrue(provider.defaultModel.isNotBlank())
            assertFalse(provider.isCustom)
        }
        assertEquals(AiProviders.presets + AiProviders.custom, AiProviders.all)
        assertEquals(AiProviders.custom.id, AiProviders.all.last().id)
    }

    @Test
    fun customProviderIsTheOnlyManualEntry() {
        assertEquals(AiProviders.custom, AiProviders.byId(AiProviders.CUSTOM_ID))
        assertTrue(AiProviders.custom.isCustom)
        assertEquals("", AiProviders.custom.baseUrl)
        assertTrue(AiProviders.custom.models.isEmpty())
        assertTrue(AiProviders.custom.defaultModel.isEmpty())
        assertTrue(AiProviders.byId("unknown").isCustom)
    }

    @Test
    fun detectsProviderFromSavedBaseUrlVariants() {
        assertEquals("deepseek", AiProviders.forBaseUrl("https://api.deepseek.com")?.id)
        assertEquals("deepseek", AiProviders.forBaseUrl("https://api.deepseek.com/v1")?.id)
        assertEquals("deepseek", AiProviders.forBaseUrl("https://api.deepseek.com/v1/")?.id)
        assertEquals(
            "deepseek",
            AiProviders.forBaseUrl("https://api.deepseek.com/v1/chat/completions")?.id
        )
        assertEquals(
            "aliyun",
            AiProviders.forBaseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/")?.id
        )
        assertEquals("kimi", AiProviders.forBaseUrl("https://api.moonshot.cn/v1")?.id)
        assertNull(AiProviders.forBaseUrl(""))
        assertNull(AiProviders.forBaseUrl("   "))
        assertNull(AiProviders.forBaseUrl("http://localhost:11434/v1"))
        assertNull(AiProviders.forBaseUrl("https://example.com/v1"))
    }

    @Test
    fun acceptsDeepSeekEndpointWithoutV1() {
        val provider = AiProviders.byId("deepseek")
        assertEquals("https://api.deepseek.com", provider.baseUrl)
        assertNotNull(AiProviders.forBaseUrl(provider.baseUrl + "/chat/completions"))
    }
}
