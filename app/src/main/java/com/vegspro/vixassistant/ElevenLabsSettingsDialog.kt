package com.vegspro.vixassistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vegspro.vixassistant.core.voice.ElevenLabsSettings

private const val MISHU_TTS_ENDPOINT = "https://tts.mishubaobao.com/v1"
private const val MISHU_TTS_MODEL = "tts-1"
private const val MISHU_VOICE_DMITRY = "ru-RU-DmitryNeural"
private const val MISHU_VOICE_SVETLANA = "ru-RU-SvetlanaNeural"

@Composable
fun ElevenLabsSettingsDialog(initial: ElevenLabsSettings, onDismiss: () -> Unit, onSave: (ElevenLabsSettings) -> Unit) {
    var mode by remember {
        mutableStateOf(
            when {
                !initial.enabled || initial.provider == "android" -> "android"
                initial.provider == "mishubaobao" -> "mishubaobao"
                else -> "api"
            }
        )
    }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var voiceId by remember {
        mutableStateOf(
            initial.voiceId.takeIf { it == MISHU_VOICE_DMITRY || it == MISHU_VOICE_SVETLANA }
                ?: MISHU_VOICE_DMITRY
        )
    }
    val hasGenericApiConfig = initial.provider == "custom" || initial.provider == "openai"
    var baseUrl by remember {
        mutableStateOf(if (hasGenericApiConfig) initial.baseUrl else "https://api.openai.com/v1")
    }
    var model by remember { mutableStateOf(if (hasGenericApiConfig) initial.model.ifBlank { "tts-1" } else "tts-1") }
    var apiVoice by remember {
        mutableStateOf(if (hasGenericApiConfig && initial.voiceId.isNotBlank()) initial.voiceId else "alloy")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Настройка голоса") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 470.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text("Выбери, каким голосом VIX будет отвечать.")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = mode == "android", onClick = { mode = "android" })
                    Column {
                        Text("Встроенный Android")
                        Text("Системная озвучка телефона. Без ключей и дополнительных настроек.")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = mode == "api", onClick = { mode = "api" })
                    Column {
                        Text("Подключение API")
                        Text("Свой OpenAI-совместимый TTS-сервис и собственный голос.")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = mode == "mishubaobao", onClick = { mode = "mishubaobao" })
                    Column {
                        Text("Microsoft Neural • Mishubaobao")
                        Text("Два русских нейроголоса Microsoft, модель tts-1.")
                    }
                }

                if (mode == "api") {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Base URL") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Модель") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = apiVoice,
                        onValueChange = { apiVoice = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Voice ID / имя голоса") },
                        singleLine = true
                    )
                    Text("VIX отправляет запрос на /audio/speech. У сервиса должен быть OpenAI-совместимый TTS API.")
                } else if (mode == "mishubaobao") {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("API token Mishubaobao") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    Text("Сервер: $MISHU_TTS_ENDPOINT")
                    Text("Модель: $MISHU_TTS_MODEL")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = voiceId == MISHU_VOICE_DMITRY, onClick = { voiceId = MISHU_VOICE_DMITRY })
                        Column {
                            Text("Дмитрий • мужской")
                            Text(MISHU_VOICE_DMITRY)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = voiceId == MISHU_VOICE_SVETLANA, onClick = { voiceId = MISHU_VOICE_SVETLANA })
                        Column {
                            Text("Светлана • женский")
                            Text(MISHU_VOICE_SVETLANA)
                        }
                    }
                    Text("Для облачного режима нужен токен провайдера. Аккаунт и токен оформляются на стороне сервиса.")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updated = when (mode) {
                        "android" -> initial.copy(enabled = false, provider = "android")
                        "api" -> initial.copy(
                            enabled = true,
                            apiKey = apiKey.trim(),
                            voiceId = apiVoice.trim(),
                            provider = "custom",
                            baseUrl = baseUrl.trim(),
                            model = model.trim()
                        )
                        else -> initial.copy(
                            enabled = true,
                            apiKey = apiKey.trim(),
                            voiceId = voiceId,
                            provider = "mishubaobao",
                            baseUrl = MISHU_TTS_ENDPOINT,
                            model = MISHU_TTS_MODEL
                        )
                    }
                    onSave(updated)
                },
                enabled = mode == "android" || (
                    apiKey.isNotBlank() && if (mode == "api") {
                        baseUrl.isNotBlank() && model.isNotBlank() && apiVoice.isNotBlank()
                    } else voiceId.isNotBlank()
                )
            ) { Text("Сохранить") }
        },
        dismissButton = { Button(onClick = onDismiss) { Text("Отмена") } }
    )
}
