package com.vegspro.vixassistant.core.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/** OpenAI-compatible cloud speech-to-text. Audio is sent only after the user speaks. */
class CloudSpeechEngine(
    context: Context,
    endpoint: String,
    model: String,
    apiKey: String,
    private val onStatus: (String) -> Unit,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onError: (String) -> Unit,
) : AutoCloseable {
    companion object {
        private const val TAG = "VixCloudSpeech"
        private const val SAMPLE_RATE = 16_000
        private const val FRAME_SAMPLES = 320
        private const val MAX_RECORDING_MS = 25_000L
        private const val END_SILENCE_MS = 1_250L
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)
    @Volatile private var active = false
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var endpointUrl = endpoint
    @Volatile private var modelName = model
    @Volatile private var bearerKey = apiKey
    private var captureJob: Job? = null

    fun configure(endpoint: String, model: String, apiKey: String) {
        endpointUrl = endpoint.trim()
        modelName = model.trim()
        bearerKey = apiKey.trim()
    }

    fun startListening() {
        if (!running.compareAndSet(false, true)) return
        active = true
        captureJob = scope.launch {
            try {
                captureAndTranscribe()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.e(TAG, "Cloud STT failed", error)
                onError(error.message ?: "Облачное распознавание не удалось")
            } finally {
                active = false
                recorder?.let { record ->
                    runCatching { if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop() }
                    runCatching { record.release() }
                }
                recorder = null
                running.set(false)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun captureAndTranscribe() {
        check(appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            "Нет разрешения на микрофон. Разреши доступ и повтори попытку."
        }
        onStatus("Слушаю… (облачное STT)")
        val minBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBytes > 0) { "Android не смог подготовить аудиобуфер ($minBytes)" }
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBytes, FRAME_SAMPLES * 2 * 8)
        )
        check(record.state == AudioRecord.STATE_INITIALIZED) {
            record.release()
            "Не удалось открыть микрофон для облачного распознавания"
        }
        recorder = record
        record.startRecording()
        val pcm = ByteArrayOutputStream()
        val frame = ShortArray(FRAME_SAMPLES)
        val startedAt = System.currentTimeMillis()
        val voiceGate = AdaptiveVoiceActivityDetector(endSilenceMs = END_SILENCE_MS)
        var speechStarted = false
        while (active && System.currentTimeMillis() - startedAt < MAX_RECORDING_MS) {
            val count = record.read(frame, 0, frame.size, AudioRecord.READ_BLOCKING)
            if (count < 0) {
                if (!active) break
                error("Ошибка чтения микрофона ($count)")
            }
            if (count == 0) continue
            var energy = 0.0
            for (i in 0 until count) {
                val sample = frame[i].toInt()
                energy += sample.toDouble() * sample.toDouble()
            }
            val rms = sqrt(energy / count) / 32768.0
            val gate = voiceGate.observe(rms, System.currentTimeMillis())
            if (gate.speechStarted) speechStarted = true
            if (gate.speechEnded && speechStarted) break
            // Keep the full audio including the quiet lead-in and trailing pause:
            // the recognizer benefits from context and the VAD only controls endpointing.
            val bytes = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) bytes.putShort(frame[i])
            pcm.write(bytes.array())
        }
        val userStopped = !active
        active = false
        runCatching { record.stop() }
        if (!speechStarted || pcm.size() < SAMPLE_RATE) {
            if (userStopped) return
            error("Не услышал фразу. Попробуй сказать чуть громче.")
        }
        onStatus("Отправляю аудио на сервер распознавания…")
        val wav = makeWav(pcm.toByteArray())
        val transcript = transcribe(wav)
        check(transcript.isNotBlank()) { "Сервер не вернул распознанный текст." }
        onPartial(transcript)
        onFinal(transcript)
    }

    private fun transcribe(wav: ByteArray): String {
        val endpoint = endpointUrl
        val model = modelName.ifBlank { "whisper-1" }
        val key = bearerKey
        require(key.isNotBlank()) { "Укажи API-ключ облачного STT в настройках." }
        val url = URL(endpoint)
        require(url.protocol.equals("https", true) && url.host.isNotBlank() && url.userInfo == null &&
            (url.port == -1 || url.port == 443)) { "Для облачного STT разрешён только публичный HTTPS endpoint." }
        val addresses = InetAddress.getAllByName(url.host)
        require(addresses.isNotEmpty() && addresses.none {
            it.isAnyLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress ||
                it.isSiteLocalAddress || it.isMulticastAddress
        }) { "Локальные адреса нельзя использовать как облачный STT endpoint." }

        val boundary = "----VIXSTT" + System.nanoTime().toString()
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            connection.setRequestProperty("Accept", "application/json")
            DataOutputStream(connection.outputStream).use { output ->
                fun field(name: String, value: String) {
                    output.writeBytes("--$boundary\r\n")
                    output.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    output.write(value.toByteArray(Charsets.UTF_8))
                    output.writeBytes("\r\n")
                }
                field("model", model)
                field("language", "ru")
                field("response_format", "json")
                output.writeBytes("--$boundary\r\n")
                output.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"vix-speech.wav\"\r\n")
                output.writeBytes("Content-Type: audio/wav\r\n\r\n")
                output.write(wav)
                output.writeBytes("\r\n--$boundary--\r\n")
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(500_000) }.orEmpty()
            if (status !in 200..299) error("STT сервер вернул HTTP $status: " + body.take(350))
            return runCatching { org.json.JSONObject(body).optString("text").trim() }
                .getOrDefault(body.trim())
        } finally {
            connection.disconnect()
        }
    }

    private fun makeWav(pcm: ByteArray): ByteArray {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        val dataSize = pcm.size
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(1)
        header.putInt(SAMPLE_RATE)
        header.putInt(SAMPLE_RATE * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize)
        return header.array() + pcm
    }

    fun stopListening() {
        active = false
        recorder?.let { runCatching { if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop() } }
    }

    override fun close() {
        stopListening()
        captureJob?.cancel()
        scope.cancel()
    }
}
