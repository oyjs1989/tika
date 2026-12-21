package com.tika.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tika.app.ui.AppUiState
import com.tika.app.ui.components.DeckCard
import com.tika.app.ui.components.EmptyBankState
import com.tika.app.ui.components.ImportButton
import com.tika.app.ui.components.ResumeReviewBanner
import com.tika.app.ui.components.ScreenHeader

@Composable
fun DecksScreen(
    state: AppUiState,
    onPickFiles: () -> Unit,
    onLoadSample: () -> Unit,
    onOpenDeck: (String) -> Unit,
    onResumeReview: () -> Unit,
    onEndReview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pausedSession = state.session?.takeIf { !it.finished }
    val subtitle = when {
        state.importing -> "正在导入题库…"
        state.questions.isEmpty() -> "从本地导入你的第一份题库"
        else -> "${state.decks.size} 个牌组 · ${state.questions.size} 道题"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp).padding(top = 10.dp)
        ) {
            ScreenHeader(
                title = "题库",
                subtitle = subtitle,
                trailing = {
                    ImportButton(
                        onClick = onPickFiles,
                        enabled = true,
                        importing = state.importing
                    )
                }
            )
        }

        if (state.questions.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(top = 28.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                EmptyBankState(
                    onImport = onPickFiles,
                    onSample = onLoadSample,
                    enabled = !state.importing,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp),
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
                items(state.decks, key = { it.name }) { deck ->
                    DeckCard(deck = deck, onClick = { onOpenDeck(deck.name) })
                }
                item(key = "hint") {
                    Text(
                        text = "每天最多安排 ${state.settings.dailyNewLimit} 张新题，可在「设置」中调整。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}
