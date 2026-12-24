package com.tika.app.ui.components

import android.app.TimePickerDialog
import android.content.Context
import com.tika.app.model.DEFAULT_REMINDER_HOUR
import com.tika.app.model.MINUTES_PER_DAY

/**
 * 弹出 24 小时制时间选择器，回调从 0 点起的分钟数。
 * initialMinutes 不在 0..1439 时使用默认时间。
 */
fun showReminderTimePicker(
    context: Context,
    initialMinutes: Int,
    onPicked: (Int) -> Unit
) {
    val safe = if (initialMinutes in 0 until MINUTES_PER_DAY) {
        initialMinutes
    } else {
        DEFAULT_REMINDER_HOUR * 60
    }
    TimePickerDialog(
        context,
        { _, hour, minute -> onPicked(hour * 60 + minute) },
        safe / 60,
        safe % 60,
        true
    ).show()
}
