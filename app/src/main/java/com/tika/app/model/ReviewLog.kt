package com.tika.app.model

/**
 * 一次评分的完整记录。单独追加到 review_log.jsonl，不随题库状态一起频繁重写。
 *
 * [rating] 与 FSRS 一致：1 重来、2 困难、3 良好、4 简单。
 * [responseMillis] 是这张卡从显示到评分的时间（毫秒）；0 表示没有记录到。
 * [previousIntervalDays]/[nextIntervalDays] 和前后到期时间便于以后做统计、
 * 对比算法效果，以及给 FSRS 参数优化提供 ReviewLog。
 */
data class ReviewLog(
    val questionId: String,
    val deck: String,
    val reviewedAt: Long,
    val rating: Int,
    val correct: Boolean,
    val responseMillis: Long = 0L,
    val previousIntervalDays: Double = 0.0,
    val nextIntervalDays: Double = 0.0,
    val previousDueAt: Long = 0L,
    val nextDueAt: Long = 0L,
    val algorithm: String = "sm2"
)
