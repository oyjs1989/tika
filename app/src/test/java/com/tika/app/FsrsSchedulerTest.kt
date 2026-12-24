package com.tika.app

import com.tika.app.engine.FsrsScheduler
import com.tika.app.engine.Grade
import com.tika.app.model.CardProgress
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class FsrsSchedulerTest {
    private val t0 = Instant.parse("2026-01-01T00:00:00Z").toEpochMilli()
    private val minute = 60_000L
    private val day = 86_400_000L

    private fun schedule(previous: CardProgress, grade: Grade, now: Long) =
        FsrsScheduler.schedule(
            previous = previous,
            grade = grade,
            now = now,
            desiredRetention = 0.9,
            enableFuzzing = false
        )

    @Test
    fun newCardGoodStartsLearningStep() {
        val next = schedule(CardProgress("q"), Grade.GOOD, t0)
        assertEquals(1, next.fsrsState)
        assertEquals(1, next.fsrsStep)
        assertEquals(t0 + 10 * minute, next.dueAt)
        assertEquals(10.0 / 1440.0, next.intervalDays, 1e-9)
        assertEquals(2.3065, next.stability, 1e-6)
        assertEquals(2.118104, next.difficulty, 1e-6)
        assertEquals(1, next.reps)
        assertEquals(0, next.lapses)
        assertEquals(t0, next.firstReviewedAt)
        assertEquals(t0, next.lastReviewedAt)
    }

    @Test
    fun goodAtSecondLearningStepGraduatesToReview() {
        val first = schedule(CardProgress("q"), Grade.GOOD, t0)
        val second = schedule(first, Grade.GOOD, t0 + 10 * minute)
        assertEquals(2, second.fsrsState)
        assertEquals(0, second.fsrsStep)
        assertEquals(t0 + 2 * day + 10 * minute, second.dueAt)
        assertEquals(2.0, second.intervalDays, 1e-9)
        assertEquals(2.3065, second.stability, 1e-6)
        assertEquals(2.111214, second.difficulty, 1e-6)
        assertEquals(2, second.reps)
    }

    @Test
    fun reviewSequenceMatchesOfficialFsrs6Reference() {
        var card = schedule(CardProgress("q"), Grade.GOOD, t0)
        card = schedule(card, Grade.GOOD, t0 + 10 * minute)
        card = schedule(card, Grade.GOOD, t0 + 2 * day + 10 * minute)
        assertEquals(11.0, card.intervalDays, 1e-9)
        assertEquals(t0 + 13 * day + 10 * minute, card.dueAt)
        assertEquals(10.971048, card.stability, 1e-6)
        assertEquals(2.104331, card.difficulty, 1e-6)

        card = schedule(card, Grade.GOOD, t0 + 12 * day + 10 * minute)
        assertEquals(44.0, card.intervalDays, 1e-9)
        assertEquals(43.966005, card.stability, 1e-6)
        assertEquals(2.097455, card.difficulty, 1e-6)

        card = schedule(card, Grade.GOOD, t0 + 102 * day + 10 * minute)
        assertEquals(223.0, card.intervalDays, 1e-9)
        assertEquals(223.289097, card.stability, 1e-6)
        assertEquals(2.090586, card.difficulty, 1e-6)
    }

    @Test
    fun againOnReviewGoesToRelearningAndCountsLapse() {
        var card = schedule(CardProgress("q"), Grade.GOOD, t0)
        card = schedule(card, Grade.GOOD, t0 + 10 * minute)
        card = schedule(card, Grade.GOOD, t0 + 2 * day + 10 * minute)
        card = schedule(card, Grade.GOOD, t0 + 12 * day + 10 * minute)
        card = schedule(card, Grade.GOOD, t0 + 102 * day + 10 * minute)
        card = schedule(card, Grade.AGAIN, t0 + 192 * day + 10 * minute)
        assertEquals(3, card.fsrsState)
        assertEquals(0, card.fsrsStep)
        assertEquals(t0 + 192 * day + 20 * minute, card.dueAt)
        assertEquals(4.849938, card.stability, 1e-6)
        assertEquals(7.385458, card.difficulty, 1e-6)
        assertEquals(1, card.lapses)

        card = schedule(card, Grade.GOOD, t0 + 192 * day + 20 * minute)
        assertEquals(2, card.fsrsState)
        assertEquals(5.0, card.intervalDays, 1e-9)
        assertEquals(4.849938, card.stability, 1e-6)
        assertEquals(7.373301, card.difficulty, 1e-6)
        assertEquals(1, card.lapses)
    }

    @Test
    fun desiredRetentionControlsReviewInterval() {
        fun easyFor(retention: Double): CardProgress =
            FsrsScheduler.schedule(
                previous = CardProgress("q"),
                grade = Grade.EASY,
                now = t0,
                desiredRetention = retention,
                enableFuzzing = false
            )

        assertEquals(28.0, easyFor(0.8).intervalDays, 1e-9)
        assertEquals(8.0, easyFor(0.9).intervalDays, 1e-9)
        assertEquals(3.0, easyFor(0.95).intervalDays, 1e-9)
        assertEquals(2, easyFor(0.9).fsrsState)
    }

    @Test
    fun migratedSm2ReviewCardUsesIntervalAndEaseAsStartingState() {
        val previous = CardProgress(
            questionId = "q",
            dueAt = t0,
            intervalDays = 10.0,
            ease = 2.5,
            reps = 5,
            firstReviewedAt = t0 - 100 * day,
            lastReviewedAt = t0 - 10 * day
        )
        val next = schedule(previous, Grade.GOOD, t0)
        assertEquals(2, next.fsrsState)
        assertEquals(41.0, next.intervalDays, 1e-9)
        assertEquals(41.204533, next.stability, 1e-6)
        assertEquals(2.492728, next.difficulty, 1e-6)
        assertEquals(6, next.reps)
        assertEquals(previous.firstReviewedAt, next.firstReviewedAt)
    }
}
