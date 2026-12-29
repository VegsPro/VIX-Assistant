package com.vegspro.vixassistant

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
    SpeechModelOption(SttModel.PARAKEET_EOU, "Parakeet EOU 120M", "≈153 МБ", "8,6 / 10",
        "Быстрая потоковая расшифровка с малым расходом памяти.",
        "25 европейских языков, автоматическое определение",
        "Лучший стартовый вариант для постоянного использования."),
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
    onDismiss: () -> Unit,
    onSelect: (SttModel) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var downloading by remember { mutableStateOf(false) }
    var downloadingModel by remember { mutableStateOf<SttModel?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var progressKnown by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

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
                            if (selectedModel == option.model) Text("Сейчас используется", fontWeight = FontWeight.SemiBold)
                            if (downloadingModel == option.model && downloading) {
                                if (progressKnown) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { download(option) }, enabled = !downloading && selectedModel != option.model, modifier = Modifier.weight(1f)) {
                                    Text(if (selectedModel == option.model) "Выбрана" else "Скачать и выбрать")
                                }
                                if (selectedModel == option.model) OutlinedButton(onClick = onDismiss, enabled = !downloading) { Text("Готово") }
                            }
                        }
                    }
                }
                Text("Размер указан для пакета STT. Дополнительные компоненты VAD, шумоподавления и озвучивания загружаются отдельно. Оценки сравнительные, не официальные.")
                if (status.isNotBlank()) Text(status)
                Text("Облачное распознавание будет отдельным режимом: аудио отправляется провайдеру STT, а не языковой модели.")
            }
        },
        confirmButton = { OutlinedButton(onClick = onDismiss, enabled = !downloading) { Text("Закрыть") } }
    )
}
