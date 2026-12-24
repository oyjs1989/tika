package com.tika.app.model

import java.util.Locale

const val DEFAULT_GROUP_SIZE = 5
const val MAX_GROUP_SIZE = 100
const val DEFAULT_DAILY_NEW_LIMIT = 20
const val MAX_DAILY_NEW_LIMIT = 500

/** 牌组没有单独设置提醒时间时使用这个值，表示跟随全局提醒时间。 */
const val NO_DECK_REMINDER = -1
const val MINUTES_PER_DAY = 24 * 60
const val DEFAULT_REMINDER_HOUR = 20

/**
 * 每个牌组自己的学习设置。
 *
 * - groupSize：一组卡片数，默认 5；重来 / 困难会在当前组内再次出现。
 * - dailyNewLimit：每天最多安排的新题数，0 表示当天不安排新题。
 * - reminderMinutes：本牌组单独的提醒时间（0..1439，从 0 点起的分钟数）；
 *   [NO_DECK_REMINDER] 表示跟随全局提醒时间。
 * - useFsrs：本牌组是否使用 FSRS 调度（实验功能；关闭时继续用 SM-2）。
 * - desiredRetentionPercent：FSRS 的目标记忆率，70..97，默认 90。
 */
data class DeckStudySettings(
    val groupSize: Int = DEFAULT_GROUP_SIZE,
    val dailyNewLimit: Int = DEFAULT_DAILY_NEW_LIMIT,
    val reminderMinutes: Int = NO_DECK_REMINDER,
    val useFsrs: Boolean = false,
    val desiredRetentionPercent: Int = 90
) {
    fun normalized(): DeckStudySettings = copy(
        groupSize = groupSize.coerceIn(1, MAX_GROUP_SIZE),
        dailyNewLimit = dailyNewLimit.coerceIn(0, MAX_DAILY_NEW_LIMIT),
        reminderMinutes = if (reminderMinutes in 0 until MINUTES_PER_DAY) {
            reminderMinutes
        } else {
            NO_DECK_REMINDER
        },
        desiredRetentionPercent = desiredRetentionPercent.coerceIn(70, 97)
    )

    val desiredRetention: Double get() = desiredRetentionPercent / 100.0

    fun hasOwnReminder(): Boolean = reminderMinutes in 0 until MINUTES_PER_DAY

    fun effectiveReminderMinutes(global: ReminderSettings): Int =
        if (hasOwnReminder()) reminderMinutes else global.minutesOfDay
}

/**
 * 全局学习提醒设置。闹钟由系统在设置的时间唤醒，不依赖 App 常驻后台。
 */
data class ReminderSettings(
    val enabled: Boolean = false,
    val hour: Int = DEFAULT_REMINDER_HOUR,
    val minute: Int = 0
) {
    val minutesOfDay: Int get() = hour * 60 + minute

    fun normalized(): ReminderSettings = copy(
        hour = hour.coerceIn(0, 23),
        minute = minute.coerceIn(0, 59)
    )

    companion object {
        fun fromMinutes(minutes: Int): ReminderSettings {
            val safe = minutes.coerceIn(0, MINUTES_PER_DAY - 1)
            return ReminderSettings(enabled = true, hour = safe / 60, minute = safe % 60)
        }
    }
}

/** 把从 0 点起的分钟数格式化成 24 小时制的 HH:mm。 */
fun formatReminderTime(minutes: Int): String {
    val safe = minutes.coerceIn(0, MINUTES_PER_DAY - 1)
    return String.format(Locale.CHINA, "%02d:%02d", safe / 60, safe % 60)
}

/** 未单独设置的牌组使用默认值（每组 5 张、每天 20 张新题）。 */
fun Map<String, DeckStudySettings>.settingsFor(deck: String): DeckStudySettings =
    (this[deck] ?: DeckStudySettings()).normalized()
