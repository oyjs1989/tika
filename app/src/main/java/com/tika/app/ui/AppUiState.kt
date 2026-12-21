package com.tika.app.ui

import com.tika.app.engine.DayActivity
import com.tika.app.engine.DeckSummary
import com.tika.app.engine.TodaySummary
import com.tika.app.model.AiSettings
import com.tika.app.model.CardProgress
import com.tika.app.model.ChatMessage
import com.tika.app.model.DailyStat
import com.tika.app.model.GENERAL_CHAT_SESSION
import com.tika.app.model.Question

enum class Tab {
    TODAY, DECKS, AI, SETTINGS
}

data class AiQuestionContext(
    val questionId: String,
    val title: String,
    val body: String,
    val deck: String = ""
)

data class ReviewSession(
    val deck: String?,
    val queue: List<String>,
    val index: Int = 0,
    val graded: Int = 0,
    val objectiveAnswered: Int = 0,
    val objectiveCorrect: Int = 0,
    val startedAt: Long = 0L,
    val returnTab: Tab = Tab.TODAY,
    val returnDeck: String? = null
) {
    val currentId: String? get() = queue.getOrNull(index)
    val finished: Boolean get() = index >= queue.size
    val remaining: Int get() = (queue.size - index).coerceAtLeast(0)
}

data class ImportSummary(
    val files: Int,
    val added: Int,
    val updated: Int,
    val skipped: Int,
    val errors: List<String>
)

data class AiTestState(
    val loading: Boolean = false,
    val success: Boolean? = null,
    val message: String = ""
)

data class AppUiState(
    val loading: Boolean = true,
    val questions: List<Question> = emptyList(),
    val progress: Map<String, CardProgress> = emptyMap(),
    val dailyStats: Map<String, DailyStat> = emptyMap(),
    val memoryNotes: Map<String, String> = emptyMap(),
    val settings: AiSettings = AiSettings(),
    val chat: List<ChatMessage> = emptyList(),
    val chatSessions: Map<String, List<ChatMessage>> = emptyMap(),
    val chatSessionKey: String = GENERAL_CHAT_SESSION,
    val decks: List<DeckSummary> = emptyList(),
    val today: TodaySummary = TodaySummary(),
    val weekly: List<DayActivity> = emptyList(),
    val aiContext: AiQuestionContext? = null,
    val aiLoading: Boolean = false,
    val aiSearching: Boolean = false,
    val webSearchIssue: String? = null,
    val aiTest: AiTestState = AiTestState(),
    val tab: Tab = Tab.TODAY,
    val openDeck: String? = null,
    val session: ReviewSession? = null,
    val showReview: Boolean = false,
    val importing: Boolean = false,
    val importSummary: ImportSummary? = null,
    val message: String? = null
)
