package com.tika.app

import com.tika.app.data.ChatSessionCodec
import com.tika.app.model.CardAction
import com.tika.app.model.CardActionType
import com.tika.app.model.ChatMessage
import com.tika.app.model.ChatRole
import com.tika.app.model.ChatSearchBackend
import com.tika.app.model.ChatSource
import com.tika.app.model.GENERAL_CHAT_SESSION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSessionCodecTest {
    @Test
    fun legacyChatArrayMigratesToGeneralSession() {
        val legacy = """
            [
              {"id":"m1","role":"user","content":"旧对话","createdAt":1},
              {"id":"m2","role":"assistant","content":"旧回答","createdAt":2}
            ]
        """.trimIndent()

        val sessions = ChatSessionCodec.decode(legacy)

        assertEquals(setOf(GENERAL_CHAT_SESSION), sessions.keys)
        assertEquals(listOf("旧对话", "旧回答"), sessions.getValue(GENERAL_CHAT_SESSION).map { it.content })
    }

    @Test
    fun sessionsAndCardActionsRoundTrip() {
        val action = CardAction(
            id = "action-1",
            type = CardActionType.SAVE_MEMORY_CUE,
            questionId = "q-1",
            questionTitle = "题目一",
            cue = "门口的大象在数硬币",
            applied = true
        )
        val messages = listOf(
            ChatMessage(
                id = "u-1",
                role = ChatRole.USER,
                content = "记住这题",
                createdAt = 1L
            ),
            ChatMessage(
                id = "a-1",
                role = ChatRole.ASSISTANT,
                content = "记忆提示",
                createdAt = 2L,
                sources = listOf(ChatSource("资料", "https://example.com")),
                usedWebSearch = true,
                searchBackend = ChatSearchBackend.NATIVE,
                cardActions = listOf(action)
            )
        )
        val sessions = mapOf(
            "question:q-1" to messages,
            GENERAL_CHAT_SESSION to listOf(
                ChatMessage(id = "g-1", role = ChatRole.USER, content = "通用问题", createdAt = 3L)
            )
        )

        val decoded = ChatSessionCodec.decode(ChatSessionCodec.encode(sessions))

        assertEquals(sessions.keys, decoded.keys)
        assertEquals(messages, decoded.getValue("question:q-1"))
        assertEquals("通用问题", decoded.getValue(GENERAL_CHAT_SESSION).single().content)
        assertTrue(decoded.getValue("question:q-1")[1].cardActions.single().applied)
    }
}
