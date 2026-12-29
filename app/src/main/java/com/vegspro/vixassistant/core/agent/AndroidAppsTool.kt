package com.vegspro.vixassistant.core.agent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.vegspro.vixassistant.core.accessibility.VixAccessibilityService
import org.json.JSONObject

/** User-directed app discovery and launching. Android does not permit third-party apps to force-stop peers. */
class AndroidAppsTool(private val context: Context) : AssistantTool {
    override val id = "android.apps"
    override fun isAvailable() = true
    @Suppress("DEPRECATION")
    override fun execute(input: String): ToolResult = runCatching {
        val request = JSONObject(input)
        val pm = context.packageManager
        val apps = if (Build.VERSION.SDK_INT >= 33) pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L)) else pm.getInstalledApplications(0)
        when (request.optString("operation")) {
            "list" -> ToolResult(true, apps.filter { it.packageName != context.packageName }.map { pm.getApplicationLabel(it).toString() to it.packageName }.sortedBy { it.first.lowercase() }.take(300).joinToString("\n") { "${it.first} | ${it.second}" }.ifBlank { "Установленные приложения не найдены." })
            "launch" -> {
                val query = request.getString("app").trim()
                val match = apps.firstOrNull { it.packageName.equals(query,true) || pm.getApplicationLabel(it).toString().equals(query,true) || pm.getApplicationLabel(it).toString().contains(query,true) } ?: error("Не нашёл установленное приложение «$query».")
                val intent = pm.getLaunchIntentForPackage(match.packageName) ?: error("У приложения нет доступного экрана запуска.")
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                ToolResult(true, "Открываю ${pm.getApplicationLabel(match)}.")
            }
            "vix" -> {
                val intent = pm.getLaunchIntentForPackage(context.packageName) ?: error("Не удалось открыть VIX.")
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                context.startActivity(intent)
                ToolResult(true, "Возвращаюсь в VIX Assistant.")
            }
            "home" -> {
                context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolResult(true, "Возвращаюсь на главный экран Android.")
            }
            "back" -> {
                val service = VixAccessibilityService.instance() ?: error("Включи службу специальных возможностей VIX для команды «Назад».")
                require(service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
                ToolResult(true, "Выполнен переход назад.")
            }
            else -> ToolResult(false, "Поддерживаются list, launch, vix, home и back.")
        }
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось выполнить действие с приложением.") }
}
