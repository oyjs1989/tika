package com.tika.app.model

private val tagInputSeparators = Regex("[\\n\\r,，;；|｜]+")

/** 统一标签写法：去掉首尾空白和开头的 #，丢弃空标签并去重。 */
fun normalizeTags(tags: List<String>): List<String> =
    tags.asSequence()
        .map { it.trim().removePrefix("#").trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .toList()

/** 手动编辑标签时：每行一个，也可用中英文逗号、分号或竖线分隔。 */
fun parseTagInput(text: String): List<String> =
    normalizeTags(tagInputSeparators.split(text))
