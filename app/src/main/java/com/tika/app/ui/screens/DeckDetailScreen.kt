package com.tika.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tika.app.engine.QuestionGrader
import com.tika.app.engine.Scheduler
import com.tika.app.model.CardProgress
import com.tika.app.model.Question
import com.tika.app.ui.AppUiState
import com.tika.app.ui.components.Pill
import com.tika.app.ui.components.ResumeReviewBanner
import com.tika.app.ui.components.TikaCard
import com.tika.app.ui.components.TypePill
import com.tika.app.ui.theme.DeckPalette

@Composable
fun DeckDetailScreen(
    state: AppUiState,
    deckName: String,
    onBack: () -> Unit,
    onStartReview: (String) -> Unit,
    onResumeReview: () -> Unit,
    onEndReview: () -> Unit,
    onResetProgress: (String) -> Unit,
    onDeleteDeck: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val deck = state.decks.firstOrNull { it.name == deckName }
    val questions = state.questions.filter { it.deck == deckName }
    val pausedSession = state.session?.takeIf { !it.finished }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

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

        val pausedHere = pausedSession != null && pausedSession.deck == deckName
        val availableNow = deck.due + minOf(deck.new, state.today.newRemaining)
        val startLabel = when {
            pausedHere -> "继续本牌组复习"
            pausedSession != null -> "先处理上次复习"
            availableNow == 0 -> "当前没有可复习的题目"
            else -> "开始本牌组复习"
        }
        val startEnabled = if (pausedSession != null) pausedHere else availableNow > 0
        val startAction: () -> Unit = if (pausedHere) onResumeReview else { { onStartReview(deckName) } }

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
                                color = Color(0xFFFBF3E3),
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
                        contentPadding = PaddingValues(vertical = 13.dp)
                    ) {
                        Text(startLabel, style = MaterialTheme.typography.titleMedium)
                    }
                    if (pausedSession == null && availableNow == 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "暂时没有到期题目，或今天的新题额度已经用完。可以明天再来，也可以在设置里调高每日新题上限。",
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

            item(key = "questions-header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "题目",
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
                items = questions,
                key = { _, question -> question.id }
            ) { index, question ->
                QuestionRow(
                    index = index,
                    question = question,
                    progress = state.progress[question.id],
                    memoryCue = state.memoryNotes[question.id]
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
    memoryCue: String?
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
                Text(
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
                    Text(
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
            }
        }
    }
}
