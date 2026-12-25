package com.tika.app.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tika.app.ai.AiProvider
import com.tika.app.ai.AiProviders
import com.tika.app.ai.AiSearch
import com.tika.app.model.AiSettings
import com.tika.app.model.ReminderSettings
import com.tika.app.model.formatReminderTime
import com.tika.app.reminder.ReminderNotifier
import com.tika.app.ui.AiTestState
import com.tika.app.ui.AppUiState
import com.tika.app.ui.components.ScreenHeader
import com.tika.app.ui.components.SectionHeader
import com.tika.app.ui.components.TikaCard
import com.tika.app.ui.components.showReminderTimePicker

@Composable
fun SettingsScreen(
    state: AppUiState,
    onPickFiles: () -> Unit,
    onLoadSample: () -> Unit,
    onClearAllData: () -> Unit,
    onSaveSettings: (AiSettings, Boolean) -> Unit,
    onSaveReminder: (ReminderSettings) -> Unit,
    onResyncReminders: () -> Unit,
    onClearAiTest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initialProvider = remember {
        if (state.settings.baseUrl.isBlank()) {
            AiProviders.presets.first()
        } else {
            AiProviders.forBaseUrl(state.settings.baseUrl) ?: AiProviders.custom
        }
    }
    var providerId by remember { mutableStateOf(initialProvider.id) }
    var baseUrl by remember {
        mutableStateOf(
            if (state.settings.baseUrl.isBlank() && !initialProvider.isCustom) {
                initialProvider.baseUrl
            } else {
                state.settings.baseUrl
            }
        )
    }
    var apiKey by remember { mutableStateOf(state.settings.apiKey) }
    var model by remember {
        mutableStateOf(
            if (state.settings.model.isBlank() && !initialProvider.isCustom) {
                initialProvider.defaultModel
            } else {
                state.settings.model
            }
        )
    }
    var customModel by remember {
        mutableStateOf(
            !initialProvider.isCustom &&
                state.settings.model.isNotBlank() &&
                state.settings.model !in initialProvider.models
        )
    }
    val provider = AiProviders.byId(providerId)
    var showKey by remember { mutableStateOf(false) }
    var showBochaKey by remember { mutableStateOf(false) }
    var webSearchEnabled by remember { mutableStateOf(state.settings.webSearchEnabled) }
    var bochaKey by remember { mutableStateOf(state.settings.bochaApiKey) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val searchCapability = AiSearch.capability(baseUrl.trim(), bochaKey)

    val context = LocalContext.current
    var notificationsAllowed by remember { mutableStateOf(notificationsEnabled(context)) }
    var exactAlarmAllowed by remember { mutableStateOf(canScheduleExactAlarms(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsAllowed = notificationsEnabled(context)
        if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            openNotificationSettings(context)
        }
        onResyncReminders()
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed = notificationsEnabled(context)
                exactAlarmAllowed = canScheduleExactAlarms(context)
                onResyncReminders()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings(context)
        }
    }

    fun saveAiDraft(test: Boolean) {
        onSaveSettings(
            state.settings.copy(
                baseUrl = baseUrl.trim(),
                apiKey = apiKey.trim(),
                model = model.trim(),
                webSearchEnabled = webSearchEnabled,
                bochaApiKey = bochaKey.trim()
            ),
            test
        )
    }

    fun selectProvider(next: AiProvider) {
        if (next.id == providerId) return
        providerId = next.id
        customModel = false
        // 不同服务商的 Key 互不通用，切换时清空，避免一个服务商的 Key 被发到另一个服务商。
        apiKey = ""
        showKey = false
        onClearAiTest()
        if (next.isCustom) {
            baseUrl = ""
            model = ""
        } else {
            baseUrl = next.baseUrl
            model = next.defaultModel
        }
    }

    fun selectModel(nextModel: String) {
        model = nextModel
        customModel = false
        onClearAiTest()
    }

    fun switchToCustomModel() {
        customModel = true
        onClearAiTest()
    }

    fun switchToPresetModel() {
        if (provider.isCustom) return
        customModel = false
        if (model !in provider.models) {
            model = provider.defaultModel
        }
        onClearAiTest()
    }

    val hasData = state.questions.isNotEmpty() || state.chat.isNotEmpty() ||
        state.progress.isNotEmpty() || state.dailyStats.isNotEmpty() || state.deckSettings.isNotEmpty()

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
                ProviderDropdown(
                    selected = provider,
                    onSelect = { selectProvider(it) }
                )
                if (provider.isCustom) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = {
                            baseUrl = it
                            onClearAiTest()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Base URL") },
                        placeholder = { Text("https://…/v1") },
                        supportingText = { Text("填写到 /v1 的地址，也可粘贴完整的 /chat/completions 地址。") },
                        shape = RoundedCornerShape(14.dp)
                    )
                } else {
                    Text(
                        text = "接口地址：${provider.baseUrl}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = provider.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    placeholder = { Text(if (provider.isCustom) "sk-… 或留空" else "粘贴 API Key") },
                    supportingText = {
                        Text(
                            if (provider.isCustom) {
                                "仅保存在本机应用私有配置中，不加密；请使用权限受限的 Key。"
                            } else {
                                "只需粘贴该服务商的 API Key；地址和模型已自动配置。Key 仅保存在本机，不加密。"
                            }
                        )
                    },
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
                if (provider.isCustom) {
                    OutlinedTextField(
                        value = model,
                        onValueChange = {
                            model = it
                            onClearAiTest()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("模型") },
                        placeholder = { Text("例如 deepseek-chat 或 qwen-plus") },
                        shape = RoundedCornerShape(14.dp)
                    )
                } else if (customModel) {
                    OutlinedTextField(
                        value = model,
                        onValueChange = {
                            model = it
                            onClearAiTest()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("模型 ID") },
                        placeholder = { Text(provider.defaultModel) },
                        supportingText = { Text("当前模型不在预设列表中，可直接修改。") },
                        shape = RoundedCornerShape(14.dp)
                    )
                    TextButton(onClick = { switchToPresetModel() }) {
                        Text("从预设模型中选择")
                    }
                } else {
                    ModelDropdown(
                        selected = model,
                        models = provider.models,
                        onSelect = { selectModel(it) },
                        onCustom = { switchToCustomModel() }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "联网搜索",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "优先使用模型服务商自带的搜索；原生不可用时自动使用免 Key 网页搜索（必应 / DuckDuckGo / 维基百科）。配置博查 Key 后优先用博查。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = webSearchEnabled,
                        onCheckedChange = { webSearchEnabled = it }
                    )
                }
                Text(
                    text = "当前搜索方式：${searchCapability.label}。${searchCapability.hint}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (webSearchEnabled && !searchCapability.available) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                OutlinedTextField(
                    value = bochaKey,
                    onValueChange = { bochaKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("博查搜索 API Key（可选）") },
                    placeholder = { Text("sk-…，可选") },
                    supportingText = {
                        Text("配置后原生搜索不可用时优先用博查；未配置或博查失败时自动使用免 Key 网页搜索。Key 保存在本机，不加密。")
                    },
                    visualTransformation = if (showBochaKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        TextButton(
                            onClick = { showBochaKey = !showBochaKey },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(if (showBochaKey) "隐藏" else "显示")
                        }
                    },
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

        SectionHeader(title = "学习提醒")
        TikaCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "开启学习提醒",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "到点发通知提醒复习；不打开 App 也会提醒，不需要常驻后台服务。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.reminder.enabled,
                        onCheckedChange = { enabled ->
                            onSaveReminder(state.reminder.copy(enabled = enabled))
                            if (enabled && !notificationsAllowed) requestNotifications()
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "默认提醒时间",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "每个牌组可在「牌组详情 → 本牌组学习设置」里单独设置；未设置时跟随这里。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = {
                            showReminderTimePicker(context, state.reminder.minutesOfDay) { minutes ->
                                onSaveReminder(
                                    state.reminder.copy(
                                        hour = minutes / 60,
                                        minute = minutes % 60
                                    )
                                )
                            }
                        }
                    ) {
                        Text(formatReminderTime(state.reminder.minutesOfDay))
                    }
                }
                Text(
                    text = "只提醒当时有到期复习或新题的牌组；没有可学的卡片就不打扰。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!notificationsAllowed) {
                    Text(
                        text = "通知权限未开启，到点提醒不会显示。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(onClick = { requestNotifications() }) {
                        Text("开启通知权限")
                    }
                }
                if (state.reminder.enabled && !exactAlarmAllowed) {
                    Text(
                        text = "未允许精确闹钟：系统可能晚几分钟才提醒。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { openExactAlarmSettings(context) }) {
                        Text("允许精确提醒")
                    }
                }
                OutlinedButton(
                    onClick = { ReminderNotifier.showTest(context) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Text("发送测试通知")
                }
                Text(
                    text = "部分手机（小米 / 华为等）还需允许自启动或关闭省电限制，提醒才稳定。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                    ) {
                        Text(if (state.importing) "导入中…" else "导入文件")
                    }
                    OutlinedButton(
                        onClick = onLoadSample,
                        enabled = !state.importing,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                    ) {
                        Text("载入示例")
                    }
                }
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    enabled = hasData,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f))
                ) {
                    Text("清空学习数据")
                }
                Text(
                    text = "清空会删除本地题库、复习进度、复习日志、每日统计、牌组学习设置和 AI 聊天记录，但保留 AI 接口配置。",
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
                            .clip(RoundedCornerShape(14.dp))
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
                            text = "版本 1.0.3",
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
                    text = "AI 与搜索请求直接从手机发出，不经过任何中间服务器；开启联网搜索时，问题会发送给当前模型服务商的原生搜索，或发送给博查搜索 API，或发送给免 Key 的必应 / DuckDuckGo / 维基百科，搜索结果会随对话发送给模型。API Key 保存在应用私有的 SharedPreferences 中，未额外加密。",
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
                    text = "本地题库、复习进度、复习日志、每日统计、牌组学习设置和 AI 聊天记录都会被删除，AI 接口配置会保留。此操作无法恢复。",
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderDropdown(
    selected: AiProvider,
    onSelect: (AiProvider) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected.name,
            onValueChange = {},
            readOnly = true,
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            label = { Text("服务商") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = RoundedCornerShape(14.dp)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            AiProviders.all.forEach { provider ->
                DropdownMenuItem(
                    text = { Text(provider.name) },
                    onClick = {
                        expanded = false
                        onSelect(provider)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelDropdown(
    selected: String,
    models: List<String>,
    onSelect: (String) -> Unit,
    onCustom: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            label = { Text("模型") },
            placeholder = { Text("选择模型") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = RoundedCornerShape(14.dp)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            models.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
            DropdownMenuItem(
                text = { Text("自定义模型 ID…") },
                onClick = {
                    expanded = false
                    onCustom()
                }
            )
        }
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

private fun notificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun canScheduleExactAlarms(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val manager = context.getSystemService(AlarmManager::class.java) ?: return true
    return manager.canScheduleExactAlarms()
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(intent) }
}

private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val intent = Intent(
        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
        Uri.parse("package:${context.packageName}")
    )
    runCatching { context.startActivity(intent) }
}
