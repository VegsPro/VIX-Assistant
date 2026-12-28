package com.vegspro.vixassistant

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vegspro.vixassistant.core.policy.ActionCategory
import com.vegspro.vixassistant.core.policy.ActionPolicy
import com.vegspro.vixassistant.core.policy.AutonomyMode

private val toolNames = linkedMapOf(
    "android.local_command" to "Приложения и системные действия",
    "android.workspace" to "Файлы выбранной папки",
    "android.termux" to "Команды Termux",
    "android.screen_accessibility" to "Управление экраном",
    "internet.https_get" to "Чтение HTTPS-страниц",
    "android.notifications" to "Чтение уведомлений",
    "android.media_controls" to "Управление музыкой"
)

private val categoryNames = linkedMapOf(
    ActionCategory.READ_LOCAL_DATA to "Чтение данных",
    ActionCategory.NAVIGATE_OR_OPEN_APP to "Открытие приложений и экранов",
    ActionCategory.CREATE_OR_EDIT_LOCAL to "Создание и изменение файлов",
    ActionCategory.REVERSIBLE_SETTING to "Обратимые настройки",
    ActionCategory.DELETE_OR_BULK_MODIFY to "Удаление и массовые изменения",
    ActionCategory.SEND_OR_PUBLISH_EXTERNALLY to "Отправка и публикация",
    ActionCategory.PAYMENT_OR_PURCHASE to "Покупки и платежи",
    ActionCategory.SECURITY_OR_PERMISSION_CHANGE to "Безопасность и разрешения",
    ActionCategory.HIGHLY_DESTRUCTIVE to "Критически опасные действия",
    ActionCategory.UNKNOWN to "Неизвестные действия"
)

@Composable
fun AutonomySettingsDialog(
    initial: AutonomyMode,
    initialTools: Map<String, Boolean>,
    initialOverrides: Map<ActionCategory, ActionPolicy>,
    initialMaxRetries: Int,
    onDismiss: () -> Unit,
    onSave: (AutonomyMode, Map<String, Boolean>, Map<ActionCategory, ActionPolicy>, Int) -> Unit
) {
    var selected by remember { mutableStateOf(initial) }
    var tools by remember { mutableStateOf(initialTools) }
    var overrides by remember { mutableStateOf(initialOverrides) }
    var expandedCategory by remember { mutableStateOf<ActionCategory?>(null) }
    var maxRetries by remember { mutableStateOf(initialMaxRetries.toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Автономность ассистента") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                AutonomyMode.entries.forEach { mode ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected == mode, onClick = { selected = mode })
                        ColumnText(mode)
                    }
                }
                Text("Разрешённые инструменты", modifier = Modifier.padding(top = 12.dp))
                toolNames.forEach { (id, label) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = tools[id] ?: true, onCheckedChange = { enabled -> tools = tools + (id to enabled) })
                        Text(label)
                    }
                }
                Text("Повторы безопасных операций: ${maxRetries.toInt()}", modifier = Modifier.padding(top = 12.dp))
                Slider(value = maxRetries, onValueChange = { maxRetries = it }, valueRange = 0f..5f, steps = 4)
                Text("Правила для категорий", modifier = Modifier.padding(top = 12.dp))
                categoryNames.forEach { (category, label) ->
                    Box(Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { expandedCategory = category },
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = label + "\n" + policyLabel(overrides[category]),
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        DropdownMenu(expanded = expandedCategory == category, onDismissRequest = { expandedCategory = null }) {
                            DropdownMenuItem(text = { Text("По умолчанию") }, onClick = {
                                overrides = overrides - category
                                expandedCategory = null
                            })
                            ActionPolicy.entries.filter { !(category == ActionCategory.HIGHLY_DESTRUCTIVE && it == ActionPolicy.ALLOW_AUTOMATICALLY) }.forEach { policy ->
                                DropdownMenuItem(text = { Text(policyLabel(policy)) }, onClick = {
                                    overrides = overrides + (category to policy)
                                    expandedCategory = null
                                })
                            }
                        }
                    }
                }
                Text("Опасные и необратимые действия требуют отдельного подтверждения, если не заблокированы. Android-разрешения нельзя обойти настройками Векс.")
            }
        },
        confirmButton = { Button(onClick = { onSave(selected, tools, overrides, maxRetries.toInt()) }, contentPadding = ButtonDefaults.TextButtonContentPadding) { Text("Сохранить") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

private fun policyLabel(policy: ActionPolicy?): String = when (policy) {
    null -> "По умолчанию"
    ActionPolicy.ALLOW_AUTOMATICALLY -> "Разрешать автоматически"
    ActionPolicy.ASK_EVERY_TIME -> "Спрашивать каждый раз"
    ActionPolicy.BLOCK -> "Блокировать"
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
