package com.tika.app

import com.tika.app.ai.MemoryCoach
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryCoachTest {
    @Test
    fun rulesCoverMethodSelectionAndGuardrails() {
        val rules = MemoryCoach.RULES
        listOf(
            "记忆宫殿",
            "故事链",
            "口诀",
            "关键词联想",
            "数字编码",
            "对比",
            "费曼",
            "5-7 个要点",
            "闭卷回忆",
            "不编造事实",
            "间隔重复"
        ).forEach { keyword ->
            assertTrue("记忆教练规则缺少：$keyword", rules.contains(keyword))
        }
    }

    @Test
    fun triggerAsksForRecallCheck() {
        val trigger = MemoryCoach.TRIGGER
        assertTrue(trigger.contains("记忆教练"))
        assertTrue(trigger.contains("闭卷回忆"))
    }
}
