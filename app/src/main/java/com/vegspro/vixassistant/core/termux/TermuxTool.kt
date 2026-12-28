package com.vegspro.vixassistant.core.termux

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

class TermuxTool(private val context: Context) : AssistantTool {
    override val id: String = "android.termux"

    override fun isAvailable(): Boolean {
        val packageInfo = runCatching { context.packageManager.getPackageInfo("com.termux", 0) }.getOrNull() ?: return false
        val version = packageInfo.versionName.orEmpty().split(".").mapNotNull { it.toIntOrNull() }
        val supportsResultCallback = version.size >= 2 && (version[0] > 0 || version[1] >= 109)
        val granted = context.checkSelfPermission("com.termux.permission.RUN_COMMAND") == PackageManager.PERMISSION_GRANTED
        return supportsResultCallback && granted
    }

    override fun execute(input: String): ToolResult = runCatching {
        check(isAvailable()) { "Нужен Termux версии 0.109 или новее и разрешение RUN_COMMAND." }
        val request = JSONObject(input)
        val command = request.getString("command").trim()
        require(command.isNotBlank() && command.length <= 8_000 && !command.contains('\u0000')) { "Пустая или слишком длинная команда." }

        val id = nextId.incrementAndGet()
        val future = TermuxResultBus.register(id)
        val callback = Intent(context, TermuxResultReceiver::class.java)
            .putExtra(TermuxResultReceiver.EXTRA_EXECUTION_ID, id)
        val pendingFlags = PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val callbackPendingIntent = PendingIntent.getBroadcast(context, id, callback, pendingFlags)

        val run = Intent().apply {
            setClassName("com.termux", "com.termux.app.RunCommandService")
            action = "com.termux.RUN_COMMAND"
            putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", command))
            putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", callbackPendingIntent)
        }
        context.startService(run)
        val result = TermuxResultBus.await(id, future)
        val output = listOf(result.stdout, result.stderr, result.error.orEmpty()).filter { it.isNotBlank() }.joinToString("\n")
        ToolResult(result.success, output.ifBlank { if (result.success) "Команда завершилась успешно." else "Команда завершилась с ошибкой." })
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось выполнить команду в Termux.") }

    override fun verify(input: String, result: ToolResult): Boolean = result.success

    companion object { private val nextId = AtomicInteger(1000) }
}
