@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.vegspro.vixassistant

import android.Manifest
import com.slaviboy.sirianimation.SiriAnimation
import com.slaviboy.sirianimation.SiriAnimationState
import com.slaviboy.sirianimation.SiriAnimationStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import com.vegspro.vixassistant.core.models.ModelConfiguration
import com.vegspro.vixassistant.core.policy.AutonomyMode
import com.vegspro.vixassistant.core.policy.ActionCategory
import com.vegspro.vixassistant.core.policy.ActionPolicy
import com.vegspro.vixassistant.core.policy.ActionPermissionsStore
import com.vegspro.vixassistant.core.agent.PlannedAction
import com.vegspro.vixassistant.core.voice.VoiceInteractionSettings
import com.vegspro.vixassistant.core.voice.ElevenLabsSettings
import com.vegspro.vixassistant.core.voice.AssistantPreferencesStore
import com.vegspro.vixassistant.core.notifications.PreferredMediaAppStore
import com.vegspro.vixassistant.core.voice.ScenarioStore
import com.vegspro.vixassistant.core.voice.WakeListenerSettings
import com.vegspro.vixassistant.core.voice.WakeWordService
import com.vegspro.vixassistant.core.voice.VoiceCuePlayer
import com.vegspro.vixassistant.core.voice.TaskStore
import com.vegspro.vixassistant.core.voice.TimerStore
import kotlinx.coroutines.delay
import com.vegspro.vixassistant.core.voice.WakeModelStore
import com.vegspro.vixassistant.core.voice.WakePhraseParser
import com.vegspro.vixassistant.core.memory.MemoryLibraryStore
import audio.soniqo.speech.SttModel
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val UiBg = Color(0xFF050A13)
private val UiMuted = Color(0xFF91A6C5)

private data class UiMessage(val role: String, val text: String, val time: Long)
private data class UiConversation(val id: Long, val title: String, val updated: Long, val messages: List<UiMessage>)
private data class VoiceCueOption(
    val key: String,
    val title: String,
    val description: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantHome(
    status: String, response: String, transcript: String, agentLog: List<String>, onListen: () -> Unit, onStopListening: () -> Unit, onCommand: (String) -> Unit,
    onWakeToggle: (Boolean) -> Boolean, onConversationToggle: (Boolean) -> Unit,
    initialWakeEnabled: Boolean, initialConversationEnabled: Boolean, initialInterruptEnabled: Boolean,
    initialSoundCues: Boolean, initialSpokenResponses: Boolean, onVoiceOptionChange: (String, Boolean) -> Unit,
    modelConfiguration: ModelConfiguration?, onSaveModel: (ModelConfiguration) -> Unit,
    initialAutonomyMode: AutonomyMode, initialToolSettings: Map<String, Boolean>,
    initialCategoryOverrides: Map<ActionCategory, ActionPolicy>, initialMaxRetries: Int,
    onSaveAutonomy: (AutonomyMode, Map<String, Boolean>, Map<ActionCategory, ActionPolicy>, Int) -> Unit,
    workspaceConfigured: Boolean, onWorkspaceSelected: (Uri) -> Unit,
    onClearMemory: () -> Unit, onClearNotifications: () -> Unit,
    pendingApproval: PlannedAction?, onApprovalDecision: (Boolean) -> Unit,
    taskRunning: Boolean, onCancelTask: () -> Unit,
    initialAssistantName: String, initialProfanityEnabled: Boolean, initialContextMessages: Int, initialMemoryEnabled: Boolean,
    onAssistantSettingsChange: (String, Boolean, Int, Boolean) -> Unit,
    initialElevenLabsSettings: ElevenLabsSettings, onElevenLabsSettingsChange: (ElevenLabsSettings) -> Unit,
    initialSttModel: String, onSpeechModelChange: (String) -> Unit,
    initialCloudEnabled: Boolean, initialCloudEndpoint: String, initialCloudModel: String, initialCloudApiKey: String,
    onCloudSettingsChange: (Boolean, String, String, String) -> Unit,
    permissionPrompt: String,
    onPermissionPromptAction: (String) -> Unit,
    initialAgentMode: Boolean = false,
    onAgentModeChange: (Boolean) -> Unit = {},
    agentFilePath: String? = null,
    onOpenAgentFile: (String) -> Unit = {},
    onImportAttachment: (Uri, String) -> String? = { _, _ -> null },
    onDismissAgentFile: () -> Unit = {},
    onInterruptSpeech: () -> Unit = {},
    onSpeakMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("vix_assistant_ui", 0) }
    val actionPermissionStore = remember { ActionPermissionsStore(context) }
    val permissionOptions = remember {
        listOf(
            "android.local_command" to "Команды Android и телефона",
            "android.apps" to "Поиск и запуск приложений",
            "android.workspace" to "Чтение и изменение файлов",
            "android.termux" to "Команды в Termux",
            "android.screen_accessibility" to "Чтение экрана и нажатия",
            "internet.https_get" to "Поиск в интернете и чтение веб-страниц",
            "android.notifications" to "Чтение уведомлений",
            "android.media_controls" to "Управление музыкой",
            "android.assistant_settings" to "Изменение настроек ассистента",
            "memory.library" to "Чтение и изменение библиотеки памяти",
            "android.tasks" to "Создание и управление задачами"
        )
    }
    var permissionMode by remember { mutableStateOf(ActionPermissionsStore.Mode.DIALOG) }
    var permissionRevision by remember { mutableIntStateOf(0) }
    var permissionCopyDialog by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf("voice") }
    var settingsStack by remember { mutableStateOf(listOf("root")) }
    val settingsPage = settingsStack.last()
    var settingsDirection by remember { mutableIntStateOf(1) }
    fun openSettingsPage(destination: String) {
        settingsDirection = 1
        settingsStack = settingsStack + destination
    }
    fun goBackSettingsPage() {
        if (settingsStack.size > 1) {
            settingsDirection = -1
            settingsStack = settingsStack.dropLast(1)
        }
    }
    fun resetSettingsNavigation() {
        settingsDirection = 1
        settingsStack = listOf("root")
    }
    var agentMode by remember { mutableStateOf(initialAgentMode) }
    var showModeSwitcher by remember { mutableStateOf(prefs.getBoolean("show_mode_switcher", true)) }
    val preferredMediaStore = remember { PreferredMediaAppStore(context) }
    var preferredMusicApp by remember { mutableStateOf(preferredMediaStore.get()) }
    var musicAppSearch by remember { mutableStateOf("") }
    val musicAppOptions = remember {
        val pm = context.packageManager
        val installed = if (Build.VERSION.SDK_INT >= 33) pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L)) else pm.getInstalledApplications(0)
        installed.mapNotNull { info ->
            if (info.packageName == context.packageName || pm.getLaunchIntentForPackage(info.packageName) == null) null
            else PreferredMediaAppStore.PreferredApp(info.packageName, pm.getApplicationLabel(info).toString().trim())
        }.filter { it.label.isNotBlank() }.distinctBy { it.packageName }.sortedBy { it.label.lowercase(Locale.ROOT) }
    }
    var fileSwipeOffset by remember(agentFilePath) { mutableFloatStateOf(0f) }
    var fileSwipeDismiss by remember(agentFilePath) { mutableStateOf(false) }
    val animatedFileSwipeOffset by animateFloatAsState(
        targetValue = if (fileSwipeDismiss) if (fileSwipeOffset < 0f) -520f else 520f else fileSwipeOffset,
        animationSpec = tween(if (fileSwipeDismiss) 190 else 110),
        finishedListener = { if (fileSwipeDismiss) onDismissAgentFile() },
        label = "agent-file-swipe-dismiss"
    )
    var draft by remember { mutableStateOf("") }
    var pendingImageDataUrl by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var activeId by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var messages by remember { mutableStateOf(emptyList<UiMessage>()) }
    val chatListState = rememberLazyListState()
    var messageMenuId by remember { mutableStateOf<Long?>(null) }
    val haptic = LocalHapticFeedback.current
    var history by remember { mutableStateOf(readUiHistory(prefs)) }
    var showMore by remember { mutableStateOf(false) }
    var showModel by remember { mutableStateOf(false) }
    var showAutonomy by remember { mutableStateOf(false) }
    var showClear by remember { mutableStateOf(false) }
    var showElevenLabs by remember { mutableStateOf(false) }
    var showSpeechModels by remember { mutableStateOf(false) }
    var showAgentThoughts by remember { mutableStateOf(false) }
    var showProfileSettings by remember { mutableStateOf(false) }
    var elevenLabsSettings by remember { mutableStateOf(initialElevenLabsSettings) }
    var assistantName by remember { mutableStateOf(initialAssistantName) }
    var profanityEnabled by remember { mutableStateOf(initialProfanityEnabled) }
    var contextMessages by remember { mutableIntStateOf(initialContextMessages) }
    var memoryEnabled by remember { mutableStateOf(initialMemoryEnabled) }
    val assistantPrefs = remember { context.getSharedPreferences("vix_assistant_preferences", 0) }
    val scenarioStore = remember { ScenarioStore(context) }
    var scenarioItems by remember { mutableStateOf(scenarioStore.all()) }
    val taskStore = remember { TaskStore(context) }
    var taskItems by remember { mutableStateOf(taskStore.all()) }
    val timerStore = remember { TimerStore(context) }
    var activeTimers by remember { mutableStateOf(timerStore.all()) }
    LaunchedEffect(Unit) {
        while (true) {
            activeTimers = timerStore.all()
            delay(1000L)
        }
    }
    fun timerLabel(ms: Long): String {
        val total = (ms.coerceAtLeast(0L) + 999L) / 1000L
        val hours = total / 3600L
        val minutes = (total % 3600L) / 60L
        val seconds = total % 60L
        return when {
            hours > 0 -> String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
            else -> String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
        }
    }
    var taskDraft by remember { mutableStateOf("") }
    var scenarioReport by remember { mutableStateOf(scenarioStore.lastExecutionReport()) }
    val memoryLibraryStore = remember { MemoryLibraryStore(context) }
    var libraryDocuments by remember { mutableStateOf(memoryLibraryStore.documents()) }
    var libraryRules by remember { mutableStateOf(memoryLibraryStore.contextRules()) }
    var selectedLibraryPath by remember { mutableStateOf<String?>(null) }
    var libraryEditorOpen by remember { mutableStateOf(false) }
    var libraryDocumentName by remember { mutableStateOf("") }
    var libraryDocumentContent by remember { mutableStateOf("") }
    var libraryStatus by remember { mutableStateOf("") }
    var scenarioNameDraft by remember { mutableStateOf("") }
    var scenarioStepsDraft by remember { mutableStateOf(listOf("")) }
    var selectedScenarioName by remember { mutableStateOf<String?>(null) }
    var customContext by remember { mutableStateOf(assistantPrefs.getString("custom_context", AssistantPreferencesStore.DEFAULT_PERSONALITY)?.takeIf { it.isNotBlank() } ?: AssistantPreferencesStore.DEFAULT_PERSONALITY) }
    var weatherLocation by remember { mutableStateOf(assistantPrefs.getString("weather_location", "Омск") ?: "Омск") }
    var backgroundAllowed by remember { mutableStateOf(context.getSharedPreferences("vix_wake_settings", 0).getBoolean("background_allowed", false)) }
    val wakeSettings = remember { WakeListenerSettings(context) }
    val wakeModelStore = remember { WakeModelStore(context) }
    var wakePhrase by remember { mutableStateOf(wakeSettings.wakePhrase) }
    var wakeResponse by remember { mutableStateOf(wakeSettings.wakeResponse) }
    var wakeMode by remember { mutableStateOf(wakeSettings.wakeMode) }
    var wakeModelInstalled by remember { mutableStateOf(wakeModelStore.isInstalled()) }
    var showWakeModelPrompt by remember { mutableStateOf(false) }
    var wakeModelStatus by remember { mutableStateOf("") }
    var wakeModelBusy by remember { mutableStateOf(false) }
    var activeCueImportKey by remember { mutableStateOf(VoiceCuePlayer.LISTENING) }
    val voiceCuePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            VoiceCuePlayer.setImported(context, activeCueImportKey, uri)
        }
    }
    val wakeModelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val keyword = wakeModelStore.importBundle(uri)
            wakeModelInstalled = true
            wakePhrase = keyword
            wakeSettings.wakePhrase = keyword
            wakeMode = WakeListenerSettings.MODE_FAST
            wakeSettings.wakeMode = wakeMode
            wakeSettings.preferKeywordModel = true
            if (wakeSettings.enabled && wakeSettings.backgroundAllowed) runCatching {
                context.stopService(Intent(context, WakeWordService::class.java))
                context.startForegroundService(Intent(context, WakeWordService::class.java))
            }
            wakeModelStatus = "Установлена модель: " + keyword + ". Включён быстрый KWS и настроена фраза пробуждения."
        }.onFailure { wakeModelStatus = it.message ?: "Не удалось импортировать модель." }
    }
    var selectedSttModelName by remember(initialSttModel) { mutableStateOf(initialSttModel) }
    val selectedSttModel = remember(selectedSttModelName) { runCatching { SttModel.valueOf(selectedSttModelName) }.getOrDefault(SttModel.PARAKEET_EOU) }
    var accentHex by remember { mutableStateOf(prefs.getString("accent_color", "#438FFF") ?: "#438FFF") }
    val accentColor = remember(accentHex) { runCatching { Color(android.graphics.Color.parseColor(accentHex)) }.getOrDefault(Color(0xFF438FFF)) }
    val contextDictation = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
        if (result.resultCode == android.app.Activity.RESULT_OK && spoken.isNotBlank()) {
            val updated = listOf(customContext.trim(), spoken).filter { it.isNotBlank() }.joinToString("\n").take(6000)
            customContext = updated
            assistantPrefs.edit().putString("custom_context", updated).apply()
        }
    }
    var deleteId by remember { mutableStateOf<Long?>(null) }
    var lastResponse by remember { mutableStateOf("") }
    var streamingAssistantTime by remember { mutableLongStateOf(0L) }
    var profileName by remember { mutableStateOf(prefs.getString("profile_name", "Мой профиль") ?: "Мой профиль") }
    var profileAvatarUri by remember { mutableStateOf(prefs.getString("profile_avatar_uri", null)) }
    val profileAvatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            profileAvatarUri = uri.toString()
            prefs.edit().putString("profile_avatar_uri", uri.toString()).apply()
        }
    }
    LaunchedEffect(Unit) {
        prefs.edit().putString("theme", "dark").apply()
        if (!wakeModelStore.isInstalled()) showWakeModelPrompt = true
    }
    LaunchedEffect(page, settingsPage) {
        if (page == "settings" && settingsPage == "Параметры ассистента") {
            weatherLocation = assistantPrefs.getString("weather_location", "") ?: ""
        }
        if (page == "settings" && settingsPage == "Задачи") {
            taskItems = taskStore.all()
        }
        if (page == "settings" && settingsPage == "Сценарии") {
            scenarioItems = scenarioStore.all()
            scenarioReport = scenarioStore.lastExecutionReport()
        }
        if (page == "settings" && settingsPage == "Библиотека памяти") {
            libraryDocuments = memoryLibraryStore.documents()
            libraryRules = memoryLibraryStore.contextRules()
        }
    }
    var voice by remember { mutableStateOf(prefs.getString("voice", "Системный") ?: "Системный") }
    var speed by remember { mutableFloatStateOf(prefs.getFloat("speed", 1f)) }
    var fontSize by remember { mutableFloatStateOf(prefs.getFloat("font", 1f)) }
    var speech by remember { mutableStateOf(initialSpokenResponses) }
    var sounds by remember { mutableStateOf(initialSoundCues) }
    var vibration by remember { mutableStateOf(prefs.getBoolean("vibration", true)) }
    var saveHistory by remember { mutableStateOf(prefs.getBoolean("history", true)) }
    var saveVoiceHistory by remember { mutableStateOf(prefs.getBoolean("voice_history", true)) }
    var lastSavedVoiceTranscript by remember { mutableStateOf("") }
    var wake by remember { mutableStateOf(initialWakeEnabled) }
    var continuous by remember { mutableStateOf(initialConversationEnabled) }
    var interrupt by remember { mutableStateOf(initialInterruptEnabled) }
    var autonomyMode by remember { mutableStateOf(initialAutonomyMode) }
    val workspacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) onWorkspaceSelected(uri) }
    val libraryFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "Импорт.md"
            val name = runCatching { java.net.URLDecoder.decode(rawName, "UTF-8") }.getOrDefault(rawName).let { if (it.endsWith(".md", true)) it else "$it.md" }
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: error("Не удалось прочитать файл.")
            require(text.toByteArray(Charsets.UTF_8).size <= 1_048_576) { "Файл больше 1 МБ." }
            memoryLibraryStore.write(name, text)
            libraryDocuments = memoryLibraryStore.documents()
            libraryStatus = "Импортирован $name"
        }.onFailure { libraryStatus = it.message ?: "Не удалось импортировать файл." }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val label = uri.lastPathSegment?.substringAfterLast(':') ?: "Прикреплённый файл"
                val mime = context.contentResolver.getType(uri).orEmpty()
                if (mime.startsWith("image/")) {
                    val options = BitmapFactory.Options().apply { inSampleSize = 3 }
                    val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: error("Не удалось прочитать изображение.")
                    val scaled = if (bitmap.width > 1280 || bitmap.height > 1280) {
                        val ratio = minOf(1280f / bitmap.width, 1280f / bitmap.height)
                        Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).toInt(), (bitmap.height * ratio).toInt(), true)
                    } else bitmap
                    val bytes = java.io.ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 78, it) }.toByteArray()
                    require(bytes.size <= 3500000) { "Изображение слишком большое для отправки модели." }
                    pendingImageDataUrl = "data:image/jpeg;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                    draft = "Посмотри изображение: $label"
                } else if (mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") ||
                    label.substringAfterLast('.', "").lowercase() in setOf("py", "kt", "java", "js", "ts", "md", "txt", "csv", "sh", "yaml", "yml", "toml", "gradle", "html", "css", "pdf", "docx")) {
                    val importedPath = onImportAttachment(uri, label)
                        ?: error("Не удалось импортировать файл в рабочую папку VIX. Проверь доступ к VIX-Worker.")
                    pendingImageDataUrl = null
                    draft = "Проанализируй прикреплённый файл $importedPath. Сначала прочитай его через android.workspace read, затем объясни содержимое и будь готов продолжить работу с этим файлом."
                } else {
                    error("Поддерживаются изображения, текст, исходный код, PDF и DOCX. Для сканированных PDF без текстового слоя пока требуется OCR.")
                }
            }.onFailure { draft = it.message ?: "Не удалось прикрепить файл." }
        }
    }
    var micPermissionDenied by remember { mutableStateOf(false) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { micPermissionDenied = false; onListen() } else { micPermissionDenied = false; onPermissionPromptAction("show_microphone") }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) wake = onWakeToggle(true) }
    fun startNew() { activeId = System.currentTimeMillis(); messages = emptyList(); page = "chat"; showMore = false; prefs.edit().putBoolean("voice_chat_mode", true).putString("voice_chat_context", "").apply() }
    BackHandler(enabled = page != "voice" || showClear || showElevenLabs || showSpeechModels || showModel || showAutonomy || deleteId != null || pendingApproval != null) {
        when {
            pendingApproval != null -> onApprovalDecision(false)
            deleteId != null -> deleteId = null
            showClear -> showClear = false
            showElevenLabs -> showElevenLabs = false
            showSpeechModels -> showSpeechModels = false
            showModel -> showModel = false
            showAutonomy -> showAutonomy = false
            page == "settings" && settingsStack.size > 1 -> goBackSettingsPage()
            page != "voice" -> { page = "voice"; showMore = false }
        }
    }
    fun send() {
        val value = draft.trim()
        if (value.isBlank()) return
        prefs.edit().putBoolean("voice_chat_mode", true).putString("voice_chat_context", messages.takeLast(40).joinToString("\n") { "${it.role}: ${it.text}" }.take(12000)).apply()
        val now = System.currentTimeMillis()
        val assistantSlot = now + 1L
        streamingAssistantTime = assistantSlot
        lastResponse = ""
        val next = messages + UiMessage("user", value, now) + UiMessage("assistant", "", assistantSlot)
        addUiMessage(prefs, history, activeId, next, saveHistory) { result -> history = result.first; messages = result.second }
        draft = ""
        page = "chat"
        val image = pendingImageDataUrl
        pendingImageDataUrl = null
        onCommand(if (image != null) "$value\n[VIX_IMAGE_DATA:$image]" else value)
    }
    LaunchedEffect(response, streamingAssistantTime) {
        if (streamingAssistantTime != 0L && response.isNotBlank() && response != lastResponse) {
            lastResponse = response
            val next = messages.map { message ->
                if (message.role == "assistant" && message.time == streamingAssistantTime) message.copy(text = response)
                else message
            }
            addUiMessage(prefs, history, activeId, next, saveHistory) { result -> history = result.first; messages = result.second }
        }
    }
    LaunchedEffect(transcript, status, page, saveVoiceHistory) {
        if (status.contains("слуш", true) || status.contains("подготавливаю", true)) {
            lastSavedVoiceTranscript = ""
        }
        val finalRecognition = status.contains("Распознано", true) || status.contains("Планирую задачу", true)
        val spoken = transcript.trim()
        if (page == "voice" && saveVoiceHistory && finalRecognition && spoken.isNotBlank() && spoken != lastSavedVoiceTranscript) {
            lastSavedVoiceTranscript = spoken
            val now = System.currentTimeMillis()
            val assistantSlot = now + 1L
            streamingAssistantTime = assistantSlot
            lastResponse = ""
            val next = messages + UiMessage("user", spoken, now) + UiMessage("assistant", "", assistantSlot)
            addUiMessage(prefs, history, activeId, next, saveHistory) { result -> history = result.first; messages = result.second }
        }
    }
    LaunchedEffect(taskRunning) {
        if (!taskRunning && streamingAssistantTime != 0L) {
            streamingAssistantTime = 0L
        }
    }
    val chatImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    // Follow new messages, streamed tokens, and keyboard opening.
    LaunchedEffect(page, messages.size, messages.lastOrNull()?.text, chatImeVisible) {
        if (page == "chat" && messages.isNotEmpty()) {
            if (chatImeVisible) delay(100L)
            withFrameNanos { }
            chatListState.animateScrollToItem(messages.lastIndex)
        }
    }
    val useDarkTheme = true
    val fg = Color.White
    val muted = UiMuted
    val cardSurface = Color(0xFF151F2E)
    val accentPanel = Color(0xFF19283A)
    val accentPanelStrong = Color(0xFF1D2D42)
    val accentBorder = accentColor.copy(alpha = 0.30f)
    val accentSoftBorder = Color.White.copy(alpha = 0.075f)
    val currentDensity = LocalDensity.current
    val latestError = agentLog.lastOrNull { it.startsWith("FAILED:") || it.startsWith("BLOCKED:") }
    var dismissedError by remember { mutableStateOf<String?>(null) }
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = currentDensity.density,
            fontScale = (currentDensity.fontScale * fontSize).coerceIn(0.75f, 1.5f)
        )
    ) {
    MaterialTheme(colorScheme = darkColorScheme(primary = accentColor, secondary = accentColor, background = UiBg, surface = cardSurface, surfaceVariant = accentPanel, onSurface = fg, onBackground = fg, primaryContainer = accentPanelStrong, onPrimaryContainer = fg)) {
        Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1730), Color(0xFF080E18), Color(0xFF070B14), Color(0xFF05080F))))) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0xFF28527A).copy(alpha = 0.24f), Color.Transparent), center = Offset(size.width * 0.86f, size.height * 0.12f), radius = size.width * 0.82f),
                    radius = size.width * 0.82f,
                    center = Offset(size.width * 0.86f, size.height * 0.12f)
                )
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0xFF203C62).copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width * 0.12f, size.height * 0.72f), radius = size.width * 0.72f),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.12f, size.height * 0.72f)
                )
            }
        }
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).padding(top = 8.dp).animateContentSize(spring(stiffness = 320f))) {
            if (page != "voice") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (page == "settings" && settingsStack.size > 1) goBackSettingsPage() else page = "voice" }) { Icon(Icons.Default.ArrowBack, null, tint = fg) }
                    if (page == "profile") {
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = { showProfileSettings = true },
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(cardSurface).border(1.dp, accentSoftBorder, RoundedCornerShape(14.dp))
                        ) { Icon(Icons.Default.Edit, "Редактор профиля", tint = fg) }
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            onClick = { page = "settings"; resetSettingsNavigation() },
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(cardSurface).border(1.dp, accentSoftBorder, RoundedCornerShape(14.dp))
                        ) { Icon(Icons.Default.Settings, "Общие настройки", tint = fg) }
                    } else {
                        Column(Modifier.weight(1f)) {
                            Text(when(page) { "chat" -> "Диалог"; "history" -> "История"; "settings" -> if (settingsPage == "root") "Настройки" else settingsPage; else -> "Профиль" }, color = fg, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                            Text("VIX ASSISTANT", color = muted, fontSize = 9.sp, letterSpacing = 1.8.sp)
                        }
                        if (page == "chat") IconButton(onClick = { showMore = !showMore }) { Icon(Icons.Default.MoreVert, null, tint = fg) }
                        if (page == "history") TextButton(onClick = { startNew() }) { Icon(Icons.Default.Add, null); Text("Новый") }
                    }
                }
            }
            androidx.compose.animation.AnimatedContent(
                targetState = page,
                modifier = Modifier.weight(1f),
                label = "main-page-transition",
                transitionSpec = {
                    (androidx.compose.animation.fadeIn(tween(260)) + androidx.compose.animation.scaleIn(initialScale = 0.975f, animationSpec = tween(260))) togetherWith
                        (androidx.compose.animation.fadeOut(tween(170)) + androidx.compose.animation.scaleOut(targetScale = 0.985f, animationSpec = tween(170)))
                }
            ) { currentPage ->
                when (currentPage) {
                "voice" -> {
                    val isPreparing = listOf("подготов", "загруж", "запуска", "освобожда", "подключаю микрофон", "инициализ").any { status.contains(it, true) }
                    val isListening = status.contains("слуш", true) || status.contains("распозн", true) || status.contains("микрофон активен", true)
                    val isSpeaking = status.contains("говор", true)
                    val isResponding = isSpeaking || status.contains("отвеч", true) || status.contains("готовлю голос", true)
                    val isThinking = status.contains("обрабаты", true) || status.contains("планир", true) || status.contains("выполня", true) || status.contains("проверя", true)
                    val orbState = when {
                        isPreparing || isThinking -> SiriAnimationState.THINKING
                        isListening -> SiriAnimationState.LISTENING
                        isResponding -> SiriAnimationState.SPEAKING
                        else -> SiriAnimationState.IDLE
                    }
                    val orbMotion = rememberInfiniteTransition(label = "vix-home-orb")
                    val orbPulse by orbMotion.animateFloat(
                        initialValue = 0f, targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(1450), RepeatMode.Reverse),
                        label = "vix-home-pulse"
                    )
                    val hour = SimpleDateFormat("HH", Locale.ROOT).format(Date()).toIntOrNull() ?: 12
                    val greeting = when (hour) {
                        in 5..11 -> "Доброе утро"
                        in 12..17 -> "Добрый день"
                        in 18..22 -> "Добрый вечер"
                        else -> "Привет"
                    }
                    Column(
                        Modifier.fillMaxSize().imePadding().padding(horizontal = 18.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(greeting, color = fg, fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
                                Text("Я готов помочь. Что сделаем?", color = muted, fontSize = 13.sp)
                            }
                            IconButton(onClick = { page = "history" }) {
                                Icon(Icons.Default.History, "История", tint = muted)
                            }
                            IconButton(onClick = { page = "profile" }) {
                                Icon(Icons.Default.AccountCircle, "Профиль", tint = muted)
                            }
                            IconButton(onClick = { page = "settings"; resetSettingsNavigation() }) {
                                Icon(Icons.Default.Settings, "Настройки", tint = muted)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (showModeSwitcher) {
                        Row(
                            Modifier.widthIn(max = 184.dp).fillMaxWidth().height(30.dp)
                                .clip(RoundedCornerShape(11.dp)).background(cardSurface)
                                .border(1.dp, accentSoftBorder, RoundedCornerShape(11.dp)).padding(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(false, true).forEach { isAgent ->
                                val selected = agentMode == isAgent
                                val selectedBg by animateColorAsState(
                                    targetValue = if (selected) accentColor.copy(alpha = 0.22f) else Color.Transparent,
                                    animationSpec = tween(260), label = "mode-segment-color"
                                )
                                val segmentScale by animateFloatAsState(
                                    targetValue = if (selected) 1f else 0.97f,
                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                                    label = "mode-segment-scale"
                                )
                                Row(
                                    Modifier.weight(1f).fillMaxHeight().graphicsLayer { scaleX = segmentScale; scaleY = segmentScale }
                                         .clip(RoundedCornerShape(9.dp)).background(selectedBg)
                                        .clickable {
                                            if (agentMode != isAgent) {
                                                agentMode = isAgent
                                                onAgentModeChange(isAgent)
                                                showAgentThoughts = isAgent
                                            }
                                        }.padding(horizontal = 5.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(if (isAgent) Icons.Default.AutoAwesome else Icons.Default.Forum, null,
                                        tint = if (selected) accentColor else muted, modifier = Modifier.size(11.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text(if (isAgent) "Агент" else "Диалог", color = if (selected) fg else muted,
                                        fontSize = 10.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                                    if (selected) {
                                        Spacer(Modifier.width(3.dp))
                                        Box(Modifier.size(4.dp).clip(CircleShape).background(accentColor))
                                    }
                                }
                            }
                        }
                        }
                        androidx.compose.animation.AnimatedContent(
                            targetState = agentMode,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                            label = "agent-mode-status"
                        ) { isAgent ->
                            if (isAgent) {
                                Row(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 20.dp),
                                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                    if (taskRunning) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            modifier = Modifier.size(11.dp), strokeWidth = 1.5.dp, color = accentColor
                                        )
                                        Spacer(Modifier.width(7.dp))
                                    }
                                    Text(
                                        if (taskRunning) agentLog.lastOrNull()?.substringAfter(": ")?.take(64) ?: status
                                        else "Агент готов к сложным задачам",
                                        color = muted.copy(alpha = 0.88f), fontSize = 10.sp, maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                            } else Spacer(Modifier.height(0.dp))
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = agentMode && !agentFilePath.isNullOrBlank(),
                            enter = fadeIn(tween(180)) + androidx.compose.animation.expandVertically(tween(220)),
                            exit = fadeOut(tween(140)) + androidx.compose.animation.shrinkVertically(tween(180))
                        ) {
                            Row(
                                Modifier.fillMaxWidth().graphicsLayer { translationX = animatedFileSwipeOffset; alpha = (1f - kotlin.math.abs(animatedFileSwipeOffset) / 650f).coerceIn(0f, 1f) }
                                    .pointerInput(agentFilePath) {
                                        detectHorizontalDragGestures(
                                            onHorizontalDrag = { change, dragAmount ->
                                                change.consume()
                                                fileSwipeOffset = (fileSwipeOffset + dragAmount).coerceIn(-320f, 320f)
                                            },
                                            onDragEnd = {
                                                if (kotlin.math.abs(fileSwipeOffset) >= 90f) fileSwipeDismiss = true
                                                else fileSwipeOffset = 0f
                                            }
                                        )
                                    }
                                    .padding(top = 8.dp).clip(RoundedCornerShape(15.dp))
                                    .background(cardSurface).border(1.dp, accentSoftBorder, RoundedCornerShape(15.dp)),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Row(
                                    Modifier.weight(1f).clickable { agentFilePath?.let(onOpenAgentFile) }
                                        .padding(start = 12.dp, top = 9.dp, bottom = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Icon(Icons.Default.InsertDriveFile, null, tint = accentColor, modifier = Modifier.size(19.dp))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text("Файл готов", color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        Text(agentFilePath.orEmpty(), color = muted, fontSize = 9.sp, maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    }
                                    Icon(Icons.Default.OpenInNew, null, tint = accentColor, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { fileSwipeOffset = if (fileSwipeOffset < 0f) -1f else 1f; fileSwipeDismiss = true }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.Close, "Скрыть файл", tint = muted, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 390.dp, max = 400.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val glowAlpha by animateFloatAsState(
                                targetValue = if (isResponding) 1f else 0f,
                                animationSpec = tween(420),
                                label = "vix-orb-glow-alpha"
                            )
                            val orbScaleTarget = when (orbState) {
                                SiriAnimationState.LISTENING -> 1.12f
                                SiriAnimationState.SPEAKING -> 1.075f
                                SiriAnimationState.THINKING -> 1.045f
                                else -> 1.0f
                            }
                            val orbScale by animateFloatAsState(
                                targetValue = orbScaleTarget,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 210f),
                                label = "vix-orb-smooth-scale"
                            )
                            Box(
                                Modifier.size(380.dp).clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (isListening) onStopListening()
                                    else {
                                        prefs.edit().putBoolean("voice_chat_mode", false).apply()
                                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) onListen()
                                        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    Modifier.size(360.dp).graphicsLayer { alpha = glowAlpha }
                                        .background(
                                            Brush.radialGradient(
                                                colorStops = arrayOf(
                                                    0.0f to Color.Transparent,
                                                    0.62f to Color.Transparent,
                                                    0.70f to accentColor.copy(alpha = 0.06f),
                                                    0.80f to accentColor.copy(alpha = 0.22f),
                                                    0.91f to accentColor.copy(alpha = 0.13f),
                                                    1.0f to Color.Transparent
                                                )
                                            ),
                                            CircleShape
                                        )
                                )
                                SiriAnimation(
                                    style = SiriAnimationStyle.ORB,
                                    state = orbState,
                                    modifier = Modifier.size(300.dp).graphicsLayer {
                                        val pulse = when (orbState) {
                                            SiriAnimationState.LISTENING -> (0.045f * orbPulse)
                                            SiriAnimationState.SPEAKING -> {
                                                val measured = VixAudioVisualState.level
                                                val fallback = if (measured > 0.015f) 0f else (orbPulse - 0.5f) * 0.018f
                                                measured * 0.075f + fallback
                                            }
                                            SiriAnimationState.THINKING -> (0.018f * orbPulse)
                                            else -> (0.008f * orbPulse)
                                        }
                                        scaleX = orbScale + pulse
                                        scaleY = orbScale + if (orbState == SiriAnimationState.SPEAKING) pulse * 0.62f else pulse
                                    }
                                )
                            }
                        }
                        Column(Modifier.fillMaxWidth().animateContentSize(spring(stiffness = 420f)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            val hasAgentActivity = taskRunning || agentLog.isNotEmpty() || isPreparing || isThinking
                            androidx.compose.animation.AnimatedVisibility(
                                visible = hasAgentActivity && (orbState == SiriAnimationState.THINKING || showAgentThoughts),
                                enter = androidx.compose.animation.fadeIn(tween(180)),
                                exit = androidx.compose.animation.fadeOut(tween(160))
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(max = 132.dp)
                                        .clip(RoundedCornerShape(18.dp)).background(cardSurface)
                                        .border(1.dp, accentSoftBorder, RoundedCornerShape(18.dp))
                                        .padding(horizontal = 12.dp, vertical = 9.dp)
                                        .verticalScroll(rememberScrollState()),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (orbState == SiriAnimationState.THINKING) Text(status.ifBlank { "Думаю…" }, color = Color(0xFF9AA3AF).copy(alpha = 0.82f), fontSize = 11.sp)
                                    if (showAgentThoughts && taskRunning && response.isNotBlank()) Text(response.take(220), color = Color(0xFFA6AFBA).copy(alpha = 0.72f), fontSize = 10.sp, lineHeight = 14.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    if (showAgentThoughts && taskRunning && transcript.isNotBlank()) Text("Ты: " + transcript.take(90), color = Color(0xFFA6AFBA).copy(alpha = 0.52f), fontSize = 9.sp, maxLines = 1)
                                    if (showAgentThoughts) agentLog.takeLast(2).forEach { line ->
                                        Text(line, color = Color(0xFFA6AFBA).copy(alpha = 0.72f), fontSize = 10.sp, lineHeight = 14.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            if (agentLog.isNotEmpty() || taskRunning) {
                                Text(
                                    if (showAgentThoughts) "Скрыть ход работы" else "Показать ход работы",
                                    color = Color(0xFFA6AFBA).copy(alpha = 0.62f), fontSize = 9.sp,
                                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { showAgentThoughts = !showAgentThoughts }.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = status.contains("говор", ignoreCase = true) || status.contains("озвуч", ignoreCase = true) || status.contains("ElevenLabs", ignoreCase = true) || status.contains("воспроиз", ignoreCase = true) || status.contains("перебить VIX голосом", ignoreCase = true),
                            enter = fadeIn(tween(130)) + androidx.compose.animation.expandVertically(tween(170)),
                            exit = fadeOut(tween(100)) + androidx.compose.animation.shrinkVertically(tween(140))
                        ) {
                            FilledTonalButton(
                                onClick = onInterruptSpeech,
                                modifier = Modifier.padding(top = 4.dp).height(36.dp),
                                contentPadding = PaddingValues(horizontal = 15.dp, vertical = 4.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = accentColor.copy(alpha = 0.18f), contentColor = fg)
                            ) {
                                Icon(Icons.Default.StopCircle, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("Прервать и слушать", fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }
                "chat" -> {
                    Column(
                        Modifier.fillMaxSize().imePadding().padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Fixed-height timer lane: countdown updates never resize or move the chat.
                        Box(Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.CenterEnd) {
                            activeTimers.firstOrNull { !it.paused }?.let { timer ->
                                val remaining = (timer.deadline - System.currentTimeMillis()).coerceAtLeast(0L)
                                Row(
                                    Modifier.clip(RoundedCornerShape(10.dp))
                                        .background(accentPanel.copy(alpha = 0.72f))
                                        .border(1.dp, accentBorder.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Timer, null, tint = accentColor.copy(alpha = 0.85f), modifier = Modifier.size(13.dp))
                                    Text(timer.label.take(18), color = muted, fontSize = 9.sp, maxLines = 1)
                                    Text(timerLabel(remaining), color = fg.copy(alpha = 0.88f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        AnimatedVisibility(showMore) {
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(cardSurface), horizontalArrangement = Arrangement.SpaceEvenly) {
                                TextButton(onClick = { showMore = false; showClear = true }) { Text("Очистить") }
                                TextButton(onClick = { showMore = false; page = "history" }) { Text("История") }
                                TextButton(onClick = { showMore = false; page = "settings"; resetSettingsNavigation() }) { Text("Настройки") }
                            }
                        }
                        if (messages.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(42.dp))
                                    Text("Начнём диалог", color = fg, fontSize = 18.sp)
                                    Text("Напиши сообщение или переключись на голос.", color = muted, fontSize = 12.sp)
                                }
                            }
                        } else {
                            LazyColumn(
                                state = chatListState,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = PaddingValues(top = 12.dp, bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(messages, key = { it.time }) { m ->
                                    val bubbleShape = RoundedCornerShape(
                                        17.dp, 17.dp,
                                        if (m.role == "user") 5.dp else 17.dp,
                                        if (m.role == "assistant") 5.dp else 17.dp
                                    )
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = if (m.role == "user") Arrangement.End else Arrangement.Start
                                    ) {
                                        Column(
                                            Modifier.fillMaxWidth(0.91f)
                                                .animateContentSize(spring(stiffness = 520f, dampingRatio = 0.88f))
                                                .clip(bubbleShape)
                                                .background(if (m.role == "user") accentPanelStrong.copy(alpha = .92f) else cardSurface.copy(alpha = .94f))
                                                .border(1.dp, if (m.role == "user") accentBorder else accentSoftBorder, bubbleShape)
                                                .combinedClickable(
                                                    onClick = {},
                                                    onLongClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        messageMenuId = m.time
                                                    }
                                                )
                                                .padding(horizontal = 11.dp, vertical = 8.dp)
                                        ) {
                                            if (m.text.isBlank() && taskRunning && m.role == "assistant") {
                                                VixThinkingIndicator(accent = accentColor, muted = muted, assistantName = assistantName)
                                            } else {
                                                SelectionContainer { MarkdownMessageText(m.text, fg, accentColor) }
                                            }
                                            Text(
                                                SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(m.time)),
                                                color = muted.copy(alpha = .72f), fontSize = 9.sp,
                                                modifier = Modifier.align(Alignment.End).padding(top = 3.dp)
                                            )
                                            DropdownMenu(
                                                expanded = messageMenuId == m.time,
                                                onDismissRequest = { messageMenuId = null },
                                                modifier = Modifier.background(Color(0xFF172334), RoundedCornerShape(17.dp))
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("Скопировать", fontSize = 13.sp) },
                                                    leadingIcon = { Icon(painterResource(R.drawable.ic_chat_copy), null, modifier = Modifier.size(18.dp), tint = accentColor) },
                                                    onClick = {
                                                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Сообщение VIX", m.text))
                                                        messageMenuId = null
                                                    },
                                                    enabled = m.text.isNotBlank()
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Цитировать", fontSize = 13.sp) },
                                                    leadingIcon = { Icon(painterResource(R.drawable.ic_chat_quote), null, modifier = Modifier.size(18.dp), tint = accentColor) },
                                                    onClick = {
                                                        val quote = m.text.lines().joinToString("\n") { "> $it" }
                                                        draft = if (draft.isBlank()) "$quote\n\n" else "$draft\n\n$quote\n\n"
                                                        messageMenuId = null
                                                    },
                                                    enabled = m.text.isNotBlank()
                                                )
                                                if (m.role == "assistant" && m.text.isNotBlank()) {
                                                    DropdownMenuItem(
                                                        text = { Text("Озвучить", fontSize = 13.sp) },
                                                        leadingIcon = { Icon(painterResource(R.drawable.ic_chat_speak), null, modifier = Modifier.size(18.dp), tint = accentColor) },
                                                        onClick = { messageMenuId = null; onSpeakMessage(m.text) }
                                                    )
                                                }
                                                DropdownMenuItem(
                                                    text = { Text("Удалить", fontSize = 13.sp, color = Color(0xFFFF7B86)) },
                                                    leadingIcon = { Icon(painterResource(R.drawable.ic_chat_delete), null, modifier = Modifier.size(18.dp), tint = Color(0xFFFF7B86)) },
                                                    onClick = {
                                                        val updated = messages.filterNot { it.time == m.time }
                                                        messageMenuId = null
                                                        addUiMessage(prefs, history, activeId, updated, saveHistory) { result ->
                                                            history = result.first
                                                            messages = result.second
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = status.contains("говор", ignoreCase = true) || status.contains("озвуч", ignoreCase = true) || status.contains("ElevenLabs", ignoreCase = true) || status.contains("воспроиз", ignoreCase = true) || status.contains("перебить VIX голосом", ignoreCase = true),
                            enter = fadeIn(tween(130)) + androidx.compose.animation.expandVertically(tween(170)),
                            exit = fadeOut(tween(100)) + androidx.compose.animation.shrinkVertically(tween(140))
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                FilledTonalButton(
                                    onClick = onInterruptSpeech,
                                    modifier = Modifier.height(34.dp),
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 3.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = accentColor.copy(alpha = 0.18f), contentColor = fg)
                                ) {
                                    Icon(Icons.Default.StopCircle, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Прервать речь", fontSize = 10.sp)
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                .heightIn(min = 54.dp, max = 116.dp)
                                .clip(RoundedCornerShape(20.dp)).background(cardSurface)
                                .border(1.dp, accentSoftBorder, RoundedCornerShape(20.dp))
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                                Icon(Icons.Default.AttachFile, "Прикрепить файл", tint = muted)
                            }
                            BasicTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                modifier = Modifier.weight(1f).padding(horizontal = 7.dp),
                                textStyle = TextStyle(color = fg, fontSize = 15.sp, lineHeight = 20.sp),
                                cursorBrush = SolidColor(Color.White),
                                maxLines = 4,
                                decorationBox = { inner ->
                                    Box(Modifier.fillMaxWidth()) {
                                        if (draft.isEmpty()) Text("Сообщение ${assistantName}…", color = muted, fontSize = 14.sp)
                                        inner()
                                    }
                                }
                            )
                            IconButton(onClick = {
                                prefs.edit().putBoolean("voice_chat_mode", true).putString("voice_chat_context", messages.takeLast(40).joinToString("\n") { "${it.role}: ${it.text}" }.take(12000)).apply()
                                page = "voice"
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) onListen()
                                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            }) { Icon(Icons.Default.Mic, "Голосовой режим", tint = MaterialTheme.colorScheme.primary) }
                            IconButton(onClick = ::send, enabled = draft.isNotBlank()) { Icon(Icons.Default.Send, "Отправить", tint = MaterialTheme.colorScheme.primary) }
                        }
                    }
                }
                "history" -> {
                    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        SectionHeader(title = "Недавние диалоги", actionLabel = "Новый", onActionClick = ::startNew)
                        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), placeholder = { Text("Поиск по истории") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(18.dp))
                        val filtered = history.filter { search.isBlank() || it.title.contains(search, true) || it.messages.any { m -> m.text.contains(search, true) } }
                        if (filtered.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Default.Forum, null, tint = muted, modifier = Modifier.size(42.dp)); Text("Пока нет диалогов", color = fg); OutlinedButton(onClick = ::startNew) { Text("Начать новый диалог") } } }
                        else LazyColumn(contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(filtered, key = { it.id }) { item ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardSurface).clickable { activeId = item.id; messages = item.messages; page = "chat" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.ChatBubbleOutline, null, tint = MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { Text(item.title, color = fg, maxLines = 1, fontWeight = FontWeight.Medium); Text(item.messages.lastOrNull()?.text.orEmpty(), color = muted, fontSize = 11.sp, maxLines = 1); Text(SimpleDateFormat("dd.MM.yyyy • HH:mm", Locale.ROOT).format(Date(item.updated)), color = muted, fontSize = 9.sp) }
                                    IconButton(onClick = { deleteId = item.id }) { Icon(Icons.Default.DeleteOutline, null, tint = muted) }
                                }
                            }
                        }
                    }
                }
                "settings" -> {
                    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 14.dp).verticalScroll(rememberScrollState()).animateContentSize(spring(dampingRatio = 0.82f, stiffness = 260f))) {
                        // Settings details switch immediately. AnimatedContent kept both
                        // long text layouts alive during transitions and caused visible overlap.
                        androidx.compose.animation.AnimatedContent(
                            targetState = settingsPage,
                            modifier = Modifier.fillMaxWidth(),
                            transitionSpec = {
                                (androidx.compose.animation.slideInHorizontally(initialOffsetX = { width -> if (settingsDirection > 0) width / 7 else -width / 7 }, animationSpec = tween(240)) + androidx.compose.animation.fadeIn(tween(220))) togetherWith
                                    (androidx.compose.animation.slideOutHorizontally(targetOffsetX = { width -> if (settingsDirection > 0) -width / 10 else width / 10 }, animationSpec = tween(190)) + androidx.compose.animation.fadeOut(tween(180)))
                            },
                            label = "settings-submenu-transition"
                        ) { activeSettingsPage ->
                        Column(Modifier.fillMaxWidth()) {
                        if (activeSettingsPage == "root") {
                            SectionHeader(title = "Персонализация")
                            val settingsEntries = listOf(
                                Triple("Глобальное", Icons.Default.Tune, "Внешний вид, уведомления, приватность и данные"),
                                Triple("Ассистент", Icons.Default.SmartToy, "Голос, имя, память, модели и автономность"),
                                Triple("Звуки", Icons.Default.GraphicEq, "Звуковые сигналы и собственные аудио для состояний VIX"),
                                Triple("О приложении", Icons.Default.Info, "Версия, сведения, разрешения и лицензии"),
                                Triple("Плагины", Icons.Default.Extension, "Установленные навыки и каталог расширений ИИ")
                            )
                            settingsEntries.forEach { (label, icon, description) ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(20.dp)).background(cardSurface).border(1.dp, accentSoftBorder, RoundedCornerShape(20.dp)).clickable { openSettingsPage(when (label) { "Ассистент" -> "Настройки ассистента"; "Глобальное" -> "Глобальные"; "Плагины" -> "Каталог плагинов"; "Звуки" -> "Звуки"; else -> label }) }.padding(horizontal = 13.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(14.dp)).background(accentColor.copy(alpha = 0.075f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = accentColor) }
                                    Column(Modifier.weight(1f).padding(start = 13.dp)) {
                                        Text(label, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text(description, color = muted, fontSize = 10.sp, lineHeight = 14.sp)
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = muted)
                                }
                            }
                        } else when(activeSettingsPage) {
                            "Глобальные" -> {
                                SectionHeader(title = "Глобальные настройки")
                                Text("Настройки самого приложения и его взаимодействия с Android.", color = muted, fontSize = 11.sp, lineHeight = 15.sp)
                                listOf("Внешний вид", "Уведомления", "Приватность").forEach { label ->
                                    SettingsNavigationCard(label = label, description = when (label) {
                                        "Внешний вид" -> "Тема, цвета и оформление интерфейса"
                                        "Уведомления" -> "Системные уведомления и их очистка"
                                        else -> "Разрешения и управление данными приложения"
                                    }, icon = when (label) {
                                        "Внешний вид" -> Icons.Default.Palette
                                        "Уведомления" -> Icons.Default.Notifications
                                        else -> Icons.Default.Security
                                    }, onClick = { openSettingsPage(label) })
                                }
                            }
                            "Настройки ассистента" -> {
                                SectionHeader(title = "Ассистент")
                                Text("Поведение VIX, память, голосовые функции и инструменты.", color = muted, fontSize = 11.sp, lineHeight = 15.sp)
                                listOf("Параметры ассистента", "Библиотека памяти", "Задачи", "Разрешения", "Голос", "Музыка", "ИИ и автономность", "Сценарии").forEach { label ->
                                    SettingsNavigationCard(label = label, description = when (label) {
                                        "Параметры ассистента" -> "Имя, характер, контекст и память диалогов"
                                        "Библиотека памяти" -> "Факты и заметки, доступные VIX"
                                        "Задачи" -> "Список дел, статусы и напоминания"
                                        "Разрешения" -> "Отдельные права для диалога и агента"
                                        "Голос" -> "Распознавание, пробуждение и озвучивание"
                                        "Музыка" -> "Выбор проигрывателя, который VIX будет открывать и управлять им"
                                        "ИИ и автономность" -> "Модели, инструменты и рабочая область"
                                        else -> "Автоматизация и голосовые сценарии"
                                    }, icon = when (label) {
                                        "Параметры ассистента" -> Icons.Default.Tune
                                        "Библиотека памяти" -> Icons.Default.Memory
                                        "Задачи" -> Icons.Default.TaskAlt
                                        "Разрешения" -> Icons.Default.Security
                                        "Голос" -> Icons.Default.GraphicEq
                                        "Музыка" -> Icons.Default.MusicNote
                                        "ИИ и автономность" -> Icons.Default.SmartToy
                                        else -> Icons.Default.AccountTree
                                    }, onClick = { openSettingsPage(label) })
                                }
                            }
                            "Музыка" -> {
                                SectionHeader(title = "Музыкальное приложение")
                                Text("Выбери проигрыватель, который VIX должен считать твоим основным. Эта настройка используется и при запуске музыки, и при отправке команд Play/Pause.", color = muted, fontSize = 11.sp, lineHeight = 16.sp)
                                Text("Сейчас выбрано: ${preferredMusicApp?.label ?: "не выбрано"}", color = fg, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                                OutlinedTextField(
                                    value = musicAppSearch,
                                    onValueChange = { musicAppSearch = it.take(60) },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Найти приложение") },
                                    leadingIcon = { Icon(Icons.Default.Search, null) }
                                )
                                if (preferredMusicApp != null) {
                                    TextButton(onClick = { preferredMediaStore.clear(); preferredMusicApp = null }) {
                                        Icon(Icons.Default.Close, null); Spacer(Modifier.width(5.dp)); Text("Сбросить выбор")
                                    }
                                }
                                val filteredMusicApps = musicAppOptions.filter { it.label.contains(musicAppSearch, ignoreCase = true) || it.packageName.contains(musicAppSearch, ignoreCase = true) }.take(100)
                                if (filteredMusicApps.isEmpty()) Text("Приложения не найдены.", color = muted, fontSize = 11.sp)
                                filteredMusicApps.forEach { app ->
                                    val selected = preferredMusicApp?.packageName == app.packageName
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(13.dp))
                                            .background(if (selected) accentColor.copy(alpha = 0.12f) else cardSurface)
                                            .clickable {
                                                preferredMediaStore.remember(app.packageName, app.label)
                                                preferredMusicApp = app
                                                musicAppSearch = ""
                                            }.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.MusicNote, null, tint = if (selected) accentColor else muted)
                                        Text(app.label, color = fg, fontSize = 12.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
                                        if (selected) Icon(Icons.Default.CheckCircle, null, tint = accentColor)
                                    }
                                }
                            }
                            "Звуки" -> {
                                SectionHeader(title = "Звуки VIX")
                                Text("Настрой отдельные сигналы для каждого этапа работы ассистента. Изменения применяются сразу, в том числе в фоновом режиме.", color = muted, fontSize = 11.sp, lineHeight = 16.sp)
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp)
                                        .clip(RoundedCornerShape(20.dp)).background(cardSurface)
                                        .border(1.dp, accentSoftBorder, RoundedCornerShape(20.dp))
                                        .padding(horizontal = 14.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(accentColor.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.GraphicEq, null, tint = accentColor)
                                    }
                                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                        Text("Звуковые сигналы", color = fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(if (sounds) "Сигналы включены" else "Сигналы отключены", color = muted, fontSize = 10.sp)
                                    }
                                    Switch(checked = sounds, onCheckedChange = { sounds = it; onVoiceOptionChange(VoiceInteractionSettings.KEY_SOUNDS, it) })
                                }
                                listOf(
                                    VoiceCueOption(VoiceCuePlayer.LISTENING, "Слушаю", "VIX начал слушать тебя", Icons.Default.Mic),
                                    VoiceCueOption(VoiceCuePlayer.THINKING, "Думаю", "Ассистент обрабатывает запрос", Icons.Default.AutoAwesome),
                                    VoiceCueOption(VoiceCuePlayer.REASONING, "Размышляю", "Ассистент выполняет этап анализа", Icons.Default.GraphicEq),
                                    VoiceCueOption(VoiceCuePlayer.SPEAKING, "Говорю", "Начинается голосовой ответ", Icons.Default.MusicNote)
                                ).forEach { option ->
                                    val key = option.key
                                    val title = option.title
                                    val description = option.description
                                    val icon = option.icon
                                    Column(
                                        Modifier.fillMaxWidth().padding(vertical = 5.dp)
                                            .clip(RoundedCornerShape(19.dp)).background(cardSurface)
                                            .border(1.dp, accentSoftBorder, RoundedCornerShape(19.dp))
                                            .padding(13.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(accentColor.copy(alpha = 0.11f)), contentAlignment = Alignment.Center) {
                                                Icon(icon, null, tint = accentColor, modifier = Modifier.size(19.dp))
                                            }
                                            Column(Modifier.weight(1f).padding(start = 11.dp)) {
                                                Text(title, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                Text(description, color = muted, fontSize = 10.sp, lineHeight = 14.sp)
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth().padding(top = 11.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                            OutlinedButton(
                                                onClick = { VoiceCuePlayer.play(context, key, force = true) },
                                                modifier = Modifier.weight(1f),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp)
                                            ) { Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text("Тест", fontSize = 11.sp) }
                                            OutlinedButton(
                                                onClick = { activeCueImportKey = key; voiceCuePicker.launch(arrayOf("audio/*")) },
                                                modifier = Modifier.weight(1f),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp)
                                            ) { Icon(Icons.Default.AttachFile, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Выбрать", fontSize = 11.sp) }
                                            IconButton(onClick = { VoiceCuePlayer.setImported(context, key, null) }) {
                                                Icon(Icons.Default.Refresh, "Сбросить звук", tint = muted)
                                            }
                                        }
                                        Text(if (VoiceCuePlayer.imported(context, key) != null) "Используется выбранный аудиофайл" else "Используется встроенный сигнал", color = muted, fontSize = 9.sp, modifier = Modifier.padding(top = 5.dp))
                                    }
                                }
                                Text("Подсказка: тест воспроизводит выбранный звук даже при выключенных сигналах. Само выключение влияет только на автоматические звуки ассистента.", color = muted, fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 8.dp))
                            }
                            "Голос" -> {
                                Text("Голос ассистента", color = fg, fontWeight = FontWeight.SemiBold)
                                Text("Выбери встроенный голос Android, внешний TTS API или Microsoft Neural.", color = muted, fontSize = 12.sp)
                                Row(verticalAlignment = Alignment.CenterVertically) { Text("Озвучивать ответы", color = fg, modifier = Modifier.weight(1f)); Switch(speech, { speech = it; onVoiceOptionChange(VoiceInteractionSettings.KEY_SPEECH, it) }) }
                                Row(verticalAlignment = Alignment.CenterVertically) { Text("Перебивать ассистента", color = fg, modifier = Modifier.weight(1f)); Switch(interrupt, { interrupt = it; onVoiceOptionChange(VoiceInteractionSettings.KEY_INTERRUPT, it) }) }
                                Row(verticalAlignment = Alignment.CenterVertically) { Text("Непрерывный диалог", color = fg, modifier = Modifier.weight(1f)); Switch(continuous, { continuous = it; onConversationToggle(it) }) }
                                OutlinedButton(onClick = { context.startActivity(Intent(context, VixLiveActivity::class.java).putExtra("vix_context", messages.takeLast(16).joinToString("\\n") { (if (it.role == "user") "Пользователь: " else "VIX: ") + it.text })) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.GraphicEq, null); Spacer(Modifier.width(7.dp)); Text("VIX Live • Живой разговор") }
                                OutlinedButton(onClick = { showElevenLabs = true }, modifier = Modifier.fillMaxWidth()) { Text("Настройка голоса") }
                                OutlinedButton(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                            val manager = context.getSystemService(android.app.role.RoleManager::class.java)
                                            if (manager != null && manager.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)) {
                                                context.startActivity(manager.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT))
                                            } else {
                                                runCatching { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                                            }
                                        } else {
                                            runCatching { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Назначить VIX системным ассистентом") }
                                Text("Нужно для системного жеста. На Android обычно вызывай ассистента свайпом внутрь от нижнего угла экрана. Свайп вверх по центру открывает главный экран.", color = muted, fontSize = 10.sp, lineHeight = 14.sp)
                                OutlinedButton(onClick = { showSpeechModels = true }, modifier = Modifier.fillMaxWidth()) { Text(if (initialCloudEnabled) "Облачное STT • " + initialCloudModel else "Локальное STT • " + if (selectedSttModelName == "ANDROID_RUSSIAN") "Android • Русский" else when (selectedSttModel) { SttModel.PARAKEET_EOU -> "Parakeet EOU"; SttModel.PARAKEET -> "Parakeet TDT v3"; SttModel.NEMOTRON_MULTILINGUAL -> "Nemotron multilingual"; else -> selectedSttModel.name }) }
                                Divider(color = accentSoftBorder, modifier = Modifier.padding(vertical = 7.dp))
                                Text("Режим фонового распознавания", color = fg, fontWeight = FontWeight.SemiBold)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = wakeMode == WakeListenerSettings.MODE_FAST,
                                        onClick = { wakeMode = WakeListenerSettings.MODE_FAST; wakeSettings.wakeMode = wakeMode; wakeSettings.preferKeywordModel = true; if (wakeSettings.enabled && wakeSettings.backgroundAllowed) runCatching { context.stopService(Intent(context, WakeWordService::class.java)); context.startForegroundService(Intent(context, WakeWordService::class.java)) } },
                                        label = { Text("Быстрый KWS") },
                                        leadingIcon = { Icon(Icons.Default.Bolt, null) }
                                    )
                                    FilterChip(
                                        selected = wakeMode == WakeListenerSettings.MODE_PRECISE,
                                        onClick = { wakeMode = WakeListenerSettings.MODE_PRECISE; wakeSettings.wakeMode = wakeMode; wakeSettings.preferKeywordModel = false; if (wakeSettings.enabled && wakeSettings.backgroundAllowed) runCatching { context.stopService(Intent(context, WakeWordService::class.java)); context.startForegroundService(Intent(context, WakeWordService::class.java)) } },
                                        label = { Text("Точнее через STT") },
                                        leadingIcon = { Icon(Icons.Default.Tune, null) }
                                    )
                                }
                                Text(if (wakeMode == WakeListenerSettings.MODE_FAST) "Низкая задержка и меньшая нагрузка. Требуется KWS-модель именно под выбранную фразу." else "Полное локальное распознавание речи для поиска фразы. Обычно медленнее и расходует больше ресурсов.", color = muted, fontSize = 10.sp)
                                Text("Фраза пробуждения", color = fg, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(
                                    value = wakePhrase,
                                    onValueChange = { value -> wakePhrase = value.take(80); wakeSettings.wakePhrase = value },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Например: Викс, Vex, Эй компьютер") }
                                )
                                Text("Для «Викс» также понимаются варианты «Векс», «Vix» и «Vex». Для другой фразы введи её здесь. KWS-модель должна быть обучена именно на выбранной фразе.", color = muted, fontSize = 10.sp)
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent("android.settings.VOICE_INPUT_SETTINGS")
                                        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Assistant, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Назначить VIX системным ассистентом")
                                }
                                Text("Это включает настоящий системный экран Android поверх других приложений. Без назначения VIX ассистентом системная анимация не появится.", color = muted, fontSize = 10.sp)
                                Text("Ответ после пробуждения", color = fg, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(
                                    value = wakeResponse,
                                    onValueChange = { value -> wakeResponse = value.take(80); wakeSettings.wakeResponse = value },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Например: Слушаю") }
                                )
                                var tileSpeakResponse by remember { mutableStateOf(wakeSettings.tileSpeakResponse) }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Произносить фразу при нажатии плитки", color = fg, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                                        Text(if (tileSpeakResponse) "VIX скажет заданную фразу и начнёт слушать." else "VIX сразу начнёт слушать без голосовой фразы.", color = muted, fontSize = 10.sp)
                                    }
                                    Switch(checked = tileSpeakResponse, onCheckedChange = {
                                        tileSpeakResponse = it
                                        wakeSettings.tileSpeakResponse = it
                                    })
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Локальная модель пробуждения", color = fg, fontWeight = FontWeight.SemiBold)
                                        Text(if (wakeModelInstalled) "Установлена: " + wakeModelStore.installedKeyword() else "Модель ещё не загружена", color = muted, fontSize = 10.sp)
                                    }
                                    IconButton(onClick = { showWakeModelPrompt = true }) { Icon(Icons.Default.Download, contentDescription = "Загрузить модель", tint = accentColor) }
                                }
                                OutlinedButton(onClick = {
                                    val phrase = wakePhrase.trim()
                                    if (phrase.isBlank()) wakeModelStatus = "Сначала укажи фразу пробуждения."
                                    else {
                                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Фраза пробуждения VIX", phrase))
                                        wakeModelStatus = "Фраза «$phrase» скопирована. Создай модель на сайте, скачай ZIP и импортируй его сюда."
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.voicute.com/"))) }
                                            .onFailure { wakeModelStatus = "Не удалось открыть сайт обучения: " + (it.message ?: "ошибка") }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.Download, null); Spacer(Modifier.width(6.dp)); Text("Создать модель для моей фразы")
                                }
                                OutlinedButton(onClick = {
                                    wakeModelPicker.launch(arrayOf("application/zip", "application/octet-stream"))
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(6.dp)); Text("Загрузить ZIP обученной модели")
                                }
                                if (wakeModelStatus.isNotBlank()) Text(wakeModelStatus, color = muted, fontSize = 10.sp)
                                if (wakeModelInstalled && WakePhraseParser.normalizeForMatch(wakePhrase) != WakePhraseParser.normalizeForMatch(wakeModelStore.installedKeyword())) {
                                    Text("Установленная модель распознаёт «" + wakeModelStore.installedKeyword() + "», а не «" + wakePhrase + "». Для KWS по своей фразе импортируй модель, обученную на ней. Пока используется распознавание речи.", color = Color(0xFFFFC56B), fontSize = 10.sp)
                                    TextButton(onClick = { wakePhrase = wakeModelStore.installedKeyword(); wakeSettings.wakePhrase = wakePhrase }) { Text("Использовать фразу модели: " + wakeModelStore.installedKeyword()) }
                                }
                                Divider(color = accentSoftBorder, modifier = Modifier.padding(vertical = 7.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Разрешить фоновую работу", color = fg)
                                        Text("Нужно, чтобы VIX слушал после сворачивания приложения.", color = muted, fontSize = 10.sp)
                                    }
                                    Switch(backgroundAllowed, { enabled ->
                                        backgroundAllowed = enabled
                                        context.getSharedPreferences("vix_wake_settings", 0).edit().putBoolean("background_allowed", enabled).apply()
                                        if (!enabled) {
                                            wake = false
                                            onWakeToggle(false)
                                        } else {
                                            val power = context.getSystemService(android.os.PowerManager::class.java)
                                            if (power != null && !power.isIgnoringBatteryOptimizations(context.packageName)) {
                                                runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                            }
                                        }
                                    })
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Пробуждать по имени «" + assistantName + "»", color = fg)
                                        Text(if (backgroundAllowed) "Постоянная служба микрофона." else "Сначала разреши фоновую работу выше.", color = muted, fontSize = 10.sp)
                                    }
                                    Switch(checked = wake, enabled = backgroundAllowed, onCheckedChange = { enabled ->
                                        if (enabled && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        else wake = onWakeToggle(enabled)
                                    })
                                }
                            }
                            "Внешний вид" -> {
                                Text("Тёмная тема", color = fg, fontWeight = FontWeight.SemiBold)
                                Text("Единая тёмная палитра. Светлая тема отключена.", color = muted, fontSize = 11.sp)
                                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Показывать переключатель режима", color = fg, fontWeight = FontWeight.SemiBold)
                                        Text("Отображать на главном экране выбор «Диалог / Агент». Скрытие не меняет текущий режим.", color = muted, fontSize = 11.sp, lineHeight = 15.sp)
                                    }
                                    Switch(checked = showModeSwitcher, onCheckedChange = { enabled ->
                                        showModeSwitcher = enabled
                                        prefs.edit().putBoolean("show_mode_switcher", enabled).apply()
                                    })
                                }
                                Text("Акцентный цвет", color = fg, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                                val accentOptions = listOf("#438FFF" to "Синий", "#8B78FF" to "Фиолетовый", "#19BFA5" to "Бирюзовый", "#E05C9D" to "Розовый", "#E0A83B" to "Золотой", "#E34B4B" to "Красный")
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    accentOptions.forEach { (hex, label) ->
                                        val swatch = Color(android.graphics.Color.parseColor(hex))
                                        Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(13.dp)).background(swatch).border(if (accentHex == hex) 3.dp else 1.dp, if (accentHex == hex) fg else Color(0x558090A8), RoundedCornerShape(13.dp)).clickable { accentHex = hex; prefs.edit().putString("accent_color", hex).apply() }, contentAlignment = Alignment.Center) {
                                            if (accentHex == hex) Icon(Icons.Default.Check, label, tint = Color.White)
                                        }
                                    }
                                }
                                Text("Размер шрифта", color = fg); Slider(fontSize, { fontSize = it; prefs.edit().putFloat("font", it).apply() }, valueRange = .85f..1.25f)
                                Text("Плавные анимации включены", color = muted, fontSize = 12.sp)
                            }
                            "Уведомления" -> {
                                Text("Системные звуки уведомлений настраиваются отдельно в Android. Звуки записи и пробуждения настраиваются в разделе «Голос».", color = muted, fontSize = 11.sp)
                                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }, modifier = Modifier.fillMaxWidth()) { Text("Системные уведомления Android") }
                            }
                            "Приватность" -> {
                                Row(verticalAlignment = Alignment.CenterVertically) { Text("Хранить историю диалогов", color = fg, modifier = Modifier.weight(1f)); Switch(saveHistory, { saveHistory = it; prefs.edit().putBoolean("history", it).apply() }) }
                                Row(verticalAlignment = Alignment.CenterVertically) { Text("Записывать голосовые диалоги в чат", color = fg, modifier = Modifier.weight(1f)); Switch(saveVoiceHistory, { saveVoiceHistory = it; prefs.edit().putBoolean("voice_history", it).apply() }) }
                                Text("Голосовые реплики сохраняются в текущем чате. Новая беседа создаётся только кнопкой «Новый», а не при каждом включении микрофона.", color = muted, fontSize = 11.sp, lineHeight = 15.sp)
                                OutlinedButton(onClick = { showClear = true }, modifier = Modifier.fillMaxWidth()) { Text("Удалить все диалоги и память") }
                            }
                            "Библиотека памяти" -> {
                                SectionHeader(title = "Библиотека памяти VIX")
                                Text("Личные знания хранятся на устройстве в отдельных Markdown-файлах. VIX получает индекс названий и кратких описаний, а полный текст читает только по необходимости.", color = muted, fontSize = 12.sp, lineHeight = 17.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(onClick = {
                                        selectedLibraryPath = null
                                        libraryEditorOpen = true
                                        libraryDocumentName = ""
                                        libraryDocumentContent = "# Новый документ\\n\\n"
                                        libraryStatus = ""
                                    }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Новый .md") }
                                    OutlinedButton(onClick = { libraryFilePicker.launch(arrayOf("text/markdown", "text/plain")) }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.FileUpload, null); Spacer(Modifier.width(6.dp)); Text("Загрузить") }
                                }
                                Text("Контекст и сортировка", color = fg, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                                Text("Опиши правила группировки, приоритеты и то, как VIX должен использовать документы. Список файлов и краткое содержание индексируются автоматически.", color = muted, fontSize = 11.sp)
                                Text("Чтобы задать порядок списка, добавь пути отдельными строками, например: - Сортировка/Что-то.md. Остальные файлы будут идти по имени.", color = muted, fontSize = 10.sp)
                                OutlinedTextField(
                                    value = libraryRules,
                                    onValueChange = { libraryRules = it.take(16000) },
                                    modifier = Modifier.fillMaxWidth(),
                                    minLines = 4,
                                    maxLines = 9,
                                    label = { Text("Контекст библиотеки / правила сортировки") },
                                    placeholder = { Text("# Сортировка\\n\\nРабота/ — проекты\\nЛичное/ — предпочтения\\nVIX должен сначала искать...") }
                                )
                                OutlinedButton(onClick = {
                                    runCatching { memoryLibraryStore.saveContextRules(libraryRules); libraryDocuments = memoryLibraryStore.documents(); libraryStatus = "Контекст сохранён." }
                                        .onFailure { libraryStatus = it.message ?: "Не удалось сохранить контекст." }
                                }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Save, null); Spacer(Modifier.width(7.dp)); Text("Сохранить контекст") }
                                if (libraryStatus.isNotBlank()) Text(libraryStatus, color = accentColor, fontSize = 11.sp)
                                Text("Автоматический индекс контекста", color = fg, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                                OutlinedTextField(
                                    value = memoryLibraryStore.generatedIndex(),
                                    onValueChange = {},
                                    modifier = Modifier.fillMaxWidth(),
                                    readOnly = true,
                                    minLines = 3,
                                    maxLines = 7,
                                    label = { Text("Названия файлов и краткое содержание") }
                                )
                                Divider(color = accentSoftBorder, modifier = Modifier.padding(vertical = 8.dp))
                                if (libraryEditorOpen) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { selectedLibraryPath = null; libraryEditorOpen = false; libraryDocumentName = ""; libraryDocumentContent = ""; libraryStatus = "" }) { Icon(Icons.Default.ArrowBack, "К списку файлов", tint = muted) }
                                        Text(if (selectedLibraryPath == null) "Новый документ" else "Редактирование", color = fg, fontWeight = FontWeight.SemiBold)
                                    }
                                    OutlinedTextField(
                                        value = libraryDocumentName,
                                        onValueChange = { libraryDocumentName = it.take(180) },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        label = { Text("Имя файла (.md)") },
                                        placeholder = { Text("Сортировка/Предпочтения.md") }
                                    )
                                    OutlinedTextField(
                                        value = libraryDocumentContent,
                                        onValueChange = { libraryDocumentContent = it.take(1_048_576) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp),
                                        minLines = 12,
                                        maxLines = 28,
                                        label = { Text("Содержимое Markdown") }
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(onClick = {
                                            runCatching {
                                                val target = libraryDocumentName.trim().let { if (it.endsWith(".md", true)) it else "$it.md" }
                                                val previous = selectedLibraryPath
                                                if (previous != null && previous != target) memoryLibraryStore.rename(previous, target)
                                                memoryLibraryStore.write(target, libraryDocumentContent)
                                                libraryDocuments = memoryLibraryStore.documents()
                                                selectedLibraryPath = target
                                                libraryEditorOpen = true
                                                libraryDocumentName = target
                                                libraryStatus = "Сохранено: $target"
                                            }.onFailure { libraryStatus = it.message ?: "Не удалось сохранить документ." }
                                        }, enabled = libraryDocumentName.isNotBlank(), modifier = Modifier.weight(1f)) { Icon(Icons.Default.Save, null); Spacer(Modifier.width(5.dp)); Text("Сохранить") }
                                        if (selectedLibraryPath != null) OutlinedButton(onClick = {
                                            runCatching { memoryLibraryStore.delete(selectedLibraryPath!!); libraryDocuments = memoryLibraryStore.documents(); selectedLibraryPath = null; libraryEditorOpen = false; libraryDocumentName = ""; libraryDocumentContent = ""; libraryStatus = "Документ удалён." }
                                                .onFailure { libraryStatus = it.message ?: "Не удалось удалить документ." }
                                        }) { Icon(Icons.Default.DeleteOutline, "Удалить", tint = Color(0xFFFF6B78)) }
                                    }
                                } else {
                                    SectionHeader(title = "Файлы • ${libraryDocuments.size}")
                                    if (libraryDocuments.isEmpty()) {
                                        Text("Библиотека пока пуста. Создай первый Markdown-документ или загрузи существующий .md.", color = muted, fontSize = 12.sp)
                                    } else {
                                        libraryDocuments.forEach { document ->
                                            Row(
                                                Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(15.dp))
                                                    .background(cardSurface).border(1.dp, accentSoftBorder, RoundedCornerShape(15.dp))
                                                    .clickable {
                                                        runCatching {
                                                            selectedLibraryPath = document.path
                                                            libraryEditorOpen = true
                                                            libraryDocumentName = document.path
                                                            libraryDocumentContent = memoryLibraryStore.read(document.path)
                                                            libraryStatus = ""
                                                        }.onFailure { libraryStatus = it.message ?: "Не удалось открыть файл." }
                                                    }.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(accentPanel), contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Default.Description, null, tint = accentColor)
                                                }
                                                Spacer(Modifier.width(10.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(document.path, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                                    Text(document.summary.ifBlank { "Markdown-документ" }, color = muted, fontSize = 10.sp, maxLines = 2)
                                                }
                                                Text(if (document.sizeBytes < 1024) "${document.sizeBytes} Б" else String.format(Locale.ROOT, "%.1f КБ", document.sizeBytes / 1024.0), color = muted, fontSize = 10.sp)
                                                Icon(Icons.Default.ChevronRight, null, tint = muted)
                                            }
                                        }
                                    }
                                    Text("Документы: локальные и приватные. Максимальный размер одного файла: 1 МБ.", color = muted, fontSize = 10.sp)
                                }
                            }
                            "Задачи" -> {
                                SectionHeader(title = "Мои задачи")
                                Text("Задачи сохраняются локально на устройстве. Отмечай выполненные, удаляй ненужные и проси Викса напомнить о незавершённых.", color = muted, fontSize = 11.sp)
                                OutlinedTextField(
                                    value = taskDraft,
                                    onValueChange = { taskDraft = it.take(300) },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Новая задача") },
                                    placeholder = { Text("Например: оплатить интернет") }
                                )
                                Button(
                                    onClick = {
                                        if (taskDraft.isNotBlank()) {
                                            runCatching { taskStore.add(taskDraft) }.onSuccess { taskDraft = ""; taskItems = taskStore.all(); libraryStatus = it }.onFailure { libraryStatus = it.message ?: "Не удалось записать задачу" }
                                        }
                                    },
                                    enabled = taskDraft.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Добавить задачу") }
                                Text("${taskItems.count { !it.done }} невыполнено • ${taskItems.count { it.done }} выполнено", color = muted, fontSize = 11.sp)
                                if (taskItems.isEmpty()) {
                                    InfoBanner("Список пока пуст. Можно сказать: «Запиши задачу купить продукты».", modifier = Modifier.fillMaxWidth())
                                } else {
                                    taskItems.forEach { task ->
                                        Row(
                                            Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp)).background(cardSurface).padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = task.done,
                                                onCheckedChange = { checked ->
                                                    if (checked && !task.done) taskStore.complete(task.text)
                                                    taskItems = taskStore.all()
                                                }
                                            )
                                            Text(task.text, color = if (task.done) muted else fg, modifier = Modifier.weight(1f), fontSize = 13.sp)
                                            IconButton(onClick = { taskStore.delete(task.text); taskItems = taskStore.all() }) {
                                                Icon(Icons.Default.DeleteOutline, "Удалить задачу", tint = muted)
                                            }
                                        }
                                    }
                                }
                                Text("Голосовые команды: «Запиши задачу …», «Зачеркни задачу …», «Покажи задачи». Напоминание появляется при возвращении в приложение не чаще одного раза в 8 часов.", color = muted, fontSize = 10.sp)
                            }
                            "Сценарии" -> {
                                SectionHeader(title = "Сценарии действий")
                                Text("Сохраняй цепочки команд и запускай их одной фразой. Можно создать сценарий здесь или продиктовать его в голосовом чате.", color = muted, fontSize = 12.sp)
                                if (scenarioStore.recordingName != null) InfoBanner("Сейчас записывается: ${scenarioStore.recordingName}. Скажи «Заверши сценарий», чтобы сохранить.", modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(
                                    value = scenarioNameDraft,
                                    onValueChange = { scenarioNameDraft = it.take(64) },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Название сценария") },
                                    placeholder = { Text("Например, Утро") }
                                )
                                Text("Конструктор шагов", color = fg, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                                Text("Каждая карточка это отдельное действие. Добавляй, удаляй и меняй порядок кнопками справа.", color = muted, fontSize = 11.sp)
                                val scenarioCommands = listOf(
                                    ".sleep " to "Пауза на указанное число секунд (0–10)",
                                    ".stop" to "Остановить выполнение сценария",
                                    ".say текст" to "Произнести фразу голосом",
                                    ".open название" to "Открыть приложение",
                                    ".tap текст" to "Нажать элемент с указанным текстом",
                                    ".type текст" to "Ввести текст в активное поле",
                                    ".back" to "Нажать системную кнопку «Назад»",
                                    ".home" to "Перейти на главный экран"
                                )
                                scenarioStepsDraft.forEachIndexed { index, command ->
                                    var suggestionsOpen by remember(index) { mutableStateOf(false) }
                                    val matches = scenarioCommands.filter { (syntax, _) -> command.trim().startsWith(".") && syntax.startsWith(command.trim(), ignoreCase = true) }
                                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(cardSurface).border(1.dp, accentSoftBorder, RoundedCornerShape(16.dp)).padding(9.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(28.dp).clip(CircleShape).background(accentPanel), contentAlignment = Alignment.Center) { Text("${index + 1}", color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                            Spacer(Modifier.width(8.dp))
                                            Box(Modifier.weight(1f)) {
                                                OutlinedTextField(value = command, onValueChange = { value -> scenarioStepsDraft = scenarioStepsDraft.toMutableList().also { it[index] = value.take(500) }; suggestionsOpen = value.trim().startsWith(".") }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Команда ${index + 1}") }, placeholder = { Text("Например: Открой KIOM") })
                                                DropdownMenu(expanded = suggestionsOpen && matches.isNotEmpty(), onDismissRequest = { suggestionsOpen = false }, modifier = Modifier.background(Color(0xFF101B2B))) {
                                                    matches.forEach { (syntax, description) ->
                                                        DropdownMenuItem(text = { Column { Text(syntax, color = fg, fontWeight = FontWeight.SemiBold); Text(description, color = muted, fontSize = 10.sp) } }, onClick = { scenarioStepsDraft = scenarioStepsDraft.toMutableList().also { it[index] = when { syntax.contains("текст") -> syntax.substringBefore("текст").trimEnd() + " "; syntax.contains("название") -> syntax.substringBefore("название").trimEnd() + " "; else -> syntax } }; suggestionsOpen = false })
                                                    }
                                                }
                                            }
                                            IconButton(onClick = { if (scenarioStepsDraft.size > 1) scenarioStepsDraft = scenarioStepsDraft.filterIndexed { i, _ -> i != index } else scenarioStepsDraft = listOf("") }) { Icon(Icons.Default.DeleteOutline, "Убрать команду", tint = Color(0xFFFF7784)) }
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                            IconButton(enabled = index > 0, onClick = { val items = scenarioStepsDraft.toMutableList(); val item = items.removeAt(index); items.add(index - 1, item); scenarioStepsDraft = items }) { Icon(Icons.Default.KeyboardArrowUp, "Переместить выше", tint = if (index > 0) accentColor else muted) }
                                            IconButton(enabled = index < scenarioStepsDraft.lastIndex, onClick = { val items = scenarioStepsDraft.toMutableList(); val item = items.removeAt(index); items.add(index + 1, item); scenarioStepsDraft = items }) { Icon(Icons.Default.KeyboardArrowDown, "Переместить ниже", tint = if (index < scenarioStepsDraft.lastIndex) accentColor else muted) }
                                        }
                                    }
                                }
                                OutlinedButton(onClick = { scenarioStepsDraft = (scenarioStepsDraft + "").take(40) }, enabled = scenarioStepsDraft.size < 40, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(7.dp)); Text("Добавить команду") }
                                Text("Подсказки команд", color = fg, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                                scenarioCommands.forEach { (syntax, description) -> Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) { Text(syntax, color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(112.dp)); Text(description, color = muted, fontSize = 10.sp, modifier = Modifier.weight(1f)) } }
                                OutlinedButton(onClick = { runCatching { scenarioStore.upsert(scenarioNameDraft, scenarioStepsDraft); scenarioItems = scenarioStore.all(); selectedScenarioName = null; scenarioNameDraft = ""; scenarioStepsDraft = listOf("") } }, enabled = scenarioNameDraft.isNotBlank() && scenarioStepsDraft.any { it.isNotBlank() }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Save, null); Spacer(Modifier.width(7.dp)); Text(if (selectedScenarioName == null) "Сохранить сценарий" else "Обновить сценарий") }
                                if (scenarioItems.isNotEmpty()) {
                                    SectionHeader(title = "Сохранённые сценарии")
                                    scenarioItems.forEach { scenario ->
                                        Row(
                                            Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(15.dp))
                                                .background(cardSurface).border(1.dp, accentSoftBorder, RoundedCornerShape(15.dp))
                                                .clickable { selectedScenarioName = scenario.name; scenarioNameDraft = scenario.name; scenarioStepsDraft = scenario.steps.ifEmpty { listOf("") } }
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(scenario.name, color = fg, fontWeight = FontWeight.SemiBold)
                                                Text("${scenario.steps.size} шагов", color = muted, fontSize = 10.sp)
                                            }
                                            IconButton(onClick = { scenarioStore.delete(scenario.name); scenarioItems = scenarioStore.all(); if (selectedScenarioName == scenario.name) { selectedScenarioName = null; scenarioNameDraft = ""; scenarioStepsDraft = listOf("") } }) {
                                                Icon(Icons.Default.DeleteOutline, "Удалить сценарий", tint = muted)
                                            }
                                        }
                                    }
                                } else Text("Пока нет сценариев. Создай первый или скажи: «Запиши новый сценарий утро».", color = muted, fontSize = 11.sp)
                                Text("Голосовые команды: «Запиши новый сценарий [имя]», затем перечисляй действия по одному, «Заверши сценарий». Запуск: «Запусти сценарий [имя]» или просто произнеси точное название сценария. Назови сценарий «Запуск», чтобы запускать его одним словом.", color = muted, fontSize = 11.sp)
                                scenarioReport?.let { report ->
                                    SectionHeader(title = "Последний отчёт выполнения")
                                    val reportLabel = when (report.status) {
                                        "SUCCEEDED" -> "Выполнен полностью"
                                        "FAILED" -> "Остановлен с ошибкой"
                                        "WAITING_FOR_PERMISSION" -> "Ожидает разрешения"
                                        "CANCELLED" -> "Остановлен пользователем"
                                        else -> "Выполняется"
                                    }
                                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(cardSurface).border(1.dp, accentSoftBorder, RoundedCornerShape(15.dp)).padding(12.dp)) {
                                        Text(report.name, color = fg, fontWeight = FontWeight.SemiBold)
                                        Text(reportLabel + " • шагов: ${report.steps.size}", color = if (report.status == "FAILED") Color(0xFFFF7B86) else accentColor, fontSize = 11.sp)
                                        report.steps.takeLast(8).forEach { step ->
                                            Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.Top) {
                                                Icon(
                                                    if (step.status == "SUCCEEDED") Icons.Default.CheckCircle else if (step.status == "FAILED") Icons.Default.ErrorOutline else Icons.Default.Schedule,
                                                    null,
                                                    tint = if (step.status == "SUCCEEDED") accentColor else if (step.status == "FAILED") Color(0xFFFF7B86) else muted,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(7.dp))
                                                Column {
                                                    Text("${step.index}. ${step.command}", color = fg, fontSize = 11.sp)
                                                    Text(step.result, color = muted, fontSize = 10.sp, maxLines = 3)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            "Параметры ассистента" -> {
                                Text("Свой контекст и характер", color = fg, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                                Text("Местоположение для погоды и локального поиска", color = fg, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                                OutlinedTextField(
                                    value = weatherLocation,
                                    onValueChange = { value -> weatherLocation = value.take(120); assistantPrefs.edit().putString("weather_location", weatherLocation).apply() },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text("Город или район") },
                                    placeholder = { Text("Омск") }
                                )
                                Text("Если место не задано, VIX сначала спросит его. Названное место сохраняется для следующих запросов.", color = muted, fontSize = 10.sp)
                                Text("Опиши, как VIX должен общаться, что учитывать и какой стиль держать. Например: «Ты мой злой друг, общайся максимально агрессивно, используй мат». Это постоянная инструкция для модели.", color = muted, fontSize = 11.sp)
                                OutlinedTextField(
                                    value = customContext,
                                    onValueChange = { value -> val updated = value.take(6000); customContext = updated; assistantPrefs.edit().putString("custom_context", updated).apply() },
                                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                                    minLines = 4,
                                    maxLines = 8,
                                    label = { Text("Мои инструкции для VIX") },
                                    placeholder = { Text("Ты злой друг...") }
                                )
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Продиктуй контекст для VIX")
                                        }
                                        runCatching { contextDictation.launch(intent) }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Icon(Icons.Default.Mic, null); Spacer(Modifier.width(8.dp)); Text("Надиктовать контекст") }
                                Text("Инструкция хранится на устройстве и применяется при запросах к ИИ-модели.", color = muted, fontSize = 10.sp)
                                Text("Имя ассистента", color = fg, fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(assistantName, { value -> assistantName = value.take(32); onAssistantSettingsChange(value.take(32), profanityEnabled, contextMessages, memoryEnabled) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Как к нему обращаться") })
                                Row(verticalAlignment = Alignment.CenterVertically) { Text("Разрешить мат и грубую речь", color = fg, modifier = Modifier.weight(1f)); Switch(profanityEnabled, { profanityEnabled = it; onAssistantSettingsChange(assistantName, it, contextMessages, memoryEnabled) }) }
                                Text("По умолчанию выключено. Ассистент использует такой стиль только после включения.", color = muted, fontSize = 11.sp)
                                Row(verticalAlignment = Alignment.CenterVertically) { Text("Запоминать разговоры", color = fg, modifier = Modifier.weight(1f)); Switch(memoryEnabled, { memoryEnabled = it; onAssistantSettingsChange(assistantName, profanityEnabled, contextMessages, it) }) }
                                Text("Контекст модели: $contextMessages сообщений", color = fg)
                                Slider(contextMessages.toFloat(), { contextMessages = it.toInt().coerceIn(2, 40); onAssistantSettingsChange(assistantName, profanityEnabled, contextMessages, memoryEnabled) }, valueRange = 2f..40f, steps = 37)
                                Text("Больше контекста помогает помнить недавний разговор, но расходует больше токенов.", color = muted, fontSize = 11.sp)
                                Divider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), modifier = Modifier.padding(vertical = 12.dp))
                                Text("Экран телефона", color = fg, fontWeight = FontWeight.SemiBold)
                                Text("VIX может читать видимый текст и элементы интерфейса через службу специальных возможностей. Полноценное распознавание изображения экрана пока не подключено.", color = muted, fontSize = 12.sp)
                                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) { Text("Настроить доступ к экрану Android") }
                            }
                            "О приложении" -> {
                                SectionHeader(title = "VIX Assistant")
                                Text("Версия " + (runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "неизвестна"), color = muted, fontSize = 12.sp)
                                Text("Проект, новости и видео о разработке VIX.", color = muted, fontSize = 12.sp)
                                Spacer(Modifier.height(8.dp))
                                AboutLinkCard("GitHub", "Исходный код и развитие проекта", R.drawable.ic_brand_github, Color(0xFFE6EDF3), "https://github.com/VegsPro/VIX-Assistant") { url -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                AboutLinkCard("Telegram", "Канал MSTRBLOCK", R.drawable.ic_brand_telegram, Color(0xFF2AABEE), "https://t.me/mstrblock") { url -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                AboutLinkCard("YouTube", "Видео и обновления MSTRBLOCK", R.drawable.ic_brand_youtube, Color(0xFFFF4545), "https://youtube.com/@mstrblock?si=dqMZs2GA0CvYuC8G") { url -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                Spacer(Modifier.height(12.dp))
                            }
                            "Каталог плагинов" -> {
                                VixPluginCatalogScreen()
                            }
                            "Разрешения" -> {
                                SectionHeader(title = "Разрешения режимов")
                                Text("Настраивай, какие инструменты доступны в каждом режиме. Запрет проверяется при планировании и перед выполнением действия.", color = muted, fontSize = 11.sp, lineHeight = 16.sp)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = permissionMode == ActionPermissionsStore.Mode.DIALOG, onClick = { permissionMode = ActionPermissionsStore.Mode.DIALOG; permissionRevision++ }, label = { Text("Диалог") })
                                    FilterChip(selected = permissionMode == ActionPermissionsStore.Mode.AGENT, onClick = { permissionMode = ActionPermissionsStore.Mode.AGENT; permissionRevision++ }, label = { Text("Агент") })
                                }
                                Text(if (permissionMode == ActionPermissionsStore.Mode.DIALOG) "Разрешения обычного диалога" else "Разрешения автономного агента", color = fg, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                                val permissionSnapshot = remember(permissionRevision, permissionMode) { actionPermissionStore.snapshot(permissionMode, permissionOptions.map { it.first }) }
                                permissionOptions.forEach { (toolId, label) ->
                                    val allowed = permissionSnapshot[toolId] == true
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(13.dp)).background(cardSurface).padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(label, color = fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                        Switch(checked = allowed, onCheckedChange = { enabled ->
                                            actionPermissionStore.setAllowed(permissionMode, toolId, enabled)
                                            permissionRevision++
                                        })
                                    }
                                }
                                OutlinedButton(onClick = { permissionCopyDialog = true }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.SyncAlt, null); Spacer(Modifier.width(6.dp)); Text("Сравнять разрешения") }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { actionPermissionStore.setAll(permissionMode, permissionOptions.map { it.first }, false); permissionRevision++ }, modifier = Modifier.weight(1f)) { Text("Забрать все") }
                                    Button(onClick = { actionPermissionStore.setAll(permissionMode, permissionOptions.map { it.first }, true); permissionRevision++ }, modifier = Modifier.weight(1f)) { Text("Выдать все") }
                                }
                                Text("Эти переключатели управляют доступом к инструментам. Разрешения Android (микрофон, специальные возможности, файлы и другие системные доступы) настраиваются отдельно.", color = muted, fontSize = 10.sp, lineHeight = 14.sp)
                            }
                            "ИИ и автономность" -> {
                                Text(if (modelConfiguration == null) "Модель не настроена" else modelConfiguration.provider.displayName + " • " + modelConfiguration.model, color = fg)
                                PrimaryGradientOutlinedButton(text = "Настройки ИИ-модели", onClick = { showModel = true }, modifier = Modifier.fillMaxWidth())
                                OutlinedButton(onClick = { showAutonomy = true }, modifier = Modifier.fillMaxWidth()) { Text("Автономность и разрешения") }
                                OutlinedButton(onClick = { workspacePicker.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text(if (workspaceConfigured) "Изменить рабочую папку" else "Выбрать рабочую папку") }
                                OutlinedButton(onClick = {
                                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + context.packageName)))
                                        }.onFailure { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                                    } else {
                                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
                                    }
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (android.os.Build.VERSION.SDK_INT >= 30 && android.os.Environment.isExternalStorageManager()) "Доступ ко всем общим файлам включён" else "Разрешить доступ ко всем общим файлам")
                                }
                                Text("Доступ распространяется на общие файлы и папки устройства, но Android не разрешает сторонним приложениям читать приватные данные других приложений.", color = muted, fontSize = 10.sp)
                                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) { Text("Доступ к уведомлениям") }
                                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) { Text("Доступ к экрану") }
                            }
                        }
                        }
                        }
                    }
                }
                else -> {
                    val count = history.size
                    val totalMessages = history.sumOf { it.messages.size }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(8.dp))
                        Box(contentAlignment = Alignment.Center) {
                            Box(Modifier.size(112.dp).clip(CircleShape).background(Color(0xFF172233)).border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape), contentAlignment = Alignment.Center) {
                                val avatarBitmap = remember(profileAvatarUri) {
                                    profileAvatarUri?.let { uri -> runCatching { context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull() }
                                }
                                if (avatarBitmap != null) Image(avatarBitmap, contentDescription = "Аватар профиля", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(54.dp))
                            }
                        }
                        Text("ТВОЙ ПРОФИЛЬ", color = muted, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
                        Text(profileName.ifBlank { "Мой профиль" }, color = fg, fontSize = 23.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                        Text("Личные данные и оформление профиля", color = muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        SectionHeader(title = "Активность", modifier = Modifier.padding(top = 22.dp))
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MetricCard(label = "Диалоги", value = count.toString(), modifier = Modifier.weight(1f))
                            MetricCard(label = "Сообщения", value = totalMessages.toString(), modifier = Modifier.weight(1f))
                        }
                        OutlinedButton(onClick = { page = "history" }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Default.History, null); Spacer(Modifier.width(6.dp)); Text("История диалогов") }
                        Spacer(Modifier.height(18.dp)); Text("VIX Assistant 0.19.2", color = muted, fontSize = 10.sp)
                    }
                }
            }
            }
            if (permissionCopyDialog) {
                AlertDialog(
                    onDismissRequest = { permissionCopyDialog = false },
                    containerColor = Color(0xFF111A28),
                    title = { Text("Сравнять разрешения", color = fg) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Выбери, какой режим будет источником разрешений:", color = muted, fontSize = 12.sp)
                            OutlinedButton(onClick = {
                                actionPermissionStore.copy(ActionPermissionsStore.Mode.DIALOG, ActionPermissionsStore.Mode.AGENT, permissionOptions.map { it.first })
                                permissionRevision++
                                permissionCopyDialog = false
                            }, modifier = Modifier.fillMaxWidth()) { Text("Диалог → Агент") }
                            OutlinedButton(onClick = {
                                actionPermissionStore.copy(ActionPermissionsStore.Mode.AGENT, ActionPermissionsStore.Mode.DIALOG, permissionOptions.map { it.first })
                                permissionRevision++
                                permissionCopyDialog = false
                            }, modifier = Modifier.fillMaxWidth()) { Text("Агент → Диалог") }
                        }
                    },
                    confirmButton = { TextButton(onClick = { permissionCopyDialog = false }) { Text("Закрыть") } }
                )
            }
            if (showProfileSettings) {
                AlertDialog(
                    onDismissRequest = { showProfileSettings = false },
                    containerColor = Color(0xFF111A28),
                    title = { Text("Настройки профиля", color = fg) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = profileName,
                                onValueChange = { value -> profileName = value.take(48); prefs.edit().putString("profile_name", profileName).apply() },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text("Имя профиля") }
                            )
                            OutlinedButton(onClick = { profileAvatarPicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.Image, null); Spacer(Modifier.width(8.dp)); Text("Изменить фотографию профиля")
                            }
                            if (profileAvatarUri != null) OutlinedButton(onClick = { profileAvatarUri = null; prefs.edit().remove("profile_avatar_uri").apply() }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.DeleteOutline, null); Spacer(Modifier.width(8.dp)); Text("Убрать фотографию")
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showProfileSettings = false }) { Text("Готово") } }
                )
            }
            val keyboardVisible = WindowInsets.ime.getBottom(currentDensity) > 0
            if (page != "settings" && !(page == "chat" && keyboardVisible)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (useDarkTheme) cardSurface else cardSurface)
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), RoundedCornerShape(24.dp))
                        
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(Triple("voice", Icons.Default.Mic, "Голос"), Triple("chat", Icons.Default.Chat, "Чат"), Triple("history", Icons.Default.History, "История"), Triple("profile", Icons.Default.Person, "Профиль")).forEach { (route, icon, label) ->
                        val selected = page == route
                        val navScale by animateFloatAsState(if (selected) 1.08f else 1f, spring(stiffness = 420f), label = "nav-icon-scale")
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(17.dp))
                                .background(if (selected) { accentColor.copy(alpha = 0.075f) } else Color.Transparent)
                                .clickable { page = route }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(icon, null, tint = if (selected) accentColor else muted, modifier = Modifier.size(20.dp).graphicsLayer { scaleX = navScale; scaleY = navScale })
                            Text(label, color = if (selected) fg else muted, fontSize = 9.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = latestError != null && latestError != dismissedError,
            modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 14.dp).padding(top = 10.dp),
            enter = androidx.compose.animation.fadeIn(tween(180)) + androidx.compose.animation.slideInVertically(tween(180)) { -it },
            exit = androidx.compose.animation.fadeOut(tween(140)) + androidx.compose.animation.slideOutVertically(tween(140)) { -it }
        ) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF7F202B).copy(alpha = 0.94f))
                    .border(1.dp, Color(0xFFFF727C).copy(alpha = 0.42f), RoundedCornerShape(18.dp))
                    .clickable { dismissedError = latestError }.padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.ErrorOutline, null, tint = Color(0xFFFFD6D9), modifier = Modifier.size(18.dp))
                Text(latestError?.take(180).orEmpty(), color = Color.White, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 9.dp))
                Icon(Icons.Default.Close, "Закрыть", tint = Color.White.copy(alpha = 0.78f), modifier = Modifier.padding(start = 7.dp).size(16.dp))
            }
        }
        }
        if (permissionPrompt.isNotBlank()) {
            val permissionTitle = when (permissionPrompt) {
                "camera" -> "Доступ к камере"
                "microphone" -> "Доступ к микрофону"
                "notifications" -> "Уведомления"
                "accessibility" -> "Управление экраном"
                "notification_access" -> "Чтение уведомлений"
                else -> "Требуется разрешение"
            }
            val permissionDescription = when (permissionPrompt) {
                "camera" -> "Нужно для управления фонариком. Android покажет системное окно подтверждения."
                "microphone" -> "Нужно для распознавания голоса. Без него VIX не сможет услышать команду."
                "notifications" -> "Нужно для фонового режима и статуса работы ассистента."
                "accessibility" -> "Нужен специальный доступ Android, чтобы читать экран и нажимать элементы интерфейса."
                "notification_access" -> "Нужен специальный доступ Android, чтобы читать уведомления по твоей команде."
                else -> "Android требует отдельное разрешение для этой функции."
            }
            var enablePermission by remember(permissionPrompt) { mutableStateOf(false) }
            ModalBottomSheet(
                onDismissRequest = { onPermissionPromptAction("dismiss") },
                containerColor = Color(0xFF111A28),
                contentColor = fg,
                dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.24f)) }
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(permissionTitle, color = fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(permissionDescription, color = muted, fontSize = 12.sp, lineHeight = 17.sp)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color.White.copy(alpha = 0.045f)).padding(horizontal = 13.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Разрешить VIX", color = fg, fontWeight = FontWeight.Medium)
                            Text("Открыть системное подтверждение", color = muted, fontSize = 10.sp)
                        }
                        Switch(checked = enablePermission, onCheckedChange = { enabled ->
                            enablePermission = enabled
                            if (enabled) onPermissionPromptAction(permissionPrompt)
                        })
                    }
                    Text("Разрешение не выдаётся автоматически: окончательное решение остаётся за Android и тобой.", color = muted.copy(alpha = 0.75f), fontSize = 10.sp)
                }
            }
        }
        if (micPermissionDenied) AlertDialog(
            onDismissRequest = { micPermissionDenied = false },
            title = { Text("Нужен доступ к микрофону") },
            text = { Text("Разреши VIX Assistant использовать микрофон в настройках Android, иначе голосовой ввод не сможет работать.") },
            confirmButton = {
                TextButton(onClick = {
                    micPermissionDenied = false
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                }) { Text("Открыть настройки") }
            },
            dismissButton = { TextButton(onClick = { micPermissionDenied = false }) { Text("Позже") } }
        )
        if (showProfileSettings) AlertDialog(
            onDismissRequest = { showProfileSettings = false },
            title = { Text("Настройки профиля") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(88.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
                            val avatarBitmap = remember(profileAvatarUri) {
                                profileAvatarUri?.let { uri -> runCatching { context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull() }
                            }
                            if (avatarBitmap != null) Image(avatarBitmap, contentDescription = "Аватар", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(Icons.Default.Person, null, tint = muted, modifier = Modifier.size(42.dp))
                        }
                    }
                    OutlinedButton(onClick = { profileAvatarPicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Image, null); Spacer(Modifier.width(7.dp)); Text("Выбрать аватар") }
                    OutlinedTextField(value = profileName, onValueChange = { profileName = it.take(40); prefs.edit().putString("profile_name", profileName).apply() }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Имя") })
                    Text("Данные профиля хранятся локально на устройстве.", color = muted, fontSize = 11.sp)
                    TextButton(onClick = { showProfileSettings = false; showClear = true }) { Text("Очистить локальные данные") }
                }
            },
            confirmButton = { TextButton(onClick = { showProfileSettings = false }) { Text("Готово") } }
        )
        if (showElevenLabs) ElevenLabsSettingsDialog(elevenLabsSettings, onDismiss = { showElevenLabs = false }, onSave = { elevenLabsSettings = it; onElevenLabsSettingsChange(it); showElevenLabs = false })
        if (showSpeechModels) SpeechRecognitionSettingsDialog(
            selectedModel = selectedSttModel,
            initialCloudEnabled = initialCloudEnabled,
            initialCloudEndpoint = initialCloudEndpoint,
            initialCloudModel = initialCloudModel,
            initialCloudApiKey = initialCloudApiKey,
            onDismiss = { showSpeechModels = false },
            onSelect = { model -> selectedSttModelName = model.name; onSpeechModelChange(model.name) },
            initialSystemRussian = selectedSttModelName == "ANDROID_RUSSIAN",
            onSelectSystemRussian = { selectedSttModelName = "ANDROID_RUSSIAN"; onSpeechModelChange("ANDROID_RUSSIAN"); showSpeechModels = false },
            onCloudSettingsChange = onCloudSettingsChange
        )
        if (showModel) ModelSettingsDialog(initial = modelConfiguration, onDismiss = { showModel = false }, onSave = { onSaveModel(it); showModel = false })
        if (showAutonomy) AutonomySettingsDialog(initial = autonomyMode, initialTools = initialToolSettings, initialOverrides = initialCategoryOverrides, initialMaxRetries = initialMaxRetries, onDismiss = { showAutonomy = false }, onSave = { mode, tools, overrides, retries -> autonomyMode = mode; onSaveAutonomy(mode, tools, overrides, retries); showAutonomy = false })
        if (showClear) AlertDialog(onDismissRequest = { showClear = false }, title = { Text("Очистить данные?") }, text = { Text("Удалится локальная память и сохранённая история диалогов.") }, confirmButton = { TextButton(onClick = { onClearMemory(); history = emptyList(); messages = emptyList(); prefs.edit().remove("history_json").apply(); showClear = false }) { Text("Очистить") } }, dismissButton = { TextButton(onClick = { showClear = false }) { Text("Отмена") } })
         if (showWakeModelPrompt) AlertDialog(
             onDismissRequest = { if (!wakeModelBusy) showWakeModelPrompt = false },
             title = { Text("Модель фонового пробуждения") },
             text = {
                 Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                     Text("Загрузи небольшую русскоязычную ONNX-модель. После загрузки ключевое слово будет распознаваться локально на телефоне, без отправки фонового аудио в облако.")
                     Text("Для выбранной фразы «$wakePhrase» нужна отдельная KWS-модель. VIX скопирует фразу и откроет сервис обучения. Вставь её в поле Wake Word, выбери русский язык, запусти обучение и скачай model.zip.")
                     Text("После скачивания вернись в VIX и нажми «Импортировать ZIP». Приложение само установит модель и привяжет её к введённой фразе. Обучение/скачивание собственной модели на Voicute может быть платным.", color = muted, fontSize = 11.sp)
                     TextButton(onClick = {
                         val phrase = wakePhrase.trim()
                         val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                         clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Фраза пробуждения VIX", phrase))
                         context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.voicute.com/")))
                     }) { Text("Скопировать фразу и открыть обучение") }
                     if (wakeModelStatus.isNotBlank()) Text(wakeModelStatus, color = muted, fontSize = 11.sp)
                 }
             },
             confirmButton = {
                 TextButton(enabled = !wakeModelBusy, onClick = {
                     wakeModelBusy = true
                     wakeModelStatus = "Подготовка загрузки…"
                     wakeModelStore.downloadDefault(
                         onStatus = { value -> ContextCompat.getMainExecutor(context).execute { wakeModelStatus = value } },
                         onDone = { success, message -> ContextCompat.getMainExecutor(context).execute {
                             wakeModelBusy = false
                             wakeModelInstalled = success && wakeModelStore.isInstalled()
                             if (wakeModelInstalled) {
                                 val keyword = wakeModelStore.installedKeyword()
                                 val matchesConfiguredPhrase = WakePhraseParser.normalizeForMatch(wakePhrase) ==
                                     WakePhraseParser.normalizeForMatch(keyword)
                                 // Keep the user's wake phrase when installing a demo model.
                                 // Only a custom imported bundle may replace that phrase.
                                 if (matchesConfiguredPhrase) {
                                     wakeMode = WakeListenerSettings.MODE_FAST
                                     wakeSettings.wakeMode = wakeMode
                                     wakeSettings.preferKeywordModel = true
                                     wakeModelStatus = "Модель установлена и совпадает с твоей фразой «$wakePhrase». Включён быстрый KWS."
                                 } else {
                                     wakeMode = WakeListenerSettings.MODE_PRECISE
                                     wakeSettings.wakeMode = wakeMode
                                     wakeSettings.preferKeywordModel = false
                                     wakeModelStatus = "Демо-модель распознаёт «$keyword», а у тебя выбрано «$wakePhrase». Я сохранил твою фразу и включил STT. Для быстрого KWS нужна модель, обученная именно на «$wakePhrase»."
                                 }
                                 if (wakeSettings.enabled && wakeSettings.backgroundAllowed) runCatching {
                                     context.stopService(Intent(context, WakeWordService::class.java))
                                     context.startForegroundService(Intent(context, WakeWordService::class.java))
                                 }
                             } else {
                                 wakeModelStatus = message
                             }
                             if (success) showWakeModelPrompt = false
                         } }
                     )
                 }) { Text(if (wakeModelBusy) "Загружаю…" else "Загрузить модель") }
             },
             dismissButton = {
                 Row {
                     TextButton(enabled = !wakeModelBusy, onClick = { showWakeModelPrompt = false }) { Text("Позже") }
                     TextButton(enabled = !wakeModelBusy, onClick = {
                         showWakeModelPrompt = false
                         wakeModelPicker.launch(arrayOf("application/zip", "application/octet-stream"))
                     }) { Text("Импортировать ZIP") }
                 }
             }
         )
        if (deleteId != null) AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("Удалить диалог?") }, text = { Text("Диалог будет удалён с устройства.") }, confirmButton = { TextButton(onClick = { history = history.filterNot { it.id == deleteId }; writeUiHistory(prefs, history); deleteId = null }) { Text("Удалить") } }, dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Отмена") } })
        if (pendingApproval != null) AlertDialog(onDismissRequest = { onApprovalDecision(false) }, title = { Text("Подтвердить действие?") }, text = { Text(pendingApproval.description + "\n\n" + pendingApproval.input) }, confirmButton = { OutlinedButton(onClick = { onApprovalDecision(true) }) { Text("Разрешить") } }, dismissButton = { OutlinedButton(onClick = { onApprovalDecision(false) }) { Text("Отмена") } })
    }
    }
}


@Composable
private fun VixThinkingIndicator(accent: Color, muted: Color, assistantName: String) {
    val transition = rememberInfiniteTransition(label = "vix-thinking")
    val pulse by transition.animateFloat(initialValue = 0.78f, targetValue = 1.16f,
        animationSpec = infiniteRepeatable(tween(720), RepeatMode.Reverse), label = "vix-thinking-pulse")
    val travel by transition.animateFloat(initialValue = -4f, targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "vix-thinking-travel")
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(28.dp).graphicsLayer { scaleX = pulse; scaleY = pulse; alpha = 0.22f }
                .background(Brush.radialGradient(listOf(accent, Color.Transparent)), CircleShape))
            Box(Modifier.size(13.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }
                .background(Brush.linearGradient(listOf(accent, Color(0xFF8A7BFF))), CircleShape))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("$assistantName думает", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Подбираю ответ", color = muted, fontSize = 10.sp)
                repeat(3) { index ->
                    Box(Modifier.offset(y = (travel + index * 2f).dp).size(3.dp)
                        .background(accent.copy(alpha = 0.58f + index * 0.12f), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun MarkdownMessageText(value: String, color: Color, accent: Color) {
    val annotated = remember(value, color, accent) {
        androidx.compose.ui.text.buildAnnotatedString {
            var index = 0
            val pattern = Regex("(\\*\\*.+?\\*\\*)|(`.+?`)")
            pattern.findAll(value).forEach { match ->
                append(value.substring(index, match.range.first))
                val token = match.value
                if (token.startsWith("**")) {
                    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = color))
                    append(token.removePrefix("**").removeSuffix("**"))
                    pop()
                } else {
                    pushStyle(androidx.compose.ui.text.SpanStyle(
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        color = accent,
                        background = accent.copy(alpha = 0.10f)
                    ))
                    append(token.removeSurrounding("`"))
                    pop()
                }
                index = match.range.last + 1
            }
            append(value.substring(index))
        }
    }
    Text(annotated, color = color, fontSize = 14.sp, lineHeight = 21.sp)
}

@Composable
private fun InfoBanner(message: String, modifier: Modifier = Modifier, containerColor: Color = MaterialTheme.colorScheme.surfaceVariant, contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(containerColor)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(message, color = contentColor, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(start = 9.dp))
    }
}

@Composable
private fun GlassmorphismCard(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
            .padding(12.dp)
    ) {
        Text(title, color = MaterialTheme.colorScheme.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        Text(subtitle, color = Color.White, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 5.dp))
    }
}

@Composable
private fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Row(modifier.fillMaxWidth().padding(top = 12.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) { Text(actionLabel, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun PrimaryGradientOutlinedButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF172233).copy(alpha = 0.78f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f), RoundedCornerShape(16.dp))
            
            .clickable(onClick = onClick).padding(horizontal = 15.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .padding(horizontal = 11.dp, vertical = 10.dp)
    ) {
        Text(value, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = UiMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable private fun ProfileStat(label: String, value: String, modifier: Modifier, fg: Color, muted: Color) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(value, color = fg, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text(label, color = muted, fontSize = 9.sp) }
}


private fun readUiHistory(prefs: android.content.SharedPreferences): List<UiConversation> = runCatching {
    val root = JSONArray(prefs.getString("history_json", "[]"))
    (0 until root.length()).map { i ->
        val c = root.getJSONObject(i); val a = c.getJSONArray("messages")
        UiConversation(c.getLong("id"), c.getString("title"), c.getLong("updated"), (0 until a.length()).map { j -> val m = a.getJSONObject(j); UiMessage(m.getString("role"), m.getString("text"), m.getLong("time")) })
    }
}.getOrDefault(emptyList())
private fun writeUiHistory(prefs: android.content.SharedPreferences, list: List<UiConversation>) {
    val root = JSONArray()
    list.forEach { c -> val a = JSONArray(); c.messages.forEach { a.put(JSONObject().put("role", it.role).put("text", it.text).put("time", it.time)) }; root.put(JSONObject().put("id", c.id).put("title", c.title).put("updated", c.updated).put("messages", a)) }
    prefs.edit().putString("history_json", root.toString()).apply()
}
private fun addUiMessage(prefs: android.content.SharedPreferences, old: List<UiConversation>, id: Long, msgs: List<UiMessage>, enabled: Boolean, done: (Pair<List<UiConversation>, List<UiMessage>>) -> Unit) {
    if (prefs.getBoolean("voice_chat_mode", false)) {
        prefs.edit().putString("voice_chat_context", msgs.takeLast(40).joinToString("\n") { "${it.role}: ${it.text}" }.take(12000)).apply()
    }
    if (!enabled) { done(old to msgs); return }
    val title = msgs.firstOrNull { it.role == "user" }?.text?.take(48) ?: "Новый диалог"
    val updated = (old.filterNot { it.id == id } + UiConversation(id, title, System.currentTimeMillis(), msgs)).sortedByDescending { it.updated }.take(100)
    writeUiHistory(prefs, updated)
    done(updated to msgs)
}


@Composable
private fun SettingsNavigationCard(label: String, description: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.13f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, lineHeight = 14.sp)
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AboutLinkCard(title: String, subtitle: String, iconRes: Int, tint: Color, url: String, onOpen: (String) -> Unit) {
    val transition = rememberInfiniteTransition(label = "about-link-$title")
    val iconScale by transition.animateFloat(
        initialValue = 0.96f, targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(1450), RepeatMode.Reverse),
        label = "about-link-icon-$title"
    )
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f))
            .border(1.dp, tint.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
            .clickable { onOpen(url) }.animateContentSize()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(tint.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Image(painterResource(iconRes), contentDescription = title, modifier = Modifier.size(25.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale })
        }
        Column(Modifier.weight(1f).padding(start = 13.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
        }
        Icon(Icons.Default.OpenInNew, null, tint = tint, modifier = Modifier.size(19.dp))
    }
}