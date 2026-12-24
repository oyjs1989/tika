package com.tika.app.engine

import com.tika.app.model.CardProgress
import com.tika.app.model.DeckStudySettings

/**
 * 按牌组设置选择调度器：默认仍走 SM-2，开启 FSRS 的牌组走 [FsrsScheduler]。
 * 这样新算法可以先在单个牌组试用，不影响其它牌组的已有进度。
 */
object StudyScheduler {
    const val ALGORITHM_SM2 = "sm2"
    const val ALGORITHM_FSRS = "fsrs6"

    fun algorithmName(settings: DeckStudySettings): String =
        if (settings.normalized().useFsrs) ALGORITHM_FSRS else ALGORITHM_SM2

    fun schedule(
        previous: CardProgress,
        grade: Grade,
        now: Long,
        settings: DeckStudySettings
    ): CardProgress {
        val normalized = settings.normalized()
        return if (normalized.useFsrs) {
            FsrsScheduler.schedule(
                previous = previous,
                grade = grade,
                now = now,
                desiredRetention = normalized.desiredRetention
            )
        } else {
            Scheduler.schedule(previous, grade, now)
        }
    }

    /**
     * 预览按钮上的下次间隔。FSRS 的预览不做随机 fuzz，实际排期时才会分散，
     * 这样按钮上的数字在重组时不会跳动。
     */
    fun previewLabel(
        previous: CardProgress?,
        grade: Grade,
        now: Long,
        settings: DeckStudySettings
    ): String {
        val normalized = settings.normalized()
        val base = previous ?: CardProgress("preview")
        val next = if (normalized.useFsrs) {
            FsrsScheduler.schedule(
                previous = base,
                grade = grade,
                now = now,
                desiredRetention = normalized.desiredRetention,
                enableFuzzing = false
            )
        } else {
            Scheduler.schedule(base, grade, now)
        }
        return Scheduler.formatDuration((next.dueAt - now).coerceAtLeast(1L))
    }
}
