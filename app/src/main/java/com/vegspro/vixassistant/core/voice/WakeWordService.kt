package com.vegspro.vixassistant.core.voice


import androidx.core.app.NotificationCompat
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import com.vegspro.vixassistant.MainActivity
import com.vegspro.vixassistant.core.agent.AndroidAppsTool
import com.vegspro.vixassistant.core.agent.ActionApproval
import com.vegspro.vixassistant.core.agent.AssistantEngine
import com.vegspro.vixassistant.core.memory.ConversationMemory
import com.vegspro.vixassistant.core.models.ModelConfigStore
import com.vegspro.vixassistant.core.policy.AutonomySettingsStore
import com.vegspro.vixassistant.core.workspace.WorkspaceManager
import com.vegspro.vixassistant.core.termux.TermuxTool
import com.vegspro.vixassistant.core.notifications.NotificationHistoryStore
import com.vegspro.vixassistant.core.notifications.MediaControlsTool
import com.vegspro.vixassistant.core.notifications.PreferredMediaAppStore
import org.json.JSONObject
import com.vegspro.vixassistant.core.tools.LocalCommandExecutor
import com.vegspro.vixassistant.core.voice.kws.WakeWordEngine
import com.vegspro.vixassistant.core.voice.kws.AudioCapture
import com.vegspro.vixassistant.core.voice.kws.DetectionLogic

/**
 * User-enabled microphone foreground service. It follows the selected local
 * recognizer: Android's Russian on-device service for the lightweight option,
 * or a downloaded Soniqo model. Background wake never uploads audio to cloud STT.
 */
class WakeWordService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var listeningSuppressed = false
    private val suppressionMonitor = object : Runnable {
        override fun run() {
            if (stopped) return
            val shouldPause = ListeningSuppression.shouldPause(this@WakeWordService)
            if (shouldPause && !awaitingFollowUpCommand && !listeningSuppressed) {
                listeningSuppressed = true
                stopCurrentListening()
                listening = false
                updateNotification("Фоновое прослушивание приостановлено: звук или выбранное приложение")
            } else if ((!shouldPause || awaitingFollowUpCommand) && listeningSuppressed) {
                listeningSuppressed = false
                updateNotification("Фоновое прослушивание возобновлено")
                startListening()
            }
            handler.postDelayed(this, 1000L)
        }
    }
    private var listening = false
    private var externalSessionActive = false
    private var assistantInvocationActive = false
    private var cloudTtsPlayer: android.media.MediaPlayer? = null
    @Volatile private var speechGeneration = 0
    @Volatile private var micReleaseInProgress = false
    private var stopped = false
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var awaitingFollowUpCommand = false
    private var followUpExpiresAt = 0L
    private var localSpeechEngine: LocalSpeechEngine? = null
    private var systemRecognizer: SpeechRecognizer? = null
    private var useSystemRussian = false
    private var pendingWakeIntent: PendingIntent? = null
    private var usingKeywordModel = false
    @Volatile private var partialWakeHandled = false
    private var keywordCapture: AudioCapture? = null
    private var keywordEngine: WakeWordEngine? = null
    private var keywordThread: Thread? = null
    private val keywordDetection = DetectionLogic()
    private val localExecutor by lazy { LocalCommandExecutor(applicationContext) }
    private val backgroundTaskExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "VIX-Background-Agent").apply { isDaemon = true }
    }
    @Volatile private var backgroundTaskRunning = false
    @Volatile private var backgroundTaskGeneration = 0
    @Volatile private var backgroundAssistantEngine: AssistantEngine? = null
    @Volatile private var stopAfterCurrentReply = false
    @Volatile private var lastAudioLevelDispatchAt = 0L

    private fun backgroundEngine(): AssistantEngine = backgroundAssistantEngine ?: synchronized(this) {
        backgroundAssistantEngine ?: AssistantEngine(
            context = applicationContext,
            localExecutor = localExecutor,
            memory = ConversationMemory(applicationContext),
            modelConfig = ModelConfigStore(applicationContext),
            autonomyStore = AutonomySettingsStore(applicationContext),
            workspaceManager = WorkspaceManager(applicationContext),
            termuxTool = TermuxTool(applicationContext),
            notificationStore = NotificationHistoryStore(applicationContext),
            assistantSettings = AssistantPreferencesStore(applicationContext),
            approval = ActionApproval { action ->
                handler.post {
                    updateExternalSession("Нужно подтверждение", action.description)
                    updateNotification("Нужно подтверждение действия: " + action.description.take(90))
                }
                false
            },
            onModelReply = { partial ->
                handler.post {
                    if (partial.isNotBlank()) updateExternalSession("Формирую ответ…", partial.take(180))
                }
            }
        ) { event ->
            val status = when (event.state) {
                com.vegspro.vixassistant.core.agent.AgentEvent.State.PLANNING -> "Планирую задачу…"
                com.vegspro.vixassistant.core.agent.AgentEvent.State.WAITING_FOR_APPROVAL -> "Нужно подтверждение"
                com.vegspro.vixassistant.core.agent.AgentEvent.State.RUNNING -> "Выполняю задачу…"
                com.vegspro.vixassistant.core.agent.AgentEvent.State.VERIFYING -> "Проверяю результат…"
                com.vegspro.vixassistant.core.agent.AgentEvent.State.SUCCEEDED -> "Шаг выполнен"
                com.vegspro.vixassistant.core.agent.AgentEvent.State.FAILED -> "Ошибка выполнения"
                com.vegspro.vixassistant.core.agent.AgentEvent.State.BLOCKED -> "Действие заблокировано"
                com.vegspro.vixassistant.core.agent.AgentEvent.State.CANCELLED -> "Действие отменено"
            }
            val detail = listOf(event.description, event.detail.orEmpty()).filter { it.isNotBlank() }.joinToString(" • ")
            handler.post {
                updateNotification(status + ": " + detail.take(100))
                updateExternalSession(status, detail.take(180))
            }
        }.also { backgroundAssistantEngine = it }
    }

    private fun runBackgroundAssistantCommand(command: String) {
        if (command.isBlank()) return
        stopAfterCurrentReply = false
        getSharedPreferences(VoiceSessionControlTool.PREFS, MODE_PRIVATE).edit()
            .remove(VoiceSessionControlTool.KEY_STOP_AFTER_REPLY).apply()
        if (backgroundTaskRunning) {
            speakAndResume("Я ещё выполняю предыдущую задачу. Дай мне немного времени.")
            return
        }
        backgroundTaskRunning = true
        listening = false
        awaitingFollowUpCommand = false
        stopCurrentListening()
        val generation = ++backgroundTaskGeneration
        updateNotification("Передаю запрос голосовому ИИ…")
        updateExternalSession("Думаю…", command.take(140))
        backgroundTaskExecutor.execute {
            val agentMode = getSharedPreferences("vix_assistant_ui", MODE_PRIVATE).getBoolean("agent_mode", false)
            val answer = runCatching {
                backgroundEngine().run(command, agentMode = agentMode, voiceRequest = true)
            }.getOrElse { error ->
                "Не удалось выполнить запрос в фоне: " + (error.message ?: "неизвестная ошибка")
            }
            val controlPrefs = getSharedPreferences(VoiceSessionControlTool.PREFS, MODE_PRIVATE)
            val stopAfterReply = controlPrefs.getBoolean(VoiceSessionControlTool.KEY_STOP_AFTER_REPLY, false)
            controlPrefs.edit().remove(VoiceSessionControlTool.KEY_STOP_AFTER_REPLY).apply()
            handler.post {
                if (stopped || generation != backgroundTaskGeneration) return@post
                backgroundTaskRunning = false
                stopAfterCurrentReply = stopAfterReply
                updateExternalSession("Ответ готов", answer.take(180))
                speakAndResume(answer)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        handler.post(suppressionMonitor)
        startForeground(NOTIFICATION_ID, buildNotification("Подготавливаю локальное распознавание…"))
        textToSpeech = TextToSpeech(this) { status ->
            handler.post {
                val tts = textToSpeech
                var languageStatus = if (status == TextToSpeech.SUCCESS) tts?.setLanguage(Locale("ru", "RU")) ?: TextToSpeech.ERROR else TextToSpeech.ERROR
                if (languageStatus < 0) languageStatus = tts?.setLanguage(Locale.getDefault()) ?: TextToSpeech.ERROR
                if (languageStatus < 0) languageStatus = tts?.setLanguage(Locale.US) ?: TextToSpeech.ERROR
                ttsReady = status == TextToSpeech.SUCCESS && languageStatus >= 0
            }
        }
        useSystemRussian = SpeechRecognitionSettingsStore(this).sttModelId == SpeechRecognitionSettingsStore.ANDROID_RUSSIAN
        if (useSystemRussian) {
            initializeSystemRecognizer()
        } else {
            localSpeechEngine = LocalSpeechEngine(
                context = this,
                initialSttModel = SpeechRecognitionSettingsStore(this).sttModel,
                onAudioLevel = { level ->
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastAudioLevelDispatchAt >= 50L) {
                        lastAudioLevelDispatchAt = now
                        handler.post { updateExternalSession("Слушаю…", level = level) }
                    }
                },
                onStatus = { value ->
                    handler.post {
                        updateNotification(value)
                        val visibleStatus = when {
                            value.contains("Слушаю", true) -> "Слушаю…"
                            value.contains("Загружаю", true) -> "Загружаю модель речи…"
                            value.contains("Подготавливаю", true) -> "Подготавливаю модель речи…"
                            value.contains("Собираю", true) -> "Обрабатываю речь…"
                            else -> value
                        }
                        updateExternalSession(visibleStatus, value.takeIf { it != visibleStatus })
                    }
                },
                onPartial = { phrase ->
                    handler.post {
                        if (phrase.isNotBlank()) updateExternalSession("Слышу тебя…", phrase)
                    }
                },
                onFinal = { phrase ->
                    handler.post {
                        if (micReleaseInProgress) return@post
                        listening = false
                        localSpeechEngine?.stopListening()
                        val handled = if (phrase.isNotBlank()) handleWakePhrase(phrase) else false
                        if (!stopped && (awaitingFollowUpCommand || !handled)) handler.postDelayed({ startListening() }, 500)
                    }
                },
                onError = { message ->
                    handler.post {
                        if (micReleaseInProgress) return@post
                        listening = false
                        val errorText = "Ошибка распознавания: " + message.take(140)
                        updateNotification(errorText)
                        updateExternalSession("Микрофон не запустился", message.take(180))
                        if (!stopped) handler.postDelayed({ startListening() }, 1800)
                    }
                }
        )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SYSTEM_ASSIST) {
            stopAfterCurrentReply = false
            getSharedPreferences(VoiceSessionControlTool.PREFS, MODE_PRIVATE).edit().remove(VoiceSessionControlTool.KEY_STOP_AFTER_REPLY).apply()
            micReleaseInProgress = false
            assistantInvocationActive = true
            externalSessionActive = true
            awaitingFollowUpCommand = true
            followUpExpiresAt = Long.MAX_VALUE
            WakeListenerSettings(this).silenced = false
            stopCurrentListening()
            listening = false
            if (useSystemRussian && systemRecognizer == null) initializeSystemRecognizer()
            updateNotification("Системный вызов VIX • подготавливаю распознавание")
            updateExternalSession("Подготавливаю распознавание…", "Запускаю выбранную модель и подключаю микрофон.")
            handler.postDelayed({
                if (!stopped && assistantInvocationActive) startListening()
            }, 450L)
            return START_STICKY
        }
        if (intent?.action == ACTION_SESSION_DISMISS) {
            assistantInvocationActive = false
            awaitingFollowUpCommand = false
            followUpExpiresAt = 0L
            stopAfterCurrentReply = false
            backgroundTaskGeneration++
            backgroundTaskRunning = false
            backgroundAssistantEngine?.cancelCurrentTask()
            speechGeneration++
            stopBackgroundSpeech()
            stopCurrentListening()
            listening = false
            externalSessionActive = false
            hideExternalSession()
            startService(Intent(this, VixAssistantOverlayService::class.java).setAction(VixAssistantOverlayService.ACTION_HIDE))
            handler.removeCallbacksAndMessages(null)
            stopped = true
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_ASSISTANT_CANCEL) {
            assistantInvocationActive = false
            awaitingFollowUpCommand = false
            followUpExpiresAt = 0L
            backgroundTaskGeneration++
            backgroundTaskRunning = false
            backgroundAssistantEngine?.cancelCurrentTask()
            speechGeneration++
            stopBackgroundSpeech()
            stopCurrentListening()
            listening = false
            externalSessionActive = false
            startService(Intent(this, VixAssistantOverlayService::class.java).setAction(VixAssistantOverlayService.ACTION_HIDE))
            val settings = WakeListenerSettings(this)
            if (settings.enabled && settings.backgroundAllowed && !stopped) {
                handler.postDelayed({ startListening() }, 300L)
            } else {
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_TILE_START) {
            stopAfterCurrentReply = false
            if (!WakeListenerSettings(this).enabled || !WakeListenerSettings(this).backgroundAllowed) {
                updateNotification("Сначала включи фоновое прослушивание и разреши работу в фоне в настройках VIX.")
                showWakeNotification("Открой VIX и включи фоновое прослушивание в настройках голоса.")
                return START_NOT_STICKY
            }
            micReleaseInProgress = false
            awaitingFollowUpCommand = true
            followUpExpiresAt = Long.MAX_VALUE
            // A deliberate tile tap always requests the floating voice surface,
            // even when MainActivity was underneath the Quick Settings shade.
            externalSessionActive = true
            if (android.provider.Settings.canDrawOverlays(this)) {
                startService(Intent(this, VixAssistantOverlayService::class.java).setAction(VixAssistantOverlayService.ACTION_SHOW))
            }
            // Keep the system voice session as a fallback on devices without overlay access.
            VixVoiceInteractionService.show(this, "Подключаю микрофон…")
            stopCurrentListening()
            listening = false
            updateNotification("Запускаю микрофон…")
            updateExternalSession("Подключаю микрофон…")
            val listenerSettings = WakeListenerSettings(this)
            if (listenerSettings.tileSpeakResponse && listenerSettings.wakeResponse.isNotBlank()) {
                updateExternalSession("Говорю…", listenerSettings.wakeResponse)
                speakAndResume(listenerSettings.wakeResponse)
            } else {
                updateExternalSession("Подключаю микрофон…")
                handler.postDelayed({
                    if (!stopped) startListening()
                }, 350)
                updateNotification("Запускаю распознавание речи…")
            }
            return START_STICKY
        }
        if (intent?.action == ACTION_QUIET) {
            enterQuietMode()
            return START_STICKY
        }
        if (intent?.action == ACTION_TILE_STOP) {
            awaitingFollowUpCommand = false
            followUpExpiresAt = 0L
            hideExternalSession()
            startService(Intent(this, VixAssistantOverlayService::class.java).setAction(VixAssistantOverlayService.ACTION_HIDE))
            stopCurrentListening()
            listening = false
            handler.postDelayed({ startListening() }, 250)
            updateNotification("Фоновое ожидание имени ассистента возобновлено.")
            return START_STICKY
        }
        if (intent?.action == ACTION_RELEASE_MIC) {
            // Block late recognizer callbacks from restarting capture during ownership transfer.
            micReleaseInProgress = true
            handler.removeCallbacksAndMessages(null)
            stopCurrentListening()
            if (useSystemRussian) {
                val recognizer = systemRecognizer
                systemRecognizer = null
                if (recognizer != null) {
                    runCatching { recognizer.cancel() }
                    runCatching { recognizer.destroy() }
                }
            }
            listening = false
            acknowledgeMicRelease()
            return START_STICKY
        }
        if (intent?.action == ACTION_ACK_WAKE) {
            pendingWakeIntent = null
            micReleaseInProgress = false
            if (useSystemRussian && systemRecognizer == null) initializeSystemRecognizer()
            updateNotification("Ожидаю имя «" + AssistantPreferencesStore(this).assistantName + "»")
            if (!listening && !stopped) handler.postDelayed({ startListening() }, 250)
            return START_STICKY
        }
        if (intent?.action == ACTION_SYNC_MODE) {
            if (WakeListenerSettings(this).silenced) {
                awaitingFollowUpCommand = false
                followUpExpiresAt = 0L
                stopCurrentListening()
                listening = false
                updateNotification("Режим тишины. Скажи VIX или настроенную фразу пробуждения.")
            }
            if (!listening && !stopped) handler.postDelayed({ startListening() }, 250)
            return START_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            WakeListenerSettings(this).enabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        val settings = WakeListenerSettings(this)
        if (!settings.backgroundAllowed || !settings.enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        startListening()
        return START_STICKY
    }

    private fun startListening() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            listening = false
            updateNotification("Нет разрешения на микрофон. Открой VIX и разреши доступ.")
            updateExternalSession("Нет доступа к микрофону", "Разреши VIX использовать микрофон в настройках Android.")
            return
        }
        if (!awaitingFollowUpCommand && ListeningSuppression.shouldPause(this)) { listeningSuppressed = true; listening = false; stopCurrentListening(); return }
        val settings = WakeListenerSettings(this)
        if (micReleaseInProgress || listening || stopped ||
            (!assistantInvocationActive && (!settings.enabled || !settings.backgroundAllowed))) return
        VoiceCuePlayer.play(this, VoiceCuePlayer.LISTENING)
        listeningSuppressed = false
        partialWakeHandled = false
        listening = true
        if (settings.silenced) awaitingFollowUpCommand = false
        if (!awaitingFollowUpCommand && settings.wakeMode == WakeListenerSettings.MODE_FAST && settings.preferKeywordModel) {
            val store = WakeModelStore(this)
            val installed = store.isInstalled()
            val installedMatchesConfigured = installed &&
                WakePhraseParser.normalizeForMatch(settings.wakePhrase) ==
                WakePhraseParser.normalizeForMatch(store.installedKeyword())
            // A keyword model can only detect the phrase it was trained for. Never
            // silently pretend that a "Привет Луна" model can detect "Викс".
            if (installedMatchesConfigured) {
                startKeywordListening(store)
                return
            }
            updateNotification(
                if (installed) "KWS-модель обучена на «${store.installedKeyword()}», а выбрана фраза «${settings.wakePhrase}». Перехожу на распознавание речи."
                else "KWS-модель не установлена. Перехожу на локальное распознавание фразы «${settings.wakePhrase}»."
            )
        }
        if (useSystemRussian) startSystemListening() else localSpeechEngine?.startListening()
    }

    private fun startKeywordListening(store: WakeModelStore) {
        try {
            stopKeywordListening()
            val engine = WakeWordEngine(this, store.directory)
            if (!engine.isLoaded) {
                engine.close()
                listening = false
                WakeListenerSettings(this).preferKeywordModel = false
                updateNotification("KWS-модель не загрузилась. Переключился на точное распознавание речи: " + (engine.errorMessage ?: "проверь архив"))
                handler.postDelayed({ startListening() }, 700)
                return
            }
            keywordEngine = engine
            keywordDetection.reset()
            val capture = AudioCapture()
            capture.setListener(object : AudioCapture.Listener {
                override fun onMicReady() {
                    handler.post {
                        if (usingKeywordModel && !stopped) updateNotification("Микрофон активен • ожидаю фразу «" + store.installedKeyword() + "»")
                    }
                }
                override fun onMicError(message: String) {
                    handler.post {
                        updateNotification(message)
                        stopKeywordListening()
                        listening = false
                        if (!stopped) handler.postDelayed({ startListening() }, 2500)
                    }
                }
            })
            keywordCapture = capture
            usingKeywordModel = true
            updateNotification("Запускаю микрофон для обнаружения фразы…")
            capture.start()
            val worker = Thread({
                while (!Thread.currentThread().isInterrupted && usingKeywordModel && !stopped) {
                    try {
                        val activeCapture = keywordCapture ?: break
                        val activeEngine = keywordEngine ?: break
                        val required = activeEngine.audioSamplesNeeded
                        val pos = activeCapture.getRingPos()
                        if (activeCapture.getTotalSamples() >= required) {
                            val result = activeEngine.process(activeCapture.readChunk(pos, required))
                            if (result != null) {
                                val now = android.os.SystemClock.elapsedRealtime()
                                keywordDetection.record(result.probability, result.wakeWord, activeCapture.latestRms, now)
                                val triggered = keywordDetection.evaluate(result.wakeWord, result.probability, activeCapture.latestRms, 0.55f, result.recommendedConsFrames, 0, now)
                                if (triggered != null) { handler.post { onKeywordWakeDetected(triggered) }; break }
                            }
                        }
                        Thread.sleep(120)
                    } catch (_: InterruptedException) { break }
                    catch (error: Exception) { handler.post { updateNotification("Ошибка модели пробуждения: " + (error.message ?: "ошибка")); stopKeywordListening(); listening = false; if (!stopped) handler.postDelayed({ startListening() }, 3000) }; break }
                }
            }, "VIX-KeywordSpotting")
            keywordThread = worker
            worker.start()
        } catch (error: Exception) { listening = false; stopKeywordListening(); updateNotification("Не удалось запустить модель пробуждения: " + (error.message ?: "ошибка")); if (!stopped) handler.postDelayed({ startListening() }, 3000) }
    }

    private fun onKeywordWakeDetected(word: String) {
        if (stopped || !usingKeywordModel) return
        listening = false
        stopKeywordListening()
        WakeListenerSettings(this).silenced = false
        awaitingFollowUpCommand = true
        followUpExpiresAt = SystemClock.elapsedRealtime() + FOLLOW_UP_WINDOW_MS
        updateNotification("Услышал фразу «" + word + "». Слушаю команду…")
        speakAndResume(WakeListenerSettings(this).wakeResponse)
    }

    private fun stopKeywordListening() {
        usingKeywordModel = false
        keywordThread?.interrupt(); keywordThread = null
        keywordCapture?.stop(); keywordCapture = null
        keywordEngine?.close(); keywordEngine = null
    }

    private fun initializeSystemRecognizer() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            updateNotification("Локальное распознавание недоступно. Нужен Android 12+ и русский офлайн-пакет Speech Services.")
            return
        }
        runCatching {
            systemRecognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            systemRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    val status = "Микрофон активен • ожидаю имя «" + AssistantPreferencesStore(this@WakeWordService).assistantName + "»"
                    updateNotification(status)
                    updateExternalSession("Слушаю…")
                }
                override fun onBeginningOfSpeech() {
                    val status = if (WakeListenerSettings(this@WakeWordService).silenced) "Режим тишины • жду фразу пробуждения" else "Микрофон активен • распознаю речь"
                    updateNotification(status)
                    updateExternalSession("Слышу тебя…")
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    VoiceCuePlayer.play(this@WakeWordService, VoiceCuePlayer.THINKING)
                    updateNotification(if (WakeListenerSettings(this@WakeWordService).silenced) "Проверяю фразу пробуждения…" else "Обрабатываю распознанную фразу…")
                    updateExternalSession("Думаю…")
                }
                override fun onRmsChanged(rmsdB: Float) {
                    if (!externalSessionActive) return
                    val level = ((rmsdB + 2f) / 14f).coerceIn(0f, 1f)
                    updateExternalSession("Слушаю…", level = level)
                }
                override fun onError(error: Int) {
                    if (micReleaseInProgress) return
                    val message = when (error) {
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Русский офлайн-пакет не установлен. Скачай его в Speech Services."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Системное распознавание не запустилось офлайн. Проверь русский пакет."
                        SpeechRecognizer.ERROR_NO_MATCH -> "Фраза не распознана."
                        else -> "Ошибка распознавания ($error)."
                    }
                    handler.post { handleRecognitionError(message) }
                }
                override fun onResults(results: Bundle?) {
                    if (micReleaseInProgress) return
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    handler.post { handleFinalPhrase(phrase) }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val phrase = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    handlePartialWakePhrase(phrase)
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }.onFailure { error ->
            updateNotification("Не удалось запустить русский распознаватель: " + (error.message ?: "ошибка"))
        }
    }

    private fun startSystemListening() {
        val recognizer = systemRecognizer
        if (recognizer == null) {
            listening = false
            updateNotification("Русский распознаватель недоступен. Проверь Speech Services.")
            if (!stopped) handler.postDelayed({ startListening() }, 5000)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1_500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_500L)
        }
        runCatching { recognizer.startListening(intent) }.onFailure { error ->
            listening = false
            updateNotification("Не удалось начать русское распознавание: " + (error.message ?: "ошибка"))
            if (!stopped) handler.postDelayed({ startListening() }, 1800)
        }
    }

    private fun acknowledgeMicRelease(attempt: Int = 0) {
        val released = if (useSystemRussian) {
            // destroy() is called before this check; a null reference means the service
            // has relinquished its SpeechRecognizer instance and can hand off the mic.
            systemRecognizer == null
        } else {
            localSpeechEngine?.isMicrophoneReleased() != false
        }
        if (released) {
            sendBroadcast(Intent(ACTION_MIC_RELEASED).setPackage(packageName))
            updateNotification("Микрофон передан активному диалогу VIX")
        } else if (attempt >= 40) {
            updateNotification("Не удалось подтвердить освобождение микрофона. Повтори активацию.")
        } else {
            handler.postDelayed({ acknowledgeMicRelease(attempt + 1) }, 50L)
        }
    }

    private fun stopCurrentListening() {
        if (usingKeywordModel) stopKeywordListening()
        else if (useSystemRussian) runCatching { systemRecognizer?.cancel() }
        else localSpeechEngine?.stopListening()
    }

    /**
     * Wake as soon as a partial transcript contains the configured name.
     * Waiting for the STT end-of-utterance timeout made short wake phrases feel ignored.
     */
    private fun handlePartialWakePhrase(phrase: String) {
        if (phrase.isBlank() || partialWakeHandled || micReleaseInProgress || awaitingFollowUpCommand) return
        val configuredName = WakeListenerSettings(this).wakePhrase
        if (!WakePhraseParser.isAddressedToVex(phrase, configuredName)) return
        partialWakeHandled = true
        handler.post {
            if (stopped || micReleaseInProgress) return@post
            listening = false
            if (usingKeywordModel) stopKeywordListening()
            else if (useSystemRussian) runCatching { systemRecognizer?.cancel() }
            else localSpeechEngine?.stopListening()
            val handled = handleWakePhrase(phrase)
            if (!handled) {
                partialWakeHandled = false
                if (!stopped && !awaitingFollowUpCommand) handler.postDelayed({ startListening() }, 350)
            }
        }
    }

    private fun handleFinalPhrase(phrase: String) {
        listening = false
        val handled = if (phrase.isNotBlank()) handleWakePhrase(phrase) else false
        if (!stopped && (awaitingFollowUpCommand || !handled)) handler.postDelayed({ startListening() }, 500)
    }

    private fun handleRecognitionError(message: String) {
        listening = false
        updateNotification("Ошибка распознавания: " + message.take(100))
        updateExternalSession("Ошибка распознавания", message.take(180))
        if (!stopped) handler.postDelayed({ startListening() }, 1800)
    }

    private fun handleWakePhrase(phrase: String): Boolean {
        VoiceCuePlayer.play(this, VoiceCuePlayer.REASONING)
        val settings = WakeListenerSettings(this)
        val isExternalWake = !getSharedPreferences("vix_app_state", MODE_PRIVATE).getBoolean("foreground", false)
        if (isExternalWake && WakePhraseParser.isAddressedToVex(phrase, settings.wakePhrase)) {
            externalSessionActive = true
            VixVoiceInteractionService.show(this, "Слушаю…")
        }
        val addressedCommand = if (WakePhraseParser.isAddressedToVex(phrase, settings.wakePhrase)) {
            WakePhraseParser.extractCommand(phrase, settings.wakePhrase)
        } else null

        if (WakePhraseParser.isSilenceCommand(phrase) ||
            (!addressedCommand.isNullOrBlank() && WakePhraseParser.isSilenceCommand(addressedCommand))) {
            enterQuietMode()
            return true
        }

        if (settings.silenced) {
            if (!WakePhraseParser.isAddressedToVex(phrase, settings.wakePhrase)) return true
            settings.silenced = false
            if (addressedCommand.isNullOrBlank()) {
                awaitingFollowUpCommand = true
                followUpExpiresAt = SystemClock.elapsedRealtime() + FOLLOW_UP_WINDOW_MS
                speakAndResume(settings.wakeResponse)
            } else {
                awaitingFollowUpCommand = false
                val directResult = runBackgroundAppCommand(addressedCommand)
                if (directResult != null) {
                    showWakeNotification(phrase, directResult, true)
                    speakAndResume(directResult)
                } else {
                    runBackgroundAssistantCommand(addressedCommand)
                }
            }
            return true
        }

        val awaitingCommand = awaitingFollowUpCommand &&
            SystemClock.elapsedRealtime() <= followUpExpiresAt
        if (awaitingCommand) {
            awaitingFollowUpCommand = false
            val directResult = runBackgroundAppCommand(phrase)
            if (directResult != null) {
                showWakeNotification(phrase, directResult, true)
                updateExternalSession("Готово", directResult)
                speakAndResume(directResult)
            } else {
                // Keep generic voice requests inside the background agent instead of launching MainActivity.
                runBackgroundAssistantCommand(phrase)
            }
            return true
        }

        val configuredName = settings.wakePhrase
        if (!WakePhraseParser.isAddressedToVex(phrase, configuredName)) {
            awaitingFollowUpCommand = false
            return false
        }
        val command = WakePhraseParser.extractCommand(phrase, configuredName)
        if (command.isNullOrBlank()) {
            awaitingFollowUpCommand = true
            followUpExpiresAt = SystemClock.elapsedRealtime() + FOLLOW_UP_WINDOW_MS
            speakAndResume(WakeListenerSettings(this).wakeResponse)
            return true
        }
        awaitingFollowUpCommand = false
        val directResult = runBackgroundAppCommand(command)
        if (directResult != null) {
            showWakeNotification(phrase, directResult, true)
            updateExternalSession("Готово", directResult)
            speakAndResume(directResult)
        } else {
            runBackgroundAssistantCommand(command)
        }
        return true
    }

    private fun updateExternalSession(status: String, detail: String? = null, level: Float? = null) {
        if (externalSessionActive) {
            VixVoiceInteractionService.update(this, status, detail, level)
            VixAssistantOverlayService.update(this, status, detail, level)
        }
    }

    private fun hideExternalSession() {
        if (externalSessionActive) VixVoiceInteractionService.hide(this)
        externalSessionActive = false
    }

    private fun enterQuietMode() {
        assistantInvocationActive = false
        speechGeneration++
        stopBackgroundSpeech()
        hideExternalSession()
        startService(Intent(this, VixAssistantOverlayService::class.java).setAction(VixAssistantOverlayService.ACTION_HIDE))
        getSharedPreferences("vix_tile", MODE_PRIVATE).edit().putBoolean("active", false).apply()
        runCatching {
            android.service.quicksettings.TileService.requestListeningState(
                this,
                android.content.ComponentName(this, com.vegspro.vixassistant.VixQuickSettingsTile::class.java)
            )
        }
        val settings = WakeListenerSettings(this)
        settings.silenced = true
        awaitingFollowUpCommand = false
        followUpExpiresAt = 0L
        textToSpeech?.stop()
        stopCurrentListening()
        listening = false
        updateNotification("Режим тишины. Скажи VIX или настроенную фразу пробуждения.")
        handler.postDelayed({ startListening() }, 300)
    }

    private fun speakAndResume(message: String) {
        if (WakeListenerSettings(this).silenced) return
        val generation = ++speechGeneration
        awaitingFollowUpCommand = true
        followUpExpiresAt = if (assistantInvocationActive) Long.MAX_VALUE
            else SystemClock.elapsedRealtime() + FOLLOW_UP_WINDOW_MS
        stopCurrentListening()
        if (!VoiceInteractionSettings(this).spokenResponses) {
            updateExternalSession("Готово", message.take(120))
            handler.postDelayed({ resumeAfterSpeech(generation) }, 300L)
            return
        }
        val voice = ElevenLabsSettingsStore(this).load()
        if (voice.enabled && voice.apiKey.isNotBlank() && voice.voiceId.isNotBlank()) {
            updateNotification("Готовлю голосовой ответ…")
            updateExternalSession("Готовлю голос…", message.take(100))
            Thread({
                val audio = runCatching { ElevenLabsTtsClient().synthesize(this@WakeWordService, message, voice) }
                handler.post {
                    if (generation != speechGeneration || stopped) return@post
                    audio.onSuccess { file -> startCloudSpeech(file, message, generation) }
                        .onFailure { speakWithAndroidTts(message, generation) }
                }
            }, "VIX-Background-TTS").start()
            return
        }
        speakWithAndroidTts(message, generation)
    }

    private fun startCloudSpeech(file: java.io.File, message: String, generation: Int) {
        runCatching {
            cloudTtsPlayer?.release()
            cloudTtsPlayer = android.media.MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnPreparedListener { player ->
                    if (generation != speechGeneration || stopped) {
                        player.release()
                        return@setOnPreparedListener
                    }
                    VoiceCuePlayer.play(this@WakeWordService, VoiceCuePlayer.SPEAKING)
                    updateNotification("Говорю: " + message.take(90))
                    updateExternalSession("Говорю…", message.take(100))
                    player.start()
                }
                setOnCompletionListener { player ->
                    player.release()
                    if (cloudTtsPlayer === player) cloudTtsPlayer = null
                    if (generation == speechGeneration) resumeAfterSpeech(generation)
                }
                setOnErrorListener { player, _, _ ->
                    player.release()
                    if (cloudTtsPlayer === player) cloudTtsPlayer = null
                    if (generation == speechGeneration) speakWithAndroidTts(message, generation)
                    true
                }
                prepareAsync()
            }
        }.onFailure {
            stopCloudTtsPlayer()
            if (generation == speechGeneration) speakWithAndroidTts(message, generation)
        }
    }

    private fun speakWithAndroidTts(message: String, generation: Int) {
        if (generation != speechGeneration || stopped) return
        if (!ttsReady || textToSpeech == null) {
            updateExternalSession("Ответ готов", message.take(120))
            handler.postDelayed({ resumeAfterSpeech(generation) }, 700L)
            return
        }
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (generation != speechGeneration) return
                VoiceCuePlayer.play(this@WakeWordService, VoiceCuePlayer.SPEAKING)
                updateNotification("Говорю: " + message.take(90))
                updateExternalSession("Говорю…", message.take(100))
            }
            override fun onDone(utteranceId: String?) {
                handler.post { if (generation == speechGeneration) resumeAfterSpeech(generation) }
            }
            @Deprecated("Deprecated in Android")
            override fun onError(utteranceId: String?) {
                handler.post { if (generation == speechGeneration) resumeAfterSpeech(generation) }
            }
        })
        val result = textToSpeech?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "vix-background-response")
            ?: TextToSpeech.ERROR
        if (result == TextToSpeech.ERROR) handler.postDelayed({ resumeAfterSpeech(generation) }, 700L)
    }

    private fun resumeAfterSpeech(generation: Int) {
        if (generation != speechGeneration || stopped) return
        if (stopAfterCurrentReply) {
            stopAfterCurrentReply = false
            assistantInvocationActive = false
            awaitingFollowUpCommand = false
            followUpExpiresAt = 0L
            stopCurrentListening()
            listening = false
            updateNotification("Голосовой сеанс завершён. Микрофон выключен.")
            updateExternalSession("Готово. Микрофон выключен.")
            // Keep the result visible, but do not schedule any new recognition.
            return
        }
        updateNotification("Ответил. Снова слушаю команду…")
        updateExternalSession("Слушаю…")
        awaitingFollowUpCommand = true
        followUpExpiresAt = if (assistantInvocationActive) Long.MAX_VALUE
            else SystemClock.elapsedRealtime() + FOLLOW_UP_WINDOW_MS
        handler.postDelayed({
            if (generation == speechGeneration && !stopped) startListening()
        }, 450L)
    }

    private fun stopCloudTtsPlayer() {
        runCatching { cloudTtsPlayer?.stop() }
        runCatching { cloudTtsPlayer?.release() }
        cloudTtsPlayer = null
    }

    private fun stopBackgroundSpeech() {
        textToSpeech?.stop()
        stopCloudTtsPlayer()
    }

    private fun runBackgroundAppCommand(command: String): String? {
        val value = command.trim()
        val lower = value.lowercase(Locale.ROOT)

        val mediaOperation = when {
            lower in listOf("стоп", "стоп музыка", "останови музыку", "останови воспроизведение") -> "stop"
            lower in listOf("пауза", "поставь на паузу", "приостанови музыку", "пауза музыка") -> "pause"
            lower in listOf("продолжи", "продолжай", "продолжи музыку", "включи воспроизведение") -> "play"
            lower in listOf("дальше", "далее", "следующий", "следующий трек", "следующая песня", "переключи трек") -> "next"
            lower in listOf("предыдущий", "предыдущий трек", "назад трек") -> "previous"
            lower in listOf("любимое", "в любимое", "в избранное", "добавь в избранное", "добавь в любимое", "лайкни трек", "мне нравится") -> "favorite"
            else -> null
        }
        if (mediaOperation != null) {
            val result = MediaControlsTool().execute(JSONObject().put("operation", mediaOperation).toString())
            return result.message
        }

        if (lower in listOf("открой приложение", "открой себя", "открой vix", "запусти vix", "открой викс", "запусти викс")) {
            openVixForFollowUp("Открой VIX")
            return "Открываю VIX."
        }

        val startMusic = lower in listOf("включи музыку", "запусти музыку", "начни музыку", "включи воспроизведение")
        if (startMusic) {
            val preferred = PreferredMediaAppStore(this).get()
                ?: return "Сначала скажи, в каком приложении слушать музыку, например: «Открой Кион и включи музыку»."
            val launch = AndroidAppsTool(this).execute(
                JSONObject().put("operation", "launch").put("app", preferred.label).put("rememberAsMediaApp", true).toString()
            )
            if (!launch.success) return launch.message
            val play = MediaControlsTool().execute(JSONObject().put("operation", "play").toString())
            return if (play.success) play.message else "Открыл «${preferred.label}». Выбор приложения сохранён, но оно пока не предоставило активную медиасессию. Запусти в нём любой трек один раз, и дальше VIX сможет управлять воспроизведением."
        }

        val appPattern = Regex("""^(?:открой|запусти|открывай)\s+(.+?)(?:\s+и\s+(?:включи|запусти)\s+музыку|\s+(?:для|чтобы)\s+слушать\s+музыку)?$""", RegexOption.IGNORE_CASE)
        val appMatch = appPattern.find(value)
        val operation: String
        val app: String?
        val rememberAsMediaApp: Boolean
        when {
            appMatch != null -> {
                operation = "launch"
                app = appMatch.groupValues[1].trim()
                rememberAsMediaApp = lower.contains("музык")
            }
            lower.startsWith("закрой ") || lower.startsWith("сверни ") || lower in listOf("закрой приложение", "сверни приложение", "домой", "на главный экран") -> {
                operation = "close"
                app = null
                rememberAsMediaApp = false
            }
            else -> return null
        }
        val payload = JSONObject().put("operation", operation)
        if (app != null) payload.put("app", app)
        if (rememberAsMediaApp) payload.put("rememberAsMediaApp", true)
        val result = AndroidAppsTool(this).execute(payload.toString())
        if (!result.success) return "Не удалось выполнить фоновую команду: ${result.message}"
        if (rememberAsMediaApp) {
            val play = MediaControlsTool().execute(JSONObject().put("operation", "play").toString())
            if (play.success) return result.message + " " + play.message
            return result.message + " Запомнил это приложение для музыки. Чтобы начать воспроизведение, выбери трек в самом приложении один раз."
        }
        return result.message
    }

    private fun openVixForFollowUp(command: String) {
        hideExternalSession()
        awaitingFollowUpCommand = false
        val open = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_WAKE_UTTERANCE, command)
            putExtra(MainActivity.EXTRA_WAKE_ALREADY_EXECUTED, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        try {
            startActivity(open)
            updateNotification("Передал команду VIX: «" + command.take(90) + "»")
        } catch (_: Exception) {
            // Android may block background activity launches. The notification remains a user-approved fallback.
            showWakeNotification(command)
        }
    }

    private fun showWakeNotification(utterance: String, result: String? = null, alreadyExecuted: Boolean = false) {
        val open = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_WAKE_UTTERANCE, utterance)
            putExtra(MainActivity.EXTRA_WAKE_ALREADY_EXECUTED, alreadyExecuted)
            putExtra(MainActivity.EXTRA_WAKE_RESULT, result)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openPending = PendingIntent.getActivity(
            this, 20, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        pendingWakeIntent = openPending
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(result?.take(120) ?: "Услышал: «$utterance»", openPending))
    }

    private fun buildNotification(message: String, contentIntent: PendingIntent? = null): Notification {
        val stopIntent = Intent(this, WakeWordService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(this, 21, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSmallIcon(com.vegspro.vixassistant.R.drawable.ic_vix_notification)
            .setContentTitle("VIX Assistant • " + AssistantPreferencesStore(this).assistantName)
            .setContentText(message)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(android.R.drawable.ic_media_pause, "Выключить", stopPending)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message, pendingWakeIntent))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Фоновое пробуждение VIX", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Постоянное уведомление при включённом фоновом ожидании имени ассистента" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        assistantInvocationActive = false
        backgroundTaskGeneration++
        backgroundTaskExecutor.shutdownNow()
        backgroundAssistantEngine?.cancelCurrentTask()
        backgroundAssistantEngine = null
        speechGeneration++
        stopBackgroundSpeech()
        hideExternalSession()
        stopped = true
        handler.removeCallbacks(suppressionMonitor)
        handler.removeCallbacksAndMessages(null)
        stopKeywordListening()
        localSpeechEngine?.close()
        localSpeechEngine = null
        systemRecognizer?.destroy()
        systemRecognizer = null
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.vegspro.vixassistant.action.STOP_WAKE_LISTENER"
        const val ACTION_TILE_START = "com.vegspro.vixassistant.action.TILE_START_CONVERSATION"
        const val ACTION_SYSTEM_ASSIST = "com.vegspro.vixassistant.action.SYSTEM_ASSIST_INVOCATION"
        const val ACTION_ASSISTANT_CANCEL = "com.vegspro.vixassistant.action.CANCEL_SYSTEM_ASSIST"
        const val ACTION_SESSION_DISMISS = "com.vegspro.vixassistant.action.DISMISS_VOICE_SESSION"
        const val ACTION_TILE_STOP = "com.vegspro.vixassistant.action.TILE_STOP_CONVERSATION"
        const val ACTION_QUIET = "com.vegspro.vixassistant.action.QUIET_UNTIL_WAKE_PHRASE"
        const val ACTION_RELEASE_MIC = "com.vegspro.vixassistant.action.RELEASE_WAKE_MIC"
        const val ACTION_MIC_RELEASED = "com.vegspro.vixassistant.action.WAKE_MIC_RELEASED"
        const val ACTION_ACK_WAKE = "com.vegspro.vixassistant.action.ACK_WAKE"
        const val ACTION_SYNC_MODE = "com.vegspro.vixassistant.action.SYNC_WAKE_MODE"
        private const val CHANNEL_ID = "vix_wake_listener"
        private const val NOTIFICATION_ID = 4102
        private const val FOLLOW_UP_WINDOW_MS = 8_000L
    }
}
