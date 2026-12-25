package com.tika.app.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * 触觉反馈统一入口：翻面、判分、评分三类峰值时刻各给一次轻震。
 * CONFIRM/REJECT 需要 API 30+，低版本退回通用常量。
 */
object TikaHaptics {
    /** 翻面/揭晓：轻微一 tick，提示「状态已切换」。 */
    fun reveal(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** 答对 / 评分确认。 */
    fun confirm(view: View) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(constant)
    }

    /** 答错：略重的否决反馈。 */
    fun reject(view: View) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(constant)
    }
}
