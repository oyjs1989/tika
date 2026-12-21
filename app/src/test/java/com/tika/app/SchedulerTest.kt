package com.tika.app

import com.tika.app.engine.Grade
import com.tika.app.engine.Scheduler
import com.tika.app.model.CardProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulerTest {
    private val now = 1_700_000_000_000L

    @Test
    fun newCardGoodSchedulesTenMinuteLearningStep() {
        val next = Scheduler.schedule(CardProgress("q"), Grade.GOOD, now)
        assertEquals(0.0, next.intervalDays, 1e-9)
        assertEquals(now + 10 * Scheduler.MINUTE_MS, next.dueAt)
        assertEquals(now, next.firstReviewedAt)
        assertEquals(now, next.lastReviewedAt)
        assertEquals(1, next.reps)
        assertEquals(2.5, next.ease, 1e-9)
        assertEquals(0, next.lapses)
    }

    @Test
    fun secondGoodAfterLearningStepGraduatesToOneDay() {
        val first = Scheduler.schedule(CardProgress("q"), Grade.GOOD, now)
        val second = Scheduler.schedule(first, Grade.GOOD, now + 10 * Scheduler.MINUTE_MS)
        assertEquals(1.0, second.intervalDays, 1e-9)
        assertEquals(now + 10 * Scheduler.MINUTE_MS + Scheduler.DAY_MS, second.dueAt)
        assertEquals(2, second.reps)
    }

    @Test
    fun newCardEasySchedulesFourDays() {
        val next = Scheduler.schedule(CardProgress("q"), Grade.EASY, now)
        assertEquals(4.0, next.intervalDays, 1e-9)
        assertEquals(now + 4 * Scheduler.DAY_MS, next.dueAt)
        assertEquals(2.65, next.ease, 1e-9)
    }

    @Test
    fun newCardAgainSchedulesOneMinute() {
        val next = Scheduler.schedule(CardProgress("q"), Grade.AGAIN, now)
        assertEquals(0.0, next.intervalDays, 1e-9)
        assertEquals(now + Scheduler.MINUTE_MS, next.dueAt)
        assertEquals(2.3, next.ease, 1e-9)
        assertEquals(0, next.lapses)
    }

    @Test
    fun againOnLearningCardReturnsToMinuteStep() {
        val previous = CardProgress(
            questionId = "q",
            dueAt = now,
            intervalDays = 0.0,
            ease = 2.3,
            reps = 2,
            lapses = 1,
            firstReviewedAt = now - 3 * Scheduler.DAY_MS,
            lastReviewedAt = now - 10 * Scheduler.MINUTE_MS
        )
        val next = Scheduler.schedule(previous, Grade.AGAIN, now)
        assertEquals(0.0, next.intervalDays, 1e-9)
        assertEquals(now + Scheduler.MINUTE_MS, next.dueAt)
        assertEquals(1, next.lapses)
        assertEquals(3, next.reps)
    }

    @Test
    fun newCardHardReturnsToLearningStep() {
        val next = Scheduler.schedule(CardProgress("q"), Grade.HARD, now)
        assertEquals(0.0, next.intervalDays, 1e-9)
        assertEquals(now + 5 * Scheduler.MINUTE_MS, next.dueAt)
        assertEquals(2.35, next.ease, 1e-9)
    }

    @Test
    fun againOnReviewResetsToTenMinutesAndLapses() {
        val previous = CardProgress(
            questionId = "q",
            dueAt = now - 1_000,
            intervalDays = 10.0,
            ease = 2.5,
            reps = 4,
            lapses = 1,
            firstReviewedAt = now - 100 * Scheduler.DAY_MS,
            lastReviewedAt = now - 1_000
        )
        val next = Scheduler.schedule(previous, Grade.AGAIN, now)
        assertEquals(0.0, next.intervalDays, 1e-9)
        assertEquals(now + 10 * Scheduler.MINUTE_MS, next.dueAt)
        assertEquals(2.3, next.ease, 1e-9)
        assertEquals(2, next.lapses)
        assertEquals(previous.firstReviewedAt, next.firstReviewedAt)
        assertEquals(now, next.lastReviewedAt)
        assertEquals(5, next.reps)
    }

    @Test
    fun hardOnReviewGrowsIntervalSlowly() {
        val previous = CardProgress(
            questionId = "q",
            intervalDays = 10.0,
            ease = 2.5,
            reps = 3,
            firstReviewedAt = now - 100 * Scheduler.DAY_MS,
            lastReviewedAt = now - Scheduler.DAY_MS
        )
        val next = Scheduler.schedule(previous, Grade.HARD, now)
        assertEquals(12.0, next.intervalDays, 1e-9)
        assertEquals(now + (12.0 * Scheduler.DAY_MS).toLong(), next.dueAt)
        assertEquals(2.35, next.ease, 1e-9)
        assertEquals(previous.lapses, next.lapses)
    }

    @Test
    fun goodOnReviewGrowsByEase() {
        val previous = CardProgress(
            questionId = "q",
            intervalDays = 10.0,
            ease = 2.5,
            reps = 3,
            firstReviewedAt = now - 100 * Scheduler.DAY_MS,
            lastReviewedAt = now - Scheduler.DAY_MS
        )
        val next = Scheduler.schedule(previous, Grade.GOOD, now)
        assertEquals(25.0, next.intervalDays, 1e-9)
        assertEquals(now + (25.0 * Scheduler.DAY_MS).toLong(), next.dueAt)
        assertEquals(2.5, next.ease, 1e-9)
    }

    @Test
    fun goodAfterAgainGraduatesToOneDay() {
        val previous = CardProgress(
            questionId = "q",
            dueAt = now,
            intervalDays = 0.0,
            ease = 2.3,
            reps = 5,
            lapses = 2,
            firstReviewedAt = now - 3 * Scheduler.DAY_MS,
            lastReviewedAt = now - 10 * Scheduler.MINUTE_MS
        )
        val next = Scheduler.schedule(previous, Grade.GOOD, now)
        assertEquals(1.0, next.intervalDays, 1e-9)
        assertEquals(now + Scheduler.DAY_MS, next.dueAt)
        assertEquals(previous.firstReviewedAt, next.firstReviewedAt)
    }

    @Test
    fun easeHasFloor() {
        val previous = CardProgress(
            questionId = "q",
            intervalDays = 10.0,
            ease = 1.35,
            firstReviewedAt = now - 20 * Scheduler.DAY_MS,
            lastReviewedAt = now - Scheduler.DAY_MS
        )
        val again = Scheduler.schedule(previous, Grade.AGAIN, now)
        assertEquals(1.3, again.ease, 1e-9)
        val hard = Scheduler.schedule(previous.copy(intervalDays = 10.0), Grade.HARD, now)
        assertEquals(1.3, hard.ease, 1e-9)
    }

    @Test
    fun formatsDurationsForButtonsAndPreviews() {
        assertEquals("10 分钟", Scheduler.formatDuration(10 * Scheduler.MINUTE_MS))
        assertEquals("45 分钟", Scheduler.formatDuration(45 * Scheduler.MINUTE_MS))
        assertEquals("1 小时", Scheduler.formatDuration(90 * Scheduler.MINUTE_MS))
        assertEquals("1 天", Scheduler.formatDuration(Scheduler.DAY_MS))
        assertEquals("4 天", Scheduler.formatDuration(4 * Scheduler.DAY_MS))
        assertEquals("1.2 天", Scheduler.formatDuration((1.2 * Scheduler.DAY_MS).toLong()))
        assertEquals("1 个月", Scheduler.formatDuration(30 * Scheduler.DAY_MS))
        assertEquals("1 年", Scheduler.formatDuration(365 * Scheduler.DAY_MS))
        assertEquals("1 分钟", Scheduler.previewLabel(null, Grade.AGAIN, now))
        assertEquals("5 分钟", Scheduler.previewLabel(null, Grade.HARD, now))
        assertEquals("10 分钟", Scheduler.previewLabel(null, Grade.GOOD, now))
        assertEquals("4 天", Scheduler.previewLabel(null, Grade.EASY, now))
    }

    @Test
    fun dueAndMasteredHelpers() {
        val due = CardProgress("q", dueAt = now, lastReviewedAt = now - 1, intervalDays = 22.0)
        val notDue = due.copy(dueAt = now + 1)
        assertTrue(Scheduler.isDue(due, now))
        assertFalse(Scheduler.isDue(notDue, now))
        assertTrue(Scheduler.isMastered(due))
        assertFalse(Scheduler.isMastered(due.copy(intervalDays = 20.99)))
        assertTrue(Scheduler.isNew(CardProgress("q")))
        assertTrue(Scheduler.isNew(null))
        assertFalse(Scheduler.isNew(due))
    }
}
