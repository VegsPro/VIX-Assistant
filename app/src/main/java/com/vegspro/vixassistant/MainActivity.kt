package com.vegspro.vixassistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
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
import com.vegspro.vixassistant.core.tools.LocalCommandExecutor
import com.vegspro.vixassistant.core.voice.WakePhraseParser
import java.util.Locale

private val Night = Color(0xFF070B14)
private val Panel = Color(0xFF101A2B)
private val Blue = Color(0xFF398BFF)
private val Muted = Color(0xFF91A4C2)

class MainActivity : ComponentActivity() {
    private var recognizer: SpeechRecognizer? = null
    private lateinit var executor: LocalCommandExecutor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        executor = LocalCommandExecutor(this)
        setContent { VixTheme { AssistantHome(
            onListen = { startOfflineListening() },
            onCommand = { command -> processCommand(command) },
            onStatus = { status -> statusText = status },
            onResponse = { response -> responseText = response },
            initialStatus = if (isOfflineRecognitionAvailable()) "Офлайн-распознавание доступно" else "На устройстве нет локального распознавания речи"
        ) } }
    }

    private var statusText by mutableStateOf("Готов")
    private var responseText by mutableStateOf("Нажми микрофон и скажи: «Векс, включи музыку».")

    private fun isOfflineRecognitionAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)

    private fun startOfflineListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            statusText = "Нужно разрешение на микрофон"
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            statusText = "Нет локального распознавания"
            responseText = "Для работы без интернета установи офлайн-пакет распознавания речи в настройках Android. Облачный распознаватель не используется."
            return
        }
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this).also { speech ->
                speech.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { statusText = "Слушаю..." }
                    override fun onBeginningOfSpeech() { statusText = "Распознаю речь..." }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { statusText = "Обрабатываю..." }
                    override fun onError(error: Int) {
                        statusText = "Не удалось распознать речь (код $error)"
                    }
                    override fun onResults(results: Bundle?) {
                        val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        statusText = "Распознано"
                        processCommand(heard)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                speech.startListening(intent)
            }
        } catch (e: Exception) {
            statusText = "Ошибка запуска распознавания"
            responseText = "Локальный распознаватель недоступен на этом устройстве."
        }
    }

    private fun processCommand(utterance: String) {
        val command = WakePhraseParser.extractCommand(utterance)
        if (command == null) {
            responseText = if (WakePhraseParser.isAddressedToVex(utterance)) {
                "Я здесь. Что сделать?"
            } else {
                "Я не услышал обращение «Векс». Скажи, например: «Векс, открой Telegram»."
            }
            statusText = "Готов"
            return
        }
        responseText = executor.execute(command)
        statusText = "Команда обработана локально"
    }

    override fun onDestroy() {
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }
}

@Composable
private fun VixTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Blue, background = Night, surface = Panel),
        content = content
    )
}

@Composable
private fun AssistantHome(
    onListen: () -> Unit,
    onCommand: (String) -> Unit,
    onStatus: (String) -> Unit,
    onResponse: (String) -> Unit,
    initialStatus: String
) {
    var status by remember { mutableStateOf(initialStatus) }
    var response by remember { mutableStateOf("Нажми микрофон и скажи: «Векс, включи музыку».") }
    var command by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onListen() else status = "Нет доступа к микрофону"
    }
    Surface(Modifier.fillMaxSize(), color = Night) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1730), Night, Color(0xFF05080F)))).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("VEX", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("LOCAL ASSISTANT", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                }
                Icon(Icons.Default.WifiOff, contentDescription = "Offline", tint = Blue)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(208.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(200.dp).background(Brush.radialGradient(listOf(Color(0x55398BFF), Color(0x11398BFF), Color.Transparent)), CircleShape))
                Box(Modifier.size(132.dp).background(Brush.linearGradient(listOf(Color(0xFF4BA2FF), Color(0xFF164B9A), Color(0xFF0B1C3B))), CircleShape))
            }
            Text("Векс", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(status, color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(24.dp))
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = Panel.copy(alpha = .94f)) {
                Text(response, Modifier.padding(18.dp), color = Color.White, fontSize = 15.sp)
            }
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = command, onValueChange = { command = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Напиши команду...", color = Muted) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp)
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) onListen()
                        else permission.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Говорить")
                }
                Button(
                    onClick = { onCommand(command); response = "Команда отправлена"; command = "" },
                    enabled = command.isNotBlank(),
                    shape = RoundedCornerShape(18.dp)
                ) { Text("Выполнить") }
            }
            Spacer(Modifier.height(14.dp))
            Text("ОФЛАЙН • БЕЗ ОБЛАЧНОГО ИИ", color = Muted, fontSize = 10.sp, letterSpacing = 1.2.sp)
        }
    }
}
