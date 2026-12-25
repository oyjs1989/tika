package com.tika.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tika.app.engine.QuestionGrader
import com.tika.app.engine.Scheduler
import com.tika.app.engine.StudyPlanner
import com.tika.app.model.CardProgress
import com.tika.app.model.DeckStudySettings
import com.tika.app.model.MAX_DAILY_NEW_LIMIT
import com.tika.app.model.MAX_GROUP_SIZE
import com.tika.app.model.NO_DECK_REMINDER
import com.tika.app.model.Question
import com.tika.app.model.formatReminderTime
import com.tika.app.model.parseTagInput
import com.tika.app.model.settingsFor
import com.tika.app.ui.AppUiState
import com.tika.app.ui.components.EmphasisText
import com.tika.app.ui.components.Pill
import com.tika.app.ui.components.ResumeReviewBanner
import com.tika.app.ui.components.TikaCard
import com.tika.app.ui.components.TypePill
import com.tika.app.ui.components.showReminderTimePicker
import com.tika.app.ui.theme.DeckInitialText
import com.tika.app.ui.theme.DeckPalette
import java.time.ZoneId

@Composable
fun DeckDetailScreen(
    state: AppUiState,
    deckName: String,
    onBack: () -> Unit,
    onStartReview: (String, String?) -> Unit,
    onResumeReview: () -> Unit,
    onEndReview: () -> Unit,
    onResetProgress: (String) -> Unit,
    onDeleteDeck: (String) -> Unit,
    onUpdateDeckSettings: (String, DeckStudySettings) -> Unit,
    onUpdateQuestionTags: (String, List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val deck = state.decks.firstOrNull { it.name == deckName }
    val questions = state.questions.filter { it.deck == deckName }
    val pausedSession = state.pausedSessionFor(deckName)
    val deckSettings = state.deckSettings.settingsFor(deckName)
    var selectedTag by remember(deckName) { mutableStateOf<String?>(null) }
    var editingTagsQuestion by remember(deckName) { mutableStateOf<Question?>(null) }
    val tagCounts = questions
        .flatMap { it.tags }
        .groupingBy { it }
        .eachCount()
        .toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    val activeTag = selectedTag?.takeIf { tag -> tagCounts.any { it.first == tag } }
    val visibleQuestions = if (activeTag == null) questions else questions.filter { activeTag in it.tags }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showGroupDialog by remember { mutableStateOf(false) }
    var showLimitDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showAlgorithmDialog by remember { mutableStateOf(false) }
    var showRetentionDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回题库")
            }
            Text(
                text = "牌组",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (deck == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "这个牌组已经不存在了",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = onBack) { Text("返回题库") }
            }
            return@Column
        }

        val now = System.currentTimeMillis()
        val availableNow = if (activeTag == null) {
            deck.due + deck.newRemaining
        } else {
            StudyPlanner.buildQueue(
                questions = questions,
                progress = state.progress,
                deckSettings = state.deckSettings,
                deck = deckName,
                now = now,
                zone = ZoneId.systemDefault(),
                tag = activeTag
            ).size
        }
        val startLabel = when {
            pausedSession != null -> "继续本牌组复习"
            availableNow == 0 && activeTag != null -> "标签 #$activeTag 没有可复习的题目"
            availableNow == 0 -> "当前没有可复习的题目"
            activeTag != null -> "开始复习 · #$activeTag"
            else -> "开始本牌组复习"
        }
        val startEnabled = if (pausedSession != null) true else availableNow > 0
        val startAction: () -> Unit = if (pausedSession != null) {
            onResumeReview
        } else {
            { onStartReview(deckName, activeTag) }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (pausedSession != null) {
                item(key = "resume-banner") {
                    ResumeReviewBanner(
                        session = pausedSession,
                        onResume = onResumeReview,
                        onEnd = onEndReview
                    )
                }
            }

            item(key = "deck-header") {
                TikaCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val colorIndex = (deck.name.hashCode() and Int.MAX_VALUE) % DeckPalette.size
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(DeckPalette[colorIndex]),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = deck.name.trim().firstOrNull()?.uppercase() ?: "题",
                                style = MaterialTheme.typography.titleLarge,
                                color = DeckInitialText,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = deck.name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${deck.total} 道题 · ${deck.due} 张待复习",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DeckStat("待复习", deck.due.toString(), Modifier.weight(1f))
                        DeckStat("新题", deck.new.toString(), Modifier.weight(1f))
                        DeckStat("已掌握", deck.mastered.toString(), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(14.dp))
                    val masteredFraction = if (deck.total > 0) deck.mastered.toFloat() / deck.total else 0f
                    LinearProgressIndicator(
                        progress = { masteredFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = startAction,
                        enabled = startEnabled,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Text(startLabel, style = MaterialTheme.typography.titleMedium)
                    }
                    if (pausedSession == null && availableNow == 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "暂时没有到期题目，或这个牌组今天的新题额度已经用完。可以明天再来，也可以在下方调高本牌组的每日新题上限。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { showResetDialog = true }) {
                            Text("重置进度")
                        }
                        TextButton(
                            onClick = { showDeleteDialog = true },
                            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text("删除牌组")
                        }
                    }
                }
            }

            if (tagCounts.isNotEmpty()) {
                item(key = "tag-filter") {
                    TikaCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "按标签筛选",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (activeTag != null) {
                                    Text(
                                        text = "${visibleQuestions.size} 张",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = activeTag == null,
                                    onClick = { selectedTag = null },
                                    label = { Text("全部 ${questions.size}") }
                                )
                                tagCounts.forEach { (tag, count) ->
                                    FilterChip(
                                        selected = activeTag == tag,
                                        onClick = {
                                            selectedTag = if (activeTag == tag) null else tag
                                        },
                                        label = { Text("#$tag $count") }
                                    )
                                }
                            }
                            if (activeTag != null) {
                                Text(
                                    text = "只显示带 #$activeTag 的题目；点「开始复习」也只复习这些题目。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item(key = "deck-settings") {
                TikaCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "本牌组学习设置",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        DeckSettingRow(
                            label = "每组卡片数",
                            description = "重来 / 困难在本组内出现，全部通过后进入下一组",
                            value = "${deckSettings.groupSize} 张",
                            onEdit = { showGroupDialog = true }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DeckSettingRow(
                            label = "每日新题上限",
                            description = "只影响本牌组；0 表示当天不安排新题",
                            value = "${deckSettings.dailyNewLimit} 张",
                            onEdit = { showLimitDialog = true }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DeckSettingRow(
                            label = "调度算法",
                            description = if (deckSettings.useFsrs) {
                                "FSRS：按目标记忆率计算；实验功能，建议先用一个牌组试用"
                            } else {
                                "SM-2：按 ease 因子增长间隔（当前默认）"
                            },
                            value = if (deckSettings.useFsrs) "FSRS" else "SM-2",
                            onEdit = { showAlgorithmDialog = true }
                        )
                        if (deckSettings.useFsrs) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            DeckSettingRow(
                                label = "目标记忆率",
                                description = "FSRS 用；越高记得越稳，但每天复习量也越大",
                                value = "${deckSettings.desiredRetentionPercent}%",
                                onEdit = { showRetentionDialog = true }
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DeckSettingRow(
                            label = "学习提醒",
                            description = "只提醒本牌组；默认跟随全局时间，可在设置里统一开关",
                            value = if (deckSettings.hasOwnReminder()) {
                                formatReminderTime(deckSettings.reminderMinutes)
                            } else {
                                "跟随全局"
                            },
                            onEdit = { showReminderDialog = true }
                        )
                    }
                }
            }

            item(key = "questions-header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (activeTag != null) "题目 · #$activeTag" else "题目",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "点击可查看答案",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            itemsIndexed(
                items = visibleQuestions,
                key = { _, question -> question.id }
            ) { index, question ->
                QuestionRow(
                    index = index,
                    question = question,
                    progress = state.progress[question.id],
                    memoryCue = state.memoryNotes[question.id],
                    onEditTags = { editingTagsQuestion = question }
                )
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除「$deckName」？", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    text = "这个牌组里的 ${questions.size} 道题和它们的复习进度会被删除，无法恢复。",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteDeck(deckName)
                    },
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("取消") }
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("重置学习进度？", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    text = "「$deckName」里的题目会全部回到新题状态，题目本身和每日历史统计不会删除。",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        onResetProgress(deckName)
                    }
                ) {
                    Text("重置")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("取消") }
            }
        )
    }

    if (showGroupDialog) {
        NumberSettingDialog(
            title = "每组卡片数",
            description = "本牌组每组多少张卡片；默认 5 张。重来 / 困难会回到当前组末尾，整组通过后才进入下一组。",
            initialValue = deckSettings.groupSize,
            range = 1..MAX_GROUP_SIZE,
            onDismiss = { showGroupDialog = false },
            onConfirm = { value ->
                showGroupDialog = false
                onUpdateDeckSettings(deckName, deckSettings.copy(groupSize = value))
            }
        )
    }

    if (showLimitDialog) {
        NumberSettingDialog(
            title = "每日新题上限",
            description = "只影响本牌组；0 表示当天不安排新题。默认 20 张，最多 $MAX_DAILY_NEW_LIMIT 张。",
            initialValue = deckSettings.dailyNewLimit,
            range = 0..MAX_DAILY_NEW_LIMIT,
            onDismiss = { showLimitDialog = false },
            onConfirm = { value ->
                showLimitDialog = false
                onUpdateDeckSettings(deckName, deckSettings.copy(dailyNewLimit = value))
            }
        )
    }

    if (showAlgorithmDialog) {
        AlertDialog(
            onDismissRequest = { showAlgorithmDialog = false },
            title = { Text("调度算法", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    text = "SM-2：沿用现在的 ease 间隔。\nFSRS：按每张卡的难度、稳定性和目标记忆率计算下次间隔。\n\n" +
                        "切换后从下次复习开始生效；已有间隔不会立刻重排，也不会丢失题目和复习记录。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAlgorithmDialog = false
                        onUpdateDeckSettings(deckName, deckSettings.copy(useFsrs = true))
                    }
                ) {
                    Text("使用 FSRS")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showAlgorithmDialog = false
                            onUpdateDeckSettings(deckName, deckSettings.copy(useFsrs = false))
                        }
                    ) {
                        Text("使用 SM-2")
                    }
                    TextButton(onClick = { showAlgorithmDialog = false }) { Text("取消") }
                }
            }
        )
    }

    if (showRetentionDialog) {
        NumberSettingDialog(
            title = "目标记忆率",
            description = "FSRS 希望你在卡片到期时还能想起的概率。默认 90%；越高复习越频繁，建议不超过 97%。",
            initialValue = deckSettings.desiredRetentionPercent,
            range = 70..97,
            fieldLabel = "百分比（70–97）",
            onDismiss = { showRetentionDialog = false },
            onConfirm = { value ->
                showRetentionDialog = false
                onUpdateDeckSettings(
                    deckName,
                    deckSettings.copy(desiredRetentionPercent = value)
                )
            }
        )
    }

    if (showReminderDialog) {
        AlertDialog(
            onDismissRequest = { showReminderDialog = false },
            title = { Text("「$deckName」提醒时间", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (deckSettings.hasOwnReminder()) {
                            "当前单独设为 ${formatReminderTime(deckSettings.reminderMinutes)}；全局时间是 ${formatReminderTime(state.reminder.minutesOfDay)}。"
                        } else {
                            "当前跟随全局时间 ${formatReminderTime(state.reminder.minutesOfDay)}。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!state.reminder.enabled) {
                        Text(
                            text = "全局提醒当前已关闭；在「设置 → 学习提醒」里开启后才会提醒。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showReminderDialog = false
                        showReminderTimePicker(
                            context,
                            deckSettings.effectiveReminderMinutes(state.reminder)
                        ) { minutes ->
                            onUpdateDeckSettings(
                                deckName,
                                deckSettings.copy(reminderMinutes = minutes)
                            )
                        }
                    }
                ) {
                    Text("选择时间")
                }
            },
            dismissButton = {
                Row {
                    if (deckSettings.hasOwnReminder()) {
                        TextButton(
                            onClick = {
                                showReminderDialog = false
                                onUpdateDeckSettings(
                                    deckName,
                                    deckSettings.copy(reminderMinutes = NO_DECK_REMINDER)
                                )
                            }
                        ) {
                            Text("跟随全局")
                        }
                    }
                    TextButton(onClick = { showReminderDialog = false }) { Text("取消") }
                }
            }
        )
    }

    editingTagsQuestion?.let { question ->
        TagEditDialog(
            title = question.stem,
            initialTags = question.tags,
            onDismiss = { editingTagsQuestion = null },
            onConfirm = { tags ->
                editingTagsQuestion = null
                onUpdateQuestionTags(question.id, tags)
            }
        )
    }
}

@Composable
private fun TagEditDialog(
    title: String,
    initialTags: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    var text by remember(initialTags) { mutableStateOf(initialTags.joinToString("\n")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑标签", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "每行一个标签，也可用逗号、分号分隔；开头的 # 会自动去掉。留空保存即清空标签。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("标签") },
                    placeholder = { Text("例题\n知识点\n难记") },
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(14.dp)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(parseTagInput(text)) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun DeckSettingRow(
    label: String,
    description: String,
    value: String,
    onEdit: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
        TextButton(onClick = onEdit) {
            Text("修改")
        }
    }
}

@Composable
private fun NumberSettingDialog(
    title: String,
    description: String,
    initialValue: Int,
    range: IntRange,
    fieldLabel: String = "数量",
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var text by remember(initialValue) { mutableStateOf(initialValue.toString()) }
    var error by remember(initialValue) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = error,
                    label = { Text(fieldLabel) },
                    supportingText = {
                        if (error) {
                            Text(
                                text = "请输入 ${range.first}–${range.last} 的整数",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val value = text.trim().toIntOrNull()
                    if (value == null || value !in range) {
                        error = true
                    } else {
                        onConfirm(value)
                    }
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun DeckStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun QuestionRow(
    index: Int,
    question: Question,
    progress: CardProgress?,
    memoryCue: String?,
    onEditTags: () -> Unit
) {
    val now = System.currentTimeMillis()
    var expanded by remember(question.id) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val statusLabel: String
    val statusBackground: Color
    val statusContent: Color
    when {
        Scheduler.isNew(progress) -> {
            statusLabel = "新题"
            statusBackground = scheme.surfaceVariant
            statusContent = scheme.onSurfaceVariant
        }

        Scheduler.isDue(progress, now) -> {
            statusLabel = "待复习"
            statusBackground = scheme.secondaryContainer
            statusContent = scheme.onSecondaryContainer
        }

        Scheduler.isMastered(progress) -> {
            statusLabel = "已掌握"
            statusBackground = scheme.primaryContainer
            statusContent = scheme.onPrimaryContainer
        }

        else -> {
            statusLabel = "学习中"
            statusBackground = scheme.tertiaryContainer
            statusContent = scheme.onTertiaryContainer
        }
    }

    Surface(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = scheme.surface,
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.85f)),
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = (index + 1).toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.width(24.dp)
                )
                TypePill(question.type)
                Spacer(Modifier.width(8.dp))
                Pill(
                    text = statusLabel,
                    background = statusBackground,
                    contentColor = statusContent
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起答案" else "查看答案",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.rotate(if (expanded) 180f else 0f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = question.stem,
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurface,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )

            if (expanded) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = scheme.outlineVariant)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (question.type == com.tika.app.model.QuestionType.FLASHCARD) "背面" else "答案",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary
                )
                Spacer(Modifier.height(4.dp))
                EmphasisText(
                    text = QuestionGrader.correctAnswerText(question),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface
                )
                if (question.explanation.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "解析",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    EmphasisText(
                        text = question.explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
                if (!memoryCue.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "记忆提示",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = memoryCue,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "标签",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onEditTags,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(if (question.tags.isEmpty()) "添加标签" else "编辑标签")
                    }
                }
                Text(
                    text = if (question.tags.isEmpty()) {
                        "暂无标签"
                    } else {
                        question.tags.joinToString("  ") { "#$it" }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (question.tags.isEmpty()) scheme.onSurfaceVariant else scheme.onSurface
                )
            }
        }
    }
}
