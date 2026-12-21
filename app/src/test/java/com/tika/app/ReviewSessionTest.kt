package com.tika.app

import com.tika.app.ui.ReviewSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewSessionTest {
    private fun session(vararg groups: List<String>): ReviewSession =
        ReviewSession(deck = "A", groups = groups.toList())

    @Test
    fun againReturnsToEndOfCurrentGroupNotWholeSession() {
        var review = session(
            listOf("q1", "q2", "q3", "q4", "q5"),
            listOf("q6", "q7")
        )
        assertEquals("q1", review.currentId)
        assertEquals(1, review.groupNumber)
        assertEquals(2, review.groupCount)
        assertEquals(5, review.groupSize)
        assertEquals(7, review.remaining)

        review = review.advance("q1", reinsert = true)
        assertEquals("q2", review.currentId)
        assertEquals(6, review.groupSize)
        assertEquals(7, review.remaining)

        listOf("q2", "q3", "q4", "q5").forEach { id ->
            review = review.advance(id, reinsert = false)
        }
        assertEquals("q1", review.currentId)
        assertEquals(1, review.groupNumber)

        review = review.advance("q1", reinsert = false)
        assertEquals("q6", review.currentId)
        assertEquals(2, review.groupNumber)

        review = review.advance("q6", reinsert = false)
        review = review.advance("q7", reinsert = false)
        assertTrue(review.finished)
        assertNull(review.currentId)
        assertEquals(0, review.remaining)
    }

    @Test
    fun groupAdvancesOnlyAfterAllCardsInItPass() {
        var review = session(listOf("q1", "q2"), listOf("q3"))
        review = review.advance("q1", reinsert = false)
        assertEquals("q2", review.currentId)
        assertEquals(1, review.groupNumber)
        assertFalse(review.finished)

        review = review.advance("q2", reinsert = false)
        assertEquals("q3", review.currentId)
        assertEquals(2, review.groupNumber)
        assertEquals(1, review.groupSize)
        assertEquals(1, review.remaining)

        review = review.advance("q3", reinsert = false)
        assertTrue(review.finished)
    }

    @Test
    fun reinsertOnLastCardKeepsGroupOpenForAnotherPass() {
        var review = session(listOf("q1"), listOf("q2"))
        review = review.advance("q1", reinsert = true)
        assertEquals("q1", review.currentId)
        assertEquals(1, review.groupNumber)
        assertEquals(2, review.groupSize)
        assertEquals(2, review.remaining)

        review = review.advance("q1", reinsert = false)
        assertEquals("q2", review.currentId)
        assertEquals(2, review.groupNumber)
    }
}
