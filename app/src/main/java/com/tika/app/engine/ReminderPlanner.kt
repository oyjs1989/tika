package com.tika.app.engine

import com.tika.app.model.BankState
import com.tika.app.model.ReminderSettings
import com.tika.app.model.settingsFor
import java.time.Instant
import java.time.ZoneId

/** 一次提醒的时间窗口：slotMinutes 是当天第几分钟，triggerAt 是下一次触发时刻。 */
data class ReminderWindow(
    val slotMinutes: Int,
    val triggerAt: Long
)

/**
 * 提醒时间的纯计算部分，方便单元测试。
 *
 * 每个牌组可以单独设置提醒时间，没有单独设置的牌组跟随全局时间；
 * 同一时刻到点的牌组合并成一次提醒。
 */
object ReminderPlanner {
    fun deckReminderMinutes(state: BankState, reminder: ReminderSettings): Map<String, Int> {
        val safe = reminder.normalized()
        if (!safe.enabled) return emptyMap()
        return state.questions.map { it.deck }.distinct().associateWith { deck ->
            state.deckSettings.settingsFor(deck).effectiveReminderMinutes(safe)
        }
    }

    fun nextWindow(
        state: BankState,
        reminder: ReminderSettings,
        now: Long,
        zone: ZoneId
    ): ReminderWindow? {
        val slots = deckReminderMinutes(state, reminder).values.toSet()
        if (slots.isEmpty()) return null
        val nowTime = Instant.ofEpochMilli(now).atZone(zone)
        val today = nowTime.toLocalDate()
        return slots.map { slot ->
            var candidate = today.atStartOfDay(zone).plusMinutes(slot.toLong())
            if (!candidate.isAfter(nowTime)) {
                candidate = today.plusDays(1).atStartOfDay(zone).plusMinutes(slot.toLong())
            }
            ReminderWindow(slot, candidate.toInstant().toEpochMilli())
        }.minByOrNull { it.triggerAt }
    }

    fun decksAtSlot(state: BankState, reminder: ReminderSettings, slotMinutes: Int): Set<String> =
        deckReminderMinutes(state, reminder)
            .filterValues { it == slotMinutes }
            .keys
}
