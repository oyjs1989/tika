package com.tika.app.engine

import com.tika.app.model.CardProgress
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 基于遗忘曲线的间隔重复调度（简化 SM-2）：
 * - 新卡先进入短期学习步：「重来」1 分钟、「困难」5 分钟、「良好」10 分钟、「简单」4 天；
 * - 学习步中的卡再选「良好」毕业到 1 天，之后按 ease 因子逐渐拉长间隔；
 * - 复习卡按 ease 因子增长间隔，困难增长更慢，重来回到 10 分钟学习步；
 * - 选择题、填空题与记忆卡共用同一套进度。
 */
object Scheduler {
    const val MINUTE_MS = 60L * 1000L
    const val DAY_MS = 24L * 60L * MINUTE_MS
    private const val RELEARN_MINUTES = 10L
    private const val AGAIN_LEARNING_MINUTES = 1L
    private const val HARD_LEARNING_MINUTES = 5L
    private const val GOOD_LEARNING_MINUTES = 10L
    private const val MIN_EASE = 1.3

    fun schedule(previous: CardProgress, grade: Grade, now: Long): CardProgress {
        val wasNew = previous.lastReviewedAt == 0L
        val wasReview = previous.intervalDays >= 1.0
        var ease = previous.ease
        var intervalDays = previous.intervalDays
        var lapses = previous.lapses
        val dueAt: Long

        when (grade) {
            Grade.AGAIN -> {
                ease = (ease - 0.20).coerceAtLeast(MIN_EASE)
                intervalDays = 0.0
                dueAt = if (wasReview) {
                    lapses += 1
                    now + RELEARN_MINUTES * MINUTE_MS
                } else {
                    // 新卡和学习步中的卡「重来」要比重来后仍算记得的「困难」更早出现。
                    now + AGAIN_LEARNING_MINUTES * MINUTE_MS
                }
            }

            Grade.HARD -> {
                ease = (ease - 0.15).coerceAtLeast(MIN_EASE)
                if (wasReview) {
                    intervalDays = (previous.intervalDays * 1.2).coerceAtLeast(1.0)
                    dueAt = now + (intervalDays * DAY_MS).toLong()
                } else {
                    intervalDays = 0.0
                    dueAt = now + HARD_LEARNING_MINUTES * MINUTE_MS
                }
            }

            Grade.GOOD -> {
                when {
                    // 新卡先走一个短期学习步，模拟遗忘曲线最初最快的衰减。
                    wasNew -> {
                        intervalDays = 0.0
                        dueAt = now + GOOD_LEARNING_MINUTES * MINUTE_MS
                    }
                    previous.intervalDays < 1.0 -> {
                        intervalDays = 1.0
                        dueAt = now + DAY_MS
                    }
                    else -> {
                        intervalDays = (previous.intervalDays * ease).coerceAtLeast(1.0)
                        dueAt = now + (intervalDays * DAY_MS).toLong()
                    }
                }
            }

            Grade.EASY -> {
                ease += 0.15
                intervalDays = if (wasReview) {
                    previous.intervalDays * ease * 1.3
                } else {
                    4.0
                }
                dueAt = now + (intervalDays * DAY_MS).toLong()
            }
        }

        return previous.copy(
            dueAt = dueAt,
            intervalDays = intervalDays,
            ease = ease,
            reps = previous.reps + 1,
            lapses = lapses,
            firstReviewedAt = if (wasNew) now else previous.firstReviewedAt,
            lastReviewedAt = now
        )
    }

    fun isNew(progress: CardProgress?): Boolean = progress == null || progress.lastReviewedAt == 0L

    fun isDue(progress: CardProgress?, now: Long): Boolean =
        progress != null && progress.lastReviewedAt > 0L && progress.dueAt <= now

    fun isMastered(progress: CardProgress?): Boolean =
        progress != null && progress.intervalDays >= 21.0

    /** 供复习按钮提前展示下一次间隔，不写入数据库。 */
    fun previewLabel(previous: CardProgress?, grade: Grade, now: Long): String {
        val base = previous ?: CardProgress("preview")
        val next = schedule(base, grade, now)
        return formatDuration((next.dueAt - now).coerceAtLeast(1L))
    }

    fun formatDuration(millis: Long): String {
        val safe = millis.coerceAtLeast(1L)
        val minutes = safe / MINUTE_MS
        val days = safe.toDouble() / DAY_MS.toDouble()
        return when {
            safe < 60L * MINUTE_MS -> "${minutes.coerceAtLeast(1)} 分钟"
            safe < DAY_MS -> "${(safe / (60L * MINUTE_MS)).coerceAtLeast(1)} 小时"
            days < 30.0 -> {
                val whole = days.roundToInt()
                val text = if (abs(days - whole) < 0.05) whole.toString() else String.format(Locale.CHINA, "%.1f", days)
                "$text 天"
            }
            days < 365.0 -> "${(days / 30.0).roundToInt().coerceAtLeast(1)} 个月"
            else -> "${(days / 365.0).roundToInt().coerceAtLeast(1)} 年"
        }
    }
}
