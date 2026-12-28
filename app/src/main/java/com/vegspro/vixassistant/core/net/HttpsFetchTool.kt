package com.vegspro.vixassistant.core.net

import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

class HttpsFetchTool : AssistantTool {
    override val id: String = "internet.https_get"
    override fun isAvailable(): Boolean = true

    override fun execute(input: String): ToolResult = runCatching {
        val rawUrl = JSONObject(input).getString("url")
        val url = URL(rawUrl)
        require(url.protocol.equals("https", true) && url.host.isNotBlank() && url.userInfo == null) {
            "Разрешены только публичные HTTPS-адреса без встроенных логинов."
        }
        require(url.port == -1 || url.port == 443) { "Разрешён только HTTPS-порт 443." }
        val host = url.host.lowercase()
        require(host != "localhost" && host != "127.0.0.1" && host != "::1") { "Локальные адреса недоступны этому инструменту." }
        val resolved = InetAddress.getAllByName(host)
        require(resolved.isNotEmpty() && resolved.none { it.isAnyLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress || it.isSiteLocalAddress || it.isMulticastAddress }) {
            "Адрес разрешается в локальную или специальную сеть."
        }
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", "VIX-Assistant/0.4")
            val status = connection.responseCode
            if (status in 300..399) error("Перенаправление не выполняется автоматически.")
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val contentType = connection.contentType.orEmpty()
            require(contentType.startsWith("text/") || contentType.contains("json") || contentType.contains("xml")) {
                "Этот инструмент принимает только текстовые ответы, JSON и XML."
            }
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val out = StringBuilder()
                val buffer = CharArray(4096)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    out.append(buffer, 0, count)
                    require(out.length <= 256_000) { "Ответ больше 256 КБ." }
                }
                out.toString()
            }.orEmpty()
            if (status !in 200..299) error("HTTPS-запрос завершился с кодом $status: " + text.take(300))
            ToolResult(true, text.ifBlank { "Сервер вернул пустой текстовый ответ." })
        } finally { connection.disconnect() }
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось получить страницу.") }

    override fun verify(input: String, result: ToolResult): Boolean = result.success
    override fun canRetry(input: String): Boolean = true
}
