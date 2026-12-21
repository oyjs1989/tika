package com.tika.app.engine

import com.tika.app.model.Question
import com.tika.app.model.QuestionType
import com.tika.app.model.optionLetter
import java.util.Locale

object QuestionGrader {
    private val spaces = Regex("\\s+")

    fun normalize(value: String): String =
        value.trim().lowercase(Locale.ROOT).replace(spaces, " ").replace('\u3000', ' ')

    /**
     * 返回 null 表示记忆卡（由用户翻面后自评）。
     */
    fun check(question: Question, selected: Set<Int>, input: String): Boolean? = when (question.type) {
        QuestionType.FLASHCARD -> null
        QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.TRUE_FALSE ->
            selected == question.correct.toSet()

        QuestionType.FILL -> {
            val accepted = question.answerText.split('|', '｜')
                .map { normalize(it) }
                .filter { it.isNotEmpty() }
            accepted.isNotEmpty() && accepted.any { it == normalize(input) }
        }
    }

    fun correctAnswerText(question: Question): String = when (question.type) {
        QuestionType.TRUE_FALSE -> {
            when (question.correct.firstOrNull()) {
                0 -> "正确"
                1 -> "错误"
                else -> ""
            }
        }

        QuestionType.SINGLE, QuestionType.MULTIPLE ->
            question.correct.distinct().sorted().joinToString("、") { optionLetter(it) }

        QuestionType.FILL -> question.answerText.split('|', '｜')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" / ")

        QuestionType.FLASHCARD -> question.answerText
    }

    fun selectedLabels(selected: Set<Int>): String =
        selected.sorted().joinToString("、") { optionLetter(it) }

    fun userAnswerText(question: Question, selected: Set<Int>, input: String): String = when (question.type) {
        QuestionType.FLASHCARD -> "（记忆卡，自评）"
        QuestionType.FILL -> input.trim().ifEmpty { "未作答" }
        else -> selectedLabels(selected).ifEmpty { "未作答" }
    }

    fun buildAiContext(
        question: Question,
        selected: Set<Int>,
        input: String,
        correct: Boolean?
    ): String = buildString {
        appendLine("牌组：${question.deck}")
        appendLine("题型：${question.type.label}")
        if (question.tags.isNotEmpty()) appendLine("标签：${question.tags.joinToString("、")}")
        appendLine("题目：${question.stem}")
        when (question.type) {
            QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.TRUE_FALSE -> {
                appendLine("选项：")
                question.displayOptions().forEachIndexed { index, text ->
                    appendLine("${optionLetter(index)}. $text")
                }
                appendLine("正确答案：${correctAnswerText(question)}")
                appendLine("我的作答：${userAnswerText(question, selected, input)}")
            }

            QuestionType.FILL -> {
                appendLine("正确答案：${correctAnswerText(question)}")
                appendLine("我的作答：${userAnswerText(question, selected, input)}")
            }

            QuestionType.FLASHCARD -> {
                appendLine("卡片背面：${question.answerText}")
            }
        }
        if (correct != null) {
            appendLine("作答结果：${if (correct) "正确" else "错误"}")
        }
        if (question.explanation.isNotBlank()) {
            appendLine("题目解析：${question.explanation}")
        }
    }
}
