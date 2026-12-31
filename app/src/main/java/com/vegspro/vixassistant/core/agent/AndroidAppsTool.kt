package com.vegspro.vixassistant.core.agent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.vegspro.vixassistant.core.accessibility.VixAccessibilityService
import com.vegspro.vixassistant.core.notifications.PreferredMediaAppStore
import org.json.JSONObject
import java.util.Locale

/** Finds and launches installed launchable apps using fuzzy label matching. */
class AndroidAppsTool(private val context: Context) : AssistantTool {
    override val id = "android.apps"
    override fun isAvailable() = true

    @Suppress("DEPRECATION")
    override fun execute(input: String): ToolResult = runCatching {
        val request = JSONObject(input)
        val pm = context.packageManager
        val apps = if (Build.VERSION.SDK_INT >= 33)
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        else pm.getInstalledApplications(0)
        when (request.optString("operation")) {
            "list" -> {
                val names = apps.mapNotNull { info ->
                    if (info.packageName == context.packageName || pm.getLaunchIntentForPackage(info.packageName) == null) null
                    else pm.getApplicationLabel(info).toString().trim().takeIf { it.isNotBlank() }
                }.distinct().sortedBy { it.lowercase(Locale.ROOT) }
                ToolResult(true, buildString {
                    append("Найдено ${names.size} запускаемых приложений. ")
                    append("Названия для поиска: ")
                    append(names.take(140).joinToString(", "))
                    if (names.size > 140) append(". Остальные приложения доступны через поиск по названию.")
                })
            }
            "find", "launch" -> {
                val query = cleanAppQuery(request.getString("app"))
                val candidates = apps.mapNotNull { info ->
                    if (pm.getLaunchIntentForPackage(info.packageName) == null) null
                    else Candidate(pm.getApplicationLabel(info).toString(), info.packageName)
                }
                val match = when (val picked = JarvisAppMatcher.match(query, candidates.map { JarvisAppMatcher.Candidate(it.label, it.packageName) })) {
                    is JarvisAppMatcher.Result.Found -> Candidate(picked.candidate.label, picked.candidate.packageName)
                    is JarvisAppMatcher.Result.Ambiguous -> error("Нашёл несколько похожих приложений: ${picked.candidates.joinToString { it.label }}. Уточни название.")
                    JarvisAppMatcher.Result.None -> error("Не нашёл приложение, похожее на «$query».")
                }
                if (request.optString("operation") == "find") {
                    ToolResult(true, "Нашёл приложение «${match.label}».")
                } else {
                    val intent = pm.getLaunchIntentForPackage(match.packageName)
                        ?: error("У приложения нет доступного экрана запуска.")
                    val service = VixAccessibilityService.instance()
                    val launched = service?.launchPackage(match.packageName)
                        ?: runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
                    if (!launched) error("Android запретил запуск приложения из фона. Включи службу специальных возможностей VIX, чтобы он мог открывать приложения, когда свёрнут.")
                    if (request.optBoolean("rememberAsMediaApp", false)) {
                        PreferredMediaAppStore(context).remember(match.packageName, match.label)
                    }
                    ToolResult(true, if (request.optBoolean("rememberAsMediaApp", false)) "Открываю ${match.label} и сохраняю его как твоё музыкальное приложение." else "Открываю ${match.label}.")
                }
            }
            "vix" -> {
                val intent = pm.getLaunchIntentForPackage(context.packageName) ?: error("Не удалось открыть VIX.")
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                ToolResult(true, "Возвращаюсь в VIX Assistant.")
            }
            "home", "close" -> {
                val service = VixAccessibilityService.instance()
                val moved = service?.leaveCurrentApp()
                    ?: runCatching { context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
                if (!moved) error("Для управления приложением в фоне включи службу специальных возможностей VIX.")
                ToolResult(true, "Свернул текущее приложение и вернулся на главный экран Android.")
            }
            "back" -> {
                val service = VixAccessibilityService.instance() ?: error("Для системной команды «Назад» включи службу доступности VIX.")
                require(service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
                ToolResult(true, "Выполнен переход назад.")
            }
            else -> ToolResult(false, "Неизвестная операция приложения.")
        }
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось выполнить действие с приложением.") }

    private fun cleanAppQuery(raw: String): String {
        var value = raw.trim().lowercase(Locale.ROOT)
        value = value.replace(Regex("^(пожалуйста[, ]*|можешь[, ]*)"), "")
        value = value.replace(Regex("\\s+(пожалуйста|будь добр|если не сложно|плиз)[.!?, ]*$"), "")
        value = value.replace(Regex("\\s*(?:и\\s*)?(?:нажми|нажать|включи|запусти)\\s+(?:на\\s+)?(?:play|плей|воспроизведение|воспроизвести|кнопку\\s+play).*$"), "")
        value = value.replace(Regex("\\s+(?:потом|затем)\\s+(?:нажми|включи)\\s+(?:play|плей).*$"), "")
        value = value.replace(Regex("^(открой|запусти|открывай|найди|покажи)\\s+"), "")
        return value.trim().ifBlank { raw.trim() }
    }

    private data class Candidate(val label: String, val packageName: String)

}
