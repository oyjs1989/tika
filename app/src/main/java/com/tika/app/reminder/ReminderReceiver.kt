package com.tika.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** 系统闹钟到点后触发。用 goAsync 在后台线程读本地数据，避免阻塞主线程。 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val slotMinutes = intent.getIntExtra(ReminderScheduler.EXTRA_SLOT_MINUTES, -1)
        val appContext = context.applicationContext
        Thread {
            try {
                ReminderScheduler.deliver(appContext, slotMinutes)
            } catch (e: Exception) {
                Log.e(TAG, "学习提醒触发失败", e)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private const val TAG = "TikaReminder"
    }
}
