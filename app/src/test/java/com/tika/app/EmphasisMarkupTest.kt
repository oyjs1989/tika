package com.tika.app

import com.tika.app.text.EmphasisMarkup
import com.tika.app.text.EmphasisSegment
import org.junit.Assert.assertEquals
import org.junit.Test

class EmphasisMarkupTest {
    @Test
    fun boldAndHighlightUseMarkupMarkers() {
        assertEquals(
            listOf(
                EmphasisSegment("答案是 ", bold = false, highlight = false),
                EmphasisSegment("进程", bold = true, highlight = false),
                EmphasisSegment("，而 ", bold = false, highlight = false),
                EmphasisSegment("线程", bold = false, highlight = true),
                EmphasisSegment("负责调度。", bold = false, highlight = false)
            ),
            EmphasisMarkup.parse("答案是 **进程**，而 ==线程==负责调度。")
        )
    }

    @Test
    fun htmlTagsAndNestedMarkupWork() {
        assertEquals(
            listOf(
                EmphasisSegment(" 里的 ", bold = true, highlight = false),
                EmphasisSegment("重点", bold = true, highlight = true),
                EmphasisSegment(" 结束", bold = false, highlight = false)
            ),
            EmphasisMarkup.parse("<b><b> 里的 </b>**==重点==** 结束</b>")
        )
        assertEquals(
            listOf(
                EmphasisSegment("A", bold = false, highlight = false),
                EmphasisSegment("检索", bold = false, highlight = true),
                EmphasisSegment("B", bold = false, highlight = false)
            ),
            EmphasisMarkup.parse("<mark>检索</mark>".let { "A${it}B" })
        )
    }

    @Test
    fun unmatchedMarkersStayLiteral() {
        assertEquals(
            listOf(EmphasisSegment("2**3 和 a==b")),
            EmphasisMarkup.parse("2**3 和 a==b")
        )
    }

    @Test
    fun backslashEscapesMarkupCharacters() {
        assertEquals(
            listOf(EmphasisSegment("**不是加粗** 与 ==不是高亮==")),
            EmphasisMarkup.parse("\\**不是加粗\\** 与 \\==不是高亮\\==")
        )
        assertEquals("Hello <b>world</b>", EmphasisMarkup.plainText("Hello \\<b>world\\</b>"))
    }

    @Test
    fun plainTextRemovesMarkup() {
        assertEquals(
            "进程是资源分配单位，线程是调度单位。",
            EmphasisMarkup.plainText("**进程**是资源分配单位，==线程==是调度单位。")
        )
    }
}
