package com.vegspro.vixassistant.core.voice

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** Stores an offline Voicute wake-word bundle in app-private storage. */
class WakeModelStore(private val context: Context) {
    val directory: File get() = File(context.filesDir, "wakeword")
    private val infoFile get() = File(directory, "model_info.json")
    fun isInstalled(): Boolean = runCatching {
        if (!infoFile.isFile || !File(directory, "melspectrogram.onnx").isFile) return false
        val info = JSONObject(infoFile.readText())
        val model = File(directory, info.getString("model_file"))
        model.isFile && model.length() > 10_000
    }.getOrDefault(false)
    fun installedKeyword(): String = runCatching {
        val info = JSONObject(infoFile.readText())
        info.optJSONArray("keywords")?.optString(0)?.takeIf { it.isNotBlank() }
            ?: info.optString("wake_word", "Ключевое слово")
    }.getOrDefault("Ключевое слово")

    fun downloadDefault(onStatus: (String) -> Unit, onDone: (Boolean, String) -> Unit) {
        Thread({
            try {
                directory.mkdirs()
                val base = "https://raw.githubusercontent.com/voicute/onnx-wakeword/main/"
                download(base + "models/ru/model_info.json", File(directory, "model_info.json.tmp"), onStatus)
                File(directory, "model_info.json.tmp").copyTo(infoFile, overwrite = true)
                File(directory, "model_info.json.tmp").delete()
                download(base + "models/ru/privetluna_r1.onnx", File(directory, "privetluna_r1.onnx.tmp"), onStatus)
                File(directory, "privetluna_r1.onnx.tmp").copyTo(File(directory, "privetluna_r1.onnx"), overwrite = true)
                File(directory, "privetluna_r1.onnx.tmp").delete()
                download(base + "models/melspectrogram.onnx", File(directory, "melspectrogram.onnx.tmp"), onStatus)
                File(directory, "melspectrogram.onnx.tmp").copyTo(File(directory, "melspectrogram.onnx"), overwrite = true)
                File(directory, "melspectrogram.onnx.tmp").delete()
                if (!isInstalled()) error("Файлы модели загрузились не полностью.")
                onDone(true, "Модель «${installedKeyword()}» готова. Теперь можно включить фоновое пробуждение.")
            } catch (e: Exception) {
                onDone(false, e.message ?: "Не удалось загрузить модель.")
            }
        }, "VIX-WakeModelDownload").start()
    }

    private fun download(url: String, target: File, onStatus: (String) -> Unit) {
        onStatus("Загружаю ${target.name}…")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 45_000
            setRequestProperty("User-Agent", "VIX-Assistant-Android")
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) error("Сервер модели ответил HTTP ${connection.responseCode}")
            connection.inputStream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
            if (!target.isFile || target.length() < 100) error("Получен пустой файл ${target.name}")
        } finally { connection.disconnect() }
    }

    fun importBundle(uri: Uri): String {
        directory.mkdirs()
        val temp = File(context.cacheDir, "vix-wake-import")
        if (temp.exists()) temp.deleteRecursively()
        temp.mkdirs()
        context.contentResolver.openInputStream(uri).use { raw ->
            requireNotNull(raw) { "Не удалось открыть архив модели." }
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                var total = 0L
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.substringAfterLast('/')
                        require(name == "model_info.json" || name.endsWith(".onnx")) { "В архиве есть неподдерживаемый файл: $name" }
                        val out = File(temp, name)
                        var count = 0L
                        out.outputStream().use { output ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val n = zip.read(buffer)
                                if (n <= 0) break
                                count += n; total += n
                                require(total <= 20L * 1024 * 1024) { "Архив модели больше 20 МБ." }
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        val info = File(temp, "model_info.json")
        require(info.isFile) { "В архиве нет model_info.json." }
        val modelInfo = JSONObject(info.readText())
        val modelName = File(modelInfo.optString("model_file")).name
        require(modelName.endsWith(".onnx") && File(temp, modelName).isFile) { "В архиве нет ONNX-модели, указанной в model_info.json." }
        modelInfo.put("model_file", modelName)
        info.writeText(modelInfo.toString())
        val bundledMel = File(temp, "melspectrogram.onnx")
        val installedMel = File(directory, "melspectrogram.onnx")
        if (bundledMel.isFile && bundledMel.length() > 10_000) {
            bundledMel.copyTo(installedMel, overwrite = true)
        } else if (!installedMel.isFile || installedMel.length() <= 10_000) {
            download(
                "https://raw.githubusercontent.com/voicute/onnx-wakeword/main/models/melspectrogram.onnx",
                File(directory, "melspectrogram.onnx.tmp"),
                { }
            )
            File(directory, "melspectrogram.onnx.tmp").copyTo(installedMel, overwrite = true)
            File(directory, "melspectrogram.onnx.tmp").delete()
        }
        temp.listFiles()?.forEach { file -> file.copyTo(File(directory, file.name), overwrite = true) }
        temp.deleteRecursively()
        require(isInstalled()) { "Модель не прошла проверку." }
        return installedKeyword()
    }
}
