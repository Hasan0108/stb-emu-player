package bg.stbemu.player

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Lightweight Stalker Middleware client.
 * Uses the portal's own channel/category metadata; it does not bypass provider access controls.
 */
data class StalkerChannel(
    val id: String,
    val name: String,
    val cmd: String,
    val categoryId: String,
    val categoryName: String,
    val country: String
)

data class StalkerCategory(val id: String, val title: String)

data class StalkerResult(
    val token: String,
    val channels: List<StalkerChannel>,
    val categories: List<StalkerCategory>
)

data class StalkerProgram(
    val title: String,
    val start: String,
    val end: String,
    val description: String
)

class StalkerClient(
    portalUrl: String,
    private val macAddress: String,
    private val deviceModel: String = "MAG254"
) {
    private val baseUrl = portalUrl.trim().trimEnd('/')
    private var token: String = ""
    private var cookie: String = ""

    fun loadChannels(): StalkerResult {
        require(baseUrl.startsWith("http://") || baseUrl.startsWith("https://")) {
            "Невалиден Portal URL"
        }
        require(macAddress.matches(Regex("(?i)[0-9a-f]{2}(:[0-9a-f]{2}){5}"))) {
            "Невалиден MAC адрес"
        }

        val handshake = request(
            mapOf("type" to "stb", "action" to "handshake", "token" to "", "JsHttpRequest" to "1-xml")
        )
        val handshakeJs = handshake.optJSONObject("js") ?: handshake
        token = handshakeJs.optString("token")
        if (token.isBlank()) throw IllegalStateException("Порталът не върна Stalker token")

        val profile = request(
            mapOf("type" to "stb", "action" to "get_profile", "hd" to "1", "ver" to "ImageDescription: 0.2.18-r23",
                "num_banks" to "2", "sn" to "", "stb_type" to deviceModel, "client_type" to "STB",
                "image_version" to "218", "video_out" to "hdmi", "JsHttpRequest" to "1-xml")
        )
        // A profile response also refreshes the session cookie on some Middleware versions.
        profile.length()

        val categoriesJson = request(
            mapOf("type" to "itv", "action" to "get_genres", "JsHttpRequest" to "1-xml")
        )
        val categories = parseCategories(categoriesJson)
        val channelsJson = request(
            mapOf("type" to "itv", "action" to "get_all_channels", "JsHttpRequest" to "1-xml")
        )
        val channels = parseChannels(channelsJson, categories)
        return StalkerResult(token, channels, categories)
    }

    /** Load EPG entries for one channel from Stalker Middleware. */
    fun loadEpg(channelId: String): List<StalkerProgram> {
        require(token.isNotBlank()) { "Първо трябва да се зареди Stalker сесия" }
        val response = request(mapOf("type" to "itv", "action" to "get_epg_info", "ch_id" to channelId, "JsHttpRequest" to "1-xml"))
        val data = response.optJSONObject("js")?.optJSONArray("data") ?: response.optJSONArray("data") ?: JSONArray()
        return buildList {
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val title = item.optString("name").ifBlank { item.optString("title") }
                if (title.isBlank()) continue
                add(StalkerProgram(title, item.optString("time").ifBlank { item.optString("start") }, item.optString("time_to").ifBlank { item.optString("end") }, item.optString("descr").ifBlank { item.optString("description") }))
            }
        }
    }
    /** Resolve a channel's middleware command into a playable stream URL. */
    fun createStreamUrl(channel: StalkerChannel): String {
        if (channel.cmd.isBlank()) throw IllegalStateException("Липсва команда за този канал")
        val handshake = request(
            mapOf("type" to "stb", "action" to "handshake", "token" to "", "JsHttpRequest" to "1-xml")
        )
        val handshakeJs = handshake.optJSONObject("js") ?: handshake
        token = handshakeJs.optString("token")
        if (token.isBlank()) throw IllegalStateException("Порталът не върна Stalker token за възпроизвеждане")
        val response = request(
            mapOf(
                "type" to "itv",
                "action" to "create_link",
                "cmd" to channel.cmd,
                "series" to "",
                "forced_storage" to "",
                "disable_ad" to "0",
                "download" to "0",
                "JsHttpRequest" to "1-xml"
            )
        )
        val js = response.optJSONObject("js") ?: response
        val command = js.optString("cmd").ifBlank { js.optString("url") }.trim()
        val playable = command.removePrefix("ffmpeg ").trim().trim('"', '\'')
        if (!playable.startsWith("http://") && !playable.startsWith("https://")) {
            throw IllegalStateException("Порталът не върна валиден адрес за потока")
        }
        return playable
    }

    private fun request(params: Map<String, String>): JSONObject {
        val query = params.entries.joinToString("&") { (key, value) ->
            "${enc(key)}=${enc(value)}"
        }
        val separator = if (baseUrl.contains("?")) "&" else "?"
        val endpoint = if (baseUrl.endsWith("/server/load.php")) baseUrl else "$baseUrl/server/load.php"
        val connection = (URL(endpoint + separator + query).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("User-Agent", "Mozilla/5.0 (QtEmbedded; U; Linux; C) MAG200")
            setRequestProperty("X-User-Agent", "Model: $deviceModel; Link: Ethernet")
            setRequestProperty("Cookie", "mac=$macAddress; stb_lang=bg; timezone=Europe/Sofia" +
                if (cookie.isNotBlank()) "; $cookie" else "")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Referer", baseUrl)
        }
        try {
            connection.headerFields["Set-Cookie"]?.firstOrNull()?.let { raw ->
                cookie = raw.substringBefore(";")
            }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Stalker HTTP ${connection.responseCode}")
            }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseCategories(root: JSONObject): List<StalkerCategory> {
        val data = root.optJSONObject("js")?.optJSONArray("data")
            ?: root.optJSONArray("data") ?: JSONArray()
        return buildList {
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val id = item.optString("id")
                val title = item.optString("title").ifBlank { item.optString("name") }
                if (id.isNotBlank() && title.isNotBlank()) add(StalkerCategory(id, title))
            }
        }
    }

    private fun parseChannels(root: JSONObject, categories: List<StalkerCategory>): List<StalkerChannel> {
        val categoryNames = categories.associate { it.id to it.title }
        val data = root.optJSONObject("js")?.optJSONArray("data")
            ?: root.optJSONArray("data") ?: JSONArray()
        return buildList {
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val id = item.optString("id")
                val name = item.optString("name").ifBlank { item.optString("title") }
                if (id.isBlank() || name.isBlank()) continue
                val categoryId = item.optString("tv_genre_id").ifBlank { item.optString("genre_id") }
                val categoryName = categoryNames[categoryId].orEmpty()
                val country = detectCountry(name, categoryName)
                add(
                    StalkerChannel(
                        id = id,
                        name = name,
                        cmd = item.optString("cmd"),
                        categoryId = categoryId,
                        categoryName = categoryName,
                        country = country
                    )
                )
            }
        }
    }

    private fun detectCountry(channelName: String, categoryName: String): String {
        val text = "$channelName $categoryName".lowercase(Locale.ROOT)
        val rules = listOf(
            listOf("🇧🇬", "bulgaria", "bulgarian", "българ", "bg |", " bg ") to "България",
            listOf("🇬🇧", "uk |", "united kingdom", "british", "англий") to "Великобритания",
            listOf("🇩🇪", "germany", "german", "deutsch") to "Германия",
            listOf("🇷🇴", "romania", "romanian", "румън") to "Румъния",
            listOf("🇷🇸", "serbia", "serbian", "сръб") to "Сърбия",
            listOf("🇬🇷", "greece", "greek", "гръц") to "Гърция",
            listOf("🇹🇷", "turkey", "turkish", "турск") to "Турция",
            listOf("🇫🇷", "france", "french") to "Франция",
            listOf("🇮🇹", "italy", "italian") to "Италия",
            listOf("🇪🇸", "spain", "spanish") to "Испания",
            listOf("🇺🇸", "usa", "united states", "american") to "САЩ",
            listOf("🇷🇺", "russia", "russian", "руски") to "Русия"
        )
        return rules.firstOrNull { rule -> rule.first.any { text.contains(it) } }?.second
            ?: categoryName.ifBlank { "Други" }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
