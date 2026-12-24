package com.tika.app.data

import com.tika.app.model.ReviewLog
import org.json.JSONObject

/** review_log.jsonl 的单行 JSON 编解码；坏行返回 null，不影响其它记录。 */
object ReviewLogCodec {
    fun encode(log: ReviewLog): String = JSONObject().apply {
        put("questionId", log.questionId)
        put("deck", log.deck)
        put("reviewedAt", log.reviewedAt)
        put("rating", log.rating.coerceIn(1, 4))
        put("correct", log.correct)
        put("responseMillis", log.responseMillis.coerceAtLeast(0L))
        put("previousIntervalDays", log.previousIntervalDays)
        put("nextIntervalDays", log.nextIntervalDays)
        put("previousDueAt", log.previousDueAt)
        put("nextDueAt", log.nextDueAt)
        put("algorithm", log.algorithm)
    }.toString()

    fun decode(line: String): ReviewLog? = runCatching {
        val obj = JSONObject(line)
        val questionId = obj.optString("questionId", "")
        if (questionId.isEmpty()) return null
        ReviewLog(
            questionId = questionId,
            deck = obj.optString("deck", ""),
            reviewedAt = obj.optLong("reviewedAt", 0L),
            rating = obj.optInt("rating", 3).coerceIn(1, 4),
            correct = obj.optBoolean("correct", false),
            responseMillis = obj.optLong("responseMillis", 0L).coerceAtLeast(0L),
            previousIntervalDays = obj.optDouble("previousIntervalDays", 0.0),
            nextIntervalDays = obj.optDouble("nextIntervalDays", 0.0),
            previousDueAt = obj.optLong("previousDueAt", 0L),
            nextDueAt = obj.optLong("nextDueAt", 0L),
            algorithm = obj.optString("algorithm", "sm2")
        )
    }.getOrNull()
}
