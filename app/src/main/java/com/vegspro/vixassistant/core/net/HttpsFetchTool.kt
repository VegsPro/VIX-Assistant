package com.vegspro.vixassistant.core.net

import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/** HTTPS search and page reading with redirect and private-network protections. */
class HttpsFetchTool : AssistantTool {
    override val id = "internet.https_get"
    override fun isAvailable() = true
    @Volatile private var lastContentType = ""

    override fun execute(input: String): ToolResult = runCatching {
        val req = JSONObject(input)
        when (req.optString("operation", "open")) {
            "search" -> {
                val query = req.getString("query").trim()
                require(query.isNotBlank() && query.length <= 300)
                val html = fetch(URL("https://html.duckduckgo.com/html/?q=" + java.net.URLEncoder.encode(query, "UTF-8")))
                val results = Regex("(?is)<a[^>]*class=[\"'][^\"']*result__a[^\"']*[\"'][^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>").findAll(html).take(8).map { strip(it.groupValues[2]) + "\n" + decode(it.groupValues[1]) }.toList()
                ToolResult(true, results.joinToString("\n\n").ifBlank { strip(html).take(9000) })
            }
            "open" -> {
                val raw = req.getString("url")
                val body = fetch(URL(raw))
                require(lastContentType.startsWith("text/") || lastContentType.contains("json") || lastContentType.contains("xml")) { "Сайт вернул неподдерживаемый тип содержимого." }
                val readable = if (lastContentType.contains("html")) {
                    strip(body.replace(Regex("(?is)<(script|style|noscript|svg|nav|footer|header|form)[^>]*>.*?</\\1>"), " ").replace(Regex("(?is)<(br|/p|/div|/article|/section|/h[1-6]|/li|/tr)[^>]*>"), "\n"))
                } else body
                ToolResult(true, "URL: $raw\nТип: $lastContentType\nТекст страницы:\n" + readable.take(22000))
            }
            else -> ToolResult(false, "Используй operation=search с query или operation=open с url.")
        }
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось открыть веб-страницу.") }

    private fun fetch(start: URL): String {
        var url = start
        repeat(5) {
            validate(url)
            val c = url.openConnection() as HttpURLConnection
            try {
                c.requestMethod = "GET"; c.instanceFollowRedirects = false
                c.connectTimeout = 12000; c.readTimeout = 18000
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36 VIX-Assistant")
                c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json,text/plain,*/*;q=0.8")
                val status = c.responseCode
                if (status in 300..399) { url = URL(url, c.getHeaderField("Location") ?: error("Redirect без Location")); return@repeat }
                lastContentType = c.contentType.orEmpty()
                val stream = if (status in 200..299) c.inputStream else c.errorStream
                val out = StringBuilder()
                stream?.bufferedReader(Charsets.UTF_8)?.use { r ->
                    val b = CharArray(4096)
                    while (true) { val n = r.read(b); if (n < 0) break; out.append(b,0,n); require(out.length <= 1_500_000) { "Страница больше 1,5 МБ." } }
                }
                if (status !in 200..299) error("HTTP $status: " + out.toString().take(250))
                return out.toString()
            } finally { c.disconnect() }
        }
        error("Слишком много перенаправлений.")
    }

    private fun validate(u: URL) {
        require(u.protocol.equals("https",true) && u.host.isNotBlank() && u.userInfo == null && (u.port == -1 || u.port == 443)) { "Разрешены только публичные HTTPS-страницы на порту 443." }
        val host=u.host.lowercase()
        require(host !in setOf("localhost","127.0.0.1","::1"))
        val ips=InetAddress.getAllByName(host)
        require(ips.isNotEmpty() && ips.none { it.isAnyLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress || it.isSiteLocalAddress || it.isMulticastAddress }) { "Локальные адреса недоступны." }
    }
    private fun strip(s:String)=decode(s.replace(Regex("(?is)<[^>]+>")," ").replace(Regex("\\s+")," ").trim())
    private fun decode(s:String)=s.replace("&amp;","&").replace("&quot;","\"").replace("&#39;","'").replace("&lt;","<").replace("&gt;",">").replace("&nbsp;"," ")
    override fun verify(input:String,result:ToolResult)=result.success
    override fun canRetry(input:String)=true
}
