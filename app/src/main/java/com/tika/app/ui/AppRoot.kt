package com.tika.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tika.app.ui.components.TikaIcons
import com.tika.app.ui.screens.AiScreen
import com.tika.app.ui.screens.DeckDetailScreen
import com.tika.app.ui.screens.DecksScreen
import com.tika.app.ui.screens.ReviewScreen
import com.tika.app.ui.screens.SettingsScreen
import com.tika.app.ui.screens.TodayScreen
import com.tika.app.ui.theme.TikaTheme

@Composable
fun AppRoot(
    externalImportUris: List<Uri> = emptyList(),
    onExternalImportConsumed: () -> Unit = {},
    viewModel: AppViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val reviewVisible = state.showReview && state.session != null
    val bottomBarVisible = !reviewVisible && state.openDeck == null && !imeVisible

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importUris(uris)
    }
    val pickFiles: () -> Unit = {
        filePicker.launch(
            arrayOf(
                "application/json",
                "text/csv",
                "text/comma-separated-values",
                "text/plain",
                "application/octet-stream",
                "*/*"
            )
        )
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message, withDismissAction = true)
        viewModel.clearMessage()
    }

    // 等题库加载完成且没有正在进行的导入，再处理从微信 / 文件管理器传入的文件。
    LaunchedEffect(state.loading, state.importing, externalImportUris) {
        if (!state.loading && !state.importing && externalImportUris.isNotEmpty()) {
            viewModel.importUris(externalImportUris)
            onExternalImportConsumed()
        }
    }

    BackHandler(
        enabled = reviewVisible || state.openDeck != null || state.tab != Tab.TODAY
    ) {
        when {
            reviewVisible -> {
                val session = state.session
                if (session?.finished == true) viewModel.exitReview() else viewModel.pauseReview()
            }

            state.openDeck != null -> viewModel.closeDeck()
            state.tab != Tab.TODAY -> viewModel.selectTab(Tab.TODAY)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when {
            state.loading -> LoadingScreen()

            reviewVisible -> {
                ReviewScreen(
                    state = state,
                    onPause = viewModel::pauseReview,
                    onGrade = { questionId, grade, correct ->
                        viewModel.gradeCurrent(questionId, grade, correct)
                    },
                    onAskAi = { question, selected, input, correct ->
                        viewModel.askAiAbout(question, selected, input, correct)
                    },
                    onAskAiMemory = { question, selected, input, correct ->
                        viewModel.askAiAboutMemory(question, selected, input, correct)
                    },
                    onUndoLastGrade = viewModel::undoLastGrade,
                    onExit = viewModel::exitReview,
                    onRestart = viewModel::restartReview
                )
            }

            else -> {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        if (bottomBarVisible) {
                            TikaBottomBar(state = state, onSelectTab = viewModel::selectTab)
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        val deckName = state.openDeck
                        if (state.tab == Tab.DECKS && deckName != null) {
                            DeckDetailScreen(
                                state = state,
                                deckName = deckName,
                                onBack = viewModel::closeDeck,
                                onStartReview = { deck, tag -> viewModel.startReview(deck, tag) },
                                onResumeReview = { viewModel.resumeReview(deckName) },
                                onEndReview = { viewModel.discardReview(deckName) },
                                onResetProgress = viewModel::resetDeckProgress,
                                onDeleteDeck = viewModel::deleteDeck,
                                onUpdateDeckSettings = viewModel::updateDeckSettings,
                                onUpdateQuestionTags = viewModel::updateQuestionTags,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            when (state.tab) {
                                Tab.TODAY -> TodayScreen(
                                    state = state,
                                    onPickFiles = pickFiles,
                                    onLoadSample = viewModel::importSample,
                                    onStartReview = { viewModel.startReview(null) },
                                    onResumeReview = { viewModel.resumeReview(null) },
                                    onEndReview = { viewModel.discardReview(null) },
                                    onOpenDeck = viewModel::openDeck,
                                    onSeeAllDecks = { viewModel.selectTab(Tab.DECKS) },
                                    modifier = Modifier.fillMaxSize()
                                )

                                Tab.DECKS -> DecksScreen(
                                    state = state,
                                    onPickFiles = pickFiles,
                                    onLoadSample = viewModel::importSample,
                                    onOpenDeck = viewModel::openDeck,
                                    onResumeReview = { viewModel.resumeReview(null) },
                                    onEndReview = { viewModel.discardReview(null) },
                                    modifier = Modifier.fillMaxSize()
                                )

                                Tab.AI -> AiScreen(
                                    state = state,
                                    onSend = viewModel::sendAiMessage,
                                    onClearChat = viewModel::clearChat,
                                    onDismissContext = viewModel::dismissAiContext,
                                    onApplyCardAction = viewModel::applyAiAction,
                                    onOpenSettings = { viewModel.selectTab(Tab.SETTINGS) },
                                    onResumeReview = { viewModel.resumeReview(null) },
                                    onEndReview = { viewModel.discardReview(null) },
                                    modifier = Modifier.fillMaxSize()
                                )

                                Tab.SETTINGS -> SettingsScreen(
                                    state = state,
                                    onPickFiles = pickFiles,
                                    onLoadSample = viewModel::importSample,
                                    onClearAllData = viewModel::clearAllData,
                                    onSaveSettings = { settings, test -> viewModel.saveSettings(settings, test) },
                                    onSaveReminder = viewModel::saveReminderSettings,
                                    onResyncReminders = viewModel::resyncReminders,
                                    onClearAiTest = viewModel::clearAiTest,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }

        val snackbarModifier = if (!reviewVisible && bottomBarVisible) {
            Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = 96.dp)
        } else {
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        }
        SnackbarHost(hostState = snackbarHostState, modifier = snackbarModifier)

        if (state.importing) {
            ImportingIndicator(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 8.dp)
            )
        }
    }

    state.importSummary?.let { summary ->
        ImportSummaryDialog(summary = summary, onDismiss = viewModel::dismissImportSummary)
    }
}

@Composable
private fun TikaBottomBar(state: AppUiState, onSelectTab: (Tab) -> Unit) {
    val colors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        NavigationBarItem(
            selected = state.tab == Tab.TODAY,
            onClick = { onSelectTab(Tab.TODAY) },
            colors = colors,
            icon = {
                val due = state.today.available
                if (due > 0) {
                    BadgedBox(
                        badge = {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ) {
                                Text(if (due > 99) "99+" else due.toString())
                            }
                        }
                    ) {
                        Icon(Icons.Default.Home, contentDescription = null)
                    }
                } else {
                    Icon(Icons.Default.Home, contentDescription = null)
                }
            },
            label = { Text("学习") }
        )
        NavigationBarItem(
            selected = state.tab == Tab.DECKS,
            onClick = { onSelectTab(Tab.DECKS) },
            colors = colors,
            icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
            label = { Text("题库") }
        )
        NavigationBarItem(
            selected = state.tab == Tab.AI,
            onClick = { onSelectTab(Tab.AI) },
            colors = colors,
            icon = { Icon(TikaIcons.Chat, contentDescription = null) },
            label = { Text("AI") }
        )
        NavigationBarItem(
            selected = state.tab == Tab.SETTINGS,
            onClick = { onSelectTab(Tab.SETTINGS) },
            colors = colors,
            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
            label = { Text("设置") }
        )
    }
}

@Composable
private fun LoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ImportingIndicator(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = MaterialTheme.colorScheme.inverseOnSurface,
                strokeWidth = 2.dp
            )
            Spacer(Modifier.width(10.dp))
            Text("正在导入题库…", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun ImportSummaryDialog(summary: ImportSummary, onDismiss: () -> Unit) {
    val imported = summary.added + summary.updated
    val title = when {
        imported > 0 && summary.errors.isEmpty() -> "导入完成"
        imported > 0 -> "部分导入完成"
        summary.errors.isEmpty() && summary.files > 0 -> "没有新的题目"
        else -> "导入未完成"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "共处理 ${summary.files} 个文件",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryStat("新增", summary.added, Modifier.weight(1f))
                    SummaryStat("更新", summary.updated, Modifier.weight(1f))
                    SummaryStat("跳过", summary.skipped, Modifier.weight(1f))
                }
                if (summary.errors.isNotEmpty()) {
                    Text("提示", style = MaterialTheme.typography.titleSmall)
                    Column(
                        modifier = Modifier
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        summary.errors.forEach { error ->
                            Text(
                                text = "· $error",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("知道了")
            }
        }
    )
}

@Composable
private fun SummaryStat(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(text = label, style = MaterialTheme.typography.labelSmall)
        }
    }
}
