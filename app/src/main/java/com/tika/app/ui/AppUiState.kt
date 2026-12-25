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
import com.tika.app.model.ReminderSettings

enum class Tab {
    TODAY, DECKS, AI, SETTINGS
}

data class AiQuestionContext(
    val questionId: String,
    val title: String,
    val body: String,
    val deck: String = ""
)

/** 外层（今日 / 题库 / AI）的复习范围；牌组内则使用牌组名作为范围键。 */
const val ALL_DECKS_REVIEW_SCOPE = ""

fun reviewScopeKey(deck: String?): String = deck ?: ALL_DECKS_REVIEW_SCOPE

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
    /** 当前这张卡开始显示的时间；用于统计作答耗时，暂停/继续时重置。 */
    val currentShownAt: Long = 0L,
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

    /**
     * 从暂停队列中移除一张已经在其它复习范围里评过分的卡片，
     * 避免恢复这个队列时把同一张卡再做一遍。
     */
    fun without(questionId: String): ReviewSession {
        if (groups.none { questionId in it }) return this
        if (finished) {
            val remaining = groups.map { it.filterNot { id -> id == questionId } }
                .filter { it.isNotEmpty() }
            return copy(groups = remaining, groupIndex = remaining.size, position = 0)
        }

        val newGroups = mutableListOf<List<String>>()
        var currentGroupNewIndex = -1
        var currentPosition = 0
        var resolved = false

        groups.forEachIndexed { index, group ->
            val cleaned = if (questionId in group) {
                group.filterNot { id -> id == questionId }
            } else {
                group
            }
            when {
                index < groupIndex -> if (cleaned.isNotEmpty()) newGroups.add(cleaned)

                index == groupIndex -> if (cleaned.isEmpty()) {
                    // 当前组只有这一张卡；改为从后续组继续。
                } else {
                    currentGroupNewIndex = newGroups.size
                    currentPosition = position - group.take(position).count { it == questionId }
                    newGroups.add(cleaned)
                    resolved = true
                }

                else -> if (cleaned.isNotEmpty()) {
                    if (!resolved) {
                        currentGroupNewIndex = newGroups.size
                        currentPosition = 0
                        resolved = true
                    }
                    newGroups.add(cleaned)
                }
            }
        }

        if (!resolved) {
            return copy(groups = newGroups, groupIndex = newGroups.size, position = 0)
        }
        if (currentPosition >= newGroups[currentGroupNewIndex].size) {
            val next = currentGroupNewIndex + 1
            return copy(
                groups = newGroups,
                groupIndex = if (next < newGroups.size) next else newGroups.size,
                position = 0
            )
        }
        return copy(groups = newGroups, groupIndex = currentGroupNewIndex, position = currentPosition)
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
    val reminder: ReminderSettings = ReminderSettings(),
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
    /** 每个复习范围（全部牌组 / 某个牌组）各自保留的复习队列。 */
    val reviewSessions: Map<String, ReviewSession> = emptyMap(),
    /** 当前正在展示（或暂停）的复习范围键；为 null 表示当前没有活动复习。 */
    val activeReviewKey: String? = null,
    val showReview: Boolean = false,
    /** 最近一次评分可撤销（复习底栏的撤销入口）；新会话/退出/清数据时作废。 */
    val canUndoGrade: Boolean = false,
    val importing: Boolean = false,
    val importSummary: ImportSummary? = null,
    val message: String? = null
) {
    val session: ReviewSession? get() = activeReviewKey?.let { reviewSessions[it] }

    /**
     * 当前界面范围对应的暂停队列：外层只返回「全部牌组」，牌组详情只返回该牌组。
     * 不同范围的队列互不串用。
     */
    fun pausedSessionFor(deck: String?): ReviewSession? =
        reviewSessions[reviewScopeKey(deck)]?.takeIf { !it.finished }
}
