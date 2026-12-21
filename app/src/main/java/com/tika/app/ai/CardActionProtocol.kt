package com.tika.app.ai

import com.tika.app.model.CardAction
import com.tika.app.model.CardActionType
import com.tika.app.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * AI 与 App 之间的卡片操作协议。
 *
 * 不同 AI 服务商对原生 tool calling 的支持不一致，因此这里采用可移植的
 * 「回答末尾附一个 tika-action JSON 块」协议。App 负责剥离动作块、校验字段，
 * 并生成待用户确认的卡片操作；AI 不会直接改动本地数据。
 */
object CardActionProtocol {
    val PROMPT: String = """
        应用内卡片操作：当题目上下文中提供了当前题目，并且用户明确要求把记忆提示或标签保存到卡片、要求生成练习题，或你在记忆教练回答中生成了一条值得复用的记忆提示时，可以在回答末尾附加一个动作块。单纯解释题目、用户没有要求修改卡片或出题时，不要输出动作块，也不要主动增加练习题。
        动作块必须单独写成：
        ```tika-action
        {"version":1,"actions":[{"type":"save_memory_cue","text":"不超过 300 字的记忆提示"},{"type":"add_tags","tags":["难记","易混"]}]}
        ```
        出题时使用：
        ```tika-action
        {"version":1,"actions":[{"type":"create_question","questionType":"single","stem":"题干","options":["选项A","选项B","选项C","选项D"],"correct":[1],"explanation":"解析","tags":["AI出题"]}]}
        ```
        可用操作只有三种：
        - save_memory_cue：把 text 保存为当前卡片的记忆提示；会替换已有提示。若上下文里已有提示，请合并后再给出。text 不超过 300 字。
        - add_tags：给当前卡片追加 tags 中的标签，最多 6 个，每个不超过 12 个字。
        - create_question：在当前牌组创建一道新的单选（single）或多选题（multiple）。必须提供 stem、2-8 个互不重复的 options、从 0 开始的正确选项下标数组 correct（single 恰好 1 个，multiple 至少 2 个）、explanation 和可选 tags。生成题目时请确保题干、选项和答案自洽。
        一次最多 2 个动作。除 create_question 会把新题加入当前牌组外，其他动作只能操作题目上下文中的当前卡片。动作块不会直接执行，App 会在用户确认后应用；在动作块之外用自然语言说明你建议做什么，不要声称已经修改卡片。不要编造其他操作类型或字段。
    """.trimIndent()

    private const val MAX_ACTIONS = 2
    private const val MAX_CUE_CHARS = 1000
    private const val MAX_TAG_CHARS = 20
    private const val MAX_TAGS = 6
    private const val MAX_STEM_CHARS = 500
    private const val MAX_OPTION_CHARS = 200
    private const val MAX_OPTIONS = 8
    private const val MAX_EXPLANATION_CHARS = 1500

    private val blockRegex = Regex(
        pattern = "```tika-action[ \\t]*\\r?\\n(.*?)```",
        options = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    data class Parsed(
        val text: String,
        val actions: List<CardAction>
    )

    fun extract(
        content: String,
        questionId: String?,
        questionTitle: String = "",
        deck: String = ""
    ): Parsed {
        val matches = blockRegex.findAll(content).toList()
        if (matches.isEmpty()) return Parsed(content.trim(), emptyList())

        val visible = blockRegex.replace(content, "").trim()
        if (questionId.isNullOrBlank()) {
            val note = "当前没有打开题目，AI 生成的卡片操作未应用。"
            val text = if (visible.isEmpty()) note else "$visible\n\n$note"
            return Parsed(text, emptyList())
        }

        val qid = questionId
        val title = questionTitle.trim().take(200)
        val sourceDeck = deck.trim()
        val actions = mutableListOf<CardAction>()
        matches.forEach { match ->
            if (actions.size >= MAX_ACTIONS) return@forEach
            val root = runCatching { JSONObject(match.groupValues[1].trim()) }.getOrNull()
                ?: return@forEach
            if (root.optInt("version", 0) != 1) return@forEach
            val array = root.optJSONArray("actions") ?: return@forEach
            for (index in 0 until array.length()) {
                if (actions.size >= MAX_ACTIONS) break
                val obj = array.optJSONObject(index) ?: continue
                val type = CardActionType.fromWire(obj.optString("type")) ?: continue
                when (type) {
                    CardActionType.SAVE_MEMORY_CUE -> {
                        val cue = obj.optString("text", "").trim()
                        if (cue.isEmpty() || cue.length > MAX_CUE_CHARS) continue
                        actions += CardAction(
                            id = UUID.randomUUID().toString(),
                            type = type,
                            questionId = qid,
                            questionTitle = title,
                            cue = cue
                        )
                    }

                    CardActionType.ADD_TAGS -> {
                        val tags = parseTags(obj.optJSONArray("tags"))
                        if (tags.isNotEmpty()) {
                            actions += CardAction(
                                id = UUID.randomUUID().toString(),
                                type = type,
                                questionId = qid,
                                questionTitle = title,
                                tags = tags
                            )
                        }
                    }

                    CardActionType.CREATE_QUESTION -> {
                        if (sourceDeck.isBlank()) continue
                        val newType = QuestionType.fromWire(obj.optString("questionType"))
                        if (newType != QuestionType.SINGLE && newType != QuestionType.MULTIPLE) continue
                        val stem = obj.optString("stem", "").trim()
                        if (stem.isEmpty() || stem.length > MAX_STEM_CHARS) continue
                        val options = parseOptions(obj.optJSONArray("options")) ?: continue
                        val correct = parseCorrect(obj.optJSONArray("correct"), options.size) ?: continue
                        if (newType == QuestionType.SINGLE && correct.size != 1) continue
                        if (newType == QuestionType.MULTIPLE && correct.size < 2) continue
                        val explanation = obj.optString("explanation", "").trim()
                        if (explanation.length > MAX_EXPLANATION_CHARS) continue
                        val tags = parseTags(obj.optJSONArray("tags"))
                        actions += CardAction(
                            id = UUID.randomUUID().toString(),
                            type = type,
                            questionId = qid,
                            questionTitle = title,
                            tags = tags,
                            deck = sourceDeck,
                            questionType = newType,
                            stem = stem,
                            options = options,
                            correct = correct.sorted(),
                            explanation = explanation
                        )
                    }
                }
            }
        }
        return Parsed(visible, actions)
    }

    private fun parseTags(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val tags = mutableListOf<String>()
        for (index in 0 until array.length()) {
            if (tags.size >= MAX_TAGS) break
            val tag = array.optString(index, "").trim()
            if (tag.isEmpty() || tag.length > MAX_TAG_CHARS || tag in tags) continue
            tags += tag
        }
        return tags
    }

    private fun parseOptions(array: JSONArray?): List<String>? {
        if (array == null || array.length() !in 2..MAX_OPTIONS) return null
        val options = mutableListOf<String>()
        for (index in 0 until array.length()) {
            val option = array.optString(index, "").trim()
            if (option.isEmpty() || option.length > MAX_OPTION_CHARS) return null
            options += option
        }
        return if (options.distinct().size == options.size) options else null
    }

    private fun parseCorrect(array: JSONArray?, optionCount: Int): List<Int>? {
        if (array == null) return null
        val correct = mutableListOf<Int>()
        for (index in 0 until array.length()) {
            val position = when (val value = array.opt(index)) {
                is Number -> value.toInt()
                is String -> {
                    val text = value.trim()
                    when {
                        text.length == 1 && text[0].isLetter() -> text[0].uppercaseChar() - 'A'
                        else -> text.toIntOrNull() ?: -1
                    }
                }
                else -> -1
            }
            if (position !in 0 until optionCount) return null
            if (position !in correct) correct += position
        }
        return if (correct.isEmpty()) null else correct
    }
}
