package com.vegspro.vixassistant

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vegspro.vixassistant.core.voice.ElevenLabsSettings

@Composable
fun ElevenLabsSettingsDialog(initial: ElevenLabsSettings, onDismiss: () -> Unit, onSave: (ElevenLabsSettings) -> Unit) {
    var enabled by remember { mutableStateOf(initial.enabled) }
    var provider by remember { mutableStateOf(initial.provider) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var voiceId by remember { mutableStateOf(initial.voiceId) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var model by remember { mutableStateOf(initial.model) }
    var folderId by remember { mutableStateOf(initial.folderId) }
    val providerName = when (provider) {
        "yandex" -> "Yandex SpeechKit"
        "openai" -> "OpenAI TTS"
        "custom" -> "Совместимый TTS API"
        else -> "ElevenLabs"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Голосовой движок") },
        text = {
            Column {
                Text("Выбери облачный голосовой сервис. Если он недоступен, VIX автоматически использует системный голос Android.", modifier = Modifier.padding(bottom = 8.dp))
                RowSwitch(enabled, { enabled = it })
                Text("Провайдер", modifier = Modifier.padding(top = 8.dp))
                listOf("elevenlabs" to "ElevenLabs", "yandex" to "Yandex SpeechKit", "openai" to "OpenAI TTS", "custom" to "Совместимый API").forEach { (key, label) ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = provider == key, onClick = { provider = key })
                        Text(label)
                    }
                }
                OutlinedTextField(apiKey, { apiKey = it }, modifier = Modifier.fillMaxWidth(), label = { Text("API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                when (provider) {
                    "yandex" -> {
                        OutlinedTextField(folderId, { folderId = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Yandex Folder ID") }, singleLine = true)
                        OutlinedTextField(voiceId, { voiceId = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Голос (например, filipp или jane)") }, singleLine = true)
                        Text("Для Yandex Cloud нужен API key сервисного аккаунта и Folder ID.", modifier = Modifier.padding(top = 6.dp))
                    }
                    "openai", "custom" -> {
                        OutlinedTextField(baseUrl, { baseUrl = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Base URL") }, singleLine = true)
                        OutlinedTextField(model, { model = it }, modifier = Modifier.fillMaxWidth(), label = { Text("TTS model") }, singleLine = true)
                        OutlinedTextField(voiceId, { voiceId = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Voice") }, singleLine = true)
                        Text("Используется OpenAI-совместимый endpoint /audio/speech.", modifier = Modifier.padding(top = 6.dp))
                    }
                    else -> {
                        OutlinedTextField(voiceId, { voiceId = it }, modifier = Modifier.fillMaxWidth(), label = { Text("ElevenLabs Voice ID") }, singleLine = true)
                        Text("Voice ID находится в разделе Voices ElevenLabs.", modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(ElevenLabsSettings(enabled, apiKey.trim(), voiceId.trim(), provider, baseUrl.trim(), model.trim(), folderId.trim())) },
                enabled = !enabled || (apiKey.isNotBlank() && when (provider) {
                    "yandex" -> voiceId.isNotBlank() && folderId.isNotBlank()
                    else -> voiceId.isNotBlank()
                })
            ) { Text("Сохранить") }
        },
        dismissButton = { Button(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun RowSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text("Использовать облачный голос", modifier = Modifier.weight(1f))
        Switch(checked, onChange)
    }
}
