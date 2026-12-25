package com.tika.app.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tika.app.ai.AiCompletion
import com.tika.app.ai.AiException
import com.tika.app.ai.AiMessage
import com.tika.app.ai.AiSearch
import com.tika.app.ai.BochaSearchClient
import com.tika.app.ai.CardActionProtocol
import com.tika.app.ai.KeylessWebSearchClient
import com.tika.app.ai.MemoryCoach
import com.tika.app.ai.OpenAiClient
import com.tika.app.ai.WebSearchResult
import com.tika.app.data.AppRepository
import com.tika.app.engine.Grade
import com.tika.app.engine.QuestionGrader
import com.tika.app.engine.Scheduler
import com.tika.app.engine.StudyPlanner
import com.tika.app.engine.StudyScheduler
import com.tika.app.model.AiSettings
import com.tika.app.model.BankState
import com.tika.app.model.CardActionType
import com.tika.app.model.CardProgress
import com.tika.app.model.ChatMessage
import com.tika.app.model.ChatRole
import com.tika.app.model.ChatSearchBackend
import com.tika.app.model.DEFAULT_DAILY_NEW_LIMIT
import com.tika.app.model.DailyStat
import com.tika.app.model.DeckStudySettings
import com.tika.app.model.GENERAL_CHAT_SESSION
import com.tika.app.model.Question
import com.tika.app.model.questionChatSessionKey
import com.tika.app.model.QuestionType
import com.tika.app.model.ReminderSettings
import com.tika.app.model.ReviewLog
import com.tika.app.model.buildQuestionId
import com.tika.app.model.formatReminderTime
import com.tika.app.model.settingsFor
import com.tika.app.reminder.ReminderScheduler
import com.tika.app.model.normalizeTags
import com.tika.app.parser.QuestionParser
import com.tika.app.parser.TextDecoding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.UUID

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = AppRepository(application)
    private val zone = ZoneId.systemDefault()
    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private val persistMutex = Mutex()
    private val reminderSyncMutex = Mutex()
    private var reminderSyncToken = 0L
    private var bankRevision = 0L
    private var chatRevision = 0L

    private var aiJob: Job? = null
    private var aiTestJob: Job? = null
    private var aiRequestToken = 0L
    private var aiTestToken = 0L

    /** 最近一次评分的完整快照，供「撤销上次评分」恢复；新会话/退出/清数据时作废。 */
    private data class GradeUndoSnapshot(
        val activeKey: String,
        val questionId: String,
        val reviewSessions: Map<String, ReviewSession>,
        val progress: Map<String, CardProgress>,
        val dailyStats: Map<String, DailyStat>,
        val reviewedAt: Long
    )

    private var lastGradeUndo: GradeUndoSnapshot? = null
    /** 本次进程内某个 Base URL 的原生联网搜索已被服务商拒绝时，后续不再反复触发同样的 403。 */
    private var nativeSearchBlockedForBaseUrl: String? = null

    init {
        _uiState.update {
            derive(
                it.copy(
                    settings = repo.loadSettings(),
                    reminder = repo.loadReminderSettings()
                )
            )
        }
        viewModelScope.launch {
            val bankResult = withContext(Dispatchers.IO) { runCatching { repo.loadState() } }
            val chatResult = withContext(Dispatchers.IO) { runCatching { repo.loadChatSessions() } }
            val warnings = mutableListOf<String>()
            bankResult.onSuccess { bank ->
                val legacyLimit = _uiState.value.settings.dailyNewLimit
                val migrateLimits = bank.deckSettings.isEmpty() &&
                    bank.questions.isNotEmpty() &&
                    legacyLimit != DEFAULT_DAILY_NEW_LIMIT
                val migratedSettings = if (migrateLimits) {
                    bank.questions.map { it.deck }.distinct().associateWith {
                        DeckStudySettings(dailyNewLimit = legacyLimit)
                    }
                } else {
                    bank.deckSettings
                }
                _uiState.update {
                    derive(
                        it.copy(
                            questions = bank.questions,
                            progress = bank.progress,
                            dailyStats = bank.dailyStats,
                            memoryNotes = bank.memoryNotes,
                            deckSettings = migratedSettings,
                            settings = if (migrateLimits) {
                                it.settings.copy(dailyNewLimit = DEFAULT_DAILY_NEW_LIMIT)
                            } else {
                                it.settings
                            }
                        )
                    )
                }
                if (migrateLimits) {
                    repo.saveSettings(_uiState.value.settings)
                    persistBank()
                }
            }.onFailure { error ->
                warnings += "读取本地题库失败：${error.message ?: "未知错误"}"
            }
            chatResult.onSuccess { sessions ->
                _uiState.update {
                    derive(
                        it.copy(
                            chatSessions = sessions,
                            chatSessionKey = GENERAL_CHAT_SESSION,
                            chat = sessions[GENERAL_CHAT_SESSION].orEmpty()
                        )
                    )
                }
            }.onFailure { error ->
                warnings += "读取聊天记录失败：${error.message ?: "未知错误"}"
            }
            _uiState.update {
                it.copy(
                    loading = false,
                    message = warnings.takeIf { list -> list.isNotEmpty() }?.joinToString("；")
                )
            }
            syncReminders()
            startTicker()
        }
    }

    private fun derive(state: AppUiState, now: Long = System.currentTimeMillis()): AppUiState {
        val today = StudyPlanner.todaySummary(
            questions = state.questions,
            progress = state.progress,
            dailyStats = state.dailyStats,
            deckSettings = state.deckSettings,
            now = now,
            zone = zone
        )
        val decks = StudyPlanner.deckSummaries(
            questions = state.questions,
            progress = state.progress,
            now = now,
            deckSettings = state.deckSettings,
            zone = zone
        )
        val weekly = StudyPlanner.weeklyActivity(state.dailyStats, now, zone)
        return state.copy(decks = decks, today = today, weekly = weekly)
    }

    private fun startTicker() {
        viewModelScope.launch {
            while (isActive) {
                delay(30_000)
                _uiState.update { derive(it) }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 保存
    // ---------------------------------------------------------------------

    private fun persistBank() {
        val revision = ++bankRevision
        val snapshot = _uiState.value
        viewModelScope.launch {
            persistMutex.withLock {
                if (revision != bankRevision) return@withLock
                withContext(Dispatchers.IO) {
                    runCatching {
                        repo.saveState(
                            BankState(
                                questions = snapshot.questions,
                                progress = snapshot.progress,
                                dailyStats = snapshot.dailyStats,
                                memoryNotes = snapshot.memoryNotes,
                                deckSettings = snapshot.deckSettings
                            )
                        )
                    }.onFailure { Log.e(TAG, "保存题库失败", it) }
                }
            }
        }
    }

    private fun persistChat() {
        val revision = ++chatRevision
        val snapshot = _uiState.value
        viewModelScope.launch {
            persistMutex.withLock {
                if (revision != chatRevision) return@withLock
                withContext(Dispatchers.IO) {
                    runCatching { repo.saveChatSessions(snapshot.chatSessions) }
                        .onFailure { Log.e(TAG, "保存聊天记录失败", it) }
                }
            }
        }
    }

    private fun withSessionMessages(
        state: AppUiState,
        sessionKey: String,
        messages: List<ChatMessage>
    ): AppUiState {
        val sessions = if (messages.isEmpty()) {
            state.chatSessions - sessionKey
        } else {
            state.chatSessions + (sessionKey to messages)
        }
        val visibleChat = if (state.chatSessionKey == sessionKey) messages else state.chat
        return state.copy(chatSessions = sessions, chat = visibleChat)
    }

    private fun appendSessionMessage(
        state: AppUiState,
        sessionKey: String,
        message: ChatMessage
    ): AppUiState {
        val base = if (state.chatSessionKey == sessionKey) {
            state.chat
        } else {
            state.chatSessions[sessionKey].orEmpty()
        }
        return withSessionMessages(state, sessionKey, base + message)
    }

    private fun switchChatSession(state: AppUiState, sessionKey: String): AppUiState =
        state.copy(chatSessionKey = sessionKey, chat = state.chatSessions[sessionKey].orEmpty())

    // ---------------------------------------------------------------------
    // 轻量 UI 事件
    // ---------------------------------------------------------------------

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun dismissImportSummary() {
        _uiState.update { it.copy(importSummary = null) }
    }

    fun selectTab(tab: Tab) {
        _uiState.update { it.copy(tab = tab, openDeck = null) }
    }

    fun openDeck(name: String) {
        _uiState.update { it.copy(tab = Tab.DECKS, openDeck = name) }
    }

    fun closeDeck() {
        _uiState.update { it.copy(openDeck = null) }
    }

    // ---------------------------------------------------------------------
    // 复习
    // ---------------------------------------------------------------------

    fun startReview(deck: String? = null, tag: String? = null) {
        val current = _uiState.value
        val cleanTag = tag?.trim()?.removePrefix("#")?.trim()?.takeIf { it.isNotEmpty() }
        val originTab = when {
            deck != null && current.tab == Tab.DECKS -> Tab.DECKS
            current.tab == Tab.AI -> current.session?.returnTab ?: Tab.TODAY
            else -> current.tab
        }
        val originDeck = if (originTab == Tab.DECKS) {
            current.openDeck ?: deck ?: current.session?.returnDeck
        } else {
            null
        }
        startReviewInternal(deck, cleanTag, originTab, originDeck)
    }

    fun restartReview() {
        val session = _uiState.value.session ?: return
        startReviewInternal(session.deck, session.tag, session.returnTab, session.returnDeck)
    }

    private fun startReviewInternal(
        deck: String?,
        tag: String?,
        returnTab: Tab,
        returnDeck: String?
    ) {
        val current = _uiState.value
        if (current.questions.isEmpty()) {
            _uiState.update { it.copy(message = "题库为空，请先导入题目") }
            return
        }
        val now = System.currentTimeMillis()
        val queue = StudyPlanner.buildQueue(
            questions = current.questions,
            progress = current.progress,
            deckSettings = current.deckSettings,
            deck = deck,
            now = now,
            zone = zone,
            shuffleSeed = now xor (current.questions.size.toLong() shl 16),
            tag = tag
        )
        val groups = StudyPlanner.buildGroups(queue, current.questions, current.deckSettings)
        if (queue.isEmpty()) {
            _uiState.update {
                it.copy(
                    message = when {
                        deck != null && tag != null -> "牌组「$deck」的标签 #$tag 当前没有可复习的题目"
                        deck != null -> "牌组「$deck」当前没有可复习的题目"
                        else -> "当前没有到期的题目，明天再来或调高对应牌组的每日新题上限"
                    }
                )
            }
            return
        }
        val scopeKey = reviewScopeKey(deck)
        val session = ReviewSession(
            deck = deck,
            groups = groups,
            tag = tag,
            startedAt = now,
            currentShownAt = now,
            returnTab = returnTab,
            returnDeck = returnDeck
        )
        lastGradeUndo = null
        _uiState.update {
            derive(
                it.copy(
                    reviewSessions = it.reviewSessions + (scopeKey to session),
                    activeReviewKey = scopeKey,
                    showReview = true,
                    tab = returnTab,
                    openDeck = returnDeck
                )
            )
        }
    }

    fun pauseReview() {
        val state = _uiState.value
        if (state.session?.finished == true) {
            exitReview()
            return
        }
        _uiState.update { it.copy(showReview = false) }
    }

    /**
     * 继续指定范围的暂停队列。
     * 外层传 null（全部牌组），牌组详情传牌组名；没有对应范围的暂停队列时不动作。
     */
    fun resumeReview(deck: String? = null) {
        val key = reviewScopeKey(deck)
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val target = state.reviewSessions[key]?.takeIf { !it.finished }
                ?: return@update state
            state.copy(
                reviewSessions = state.reviewSessions + (key to target.copy(currentShownAt = now)),
                activeReviewKey = key,
                showReview = true
            )
        }
    }

    /**
     * 放弃指定范围尚未完成的复习队列，但保留已经写入的单题进度。
     * 不会影响其他范围（例如牌组内结束不会丢掉外层的全部牌组队列）。
     */
    fun discardReview(deck: String? = null) {
        val key = reviewScopeKey(deck)
        _uiState.update { state ->
            if (state.reviewSessions[key] == null) return@update state
            val activeRemoved = state.activeReviewKey == key
            if (activeRemoved) lastGradeUndo = null
            state.copy(
                reviewSessions = state.reviewSessions - key,
                activeReviewKey = if (activeRemoved) null else state.activeReviewKey,
                showReview = if (activeRemoved) false else state.showReview
            )
        }
    }

    fun exitReview() {
        lastGradeUndo = null
        _uiState.update { state ->
            val session = state.session
            val key = state.activeReviewKey
            val targetDeck = session?.returnDeck?.takeIf { deck ->
                state.questions.any { it.deck == deck }
            }
            state.copy(
                reviewSessions = if (key != null) state.reviewSessions - key else state.reviewSessions,
                activeReviewKey = null,
                showReview = false,
                tab = session?.returnTab ?: state.tab,
                openDeck = targetDeck
            )
        }
    }

    fun gradeCurrent(questionId: String, grade: Grade, answerCorrect: Boolean?) {
        val state = _uiState.value
        val session = state.session ?: return
        val activeKey = state.activeReviewKey ?: return
        if (session.currentId != questionId) return
        val question = state.questions.firstOrNull { it.id == questionId } ?: return

        val now = System.currentTimeMillis()
        val objective = question.type.isObjective
        // 客观题的对错已经由作答判定，统一按对错定档，不接受界面传入的自评档位。
        val effectiveGrade = if (objective) {
            if (answerCorrect == true) Grade.GOOD else Grade.AGAIN
        } else {
            grade
        }
        val previous = state.progress[questionId] ?: CardProgress(questionId)
        val deckSettings = state.deckSettings.settingsFor(question.deck)
        val updated = StudyScheduler.schedule(previous, effectiveGrade, now, deckSettings)
        val correctForStats = if (objective) {
            answerCorrect == true
        } else {
            grade == Grade.GOOD || grade == Grade.EASY
        }
        val responseMillis = if (session.currentShownAt > 0L) {
            (now - session.currentShownAt).coerceAtLeast(0L)
        } else {
            0L
        }
        val reviewLog = ReviewLog(
            questionId = questionId,
            deck = question.deck,
            reviewedAt = now,
            rating = effectiveGrade.ordinal + 1,
            correct = correctForStats,
            responseMillis = responseMillis,
            previousIntervalDays = previous.intervalDays,
            nextIntervalDays = updated.intervalDays,
            previousDueAt = previous.dueAt,
            nextDueAt = updated.dueAt,
            algorithm = StudyScheduler.algorithmName(deckSettings)
        )

        val dateKey = StudyPlanner.todayKey(now, zone)
        val stat = state.dailyStats[dateKey] ?: DailyStat()
        val stats = state.dailyStats + (
            dateKey to DailyStat(
                reviews = stat.reviews + 1,
                correct = stat.correct + if (correctForStats) 1 else 0
            )
            )

        // 重来 / 学习步中的困难卡回到当前组末尾；整组通过后才进入下一组。
        val reinsert = effectiveGrade == Grade.AGAIN ||
            (effectiveGrade == Grade.HARD && updated.intervalDays < 1.0)
        val advanced = session.advance(questionId, reinsert)
        val updatedSession = advanced.copy(
            graded = session.graded + 1,
            objectiveAnswered = session.objectiveAnswered + if (objective) 1 else 0,
            objectiveCorrect = session.objectiveCorrect + if (objective && correctForStats) 1 else 0,
            currentShownAt = now
        )

        // 快照在写入前取：恢复时连其它范围队列里被移除的同卡也一并还原。
        lastGradeUndo = GradeUndoSnapshot(
            activeKey = activeKey,
            questionId = questionId,
            reviewSessions = state.reviewSessions,
            progress = state.progress,
            dailyStats = state.dailyStats,
            reviewedAt = now
        )

        _uiState.update {
            // 同一张卡可能也在其它范围的暂停队列里；那道题已经评过分，就把它从其它队列移除。
            val otherSessions = it.reviewSessions
                .filterKeys { key -> key != activeKey }
                .mapValues { (_, other) -> other.without(questionId) }
                .filterValues { other -> !other.finished }
            derive(
                it.copy(
                    progress = it.progress + (questionId to updated),
                    dailyStats = stats,
                    reviewSessions = otherSessions + (activeKey to updatedSession),
                    activeReviewKey = activeKey,
                    canUndoGrade = true
                )
            )
        }
        persistBank()
        persistReviewLog(reviewLog)
    }

    /** 撤销最近一次评分：恢复队列、进度与当日统计，并回滚对应复习日志。 */
    fun undoLastGrade() {
        val snapshot = lastGradeUndo ?: return
        lastGradeUndo = null
        _uiState.update { state ->
            if (state.activeReviewKey != snapshot.activeKey) return@update state
            derive(
                state.copy(
                    reviewSessions = snapshot.reviewSessions,
                    progress = snapshot.progress,
                    dailyStats = snapshot.dailyStats,
                    canUndoGrade = false
                )
            )
        }
        persistBank()
        repo.removeLastReviewLog(snapshot.questionId, snapshot.reviewedAt)
    }

    private fun persistReviewLog(log: ReviewLog) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.appendReviewLog(log) }
        }
    }

    // ---------------------------------------------------------------------
    // 导入 / 题库管理
    // ---------------------------------------------------------------------

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.importing) return
        _uiState.update { it.copy(importing = true) }
        viewModelScope.launch {
            val parsed = mutableListOf<Question>()
            val errors = mutableListOf<String>()
            withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                uris.forEach { uri ->
                    var name = "未命名文件"
                    try {
                        name = queryDisplayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: name
                        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("无法打开文件")
                        if (bytes.size > MAX_IMPORT_BYTES) {
                            throw IllegalArgumentException("文件超过 20 MB 限制")
                        }
                        val text = TextDecoding.decode(bytes)
                        val result = QuestionParser.parseFile(name, text)
                        parsed += result.questions
                        result.errors.forEach { errors += "$name：$it" }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errors += "$name：${e.message ?: "读取失败"}"
                    }
                }
            }
            finishImport(parsed, errors, uris.size)
        }
    }

    fun importSample() {
        if (_uiState.value.importing) return
        _uiState.update { it.copy(importing = true) }
        viewModelScope.launch {
            val parsed = mutableListOf<Question>()
            val errors = mutableListOf<String>()
            withContext(Dispatchers.IO) {
                try {
                    val text = getApplication<Application>().assets
                        .open(SAMPLE_ASSET)
                        .bufferedReader(Charsets.UTF_8)
                        .use { it.readText() }
                    val result = QuestionParser.parseFile("示例题库.json", text)
                    parsed += result.questions
                    result.errors.forEach { errors += "示例题库.json：$it" }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors += "示例题库读取失败：${e.message ?: "未知错误"}"
                }
            }
            finishImport(parsed, errors, 1)
        }
    }

    private fun finishImport(parsed: List<Question>, errors: List<String>, fileCount: Int) {
        val current = _uiState.value
        var added = 0
        var updated = 0
        var skipped = 0
        val byId = LinkedHashMap<String, Question>()
        current.questions.forEach { byId[it.id] = it }

        parsed.forEach { incoming ->
            val existing = byId[incoming.id]
            when {
                existing == null -> {
                    byId[incoming.id] = incoming
                    added += 1
                }

                existing == incoming -> skipped += 1
                else -> {
                    byId[incoming.id] = incoming
                    updated += 1
                }
            }
        }

        val errorList = errors.toMutableList()
        if (parsed.isEmpty() && errorList.isEmpty()) {
            errorList += "没有识别到可导入的题目"
        }
        val summary = ImportSummary(fileCount, added, updated, skipped, errorList.toList())
        _uiState.update {
            derive(
                it.copy(
                    questions = byId.values.toList(),
                    importing = false,
                    importSummary = summary
                )
            )
        }
        if (added > 0 || updated > 0) persistBank()
        syncReminders()
    }

    fun deleteDeck(name: String) {
        val current = _uiState.value
        val removedIds = current.questions.filter { it.deck == name }.map { it.id }.toSet()
        if (removedIds.isEmpty()) return
        val removedSessionKeys = removedIds.map(::questionChatSessionKey).toSet()
        _uiState.update { state ->
            val affectedScopeKeys = state.reviewSessions
                .filterValues { session -> session.allIds.any { it in removedIds } }
                .keys + reviewScopeKey(name)
            val remainingReviewSessions = state.reviewSessions - affectedScopeKeys
            val reviewActiveRemoved = state.activeReviewKey?.let { it in affectedScopeKeys } == true
            val remainingSessions = state.chatSessions.filterKeys { key -> key !in removedSessionKeys }
            val contextRemoved = state.aiContext?.questionId in removedIds
            val activeRemoved = state.chatSessionKey in removedSessionKeys || contextRemoved
            val nextSessionKey = if (activeRemoved) GENERAL_CHAT_SESSION else state.chatSessionKey
            val nextChat = if (nextSessionKey != state.chatSessionKey) {
                remainingSessions[nextSessionKey].orEmpty()
            } else {
                state.chat
            }
            derive(
                state.copy(
                    questions = state.questions.filterNot { question -> question.deck == name },
                    progress = state.progress.filterKeys { id -> id !in removedIds },
                    memoryNotes = state.memoryNotes.filterKeys { id -> id !in removedIds },
                    deckSettings = state.deckSettings - name,
                    chatSessions = remainingSessions,
                    chatSessionKey = nextSessionKey,
                    chat = nextChat,
                    aiContext = if (contextRemoved) null else state.aiContext,
                    reviewSessions = remainingReviewSessions,
                    activeReviewKey = if (reviewActiveRemoved) null else state.activeReviewKey,
                    showReview = if (reviewActiveRemoved) false else state.showReview,
                    openDeck = if (state.openDeck == name) null else state.openDeck,
                    message = "已删除牌组「$name」"
                )
            )
        }
        lastGradeUndo = null
        persistBank()
        persistChat()
        syncReminders()
    }

    fun resetDeckProgress(name: String) {
        val current = _uiState.value
        val ids = current.questions.filter { it.deck == name }.map { it.id }.toSet()
        if (ids.isEmpty()) return
        _uiState.update { state ->
            val affectedScopeKeys = state.reviewSessions
                .filterValues { session -> session.allIds.any { it in ids } }
                .keys + reviewScopeKey(name)
            val remainingReviewSessions = state.reviewSessions - affectedScopeKeys
            val reviewActiveRemoved = state.activeReviewKey?.let { it in affectedScopeKeys } == true
            derive(
                state.copy(
                    progress = state.progress.filterKeys { id -> id !in ids },
                    reviewSessions = remainingReviewSessions,
                    activeReviewKey = if (reviewActiveRemoved) null else state.activeReviewKey,
                    showReview = if (reviewActiveRemoved) false else state.showReview,
                    message = "已重置「$name」的学习进度"
                )
            )
        }
        lastGradeUndo = null
        persistBank()
    }

    /** 手动修改一张卡片的标签；空列表表示清空标签。 */
    fun updateQuestionTags(questionId: String, rawTags: List<String>) {
        val current = _uiState.value
        if (current.questions.none { it.id == questionId }) return
        val tags = normalizeTags(rawTags)
        _uiState.update { state ->
            derive(
                state.copy(
                    questions = state.questions.map { question ->
                        if (question.id == questionId) question.copy(tags = tags) else question
                    },
                    message = if (tags.isEmpty()) "已清空标签" else "标签已保存"
                )
            )
        }
        persistBank()
    }

    /** 保存单个牌组自己的学习设置（每组卡片数、每日新题上限）。 */
    fun updateDeckSettings(deck: String, settings: DeckStudySettings) {
        if (deck.isBlank()) return
        val normalized = settings.normalized()
        val previous = _uiState.value.deckSettings.settingsFor(deck)
        val algorithmChanged = previous.useFsrs != normalized.useFsrs
        _uiState.update { state ->
            val progress = if (algorithmChanged) {
                val ids = state.questions.filter { it.deck == deck }.map { it.id }.toSet()
                state.progress.mapValues { (id, item) ->
                    if (id in ids && item.fsrsState != 0) {
                        item.copy(
                            fsrsState = 0,
                            fsrsStep = 0,
                            stability = 0.0,
                            difficulty = 0.0
                        )
                    } else {
                        item
                    }
                }
            } else {
                state.progress
            }
            derive(
                state.copy(
                    progress = progress,
                    deckSettings = state.deckSettings + (deck to normalized),
                    message = when {
                        !algorithmChanged -> "已保存「$deck」的学习设置"
                        normalized.useFsrs -> "已切换「$deck」为 FSRS 调度，下次复习生效"
                        else -> "已切换「$deck」为 SM-2 调度"
                    }
                )
            )
        }
        persistBank()
        syncReminders()
    }

    /** 保存全局提醒开关/时间。 */
    fun saveReminderSettings(settings: ReminderSettings) {
        val normalized = settings.normalized()
        _uiState.update {
            it.copy(
                reminder = normalized,
                message = if (normalized.enabled) {
                    "学习提醒已开启：每天 ${formatReminderTime(normalized.minutesOfDay)}"
                } else {
                    "学习提醒已关闭"
                }
            )
        }
        repo.saveReminderSettings(normalized)
        syncReminders()
    }

    /** 通知权限或精确闹钟权限变化后，由界面触发重新安排。 */
    fun resyncReminders() {
        syncReminders()
    }

    /** 用内存里的最新状态重新安排学习提醒，避免等异步写盘后再读旧文件。 */
    private fun syncReminders() {
        val snapshot = _uiState.value
        val bank = BankState(
            questions = snapshot.questions,
            progress = snapshot.progress,
            dailyStats = snapshot.dailyStats,
            memoryNotes = snapshot.memoryNotes,
            deckSettings = snapshot.deckSettings
        )
        val app = getApplication<Application>()
        val token = ++reminderSyncToken
        viewModelScope.launch(Dispatchers.IO) {
            reminderSyncMutex.withLock {
                // 连续改时间时，只让最后一次同步生效，避免旧任务覆盖新闹钟。
                if (token != reminderSyncToken) return@withLock
                runCatching { ReminderScheduler.sync(app, bank, snapshot.reminder) }
            }
        }
    }

    fun clearAllData() {
        aiRequestToken += 1
        aiTestToken += 1
        aiJob?.cancel()
        aiTestJob?.cancel()
        aiJob = null
        aiTestJob = null
        lastGradeUndo = null
        _uiState.update {
            derive(
                it.copy(
                    questions = emptyList(),
                    progress = emptyMap(),
                    dailyStats = emptyMap(),
                    memoryNotes = emptyMap(),
                    deckSettings = emptyMap(),
                    chat = emptyList(),
                    chatSessions = emptyMap(),
                    chatSessionKey = GENERAL_CHAT_SESSION,
                    reviewSessions = emptyMap(),
                    activeReviewKey = null,
                    showReview = false,
                    openDeck = null,
                    aiContext = null,
                    aiLoading = false,
                    aiSearching = false,
                    webSearchIssue = null,
                    aiTest = AiTestState(),
                    importSummary = null,
                    tab = Tab.TODAY,
                    message = "已清空本地学习数据"
                )
            )
        }
        persistBank()
        persistChat()
        repo.clearReviewLogs()
        syncReminders()
    }

    // ---------------------------------------------------------------------
    // AI 对话与设置
    // ---------------------------------------------------------------------

    fun askAiAbout(question: Question, selected: Set<Int>, input: String, correct: Boolean?) {
        openAiAbout(question, selected, input, correct)
    }

    /** 从复习结果页进入 AI 记忆教练，并自动发出一次记忆请求。 */
    fun askAiAboutMemory(question: Question, selected: Set<Int>, input: String, correct: Boolean?) {
        if (_uiState.value.aiLoading) {
            _uiState.update { it.copy(message = "AI 正在回复，请稍候再试") }
            return
        }
        openAiAbout(question, selected, input, correct)
        val savedCue = _uiState.value.memoryNotes[question.id].orEmpty()
        if (savedCue.isNotBlank()) {
            // 已经保存过记忆提示：直接复用，不重复调用 AI，避免每次复习都重新生成。
            val cached = ChatMessage(
                id = UUID.randomUUID().toString(),
                role = ChatRole.ASSISTANT,
                content = "（使用已保存的记忆提示，未重新生成）\n\n$savedCue\n\n如需更新，请回复「重新生成记忆提示」。",
                createdAt = System.currentTimeMillis()
            )
            _uiState.update { state ->
                appendSessionMessage(state, questionChatSessionKey(question.id), cached)
            }
            persistChat()
        } else {
            sendAiMessage(MemoryCoach.TRIGGER)
        }
    }

    private fun openAiAbout(question: Question, selected: Set<Int>, input: String, correct: Boolean?) {
        val baseBody = QuestionGrader.buildAiContext(question, selected, input, correct)
        val currentCue = _uiState.value.memoryNotes[question.id].orEmpty()
        val body = buildString {
            append(baseBody)
            if (currentCue.isNotBlank()) {
                append("\n\n当前卡片已有的记忆提示（如果保存新提示，会替换这段）：\n")
                append(currentCue)
            }
        }
        _uiState.update { state ->
            val sessionKey = questionChatSessionKey(question.id)
            switchChatSession(state, sessionKey).copy(
                aiContext = AiQuestionContext(question.id, question.stem, body, question.deck),
                showReview = false,
                tab = Tab.AI,
                openDeck = null
            )
        }
    }

    /** 应用一条 AI 建议的卡片操作；用户在聊天里点确认按钮后才调用。 */
    fun applyAiAction(messageId: String, actionId: String) {
        val state = _uiState.value
        val message = state.chat.firstOrNull { it.id == messageId } ?: return
        val action = message.cardActions.firstOrNull { it.id == actionId } ?: return
        if (action.applied) return
        val sourceQuestion = state.questions.firstOrNull { it.id == action.questionId }
        if (action.type != CardActionType.CREATE_QUESTION && sourceQuestion == null) {
            _uiState.update { it.copy(message = "卡片已不存在，无法应用这条操作") }
            return
        }

        val updatedQuestions: List<Question>
        val updatedNotes: Map<String, String>
        val result: String
        when (action.type) {
            CardActionType.SAVE_MEMORY_CUE -> {
                updatedQuestions = state.questions
                updatedNotes = state.memoryNotes + (sourceQuestion!!.id to action.cue)
                result = "记忆提示已保存到卡片"
            }

            CardActionType.ADD_TAGS -> {
                updatedQuestions = state.questions.map { item ->
                    if (item.id == sourceQuestion!!.id) {
                        item.copy(tags = (item.tags + action.tags).distinct())
                    } else {
                        item
                    }
                }
                updatedNotes = state.memoryNotes
                result = "卡片标签已更新"
            }

            CardActionType.CREATE_QUESTION -> {
                val newType = action.questionType
                val deck = action.deck.ifBlank { sourceQuestion?.deck.orEmpty() }
                if (newType == null || (newType != QuestionType.SINGLE && newType != QuestionType.MULTIPLE)) {
                    _uiState.update { it.copy(message = "AI 生成的选择题类型无法识别，未创建") }
                    return
                }
                val correct = action.correct.distinct().sorted()
                val valid = deck.isNotBlank() &&
                    action.stem.isNotBlank() &&
                    action.options.size in 2..26 &&
                    correct.isNotEmpty() &&
                    correct.all { it in action.options.indices } &&
                    (newType != QuestionType.SINGLE || correct.size == 1) &&
                    (newType != QuestionType.MULTIPLE || correct.size >= 2)
                if (!valid) {
                    _uiState.update { it.copy(message = "AI 生成的选择题数据不完整，未创建") }
                    return
                }
                val id = buildQuestionId(deck, newType, action.stem, action.options, correct, "")
                if (state.questions.any { it.id == id }) {
                    updatedQuestions = state.questions
                    updatedNotes = state.memoryNotes
                    result = "题目已存在，未重复创建"
                } else {
                    val newQuestion = Question(
                        id = id,
                        deck = deck,
                        type = newType,
                        stem = action.stem,
                        options = action.options,
                        correct = correct,
                        answerText = "",
                        explanation = action.explanation,
                        tags = action.tags
                    )
                    updatedQuestions = state.questions + newQuestion
                    updatedNotes = state.memoryNotes
                    result = "已创建${newType.label}并加入「$deck」"
                }
            }
        }

        _uiState.update { current ->
            val updatedChat = current.chat.map { item ->
                if (item.id == messageId) {
                    item.copy(
                        cardActions = item.cardActions.map { candidate ->
                            if (candidate.id == actionId) candidate.copy(applied = true) else candidate
                        }
                    )
                } else {
                    item
                }
            }
            derive(
                withSessionMessages(current, current.chatSessionKey, updatedChat).copy(
                    questions = updatedQuestions,
                    memoryNotes = updatedNotes,
                    message = result
                )
            )
        }
        persistBank()
        persistChat()
    }

    fun dismissAiContext() {
        _uiState.update { state ->
            switchChatSession(state.copy(aiContext = null), GENERAL_CHAT_SESSION)
        }
    }

    fun clearChat() {
        val sessionKey = _uiState.value.chatSessionKey
        aiRequestToken += 1
        aiJob?.cancel()
        aiJob = null
        _uiState.update { state ->
            withSessionMessages(state, sessionKey, emptyList()).copy(
                aiLoading = false,
                aiSearching = false
            )
        }
        persistChat()
    }

    fun sendAiMessage(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        val state = _uiState.value
        if (state.aiLoading) return
        val sessionKey = state.chatSessionKey

        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = ChatRole.USER,
            content = text,
            createdAt = System.currentTimeMillis()
        )
        _uiState.update { current ->
            derive(
                appendSessionMessage(current, sessionKey, userMessage).copy(
                    aiLoading = true,
                    aiSearching = false
                )
            )
        }
        persistChat()

        val validation = OpenAiClient.validate(state.settings)
        if (validation != null) {
            val message = ChatMessage(
                id = UUID.randomUUID().toString(),
                role = ChatRole.ASSISTANT,
                content = "AI 接口尚未配置完整：$validation。请到「设置」填写 Base URL 与模型名称。",
                isError = true,
                createdAt = System.currentTimeMillis()
            )
            _uiState.update { current ->
                derive(
                    appendSessionMessage(current, sessionKey, message).copy(
                        aiLoading = false,
                        aiSearching = false
                    )
                )
            }
            persistChat()
            return
        }

        val token = ++aiRequestToken
        val current = _uiState.value
        val history = current.chatSessions[sessionKey].orEmpty().filter { !it.isError }.takeLast(16)
        val settings = current.settings
        val nativeSearchBlocked = settings.webSearchEnabled &&
            nativeSearchBlockedForBaseUrl == settings.baseUrl.trim()
        val nativeAdapter = if (settings.webSearchEnabled && !nativeSearchBlocked) {
            AiSearch.nativeAdapter(settings)
        } else {
            null
        }

        aiJob = viewModelScope.launch {
            try {
                var searchBackend: ChatSearchBackend? = null
                var usedPlainFallback = false

                /**
                 * 网页搜索兜底：配置了博查 Key 时先试博查，失败后再试免 Key 引擎；
                 * 全部失败才退回普通对话。reason 是触发兜底的原因（原生失败或直接兜底时为 null）。
                 */
                suspend fun answerWithFallbackSearch(reason: AiException?): AiCompletion {
                    try {
                        val answer = completeWithFallbackSearch(settings, history, current.aiContext, token)
                        searchBackend = answer.backend
                        _uiState.update {
                            it.copy(
                                webSearchIssue = reason?.let { cause ->
                                    webSearchIssueMessage(cause, "已切换到${answer.label}")
                                }
                            )
                        }
                        return answer.completion
                    } catch (searchError: AiException) {
                        usedPlainFallback = true
                        val detail = searchError.message
                            ?.replace(Regex("\\s+"), " ")
                            ?.take(200)
                            .orEmpty()
                            .ifBlank { "未知错误" }
                        _uiState.update {
                            it.copy(
                                webSearchIssue = if (reason != null) {
                                    webSearchIssueMessage(
                                        reason,
                                        "备用搜索也失败（$detail），本次已改用普通对话回答，未使用联网搜索"
                                    )
                                } else {
                                    webSearchIssueMessage(
                                        searchError,
                                        "本次已改用普通对话回答，未使用联网搜索"
                                    )
                                }
                            )
                        }
                        return plainChatCompletion(settings, history, current.aiContext)
                    }
                }

                val completion: AiCompletion = when {
                    nativeAdapter != null -> {
                        _uiState.update { it.copy(aiSearching = true) }
                        try {
                            val result = nativeAdapter.complete(
                                settings = settings,
                                messages = buildRequestMessages(
                                    history = history,
                                    context = current.aiContext,
                                    nativeSearch = true
                                )
                            )
                            if (result.usedWebSearch) {
                                searchBackend = ChatSearchBackend.NATIVE
                            }
                            nativeSearchBlockedForBaseUrl = null
                            _uiState.update { it.copy(aiSearching = false, webSearchIssue = null) }
                            result
                        } catch (e: AiException) {
                            // 原生搜索失败不只表现为 HTTP 4xx：服务商可能在 HTTP 200 的响应体里报错
                            // （如方舟 ToolNotOpen），也可能是网络超时、401/429/5xx。
                            // 任何原生失败都降级；降级后本进程内不再重试该原生搜索，直到保存设置。
                            nativeSearchBlockedForBaseUrl = settings.baseUrl.trim()
                            _uiState.update { it.copy(aiSearching = false) }
                            answerWithFallbackSearch(e)
                        }
                    }

                    settings.webSearchEnabled -> answerWithFallbackSearch(null)

                    else -> plainChatCompletion(settings, history, current.aiContext)
                }
                if (token != aiRequestToken) return@launch
                val parsedReply = CardActionProtocol.extract(
                    content = completion.text,
                    questionId = current.aiContext?.questionId,
                    questionTitle = current.aiContext?.title.orEmpty(),
                    deck = current.aiContext?.deck.orEmpty()
                )
                val visibleContent = parsedReply.text.ifBlank {
                    if (parsedReply.actions.isNotEmpty()) {
                        "已生成卡片操作建议，请确认是否应用。"
                    } else {
                        "（AI 没有返回可显示的文字）"
                    }
                }
                val contentText = if (usedPlainFallback) {
                    "$visibleContent\n\n（联网搜索暂不可用，本次回答未使用联网搜索。）"
                } else {
                    visibleContent
                }
                val assistantMessage = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = ChatRole.ASSISTANT,
                    content = contentText,
                    createdAt = System.currentTimeMillis(),
                    sources = completion.sources,
                    usedWebSearch = completion.usedWebSearch,
                    searchBackend = searchBackend,
                    cardActions = parsedReply.actions
                )
                _uiState.update { currentState ->
                    derive(
                        appendSessionMessage(currentState, sessionKey, assistantMessage).copy(
                            aiLoading = false,
                            aiSearching = false
                        )
                    )
                }
                persistChat()
            } catch (e: CancellationException) {
                if (token == aiRequestToken) {
                    _uiState.update { it.copy(aiLoading = false, aiSearching = false) }
                }
                throw e
            } catch (e: Exception) {
                if (token != aiRequestToken) return@launch
                val errorMessage = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = ChatRole.ASSISTANT,
                    content = "AI 请求失败：${e.message ?: "未知错误"}",
                    isError = true,
                    createdAt = System.currentTimeMillis()
                )
                _uiState.update { currentState ->
                    derive(
                        appendSessionMessage(currentState, sessionKey, errorMessage).copy(
                            aiLoading = false,
                            aiSearching = false
                        )
                    )
                }
                persistChat()
            }
        }
    }

    private data class WebSearchAnswer(
        val completion: AiCompletion,
        val backend: ChatSearchBackend,
        val label: String
    )

    private fun webSearchIssueMessage(error: AiException, action: String): String {
        val raw = error.message?.replace(Regex("\\s+"), " ")?.take(200).orEmpty()
        val detail = if (raw.isBlank()) "服务商拒绝了联网搜索请求" else raw
        return "联网搜索暂不可用：$detail。$action。可在「设置 → AI 接口」关闭联网搜索、填写博查搜索 API Key（可选），或检查网络后重试。"
    }

    private suspend fun plainChatCompletion(
        settings: AiSettings,
        history: List<ChatMessage>,
        context: AiQuestionContext?
    ): AiCompletion =
        OpenAiClient.chatCompletion(
            settings,
            buildRequestMessages(history = history, context = context, nativeSearch = false)
        )

    /**
     * 外部搜索兜底：配置了博查 Key 时先用博查，失败后再试免 Key 搜索引擎；
     * 全部失败抛出合并后的错误，由调用方决定是否退回普通对话。
     */
    private suspend fun completeWithFallbackSearch(
        settings: AiSettings,
        history: List<ChatMessage>,
        context: AiQuestionContext?,
        token: Long
    ): WebSearchAnswer {
        _uiState.update { it.copy(aiSearching = true) }
        try {
            val query = buildWebSearchQuery(history, context)
            val failures = mutableListOf<String>()

            if (settings.bochaApiKey.isNotBlank()) {
                val bochaResults = try {
                    BochaSearchClient.search(
                        apiKey = settings.bochaApiKey,
                        query = query,
                        count = FALLBACK_SEARCH_RESULT_COUNT
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: AiException) {
                    failures += "博查：${searchErrorDetail(e)}"
                    null
                }
                if (bochaResults != null) {
                    if (bochaResults.isEmpty()) {
                        failures += "博查：没有返回结果"
                    } else {
                        return WebSearchAnswer(
                            completion = completeWithSearchResults(settings, history, context, bochaResults),
                            backend = ChatSearchBackend.FALLBACK,
                            label = "博查搜索兜底"
                        )
                    }
                }
            }

            val keylessResults = try {
                KeylessWebSearchClient.search(query, FALLBACK_SEARCH_RESULT_COUNT)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiException) {
                failures += "免 Key 搜索：${searchErrorDetail(e)}"
                null
            }
            if (keylessResults != null) {
                if (keylessResults.isEmpty()) {
                    failures += "免 Key 搜索：没有返回结果"
                } else {
                    return WebSearchAnswer(
                        completion = completeWithSearchResults(settings, history, context, keylessResults),
                        backend = ChatSearchBackend.KEYLESS,
                        label = "免 Key 网页搜索兜底"
                    )
                }
            }

            throw AiException(failures.joinToString("；").ifBlank { "联网搜索失败" })
        } finally {
            if (token == aiRequestToken) {
                _uiState.update { it.copy(aiSearching = false) }
            }
        }
    }

    private fun searchErrorDetail(error: AiException): String =
        error.message
            ?.replace(Regex("\\s+"), " ")
            ?.take(160)
            .orEmpty()
            .ifBlank { "请求失败" }

    private suspend fun completeWithSearchResults(
        settings: AiSettings,
        history: List<ChatMessage>,
        context: AiQuestionContext?,
        results: List<WebSearchResult>
    ): AiCompletion {
        val messages = buildRequestMessages(
            history = history,
            context = context,
            nativeSearch = false,
            fallbackResults = results
        )
        return AiCompletion(
            text = OpenAiClient.chat(settings, messages).trim(),
            sources = results.map { it.toSource() },
            usedWebSearch = true
        )
    }

    private fun buildRequestMessages(
        history: List<ChatMessage>,
        context: AiQuestionContext?,
        nativeSearch: Boolean,
        fallbackResults: List<WebSearchResult> = emptyList()
    ): List<AiMessage> = buildList {
        add(AiMessage("system", buildSystemPrompt(context, nativeSearch, fallbackResults)))
        history.forEach { add(AiMessage(it.role.wire, it.content)) }
    }

    private fun buildSystemPrompt(
        context: AiQuestionContext?,
        nativeSearch: Boolean,
        fallbackResults: List<WebSearchResult>
    ): String = buildString {
        append("你是一位耐心、严谨的考试辅导老师。请使用简体中文回答。解释题目时先给出结论，再逐步推导，指出易错点和记忆方法。如果信息不足请明确说明，不要编造。")
        append("\n\n")
        append(MemoryCoach.RULES)
        append("\n\n")
        append(CardActionProtocol.PROMPT)
        if (nativeSearch) {
            append("\n\n你可以使用联网搜索工具。当问题涉及事实、定义、版本、时效、规范、官方用法，或需要核实的知识时，请先联网搜索；优先官方文档、标准组织、政府/高校等权威来源。回答中请保留真实检索到的来源链接；若检索不到可靠来源，请明确说明，再给出标注为“未经核实”的模型常识，不要编造来源或链接。")
        }
        if (context != null) {
            append("\n\n以下是用户正在学习的题目和作答情况，请围绕它回答问题：\n")
            append(context.body)
        }
        if (fallbackResults.isNotEmpty()) {
            append("\n\n本次回答已通过联网搜索检索到以下资料。请优先依据这些资料作答，并在相关结论后用 [1]、[2] 等编号标注引用；只能引用下面列出的来源，不要编造链接。若资料不足以回答，请明确说明，不要基于猜测补全。")
            fallbackResults.forEachIndexed { index, result ->
                append("\n\n[${index + 1}] ${result.title.ifBlank { result.url }}")
                if (result.siteName.isNotBlank()) append("（${result.siteName}）")
                if (result.datePublished.isNotBlank()) append(" ${result.datePublished.take(10)}")
                append("\nURL: ${result.url}")
                val summary = result.summary.trim()
                if (summary.isNotEmpty()) append("\n摘要：${summary.take(FALLBACK_SUMMARY_MAX_CHARS)}")
            }
        }
    }

    private fun buildWebSearchQuery(
        history: List<ChatMessage>,
        context: AiQuestionContext?
    ): String {
        val lastUser = history.lastOrNull { it.role == ChatRole.USER }?.content?.trim().orEmpty()
        val title = context?.title?.trim().orEmpty()
        val parts = buildList {
            if (title.isNotBlank() && !lastUser.contains(title)) add(title)
            if (lastUser.isNotBlank()) add(lastUser)
        }
        return parts.joinToString(" ").take(MAX_SEARCH_QUERY_CHARS).trim()
    }

    fun saveSettings(draft: AiSettings, testConnection: Boolean) {
        nativeSearchBlockedForBaseUrl = null
        val normalized = draft.copy(
            baseUrl = draft.baseUrl.trim(),
            apiKey = draft.apiKey.trim(),
            model = draft.model.trim(),
            dailyNewLimit = draft.dailyNewLimit.coerceIn(0, 500),
            bochaApiKey = draft.bochaApiKey.trim()
        )
        aiTestJob?.cancel()
        aiTestJob = null
        aiTestToken += 1
        _uiState.update {
            derive(it.copy(settings = normalized, aiTest = AiTestState(), webSearchIssue = null))
        }
        repo.saveSettings(normalized)
        if (testConnection) {
            runConnectionTest(normalized)
        } else {
            _uiState.update { it.copy(message = "设置已保存") }
        }
    }

    private fun runConnectionTest(settings: AiSettings) {
        aiTestJob?.cancel()
        val token = ++aiTestToken
        val validation = OpenAiClient.validate(settings)
        if (validation != null) {
            _uiState.update { it.copy(aiTest = AiTestState(success = false, message = validation)) }
            return
        }
        _uiState.update { it.copy(aiTest = AiTestState(loading = true)) }
        aiTestJob = viewModelScope.launch {
            try {
                val reply = OpenAiClient.chat(
                    settings,
                    listOf(AiMessage("user", "请只回复四个字：连接成功"))
                )
                if (token != aiTestToken) return@launch
                val summary = reply.trim().replace(Regex("\\s+"), " ").take(60)
                _uiState.update {
                    it.copy(aiTest = AiTestState(success = true, message = "连接成功。模型回复：$summary"))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token != aiTestToken) return@launch
                _uiState.update {
                    it.copy(aiTest = AiTestState(success = false, message = e.message ?: "连接失败"))
                }
            }
        }
    }

    fun clearAiTest() {
        aiTestToken += 1
        aiTestJob?.cancel()
        aiTestJob = null
        _uiState.update { it.copy(aiTest = AiTestState()) }
    }

    private fun queryDisplayName(uri: Uri): String? {
        val resolver = getApplication<Application>().contentResolver
        return resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        } ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    companion object {
        private const val TAG = "Tika"
        private const val SAMPLE_ASSET = "sample-questions.json"
        private const val MAX_IMPORT_BYTES = 20L * 1024L * 1024L
        private const val FALLBACK_SEARCH_RESULT_COUNT = 5
        private const val FALLBACK_SUMMARY_MAX_CHARS = 1000
        private const val MAX_SEARCH_QUERY_CHARS = 400
    }
}
