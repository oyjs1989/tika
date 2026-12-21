package com.tika.app

import com.tika.app.model.QuestionType
import com.tika.app.parser.QuestionParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GoInterviewJsonTest {
    @Test
    fun goInterviewJsonImportsAsTwoDecks() {
        val file = listOf(
            File("../sample-data/go-interview.json"),
            File("sample-data/go-interview.json")
        ).firstOrNull { it.isFile }
            ?: throw IllegalStateException("找不到 sample-data/go-interview.json，cwd=${File(".").absolutePath}")

        val result = QuestionParser.parseFile(file.name, file.readText(Charsets.UTF_8))

        assertEquals(emptyList<String>(), result.errors)
        assertEquals(53, result.questions.size)

        val byDeck = result.questions.groupBy { it.deck }
        assertEquals(28, byDeck["Go 面试题（背诵版）"]?.size)
        assertEquals(25, byDeck["Go 面试自测（25题）"]?.size)

        val types = result.questions.groupingBy { it.type }.eachCount()
        assertEquals(28, types[QuestionType.FLASHCARD])
        assertEquals(12, types[QuestionType.SINGLE])
        assertEquals(8, types[QuestionType.FILL])
        assertEquals(5, types[QuestionType.TRUE_FALSE])

        result.questions.forEach { question ->
            assertTrue(question.stem.isNotBlank())
            if (question.type != QuestionType.FLASHCARD) {
                assertTrue(question.explanation.isNotBlank())
            }
        }
    }
}
