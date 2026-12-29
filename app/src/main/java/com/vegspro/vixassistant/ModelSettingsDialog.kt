package com.vegspro.vixassistant

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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

private val openRouterFreeModels = listOf(
    "openai/gpt-4o" to "GPT-4o • проверенная быстрая модель",
    "openai/gpt-4o-mini" to "GPT-4o mini • быстрее и дешевле",
    "openrouter/free" to "Автовыбор бесплатной модели",
    "liquid/lfm-3-1.7b:free" to "Liquid LFM3 1.7B • лёгкая и быстрая",
    "scaledown/toolcall-fast:free" to "ScaleDown Toolcall Fast • инструменты",
    "nvidia/nemotron-3.5-lightning:free" to "Nemotron 3.5 Lightning • скорость",
    "google/gemma-4-26b-a4b-it:free" to "Gemma 4 26B A4B • MoE",
    "google/gemma-4-31b-it:free" to "Gemma 4 31B • качество",
    "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free" to "Nemotron 3 Nano Omni • reasoning",
    "recursive/flint-v1.1:free" to "Flint 1.1 • универсальная",
    "prime-intellect/intellect-4:free" to "INTELLECT-4 • reasoning",
    "meta-llama/llama-3.3-70b-instruct" to "Llama 3.3 70B • универсальная",
    "google/gemini-2.0-flash-001" to "Gemini 2.0 Flash • быстрая"
)

@Composable
fun ModelSettingsDialog(initial: ModelConfiguration?, onDismiss: () -> Unit, onSave: (ModelConfiguration) -> Unit) {
    var provider by remember { mutableStateOf(initial?.provider ?: ModelProvider.OPENROUTER) }
    var model by remember { mutableStateOf(initial?.model ?: "openrouter/free") }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: ModelProvider.OPENROUTER.defaultBaseUrl) }
    var apiKey by remember { mutableStateOf(initial?.apiKey.orEmpty()) }
    var providerMenu by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Настройка модели") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Button(onClick = { providerMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(provider.displayName) }
                DropdownMenu(expanded = providerMenu, onDismissRequest = { providerMenu = false }) {
                    ModelProvider.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(option.displayName) }, onClick = {
                            provider = option
                            baseUrl = option.defaultBaseUrl
                            model = when (option) {
                                ModelProvider.OPENROUTER -> "openrouter/free"
                                ModelProvider.OPENAI -> "gpt-4o-mini"
                                ModelProvider.GROK -> "grok-3-mini"
                                ModelProvider.OLLAMA -> "qwen3:4b"
                                ModelProvider.GEMINI -> "gemini-2.0-flash"
                            }
                            providerMenu = false
                        })
                    }
                }
                if (provider == ModelProvider.OPENROUTER) {
                    Button(onClick = { modelMenu = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(openRouterFreeModels.firstOrNull { it.first == model }?.second ?: "Выбрать бесплатную модель")
                    }
                    DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                        openRouterFreeModels.forEach { option ->
                            DropdownMenuItem(text = { Text(option.second) }, onClick = { model = option.first; modelMenu = false })
                        }
                    }
                    Text("GPT-4o и дополнительные модели могут быть платными. Бесплатные модели могут менять доступность и скорость. Автовыбор openrouter/free переключается между доступными бесплатными моделями.", modifier = Modifier.padding(top = 6.dp))
                }
                OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("ID модели") }, singleLine = true)
                OutlinedTextField(baseUrl, { baseUrl = it }, Modifier.fillMaxWidth(), label = { Text("API URL") }, singleLine = true)
                OutlinedTextField(apiKey, { apiKey = it }, Modifier.fillMaxWidth(), label = { Text("API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Text("Ключ хранится в Android Keystore. Бесплатные модели OpenRouter всё равно требуют API-ключ. Free-варианты имеют лимиты провайдера.", modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            Button(onClick = { runCatching { onSave(ModelConfiguration(provider, model.trim(), baseUrl.trim(), apiKey.trim())) } }, enabled = model.isNotBlank() && baseUrl.isNotBlank()) { Text("Сохранить") }
        },
        dismissButton = { Button(onClick = onDismiss) { Text("Отмена") } }
    )
}
