package com.vegspro.vixassistant.core.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.audiofx.AcousticEchoCanceler
import android.media.MediaRecorder
import android.util.Log
import audio.soniqo.speech.ModelManager
import audio.soniqo.speech.PipelineMode
import audio.soniqo.speech.SpeechConfig
import audio.soniqo.speech.SpeechEvent
import audio.soniqo.speech.SpeechPipeline
import audio.soniqo.speech.SttModel
import audio.soniqo.speech.SttBackend
import audio.soniqo.speech.TtsModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local, app-owned speech input. No Android SpeechRecognizer callback timing:
 * audio is captured once as 16 kHz PCM and fed into a VAD/STT pipeline that
 * owns its utterance boundaries and emits a final transcript only after the VAD and turn detector close the utterance.
 */
class LocalSpeechEngine(
    context: Context,
    private val onStatus: (String) -> Unit,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onModelProgress: (Long, Long) -> Unit = { _, _ -> },
    private val onAudioLevel: (Float) -> Unit = {},
    initialSttModel: SttModel = SttModel.PARAKEET_EOU,
) : AutoCloseable {
    companion object {
        private const val TAG = "VixLocalSpeech"
        private const val SAMPLE_RATE = 16_000
        private const val FRAME_SAMPLES = 512
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loading = AtomicBoolean(false)
    private val restartPending = AtomicBoolean(false)
    @Volatile private var selectedSttModel: SttModel = initialSttModel
    @Volatile private var pipeline: SpeechPipeline? = null
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile private var recording = false
    @Volatile private var startRequested = false
    @Volatile private var pipelineStarted = false
    private var eventJob: Job? = null
    private var captureJob: Job? = null

    fun startListening() {
        startRequested = true
        if (recording) return
        if (!loading.compareAndSet(false, true)) {
            if (restartPending.compareAndSet(false, true)) {
                scope.launch {
                    try {
                        while (loading.get() && startRequested) delay(60)
                        if (startRequested && !recording) startListening()
                    } finally {
                        restartPending.set(false)
                    }
                }
            }
            return
        }
        captureJob = scope.launch {
            try {
                ensurePipeline()
                if (!startRequested) return@launch
                val activePipeline = pipeline ?: error("Локальный речевой движок не инициализирован")
                check(appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    "Нет разрешения на использование микрофона"
                }
                val minBytes = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT
                )
                check(minBytes > 0) { "Android не смог выделить аудиобуфер ($minBytes)" }
                val record = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_FLOAT,
                    maxOf(minBytes, FRAME_SAMPLES * 4 * 4)
                )
                check(record.state == AudioRecord.STATE_INITIALIZED) {
                    record.release()
                    "Не удалось открыть микрофон для локального распознавания"
                }
                if (!startRequested) {
                    record.release()
                    return@launch
                }
                recorder = record
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = runCatching { AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true } }.getOrNull()
                }
                if (!pipelineStarted) {
                    activePipeline.start()
                    pipelineStarted = true
                }
                record.startRecording()
                recording = true
                onStatus("Слушаю локально…")
                val frame = FloatArray(FRAME_SAMPLES)
                while (recording) {
                    val count = record.read(frame, 0, frame.size, AudioRecord.READ_BLOCKING)
                    if (count > 0) {
                        var energy = 0.0
                        for (i in 0 until count) energy += frame[i] * frame[i]
                        val rms = kotlin.math.sqrt(energy / count).toFloat()
                        onAudioLevel((rms * 18f).coerceIn(0f, 1f))
                        if (count == frame.size) {
                            activePipeline.pushAudio(frame)
                        } else {
                            activePipeline.pushAudio(frame.copyOf(count))
                        }
                    } else if (count < 0 && recording) {
                        error("Ошибка чтения микрофона ($count)")
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.e(TAG, "Local speech capture failed", error)
                onError(error.message ?: "Не удалось запустить локальное распознавание")
            } finally {
                recording = false
                recorder?.let { runCatching { if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop() }; runCatching { it.release() } }
                recorder = null
                echoCanceler?.let { runCatching { it.enabled = false }; runCatching { it.release() } }
                echoCanceler = null
                loading.set(false)
            }
        }
    }

    private suspend fun ensurePipeline() {
        if (pipeline != null) return
        onStatus("Подготавливаю локальную модель речи…")
        val selectedBackend = if (selectedSttModel == SttModel.NEMOTRON_MULTILINGUAL) SttBackend.LITERT else SttBackend.ONNX
        val modelDir = ModelManager.ensureModels(
            context = appContext,
            sttModel = selectedSttModel,
            sttBackend = selectedBackend,
            ttsModel = TtsModel.POCKET,
            enableSmartTurn = true,
            enableEnhancer = true,
            onProgress = { progress ->
                onModelProgress(progress.totalBytesDownloaded, progress.totalBytes)
                val downloadedMb = progress.totalBytesDownloaded / (1024.0 * 1024.0)
                val totalMb = progress.totalBytes / (1024.0 * 1024.0)
                val percent = if (progress.totalBytes > 0L) (progress.totalBytesDownloaded * 100L / progress.totalBytes).coerceIn(0L, 100L) else 0L
                onStatus("Загружаю речевую модель: %.1f / %.1f МБ • %d%%".format(java.util.Locale.US, downloadedMb, totalMb, percent))
            }
        )
        val created = SpeechPipeline(
            SpeechConfig(
                modelDir = modelDir,
                useNnapi = false,
                sttModel = selectedSttModel,
                sttBackend = selectedBackend,
                language = when (selectedSttModel) {
                    SttModel.NEMOTRON_MULTILINGUAL -> "ru"
                    SttModel.CANARY -> "en"
                    else -> "auto"
                },
                ttsModel = TtsModel.POCKET,
                pipelineMode = PipelineMode.TRANSCRIBE_ONLY,
                emitPartialTranscriptions = true,
                partialTranscriptionInterval = 0.7f,
                endOfSpeechSilenceSec = 0.75f,
                enableSmartTurn = true,
                turnCompletionThreshold = 0.68f,
                turnCompletionMaxSilenceSec = 2.5f,
            )
        )
        pipeline = created
        eventJob = scope.launch {
            created.events.collect { event ->
                when (event) {
                    SpeechEvent.SpeechStarted -> onStatus("Слушаю тебя…")
                    SpeechEvent.SpeechEnded -> onStatus("Собираю полную фразу…")
                    is SpeechEvent.PartialTranscription -> {
                        if (event.text.isNotBlank()) onPartial(event.text)
                    }
                    is SpeechEvent.TranscriptionCompleted -> {
                        val transcript = event.text.trim()
                        if (transcript.isNotBlank()) {
                            onPartial(transcript)
                            onFinal(transcript)
                        }
                    }
                    is SpeechEvent.Error -> onError(event.message)
                    else -> Unit
                }
            }
        }
        onStatus("Локальное распознавание готово")
    }

    /** Switches the recognizer without changing the LLM or the speech output engine. */
    fun setSttModel(model: SttModel) {
        if (selectedSttModel == model) return
        stopListening()
        captureJob?.cancel()
        eventJob?.cancel()
        pipeline?.let { speech ->
            runCatching { speech.stop() }
            runCatching { speech.close() }
        }
        pipeline = null
        pipelineStarted = false
        selectedSttModel = model
    }

    fun isMicrophoneReleased(): Boolean = !recording && recorder == null

    fun stopListening() {
        startRequested = false
        recording = false
        recorder?.let { record ->
            runCatching { if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop() }
        }
    }

    override fun close() {
        stopListening()
        captureJob?.cancel()
        eventJob?.cancel()
        pipeline?.let { speech ->
            runCatching { speech.stop() }
            runCatching { speech.close() }
        }
        pipeline = null
        pipelineStarted = false
        scope.cancel()
    }
}
