package com.tika.app.model

enum class ChatRole(val wire: String) {
    USER("user"),
    ASSISTANT("assistant");

    companion object {
        fun fromWire(raw: String?): ChatRole? = entries.firstOrNull { it.wire == raw }
    }
}

data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val content: String,
    val isError: Boolean = false,
    val createdAt: Long = 0L
)

data class AiSettings(
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val dailyNewLimit: Int = 20
)

data class BankState(
    val questions: List<Question> = emptyList(),
    val progress: Map<String, CardProgress> = emptyMap(),
    val dailyStats: Map<String, DailyStat> = emptyMap()
)
