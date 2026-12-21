package com.tika.app.model

data class CardProgress(
    val questionId: String,
    val dueAt: Long = 0L,
    val intervalDays: Double = 0.0,
    val ease: Double = 2.5,
    val reps: Int = 0,
    val lapses: Int = 0,
    val firstReviewedAt: Long = 0L,
    val lastReviewedAt: Long = 0L
)

data class DailyStat(
    val reviews: Int = 0,
    val correct: Int = 0
)
