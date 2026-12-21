package com.tika.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tika.app.engine.DayActivity
import com.tika.app.engine.DeckSummary
import com.tika.app.ui.AppUiState
import com.tika.app.ui.components.DeckCard
import com.tika.app.ui.components.EmptyBankState
import com.tika.app.ui.components.ScreenHeader
import com.tika.app.ui.components.SectionHeader
import com.tika.app.ui.components.TikaCard
import com.tika.app.ui.theme.HeroAmber
import com.tika.app.ui.theme.HeroCream
import com.tika.app.ui.theme.HeroEnd
import com.tika.app.ui.theme.HeroStart
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun TodayScreen(
    state: AppUiState,
    onPickFiles: () -> Unit,
    onLoadSample: () -> Unit,
    onStartReview: () -> Unit,
    onResumeReview: () -> Unit,
    onEndReview: () -> Unit,
    onOpenDeck: (String) -> Unit,
    onSeeAllDecks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateText = LocalDate.now().format(
        DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)
    )
    val pausedSession = state.session?.takeIf { !it.finished }
    val isEmpty = state.questions.isEmpty()
    val available = state.today.available
    val displayCount = pausedSession?.remaining ?: available

    val primaryLabel = when {
        isEmpty -> if (state.importing) "导入中…" else "导入题库"
        pausedSession != null -> "继续复习"
        available > 0 -> "开始复习"
        else -> "今日已清空"
    }
    val primaryEnabled = when {
        isEmpty -> !state.importing
        pausedSession != null -> true
        else -> available > 0
    }
    val primaryAction: () -> Unit = when {
        isEmpty -> onPickFiles
        pausedSession != null -> onResumeReview
        else -> onStartReview
    }

    Column(
        modifier = modifier
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        ScreenHeader(
            title = "今天",
            subtitle = dateText,
            trailing = {
                Surface(
                    modifier = Modifier.size(46.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("题", style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        )

        HeroCard(
            displayCount = displayCount,
            todayReviewed = state.today.reviewedToday,
            todayCorrect = state.today.correctToday,
            streak = state.today.streak,
            paused = pausedSession != null,
            isEmpty = isEmpty,
            available = available,
            primaryLabel = primaryLabel,
            primaryEnabled = primaryEnabled,
            primaryAction = primaryAction,
            onEndReview = onEndReview
        )

        if (isEmpty) {
            EmptyBankState(
                onImport = onPickFiles,
                onSample = onLoadSample,
                enabled = !state.importing,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 12.dp)
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard("已掌握", state.today.masteredTotal.toString(), Modifier.weight(1f))
                StatCard("题库", state.today.totalQuestions.toString(), Modifier.weight(1f))
                StatCard("连续", "${state.today.streak} 天", Modifier.weight(1f))
            }

            WeeklyCard(state.weekly)

            val topDecks = state.decks.sortedWith(
                compareByDescending<DeckSummary> { it.due }
                    .thenByDescending { it.new }
                    .thenBy { it.name }
            ).take(3)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = "牌组",
                    action = {
                        TextButton(onClick = onSeeAllDecks) {
                            Text("全部 ${state.decks.size}")
                        }
                    }
                )
                topDecks.forEach { deck ->
                    DeckCard(deck = deck, onClick = { onOpenDeck(deck.name) })
                }
            }
        }
    }
}

@Composable
private fun HeroCard(
    displayCount: Int,
    todayReviewed: Int,
    todayCorrect: Int,
    streak: Int,
    paused: Boolean,
    isEmpty: Boolean,
    available: Int,
    primaryLabel: String,
    primaryEnabled: Boolean,
    primaryAction: () -> Unit,
    onEndReview: () -> Unit
) {
    val accuracy = if (todayReviewed > 0) todayCorrect * 100 / todayReviewed else null
    val subtitle = when {
        paused -> "接着上次的进度，把这一轮复习收尾。"
        isEmpty -> "导入一份本地题库，开始你的第一轮复习。"
        todayReviewed > 0 -> "今天已练 $todayReviewed 张，正确率 ${accuracy ?: "--"}%。"
        available > 0 -> "到期复习和每日新题已经排好，按节奏来。"
        else -> "今天的任务已经清空，明天记得回来。"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(HeroStart, HeroEnd)))
            .drawBehind {
                drawCircle(
                    color = HeroAmber.copy(alpha = 0.18f),
                    radius = 124.dp.toPx(),
                    center = Offset(size.width - 8.dp.toPx(), 0f),
                    style = Stroke(width = 1.6.dp.toPx())
                )
                drawCircle(
                    color = HeroAmber.copy(alpha = 0.08f),
                    radius = 78.dp.toPx(),
                    center = Offset(size.width - 8.dp.toPx(), 0f)
                )
            }
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (paused) "待继续" else "今日待复习",
                    style = MaterialTheme.typography.labelLarge,
                    color = HeroCream.copy(alpha = 0.78f),
                    modifier = Modifier.weight(1f)
                )
                if (streak > 0) {
                    Surface(
                        shape = CircleShape,
                        color = HeroCream.copy(alpha = 0.12f),
                        contentColor = HeroCream
                    ) {
                        Text(
                            text = "连续 $streak 天",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row {
                Text(
                    text = displayCount.toString(),
                    style = MaterialTheme.typography.displayLarge,
                    color = HeroCream,
                    modifier = Modifier.alignByBaseline()
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "张",
                    style = MaterialTheme.typography.titleMedium,
                    color = HeroCream.copy(alpha = 0.78f),
                    modifier = Modifier.alignByBaseline()
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = HeroCream.copy(alpha = 0.8f)
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = primaryAction,
                enabled = primaryEnabled,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = HeroCream,
                    contentColor = HeroStart,
                    disabledContainerColor = HeroCream.copy(alpha = 0.22f),
                    disabledContentColor = HeroCream.copy(alpha = 0.55f)
                )
            ) {
                Text(primaryLabel, style = MaterialTheme.typography.titleMedium)
            }
            if (paused) {
                TextButton(
                    onClick = onEndReview,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = HeroCream.copy(alpha = 0.85f)
                    )
                ) {
                    Text("结束本轮")
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    TikaCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun WeeklyCard(days: List<DayActivity>) {
    if (days.isEmpty()) return
    val maxCount = days.maxOfOrNull { it.reviews }?.coerceAtLeast(1) ?: 1
    TikaCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "近 7 天",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "共 ${days.sumOf { it.reviews }} 次复习",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            days.forEach { day ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (day.reviews > 0) day.reviews.toString() else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.height(14.dp)
                    )
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier.height(42.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val barHeight = if (day.reviews > 0) 8f + 32f * day.reviews / maxCount else 4f
                        Box(
                            modifier = Modifier
                                .width(20.dp)
                                .height(barHeight.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    when {
                                        day.reviews <= 0 -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                                        day.isToday -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    }
                                )
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (day.isToday) "今" else day.weekdayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (day.isToday) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}
