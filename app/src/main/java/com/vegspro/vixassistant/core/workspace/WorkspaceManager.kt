package com.vegspro.vixassistant.core.workspace

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import java.io.ByteArrayOutputStream

/** User-authorized workspace backed by SAF or Android's all-files-access grant. */
class WorkspaceManager(private val context: Context) {
    private val preferences = context.getSharedPreferences("vix_workspace", Context.MODE_PRIVATE)

    fun setTree(uri: Uri) { preferences.edit().putString("tree_uri", uri.toString()).apply() }
    fun treeUri(): Uri? = preferences.getString("tree_uri", null)?.let(Uri::parse)
    fun isConfigured(): Boolean = root() != null

    /** Fresh, concrete workspace state injected into every model request (dialog and agent). */
    fun contextSnapshot(): String {
        val activeRoot = root() ?: return """
            РАБОЧАЯ ПАПКА VIX: НЕДОСТУПНА.
            Сейчас нет действующей SAF-папки и нет разрешения Android MANAGE_EXTERNAL_STORAGE.
            Не говори «сейчас проверю» и не делай вид, что работаешь с файлами. Сразу сообщи, что именно нужно включить.
        """.trimIndent()
        val location = if (treeUri() != null) {
            "SAF: ${treeUri()}"
        } else {
            "/storage/emulated/0/VIX-Worker"
        }
        val listing = runCatching { listFiles() }.getOrElse { "Не удалось прочитать список: ${it.message}" }
        return buildString {
            appendLine("АКТИВНАЯ РАБОЧАЯ ПАПКА VIX (реально открыта приложением):")
            appendLine("Расположение: $location")
            appendLine("Имя корня: ${activeRoot.name ?: "VIX-Worker"}")
            appendLine("Доступ: чтение и запись подтверждены проверкой DocumentFile.")
            appendLine("СОДЕРЖИМОЕ ПАПКИ НА МОМЕНТ ЗАПРОСА:")
            append(listing.take(12000))
            appendLine()
            appendLine("ПРАВИЛА РАБОТЫ С ЭТОЙ ПАПКОЙ:")
            appendLine("- Это уже выбранная рабочая папка пользователя. Не спрашивай, есть ли папка и не проси выбрать её повторно.")
            appendLine("- Для просмотра используй android.workspace operation=list; для поиска search; чтения read; записи write.")
            appendLine("- Сначала изучи текущие файлы, затем выбери создать новый файл или изменить существующий по контексту.")
            appendLine("- После записи обязательно прочитай файл обратно и проверь содержимое.")
            appendLine("- Если инструмент android.workspace отсутствует в доступных инструментах, честно сообщи о блокировке, а не обещай проверить папку.")
        }
    }

    fun listFiles(): String {
        val root = root() ?: error("Рабочая папка не подключена. Выбери папку или разреши доступ ко всем файлам.")
        val result = mutableListOf<String>()
        val queue = ArrayDeque<Pair<DocumentFile, String>>()
        queue.add(root to "")
        var visited = 0
        while (queue.isNotEmpty() && visited < 500 && result.size < 300) {
            val (dir, prefix) = queue.removeFirst()
            val children = runCatching { dir.listFiles().toList() }.getOrDefault(emptyList()).sortedBy { it.name?.lowercase().orEmpty() }
            for (child in children) {
                visited++
                val name = child.name ?: continue
                val relative = if (prefix.isBlank()) name else "$prefix/$name"
                result += (if (child.isDirectory) "[ПАПКА] " else "[ФАЙЛ] ") + relative
                if (child.isDirectory && visited < 500) queue.add(child to relative)
                if (result.size >= 300) break
            }
        }
        return result.joinToString("\n").ifBlank { "Папка пуста." } +
            if (visited >= 500 || result.size >= 300) "\n… список ограничен первыми 300 объектами." else ""
    }

    fun readText(name: String): String {
        val file = resolve(name) ?: return "Файл не найден: $name"
        require(file.isFile) { "Указанный объект не является файлом." }
        require(file.length() in 0..4_194_304) { "Файл больше 4 МБ. Чтение такого файла пока отключено." }
        val output = ByteArrayOutputStream()
        context.contentResolver.openInputStream(file.uri)?.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                require(output.size() <= 4_194_304) { "Файл больше 4 МБ." }
            }
        } ?: error("Не удалось открыть файл.")
        val bytes = output.toByteArray()
        return when (name.substringAfterLast('.', "").lowercase()) {
            "pdf" -> extractPdfText(bytes)
            "docx" -> extractDocxText(bytes)
            else -> bytes.toString(Charsets.UTF_8)
        }
    }

    private fun extractPdfText(bytes: ByteArray): String {
        val temp = java.io.File.createTempFile("vix-document-", ".pdf", context.cacheDir)
        return try {
            temp.writeBytes(bytes)
            com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
            com.tom_roush.pdfbox.pdmodel.PDDocument.load(temp).use { document ->
                require(document.numberOfPages <= 300) { "PDF содержит больше 300 страниц. Раздели его на части." }
                val text = com.tom_roush.pdfbox.text.PDFTextStripper().getText(document)
                require(text.toByteArray(Charsets.UTF_8).size <= 4_194_304) { "Извлечённый текст PDF больше 4 МБ." }
                text.ifBlank { "В PDF не найден извлекаемый текст. Возможно, это скан без OCR." }
            }
        } finally {
            temp.delete()
        }
    }

    private fun extractDocxText(bytes: ByteArray): String {
        val documentXml = java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zip ->
            var found: String? = null
            var entry = zip.nextEntry
            while (entry != null && found == null) {
                if (entry.name == "word/document.xml") {
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        out.write(buffer, 0, count)
                        require(out.size() <= 8_388_608) { "Содержимое DOCX слишком большое." }
                    }
                    found = out.toString(Charsets.UTF_8.name())
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
            found
        } ?: error("В DOCX не найден основной текст документа.")
        val parser = android.util.Xml.newPullParser()
        parser.setInput(java.io.StringReader(documentXml))
        val result = StringBuilder()
        var event = parser.eventType
        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            when (event) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> if (parser.name == "p") {
                    if (result.isNotEmpty()) result.append('\\n')
                }
                org.xmlpull.v1.XmlPullParser.TEXT -> result.append(parser.text)
            }
            require(result.length <= 4_194_304) { "Извлечённый текст DOCX больше 4 МБ." }
            event = parser.next()
        }
        return result.toString().trim().ifBlank { "В DOCX не найден текст." }
    }

    fun writeText(name: String, content: String): String {
        val parts = safePath(name)
        val leaf = parts.last()
        val parent = resolveDirectory(parts.dropLast(1)) ?: error("Папка не найдена: ${parts.dropLast(1).joinToString("/")}")
        require(content.toByteArray(Charsets.UTF_8).size <= 4_194_304) { "Размер текста превышает 4 МБ." }
        val existing = parent.findFile(leaf)
        val target = existing ?: parent.createFile("text/plain", leaf) ?: error("Не удалось создать файл.")
        require(target.isFile) { "Имя занято папкой." }
        context.contentResolver.openOutputStream(target.uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
            ?: error("Не удалось записать файл.")
        return "Сохранено: $name"
    }

    fun createFolder(name: String): String {
        val parts = safePath(name)
        val parent = resolveDirectory(parts.dropLast(1)) ?: error("Родительская папка не найдена.")
        if (parent.findFile(parts.last()) != null) error("Объект с таким именем уже существует.")
        val folder = parent.createDirectory(parts.last()) ?: error("Не удалось создать папку.")
        return "Папка создана: ${folder.name}"
    }

    fun delete(name: String): String {
        val file = resolve(name) ?: error("Объект не найден: $name")
        require(file.uri != treeUri()) { "Нельзя удалить корневую рабочую папку." }
        require(file.delete()) { "Android не разрешил удалить объект." }
        return "Удалено: $name"
    }

    fun rename(oldName: String, newName: String): String {
        val file = resolve(oldName) ?: error("Объект не найден: $oldName")
        val newParts = safePath(newName)
        require(newParts.dropLast(1) == safePath(oldName).dropLast(1)) { "Переименование в другую папку пока не поддерживается." }
        val parent = resolveDirectory(newParts.dropLast(1)) ?: error("Папка не найдена.")
        require(parent.findFile(newParts.last()) == null) { "Новое имя уже занято." }
        require(file.renameTo(newParts.last())) { "Android не разрешил переименовать объект." }
        return "Переименовано: $oldName → $newName"
    }

    fun search(query: String): String {
        val q = query.trim()
        require(q.isNotBlank())
        val root = root() ?: error("Рабочая папка не подключена.")
        val found = mutableListOf<String>()
        val queue = ArrayDeque<Pair<DocumentFile, String>>()
        queue.add(root to "")
        var visited = 0
        while (queue.isNotEmpty() && visited < 2000 && found.size < 100) {
            val (dir, prefix) = queue.removeFirst()
            for (child in runCatching { dir.listFiles().toList() }.getOrDefault(emptyList())) {
                visited++
                val name = child.name ?: continue
                val relative = if (prefix.isBlank()) name else "$prefix/$name"
                if (name.contains(q, true)) found += (if (child.isDirectory) "[ПАПКА] " else "[ФАЙЛ] ") + relative
                if (child.isDirectory && visited < 2000) queue.add(child to relative)
            }
        }
        return found.joinToString("\n").ifBlank { "Совпадений не найдено." }
    }

    /** Copies a user-picked document into the active workspace so the agent can read it with android.workspace. */
    fun importUri(uri: Uri, displayName: String): String {
        val folder = root() ?: error("Рабочая папка не подключена.")
        val rawName = displayName.substringAfterLast('/').substringAfterLast(':')
            .replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        require(rawName.isNotBlank() && rawName.length <= 160) { "Недопустимое имя файла." }
        val dot = rawName.lastIndexOf('.')
        val stem = if (dot > 0) rawName.substring(0, dot) else rawName
        val extension = if (dot > 0) rawName.substring(dot) else ""
        var name = rawName
        var suffix = 2
        while (folder.findFile(name) != null) {
            name = "$stem ($suffix)$extension"
            suffix++
            require(suffix < 1000) { "Слишком много файлов с одинаковым именем." }
        }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        val target = folder.createFile(mime, name) ?: error("Не удалось создать файл в рабочей папке.")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                context.contentResolver.openOutputStream(target.uri, "w")?.use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 4_194_304L) { "Файл больше 4 МБ, импорт отменён." }
                        output.write(buffer, 0, count)
                    }
                } ?: error("Не удалось записать файл в рабочую папку.")
            } ?: error("Не удалось прочитать выбранный файл.")
        } catch (error: Exception) {
            target.delete()
            throw error
        }
        return name
    }

    fun verifyText(name: String, expected: String): Boolean = runCatching { readText(name) == expected }.getOrDefault(false)

    fun uriForFile(name: String): Uri? = resolve(name)?.takeIf { it.isFile && it.canRead() }?.uri

    fun mimeType(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "kt" -> "text/x-kotlin"
            "java" -> "text/x-java-source"
            "py" -> "text/x-python"
            "js", "mjs" -> "text/javascript"
            "ts" -> "text/typescript"
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "md", "txt", "log", "sh", "yml", "yaml", "toml", "gradle" -> "text/plain"
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "svg" -> "image/svg+xml"
            "zip" -> "application/zip"
            else -> "*/*"
        }
    }

    private fun safePath(value: String): List<String> {
        val path = value.trim().replace('\\', '/').trim('/')
        val parts = path.split('/').filter { it.isNotBlank() }
        require(parts.isNotEmpty() && parts.size <= 20 && parts.all { it != "." && it != ".." && it.length <= 120 }) { "Недопустимый путь." }
        return parts
    }

    private fun resolveDirectory(parts: List<String>): DocumentFile? {
        var current = root() ?: return null
        for (part in parts) current = current.findFile(part)?.takeIf { it.isDirectory } ?: return null
        return current
    }

    private fun resolve(name: String): DocumentFile? {
        val parts = runCatching { safePath(name) }.getOrNull() ?: return null
        val parent = resolveDirectory(parts.dropLast(1)) ?: return null
        return parent.findFile(parts.last())
    }

    private fun root(): DocumentFile? {
        // A user-selected SAF folder always takes precedence and remains the workspace.
        val uri = treeUri()
        if (uri != null) {
            val tree = DocumentFile.fromTreeUri(context, uri)
            if (tree != null && tree.canRead() && tree.canWrite()) return tree
        }
        // If the user granted Android's all-files access but did not select a folder,
        // create/use a dedicated VIX-Worker directory instead of exposing storage root.
        if (android.os.Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) {
            val storage = DocumentFile.fromFile(Environment.getExternalStorageDirectory())
            val worker = storage.findFile("VIX-Worker")
                ?: storage.createDirectory("VIX-Worker")
            return worker?.takeIf { it.isDirectory && it.canRead() && it.canWrite() }
        }
        return null
    }
}
