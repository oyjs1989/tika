package com.tika.app

import com.tika.app.parser.TextDecoding
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset

class TextDecodingTest {
    @Test
    fun decodesUtf8WithBom() {
        val text = "题目,答案\n单选,正确"
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            text.toByteArray(Charsets.UTF_8)
        assertEquals(text, TextDecoding.decode(bytes))
    }

    @Test
    fun decodesPlainUtf8() {
        val text = "单选题,多选题,记忆卡"
        assertEquals(text, TextDecoding.decode(text.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun fallsBackToGbkForExcelCsv() {
        val text = "题目,答案\n问题一,正确\n问题二,错误"
        val bytes = text.toByteArray(Charset.forName("GBK"))
        assertEquals(text, TextDecoding.decode(bytes))
    }

    @Test
    fun decodesUtf16LittleEndianWithBom() {
        val text = "题库导入"
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            text.toByteArray(Charsets.UTF_16LE)
        assertEquals(text, TextDecoding.decode(bytes))
    }
}
