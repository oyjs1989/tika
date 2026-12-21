package com.tika.app.engine

import com.tika.app.model.CardProgress
import com.tika.app.model.DailyStat
import com.tika.app.model.DeckStudySettings
import com.tika.app.model.Question
import com.tika.app.model.settingsFor
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

data class DeckSummary(
    val name: String,
    val total: Int,
    val due: Int,
    val new: Int,
    val mastered: Int,
    val newRemaining: Int = 0
)

data class TodaySummary(
    val totalQuestions: Int = 0,
    val masteredTotal: Int = 0,
    val dueReviews: Int = 0,
    val newRemaining: Int = 0,
    val available: Int = 0,
    val reviewedToday: Int = 0,
    val correctToday: Int = 0,
    val streak: Int = 0
)

data class DayActivity(
    val date: LocalDate,
    val reviews: Int,
    val isToday: Boolean,
    val weekdayLabel: String
)

object StudyPlanner {
    fun startOfDay(now: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()

    fun todayKey(now: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()

    fun newIntroducedOn(progress: Collection<CardProgress>, now: Long, zone: ZoneId): Int {
        val start = startOfDay(now, zone)
        val nextDay = Instant.ofEpochMilli(start).atZone(zone).toLocalDate().plusDays(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()
        return progress.count { it.firstReviewedAt >= start && it.firstReviewedAt < nextDay }
    }

    /**
     * 先安排已到期复习卡，再按每个牌组自己的每日新题上限加入新卡。
     * 返回卡片 ID 队列，顺序稳定，便于测试。
     */
    fun buildQueue(
        questions: List<Question>,
        progress: Map<String, CardProgress>,
        deckSettings: Map<String, DeckStudySettings>,
        deck: String?,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        shuffleSeed: Long = now,
        tag: String? = null
    ): List<String> {
        val deckScoped = if (deck == null) questions else questions.filter { it.deck == deck }
        val scoped = deckScoped.filter { tag == null || tag in it.tags }
        val due = scoped
            .mapNotNull { question ->
                val item = progress[question.id]
                if (item != null && Scheduler.isDue(item, now)) question.id to item.dueAt else null
            }
            .sortedWith(compareBy<Pair<String, Long>> { it.second }.thenBy { it.first })
            .map { it.first }

        val newQuota = deckScoped
            .map { it.deck }
            .distinct()
            .associateWith { deckName ->
                val items = deckScoped.filter { it.deck == deckName }
                val introduced = newIntroducedOn(
                    items.mapNotNull { progress[it.id] },
                    now,
                    zone
                )
                (deckSettings.settingsFor(deckName).dailyNewLimit - introduced).coerceAtLeast(0)
            }
            .toMutableMap()

        val newCards = scoped
            .filter { question -> Scheduler.isNew(progress[question.id]) }
            .shuffled(Random(shuffleSeed))
            .mapNotNull { question ->
                val remaining = newQuota[question.deck] ?: 0
                if (remaining > 0) {
                    newQuota[question.deck] = remaining - 1
                    question.id
                } else {
                    null
                }
            }

        return due + newCards
    }

    /**
     * 把一次复习的卡片队列按牌组和各自「每组卡片数」切成小组。
     * 同一牌组的相对顺序保持不变；不同牌组的组不会混在一起。
     */
    fun buildGroups(
        queue: List<String>,
        questions: List<Question>,
        deckSettings: Map<String, DeckStudySettings>
    ): List<List<String>> {
        if (queue.isEmpty()) return emptyList()
        val deckById = questions.associate { it.id to it.deck }
        val byDeck = LinkedHashMap<String, MutableList<String>>()
        queue.forEach { id ->
            val deckName = deckById[id] ?: return@forEach
            byDeck.getOrPut(deckName) { mutableListOf() }.add(id)
        }
        return byDeck.flatMap { (deckName, ids) ->
            ids.chunked(deckSettings.settingsFor(deckName).groupSize)
        }
    }

    fun deckSummaries(
        questions: List<Question>,
        progress: Map<String, CardProgress>,
        now: Long,
        deckSettings: Map<String, DeckStudySettings> = emptyMap(),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<DeckSummary> =
        questions.groupBy { it.deck }.map { (name, items) ->
            val itemsProgress = items.map { progress[it.id] }
            val newCount = itemsProgress.count { Scheduler.isNew(it) }
            val introducedToday = newIntroducedOn(itemsProgress.filterNotNull(), now, zone)
            val newRemaining = (deckSettings.settingsFor(name).dailyNewLimit - introducedToday)
                .coerceAtLeast(0)
                .coerceAtMost(newCount)
            DeckSummary(
                name = name,
                total = items.size,
                due = itemsProgress.count { Scheduler.isDue(it, now) },
                new = newCount,
                mastered = itemsProgress.count { Scheduler.isMastered(it) },
                newRemaining = newRemaining
            )
        }

    fun currentStreak(dailyStats: Map<String, DailyStat>, now: Long, zone: ZoneId): Int {
        var date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        if ((dailyStats[date.toString()]?.reviews ?: 0) == 0) {
            date = date.minusDays(1)
        }
        var streak = 0
        while ((dailyStats[date.toString()]?.reviews ?: 0) > 0) {
            streak += 1
            date = date.minusDays(1)
        }
        return streak
    }

    fun todaySummary(
        questions: List<Question>,
        progress: Map<String, CardProgress>,
        dailyStats: Map<String, DailyStat>,
        deckSettings: Map<String, DeckStudySettings>,
        now: Long,
        zone: ZoneId
    ): TodaySummary {
        val summaries = deckSummaries(questions, progress, now, deckSettings, zone)
        val newRemaining = summaries.sumOf { it.newRemaining }
        val dueReviews = questions.count { Scheduler.isDue(progress[it.id], now) }
        val today = dailyStats[todayKey(now, zone)] ?: DailyStat()
        return TodaySummary(
            totalQuestions = questions.size,
            masteredTotal = questions.count { Scheduler.isMastered(progress[it.id]) },
            dueReviews = dueReviews,
            newRemaining = newRemaining,
            available = dueReviews + newRemaining,
            reviewedToday = today.reviews,
            correctToday = today.correct,
            streak = currentStreak(dailyStats, now, zone)
        )
    }

    fun weeklyActivity(
        dailyStats: Map<String, DailyStat>,
        now: Long,
        zone: ZoneId,
        days: Int = 7
    ): List<DayActivity> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (days - 1 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            DayActivity(
                date = date,
                reviews = dailyStats[date.toString()]?.reviews ?: 0,
                isToday = offset == 0,
                weekdayLabel = weekdayLabel(date.dayOfWeek)
            )
        }
    }

    private fun weekdayLabel(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "一"
        DayOfWeek.TUESDAY -> "二"
        DayOfWeek.WEDNESDAY -> "三"
        DayOfWeek.THURSDAY -> "四"
        DayOfWeek.FRIDAY -> "五"
        DayOfWeek.SATURDAY -> "六"
        DayOfWeek.SUNDAY -> "日"
    }
}
