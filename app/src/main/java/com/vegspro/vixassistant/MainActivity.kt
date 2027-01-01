package com.vegspro.vixassistant

import android.Manifest
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.media.MediaPlayer
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vegspro.vixassistant.core.agent.AssistantEngine
import com.vegspro.vixassistant.core.agent.ActionApproval
import com.vegspro.vixassistant.core.agent.PlannedAction
import com.vegspro.vixassistant.core.agent.AgentEvent
import com.vegspro.vixassistant.core.memory.ConversationMemory
import com.vegspro.vixassistant.core.models.ModelConfigStore
import com.vegspro.vixassistant.core.models.ModelConfiguration
import com.vegspro.vixassistant.core.policy.AutonomyMode
import com.vegspro.vixassistant.core.policy.ActionCategory
import com.vegspro.vixassistant.core.policy.ActionPolicy
import com.vegspro.vixassistant.core.policy.AutonomySettingsStore
import com.vegspro.vixassistant.core.workspace.WorkspaceManager
import com.vegspro.vixassistant.core.termux.TermuxTool
import com.vegspro.vixassistant.core.notifications.NotificationHistoryStore
import com.vegspro.vixassistant.core.notifications.VixNotificationListenerService
import com.vegspro.vixassistant.core.tools.LocalCommandExecutor
import java.util.concurrent.Executors
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import com.vegspro.vixassistant.core.voice.WakeWordService
import com.vegspro.vixassistant.core.voice.WakeListenerSettings
import com.vegspro.vixassistant.core.voice.TaskStore
import com.vegspro.vixassistant.core.voice.WakePhraseParser
import com.vegspro.vixassistant.core.voice.VoiceInteractionSettings
import com.vegspro.vixassistant.core.voice.AssistantPreferencesStore
import com.vegspro.vixassistant.core.voice.ElevenLabsSettingsStore
import com.vegspro.vixassistant.core.voice.ElevenLabsTtsClient
import com.vegspro.vixassistant.core.voice.LocalSpeechEngine
import com.vegspro.vixassistant.core.voice.CloudSpeechEngine
import com.vegspro.vixassistant.core.voice.SpeechRecognitionSettingsStore
import audio.soniqo.speech.SttModel

private val Night = Color(0xFF070B14)
private val Panel = Color(0xFF101A2B)
private val Blue = Color(0xFF398BFF)
private val Muted = Color(0xFF91A4C2)

class MainActivity : ComponentActivity() {
    private var recognizer: SpeechRecognizer? = null
    private lateinit var localSpeechEngine: LocalSpeechEngine
    private lateinit var cloudSpeechEngine: CloudSpeechEngine
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var ttsInitializationComplete = false
    private var recognitionErrorRetries = 0
    private var pendingSpeech: String? = null
    private var ttsSpeaking = false
    @Volatile private var speechInterrupted = false
    private var recognitionRequested = false
    private var microphonePermissionPending = false
    @Volatile private var waitingForWakeMicRelease = false
    @Volatile private var textInteractionActive = false
    private var recognitionAttemptId = 0
    private var partialFallbackRunnable: Runnable? = null
    private var lastSpokenText = ""
    private var interruptRecognizerActive = false
    private var interruptMonitorRetries = 0
    private var voiceCuePlayer: MediaPlayer? = null
    private var continuousConversation by mutableStateOf(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val wakeMicReleasedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != WakeWordService.ACTION_MIC_RELEASED || !waitingForWakeMicRelease) return
            waitingForWakeMicRelease = false
            mainHandler.removeCallbacks(wakeMicReleaseTimeout)
            mainHandler.post { startOfflineListening(retry = true) }
        }
    }
    private val wakeMicReleaseTimeout = Runnable {
        if (waitingForWakeMicRelease) {
            waitingForWakeMicRelease = false
            statusText = "Фоновый микрофон не подтвердил освобождение. Повтори активацию."
        }
    }
    private lateinit var executor: LocalCommandExecutor
    private lateinit var engine: AssistantEngine
    private lateinit var modelConfigStore: ModelConfigStore
    private lateinit var autonomySettingsStore: AutonomySettingsStore
    private lateinit var workspaceManager: WorkspaceManager
    private lateinit var wakeSettings: WakeListenerSettings
    private lateinit var voiceSettings: VoiceInteractionSettings
    private lateinit var assistantPreferencesStore: AssistantPreferencesStore
    private lateinit var elevenLabsSettingsStore: ElevenLabsSettingsStore
    private lateinit var speechRecognitionSettingsStore: SpeechRecognitionSettingsStore
    private val elevenLabsClient = ElevenLabsTtsClient()
    private val speechExecutor = Executors.newSingleThreadExecutor()
    private var elevenPlayer: MediaPlayer? = null
    private lateinit var conversationMemory: ConversationMemory
    private lateinit var notificationHistoryStore: NotificationHistoryStore
    private val taskExecutor = Executors.newSingleThreadExecutor()
    private var statusText by mutableStateOf("Готов")
    private var partialTranscript by mutableStateOf("")
    private var responseText by mutableStateOf("Нажми микрофон и скажи, что нужно сделать.")
    private var agentLog by mutableStateOf(listOf<String>())
    private var taskRunning by mutableStateOf(false)
    private var agentMode by mutableStateOf(false)
    private var agentFilePath by mutableStateOf<String?>(null)
    private var pendingTorchCommand: String? = null
    private var permissionPrompt by mutableStateOf("")
    private var pendingPermissionCommand: String? = null
    private var pendingApproval by mutableStateOf<PlannedAction?>(null)
    private var approvalFuture: CompletableFuture<Boolean>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(this, wakeMicReleasedReceiver, IntentFilter(WakeWordService.ACTION_MIC_RELEASED), ContextCompat.RECEIVER_NOT_EXPORTED)
        window.statusBarColor = android.graphics.Color.rgb(11, 23, 48)
        window.navigationBarColor = android.graphics.Color.rgb(5, 8, 15)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) window.decorView.systemUiVisibility = 0
        agentMode = getSharedPreferences("vix_assistant_ui", MODE_PRIVATE).getBoolean("agent_mode", false)
        executor = LocalCommandExecutor(this)
        modelConfigStore = ModelConfigStore(this)
        autonomySettingsStore = AutonomySettingsStore(this)
        workspaceManager = WorkspaceManager(this)
        wakeSettings = WakeListenerSettings(this)
        if (!wakeSettings.backgroundAllowed) wakeSettings.enabled = false
        voiceSettings = VoiceInteractionSettings(this)
        assistantPreferencesStore = AssistantPreferencesStore(this)
        elevenLabsSettingsStore = ElevenLabsSettingsStore(this)
        speechRecognitionSettingsStore = SpeechRecognitionSettingsStore(this)
        continuousConversation = voiceSettings.continuousConversation
        conversationMemory = ConversationMemory(this)
        notificationHistoryStore = NotificationHistoryStore(this)
        engine = AssistantEngine(this, executor, conversationMemory, modelConfigStore, autonomySettingsStore, workspaceManager, TermuxTool(this), notificationHistoryStore, assistantPreferencesStore, ActionApproval(::requestActionApproval), onModelReply = { partial -> runOnUiThread { responseText = partial; statusText = "Модель отвечает..."; VixIslandOverlay.update(this, "THINKING", "Думаю", partial) } }) { event ->
            runOnUiThread {
                if (event.state == AgentEvent.State.SUCCEEDED && event.detail?.startsWith("Сохранено:") == true) {
                    agentFilePath = event.detail.substringAfter("Сохранено:").trim().takeIf { it.isNotBlank() }
                }
                val line = event.state.name + ": " + event.description + (event.detail?.let { " • " + it } ?: "")
                if (agentLog.lastOrNull() != line) agentLog = (agentLog + line).takeLast(8)
                statusText = when (event.state) {
                    AgentEvent.State.PLANNING -> "Планирую задачу..."
                    AgentEvent.State.WAITING_FOR_APPROVAL -> "Ожидается подтверждение"
                    AgentEvent.State.RUNNING -> "Выполняю: ${event.description}"
                    AgentEvent.State.VERIFYING -> "Проверяю результат..."
                    AgentEvent.State.SUCCEEDED -> "Шаг выполнен"
                    AgentEvent.State.FAILED -> "Ошибка выполнения"
                    AgentEvent.State.BLOCKED -> "Действие заблокировано"
                    AgentEvent.State.CANCELLED -> "Задача остановлена"
                }
                val islandState = when (event.state) {
                    AgentEvent.State.PLANNING, AgentEvent.State.VERIFYING -> "THINKING"
                    AgentEvent.State.RUNNING -> "WORKING"
                    AgentEvent.State.WAITING_FOR_APPROVAL -> "WAITING"
                    AgentEvent.State.SUCCEEDED, AgentEvent.State.CANCELLED -> "IDLE"
                    AgentEvent.State.FAILED, AgentEvent.State.BLOCKED -> "ERROR"
                }
                VixIslandOverlay.update(this@MainActivity, islandState, statusText, event.description)
            }
        }
        localSpeechEngine = LocalSpeechEngine(
            context = this,
            initialSttModel = speechRecognitionSettingsStore.sttModel,
            onStatus = { value -> runOnUiThread { if (recognitionRequested) statusText = value } },
            onPartial = { value -> runOnUiThread { if (recognitionRequested) partialTranscript = value } },
            onFinal = { value ->
                runOnUiThread {
                    localSpeechEngine.stopListening()
                    recognitionRequested = false
                    partialTranscript = value
                    if (taskRunning && !ttsSpeaking) {
                        // A recognizer callback may arrive late after planning has started.
                        // Never queue or replay that phrase as the next request.
                        if (isExplicitInterruption(value) || WakePhraseParser.isSilenceCommand(value)) {
                            enterQuietMode()
                        } else {
                            partialTranscript = ""
                            statusText = "Думаю… фраза во время обработки проигнорирована"
                        }
                    } else if (ttsSpeaking) {
                        if (isExplicitInterruption(value) || !isEchoOfLastSpeech(value)) {
                            ttsSpeaking = false
                            textToSpeech?.stop()
                            elevenPlayer?.let { player -> runCatching { player.stop(); player.release() } }
                            elevenPlayer = null
                            statusText = "Ты перебил VIX"
                            processCommand(value)
                        } else {
                            statusText = "Продолжаю ответ..."
                            mainHandler.postDelayed({ startInterruptionMonitor() }, 280)
                        }
                    } else {
                        statusText = "Распознано. Передаю команду..."
                        processCommand(value)
                    }
                }
            },
            onError = { message ->
                runOnUiThread {
                    localSpeechEngine.stopListening()
                    recognitionRequested = false
                    statusText = "Ошибка локального распознавания"
                    responseText = message
                }
            }
        )
        cloudSpeechEngine = CloudSpeechEngine(
            context = this,
            endpoint = speechRecognitionSettingsStore.cloudEndpoint,
            model = speechRecognitionSettingsStore.cloudModel,
            apiKey = speechRecognitionSettingsStore.cloudApiKey,
            onStatus = { value -> runOnUiThread { if (recognitionRequested) statusText = value } },
            onPartial = { value -> runOnUiThread { if (recognitionRequested) partialTranscript = value } },
            onFinal = { value ->
                runOnUiThread {
                    cloudSpeechEngine.stopListening()
                    recognitionRequested = false
                    partialTranscript = value
                    if (ttsSpeaking) {
                        if (isExplicitInterruption(value) || !isEchoOfLastSpeech(value)) {
                            ttsSpeaking = false
                            textToSpeech?.stop()
                            elevenPlayer?.let { player -> runCatching { player.stop(); player.release() } }
                            elevenPlayer = null
                            statusText = "Ты перебил VIX"
                            processCommand(value)
                        } else {
                            statusText = "Продолжаю ответ..."
                            mainHandler.postDelayed({ startInterruptionMonitor() }, 280)
                        }
                    } else {
                        statusText = "Распознано. Передаю команду..."
                        processCommand(value)
                    }
                }
            },
            onError = { message ->
                runOnUiThread {
                    cloudSpeechEngine.stopListening()
                    recognitionRequested = false
                    statusText = "Ошибка облачного распознавания"
                    responseText = message
                }
            }
        )
        textToSpeech = TextToSpeech(this) { result ->
            val tts = textToSpeech
            ttsInitializationComplete = true
            if (result == TextToSpeech.SUCCESS && tts != null) {
                var languageResult = tts.setLanguage(Locale("ru", "RU"))
                if (languageResult < 0) languageResult = tts.setLanguage(Locale.getDefault())
                if (languageResult < 0) languageResult = tts.setLanguage(Locale.US)
                ttsReady = languageResult >= 0
                if (ttsReady) {
                    pendingSpeech?.also { queued -> pendingSpeech = null; speakWithSystemTts(queued) }
                } else {
                    pendingSpeech = null
                    statusText = "На устройстве нет доступного системного голоса. Ответ будет показан текстом."
                }
            } else {
                ttsReady = false
                pendingSpeech = null
                statusText = "Системный синтез речи не запустился. Ответ будет показан текстом."
            }
        }
        statusText = "Готов к голосовой команде"
        setContent {
            VixTheme {
                AssistantHome(statusText, responseText, partialTranscript, agentLog, ::startOfflineListening, ::stopOfflineListening, ::processTypedCommand, ::setBackgroundWake, ::toggleContinuousConversation, wakeSettings.enabled, voiceSettings.continuousConversation, voiceSettings.interruptVix, voiceSettings.soundCues, voiceSettings.spokenResponses, { key, enabled -> voiceSettings.set(key, enabled) }, modelConfigStore.load(), { modelConfigStore.save(it); statusText = "Модель сохранена" }, autonomySettingsStore.mode, mapOf("android.local_command" to autonomySettingsStore.isToolEnabled("android.local_command"), "android.workspace" to autonomySettingsStore.isToolEnabled("android.workspace"), "android.termux" to autonomySettingsStore.isToolEnabled("android.termux"), "android.screen_accessibility" to autonomySettingsStore.isToolEnabled("android.screen_accessibility"), "internet.https_get" to autonomySettingsStore.isToolEnabled("internet.https_get"), "android.notifications" to autonomySettingsStore.isToolEnabled("android.notifications"), "android.media_controls" to autonomySettingsStore.isToolEnabled("android.media_controls"), "android.assistant_settings" to autonomySettingsStore.isToolEnabled("android.assistant_settings"), "memory.library" to autonomySettingsStore.isToolEnabled("memory.library"), "android.apps" to autonomySettingsStore.isToolEnabled("android.apps")), autonomySettingsStore.categoryOverrides(), autonomySettingsStore.maxRetriesPerStep, { mode, tools, overrides, retries -> autonomySettingsStore.mode = mode; tools.forEach { (id, enabled) -> autonomySettingsStore.setToolEnabled(id, enabled) }; autonomySettingsStore.setCategoryOverrides(overrides); autonomySettingsStore.maxRetriesPerStep = retries; statusText = "Автономность сохранена" }, workspaceManager.isConfigured(), { uri -> runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION); workspaceManager.setTree(uri); statusText = "Рабочая папка подключена" }.onFailure { statusText = "Не удалось подключить папку" } }, { conversationMemory.clear(); agentLog = emptyList(); responseText = "Локальная память очищена."; statusText = "Память очищена" }, { notificationHistoryStore.clear(); statusText = "История уведомлений очищена" }, pendingApproval, ::resolveActionApproval, taskRunning, ::cancelCurrentTask, assistantPreferencesStore.assistantName, assistantPreferencesStore.profanityEnabled, assistantPreferencesStore.contextMessages, assistantPreferencesStore.memoryEnabled, { name, profanity, context, memory -> assistantPreferencesStore.assistantName = name; assistantPreferencesStore.profanityEnabled = profanity; assistantPreferencesStore.contextMessages = context; assistantPreferencesStore.memoryEnabled = memory; statusText = "Настройки ассистента сохранены" }, elevenLabsSettingsStore.load(), { value -> elevenLabsSettingsStore.save(value); statusText = "Настройки ElevenLabs сохранены" }, initialSttModel = speechRecognitionSettingsStore.sttModelId, onSpeechModelChange = { modelName -> if (modelName == SpeechRecognitionSettingsStore.ANDROID_RUSSIAN) { speechRecognitionSettingsStore.sttModelId = modelName; localSpeechEngine.setSttModel(SttModel.PARAKEET_EOU); refreshBackgroundWakeRecognizer(); statusText = "Выбран системный русский распознаватель Android" } else { val selected = runCatching { SttModel.valueOf(modelName) }.getOrDefault(SttModel.PARAKEET_EOU); speechRecognitionSettingsStore.sttModel = selected; localSpeechEngine.setSttModel(selected); refreshBackgroundWakeRecognizer(); statusText = "Модель распознавания сохранена: " + selected.name } }, initialCloudEnabled = speechRecognitionSettingsStore.cloudEnabled, initialCloudEndpoint = speechRecognitionSettingsStore.cloudEndpoint, initialCloudModel = speechRecognitionSettingsStore.cloudModel, initialCloudApiKey = speechRecognitionSettingsStore.cloudApiKey, onCloudSettingsChange = { enabled, endpoint, model, key -> speechRecognitionSettingsStore.cloudEnabled = enabled; speechRecognitionSettingsStore.cloudEndpoint = endpoint; speechRecognitionSettingsStore.cloudModel = model; speechRecognitionSettingsStore.cloudApiKey = key; cloudSpeechEngine.configure(endpoint, model, key); statusText = if (enabled) "Облачное распознавание включено" else "Локальное распознавание включено" }, permissionPrompt = permissionPrompt, onPermissionPromptAction = ::handlePermissionPromptAction, initialAgentMode = agentMode, onAgentModeChange = { enabled -> agentMode = enabled; if (!enabled) agentFilePath = null; getSharedPreferences("vix_assistant_ui", MODE_PRIVATE).edit().putBoolean("agent_mode", enabled).apply() }, agentFilePath = agentFilePath, onOpenAgentFile = ::openAgentFile, onImportAttachment = { uri, label -> runCatching { workspaceManager.importUri(uri, label) }.onFailure { statusText = it.message ?: "Не удалось импортировать файл." }.getOrNull() }, onDismissAgentFile = { agentFilePath = null }, onInterruptSpeech = ::interruptSpeechAndListen, onSpeakMessage = ::speak)
            }
        }
        ensureBackgroundWakeRunning()
        handleWakeIntent(intent)
        if (intent?.action == ACTION_OPEN_VOICE_FROM_TILE) mainHandler.postDelayed({ startOfflineListening() }, 500)
    }


    /** Re-attach the user-enabled microphone service when the app is opened again. */
    private fun ensureBackgroundWakeRunning() {
        if (!wakeSettings.enabled || !wakeSettings.backgroundAllowed) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            statusText = "Фоновое прослушивание приостановлено: нет разрешения на микрофон."
            return
        }
        runCatching {
            ContextCompat.startForegroundService(
                this,
                Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_ACK_WAKE)
            )
        }.onFailure {
            statusText = "Не удалось восстановить фоновое прослушивание: " + (it.message ?: "ошибка Android")
        }
    }

    private fun refreshBackgroundWakeRecognizer() {
        if (!wakeSettings.enabled || !wakeSettings.backgroundAllowed) return
        stopService(Intent(this, WakeWordService::class.java))
        mainHandler.postDelayed({
            if (wakeSettings.enabled && wakeSettings.backgroundAllowed &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                runCatching { ContextCompat.startForegroundService(this, Intent(this, WakeWordService::class.java)) }
            }
        }, 350L)
    }

    private fun setBackgroundWake(enabled: Boolean): Boolean {
        if (enabled) {
            if (!wakeSettings.backgroundAllowed) {
                statusText = "Сначала включи «Разрешить фоновую работу» в настройках голоса."
                return false
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                statusText = "Сначала разреши доступ к микрофону"
                return false
            }
            if (!isOfflineRecognitionAvailable()) {
                statusText = "Фоновое распознавание недоступно"
                responseText = "Для фонового распознавания требуется Android 8 или новее."
                return false
            }
            try {
                wakeSettings.silenced = false
                wakeSettings.enabled = true
                ContextCompat.startForegroundService(this, Intent(this, WakeWordService::class.java))
                statusText = "Фоновое ожидание имени «" + assistantPreferencesStore.assistantName + "» включено"
                return true
            } catch (_: Exception) {
                wakeSettings.enabled = false
                statusText = "Android не разрешил запустить фоновый микрофон"
                return false
            }
        } else {
            wakeSettings.enabled = false
            stopService(Intent(this, WakeWordService::class.java))
            statusText = "Фоновое ожидание выключено"
            return true
        }
    }

    private fun handleWakeIntent(source: Intent?) {
        val utterance = source?.getStringExtra(EXTRA_WAKE_UTTERANCE) ?: return
        if (source.getBooleanExtra(EXTRA_WAKE_ALREADY_EXECUTED, false)) {
            responseText = source.getStringExtra(EXTRA_WAKE_RESULT).orEmpty().ifBlank { "Команда выполнена в фоне." }
            statusText = "Локальная команда выполнена в фоне"
            speak(responseText)
        } else {
            processCommand(utterance)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWakeIntent(intent)
        if (intent.action == ACTION_OPEN_VOICE_FROM_TILE) mainHandler.postDelayed({ startOfflineListening() }, 300)
    }

    companion object {
        const val EXTRA_WAKE_UTTERANCE = "com.vegspro.vixassistant.extra.WAKE_UTTERANCE"
        const val EXTRA_WAKE_ALREADY_EXECUTED = "com.vegspro.vixassistant.extra.WAKE_ALREADY_EXECUTED"
        const val EXTRA_WAKE_RESULT = "com.vegspro.vixassistant.extra.WAKE_RESULT"
        const val ACTION_OPEN_VOICE_FROM_TILE = "com.vix.assistant.ms.OPEN_VOICE_FROM_TILE"
    }

    private fun cancelCurrentTask() { engine.cancelCurrentTask(); resolveActionApproval(false); statusText = "Останавливаю задачу..." }

    private fun interruptSpeechAndListen() {
        speechInterrupted = true
        pendingSpeech = null
        recognitionRequested = false
        textToSpeech?.stop()
        ttsSpeaking = false
        interruptRecognizerActive = false
        interruptMonitorRetries = 0
        recognizer?.let { active -> runCatching { active.cancel() }; runCatching { active.destroy() } }
        recognizer = null
        localSpeechEngine.stopListening()
        cloudSpeechEngine.stopListening()
        elevenPlayer?.let { player ->
            runCatching { player.setOnCompletionListener(null); player.setOnErrorListener(null); player.stop(); player.release() }
        }
        elevenPlayer = null
        VixAudioVisualState.reset()
        statusText = "Прервано. Слушаю тебя…"
        startOfflineListening()
    }

    private fun enterQuietMode() {
        wakeSettings.silenced = true
        recognitionRequested = false
        interruptRecognizerActive = false
        interruptMonitorRetries = 0
        localSpeechEngine.stopListening()
        cloudSpeechEngine.stopListening()
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        textToSpeech?.stop()
        ttsSpeaking = false
        pendingSpeech = null
        elevenPlayer?.let { player -> runCatching { player.stop(); player.release() } }
        elevenPlayer = null
        if (taskRunning) {
            engine.cancelCurrentTask()
            resolveActionApproval(false)
        }
        voiceCuePlayer?.let { player ->
            runCatching { player.setOnCompletionListener(null); player.stop(); player.release() }
        }
        voiceCuePlayer = null
        taskRunning = false
        partialTranscript = ""
        statusText = "Режим тишины"
        responseText = "Я отключился. Скажи «VIX» или настроенную фразу пробуждения, либо нажми микрофон."
        VixIslandOverlay.hide(this)
        if (wakeSettings.enabled && wakeSettings.backgroundAllowed) {
            runCatching {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_SYNC_MODE)
                )
            }.onFailure { statusText = "Режим тишины. Не удалось синхронизировать фоновое пробуждение: " + (it.message ?: "ошибка") }
        }
    }

    private fun requestActionApproval(action: PlannedAction): Boolean {
        val future = CompletableFuture<Boolean>()
        runOnUiThread {
            approvalFuture = future
            pendingApproval = action
            VixIslandOverlay.update(this, "WAITING", "Жду подтверждения", action.description)
        }
        val approved = runCatching { future.get(90, TimeUnit.SECONDS) }.getOrDefault(false)
        if (!future.isDone) runOnUiThread {
            if (approvalFuture === future) {
                pendingApproval = null
                approvalFuture = null
            }
        }
        return approved
    }

    private fun resolveActionApproval(approved: Boolean) {
        pendingApproval = null
        approvalFuture?.complete(approved)
        approvalFuture = null
    }

    private fun toggleContinuousConversation(enabled: Boolean) {
        continuousConversation = enabled
        voiceSettings.continuousConversation = enabled
        if (enabled) {
            startOfflineListening()
        } else {
            stopOfflineListening()
            statusText = "Непрерывный диалог остановлен"
        }
    }

    private fun isOfflineRecognitionAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    private fun startOfflineListening() = startOfflineListening(retry = false)

    private fun startOfflineListening(retry: Boolean) {
        // Idempotent start: rapid taps, recompositions and delayed callbacks must
        // never create parallel recognizers or show a false "listening" state.
        if (recognitionRequested || microphonePermissionPending || ttsSpeaking || taskRunning) return
        // Request an acknowledged release from the isolated background microphone process.
        if (wakeSettings.enabled && wakeSettings.backgroundAllowed && !retry) {
            if (!waitingForWakeMicRelease) {
                waitingForWakeMicRelease = true
                statusText = "Освобождаю фоновый микрофон…"
                runCatching {
                    startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_RELEASE_MIC))
                    mainHandler.removeCallbacks(wakeMicReleaseTimeout)
                    mainHandler.postDelayed(wakeMicReleaseTimeout, 2500L)
                }.onFailure {
                    waitingForWakeMicRelease = false
                    statusText = "Не удалось передать управление микрофоном: " + (it.message ?: "ошибка Android")
                }
            }
            return
        }
        // Explicit microphone activation always exits quiet mode.
        wakeSettings.silenced = false
        textInteractionActive = false
        recognitionRequested = true
        VixIslandOverlay.update(this, "LISTENING", "Слушаю", "Говори, я тебя слушаю")
        ttsSpeaking = false
        interruptRecognizerActive = false
        textToSpeech?.stop()
        elevenPlayer?.let { player ->
            runCatching { player.stop(); player.release() }
        }
        elevenPlayer = null
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            recognitionRequested = false
            microphonePermissionPending = true
            statusText = "Нужно разрешение на микрофон"
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 409)
            return
        }
        playVoiceCue(R.raw.vix_wake)
        responseText = ""
        partialTranscript = ""
        if (speechRecognitionSettingsStore.cloudEnabled) {
            cloudSpeechEngine.configure(speechRecognitionSettingsStore.cloudEndpoint, speechRecognitionSettingsStore.cloudModel, speechRecognitionSettingsStore.cloudApiKey)
            statusText = "Подготавливаю облачное распознавание…"
            cloudSpeechEngine.startListening()
        } else if (speechRecognitionSettingsStore.sttModelId == SpeechRecognitionSettingsStore.ANDROID_RUSSIAN) {
            startSystemRussianListening()
        } else {
            statusText = "Подготавливаю локальный распознаватель…"
            localSpeechEngine.startListening()
        }
    }

    private fun startSystemRussianListening() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            recognitionRequested = false
            statusText = "Локальное русское распознавание недоступно"
            responseText = "Для этой модели нужен Android 12+ и системный on-device распознаватель. Установи Speech Services by Google и скачай русский офлайн-пакет."
            return
        }
        runCatching {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            val active = recognizer ?: error("Не удалось создать системный распознаватель")
            active.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { if (recognitionRequested) statusText = "Микрофон активен • слушаю" }
                override fun onBeginningOfSpeech() { if (recognitionRequested) statusText = "Распознаю русскую речь…" }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { statusText = "Обрабатываю фразу…" }
                override fun onError(error: Int) {
                    recognitionRequested = false
                    recognizer?.destroy()
                    recognizer = null
                    val message = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Не удалось разобрать фразу. Попробуй сказать ещё раз."
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "Русский язык не поддерживается системным распознавателем. Установи русский языковой пакет."
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Русский языковой пакет не загружен. Скачай его в настройках Speech Services."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Системный распознаватель не смог запуститься офлайн. Проверь русский языковой пакет."
                        else -> "Системное распознавание завершилось с ошибкой ($error)."
                    }
                    statusText = "Голос не распознан"
                    responseText = message
                }
                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                    recognitionRequested = false
                    recognizer?.destroy()
                    recognizer = null
                    if (text.isNotBlank()) {
                        partialTranscript = text
                        statusText = "Распознано по-русски"
                        processCommand(text)
                    } else {
                        statusText = "Пустая расшифровка"
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) partialTranscript = text
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            statusText = "Запускаю русский распознаватель…"
            active.startListening(intent)
        }.onFailure { error ->
            recognitionRequested = false
            statusText = "Не удалось запустить русский распознаватель"
            responseText = error.message ?: "Неизвестная ошибка системного STT."
        }
    }

    private fun stopOfflineListening() {
        val wasListening = recognitionRequested
        recognitionRequested = false
        if (wasListening) playVoiceCue(R.raw.vix_end)
        localSpeechEngine.stopListening()
        cloudSpeechEngine.stopListening()
        recognizer?.cancel()
        interruptRecognizerActive = false
        interruptMonitorRetries = 0
        partialTranscript = ""
        statusText = if (wakeSettings.enabled) "Ожидаю имя «" + assistantPreferencesStore.assistantName + "»" else "Готов к активации"
        resumeBackgroundWakeIfIdle()
    }

    private fun openAgentFile(relativePath: String) {
        val uri = runCatching { workspaceManager.uriForFile(relativePath) }.getOrNull()
        if (uri == null) {
            statusText = "Файл больше не найден в рабочей папке"
            return
        }
        val mime = workspaceManager.mimeType(relativePath)
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(view, "Открыть файл")) }
            .onFailure { statusText = "Нет приложения для открытия этого типа файла" }
    }

    private fun requestIslandPermissionIfNeeded() {
        if (VixIslandOverlay.canShow(this)) return
        val prefs = getSharedPreferences("vix_island", MODE_PRIVATE)
        if (prefs.getBoolean("permission_prompt_shown", false)) return
        prefs.edit().putBoolean("permission_prompt_shown", true).apply()
        android.app.AlertDialog.Builder(this)
            .setTitle("Включить островок VIX?")
            .setMessage("Островок будет показывать таймеры и состояние разговора поверх других приложений. Он не перехватывает нажатия и не меняет размер окон.")
            .setPositiveButton("Включить") { _, _ ->
                runCatching { startActivity(VixIslandOverlay.permissionIntent(this)) }
            }
            .setNegativeButton("Позже", null)
            .show()
    }

    private fun processCommand(utterance: String) {
        val command = WakePhraseParser.extractCommand(utterance, wakeSettings.wakePhrase)
            ?: utterance.trim().takeIf { it.isNotBlank() }
        // While a request is being planned or executed, ignore every new utterance.
        // The only voice command accepted in this state is an explicit stop/silence command.
        val silenceRequested = WakePhraseParser.isSilenceCommand(utterance) ||
            (!command.isNullOrBlank() && WakePhraseParser.isSilenceCommand(command))
        if (taskRunning && !silenceRequested) {
            partialTranscript = ""
            statusText = "Думаю… новые фразы пока не принимаю"
            return
        }
        if (silenceRequested) {
            enterQuietMode()
            return
        }
        if (wakeSettings.silenced) return
        requestIslandPermissionIfNeeded()
        VixIslandOverlay.update(this, "THINKING", "Думаю", utterance)
        if (command == null) {
            responseText = "Я слушаю. Скажи, что нужно сделать."
            statusText = "Готов"
            return
        }
        playVoiceCue(R.raw.vix_confirmation)
        executeLocalCommand(command)
    }

    private fun processTypedCommand(command: String) {
        wakeSettings.silenced = false
        requestIslandPermissionIfNeeded()
        VixIslandOverlay.update(this, "THINKING", "Думаю", command)
        // Text requests must not inherit the voice-chat auto-listen loop.
        textInteractionActive = true
        recognitionRequested = false
        localSpeechEngine.stopListening()
        recognizer?.cancel()
        interruptRecognizerActive = false
        executeLocalCommand(command.trim())
    }

    private fun handlePermissionPromptAction(type: String) {
        when (type) {
            "camera" -> requestPermissions(arrayOf(Manifest.permission.CAMERA), 410)
            "microphone" -> requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 409)
            "contacts" -> requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 412)
            "show_microphone" -> permissionPrompt = "microphone"
            "notifications" -> if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 411)
            "accessibility" -> runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            "notification_access" -> runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            "dismiss" -> { permissionPrompt = ""; pendingPermissionCommand = null; pendingTorchCommand = null }
        }
    }

    private fun executeLocalCommand(command: String) {
        if (wakeSettings.silenced) return
        val uiPreferences = getSharedPreferences("vix_assistant_ui", MODE_PRIVATE)
        if (uiPreferences.getBoolean("voice_chat_mode", false)) {
            val selectedChat = uiPreferences.getString("voice_chat_context", "").orEmpty()
            if (selectedChat.isNotBlank()) conversationMemory.append("system", "ИСТОРИЯ ВЫБРАННОГО ТЕКСТОВОГО ЧАТА (используй как контекст текущего разговора):\\n" + selectedChat)
        }
        responseText = ""
        partialTranscript = command
        if ((command.contains("фонар") || command.contains("вспышк")) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pendingTorchCommand = command
            permissionPrompt = "camera"
            statusText = "Нужно разрешение камеры для фонарика"
            return
        }
        statusText = "Планирую задачу..."
        playVoiceCue(R.raw.vix_thinking)
        agentLog = emptyList()
        taskRunning = true
        VixIslandOverlay.update(this, "WORKING", "Выполняю", command)
        val requestIsVoice = !textInteractionActive
        val requestUsesAgent = agentMode
        taskExecutor.execute {
            val answer = runCatching { engine.run(command, agentMode = requestUsesAgent, voiceRequest = requestIsVoice) }.getOrElse { "Ошибка агента: " + (it.message ?: "неизвестная ошибка") }
            runOnUiThread {
                if (wakeSettings.silenced) {
                    taskRunning = false
                    statusText = "Режим тишины. Скажи VIX или нажми микрофон."
                    return@runOnUiThread
                }
                val requiredPermission = when {
                    answer.contains("Требуется разрешение: accessibility", true) -> "accessibility"
                    answer.contains("Требуется разрешение: notification_access", true) -> "notification_access"
                    answer.contains("Требуется разрешение: camera", true) -> "camera"
                    answer.contains("Требуется разрешение: contacts", true) -> "contacts"
                    else -> ""
                }
                if (requiredPermission.isNotBlank()) {
                    pendingPermissionCommand = command
                    permissionPrompt = requiredPermission
                    responseText = when (requiredPermission) {
                        "accessibility" -> "Чтобы управлять элементами на экране, включи специальный доступ VIX в Android."
                        "notification_access" -> "Чтобы читать уведомления и управлять медиасессиями, включи доступ VIX к уведомлениям."
                        "contacts" -> "Разреши VIX доступ к контактам, чтобы найти нужного человека и его номер."
                        else -> "Чтобы управлять фонариком, разреши VIX доступ к камере."
                    }
                    statusText = "Нужно разрешение Android"
                } else {
                    responseText = answer
                    statusText = "Готов"
                    if (!isErrorMessage(answer)) speak(answer)
                    else VixIslandOverlay.update(this@MainActivity, "ERROR", "Не получилось", answer)
                }
                taskRunning = false
                if (!ttsSpeaking && !isErrorMessage(answer)) VixIslandOverlay.update(this@MainActivity, "IDLE", "Готово", answer.take(100))
            }
        }
    }

    @Deprecated("Handled for the first offline MVP permission flow")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 409) {
            microphonePermissionPending = false
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                permissionPrompt = ""
                startOfflineListening()
            } else {
                recognitionRequested = false
                permissionPrompt = "microphone"
                statusText = "Доступ к микрофону не предоставлен"
                responseText = "Включи разрешение в карточке внизу экрана."
            }
            return
        }
        if (requestCode == 412) {
            val command = pendingPermissionCommand
            pendingPermissionCommand = null
            permissionPrompt = ""
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && !command.isNullOrBlank()) {
                processTypedCommand(command)
            } else {
                responseText = "Без доступа к контактам я не могу найти номер. Разрешение можно включить в настройках Android."
                statusText = "Доступ к контактам не предоставлен"
            }
            return
        }
        val pending = pendingTorchCommand
        if (requestCode == 410) {
            pendingTorchCommand = null
            permissionPrompt = ""
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                if (pending != null) {
                    responseText = executor.execute(pending)
                    statusText = "Команда обработана локально"
                    speak(responseText)
                } else {
                    val pendingAgentCommand = pendingPermissionCommand
                    pendingPermissionCommand = null
                    if (pendingAgentCommand != null) executeLocalCommand(pendingAgentCommand)
                }
            } else {
                pendingPermissionCommand = null
                responseText = "Без разрешения камеры я не могу управлять фонариком."
                statusText = "Доступ не предоставлен"
            }
        }
    }

    private fun playVoiceCue(soundResource: Int) {
        if (!voiceSettings.soundCues) return
        runCatching {
            voiceCuePlayer?.let { player ->
                player.setOnCompletionListener(null)
                player.release()
            }
            voiceCuePlayer = MediaPlayer.create(this, soundResource)?.apply {
                setVolume(0.82f, 0.82f)
                setOnCompletionListener { completed ->
                    if (voiceCuePlayer === completed) voiceCuePlayer = null
                    completed.release()
                }
                start()
            }
        }
    }

    private fun startInterruptionMonitor() {
        if (textInteractionActive || !voiceSettings.interruptVix || !ttsSpeaking ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        recognitionRequested = true
        statusText = "Можешь перебить VIX голосом..."
        if (speechRecognitionSettingsStore.sttModelId == SpeechRecognitionSettingsStore.ANDROID_RUSSIAN) startSystemRussianListening() else localSpeechEngine.startListening()
    }

    private fun normalizeSpeech(value: String): String =
        value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun isExplicitInterruption(value: String): Boolean {
        val normalized = normalizeSpeech(value)
        return normalized.matches(Regex("^(стой|стоп|подожди|погоди|замолчи|хватит|остановись|цыц|тише|достаточно|отключись|выключись|молчи|помолчи|stop|quiet)( пожалуйста)?$")) ||
            normalized.startsWith("подожди ") || normalized.startsWith("погоди ") ||
            normalized.startsWith("стой ") || normalized.startsWith("слушай ") ||
            normalized.startsWith("прекрати слушать") || normalized.startsWith("перестань слушать")
    }

    private fun isEchoOfLastSpeech(value: String): Boolean {
        val incoming = normalizeSpeech(value)
        val spoken = normalizeSpeech(lastSpokenText)
        if (incoming.length < 3 || spoken.isBlank()) return true
        if (spoken.contains(incoming)) return true
        val words = incoming.split(" ").filter { it.length > 2 }
        if (words.isEmpty()) return true
        val matching = words.count { word -> spoken.contains(word) }
        return matching.toFloat() / words.size >= 0.75f
    }

    private fun isErrorMessage(message: String): Boolean {
        val value = message.trim().lowercase(Locale.ROOT)
        val technical = listOf(
            "exception", "stacktrace", "stack trace", "end of input at character",
            "http 400", "http 401", "http 403", "http 404", "http 500",
            "caused by:", " at com.", " at org.", " at android.", "jsonexception",
            "nullpointerexception", "illegalstateexception", "ошибка распознавания речи (код",
            "проверка результата не пройдена", "инструмент «", "неизвестный инструмент"
        ).any(value::contains)
        val codeLines = message.lines().count { line ->
            val t = line.trim()
            t.startsWith("import ") || t.startsWith("package ") || t.startsWith("val ") ||
                t.startsWith("var ") || t.startsWith("fun ") || t.startsWith("class ") ||
                t.startsWith("def ") || t.startsWith("const ") || t.startsWith("return ")
        }
        return technical || codeLines >= 2 ||
            value.startsWith("ошибка") ||
            value.startsWith("не удалось") ||
            value.startsWith("не могу связаться") ||
            value.startsWith("не удалось связаться") ||
            value.startsWith("нет разрешения") ||
            value.startsWith("доступ не предоставлен") ||
            value.startsWith("не найдено") && value.contains("ошиб")
    }

    private fun speak(message: String) {
        if (wakeSettings.silenced || message.isBlank() || isErrorMessage(message)) return
        recognitionRequested = false
        localSpeechEngine.stopListening()
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        interruptRecognizerActive = false
        interruptMonitorRetries = 0
        speechInterrupted = false
        lastSpokenText = message
        val eleven = elevenLabsSettingsStore.load()
        if (voiceSettings.spokenResponses && eleven.enabled && eleven.apiKey.isNotBlank() && eleven.voiceId.isNotBlank()) {
            ttsSpeaking = true
            VixIslandOverlay.update(this, "SPEAKING", "Говорю", message)
            statusText = "Готовлю голос ElevenLabs..."
            speechExecutor.execute {
                val audio = runCatching { elevenLabsClient.synthesize(this, message, eleven) }
                runOnUiThread {
                    if (audio.isSuccess) {
                        runCatching {
                            elevenPlayer?.release()
                            elevenPlayer = MediaPlayer().apply {
                                setDataSource(audio.getOrThrow().absolutePath)
                                setOnPreparedListener { player -> statusText = "Говорю (ElevenLabs)..."; player.start(); startInterruptionMonitor() }
                                setOnCompletionListener { player -> player.release(); elevenPlayer = null; finishSpeech() }
                                setOnErrorListener { player, _, _ -> player.release(); elevenPlayer = null; ttsSpeaking = false; speakWithSystemTts(message); true }
                                prepareAsync()
                            }
                        }.onFailure { ttsSpeaking = false; speakWithSystemTts(message) }
                    } else {
                        // Keep provider diagnostics out of the spoken and user-facing reply.
                        ttsSpeaking = false
                        speakWithSystemTts(message)
                    }
                }
            }
            return
        }
        speakWithSystemTts(message)
    }

    private fun speakWithSystemTts(message: String) {
        if (voiceSettings.spokenResponses) VixIslandOverlay.update(this, "SPEAKING", "Говорю", message)
        if (voiceSettings.spokenResponses && !ttsReady) {
            if (!ttsInitializationComplete) {
                pendingSpeech = message
                statusText = "Подготавливаю голос..."
            } else {
                pendingSpeech = null
                ttsSpeaking = false
                statusText = "Голосовой движок Android недоступен. Ответ оставлен на экране."
                resumeBackgroundWakeIfIdle()
            }
            return
        }
        if (voiceSettings.spokenResponses && ttsReady && textToSpeech != null) {
            ttsSpeaking = true
            textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { runOnUiThread { VixAudioVisualState.reset(); statusText = "Говорю..."; VixIslandOverlay.update(this@MainActivity, "SPEAKING", "Говорю", responseText); startInterruptionMonitor() } }
                override fun onAudioAvailable(utteranceId: String?, audio: ByteArray?) {
                    if (audio != null) runOnUiThread { VixAudioVisualState.updatePcm16(audio) }
                }
                override fun onDone(utteranceId: String?) { runOnUiThread { if (speechInterrupted) { speechInterrupted = false; return@runOnUiThread }; VixAudioVisualState.reset(); finishSpeech() } }
                @Deprecated("Deprecated in Android")
                override fun onError(utteranceId: String?) { runOnUiThread { if (speechInterrupted) { speechInterrupted = false; return@runOnUiThread }; VixAudioVisualState.reset(); finishSpeech() } }
            })
            textToSpeech?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "vix-response")
        } else {
            ttsSpeaking = false
            if (continuousConversation && !textInteractionActive) mainHandler.postDelayed({ startOfflineListening() }, 250)
            else resumeBackgroundWakeIfIdle()
        }
    }

    private fun finishSpeech() {
        ttsSpeaking = false
        recognitionRequested = false
        localSpeechEngine.stopListening()
        playVoiceCue(R.raw.vix_end)
        if (wakeSettings.silenced) {
            statusText = "Режим тишины. Скажи VIX или нажми микрофон."
            VixIslandOverlay.hide(this)
        } else if (continuousConversation && !textInteractionActive) {
            VixIslandOverlay.update(this, "LISTENING", "Слушаю", "Можешь продолжать разговор")
            mainHandler.postDelayed({ startOfflineListening() }, 300)
        } else {
            statusText = "Готов"
            VixIslandOverlay.hide(this)
            resumeBackgroundWakeIfIdle()
        }
    }

    private fun resumeBackgroundWakeIfIdle() {
        if (!wakeSettings.enabled || !wakeSettings.backgroundAllowed || wakeSettings.silenced ||
            recognitionRequested || ttsSpeaking || taskRunning || continuousConversation) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        runCatching { ContextCompat.startForegroundService(this, Intent(this, WakeWordService::class.java)) }
    }

    override fun onPause() {
        super.onPause()
        // Do not hide the island on focus changes. TYPE_APPLICATION_OVERLAY can
        // briefly trigger activity pause/resume callbacks on some OEM builds.
        // Explicit idle/quiet transitions own the hide lifecycle instead.
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT >= 30 && android.os.Environment.isExternalStorageManager()) {
            statusText = "Доступ к общим файлам устройства включён."
        }
        mainHandler.postDelayed({
            val reminder = runCatching { TaskStore(this).reminderIfDue() }.getOrNull()
            if (!reminder.isNullOrBlank()) {
                responseText = reminder
                statusText = "Напоминание о задачах"
                speak(reminder)
            }
        }, 1100L)
        mainHandler.postDelayed({
            val pending = pendingPermissionCommand ?: return@postDelayed
            val granted = when (permissionPrompt) {
                "accessibility" -> com.vegspro.vixassistant.core.accessibility.VixAccessibilityService.instance() != null
                "notification_access" -> VixNotificationListenerService.isConnected()
                else -> false
            }
            if (granted) {
                pendingPermissionCommand = null
                permissionPrompt = ""
                statusText = "Доступ включён. Продолжаю задачу…"
                executeLocalCommand(pending)
            }
        }, 700L)
    }

    override fun onDestroy() {
        waitingForWakeMicRelease = false
        mainHandler.removeCallbacks(wakeMicReleaseTimeout)
        runCatching { unregisterReceiver(wakeMicReleasedReceiver) }
        VixIslandOverlay.hide(this)
        continuousConversation = false
        mainHandler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        if (::localSpeechEngine.isInitialized) localSpeechEngine.close()
        if (::cloudSpeechEngine.isInitialized) cloudSpeechEngine.close()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        voiceCuePlayer?.let { player -> runCatching { player.setOnCompletionListener(null); player.release() } }
        voiceCuePlayer = null
        elevenPlayer?.release()
        elevenPlayer = null
        speechExecutor.shutdownNow()
        resolveActionApproval(false)
        taskExecutor.shutdownNow()
        super.onDestroy()
    }
}

@Composable
private fun VixTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Blue, background = Night, surface = Panel), content = content)
}

@Composable
private fun AssistantHomeLegacy(
    status: String,
    response: String,
    agentLog: List<String>,
    onListen: () -> Unit,
    onCommand: (String) -> Unit,
    onWakeToggle: (Boolean) -> Boolean,
    onConversationToggle: (Boolean) -> Unit,
    initialWakeEnabled: Boolean,
    initialConversationEnabled: Boolean,
    initialInterruptEnabled: Boolean,
    initialSoundCues: Boolean,
    initialSpokenResponses: Boolean,
    onVoiceOptionChange: (String, Boolean) -> Unit,
    modelConfiguration: ModelConfiguration?,
    onSaveModel: (ModelConfiguration) -> Unit,
    initialAutonomyMode: AutonomyMode,
    initialToolSettings: Map<String, Boolean>,
    initialCategoryOverrides: Map<ActionCategory, ActionPolicy>,
    initialMaxRetries: Int,
    onSaveAutonomy: (AutonomyMode, Map<String, Boolean>, Map<ActionCategory, ActionPolicy>, Int) -> Unit,
    workspaceConfigured: Boolean,
    onWorkspaceSelected: (Uri) -> Unit,
    onClearMemory: () -> Unit,
    onClearNotifications: () -> Unit,
    pendingApproval: PlannedAction?,
    onApprovalDecision: (Boolean) -> Unit,
    taskRunning: Boolean,
    onCancelTask: () -> Unit
) {
    var command by remember { mutableStateOf("") }
    var showModelSettings by remember { mutableStateOf(false) }
    var showAutonomySettings by remember { mutableStateOf(false) }
    var showClearMemoryDialog by remember { mutableStateOf(false) }
    var showClearNotificationsDialog by remember { mutableStateOf(false) }
    var autonomyMode by remember { mutableStateOf(initialAutonomyMode) }
    var wakeEnabled by remember { mutableStateOf(initialWakeEnabled) }
    var waitingForWakePermission by remember { mutableStateOf(false) }
    var waitingForConversationPermission by remember { mutableStateOf(false) }
    var conversationEnabled by remember { mutableStateOf(initialConversationEnabled) }
    var interruptEnabled by remember { mutableStateOf(initialInterruptEnabled) }
    var soundCuesEnabled by remember { mutableStateOf(initialSoundCues) }
    var spokenResponsesEnabled by remember { mutableStateOf(initialSpokenResponses) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val workspacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) onWorkspaceSelected(uri) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) wakeEnabled = onWakeToggle(true)
    }
    val requestWakeEnable: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            wakeEnabled = onWakeToggle(true)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (waitingForWakePermission) {
                waitingForWakePermission = false
                requestWakeEnable()
            } else if (waitingForConversationPermission) {
                waitingForConversationPermission = false
                conversationEnabled = true
                onConversationToggle(true)
            } else onListen()
        } else {
            waitingForWakePermission = false
        }
    }
    Surface(Modifier.fillMaxSize(), color = Night) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).verticalScroll(rememberScrollState()).background(Brush.verticalGradient(listOf(Color(0xFF0B1730), Night, Color(0xFF05080F)))).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("VIX", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("LOCAL ASSISTANT", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                }
                Icon(Icons.Default.WifiOff, contentDescription = "Offline", tint = Blue)
            }
            Spacer(Modifier.height(28.dp))
            Text("ПРИВЕТ. Я ВЕКС.", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(7.dp))
            Text("Чем могу помочь?", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(20.dp))
            AssistantOrb(status, Modifier.size(224.dp))
            Spacer(Modifier.height(5.dp))
            Text(status, color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(24.dp))
            val codeLike = response.length > 900 || response.contains("```") ||
                response.lines().count { it.trimStart().startsWith("import ") || it.trimStart().startsWith("fun ") || it.trimStart().startsWith("class ") } >= 3
            var expandedResponse by remember(response) { mutableStateOf(false) }
            if (codeLike) {
                Column(Modifier.fillMaxWidth().background(Panel.copy(alpha = .58f), RoundedCornerShape(14.dp)).padding(12.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("ДЛИННЫЙ ТЕКСТ / КОД", color = Blue, fontSize = 10.sp, letterSpacing = 1.1.sp)
                        TextButton(onClick = { expandedResponse = !expandedResponse }) {
                            Text(if (expandedResponse) "Свернуть" else "Показать")
                        }
                    }
                    if (expandedResponse) {
                        Text(response, color = Color.White, fontSize = 13.sp, lineHeight = 19.sp)
                    } else {
                        Text("Содержимое скрыто. Нажми «Показать», чтобы развернуть.", color = Muted, fontSize = 13.sp)
                    }
                }
            } else {
                Text(response, Modifier.fillMaxWidth().padding(horizontal = 3.dp), color = Color.White, fontSize = 15.sp, lineHeight = 23.sp)
            }
            if (agentLog.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                Column(Modifier.fillMaxWidth().background(Panel.copy(alpha = .58f), RoundedCornerShape(12.dp)).padding(14.dp)) {
                    Text("ХОД ВЫПОЛНЕНИЯ", color = Blue, fontSize = 10.sp, letterSpacing = 1.2.sp)
                    agentLog.forEach { line -> Text(line, color = Muted, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 7.dp)) }
                }
            }
            if (taskRunning) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onCancelTask, modifier = Modifier.fillMaxWidth()) { Text("Остановить выполнение") }
            }
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(command, { command = it }, Modifier.fillMaxWidth(),
                placeholder = { Text("Напиши команду...", color = Muted) }, singleLine = true,
                shape = RoundedCornerShape(18.dp))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) onListen()
                        else permission.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Говорить")
                }
                Button(onClick = { onCommand(command); command = "" }, enabled = command.isNotBlank(), shape = RoundedCornerShape(18.dp)) {
                    Text("Выполнить")
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("ГОЛОСОВЫЕ РЕЖИМЫ", Modifier.fillMaxWidth(), color = Blue, fontSize = 10.sp, letterSpacing = 1.4.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = conversationEnabled, onClick = {
                    if (conversationEnabled) {
                        conversationEnabled = false
                        onConversationToggle(false)
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        conversationEnabled = true
                        onConversationToggle(true)
                    } else {
                        waitingForConversationPermission = true
                        permission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }, label = { Text("Диалог", fontSize = 11.sp) })
                FilterChip(selected = wakeEnabled, onClick = {
                    if (wakeEnabled) {
                        onWakeToggle(false)
                        wakeEnabled = false
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        requestWakeEnable()
                    } else {
                        waitingForWakePermission = true
                        permission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }, label = { Text("«Векс» в фоне", fontSize = 11.sp) })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = interruptEnabled, onClick = {
                    interruptEnabled = !interruptEnabled
                    onVoiceOptionChange(VoiceInteractionSettings.KEY_INTERRUPT, interruptEnabled)
                }, label = { Text("Перебивать VIX", fontSize = 11.sp) })
                FilterChip(selected = soundCuesEnabled, onClick = {
                    soundCuesEnabled = !soundCuesEnabled
                    onVoiceOptionChange(VoiceInteractionSettings.KEY_SOUNDS, soundCuesEnabled)
                }, label = { Text("Звуки", fontSize = 11.sp) })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = spokenResponsesEnabled, onClick = {
                    spokenResponsesEnabled = !spokenResponsesEnabled
                    onVoiceOptionChange(VoiceInteractionSettings.KEY_SPEECH, spokenResponsesEnabled)
                }, label = { Text("Голосовые ответы", fontSize = 11.sp) })
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { showModelSettings = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Text(if (modelConfiguration == null) "Настроить ИИ-модель" else "Изменить ИИ-модель")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { workspacePicker.launch(null) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Text(if (workspaceConfigured) "Изменить рабочую папку" else "Выбрать рабочую папку")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) { Text("Настроить доступ к уведомлениям") }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) { Text("Настроить доступ к экрану") }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { showAutonomySettings = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Text("Автономность: " + autonomyMode.name)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { showClearMemoryDialog = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Text("Очистить локальную память")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { showClearNotificationsDialog = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) { Text("Очистить историю уведомлений") }
            Spacer(Modifier.height(14.dp))
            Text(if (modelConfiguration == null) "ЛОКАЛЬНЫЙ РЕЖИМ • МОДЕЛЬ НЕ НАСТРОЕНА" else "МОДЕЛЬ: ${modelConfiguration.provider.displayName} • ${modelConfiguration.model}", color = Muted, fontSize = 10.sp, letterSpacing = 1.0.sp)
        }
    }
    if (showModelSettings) {
        ModelSettingsDialog(
            initial = modelConfiguration,
            onDismiss = { showModelSettings = false },
            onSave = { configuration -> onSaveModel(configuration); showModelSettings = false }
        )
    }
    if (showAutonomySettings) {
        AutonomySettingsDialog(
            initial = autonomyMode,
            initialTools = initialToolSettings,
            initialOverrides = initialCategoryOverrides,
            initialMaxRetries = initialMaxRetries,
            onDismiss = { showAutonomySettings = false },
            onSave = { mode, tools, overrides, retries -> autonomyMode = mode; onSaveAutonomy(mode, tools, overrides, retries); showAutonomySettings = false }
        )
    }
    if (pendingApproval != null) {
        AlertDialog(
            onDismissRequest = { onApprovalDecision(false) },
            title = { Text("Подтвердить действие?") },
            text = { Text(pendingApproval.description + "\n\n" + pendingApproval.input) },
            confirmButton = { Button(onClick = { onApprovalDecision(true) }) { Text("Разрешить") } },
            dismissButton = { Button(onClick = { onApprovalDecision(false) }) { Text("Отмена") } }
        )
    }
    if (showClearNotificationsDialog) {
        AlertDialog(
            onDismissRequest = { showClearNotificationsDialog = false },
            title = { Text("Очистить историю уведомлений?") },
            text = { Text("Удалится локально сохранённая история уведомлений VIX.") },
            confirmButton = { Button(onClick = { onClearNotifications(); showClearNotificationsDialog = false }) { Text("Очистить") } },
            dismissButton = { Button(onClick = { showClearNotificationsDialog = false }) { Text("Отмена") } }
        )
    }
    if (showClearMemoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearMemoryDialog = false },
            title = { Text("Очистить память?") },
            text = { Text("Удалится сохранённая локальная история диалога на этом устройстве.") },
            confirmButton = { Button(onClick = { onClearMemory(); showClearMemoryDialog = false }) { Text("Очистить") } },
            dismissButton = { Button(onClick = { showClearMemoryDialog = false }) { Text("Отмена") } }
        )
    }
}
