package com.vegspro.vixassistant

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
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
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var voiceId by remember { mutableStateOf(initial.voiceId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Голос ElevenLabs") },
        text = {
            Column {
                Text("API key хранится в зашифрованном виде на устройстве. Использование ElevenLabs может расходовать платные символы твоего аккаунта.", modifier = Modifier.padding(bottom = 10.dp))
                RowSwitch(enabled, { enabled = it })
                OutlinedTextField(apiKey, { apiKey = it }, modifier = Modifier.fillMaxWidth(), label = { Text("ElevenLabs API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(voiceId, { voiceId = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Voice ID") }, singleLine = true)
                Text("Voice ID можно скопировать в разделе Voices на сайте ElevenLabs.", modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            Button(onClick = { onSave(ElevenLabsSettings(enabled, apiKey.trim(), voiceId.trim())) }, enabled = !enabled || (apiKey.isNotBlank() && voiceId.isNotBlank())) { Text("Сохранить") }
        },
        dismissButton = { Button(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun RowSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text("Использовать ElevenLabs", modifier = Modifier.weight(1f))
        Switch(checked, onChange)
    }
}
