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
                val searchUrl = URL("https://html.duckduckgo.com/html/?q=" + java.net.URLEncoder.encode(query, "UTF-8"))
                val html = fetch(searchUrl)
                val anchors = Regex("(?is)<a[^>]*class=[\"'][^\"']*result__a[^\"']*[\"'][^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>").findAll(html).take(5).toList()
                val snippets = Regex("(?is)<a[^>]*class=[\"'][^\"']*result__snippet[^\"']*[\"'][^>]*>(.*?)</a>").findAll(html).map { strip(it.groupValues[1]) }.toList()
                val results = anchors.take(3).mapIndexed { index, match ->
                    val title = strip(match.groupValues[2])
                    val rawUrl = decode(match.groupValues[1])
                    val target = runCatching { URL(searchUrl, rawUrl) }.getOrNull()
                    val pageText = target?.let { pageUrl ->
                        runCatching {
                            val body = fetch(pageUrl)
                            if (lastContentType.contains("html", true)) {
                                strip(body.replace(Regex("(?is)<(script|style|noscript|svg|nav|footer|header|form)[^>]*>.*?</\\1>"), " ")
                                    .replace(Regex("(?is)<(br|/p|/div|/article|/section|/h[1-6]|/li|/tr)[^>]*>"), "\n"))
                            } else strip(body)
                        }.getOrNull()
                    }.orEmpty()
                    buildString {
                        append(title).append("\n").append(rawUrl)
                        snippets.getOrNull(index)?.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
                        if (pageText.isNotBlank()) append("\nСодержимое страницы:\n").append(pageText.take(5000))
                    }
                }
                ToolResult(true, results.joinToString("\n\n").ifBlank { strip(html).take(9000) })
            }
            "currency" -> {
                val from = req.optString("from", "EUR").uppercase(java.util.Locale.ROOT)
                val to = req.getString("to").uppercase(java.util.Locale.ROOT)
                val amount = req.optDouble("amount", 1.0)
                require(from.matches(Regex("[A-Z]{3}")) && to.matches(Regex("[A-Z]{3}"))) { "Укажи валюты трёхбуквенными кодами, например EUR и USD." }
                require(amount.isFinite() && amount > 0.0 && amount <= 1_000_000_000.0) { "Сумма должна быть больше нуля и не превышать миллиард." }
                val endpoint = URL("https://api.frankfurter.app/latest?from=$from&to=$to")
                val data = JSONObject(fetch(endpoint))
                val rate = data.getJSONObject("rates").getDouble(to)
                val converted = amount * rate
                val date = data.optString("date", "дата не указана")
                ToolResult(true, String.format(java.util.Locale.US, "%.2f %s = %.2f %s (курс на %s).", amount, from, converted, to, date))
            }
            "weather" -> {
                val location = req.getString("location").trim()
                require(location.isNotBlank() && location.length <= 120)
                val geoUrl = URL("https://geocoding-api.open-meteo.com/v1/search?name=" +
                    java.net.URLEncoder.encode(location, "UTF-8") + "&count=1&language=ru&format=json")
                val geo = JSONObject(fetch(geoUrl))
                val place = geo.optJSONArray("results")?.optJSONObject(0)
                    ?: error("Не нашёл населённый пункт «$location». Уточни город или район.")
                val latitude = place.getDouble("latitude")
                val longitude = place.getDouble("longitude")
                val forecastUrl = URL("https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude" +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=1")
                val forecast = JSONObject(fetch(forecastUrl))
                val current = forecast.getJSONObject("current")
                val daily = forecast.getJSONObject("daily")
                val name = place.optString("name", location)
                val region = place.optString("admin1", "")
                val country = place.optString("country", "")
                val placeLabel = listOf(name, region, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
                val temp = current.optDouble("temperature_2m")
                val feels = current.optDouble("apparent_temperature")
                val humidity = current.optInt("relative_humidity_2m")
                val wind = current.optDouble("wind_speed_10m")
                val rain = current.optDouble("precipitation")
                val code = current.optInt("weather_code")
                val max = daily.optJSONArray("temperature_2m_max")?.optDouble(0) ?: Double.NaN
                val min = daily.optJSONArray("temperature_2m_min")?.optDouble(0) ?: Double.NaN
                val rainChance = daily.optJSONArray("precipitation_probability_max")?.optInt(0) ?: -1
                val description = weatherDescription(code)
                val output = buildString {
                    append("Актуальная погода: ").append(placeLabel).append("\n")
                    append(description).append(", ").append(String.format(java.util.Locale.US, "%.1f", temp)).append(" °C")
                    append(" (ощущается как ").append(String.format(java.util.Locale.US, "%.1f", feels)).append(" °C).\n")
                    append("Влажность: ").append(humidity).append("%; ветер: ")
                    append(String.format(java.util.Locale.US, "%.1f", wind)).append(" км/ч; осадки сейчас: ")
                    append(String.format(java.util.Locale.US, "%.1f", rain)).append(" мм.\n")
                    if (!max.isNaN() && !min.isNaN()) append("Сегодня: ").append(String.format(java.util.Locale.US, "%.1f", min))
                        .append("…").append(String.format(java.util.Locale.US, "%.1f", max)).append(" °C")
                    if (rainChance >= 0) append("; вероятность осадков до ").append(rainChance).append("%")
                    append(".\nВремя измерения: ").append(current.optString("time"))
                }
                ToolResult(true, output)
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
            else -> ToolResult(false, "Используй operation=search с query, operation=open с url, operation=weather с location или operation=currency с from, to и amount.")
        }
    }.getOrElse { ToolResult(false, it.message ?: "Не удалось открыть веб-страницу.") }

    private fun weatherDescription(code: Int): String = when (code) {
        0 -> "Ясно"
        1 -> "Преимущественно ясно"
        2 -> "Переменная облачность"
        3 -> "Пасмурно"
        45, 48 -> "Туман"
        51, 53, 55, 56, 57 -> "Морось"
        61, 63, 65, 66, 67 -> "Дождь"
        71, 73, 75, 77 -> "Снег"
        80, 81, 82 -> "Ливневый дождь"
        85, 86 -> "Снегопад"
        95, 96, 99 -> "Гроза"
        else -> "Погодные условия не определены"
    }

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
