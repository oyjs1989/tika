package com.tika.app.text

import java.util.Locale

/** 一段带重点标记的文本；同一段内可以同时加粗和高亮。 */
data class EmphasisSegment(
    val text: String,
    val bold: Boolean = false,
    val highlight: Boolean = false
)

/**
 * 卡片背面 / 解析里的轻量重点标记。
 *
 * 支持：
 * - `**重点**` 或 `<b>重点</b>` / `<strong>重点</strong>`：加粗
 * - `==重点==` 或 `<mark>重点</mark>`：重点高亮（同时加粗）
 *
 * 不配对、未闭合的标记按普通文字显示；`\*`、`\=`、`\<` 可输出字面字符。
 */
object EmphasisMarkup {
    fun parse(raw: String): List<EmphasisSegment> {
        if (raw.isEmpty()) return emptyList()
        val segments = mutableListOf<EmphasisSegment>()
        val buffer = StringBuilder()
        var bold = false
        var highlight = false

        fun flush() {
            if (buffer.isEmpty()) return
            val text = buffer.toString()
            buffer.setLength(0)
            val last = segments.lastOrNull()
            if (last != null && last.bold == bold && last.highlight == highlight) {
                segments[segments.lastIndex] = last.copy(text = last.text + text)
            } else {
                segments += EmphasisSegment(text = text, bold = bold, highlight = highlight)
            }
        }

        var index = 0
        while (index < raw.length) {
            val ch = raw[index]
            if (ch == '\\' && index + 1 < raw.length && raw[index + 1] in "\\*=<>") {
                buffer.append(raw[index + 1])
                index += 2
                continue
            }
            if (ch == '*' && index + 1 < raw.length && raw[index + 1] == '*') {
                if (bold || raw.indexOf("**", index + 2) >= 0) {
                    flush()
                    bold = !bold
                    index += 2
                    continue
                }
                buffer.append("**")
                index += 2
                continue
            }
            if (ch == '=' && index + 1 < raw.length && raw[index + 1] == '=') {
                if (highlight || raw.indexOf("==", index + 2) >= 0) {
                    flush()
                    highlight = !highlight
                    index += 2
                    continue
                }
                buffer.append("==")
                index += 2
                continue
            }
            if (ch == '<') {
                val end = raw.indexOf('>', index + 1)
                if (end > index && end - index <= 16) {
                    val tag = raw.substring(index, end + 1).trim().lowercase(Locale.ROOT)
                    val recognized = when (tag) {
                        "<b>", "<strong>" -> {
                            if (!bold) {
                                flush()
                                bold = true
                            }
                            true
                        }

                        "</b>", "</strong>" -> {
                            if (bold) {
                                flush()
                                bold = false
                            }
                            true
                        }

                        "<mark>" -> {
                            if (!highlight) {
                                flush()
                                highlight = true
                            }
                            true
                        }

                        "</mark>" -> {
                            if (highlight) {
                                flush()
                                highlight = false
                            }
                            true
                        }

                        else -> false
                    }
                    if (recognized) {
                        index = end + 1
                        continue
                    }
                }
            }
            buffer.append(ch)
            index += 1
        }
        flush()
        return segments
    }

    /** 去掉重点标记后用于纯文本展示。 */
    fun plainText(raw: String): String = parse(raw).joinToString("") { it.text }
}
