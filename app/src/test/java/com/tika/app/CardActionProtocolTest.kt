package com.tika.app

import com.tika.app.ai.CardActionProtocol
import com.tika.app.model.CardActionType
import com.tika.app.model.QuestionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardActionProtocolTest {
    @Test
    fun extractsCardActionsAndStripsActionBlock() {
        val response = """
            先在脑子里走一遍这条路线。
            ```tika-action
            {"version":1,"actions":[{"type":"save_memory_cue","text":"门口的大象在数硬币"},{"type":"add_tags","tags":["难记"," 易混 ","难记"]}]}
            ```
        """.trimIndent()

        val parsed = CardActionProtocol.extract(response, "q-1", "题目一")

        assertEquals("先在脑子里走一遍这条路线。", parsed.text)
        assertEquals(2, parsed.actions.size)
        val cue = parsed.actions.first { it.type == CardActionType.SAVE_MEMORY_CUE }
        assertEquals("q-1", cue.questionId)
        assertEquals("题目一", cue.questionTitle)
        assertEquals("门口的大象在数硬币", cue.cue)
        assertFalse(cue.applied)
        val tags = parsed.actions.first { it.type == CardActionType.ADD_TAGS }
        assertEquals(listOf("难记", "易混"), tags.tags)
    }

    @Test
    fun ignoresMalformedAndUnknownActions() {
        val response = """
            说明文字
            ```tika-action
            {不是有效 JSON}
            ```
            ```tika-action
            {"version":1,"actions":[{"type":"delete_card"},{"type":"save_memory_cue","text":""}]}
            ```
        """.trimIndent()

        val parsed = CardActionProtocol.extract(response, "q-1")

        assertEquals("说明文字", parsed.text)
        assertTrue(parsed.actions.isEmpty())
        assertFalse(parsed.text.contains("tika-action"))
    }

    @Test
    fun noQuestionContextReturnsNoActions() {
        val response = """
            说明
            ```tika-action
            {"version":1,"actions":[{"type":"save_memory_cue","text":"提示"}]}
            ```
        """.trimIndent()

        val parsed = CardActionProtocol.extract(response, questionId = null)

        assertTrue(parsed.actions.isEmpty())
        assertFalse(parsed.text.contains("tika-action"))
        assertTrue(parsed.text.contains("没有打开题目"))
    }

    @Test
    fun extractsChoiceQuestionActionWithSourceDeck() {
        val response = """
            这道题可以再配一道变式。
            ```tika-action
            {"version":1,"actions":[{"type":"create_question","questionType":"multiple","stem":"哪些属于安全方法？","options":["GET","HEAD","POST","DELETE"],"correct":["A","B"],"explanation":"GET 和 HEAD 不修改服务器状态。","tags":["HTTP","AI出题"]}]}
            ```
        """.trimIndent()

        val parsed = CardActionProtocol.extract(response, "q-1", "原题", "计算机网络")

        assertEquals("这道题可以再配一道变式。", parsed.text)
        val action = parsed.actions.single()
        assertEquals(CardActionType.CREATE_QUESTION, action.type)
        assertEquals("计算机网络", action.deck)
        assertEquals(QuestionType.MULTIPLE, action.questionType)
        assertEquals("哪些属于安全方法？", action.stem)
        assertEquals(listOf("GET", "HEAD", "POST", "DELETE"), action.options)
        assertEquals(listOf(0, 1), action.correct)
        assertEquals("GET 和 HEAD 不修改服务器状态。", action.explanation)
        assertEquals(listOf("HTTP", "AI出题"), action.tags)
    }

    @Test
    fun rejectsInvalidChoiceQuestions() {
        val response = """
            说明
            ```tika-action
            {"version":1,"actions":[{"type":"create_question","questionType":"single","stem":"题干","options":["A","B"],"correct":[0,1]}]}
            ```
            ```tika-action
            {"version":1,"actions":[{"type":"create_question","questionType":"multiple","stem":"题干","options":["A"],"correct":[0]}]}
            ```
        """.trimIndent()

        val parsed = CardActionProtocol.extract(response, "q-1", "原题", "牌组")

        assertEquals("说明", parsed.text)
        assertTrue(parsed.actions.isEmpty())
    }

    @Test
    fun dropsOverlongCuesAndCapsTags() {
        val longCue = "长".repeat(1001)
        val tagJson = (1..8).joinToString(",") { "\"标签$it\"" }
        val response =
            "```tika-action\n{\"version\":1,\"actions\":[{\"type\":\"save_memory_cue\",\"text\":\"$longCue\"},{\"type\":\"add_tags\",\"tags\":[$tagJson]}]}\n```"

        val parsed = CardActionProtocol.extract(response, "q-1")

        assertTrue(parsed.actions.none { it.type == CardActionType.SAVE_MEMORY_CUE })
        val tags = parsed.actions.single { it.type == CardActionType.ADD_TAGS }
        assertEquals(listOf("标签1", "标签2", "标签3", "标签4", "标签5", "标签6"), tags.tags)
    }
}
