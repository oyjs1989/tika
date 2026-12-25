package com.tika.app.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tika.app.ai.AiSearch
import com.tika.app.ai.OpenAiClient
import com.tika.app.model.CardAction
import com.tika.app.model.CardActionType
import com.tika.app.model.ChatMessage
import com.tika.app.model.ChatRole
import com.tika.app.model.ChatSearchBackend
import com.tika.app.model.ChatSource
import com.tika.app.model.optionLetter
import com.tika.app.ui.AppUiState
import com.tika.app.ui.components.ResumeReviewBanner
import com.tika.app.ui.components.ScreenHeader
import com.tika.app.ui.components.TikaIcons

@Composable
fun AiScreen(
    state: AppUiState,
    onSend: (String) -> Unit,
    onClearChat: () -> Unit,
    onDismissContext: () -> Unit,
    onApplyCardAction: (String, String) -> Unit,
    onOpenSettings: () -> Unit,
    onResumeReview: () -> Unit,
    onEndReview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val configured = OpenAiClient.validate(state.settings) == null
    val searchCapability = AiSearch.capability(state.settings)
    val searchStatus = when {
        !state.settings.webSearchEnabled -> "联网搜索已关闭"
        searchCapability.available -> searchCapability.label
        else -> "联网搜索未生效"
    }
    val pausedSession = state.pausedSessionFor(null)
    var input by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val itemCount = state.chat.size + if (state.aiLoading) 1 else 0
    val lastId = state.chat.lastOrNull()?.id

    val send: () -> Unit = {
        val text = input.trim()
        if (configured && text.isNotEmpty() && !state.aiLoading) {
            input = ""
            onSend(text)
        }
    }

    LaunchedEffect(itemCount, lastId) {
        if (itemCount > 0) {
            listState.animateScrollToItem(itemCount - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 10.dp)
        ) {
            ScreenHeader(
                title = "AI 助教",
                subtitle = if (configured) {
                    "模型：${state.settings.model.trim()} · $searchStatus"
                } else {
                    "尚未配置接口，先到设置里连接模型"
                },
                trailing = {
                    if (state.chat.isNotEmpty() || state.aiLoading) {
                        TextButton(onClick = { showClearConfirm = true }) {
                            Text("清空")
                        }
                    }
                }
            )
        }

        if (configured && state.settings.webSearchEnabled && !searchCapability.available) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                Text(
                    text = "联网搜索未生效：${searchCapability.hint}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        state.webSearchIssue?.let { issue ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            ) {
                Text(
                    text = issue,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        if (pausedSession != null) {
            ResumeReviewBanner(
                session = pausedSession,
                onResume = onResumeReview,
                onEnd = onEndReview,
                modifier = Modifier.padding(horizontal = 16.dp).padding(top = 10.dp)
            )
        }

        state.aiContext?.let { context ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "正在围绕这道题",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = context.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismissContext) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "移除题目上下文",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        when {
            state.chat.isEmpty() && !configured -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    SetupState(onOpenSettings = onOpenSettings)
                }
            }

            state.chat.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyChatState(
                        suggestions = suggestionsFor(state.aiContext != null),
                        enabled = !state.aiLoading,
                        onSend = onSend
                    )
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.chat, key = { it.id }) { message ->
                        ChatBubble(
                            message = message,
                            onApplyAction = { actionId -> onApplyCardAction(message.id, actionId) }
                        )
                    }
                    if (state.aiLoading) {
                        item(key = "typing") {
                            TypingBubble(searching = state.aiSearching)
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 8.dp,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    enabled = configured,
                    placeholder = {
                        Text(if (configured) "问点什么…" else "请先在设置中配置 AI 接口")
                    },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() })
                )
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = send,
                    enabled = configured && input.isNotBlank() && !state.aiLoading,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送")
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空当前对话？", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    text = "当前这组 AI 对话会从本机删除，其他题目的对话会保留；当前题目上下文会保留，之后仍可继续追问。",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearChat()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("清空")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }
}

private fun suggestionsFor(hasContext: Boolean): List<String> = if (hasContext) {
    listOf(
        "请详细解释这道题",
        "这题最容易错在哪里？",
        "用记忆法帮我记住这题",
        "再出一道选择题"
    )
} else {
    listOf(
        "帮我安排一个 7 天刷题计划",
        "用记忆宫殿帮我记东西",
        "怎么判断自己真的掌握了？"
    )
}

@Composable
private fun SetupState(onOpenSettings: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TikaIcons.Chat,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "先连接你的 AI",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "支持任意 OpenAI 兼容接口，例如 DeepSeek、通义、Ollama 或自建服务。\n填写 Base URL 和模型名称，API Key 按服务要求填写。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
        ) {
            Text("去设置")
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "对话内容会发送到你配置的接口。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyChatState(
    suggestions: List<String>,
    enabled: Boolean,
    onSend: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TikaIcons.Chat,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "有问题，随时问",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "概念、题目或复习计划都可以丢过来。也可以回到复习，点「问 AI 这道题」或「用记忆法记住」带上题目上下文。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            suggestions.forEach { suggestion ->
                Surface(
                    onClick = { onSend(suggestion) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = suggestion,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "对话会保存在本机。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessage,
    onApplyAction: (String) -> Unit = {}
) {
    val isUser = message.role == ChatRole.USER
    val scheme = MaterialTheme.colorScheme
    val background = when {
        message.isError -> scheme.errorContainer
        isUser -> scheme.primary
        else -> scheme.surface
    }
    val contentColor = when {
        message.isError -> scheme.onErrorContainer
        isUser -> scheme.onPrimary
        else -> scheme.onSurface
    }
    val shape = if (isUser) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp)
    }
    val searchLabel = searchLabel(message)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 330.dp),
            shape = shape,
            color = background,
            contentColor = contentColor,
            border = if (isUser || message.isError) null else BorderStroke(1.dp, scheme.outlineVariant),
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                if (!isUser && !message.isError &&
                    (searchLabel.isNotEmpty() || message.sources.isNotEmpty())
                ) {
                    Spacer(Modifier.height(8.dp))
                    if (searchLabel.isNotEmpty()) {
                        Text(
                            text = searchLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary
                        )
                    }
                    if (message.sources.isNotEmpty()) {
                        if (searchLabel.isNotEmpty()) Spacer(Modifier.height(4.dp))
                        Text(
                            text = "参考来源",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                        message.sources.forEachIndexed { index, source ->
                            SourceRow(index = index + 1, source = source)
                        }
                    }
                }
                if (!isUser && !message.isError && message.cardActions.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        message.cardActions.forEach { action ->
                            CardActionProposal(
                                action = action,
                                onApply = { onApplyAction(action.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardActionProposal(
    action: CardAction,
    onApply: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = when (action.type) {
                    CardActionType.SAVE_MEMORY_CUE -> "保存记忆提示到卡片"
                    CardActionType.ADD_TAGS -> "给卡片添加标签"
                    CardActionType.CREATE_QUESTION -> "创建一道${action.questionType?.label ?: "选择"}题"
                },
                style = MaterialTheme.typography.labelLarge
            )
            if (action.questionTitle.isNotBlank()) {
                Text(
                    text = action.questionTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSecondaryContainer.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            when (action.type) {
                CardActionType.SAVE_MEMORY_CUE -> Text(
                    text = action.cue,
                    style = MaterialTheme.typography.bodySmall
                )

                CardActionType.ADD_TAGS -> Text(
                    text = action.tags.joinToString("、"),
                    style = MaterialTheme.typography.bodySmall
                )

                CardActionType.CREATE_QUESTION -> Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = action.stem,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    action.options.forEachIndexed { index, option ->
                        Text(
                            text = "${optionLetter(index)}. $option",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        text = "答案：${action.correct.joinToString("、") { optionLetter(it) }}",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary
                    )
                    if (action.explanation.isNotBlank()) {
                        Text(
                            text = "解析：${action.explanation}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSecondaryContainer.copy(alpha = 0.82f)
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (action.applied) "已应用" else "确认后才会写入本地数据",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSecondaryContainer.copy(alpha = 0.75f),
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onApply,
                    enabled = !action.applied,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = scheme.onSecondaryContainer
                    )
                ) {
                    Text(
                        if (action.applied) {
                            "已应用"
                        } else {
                            when (action.type) {
                                CardActionType.SAVE_MEMORY_CUE -> "保存到卡片"
                                CardActionType.ADD_TAGS -> "添加标签"
                                CardActionType.CREATE_QUESTION -> "加入题库"
                            }
                        }
                    )
                }
            }
        }
    }
}

private fun searchLabel(message: ChatMessage): String = when {
    message.searchBackend == ChatSearchBackend.NATIVE -> "已联网搜索（原生）"
    message.searchBackend == ChatSearchBackend.FALLBACK -> "已联网搜索（博查兜底）"
    message.searchBackend == ChatSearchBackend.KEYLESS -> "已联网搜索（免 Key 网页搜索）"
    message.usedWebSearch -> "已联网搜索"
    else -> ""
}

@Composable
private fun SourceRow(index: Int, source: ChatSource) {
    val uriHandler = LocalUriHandler.current
    val scheme = MaterialTheme.colorScheme
    val host = remember(source.url) {
        runCatching { Uri.parse(source.url).host }.getOrNull().orEmpty()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (source.url.startsWith("http://") || source.url.startsWith("https://")) {
                    runCatching { uriHandler.openUri(source.url) }
                }
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = "[$index]",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.primary,
            modifier = Modifier.width(24.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source.title.ifBlank { source.url },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (host.isNotBlank()) {
                Text(
                    text = host,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.primary
                )
            }
        }
    }
}

@Composable
private fun TypingBubble(searching: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (searching) "AI 正在联网检索…" else "AI 正在思考…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
