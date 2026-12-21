package com.tika.app

import com.tika.app.engine.Scheduler
import com.tika.app.engine.StudyPlanner
import com.tika.app.model.CardProgress
import com.tika.app.model.DailyStat
import com.tika.app.model.Question
import com.tika.app.model.QuestionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class StudyPlannerTest {
    private val now = Instant.parse("2026-01-15T10:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone)

    private fun q(id: String, deck: String = "A") = Question(
        id = id,
        deck = deck,
        type = QuestionType.FILL,
        stem = "题目 $id",
        answerText = "答案"
    )

    private fun reviewed(
        id: String,
        dueAt: Long,
        intervalDays: Double = 3.0,
        firstReviewedAt: Long = now - 30 * Scheduler.DAY_MS,
        lastReviewedAt: Long = now - 2 * Scheduler.DAY_MS
    ) = CardProgress(
        questionId = id,
        dueAt = dueAt,
        intervalDays = intervalDays,
        ease = 2.5,
        reps = 3,
        lapses = 0,
        firstReviewedAt = firstReviewedAt,
        lastReviewedAt = lastReviewedAt
    )

    @Test
    fun buildQueuePutsDueFirstThenNewWithinDailyLimit() {
        val questions = listOf(q("q1"), q("q2"), q("q3"), q("q4", "B"))
        val progress = mapOf(
            "q1" to reviewed("q1", dueAt = now - 1_000),
            "q2" to reviewed("q2", dueAt = now + 1_000)
        )
        val queue = StudyPlanner.buildQueue(
            questions = questions,
            progress = progress,
            dailyNewLimit = 2,
            deck = null,
            now = now,
            zone = zone,
            shuffleSeed = 7
        )
        assertEquals("q1", queue.first())
        assertEquals(3, queue.size)
        assertEquals(setOf("q3", "q4"), queue.drop(1).toSet())
        assertFalse(queue.contains("q2"))
        assertEquals(
            queue,
            StudyPlanner.buildQueue(questions, progress, 2, null, now, zone, shuffleSeed = 7)
        )

        val deckA = StudyPlanner.buildQueue(questions, progress, 2, "A", now, zone, shuffleSeed = 7)
        assertEquals(listOf("q1", "q3"), deckA)

        val noNew = StudyPlanner.buildQueue(questions, progress, 0, null, now, zone, shuffleSeed = 7)
        assertEquals(listOf("q1"), noNew)
    }

    @Test
    fun buildQueueOrdersDueCardsByDueTime() {
        val questions = listOf(q("q1"), q("q2"))
        val progress = mapOf(
            "q1" to reviewed("q1", dueAt = now - 1_000),
            "q2" to reviewed("q2", dueAt = now - 5_000)
        )
        val queue = StudyPlanner.buildQueue(questions, progress, 0, null, now, zone, shuffleSeed = 1)
        assertEquals(listOf("q2", "q1"), queue)
    }

    @Test
    fun buildQueueRespectsNewCardsAlreadyIntroducedToday() {
        val questions = listOf(q("q1"), q("q2"), q("q3"), q("q4", "B"))
        val baseProgress = mapOf(
            "q1" to reviewed("q1", dueAt = now - 1_000),
            "q2" to reviewed("q2", dueAt = now + 1_000)
        )
        val introduced = baseProgress + (
            "q3" to CardProgress(
                questionId = "q3",
                dueAt = now + 10 * Scheduler.MINUTE_MS,
                intervalDays = 0.0,
                ease = 2.35,
                reps = 1,
                firstReviewedAt = now - 60_000,
                lastReviewedAt = now - 60_000
            )
            )

        val noSlots = StudyPlanner.buildQueue(questions, introduced, 1, null, now, zone, shuffleSeed = 7)
        assertEquals(listOf("q1"), noSlots)

        val oneSlot = StudyPlanner.buildQueue(questions, introduced, 2, null, now, zone, shuffleSeed = 7)
        assertEquals(listOf("q1", "q4"), oneSlot)
    }

    @Test
    fun introducedTodayCountsOnlyCurrentLocalDay() {
        val start = StudyPlanner.startOfDay(now, zone)
        val progress = listOf(
            CardProgress("a", firstReviewedAt = start),
            CardProgress("b", firstReviewedAt = start - 1),
            CardProgress("c", firstReviewedAt = start + Scheduler.DAY_MS - 1),
            CardProgress("d", firstReviewedAt = 0)
        )
        assertEquals(2, StudyPlanner.newIntroducedOn(progress, now, zone))
    }

    @Test
    fun todaySummaryAggregatesDueNewMasteredAndDailyStats() {
        val questions = listOf(q("q1"), q("q2"), q("q3"), q("q4"))
        val progress = mapOf(
            "q1" to reviewed(
                "q1",
                dueAt = now - 1,
                intervalDays = 30.0,
                firstReviewedAt = now - 40 * Scheduler.DAY_MS,
                lastReviewedAt = now - 2 * Scheduler.DAY_MS
            ),
            "q2" to reviewed(
                "q2",
                dueAt = now + Scheduler.DAY_MS,
                intervalDays = 5.0,
                firstReviewedAt = now - 40 * Scheduler.DAY_MS,
                lastReviewedAt = now - 2 * Scheduler.DAY_MS
            ),
            "q4" to reviewed(
                "q4",
                dueAt = now - 1,
                intervalDays = 2.0,
                firstReviewedAt = now - 40 * Scheduler.DAY_MS,
                lastReviewedAt = now - 2 * Scheduler.DAY_MS
            )
        )
        val stats = mapOf(
            today.toString() to DailyStat(reviews = 5, correct = 4),
            today.minusDays(1).toString() to DailyStat(reviews = 3, correct = 2),
            today.minusDays(2).toString() to DailyStat(reviews = 2, correct = 2)
        )

        val summary = StudyPlanner.todaySummary(
            questions = questions,
            progress = progress,
            dailyStats = stats,
            dailyNewLimit = 2,
            now = now,
            zone = zone
        )
        assertEquals(4, summary.totalQuestions)
        assertEquals(1, summary.masteredTotal)
        assertEquals(2, summary.dueReviews)
        assertEquals(1, summary.newRemaining)
        assertEquals(3, summary.available)
        assertEquals(5, summary.reviewedToday)
        assertEquals(4, summary.correctToday)
        assertEquals(3, summary.streak)
    }

    @Test
    fun currentStreakCountsThroughTodayOrYesterday() {
        val stats = mapOf(
            today.toString() to DailyStat(reviews = 1),
            today.minusDays(1).toString() to DailyStat(reviews = 2),
            today.minusDays(2).toString() to DailyStat(reviews = 3),
            today.minusDays(4).toString() to DailyStat(reviews = 5)
        )
        assertEquals(3, StudyPlanner.currentStreak(stats, now, zone))

        val yesterdayOnly = mapOf(
            today.minusDays(1).toString() to DailyStat(reviews = 1),
            today.minusDays(2).toString() to DailyStat(reviews = 1)
        )
        assertEquals(2, StudyPlanner.currentStreak(yesterdayOnly, now, zone))

        val gap = mapOf(
            today.toString() to DailyStat(reviews = 1),
            today.minusDays(2).toString() to DailyStat(reviews = 9)
        )
        assertEquals(1, StudyPlanner.currentStreak(gap, now, zone))
        assertEquals(0, StudyPlanner.currentStreak(emptyMap(), now, zone))
    }

    @Test
    fun weeklyActivityEndsTodayWithSevenDays() {
        val stats = mapOf(
            today.toString() to DailyStat(reviews = 4),
            today.minusDays(2).toString() to DailyStat(reviews = 2)
        )
        val days = StudyPlanner.weeklyActivity(stats, now, zone)
        assertEquals(7, days.size)
        assertTrue(days.last().isToday)
        assertEquals(today, days.last().date)
        assertEquals(4, days.last().reviews)
        assertEquals("四", days.last().weekdayLabel)
        assertEquals(2, days[4].reviews)
        assertEquals(0, days[5].reviews)
        assertEquals(0, days.first().reviews)
    }

    @Test
    fun deckSummariesPreserveDeckOrderAndCounts() {
        val questions = listOf(q("q1"), q("q2"), q("q3"), q("q4", "B"))
        val progress = mapOf(
            "q1" to reviewed("q1", dueAt = now - 1, intervalDays = 30.0),
            "q3" to reviewed("q3", dueAt = now + Scheduler.DAY_MS, intervalDays = 5.0)
        )
        val summaries = StudyPlanner.deckSummaries(questions, progress, now)
        assertEquals(2, summaries.size)
        assertEquals("A", summaries[0].name)
        assertEquals(3, summaries[0].total)
        assertEquals(1, summaries[0].due)
        assertEquals(1, summaries[0].new)
        assertEquals(1, summaries[0].mastered)
        assertEquals("B", summaries[1].name)
        assertEquals(1, summaries[1].total)
        assertEquals(0, summaries[1].due)
        assertEquals(1, summaries[1].new)
        assertEquals(0, summaries[1].mastered)
    }

    @Test
    fun buildQueueForUnknownDeckIsEmpty() {
        val questions = listOf(q("q1"))
        val queue = StudyPlanner.buildQueue(
            questions = questions,
            progress = emptyMap(),
            dailyNewLimit = 10,
            deck = "不存在",
            now = now,
            zone = zone
        )
        assertTrue(queue.isEmpty())
    }
}
