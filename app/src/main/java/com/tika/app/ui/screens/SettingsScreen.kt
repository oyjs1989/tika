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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.tika.app.model.AiSettings
import com.tika.app.ui.AiTestState
import com.tika.app.ui.AppUiState
import com.tika.app.ui.components.ScreenHeader
import com.tika.app.ui.components.SectionHeader
import com.tika.app.ui.components.TikaCard

@Composable
fun SettingsScreen(
    state: AppUiState,
    onPickFiles: () -> Unit,
    onLoadSample: () -> Unit,
    onClearAllData: () -> Unit,
    onSaveSettings: (AiSettings, Boolean) -> Unit,
    onClearAiTest: () -> Unit,
    modifier: Modifier = Modifier
) {
    var baseUrl by remember(state.settings.baseUrl) { mutableStateOf(state.settings.baseUrl) }
    var apiKey by remember(state.settings.apiKey) { mutableStateOf(state.settings.apiKey) }
    var model by remember(state.settings.model) { mutableStateOf(state.settings.model) }
    var limitText by remember(state.settings.dailyNewLimit) {
        mutableStateOf(state.settings.dailyNewLimit.toString())
    }
    var limitError by remember(state.settings.dailyNewLimit) { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    fun saveAiDraft(test: Boolean) {
        onSaveSettings(
            AiSettings(
                baseUrl = baseUrl.trim(),
                apiKey = apiKey.trim(),
                model = model.trim(),
                dailyNewLimit = state.settings.dailyNewLimit
            ),
            test
        )
    }

    fun saveLimitDraft() {
        val limit = limitText.trim().toIntOrNull()
        if (limit == null || limit !in 0..500) {
            limitError = true
            return
        }
        limitError = false
        onSaveSettings(state.settings.copy(dailyNewLimit = limit), false)
    }

    val hasData = state.questions.isNotEmpty() || state.chat.isNotEmpty() ||
        state.progress.isNotEmpty() || state.dailyStats.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 10.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        ScreenHeader(
            title = "设置",
            subtitle = "连接 AI，管理本地题库"
        )

        SectionHeader(title = "AI 接口")
        TikaCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        onClearAiTest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Base URL") },
                    placeholder = { Text("https://api.deepseek.com/v1") },
                    supportingText = { Text("填写到 /v1 的地址，也可粘贴完整的 /chat/completions 地址。") },
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        onClearAiTest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("API Key") },
                    placeholder = { Text("sk-… 或留空") },
                    supportingText = { Text("仅保存在本机应用私有配置中，不加密；请使用权限受限的 Key。") },
                    visualTransformation = if (showKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        TextButton(
                            onClick = { showKey = !showKey },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(if (showKey) "隐藏" else "显示")
                        }
                    },
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = {
                        model = it
                        onClearAiTest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("模型") },
                    placeholder = { Text("deepseek-chat") },
                    shape = RoundedCornerShape(14.dp)
                )
                Text(
                    text = "测试连接会向模型发送一条很短的消息，可能消耗少量 Token。接口需兼容 OpenAI /chat/completions。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { saveAiDraft(true) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Text("保存并测试")
                    }
                    TextButton(onClick = { saveAiDraft(false) }) {
                        Text("仅保存")
                    }
                }
                AiTestStatus(state.aiTest)
            }
        }

        SectionHeader(title = "学习计划")
        TikaCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = limitText,
                    onValueChange = {
                        limitText = it
                        limitError = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = limitError,
                    label = { Text("每日新题上限") },
                    supportingText = {
                        Text(
                            if (limitError) "请输入 0–500 的整数" else "0 表示暂不安排新题；只影响之后开始的复习。",
                            color = if (limitError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp)
                )
                Button(
                    onClick = { saveLimitDraft() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Text("保存上限")
                }
            }
        }

        SectionHeader(title = "本地数据")
        TikaCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "本地题库共 ${state.questions.size} 道题 · ${state.decks.size} 个牌组",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "题库从手机文件中导入，只保存在本机。支持 JSON / CSV，可一次选择多个文件。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPickFiles,
                        enabled = !state.importing,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp)
                    ) {
                        Text(if (state.importing) "导入中…" else "导入文件")
                    }
                    OutlinedButton(
                        onClick = onLoadSample,
                        enabled = !state.importing,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp)
                    ) {
                        Text("载入示例")
                    }
                }
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    enabled = hasData,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 11.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f))
                ) {
                    Text("清空学习数据")
                }
                Text(
                    text = "清空会删除本地题库、复习进度、每日统计和 AI 聊天记录，但保留 AI 接口配置。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SectionHeader(title = "关于")
        TikaCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "题",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "题卡",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "版本 1.0.1",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = "题库、进度、聊天记录只保存在本机应用私有目录，卸载应用或清除应用数据后无法恢复。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "AI 请求直接从手机发出，不经过任何中间服务器；API Key 保存在应用私有的 SharedPreferences 中，未额外加密。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空所有学习数据？", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    text = "本地题库、复习进度、每日统计和 AI 聊天记录都会被删除，AI 接口配置会保留。此操作无法恢复。",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAllData()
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

@Composable
private fun AiTestStatus(test: AiTestState) {
    when {
        test.loading -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "正在连接模型…",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        test.success == true -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = test.message,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        test.success == false -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = test.message,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
