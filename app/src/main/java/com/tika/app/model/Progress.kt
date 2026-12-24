package com.tika.app.model

data class CardProgress(
    val questionId: String,
    val dueAt: Long = 0L,
    val intervalDays: Double = 0.0,
    val ease: Double = 2.5,
    val reps: Int = 0,
    val lapses: Int = 0,
    val firstReviewedAt: Long = 0L,
    val lastReviewedAt: Long = 0L,
    /** FSRS 学习阶段：0 表示尚未用 FSRS（可能是新卡或 SM-2 卡），1 学习，2 复习，3 重学。 */
    val fsrsState: Int = 0,
    val fsrsStep: Int = 0,
    val stability: Double = 0.0,
    val difficulty: Double = 0.0
)

data class DailyStat(
    val reviews: Int = 0,
    val correct: Int = 0
)
