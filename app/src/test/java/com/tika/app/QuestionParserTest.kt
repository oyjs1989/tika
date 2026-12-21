package com.tika.app

import com.tika.app.model.QuestionType
import com.tika.app.parser.QuestionParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionParserTest {
    @Test
    fun parsesJsonArrayWithAllQuestionTypes() {
        val json = """
            [
              {"deck":"网络","type":"single","question":"Q1","options":["A. 200 OK","301","404","500"],"answer":"A","explanation":"解析1","tags":["HTTP","网络"]},
              {"type":"multiple","question":"Q2","options":["GET","HEAD","POST"],"answer":["A","B"]},
              {"type":"true_false","question":"Q3","answer":true},
              {"type":"fill","question":"Q4","answer":"网络层|网络"},
              {"deck":"AI","type":"flashcard","front":"Q5","back":"答案5"}
            ]
        """.trimIndent()

        val result = QuestionParser.parseJson(json, "默认牌组")
        assertTrue(result.errors.toString(), result.errors.isEmpty())
        assertEquals(5, result.questions.size)

        val single = result.questions[0]
        assertEquals("网络", single.deck)
        assertEquals(QuestionType.SINGLE, single.type)
        assertEquals("Q1", single.stem)
        assertEquals(listOf("200 OK", "301", "404", "500"), single.options)
        assertEquals(listOf(0), single.correct)
        assertEquals("解析1", single.explanation)
        assertEquals(listOf("HTTP", "网络"), single.tags)

        val multiple = result.questions[1]
        assertEquals("默认牌组", multiple.deck)
        assertEquals(QuestionType.MULTIPLE, multiple.type)
        assertEquals(listOf(0, 1), multiple.correct)

        val trueFalse = result.questions[2]
        assertEquals(QuestionType.TRUE_FALSE, trueFalse.type)
        assertEquals(listOf(0), trueFalse.correct)
        assertEquals(listOf("正确", "错误"), trueFalse.displayOptions())

        val fill = result.questions[3]
        assertEquals(QuestionType.FILL, fill.type)
        assertEquals("网络层|网络", fill.answerText)

        val flashcard = result.questions[4]
        assertEquals("AI", flashcard.deck)
        assertEquals(QuestionType.FLASHCARD, flashcard.type)
        assertEquals("Q5", flashcard.stem)
        assertEquals("答案5", flashcard.answerText)

        assertEquals(result, QuestionParser.parseJson(json, "默认牌组"))
    }

    @Test
    fun parsesNestedDecksAndInfersTypes() {
        val json = """
            {
              "decks": [
                {"name":"牌组一","questions":[
                  {"question":"选择题","options":["甲","乙"],"answer":"A"},
                  {"front":"卡片正面","back":"卡片背面"}
                ]},
                {"name":"牌组二","cards":[
                  {"type":"true_false","question":"判断题","answer":false}
                ]}
              ]
            }
        """.trimIndent()

        val result = QuestionParser.parseJson(json, "忽略")
        assertTrue(result.errors.toString(), result.errors.isEmpty())
        assertEquals(3, result.questions.size)

        assertEquals("牌组一", result.questions[0].deck)
        assertEquals(QuestionType.SINGLE, result.questions[0].type)
        assertEquals(listOf(0), result.questions[0].correct)
        assertEquals("牌组一", result.questions[1].deck)
        assertEquals(QuestionType.FLASHCARD, result.questions[1].type)
        assertEquals("卡片背面", result.questions[1].answerText)
        assertEquals("牌组二", result.questions[2].deck)
        assertEquals(QuestionType.TRUE_FALSE, result.questions[2].type)
        assertEquals(listOf(1), result.questions[2].correct)
    }

    @Test
    fun keepsValidItemsWhenAnotherItemIsInvalid() {
        val json = """
            {"questions":[
              {"question":"有效题","answer":"答案"},
              {"type":"unknown","question":"无效题","answer":"x"},
              {"question":"选项题","options":["甲","乙"],"answer":"甲"}
            ]}
        """.trimIndent()
        val result = QuestionParser.parseJson(json, "默认")
        assertEquals(2, result.questions.size)
        assertEquals(1, result.errors.size)
        assertTrue(result.errors[0].contains("不支持的题型"))
        assertEquals(QuestionType.FILL, result.questions[0].type)
        assertEquals("默认", result.questions[0].deck)
        assertEquals(QuestionType.SINGLE, result.questions[1].type)
        assertEquals(listOf(0), result.questions[1].correct)
    }

    @Test
    fun infersMultipleChoiceFromDelimitedAnswer() {
        val json = """
            {"question":"多选题","options":["甲","乙","丙"],"answer":"A|C"}
        """.trimIndent()
        val result = QuestionParser.parseJson(json, "默认")
        assertTrue(result.errors.toString(), result.errors.isEmpty())
        assertEquals(QuestionType.MULTIPLE, result.questions[0].type)
        assertEquals(listOf(0, 2), result.questions[0].correct)
    }

    @Test
    fun parsesLetterStringAsMultipleChoice() {
        val json = """
            {"type":"multiple","question":"多选题","options":["甲","乙","丙"],"answer":"AC"}
        """.trimIndent()
        val result = QuestionParser.parseJson(json, "默认")
        assertTrue(result.errors.toString(), result.errors.isEmpty())
        assertEquals(listOf(0, 2), result.questions[0].correct)
    }

    @Test
    fun prefersChoiceWhenOptionsExistAndBackForCardInference() {
        val withOptions = QuestionParser.parseJson(
            """{"front":"这其实是题干","options":["甲","乙"],"answer":"A"}""",
            "默认"
        )
        assertTrue(withOptions.errors.toString(), withOptions.errors.isEmpty())
        assertEquals(QuestionType.SINGLE, withOptions.questions[0].type)
        assertEquals(listOf("甲", "乙"), withOptions.questions[0].options)

        val withBack = QuestionParser.parseJson(
            """{"question":"问题","back":"背面"}""",
            "默认"
        )
        assertTrue(withBack.errors.toString(), withBack.errors.isEmpty())
        assertEquals(QuestionType.FLASHCARD, withBack.questions[0].type)
        assertEquals("背面", withBack.questions[0].answerText)
    }

    @Test
    fun supportsSingleQuestionObjectAtRoot() {
        val result = QuestionParser.parseJson("""{"front":"正面","back":"背面"}""", "默认")
        assertTrue(result.errors.toString(), result.errors.isEmpty())
        assertEquals(1, result.questions.size)
        assertEquals(QuestionType.FLASHCARD, result.questions[0].type)
        assertEquals("默认", result.questions[0].deck)
    }

    @Test
    fun reportsMalformedJsonWithoutThrowing() {
        val result = QuestionParser.parseJson("{not json", "默认")
        assertTrue(result.questions.isEmpty())
        assertTrue(result.errors.any { it.contains("JSON") })
    }

    @Test
    fun parsesCsvWithQuotedCommasAndPipeOptions() {
        val csv = """
            deck,type,question,options,answer,explanation,tags
            网络,single,"HTTP 状态码 200 表示什么？","成功, OK|重定向|客户端错误|服务端错误",A,"2xx 表示成功",HTTP|网络
            网络,multiple,"哪些是安全方法？",GET|HEAD|POST|DELETE,A|C,安全方法说明,HTTP
        """.trimIndent()
        val result = QuestionParser.parseCsv(csv, "默认")
        assertTrue(result.errors.toString(), result.errors.isEmpty())
        assertEquals(2, result.questions.size)

        val single = result.questions[0]
        assertEquals("网络", single.deck)
        assertEquals(QuestionType.SINGLE, single.type)
        assertEquals(listOf("成功, OK", "重定向", "客户端错误", "服务端错误"), single.options)
        assertEquals(listOf(0), single.correct)
        assertEquals("2xx 表示成功", single.explanation)
        assertEquals(listOf("HTTP", "网络"), single.tags)

        val multiple = result.questions[1]
        assertEquals(QuestionType.MULTIPLE, multiple.type)
        assertEquals(listOf(0, 2), multiple.correct)
    }

    @Test
    fun parsesCsvOptionColumns() {
        val csv = """
            deck,type,question,optionA,optionB,optionC,optionD,answer,explanation,tags
            测试,single,选择 B,选项一,选项二,选项三,选项四,B,解析,标签
        """.trimIndent()
        val result = QuestionParser.parseCsv(csv, "默认")
        assertTrue(result.errors.toString(), result.errors.isEmpty())
        val q = result.questions[0]
        assertEquals("测试", q.deck)
        assertEquals(listOf("选项一", "选项二", "选项三", "选项四"), q.options)
        assertEquals(listOf(1), q.correct)
        assertEquals("解析", q.explanation)
        assertEquals(listOf("标签"), q.tags)
    }

    @Test
    fun parsesFrontBackCsvAsFlashcards() {
        val csv = """
            front,back,tags
            正面,背面,卡片
        """.trimIndent()
        val result = QuestionParser.parseCsv(csv, "默认")
        assertTrue(result.errors.toString(), result.errors.isEmpty())
        val q = result.questions[0]
        assertEquals(QuestionType.FLASHCARD, q.type)
        assertEquals("正面", q.stem)
        assertEquals("背面", q.answerText)
        assertEquals("默认", q.deck)
        assertEquals(listOf("卡片"), q.tags)
    }

    @Test
    fun infersTrueFalseAndMultipleWhenTypeColumnIsMissing() {
        val trueFalse = QuestionParser.parseCsv("question,answer\nTCP 可靠吗,true", "默认")
        assertTrue(trueFalse.errors.toString(), trueFalse.errors.isEmpty())
        assertEquals(QuestionType.TRUE_FALSE, trueFalse.questions[0].type)
        assertEquals(listOf(0), trueFalse.questions[0].correct)

        val multiple = QuestionParser.parseCsv("question,options,answer\n多选题,A|B|C,A|C", "默认")
        assertTrue(multiple.errors.toString(), multiple.errors.isEmpty())
        assertEquals(QuestionType.MULTIPLE, multiple.questions[0].type)
        assertEquals(listOf(0, 2), multiple.questions[0].correct)
    }

    @Test
    fun skipsInvalidCsvRowsAndKeepsValidOnes() {
        val csv = """
            question,options,answer
            好的,甲|乙,A
            坏的,只有一个,A
            坏答案,甲|乙,Z
        """.trimIndent()
        val result = QuestionParser.parseCsv(csv, "默认")
        assertEquals(1, result.questions.size)
        assertEquals(2, result.errors.size)
        assertTrue(result.errors.any { it.contains("至少需要 2 个选项") })
        assertTrue(result.errors.any { it.contains("超出选项范围") })
    }

    @Test
    fun reportsUnrecognizedCsvHeader() {
        val result = QuestionParser.parseCsv("foo,bar\n1,2", "默认")
        assertTrue(result.questions.isEmpty())
        assertTrue(result.errors.any { it.contains("表头") })
    }

    @Test
    fun parseFileDetectsFormatAndUsesFileNameAsDeck() {
        val jsonResult = QuestionParser.parseFile(
            "我的题库.json",
            "\n  [{\"question\":\"Q\",\"answer\":\"A\"}]"
        )
        assertTrue(jsonResult.errors.toString(), jsonResult.errors.isEmpty())
        assertEquals("我的题库", jsonResult.questions[0].deck)
        assertEquals(QuestionType.FILL, jsonResult.questions[0].type)

        val csvResult = QuestionParser.parseFile(
            "导入.csv",
            "\uFEFFquestion,answer\nQ,A\n"
        )
        assertTrue(csvResult.errors.toString(), csvResult.errors.isEmpty())
        assertEquals("导入", csvResult.questions[0].deck)
        assertEquals(QuestionType.FILL, csvResult.questions[0].type)
        assertEquals("A", csvResult.questions[0].answerText)
    }

    @Test
    fun duplicateQuestionIdsAreDetectedWithinOneFile() {
        val json = """
            [
              {"deck":"重复组","type":"fill","question":"同一题","answer":"同一答案"},
              {"deck":"重复组","type":"fill","question":"同一题","answer":"同一答案"}
            ]
        """.trimIndent()
        val result = QuestionParser.parseJson(json, "默认")
        assertEquals(1, result.questions.size)
        assertNotNull(result.errors.firstOrNull())
        assertTrue(result.errors.any { it.contains("重复") })
    }
}
