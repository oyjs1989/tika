package com.tika.app.model

const val DEFAULT_GROUP_SIZE = 5
const val MAX_GROUP_SIZE = 100
const val DEFAULT_DAILY_NEW_LIMIT = 20
const val MAX_DAILY_NEW_LIMIT = 500

/**
 * 每个牌组自己的学习设置。
 *
 * - groupSize：一组卡片数，默认 5；重来 / 困难会在当前组内再次出现。
 * - dailyNewLimit：每天最多安排的新题数，0 表示当天不安排新题。
 */
data class DeckStudySettings(
    val groupSize: Int = DEFAULT_GROUP_SIZE,
    val dailyNewLimit: Int = DEFAULT_DAILY_NEW_LIMIT
) {
    fun normalized(): DeckStudySettings = copy(
        groupSize = groupSize.coerceIn(1, MAX_GROUP_SIZE),
        dailyNewLimit = dailyNewLimit.coerceIn(0, MAX_DAILY_NEW_LIMIT)
    )
}

/** 未单独设置的牌组使用默认值（每组 5 张、每天 20 张新题）。 */
fun Map<String, DeckStudySettings>.settingsFor(deck: String): DeckStudySettings =
    (this[deck] ?: DeckStudySettings()).normalized()
