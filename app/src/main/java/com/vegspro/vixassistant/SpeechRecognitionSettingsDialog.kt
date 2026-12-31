package com.vegspro.vixassistant

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalContext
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
    val family: String,
    val footprint: String,
    val description: String,
    val languages: String,
    val russian: Boolean,
    val highlight: String,
    val detail: String,
)

private val speechModelOptions = listOf(
    SpeechModelOption(
        SttModel.PARAKEET_EOU, "Parakeet EOU", "Parakeet · 120M",
        "Низкая нагрузка", "Потоковое распознавание с отдельным маркером окончания фразы. Самый экономный вариант для постоянно работающего ассистента.",
        "25 европейских языков, включая русский", true, "Быстрая и лёгкая",
        "Файлы модели: около 153 МБ · рабочая память: около 232 МБ. Хорошая отправная точка для команд и непрерывного диалога."
    ),
    SpeechModelOption(
        SttModel.PARAKEET, "Parakeet TDT v3", "Parakeet · 0.6B",
        "Высокая нагрузка", "Более тяжёлая модель с широким словарём и поддержкой кириллицы. Подходит для проверки качества длинной диктовки.",
        "Многоязычная модель, русский поддерживается", true, "Для качества",
        "Файлы модели: около 891 МБ · рабочая память: около 1,1–1,3 ГБ. Требует больше памяти и времени на запуск, чем Parakeet EOU."
    ),
    SpeechModelOption(
        SttModel.NEMOTRON_MULTILINGUAL, "Nemotron 3.5 Multilingual", "Nemotron · 0.6B",
        "Высокая нагрузка", "Потоковое мультиязычное распознавание с явным выбором языка. Для Android используется LiteRT INT8.",
        "100+ языков, включая русский", true, "Русский + широкий охват",
        "Файлы модели: около 721 МБ · расход RAM на Android отдельно не измерен. Потребляет больше ресурсов. Можно сравнить с Parakeet на одинаковой записи."
    ),
    SpeechModelOption(
        SttModel.CANARY, "Canary 180M Flash", "Canary · 180M",
        "Средняя нагрузка", "Компактная модель распознавания с пунктуацией. В текущем Android-пакете доступна для четырёх языков.",
        "Английский, немецкий, испанский и французский", false, "Не для русского",
        "Файлы модели: около 273 МБ · рабочая память: около 780 МБ. Добавлена в каталог как дополнительный движок, но не подходит для русскоязычного режима."
    )
)

private val CatalogBg = Color(0xFF070B14)
private val CatalogPanel = Color(0xFF101A2B)
private val CatalogBlue = Color(0xFF398BFF)
private val CatalogMuted = Color(0xFF91A4C2)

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
    var cloudExpanded by remember { mutableStateOf(false) }
    var cloudEnabled by remember { mutableStateOf(initialCloudEnabled) }
    var cloudEndpoint by remember { mutableStateOf(initialCloudEndpoint) }
    var cloudModel by remember { mutableStateOf(initialCloudModel) }
    var cloudApiKey by remember { mutableStateOf(initialCloudApiKey) }
    val animatedProgress by animateFloatAsState(progress, label = "asr-download-progress")

    fun download(option: SpeechModelOption) {
        if (downloading) return
        downloading = true
        downloadingModel = option.model
        progress = 0f
        progressKnown = false
        status = "Подготовка загрузки модели…"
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
                                status = if (progressKnown) "Загрузка речевого комплекта: ${(ratio * 100).toInt()}%" else "Загружаю компоненты распознавания…"
                            }
                        }
                    )
                }
            }
            result.onSuccess {
                onSelect(option.model)
                status = "${option.title}: комплект подготовлен и выбран."
            }.onFailure {
                status = "Не удалось подготовить модель: ${it.message ?: "неизвестная ошибка"}"
            }
            downloading = false
            downloadingModel = null
        }
    }

    Dialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = !downloading, dismissOnClickOutside = !downloading)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).heightIn(max = 780.dp),
            shape = RoundedCornerShape(28.dp),
            color = CatalogBg,
            tonalElevation = 12.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().background(
                    Brush.verticalGradient(listOf(Color(0xFF10213B), CatalogBg, CatalogBg))
                ).padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF287BFF), Color(0xFF174A9B)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.GraphicEq, null, tint = Color.White, modifier = Modifier.size(27.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Каталог распознавания", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("ASR ENGINE LIBRARY · VIX", color = CatalogMuted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                    }
                    if (!downloading) {
                        OutlinedButton(onClick = onDismiss, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                            Text("Закрыть", fontSize = 12.sp)
                        }
                    } else {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = CatalogBlue)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF102746)).border(1.dp, Color(0xFF244D7E), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Mic, null, tint = CatalogBlue, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(if (initialSystemRussian) "Сейчас: Android Speech Services" else "Сейчас: локальный движок VIX", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(if (initialSystemRussian) "Системный русский распознаватель" else selectedModel.name.replace('_', ' '), color = CatalogMuted, fontSize = 11.sp)
                    }
                    Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF55D6A0), modifier = Modifier.size(20.dp))
                }

                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ЛОКАЛЬНЫЕ МОДЕЛИ", color = CatalogMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                        Spacer(Modifier.weight(1f))
                        Text("${speechModelOptions.size} движка", color = CatalogMuted, fontSize = 10.sp)
                    }
                    speechModelOptions.forEachIndexed { index, option ->
                        androidx.compose.animation.AnimatedVisibility(
                            visible = true,
                            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 5 }),
                            exit = fadeOut() + slideOutVertically()
                        ) {
                            val isSelected = selectedModel == option.model && !initialSystemRussian
                            val isDownloading = downloadingModel == option.model && downloading
                            Card(
                                modifier = Modifier.fillMaxWidth().animateContentSize(),
                                shape = RoundedCornerShape(19.dp),
                                colors = CardDefaults.cardColors(containerColor = if (isSelected) Color(0xFF122B4C) else CatalogPanel),
                                border = androidx.compose.foundation.BorderStroke(1.dp, if (isSelected) CatalogBlue.copy(alpha = 0.75f) else Color(0xFF1D2B40))
                            ) {
                                Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(Modifier.size(35.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFF1B3C68)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.GraphicEq, null, tint = CatalogBlue, modifier = Modifier.size(20.dp))
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Text(option.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                            Text(option.family, color = CatalogMuted, fontSize = 10.sp)
                                        }
                                        if (isSelected) {
                                            Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF55D6A0), modifier = Modifier.size(21.dp))
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CatalogTag(option.footprint, Color(0xFF1B3555), Color(0xFFB7D5FF))
                                        CatalogTag(if (option.russian) "РУССКИЙ" else "БЕЗ РУССКОГО", if (option.russian) Color(0xFF123C36) else Color(0xFF49321D), if (option.russian) Color(0xFF80E4C0) else Color(0xFFFFC27A))
                                        if (option.highlight.isNotBlank()) CatalogTag(option.highlight, Color(0xFF1A2C46), Color(0xFF9FC6FF))
                                    }
                                    Text(option.description, color = Color(0xFFD4DFEF), fontSize = 12.sp, lineHeight = 17.sp)
                                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Default.Language, null, tint = CatalogMuted, modifier = Modifier.size(14.dp))
                                        Text(option.languages, color = CatalogMuted, fontSize = 10.sp, lineHeight = 14.sp)
                                    }
                                    Text(option.detail, color = CatalogMuted, fontSize = 10.sp, lineHeight = 14.sp)
                                    AnimatedVisibility(visible = isDownloading) {
                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            if (progressKnown) LinearProgressIndicator(progress = { animatedProgress }, modifier = Modifier.fillMaxWidth(), color = CatalogBlue, trackColor = Color(0xFF263B59))
                                            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CatalogBlue, trackColor = Color(0xFF263B59))
                                            Text(status, color = CatalogMuted, fontSize = 10.sp)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Button(
                                            onClick = { download(option) },
                                            enabled = !downloading && (option.russian || option.model == SttModel.CANARY),
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = CatalogBlue, contentColor = Color.White, disabledContainerColor = Color(0xFF263449), disabledContentColor = CatalogMuted)
                                        ) {
                                            Icon(if (isSelected) Icons.Default.CheckCircle else Icons.Default.CloudDownload, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (isSelected) "Проверить / выбрать" else "Загрузить и выбрать", fontSize = 11.sp)
                                        }
                                        if (isSelected) Text("АКТИВНА", color = Color(0xFF65D9AA), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF101F32))
                    ) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Системное распознавание Android", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("Использует установленный Android-пакет русского языка. Не скачивает отдельные веса внутрь VIX; офлайн-работа зависит от системных настроек.", color = CatalogMuted, fontSize = 11.sp, lineHeight = 16.sp)
                            OutlinedButton(onClick = onSelectSystemRussian, enabled = !downloading, modifier = Modifier.fillMaxWidth()) {
                                Text(if (initialSystemRussian) "Уже выбрано" else "Выбрать Android Speech Services", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.google.android.tts")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }.onFailure {
                                        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                },
                                enabled = !downloading,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Settings, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Настроить языковые пакеты Android", fontSize = 11.sp)
                            }
                        }
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth().animateContentSize(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF101F32))
                    ) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Cloud, null, tint = CatalogBlue, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Облачное распознавание", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("OpenAI-compatible STT endpoint", color = CatalogMuted, fontSize = 10.sp)
                                }
                                Switch(checked = cloudEnabled, onCheckedChange = { cloudEnabled = it; cloudExpanded = true }, enabled = !downloading)
                            }
                            Text("Аудио отправляется провайдеру только после окончания фразы. Фоновое пробуждение остаётся локальным.", color = CatalogMuted, fontSize = 10.sp, lineHeight = 15.sp)
                            OutlinedButton(onClick = { cloudExpanded = !cloudExpanded }, modifier = Modifier.fillMaxWidth(), enabled = !downloading) {
                                Text(if (cloudExpanded) "Свернуть настройки" else "Настроить endpoint и ключ", fontSize = 11.sp)
                            }
                            AnimatedVisibility(visible = cloudExpanded, enter = fadeIn() + slideInVertically(), exit = fadeOut() + slideOutVertically()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = cloudEndpoint, onValueChange = { cloudEndpoint = it.take(500) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("HTTPS endpoint") }, placeholder = { Text("https://api.openai.com/v1/audio/transcriptions") })
                                    OutlinedTextField(value = cloudModel, onValueChange = { cloudModel = it.take(100) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("STT model") }, placeholder = { Text("whisper-1") })
                                    OutlinedTextField(value = cloudApiKey, onValueChange = { cloudApiKey = it.take(500) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("API key") }, visualTransformation = PasswordVisualTransformation())
                                    Button(
                                        onClick = { onCloudSettingsChange(cloudEnabled, cloudEndpoint, cloudModel, cloudApiKey); status = "Настройки облачного STT сохранены." },
                                        enabled = !downloading && (!cloudEnabled || (cloudEndpoint.startsWith("https://") && cloudModel.isNotBlank() && cloudApiKey.isNotBlank())),
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(containerColor = CatalogBlue)
                                    ) { Text("Сохранить облачное STT") }
                                }
                            }
                        }
                    }
                    Text("Размеры и оценки качества намеренно не выдумываются: точный объём комплекта показывается загрузчиком. Реальное качество зависит от устройства, микрофона и тестовой речи. GigaAM пока не включена: для неё ещё нет проверенного Android-адаптера в текущем runtime.", color = CatalogMuted, fontSize = 10.sp, lineHeight = 15.sp)
                    if (status.isNotBlank() && !downloading) Text(status, color = if (status.contains("не удалось")) Color(0xFFFF9A9A) else Color(0xFF83DDB7), fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun CatalogTag(label: String, background: Color, foreground: Color) {
    Text(
        label,
        modifier = Modifier.clip(CircleShape).background(background).padding(horizontal = 8.dp, vertical = 4.dp),
        color = foreground,
        fontSize = 8.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.3.sp
    )
}
