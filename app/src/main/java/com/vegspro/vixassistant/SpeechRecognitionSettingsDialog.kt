package com.vegspro.vixassistant

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import audio.soniqo.speech.ModelManager
import audio.soniqo.speech.SttBackend
import audio.soniqo.speech.SttModel
import audio.soniqo.speech.TtsModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SpeechModelOption(
    val model: SttModel,
    val title: String,
    val size: String,
    val score: String,
    val description: String,
    val languages: String,
    val recommendation: String,
)

private val speechModelOptions = listOf(
    SpeechModelOption(SttModel.PARAKEET, "Parakeet TDT v3", "≈891 МБ", "9,0 / 10",
        "Более крупная модель с пунктуацией и хорошей многоязычной поддержкой.",
        "25 европейских языков, включая русский и украинский",
        "Выбор для более качественной длинной диктовки; требует больше RAM."),
    SpeechModelOption(SttModel.NEMOTRON_MULTILINGUAL, "Nemotron 3.5 Multilingual", "≈721 МБ", "8,8 / 10",
        "Потоковое распознавание с поддержкой большого числа языков.",
        "100+ языков; LiteRT backend",
        "Альтернатива для широкого языкового покрытия. Требует больше ресурсов.")
)

@Composable
fun SpeechRecognitionSettingsDialog(
    selectedModel: SttModel,
    initialCloudEnabled: Boolean,
    initialCloudEndpoint: String,
    initialCloudModel: String,
    initialCloudApiKey: String,
    onDismiss: () -> Unit,
    onSelect: (SttModel) -> Unit,
    initialSystemRussian: Boolean,
    onSelectSystemRussian: () -> Unit,
    onCloudSettingsChange: (Boolean, String, String, String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var downloading by remember { mutableStateOf(false) }
    var downloadingModel by remember { mutableStateOf<SttModel?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var progressKnown by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var cloudEnabled by remember { mutableStateOf(initialCloudEnabled) }
    var cloudEndpoint by remember { mutableStateOf(initialCloudEndpoint) }
    var cloudModel by remember { mutableStateOf(initialCloudModel) }
    var cloudApiKey by remember { mutableStateOf(initialCloudApiKey) }

    fun download(option: SpeechModelOption) {
        if (downloading) return
        downloading = true
        downloadingModel = option.model
        progress = 0f
        progressKnown = false
        status = "Подготовка загрузки…"
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val backend = if (option.model == SttModel.NEMOTRON_MULTILINGUAL) SttBackend.LITERT else SttBackend.ONNX
                    ModelManager.ensureModels(
                        context = context,
                        sttModel = option.model,
                        sttBackend = backend,
                        ttsModel = TtsModel.POCKET,
                        enableSmartTurn = true,
                        enableEnhancer = true,
                        onProgress = { p ->
                            val ratio = if (p.totalBytes > 0L) (p.totalBytesDownloaded.toFloat() / p.totalBytes).coerceIn(0f, 1f) else 0f
                            mainHandler.post {
                                progress = ratio
                                progressKnown = p.totalBytes > 0L
                                status = if (progressKnown) "Загрузка модели: " + (ratio * 100).toInt() + "%" else "Загружаю речевые компоненты…"
                            }
                        }
                    )
                }
            }
            result.onSuccess {
                onSelect(option.model)
                status = "Модель загружена и выбрана."
            }.onFailure {
                status = "Не удалось загрузить: " + (it.message ?: "ошибка")
            }
            downloading = false
            downloadingModel = null
        }
    }

    AlertDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        title = { Text("Распознавание речи (STT)") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Это модели, которые слушают и превращают аудио в текст. Они не отвечают на вопросы и не являются языковыми моделями ассистента.")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Android Speech Services • Русский", fontWeight = FontWeight.SemiBold)
                        Text("Системное распознавание Android с русским языком. Не загружает отдельную модель VIX и почти не занимает дополнительную память приложения.")
                        Text("Размер: системный пакет Android • Офлайн зависит от установленного русского языкового пакета.", fontSize = 11.sp)
                        if (initialSystemRussian) Text("Сейчас используется", fontWeight = FontWeight.SemiBold)
                        OutlinedButton(onClick = onSelectSystemRussian, enabled = !downloading, modifier = Modifier.fillMaxWidth()) {
                            Text(if (initialSystemRussian) "Выбрано" else "Выбрать русский распознаватель")
                        }
                        OutlinedButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.google.android.tts")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure {
                                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }, modifier = Modifier.fillMaxWidth(), enabled = !downloading) { Text("Настроить русский офлайн-пакет") }
                    }
                }
                speechModelOptions.forEach { option ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(option.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(option.size)
                            }
                            Text("Наша оценка: " + option.score)
                            Text(option.description)
                            Text("Языки: " + option.languages)
                            Text(option.recommendation)
                            if (selectedModel == option.model && !initialSystemRussian) Text("Сейчас используется", fontWeight = FontWeight.SemiBold)
                            if (downloadingModel == option.model && downloading) {
                                if (progressKnown) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { download(option) }, enabled = !downloading, modifier = Modifier.weight(1f)) {
                                    Text(if (selectedModel == option.model && !initialSystemRussian) "Проверить / загрузить" else "Скачать и выбрать")
                                }
                                if (selectedModel == option.model && !initialSystemRussian) OutlinedButton(onClick = onDismiss, enabled = !downloading) { Text("Готово") }
                            }
                        }
                    }
                }
                Text("Размер указан для пакета STT. Дополнительные компоненты VAD, шумоподавления и озвучивания загружаются отдельно. Оценки сравнительные, не официальные.")
                Text("Облачное распознавание", fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Использовать облачный STT")
                        Text("Аудио отправляется STT-провайдеру после окончания фразы.", fontSize = 10.sp)
                    }
                    androidx.compose.material3.Switch(checked = cloudEnabled, onCheckedChange = { cloudEnabled = it })
                }
                OutlinedTextField(
                    value = cloudEndpoint, onValueChange = { cloudEndpoint = it.take(500) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("HTTPS endpoint") },
                    placeholder = { Text("https://api.openai.com/v1/audio/transcriptions") }
                )
                OutlinedTextField(
                    value = cloudModel, onValueChange = { cloudModel = it.take(100) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("STT model") }, placeholder = { Text("whisper-1") }
                )
                OutlinedTextField(
                    value = cloudApiKey, onValueChange = { cloudApiKey = it.take(500) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("API key") }, visualTransformation = PasswordVisualTransformation()
                )
                OutlinedButton(
                    onClick = { onCloudSettingsChange(cloudEnabled, cloudEndpoint, cloudModel, cloudApiKey); status = "Настройки облачного STT сохранены." },
                    enabled = !downloading && (!cloudEnabled || (cloudEndpoint.startsWith("https://") && cloudModel.isNotBlank() && cloudApiKey.isNotBlank())),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Сохранить облачное STT") }
                Text("Поддерживается OpenAI-совместимый multipart endpoint /audio/transcriptions. Фоновое пробуждение всегда остаётся локальным, чтобы не передавать микрофонный поток в сеть постоянно.", fontSize = 10.sp)
                if (status.isNotBlank()) Text(status)
            }
        },
        confirmButton = { OutlinedButton(onClick = onDismiss, enabled = !downloading) { Text("Закрыть") } }
    )
}
