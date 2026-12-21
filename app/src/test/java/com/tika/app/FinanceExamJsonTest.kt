package com.tika.app

import com.tika.app.model.QuestionType
import com.tika.app.parser.QuestionParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FinanceExamJsonTest {
    @Test
    fun financeExamJsonImportsAsTwoDecks() {
        val file = listOf(
            File("../sample-data/finance-exam.json"),
            File("sample-data/finance-exam.json")
        ).firstOrNull { it.isFile }
            ?: throw IllegalStateException("找不到 sample-data/finance-exam.json，cwd=${File(".").absolutePath}")

        val result = QuestionParser.parseFile(file.name, file.readText(Charsets.UTF_8))

        assertEquals(emptyList<String>(), result.errors)
        assertEquals(535, result.questions.size)

        val byDeck = result.questions.groupBy { it.deck }
        assertEquals(461, byDeck["金融入门考试·知识点（461张）"]?.size)
        assertEquals(74, byDeck["金融入门考试·例题（74题）"]?.size)

        val types = result.questions.groupingBy { it.type }.eachCount()
        assertEquals(461, types[QuestionType.FLASHCARD])
        assertEquals(74, types[QuestionType.SINGLE])

        result.questions.forEach { question ->
            assertTrue(question.stem.isNotBlank())
            if (question.type == QuestionType.SINGLE) {
                assertTrue(question.options.size >= 2)
                assertTrue(question.explanation.isNotBlank())
            } else {
                assertTrue(question.answerText.isNotBlank())
            }
        }
    }
}
