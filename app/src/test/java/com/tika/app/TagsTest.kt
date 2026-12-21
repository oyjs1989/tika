package com.tika.app

import com.tika.app.model.normalizeTags
import com.tika.app.model.parseTagInput
import org.junit.Assert.assertEquals
import org.junit.Test

class TagsTest {
    @Test
    fun parsesOneTagPerLineAndCommaSeparatedTags() {
        val parsed = parseTagInput("#难记, 易混\n金融 入门\n\n知识点；拓展|例题")
        assertEquals(listOf("难记", "易混", "金融 入门", "知识点", "拓展", "例题"), parsed)
    }

    @Test
    fun normalizesStripsHashDropsBlankAndRemovesDuplicates() {
        val normalized = normalizeTags(listOf("  A  ", "#B", "A", "", "  #  ", "#B"))
        assertEquals(listOf("A", "B"), normalized)
    }

    @Test
    fun emptyInputProducesNoTags() {
        assertEquals(emptyList<String>(), parseTagInput(" , \n \n"))
        assertEquals(emptyList<String>(), normalizeTags(emptyList()))
    }
}
