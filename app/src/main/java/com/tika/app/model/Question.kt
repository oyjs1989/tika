package com.tika.app.model

import java.security.MessageDigest
import java.util.Locale

enum class QuestionType(val wire: String, val label: String) {
    SINGLE("single", "单选"),
    MULTIPLE("multiple", "多选"),
    TRUE_FALSE("true_false", "判断"),
    FILL("fill", "填空"),
    FLASHCARD("flashcard", "记忆卡");

    val isChoice: Boolean
        get() = this == SINGLE || this == MULTIPLE || this == TRUE_FALSE

    val isObjective: Boolean
        get() = this != FLASHCARD

    companion object {
        fun fromWire(raw: String?): QuestionType? {
            val key = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (key.isEmpty()) return null
            return when (key) {
                "single", "single_choice", "choice", "radio", "单选", "单选题" -> SINGLE
                "multiple", "multiple_choice", "multi", "checkbox", "多选", "多选题" -> MULTIPLE
                "true_false", "truefalse", "judge", "judgment", "tf", "boolean", "判断", "判断题" -> TRUE_FALSE
                "fill", "fill_blank", "blank", "cloze", "填空", "填空题" -> FILL
                "flashcard", "basic", "card", "qa", "记忆卡", "问答", "背诵" -> FLASHCARD
                else -> null
            }
        }
    }
}

data class Question(
    val id: String,
    val deck: String,
    val type: QuestionType,
    val stem: String,
    val options: List<String> = emptyList(),
    val correct: List<Int> = emptyList(),
    val answerText: String = "",
    val explanation: String = "",
    val tags: List<String> = emptyList()
) {
    fun displayOptions(): List<String> =
        if (type == QuestionType.TRUE_FALSE) listOf("正确", "错误") else options
}

fun optionLetter(index: Int): String =
    if (index in 0..25) ('A'.code + index).toChar().toString() else (index + 1).toString()

/**
 * 用题目身份信息生成稳定 ID，重复导入同一道题时可以合并而不是产生副本。
 * 解析与标签不参与 ID，修改解析不会丢失复习进度。
 */
fun buildQuestionId(
    deck: String,
    type: QuestionType,
    stem: String,
    options: List<String>,
    correct: List<Int>,
    answerText: String
): String {
    val identity = buildString {
        append(deck.trim())
        append('\u001E')
        append(type.wire)
        append('\u001E')
        append(stem.trim().replace(Regex("\\s+"), " "))
        append('\u001E')
        append(options.joinToString("\u001F") { it.trim().replace(Regex("\\s+"), " ") })
        append('\u001E')
        if (type.isChoice) {
            append(correct.distinct().sorted().joinToString(","))
        } else {
            append(answerText.trim().lowercase(Locale.ROOT))
        }
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
    return digest.take(12).joinToString("") { byte ->
        (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
    }
}
