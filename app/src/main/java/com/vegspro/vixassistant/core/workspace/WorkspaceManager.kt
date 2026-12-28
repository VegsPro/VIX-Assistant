package com.vegspro.vixassistant.core.workspace

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.ByteArrayOutputStream

class WorkspaceManager(private val context: Context) {
    private val preferences = context.getSharedPreferences("vix_workspace", Context.MODE_PRIVATE)

    fun setTree(uri: Uri) { preferences.edit().putString("tree_uri", uri.toString()).apply() }
    fun treeUri(): Uri? = preferences.getString("tree_uri", null)?.let(Uri::parse)
    fun isConfigured(): Boolean = treeUri() != null

    fun listFiles(): String {
        val tree = root() ?: error("Рабочая папка не подключена или разрешение доступа потеряно.")
        return tree.listFiles().sortedBy { it.name?.lowercase().orEmpty() }.joinToString("\n") { file ->
            (if (file.isDirectory) "[ПАПКА] " else "[ФАЙЛ] ") + (file.name ?: "(без имени)")
        }.ifBlank { "Папка пуста." }
    }

    fun readText(name: String): String {
        val file = findFile(name) ?: return "Файл не найден: $name"
        require(file.isFile) { "Указанный объект не является файлом." }
        require(file.length() in 0..1_048_576) { "Файл больше 1 МБ. Чтение такого файла пока отключено." }
        val output = ByteArrayOutputStream()
        context.contentResolver.openInputStream(file.uri)?.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                require(output.size() <= 1_048_576) { "Файл больше 1 МБ." }
            }
        } ?: error("Не удалось открыть файл.")
        return output.toString(Charsets.UTF_8.name())
    }

    fun writeText(name: String, content: String): String {
        val safeName = name.trim()
        require(safeName.isNotBlank() && safeName.length <= 120 && !safeName.contains("/") && !safeName.contains("\\") && safeName != "." && safeName != "..") {
            "Недопустимое имя файла."
        }
        require(content.toByteArray(Charsets.UTF_8).size <= 1_048_576) { "Размер текста превышает 1 МБ." }
        val tree = root() ?: error("Рабочая папка не подключена или разрешение доступа потеряно.")
        val existing = tree.findFile(safeName)
        val target = existing ?: tree.createFile("text/plain", safeName) ?: error("Не удалось создать файл.")
        require(target.isFile) { "Имя занято папкой." }
        context.contentResolver.openOutputStream(target.uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
            ?: error("Не удалось записать файл.")
        return "Сохранено: $safeName"
    }

    fun verifyText(name: String, expected: String): Boolean = runCatching { readText(name) == expected }.getOrDefault(false)

    private fun findFile(name: String): DocumentFile? {
        val safeName = name.trim()
        require(safeName.isNotBlank() && !safeName.contains("/") && !safeName.contains("\\")) { "Недопустимое имя файла." }
        return root()?.findFile(safeName)
    }

    private fun root(): DocumentFile? = treeUri()?.let { DocumentFile.fromTreeUri(context, it) }
}