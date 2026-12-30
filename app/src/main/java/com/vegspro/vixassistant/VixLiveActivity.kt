package com.vegspro.vixassistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.Executors

private class VixLivePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("vix_live_preferences", Context.MODE_PRIVATE)
    var tokenUrl: String
        get() = prefs.getString("token_url", "") ?: ""
        set(value) { prefs.edit().putString("token_url", value.trim()).apply() }
    var accessGate: String
        get() = prefs.getString("access_gate", "") ?: ""
        set(value) { prefs.edit().putString("access_gate", value.trim()).apply() }
}

class VixLiveActivity : ComponentActivity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var preferences: VixLivePreferences
    private var controller: VixRealtimeController? = null
    private var permissionAction: (() -> Unit)? = null
    private var status by mutableStateOf("Настрой подключение к VIX Live.")
    private var transcript by mutableStateOf("")
    private var connected by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) permissionAction?.invoke() else status = "Для Live-разговора нужен доступ к микрофону."
        permissionAction = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = VixLivePreferences(this)
        val chatContext = intent.getStringExtra("vix_context").orEmpty()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF398BFF), background = Color(0xFF070B14), surface = Color(0xFF101A2B))) {
                var endpoint by remember { mutableStateOf(preferences.tokenUrl) }
                var gate by remember { mutableStateOf(preferences.accessGate) }
                Surface(Modifier.fillMaxSize(), color = Color(0xFF070B14)) {
                    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            IconButton(onClick = { finish() }) { Icon(Icons.Default.ArrowBack, null) }
                            Column(Modifier.weight(1f)) {
                                Text("VIX Live", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                                Text("Двусторонний голосовой канал", color = Color(0xFF91A4C2), fontSize = 12.sp)
                            }
                            Icon(Icons.Default.GraphicEq, null, tint = Color(0xFF398BFF), modifier = Modifier.size(30.dp))
                        }
                        OutlinedTextField(endpoint, { endpoint = it }, Modifier.fillMaxWidth(), label = { Text("URL Cloudflare Worker /token") }, placeholder = { Text("https://your-worker.workers.dev/token") }, singleLine = true)
                        OutlinedTextField(gate, { gate = it }, Modifier.fillMaxWidth(), label = { Text("Ключ доступа Worker") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                        OutlinedButton(onClick = {
                            preferences.tokenUrl = endpoint
                            preferences.accessGate = gate
                            status = "Настройки сохранены на устройстве."
                        }, Modifier.fillMaxWidth()) { Text("Сохранить подключение") }
                        Button(onClick = {
                            preferences.tokenUrl = endpoint
                            preferences.accessGate = gate
                            if (!endpoint.startsWith("https://") || gate.isBlank()) status = "Укажи HTTPS URL Worker и ключ доступа."
                            else if (ContextCompat.checkSelfPermission(this@VixLiveActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startLive(chatContext)
                            else { permissionAction = { startLive(chatContext) }; micPermission.launch(Manifest.permission.RECORD_AUDIO) }
                        }, Modifier.fillMaxWidth(), enabled = !busy && !connected) {
                            Icon(Icons.Default.Mic, null); Spacer(Modifier.width(8.dp)); Text("Начать живой разговор")
                        }
                        OutlinedButton(onClick = { stopLive() }, Modifier.fillMaxWidth(), enabled = connected || busy) {
                            Icon(Icons.Default.Stop, null); Spacer(Modifier.width(8.dp)); Text("Завершить разговор")
                        }
                        Text(status, color = if (status.startsWith("Ошибка")) Color(0xFFFF7777) else Color(0xFF91A4C2), fontSize = 13.sp)
                        Text("Расшифровка", fontWeight = FontWeight.SemiBold)
                        Surface(Modifier.fillMaxWidth().heightIn(min = 180.dp), color = Color(0xFF101A2B), shape = MaterialTheme.shapes.large) {
                            Text(transcript.ifBlank { "Здесь появятся твои фразы и ответы VIX." }, Modifier.padding(14.dp), color = Color(0xFFEAF1FF), fontSize = 14.sp)
                        }
                        Text("Worker хранит основной OpenAI API-ключ на сервере и выдаёт приложению короткоживущий токен. Сам ключ OpenAI в APK не сохраняется.", color = Color(0xFF91A4C2), fontSize = 11.sp)
                    }
                }
            }
        }
    }

    private fun startLive(chatContext: String) {
        if (busy || connected) return
        busy = true
        status = "Получаю временный токен…"
        executor.execute {
            try {
                val c = URL(preferences.tokenUrl).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.connectTimeout = 15000
                c.readTimeout = 20000
                c.doOutput = true
                c.setRequestProperty("Authorization", "Bearer " + preferences.accessGate)
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("Cache-Control", "no-store")
                c.outputStream.use { it.write(JSONObject().put("model", "gpt-realtime-2.1").toString().toByteArray(Charsets.UTF_8)) }
                val code = c.responseCode
                val body = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
                c.disconnect()
                if (code !in 200..299) throw IllegalStateException("Worker HTTP " + code + ": " + body.take(250))
                val json = JSONObject(body)
                val token = json.optJSONObject("client_secret")?.optString("value").orEmpty().ifBlank { json.optString("value") }
                if (token.isBlank()) throw IllegalStateException("Worker не вернул временный токен.")
                controller = VixRealtimeController(this, executor, token, chatContext,
                    { text -> runOnUiThread { status = text; if (text.startsWith("Ошибка")) busy = false } },
                    { text -> runOnUiThread { transcript = (transcript + text).takeLast(12000) } },
                    { runOnUiThread { connected = true; busy = false } },
                    { runOnUiThread { connected = false; busy = false } }
                ).also { it.connect() }
            } catch (e: Exception) {
                runOnUiThread { status = "Ошибка подключения: " + (e.message ?: "сеть недоступна"); busy = false }
            }
        }
    }

    private fun stopLive() {
        controller?.close()
        controller = null
        connected = false
        busy = false
        status = "Разговор завершён."
    }

    override fun onDestroy() {
        stopLive()
        executor.shutdownNow()
        super.onDestroy()
    }
}

private class VixRealtimeController(
    private val context: Context,
    private val executor: java.util.concurrent.ExecutorService,
    private val token: String,
    private val chatContext: String,
    private val onStatus: (String) -> Unit,
    private val onText: (String) -> Unit,
    private val onConnected: () -> Unit,
    private val onClosed: () -> Unit
) {
    private var factory: PeerConnectionFactory? = null
    private var peer: PeerConnection? = null
    private var audioModule: JavaAudioDeviceModule? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: org.webrtc.AudioTrack? = null
    private var dataChannel: DataChannel? = null
    @Volatile private var closed = false
    @Volatile private var answerSent = false

    fun connect() {
        try {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions())
            audioModule = JavaAudioDeviceModule.builder(context).setUseHardwareAcousticEchoCanceler(true).setUseHardwareNoiseSuppressor(true).createAudioDeviceModule()
            factory = PeerConnectionFactory.builder().setAudioDeviceModule(audioModule).createPeerConnectionFactory()
            val servers = listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
            val config = PeerConnection.RTCConfiguration(servers).apply { sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN }
            peer = factory!!.createPeerConnection(config, object : PeerConnection.Observer {
                override fun onSignalingChange(state: PeerConnection.SignalingState) {}
                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                    if (state == PeerConnection.IceConnectionState.CONNECTED || state == PeerConnection.IceConnectionState.COMPLETED) {
                        onStatus("VIX Live подключён"); onConnected()
                    } else if (state == PeerConnection.IceConnectionState.FAILED || state == PeerConnection.IceConnectionState.DISCONNECTED) onStatus("Ошибка: WebRTC-соединение потеряно.")
                }
                override fun onIceConnectionReceivingChange(receiving: Boolean) {}
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
                    if (state == PeerConnection.IceGatheringState.COMPLETE && !answerSent) {
                        answerSent = true
                        executor.execute { exchangeSdp(peer?.localDescription?.description.orEmpty()) }
                    }
                }
                override fun onIceCandidate(candidate: IceCandidate) {}
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
                override fun onAddStream(stream: MediaStream) {}
                override fun onRemoveStream(stream: MediaStream) {}
                override fun onDataChannel(channel: DataChannel) { attachChannel(channel) }
                override fun onRenegotiationNeeded() {}
                override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) { (receiver.track() as? org.webrtc.AudioTrack)?.setEnabled(true) }
            }) ?: throw IllegalStateException("Не удалось создать PeerConnection.")
            audioSource = factory!!.createAudioSource(MediaConstraints())
            audioTrack = factory!!.createAudioTrack("vix-live-microphone", audioSource).apply { setEnabled(true) }
            peer!!.addTrack(audioTrack, listOf("vix-live"))
            dataChannel = peer!!.createDataChannel("oai-events", DataChannel.Init())
            attachChannel(dataChannel!!)
            peer!!.createOffer(object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription) {
                    peer?.setLocalDescription(object : SdpObserver {
                        override fun onSetSuccess() { onStatus("Собираю сетевые маршруты…") }
                        override fun onSetFailure(error: String) { onStatus("Ошибка SDP: " + error) }
                        override fun onCreateSuccess(description: SessionDescription) {}
                        override fun onCreateFailure(error: String) {}
                    }, description)
                }
                override fun onSetSuccess() {}
                override fun onCreateFailure(error: String) { onStatus("Ошибка WebRTC offer: " + error) }
                override fun onSetFailure(error: String) {}
            }, MediaConstraints())
        } catch (e: Exception) { onStatus("Ошибка WebRTC: " + (e.message ?: "инициализация не удалась")); onClosed() }
    }

    private fun attachChannel(channel: DataChannel) {
        channel.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {
                if (channel.state() == DataChannel.State.OPEN) {
                    val contextPart = if (chatContext.isBlank()) "" else "\n\nНедавний контекст текстового чата:\n" + chatContext
                    val instructions = "Ты VIX, голосовой ассистент пользователя. Говори на русском естественно и кратко. Учитывай историю ниже и понимай просьбы отменить или изменить предыдущий ответ. Не утверждай, что выполнил действия на телефоне: в этой версии Live-инструменты устройства ещё не подключены." + contextPart
                    val update = JSONObject().put("type", "session.update").put("session",
                        JSONObject().put("type", "realtime").put("instructions", instructions).put("audio",
                            JSONObject().put("input",
                                JSONObject().put("transcription", JSONObject().put("model", "gpt-4o-mini-transcribe").put("language", "ru"))
                                    .put("turn_detection", JSONObject().put("type", "server_vad").put("create_response", true).put("interrupt_response", true))
                            ).put("output", JSONObject().put("voice", "marin"))
                        )
                    )
                    send(update)
                }
            }
            override fun onMessage(buffer: DataChannel.Buffer) {
                if (buffer.binary) return
                val bytes = ByteArray(buffer.data.remaining()); buffer.data.get(bytes)
                try {
                    val event = JSONObject(String(bytes, Charsets.UTF_8))
                    when (event.optString("type")) {
                        "conversation.item.input_audio_transcription.completed" -> {
                            val text = event.optString("transcript"); if (text.isNotBlank()) onText("Ты: " + text + "\n")
                        }
                        "response.audio_transcript.delta" -> {
                            val text = event.optString("delta"); if (text.isNotBlank()) onText("VIX: " + text)
                        }
                        "response.audio_transcript.done" -> onText("\n")
                        "error" -> onStatus("Ошибка Live: " + event.optJSONObject("error")?.optString("message").orEmpty())
                    }
                } catch (_: Exception) {}
            }
        })
    }

    private fun send(json: JSONObject) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        dataChannel?.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))
    }

    private fun exchangeSdp(offer: String) {
        try {
            val c = URL("https://api.openai.com/v1/realtime/calls").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.connectTimeout = 20000; c.readTimeout = 30000; c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer " + token)
            c.setRequestProperty("Content-Type", "application/sdp")
            c.outputStream.use { it.write(offer.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
            c.disconnect()
            if (code !in 200..299) throw IllegalStateException("Realtime API HTTP " + code + ": " + body.take(300))
            peer?.setRemoteDescription(object : SdpObserver {
                override fun onSetSuccess() { onStatus("VIX Live подключён"); onConnected() }
                override fun onSetFailure(error: String) { onStatus("Ошибка SDP answer: " + error) }
                override fun onCreateSuccess(description: SessionDescription) {}
                override fun onCreateFailure(error: String) {}
            }, SessionDescription(SessionDescription.Type.ANSWER, body))
        } catch (e: Exception) { onStatus("Ошибка Realtime API: " + (e.message ?: "сеть недоступна")); onClosed() }
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { dataChannel?.close() }; runCatching { peer?.close() }
        runCatching { audioTrack?.dispose() }; runCatching { audioSource?.dispose() }
        runCatching { peer?.dispose() }; runCatching { factory?.dispose() }; runCatching { audioModule?.release() }
        dataChannel = null; peer = null; audioTrack = null; audioSource = null; factory = null; audioModule = null
        onClosed()
    }
}
