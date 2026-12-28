package com.vegspro.vixassistant

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.vegspro.vixassistant.core.policy.AutonomyMode

private val toolNames = linkedMapOf(
    "android.local_command" to "Приложения и системные действия",
    "android.workspace" to "Файлы выбранной папки",
    "android.termux" to "Команды Termux",
    "android.screen_accessibility" to "Управление экраном",
    "internet.https_get" to "Чтение HTTPS-страниц",
    "android.notifications" to "Чтение уведомлений"
)

@Composable
fun AutonomySettingsDialog(
    initial: AutonomyMode,
    initialTools: Map<String, Boolean>,
    onDismiss: () -> Unit,
    onSave: (AutonomyMode, Map<String, Boolean>) -> Unit
) {
    var selected by remember { mutableStateOf(initial) }
    var tools by remember { mutableStateOf(initialTools) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Автономность Векс") },
        text = {
            Column {
                AutonomyMode.entries.forEach { mode ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected == mode, onClick = { selected = mode })
                        ColumnText(mode)
                    }
                }
                Text("Разрешённые инструменты")
                toolNames.forEach { (id, label) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = tools[id] ?: true, onCheckedChange = { enabled -> tools = tools + (id to enabled) })
                        Text(label)
                    }
                }
                Text("Опасные и необратимые действия требуют отдельного подтверждения.")
            }
        },
        confirmButton = { Button(onClick = { onSave(selected, tools) }) { Text("Сохранить") } },
        dismissButton = { Button(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun ColumnText(mode: AutonomyMode) {
    val description = when (mode) {
        AutonomyMode.LOW -> "Низкая: запрашивать подтверждение для действий."
        AutonomyMode.BALANCED -> "Сбалансированная: автоматически выполнять обычные действия."
        AutonomyMode.HIGH -> "Высокая: самостоятельно выполнять безопасные задачи."
        AutonomyMode.CUSTOM -> "Пользовательская: по умолчанию спрашивать подтверждение."
    }
    Column { Text(mode.name); Text(description) }
}
