package com.tika.app

import com.tika.app.data.ReviewLogCodec
import com.tika.app.model.ReviewLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReviewLogCodecTest {
    @Test
    fun roundTripsReviewLog() {
        val log = ReviewLog(
            questionId = "q1",
            deck = "Go 面试",
            reviewedAt = 1_700_000_000_000L,
            rating = 3,
            correct = true,
            responseMillis = 4_321L,
            previousIntervalDays = 2.0,
            nextIntervalDays = 7.0,
            previousDueAt = 1_699_900_000_000L,
            nextDueAt = 1_700_600_000_000L,
            algorithm = "fsrs6"
        )
        val decoded = ReviewLogCodec.decode(ReviewLogCodec.encode(log))
        assertEquals(log, decoded)
    }

    @Test
    fun malformedLineIsIgnored() {
        assertNull(ReviewLogCodec.decode("not json"))
        assertNull(ReviewLogCodec.decode("{}"))
    }
}
