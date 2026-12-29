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

    fun createFolder(name: String): String {
        val safe = safeName(name)
        val root = root() ?: error("Рабочая папка не подключена.")
        if (root.findFile(safe) != null) error("Объект с таким именем уже существует.")
        val folder = root.createDirectory(safe) ?: error("Не удалось создать папку.")
        return "Папка создана: ${folder.name}"
    }

    fun delete(name: String): String {
        val file = findFile(name) ?: error("Объект не найден: $name")
        require(file.uri != treeUri()) { "Нельзя удалить корневую рабочую папку." }
        require(file.delete()) { "Android не разрешил удалить объект." }
        return "Удалено: $name"
    }

    fun rename(oldName: String, newName: String): String {
        val file = findFile(oldName) ?: error("Объект не найден: $oldName")
        val safe = safeName(newName)
        require(root()?.findFile(safe) == null) { "Новое имя уже занято." }
        require(file.renameTo(safe)) { "Android не разрешил переименовать объект." }
        return "Переименовано: $oldName → $safe"
    }

    fun search(query: String): String {
        val q = query.trim()
        require(q.isNotBlank())
        val root = root() ?: error("Рабочая папка не подключена.")
        val found = mutableListOf<String>()
        val queue = ArrayDeque<Pair<DocumentFile,String>>()
        queue.add(root to "")
        var visited = 0
        while (queue.isNotEmpty() && visited < 500 && found.size < 60) {
            val (dir,prefix) = queue.removeFirst()
            for (child in dir.listFiles()) {
                visited++
                val name = child.name ?: continue
                val relative = if (prefix.isBlank()) name else "$prefix/$name"
                if (name.contains(q,true)) found += (if (child.isDirectory) "[ПАПКА] " else "[ФАЙЛ] ") + relative
                if (child.isDirectory && visited < 500) queue.add(child to relative)
            }
        }
        return found.joinToString("\\n").ifBlank { "Совпадений не найдено." }
    }

    private fun safeName(value: String): String {
        val name = value.trim()
        require(name.isNotBlank() && name.length <= 120 && !name.contains("/") && !name.contains("\\\\") && name != "." && name != "..") { "Недопустимое имя." }
        return name
    }

    fun verifyText(name: String, expected: String): Boolean = runCatching { readText(name) == expected }.getOrDefault(false)

    private fun findFile(name: String): DocumentFile? {
        val safeName = name.trim()
        require(safeName.isNotBlank() && !safeName.contains("/") && !safeName.contains("\\")) { "Недопустимое имя файла." }
        return root()?.findFile(safeName)
    }

    private fun root(): DocumentFile? = treeUri()?.let { DocumentFile.fromTreeUri(context, it) }
}