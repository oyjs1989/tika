package com.tika.app

import com.tika.app.ui.AppUiState
import com.tika.app.ui.ReviewSession
import com.tika.app.ui.reviewScopeKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReviewScopeTest {
    private fun session(deck: String?, finished: Boolean = false) = ReviewSession(
        deck = deck,
        groups = listOf(listOf("q1")),
        groupIndex = if (finished) 1 else 0
    )

    @Test
    fun outerAndDeckScopesKeepSeparatePausedQueues() {
        val allDecks = session(null)
        val deckA = session("A")
        val state = AppUiState(
            reviewSessions = mapOf(
                reviewScopeKey(null) to allDecks,
                reviewScopeKey("A") to deckA
            ),
            activeReviewKey = reviewScopeKey("A")
        )

        assertEquals(allDecks, state.pausedSessionFor(null))
        assertEquals(deckA, state.pausedSessionFor("A"))
        assertNull(state.pausedSessionFor("B"))
        assertEquals(deckA, state.session)
        assertEquals("", reviewScopeKey(null))
        assertEquals("A", reviewScopeKey("A"))
    }

    @Test
    fun globalPausedQueueIsNotResumedFromInsideADeck() {
        val allDecks = session(null)
        val state = AppUiState(
            reviewSessions = mapOf(reviewScopeKey(null) to allDecks)
        )

        assertEquals(allDecks, state.pausedSessionFor(null))
        assertNull(state.pausedSessionFor("A"))
    }

    @Test
    fun finishedOrMissingQueueIsNotOfferedForResume() {
        val finishedDeck = session("A", finished = true)
        val state = AppUiState(
            reviewSessions = mapOf(reviewScopeKey("A") to finishedDeck),
            activeReviewKey = reviewScopeKey("A")
        )

        assertNull(state.pausedSessionFor("A"))
        assertEquals(finishedDeck, state.session)
    }
}
