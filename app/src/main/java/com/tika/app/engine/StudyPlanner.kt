package com.tika.app.engine

import com.tika.app.model.CardProgress
import com.tika.app.model.DailyStat
import com.tika.app.model.Question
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
    val mastered: Int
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
     * 先安排已到期复习卡，再按每日新题上限加入新卡。
     * 返回卡片 ID 队列，顺序稳定，便于测试。
     */
    fun buildQueue(
        questions: List<Question>,
        progress: Map<String, CardProgress>,
        dailyNewLimit: Int,
        deck: String?,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        shuffleSeed: Long = now
    ): List<String> {
        val scoped = if (deck == null) questions else questions.filter { it.deck == deck }
        val due = scoped
            .mapNotNull { question ->
                val item = progress[question.id]
                if (item != null && Scheduler.isDue(item, now)) question.id to item.dueAt else null
            }
            .sortedWith(compareBy<Pair<String, Long>> { it.second }.thenBy { it.first })
            .map { it.first }

        val remainingNew = (dailyNewLimit - newIntroducedOn(progress.values, now, zone)).coerceAtLeast(0)
        val newCards = scoped
            .filter { question -> Scheduler.isNew(progress[question.id]) }
            .shuffled(Random(shuffleSeed))
            .take(remainingNew)
            .map { it.id }

        return due + newCards
    }

    fun deckSummaries(
        questions: List<Question>,
        progress: Map<String, CardProgress>,
        now: Long
    ): List<DeckSummary> =
        questions.groupBy { it.deck }.map { (name, items) ->
            val itemsProgress = items.map { progress[it.id] }
            DeckSummary(
                name = name,
                total = items.size,
                due = itemsProgress.count { Scheduler.isDue(it, now) },
                new = itemsProgress.count { Scheduler.isNew(it) },
                mastered = itemsProgress.count { Scheduler.isMastered(it) }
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
        dailyNewLimit: Int,
        now: Long,
        zone: ZoneId
    ): TodaySummary {
        val newRaw = questions.count { Scheduler.isNew(progress[it.id]) }
        val introduced = newIntroducedOn(progress.values, now, zone)
        val newRemaining = (dailyNewLimit - introduced).coerceAtLeast(0).coerceAtMost(newRaw)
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
