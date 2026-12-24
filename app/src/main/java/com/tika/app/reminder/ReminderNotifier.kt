package com.tika.app.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.tika.app.MainActivity
import com.tika.app.R
import com.tika.app.engine.DeckSummary

/** 学习提醒的通知展示。首次使用 Android 8+ 需要先创建通知渠道。 */
object ReminderNotifier {
    const val CHANNEL_ID = "study_reminder"
    private const val CHANNEL_NAME = "学习提醒"
    private const val NOTIFICATION_ID = 42002

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "到了设置的学习时间，提醒你有卡片该复习了"
        }
        manager.createNotificationChannel(channel)
    }

    fun showDue(context: Context, summaries: List<DeckSummary>) {
        ensureChannel(context)
        if (!canNotify(context)) return
        val total = summaries.sumOf { it.due + it.newRemaining }
        val deckCount = summaries.size
        val body = summaries
            .sortedByDescending { it.due + it.newRemaining }
            .joinToString(" · ") { "${it.name} ${it.due + it.newRemaining} 张" }
            .let { "$it\n共 $total 张待复习（$deckCount 个牌组）" }
        val notification = baseBuilder(context)
            .setContentTitle("该复习了")
            .setContentText("共 $total 张待复习（$deckCount 个牌组）")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .build()
        post(context, NOTIFICATION_ID, notification)
    }

    /** 设置页里的测试按钮，用来确认通知权限和样式是否正常。 */
    fun showTest(context: Context) {
        ensureChannel(context)
        if (!canNotify(context)) return
        val notification = baseBuilder(context)
            .setContentTitle("学习提醒测试")
            .setContentText("到点会用这样的通知提醒你复习。")
            .build()
        post(context, NOTIFICATION_ID + 1, notification)
    }

    /** 统一检查权限并兜底处理权限在检查后被撤回的情况。 */
    private fun post(context: Context, id: Int, notification: android.app.Notification) {
        if (!canNotify(context)) return
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // 用户在检查后立刻撤回通知权限时忽略，下一次到点提醒会重新检查。
        }
    }

    private fun baseBuilder(context: Context): NotificationCompat.Builder {
        val tapIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(tapIntent)
    }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
