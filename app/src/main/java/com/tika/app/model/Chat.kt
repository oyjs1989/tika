package com.tika.app.model

const val GENERAL_CHAT_SESSION = "general"

fun questionChatSessionKey(questionId: String): String = "question:$questionId"

enum class ChatRole(val wire: String) {
    USER("user"),
    ASSISTANT("assistant");

    companion object {
        fun fromWire(raw: String?): ChatRole? = entries.firstOrNull { it.wire == raw }
    }
}

enum class ChatSearchBackend(val wire: String) {
    NATIVE("native"),
    FALLBACK("fallback"),
    KEYLESS("keyless");

    companion object {
        fun fromWire(raw: String?): ChatSearchBackend? = entries.firstOrNull { it.wire == raw }
    }
}

data class ChatSource(
    val title: String,
    val url: String
)

enum class CardActionType(val wire: String) {
    SAVE_MEMORY_CUE("save_memory_cue"),
    ADD_TAGS("add_tags"),
    CREATE_QUESTION("create_question");

    companion object {
        fun fromWire(raw: String?): CardActionType? =
            entries.firstOrNull { it.wire == raw?.trim() }
    }
}

/** AI 建议对一张卡片执行的操作；只有用户确认后才会真正写入本地数据。 */
data class CardAction(
    val id: String,
    val type: CardActionType,
    val questionId: String,
    val questionTitle: String = "",
    val cue: String = "",
    val tags: List<String> = emptyList(),
    val applied: Boolean = false,
    val deck: String = "",
    val questionType: QuestionType? = null,
    val stem: String = "",
    val options: List<String> = emptyList(),
    val correct: List<Int> = emptyList(),
    val explanation: String = ""
)

data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val content: String,
    val isError: Boolean = false,
    val createdAt: Long = 0L,
    val sources: List<ChatSource> = emptyList(),
    val usedWebSearch: Boolean = false,
    val searchBackend: ChatSearchBackend? = null,
    val cardActions: List<CardAction> = emptyList()
)

data class AiSettings(
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val dailyNewLimit: Int = 20,
    val webSearchEnabled: Boolean = true,
    val bochaApiKey: String = ""
)

data class BankState(
    val questions: List<Question> = emptyList(),
    val progress: Map<String, CardProgress> = emptyMap(),
    val dailyStats: Map<String, DailyStat> = emptyMap(),
    /** 按题目 ID 保存的记忆提示；独立于题目导入内容，重新导入题目时不会丢失。 */
    val memoryNotes: Map<String, String> = emptyMap(),
    /** 每个牌组自己的学习设置；没有登记的牌组使用默认值。 */
    val deckSettings: Map<String, DeckStudySettings> = emptyMap()
)
