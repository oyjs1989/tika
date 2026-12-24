package com.tika.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.tika.app.data.AppRepository
import com.tika.app.engine.ReminderPlanner
import com.tika.app.engine.StudyPlanner
import com.tika.app.model.BankState
import com.tika.app.model.ReminderSettings
import java.time.ZoneId

/**
 * 用系统闹钟（AlarmManager）安排下一次学习提醒。
 *
 * 只在系统闹钟里排一个「下一次」提醒，触发后由 [ReminderReceiver] 发通知并排下一天，
 * 因此不需要常驻后台服务，也不需要 WorkManager 轮询。
 */
object ReminderScheduler {
    private const val REQUEST_CODE = 42001
    const val EXTRA_SLOT_MINUTES = "slot_minutes"
    const val ACTION_REMIND = "com.tika.app.action.STUDY_REMINDER"

    /**
     * 取消旧闹钟并按当前数据重新安排一次。
     *
     * @param bank 调用方手上有最新的题库状态时直接传入，避免刚改完设置/导入题库后
     *             重新读文件读到旧数据；为空时从本地存储读取。
     * @param reminder 调用方手上有最新的提醒设置时直接传入。
     */
    fun sync(
        context: Context,
        bank: BankState? = null,
        reminder: ReminderSettings? = null
    ) {
        val app = context.applicationContext
        val repo = AppRepository(app)
        val state = bank ?: runCatching { repo.loadState() }.getOrNull() ?: return
        val settings = (reminder ?: repo.loadReminderSettings()).normalized()
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(alarmIntent(app, 0))
        if (!settings.enabled) return
        val window = ReminderPlanner.nextWindow(
            state = state,
            reminder = settings,
            now = System.currentTimeMillis(),
            zone = ZoneId.systemDefault()
        ) ?: return
        val trigger = alarmIntent(app, window.slotMinutes)
        val canBeExact = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            alarmManager.canScheduleExactAlarms()
        if (canBeExact) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                window.triggerAt,
                trigger
            )
        } else {
            // 没有精确闹钟权限时仍会触发，只是系统可能延迟几分钟。
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                window.triggerAt,
                trigger
            )
        }
    }

    /**
     * 闹钟到点：重新读取进度，只为当前时刻到点且确实有卡可学的牌组发通知，
     * 然后安排下一次提醒。
     */
    fun deliver(context: Context, slotMinutes: Int) {
        val app = context.applicationContext
        val repo = AppRepository(app)
        val state = runCatching { repo.loadState() }.getOrNull()
        val settings = repo.loadReminderSettings()
        if (state != null && settings.enabled && slotMinutes >= 0) {
            val decks = ReminderPlanner.decksAtSlot(state, settings, slotMinutes)
            if (decks.isNotEmpty()) {
                val summaries = StudyPlanner.deckSummaries(
                    questions = state.questions,
                    progress = state.progress,
                    now = System.currentTimeMillis(),
                    deckSettings = state.deckSettings,
                    zone = ZoneId.systemDefault()
                ).filter { it.name in decks && it.due + it.newRemaining > 0 }
                if (summaries.isNotEmpty()) {
                    ReminderNotifier.showDue(app, summaries)
                }
            }
        }
        sync(app, state, settings)
    }

    private fun alarmIntent(app: Context, slotMinutes: Int): PendingIntent {
        val intent = Intent(app, ReminderReceiver::class.java)
            .setAction(ACTION_REMIND)
            .putExtra(EXTRA_SLOT_MINUTES, slotMinutes)
        return PendingIntent.getBroadcast(
            app,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
