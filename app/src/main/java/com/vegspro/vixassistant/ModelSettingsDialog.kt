package com.vegspro.vixassistant

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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

@Composable
fun ModelSettingsDialog(initial: ModelConfiguration?, onDismiss: () -> Unit, onSave: (ModelConfiguration) -> Unit) {
    var provider by remember { mutableStateOf(initial?.provider ?: ModelProvider.OPENROUTER) }
    var model by remember { mutableStateOf(initial?.model ?: "openai/gpt-4o-mini") }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: ModelProvider.OPENROUTER.defaultBaseUrl) }
    var apiKey by remember { mutableStateOf(initial?.apiKey.orEmpty()) }
    var menuExpanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Настройка модели") },
        text = {
            Column {
                Button(onClick = { menuExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text(provider.displayName) }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    ModelProvider.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(option.displayName) }, onClick = {
                            provider = option
                            baseUrl = option.defaultBaseUrl
                            model = when (option) {
                                ModelProvider.OPENROUTER -> "openai/gpt-4o-mini"
                                ModelProvider.OPENAI -> "gpt-4o-mini"
                                ModelProvider.GROK -> "grok-3-mini"
                                ModelProvider.OLLAMA -> "qwen3:4b"
                                ModelProvider.GEMINI -> "gemini-2.0-flash"
                            }
                            menuExpanded = false
                        })
                    }
                }
                OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Модель") }, singleLine = true)
                OutlinedTextField(baseUrl, { baseUrl = it }, Modifier.fillMaxWidth(), label = { Text("API URL") }, singleLine = true)
                OutlinedTextField(apiKey, { apiKey = it }, Modifier.fillMaxWidth(), label = { Text("API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Text("Ключ хранится в Android Keystore. Для Ollama на этом телефоне API key обычно не нужен. При выборе облачной модели текст запроса и недавний контекст отправляются её провайдеру.", modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            Button(onClick = {
                runCatching { onSave(ModelConfiguration(provider, model.trim(), baseUrl.trim(), apiKey.trim())) }
            }, enabled = model.isNotBlank() && baseUrl.isNotBlank()) { Text("Сохранить") }
        },
        dismissButton = { Button(onClick = onDismiss) { Text("Отмена") } }
    )
}