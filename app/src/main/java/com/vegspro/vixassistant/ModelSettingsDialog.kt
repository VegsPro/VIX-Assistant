package com.vegspro.vixassistant

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import android.os.Handler
import android.os.Looper

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vegspro.vixassistant.core.models.ModelConfiguration
import com.vegspro.vixassistant.core.models.ModelProvider
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

private val openRouterModels = listOf(
    "openai/gpt-4o" to "GPT-4o • высокое качество, платная",
    "openai/gpt-4o-mini" to "GPT-4o mini • быстрее и дешевле",
    "openrouter/free" to "Автовыбор бесплатной модели",
    "liquid/lfm-3-1.7b:free" to "Liquid LFM3 1.7B • лёгкая",
    "nvidia/nemotron-3.5-lightning:free" to "Nemotron 3.5 Lightning • инструменты",
    "google/gemma-4-26b-a4b-it:free" to "Gemma 4 26B A4B • MoE",
    "google/gemma-4-31b-it:free" to "Gemma 4 31B • качество"
)

private data class LocalModelOption(val tag: String, val size: String, val description: String)
private val localModels = listOf(
    LocalModelOption("qwen3:0.6b", "523 МБ", "Самая компактная. Простые вопросы и короткие команды."),
    LocalModelOption("qwen3:1.7b", "1,4 ГБ", "Баланс размера и качества. Подойдёт для повседневного общения."),
    LocalModelOption("qwen3:4b", "2,5 ГБ", "Лучше рассуждает, но требует заметно больше оперативной памяти.")
)

@Composable
fun ModelSettingsDialog(initial: ModelConfiguration?, onDismiss: () -> Unit, onSave: (ModelConfiguration) -> Unit) {
    var provider by remember { mutableStateOf(initial?.provider ?: ModelProvider.OPENROUTER) }
    var model by remember { mutableStateOf(initial?.model ?: "openrouter/free") }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: ModelProvider.OPENROUTER.defaultBaseUrl) }
    var apiKey by remember { mutableStateOf(initial?.apiKey.orEmpty()) }
    var providerMenu by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var downloadStatus by remember { mutableStateOf("") }
    var showProviderBrowser by remember { mutableStateOf(false) }

    fun downloadLocalModel(tag: String) {
        if (downloading) return
        downloading = true
        downloadStatus = "Подключаюсь к Ollama…"
        val main = Handler(Looper.getMainLooper())
        Thread {
            var connection: HttpURLConnection? = null
            try {
                val ollamaRoot = baseUrl.trim().removeSuffix("/v1").trimEnd('/')
                require(ollamaRoot.startsWith("http://") || ollamaRoot.startsWith("https://")) { "Укажи адрес Ollama, например http://127.0.0.1:11434/v1" }
                connection = (URL("$ollamaRoot/api/pull").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 0
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                val payload = JSONObject().put("name", tag).put("stream", true).toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                if (status !in 200..299) {
                    val errorBody = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    error("Ollama вернула HTTP $status: ${errorBody.take(220)}")
                }
                connection.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        val item = runCatching { JSONObject(line) }.getOrNull() ?: return@forEach
                        val phase = item.optString("status", "Скачивание")
                        val total = item.optLong("total", 0L)
                        val completed = item.optLong("completed", 0L)
                        val percent = if (total > 0) " • ${(completed * 100 / total).coerceIn(0, 100)}%" else ""
                        main.post { downloadStatus = phase + percent }
                        if (item.has("error")) error(item.optString("error"))
                    }
                }
                main.post { model = tag; downloadStatus = "Модель $tag скачана. Нажми «Сохранить», чтобы использовать её." }
            } catch (error: Exception) {
                main.post { downloadStatus = "Не удалось скачать: ${error.message ?: "ошибка соединения"}" }
            } finally {
                connection?.disconnect()
                main.post { downloading = false }
            }
        }.start()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Языковая модель") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { providerMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(provider.displayName) }
                DropdownMenu(expanded = providerMenu, onDismissRequest = { providerMenu = false }) {
                    ModelProvider.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(option.displayName) }, onClick = {
                            provider = option
                            baseUrl = option.defaultBaseUrl
                            model = when (option) {
                                ModelProvider.OPENROUTER -> "openrouter/free"
                                ModelProvider.OPENAI -> "gpt-4o-mini"
                                ModelProvider.GROK -> "grok-3-mini"
                                ModelProvider.OLLAMA -> "qwen3:1.7b"
                                ModelProvider.GEMINI -> "gemini-2.0-flash"
                                ModelProvider.CUSTOM_SERVER -> ""
                            }
                            downloadStatus = ""
                            providerMenu = false
                        })
                    }
                }

                if (provider == ModelProvider.OPENROUTER) {
                    OutlinedButton(onClick = { modelMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(openRouterModels.firstOrNull { it.first == model }?.second ?: "Выбрать модель OpenRouter")
                    }
                    DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                        openRouterModels.forEach { option ->
                            DropdownMenuItem(text = { Text(option.second) }, onClick = { model = option.first; modelMenu = false })
                        }
                    }
                    Text("Бесплатные модели имеют ограничения и могут менять доступность. GPT-4o и некоторые другие модели платные.")
                    OutlinedButton(onClick = { showProviderBrowser = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Открыть OpenRouter внутри приложения")
                    }
                    Text("Откроется страница API Keys. Войди или зарегистрируйся, создай ключ и вернись сюда.")
                }

                if (provider == ModelProvider.OLLAMA) {
                    Text("Локальные модели", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    Text("Модели скачиваются на устройство, где запущен Ollama. Для телефона укажи адрес локального Ollama-сервера, например Termux: http://127.0.0.1:11434/v1.")
                    localModels.forEach { option ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(option.tag, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                                    Text(option.size)
                                }
                                Text(option.description)
                                OutlinedButton(onClick = { downloadLocalModel(option.tag) }, enabled = !downloading, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (model == option.tag) "Выбрана • скачать ещё раз" else "Скачать и выбрать")
                                }
                            }
                        }
                    }
                    if (downloadStatus.isNotBlank()) Text(downloadStatus)
                }

                if (provider == ModelProvider.CUSTOM_SERVER) {
                    Text("Облачная модель через твой сервер", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    Text("Телефон отправляет запросы на этот сервер. Сервер должен предоставлять OpenAI-совместимый API /chat/completions и уже сам пересылать запрос выбранной ИИ-модели. Это позволяет не хранить ключ внешней ИИ на телефоне.")
                }

                OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("ID модели на сервере") }, singleLine = true)
                OutlinedTextField(baseUrl, { baseUrl = it }, Modifier.fillMaxWidth(), label = {
                    Text(if (provider == ModelProvider.CUSTOM_SERVER) "URL API сервера" else "API URL")
                }, singleLine = true)
                OutlinedTextField(apiKey, { apiKey = it }, Modifier.fillMaxWidth(), label = { Text("API key (если нужен)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Text("Ключ хранится в Android Keystore. Для облачного сервера используй HTTPS. Если сервер сам хранит ключ провайдера, поле API key можно оставить пустым.")
            }
        },
        confirmButton = {
            OutlinedButton(
                onClick = { runCatching { onSave(ModelConfiguration(provider, model.trim(), baseUrl.trim(), apiKey.trim())) } },
                enabled = model.isNotBlank() && baseUrl.isNotBlank() && !downloading
            ) { Text("Сохранить") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Отмена") } }
    )
    if (showProviderBrowser) {
        Dialog(onDismissRequest = { showProviderBrowser = false }) {
            Surface(shape = RoundedCornerShape(24.dp), color = androidx.compose.ui.graphics.Color(0xFF0B1422)) {
                Column(Modifier.fillMaxWidth().height(640.dp).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("OpenRouter • API Keys", modifier = Modifier.padding(8.dp))
                        TextButton(onClick = { showProviderBrowser = false }) { Text("Закрыть") }
                    }
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        factory = { context ->
                            WebView(context).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                webViewClient = WebViewClient()
                                loadUrl("https://openrouter.ai/keys")
                            }
                        },
                        update = { }
                    )
                    Text("Ключ вводится только в настройках VIX после возврата из браузера.", modifier = Modifier.padding(horizontal = 8.dp))
                }
            }
        }
    }
}
