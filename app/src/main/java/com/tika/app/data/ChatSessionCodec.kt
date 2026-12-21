package com.tika.app.data

import com.tika.app.model.CardAction
import com.tika.app.model.CardActionType
import com.tika.app.model.ChatMessage
import com.tika.app.model.ChatRole
import com.tika.app.model.ChatSearchBackend
import com.tika.app.model.ChatSource
import com.tika.app.model.GENERAL_CHAT_SESSION
import com.tika.app.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject

/**
 * AI 对话会话的本地存储格式。
 *
 * 新格式是按 session key 分组的 map；旧版本只有一个全局消息数组，
 * 读取时自动迁移到 general 会话。
 */
object ChatSessionCodec {
    fun decode(text: String): Map<String, List<ChatMessage>> {
        val trimmed = text.trim()
        if (trimmed.startsWith("[")) {
            val legacy = parseChatMessages(JSONArray(trimmed))
            return if (legacy.isEmpty()) emptyMap() else mapOf(GENERAL_CHAT_SESSION to legacy)
        }
        val root = JSONObject(trimmed)
        val sessions = linkedMapOf<String, List<ChatMessage>>()
        root.optJSONObject("sessions")?.let { objectValue ->
            val keys = objectValue.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val array = objectValue.optJSONArray(key) ?: continue
                val messages = parseChatMessages(array)
                if (messages.isNotEmpty()) sessions[key] = messages
            }
        }
        return sessions
    }

    fun encode(sessions: Map<String, List<ChatMessage>>): String {
        val sessionsJson = JSONObject()
        sessions.forEach { (key, messages) ->
            if (messages.isNotEmpty()) sessionsJson.put(key, chatToJson(messages))
        }
        return JSONObject().apply {
            put("version", 2)
            put("sessions", sessionsJson)
        }.toString()
    }

    private fun parseChatMessages(root: JSONArray): List<ChatMessage> {
        val messages = mutableListOf<ChatMessage>()
        for (index in 0 until root.length()) {
            val obj = root.optJSONObject(index) ?: continue
            val role = ChatRole.fromWire(obj.optString("role")) ?: continue
            val content = obj.optString("content", "")
            val actions = parseCardActions(obj.optJSONArray("cardActions"))
            if (content.isBlank() && actions.isEmpty()) continue
            val sources = mutableListOf<ChatSource>()
            obj.optJSONArray("sources")?.let { array ->
                for (sourceIndex in 0 until array.length()) {
                    val source = array.optJSONObject(sourceIndex) ?: continue
                    val url = source.optString("url", "").trim()
                    if (url.isBlank()) continue
                    sources += ChatSource(
                        title = source.optString("title", "").trim(),
                        url = url
                    )
                }
            }
            messages += ChatMessage(
                id = obj.optString("id", "").ifBlank { "chat-$index" },
                role = role,
                content = content,
                isError = obj.optBoolean("isError", false),
                createdAt = obj.optLong("createdAt", 0L),
                sources = sources,
                usedWebSearch = obj.optBoolean("usedWebSearch", false),
                searchBackend = ChatSearchBackend.fromWire(obj.optString("searchBackend", "")),
                cardActions = actions
            )
        }
        return messages
    }

    private fun parseCardActions(array: JSONArray?): List<CardAction> {
        if (array == null) return emptyList()
        val actions = mutableListOf<CardAction>()
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: continue
            val type = CardActionType.fromWire(obj.optString("type")) ?: continue
            val questionId = obj.optString("questionId", "").trim()
            if (questionId.isEmpty()) continue
            val tags = mutableListOf<String>()
            obj.optJSONArray("tags")?.let { tagArray ->
                for (tagIndex in 0 until tagArray.length()) {
                    val tag = tagArray.optString(tagIndex, "").trim()
                    if (tag.isNotEmpty()) tags += tag
                }
            }
            val options = mutableListOf<String>()
            obj.optJSONArray("options")?.let { optionArray ->
                for (optionIndex in 0 until optionArray.length()) {
                    val option = optionArray.optString(optionIndex, "").trim()
                    if (option.isNotEmpty()) options += option
                }
            }
            val correct = mutableListOf<Int>()
            obj.optJSONArray("correct")?.let { correctArray ->
                for (correctIndex in 0 until correctArray.length()) {
                    correct += correctArray.optInt(correctIndex, -1)
                }
            }
            actions += CardAction(
                id = obj.optString("id", "").ifBlank { "action-$index-${actions.size}" },
                type = type,
                questionId = questionId,
                questionTitle = obj.optString("questionTitle", ""),
                cue = obj.optString("cue", ""),
                tags = tags,
                applied = obj.optBoolean("applied", false),
                deck = obj.optString("deck", ""),
                questionType = QuestionType.fromWire(obj.optString("questionType")),
                stem = obj.optString("stem", ""),
                options = options,
                correct = correct,
                explanation = obj.optString("explanation", "")
            )
        }
        return actions
    }

    private fun chatToJson(messages: List<ChatMessage>): JSONArray {
        val array = JSONArray()
        messages.forEach { message ->
            array.put(JSONObject().apply {
                put("id", message.id)
                put("role", message.role.wire)
                put("content", message.content)
                put("isError", message.isError)
                put("createdAt", message.createdAt)
                put("sources", JSONArray().apply {
                    message.sources.forEach { source ->
                        put(JSONObject().apply {
                            put("title", source.title)
                            put("url", source.url)
                        })
                    }
                })
                put("usedWebSearch", message.usedWebSearch)
                put("searchBackend", message.searchBackend?.wire ?: "")
                put("cardActions", JSONArray().apply {
                    message.cardActions.forEach { action ->
                        put(JSONObject().apply {
                            put("id", action.id)
                            put("type", action.type.wire)
                            put("questionId", action.questionId)
                            put("questionTitle", action.questionTitle)
                            put("cue", action.cue)
                            put("tags", JSONArray().apply { action.tags.forEach { put(it) } })
                            put("applied", action.applied)
                            put("deck", action.deck)
                            put("questionType", action.questionType?.wire ?: "")
                            put("stem", action.stem)
                            put("options", JSONArray().apply { action.options.forEach { put(it) } })
                            put("correct", JSONArray().apply { action.correct.forEach { put(it) } })
                            put("explanation", action.explanation)
                        })
                    }
                })
            })
        }
        return array
    }
}
