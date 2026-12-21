package com.tika.app

import com.tika.app.ai.AliyunNativeWebSearchAdapter
import com.tika.app.ai.DeepSeekNativeWebSearchAdapter
import com.tika.app.ai.KimiNativeWebSearchAdapter
import com.tika.app.ai.OpenAiNativeWebSearchAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeWebSearchAdaptersTest {
    @Test
    fun responsesProvidersUseExpectedToolAndSourceIncludeSettings() {
        val openAi = OpenAiNativeWebSearchAdapter.searchSpec()
        assertEquals("web_search", openAi.tools.getJSONObject(0).getString("type"))
        assertFalse(openAi.tools.getJSONObject(0).has("sources"))
        assertEquals(listOf("web_search_call.action.sources"), openAi.include)
        assertEquals(false, openAi.store)

        val kimi = KimiNativeWebSearchAdapter.searchSpec()
        assertEquals("web_search", kimi.tools.getJSONObject(0).getString("type"))
        assertEquals(listOf("web_search_call.action.sources"), kimi.include)
        assertNull(kimi.store)

        val aliyun = AliyunNativeWebSearchAdapter.searchSpec()
        assertEquals("web_search", aliyun.tools.getJSONObject(0).getString("type"))
        assertTrue(aliyun.include.isEmpty())

        assertTrue(OpenAiNativeWebSearchAdapter.supports("https://api.openai.com/v1"))
        assertTrue(KimiNativeWebSearchAdapter.supports("https://api.moonshot.cn/v1"))
        assertTrue(AliyunNativeWebSearchAdapter.supports("https://dashscope.aliyuncs.com/compatible-mode/v1"))
        assertTrue(
            AliyunNativeWebSearchAdapter.supports(
                "https://workspace.cn-beijing.maas.aliyuncs.com/compatible-mode/v1"
            )
        )
    }

    @Test
    fun deepSeekSelectsProviderToolByModel() {
        assertTrue(DeepSeekNativeWebSearchAdapter.supports("https://api.deepseek.com"))
        assertEquals("deepseek_web_search", DeepSeekNativeWebSearchAdapter.toolTypeFor("deepseek-flash"))
        assertEquals("web_search", DeepSeekNativeWebSearchAdapter.toolTypeFor("deepseek-v4-pro"))
        assertEquals("web_search", DeepSeekNativeWebSearchAdapter.toolTypeFor("DEEPSEEK-V4-PRO"))

        val flashSpec = DeepSeekNativeWebSearchAdapter.searchSpec("deepseek-flash")
        assertEquals("deepseek_web_search", flashSpec.tools.getJSONObject(0).getString("type"))
        assertNull(flashSpec.store)
    }
}
