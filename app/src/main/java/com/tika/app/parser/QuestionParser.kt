package com.tika.app.parser

import com.tika.app.model.Question
import com.tika.app.model.QuestionType
import com.tika.app.model.buildQuestionId
import com.tika.app.model.optionLetter
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale

data class ParseResult(
    val questions: List<Question> = emptyList(),
    val errors: List<String> = emptyList()
)

private class QuestionParseException(message: String) : Exception(message)

/**
 * 支持两种本地题库文件：
 *
 * JSON：数组、{ "questions": [...] }、{ "cards": [...] }、{ "items": [...] }，
 *       或 { "decks": [{ "name": "...", "questions": [...] }] }。
 *
 * CSV：表头至少包含题目（question/stem/front/题目）和答案（answer/correct/答案/back）。
 *      推荐列：deck,type,question,options,answer,explanation,tags，
 *      或使用 optionA … optionH 列。选项用 | 分隔。
 *
 * 单个格式不正确的条目会被跳过并记录错误，不影响同一文件内的其他题目。
 */
object QuestionParser {
    private val answerDelimiters = Regex("[|｜,，;；、\\s]+")
    private val tagDelimiters = Regex("[|｜,，;；]")
    private val optionLabelRegex =
        Regex("^\\s*(?:[（(]([A-Ha-h])[）)]|([A-Ha-h])\\s*[.、．:：])\\s*")
    private val bareOptionLetterRegex = Regex("^\\s*([A-H])\\s+(?=\\S)")

    fun parseFile(fileName: String, content: String): ParseResult {
        val fallbackDeck = fileName.substringBeforeLast('.').trim().ifBlank { "导入题库" }
        val cleaned = content.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) return ParseResult(errors = listOf("文件为空"))
        return try {
            if (cleaned.startsWith("[") || cleaned.startsWith("{")) {
                parseJson(cleaned, fallbackDeck)
            } else {
                parseCsv(cleaned, fallbackDeck)
            }
        } catch (e: Exception) {
            ParseResult(errors = listOf("解析失败：${e.message ?: "未知错误"}"))
        }
    }

    // ---------------------------------------------------------------------
    // JSON
    // ---------------------------------------------------------------------

    fun parseJson(text: String, defaultDeck: String): ParseResult {
        val errors = mutableListOf<String>()
        val parsed = mutableListOf<Question>()
        val ids = mutableSetOf<String>()

        val root: Any? = try {
            JSONTokener(text.removePrefix("\uFEFF")).nextValue()
        } catch (e: JSONException) {
            return ParseResult(errors = listOf("JSON 解析失败：${e.message ?: "格式不正确"}"))
        }

        val items = mutableListOf<Pair<JSONObject, Pair<String, String>>>()
        when (root) {
            is JSONArray -> {
                for (index in 0 until root.length()) {
                    val obj = root.optJSONObject(index)
                    if (obj == null) {
                        errors += "第 ${index + 1} 项不是题目对象"
                    } else {
                        items += obj to (defaultDeck to "第 ${index + 1} 项")
                    }
                }
            }

            is JSONObject -> {
                val decks = root.optJSONArray("decks")
                if (decks != null) {
                    for (deckIndex in 0 until decks.length()) {
                        val deckObj = decks.optJSONObject(deckIndex)
                        if (deckObj == null) {
                            errors += "decks 第 ${deckIndex + 1} 项不是对象"
                            continue
                        }
                        val deckName = firstNonBlank(
                            stringField(deckObj, "name"),
                            stringField(deckObj, "deck"),
                            stringField(deckObj, "title")
                        ).ifBlank { "牌组 ${deckIndex + 1}" }
                        val questions = firstArray(deckObj, "questions", "cards", "items")
                        if (questions == null) {
                            errors += "牌组「$deckName」缺少 questions 数组"
                            continue
                        }
                        for (index in 0 until questions.length()) {
                            val obj = questions.optJSONObject(index)
                            if (obj == null) {
                                errors += "牌组「$deckName」第 ${index + 1} 题不是对象"
                            } else {
                                items += obj to (deckName to "牌组「$deckName」第 ${index + 1} 题")
                            }
                        }
                    }
                } else {
                    val questions = firstArray(root, "questions", "cards", "items")
                    if (questions != null) {
                        for (index in 0 until questions.length()) {
                            val obj = questions.optJSONObject(index)
                            if (obj == null) {
                                errors += "第 ${index + 1} 项不是题目对象"
                            } else {
                                items += obj to (defaultDeck to "第 ${index + 1} 项")
                            }
                        }
                    } else if (root.has("question") || root.has("front") || root.has("stem")) {
                        items += root to (defaultDeck to "第 1 题")
                    } else {
                        errors += "JSON 中缺少 questions / cards / items / decks 数组"
                    }
                }
            }

            else -> errors += "JSON 顶层应为对象或数组"
        }

        items.forEach { (obj, context) ->
            val (fallbackDeck, label) = context
            try {
                val question = parseJsonQuestion(obj, fallbackDeck)
                if (ids.add(question.id)) {
                    parsed += question
                } else {
                    errors += "$label：与前面的题目重复，已跳过"
                }
            } catch (e: Exception) {
                errors += "$label：${e.message ?: "格式不正确"}"
            }
        }

        if (parsed.isEmpty() && errors.isEmpty()) {
            errors += "没有识别到题目，请检查字段名称"
        }
        return ParseResult(parsed, errors)
    }

    private fun parseJsonQuestion(obj: JSONObject, fallbackDeck: String): Question {
        val frontField = stringField(obj, "front")
        val backField = firstNonBlank(
            stringField(obj, "back"),
            stringField(obj, "answerText"),
            stringField(obj, "backText")
        )
        val stem = firstNonBlank(
            stringField(obj, "question"),
            stringField(obj, "stem"),
            frontField,
            stringField(obj, "text"),
            stringField(obj, "title")
        )
        if (stem.isBlank()) throw QuestionParseException("缺少题目内容（question / stem / front）")

        val deck = stringField(obj, "deck").ifBlank { fallbackDeck.trim() }.ifBlank { "导入题库" }
        val explanation = firstNonBlank(
            stringField(obj, "explanation"),
            stringField(obj, "analysis"),
            stringField(obj, "rationale")
        )
        val tags = parseJsonTags(obj)
        val rawAnswer = jsonAnswer(obj)
        val cleanedOptions = parseJsonOptions(obj)
            .map { stripOptionLabel(it) }
            .filter { it.isNotEmpty() }

        val typeField = stringField(obj, "type")
        val explicitType = if (typeField.isNotBlank()) {
            QuestionType.fromWire(typeField)
                ?: throw QuestionParseException("不支持的题型「$typeField」，可用：single / multiple / true_false / fill / flashcard")
        } else {
            null
        }

        val type = explicitType ?: when {
            rawAnswer is Boolean -> QuestionType.TRUE_FALSE
            cleanedOptions.isNotEmpty() ->
                if (looksMultipleChoiceAnswer(rawAnswer, cleanedOptions)) QuestionType.MULTIPLE
                else QuestionType.SINGLE

            frontField.isNotBlank() || (rawAnswer == null && backField.isNotBlank()) -> QuestionType.FLASHCARD
            else -> QuestionType.FILL
        }

        return when (type) {
            QuestionType.TRUE_FALSE -> {
                val answer = rawAnswer ?: throw QuestionParseException("判断题缺少 answer")
                val correct = if (parseTrueFalse(answer)) listOf(0) else listOf(1)
                Question(
                    id = buildQuestionId(deck, type, stem, emptyList(), correct, ""),
                    deck = deck,
                    type = type,
                    stem = stem,
                    options = emptyList(),
                    correct = correct,
                    explanation = explanation,
                    tags = tags
                )
            }

            QuestionType.SINGLE, QuestionType.MULTIPLE -> {
                if (cleanedOptions.size < 2) {
                    throw QuestionParseException("选择题至少需要 2 个选项")
                }
                if (cleanedOptions.size > 26) {
                    throw QuestionParseException("选择题最多支持 26 个选项")
                }
                val answer = rawAnswer ?: throw QuestionParseException("选择题缺少 answer")
                val correct = parseChoiceIndexes(answer, cleanedOptions, type)
                if (type == QuestionType.SINGLE && correct.size != 1) {
                    throw QuestionParseException("单选题只能有一个答案")
                }
                Question(
                    id = buildQuestionId(deck, type, stem, cleanedOptions, correct, ""),
                    deck = deck,
                    type = type,
                    stem = stem,
                    options = cleanedOptions,
                    correct = correct,
                    explanation = explanation,
                    tags = tags
                )
            }

            QuestionType.FILL -> {
                val answerText = firstNonBlank(answerAsText(rawAnswer), backField)
                if (answerText.isBlank()) throw QuestionParseException("填空题缺少答案")
                Question(
                    id = buildQuestionId(deck, type, stem, emptyList(), emptyList(), answerText),
                    deck = deck,
                    type = type,
                    stem = stem,
                    options = emptyList(),
                    answerText = answerText,
                    explanation = explanation,
                    tags = tags
                )
            }

            QuestionType.FLASHCARD -> {
                val answerText = firstNonBlank(backField, answerAsText(rawAnswer))
                if (answerText.isBlank()) throw QuestionParseException("记忆卡缺少背面内容（back / answer）")
                Question(
                    id = buildQuestionId(deck, type, stem, emptyList(), emptyList(), answerText),
                    deck = deck,
                    type = type,
                    stem = stem,
                    options = emptyList(),
                    answerText = answerText,
                    explanation = explanation,
                    tags = tags
                )
            }
        }
    }

    private fun jsonAnswer(obj: JSONObject): Any? = when {
        obj.has("answer") && !obj.isNull("answer") -> obj.get("answer")
        obj.has("answers") && !obj.isNull("answers") -> obj.get("answers")
        obj.has("correct") && !obj.isNull("correct") -> obj.get("correct")
        else -> null
    }

    private fun parseJsonOptions(obj: JSONObject): List<String> {
        val array = firstArray(obj, "options", "choices")
        if (array != null) {
            val result = mutableListOf<String>()
            for (index in 0 until array.length()) {
                val text = array.optString(index, "").trim()
                if (text.isNotEmpty()) result += text
            }
            return result
        }

        val map = obj.optJSONObject("options") ?: obj.optJSONObject("choices")
        if (map != null) {
            return map.keys().asSequence()
                .sortedBy { it.lowercase(Locale.ROOT) }
                .mapNotNull { key -> map.optString(key, "").trim().takeIf { it.isNotEmpty() } }
                .toList()
        }

        val letterKeys = obj.keys().asSequence()
            .mapNotNull { key -> optionColumnIndex(key)?.let { key to it } }
            .sortedBy { it.second }
            .toList()
        if (letterKeys.isNotEmpty()) {
            val result = mutableListOf<String>()
            var expected = 0
            for ((key, index) in letterKeys) {
                if (index != expected) {
                    throw QuestionParseException("选项列应连续排列（optionA、optionB…）")
                }
                val text = obj.optString(key, "").trim()
                if (text.isNotEmpty()) result += text
                expected += 1
            }
            return result
        }
        return emptyList()
    }

    private fun parseJsonTags(obj: JSONObject): List<String> {
        if (!obj.has("tags") || obj.isNull("tags")) return emptyList()
        return when (val value = obj.get("tags")) {
            is JSONArray -> (0 until value.length())
                .mapNotNull { value.optString(it, "").trim().removePrefix("#").trim().takeIf { tag -> tag.isNotEmpty() } }
                .distinct()

            is String -> splitTags(value)
            else -> emptyList()
        }
    }

    // ---------------------------------------------------------------------
    // CSV
    // ---------------------------------------------------------------------

    fun parseCsv(text: String, defaultDeck: String): ParseResult {
        val cleaned = text.removePrefix("\uFEFF").trim()
        val delimiter = detectDelimiter(cleaned)
        val rows = try {
            parseCsvRows(cleaned, delimiter)
        } catch (e: Exception) {
            return ParseResult(errors = listOf("CSV 解析失败：${e.message ?: "引号或格式不正确"}"))
        }
        if (rows.isEmpty()) return ParseResult(errors = listOf("CSV 文件为空"))

        val headerRow = rows.firstOrNull { row -> row.any { it.isNotBlank() } }
            ?: return ParseResult(errors = listOf("CSV 缺少表头"))
        val headerIndex = rows.indexOf(headerRow)
        val layout = try {
            buildCsvLayout(headerRow)
        } catch (e: Exception) {
            return ParseResult(errors = listOf(e.message ?: "CSV 表头不正确"))
        }
        val errors = mutableListOf<String>()
        val parsed = mutableListOf<Question>()
        val ids = mutableSetOf<String>()

        for (rowIndex in (headerIndex + 1) until rows.size) {
            val row = rows[rowIndex]
            if (row.all { it.isBlank() }) continue
            try {
                val question = parseCsvRow(row, layout, defaultDeck)
                if (ids.add(question.id)) {
                    parsed += question
                } else {
                    errors += "第 ${rowIndex + 1} 行：与前面的题目重复，已跳过"
                }
            } catch (e: Exception) {
                errors += "第 ${rowIndex + 1} 行：${e.message ?: "格式不正确"}"
            }
        }

        if (parsed.isEmpty() && errors.isEmpty()) {
            errors += "没有识别到题目，请检查表头和数据"
        }
        return ParseResult(parsed, errors)
    }

    private fun parseCsvRow(
        row: List<String>,
        layout: CsvLayout,
        defaultDeck: String
    ): Question {
        fun cell(index: Int?): String =
            if (index == null || index !in row.indices) "" else row[index].trim()

        val stem = cell(layout.stem)
        if (stem.isBlank()) throw QuestionParseException("缺少题目")

        val deck = cell(layout.deck).ifBlank { defaultDeck.trim() }.ifBlank { "导入题库" }
        val answer = cell(layout.answer)
        val back = cell(layout.back)
        val optionCells = if (layout.optionColumns.isNotEmpty()) {
            val highest = layout.optionColumns.keys.maxOrNull() ?: -1
            val values = (0..highest).map { index ->
                val column = layout.optionColumns[index]
                    ?: throw QuestionParseException("选项列应连续排列（optionA、optionB…）")
                row.getOrNull(column)?.trim().orEmpty()
            }
            val lastFilled = values.indexOfLast { it.isNotEmpty() }
            if (lastFilled >= 0) {
                val trimmed = values.subList(0, lastFilled + 1)
                if (trimmed.any { it.isEmpty() }) throw QuestionParseException("选项列存在空缺")
                trimmed
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }.ifEmpty {
            cell(layout.options)
                .split('|', '｜')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }

        val options = optionCells.map { stripOptionLabel(it) }
        if (options.any { it.isEmpty() }) throw QuestionParseException("选项内容不能为空")

        val typeField = cell(layout.type)
        val explicitType = if (typeField.isNotBlank()) {
            QuestionType.fromWire(typeField)
                ?: throw QuestionParseException("不支持的题型「$typeField」")
        } else {
            null
        }
        if (explicitType == QuestionType.MULTIPLE && options.isEmpty()) {
            throw QuestionParseException("多选题缺少选项")
        }

        val type = explicitType ?: when {
            options.isNotEmpty() ->
                if (looksMultipleChoiceAnswer(answer, options)) QuestionType.MULTIPLE
                else QuestionType.SINGLE

            layout.back != null || layout.usesFront -> QuestionType.FLASHCARD
            looksTrueFalseAnswer(answer) -> QuestionType.TRUE_FALSE
            else -> QuestionType.FILL
        }

        val explanation = cell(layout.explanation)
        val tags = splitTags(cell(layout.tags))

        return when (type) {
            QuestionType.TRUE_FALSE -> {
                val raw = answer.ifBlank { back }
                if (raw.isBlank()) throw QuestionParseException("判断题缺少答案")
                val correct = if (parseTrueFalse(raw)) listOf(0) else listOf(1)
                Question(
                    id = buildQuestionId(deck, type, stem, emptyList(), correct, ""),
                    deck = deck,
                    type = type,
                    stem = stem,
                    correct = correct,
                    explanation = explanation,
                    tags = tags
                )
            }

            QuestionType.SINGLE, QuestionType.MULTIPLE -> {
                if (options.size < 2) throw QuestionParseException("选择题至少需要 2 个选项")
                if (options.size > 26) throw QuestionParseException("选择题最多支持 26 个选项")
                if (answer.isBlank()) throw QuestionParseException("选择题缺少答案")
                val correct = parseChoiceIndexes(answer, options, type)
                if (type == QuestionType.SINGLE && correct.size != 1) {
                    throw QuestionParseException("单选题只能有一个答案")
                }
                Question(
                    id = buildQuestionId(deck, type, stem, options, correct, ""),
                    deck = deck,
                    type = type,
                    stem = stem,
                    options = options,
                    correct = correct,
                    explanation = explanation,
                    tags = tags
                )
            }

            QuestionType.FILL -> {
                val answerText = answer.ifBlank { back }
                if (answerText.isBlank()) throw QuestionParseException("填空题缺少答案")
                Question(
                    id = buildQuestionId(deck, type, stem, emptyList(), emptyList(), answerText),
                    deck = deck,
                    type = type,
                    stem = stem,
                    answerText = answerText,
                    explanation = explanation,
                    tags = tags
                )
            }

            QuestionType.FLASHCARD -> {
                val answerText = back.ifBlank { answer }
                if (answerText.isBlank()) throw QuestionParseException("记忆卡缺少 back 列")
                Question(
                    id = buildQuestionId(deck, type, stem, emptyList(), emptyList(), answerText),
                    deck = deck,
                    type = type,
                    stem = stem,
                    answerText = answerText,
                    explanation = explanation,
                    tags = tags
                )
            }
        }
    }

    private data class CsvLayout(
        val stem: Int?,
        val answer: Int?,
        val back: Int?,
        val deck: Int?,
        val type: Int?,
        val options: Int?,
        val optionColumns: Map<Int, Int>,
        val explanation: Int?,
        val tags: Int?,
        val usesFront: Boolean
    )

    private fun buildCsvLayout(headerRow: List<String>): CsvLayout {
        var stem: Int? = null
        var answer: Int? = null
        var back: Int? = null
        var deck: Int? = null
        var type: Int? = null
        var options: Int? = null
        var explanation: Int? = null
        var tags: Int? = null
        var usesFront = false
        val optionColumns = mutableMapOf<Int, Int>()

        headerRow.forEachIndexed { column, rawHeader ->
            val header = normalizeHeader(rawHeader)
            if (header.isEmpty()) return@forEachIndexed
            when {
                header in setOf("deck", "牌组", "分组", "分类", "题库") && deck == null -> deck = column
                header in setOf("type", "题型", "类型") && type == null -> type = column
                header in setOf("question", "stem", "题目", "问题", "题干") && stem == null -> stem = column
                header == "front" || header == "正面" -> {
                    if (stem == null) stem = column
                    usesFront = true
                }

                header in setOf("options", "option", "choices", "选项") && options == null -> options = column
                header in setOf("answer", "answers", "correct", "答案", "正确答案") && answer == null -> answer = column
                header in setOf("back", "背面") && back == null -> back = column
                header in setOf("explanation", "analysis", "rationale", "解析", "说明") && explanation == null -> explanation = column
                header in setOf("tags", "tag", "标签") && tags == null -> tags = column
                else -> {
                    val optionIndex = optionColumnIndex(header)
                    if (optionIndex != null && optionIndex !in optionColumns) {
                        optionColumns[optionIndex] = column
                    }
                }
            }
        }

        if (stem == null) {
            throw IllegalArgumentException("无法识别表头：缺少题目列（question / stem / front / 题目）")
        }
        if (answer == null && back == null) {
            throw IllegalArgumentException("无法识别表头：缺少答案列（answer / correct / back / 答案）")
        }
        return CsvLayout(stem, answer, back, deck, type, options, optionColumns, explanation, tags, usesFront)
    }

    private fun normalizeHeader(raw: String): String =
        raw.removePrefix("\uFEFF").trim().lowercase(Locale.ROOT)
            .replace(Regex("[\\s_\\-]+"), "")

    private fun optionColumnIndex(rawHeader: String): Int? {
        val header = normalizeHeader(rawHeader)
        val patterns = listOf(
            Regex("^option([a-h])$"),
            Regex("^选项([a-h])$"),
            Regex("^([a-h])选项$"),
            Regex("^([a-h])$")
        )
        for (pattern in patterns) {
            val match = pattern.matchEntire(header) ?: continue
            val letter = match.groupValues[1].first().uppercaseChar()
            if (letter in 'A'..'H') return letter.code - 'A'.code
        }
        return null
    }

    private fun detectDelimiter(text: String): Char {
        val counts = mapOf(',' to 0, '\t' to 0, ';' to 0)
        val mutable = counts.toMutableMap()
        var inQuotes = false
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            when {
                ch == '"' -> {
                    if (inQuotes && index + 1 < text.length && text[index + 1] == '"') {
                        index += 1
                    } else {
                        inQuotes = !inQuotes
                    }
                }

                !inQuotes && (ch == '\n' || ch == '\r') -> break
                !inQuotes && mutable.containsKey(ch) -> mutable[ch] = mutable.getValue(ch) + 1
            }
            index += 1
        }
        return mutable.maxByOrNull { it.value }?.key ?: ','
    }

    private fun parseCsvRows(text: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            if (inQuotes) {
                if (ch == '"') {
                    if (index + 1 < text.length && text[index + 1] == '"') {
                        field.append('"')
                        index += 1
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> if (field.isEmpty()) inQuotes = true else field.append(ch)
                    delimiter -> {
                        row.add(field.toString())
                        field.setLength(0)
                    }

                    '\r' -> {
                        if (index + 1 < text.length && text[index + 1] == '\n') index += 1
                        row.add(field.toString())
                        field.setLength(0)
                        rows.add(row)
                        row = mutableListOf()
                    }

                    '\n' -> {
                        row.add(field.toString())
                        field.setLength(0)
                        rows.add(row)
                        row = mutableListOf()
                    }

                    else -> field.append(ch)
                }
            }
            index += 1
        }
        if (inQuotes) throw IllegalArgumentException("引号未闭合")
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows
    }

    // ---------------------------------------------------------------------
    // 通用解析
    // ---------------------------------------------------------------------

    private fun parseChoiceIndexes(raw: Any?, options: List<String>, type: QuestionType): List<Int> {
        if (raw == null) throw QuestionParseException("缺少答案")

        fun resolveToken(token: String): List<Int> {
            val clean = token.trim()
            if (clean.isEmpty()) return emptyList()
            val exact = options.indexOfFirst {
                normalizeForMatch(it) == normalizeForMatch(clean) ||
                    normalizeForMatch(it) == normalizeForMatch(stripOptionLabel(clean))
            }
            if (exact >= 0) return listOf(exact)

            if (type == QuestionType.MULTIPLE && clean.length > 1 &&
                clean.all { it.uppercaseChar() in 'A'..'Z' }
            ) {
                return clean.map { it.uppercaseChar().code - 'A'.code }
            }
            if (clean.length == 1) {
                val letter = clean[0].uppercaseChar()
                if (letter in 'A'..'Z') return listOf(letter.code - 'A'.code)
            }
            clean.toIntOrNull()?.let { number ->
                return listOf(if (number == 0) 0 else number - 1)
            }
            throw QuestionParseException("无法识别答案「$token」，请使用字母 A/B/C 或选项原文")
        }

        val tokens = mutableListOf<String>()
        when (raw) {
            is JSONArray -> {
                for (index in 0 until raw.length()) {
                    val item = raw.opt(index)
                    when (item) {
                        is String -> tokens += item.trim()
                        is Number -> tokens += item.toString()
                        is Boolean -> tokens += item.toString()
                        else -> throw QuestionParseException("答案数组中的第 ${index + 1} 项格式不正确")
                    }
                }
            }

            is String -> {
                val clean = raw.trim()
                if (clean.isEmpty()) throw QuestionParseException("缺少答案")
                options.indexOfFirst { normalizeForMatch(it) == normalizeForMatch(clean) }
                    .takeIf { it >= 0 }
                    ?.let { return listOf(it) }
                tokens += answerDelimiters.split(clean).filter { it.isNotBlank() }
            }

            is Number, is Boolean -> tokens += raw.toString()
            else -> throw QuestionParseException("答案格式不正确")
        }

        if (tokens.isEmpty()) throw QuestionParseException("缺少答案")
        val result = mutableSetOf<Int>()
        for (token in tokens) {
            val resolved = resolveToken(token)
            if (resolved.isEmpty()) continue
            for (index in resolved) {
                if (index !in options.indices) {
                    throw QuestionParseException("答案「$token」超出选项范围（共 ${options.size} 个选项）")
                }
                result += index
            }
        }
        if (result.isEmpty()) throw QuestionParseException("缺少答案")
        if (type == QuestionType.SINGLE && result.size > 1) {
            throw QuestionParseException("单选题只能有一个答案，当前为 ${result.sorted().joinToString("、") { optionLetter(it) }}")
        }
        return result.sorted()
    }

    private fun parseTrueFalse(raw: Any?): Boolean {
        return when (raw) {
            is Boolean -> raw
            is Number -> when (raw.toInt()) {
                1 -> true
                0 -> false
                else -> throw QuestionParseException("判断题答案应为 true/false 或 1/0")
            }

            is JSONArray -> {
                if (raw.length() != 1) throw QuestionParseException("判断题只能有一个答案")
                parseTrueFalse(raw.opt(0))
            }

            is String -> {
                val value = raw.trim().lowercase(Locale.ROOT)
                when (value) {
                    "true", "t", "1", "对", "正确", "是", "√", "yes", "y", "a" -> true
                    "false", "f", "0", "错", "错误", "否", "×", "x", "no", "n", "b" -> false
                    else -> throw QuestionParseException("判断题答案应使用 true/false、对/错 或 A/B（A=正确，B=错误）")
                }
            }

            else -> throw QuestionParseException("判断题答案格式不正确")
        }
    }

    private fun looksTrueFalseAnswer(raw: String): Boolean {
        val value = raw.trim().lowercase(Locale.ROOT)
        return value in setOf(
            "true", "false", "t", "f", "对", "错", "正确", "错误", "是", "否", "√", "×", "yes", "no"
        )
    }

    private fun looksMultipleChoiceAnswer(raw: Any?, options: List<String>): Boolean {
        if (raw is JSONArray) return raw.length() > 1
        if (raw !is String) return false
        val clean = raw.trim()
        if (clean.isEmpty()) return false
        if (options.any { normalizeForMatch(it) == normalizeForMatch(clean) || normalizeForMatch(it) == normalizeForMatch(stripOptionLabel(clean)) }) {
            return false
        }
        val parts = answerDelimiters.split(clean).filter { it.isNotBlank() }
        if (parts.size > 1) return true
        return clean.length > 1 && clean.all { it.uppercaseChar() in 'A'..'Z' }
    }

    private fun answerAsText(raw: Any?): String = when (raw) {
        null -> ""
        is String -> raw.trim()
        is JSONArray -> (0 until raw.length())
            .mapNotNull { index -> raw.opt(index)?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
            .joinToString("|")

        else -> raw.toString().trim()
    }

    private fun splitTags(raw: String): List<String> =
        tagDelimiters.split(raw)
            .map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    private fun stripOptionLabel(raw: String): String {
        val trimmed = raw.trim()
        val stripped = trimmed.replaceFirst(optionLabelRegex, "")
        if (stripped != trimmed) return stripped.trim()
        val bare = trimmed.replaceFirst(bareOptionLetterRegex, "")
        return if (bare != trimmed) bare.trim() else trimmed
    }

    private fun normalizeForMatch(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun stringField(obj: JSONObject, key: String): String {
        if (!obj.has(key) || obj.isNull(key)) return ""
        val value = obj.opt(key) ?: return ""
        return if (value is String) value.trim() else value.toString().trim()
    }

    private fun firstNonBlank(vararg values: String?): String =
        values.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

    private fun firstArray(obj: JSONObject, vararg keys: String): JSONArray? {
        keys.forEach { key ->
            val value = obj.opt(key)
            if (value is JSONArray) return value
        }
        return null
    }
}
