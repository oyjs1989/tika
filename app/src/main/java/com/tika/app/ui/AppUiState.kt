package com.tika.app.ui

import com.tika.app.engine.DayActivity
import com.tika.app.engine.DeckSummary
import com.tika.app.engine.TodaySummary
import com.tika.app.model.AiSettings
import com.tika.app.model.CardProgress
import com.tika.app.model.ChatMessage
import com.tika.app.model.DailyStat
import com.tika.app.model.DeckStudySettings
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
    val groups: List<List<String>>,
    val tag: String? = null,
    val groupIndex: Int = 0,
    val position: Int = 0,
    val graded: Int = 0,
    val objectiveAnswered: Int = 0,
    val objectiveCorrect: Int = 0,
    val startedAt: Long = 0L,
    val returnTab: Tab = Tab.TODAY,
    val returnDeck: String? = null
) {
    val currentGroup: List<String>? get() = groups.getOrNull(groupIndex)
    val currentId: String? get() = currentGroup?.getOrNull(position)
    val finished: Boolean get() = groupIndex >= groups.size
    val groupCount: Int get() = groups.size
    val groupNumber: Int get() = (groupIndex + 1).coerceAtMost(groups.size.coerceAtLeast(1))
    val groupSize: Int get() = currentGroup?.size ?: 0
    val groupPosition: Int get() = (position + 1).coerceAtMost(groupSize.coerceAtLeast(1))
    val remaining: Int get() {
        if (finished) return 0
        var count = (currentGroup?.size ?: 0) - position
        for (i in groupIndex + 1 until groups.size) count += groups[i].size
        return count.coerceAtLeast(0)
    }
    val allIds: List<String> get() = groups.flatten()

    /**
     * 处理完当前卡：重来 / 学习步中的困难回到当前组末尾；
     * 当前组全部通过后才进入下一组。
     */
    fun advance(questionId: String, reinsert: Boolean): ReviewSession {
        if (finished) return this
        val current = groups[groupIndex].toMutableList()
        if (reinsert) current += questionId
        val nextGroups = groups.toMutableList()
        nextGroups[groupIndex] = current
        var nextPosition = position + 1
        var nextGroup = groupIndex
        if (nextPosition >= current.size) {
            nextGroup = groupIndex + 1
            nextPosition = 0
        }
        return copy(groups = nextGroups, groupIndex = nextGroup, position = nextPosition)
    }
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
    val deckSettings: Map<String, DeckStudySettings> = emptyMap(),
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
