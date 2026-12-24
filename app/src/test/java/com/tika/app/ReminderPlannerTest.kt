package com.tika.app

import com.tika.app.engine.ReminderPlanner
import com.tika.app.model.BankState
import com.tika.app.model.DeckStudySettings
import com.tika.app.model.Question
import com.tika.app.model.QuestionType
import com.tika.app.model.ReminderSettings
import com.tika.app.model.formatReminderTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ReminderPlannerTest {
    private val zone = ZoneId.of("UTC")

    private fun q(id: String, deck: String) = Question(
        id = id,
        deck = deck,
        type = QuestionType.FILL,
        stem = "题目 $id",
        answerText = "答案"
    )

    private fun state() = BankState(
        questions = listOf(q("a1", "A"), q("b1", "B")),
        deckSettings = mapOf(
            "A" to DeckStudySettings(reminderMinutes = 10 * 60),
            "B" to DeckStudySettings(reminderMinutes = -1)
        )
    )

    @Test
    fun disabledReminderHasNoWindows() {
        val reminder = ReminderSettings(enabled = false, hour = 20, minute = 0)
        assertNull(ReminderPlanner.nextWindow(state(), reminder, millis("2026-01-15T09:00:00Z"), zone))
        assertTrue(ReminderPlanner.deckReminderMinutes(state(), reminder).isEmpty())
    }

    @Test
    fun deckWithoutOwnTimeFollowsGlobal() {
        val reminder = ReminderSettings(enabled = true, hour = 20, minute = 0)
        val map = ReminderPlanner.deckReminderMinutes(state(), reminder)
        assertEquals(600, map["A"])
        assertEquals(1200, map["B"])
    }

    @Test
    fun nextWindowPicksEarliestUpcomingSlot() {
        val reminder = ReminderSettings(enabled = true, hour = 20, minute = 0)
        val window = ReminderPlanner.nextWindow(
            state(),
            reminder,
            millis("2026-01-15T09:00:00Z"),
            zone
        )
        assertEquals(600, window?.slotMinutes)
        assertEquals(millis("2026-01-15T10:00:00Z"), window?.triggerAt)
    }

    @Test
    fun slotAtExactCurrentTimeWaitsUntilNextDay() {
        val reminder = ReminderSettings(enabled = true, hour = 20, minute = 0)
        val window = ReminderPlanner.nextWindow(
            state(),
            reminder,
            millis("2026-01-15T10:00:00Z"),
            zone
        )
        assertEquals(1200, window?.slotMinutes)
        assertEquals(millis("2026-01-15T20:00:00Z"), window?.triggerAt)
    }

    @Test
    fun afterLastSlotWrapsToNextDay() {
        val reminder = ReminderSettings(enabled = true, hour = 20, minute = 0)
        val window = ReminderPlanner.nextWindow(
            state(),
            reminder,
            millis("2026-01-15T21:00:00Z"),
            zone
        )
        assertEquals(600, window?.slotMinutes)
        assertEquals(millis("2026-01-16T10:00:00Z"), window?.triggerAt)
    }

    @Test
    fun decksAtSlotOnlyIncludesMatchingDecks() {
        val reminder = ReminderSettings(enabled = true, hour = 20, minute = 0)
        assertEquals(setOf("A"), ReminderPlanner.decksAtSlot(state(), reminder, 600))
        assertEquals(setOf("B"), ReminderPlanner.decksAtSlot(state(), reminder, 1200))
        assertTrue(ReminderPlanner.decksAtSlot(state(), reminder, 999).isEmpty())
    }

    @Test
    fun reminderSettingsNormalizeOutOfRangeValues() {
        val normalized = ReminderSettings(enabled = true, hour = 25, minute = 90).normalized()
        assertEquals(23, normalized.hour)
        assertEquals(59, normalized.minute)
        assertEquals(1439, normalized.minutesOfDay)
        assertEquals("23:59", formatReminderTime(normalized.minutesOfDay))
    }

    private fun millis(iso: String): Long = Instant.parse(iso).toEpochMilli()
}
