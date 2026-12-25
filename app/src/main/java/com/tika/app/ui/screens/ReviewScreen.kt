package com.tika.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.MutableTransitionState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tika.app.engine.Grade
import com.tika.app.engine.QuestionGrader
import com.tika.app.engine.Scheduler
import com.tika.app.engine.StudyScheduler
import com.tika.app.model.settingsFor
import com.tika.app.model.CardProgress
import com.tika.app.model.Question
import com.tika.app.model.QuestionType
import com.tika.app.model.optionLetter
import com.tika.app.ui.AppUiState
import com.tika.app.ui.ReviewSession
import com.tika.app.ui.components.TikaCard
import com.tika.app.ui.components.TikaHaptics
import com.tika.app.ui.components.TikaIcons
import com.tika.app.ui.components.TypePill
import com.tika.app.ui.components.EmphasisText
import kotlinx.coroutines.delay

@Composable
fun ReviewScreen(
    state: AppUiState,
    onPause: () -> Unit,
    onGrade: (String, Grade, Boolean?) -> Unit,
    onAskAi: (Question, Set<Int>, String, Boolean?) -> Unit,
    onAskAiMemory: (Question, Set<Int>, String, Boolean?) -> Unit,
    onUndoLastGrade: () -> Unit,
    onExit: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val session = state.session
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
    ) {
        when {
            session == null -> {
                MissingQuestionState(
                    title = "没有进行中的复习",
                    actionLabel = "返回",
                    onAction = onExit
                )
            }

            session.finished -> {
                CompletionContent(
                    session = session,
                    onExit = onExit,
                    onRestart = onRestart
                )
            }

            else -> {
                val question = state.questions.firstOrNull { it.id == session.currentId }
                if (question == null) {
                    MissingQuestionState(
                        title = "这道题已经不在题库里了",
                        actionLabel = "结束本轮",
                        onAction = onExit
                    )
                } else {
                    key(session.groupIndex, session.position, question.id) {
                        QuestionStage(
                            state = state,
                            session = session,
                            question = question,
                            onPause = onPause,
                            onGrade = onGrade,
                            onAskAi = onAskAi,
                            onAskAiMemory = onAskAiMemory,
                            onUndoLastGrade = onUndoLastGrade
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuestionStage(
    state: AppUiState,
    session: ReviewSession,
    question: Question,
    onPause: () -> Unit,
    onGrade: (String, Grade, Boolean?) -> Unit,
    onAskAi: (Question, Set<Int>, String, Boolean?) -> Unit,
    onAskAiMemory: (Question, Set<Int>, String, Boolean?) -> Unit,
    onUndoLastGrade: () -> Unit
) {
    val type = question.type
    val deckSettings = state.deckSettings.settingsFor(question.deck)
    val options = question.displayOptions()
    val correctSet = remember(question.id) { question.correct.toSet() }
    var selected by remember { mutableStateOf(emptySet<Int>()) }
    var input by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf(false) }
    var answerCorrect by remember { mutableStateOf<Boolean?>(null) }
    var gradeLocked by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current
    val view = LocalView.current

    val canSubmit = when (type) {
        QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.TRUE_FALSE -> selected.isNotEmpty()
        QuestionType.FILL -> input.isNotBlank()
        QuestionType.FLASHCARD -> true
    }
    val submit: () -> Unit = {
        if (!revealed && canSubmit) {
            answerCorrect = QuestionGrader.check(question, selected, input)
            revealed = true
            focusManager.clearFocus()
            // 翻面轻 tick；客观题揭晓再叠加对/错的确认与否决反馈。
            TikaHaptics.reveal(view)
            when (answerCorrect) {
                true -> TikaHaptics.confirm(view)
                false -> TikaHaptics.reject(view)
                null -> Unit
            }
        }
    }

    val toggleOption: (Int) -> Unit = { index ->
        if (!revealed) {
            selected = when (type) {
                QuestionType.SINGLE, QuestionType.TRUE_FALSE -> setOf(index)
                QuestionType.MULTIPLE -> if (index in selected) selected - index else selected + index
                else -> selected
            }
        }
    }

    val gradeAction: (Grade) -> Unit = { grade ->
        if (!gradeLocked) {
            gradeLocked = true
            focusManager.clearFocus()
            TikaHaptics.confirm(view)
            onGrade(question.id, grade, answerCorrect)
        }
    }

    LaunchedEffect(revealed) {
        if (revealed) {
            delay(80)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPause) {
                Icon(TikaIcons.Pause, contentDescription = "暂停复习")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (session.tag != null) {
                        "${question.deck} · #${session.tag}"
                    } else {
                        question.deck
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "第 ${session.groupNumber}/${session.groupCount} 组 · " +
                        "本组 ${session.groupPosition}/${session.groupSize} 张",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "剩余 ${session.remaining} 张",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val progressFraction = if (session.groupSize > 0) {
            session.position.toFloat() / session.groupSize
        } else {
            0f
        }
        val animatedProgress by animateFloatAsState(
            targetValue = progressFraction,
            animationSpec = tween(200),
            label = "reviewProgress"
        )
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 2.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(top = 18.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypePill(type)
                if (question.tags.isNotEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = question.tags.joinToString("  ") { "#$it" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Text(
                text = question.stem,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )

            if (type.isChoice) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    options.forEachIndexed { index, text ->
                        OptionCard(
                            index = index,
                            text = text,
                            selected = index in selected,
                            correct = index in correctSet,
                            revealed = revealed,
                            onClick = { toggleOption(index) }
                        )
                    }
                }
            }

            if (type == QuestionType.FILL) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (!revealed) input = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !revealed,
                    label = { Text("你的答案") },
                    placeholder = { Text("输入答案…") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
            }

            if (revealed) {
                FeedbackBlock(
                    question = question,
                    selected = selected,
                    input = input,
                    answerCorrect = answerCorrect,
                    memoryCue = state.memoryNotes[question.id],
                    onAskAi = onAskAi,
                    onAskAiMemory = onAskAiMemory
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 12.dp,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 14.dp, bottom = 12.dp)
            ) {
                AnimatedContent(
                    targetState = revealed,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(90))
                    },
                    label = "reviewBottomBar"
                ) { revealedNow ->
                    if (!revealedNow) {
                        Text(
                            text = when (type) {
                                QuestionType.MULTIPLE -> "选择所有正确选项后提交。"
                                QuestionType.FILL -> "填写答案后提交。"
                                QuestionType.FLASHCARD -> "先在心里回忆，再翻面核对。"
                                else -> "选定答案后提交。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = submit,
                            enabled = canSubmit,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(vertical = 14.dp)
                        ) {
                            Text(
                                text = if (type == QuestionType.FLASHCARD) "显示答案" else "提交答案",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    } else {
                        val progress = state.progress[question.id]
                        val previewNow = System.currentTimeMillis()
                        val autoGrade = QuestionGrader.autoGrade(question, answerCorrect)
                        if (autoGrade != null) {
                            // 客观题已经判过分，直接按对错记录：答对「会」，答错「重来」。
                            val correct = autoGrade == Grade.GOOD
                            Text(
                                text = if (correct) {
                                    "答对了，已按「会」记录；下次复习：" +
                                        StudyScheduler.previewLabel(progress, autoGrade, previewNow, deckSettings)
                                } else {
                                    "答错了，已按「重来」记录，稍后本组末尾会再出一次。"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (correct) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.error
                                }
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = { gradeAction(autoGrade) },
                                enabled = !gradeLocked,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(vertical = 14.dp)
                            ) {
                                Text(
                                    text = "下一题",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        } else {
                            Text(
                                text = "你掌握得怎么样？",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GradeAction(
                                    grade = Grade.AGAIN,
                                    interval = StudyScheduler.previewLabel(progress, Grade.AGAIN, previewNow, deckSettings),
                                    modifier = Modifier.weight(1f),
                                    onClick = { gradeAction(Grade.AGAIN) }
                                )
                                GradeAction(
                                    grade = Grade.HARD,
                                    interval = StudyScheduler.previewLabel(progress, Grade.HARD, previewNow, deckSettings),
                                    modifier = Modifier.weight(1f),
                                    onClick = { gradeAction(Grade.HARD) }
                                )
                                GradeAction(
                                    grade = Grade.GOOD,
                                    interval = StudyScheduler.previewLabel(progress, Grade.GOOD, previewNow, deckSettings),
                                    modifier = Modifier.weight(1f),
                                    onClick = { gradeAction(Grade.GOOD) }
                                )
                                GradeAction(
                                    grade = Grade.EASY,
                                    interval = StudyScheduler.previewLabel(progress, Grade.EASY, previewNow, deckSettings),
                                    modifier = Modifier.weight(1f),
                                    onClick = { gradeAction(Grade.EASY) }
                                )
                            }
                        }
                    }
                }
                if (state.canUndoGrade) {
                    TextButton(
                        onClick = onUndoLastGrade,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(
                            text = "撤销上次评分",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionCard(
    index: Int,
    text: String,
    selected: Boolean,
    correct: Boolean,
    revealed: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val wrongSelected = revealed && selected && !correct
    val correctRevealed = revealed && correct
    val highlighted = selected || correctRevealed
    val backgroundTarget = when {
        wrongSelected -> scheme.errorContainer
        correctRevealed || selected -> scheme.primaryContainer
        else -> scheme.surface
    }
    val contentColorTarget = when {
        wrongSelected -> scheme.onErrorContainer
        correctRevealed || selected -> scheme.onPrimaryContainer
        else -> scheme.onSurface
    }
    val borderColorTarget = when {
        wrongSelected -> scheme.error
        highlighted -> scheme.primary
        else -> scheme.outlineVariant
    }
    val badgeColorTarget = when {
        wrongSelected -> scheme.error
        highlighted -> scheme.primary
        else -> scheme.surfaceVariant
    }
    val badgeTextColorTarget = when {
        wrongSelected -> scheme.onError
        highlighted -> scheme.onPrimary
        else -> scheme.onSurfaceVariant
    }
    // 揭晓时刻的颜色过渡：对/错状态不瞬变，给峰值时刻留出可感知的反馈窗口。
    val background by animateColorAsState(backgroundTarget, tween(180), label = "optionBackground")
    val contentColor by animateColorAsState(contentColorTarget, tween(180), label = "optionContent")
    val borderColor by animateColorAsState(borderColorTarget, tween(180), label = "optionBorder")
    val badgeColor by animateColorAsState(badgeColorTarget, tween(180), label = "optionBadge")
    val badgeTextColor by animateColorAsState(badgeTextColorTarget, tween(180), label = "optionBadgeText")

    Surface(
        onClick = onClick,
        enabled = !revealed,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = background,
        contentColor = contentColor,
        border = BorderStroke(if (highlighted) 1.5.dp else 1.dp, borderColor),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(badgeColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = optionLetter(index),
                    style = MaterialTheme.typography.labelLarge,
                    color = badgeTextColor
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            if (revealed && (correct || wrongSelected)) {
                Spacer(Modifier.width(8.dp))
                val markAppeared = remember { MutableTransitionState(false).apply { targetState = true } }
                AnimatedVisibility(
                    visibleState = markAppeared,
                    enter = scaleIn(
                        initialScale = 0.6f,
                        animationSpec = tween(180, easing = LinearOutSlowInEasing)
                    ) + fadeIn(tween(180))
                ) {
                    if (correct) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "正确答案",
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "你的选择错误",
                            tint = scheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedbackBlock(
    question: Question,
    selected: Set<Int>,
    input: String,
    answerCorrect: Boolean?,
    memoryCue: String?,
    onAskAi: (Question, Set<Int>, String, Boolean?) -> Unit,
    onAskAiMemory: (Question, Set<Int>, String, Boolean?) -> Unit
) {
    // 判定结果入场：淡入 + 轻微上移，与翻面触觉同步构成峰值时刻。
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(220))
    }
    if (question.type.isObjective) {
        val isCorrect = answerCorrect == true
        val background = if (isCorrect) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.errorContainer
        }
        val contentColor = if (isCorrect) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onErrorContainer
        }
        Surface(
            modifier = Modifier.graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 24f
            },
            shape = RoundedCornerShape(18.dp),
            color = background,
            contentColor = contentColor
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isCorrect) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isCorrect) "回答正确" else "回答错误",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text(
                    text = "正确答案：${QuestionGrader.correctAnswerText(question)}",
                    style = MaterialTheme.typography.bodyLarge
                )
                if (question.type == QuestionType.FILL) {
                    Text(
                        text = "你的答案：${input.trim().ifEmpty { "未作答" }}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.82f)
                    )
                }
            }
        }
    } else {
        Surface(
            modifier = Modifier.graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 24f
            },
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "卡片背面",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                )
                EmphasisText(
                    text = question.answerText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }

    if (question.explanation.isNotBlank()) {
        TikaCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "解析",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            EmphasisText(
                text = question.explanation,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }

    if (!memoryCue.isNullOrBlank()) {
        TikaCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "记忆提示",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = memoryCue,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = { onAskAi(question, selected, input, answerCorrect) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(vertical = 12.dp)
        ) {
            Icon(TikaIcons.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("问 AI 这道题")
        }
        FilledTonalButton(
            onClick = { onAskAiMemory(question, selected, input, answerCorrect) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(vertical = 12.dp)
        ) {
            Text("用记忆法记住")
        }
    }
}

@Composable
private fun GradeAction(
    grade: Grade,
    interval: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val container: Color
    val content: Color
    when (grade) {
        Grade.AGAIN -> {
            container = scheme.errorContainer
            content = scheme.onErrorContainer
        }

        Grade.HARD -> {
            container = scheme.secondaryContainer
            content = scheme.onSecondaryContainer
        }

        Grade.GOOD -> {
            container = scheme.primary
            content = scheme.onPrimary
        }

        Grade.EASY -> {
            container = scheme.tertiaryContainer
            content = scheme.onTertiaryContainer
        }
    }
    Button(
        onClick = onClick,
        modifier = modifier.height(58.dp),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content
        )
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = grade.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = interval,
                style = MaterialTheme.typography.labelSmall,
                color = LocalContentColor.current.copy(alpha = 0.82f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompletionContent(
    session: ReviewSession,
    onExit: () -> Unit,
    onRestart: () -> Unit
) {
    val accuracy = if (session.objectiveAnswered > 0) {
        session.objectiveCorrect * 100 / session.objectiveAnswered
    } else {
        null
    }
    // 完成页图标弹性缩放入场：奖励时刻要有份量感（Peak-End）。
    val trophyScale = remember { Animatable(0.7f) }
    LaunchedEffect(Unit) {
        trophyScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        )
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .graphicsLayer {
                    scaleX = trophyScale.value
                    scaleY = trophyScale.value
                }
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(46.dp)
            )
        }
        Spacer(Modifier.height(22.dp))
        Text(
            text = "本轮复习完成",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "本轮共完成 ${session.graded} 次作答 · 共 ${session.groupCount} 组",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (accuracy != null) {
            Spacer(Modifier.height(22.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    CompletionStat(
                        label = "答对",
                        value = "${session.objectiveCorrect} / ${session.objectiveAnswered}"
                    )
                    CompletionStat(
                        label = "客观题正确率",
                        value = "$accuracy%"
                    )
                }
            }
        }
        Spacer(Modifier.height(30.dp))
        Button(
            onClick = onExit,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(vertical = 14.dp)
        ) {
            Text("完成", style = MaterialTheme.typography.titleMedium)
        }
        TextButton(onClick = onRestart) {
            Text("再复习一轮")
        }
    }
}

@Composable
private fun CompletionStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
private fun MissingQuestionState(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAction) {
            Text(actionLabel)
        }
    }
}
