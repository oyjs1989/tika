package com.tika.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * 开机、修改系统时间/时区、应用更新后，系统会清掉或打乱原来的闹钟。
 * 这里按当前设置重新排一次下一次提醒。
 */
class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                ReminderScheduler.sync(appContext)
            } catch (e: Exception) {
                Log.e(TAG, "学习提醒重排失败", e)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private const val TAG = "TikaReminder"
    }
}
