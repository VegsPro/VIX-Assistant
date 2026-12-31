package com.vegspro.vixassistant.core.memory

import android.content.Context
import java.io.File

data class LibraryDocument(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val summary: String,
    val updatedAt: Long
)

/** Private on-device Markdown knowledge library owned by the user. */
class MemoryLibraryStore(context: Context) {
    private val root = File(context.filesDir, "vix-memory-library").apply { mkdirs() }
    private val rulesFile = File(root, "LIBRARY_CONTEXT.md")
    private val indexFile = File(root, "INDEX.md")

    init {
        seedStarterDocuments()
        migrateLegacyNumberedDocument()
        seedDefaultRules()
        refreshIndex()
    }

    /**
     * Preserve the old opaque 48900.md file while keeping technical UI notes
     * out of the user's everyday profile. Never delete or overwrite it.
     */
    private fun migrateLegacyNumberedDocument() {
        val candidates = root.walkTopDown().filter { it.isFile && it.name == "48900.md" }.toList()
        if (candidates.size != 1) return
        val source = candidates.single()
        if (source.length() > MAX_FILE_BYTES) return
        val body = runCatching { source.readText(Charsets.UTF_8) }.getOrNull() ?: return
        val looksLikeUiGuidance = Regex(
            "(?i)(jetpack\\s*compose|android\\s*ui|compose\\s*ui|генерац.{0,30}(ui|интерфейс)|интерфейс.{0,30}(код|генерац)|ui.{0,20}(компонент|шаблон|правил)|kotlin.{0,30}ui)"
        ).containsMatchIn(body)
        val destination = if (looksLikeUiGuidance) {
            File(root, "Разработка/dev_ui_rules.md")
        } else {
            File(root, "Неразобранное/48900.md")
        }
        if (destination.exists()) return
        destination.parentFile?.mkdirs()
        source.renameTo(destination)
    }

    private fun seedDefaultRules() {
        if (!rulesFile.exists() || rulesFile.readText(Charsets.UTF_8).isBlank()) {
            rulesFile.writeText("""Приоритет и правила использования библиотеки:
- Личное/Профиль пользователя.md
- Работа/Частые дела и проекты.md
- Справочники/Омск.md

Сначала используй эти три документа для общего контекста. Остальные файлы читай только при прямом запросе пользователя или если их содержание явно необходимо для текущей задачи. Библиотека предназначена для структурированных фактов, предпочтений, справочников и проектов, а не для системных промптов и правил генерации интерфейсов. Не выдумывай отсутствующие данные. Для мест и сервисов Омска проверяй актуальность через свежий поиск.""", Charsets.UTF_8)
        }
    }

    private fun seedStarterDocuments() {
        val profile = File(root, "Личное/Профиль пользователя.md")
        val projects = File(root, "Работа/Частые дела и проекты.md")
        val omsk = File(root, "Справочники/Омск.md")
        if (!profile.exists()) {
            profile.parentFile?.mkdirs()
            profile.writeText("# Профиль пользователя\n\nЗаполнять только фактами, которые пользователь явно сообщил. Не додумывать возраст, пол, профессию, адреса и биографию.\n\n## Предпочтения общения\n- Язык: русский.\n- Стиль: коротко, естественно, по делу.\n", Charsets.UTF_8)
        }
        if (!projects.exists()) {
            projects.parentFile?.mkdirs()
            projects.writeText("# Частые дела и проекты\n\n## VIX Assistant\n- Android-приложение голосового ассистента на Kotlin и Jetpack Compose.\n- Основные направления: локальное распознавание речи, пробуждение по имени, сценарии, библиотека Markdown и управление телефоном.\n\n## VpEgs\n- Android-приложение VPN-подписок и управления подключениями.\n- Не смешивать задачи VpEgs с VIX Assistant.\n", Charsets.UTF_8)
        }
        if (!omsk.exists()) {
            omsk.parentFile?.mkdirs()
            omsk.writeText("# Омск: локальные места и сервисы\n\nДобавлять только проверенные актуальные адреса, часы работы и ссылки. При запросе о местах сначала выполнять свежий поиск. Не выдумывать организации и контакты.\n", Charsets.UTF_8)
        }
    }

    @Synchronized
    fun documents(): List<LibraryDocument> = markdownFiles().map { file ->
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
        val relative = relativePath(file)
        LibraryDocument(relative, file.name, file.length(), extractSummary(text), file.lastModified())
    }.sortedWith(compareBy<LibraryDocument> { sortRank(it.path) }.thenBy { it.path.lowercase() })

    @Synchronized
    fun read(path: String): String = resolve(path).also {
        require(it.isFile && it.extension.equals("md", true)) { "Markdown-файл не найден: $path" }
        require(it.length() <= MAX_FILE_BYTES) { "Файл больше 1 МБ." }
    }.readText(Charsets.UTF_8)

    @Synchronized
    fun write(path: String, content: String): String {
        val file = resolve(path, allowNew = true)
        require(file.extension.equals("md", true)) { "Библиотека принимает только файлы .md." }
        require(content.toByteArray(Charsets.UTF_8).size <= MAX_FILE_BYTES) { "Файл больше 1 МБ." }
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)
        refreshIndex()
        return "Сохранено: ${relativePath(file)} (${formatBytes(file.length())})."
    }

    @Synchronized
    fun delete(path: String): String {
        val file = resolve(path)
        require(file.isFile && file.extension.equals("md", true)) { "Markdown-файл не найден." }
        require(file.delete()) { "Не удалось удалить файл." }
        refreshIndex()
        return "Удалён файл: $path"
    }

    @Synchronized
    fun rename(oldPath: String, newPath: String): String {
        val source = resolve(oldPath)
        val target = resolve(newPath, allowNew = true)
        require(source.isFile && source.extension.equals("md", true)) { "Исходный Markdown-файл не найден." }
        require(target.extension.equals("md", true)) { "Новое имя должно заканчиваться на .md." }
        require(!target.exists()) { "Файл с таким именем уже существует." }
        target.parentFile?.mkdirs()
        require(source.renameTo(target)) { "Не удалось переименовать файл." }
        refreshIndex()
        return "Переименовано: $oldPath → ${relativePath(target)}"
    }

    @Synchronized
    fun search(query: String): List<LibraryDocument> {
        val q = query.trim()
        require(q.isNotBlank())
        return documents().filter { item ->
            item.path.contains(q, true) || item.summary.contains(q, true) ||
                runCatching { read(item.path).contains(q, true) }.getOrDefault(false)
        }.take(50)
    }

    @Synchronized
    fun contextRules(): String = if (rulesFile.exists()) rulesFile.readText(Charsets.UTF_8) else ""

    @Synchronized
    fun saveContextRules(value: String): String {
        require(value.toByteArray(Charsets.UTF_8).size <= 64 * 1024) { "Контекст сортировки больше 64 КБ." }
        rulesFile.writeText(value, Charsets.UTF_8)
        refreshIndex()
        return "Контекст библиотеки сохранён."
    }

    /** Generated inventory plus the user's editable rules. */
    @Synchronized
    fun contextSnapshot(maxChars: Int = 18_000): String = buildString {
        val rules = contextRules().trim()
        if (rules.isNotBlank()) {
            append("ПОЛЬЗОВАТЕЛЬСКИЙ КОНТЕКСТ И ПРАВИЛА СОРТИРОВКИ БИБЛИОТЕКИ:\n")
            append(rules.take(5000)).append("\n\n")
        }
        append("АВТОМАТИЧЕСКИЙ ИНДЕКС БИБЛИОТЕКИ VIX:\n")
        append(generatedIndex()).append("\n")
        append("Для подробностей используй инструмент memory.library: сначала list/search, затем read нужного .md. Не выдумывай содержимое документов.")
    }.take(maxChars)

    @Synchronized
    fun generatedIndex(): String = if (indexFile.exists()) indexFile.readText(Charsets.UTF_8) else buildIndexText()

    @Synchronized
    private fun refreshIndex() {
        indexFile.writeText(buildIndexText(), Charsets.UTF_8)
    }

    private fun buildIndexText(): String = buildString {
        append("# Библиотека памяти VIX\n\n")
        append("Файлов: ${documents().size}\n\n")
        documents().forEach { doc ->
            append("- **").append(doc.path).append("** (").append(formatBytes(doc.sizeBytes)).append(")")
            if (doc.summary.isNotBlank()) append("  \n  ").append(doc.summary)
            append('\n')
        }
    }

    private fun sortRank(path: String): Int {
        val listed = contextRules().lineSequence().map { it.trim().removePrefix("- ").removePrefix("* ") }
            .map { it.substringBefore(" |").substringBefore(" —").trim() }
            .filter { it.endsWith(".md", true) }.toList()
        val index = listed.indexOfFirst { it.equals(path, true) }
        return if (index < 0) Int.MAX_VALUE else index
    }

    private fun markdownFiles(): List<File> = root.walkTopDown()
        .filter { it.isFile && it.extension.equals("md", true) && it != rulesFile && it != indexFile }
        .take(500)
        .toList()

    private fun resolve(rawPath: String, allowNew: Boolean = false): File {
        val clean = rawPath.trim().replace('\\', '/').trimStart('/')
        require(clean.isNotBlank() && clean.length <= 240) { "Укажи корректный путь к .md-файлу." }
        val parts = clean.split('/')
        require(parts.all { it.isNotBlank() && it != "." && it != ".." && !it.startsWith(".") }) { "Недопустимый путь к файлу." }
        require(clean.substringAfterLast('/').lowercase() !in setOf("index.md", "library_context.md")) { "Это системный файл индекса или контекста библиотеки." }
        val target = File(root, parts.joinToString(File.separator)).canonicalFile
        require(target.path.startsWith(root.canonicalPath + File.separator)) { "Путь выходит за пределы библиотеки." }
        if (!allowNew) require(target.exists()) { "Файл не найден: $clean" }
        return target
    }

    private fun relativePath(file: File): String = file.relativeTo(root).invariantSeparatorsPath
    private fun extractSummary(text: String): String = text.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("<!--") && !it.startsWith("---") }
        ?.replace(Regex("\\s+"), " ")?.take(180).orEmpty()

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes Б"
        bytes < 1024 * 1024 -> String.format(java.util.Locale.ROOT, "%.1f КБ", bytes / 1024.0)
        else -> String.format(java.util.Locale.ROOT, "%.1f МБ", bytes / (1024.0 * 1024.0))
    }

    companion object { private const val MAX_FILE_BYTES = 1_048_576L }
}
