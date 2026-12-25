package com.tika.app.data

import android.content.Context
import com.tika.app.model.AiSettings
import com.tika.app.model.BankState
import com.tika.app.model.CardProgress
import com.tika.app.model.ChatMessage
import com.tika.app.model.DEFAULT_DAILY_NEW_LIMIT
import com.tika.app.model.DEFAULT_GROUP_SIZE
import com.tika.app.model.DailyStat
import com.tika.app.model.DeckStudySettings
import com.tika.app.model.Question
import com.tika.app.model.ReminderSettings
import com.tika.app.model.QuestionType
import com.tika.app.model.ReviewLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class StorageException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * 全部数据保存在应用私有目录：
 * - filesDir/bank_state.json：题库、题目进度、每日复习统计
 * - filesDir/chat_history.json：AI 对话
 * - SharedPreferences：AI 接口配置
 *
 * 写入采用「临时文件 + 上一版备份 + 原子替换」，读取失败时回退到 .bak。
 * 应用禁止系统备份，避免 API Key 随云备份离开设备。
 */
class AppRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val stateFile = File(appContext.filesDir, STATE_FILE_NAME)
    private val chatFile = File(appContext.filesDir, CHAT_FILE_NAME)
    private val reviewLogFile = File(appContext.filesDir, REVIEW_LOG_FILE_NAME)
    private val writeLock = Any()

    fun loadSettings(): AiSettings = AiSettings(
        baseUrl = prefs.getString(KEY_BASE_URL, "") ?: "",
        apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
        model = prefs.getString(KEY_MODEL, "") ?: "",
        dailyNewLimit = prefs.getInt(KEY_DAILY_NEW_LIMIT, DEFAULT_NEW_LIMIT).coerceIn(0, 500),
        webSearchEnabled = prefs.getBoolean(KEY_WEB_SEARCH_ENABLED, true),
        bochaApiKey = prefs.getString(KEY_BOCHA_API_KEY, "") ?: ""
    )

    fun saveSettings(settings: AiSettings) {
        prefs.edit()
            .putString(KEY_BASE_URL, settings.baseUrl)
            .putString(KEY_API_KEY, settings.apiKey)
            .putString(KEY_MODEL, settings.model)
            .putInt(KEY_DAILY_NEW_LIMIT, settings.dailyNewLimit.coerceIn(0, 500))
            .putBoolean(KEY_WEB_SEARCH_ENABLED, settings.webSearchEnabled)
            .putString(KEY_BOCHA_API_KEY, settings.bochaApiKey)
            .apply()
    }

    fun loadReminderSettings(): ReminderSettings = ReminderSettings(
        enabled = prefs.getBoolean(KEY_REMINDER_ENABLED, false),
        hour = prefs.getInt(KEY_REMINDER_HOUR, 20),
        minute = prefs.getInt(KEY_REMINDER_MINUTE, 0)
    ).normalized()

    fun saveReminderSettings(settings: ReminderSettings) {
        val normalized = settings.normalized()
        prefs.edit()
            .putBoolean(KEY_REMINDER_ENABLED, normalized.enabled)
            .putInt(KEY_REMINDER_HOUR, normalized.hour)
            .putInt(KEY_REMINDER_MINUTE, normalized.minute)
            .apply()
    }

    fun loadState(): BankState {
        val candidates = listOf(stateFile, backupOf(stateFile)).filter { it.exists() }
        if (candidates.isEmpty()) return BankState()
        var lastError: Exception? = null
        candidates.forEach { file ->
            try {
                return parseState(file.readText(Charsets.UTF_8))
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw StorageException("本地题库数据损坏，无法读取（已尝试备份）", lastError)
    }

    fun saveState(state: BankState) {
        synchronized(writeLock) {
            if (
                state.questions.isEmpty() &&
                state.progress.isEmpty() &&
                state.dailyStats.isEmpty() &&
                state.memoryNotes.isEmpty() &&
                state.deckSettings.isEmpty()
            ) {
                deleteWithBackup(stateFile)
            } else {
                writeAtomic(stateFile, stateToJson(state).toString())
            }
        }
    }

    fun loadChatSessions(): Map<String, List<ChatMessage>> {
        val candidates = listOf(chatFile, backupOf(chatFile)).filter { it.exists() }
        if (candidates.isEmpty()) return emptyMap()
        var lastError: Exception? = null
        candidates.forEach { file ->
            try {
                return ChatSessionCodec.decode(file.readText(Charsets.UTF_8))
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw StorageException("聊天记录文件损坏，无法读取", lastError)
    }

    fun saveChatSessions(sessions: Map<String, List<ChatMessage>>) {
        synchronized(writeLock) {
            val nonEmpty = sessions.filterValues { it.isNotEmpty() }
            if (nonEmpty.isEmpty()) {
                deleteWithBackup(chatFile)
            } else {
                writeAtomic(chatFile, ChatSessionCodec.encode(nonEmpty))
            }
        }
    }

    /** 追加一条复习日志；文件过大时只保留最近 5 万条，避免无限增长。 */
    fun appendReviewLog(log: ReviewLog) {
        synchronized(writeLock) {
            reviewLogFile.parentFile?.mkdirs()
            reviewLogFile.appendText(ReviewLogCodec.encode(log) + "\n", Charsets.UTF_8)
            if (reviewLogFile.length() > MAX_REVIEW_LOG_BYTES) {
                val recent = reviewLogFile.readLines(Charsets.UTF_8).takeLast(MAX_REVIEW_LOG_LINES)
                writeAtomic(reviewLogFile, recent.joinToString("\n") + "\n")
            }
        }
    }

    /** 删除最近一条匹配的复习日志（评分撤销时回滚）。 */
    fun removeLastReviewLog(questionId: String, reviewedAt: Long) {
        synchronized(writeLock) {
            if (!reviewLogFile.exists()) return
            val lines = reviewLogFile.readLines(Charsets.UTF_8)
            val index = lines.indexOfLast { line ->
                val log = ReviewLogCodec.decode(line) ?: return@indexOfLast false
                log.questionId == questionId && log.reviewedAt == reviewedAt
            }
            if (index < 0) return
            val remaining = lines.toMutableList().apply { removeAt(index) }
            writeAtomic(reviewLogFile, remaining.joinToString("\n") + if (remaining.isEmpty()) "" else "\n")
        }
    }

    fun loadReviewLogs(): List<ReviewLog> {
        if (!reviewLogFile.exists()) return emptyList()
        return runCatching {
            reviewLogFile.readLines(Charsets.UTF_8).mapNotNull(ReviewLogCodec::decode)
        }.getOrDefault(emptyList())
    }

    fun clearReviewLogs() {
        synchronized(writeLock) { deleteWithBackup(reviewLogFile) }
    }

    private fun parseState(text: String): BankState {
        val root = JSONObject(text)
        val questions = mutableListOf<Question>()
        root.optJSONArray("questions")?.let { array ->
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: throw StorageException("题目数据格式不正确")
                questions += questionFromJson(obj)
            }
        }

        val progress = mutableMapOf<String, CardProgress>()
        root.optJSONObject("progress")?.let { objectValue ->
            val keys = objectValue.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val item = objectValue.optJSONObject(id) ?: continue
                progress[id] = CardProgress(
                    questionId = id,
                    dueAt = item.optLong("dueAt", 0L),
                    intervalDays = item.optDouble("intervalDays", 0.0),
                    ease = item.optDouble("ease", 2.5),
                    reps = item.optInt("reps", 0),
                    lapses = item.optInt("lapses", 0),
                    firstReviewedAt = item.optLong("firstReviewedAt", 0L),
                    lastReviewedAt = item.optLong("lastReviewedAt", 0L),
                    fsrsState = item.optInt("fsrsState", 0),
                    fsrsStep = item.optInt("fsrsStep", 0),
                    stability = item.optDouble("stability", 0.0),
                    difficulty = item.optDouble("difficulty", 0.0)
                )
            }
        }

        val dailyStats = mutableMapOf<String, DailyStat>()
        root.optJSONObject("dailyStats")?.let { objectValue ->
            val keys = objectValue.keys()
            while (keys.hasNext()) {
                val date = keys.next()
                val item = objectValue.optJSONObject(date) ?: continue
                dailyStats[date] = DailyStat(
                    reviews = item.optInt("reviews", 0),
                    correct = item.optInt("correct", 0)
                )
            }
        }

        val memoryNotes = mutableMapOf<String, String>()
        root.optJSONObject("memoryNotes")?.let { objectValue ->
            val keys = objectValue.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val note = objectValue.optString(id, "").trim()
                if (note.isNotEmpty()) memoryNotes[id] = note
            }
        }
        val deckSettings = mutableMapOf<String, DeckStudySettings>()
        root.optJSONObject("deckSettings")?.let { objectValue ->
            val keys = objectValue.keys()
            while (keys.hasNext()) {
                val deck = keys.next()
                val item = objectValue.optJSONObject(deck) ?: continue
                deckSettings[deck] = DeckStudySettings(
                    groupSize = item.optInt("groupSize", DEFAULT_GROUP_SIZE),
                    dailyNewLimit = item.optInt("dailyNewLimit", DEFAULT_DAILY_NEW_LIMIT),
                    reminderMinutes = item.optInt("reminderMinutes", -1),
                    useFsrs = item.optBoolean("useFsrs", false),
                    desiredRetentionPercent = item.optInt("desiredRetentionPercent", 90)
                ).normalized()
            }
        }
        return BankState(
            questions = questions,
            progress = progress,
            dailyStats = dailyStats,
            memoryNotes = memoryNotes,
            deckSettings = deckSettings
        )
    }

    private fun questionFromJson(obj: JSONObject): Question {
        val type = QuestionType.fromWire(obj.optString("type"))
            ?: throw StorageException("题目题型无法识别")
        val options = mutableListOf<String>()
        obj.optJSONArray("options")?.let { array ->
            for (index in 0 until array.length()) options += array.optString(index, "")
        }
        val correct = mutableListOf<Int>()
        obj.optJSONArray("correct")?.let { array ->
            for (index in 0 until array.length()) correct += array.optInt(index)
        }
        val tags = mutableListOf<String>()
        obj.optJSONArray("tags")?.let { array ->
            for (index in 0 until array.length()) tags += array.optString(index, "")
        }
        return Question(
            id = obj.getString("id"),
            deck = obj.getString("deck"),
            type = type,
            stem = obj.getString("stem"),
            options = options,
            correct = correct,
            answerText = obj.optString("answerText", ""),
            explanation = obj.optString("explanation", ""),
            tags = tags
        )
    }

    private fun stateToJson(state: BankState): JSONObject {
        val questions = JSONArray()
        state.questions.forEach { question ->
            questions.put(JSONObject().apply {
                put("id", question.id)
                put("deck", question.deck)
                put("type", question.type.wire)
                put("stem", question.stem)
                put("options", JSONArray().apply { question.options.forEach { put(it) } })
                put("correct", JSONArray().apply { question.correct.forEach { put(it) } })
                put("answerText", question.answerText)
                put("explanation", question.explanation)
                put("tags", JSONArray().apply { question.tags.forEach { put(it) } })
            })
        }

        val progress = JSONObject()
        state.progress.forEach { (id, item) ->
            progress.put(id, JSONObject().apply {
                put("dueAt", item.dueAt)
                put("intervalDays", item.intervalDays)
                put("ease", item.ease)
                put("reps", item.reps)
                put("lapses", item.lapses)
                put("firstReviewedAt", item.firstReviewedAt)
                put("lastReviewedAt", item.lastReviewedAt)
                put("fsrsState", item.fsrsState)
                put("fsrsStep", item.fsrsStep)
                put("stability", item.stability)
                put("difficulty", item.difficulty)
            })
        }

        val dailyStats = JSONObject()
        state.dailyStats.forEach { (date, stat) ->
            dailyStats.put(date, JSONObject().apply {
                put("reviews", stat.reviews)
                put("correct", stat.correct)
            })
        }

        val memoryNotes = JSONObject()
        state.memoryNotes.forEach { (id, note) ->
            if (note.isNotBlank()) memoryNotes.put(id, note)
        }

        val deckSettings = JSONObject()
        state.deckSettings.forEach { (deck, settings) ->
            val normalized = settings.normalized()
            deckSettings.put(deck, JSONObject().apply {
                put("groupSize", normalized.groupSize)
                put("dailyNewLimit", normalized.dailyNewLimit)
                put("reminderMinutes", normalized.reminderMinutes)
                put("useFsrs", normalized.useFsrs)
                put("desiredRetentionPercent", normalized.desiredRetentionPercent)
            })
        }

        return JSONObject().apply {
            put("version", 1)
            put("questions", questions)
            put("progress", progress)
            put("dailyStats", dailyStats)
            put("memoryNotes", memoryNotes)
            put("deckSettings", deckSettings)
        }
    }

    private fun writeAtomic(target: File, text: String) {
        val temp = File(target.parentFile, target.name + ".tmp")
        val backup = backupOf(target)
        try {
            target.parentFile?.mkdirs()
            temp.writeText(text, Charsets.UTF_8)
            if (target.exists()) {
                target.copyTo(backup, overwrite = true)
            }
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } catch (e: Exception) {
            temp.delete()
            throw StorageException("写入本地数据失败：${e.message ?: "未知错误"}", e)
        } finally {
            temp.delete()
        }
    }

    private fun deleteWithBackup(file: File) {
        file.delete()
        backupOf(file).delete()
        File(file.parentFile, file.name + ".tmp").delete()
    }

    private fun backupOf(file: File): File = File(file.parentFile, file.name + ".bak")

    companion object {
        private const val PREFS_NAME = "tika_settings"
        private const val STATE_FILE_NAME = "bank_state.json"
        private const val CHAT_FILE_NAME = "chat_history.json"
        private const val REVIEW_LOG_FILE_NAME = "review_log.jsonl"
        private const val MAX_REVIEW_LOG_BYTES = 8L * 1024L * 1024L
        private const val MAX_REVIEW_LOG_LINES = 50_000
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_DAILY_NEW_LIMIT = "daily_new_limit"
        private const val KEY_WEB_SEARCH_ENABLED = "web_search_enabled"
        private const val KEY_BOCHA_API_KEY = "bocha_api_key"
        private const val KEY_REMINDER_ENABLED = "reminder_enabled"
        private const val KEY_REMINDER_HOUR = "reminder_hour"
        private const val KEY_REMINDER_MINUTE = "reminder_minute"
        private const val DEFAULT_NEW_LIMIT = 20
    }
}
