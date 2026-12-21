package com.tika.app.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tika.app.ai.AiMessage
import com.tika.app.ai.OpenAiClient
import com.tika.app.data.AppRepository
import com.tika.app.engine.Grade
import com.tika.app.engine.QuestionGrader
import com.tika.app.engine.Scheduler
import com.tika.app.engine.StudyPlanner
import com.tika.app.model.AiSettings
import com.tika.app.model.BankState
import com.tika.app.model.CardProgress
import com.tika.app.model.ChatMessage
import com.tika.app.model.ChatRole
import com.tika.app.model.DailyStat
import com.tika.app.model.Question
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
    private var bankRevision = 0L
    private var chatRevision = 0L

    private var aiJob: Job? = null
    private var aiTestJob: Job? = null
    private var aiRequestToken = 0L
    private var aiTestToken = 0L

    init {
        _uiState.update { derive(it.copy(settings = repo.loadSettings())) }
        viewModelScope.launch {
            val bankResult = withContext(Dispatchers.IO) { runCatching { repo.loadState() } }
            val chatResult = withContext(Dispatchers.IO) { runCatching { repo.loadChat() } }
            val warnings = mutableListOf<String>()
            bankResult.onSuccess { bank ->
                _uiState.update {
                    derive(
                        it.copy(
                            questions = bank.questions,
                            progress = bank.progress,
                            dailyStats = bank.dailyStats
                        )
                    )
                }
            }.onFailure { error ->
                warnings += "读取本地题库失败：${error.message ?: "未知错误"}"
            }
            chatResult.onSuccess { chat ->
                _uiState.update { derive(it.copy(chat = chat)) }
            }.onFailure { error ->
                warnings += "读取聊天记录失败：${error.message ?: "未知错误"}"
            }
            _uiState.update {
                it.copy(
                    loading = false,
                    message = warnings.takeIf { list -> list.isNotEmpty() }?.joinToString("；")
                )
            }
            startTicker()
        }
    }

    private fun derive(state: AppUiState, now: Long = System.currentTimeMillis()): AppUiState {
        val today = StudyPlanner.todaySummary(
            questions = state.questions,
            progress = state.progress,
            dailyStats = state.dailyStats,
            dailyNewLimit = state.settings.dailyNewLimit,
            now = now,
            zone = zone
        )
        val decks = StudyPlanner.deckSummaries(state.questions, state.progress, now)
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
                                dailyStats = snapshot.dailyStats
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
                    runCatching { repo.saveChat(snapshot.chat) }
                        .onFailure { Log.e(TAG, "保存聊天记录失败", it) }
                }
            }
        }
    }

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

    fun startReview(deck: String? = null) {
        val current = _uiState.value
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
        startReviewInternal(deck, originTab, originDeck)
    }

    fun restartReview() {
        val session = _uiState.value.session ?: return
        startReviewInternal(session.deck, session.returnTab, session.returnDeck)
    }

    private fun startReviewInternal(deck: String?, returnTab: Tab, returnDeck: String?) {
        val current = _uiState.value
        if (current.questions.isEmpty()) {
            _uiState.update { it.copy(message = "题库为空，请先导入题目") }
            return
        }
        val now = System.currentTimeMillis()
        val queue = StudyPlanner.buildQueue(
            questions = current.questions,
            progress = current.progress,
            dailyNewLimit = current.settings.dailyNewLimit,
            deck = deck,
            now = now,
            zone = zone,
            shuffleSeed = now xor (current.questions.size.toLong() shl 16)
        )
        if (queue.isEmpty()) {
            _uiState.update {
                it.copy(
                    message = if (deck != null) {
                        "牌组「$deck」当前没有可复习的题目"
                    } else {
                        "当前没有到期的题目，明天再来或调高每日新题上限"
                    }
                )
            }
            return
        }
        _uiState.update {
            derive(
                it.copy(
                    session = ReviewSession(
                        deck = deck,
                        queue = queue,
                        startedAt = now,
                        returnTab = returnTab,
                        returnDeck = returnDeck
                    ),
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

    fun resumeReview() {
        if (_uiState.value.session == null) return
        _uiState.update { it.copy(showReview = true) }
    }

    /** 放弃尚未完成的复习队列，但保留已经写入的单题进度。 */
    fun discardReview() {
        _uiState.update { state ->
            if (state.session == null) state else state.copy(session = null, showReview = false)
        }
    }

    fun exitReview() {
        _uiState.update { state ->
            val session = state.session
            val targetDeck = session?.returnDeck?.takeIf { deck ->
                state.questions.any { it.deck == deck }
            }
            state.copy(
                session = null,
                showReview = false,
                tab = session?.returnTab ?: state.tab,
                openDeck = targetDeck
            )
        }
    }

    fun gradeCurrent(questionId: String, grade: Grade, answerCorrect: Boolean?) {
        val state = _uiState.value
        val session = state.session ?: return
        if (session.currentId != questionId) return
        val question = state.questions.firstOrNull { it.id == questionId } ?: return

        val now = System.currentTimeMillis()
        val previous = state.progress[questionId] ?: CardProgress(questionId)
        val updated = Scheduler.schedule(previous, grade, now)
        val objective = question.type.isObjective
        val correctForStats = if (objective) {
            answerCorrect == true
        } else {
            grade == Grade.GOOD || grade == Grade.EASY
        }

        val dateKey = StudyPlanner.todayKey(now, zone)
        val stat = state.dailyStats[dateKey] ?: DailyStat()
        val stats = state.dailyStats + (
            dateKey to DailyStat(
                reviews = stat.reviews + 1,
                correct = stat.correct + if (correctForStats) 1 else 0
            )
            )

        // 重来 / 学习步中的困难卡会在本轮末尾再次出现，更接近 Anki 的学习节奏。
        val reinsert = grade == Grade.AGAIN || (grade == Grade.HARD && updated.intervalDays < 1.0)
        val queue = if (reinsert) session.queue + questionId else session.queue
        val updatedSession = session.copy(
            queue = queue,
            index = session.index + 1,
            graded = session.graded + 1,
            objectiveAnswered = session.objectiveAnswered + if (objective) 1 else 0,
            objectiveCorrect = session.objectiveCorrect + if (objective && correctForStats) 1 else 0
        )

        _uiState.update {
            derive(
                it.copy(
                    progress = it.progress + (questionId to updated),
                    dailyStats = stats,
                    session = updatedSession
                )
            )
        }
        persistBank()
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
    }

    fun deleteDeck(name: String) {
        val current = _uiState.value
        val removedIds = current.questions.filter { it.deck == name }.map { it.id }.toSet()
        if (removedIds.isEmpty()) return
        val sessionAffected = current.session?.queue?.any { it in removedIds } == true
        _uiState.update {
            derive(
                it.copy(
                    questions = it.questions.filterNot { question -> question.deck == name },
                    progress = it.progress.filterKeys { id -> id !in removedIds },
                    session = if (sessionAffected) null else it.session,
                    showReview = if (sessionAffected) false else it.showReview,
                    openDeck = if (it.openDeck == name) null else it.openDeck,
                    message = "已删除牌组「$name」"
                )
            )
        }
        persistBank()
    }

    fun resetDeckProgress(name: String) {
        val current = _uiState.value
        val ids = current.questions.filter { it.deck == name }.map { it.id }.toSet()
        if (ids.isEmpty()) return
        val sessionAffected = current.session?.queue?.any { it in ids } == true
        _uiState.update {
            derive(
                it.copy(
                    progress = it.progress.filterKeys { id -> id !in ids },
                    session = if (sessionAffected) null else it.session,
                    showReview = if (sessionAffected) false else it.showReview,
                    message = "已重置「$name」的学习进度"
                )
            )
        }
        persistBank()
    }

    fun clearAllData() {
        aiRequestToken += 1
        aiTestToken += 1
        aiJob?.cancel()
        aiTestJob?.cancel()
        aiJob = null
        aiTestJob = null
        _uiState.update {
            derive(
                it.copy(
                    questions = emptyList(),
                    progress = emptyMap(),
                    dailyStats = emptyMap(),
                    chat = emptyList(),
                    session = null,
                    showReview = false,
                    openDeck = null,
                    aiContext = null,
                    aiLoading = false,
                    aiTest = AiTestState(),
                    importSummary = null,
                    tab = Tab.TODAY,
                    message = "已清空本地学习数据"
                )
            )
        }
        persistBank()
        persistChat()
    }

    // ---------------------------------------------------------------------
    // AI 对话与设置
    // ---------------------------------------------------------------------

    fun askAiAbout(question: Question, selected: Set<Int>, input: String, correct: Boolean?) {
        val body = QuestionGrader.buildAiContext(question, selected, input, correct)
        _uiState.update {
            it.copy(
                aiContext = AiQuestionContext(question.id, question.stem, body),
                showReview = false,
                tab = Tab.AI,
                openDeck = null
            )
        }
    }

    fun dismissAiContext() {
        _uiState.update { it.copy(aiContext = null) }
    }

    fun clearChat() {
        aiRequestToken += 1
        aiJob?.cancel()
        aiJob = null
        _uiState.update { it.copy(chat = emptyList(), aiLoading = false) }
        persistChat()
    }

    fun sendAiMessage(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        val state = _uiState.value
        if (state.aiLoading) return

        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = ChatRole.USER,
            content = text,
            createdAt = System.currentTimeMillis()
        )
        _uiState.update { derive(it.copy(chat = it.chat + userMessage, aiLoading = true)) }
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
            _uiState.update { derive(it.copy(chat = it.chat + message, aiLoading = false)) }
            persistChat()
            return
        }

        val token = ++aiRequestToken
        val current = _uiState.value
        val history = current.chat.filter { !it.isError }.takeLast(16)
        val requestMessages = buildList {
            add(AiMessage("system", buildSystemPrompt(current.aiContext)))
            history.forEach { add(AiMessage(it.role.wire, it.content)) }
        }

        aiJob = viewModelScope.launch {
            try {
                val reply = OpenAiClient.chat(state.settings, requestMessages)
                if (token != aiRequestToken) return@launch
                val assistantMessage = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = ChatRole.ASSISTANT,
                    content = reply.trim(),
                    createdAt = System.currentTimeMillis()
                )
                _uiState.update { derive(it.copy(chat = it.chat + assistantMessage, aiLoading = false)) }
                persistChat()
            } catch (e: CancellationException) {
                if (token == aiRequestToken) {
                    _uiState.update { derive(it.copy(aiLoading = false)) }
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
                _uiState.update { derive(it.copy(chat = it.chat + errorMessage, aiLoading = false)) }
                persistChat()
            }
        }
    }

    private fun buildSystemPrompt(context: AiQuestionContext?): String = buildString {
        append("你是一位耐心、严谨的考试辅导老师。请使用简体中文回答。解释题目时先给出结论，再逐步推导，指出易错点和记忆方法。如果信息不足请明确说明，不要编造。")
        if (context != null) {
            append("\n\n以下是用户正在学习的题目和作答情况，请围绕它回答问题：\n")
            append(context.body)
        }
    }

    fun saveSettings(draft: AiSettings, testConnection: Boolean) {
        val normalized = draft.copy(
            baseUrl = draft.baseUrl.trim(),
            apiKey = draft.apiKey.trim(),
            model = draft.model.trim(),
            dailyNewLimit = draft.dailyNewLimit.coerceIn(0, 500)
        )
        aiTestJob?.cancel()
        aiTestJob = null
        aiTestToken += 1
        _uiState.update {
            derive(it.copy(settings = normalized, aiTest = AiTestState()))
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
    }
}
