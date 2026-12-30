package com.vegspro.vixassistant

import androidx.compose.material3.OutlinedButton
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vegspro.vixassistant.core.policy.ActionCategory
import com.vegspro.vixassistant.core.policy.ActionPolicy
import com.vegspro.vixassistant.core.policy.AutonomyMode

private val AutonomyBg = Color(0xFF0A1424)
private val AutonomyCard = Color(0xFF111F34)
private val AutonomyBlue = Color(0xFF438FFF)
private val AutonomyText = Color(0xFFF2F6FF)
private val AutonomyMuted = Color(0xFF9AADC9)

private val toolNames = linkedMapOf(
    "android.local_command" to "Приложения и системные действия",
    "android.workspace" to "Файлы выбранной папки",
    "memory.library" to "Библиотека памяти VIX",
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
    var maxRetries by remember { mutableStateOf(initialMaxRetries.toFloat().coerceIn(0f, 5f)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AutonomyBg,
        titleContentColor = AutonomyText,
        textContentColor = AutonomyMuted,
        shape = RoundedCornerShape(28.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Автономность Векс", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("КОНТРОЛЬ ВОЗМОЖНОСТЕЙ И ДЕЙСТВИЙ", color = AutonomyMuted, fontSize = 9.sp, letterSpacing = 1.3.sp)
            }
        },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 540.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionCaption("РЕЖИМ РАБОТЫ")
                AutonomyMode.entries.forEach { mode ->
                    ModeCard(mode, selected == mode, { selected = mode })
                }

                SectionCaption("ИНСТРУМЕНТЫ")
                toolNames.forEach { (id, label) ->
                    val enabled = tools[id] ?: true
                    Row(
                        Modifier.fillMaxWidth()
                            .background(AutonomyCard, RoundedCornerShape(15.dp))
                            .clickable { tools = tools + (id to !enabled) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(label, color = AutonomyText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(if (enabled) "Доступ разрешён" else "Инструмент отключён", color = if (enabled) AutonomyBlue else AutonomyMuted, fontSize = 10.sp)
                        }
                        Checkbox(checked = enabled, onCheckedChange = { tools = tools + (id to it) })
                    }
                }

                SectionCaption("НАДЁЖНОСТЬ")
                Column(Modifier.fillMaxWidth().background(AutonomyCard, RoundedCornerShape(16.dp)).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Повторы безопасных операций", color = AutonomyText, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text(maxRetries.toInt().toString(), color = AutonomyBlue, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(value = maxRetries, onValueChange = { maxRetries = it }, valueRange = 0f..5f, steps = 4)
                    Text("Повторять только безопасные операции при временной ошибке.", color = AutonomyMuted, fontSize = 10.sp)
                }

                SectionCaption("ПРАВИЛА ДЕЙСТВИЙ")
                categoryNames.forEach { (category, label) ->
                    val expanded = expandedCategory == category
                    val rotation by animateFloatAsState(if (expanded) 180f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "policy-arrow")
                    Column(Modifier.fillMaxWidth().background(AutonomyCard, RoundedCornerShape(15.dp))) {
                        Row(
                            Modifier.fillMaxWidth().clickable { expandedCategory = if (expanded) null else category }
                                .padding(horizontal = 13.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(label, color = AutonomyText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(policyLabel(overrides[category]), color = AutonomyBlue, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
                            }
                            androidx.compose.material3.Icon(Icons.Default.ExpandMore, null, tint = AutonomyMuted, modifier = Modifier.rotate(rotation))
                        }
                        AnimatedVisibility(visible = expanded, enter = expandVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                val options = listOf(null, ActionPolicy.ALLOW_AUTOMATICALLY, ActionPolicy.ASK_EVERY_TIME, ActionPolicy.BLOCK)
                                    .filterNot { category == ActionCategory.HIGHLY_DESTRUCTIVE && it == ActionPolicy.ALLOW_AUTOMATICALLY }
                                options.forEach { policy ->
                                    val active = overrides[category] == policy || (policy == null && !overrides.containsKey(category))
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .background(if (active) Color(0xFF193A65) else Color(0xFF0B1728), RoundedCornerShape(10.dp))
                                            .clickable { overrides = if (policy == null) overrides - category else overrides + (category to policy) }
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(policyLabel(policy), color = if (active) AutonomyText else AutonomyMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                        if (active) androidx.compose.material3.Icon(Icons.Default.Check, null, tint = AutonomyBlue, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.Top) {
                    androidx.compose.material3.Icon(Icons.Default.Security, null, tint = AutonomyBlue, modifier = Modifier.size(17.dp).padding(top = 1.dp))
                    Text(
                        "Опасные и необратимые действия требуют отдельного подтверждения, если не заблокированы. Настройки не обходят системные разрешения Android.",
                        color = AutonomyMuted, fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            OutlinedButton(
                onClick = { onSave(selected, tools, overrides, maxRetries.toInt()) },
                colors = ButtonDefaults.buttonColors(containerColor = AutonomyBlue, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Сохранить", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена", color = AutonomyMuted) }
        }
    )
}

@Composable
private fun ModeCard(mode: AutonomyMode, active: Boolean, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (active) 1f else 0.985f, spring(stiffness = Spring.StiffnessMediumLow), label = "mode-scale")
    Row(
        Modifier.fillMaxWidth().scale(scale)
            .background(if (active) Color(0xFF142F52) else AutonomyCard, RoundedCornerShape(15.dp))
            .border(1.dp, if (active) AutonomyBlue.copy(alpha = 0.8f) else Color(0xFF233650), RoundedCornerShape(15.dp))
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(28.dp).background(if (active) AutonomyBlue else Color(0xFF20324B), CircleShape), contentAlignment = Alignment.Center) {
            AnimatedContent(active, label = "mode-check") { checked ->
                if (checked) androidx.compose.material3.Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                else Spacer(Modifier.size(7.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(modeLabel(mode), color = AutonomyText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(modeDescription(mode), color = AutonomyMuted, fontSize = 10.sp, lineHeight = 14.sp)
        }
    }
}

@Composable
private fun SectionCaption(value: String) {
    Text(value, color = AutonomyBlue, fontSize = 9.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 1.dp))
}

private fun modeLabel(mode: AutonomyMode) = when (mode) {
    AutonomyMode.LOW -> "Осторожный"
    AutonomyMode.BALANCED -> "Сбалансированный"
    AutonomyMode.HIGH -> "Самостоятельный"
    AutonomyMode.CUSTOM -> "Пользовательский"
}
private fun modeDescription(mode: AutonomyMode) = when (mode) {
    AutonomyMode.LOW -> "Запрашивать подтверждение для большинства действий."
    AutonomyMode.BALANCED -> "Обычные безопасные действия выполняются автоматически."
    AutonomyMode.HIGH -> "Самостоятельно выполнять безопасные задачи."
    AutonomyMode.CUSTOM -> "Использовать индивидуальные правила ниже."
}
private fun policyLabel(policy: ActionPolicy?): String = when (policy) {
    null -> "По умолчанию"
    ActionPolicy.ALLOW_AUTOMATICALLY -> "Разрешать автоматически"
    ActionPolicy.ASK_EVERY_TIME -> "Спрашивать каждый раз"
    ActionPolicy.BLOCK -> "Блокировать"
}
