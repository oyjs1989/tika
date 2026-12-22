package com.tika.app

import com.tika.app.engine.QuestionGrader
import com.tika.app.engine.Scheduler
import com.tika.app.engine.Grade
import com.tika.app.model.CardProgress
import com.tika.app.model.Question
import com.tika.app.model.QuestionType
import com.tika.app.model.buildQuestionId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionGraderTest {
    private fun question(
        type: QuestionType,
        correct: List<Int> = emptyList(),
        options: List<String> = emptyList(),
        answerText: String = "",
        explanation: String = "",
        tags: List<String> = emptyList()
    ) = Question(
        id = "q",
        deck = "牌组",
        type = type,
        stem = "这是一道题",
        options = options,
        correct = correct,
        answerText = answerText,
        explanation = explanation,
        tags = tags
    )

    @Test
    fun checksSingleChoice() {
        val q = question(QuestionType.SINGLE, correct = listOf(1), options = listOf("甲", "乙"))
        assertEquals(true, QuestionGrader.check(q, setOf(1), ""))
        assertEquals(false, QuestionGrader.check(q, setOf(0), ""))
        assertEquals(false, QuestionGrader.check(q, emptySet(), ""))
        assertEquals("B", QuestionGrader.correctAnswerText(q))
    }

    @Test
    fun checksMultipleChoiceExactly() {
        val q = question(
            QuestionType.MULTIPLE,
            correct = listOf(0, 2),
            options = listOf("甲", "乙", "丙")
        )
        assertEquals(true, QuestionGrader.check(q, setOf(2, 0), ""))
        assertEquals(false, QuestionGrader.check(q, setOf(0), ""))
        assertEquals(false, QuestionGrader.check(q, setOf(0, 1, 2), ""))
        assertEquals("A、C", QuestionGrader.correctAnswerText(q))
    }

    @Test
    fun checksTrueFalse() {
        val q = question(QuestionType.TRUE_FALSE, correct = listOf(0))
        assertEquals(listOf("正确", "错误"), q.displayOptions())
        assertEquals(true, QuestionGrader.check(q, setOf(0), ""))
        assertEquals(false, QuestionGrader.check(q, setOf(1), ""))
        assertEquals("正确", QuestionGrader.correctAnswerText(q))
        assertEquals("错误", QuestionGrader.correctAnswerText(q.copy(correct = listOf(1))))
    }

    @Test
    fun checksFillWithAlternativesAndNormalization() {
        val q = question(QuestionType.FILL, answerText = "网络层|网络")
        assertEquals(true, QuestionGrader.check(q, emptySet(), " 网络 "))
        assertEquals(true, QuestionGrader.check(q, emptySet(), "网络层"))
        assertEquals(false, QuestionGrader.check(q, emptySet(), "传输层"))
        assertEquals(false, QuestionGrader.check(q, emptySet(), "   "))
        assertEquals("网络层 / 网络", QuestionGrader.correctAnswerText(q))

        val english = question(QuestionType.FILL, answerText = "Network Layer")
        assertEquals(true, QuestionGrader.check(english, emptySet(), " network   layer "))
    }

    @Test
    fun flashcardUsesSelfAssessment() {
        val q = question(QuestionType.FLASHCARD, answerText = "背面内容")
        assertNull(QuestionGrader.check(q, emptySet(), ""))
        assertEquals("背面内容", QuestionGrader.correctAnswerText(q))
        assertEquals("（记忆卡，自评）", QuestionGrader.userAnswerText(q, emptySet(), ""))
    }

    @Test
    fun objectiveQuestionsAutoGradeByAnswerCorrectness() {
        val single = question(QuestionType.SINGLE, correct = listOf(0), options = listOf("甲", "乙"))
        assertEquals(Grade.GOOD, QuestionGrader.autoGrade(single, true))
        assertEquals(Grade.AGAIN, QuestionGrader.autoGrade(single, false))
        assertEquals(Grade.AGAIN, QuestionGrader.autoGrade(single, null))
        assertEquals(Grade.GOOD, QuestionGrader.autoGrade(question(QuestionType.FILL), true))
        assertEquals(Grade.AGAIN, QuestionGrader.autoGrade(question(QuestionType.TRUE_FALSE), false))
        val flashcard = question(QuestionType.FLASHCARD, answerText = "背面内容")
        assertNull(QuestionGrader.autoGrade(flashcard, true))
        assertNull(QuestionGrader.autoGrade(flashcard, false))
    }

    @Test
    fun formatsUserAnswers() {
        assertEquals("A、C", QuestionGrader.selectedLabels(setOf(2, 0)))
        assertEquals("未作答", QuestionGrader.userAnswerText(
            question(QuestionType.SINGLE, options = listOf("甲", "乙")), emptySet(), ""
        ))
        assertEquals("甲", QuestionGrader.userAnswerText(
            question(QuestionType.FILL), emptySet(), " 甲 "
        ))
    }

    @Test
    fun buildsAiContextWithQuestionAnswerAndExplanation() {
        val q = question(
            QuestionType.SINGLE,
            correct = listOf(0),
            options = listOf("正确选项", "干扰项"),
            explanation = "解析内容",
            tags = listOf("标签A", "标签B")
        )
        val context = QuestionGrader.buildAiContext(q, setOf(0), "", true)
        assertTrue(context.contains("题目：这是一道题"))
        assertTrue(context.contains("A. 正确选项"))
        assertTrue(context.contains("正确答案：A"))
        assertTrue(context.contains("我的作答：A"))
        assertTrue(context.contains("作答结果：正确"))
        assertTrue(context.contains("题目解析：解析内容"))
        assertTrue(context.contains("标签：标签A、标签B"))
    }

    @Test
    fun questionIdsAreStableAndDistinct() {
        val first = buildQuestionId("牌组", QuestionType.SINGLE, "题目", listOf("甲", "乙"), listOf(0), "")
        val second = buildQuestionId("牌组", QuestionType.SINGLE, "题目", listOf("甲", "乙"), listOf(0), "")
        val otherDeck = buildQuestionId("另一组", QuestionType.SINGLE, "题目", listOf("甲", "乙"), listOf(0), "")
        val otherAnswer = buildQuestionId("牌组", QuestionType.SINGLE, "题目", listOf("甲", "乙"), listOf(1), "")
        assertEquals(first, second)
        assertNotEquals(first, otherDeck)
        assertNotEquals(first, otherAnswer)
        assertEquals(24, first.length)
        assertTrue(first.matches(Regex("[0-9a-f]{24}")))
    }

    @Test
    fun schedulerPreviewForReviewCardUsesInterval() {
        val previous = CardProgress(
            questionId = "q",
            intervalDays = 10.0,
            ease = 2.5,
            lastReviewedAt = 1L,
            firstReviewedAt = 1L
        )
        assertEquals("12 天", Scheduler.previewLabel(previous, Grade.HARD, 100_000L))
        assertEquals("25 天", Scheduler.previewLabel(previous, Grade.GOOD, 100_000L))
        assertEquals("10 分钟", Scheduler.previewLabel(previous, Grade.AGAIN, 100_000L))
    }
}
